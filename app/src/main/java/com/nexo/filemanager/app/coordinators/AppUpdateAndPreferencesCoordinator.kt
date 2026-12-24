package com.nexo.filemanager.app.coordinators

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.nexo.filemanager.app.MainUiEvent
import com.nexo.filemanager.app.prefs.CustomFontImportResult
import com.nexo.filemanager.app.prefs.CustomFontStorage
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.designsystem.text.UiText
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import com.nexo.filemanager.fileaccess.GitHubAutoUpdater
import com.nexo.filemanager.fileaccess.ShizukuManager
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal class AppUpdateAndPreferencesCoordinator(
    private val context: Context,
    private val prefsRepo: NexoPreferencesRepository,
    private val autoUpdater: GitHubAutoUpdater,
    private val orchestrator: CentralTaskOrchestrator,
    private val fileOps: FileOperationsExecutor,
    private val shizukuManager: ShizukuManager,
    private val cacheEngine: CacheEngine,
    private val database: NexoIndexDatabase,
    private val appPrefs: MutableStateFlow<NexoAppPreferences>,
    private val browseListRaw: MutableStateFlow<BrowseListState>,
    private val browseFolderPrefs: MutableStateFlow<ActiveFolderDisplayState>,
    private val events: MutableSharedFlow<MainUiEvent>,
    private val scope: CoroutineScope,
    private val onLoadDirectory: (String, Boolean) -> Unit,
    private val onEnrichFolderSizes: (String, List<FileEntry>, Boolean) -> Unit,
    private val onCancelFolderSizeJob: () -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    private var pendingInstallApk: File? = null
    private var checkUpdateJob: Job? = null
    private var isDownloadingUpdate: Boolean = false

    fun checkUpdates() {
        if (checkUpdateJob?.isActive == true || isDownloadingUpdate) return
        checkUpdateJob = scope.launch {
            val channel = runCatching { prefsRepo.preferences.first().updateChannel }
                .getOrDefault(appPrefs.value.updateChannel)
            autoUpdater.checkForUpdate(channel, silent = false)
        }
    }

    fun setUpdateChannel(channel: UpdateChannel) {
        if (appPrefs.value.updateChannel == channel) return
        checkUpdateJob?.cancel()
        scope.launch {
            prefsRepo.setUpdateChannel(channel)
            autoUpdater.resetStatus()
            autoUpdater.checkForUpdate(channel, silent = false)
        }
    }

    fun downloadUpdate(available: UpdateStatus.UpdateAvailable) {
        if (isDownloadingUpdate) return
        isDownloadingUpdate = true
        orchestrator.submit(
            title = str(DesignR.string.task_downloading_update, arrayOf(available.release.versionName)),
            subtitle = available.release.apkName,
            group = TaskGroup.UPDATE_DOWNLOAD,
            priority = TaskPriority.USER_MUTATION,
        ) { ctx ->
            try {
                val result = autoUpdater.downloadAndVerify(available) { downloaded, total ->
                    val frac = if (total > 0) downloaded.toFloat() / total.toFloat() else 0f
                    ctx.updateProgress(frac, downloaded, total)
                }
                when (result) {
                    is UpdateStatus.ReadyToInstall -> {
                        events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_update_ready, emptyArray())))
                    }
                    is UpdateStatus.Error -> {
                        events.tryEmit(MainUiEvent.Snackbar(result.message))
                    }
                    else -> Unit
                }
            } finally {
                isDownloadingUpdate = false
            }
        }
    }

    fun installUpdateApk(apkFile: File) {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            autoUpdater.clearCachedUpdates()
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_apk_not_found, emptyArray())))
            return
        }
        if (!fileOps.canRequestPackageInstalls()) {
            pendingInstallApk = apkFile
            runCatching { fileOps.openInstallUnknownAppsSettings() }
                .onFailure {
                    events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_enable_unknown_apps, emptyArray())))
                }
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_allow_install_source, emptyArray())))
        } else {
            pendingInstallApk = null
            runCatching { fileOps.launchApkInstall(apkFile) }
                .onFailure { err ->
                    events.tryEmit(
                        MainUiEvent.Snackbar(
                            str(DesignR.string.msg_installer_launch_failed, arrayOf(err.message.orEmpty()))
                        )
                    )
                }
        }
    }

    fun resumePendingApkInstallIfAllowed() {
        val pending = pendingInstallApk ?: return
        if (fileOps.canRequestPackageInstalls()) {
            pendingInstallApk = null
            if (pending.exists() && pending.length() > 0L) {
                runCatching { fileOps.launchApkInstall(pending) }
                    .onFailure {
                        events.tryEmit(
                            MainUiEvent.Snackbar(
                                str(DesignR.string.msg_installer_open_error, arrayOf(it.message.orEmpty()))
                            )
                        )
                    }
            }
        }
    }

    fun clearUpdateCache() {
        pendingInstallApk = null
        autoUpdater.clearCachedUpdates()
    }

    fun openExternalUrl(url: String) {
        if (url.isBlank()) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure {
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_unable_open_link, emptyArray())))
        }
    }

    fun completeOnboarding() {
        appPrefs.update { it.copy(onboardingCompleted = true) }
        scope.launch { prefsRepo.completeOnboarding() }
    }

    fun markFeatureDiscovered(feature: String) {
        appPrefs.update { it.copy(discoveredFeatures = it.discoveredFeatures + feature) }
        scope.launch { prefsRepo.markFeatureDiscovered(feature) }
    }

    fun replayOnboarding() {
        appPrefs.update { it.copy(onboardingCompleted = false, discoveredFeatures = emptySet()) }
        scope.launch { prefsRepo.resetOnboardingAndDiscovery() }
    }

    fun buildAllFilesAccessIntent(): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
        } else null
    }

    fun requestShizukuPermission() {
        val granted = shizukuManager.requestPermission()
        if (granted) {
            scope.launch {
                prefsRepo.setUseShizuku(true)
                val currentPath = browseListRaw.value.currentPath
                cacheEngine.invalidateDirectory(currentPath)
                onLoadDirectory(currentPath, true)
            }
        }
    }

    fun openShizukuApp() {
        shizukuManager.openShizukuApp()
    }

    fun setUseShizuku(enabled: Boolean) {
        scope.launch {
            prefsRepo.setUseShizuku(enabled)
            if (enabled) {
                shizukuManager.ensureServiceBoundAsync()
            } else {
                shizukuManager.unbindUserService()
            }
            val currentPath = browseListRaw.value.currentPath
            cacheEngine.invalidateDirectory(currentPath)
            onLoadDirectory(currentPath, true)
        }
    }

    suspend fun importCustomFont(
        slot: CustomFontSlot,
        uriString: String,
    ): UiText = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return@withContext UiText.StringResource(DesignR.string.settings_font_error_invalid)
        val currentConfig = appPrefs.value.toCustomFontConfig()
        val oldSlotPath = currentConfig.pathFor(slot)
        when (
            val result = CustomFontStorage.importFromUri(
                context = context,
                uri = uri,
                slot = slot,
                oldSlotPath = oldSlotPath,
            )
        ) {
            is CustomFontImportResult.Success -> {
                prefsRepo.saveCustomFontSlot(
                    slot = slot,
                    filePath = result.filePath,
                    displayName = if (slot == CustomFontSlot.REGULAR) result.displayName else null,
                    isVariableWeight = if (slot == CustomFontSlot.REGULAR) result.isVariableWeight else null,
                )
                UiText.StringResource(DesignR.string.settings_font_import_success, result.displayName)
            }
            CustomFontImportResult.TooLarge ->
                UiText.StringResource(DesignR.string.settings_font_error_too_large)
            CustomFontImportResult.InvalidFormat ->
                UiText.StringResource(DesignR.string.settings_font_error_invalid)
            CustomFontImportResult.IoError ->
                UiText.StringResource(DesignR.string.settings_font_error_io)
        }
    }

    suspend fun clearCustomFontSlot(slot: CustomFontSlot) {
        withContext(Dispatchers.IO) {
            val currentPath = appPrefs.value.toCustomFontConfig().pathFor(slot)
            if (slot == CustomFontSlot.REGULAR) {
                CustomFontStorage.clearAllFonts(context)
            } else {
                CustomFontStorage.deleteOwnedFile(context, currentPath)
            }
            prefsRepo.clearCustomFontSlot(slot)
        }
    }

    suspend fun resetCustomFont(): UiText = withContext(Dispatchers.IO) {
        CustomFontStorage.clearAllFonts(context)
        prefsRepo.resetCustomFont()
        UiText.StringResource(DesignR.string.settings_font_reset_success)
    }

    fun setShowHiddenFiles(v: Boolean) {
        scope.launch(Dispatchers.IO) {
            prefsRepo.setShowHiddenFiles(v)
            val currentPath = browseListRaw.value.currentPath
            val folderPrefs = browseFolderPrefs.value
            database.saveFolderPreference(
                FolderPreference(currentPath, folderPrefs.viewMode, folderPrefs.sortSpec, v)
            )
            browseFolderPrefs.update { it.copy(showHidden = v) }
            cacheEngine.invalidateDirectory(currentPath)
            onLoadDirectory(currentPath, true)
        }
    }

    fun setDefaultViewMode(v: String) {
        scope.launch {
            prefsRepo.setDefaultViewMode(v)
            val mode = runCatching { ViewMode.valueOf(v) }.getOrNull()
            if (mode != null) {
                browseFolderPrefs.update { it.copy(viewMode = mode) }
            }
        }
    }

    fun setShowFolderSizes(v: Boolean) {
        scope.launch {
            prefsRepo.setShowFolderSizes(v)
            if (v) {
                val st = browseListRaw.value
                onEnrichFolderSizes(st.currentPath, st.entries, browseFolderPrefs.value.showHidden)
            } else {
                onCancelFolderSizeJob()
            }
        }
    }

    fun toggleShowFolderSizes() {
        setShowFolderSizes(!appPrefs.value.showFolderSizes)
    }
}
