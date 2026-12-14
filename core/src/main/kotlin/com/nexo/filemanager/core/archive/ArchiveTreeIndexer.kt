package com.nexo.filemanager.core.archive

import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.ArchiveEntry
import java.util.Locale

data class ArchiveDisplayNode(
    val name: String,
    val entryPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val sizeLabel: String,
    val sourceEntry: ArchiveEntry?,
)

data class ArchiveListing(
    val archivePath: String,
    val totalEntryCount: Int,
    val childrenByFolder: Map<String, List<ArchiveDisplayNode>>,
    val allFolders: List<String>,
) {
    fun childrenOf(subPath: String): List<ArchiveDisplayNode> {
        val clean = subPath.trim('/')
        return childrenByFolder[clean].orEmpty()
    }
}

/**
 * Pure-Kotlin single-pass O(N) archive tree indexer.
 * Precomputes folder buckets, sorted nodes, formatted file sizes, and folder list
 * off the UI thread so archive folder navigation is an O(1) map lookup.
 */
object ArchiveTreeIndexer {

    fun build(
        archivePath: String,
        entries: List<ArchiveEntry>,
        locale: Locale = Locale.US,
    ): ArchiveListing {
        if (entries.isEmpty()) {
            return ArchiveListing(
                archivePath = archivePath,
                totalEntryCount = 0,
                childrenByFolder = emptyMap(),
                allFolders = emptyList(),
            )
        }

        val folderBuckets = HashMap<String, MutableMap<String, ArchiveDisplayNode>>()
        val fileBuckets = HashMap<String, MutableList<ArchiveDisplayNode>>()
        val allFolderSet = HashSet<String>()

        for (entry in entries) {
            val sanitized = sanitizeRelativePath(entry.path) ?: continue
            val isExplicitDir = entry.isDirectory || entry.path.endsWith("/") || entry.path.endsWith("\\")
            val segments = sanitized.split('/')
            if (segments.isEmpty()) continue

            val dirCount = if (isExplicitDir) segments.size else segments.size - 1
            var currentParent = ""

            for (i in 0 until dirCount) {
                val seg = segments[i]
                val nextPath = if (currentParent.isEmpty()) seg else "$currentParent/$seg"
                allFolderSet.add(nextPath)
                val parentFolders = folderBuckets.getOrPut(currentParent) { LinkedHashMap() }
                if (!parentFolders.containsKey(seg)) {
                    val isLeafExplicitDir = isExplicitDir && i == segments.lastIndex
                    parentFolders[seg] = ArchiveDisplayNode(
                        name = seg,
                        entryPath = "$nextPath/",
                        isDirectory = true,
                        sizeBytes = 0L,
                        sizeLabel = "",
                        sourceEntry = if (isLeafExplicitDir) entry else null,
                    )
                }
                currentParent = nextPath
            }

            if (!isExplicitDir) {
                val fileName = segments.last()
                val files = fileBuckets.getOrPut(currentParent) { ArrayList() }
                files.add(
                    ArchiveDisplayNode(
                        name = fileName,
                        entryPath = sanitized,
                        isDirectory = false,
                        sizeBytes = entry.sizeBytes,
                        sizeLabel = ByteSizeFormatter.format(entry.sizeBytes, locale),
                        sourceEntry = entry,
                    )
                )
            }
        }

        val allKeys = HashSet<String>(folderBuckets.size + fileBuckets.size + 1).apply {
            add("")
            addAll(folderBuckets.keys)
            addAll(fileBuckets.keys)
        }

        val childrenByFolder = HashMap<String, List<ArchiveDisplayNode>>(allKeys.size)
        for (folderKey in allKeys) {
            val dirs = folderBuckets[folderKey]?.values?.sortedBy { it.name.lowercase(Locale.ROOT) }.orEmpty()
            val files = fileBuckets[folderKey]?.sortedBy { it.name.lowercase(Locale.ROOT) }.orEmpty()
            childrenByFolder[folderKey] = ArrayList<ArchiveDisplayNode>(dirs.size + files.size).apply {
                addAll(dirs)
                addAll(files)
            }
        }

        val sortedAllFolders = allFolderSet.sorted()
        return ArchiveListing(
            archivePath = archivePath,
            totalEntryCount = entries.size,
            childrenByFolder = childrenByFolder,
            allFolders = sortedAllFolders,
        )
    }

    internal fun sanitizeRelativePath(raw: String): String? {
        val norm = raw.replace('\\', '/').trim('/')
        if (norm.isEmpty()) return null
        val parts = norm.split('/')
        for (p in parts) {
            if (p.isEmpty() || p == "." || p == "..") return null
        }
        return norm
    }
}
