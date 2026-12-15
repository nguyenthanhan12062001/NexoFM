package com.nexo.filemanager.benchmark

import com.nexo.filemanager.core.archive.ArchiveTreeIndexer
import com.nexo.filemanager.core.diagnostics.BenchmarkPreset
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.nativecore.NativeCore
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.ceil
import kotlin.system.measureNanoTime

data class BenchmarkReport(
    val entryCount: Int,
    val insertBatchDurationMs: Double,
    val open100kFolderFirstPageMs: Double,
    val ftsSearchQueryMs: Double,
)

data class ComprehensiveBenchmarkReport(
    val preset: BenchmarkPreset,
    val archiveEntriesCount: Int,
    val archiveBgIndexMs: Double,
    val archiveColdLookup10NavsMs: Double,
    val archiveWarmMedian10NavsMs: Double,
    val archiveWarmP9510NavsMs: Double,
    val archiveMemoryMb: Double,
    val dbEntriesCount: Int,
    val dbInsertMs: Double,
    val dbOpenFirstPageMs: Double,
    val dbDeepPaginationOffset: Int,
    val dbDeepPaginationOffsetMs: Double,
    val dbSortSwitchMs: Double,
    val dbFtsSearchMs: Double,
    val dbFootprintMb: Double,
    val batchTrash2kSingleTxMs: Double,
    val singleRowTrash2kMs: Double,
    val fuzzyFallback20kMs: Double,
    val xxh64ThroughputMbPerSec: Double,
    val quickLookTtffMs: Double,
    val heapDeltaMb: Double,
)

