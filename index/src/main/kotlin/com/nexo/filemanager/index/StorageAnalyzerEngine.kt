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
import java.io.File
import java.nio.file.Files
import kotlin.coroutines.coroutineContext

class StorageAnalyzerEngine {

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

        val immediateChildren = root.listFiles().orEmpty()
        val allRegularFiles = ArrayList<FileEntry>(4096)
        val categoryTotals = mutableMapOf<FileCategory, Long>()
        val emptyFolders = ArrayList<String>()

        // Map from top-level child absolutePath -> [bytes, fileCount, dirCount]
        val topLevelStats = mutableMapOf<String, LongArray>()
        for (child in immediateChildren) {
            if (!includeHidden && child.name.startsWith(".")) continue
            if (Files.isSymbolicLink(child.toPath())) continue
            if (child.isDirectory) {
                topLevelStats[child.absolutePath] = longArrayOf(0L, 0L, 0L)
            }
        }

        val outChannel = Channel<List<ScannedTreeDirBlock>>(Channel.BUFFERED)
        val scanJob = coroutineScope {
            launch(Dispatchers.IO) {
                NativeCore.scanTreeToChannel(
                    rootPath = rootPath,
                    includeHidden = includeHidden,
                    skipAndroidDir = false,
                    excludedPrefixes = emptyList(),
                    knownDirMtimes = emptyMap(),
                    outChannel = outChannel,
                    workerThreads = 4,
                )
                outChannel.close()
            }
        }

        for (blocks in outChannel) {
            coroutineContext.ensureActive()
            for (block in blocks) {
                val parentPath = block.parentPath
                onProgress(File(parentPath).name.ifBlank { parentPath })

                var visibleCount = 0
                for (entry in block.entries) {
                    if (!includeHidden && entry.isHidden) continue
                    visibleCount++
                    if (entry.isDirectory) {
                        for ((topPath, stats) in topLevelStats) {
                            if (parentPath == topPath || parentPath.startsWith("$topPath/")) {
                                stats[2]++ // dir count
                            }
                        }
                    } else {
                        val fullPath = "$parentPath${if (parentPath.endsWith("/")) "" else "/"}${entry.name}"
                        val ext = FileClassifier.extractExtension(entry.name, false)
                        val (cat, mime) = FileClassifier.classifyAndMimeNormalized(ext, false)
                        val fileEntry = FileEntry(
                            volumeId = "internal",
                            parentPath = parentPath,
                            name = entry.name,
                            path = fullPath,
                            extension = ext,
                            sizeBytes = entry.sizeBytes,
                            modifiedAtMillis = entry.modifiedAtMillis,
                            isDirectory = false,
                            isHidden = entry.isHidden,
                            category = cat,
                            mimeType = mime,
                        )
                        allRegularFiles.add(fileEntry)
                        categoryTotals[cat] = (categoryTotals[cat] ?: 0L) + entry.sizeBytes

                        for ((topPath, stats) in topLevelStats) {
                            if (parentPath == topPath || parentPath.startsWith("$topPath/")) {
                                stats[0] += entry.sizeBytes
                                stats[1]++ // file count
                            }
                        }
                    }
                }
                if (visibleCount == 0 && emptyFolders.size < 200 && parentPath != rootPath) {
                    emptyFolders.add(parentPath)
                }
            }
        }
        scanJob.join()

        val totalScannedBytes = topLevelStats.values.sumOf { it[0] }.coerceAtLeast(1L)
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

        val largeFiles = allRegularFiles
            .filter { it.sizeBytes >= largeFileThresholdBytes }
            .sortedByDescending { it.sizeBytes }
            .take(150)

        val apkFiles = allRegularFiles
            .filter { it.category == FileCategory.APK || it.extension.equals("apk", ignoreCase = true) }
            .sortedByDescending { it.sizeBytes }
            .take(150)

        onProgress("Duplicates")
        val sizeGroups = allRegularFiles
            .filter { it.sizeBytes >= 1024L }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size >= 2 }

        val duplicateGroups = ArrayList<DuplicateGroup>()
        for (sameSize in sizeGroups) {
            coroutineContext.ensureActive()
            val headTailBuckets = sameSize.groupBy { entry ->
                NativeCore.headTailHash64(entry.path, 16 * 1024L)
            }.values.filter { it.size >= 2 }

            for (candidateGroup in headTailBuckets) {
                coroutineContext.ensureActive()
                val fullHashBuckets = candidateGroup.groupBy { entry ->
                    val maxBytes = if (entry.sizeBytes <= 64L * 1024L * 1024L) -1L else 64L * 1024L * 1024L
                    NativeCore.fastHash64(entry.path, maxBytes)
                }.filterValues { it.size >= 2 }

                for ((hashVal, dupEntries) in fullHashBuckets) {
                    if (hashVal != 0L) {
                        duplicateGroups.add(
                            DuplicateGroup(
                                hashHex = hashVal.toULong().toString(16).padStart(16, '0'),
                                fileSize = dupEntries.first().sizeBytes,
                                entries = dupEntries.sortedByDescending { it.modifiedAtMillis },
                            )
                        )
                    }
                }
            }
        }

        StorageAnalysisSnapshot(
            rootPath = rootPath,
            isScanning = false,
            scanProgressMessage = "",
            totalScannedBytes = totalScannedBytes,
            folderBreakdown = folderNodes,
            duplicateGroups = duplicateGroups.sortedByDescending { it.wastedBytes }.take(120),
            largeFiles = largeFiles,
            apkFiles = apkFiles,
            emptyFolders = emptyFolders,
            categorySizes = categoryTotals,
        )
    }
}
