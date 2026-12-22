package com.nexo.filemanager.feature.settings

import com.nexo.filemanager.core.diagnostics.BenchmarkPreset
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.model.NexoStorageCategory
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.text.UiText
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.designsystem.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

enum class SettingsStringKey {
    SOURCE_DIRECTORY,
    EXTERNAL_STORAGE_ACTION,
    STORAGE_OPEN_ACTION,
    FILE_OPEN_ACTION,
    BACK_BUTTON_BEHAVIOR,
    ARCHIVE_DIRECTORY,
    TOOLBAR_COLOR,
    FILE_ICON_THEME,
    FOLDER_COLOR,
    LIST_ITEM_SIZE,
    FONT_SIZE,
    BACKGROUND_STYLE,
    DEFAULT_SORT_FIELD,
    DEFAULT_SORT_DIRECTION,
    DEFAULT_VIEW_MODE,
    DEFAULT_CHARACTER_ENCODING,
    SEVEN_ZIP_METHOD,
}

enum class SettingsBooleanKey {
    CONFIRM_BEFORE_CANCEL,
    CONFIRM_BEFORE_OVERWRITE,
    DELETE_AFTER_COMPRESSION,
    INTERACTIVE_PASTE,
    USE_CUSTOM_ARCHIVE_DIR,
    SHOW_FAB,
    TRANSPARENT_ADD_BUTTONS,
    ENABLE_ANIMATIONS,
    ENABLE_FAST_SCROLL,
    SHOW_FAVORITES_PANEL,
    SHOW_PARENT_DIRECTORY,
    SHOW_HIDDEN_FILES,
    SHOW_FILE_SIZE,
    SHOW_FILE_DATE,
    SHOW_FILE_TIME,
    SHOW_THUMBNAILS,
    PDF_THUMBNAILS,
    VIDEO_THUMBNAILS,
    MUSIC_ARTWORK,
    APK_ICONS,
    SHOW_FOLDER_SIZES,
    OPEN_FILES_DIRECTLY_FROM_ARCHIVE,
    FORCE_ALL_COMPRESSION_LEVELS,
    SOLID_COMPRESSION,
    COMBINE_PIPELINE_OPERATIONS,
    APP_LOCK_ENABLED,
    BIOMETRIC_UNLOCK_ENABLED,
}

enum class SettingsIntKey {
    TRASH_RETENTION_DAYS,
    SEVEN_ZIP_COMPRESSION_LEVEL,
    ZIP_COMPRESSION_LEVEL,
    COMPRESSION_PARALLELISM,
    VAULT_AUTO_LOCK_TIMEOUT_MINUTES,
}

interface SettingsRepository {
    val settingsState: Flow<SettingsUiState>
    val indexProgress: StateFlow<IndexProgress>
    val storageBreakdown: StateFlow<NexoStorageBreakdown>

    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setLanguageTag(tag: String)
    suspend fun setVerifyAfterCopy(enabled: Boolean)
    suspend fun setBoostFrequentSearch(enabled: Boolean)
    suspend fun setSaveSearchHistory(enabled: Boolean)
    suspend fun clearCache()
    suspend fun rebuildIndex()
    suspend fun setUpdateChannel(channel: UpdateChannel)
    suspend fun checkUpdates()
    suspend fun downloadUpdate(update: UpdateStatus.UpdateAvailable)
    fun installUpdateApk(file: File)
    suspend fun clearUpdateCache()
    fun openExternalUrl(url: String)
    suspend fun restoreTrashEntry(entry: TrashEntry)
    suspend fun deleteTrashForever(entry: TrashEntry)
    suspend fun restoreAllTrash()
    suspend fun clearAllTrash()
    suspend fun replayOnboarding()
    suspend fun wipeAllAppData(includeSafeVault: Boolean)
    fun requestShizukuPermission()
    fun openShizukuApp()
    suspend fun setUseShizuku(enabled: Boolean)
    suspend fun setStringPref(key: SettingsStringKey, value: String)
    suspend fun setBooleanPref(key: SettingsBooleanKey, value: Boolean)
    suspend fun setIntPref(key: SettingsIntKey, value: Int)
    suspend fun disableAppLock()
    suspend fun refreshStorageBreakdown()
    suspend fun clearStorageCategory(category: NexoStorageCategory)
    suspend fun clearAllRegenerableCaches()
    suspend fun setFeatureFlag(flagId: String, enabled: Boolean)
    fun selectDiagnosticsPreset(preset: BenchmarkPreset)
    suspend fun runDiagnosticsBenchmark(preset: BenchmarkPreset)
    fun shareDiagnosticsReport(report: String)
    suspend fun loadOpenSourceLicenses()
    suspend fun importCustomFont(slot: CustomFontSlot, uriString: String): UiText? = null
    suspend fun clearCustomFontSlot(slot: CustomFontSlot) {}
    suspend fun resetCustomFont(): UiText? = null
}

