package com.nexo.filemanager.index

import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.DuplicateGroup
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderUsageNode
import com.nexo.filemanager.core.model.StorageAnalysisSnapshot
import com.nexo.filemanager.nativecore.NativeCore
import com.nexo.filemanager.nativecore.ScannedTreeDirBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.nio.file.Files
import kotlin.coroutines.coroutineContext

class StorageAnalyzerEngine {

    private companion object {
        const val PROGRESS_INTERVAL_MS = 180L
        const val MIN_DUPLICATE_BYTES = 1024L
        const val FULL_HEAD_TAIL_COVER_BYTES = 32L * 1024L
        const val MAX_FAST_HASH_BYTES = 2L * 1024L * 1024L
        const val MAX_DUPLICATE_SIZE_GROUPS = 1_500
    }

    private data class DupCandidate(
        val parentPath: String,
        val name: String,
        val sizeBytes: Long,
        val modifiedAtMillis: Long,
    ) {
        fun fullPath(): String =
            if (parentPath == "/") "/$name" else "$parentPath/$name"

        fun toFileEntry(): FileEntry {
            val ext = FileClassifier.extractExtension(name, false)
            val (cat, mime) = FileClassifier.classifyAndMimeNormalized(ext, false)
            return FileEntry(
                volumeId = "internal",
                parentPath = parentPath,
                name = name,
                path = fullPath(),
                extension = ext,
                sizeBytes = sizeBytes,
                modifiedAtMillis = modifiedAtMillis,
                isDirectory = false,
                isHidden = name.startsWith("."),
                category = cat,
                mimeType = mime,
            )
        }
    }

    suspend fun analyze(
        rootPath: String,
        includeHidden: Boolean = false,
        largeFileThresholdBytes: Long = 50L * 1024L * 1024L,
        onProgress: (String) -> Unit = {},
    ): StorageAnalysisSnapshot = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        if (!root.exists() || !root.isDirectory) {
            return@withContext StorageAnalysisSnapshot(rootPath = rootPath, isScanning = false)
        }

        val normalizedRoot = root.absolutePath.trimEnd('/').ifEmpty { "/" }
        val rootPrefix = if (normalizedRoot == "/") "/" else "$normalizedRoot/"
        val excludedPrefixes = if (normalizedRoot == "/") {
            emptyList()
        } else {
            listOf("$normalizedRoot/Android/data", "$normalizedRoot/Android/obb")
        }

        val immediateChildren = root.listFiles().orEmpty()
        val categoryTotals = mutableMapOf<FileCategory, Long>()
        val emptyFolders = ArrayList<String>()
        val largeFiles = ArrayList<FileEntry>()
        val apkFiles = ArrayList<FileEntry>()

        // Track candidates by size, promoting to list only when >= 2 files share the exact size
        val firstBySize = HashMap<Long, DupCandidate>(2048)
        val multiBySize = HashMap<Long, MutableList<DupCandidate>>(256)

        // Map from top-level child absolutePath -> [bytes, fileCount, dirCount]
        val topLevelStats = HashMap<String, LongArray>()
        for (child in immediateChildren) {
            if (!includeHidden && child.name.startsWith(".")) continue
            if (Files.isSymbolicLink(child.toPath())) continue
            if (child.isDirectory) {
                topLevelStats[child.absolutePath] = longArrayOf(0L, 0L, 0L)
            }
        }
        var directRootBytes = 0L

        fun resolveTopStatsForParent(parentPath: String): LongArray? {
            if (parentPath == normalizedRoot) return null
            if (!parentPath.startsWith(rootPrefix)) return null
            val slashIdx = parentPath.indexOf('/', rootPrefix.length)
            val topPath = if (slashIdx < 0) parentPath else parentPath.substring(0, slashIdx)
            return topLevelStats[topPath]
        }

        var lastProgressEmitAt = 0L
        fun emitProgressThrottled(label: String, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (force || now - lastProgressEmitAt >= PROGRESS_INTERVAL_MS) {
                lastProgressEmitAt = now
                onProgress(label)
            }
        }

