package com.nexo.filemanager.app.coordinators

import android.content.Context
import android.os.Build
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.nexo.filemanager.core.archive.ArchiveTreeIndexer
import com.nexo.filemanager.core.diagnostics.BenchmarkPreset
import com.nexo.filemanager.core.diagnostics.DiagnosticsBenchmarkResult
import com.nexo.filemanager.core.diagnostics.DiagnosticsBenchmarkUiState
import com.nexo.filemanager.core.diagnostics.OpenSourceLicenseItem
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.ceil
import kotlin.system.measureNanoTime

class DiagnosticsAndBenchmarkCoordinator(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val _benchmarkState = MutableStateFlow(DiagnosticsBenchmarkUiState())
    val benchmarkState: StateFlow<DiagnosticsBenchmarkUiState> = _benchmarkState.asStateFlow()

    private val _licenses = MutableStateFlow<List<OpenSourceLicenseItem>>(emptyList())
    val licenses: StateFlow<List<OpenSourceLicenseItem>> = _licenses.asStateFlow()

    fun loadOpenSourceLicenses() {
        if (_licenses.value.isNotEmpty()) return
        scope.launch(Dispatchers.IO) {
            val loaded = runCatching {
                val raw = context.assets.open("open_source_licenses.json").bufferedReader().use { it.readText() }
                val root = JSONObject(raw)
                val libs = root.optJSONArray("libraries") ?: JSONArray()
                buildList(libs.length()) {
                    for (i in 0 until libs.length()) {
                        val obj = libs.optJSONObject(i) ?: continue
                        val coord = obj.optString("coordinate")
                        val name = obj.optString("name").ifBlank { coord.substringBeforeLast(':') }
                        val version = obj.optString("version")
                        val license = obj.optString("license")
                        add(
                            OpenSourceLicenseItem(
                                name = name,
                                coordinate = coord,
                                version = version,
                                license = license,
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
            _licenses.value = loaded
        }
    }

    fun selectPreset(preset: BenchmarkPreset) {
        if (_benchmarkState.value.isRunning) return
        _benchmarkState.update { it.copy(selectedPreset = preset, errorMessage = null) }
    }

    fun runBuiltInBenchmarks(preset: BenchmarkPreset = _benchmarkState.value.selectedPreset) {
        if (_benchmarkState.value.isRunning) return
        scope.launch(Dispatchers.Default) {
            val scaleLabel = if (preset == BenchmarkPreset.STRESS_100K) "100k Stress" else "10k Quick"
            _benchmarkState.value = DiagnosticsBenchmarkUiState(
                isRunning = true,
                selectedPreset = preset,
                progressLabel = "Running $scaleLabel Archive, SQLite FTS5, Trash, Fuzzy & Hash benchmarks...",
            )
            try {
                val rt = Runtime.getRuntime()
                val heapStartUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)

                // 1. Archive Tree Index benchmark (10k vs 100k entries)
                val entryCount = if (preset == BenchmarkPreset.STRESS_100K) 100_000 else 10_000
                val folderBuckets = if (preset == BenchmarkPreset.STRESS_100K) 1_000 else 200
                val deepOffset = if (preset == BenchmarkPreset.STRESS_100K) 50_000 else 5_000
                val hashPayloadBytes = if (preset == BenchmarkPreset.STRESS_100K) 16 * 1024 * 1024 else 8 * 1024 * 1024

                val entries = buildList(entryCount) {
                    val now = 1765238400000L
                    for (i in 0 until entryCount) {
                        val folderIdx = i % folderBuckets
                        val folderPath = "pkg/module_${folderIdx / 20}/sub_$folderIdx"
                        val name = "item_${i.toString().padStart(6, '0')}.png"
                        add(
                            ArchiveEntry(
                                name = name,
                                path = "$folderPath/$name",
                                sizeBytes = ((i % 2048) + 1) * 512L,
                                compressedSizeBytes = ((i % 2048) + 1) * 256L,
                                modifiedAtMillis = now,
                                isDirectory = false,
                            )
                        )
                    }
                }
                val foldersToVisit = listOf(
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
                val bgIndexNs = measureNanoTime {
                    listing = ArchiveTreeIndexer.build("/bench/sample.zip", entries)
                }
                val heapAfterArchive = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
                val archiveMemoryMb = ((heapAfterArchive - heapBeforeArchive).coerceAtLeast(0L)) / (1024.0 * 1024.0)

                val coldLookupNs = measureNanoTime {
                    for (sub in foldersToVisit) {
                        listing.childrenOf(sub)
                    }
                }
                val warmRunsMs = DoubleArray(9) {
                    measureNanoTime {
                        for (sub in foldersToVisit) {
                            listing.childrenOf(sub)
                        }
                    } / 1_000_000.0
                }.sortedArray()
                val warmMedianMs = warmRunsMs[warmRunsMs.size / 2]
                val p95Index = (ceil(warmRunsMs.size * 0.95).toInt() - 1).coerceIn(0, warmRunsMs.lastIndex)
                val warmP95Ms = warmRunsMs[p95Index]

                // 2. Temporary isolated SQLite DB benchmarks (10k vs 100k, never mutates user index)
                val dbMetrics = withContext(Dispatchers.IO) {
                    val tempDbFile = File(context.cacheDir, "nexo_diag_bench_${System.nanoTime()}.db")
                    val tempHashFile = File(context.cacheDir, "nexo_diag_hash_${System.nanoTime()}.bin")
                    val tempQlFile = File(context.cacheDir, "nexo_diag_ql_${System.nanoTime()}.md")
                    val driver: SQLiteDriver = runCatching { BundledSQLiteDriver() }.getOrElse { AndroidSQLiteDriver() }
                    val db = NexoIndexDatabase(dbPath = tempDbFile.absolutePath, driver = driver)
                    try {
                        val parentPath = "/storage/emulated/0/MassiveBench"
                        val now = 1765238400000L
                        val exts = arrayOf("pdf", "jpg", "mp4", "kt", "zip", "mp3", "apk", "txt")
                        val synthetic = List(entryCount) { idx ->
                            val ext = exts[idx % exts.size]
                            val name = "project_asset_${idx.toString().padStart(6, '0')}.$ext"
                            FileEntry(
                                volumeId = "internal",
                                parentPath = parentPath,
                                name = name,
                                path = "$parentPath/$name",
                                extension = ext,
                                sizeBytes = ((idx % 4096) + 1) * 1024L,
                                modifiedAtMillis = now - idx * 1000L,
                                isDirectory = false,
                                isHidden = false,
                                category = FileClassifier.classify(ext, false),
                                mimeType = FileClassifier.guessMimeType(ext, false),
                            )
                        }
                        val insNs = measureNanoTime {
                            db.beginBulkIndex()
                            try {
                                synthetic.chunked(5_000).forEach { chunk -> db.upsertEntriesBatch(chunk) }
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
                        val searchNs = measureNanoTime {
                            db.searchEntries(
                                parsed = parsed,
                                scope = SearchScope.ALL_DEVICE,
                                currentFolderPath = parentPath,
                                limit = 100,
                            )
                        }

                        // Batch Trash 2k vs Single-Row 2k
                        val trashRows = List(2_000) { idx ->
                            NexoIndexDatabase.TrashInsertRow(
                                originalPath = "$parentPath/trash_src_$idx.tmp",
                                trashPath = "/storage/emulated/0/.NexoTrash/trash_$idx.tmp",
                                name = "trash_$idx.tmp",
                                size = (idx + 1) * 256L,
                                isDir = false,
                                deletedAtMillis = now + idx,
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

                        // Fuzzy 20k fallback scoring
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

                        // FastHash64 throughput & Quick Look 128KB TTFF
                        RandomAccessFile(tempHashFile, "rw").use { raf ->
                            val chunk = ByteArray(64 * 1024) { (it and 0xFF).toByte() }
                            var written = 0
                            while (written < hashPayloadBytes) {
                                val toWrite = minOf(chunk.size, hashPayloadBytes - written)
                                raf.write(chunk, 0, toWrite)
                                written += toWrite
                            }
                        }
                        val hashNs = measureNanoTime {
                            NativeCore.fastHash64(tempHashFile.absolutePath, -1L)
                        }
                        val hashThroughputMbPerSec =
                            (hashPayloadBytes / (1024.0 * 1024.0)) / (hashNs / 1_000_000_000.0).coerceAtLeast(1e-6)

                        val qlSample = buildString(128 * 1024) {
                            repeat(2048) { idx ->
                                append("# Quick Look Line ").append(idx).append(" — UTF-8 preview\n")
                            }
                        }
                        tempQlFile.writeText(qlSample, Charsets.UTF_8)
                        val qlNs = measureNanoTime {
                            val buf = ByteArray(128 * 1024)
                            val read = tempQlFile.inputStream().use { input ->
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

                        db.compactDatabase(forceVacuum = false)
                        val totalDbBytes =
                            (if (tempDbFile.exists()) tempDbFile.length() else 0L) +
                                (File("${tempDbFile.absolutePath}-wal").takeIf { it.exists() }?.length() ?: 0L) +
                                (File("${tempDbFile.absolutePath}-shm").takeIf { it.exists() }?.length() ?: 0L)

                        mapOf(
                            "dbInsertMs" to insNs / 1_000_000.0,
                            "dbOpenMs" to openFirstNs / 1_000_000.0,
                            "dbDeepOffsetMs" to deepOffsetNs / 1_000_000.0,
                            "dbSortSwitchMs" to sortSwitchNs / 1_000_000.0,
                            "dbSearchMs" to searchNs / 1_000_000.0,
                            "batchTrashMs" to batchTrashNs / 1_000_000.0,
                            "singleTrashMs" to singleTrashNs / 1_000_000.0,
                            "fuzzy20kMs" to fuzzyNs / 1_000_000.0,
                            "hashMbPerSec" to hashThroughputMbPerSec,
                            "quickLookTtffMs" to qlNs / 1_000_000.0,
                            "dbFootprintMb" to totalDbBytes / (1024.0 * 1024.0),
                        )
                    } finally {
                        runCatching { db.close() }
                        runCatching { tempDbFile.delete() }
                        runCatching { File("${tempDbFile.absolutePath}-wal").delete() }
                        runCatching { File("${tempDbFile.absolutePath}-shm").delete() }
                        runCatching { tempHashFile.delete() }
                        runCatching { tempQlFile.delete() }
                    }
                }

                val heapEndUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
                val heapDeltaMb = ((heapEndUsed - heapStartUsed).coerceAtLeast(0L)) / (1024.0 * 1024.0)

                val nowTs = System.currentTimeMillis()
                val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" }
                val heapMb = rt.maxMemory() / (1024L * 1024L)
                val cores = rt.availableProcessors()

                val dbInsertMs = dbMetrics.getValue("dbInsertMs")
                val dbOpenMs = dbMetrics.getValue("dbOpenMs")
                val dbDeepOffsetMs = dbMetrics.getValue("dbDeepOffsetMs")
                val dbSortSwitchMs = dbMetrics.getValue("dbSortSwitchMs")
                val dbSearchMs = dbMetrics.getValue("dbSearchMs")
                val batchTrashMs = dbMetrics.getValue("batchTrashMs")
                val singleTrashMs = dbMetrics.getValue("singleTrashMs")
                val fuzzy20kMs = dbMetrics.getValue("fuzzy20kMs")
                val hashMbPerSec = dbMetrics.getValue("hashMbPerSec")
                val quickLookTtffMs = dbMetrics.getValue("quickLookTtffMs")
                val dbFootprintMb = dbMetrics.getValue("dbFootprintMb")

                val reportObj = JSONObject().apply {
                    put("preset", preset.name)
                    put("timestampMillis", nowTs)
                    put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                    put("abi", abi)
                    put("cpuCores", cores)
                    put("heapLimitMb", heapMb)
                    put("archiveEntriesCount", entryCount)
                    put("archiveBgIndexMs", bgIndexNs / 1_000_000.0)
                    put("archiveColdLookup10NavsMs", coldLookupNs / 1_000_000.0)
                    put("archiveWarmMedian10NavsMs", warmMedianMs)
                    put("archiveWarmP9510NavsMs", warmP95Ms)
                    put("archiveMemoryMb", archiveMemoryMb)
                    put("dbEntriesCount", entryCount)
                    put("dbInsertMs", dbInsertMs)
                    put("dbOpenFirstPageMs", dbOpenMs)
                    put("dbDeepPaginationOffset", deepOffset)
                    put("dbDeepPaginationOffsetMs", dbDeepOffsetMs)
                    put("dbSortSwitchMs", dbSortSwitchMs)
                    put("dbFtsSearchMs", dbSearchMs)
                    put("dbFootprintMb", dbFootprintMb)
                    put("batchTrash2kSingleTxMs", batchTrashMs)
                    put("singleRowTrash2kMs", singleTrashMs)
                    put("fuzzyFallback20kMs", fuzzy20kMs)
                    put("xxh64ThroughputMbPerSec", hashMbPerSec)
                    put("quickLookTtffMs", quickLookTtffMs)
                    put("heapDeltaMb", heapDeltaMb)
                }

                val savedPath = withContext(Dispatchers.IO) {
                    val benchDir = File(context.filesDir, "benchmarks").apply { mkdirs() }
                    val outFile = File(benchDir, "nexo_bench_${preset.name.lowercase()}_$nowTs.json")
                    outFile.writeText(reportObj.toString(2), Charsets.UTF_8)
                    outFile.absolutePath
                }

                _benchmarkState.value = DiagnosticsBenchmarkUiState(
                    isRunning = false,
                    progressLabel = "",
                    selectedPreset = preset,
                    result = DiagnosticsBenchmarkResult(
                        timestampMillis = nowTs,
                        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                        abi = abi,
                        cpuCores = cores,
                        heapLimitMb = heapMb,
                        archiveEntriesCount = entryCount,
                        archiveBgIndexMs = bgIndexNs / 1_000_000.0,
                        archiveColdLookup10NavsMs = coldLookupNs / 1_000_000.0,
                        archiveWarmMedian10NavsMs = warmMedianMs,
                        dbEntriesCount = entryCount,
                        dbInsertMs = dbInsertMs,
                        dbOpenFirstPageMs = dbOpenMs,
                        dbFtsSearchMs = dbSearchMs,
                        savedReportPath = savedPath,
                        preset = preset,
                        archiveWarmP9510NavsMs = warmP95Ms,
                        archiveMemoryMb = archiveMemoryMb,
                        dbDeepPaginationOffsetMs = dbDeepOffsetMs,
                        dbDeepPaginationOffset = deepOffset,
                        dbSortSwitchMs = dbSortSwitchMs,
                        batchTrash2kSingleTxMs = batchTrashMs,
                        singleRowTrash2kMs = singleTrashMs,
                        fuzzyFallback20kMs = fuzzy20kMs,
                        xxh64ThroughputMbPerSec = hashMbPerSec,
                        quickLookTtffMs = quickLookTtffMs,
                        heapDeltaMb = heapDeltaMb,
                        dbFootprintMb = dbFootprintMb,
                    ),
                )
            } catch (t: Throwable) {
                _benchmarkState.update {
                    it.copy(
                        isRunning = false,
                        errorMessage = t.message ?: "Benchmark failed",
                    )
                }
            }
        }
    }
}
