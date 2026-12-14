package com.example.coordinators

import android.content.Context
import android.os.Build
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.nexo.filemanager.core.archive.ArchiveTreeIndexer
import com.nexo.filemanager.core.diagnostics.DiagnosticsBenchmarkResult
import com.nexo.filemanager.core.diagnostics.DiagnosticsBenchmarkUiState
import com.nexo.filemanager.core.diagnostics.OpenSourceLicenseItem
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.index.NexoIndexDatabase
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

    fun runBuiltInBenchmarks() {
        if (_benchmarkState.value.isRunning) return
        scope.launch(Dispatchers.Default) {
            _benchmarkState.value = DiagnosticsBenchmarkUiState(
                isRunning = true,
                progressLabel = "Running 10k Archive Tree & SQLite FTS5 benchmarks...",
            )
            try {
                // 1. 10,000-entry Archive Tree Index benchmark
                val archiveEntryCount = 10_000
                val entries = buildList(archiveEntryCount) {
                    val now = 1765238400000L
                    for (i in 0 until archiveEntryCount) {
                        val folderIdx = i % 200
                        val folderPath = "pkg/module_${folderIdx / 20}/sub_$folderIdx"
                        val name = "item_${i.toString().padStart(5, '0')}.png"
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
                    "pkg/module_8",
                    "pkg/module_9/sub_199",
                )

                var listing = ArchiveTreeIndexer.build("/bench/sample.zip", emptyList())
                val bgIndexNs = measureNanoTime {
                    listing = ArchiveTreeIndexer.build("/bench/sample.zip", entries)
                }
                val coldLookupNs = measureNanoTime {
                    for (sub in foldersToVisit) {
                        listing.childrenOf(sub)
                    }
                }
                val warmRunsNs = DoubleArray(5) {
                    measureNanoTime {
                        for (sub in foldersToVisit) {
                            listing.childrenOf(sub)
                        }
                    }.toDouble()
                }.sortedArray()
                val warmMedianMs = warmRunsNs[2] / 1_000_000.0

                // 2. Temporary SQLite 5,000-entry bulk insert + FTS5 search benchmark (does NOT mutate user DB)
                val dbEntryCount = 5_000
                val (dbInsertMs, dbOpenMs, dbSearchMs) = withContext(Dispatchers.IO) {
                    val tempDbFile = File(context.cacheDir, "nexo_diag_bench_${System.nanoTime()}.db")
                    val driver: SQLiteDriver = runCatching { BundledSQLiteDriver() }.getOrElse { AndroidSQLiteDriver() }
                    val db = NexoIndexDatabase(dbPath = tempDbFile.absolutePath, driver = driver)
                    try {
                        val parentPath = "/storage/emulated/0/BenchData"
                        val now = 1765238400000L
                        val exts = arrayOf("pdf", "jpg", "mp4", "kt", "zip")
                        val synthetic = List(dbEntryCount) { idx ->
                            val ext = exts[idx % exts.size]
                            val name = "bench_asset_${idx.toString().padStart(5, '0')}.$ext"
                            FileEntry(
                                volumeId = "internal",
                                parentPath = parentPath,
                                name = name,
                                path = "$parentPath/$name",
                                extension = ext,
                                sizeBytes = ((idx % 2048) + 1) * 1024L,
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
                                synthetic.chunked(2_500).forEach { chunk -> db.upsertEntriesBatch(chunk) }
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
                        val parsed = SearchQueryParser.parse("bench_asset_005 ext:pdf")
                        val searchNs = measureNanoTime {
                            db.searchEntries(
                                parsed = parsed,
                                scope = SearchScope.ALL_DEVICE,
                                currentFolderPath = parentPath,
                                limit = 100,
                            )
                        }
                        Triple(
                            insNs / 1_000_000.0,
                            openNs / 1_000_000.0,
                            searchNs / 1_000_000.0,
                        )
                    } finally {
                        runCatching { db.close() }
                        runCatching { tempDbFile.delete() }
                        runCatching { File("${tempDbFile.absolutePath}-wal").delete() }
                        runCatching { File("${tempDbFile.absolutePath}-shm").delete() }
                    }
                }

                val nowTs = System.currentTimeMillis()
                val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" }
                val heapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
                val cores = Runtime.getRuntime().availableProcessors()

                val reportObj = JSONObject().apply {
                    put("timestampMillis", nowTs)
                    put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                    put("abi", abi)
                    put("cpuCores", cores)
                    put("heapLimitMb", heapMb)
                    put("archiveEntriesCount", archiveEntryCount)
                    put("archiveBgIndexMs", bgIndexNs / 1_000_000.0)
                    put("archiveColdLookup10NavsMs", coldLookupNs / 1_000_000.0)
                    put("archiveWarmMedian10NavsMs", warmMedianMs)
                    put("dbEntriesCount", dbEntryCount)
                    put("dbInsertMs", dbInsertMs)
                    put("dbOpenFirstPageMs", dbOpenMs)
                    put("dbFtsSearchMs", dbSearchMs)
                }

                val savedPath = withContext(Dispatchers.IO) {
                    val benchDir = File(context.filesDir, "benchmarks").apply { mkdirs() }
                    val outFile = File(benchDir, "nexo_bench_$nowTs.json")
                    outFile.writeText(reportObj.toString(2), Charsets.UTF_8)
                    outFile.absolutePath
                }

                _benchmarkState.value = DiagnosticsBenchmarkUiState(
                    isRunning = false,
                    progressLabel = "",
                    result = DiagnosticsBenchmarkResult(
                        timestampMillis = nowTs,
                        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                        abi = abi,
                        cpuCores = cores,
                        heapLimitMb = heapMb,
                        archiveEntriesCount = archiveEntryCount,
                        archiveBgIndexMs = bgIndexNs / 1_000_000.0,
                        archiveColdLookup10NavsMs = coldLookupNs / 1_000_000.0,
                        archiveWarmMedian10NavsMs = warmMedianMs,
                        dbEntriesCount = dbEntryCount,
                        dbInsertMs = dbInsertMs,
                        dbOpenFirstPageMs = dbOpenMs,
                        dbFtsSearchMs = dbSearchMs,
                        savedReportPath = savedPath,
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