sealed interface SettingsUiAction {
    data object Back : SettingsUiAction
    data class ChangeThemeMode(val mode: ThemeMode) : SettingsUiAction
    data class ToggleDynamicColor(val enabled: Boolean) : SettingsUiAction
    data class ChangeLanguage(val tag: String) : SettingsUiAction
    data class ToggleVerifyCopy(val enabled: Boolean) : SettingsUiAction
    data class ToggleBoostFrequent(val enabled: Boolean) : SettingsUiAction
    data class ToggleSaveHistory(val enabled: Boolean) : SettingsUiAction
    data object ClearCache : SettingsUiAction
    data object RebuildIndex : SettingsUiAction
    data class ChangeUpdateChannel(val channel: UpdateChannel) : SettingsUiAction
    data object CheckUpdates : SettingsUiAction
    data class DownloadUpdate(val update: UpdateStatus.UpdateAvailable) : SettingsUiAction
    data class InstallUpdate(val file: File) : SettingsUiAction
    data object ClearUpdateCache : SettingsUiAction
    data class OpenReleaseUrl(val url: String) : SettingsUiAction
    data class RestoreTrashEntry(val entry: TrashEntry) : SettingsUiAction
    data class DeleteTrashForever(val entry: TrashEntry) : SettingsUiAction
    data object RestoreAllTrash : SettingsUiAction
    data object ClearAllTrash : SettingsUiAction
    data object ReplayOnboarding : SettingsUiAction
    data class WipeDevice(val includeSafeVault: Boolean) : SettingsUiAction
    data object RequestShizukuPermission : SettingsUiAction
    data object OpenShizukuApp : SettingsUiAction
    data class ToggleUseShizuku(val enabled: Boolean) : SettingsUiAction
    data object GrantStoragePermission : SettingsUiAction
    data object AddSafFolder : SettingsUiAction
    data class SetString(val key: SettingsStringKey, val value: String) : SettingsUiAction
    data class SetBoolean(val key: SettingsBooleanKey, val value: Boolean) : SettingsUiAction
    data class SetInt(val key: SettingsIntKey, val value: Int) : SettingsUiAction
    data object OpenSetupPinWizard : SettingsUiAction
    data object DisableAppLock : SettingsUiAction
    data object OpenSafeVault : SettingsUiAction
    data object OpenPluginCenter : SettingsUiAction
    data object RefreshStorageBreakdown : SettingsUiAction
    data class ClearStorageCategory(val category: NexoStorageCategory) : SettingsUiAction
    data object ClearAllRegenerableCaches : SettingsUiAction
    data class ToggleFeatureFlag(val flagId: String, val enabled: Boolean) : SettingsUiAction
    data class SelectDiagnosticsPreset(val preset: BenchmarkPreset) : SettingsUiAction
    data class RunDiagnosticsBenchmark(val preset: BenchmarkPreset) : SettingsUiAction
    data class ShareDiagnosticsReport(val report: String) : SettingsUiAction
    data object LoadLicenses : SettingsUiAction
    data class ImportCustomFont(val slot: CustomFontSlot, val uriString: String) : SettingsUiAction
    data class ClearCustomFontSlot(val slot: CustomFontSlot) : SettingsUiAction
    data object ResetCustomFont : SettingsUiAction
}

sealed interface SettingsUiEvent {
    data object NavigateBack : SettingsUiEvent
    data class LanguageChanged(val tag: String) : SettingsUiEvent
    data object GrantStoragePermissionRequested : SettingsUiEvent
    data object AddSafFolderRequested : SettingsUiEvent
    data object OpenSetupPinWizardRequested : SettingsUiEvent
    data object OpenSafeVaultRequested : SettingsUiEvent
    data object OpenPluginCenterRequested : SettingsUiEvent
    data class Feedback(val text: UiText) : SettingsUiEvent
}