/**
 * Generates deterministic synthetic file datasets (10,000 Quick / 100,000 Stress entries) and
 * measures Archive Tree O(1) indexing, SQLite FTS5 indexing, deep offset pagination, sort switches,
 * batch vs single-row trash inserts, 20k fuzzy subsequence ranking, fastHash64 throughput, and Quick Look TTFF.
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

    fun generateArchiveEntries(count: Int): List<ArchiveEntry> {
        val folderBuckets = if (count >= 100_000) 1_000 else 200
        val now = 1765238400000L
        return List(count) { idx ->
            val folderIdx = idx % folderBuckets
            val folderPath = "pkg/module_${folderIdx / 20}/sub_$folderIdx"
            val name = "item_${idx.toString().padStart(6, '0')}.png"
            ArchiveEntry(
                name = name,
                path = "$folderPath/$name",
                sizeBytes = ((idx % 2048) + 1) * 512L,
                compressedSizeBytes = ((idx % 2048) + 1) * 256L,
                modifiedAtMillis = now,
                isDirectory = false,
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

    suspend fun runComprehensiveSuite(
        db: NexoIndexDatabase,
        dbFile: File?,
        workDir: File,
        preset: BenchmarkPreset,
    ): ComprehensiveBenchmarkReport {
        val rt = Runtime.getRuntime()
        val heapStartUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)

        val entryCount = if (preset == BenchmarkPreset.STRESS_100K) 100_000 else 10_000
        val deepOffset = if (preset == BenchmarkPreset.STRESS_100K) 50_000 else 5_000
        val hashPayloadBytes = if (preset == BenchmarkPreset.STRESS_100K) 16 * 1024 * 1024 else 8 * 1024 * 1024

        // 1. Archive Tree Indexing + Cold / Warm p50 & p95 + Heap delta
        val archiveEntries = generateArchiveEntries(entryCount)
        val folderBuckets = if (entryCount >= 100_000) 1_000 else 200
        val navFolders = listOf(
            "",
            "pkg",
            "pkg/module_0",
            "pkg/module_0/sub_0",
            "pkg/module_1",
            "pkg/module_1/sub_25",
            "pkg/module_4",
            "pkg/module_4/sub_88",
            "pkg/module_${(folderBuckets - 1) / 20}",
            "pkg/module_${(folderBuckets - 1) / 20}/sub_${folderBuckets - 1}",
        )

        val heapBeforeArchive = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        var listing = ArchiveTreeIndexer.build("/bench/sample.zip", emptyList())
        val archiveBgNs = measureNanoTime {
            listing = ArchiveTreeIndexer.build("/bench/sample.zip", archiveEntries)
        }
        val heapAfterArchive = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        val archiveMemMb = ((heapAfterArchive - heapBeforeArchive).coerceAtLeast(0L)) / (1024.0 * 1024.0)

        val archiveColdNs = measureNanoTime {
            for (sub in navFolders) {
                listing.childrenOf(sub)
            }
        }
        val warmSamplesMs = DoubleArray(9) {
            measureNanoTime {
                for (sub in navFolders) {
                    listing.childrenOf(sub)
                }
            } / 1_000_000.0
        }.sortedArray()
        val archiveWarmP50Ms = warmSamplesMs[warmSamplesMs.size / 2]
        val p95Index = (ceil(warmSamplesMs.size * 0.95).toInt() - 1).coerceIn(0, warmSamplesMs.lastIndex)
        val archiveWarmP95Ms = warmSamplesMs[p95Index]

        // 2. SQLite Batch Index + Paginated Open + Deep Offset + Sort Switch + FTS5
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
        val openFirstNs = measureNanoTime {
            db.queryDirectoryPaginated(
                parentPath = parentPath,
                sortSpec = SortSpec(),
                showHidden = false,
                limit = 100,
                offset = 0,
            )
        }
        val deepOffsetNs = measureNanoTime {
            db.queryDirectoryPaginated(
                parentPath = parentPath,
                sortSpec = SortSpec(),
                showHidden = false,
                limit = 100,
                offset = deepOffset,
            )
        }
        val sortSwitchNs = measureNanoTime {
            db.queryDirectoryPaginated(
                parentPath = parentPath,
                sortSpec = SortSpec(SortField.SIZE, SortDirection.DESC),
                showHidden = false,
                limit = 100,
                offset = 0,
            )
            db.queryDirectoryPaginated(
                parentPath = parentPath,
                sortSpec = SortSpec(SortField.MODIFIED, SortDirection.DESC),
                showHidden = false,
                limit = 100,
                offset = 0,
            )
            db.queryDirectoryPaginated(
                parentPath = parentPath,
                sortSpec = SortSpec(SortField.NAME, SortDirection.ASC),
                showHidden = false,
                limit = 100,
                offset = 0,
            )
        }
        val parsed = SearchQueryParser.parse("asset_005 ext:pdf")
        val ftsNs = measureNanoTime {
            db.searchEntries(
                parsed = parsed,
                scope = SearchScope.ALL_DEVICE,
                currentFolderPath = parentPath,
                limit = 100,
            )
        }

        // 3. Batch Trash (2,000 rows single TX) vs Single-Row Loop (2,000 TXs)
        val trashRows = List(2_000) { idx ->
            NexoIndexDatabase.TrashInsertRow(
                originalPath = "$parentPath/trash_src_$idx.tmp",
                trashPath = "/storage/emulated/0/.NexoTrash/trash_$idx.tmp",
                name = "trash_$idx.tmp",
                size = (idx + 1) * 256L,
                isDir = false,
                deletedAtMillis = 1765238400000L + idx,
            )
        }
        val batchTrashNs = measureNanoTime {
            db.insertTrashEntries(trashRows)
        }
        db.clearAllTrash()
        val singleTrashNs = measureNanoTime {
            for (row in trashRows) {
                db.insertTrashEntry(
                    originalPath = row.originalPath,
                    trashPath = row.trashPath,
                    name = row.name,
                    size = row.size,
                    isDir = row.isDir,
                )
            }
        }
        db.clearAllTrash()

        // 4. Fuzzy Fallback 20k Candidate Scoring
        val fuzzyParsed = SearchQueryParser.parse("prjct_asst")
        val fuzzyNs = measureNanoTime {
            val candidates = db.queryFuzzyCandidates(
                parsed = fuzzyParsed,
                scope = SearchScope.ALL_DEVICE,
                currentFolderPath = parentPath,
                limit = 20_000,
            )
            candidates.asSequence()
                .mapNotNull { cand ->
                    SearchQueryParser.fuzzySubsequenceScore(cand.name, fuzzyParsed.textTerms)?.let { cand to it }
                }
                .sortedByDescending { it.second }
                .take(100)
                .toList()
        }

        // 5. Hashing Throughput (NativeCore.fastHash64) + Quick Look Text TTFF
        workDir.mkdirs()
        val hashFile = File(workDir, "bench_hash_${System.nanoTime()}.bin")
        val qlFile = File(workDir, "bench_quicklook_${System.nanoTime()}.md")
        val throughputMbPerSec: Double
        val quickLookTtffMs: Double
        try {
            RandomAccessFile(hashFile, "rw").use { raf ->
                val chunk = ByteArray(64 * 1024) { (it and 0xFF).toByte() }
                var written = 0
                while (written < hashPayloadBytes) {
                    val toWrite = minOf(chunk.size, hashPayloadBytes - written)
                    raf.write(chunk, 0, toWrite)
                    written += toWrite
                }
            }
            val hashNs = measureNanoTime {
                NativeCore.fastHash64(hashFile.absolutePath, -1L)
            }
            val secs = (hashNs / 1_000_000_000.0).coerceAtLeast(1e-6)
            throughputMbPerSec = (hashPayloadBytes / (1024.0 * 1024.0)) / secs

            val textSample = buildString(128 * 1024) {
                repeat(2048) { idx ->
                    append("# Quick Look Benchmark Line ").append(idx).append(" — UTF-8 preview sample\n")
                }
            }
            qlFile.writeText(textSample, Charsets.UTF_8)
            val qlNs = measureNanoTime {
                val buf = ByteArray(128 * 1024)
                val read = qlFile.inputStream().use { input ->
                    var total = 0
                    while (total < buf.size) {
                        val r = input.read(buf, total, buf.size - total)
                        if (r <= 0) break
                        total += r
                    }
                    total
                }
                String(buf, 0, read, Charsets.UTF_8)
            }
            quickLookTtffMs = qlNs / 1_000_000.0
        } finally {
            hashFile.delete()
            qlFile.delete()
        }

        // Measure compacted SQLite footprint on disk
        db.compactDatabase(forceVacuum = false)
        val dbBytes = if (dbFile != null && dbFile.exists()) {
            dbFile.length() +
                File("${dbFile.absolutePath}-wal").takeIf { it.exists() }?.length().let { it ?: 0L } +
                File("${dbFile.absolutePath}-shm").takeIf { it.exists() }?.length().let { it ?: 0L }
        } else {
            0L
        }
        val dbFootprintMb = dbBytes / (1024.0 * 1024.0)

        val heapEndUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        val heapDeltaMb = ((heapEndUsed - heapStartUsed).coerceAtLeast(0L)) / (1024.0 * 1024.0)

        return ComprehensiveBenchmarkReport(
            preset = preset,
            archiveEntriesCount = entryCount,
            archiveBgIndexMs = archiveBgNs / 1_000_000.0,
            archiveColdLookup10NavsMs = archiveColdNs / 1_000_000.0,
            archiveWarmMedian10NavsMs = archiveWarmP50Ms,
            archiveWarmP9510NavsMs = archiveWarmP95Ms,
            archiveMemoryMb = archiveMemMb,
            dbEntriesCount = entryCount,
            dbInsertMs = insertNs / 1_000_000.0,
            dbOpenFirstPageMs = openFirstNs / 1_000_000.0,
            dbDeepPaginationOffset = deepOffset,
            dbDeepPaginationOffsetMs = deepOffsetNs / 1_000_000.0,
            dbSortSwitchMs = sortSwitchNs / 1_000_000.0,
            dbFtsSearchMs = ftsNs / 1_000_000.0,
            dbFootprintMb = dbFootprintMb,
            batchTrash2kSingleTxMs = batchTrashNs / 1_000_000.0,
            singleRowTrash2kMs = singleTrashNs / 1_000_000.0,
            fuzzyFallback20kMs = fuzzyNs / 1_000_000.0,
            xxh64ThroughputMbPerSec = throughputMbPerSec,
            quickLookTtffMs = quickLookTtffMs,
            heapDeltaMb = heapDeltaMb,
        )
    }
}
