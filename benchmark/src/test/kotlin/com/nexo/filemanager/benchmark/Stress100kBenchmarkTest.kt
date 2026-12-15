package com.nexo.filemanager.benchmark

import androidx.sqlite.driver.AndroidSQLiteDriver
import com.nexo.filemanager.core.diagnostics.BenchmarkPreset
import com.nexo.filemanager.index.NexoIndexDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stress100kBenchmarkTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `run 10k quick and 100k stress comprehensive benchmark suites`() = runTest {
        for (preset in listOf(BenchmarkPreset.QUICK_10K, BenchmarkPreset.STRESS_100K)) {
            val dbFile = File(tempFolder.root, "bench_${preset.name.lowercase()}.db")
            val workDir = File(tempFolder.root, "work_${preset.name.lowercase()}")
            val db = NexoIndexDatabase(dbPath = dbFile.absolutePath, driver = AndroidSQLiteDriver())
            try {
                val report = SyntheticBenchmarkHarness.runComprehensiveSuite(
                    db = db,
                    dbFile = dbFile,
                    workDir = workDir,
                    preset = preset,
                )
                println(
                    String.format(
                        Locale.US,
                        "BENCH_%s: archiveEntries=%d, archiveBgMs=%.2f, cold10NavMs=%.3f, warmP50Ms=%.3f, warmP95Ms=%.3f, archiveHeapMb=%.2f | " +
                            "dbEntries=%d, dbInsertMs=%.2f, openFirstMs=%.2f, deepOffset(%d)Ms=%.2f, sortSwitch3xMs=%.2f, ftsMs=%.2f, dbSizeMb=%.2f | " +
                            "batchTrash2kMs=%.2f, singleTrash2kMs=%.2f, fuzzy20kMs=%.2f, fastHash64MBps=%.1f, quickLookTtffMs=%.3f, heapDeltaMb=%.2f",
                        preset.name,
                        report.archiveEntriesCount,
                        report.archiveBgIndexMs,
                        report.archiveColdLookup10NavsMs,
                        report.archiveWarmMedian10NavsMs,
                        report.archiveWarmP9510NavsMs,
                        report.archiveMemoryMb,
                        report.dbEntriesCount,
                        report.dbInsertMs,
                        report.dbOpenFirstPageMs,
                        report.dbDeepPaginationOffset,
                        report.dbDeepPaginationOffsetMs,
                        report.dbSortSwitchMs,
                        report.dbFtsSearchMs,
                        report.dbFootprintMb,
                        report.batchTrash2kSingleTxMs,
                        report.singleRowTrash2kMs,
                        report.fuzzyFallback20kMs,
                        report.xxh64ThroughputMbPerSec,
                        report.quickLookTtffMs,
                        report.heapDeltaMb,
                    )
                )

                assertTrue(report.archiveBgIndexMs > 0.0)
                assertTrue(report.dbInsertMs > 0.0)
                assertTrue(report.dbOpenFirstPageMs < 500.0)
                assertTrue(report.dbDeepPaginationOffsetMs < 1500.0)
                assertTrue(report.batchTrash2kSingleTxMs < report.singleRowTrash2kMs)
                assertTrue(report.xxh64ThroughputMbPerSec > 10.0)
            } finally {
                runCatching { db.close() }
            }
        }
    }
}
