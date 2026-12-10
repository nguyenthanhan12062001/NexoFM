package com.nexo.filemanager.orchestrator

import com.nexo.filemanager.core.plugin.PluginRegistry
import com.nexo.filemanager.core.plugin.PluginState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class RuntimeKind {
    FOREGROUND_TASK,
    NETWORK_TRANSFER,
    WEB_SERVER,
    INDEXING,
}

enum class RuntimeStatus {
    STOPPED,
    STARTING,
    RUNNING,
    STOPPING,
    ERROR,
}

data class ManagedRuntimeRecord(
    val pluginId: String,
    val kind: RuntimeKind,
    val status: RuntimeStatus = RuntimeStatus.STOPPED,
    val boundPorts: Set<Int> = emptySet(),
    val summary: String = "",
    val startedAtMillis: Long = 0L,
    val lastError: String? = null,
)

/**
 * Pure JVM lifecycle & conflict coordinator backing NexoRuntimeManager.
 * Tracks active plugin runtimes, prevents duplicate starts and port collisions,
 * and keeps [PluginRegistry] state synchronized with background services.
 */
class RuntimeRegistry(
    private val pluginRegistry: PluginRegistry,
) {
    private val mutex = Mutex()
    private val records = linkedMapOf<String, ManagedRuntimeRecord>()

    private val _runtimes = MutableStateFlow<Map<String, ManagedRuntimeRecord>>(emptyMap())
    val runtimes: StateFlow<Map<String, ManagedRuntimeRecord>> = _runtimes.asStateFlow()

    suspend fun requestStart(
        pluginId: String,
        kind: RuntimeKind,
        requestedPorts: Set<Int> = emptySet(),
        summary: String = "",
    ): Result<ManagedRuntimeRecord> {
        val pluginRecord = pluginRegistry.getRecord(pluginId)
            ?: return Result.failure(NoSuchElementException("Plugin '$pluginId' is not registered"))
        if (!pluginRecord.enabled) {
            return Result.failure(IllegalStateException("Plugin '$pluginId' is disabled"))
        }

        val checkResult = mutex.withLock {
            val existing = records[pluginId]
            if (existing?.status == RuntimeStatus.RUNNING || existing?.status == RuntimeStatus.STARTING) {
                return@withLock Result.failure<ManagedRuntimeRecord>(
                    IllegalStateException("Runtime for '$pluginId' is already ${existing.status.name.lowercase()}")
                )
            }

            if (requestedPorts.isNotEmpty()) {
                val conflicting = records.values.firstOrNull { other ->
                    other.pluginId != pluginId &&
                        (other.status == RuntimeStatus.RUNNING || other.status == RuntimeStatus.STARTING) &&
                        other.boundPorts.any { it in requestedPorts }
                }
                if (conflicting != null) {
                    val conflictPort = conflicting.boundPorts.first { it in requestedPorts }
                    return@withLock Result.failure<ManagedRuntimeRecord>(
                        IllegalStateException(
                            "Port $conflictPort is already in use by '${conflicting.pluginId}'"
                        )
                    )
                }
            }

            val starting = ManagedRuntimeRecord(
                pluginId = pluginId,
                kind = kind,
                status = RuntimeStatus.STARTING,
                boundPorts = requestedPorts,
                summary = summary,
                startedAtMillis = System.currentTimeMillis(),
                lastError = null,
            )
            records[pluginId] = starting
            publishLocked()
            Result.success(starting)
        }

        if (checkResult.isSuccess) {
            pluginRegistry.updateRuntimeState(pluginId, PluginState.STARTING, statusMessage = summary)
        }
        return checkResult
    }

    suspend fun markRunning(
        pluginId: String,
        kind: RuntimeKind,
        boundPorts: Set<Int> = emptySet(),
        summary: String = "",
    ) {
        mutex.withLock {
            val prev = records[pluginId]
            records[pluginId] = ManagedRuntimeRecord(
                pluginId = pluginId,
                kind = kind,
                status = RuntimeStatus.RUNNING,
                boundPorts = boundPorts,
                summary = summary,
                startedAtMillis = prev?.startedAtMillis?.takeIf { it > 0L } ?: System.currentTimeMillis(),
                lastError = null,
            )
            publishLocked()
        }
        pluginRegistry.updateRuntimeState(pluginId, PluginState.RUNNING, statusMessage = summary)
    }

    suspend fun markStopping(pluginId: String) {
        mutex.withLock {
            val current = records[pluginId] ?: return@withLock
            records[pluginId] = current.copy(status = RuntimeStatus.STOPPING)
            publishLocked()
        }
        pluginRegistry.updateRuntimeState(pluginId, PluginState.STOPPING)
    }

    suspend fun markStopped(pluginId: String) {
        mutex.withLock {
            val current = records[pluginId]
            if (current != null) {
                records[pluginId] = current.copy(
                    status = RuntimeStatus.STOPPED,
                    boundPorts = emptySet(),
                    summary = "",
                    lastError = null,
                )
                publishLocked()
            }
        }
        val isEnabled = pluginRegistry.isEnabled(pluginId)
        pluginRegistry.updateRuntimeState(
            id = pluginId,
            state = if (isEnabled) PluginState.ENABLED else PluginState.DISABLED,
            statusMessage = null,
            lastError = null,
        )
    }

    suspend fun markError(pluginId: String, kind: RuntimeKind, message: String) {
        mutex.withLock {
            records[pluginId] = ManagedRuntimeRecord(
                pluginId = pluginId,
                kind = kind,
                status = RuntimeStatus.ERROR,
                boundPorts = emptySet(),
                summary = "",
                lastError = message,
            )
            publishLocked()
        }
        pluginRegistry.updateRuntimeState(
            id = pluginId,
            state = PluginState.ERROR,
            statusMessage = null,
            lastError = message,
        )
    }

    fun getStatus(pluginId: String): RuntimeStatus =
        _runtimes.value[pluginId]?.status ?: RuntimeStatus.STOPPED

    private fun publishLocked() {
        _runtimes.value = records.toMap()
    }
}
