package com.nexo.filemanager.benchmark

import com.nexo.filemanager.core.archive.ArchiveTreeIndexer
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.ArchiveEntry
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.system.measureNanoTime

class ArchiveAndIndexBaselineBenchmarkTest {

    private data class LegacyNode(
        val name: String,
        val entryPath: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val sourceEntry: ArchiveEntry?,
    )

    private fun legacyBuildChildren(allEntries: List<ArchiveEntry>, subPath: String): List<LegacyNode> {
        val cleanPrefix = subPath.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        val folderMap = LinkedHashMap<String, LegacyNode>()
        val files = ArrayList<LegacyNode>()
        for (entry in allEntries) {
            val normPath = entry.path.replace('\\', '/').trimStart('/')
            if (normPath.isEmpty()) continue
            if (cleanPrefix.isNotEmpty() && !normPath.startsWith(cleanPrefix)) continue
            val remainder = normPath.removePrefix(cleanPrefix).trimEnd('/')
            if (remainder.isEmpty()) continue
            val slashIdx = remainder.indexOf('/')
            if (slashIdx >= 0 || entry.isDirectory) {
                val childFolderName = if (slashIdx >= 0) remainder.substring(0, slashIdx) else remainder
                val childFolderPath = "$cleanPrefix$childFolderName/"
                if (!folderMap.containsKey(childFolderName)) {
                    folderMap[childFolderName] = LegacyNode(
                        name = childFolderName,
                        entryPath = childFolderPath,
                        isDirectory = true,
                        sizeBytes = 0L,
                        sourceEntry = if (slashIdx < 0 && entry.isDirectory) entry else null,
                    )
                }
            } else {
                files.add(
                    LegacyNode(
                        name = remainder,
                        entryPath = normPath,
                        isDirectory = false,
                        sizeBytes = entry.sizeBytes,
                        sourceEntry = entry,
                    )
                )
            }
        }
        return folderMap.values.sortedBy { it.name.lowercase(Locale.ROOT) } +
            files.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    private fun legacyCollectAllFolders(allEntries: List<ArchiveEntry>): List<String> {
        val set = sortedSetOf<String>()
        for (entry in allEntries) {
            val norm = entry.path.replace('\\', '/').trim('/')
            if (norm.isEmpty()) continue
            val parts = norm.split('/')
            val folderLimit = if (entry.isDirectory) parts.size else (parts.size - 1)
            val acc = StringBuilder()
            for (i in 0 until folderLimit) {
                if (i > 0) acc.append('/')
                acc.append(parts[i])
                set.add(acc.toString())
            }
        }
        return set.toList()
    }

    private fun generate10kArchiveEntries(): List<ArchiveEntry> {
        val folders = 200
        return List(10_000) { idx ->
            val top = "module_${(idx % 10).toString().padStart(2, '0')}"
            val sub = "pkg_${(idx % folders).toString().padStart(3, '0')}"
            val name = "item_${idx.toString().padStart(5, '0')}.dat"
            ArchiveEntry(
                name = name,
                path = "$top/$sub/$name",
                sizeBytes = ((idx % 2048) + 1) * 512L,
                compressedSizeBytes = ((idx % 1024) + 1) * 256L,
                modifiedAtMillis = 1765238400000L,
                isDirectory = false,
            )
        }
    }

    @Test
    fun compareArchive10kBeforeAndAfterOptimization() {
        val entries = generate10kArchiveEntries()
        val navPaths = listOf(
            "",
            "module_00",
            "module_00/pkg_000",
            "module_01",
            "module_01/pkg_011",
            "module_02/pkg_022",
            "module_05",
            "module_05/pkg_055",
            "module_09/pkg_199",
            "",
        )

        val coldLegacyFoldersNs = measureNanoTime {
            val all = legacyCollectAllFolders(entries)
            assertTrue(all.isNotEmpty())
        }
        val coldLegacyNavNs = measureNanoTime {
            for (p in navPaths) {
                val nodes = legacyBuildChildren(entries, p)
                nodes.forEach { if (!it.isDirectory) ByteSizeFormatter.format(it.sizeBytes) }
            }
        }
        val warmLegacySamples = (0 until 7).map {
            measureNanoTime {
                for (p in navPaths) {
                    val nodes = legacyBuildChildren(entries, p)
                    nodes.forEach { if (!it.isDirectory) ByteSizeFormatter.format(it.sizeBytes) }
                }
            } / 1_000_000.0
        }.sorted()
        val warmLegacyMedianMs = warmLegacySamples[warmLegacySamples.size / 2]

        // Optimized path: pre-index once off UI thread, then O(1) lookup & already formatted sizeLabel
        val listing = ArchiveTreeIndexer.build("/bench/10k.zip", entries)
        val coldBuildNs = measureNanoTime {
            val l = ArchiveTreeIndexer.build("/bench/10k.zip", entries)
            assertTrue(l.allFolders.isNotEmpty())
        }
        val coldIndexedNavNs = measureNanoTime {
            for (p in navPaths) {
                val nodes = listing.childrenOf(p)
                nodes.forEach { it.sizeLabel }
            }
        }
        val warmIndexedSamples = (0 until 7).map {
            measureNanoTime {
                for (p in navPaths) {
                    val nodes = listing.childrenOf(p)
                    nodes.forEach { it.sizeLabel }
                }
            } / 1_000_000.0
        }.sorted()
        val warmIndexedMedianMs = warmIndexedSamples[warmIndexedSamples.size / 2]

        println(
            "ARCHIVE_10K_BEFORE: coldFoldersMs=${"%.3f".format(coldLegacyFoldersNs / 1_000_000.0)}, " +
                "cold10NavsMs=${"%.3f".format(coldLegacyNavNs / 1_000_000.0)}, " +
                "warmMedian10NavsMs=${"%.3f".format(warmLegacyMedianMs)}"
        )
        println(
            "ARCHIVE_10K_AFTER: bgIndexBuildMs=${"%.3f".format(coldBuildNs / 1_000_000.0)}, " +
                "cold10NavsMs=${"%.3f".format(coldIndexedNavNs / 1_000_000.0)}, " +
                "warmMedian10NavsMs=${"%.3f".format(warmIndexedMedianMs)}"
        )
        assertTrue(warmIndexedMedianMs < warmLegacyMedianMs)
    }
}
