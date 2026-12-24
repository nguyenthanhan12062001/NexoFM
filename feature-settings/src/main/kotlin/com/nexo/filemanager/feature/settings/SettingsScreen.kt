package com.nexo.filemanager.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.diagnostics.BenchmarkPreset
import com.nexo.filemanager.core.diagnostics.DiagnosticsBenchmarkUiState
import com.nexo.filemanager.core.diagnostics.OpenSourceLicenseItem
import com.nexo.filemanager.core.features.FeatureFlagState
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.model.NexoStorageCategory
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.CustomFontConfig
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.ThemeMode
import kotlinx.coroutines.flow.StateFlow
import java.io.File

enum class SettingsSubPage {
    HUB,
    GENERAL,
    INTERFACE,
    FILE_MANAGEMENT,
    COMPRESSION,
    APPEARANCE,
    INDEXING,
    NEXO_STORAGE,
    ACCESS,
    SECURITY,
    UPDATES,
    TRASH,
    FEATURE_FLAGS,
    LICENSES,
    ABOUT,
    DEVELOPER_CONSOLE,
}

data class AppLanguageOption(val tag: String, val displayName: String)

val SUPPORTED_LANGUAGES = listOf(
    AppLanguageOption("", "System Default"),
    AppLanguageOption("vi", "Tiếng Việt"),
    AppLanguageOption("en", "English"),
    AppLanguageOption("in", "Bahasa Indonesia"),
    AppLanguageOption("es", "Español"),
    AppLanguageOption("fr", "Français"),
    AppLanguageOption("de", "Deutsch"),
    AppLanguageOption("ja", "日本語"),
    AppLanguageOption("ko", "한국어"),
    AppLanguageOption("zh-CN", "简体中文"),
    AppLanguageOption("pt-BR", "Português (Brasil)"),
)

