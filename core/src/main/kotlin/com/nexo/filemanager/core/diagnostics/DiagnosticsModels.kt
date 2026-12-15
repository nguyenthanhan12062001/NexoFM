package com.nexo.filemanager.core.diagnostics

enum class BenchmarkPreset {
    QUICK_10K,
    STRESS_100K,
}

data class DiagnosticsBenchmarkResult(
    val timestampMillis: Long,
    val deviceModel: String,
    val abi: String,
    val cpuCores: Int,
    val heapLimitMb: Long,
    val archiveEntriesCount: Int,
    val archiveBgIndexMs: Double,
    val archiveColdLookup10NavsMs: Double,
    val archiveWarmMedian10NavsMs: Double,
    val dbEntriesCount: Int,
    val dbInsertMs: Double,
    val dbOpenFirstPageMs: Double,
    val dbFtsSearchMs: Double,
    val savedReportPath: String = "",
    val preset: BenchmarkPreset = BenchmarkPreset.QUICK_10K,
    val archiveWarmP9510NavsMs: Double = 0.0,
    val archiveMemoryMb: Double = 0.0,
    val dbDeepPaginationOffsetMs: Double = 0.0,
    val dbDeepPaginationOffset: Int = 5_000,
    val dbSortSwitchMs: Double = 0.0,
    val batchTrash2kSingleTxMs: Double = 0.0,
    val singleRowTrash2kMs: Double = 0.0,
    val fuzzyFallback20kMs: Double = 0.0,
    val xxh64ThroughputMbPerSec: Double = 0.0,
    val quickLookTtffMs: Double = 0.0,
    val heapDeltaMb: Double = 0.0,
    val dbFootprintMb: Double = 0.0,
)

data class DiagnosticsBenchmarkUiState(
    val isRunning: Boolean = false,
    val progressLabel: String = "",
    val selectedPreset: BenchmarkPreset = BenchmarkPreset.QUICK_10K,
    val result: DiagnosticsBenchmarkResult? = null,
    val errorMessage: String? = null,
)

data class OpenSourceLicenseItem(
    val name: String,
    val coordinate: String,
    val version: String,
    val license: String,
)
