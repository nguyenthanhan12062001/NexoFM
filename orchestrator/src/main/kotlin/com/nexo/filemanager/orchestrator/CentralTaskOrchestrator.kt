package com.nexo.filemanager.orchestrator

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class TaskPriority(val weight: Int) {
    UI_CRITICAL(100),
    USER_MUTATION(60),
    BACKGROUND_INDEX(10),
}

enum class TaskGroup {
    DIRECTORY_LOAD,
    SEARCH_QUERY,
    INDEXING,
    FILE_MUTATION,
    ARCHIVE_OPERATION,
    UPDATE_DOWNLOAD,
}

enum class TaskStatus {
    QUEUED,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

enum class ResourcePressure {
    NORMAL,
    THERMAL_OR_BATTERY_SAVER,
    LOW_MEMORY,
}

enum class FileErrorResolution {
    SKIP,
    RETRY,
    OVERWRITE,
    KEEP_BOTH,
}

data class TaskRecord(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val group: TaskGroup,
    val priority: TaskPriority,
    val status: TaskStatus = TaskStatus.QUEUED,
    val progress: Float = 0f,
    val processedItems: Long = 0L,
    val totalItems: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val errorMessage: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

interface TaskExecutionContext {
    suspend fun checkPauseOrCancel()
    fun updateProgress(
        progress: Float,
        processedItems: Long = 0L,
        totalItems: Long = 0L,
        subtitle: String? = null,
        bytesPerSecond: Long = 0L,
    )
}

/**
 * Priority-isolated task scheduler with deduplication, coalescing, adaptive throttling,
 * pause/resume controls, and fast-fail timeout guards for slow storage providers (SAF/OTG).
 */
class CentralTaskOrchestrator(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val uiGate = Semaphore(4)
    private val volumeGates = ConcurrentHashMap<String, Semaphore>()
    private val backgroundGate = Semaphore(1)

    private val _tasks = MutableStateFlow<List<TaskRecord>>(emptyList())
    val tasks: StateFlow<List<TaskRecord>> = _tasks.asStateFlow()

    private val _pressure = MutableStateFlow(ResourcePressure.NORMAL)
    val pressure: StateFlow<ResourcePressure> = _pressure.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val coalesceJobs = ConcurrentHashMap<String, Job>()
    private val pausedFlags = ConcurrentHashMap<String, Boolean>()

    fun setResourcePressure(newPressure: ResourcePressure) {
        _pressure.value = newPressure
    }

    /**
     * Executes high-priority UI read operations immediately without waiting behind background indexing,
     * with fail-fast timeout protection for unresponsive SAF/USB providers.
     */
    suspend fun <T> runUiCritical(
        coalesceKey: String? = null,
        timeoutMillis: Long = 3_000L,
        block: suspend () -> T,
    ): Result<T> {
        if (coalesceKey != null) {
            coalesceJobs.remove(coalesceKey)?.cancel()
        }
        return try {
            val result = withContext(ioDispatcher) {
                uiGate.withPermit {
                    if (timeoutMillis > 0L) {
                        withTimeout(timeoutMillis) {
                            block()
                        }
                    } else {
                        block()
                    }
                }
            }
            Result.success(result)
        } catch (tce: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Result.failure(tce)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun submit(
        title: String,
        subtitle: String = "",
        group: TaskGroup,
        priority: TaskPriority,
        coalesceKey: String? = null,
        totalItems: Long = 0L,
        volumeKeys: List<String> = emptyList(),
        block: suspend (TaskExecutionContext) -> Unit,
    ): String {
        val taskId = UUID.randomUUID().toString()
        if (coalesceKey != null) {
            coalesceJobs.remove(coalesceKey)?.let { previousJob ->
                previousJob.cancel()
            }
        }

        val initialRecord = TaskRecord(
            id = taskId,
            title = title,
            subtitle = subtitle,
            group = group,
            priority = priority,
            status = TaskStatus.QUEUED,
            totalItems = totalItems,
        )
        _tasks.update { list -> (listOf(initialRecord) + list).take(100) }

        val dispatcher = if (group == TaskGroup.SEARCH_QUERY) defaultDispatcher else ioDispatcher

        lateinit var job: Job
        job = scope.launch(dispatcher, start = CoroutineStart.LAZY) {
            try {
                withPriorityGate(priority, volumeKeys) {
                    updateRecord(taskId) { current ->
                        if (current.status.isTerminal()) current else current.copy(status = TaskStatus.RUNNING)
                    }
                    val execCtx = object : TaskExecutionContext {
                        override suspend fun checkPauseOrCancel() {
                            if (priority == TaskPriority.BACKGROUND_INDEX) {
                                when (_pressure.value) {
                                    ResourcePressure.THERMAL_OR_BATTERY_SAVER -> delay(40L)
                                    ResourcePressure.LOW_MEMORY -> delay(80L)
                                    ResourcePressure.NORMAL -> Unit
                                }
                            }
                            var wasPaused = false
                            while (pausedFlags[taskId] == true) {
                                if (!wasPaused) {
                                    wasPaused = true
                                    updateRecord(taskId) { it.copy(status = TaskStatus.PAUSED) }
                                }
                                delay(150L)
                            }
                            if (wasPaused) {
                                updateRecord(taskId) {
                                    if (it.status == TaskStatus.PAUSED) it.copy(status = TaskStatus.RUNNING) else it
                                }
                            }
                        }

                        override fun updateProgress(
                            progress: Float,
                            processedItems: Long,
                            totalItems: Long,
                            subtitle: String?,
                            bytesPerSecond: Long,
                        ) {
                            updateRecord(taskId) { current ->
                                current.copy(
                                    progress = progress.coerceIn(0f, 1f),
                                    processedItems = processedItems,
                                    totalItems = if (totalItems > 0L) totalItems else current.totalItems,
                                    subtitle = subtitle ?: current.subtitle,
                                    bytesPerSecond = bytesPerSecond,
                                )
                            }
                        }
                    }

                    block(execCtx)
                    updateRecord(taskId) {
                        it.copy(status = TaskStatus.COMPLETED, progress = 1f)
                    }
                }
            } catch (_: CancellationException) {
                updateRecord(taskId) { current ->
                    if (current.status.isTerminal()) current else current.copy(status = TaskStatus.CANCELLED)
                }
            } catch (t: Throwable) {
                updateRecord(taskId) {
                    it.copy(status = TaskStatus.FAILED, errorMessage = t.message ?: t.javaClass.simpleName)
                }
            } finally {
                pausedFlags.remove(taskId)
                activeJobs.remove(taskId, job)
                if (coalesceKey != null) {
                    coalesceJobs.remove(coalesceKey, job)
                }
            }
        }

        activeJobs[taskId] = job
        if (coalesceKey != null) {
            coalesceJobs[coalesceKey] = job
        }
        job.start()
        return taskId
    }

    fun pause(taskId: String) {
        pausedFlags[taskId] = true
        updateRecord(taskId) {
            if (it.status == TaskStatus.RUNNING || it.status == TaskStatus.QUEUED) {
                it.copy(status = TaskStatus.PAUSED)
            } else it
        }
    }

    fun resume(taskId: String) {
        pausedFlags[taskId] = false
        updateRecord(taskId) {
            if (it.status == TaskStatus.PAUSED) it.copy(status = TaskStatus.RUNNING) else it
        }
    }

    fun cancel(taskId: String) {
        pausedFlags.remove(taskId)
        val removedJob = activeJobs.remove(taskId)
        removedJob?.cancel()
        updateRecord(taskId) { current ->
            if (current.status.isTerminal()) current else current.copy(status = TaskStatus.CANCELLED)
        }
    }

    fun clearCompleted() {
        _tasks.update { list ->
            list.filter {
                it.status == TaskStatus.RUNNING ||
                    it.status == TaskStatus.QUEUED ||
                    it.status == TaskStatus.PAUSED
            }
        }
    }

    private fun TaskStatus.isTerminal(): Boolean =
        this == TaskStatus.COMPLETED || this == TaskStatus.FAILED || this == TaskStatus.CANCELLED

    private fun updateRecord(taskId: String, transform: (TaskRecord) -> TaskRecord) {
        _tasks.update { list ->
            list.map { if (it.id == taskId) transform(it) else it }
        }
    }

    private suspend fun withPriorityGate(
        priority: TaskPriority,
        volumeKeys: List<String>,
        block: suspend () -> Unit,
    ) {
        when (priority) {
            TaskPriority.UI_CRITICAL -> uiGate.withPermit { block() }
            TaskPriority.BACKGROUND_INDEX -> backgroundGate.withPermit { block() }
            TaskPriority.USER_MUTATION -> withVolumePermits(volumeKeys, block)
        }
    }

    private suspend fun withVolumePermits(
        volumeKeys: List<String>,
        block: suspend () -> Unit,
    ) {
        val sortedKeys = volumeKeys.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
            .toList()
            .ifEmpty { listOf("default") }

        suspend fun acquireAt(index: Int) {
            if (index >= sortedKeys.size) {
                block()
                return
            }
            val gate = volumeGates.computeIfAbsent(sortedKeys[index]) { Semaphore(1) }
            gate.withPermit { acquireAt(index + 1) }
        }

        acquireAt(0)
    }
}
