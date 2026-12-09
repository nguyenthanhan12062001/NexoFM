package com.nexo.filemanager.index

import android.os.FileObserver
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.fileaccess.FileAccessGateway
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.ArrayDeque

/**
 * Coordinates initial & incremental background scanning via CentralTaskOrchestrator,
 * batches SQLite writes (1000 rows/tx), saves resume checkpoints, and scopes FileObserver
 * strictly to the active directory to avoid inotify watch exhaustion.
 */
class IndexingEngine(
    private val database: NexoIndexDatabase,
    private val gateway: FileAccessGateway,
    private val cache: CacheEngine,
    private val orchestrator: CentralTaskOrchestrator,
) {
    private val _progress = MutableStateFlow(IndexProgress())
    val progress: StateFlow<IndexProgress> = _progress.asStateFlow()

    @Volatile
    private var activeTaskId: String? = null
    private var activeObserver: FileObserver? = null

    suspend fun refreshProgressFromDb() {
        val count = database.countTotalIndexedEntries()
        val lastCompleted = database.getIndexCheckpoint("last_completed_at")?.toLongOrNull() ?: 0L
        _progress.update {
            it.copy(
                indexedCount = count,
                lastCompletedAtMillis = lastCompleted,
                isComplete = count > 0L && !it.isScanning,
            )
        }
    }

    fun startBackgroundIndex(volumes: List<StorageVolumeInfo>, rebuild: Boolean = false) {
        activeTaskId?.let { orchestrator.cancel(it) }
        val taskId = orchestrator.submit(
            title = if (rebuild) "Rebuilding File Index" else "Indexing Storage",
            group = TaskGroup.INDEXING,
            priority = TaskPriority.BACKGROUND_INDEX,
            coalesceKey = "global_index_scan",
        ) { execCtx ->
            if (rebuild) {
                database.clearAllIndexData()
                cache.clearAll()
            }
            val excluded = database.getExcludedPaths()
            _progress.update {
                it.copy(isScanning = true, isPaused = false, isComplete = false)
            }

            var totalIndexed = if (rebuild) 0L else database.countTotalIndexedEntries()
            val batch = ArrayList<FileEntry>(1_000)
            var lastUiEmitTime = 0L

            for (vol in volumes) {
                if (!vol.isAvailable || vol.rootPath.startsWith("content://")) continue
                val queue = ArrayDeque<String>()
                queue.add(vol.rootPath)

                while (queue.isNotEmpty()) {
                    execCtx.checkPauseOrCancel()
                    val dirPath = queue.removeFirst()
                    if (excluded.any { dirPath.startsWith(it) }) continue

                    val children = gateway.listDirectory(dirPath, vol.id, showHidden = true)
                    for (entry in children) {
                        batch.add(entry)
                        if (entry.isDirectory && !entry.name.equals("Android", ignoreCase = false)) {
                            queue.addLast(entry.path)
                        }
                    }

                    if (batch.size >= 1_000) {
                        database.upsertEntriesBatch(batch)
                        totalIndexed += batch.size
                        batch.clear()
                        database.saveIndexCheckpoint("last_dir", dirPath)

                        val now = System.currentTimeMillis()
                        if (now - lastUiEmitTime >= 32L) {
                            lastUiEmitTime = now
                            _progress.update {
                                it.copy(
                                    indexedCount = totalIndexed,
                                    currentPath = dirPath,
                                    isScanning = true,
                                    isPaused = false,
                                )
                            }
                            execCtx.updateProgress(
                                progress = 0.5f,
                                processedItems = totalIndexed,
                                subtitle = dirPath,
                            )
                        }
                    }
                }
            }

            if (batch.isNotEmpty()) {
                database.upsertEntriesBatch(batch)
                totalIndexed += batch.size
                batch.clear()
            }

            val completedAt = System.currentTimeMillis()
            database.saveIndexCheckpoint("last_completed_at", completedAt.toString())
            val finalCount = database.countTotalIndexedEntries()
            _progress.update {
                it.copy(
                    isScanning = false,
                    isPaused = false,
                    indexedCount = finalCount,
                    currentPath = "",
                    lastCompletedAtMillis = completedAt,
                    isComplete = true,
                )
            }
        }
        activeTaskId = taskId
    }

    fun pauseIndex() {
        activeTaskId?.let { orchestrator.pause(it) }
        _progress.update { it.copy(isPaused = true) }
    }

    fun resumeIndex() {
        activeTaskId?.let { orchestrator.resume(it) }
        _progress.update { it.copy(isPaused = false) }
    }

    fun watchActiveDirectory(dirPath: String, onChanged: () -> Unit) {
        activeObserver?.stopWatching()
        activeObserver = null
        if (dirPath.startsWith("content://") || !File(dirPath).isDirectory) return

        val mask = FileObserver.CREATE or FileObserver.DELETE or
            FileObserver.MOVED_FROM or FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE
        @Suppress("DEPRECATION")
        val observer = object : FileObserver(dirPath, mask) {
            override fun onEvent(event: Int, path: String?) {
                if (path != null) {
                    cache.invalidateDirectory(dirPath)
                    onChanged()
                }
            }
        }
        runCatching {
            observer.startWatching()
            activeObserver = observer
        }
    }

    fun stopWatching() {
        activeObserver?.stopWatching()
        activeObserver = null
    }
}
