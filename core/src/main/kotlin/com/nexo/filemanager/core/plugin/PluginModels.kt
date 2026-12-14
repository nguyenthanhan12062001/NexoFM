package com.nexo.filemanager.core.plugin

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class PluginType {
    BUILT_IN,
    EXTERNAL,
}

enum class PluginState {
    INSTALLED,
    ENABLED,
    DISABLED,
    STARTING,
    RUNNING,
    STOPPING,
    ERROR,
}

enum class PluginIconKey {
    STORAGE_ANALYZER,
    WIFI_TRANSFER,
    LAN_CLIENT,
    APP_MANAGER,
    SAFE_VAULT,
    WEB_SERVER,
    EXTENSION,
}

data class PluginMetadata(
    val id: String,
    val nameResKey: String,
    val defaultName: String,
    val descriptionResKey: String,
    val defaultDescription: String,
    val iconKey: PluginIconKey,
    val version: String,
    val type: PluginType = PluginType.BUILT_IN,
    val requiredPermissions: List<String> = emptyList(),
    val supportsBackgroundRuntime: Boolean = false,
    val hasSettings: Boolean = false,
)

data class PluginRecord(
    val metadata: PluginMetadata,
    val enabled: Boolean,
    val state: PluginState,
    val statusMessage: String? = null,
    val lastError: String? = null,
) {
    val isRunning: Boolean
        get() = state == PluginState.RUNNING || state == PluginState.STARTING
}

object BuiltInPluginIds {
    const val STORAGE_ANALYZER = "storage_analyzer"
    const val WIFI_TRANSFER = "wifi_transfer"
    const val LAN_CLIENT = "lan_client"
    const val APP_MANAGER = "app_manager"
    const val SAFE_VAULT = "safe_vault"
    const val WEB_SERVER = "web_server"
}

interface NexoPlugin {
    val metadata: PluginMetadata

    suspend fun onEnable() {}

    suspend fun onDisable() {}

    suspend fun onStart() {}

    suspend fun onStop() {}
}

/**
 * Central, thread-safe registry for all Built-in and future External plugins.
 * Rejects duplicate plugin IDs and separates static Enabled/Disabled configuration
 * from dynamic runtime lifecycle state (Starting, Running, Stopping, Error).
 */
class PluginRegistry {

    private val mutex = Mutex()
    private val stateLock = Any()
    private val orderedIds = mutableListOf<String>()
    private val pluginsById = linkedMapOf<String, NexoPlugin>()
    private val recordsById = linkedMapOf<String, PluginRecord>()

    private val _plugins = MutableStateFlow<List<PluginRecord>>(emptyList())
    val plugins: StateFlow<List<PluginRecord>> = _plugins.asStateFlow()

    val enabledPlugins: Flow<List<PluginRecord>> = _plugins.map { list ->
        list.filter { it.enabled }
    }

    /**
     * Synchronous non-blocking registration for ViewModel/Application startup without runBlocking.
     */
    fun registerImmediate(
        plugin: NexoPlugin,
        initialEnabled: Boolean = true,
    ): Result<PluginRecord> = synchronized(stateLock) {
        val id = plugin.metadata.id.trim()
        if (id.isEmpty()) {
            return@synchronized Result.failure(IllegalArgumentException("Plugin ID must not be blank"))
        }
        if (pluginsById.containsKey(id)) {
            return@synchronized Result.failure(IllegalStateException("Duplicate plugin ID '$id'"))
        }
        val initialState = if (initialEnabled) PluginState.ENABLED else PluginState.DISABLED
        val record = PluginRecord(
            metadata = plugin.metadata.copy(id = id),
            enabled = initialEnabled,
            state = initialState,
        )
        orderedIds.add(id)
        pluginsById[id] = plugin
        recordsById[id] = record
        publishLocked()
        Result.success(record)
    }