@Immutable
data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val selectedLanguageTag: String = "",
    val verifyAfterCopy: Boolean = false,
    val boostFrequentSearch: Boolean = true,
    val saveSearchHistory: Boolean = true,
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    val updateStatus: UpdateStatus = UpdateStatus.Idle,
    val appVersionName: String = "1.0.0",
    val appVersionCode: Int = 10000,
    val trashEntries: List<TrashEntry> = emptyList(),
    val trashRetentionDays: Int = 14,
    val shizukuStatus: ShizukuStatusSnapshot = ShizukuStatusSnapshot(),
    val indexProgress: IndexProgress = IndexProgress(),
    val hasStoragePermission: Boolean = true,

    // General
    val sourceDirectory: String = "/storage/emulated/0",
    val externalStorageAction: String = "Browse",
    val storageOpenAction: String = "Open",
    val fileOpenAction: String = "View",
    val confirmBeforeCancel: Boolean = true,
    val confirmBeforeOverwrite: Boolean = true,
    val backButtonBehavior: String = "Parent Folder",
    val deleteAfterCompression: Boolean = false,
    val interactivePaste: Boolean = true,
    val useCustomArchiveDir: Boolean = false,
    val archiveDirectory: String = "/storage/emulated/0/Download",

    // Interface
    val toolbarColor: String = "Default",
    val fileIconTheme: String = "Modern",
    val folderColor: String = "Default",
    val showFab: Boolean = true,
    val transparentAddButtons: Boolean = false,
    val listItemSize: String = "Medium",
    val fontSize: String = "Normal",
    val customFontConfig: CustomFontConfig = CustomFontConfig(),
    val backgroundStyle: String = "Default",
    val customBackgroundPath: String = "",
    val enableAnimations: Boolean = true,
    val enableFastScroll: Boolean = true,
    val showFavoritesPanel: Boolean = true,

    // File Management
    val defaultSortField: String = "NAME",
    val defaultSortDirection: String = "ASCENDING",
    val showParentDirectory: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val defaultViewMode: String = "DETAILS",
    val showFileSize: Boolean = true,
    val showFileDate: Boolean = true,
    val showFileTime: Boolean = false,
    val showThumbnails: Boolean = true,
    val pdfThumbnails: Boolean = true,
    val videoThumbnails: Boolean = true,
    val musicArtwork: Boolean = true,
    val apkIcons: Boolean = true,
    val showFolderSizes: Boolean = false,

    // Compression
    val openFilesDirectlyFromArchive: Boolean = true,
    val sevenZipCompressionLevel: Int = 5,
    val zipCompressionLevel: Int = 6,
    val forceAllCompressionLevels: Boolean = false,
    val defaultCharacterEncoding: String = "UTF-8",
    val compressionParallelism: Int = 4,
    val sevenZipMethod: String = "LZMA2",
    val solidCompression: Boolean = true,
    val combinePipelineOperations: Boolean = true,

    // Security & Vault
    val appLockEnabled: Boolean = false,
    val biometricUnlockEnabled: Boolean = false,
    val hasPinConfigured: Boolean = false,
    val securityQuestionSummary: String = "",
    val vaultItemCount: Int = 0,

    // Plugins
    val enabledPluginCount: Int = 6,
    val totalPluginCount: Int = 6,
    val isSafeVaultEnabled: Boolean = true,

    // Nexo Storage
    val storageBreakdown: NexoStorageBreakdown = NexoStorageBreakdown(),

    // Security Auto-Lock, Feature Flags, Diagnostics, Licenses, Wipe
    val vaultAutoLockTimeoutMinutes: Int = 5,
    val featureFlags: List<FeatureFlagState> = emptyList(),
    val licenses: List<OpenSourceLicenseItem> = emptyList(),
    val diagnosticsState: DiagnosticsBenchmarkUiState = DiagnosticsBenchmarkUiState(),
    val cachedBytesForWipe: Long = 0L,
    val indexDbBytesForWipe: Long = 0L,

    // Hidden Developer Console & Hacker Theme Reward
    val developerModeUnlocked: Boolean = false,
    val hackerAccentVariant: String = "Green",
    val hackerCursorEnabled: Boolean = true,
)

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onAction: (SettingsUiAction) -> Unit,
    indexProgressFlow: StateFlow<IndexProgress>? = null,
    storageBreakdownFlow: StateFlow<NexoStorageBreakdown>? = null,
    developerStateFlow: StateFlow<DeveloperConsoleUiState>? = null,
    developerCallbacks: DeveloperConsoleCallbacks = DeveloperConsoleCallbacks(),
    initialSubPage: SettingsSubPage = SettingsSubPage.HUB,
    modifier: Modifier = Modifier,
) {
    SettingsScreen(
        state = state,
        onBack = { onAction(SettingsUiAction.Back) },
        onChangeThemeMode = { onAction(SettingsUiAction.ChangeThemeMode(it)) },
        onToggleDynamicColor = { onAction(SettingsUiAction.ToggleDynamicColor(it)) },
        onChangeLanguage = { onAction(SettingsUiAction.ChangeLanguage(it)) },
        onToggleVerifyCopy = { onAction(SettingsUiAction.ToggleVerifyCopy(it)) },
        onToggleBoostFrequent = { onAction(SettingsUiAction.ToggleBoostFrequent(it)) },
        onToggleSaveHistory = { onAction(SettingsUiAction.ToggleSaveHistory(it)) },
        onClearCache = { onAction(SettingsUiAction.ClearCache) },
        onRebuildIndex = { onAction(SettingsUiAction.RebuildIndex) },
        onChangeUpdateChannel = { onAction(SettingsUiAction.ChangeUpdateChannel(it)) },
        onCheckUpdates = { onAction(SettingsUiAction.CheckUpdates) },
        onDownloadUpdate = { onAction(SettingsUiAction.DownloadUpdate(it)) },
        onInstallUpdate = { onAction(SettingsUiAction.InstallUpdate(it)) },
        onRestoreTrashEntry = { onAction(SettingsUiAction.RestoreTrashEntry(it)) },
        onDeleteTrashForever = { onAction(SettingsUiAction.DeleteTrashForever(it)) },
        onRestoreAllTrash = { onAction(SettingsUiAction.RestoreAllTrash) },
        onClearAllTrash = { onAction(SettingsUiAction.ClearAllTrash) },
        onReplayOnboarding = { onAction(SettingsUiAction.ReplayOnboarding) },
        onWipeAllData = { onAction(SettingsUiAction.WipeDevice(includeSafeVault = false)) },
        onRequestShizukuPermission = { onAction(SettingsUiAction.RequestShizukuPermission) },
        onOpenShizukuApp = { onAction(SettingsUiAction.OpenShizukuApp) },
        onToggleUseShizuku = { onAction(SettingsUiAction.ToggleUseShizuku(it)) },
        onGrantStoragePermission = { onAction(SettingsUiAction.GrantStoragePermission) },
        onAddSafFolder = { onAction(SettingsUiAction.AddSafFolder) },
        onClearUpdateCache = { onAction(SettingsUiAction.ClearUpdateCache) },
        onOpenReleaseUrl = { onAction(SettingsUiAction.OpenReleaseUrl(it)) },
        onSetSourceDirectory = { onAction(SettingsUiAction.SetString(SettingsStringKey.SOURCE_DIRECTORY, it)) },
        onSetExternalStorageAction = { onAction(SettingsUiAction.SetString(SettingsStringKey.EXTERNAL_STORAGE_ACTION, it)) },
        onSetStorageOpenAction = { onAction(SettingsUiAction.SetString(SettingsStringKey.STORAGE_OPEN_ACTION, it)) },
        onSetFileOpenAction = { onAction(SettingsUiAction.SetString(SettingsStringKey.FILE_OPEN_ACTION, it)) },
        onSetConfirmBeforeCancel = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.CONFIRM_BEFORE_CANCEL, it)) },
        onSetConfirmBeforeOverwrite = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.CONFIRM_BEFORE_OVERWRITE, it)) },
        onSetBackButtonBehavior = { onAction(SettingsUiAction.SetString(SettingsStringKey.BACK_BUTTON_BEHAVIOR, it)) },
        onSetDeleteAfterCompression = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.DELETE_AFTER_COMPRESSION, it)) },
        onSetInteractivePaste = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.INTERACTIVE_PASTE, it)) },
        onSetUseCustomArchiveDir = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.USE_CUSTOM_ARCHIVE_DIR, it)) },
        onSetArchiveDirectory = { onAction(SettingsUiAction.SetString(SettingsStringKey.ARCHIVE_DIRECTORY, it)) },
        onSetToolbarColor = { onAction(SettingsUiAction.SetString(SettingsStringKey.TOOLBAR_COLOR, it)) },
        onSetFileIconTheme = { onAction(SettingsUiAction.SetString(SettingsStringKey.FILE_ICON_THEME, it)) },
        onSetFolderColor = { onAction(SettingsUiAction.SetString(SettingsStringKey.FOLDER_COLOR, it)) },
        onSetShowFab = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SHOW_FAB, it)) },
        onSetTransparentAddButtons = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.TRANSPARENT_ADD_BUTTONS, it)) },
        onSetListItemSize = { onAction(SettingsUiAction.SetString(SettingsStringKey.LIST_ITEM_SIZE, it)) },
        onSetFontSize = { onAction(SettingsUiAction.SetString(SettingsStringKey.FONT_SIZE, it)) },
        onImportCustomFont = { slot, uri -> onAction(SettingsUiAction.ImportCustomFont(slot, uri)) },
        onClearCustomFontSlot = { slot -> onAction(SettingsUiAction.ClearCustomFontSlot(slot)) },
        onResetCustomFont = { onAction(SettingsUiAction.ResetCustomFont) },
        onSetBackgroundStyle = { onAction(SettingsUiAction.SetString(SettingsStringKey.BACKGROUND_STYLE, it)) },
        onSetEnableAnimations = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.ENABLE_ANIMATIONS, it)) },
        onSetEnableFastScroll = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.ENABLE_FAST_SCROLL, it)) },
        onSetShowFavoritesPanel = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SHOW_FAVORITES_PANEL, it)) },
        onSetDefaultSortField = { onAction(SettingsUiAction.SetString(SettingsStringKey.DEFAULT_SORT_FIELD, it)) },
        onSetDefaultSortDirection = { onAction(SettingsUiAction.SetString(SettingsStringKey.DEFAULT_SORT_DIRECTION, it)) },
        onSetShowParentDirectory = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SHOW_PARENT_DIRECTORY, it)) },
        onSetShowHiddenFiles = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SHOW_HIDDEN_FILES, it)) },
        onSetDefaultViewMode = { onAction(SettingsUiAction.SetString(SettingsStringKey.DEFAULT_VIEW_MODE, it)) },
        onSetShowFileSize = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SHOW_FILE_SIZE, it)) },
        onSetShowFileDate = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SHOW_FILE_DATE, it)) },
        onSetShowFileTime = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SHOW_FILE_TIME, it)) },
        onSetShowThumbnails = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SHOW_THUMBNAILS, it)) },
        onSetPdfThumbnails = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.PDF_THUMBNAILS, it)) },
        onSetVideoThumbnails = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.VIDEO_THUMBNAILS, it)) },
        onSetMusicArtwork = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.MUSIC_ARTWORK, it)) },
        onSetApkIcons = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.APK_ICONS, it)) },
        onSetShowFolderSizes = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SHOW_FOLDER_SIZES, it)) },
        onSetTrashRetentionDays = { onAction(SettingsUiAction.SetInt(SettingsIntKey.TRASH_RETENTION_DAYS, it)) },
        onSetOpenFilesDirectlyFromArchive = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.OPEN_FILES_DIRECTLY_FROM_ARCHIVE, it)) },
        onSetSevenZipCompressionLevel = { onAction(SettingsUiAction.SetInt(SettingsIntKey.SEVEN_ZIP_COMPRESSION_LEVEL, it)) },
        onSetZipCompressionLevel = { onAction(SettingsUiAction.SetInt(SettingsIntKey.ZIP_COMPRESSION_LEVEL, it)) },
        onSetForceAllCompressionLevels = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.FORCE_ALL_COMPRESSION_LEVELS, it)) },
        onSetDefaultCharacterEncoding = { onAction(SettingsUiAction.SetString(SettingsStringKey.DEFAULT_CHARACTER_ENCODING, it)) },
        onSetCompressionParallelism = { onAction(SettingsUiAction.SetInt(SettingsIntKey.COMPRESSION_PARALLELISM, it)) },
        onSetSevenZipMethod = { onAction(SettingsUiAction.SetString(SettingsStringKey.SEVEN_ZIP_METHOD, it)) },
        onSetSolidCompression = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SOLID_COMPRESSION, it)) },
        onSetCombinePipelineOperations = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.COMBINE_PIPELINE_OPERATIONS, it)) },
        onSetAppLockEnabled = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.APP_LOCK_ENABLED, it)) },
        onSetBiometricUnlockEnabled = { onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.BIOMETRIC_UNLOCK_ENABLED, it)) },
        onOpenSetupPinWizard = { onAction(SettingsUiAction.OpenSetupPinWizard) },
        onDisableAppLock = { onAction(SettingsUiAction.DisableAppLock) },
        onOpenSafeVault = { onAction(SettingsUiAction.OpenSafeVault) },
        onOpenPluginCenter = { onAction(SettingsUiAction.OpenPluginCenter) },
        onRefreshStorageBreakdown = { onAction(SettingsUiAction.RefreshStorageBreakdown) },
        onClearStorageCategory = { onAction(SettingsUiAction.ClearStorageCategory(it)) },
        onClearAllRegenerableCaches = { onAction(SettingsUiAction.ClearAllRegenerableCaches) },
        onSetVaultAutoLockTimeout = { onAction(SettingsUiAction.SetInt(SettingsIntKey.VAULT_AUTO_LOCK_TIMEOUT_MINUTES, it)) },
        onToggleFeatureFlag = { id, enabled -> onAction(SettingsUiAction.ToggleFeatureFlag(id, enabled)) },
        onSelectDiagnosticsPreset = { onAction(SettingsUiAction.SelectDiagnosticsPreset(it)) },
        onRunDiagnosticsBenchmark = { onAction(SettingsUiAction.RunDiagnosticsBenchmark(it)) },
        onShareDiagnosticsReport = { onAction(SettingsUiAction.ShareDiagnosticsReport(it)) },
        onLoadLicenses = { onAction(SettingsUiAction.LoadLicenses) },
        onWipeDeviceWithOptions = { onAction(SettingsUiAction.WipeDevice(it)) },
        indexProgressFlow = indexProgressFlow,
        storageBreakdownFlow = storageBreakdownFlow,
        developerStateFlow = developerStateFlow,
        developerCallbacks = developerCallbacks,
        initialSubPage = initialSubPage,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onChangeLanguage: (String) -> Unit,
    onToggleVerifyCopy: (Boolean) -> Unit,
    onToggleBoostFrequent: (Boolean) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onRebuildIndex: () -> Unit,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (UpdateStatus.UpdateAvailable) -> Unit,
    onInstallUpdate: (File) -> Unit,
    onRestoreTrashEntry: (TrashEntry) -> Unit,
    onDeleteTrashForever: (TrashEntry) -> Unit,
    onRestoreAllTrash: () -> Unit = {},
    onClearAllTrash: () -> Unit = {},
    onReplayOnboarding: () -> Unit,
    onWipeAllData: () -> Unit,
    onRequestShizukuPermission: () -> Unit = {},
    onOpenShizukuApp: () -> Unit = {},
    onToggleUseShizuku: (Boolean) -> Unit = {},
    onGrantStoragePermission: () -> Unit = {},
    onAddSafFolder: () -> Unit = {},
    onClearUpdateCache: () -> Unit = {},
    onOpenReleaseUrl: (String) -> Unit = {},
    onSetSourceDirectory: (String) -> Unit = {},
    onSetExternalStorageAction: (String) -> Unit = {},
    onSetStorageOpenAction: (String) -> Unit = {},
    onSetFileOpenAction: (String) -> Unit = {},
    onSetConfirmBeforeCancel: (Boolean) -> Unit = {},
    onSetConfirmBeforeOverwrite: (Boolean) -> Unit = {},
    onSetBackButtonBehavior: (String) -> Unit = {},
    onSetDeleteAfterCompression: (Boolean) -> Unit = {},
    onSetInteractivePaste: (Boolean) -> Unit = {},
    onSetUseCustomArchiveDir: (Boolean) -> Unit = {},
    onSetArchiveDirectory: (String) -> Unit = {},
    onSetToolbarColor: (String) -> Unit = {},
    onSetFileIconTheme: (String) -> Unit = {},
    onSetFolderColor: (String) -> Unit = {},
    onSetShowFab: (Boolean) -> Unit = {},
    onSetTransparentAddButtons: (Boolean) -> Unit = {},
    onSetListItemSize: (String) -> Unit = {},
    onSetFontSize: (String) -> Unit = {},
    onImportCustomFont: (CustomFontSlot, String) -> Unit = { _, _ -> },
    onClearCustomFontSlot: (CustomFontSlot) -> Unit = {},
    onResetCustomFont: () -> Unit = {},
    onSetBackgroundStyle: (String) -> Unit = {},
    onSetEnableAnimations: (Boolean) -> Unit = {},
    onSetEnableFastScroll: (Boolean) -> Unit = {},
    onSetShowFavoritesPanel: (Boolean) -> Unit = {},
    onSetDefaultSortField: (String) -> Unit = {},
    onSetDefaultSortDirection: (String) -> Unit = {},
    onSetShowParentDirectory: (Boolean) -> Unit = {},
    onSetShowHiddenFiles: (Boolean) -> Unit = {},
    onSetDefaultViewMode: (String) -> Unit = {},
    onSetShowFileSize: (Boolean) -> Unit = {},
    onSetShowFileDate: (Boolean) -> Unit = {},
    onSetShowFileTime: (Boolean) -> Unit = {},
    onSetShowThumbnails: (Boolean) -> Unit = {},
    onSetPdfThumbnails: (Boolean) -> Unit = {},
    onSetVideoThumbnails: (Boolean) -> Unit = {},
    onSetMusicArtwork: (Boolean) -> Unit = {},
    onSetApkIcons: (Boolean) -> Unit = {},
    onSetShowFolderSizes: (Boolean) -> Unit = {},
    onSetTrashRetentionDays: (Int) -> Unit = {},
    onSetOpenFilesDirectlyFromArchive: (Boolean) -> Unit = {},
    onSetSevenZipCompressionLevel: (Int) -> Unit = {},
    onSetZipCompressionLevel: (Int) -> Unit = {},
    onSetForceAllCompressionLevels: (Boolean) -> Unit = {},
    onSetDefaultCharacterEncoding: (String) -> Unit = {},
    onSetCompressionParallelism: (Int) -> Unit = {},
    onSetSevenZipMethod: (String) -> Unit = {},
    onSetSolidCompression: (Boolean) -> Unit = {},
    onSetCombinePipelineOperations: (Boolean) -> Unit = {},
    onSetAppLockEnabled: (Boolean) -> Unit = {},
    onSetBiometricUnlockEnabled: (Boolean) -> Unit = {},
    onOpenSetupPinWizard: () -> Unit = {},
    onDisableAppLock: () -> Unit = {},
    onOpenSafeVault: () -> Unit = {},
    onOpenPluginCenter: () -> Unit = {},
    onRefreshStorageBreakdown: () -> Unit = {},
    onClearStorageCategory: (NexoStorageCategory) -> Unit = {},
    onClearAllRegenerableCaches: () -> Unit = {},
    onSetVaultAutoLockTimeout: (Int) -> Unit = {},
    onToggleFeatureFlag: (String, Boolean) -> Unit = { _, _ -> },
    onSelectDiagnosticsPreset: (BenchmarkPreset) -> Unit = {},
    onRunDiagnosticsBenchmark: (BenchmarkPreset) -> Unit = {},
    onShareDiagnosticsReport: (String) -> Unit = {},
    onLoadLicenses: () -> Unit = {},
    onWipeDeviceWithOptions: (includeSafeVault: Boolean) -> Unit = { onWipeAllData() },
    indexProgressFlow: StateFlow<IndexProgress>? = null,
    storageBreakdownFlow: StateFlow<NexoStorageBreakdown>? = null,
    developerStateFlow: StateFlow<DeveloperConsoleUiState>? = null,
    developerCallbacks: DeveloperConsoleCallbacks = DeveloperConsoleCallbacks(),
    initialSubPage: SettingsSubPage = SettingsSubPage.HUB,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalNexoSpacing.current

    var activePage by rememberSaveable { mutableStateOf(initialSubPage) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = showLanguageDialog) { showLanguageDialog = false }
    BackHandler(enabled = showWipeConfirm) { showWipeConfirm = false }
    BackHandler(enabled = searchOpen && !showLanguageDialog && !showWipeConfirm) {
        searchOpen = false
        searchQuery = ""
    }
    BackHandler(enabled = activePage != SettingsSubPage.HUB && !showLanguageDialog && !showWipeConfirm) {
        activePage = SettingsSubPage.HUB
    }

    val topBarTitle = when (activePage) {
        SettingsSubPage.HUB -> stringResource(R.string.settings_title)
        SettingsSubPage.GENERAL -> stringResource(R.string.settings_group_general)
        SettingsSubPage.INTERFACE, SettingsSubPage.APPEARANCE -> stringResource(R.string.settings_group_interface)
        SettingsSubPage.FILE_MANAGEMENT -> stringResource(R.string.settings_group_file_mgmt)
        SettingsSubPage.COMPRESSION -> stringResource(R.string.settings_group_compression)
        SettingsSubPage.INDEXING -> stringResource(R.string.settings_indexing)
        SettingsSubPage.NEXO_STORAGE -> stringResource(R.string.settings_nexo_storage)
        SettingsSubPage.ACCESS -> stringResource(R.string.settings_access_permissions)
        SettingsSubPage.SECURITY -> stringResource(R.string.settings_security_section)
        SettingsSubPage.UPDATES -> stringResource(R.string.settings_updates)
        SettingsSubPage.TRASH -> stringResource(R.string.settings_trash)
        SettingsSubPage.FEATURE_FLAGS -> stringResource(R.string.settings_feature_flags)
        SettingsSubPage.LICENSES -> stringResource(R.string.settings_open_source_licenses)
        SettingsSubPage.ABOUT -> stringResource(R.string.settings_about_title)
        SettingsSubPage.DEVELOPER_CONSOLE -> stringResource(R.string.dev_console_title)
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                expandedHeight = spacing.compactBarHeight,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Text(
                        text = topBarTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (activePage != SettingsSubPage.HUB) {
                                activePage = SettingsSubPage.HUB
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    if (activePage == SettingsSubPage.HUB) {
                        IconButton(
                            onClick = {
                                searchOpen = !searchOpen
                                if (!searchOpen) searchQuery = ""
                            },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.nav_search))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp),
            ) {
                if (activePage == SettingsSubPage.HUB) {
                    AnimatedVisibility(visible = searchOpen) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(stringResource(R.string.settings_search_hint)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.screenHorizontal, vertical = 6.dp),
                        )
                    }
                }

                if (activePage == SettingsSubPage.HUB) {
                    SettingsHubPage(
                        state = state,
                        searchQuery = searchQuery,
                        indexProgressFlow = indexProgressFlow,
                        storageBreakdownFlow = storageBreakdownFlow,
                        onNavigateToPage = { activePage = it },
                        onOpenLanguageDialog = { showLanguageDialog = true },
                        onRefreshStorageBreakdown = onRefreshStorageBreakdown,
                        onToggleVerifyCopy = onToggleVerifyCopy,
                        onOpenPluginCenter = onOpenPluginCenter,
                    )
                } else {
                    SettingsDetailRouter(
                        activePage = activePage,
                        state = state,
                        indexProgressFlow = indexProgressFlow,
                        storageBreakdownFlow = storageBreakdownFlow,
                        developerStateFlow = developerStateFlow,
                        developerCallbacks = developerCallbacks,
                        onNavigateToPage = { activePage = it },
                        onOpenLanguageDialog = { showLanguageDialog = true },
                        onOpenWipeConfirm = { showWipeConfirm = true },
                        onChangeThemeMode = onChangeThemeMode,
                        onToggleDynamicColor = onToggleDynamicColor,
                        onToggleVerifyCopy = onToggleVerifyCopy,
                        onToggleBoostFrequent = onToggleBoostFrequent,
                        onToggleSaveHistory = onToggleSaveHistory,
                        onClearCache = onClearCache,
                        onRebuildIndex = onRebuildIndex,
                        onChangeUpdateChannel = onChangeUpdateChannel,
                        onCheckUpdates = onCheckUpdates,
                        onDownloadUpdate = onDownloadUpdate,
                        onInstallUpdate = onInstallUpdate,
                        onRestoreTrashEntry = onRestoreTrashEntry,
                        onDeleteTrashForever = onDeleteTrashForever,
                        onRestoreAllTrash = onRestoreAllTrash,
                        onClearAllTrash = onClearAllTrash,
                        onReplayOnboarding = onReplayOnboarding,
                        onRequestShizukuPermission = onRequestShizukuPermission,
                        onOpenShizukuApp = onOpenShizukuApp,
                        onToggleUseShizuku = onToggleUseShizuku,
                        onGrantStoragePermission = onGrantStoragePermission,
                        onAddSafFolder = onAddSafFolder,
                        onClearUpdateCache = onClearUpdateCache,
                        onOpenReleaseUrl = onOpenReleaseUrl,
                        onSetSourceDirectory = onSetSourceDirectory,
                        onSetExternalStorageAction = onSetExternalStorageAction,
                        onSetStorageOpenAction = onSetStorageOpenAction,
                        onSetFileOpenAction = onSetFileOpenAction,
                        onSetConfirmBeforeCancel = onSetConfirmBeforeCancel,
                        onSetConfirmBeforeOverwrite = onSetConfirmBeforeOverwrite,
                        onSetBackButtonBehavior = onSetBackButtonBehavior,
                        onSetDeleteAfterCompression = onSetDeleteAfterCompression,
                        onSetInteractivePaste = onSetInteractivePaste,
                        onSetUseCustomArchiveDir = onSetUseCustomArchiveDir,
                        onSetArchiveDirectory = onSetArchiveDirectory,
                        onSetToolbarColor = onSetToolbarColor,
                        onSetFileIconTheme = onSetFileIconTheme,
                        onSetFolderColor = onSetFolderColor,
                        onSetShowFab = onSetShowFab,
                        onSetTransparentAddButtons = onSetTransparentAddButtons,
                        onSetListItemSize = onSetListItemSize,
                        onSetFontSize = onSetFontSize,
                        onImportCustomFont = onImportCustomFont,
                        onClearCustomFontSlot = onClearCustomFontSlot,
                        onResetCustomFont = onResetCustomFont,
                        onSetBackgroundStyle = onSetBackgroundStyle,
                        onSetEnableAnimations = onSetEnableAnimations,
                        onSetEnableFastScroll = onSetEnableFastScroll,
                        onSetShowFavoritesPanel = onSetShowFavoritesPanel,
                        onSetDefaultSortField = onSetDefaultSortField,
                        onSetDefaultSortDirection = onSetDefaultSortDirection,
                        onSetShowParentDirectory = onSetShowParentDirectory,
                        onSetShowHiddenFiles = onSetShowHiddenFiles,
                        onSetDefaultViewMode = onSetDefaultViewMode,
                        onSetShowFileSize = onSetShowFileSize,
                        onSetShowFileDate = onSetShowFileDate,
                        onSetShowFileTime = onSetShowFileTime,
                        onSetShowThumbnails = onSetShowThumbnails,
                        onSetPdfThumbnails = onSetPdfThumbnails,
                        onSetVideoThumbnails = onSetVideoThumbnails,
                        onSetMusicArtwork = onSetMusicArtwork,
                        onSetApkIcons = onSetApkIcons,
                        onSetShowFolderSizes = onSetShowFolderSizes,
                        onSetTrashRetentionDays = onSetTrashRetentionDays,
                        onSetOpenFilesDirectlyFromArchive = onSetOpenFilesDirectlyFromArchive,
                        onSetSevenZipCompressionLevel = onSetSevenZipCompressionLevel,
                        onSetZipCompressionLevel = onSetZipCompressionLevel,
                        onSetForceAllCompressionLevels = onSetForceAllCompressionLevels,
                        onSetDefaultCharacterEncoding = onSetDefaultCharacterEncoding,
                        onSetCompressionParallelism = onSetCompressionParallelism,
                        onSetSevenZipMethod = onSetSevenZipMethod,
                        onSetSolidCompression = onSetSolidCompression,
                        onSetCombinePipelineOperations = onSetCombinePipelineOperations,
                        onSetAppLockEnabled = onSetAppLockEnabled,
                        onSetBiometricUnlockEnabled = onSetBiometricUnlockEnabled,
                        onOpenSetupPinWizard = onOpenSetupPinWizard,
                        onDisableAppLock = onDisableAppLock,
                        onOpenSafeVault = onOpenSafeVault,
                        onRefreshStorageBreakdown = onRefreshStorageBreakdown,
                        onClearStorageCategory = onClearStorageCategory,
                        onClearAllRegenerableCaches = onClearAllRegenerableCaches,
                        onSetVaultAutoLockTimeout = onSetVaultAutoLockTimeout,
                        onToggleFeatureFlag = onToggleFeatureFlag,
                        onSelectDiagnosticsPreset = onSelectDiagnosticsPreset,
                        onRunDiagnosticsBenchmark = onRunDiagnosticsBenchmark,
                        onShareDiagnosticsReport = onShareDiagnosticsReport,
                        onLoadLicenses = onLoadLicenses,
                    )
                }
            }
        }
    }

    if (showLanguageDialog) {
        SettingsLanguageDialog(
            selectedLanguageTag = state.selectedLanguageTag,
            onSelectLanguage = onChangeLanguage,
            onDismiss = { showLanguageDialog = false },
        )
    }

    if (showWipeConfirm) {
        ItemizedDeviceWipeDialog(
            cacheBytes = state.cachedBytesForWipe,
            indexDbBytes = state.indexDbBytesForWipe,
            onDismiss = { showWipeConfirm = false },
            onConfirmWipe = { includeSafeVault ->
                onWipeDeviceWithOptions(includeSafeVault)
                showWipeConfirm = false
            },
        )
    }
}
