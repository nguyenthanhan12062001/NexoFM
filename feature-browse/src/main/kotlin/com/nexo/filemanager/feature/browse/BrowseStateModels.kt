package com.nexo.filemanager.feature.browse

import androidx.compose.runtime.Immutable
import com.nexo.filemanager.core.archive.ArchiveListing
import com.nexo.filemanager.core.model.BrowseTabUi
import com.nexo.filemanager.core.model.DeepFileProperties
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderDiffSnapshot
import com.nexo.filemanager.core.model.KeyStoreInspectResult
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.model.ViewMode

@Immutable
data class BrowseClipboardUi(
    val count: Int,
    val isMove: Boolean,
    val sourceDir: String,
)

@Immutable
data class ConflictPromptUi(
    val path: String,
    val fileName: String,
)

@Immutable
data class ArchiveViewerUiState(
    val archivePath: String,
    val listing: ArchiveListing = ArchiveListing(archivePath, 0, emptyMap(), emptyList()),
    val isLoading: Boolean = false,
)

@Immutable
data class StableStringList(
    val items: List<String> = emptyList(),
)

@Immutable
data class ShelfUiState(
    val isOpen: Boolean = false,
    val items: List<FileEntry> = emptyList(),
)

@Immutable
data class BrowseListState(
    val currentPath: String = "/storage/emulated/0",
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val entries: List<FileEntry> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isCachedData: Boolean = false,
    val isPinned: Boolean = false,
    val errorMessage: String? = null,
    val showDiscoveryCoachmark: Boolean = false,
    val isRestrictedScopedFolder: Boolean = false,
    val shizukuStatus: ShizukuStatusSnapshot = ShizukuStatusSnapshot(),
    val tabs: List<BrowseTabUi> = emptyList(),
    val activeTabId: String = "",
    val dualPaneEnabled: Boolean = false,
    val activePane: Int = 0,
    val secondaryPath: String = "/storage/emulated/0/Download",
    val secondaryEntries: List<FileEntry> = emptyList(),
    val secondarySelectedPaths: Set<String> = emptySet(),
    val quickFilterQuery: String = "",
    val quickFilterCategory: FileCategory? = null,
    val quickFilteredEntries: List<FileEntry>? = null,
    val hasCustomFolderPref: Boolean = false,
    val isMediaGrid: Boolean = false,
)

@Immutable
data class BrowseSelectionState(
    val selectedPaths: Set<String> = emptySet(),
    val selectedTotalBytes: Long = 0L,
    val isComputingSelectedSize: Boolean = false,
)

@Immutable
data class BrowseDisplayPrefs(
    val viewMode: ViewMode = ViewMode.DETAILS,
    val sortSpec: SortSpec = SortSpec(),
    val showHidden: Boolean = false,
    val showFab: Boolean = true,
    val transparentAddButtons: Boolean = false,
    val listItemSize: String = "Medium",
    val fontSize: String = "Normal",
    val enableFastScroll: Boolean = true,
    val showFavoritesPanel: Boolean = true,
    val showParentDirectory: Boolean = true,
    val showFileSize: Boolean = true,
    val showFileDate: Boolean = true,
    val showFileTime: Boolean = false,
    val showThumbnails: Boolean = true,
    val pdfThumbnails: Boolean = true,
    val videoThumbnails: Boolean = true,
    val musicArtwork: Boolean = true,
    val apkIcons: Boolean = true,
    val openFilesDirectlyFromArchive: Boolean = true,
    val archiveDirectory: String = "/storage/emulated/0/Download",
    val useCustomArchiveDir: Boolean = false,
    val confirmBeforeOverwrite: Boolean = true,
    val interactivePaste: Boolean = true,
    val backButtonBehavior: String = "Parent Folder",
    val pinnedFolders: List<Pair<String, String>> = emptyList(),
    val vaultPaths: Set<String> = emptySet(),
    val isSafeVaultEnabled: Boolean = true,
    val showFolderSizes: Boolean = false,
    val isNxVaultEnabled: Boolean = true,
)