    suspend fun register(
        plugin: NexoPlugin,
        initialEnabled: Boolean = true,
    ): Result<PluginRecord> = mutex.withLock {
        val id = plugin.metadata.id.trim()
        if (id.isEmpty()) {
            return Result.failure(IllegalArgumentException("Plugin ID must not be blank"))
        }
        if (pluginsById.containsKey(id)) {
            return Result.failure(IllegalStateException("Duplicate plugin ID '$id'"))
        }

        val initialState = if (initialEnabled) PluginState.ENABLED else PluginState.DISABLED
        val record = PluginRecord(
            metadata = plugin.metadata.copy(id = id),
            enabled = initialEnabled,
            state = initialState,
        )
        orderedIds.add(id)
        pluginsById[id] = plugin
        recordsById[id] = record
        publishLocked()

        if (initialEnabled) {
            runCatching { plugin.onEnable() }.onFailure { err ->
                val errorRecord = record.copy(
                    state = PluginState.ERROR,
                    lastError = err.message ?: "Enable failed",
                )
                recordsById[id] = errorRecord
                publishLocked()
                return Result.success(errorRecord)
            }
        }
        return Result.success(record)
    }

    fun getPlugin(id: String): NexoPlugin? = pluginsById[id]

    fun getRecord(id: String): PluginRecord? = _plugins.value.firstOrNull { it.metadata.id == id }

    fun isEnabled(id: String): Boolean = getRecord(id)?.enabled == true

    suspend fun enable(id: String): Result<PluginRecord> {
        val plugin = mutex.withLock {
            val current = recordsById[id]
                ?: return Result.failure(NoSuchElementException("Plugin '$id' not registered"))
            if (current.enabled && current.state != PluginState.ERROR) {
                return Result.success(current)
            }
            pluginsById[id]!!
        }

        val enableResult = runCatching { plugin.onEnable() }
        return mutex.withLock {
            val current = recordsById[id]
                ?: return@withLock Result.failure(NoSuchElementException("Plugin '$id' removed"))
            val updated = if (enableResult.isSuccess) {
                current.copy(
                    enabled = true,
                    state = if (current.isRunning) current.state else PluginState.ENABLED,
                    lastError = null,
                )
            } else {
                current.copy(
                    enabled = true,
                    state = PluginState.ERROR,
                    lastError = enableResult.exceptionOrNull()?.message ?: "Enable failed",
                )
            }
            recordsById[id] = updated
            publishLocked()
            Result.success(updated)
        }
    }

    suspend fun disable(id: String): Result<PluginRecord> {
        val (plugin, wasRunning) = mutex.withLock {
            val current = recordsById[id]
                ?: return Result.failure(NoSuchElementException("Plugin '$id' not registered"))
            if (!current.enabled && current.state == PluginState.DISABLED) {
                return Result.success(current)
            }
            pluginsById[id]!! to current.isRunning
        }

        if (wasRunning) {
            mutex.withLock {
                recordsById[id]?.let {
                    recordsById[id] = it.copy(state = PluginState.STOPPING)
                    publishLocked()
                }
            }
            runCatching { plugin.onStop() }
        }
        val disableResult = runCatching { plugin.onDisable() }

        return mutex.withLock {
            val current = recordsById[id]
                ?: return@withLock Result.failure(NoSuchElementException("Plugin '$id' removed"))
            val updated = if (disableResult.isSuccess) {
                current.copy(
                    enabled = false,
                    state = PluginState.DISABLED,
                    statusMessage = null,
                    lastError = null,
                )
            } else {
                current.copy(
                    enabled = false,
                    state = PluginState.ERROR,
                    lastError = disableResult.exceptionOrNull()?.message ?: "Disable failed",
                )
            }
            recordsById[id] = updated
            publishLocked()
            Result.success(updated)
        }
    }

    suspend fun syncEnabledSet(disabledIds: Set<String>) {
        val snapshotIds = mutex.withLock { orderedIds.toList() }
        for (id in snapshotIds) {
            val shouldBeEnabled = id !in disabledIds
            val current = getRecord(id) ?: continue
            if (shouldBeEnabled && !current.enabled) {
                enable(id)
            } else if (!shouldBeEnabled && current.enabled) {
                disable(id)
            }
        }
    }

    suspend fun updateRuntimeState(
        id: String,
        state: PluginState,
        statusMessage: String? = null,
        lastError: String? = null,
    ) = mutex.withLock {
        val current = recordsById[id] ?: return@withLock
        val effectiveState = if (!current.enabled && state != PluginState.ERROR) {
            PluginState.DISABLED
        } else {
            state
        }
        recordsById[id] = current.copy(
            state = effectiveState,
            statusMessage = statusMessage,
            lastError = lastError,
        )
        publishLocked()
    }

    private fun publishLocked() {
        synchronized(stateLock) {
            _plugins.value = orderedIds.mapNotNull { recordsById[it] }
        }
    }
}
