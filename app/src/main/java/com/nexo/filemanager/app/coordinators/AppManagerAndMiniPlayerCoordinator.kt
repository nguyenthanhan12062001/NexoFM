package com.nexo.filemanager.app.coordinators

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import com.nexo.filemanager.app.MainUiEvent
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.app.runtime.NexoRuntimeManager
import com.nexo.filemanager.core.model.AudioMiniPlayerState
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.InstalledAppEntry
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.PluginRegistry
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.fileaccess.AppInventoryManager
import com.nexo.filemanager.index.CacheEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

internal class AppManagerAndMiniPlayerCoordinator(
    private val context: Context,
    private val prefsRepo: NexoPreferencesRepository,
    private val appInventory: AppInventoryManager,
    private val pluginRegistry: PluginRegistry,
    private val runtimeManager: NexoRuntimeManager,
    private val cacheEngine: CacheEngine,
    private val appPrefs: StateFlow<NexoAppPreferences>,
    private val installedApps: MutableStateFlow<List<InstalledAppEntry>>,
    private val appsLoading: MutableStateFlow<Boolean>,
    private val showSystemApps: MutableStateFlow<Boolean>,
    private val audioMiniState: MutableStateFlow<AudioMiniPlayerState>,
    private val events: MutableSharedFlow<MainUiEvent>,
    private val scope: CoroutineScope,
    private val onDismissPreview: () -> Unit,
    private val onOpenEntry: (FileEntry) -> Unit,
    private val onLoadDirectory: (String, Boolean) -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    private var miniMediaPlayer: MediaPlayer? = null
    private var miniAudioTickerJob: Job? = null
    private var miniAudioEntry: FileEntry? = null

    fun isPluginEnabled(pluginId: String): Boolean = pluginRegistry.isEnabled(pluginId)

    fun emitPluginDisabledSnackbar(pluginName: String) {
        events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.plugin_disabled_message, arrayOf(pluginName))))
    }

    fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        scope.launch {
            if (enabled) {
                prefsRepo.setPluginEnabled(pluginId, true)
                pluginRegistry.enable(pluginId)
            } else {
                runtimeManager.stopPluginRuntime(pluginId)
                pluginRegistry.disable(pluginId)
                prefsRepo.setPluginEnabled(pluginId, false)
            }
        }
    }

    fun toggleVaultEntry(entry: FileEntry) {
        if (!isPluginEnabled(BuiltInPluginIds.SAFE_VAULT)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_safe_vault, emptyArray()))
            return
        }
        scope.launch {
            val inVault = entry.path in appPrefs.value.vaultPaths
            if (inVault) {
                prefsRepo.removeVaultPath(entry.path)
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_vault_removed, emptyArray())))
            } else {
                prefsRepo.addVaultPath(entry.path)
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_vault_added, emptyArray())))
            }
        }
    }

    fun removeFromVault(path: String) {
        if (!isPluginEnabled(BuiltInPluginIds.SAFE_VAULT)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_safe_vault, emptyArray()))
            return
        }
        scope.launch {
            prefsRepo.removeVaultPath(path)
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_vault_removed, emptyArray())))
        }
    }

    fun loadInstalledApps(includeSystem: Boolean = showSystemApps.value) {
        if (!isPluginEnabled(BuiltInPluginIds.APP_MANAGER)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_app_manager, emptyArray()))
            return
        }
        showSystemApps.value = includeSystem
        scope.launch {
            appsLoading.value = true
            installedApps.value = appInventory.listLauncherApps(includeSystem)
            appsLoading.value = false
        }
    }

    fun backupInstalledApp(app: InstalledAppEntry) {
        scope.launch {
            val dest = appPrefs.value.archiveDirectory.ifBlank { "/storage/emulated/0/Download" }
            appInventory.backupApkToFolder(app, dest).onSuccess { file ->
                cacheEngine.invalidateDirectory(dest)
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_apk_backed_up, arrayOf(file.absolutePath))))
            }.onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun shareInstalledApp(app: InstalledAppEntry) {
        runCatching { appInventory.shareAppApk(app) }
    }

    fun openAppInfo(app: InstalledAppEntry) {
        runCatching { appInventory.openAppInfoSettings(app.packageName) }
    }

    fun openAppDataFolder(app: InstalledAppEntry) {
        val target = "/storage/emulated/0/Android/data/${app.packageName}"
        onLoadDirectory(target, true)
        events.tryEmit(MainUiEvent.NavigateToBrowse)
    }

    fun minimizeAudioPlayer(entry: FileEntry, positionMs: Int, durationMs: Int, isPlaying: Boolean) {
        onDismissPreview()
        stopMiniPlayerEngineOnly()
        miniAudioEntry = entry
        val player = MediaPlayer()
        miniMediaPlayer = player
        runCatching {
            if (entry.isSafUri) {
                player.setDataSource(context, Uri.parse(entry.path))
            } else {
                player.setDataSource(entry.path)
            }
            player.setOnPreparedListener { mp ->
                if (miniMediaPlayer !== mp) return@setOnPreparedListener
                val dur = mp.duration.takeIf { it > 0 } ?: durationMs.coerceAtLeast(1)
                val safePos = positionMs.coerceIn(0, dur)
                runCatching { mp.seekTo(safePos) }
                if (isPlaying) {
                    runCatching { mp.start() }
                }
                audioMiniState.value = AudioMiniPlayerState(
                    filePath = entry.path,
                    title = entry.name,
                    artist = File(entry.parentPath).name,
                    isPlaying = isPlaying,
                    positionMs = safePos.toLong(),
                    durationMs = dur.toLong(),
                    isMinimized = true,
                )
                if (isPlaying) startMiniAudioTicker()
            }
            player.setOnCompletionListener { mp ->
                if (miniMediaPlayer !== mp) return@setOnCompletionListener
                miniAudioTickerJob?.cancel()
                audioMiniState.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
            }
            player.prepareAsync()
        }.onFailure {
            closeMiniAudioPlayer()
        }
    }

    private fun startMiniAudioTicker() {
        miniAudioTickerJob?.cancel()
        miniAudioTickerJob = scope.launch {
            while (isActive) {
                val mp = miniMediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (!playing) break
                val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(audioMiniState.value.positionMs)
                audioMiniState.update { it.copy(positionMs = pos, isPlaying = true) }
                delay(350L)
            }
        }
    }

    fun toggleMiniAudioPlayPause() {
        val mp = miniMediaPlayer ?: return
        val cur = audioMiniState.value
        if (!cur.isActive) return
        if (cur.isPlaying) {
            runCatching { if (mp.isPlaying) mp.pause() }
            miniAudioTickerJob?.cancel()
            audioMiniState.update { it.copy(isPlaying = false) }
        } else {
            runCatching { mp.start() }
            audioMiniState.update { it.copy(isPlaying = true) }
            startMiniAudioTicker()
        }
    }

    fun expandMiniAudioPlayer() {
        val target = miniAudioEntry ?: return
        closeMiniAudioPlayer()
        onOpenEntry(target)
    }

    fun closeMiniAudioPlayer() {
        stopMiniPlayerEngineOnly()
        miniAudioEntry = null
        audioMiniState.value = AudioMiniPlayerState()
    }

    fun stopMiniPlayerEngineOnly() {
        miniAudioTickerJob?.cancel()
        miniAudioTickerJob = null
        val old = miniMediaPlayer
        miniMediaPlayer = null
        if (old != null) {
            runCatching { if (old.isPlaying) old.stop() }
            runCatching { old.release() }
        }
    }
}
