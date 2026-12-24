package com.nexo.filemanager.feature.settings

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.core.diagnostics.BenchmarkPreset
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.model.NexoStorageCategory
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.designsystem.theme.ThemeMode
import kotlinx.coroutines.flow.StateFlow
import java.io.File

@Composable
internal fun SettingsDetailRouter(
    activePage: SettingsSubPage,
    state: SettingsUiState,
    indexProgressFlow: StateFlow<IndexProgress>?,
    storageBreakdownFlow: StateFlow<NexoStorageBreakdown>?,
    developerStateFlow: StateFlow<DeveloperConsoleUiState>?,
    developerCallbacks: DeveloperConsoleCallbacks,
    onNavigateToPage: (SettingsSubPage) -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onOpenWipeConfirm: () -> Unit,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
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
    onRestoreAllTrash: () -> Unit,
    onClearAllTrash: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onToggleUseShizuku: (Boolean) -> Unit,
    onGrantStoragePermission: () -> Unit,
    onAddSafFolder: () -> Unit,
    onClearUpdateCache: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
    onSetSourceDirectory: (String) -> Unit,
    onSetExternalStorageAction: (String) -> Unit,
    onSetStorageOpenAction: (String) -> Unit,
    onSetFileOpenAction: (String) -> Unit,
    onSetConfirmBeforeCancel: (Boolean) -> Unit,
    onSetConfirmBeforeOverwrite: (Boolean) -> Unit,
    onSetBackButtonBehavior: (String) -> Unit,
    onSetDeleteAfterCompression: (Boolean) -> Unit,
    onSetInteractivePaste: (Boolean) -> Unit,
    onSetUseCustomArchiveDir: (Boolean) -> Unit,
    onSetArchiveDirectory: (String) -> Unit,
    onSetToolbarColor: (String) -> Unit,
    onSetFileIconTheme: (String) -> Unit,
    onSetFolderColor: (String) -> Unit,
    onSetShowFab: (Boolean) -> Unit,
    onSetTransparentAddButtons: (Boolean) -> Unit,
    onSetListItemSize: (String) -> Unit,
    onSetFontSize: (String) -> Unit,
    onImportCustomFont: (CustomFontSlot, String) -> Unit,
    onClearCustomFontSlot: (CustomFontSlot) -> Unit,
    onResetCustomFont: () -> Unit,
    onSetBackgroundStyle: (String) -> Unit,
    onSetEnableAnimations: (Boolean) -> Unit,
    onSetEnableFastScroll: (Boolean) -> Unit,
    onSetShowFavoritesPanel: (Boolean) -> Unit,
    onSetDefaultSortField: (String) -> Unit,
    onSetDefaultSortDirection: (String) -> Unit,
    onSetShowParentDirectory: (Boolean) -> Unit,
    onSetShowHiddenFiles: (Boolean) -> Unit,
    onSetDefaultViewMode: (String) -> Unit,
    onSetShowFileSize: (Boolean) -> Unit,
    onSetShowFileDate: (Boolean) -> Unit,
    onSetShowFileTime: (Boolean) -> Unit,
    onSetShowThumbnails: (Boolean) -> Unit,
    onSetPdfThumbnails: (Boolean) -> Unit,
    onSetVideoThumbnails: (Boolean) -> Unit,
    onSetMusicArtwork: (Boolean) -> Unit,
    onSetApkIcons: (Boolean) -> Unit,
    onSetShowFolderSizes: (Boolean) -> Unit,
    onSetTrashRetentionDays: (Int) -> Unit,
    onSetOpenFilesDirectlyFromArchive: (Boolean) -> Unit,
    onSetSevenZipCompressionLevel: (Int) -> Unit,
    onSetZipCompressionLevel: (Int) -> Unit,
    onSetForceAllCompressionLevels: (Boolean) -> Unit,
    onSetDefaultCharacterEncoding: (String) -> Unit,
    onSetCompressionParallelism: (Int) -> Unit,
    onSetSevenZipMethod: (String) -> Unit,
    onSetSolidCompression: (Boolean) -> Unit,
    onSetCombinePipelineOperations: (Boolean) -> Unit,
    onSetAppLockEnabled: (Boolean) -> Unit,
    onSetBiometricUnlockEnabled: (Boolean) -> Unit,
    onOpenSetupPinWizard: () -> Unit,
    onDisableAppLock: () -> Unit,
    onOpenSafeVault: () -> Unit,
    onRefreshStorageBreakdown: () -> Unit,
    onClearStorageCategory: (NexoStorageCategory) -> Unit,
    onClearAllRegenerableCaches: () -> Unit,
    onSetVaultAutoLockTimeout: (Int) -> Unit,
    onToggleFeatureFlag: (String, Boolean) -> Unit,
    onSelectDiagnosticsPreset: (BenchmarkPreset) -> Unit,
    onRunDiagnosticsBenchmark: (BenchmarkPreset) -> Unit,
    onShareDiagnosticsReport: (String) -> Unit,
    onLoadLicenses: () -> Unit,
) {
    when (activePage) {
        SettingsSubPage.HUB -> Unit
        SettingsSubPage.GENERAL -> GeneralDetailPage(
            state = state,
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
        )
        SettingsSubPage.INTERFACE, SettingsSubPage.APPEARANCE -> InterfaceDetailPage(
            state = state,
            onChangeThemeMode = onChangeThemeMode,
            onToggleDynamicColor = onToggleDynamicColor,
            onOpenLanguageDialog = onOpenLanguageDialog,
            onSetToolbarColor = onSetToolbarColor,
            onSetFileIconTheme = onSetFileIconTheme,
            onSetFolderColor = onSetFolderColor,
            onSetShowFab = onSetShowFab,
            onSetTransparentAddButtons = onSetTransparentAddButtons,
            onSetListItemSize = onSetListItemSize,
            onSetFontSize = onSetFontSize,
            onSetHackerAccentVariant = developerCallbacks.onSetHackerAccentVariant,
            onSetHackerCursorEnabled = developerCallbacks.onSetHackerCursorEnabled,
            onSetBackgroundStyle = onSetBackgroundStyle,
            onSetEnableAnimations = onSetEnableAnimations,
            onSetEnableFastScroll = onSetEnableFastScroll,
            onSetShowFavoritesPanel = onSetShowFavoritesPanel,
        )
        SettingsSubPage.FILE_MANAGEMENT -> FileManagementDetailPage(
            state = state,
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
        )
        SettingsSubPage.COMPRESSION -> CompressionDetailPage(
            state = state,
            onSetOpenFilesDirectlyFromArchive = onSetOpenFilesDirectlyFromArchive,
            onSetSevenZipCompressionLevel = onSetSevenZipCompressionLevel,
            onSetZipCompressionLevel = onSetZipCompressionLevel,
            onSetForceAllCompressionLevels = onSetForceAllCompressionLevels,
            onSetDefaultCharacterEncoding = onSetDefaultCharacterEncoding,
            onSetCompressionParallelism = onSetCompressionParallelism,
            onSetSevenZipMethod = onSetSevenZipMethod,
            onSetSolidCompression = onSetSolidCompression,
            onSetCombinePipelineOperations = onSetCombinePipelineOperations,
        )
        SettingsSubPage.INDEXING -> IndexingDetailPage(
            state = state,
            indexProgressFlow = indexProgressFlow,
            onToggleVerifyCopy = onToggleVerifyCopy,
            onToggleBoostFrequent = onToggleBoostFrequent,
            onToggleSaveHistory = onToggleSaveHistory,
            onClearCache = onClearCache,
            onRebuildIndex = onRebuildIndex,
        )
        SettingsSubPage.NEXO_STORAGE -> {
            val liveBreakdown = if (storageBreakdownFlow != null) {
                storageBreakdownFlow.collectAsStateWithLifecycle().value
            } else {
                state.storageBreakdown
            }
            NexoStorageDetailPage(
                breakdown = liveBreakdown,
                onRefresh = onRefreshStorageBreakdown,
                onClearCategory = onClearStorageCategory,
                onClearAllCaches = onClearAllRegenerableCaches,
            )
        }
        SettingsSubPage.ACCESS -> AccessDetailPage(
            state = state,
            onGrantStoragePermission = onGrantStoragePermission,
            onAddSafFolder = onAddSafFolder,
            onRequestShizukuPermission = onRequestShizukuPermission,
            onOpenShizukuApp = onOpenShizukuApp,
            onToggleUseShizuku = onToggleUseShizuku,
            onReplayOnboarding = onReplayOnboarding,
        )
        SettingsSubPage.SECURITY -> SecurityDetailPage(
            state = state,
            onSetAppLockEnabled = onSetAppLockEnabled,
            onSetBiometricUnlockEnabled = onSetBiometricUnlockEnabled,
            onSetVaultAutoLockTimeout = onSetVaultAutoLockTimeout,
            onOpenSetupPinWizard = onOpenSetupPinWizard,
            onDisableAppLock = onDisableAppLock,
            onOpenSafeVault = onOpenSafeVault,
        )
        SettingsSubPage.UPDATES -> UpdatesDetailPage(
            state = state,
            onChangeUpdateChannel = onChangeUpdateChannel,
            onCheckUpdates = onCheckUpdates,
            onDownloadUpdate = onDownloadUpdate,
            onInstallUpdate = onInstallUpdate,
            onClearUpdateCache = onClearUpdateCache,
            onOpenReleaseUrl = onOpenReleaseUrl,
        )
        SettingsSubPage.TRASH -> TrashDetailPage(
            entries = state.trashEntries,
            trashRetentionDays = state.trashRetentionDays,
            onChangeRetentionDays = onSetTrashRetentionDays,
            onRestore = onRestoreTrashEntry,
            onDeleteForever = onDeleteTrashForever,
            onRestoreAll = onRestoreAllTrash,
            onClearAll = onClearAllTrash,
        )
        SettingsSubPage.FEATURE_FLAGS -> FeatureFlagsDetailPage(
            flags = state.featureFlags,
            onToggleFlag = onToggleFeatureFlag,
        )
        SettingsSubPage.LICENSES -> LicensesDetailPage(
            licenses = state.licenses,
            onLoadLicenses = onLoadLicenses,
        )
        SettingsSubPage.ABOUT -> AboutDetailPage(
            state = state,
            onSelectDiagnosticsPreset = onSelectDiagnosticsPreset,
            onRunDiagnosticsBenchmark = onRunDiagnosticsBenchmark,
            onShareDiagnosticsReport = onShareDiagnosticsReport,
            onOpenLicenses = {
                onLoadLicenses()
                onNavigateToPage(SettingsSubPage.LICENSES)
            },
            onUnlockDeveloperConsole = {
                developerCallbacks.onUnlockDeveloperMode()
                onNavigateToPage(SettingsSubPage.DEVELOPER_CONSOLE)
            },
            onWipeConfirmRequest = onOpenWipeConfirm,
        )
        SettingsSubPage.DEVELOPER_CONSOLE -> {
            val liveDevState = if (developerStateFlow != null) {
                developerStateFlow.collectAsStateWithLifecycle().value
            } else {
                DeveloperConsoleUiState()
            }
            DeveloperConsoleDetailPage(
                state = state,
                developerState = liveDevState,
                callbacks = developerCallbacks,
                onChangeThemeMode = onChangeThemeMode,
                onImportCustomFont = onImportCustomFont,
                onClearCustomFontSlot = onClearCustomFontSlot,
                onResetCustomFont = onResetCustomFont,
                onClearImageCache = onClearCache,
                onToggleFeatureFlag = onToggleFeatureFlag,
                onSelectDiagnosticsPreset = onSelectDiagnosticsPreset,
                onRunDiagnosticsBenchmark = onRunDiagnosticsBenchmark,
                onShareDiagnosticsReport = onShareDiagnosticsReport,
                onNavigateBackToHub = { onNavigateToPage(SettingsSubPage.HUB) },
            )
        }
    }
}