@Immutable
data class BrowseOverlayState(
    val previewEntry: FileEntry? = null,
    val previewTextContent: String? = null,
    val previewHexContent: String? = null,
    val previewKeyStoreResult: KeyStoreInspectResult? = null,
    val previewCharset: String = "UTF-8",
    val previewOpenInEditMode: Boolean = false,
    val recentDestinations: List<String> = emptyList(),
    val clipboard: BrowseClipboardUi? = null,
    val isArchiveViewerOpen: Boolean = false,
    val pendingArchiveActionEntry: FileEntry? = null,
    val activeConflict: ConflictPromptUi? = null,
    val pendingPasswordArchivePath: String? = null,
    val pendingPasswordAction: String? = null,
    val deepPropertiesTarget: FileEntry? = null,
    val deepProperties: DeepFileProperties = DeepFileProperties(),
    val folderDiffSnapshot: FolderDiffSnapshot? = null,
)

@Immutable
data class BrowseUiState(
    val currentPath: String = "/storage/emulated/0",
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val entries: List<FileEntry> = emptyList(),
    val selectedPaths: Set<String> = emptySet(),
    val viewMode: ViewMode = ViewMode.DETAILS,
    val sortSpec: SortSpec = SortSpec(),
    val showHidden: Boolean = false,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isCachedData: Boolean = false,
    val isPinned: Boolean = false,
    val errorMessage: String? = null,
    val previewEntry: FileEntry? = null,
    val previewTextContent: String? = null,
    val showDiscoveryCoachmark: Boolean = false,
    val recentDestinations: List<String> = emptyList(),
    val isRestrictedScopedFolder: Boolean = false,
    val shizukuStatus: ShizukuStatusSnapshot = ShizukuStatusSnapshot(),
    val clipboard: BrowseClipboardUi? = null,
    val showFab: Boolean = true,
    val transparentAddButtons: Boolean = false,
    val listItemSize: String = "Medium",
    val fontSize: String = "Normal",
    val enableFastScroll: Boolean = true,
    val showFavoritesPanel: Boolean = true,
    val showParentDirectory: Boolean = true,
    val showFileSize: Boolean = true,
    val showFileDate: Boolean = true,
    val showFileTime: Boolean = false,
    val showThumbnails: Boolean = true,
    val pdfThumbnails: Boolean = true,
    val videoThumbnails: Boolean = true,
    val musicArtwork: Boolean = true,
    val apkIcons: Boolean = true,
    val openFilesDirectlyFromArchive: Boolean = true,
    val archiveDirectory: String = "/storage/emulated/0/Download",
    val useCustomArchiveDir: Boolean = false,
    val confirmBeforeOverwrite: Boolean = true,
    val interactivePaste: Boolean = true,
    val backButtonBehavior: String = "Parent Folder",
    val pinnedFolders: List<Pair<String, String>> = emptyList(),
    val isArchiveViewerOpen: Boolean = false,
    val pendingArchiveActionEntry: FileEntry? = null,
    val activeConflict: ConflictPromptUi? = null,
    val previewHexContent: String? = null,
    val previewKeyStoreResult: KeyStoreInspectResult? = null,
    val previewCharset: String = "UTF-8",
    val previewOpenInEditMode: Boolean = false,
    val pendingPasswordArchivePath: String? = null,
    val pendingPasswordAction: String? = null,
    val tabs: List<BrowseTabUi> = emptyList(),
    val activeTabId: String = "",
    val dualPaneEnabled: Boolean = false,
    val activePane: Int = 0,
    val secondaryPath: String = "/storage/emulated/0/Download",
    val secondaryEntries: List<FileEntry> = emptyList(),
    val deepPropertiesTarget: FileEntry? = null,
    val deepProperties: DeepFileProperties = DeepFileProperties(),
    val vaultPaths: Set<String> = emptySet(),
    val isSafeVaultEnabled: Boolean = true,
    val showFolderSizes: Boolean = false,
    val folderDiffSnapshot: FolderDiffSnapshot? = null,
    val isNxVaultEnabled: Boolean = true,
    val selectedTotalBytes: Long = 0L,
    val isComputingSelectedSize: Boolean = false,
    val quickFilterQuery: String = "",
    val quickFilterCategory: FileCategory? = null,
    val quickFilteredEntries: List<FileEntry>? = null,
    val hasCustomFolderPref: Boolean = false,
    val isMediaGrid: Boolean = false,
    val secondarySelectedPaths: Set<String> = emptySet(),
) {
    fun toListState(): BrowseListState = BrowseListState(
        currentPath = currentPath,
        volumes = volumes,
        entries = entries,
        isLoading = isLoading,
        isRefreshing = isRefreshing,
        isCachedData = isCachedData,
        isPinned = isPinned,
        errorMessage = errorMessage,
        showDiscoveryCoachmark = showDiscoveryCoachmark,
        isRestrictedScopedFolder = isRestrictedScopedFolder,
        shizukuStatus = shizukuStatus,
        tabs = tabs,
        activeTabId = activeTabId,
        dualPaneEnabled = dualPaneEnabled,
        activePane = activePane,
        secondaryPath = secondaryPath,
        secondaryEntries = secondaryEntries,
        secondarySelectedPaths = secondarySelectedPaths,
        quickFilterQuery = quickFilterQuery,
        quickFilterCategory = quickFilterCategory,
        quickFilteredEntries = quickFilteredEntries,
        hasCustomFolderPref = hasCustomFolderPref,
        isMediaGrid = isMediaGrid,
    )

    fun toSelectionState(): BrowseSelectionState = BrowseSelectionState(
        selectedPaths = selectedPaths,
        selectedTotalBytes = selectedTotalBytes,
        isComputingSelectedSize = isComputingSelectedSize,
    )

    fun toDisplayPrefs(): BrowseDisplayPrefs = BrowseDisplayPrefs(
        viewMode = viewMode,
        sortSpec = sortSpec,
        showHidden = showHidden,
        showFab = showFab,
        transparentAddButtons = transparentAddButtons,
        listItemSize = listItemSize,
        fontSize = fontSize,
        enableFastScroll = enableFastScroll,
        showFavoritesPanel = showFavoritesPanel,
        showParentDirectory = showParentDirectory,
        showFileSize = showFileSize,
        showFileDate = showFileDate,
        showFileTime = showFileTime,
        showThumbnails = showThumbnails,
        pdfThumbnails = pdfThumbnails,
        videoThumbnails = videoThumbnails,
        musicArtwork = musicArtwork,
        apkIcons = apkIcons,
        openFilesDirectlyFromArchive = openFilesDirectlyFromArchive,
        archiveDirectory = archiveDirectory,
        useCustomArchiveDir = useCustomArchiveDir,
        confirmBeforeOverwrite = confirmBeforeOverwrite,
        interactivePaste = interactivePaste,
        backButtonBehavior = backButtonBehavior,
        pinnedFolders = pinnedFolders,
        vaultPaths = vaultPaths,
        isSafeVaultEnabled = isSafeVaultEnabled,
        showFolderSizes = showFolderSizes,
        isNxVaultEnabled = isNxVaultEnabled,
    )

    fun toOverlayState(): BrowseOverlayState = BrowseOverlayState(
        previewEntry = previewEntry,
        previewTextContent = previewTextContent,
        previewHexContent = previewHexContent,
        previewKeyStoreResult = previewKeyStoreResult,
        previewCharset = previewCharset,
        previewOpenInEditMode = previewOpenInEditMode,
        recentDestinations = recentDestinations,
        clipboard = clipboard,
        isArchiveViewerOpen = isArchiveViewerOpen,
        pendingArchiveActionEntry = pendingArchiveActionEntry,
        activeConflict = activeConflict,
        pendingPasswordArchivePath = pendingPasswordArchivePath,
        pendingPasswordAction = pendingPasswordAction,
        deepPropertiesTarget = deepPropertiesTarget,
        deepProperties = deepProperties,
        folderDiffSnapshot = folderDiffSnapshot,
    )
}
