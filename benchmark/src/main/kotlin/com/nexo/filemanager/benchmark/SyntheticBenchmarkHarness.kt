package com.nexo.filemanager.benchmark

import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.index.NexoIndexDatabase
import kotlin.system.measureNanoTime

data class BenchmarkReport(
    val entryCount: Int,
    val insertBatchDurationMs: Double,
    val open100kFolderFirstPageMs: Double,
    val ftsSearchQueryMs: Double,
)

/**
 * Generates deterministic synthetic file datasets (e.g. 100,000 entries) and measures
 * SQLite FTS5 indexing, paginated directory open latency, and search query latency.
 */
object SyntheticBenchmarkHarness {

    fun generateSyntheticEntries(
        count: Int,
        parentPath: String = "/storage/emulated/0/MassiveBench",
    ): List<FileEntry> {
        val extensions = arrayOf("pdf", "jpg", "mp4", "kt", "zip", "mp3", "apk", "txt")
        val now = 1765238400000L
        return List(count) { idx ->
            val ext = extensions[idx % extensions.size]
            val name = "project_asset_${idx.toString().padStart(6, '0')}.$ext"
            FileEntry(
                volumeId = "internal",
                parentPath = parentPath,
                name = name,
                path = "$parentPath/$name",
                extension = ext,
                sizeBytes = ((idx % 4096) + 1) * 1024L,
                modifiedAtMillis = now - (idx * 1000L),
                isDirectory = false,
                isHidden = false,
                category = FileClassifier.classify(ext, false),
                mimeType = FileClassifier.guessMimeType(ext, false),
            )
        }
    }

    suspend fun runInMemoryBenchmark(
        db: NexoIndexDatabase,
        entryCount: Int = 10_000,
    ): BenchmarkReport {
        val parentPath = "/storage/emulated/0/MassiveBench"
        val entries = generateSyntheticEntries(entryCount, parentPath)

        val insertNs = measureNanoTime {
            db.beginBulkIndex()
            try {
                entries.chunked(5_000).forEach { chunk ->
                    db.upsertEntriesBatch(chunk)
                }
            } finally {
                db.endBulkIndex(rebuildFts = true)
            }
        }

        val openNs = measureNanoTime {
            db.queryDirectoryPaginated(
                parentPath = parentPath,
                sortSpec = SortSpec(),
                showHidden = false,
                limit = 100,
                offset = 0,
            )
        }

        val parsed = SearchQueryParser.parse("asset_005 ext:pdf")
        val searchNs = measureNanoTime {
            db.searchEntries(
                parsed = parsed,
                scope = SearchScope.ALL_DEVICE,
                currentFolderPath = parentPath,
                limit = 100,
            )
        }

        return BenchmarkReport(
            entryCount = entryCount,
            insertBatchDurationMs = insertNs / 1_000_000.0,
            open100kFolderFirstPageMs = openNs / 1_000_000.0,
            ftsSearchQueryMs = searchNs / 1_000_000.0,
        )
    }
}
