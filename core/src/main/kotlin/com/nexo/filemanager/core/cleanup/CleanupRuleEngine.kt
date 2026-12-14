package com.nexo.filemanager.core.cleanup

import java.util.Locale

enum class CleanupRuleCategory {
    TEMP_LOGS,
    EMPTY_FOLDERS,
    STALE_INSTALLERS,
    THUMB_CACHE_JUNK,
}

data class CleanupCandidate(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val modifiedAtMillis: Long,
    val isDirectory: Boolean,
    val category: CleanupRuleCategory,
    val reason: String,
)

data class CleanupUiState(
    val isScanning: Boolean = false,
    val isExecuting: Boolean = false,
    val rootPath: String = "",
    val candidates: List<CleanupCandidate> = emptyList(),
    val selectedPaths: Set<String> = emptySet(),
    val scannedFiles: Int = 0,
    val totalReclaimableBytes: Long = 0L,
    val moveToTrash: Boolean = true,
    val lastCleanedCount: Int? = null,
    val lastReclaimedBytes: Long? = null,
)

/**
 * Deterministic rule-based junk classifier for confirmed cleanup.
 * Never classifies protected system or Safe Vault paths.
 */
object CleanupRuleClassifier {

    private val tempExtensions = setOf("tmp", "temp", "log", "bak", "old", "part", "crdownload", "chk")
    private val exactJunkNames = setOf("thumbs.db", ".ds_store", "desktop.ini")
    private val staleApkAgeMillis = 7L * 24L * 3600L * 1000L

    fun classifyFile(
        name: String,
        path: String,
        sizeBytes: Long,
        modifiedAtMillis: Long,
        nowMillis: Long,
        protectedPaths: Set<String> = emptySet(),
    ): CleanupCandidate? {
        if (path in protectedPaths) return null
        val lowerName = name.lowercase(Locale.ROOT)
        if (lowerName == ".nomedia") return null
        val ext = lowerName.substringAfterLast('.', "")

        if (lowerName in exactJunkNames || path.contains("/.thumbnails/", ignoreCase = true)) {
            return CleanupCandidate(
                path = path,
                name = name,
                sizeBytes = sizeBytes,
                modifiedAtMillis = modifiedAtMillis,
                isDirectory = false,
                category = CleanupRuleCategory.THUMB_CACHE_JUNK,
                reason = "OS thumbnail or metadata junk ($name)",
            )
        }

        if (ext in tempExtensions) {
            return CleanupCandidate(
                path = path,
                name = name,
                sizeBytes = sizeBytes,
                modifiedAtMillis = modifiedAtMillis,
                isDirectory = false,
                category = CleanupRuleCategory.TEMP_LOGS,
                reason = "Temporary or log file (*.$ext)",
            )
        }

        if (ext in setOf("apk", "apks", "xapk") && (nowMillis - modifiedAtMillis) >= staleApkAgeMillis) {
            return CleanupCandidate(
                path = path,
                name = name,
                sizeBytes = sizeBytes,
                modifiedAtMillis = modifiedAtMillis,
                isDirectory = false,
                category = CleanupRuleCategory.STALE_INSTALLERS,
                reason = "Installer package older than 7 days",
            )
        }

        return null
    }
}
