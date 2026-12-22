package com.nexo.filemanager.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexo.filemanager.core.coroutines.DispatcherProvider
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repository: SettingsRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val _events = MutableSharedFlow<SettingsUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<SettingsUiEvent> = _events.asSharedFlow()

    val uiState: StateFlow<SettingsUiState> = repository.settingsState.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    val indexProgress: StateFlow<IndexProgress> = repository.indexProgress
    val storageBreakdown: StateFlow<NexoStorageBreakdown> = repository.storageBreakdown

    fun onAction(action: SettingsUiAction) {
        when (action) {
            SettingsUiAction.Back -> _events.tryEmit(SettingsUiEvent.NavigateBack)
            is SettingsUiAction.ChangeThemeMode -> launchIo { repository.setThemeMode(action.mode) }
            is SettingsUiAction.ToggleDynamicColor -> launchIo { repository.setDynamicColor(action.enabled) }
            is SettingsUiAction.ChangeLanguage -> {
                viewModelScope.launch(dispatchers.io) {
                    repository.setLanguageTag(action.tag)
                    _events.emit(SettingsUiEvent.LanguageChanged(action.tag))
                }
            }
            is SettingsUiAction.ToggleVerifyCopy -> launchIo { repository.setVerifyAfterCopy(action.enabled) }
            is SettingsUiAction.ToggleBoostFrequent -> launchIo { repository.setBoostFrequentSearch(action.enabled) }
            is SettingsUiAction.ToggleSaveHistory -> launchIo { repository.setSaveSearchHistory(action.enabled) }
            SettingsUiAction.ClearCache -> launchIo { repository.clearCache() }
            SettingsUiAction.RebuildIndex -> launchIo { repository.rebuildIndex() }
            is SettingsUiAction.ChangeUpdateChannel -> launchIo { repository.setUpdateChannel(action.channel) }
            SettingsUiAction.CheckUpdates -> launchIo { repository.checkUpdates() }
            is SettingsUiAction.DownloadUpdate -> launchIo { repository.downloadUpdate(action.update) }
            is SettingsUiAction.InstallUpdate -> repository.installUpdateApk(action.file)
            SettingsUiAction.ClearUpdateCache -> launchIo { repository.clearUpdateCache() }
            is SettingsUiAction.OpenReleaseUrl -> repository.openExternalUrl(action.url)
            is SettingsUiAction.RestoreTrashEntry -> launchIo { repository.restoreTrashEntry(action.entry) }
            is SettingsUiAction.DeleteTrashForever -> launchIo { repository.deleteTrashForever(action.entry) }
            SettingsUiAction.RestoreAllTrash -> launchIo { repository.restoreAllTrash() }
            SettingsUiAction.ClearAllTrash -> launchIo { repository.clearAllTrash() }
            SettingsUiAction.ReplayOnboarding -> {
                viewModelScope.launch(dispatchers.io) {
                    repository.replayOnboarding()
                    _events.emit(SettingsUiEvent.NavigateBack)
                }
            }
            is SettingsUiAction.WipeDevice -> launchIo { repository.wipeAllAppData(action.includeSafeVault) }
            SettingsUiAction.RequestShizukuPermission -> repository.requestShizukuPermission()
            SettingsUiAction.OpenShizukuApp -> repository.openShizukuApp()
            is SettingsUiAction.ToggleUseShizuku -> launchIo { repository.setUseShizuku(action.enabled) }
            SettingsUiAction.GrantStoragePermission -> _events.tryEmit(SettingsUiEvent.GrantStoragePermissionRequested)
            SettingsUiAction.AddSafFolder -> _events.tryEmit(SettingsUiEvent.AddSafFolderRequested)
            is SettingsUiAction.SetString -> launchIo { repository.setStringPref(action.key, action.value) }
            is SettingsUiAction.SetBoolean -> launchIo { repository.setBooleanPref(action.key, action.value) }
            is SettingsUiAction.SetInt -> launchIo { repository.setIntPref(action.key, action.value) }
            SettingsUiAction.OpenSetupPinWizard -> _events.tryEmit(SettingsUiEvent.OpenSetupPinWizardRequested)
            SettingsUiAction.DisableAppLock -> launchIo { repository.disableAppLock() }
            SettingsUiAction.OpenSafeVault -> _events.tryEmit(SettingsUiEvent.OpenSafeVaultRequested)
            SettingsUiAction.OpenPluginCenter -> _events.tryEmit(SettingsUiEvent.OpenPluginCenterRequested)
            SettingsUiAction.RefreshStorageBreakdown -> launchIo { repository.refreshStorageBreakdown() }
            is SettingsUiAction.ClearStorageCategory -> launchIo { repository.clearStorageCategory(action.category) }
            SettingsUiAction.ClearAllRegenerableCaches -> launchIo { repository.clearAllRegenerableCaches() }
            is SettingsUiAction.ToggleFeatureFlag -> launchIo { repository.setFeatureFlag(action.flagId, action.enabled) }
            is SettingsUiAction.SelectDiagnosticsPreset -> repository.selectDiagnosticsPreset(action.preset)
            is SettingsUiAction.RunDiagnosticsBenchmark -> launchIo { repository.runDiagnosticsBenchmark(action.preset) }
            is SettingsUiAction.ShareDiagnosticsReport -> repository.shareDiagnosticsReport(action.report)
            SettingsUiAction.LoadLicenses -> launchIo { repository.loadOpenSourceLicenses() }
            is SettingsUiAction.ImportCustomFont -> {
                viewModelScope.launch(dispatchers.io) {
                    val feedback = repository.importCustomFont(action.slot, action.uriString)
                    if (feedback != null) _events.emit(SettingsUiEvent.Feedback(feedback))
                }
            }
            is SettingsUiAction.ClearCustomFontSlot -> launchIo { repository.clearCustomFontSlot(action.slot) }
            SettingsUiAction.ResetCustomFont -> {
                viewModelScope.launch(dispatchers.io) {
                    val feedback = repository.resetCustomFont()
                    if (feedback != null) _events.emit(SettingsUiEvent.Feedback(feedback))
                }
            }
        }
    }

    private fun launchIo(block: suspend () -> Unit) {
        viewModelScope.launch(dispatchers.io) { block() }
    }
}