        val outChannel = Channel<List<ScannedTreeDirBlock>>(Channel.BUFFERED)
        coroutineScope {
            val scanJob = launch(Dispatchers.IO) {
                try {
                    NativeCore.scanTreeToChannel(
                        rootPath = normalizedRoot,
                        includeHidden = includeHidden,
                        skipAndroidDir = false,
                        excludedPrefixes = excludedPrefixes,
                        knownDirMtimes = emptyMap(),
                        outChannel = outChannel,
                        workerThreads = 2,
                    )
                } finally {
                    outChannel.close()
                }
            }

            for (blocks in outChannel) {
                coroutineContext.ensureActive()
                for (block in blocks) {
                    val parentPath = block.parentPath
                    val now = System.currentTimeMillis()
                    if (now - lastProgressEmitAt >= PROGRESS_INTERVAL_MS) {
                        lastProgressEmitAt = now
                        val folderLabel = parentPath.substringAfterLast('/').ifBlank { parentPath }
                        onProgress(folderLabel)
                    }

                    val blockStats = resolveTopStatsForParent(parentPath)
                    val isRootParent = parentPath == normalizedRoot
                    val blockPrefix = if (parentPath == "/") "/" else "$parentPath/"

                    var visibleCount = 0
                    for (entry in block.entries) {
                        if (!includeHidden && entry.isHidden) continue
                        visibleCount++
                        if (entry.isDirectory) {
                            blockStats?.let { it[2]++ }
                        } else {
                            val size = entry.sizeBytes
                            val ext = FileClassifier.extractExtension(entry.name, false)
                            val cat = FileClassifier.classify(ext, false)
                            categoryTotals[cat] = (categoryTotals[cat] ?: 0L) + size

                            if (blockStats != null) {
                                blockStats[0] += size
                                blockStats[1]++
                            } else if (isRootParent) {
                                directRootBytes += size
                            }

                            val isLarge = size >= largeFileThresholdBytes
                            val isApk = cat == FileCategory.APK || ext == "apk"
                            if (isLarge || isApk) {
                                val mime = FileClassifier.guessMimeType(ext, false)
                                val fileEntry = FileEntry(
                                    volumeId = "internal",
                                    parentPath = parentPath,
                                    name = entry.name,
                                    path = blockPrefix + entry.name,
                                    extension = ext,
                                    sizeBytes = size,
                                    modifiedAtMillis = entry.modifiedAtMillis,
                                    isDirectory = false,
                                    isHidden = entry.isHidden,
                                    category = cat,
                                    mimeType = mime,
                                )
                                if (isLarge) largeFiles.add(fileEntry)
                                if (isApk) apkFiles.add(fileEntry)
                            }

                            if (size >= MIN_DUPLICATE_BYTES) {
                                val candidate = DupCandidate(
                                    parentPath = parentPath,
                                    name = entry.name,
                                    sizeBytes = size,
                                    modifiedAtMillis = entry.modifiedAtMillis,
                                )
                                val existingList = multiBySize[size]
                                if (existingList != null) {
                                    existingList.add(candidate)
                                } else {
                                    val first = firstBySize.put(size, candidate)
                                    if (first != null) {
                                        firstBySize.remove(size)
                                        multiBySize[size] = ArrayList<DupCandidate>(4).apply {
                                            add(first)
                                            add(candidate)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (visibleCount == 0 && emptyFolders.size < 200 && !isRootParent) {
                        emptyFolders.add(parentPath)
                    }
                }
                yield()
            }
            scanJob.join()
        }

        // Release all unique-sized candidate references before hashing starts
        firstBySize.clear()

        val sumTopLevelBytes = topLevelStats.values.sumOf { it[0] } + directRootBytes
        val totalScannedBytes = sumTopLevelBytes.coerceAtLeast(1L)
        val folderNodes = topLevelStats.entries
            .map { (path, stats) ->
                val f = File(path)
                FolderUsageNode(
                    path = path,
                    name = f.name,
                    totalBytes = stats[0],
                    fileCount = stats[1],
                    dirCount = stats[2],
                    fraction = (stats[0].toDouble() / totalScannedBytes.toDouble()).toFloat().coerceIn(0f, 1f),
                )
            }
            .sortedByDescending { it.totalBytes }

        val sortedLargeFiles = largeFiles
            .sortedByDescending { it.sizeBytes }
            .take(150)

        val sortedApkFiles = apkFiles
            .sortedByDescending { it.sizeBytes }
            .take(150)

        val duplicateGroups = findDuplicateGroups(
            multiBySize = multiBySize,
            emitProgress = { msg, force -> emitProgressThrottled(msg, force) },
        )

        StorageAnalysisSnapshot(
            rootPath = normalizedRoot,
            isScanning = false,
            scanProgressMessage = "",
            totalScannedBytes = totalScannedBytes,
            folderBreakdown = folderNodes,
            duplicateGroups = duplicateGroups,
            largeFiles = sortedLargeFiles,
            apkFiles = sortedApkFiles,
            emptyFolders = emptyFolders,
            categorySizes = categoryTotals,
        )
    }

    suspend fun analyzeDuplicatesOnly(
        rootPath: String,
        includeHidden: Boolean = false,
        onProgress: (String) -> Unit = {},
    ): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        if (!root.exists() || !root.isDirectory) return@withContext emptyList()
        val normalizedRoot = root.absolutePath.trimEnd('/').ifEmpty { "/" }
        val excludedPrefixes = if (normalizedRoot == "/") {
            emptyList()
        } else {
            listOf("$normalizedRoot/Android/data", "$normalizedRoot/Android/obb")
        }

        val firstBySize = HashMap<Long, DupCandidate>(2048)
        val multiBySize = HashMap<Long, MutableList<DupCandidate>>(256)
        var lastEmitAt = 0L

        fun emitThrottled(msg: String, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (force || now - lastEmitAt >= PROGRESS_INTERVAL_MS) {
                lastEmitAt = now
                onProgress(msg)
            }
        }

        val outChannel = Channel<List<ScannedTreeDirBlock>>(Channel.BUFFERED)
        coroutineScope {
            val scanJob = launch(Dispatchers.IO) {
                try {
                    NativeCore.scanTreeToChannel(
                        rootPath = normalizedRoot,
                        includeHidden = includeHidden,
                        skipAndroidDir = false,
                        excludedPrefixes = excludedPrefixes,
                        knownDirMtimes = emptyMap(),
                        outChannel = outChannel,
                        workerThreads = 2,
                    )
                } finally {
                    outChannel.close()
                }
            }

            for (blocks in outChannel) {
                coroutineContext.ensureActive()
                for (block in blocks) {
                    emitThrottled(block.parentPath.substringAfterLast('/').ifBlank { block.parentPath })
                    for (entry in block.entries) {
                        if (entry.isDirectory || (!includeHidden && entry.isHidden)) continue
                        val size = entry.sizeBytes
                        if (size < MIN_DUPLICATE_BYTES) continue
                        val candidate = DupCandidate(
                            parentPath = block.parentPath,
                            name = entry.name,
                            sizeBytes = size,
                            modifiedAtMillis = entry.modifiedAtMillis,
                        )
                        val existingList = multiBySize[size]
                        if (existingList != null) {
                            existingList.add(candidate)
                        } else {
                            val first = firstBySize.put(size, candidate)
                            if (first != null) {
                                firstBySize.remove(size)
                                multiBySize[size] = ArrayList<DupCandidate>(4).apply {
                                    add(first)
                                    add(candidate)
                                }
                            }
                        }
                    }
                }
                yield()
            }
            scanJob.join()
        }
        firstBySize.clear()
        findDuplicateGroups(multiBySize) { msg, force -> emitThrottled(msg, force) }
    }

    private suspend fun findDuplicateGroups(
        multiBySize: Map<Long, MutableList<DupCandidate>>,
        emitProgress: (String, Boolean) -> Unit,
    ): List<DuplicateGroup> {
        val sizeGroups = multiBySize.values
            .asSequence()
            .filter { it.size >= 2 }
            .sortedByDescending { group -> (group.size - 1L) * group[0].sizeBytes }
            .take(MAX_DUPLICATE_SIZE_GROUPS)
            .toList()

        emitProgress("Duplicates", true)

        val duplicateGroups = ArrayList<DuplicateGroup>()
        val totalSizeGroups = sizeGroups.size
        for ((groupIndex, sameSize) in sizeGroups.withIndex()) {
            coroutineContext.ensureActive()
            if (groupIndex > 0) {
                emitProgress("Duplicates (${groupIndex}/$totalSizeGroups)", false)
            }

            val headTailBuckets = HashMap<Long, MutableList<DupCandidate>>()
            for (cand in sameSize) {
                coroutineContext.ensureActive()
                val h = NativeCore.headTailHash64(cand.fullPath(), 16 * 1024L)
                if (h != 0L) {
                    headTailBuckets.getOrPut(h) { ArrayList(2) }.add(cand)
                }
            }

            for ((headTailHash, candidateGroup) in headTailBuckets) {
                if (candidateGroup.size < 2) continue
                coroutineContext.ensureActive()
                val fileSize = candidateGroup[0].sizeBytes

                if (fileSize <= FULL_HEAD_TAIL_COVER_BYTES) {
                    duplicateGroups.add(
                        DuplicateGroup(
                            hashHex = headTailHash.toULong().toString(16).padStart(16, '0'),
                            fileSize = fileSize,
                            entries = candidateGroup.map { it.toFileEntry() }.sortedByDescending { it.modifiedAtMillis },
                        )
                    )
                } else {
                    val contentBuckets = HashMap<Long, MutableList<DupCandidate>>()
                    val maxBytes = if (fileSize <= MAX_FAST_HASH_BYTES) -1L else MAX_FAST_HASH_BYTES
                    for (cand in candidateGroup) {
                        coroutineContext.ensureActive()
                        val fastHash = NativeCore.fastHash64(cand.fullPath(), maxBytes)
                        if (fastHash != 0L) {
                            val combinedHash = fastHash xor (headTailHash * 1099511628211L)
                            contentBuckets.getOrPut(combinedHash) { ArrayList(2) }.add(cand)
                        }
                        yield()
                    }
                    for ((combinedHash, dupCandidates) in contentBuckets) {
                        if (dupCandidates.size >= 2) {
                            duplicateGroups.add(
                                DuplicateGroup(
                                    hashHex = combinedHash.toULong().toString(16).padStart(16, '0'),
                                    fileSize = fileSize,
                                    entries = dupCandidates.map { it.toFileEntry() }.sortedByDescending { it.modifiedAtMillis },
                                )
                            )
                        }
                    }
                }
            }
            yield()
        }
        return duplicateGroups.sortedByDescending { it.wastedBytes }.take(120)
    }
}
