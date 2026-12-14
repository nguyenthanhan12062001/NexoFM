package com.nexo.filemanager.fileaccess

import com.nexo.filemanager.core.cleanup.CleanupCandidate
import com.nexo.filemanager.core.cleanup.CleanupRuleCategory
import com.nexo.filemanager.core.cleanup.CleanupRuleClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class CleanupScanSummary(
    val candidates: List<CleanupCandidate> = emptyList(),
    val totalReclaimableBytes: Long = 0L,
    val scannedFiles: Int = 0,
)

data class CleanupExecutionReport(
    val cleanedCount: Int,
    val reclaimedBytes: Long,
    val failedPaths: List<String>,
)

/**
 * Deterministic rule-based junk scanner and confirmation-gated executor.
 * Never deletes automatically during scan; deletion/trash only happens when caller passes confirmed candidates.
 */
class CleanupScanner(
    private val fileOps: FileOperationsExecutor,
) {
    private val protectedFolderNames = setOf("Android", "DCIM", "Pictures", "Documents", "Music", "Movies", "Download", ".NexoTrash")

    suspend fun scanRoot(
        rootPath: String,
        protectedPaths: Set<String> = emptySet(),
        maxDepth: Int = 6,
    ): CleanupScanSummary = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        if (!root.exists() || !root.isDirectory) return@withContext CleanupScanSummary()

        val now = System.currentTimeMillis()
        val candidates = mutableListOf<CleanupCandidate>()
        var scannedCount = 0

        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth) return
            val dirPath = dir.absolutePath
            if (dirPath in protectedPaths) return
            if (dir.name == ".NexoTrash" || dirPath.contains("/Android/data/") || dirPath.contains("/Android/obb/")) return

            val children = dir.listFiles() ?: return
            if (children.isEmpty() && depth > 0 && dir.name !in protectedFolderNames) {
                candidates.add(
                    CleanupCandidate(
                        path = dirPath,
                        name = dir.name,
                        sizeBytes = 0L,
                        modifiedAtMillis = dir.lastModified(),
                        isDirectory = true,
                        category = CleanupRuleCategory.EMPTY_FOLDERS,
                        reason = "Empty directory",
                    )
                )
                return
            }

            for (child in children) {
                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else {
                    scannedCount++
                    val candidate = CleanupRuleClassifier.classifyFile(
                        name = child.name,
                        path = child.absolutePath,
                        sizeBytes = child.length(),
                        modifiedAtMillis = child.lastModified(),
                        nowMillis = now,
                        protectedPaths = protectedPaths,
                    )
                    if (candidate != null) {
                        candidates.add(candidate)
                    }
                }
            }
        }

        walk(root, 0)
        val sorted = candidates.sortedWith(
            compareByDescending<CleanupCandidate> { it.sizeBytes }.thenBy { it.name.lowercase() }
        )
        CleanupScanSummary(
            candidates = sorted,
            totalReclaimableBytes = sorted.sumOf { it.sizeBytes },
            scannedFiles = scannedCount,
        )
    }

    suspend fun executeConfirmedCleanup(
        confirmed: List<CleanupCandidate>,
        moveToTrash: Boolean = true,
    ): CleanupExecutionReport = withContext(Dispatchers.IO) {
        var cleaned = 0
        var reclaimed = 0L
        val failed = mutableListOf<String>()
        for (item in confirmed) {
            val f = File(item.path)
            if (!f.exists()) continue
            val ok = runCatching {
                if (moveToTrash && !item.isDirectory) {
                    fileOps.moveToTrash(listOf(item.path)).totalSucceededCount > 0
                } else {
                    fileOps.permanentlyDelete(item.path) && !f.exists()
                }
            }.getOrDefault(false)
            if (ok) {
                cleaned++
                reclaimed += item.sizeBytes
            } else {
                failed.add(item.path)
            }
        }
        CleanupExecutionReport(
            cleanedCount = cleaned,
            reclaimedBytes = reclaimed,
            failedPaths = failed,
        )
    }
}
