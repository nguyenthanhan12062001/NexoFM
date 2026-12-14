package com.nexo.filemanager.core.diagnostics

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
)

data class DiagnosticsBenchmarkUiState(
    val isRunning: Boolean = false,
    val progressLabel: String = "",
    val result: DiagnosticsBenchmarkResult? = null,
    val errorMessage: String? = null,
)

data class OpenSourceLicenseItem(
    val name: String,
    val coordinate: String,
    val version: String,
    val license: String,
)
