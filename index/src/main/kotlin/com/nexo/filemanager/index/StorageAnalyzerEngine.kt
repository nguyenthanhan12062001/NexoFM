package com.nexo.filemanager.index

import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.DuplicateGroup
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderUsageNode
import com.nexo.filemanager.core.model.StorageAnalysisSnapshot
import com.nexo.filemanager.nativecore.NativeCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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
        val rawFolderStats = ArrayList<Triple<File, Long, Pair<Long, Long>>>()
        val categoryTotals = mutableMapOf<FileCategory, Long>()
        val allRegularFiles = ArrayList<FileEntry>(4096)
        val emptyFolders = ArrayList<String>()

        var rootDirectFilesBytes = 0L

        for (child in immediateChildren) {
            coroutineContext.ensureActive()
            if (!includeHidden && child.name.startsWith(".")) continue
            if (Files.isSymbolicLink(child.toPath())) continue

            if (child.isDirectory) {
                onProgress(child.name)
                val stats = NativeCore.computeRecursiveStats(child.absolutePath, includeHidden)
                rawFolderStats.add(Triple(child, stats.totalBytes, stats.fileCount to stats.dirCount))
            } else if (child.isFile) {
                val len = child.length()
                rootDirectFilesBytes += len
                val entry = toFileEntry(child, len)
                allRegularFiles.add(entry)
                categoryTotals[entry.category] = (categoryTotals[entry.category] ?: 0L) + len
            }
        }

        // Single iterative walk inside immediate folders to collect file metadata, empty dirs, category sizes
        val stack = ArrayDeque<File>()
        for ((dir, _, _) in rawFolderStats) {
            stack.addLast(dir)
        }
        while (stack.isNotEmpty()) {
            coroutineContext.ensureActive()
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue
            var visibleChildCount = 0
            for (c in children) {
                if (!includeHidden && c.name.startsWith(".")) continue
                if (Files.isSymbolicLink(c.toPath())) continue
                visibleChildCount++
                if (c.isDirectory) {
                    stack.addLast(c)
                } else if (c.isFile) {
                    val len = c.length()
                    val entry = toFileEntry(c, len)
                    allRegularFiles.add(entry)
                    categoryTotals[entry.category] = (categoryTotals[entry.category] ?: 0L) + len
                }
            }
            if (visibleChildCount == 0 && emptyFolders.size < 200) {
                emptyFolders.add(dir.absolutePath)
            }
        }

        val totalScannedBytes = (rawFolderStats.sumOf { it.second } + rootDirectFilesBytes).coerceAtLeast(1L)
        val folderNodes = rawFolderStats
            .sortedByDescending { it.second }
            .map { (dir, bytes, counts) ->
                FolderUsageNode(
                    path = dir.absolutePath,
                    name = dir.name,
                    totalBytes = bytes,
                    fileCount = counts.first,
                    dirCount = counts.second,
                    fraction = (bytes.toDouble() / totalScannedBytes.toDouble()).toFloat().coerceIn(0f, 1f),
                )
            }

        val largeFiles = allRegularFiles
            .filter { it.sizeBytes >= largeFileThresholdBytes }
            .sortedByDescending { it.sizeBytes }
            .take(150)

        val apkFiles = allRegularFiles
            .filter { it.category == FileCategory.APK || it.extension.equals("apk", ignoreCase = true) }
            .sortedByDescending { it.sizeBytes }
            .take(150)

        // 2-stage duplicate finder:
        // Stage 1: Exact file size grouping (>= 1 KB)
        // Stage 2: Native C++ head+tail sampling hash -> Stage 3: Full FNV64 verification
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
                    // Cap full hash at 64 MB for instant responsiveness if huge videos collide head/tail, or -1 for <= 64 MB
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

    private fun toFileEntry(file: File, size: Long): FileEntry {
        val name = file.name
        val ext = FileClassifier.extractExtension(name, false)
        val (cat, mime) = FileClassifier.classifyAndMimeNormalized(ext, false)
        return FileEntry(
            volumeId = "internal",
            parentPath = file.parent ?: "/",
            name = name,
            path = file.absolutePath,
            extension = ext,
            sizeBytes = size,
            modifiedAtMillis = file.lastModified(),
            isDirectory = false,
            isHidden = name.startsWith("."),
            category = cat,
            mimeType = mime,
        )
    }
}
