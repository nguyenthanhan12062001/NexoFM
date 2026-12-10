package com.nexo.filemanager.feature.browse

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.BrowseTabUi
import com.nexo.filemanager.core.model.DeepFileProperties
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderDiffSnapshot
import com.nexo.filemanager.core.model.KeyStoreInspectResult
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FeatureDiscoveryCoachmark
import com.nexo.filemanager.designsystem.components.FileRowUiModel
import com.nexo.filemanager.designsystem.components.NexoBreadcrumbBar
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.components.NexoFileRow
import com.nexo.filemanager.designsystem.components.NexoGridTile
import com.nexo.filemanager.designsystem.components.NexoSkeletonFileList
import com.nexo.filemanager.designsystem.components.NexoVerticalScrollbar
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import kotlinx.coroutines.flow.distinctUntilChanged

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

    // Settings-driven flags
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
    val activeArchiveForViewing: Pair<String, List<com.nexo.filemanager.core.model.ArchiveEntry>>? = null,
    val isLoadingArchive: Boolean = false,
    val activeConflict: ConflictPromptUi? = null,

    // Power features: Rich Viewer, Archive Password, Tabs, Dual-Pane, Deep Properties & Vault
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
    val showFolderSizes: Boolean = false,
    val folderDiffSnapshot: FolderDiffSnapshot? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    state: BrowseUiState,
    isExpandedScreen: Boolean,
    onNavigateToPath: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onCopyPathToClipboard: (String) -> Unit,
    onRefresh: () -> Unit,
    onChangeViewMode: (ViewMode) -> Unit,
    onChangeSort: (SortSpec) -> Unit,
    onToggleHidden: () -> Unit,
    onTogglePin: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onEntryClick: (FileEntry) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onClearSelection: () -> Unit,
    onCopySelected: (String) -> Unit,
    onMoveSelected: (String) -> Unit,
    onDeleteSelected: () -> Unit,
    onShareSelected: () -> Unit,
    onRenameEntry: (FileEntry, String) -> Unit,
    onDismissPreview: () -> Unit,
    onDismissCoachmark: () -> Unit,
    onRequestShizuku: () -> Unit = {},
    canNavigateUp: Boolean = true,
    getScrollPosition: (String) -> Pair<Int, Int> = { 0 to 0 },
    onSaveScrollPosition: (String, Int, Int) -> Unit = { _, _, _ -> },
    onNavigateBackDestination: () -> Unit = {},
    onOpenSearchInFolder: () -> Unit = {},
    onOpenWithSystem: (FileEntry) -> Unit = onEntryClick,
    onTogglePinPath: (String) -> Unit = { onTogglePin() },
    onStartClipboardCopy: () -> Unit = {},
    onStartClipboardMove: () -> Unit = {},
    onStartClipboardSingle: (FileEntry, Boolean) -> Unit = { _, _ -> },
    onPasteClipboardHere: () -> Unit = {},
    onCancelClipboard: () -> Unit = {},
    onDeleteSingle: (FileEntry) -> Unit = {},
    onShareSingle: (FileEntry) -> Unit = {},
    onCompressSelected: (name: String, format: String, destDir: String, password: String?) -> Unit = { _, _, _, _ -> },
    onExtractArchive: (archivePath: String, destDir: String) -> Unit = { _, _ -> },
    onBrowseArchiveContents: (FileEntry) -> Unit = {},
    onOpenArchiveEntry: (archivePath: String, entry: com.nexo.filemanager.core.model.ArchiveEntry) -> Unit = { _, _ -> },
    onExtractAllFromArchive: (archivePath: String) -> Unit = {},
    onDismissArchiveViewer: () -> Unit = {},
    onResolveConflict: (resolution: com.nexo.filemanager.orchestrator.FileErrorResolution, applyToAll: Boolean) -> Unit = { _, _ -> },
    onNewTab: () -> Unit = {},
    onSelectTab: (String) -> Unit = {},
    onCloseTab: (String) -> Unit = {},
    onToggleDualPane: () -> Unit = {},
    onSetActivePane: (Int) -> Unit = {},
    onNavigateSecondaryPath: (String) -> Unit = {},
    onCopyOrMoveToOtherPane: (move: Boolean) -> Unit = {},
    onCreateEmptyFile: (String) -> Unit = {},
    onRangeSelect: () -> Unit = {},
    onBatchRename: (List<BatchRenamePreviewItem>) -> Unit = {},
    onPinHomeShortcut: (FileEntry) -> Unit = {},
    onToggleVault: (FileEntry) -> Unit = {},
    onOpenDeepProperties: (FileEntry) -> Unit = {},
    onDismissDeepProperties: () -> Unit = {},
    onComputeChecksums: (FileEntry) -> Unit = {},
    onApplyChmod: (FileEntry, Int) -> Unit = { _, _ -> },
    onChangePreviewCharset: (FileEntry, String) -> Unit = { _, _ -> },
    onSaveEditedText: (FileEntry, String, String) -> Unit = { _, _, _ -> },
    onInspectKeyStore: (FileEntry, String?) -> Unit = { _, _ -> },
    onLoadHexPreview: (FileEntry) -> Unit = {},
    onSubmitArchivePassword: (String) -> Unit = {},
    onDismissArchivePasswordPrompt: () -> Unit = {},
    onToggleShowFolderSizes: () -> Unit = {},
    onExtractSelectedFromArchive: (archivePath: String, selectedPaths: List<String>, stripPrefix: String, destDir: String, removeAfterExtract: Boolean) -> Unit = { _, _, _, _, _ -> },
    onDeleteZipEntries: (archivePath: String, selectedPaths: List<String>) -> Unit = { _, _ -> },
    onCopyOrMoveInsideZip: (archivePath: String, selectedPaths: List<String>, sourceSubPath: String, targetFolderInZip: String, isMove: Boolean) -> Unit = { _, _, _, _, _ -> },
    onPasteClipboardIntoZip: (archivePath: String, targetFolderInZip: String) -> Unit = { _, _ -> },
    onSetEntryTagColor: (FileEntry, Int) -> Unit = { _, _ -> },
    onCompareDualPanes: () -> Unit = {},
    onDismissFolderDiff: () -> Unit = {},
    onCopyMissingDiffItems: (toRight: Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    val isSelectionMode = state.selectedPaths.isNotEmpty()

    var showSortMenu by remember { mutableStateOf(false) }
    var showViewMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showPathInputDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var contextMenuTarget by remember { mutableStateOf<FileEntry?>(null) }
    var colorTagTarget by remember { mutableStateOf<FileEntry?>(null) }
    var pendingTransferMode by remember { mutableStateOf<String?>(null) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var showBatchRenameDialog by remember { mutableStateOf(false) }
    var extractTarget by remember { mutableStateOf<FileEntry?>(null) }
    var showInteractivePasteDialog by remember { mutableStateOf(false) }
    var pendingExtractDestination by remember { mutableStateOf<String?>(null) }

    var renderedLimit by remember(state.currentPath) { mutableIntStateOf(500) }
    val displayedEntries = remember(state.entries, renderedLimit) {
        if (state.entries.size <= renderedLimit) state.entries else state.entries.take(renderedLimit)
    }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    // Incrementally reveal huge folders in 500-item slices as user scrolls
    LaunchedEffect(state.entries.size, state.viewMode) {
        snapshotFlow {
            if (state.viewMode == ViewMode.DETAILS) {
                listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            } else {
                gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            }
        }.distinctUntilChanged().collect { lastIdx ->
            if (renderedLimit < state.entries.size && lastIdx >= renderedLimit - 60) {
                renderedLimit = (renderedLimit + 500).coerceAtMost(state.entries.size)
            }
        }
    }

    // Restore scroll position when returning to a directory
    LaunchedEffect(state.currentPath, state.entries.isNotEmpty()) {
        if (state.entries.isNotEmpty()) {
            val (idx, offset) = getScrollPosition(state.currentPath)
            if (idx + 60 > renderedLimit) {
                renderedLimit = (idx + 120).coerceAtMost(state.entries.size)
            }
            val clampedIdx = idx.coerceIn(0, (state.entries.size - 1).coerceAtLeast(0))
            if (state.viewMode == ViewMode.DETAILS) {
                listState.scrollToItem(clampedIdx, offset)
            } else {
                gridState.scrollToItem(clampedIdx, offset)
            }
        }
    }

    // Continuously persist scroll offset for the active path
    LaunchedEffect(state.currentPath, state.viewMode) {
        snapshotFlow {
            if (state.viewMode == ViewMode.DETAILS) {
                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            } else {
                gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
            }
        }.distinctUntilChanged().collect { (idx, offset) ->
            if (state.entries.isNotEmpty()) {
                onSaveScrollPosition(state.currentPath, idx, offset)
            }
        }
    }

    BackHandler(enabled = state.activeArchiveForViewing != null) {
        onDismissArchiveViewer()
    }
    BackHandler(enabled = state.previewEntry != null) {
        onDismissPreview()
    }
    BackHandler(enabled = isSelectionMode) {
        onClearSelection()
    }
    BackHandler(enabled = !isSelectionMode && state.previewEntry == null && state.activeArchiveForViewing == null && canNavigateUp) {
        if (state.backButtonBehavior == "Storage Root" || state.backButtonBehavior == "Root") {
            val root = state.volumes.firstOrNull()?.rootPath ?: "/storage/emulated/0"
            if (state.currentPath.trimEnd('/') != root.trimEnd('/')) {
                onNavigateToPath(root)
            } else {
                onNavigateUp()
            }
        } else {
            onNavigateUp()
        }
    }
    // At storage root, Back pops NavHost back to previous tab!

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (isSelectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = surfaces.panelElevated),
                    title = {
                        Text(
                            text = stringResource(R.string.browse_selected_count, state.selectedPaths.size),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onClearSelection,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    actions = {
                        if (state.selectedPaths.size >= 2) {
                            IconButton(
                                onClick = onRangeSelect,
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Rounded.LinearScale, contentDescription = stringResource(R.string.action_range_select))
                            }
                            IconButton(
                                onClick = { showBatchRenameDialog = true },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = stringResource(R.string.action_batch_rename))
                            }
                        }
                        IconButton(
                            onClick = onSelectAll,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("select_all_button"),
                        ) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = stringResource(R.string.action_select_all))
                        }
                        TextButton(
                            onClick = onInvertSelection,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Text(stringResource(R.string.action_invert_selection))
                        }
                    },
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (canNavigateUp) onNavigateUp() else onNavigateBackDestination()
                            },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                            )
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val titleText = state.volumes
                                .firstOrNull { it.rootPath.trimEnd('/') == state.currentPath.trimEnd('/') }
                                ?.label
                                ?: state.currentPath.trimEnd('/').substringAfterLast('/').ifBlank { "/" }
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (state.isCachedData) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                ) {
                                    Text(
                                        text = stringResource(R.string.browse_cached_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onToggleDualPane,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("browse_dual_pane_button"),
                        ) {
                            Icon(
                                Icons.Rounded.Splitscreen,
                                contentDescription = stringResource(R.string.browse_dual_pane),
                                tint = if (state.dualPaneEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onOpenSearchInFolder,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("browse_search_button"),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.nav_search))
                        }
                        IconButton(
                            onClick = { showNewFolderDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("new_folder_button"),
                        ) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = stringResource(R.string.action_new_folder))
                        }
                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("browse_overflow_button"),
                            ) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.cd_folder_actions))
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_new_file)) },
                                    leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showNewFileDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browse_new_tab)) },
                                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onNewTab()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (state.isPinned) stringResource(R.string.browse_unpin_folder)
                                            else stringResource(R.string.browse_pin_folder)
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.PushPin,
                                            contentDescription = null,
                                            tint = if (state.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onTogglePin()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_pin_home_shortcut)) },
                                    leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        val curFolderEntry = FileEntry(
                                            volumeId = "internal",
                                            parentPath = java.io.File(state.currentPath).parent ?: "/",
                                            name = java.io.File(state.currentPath).name.ifBlank { state.currentPath },
                                            path = state.currentPath,
                                            extension = "",
                                            sizeBytes = 0L,
                                            modifiedAtMillis = 0L,
                                            isDirectory = true,
                                            isHidden = false,
                                            category = FileCategory.FOLDERS,
                                            mimeType = "vnd.android.document/directory",
                                        )
                                        onPinHomeShortcut(curFolderEntry)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_select_all)) },
                                    leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onSelectAll()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browse_go_to_path)) },
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showPathInputDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_rescan)) },
                                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onRefresh()
                                    },
                                )
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            when {
                isSelectionMode -> {
                    Column {
                        if (state.dualPaneEnabled) {
                            Surface(
                                color = surfaces.panelBase,
                                border = BorderStroke(0.5.dp, surfaces.subtleBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    TextButton(
                                        onClick = { onCopyOrMoveToOtherPane(false) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(stringResource(R.string.browse_copy_to_other_pane), maxLines = 1)
                                    }
                                    TextButton(
                                        onClick = { onCopyOrMoveToOtherPane(true) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(stringResource(R.string.browse_move_to_other_pane), maxLines = 1)
                                    }
                                }
                            }
                        }
                        ContextualSelectionBar(
                            singleEntry = if (state.selectedPaths.size == 1) {
                                state.entries.firstOrNull { it.path in state.selectedPaths }
                            } else null,
                            onClearSelection = onClearSelection,
                            onShare = onShareSelected,
                            onCopy = {
                                if (state.entries.isNotEmpty()) onStartClipboardCopy()
                                else pendingTransferMode = "COPY"
                            },
                            onMove = {
                                if (state.entries.isNotEmpty()) onStartClipboardMove()
                                else pendingTransferMode = "MOVE"
                            },
                            onCompress = { showCompressDialog = true },
                            onDelete = onDeleteSelected,
                            onRename = { renameTarget = it },
                            onProperties = { onOpenDeepProperties(it) },
                        )
                    }
                }
                state.clipboard != null -> {
                    FloatingPasteBar(
                        clipboard = state.clipboard,
                        onPasteHere = {
                            if (state.interactivePaste) {
                                showInteractivePasteDialog = true
                            } else {
                                onPasteClipboardHere()
                            }
                        },
                        onCancel = onCancelClipboard,
                    )
                }
            }
        },
        floatingActionButton = {
            if (state.showFab && !isSelectionMode && state.clipboard == null) {
                FloatingActionButton(
                    onClick = { showNewFolderDialog = true },
                    containerColor = if (state.transparentAddButtons) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = stringResource(R.string.action_new_folder))
                }
            }
        },
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (isExpandedScreen && state.showFavoritesPanel && state.pinnedFolders.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .width(200.dp)
                        .fillMaxHeight(),
                    color = surfaces.panelBase,
                    border = BorderStroke(1.dp, surfaces.subtleBorder.copy(alpha = 0.5f)),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = stringResource(R.string.browse_favorites),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(state.pinnedFolders) { (pinName, pinPath) ->
                                val isCur = state.currentPath.trimEnd('/') == pinPath.trimEnd('/')
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isCur) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onNavigateToPath(pinPath) },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Rounded.PushPin,
                                            contentDescription = null,
                                            tint = if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = pinName,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                if (state.tabs.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        state.tabs.forEach { tab ->
                            val isActive = tab.id == state.activeTabId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                } else {
                                    surfaces.panelBase
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else surfaces.subtleBorder,
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectTab(tab.id) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = if (state.tabs.size > 1) 4.dp else 10.dp, top = 5.dp, bottom = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = tab.title.ifBlank { "/" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                    if (state.tabs.size > 1) {
                                        Spacer(Modifier.width(4.dp))
                                        IconButton(
                                            onClick = { onCloseTab(tab.id) },
                                            modifier = Modifier.size(20.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.browse_close_tab),
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = surfaces.panelBase,
                            border = BorderStroke(1.dp, surfaces.subtleBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onNewTab),
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.browse_new_tab),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp).size(16.dp),
                            )
                        }
                    }
                }

                NexoBreadcrumbBar(
                    currentPath = state.currentPath,
                    volumes = state.volumes,
                    onSegmentClick = onNavigateToPath,
                    onSegmentLongClick = onCopyPathToClipboard,
                    onEditPathClick = { showPathInputDialog = true },
                )

                // Crisp Explorer Toolbar Pills (Sort / View / Hidden / Item Count)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        val activeSortLabel = sortFieldLabel(state.sortSpec.primary)
                        ToolbarPill(
                            icon = Icons.AutoMirrored.Rounded.Sort,
                            label = "${stringResource(R.string.browse_sort)} · $activeSortLabel",
                            trailingIcon = if (state.sortSpec.direction == SortDirection.ASC) {
                                Icons.Rounded.ArrowUpward
                            } else {
                                Icons.Rounded.ArrowDownward
                            },
                            active = false,
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("browse_sort_pill"),
                        )
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            SortField.entries.forEach { field ->
                                val selected = state.sortSpec.primary == field
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = sortFieldLabel(field),
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        {
                                            Icon(
                                                imageVector = if (state.sortSpec.direction == SortDirection.ASC) {
                                                    Icons.Rounded.ArrowUpward
                                                } else {
                                                    Icons.Rounded.ArrowDownward
                                                },
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        val dir = if (selected && state.sortSpec.direction == SortDirection.ASC) {
                                            SortDirection.DESC
                                        } else {
                                            SortDirection.ASC
                                        }
                                        onChangeSort(state.sortSpec.copy(primary = field, direction = dir))
                                        showSortMenu = false
                                    },
                                )
                            }
                        }
                    }

                    Box {
                        val viewIcon = when (state.viewMode) {
                            ViewMode.DETAILS -> Icons.AutoMirrored.Rounded.ViewList
                            ViewMode.GRID -> Icons.Rounded.GridView
                            ViewMode.COLUMNS -> Icons.Rounded.ViewColumn
                        }
                        val viewLabel = when (state.viewMode) {
                            ViewMode.DETAILS -> stringResource(R.string.browse_view_list)
                            ViewMode.GRID -> stringResource(R.string.browse_view_grid)
                            ViewMode.COLUMNS -> stringResource(R.string.browse_view_columns)
                        }
                        ToolbarPill(
                            icon = viewIcon,
                            label = viewLabel,
                            trailingIcon = Icons.Rounded.KeyboardArrowDown,
                            active = false,
                            onClick = { showViewMenu = true },
                            modifier = Modifier.testTag("toggle_view_mode_button"),
                        )
                        DropdownMenu(expanded = showViewMenu, onDismissRequest = { showViewMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.browse_view_list)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ViewList, contentDescription = null) },
                                onClick = {
                                    showViewMenu = false
                                    onChangeViewMode(ViewMode.DETAILS)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.browse_view_grid)) },
                                leadingIcon = { Icon(Icons.Rounded.GridView, contentDescription = null) },
                                onClick = {
                                    showViewMenu = false
                                    onChangeViewMode(ViewMode.GRID)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.browse_view_columns)) },
                                leadingIcon = { Icon(Icons.Rounded.ViewColumn, contentDescription = null) },
                                onClick = {
                                    showViewMenu = false
                                    onChangeViewMode(ViewMode.COLUMNS)
                                },
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.browse_show_folder_sizes)) },
                                trailingIcon = if (state.showFolderSizes) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                } else null,
                                onClick = {
                                    showViewMenu = false
                                    onToggleShowFolderSizes()
                                },
                            )
                        }
                    }

                    ToolbarPill(
                        icon = if (state.showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        label = stringResource(R.string.browse_hidden),
                        active = state.showHidden,
                        onClick = onToggleHidden,
                        modifier = Modifier.testTag("browse_hidden_pill"),
                    )

                    if (state.entries.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.browse_items_count, state.entries.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.7f))

                if (state.isRestrictedScopedFolder) {
                    Surface(
                        color = if (state.shizukuStatus.isActive) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        } else {
                            surfaces.panelElevated
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("browse_shizuku_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (state.shizukuStatus.isActive) {
                                    stringResource(
                                        R.string.browse_shizuku_banner_active,
                                        state.shizukuStatus.privilegeLabel,
                                    )
                                } else {
                                    stringResource(R.string.browse_shizuku_banner_needed)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            if (!state.shizukuStatus.isActive) {
                                TextButton(
                                    onClick = onRequestShizuku,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("browse_shizuku_action"),
                                ) {
                                    Text(stringResource(R.string.home_shizuku_setup))
                                }
                            }
                        }
                    }
                }

                if (state.showDiscoveryCoachmark) {
                    FeatureDiscoveryCoachmark(
                        visible = true,
                        title = stringResource(R.string.coach_browse_title),
                        description = stringResource(R.string.coach_browse_desc),
                        dismissLabel = stringResource(R.string.action_got_it),
                        onDismiss = onDismissCoachmark,
                    )
                }

                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    when {
                        state.isLoading && state.entries.isEmpty() -> {
                            NexoSkeletonFileList(rowCount = 10)
                        }
                        state.errorMessage != null && state.entries.isEmpty() -> {
                            NexoEmptyOrErrorState(
                                title = stringResource(R.string.browse_error_title),
                                subtitle = state.errorMessage,
                                actionLabel = stringResource(R.string.action_retry),
                                onAction = onRefresh,
                            )
                        }
                        state.entries.isEmpty() -> {
                            NexoEmptyOrErrorState(
                                title = stringResource(R.string.browse_empty_title),
                                subtitle = stringResource(R.string.browse_empty_desc),
                                actionLabel = stringResource(R.string.action_new_folder),
                                onAction = { showNewFolderDialog = true },
                            )
                        }
                        state.viewMode == ViewMode.GRID || state.viewMode == ViewMode.COLUMNS -> {
                            val minCell = if (state.viewMode == ViewMode.COLUMNS) 210.dp else 148.dp
                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyVerticalGrid(
                                    state = gridState,
                                    columns = GridCells.Adaptive(minCell),
                                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 84.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    items(
                                        items = displayedEntries,
                                        key = { it.path },
                                        contentType = { if (it.isDirectory) "dir_grid" else "file_grid" },
                                    ) { entry ->
                                        val rowModel = FileRowUiModel(
                                            entry = entry,
                                            isSelected = entry.path in state.selectedPaths,
                                            isSelectionMode = isSelectionMode,
                                            listItemSize = state.listItemSize,
                                            fontSize = state.fontSize,
                                            showFileSize = state.showFileSize,
                                            showFileDate = state.showFileDate,
                                            showFileTime = state.showFileTime,
                                            showThumbnails = state.showThumbnails,
                                            pdfThumbnails = state.pdfThumbnails,
                                            videoThumbnails = state.videoThumbnails,
                                            musicArtwork = state.musicArtwork,
                                            apkIcons = state.apkIcons,
                                        )
                                        val isArchiveFile = !entry.isDirectory && (
                                            entry.category == FileCategory.ARCHIVES ||
                                                entry.extension.lowercase() in listOf("zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "rar")
                                            )
                                        val handleEntryClick: () -> Unit = {
                                            when {
                                                isSelectionMode -> onToggleSelect(entry.path)
                                                entry.isDirectory -> onEntryClick(entry)
                                                isArchiveFile -> {
                                                    if (state.openFilesDirectlyFromArchive) {
                                                        onBrowseArchiveContents(entry)
                                                    } else {
                                                        extractTarget = entry
                                                    }
                                                }
                                                else -> onEntryClick(entry)
                                            }
                                        }
                                        if (state.viewMode == ViewMode.COLUMNS) {
                                            NexoFileRow(
                                                model = rowModel,
                                                onClick = handleEntryClick,
                                                onLongClick = { onToggleSelect(entry.path) },
                                                onMoreClick = { contextMenuTarget = entry },
                                                showDivider = false,
                                            )
                                        } else {
                                            NexoGridTile(
                                                model = rowModel,
                                                onClick = handleEntryClick,
                                                onLongClick = { onToggleSelect(entry.path) },
                                                onMoreClick = { contextMenuTarget = entry },
                                            )
                                        }
                                    }
                                }
                                NexoVerticalScrollbar(
                                    state = gridState,
                                    enableFastScroll = state.enableFastScroll,
                                )
                            }
                        }
                        else -> {
                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    state = listState,
                                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 84.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    if (state.showParentDirectory && canNavigateUp) {
                                        item(key = "__parent_directory__") {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable(onClick = onNavigateUp)
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowUpward,
                                                    contentDescription = stringResource(R.string.cd_parent_folder),
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                                Spacer(Modifier.width(12.dp))
                                                Text(
                                                    text = "..",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            HorizontalDivider(
                                                thickness = 0.5.dp,
                                                color = surfaces.subtleBorder.copy(alpha = 0.45f),
                                                modifier = Modifier.padding(start = 48.dp, end = 12.dp),
                                            )
                                        }
                                    }
                                    items(
                                        items = displayedEntries,
                                        key = { it.path },
                                        contentType = { if (it.isDirectory) "dir_row" else "file_row" },
                                    ) { entry ->
                                        val rowModel = FileRowUiModel(
                                            entry = entry,
                                            isSelected = entry.path in state.selectedPaths,
                                            isSelectionMode = isSelectionMode,
                                            listItemSize = state.listItemSize,
                                            fontSize = state.fontSize,
                                            showFileSize = state.showFileSize,
                                            showFileDate = state.showFileDate,
                                            showFileTime = state.showFileTime,
                                            showThumbnails = state.showThumbnails,
                                            pdfThumbnails = state.pdfThumbnails,
                                            videoThumbnails = state.videoThumbnails,
                                            musicArtwork = state.musicArtwork,
                                            apkIcons = state.apkIcons,
                                        )
                                        val isArchiveFile = !entry.isDirectory && (
                                            entry.category == FileCategory.ARCHIVES ||
                                                entry.extension.lowercase() in listOf("zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "rar")
                                            )
                                        NexoFileRow(
                                            model = rowModel,
                                            onClick = {
                                                when {
                                                    isSelectionMode -> onToggleSelect(entry.path)
                                                    entry.isDirectory -> onEntryClick(entry)
                                                    isArchiveFile -> {
                                                        if (state.openFilesDirectlyFromArchive) {
                                                            onBrowseArchiveContents(entry)
                                                        } else {
                                                            extractTarget = entry
                                                        }
                                                    }
                                                    else -> onEntryClick(entry)
                                                }
                                            },
                                            onLongClick = { onToggleSelect(entry.path) },
                                            onMoreClick = { contextMenuTarget = entry },
                                        )
                                    }
                                }
                                NexoVerticalScrollbar(
                                    state = listState,
                                    enableFastScroll = state.enableFastScroll,
                                )
                            }
                        }
                    }
                }

                if (state.dualPaneEnabled) {
                    HorizontalDivider(thickness = 1.dp, color = surfaces.subtleBorder)
                    Surface(
                        color = if (state.activePane == 1) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else surfaces.panelBase,
                        border = BorderStroke(
                            1.dp,
                            if (state.activePane == 1) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else surfaces.subtleBorder,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clickable { onSetActivePane(1) },
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = state.secondaryPath,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = onCompareDualPanes,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .testTag("dual_pane_compare_button"),
                                ) {
                                    Icon(
                                        Icons.Rounded.CompareArrows,
                                        contentDescription = stringResource(R.string.diff_action_compare),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                val parentSec = java.io.File(state.secondaryPath.trimEnd('/')).parent
                                if (!parentSec.isNullOrBlank() && state.secondaryPath.trimEnd('/') != "/storage/emulated/0") {
                                    IconButton(
                                        onClick = { onNavigateSecondaryPath(parentSec) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.cd_parent_folder), modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(state.secondaryEntries, key = { it.path }) { secEntry ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onSetActivePane(1)
                                                if (secEntry.isDirectory) {
                                                    onNavigateSecondaryPath(secEntry.path)
                                                } else {
                                                    onEntryClick(secEntry)
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            if (secEntry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                            contentDescription = null,
                                            tint = if (secEntry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = secEntry.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    state.previewEntry?.let { previewTarget ->
        val siblingImages = remember(state.entries, previewTarget.path) {
            state.entries.filter { it.category == FileCategory.IMAGES }
        }
        val isMarkdown = previewTarget.extension.lowercase() in setOf("md", "markdown")
        RichFileViewerDialog(
            entry = previewTarget,
            siblingImages = siblingImages,
            initialText = state.previewTextContent,
            hexContent = state.previewHexContent,
            keyStoreResult = state.previewKeyStoreResult,
            selectedCharset = state.previewCharset,
            isMarkdownMode = isMarkdown,
            isEditMode = state.previewOpenInEditMode,
            onChangeCharset = onChangePreviewCharset,
            onSaveText = onSaveEditedText,
            onInspectKeyStore = onInspectKeyStore,
            onLoadHex = onLoadHexPreview,
            onCopyText = onCopyPathToClipboard,
            onOpenWithSystem = onOpenWithSystem,
            onShare = onShareSingle,
            onClose = onDismissPreview,
        )
    }

    contextMenuTarget?.let { target ->
        val isArch = !target.isDirectory && (
            target.category == FileCategory.ARCHIVES ||
                target.extension.lowercase() in setOf("zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "rar")
            )
        EntryContextMenuSheet(
            entry = target,
            onDismiss = { contextMenuTarget = null },
            onOpen = {
                if (target.isDirectory) onEntryClick(target) else onOpenWithSystem(target)
            },
            onCopy = { onStartClipboardSingle(target, false) },
            onMove = { onStartClipboardSingle(target, true) },
            onCompress = {
                contextMenuTarget = null
                if (target.path !in state.selectedPaths) {
                    onToggleSelect(target.path)
                }
                showCompressDialog = true
            },
            onExtract = if (isArch) {
                {
                    contextMenuTarget = null
                    extractTarget = target
                }
            } else null,
            onRename = { renameTarget = target },
            onShare = { onShareSingle(target) },
            onCopyPath = { onCopyPathToClipboard(target.path) },
            onPinFolder = { onTogglePinPath(target.path) },
            isInVault = target.path in state.vaultPaths,
            onPinHomeShortcut = { onPinHomeShortcut(target) },
            onToggleVault = { onToggleVault(target) },
            onColorTag = { colorTagTarget = target },
            onProperties = { onOpenDeepProperties(target) },
            onDelete = { onDeleteSingle(target) },
        )
    }

    colorTagTarget?.let { target ->
        ColorTagPickerDialog(
            entryName = target.name,
            currentTag = target.tagColor,
            onDismiss = { colorTagTarget = null },
            onSelectTag = { tagColor ->
                onSetEntryTagColor(target, tagColor)
            },
        )
    }

    if (showCompressDialog) {
        val initialName = if (state.selectedPaths.size == 1) {
            state.entries.firstOrNull { it.path in state.selectedPaths }?.name ?: "archive"
        } else {
            "archive_${System.currentTimeMillis() / 1000}"
        }
        val defaultDest = if (state.useCustomArchiveDir && state.archiveDirectory.isNotBlank()) {
            state.archiveDirectory
        } else {
            state.currentPath
        }
        CompressDialog(
            initialName = initialName,
            destinationDir = defaultDest,
            onDismiss = { showCompressDialog = false },
            onConfirm = { name, format, destDir, password ->
                showCompressDialog = false
                onCompressSelected(name, format, destDir, password)
            }
        )
    }

    state.pendingPasswordArchivePath?.let { archPath ->
        ArchivePasswordPromptDialog(
            archiveName = archPath.substringAfterLast('/'),
            onDismiss = onDismissArchivePasswordPrompt,
            onSubmit = onSubmitArchivePassword,
        )
    }

    extractTarget?.let { target ->
        ExtractActionDialog(
            archiveEntry = target,
            onDismiss = { extractTarget = null },
            onExtractHere = {
                onExtractArchive(target.path, state.currentPath)
                extractTarget = null
            },
            onExtractTo = {
                pendingExtractDestination = target.path
                extractTarget = null
            },
            onBrowseContents = {
                onBrowseArchiveContents(target)
                extractTarget = null
            }
        )
    }

    pendingExtractDestination?.let { archPath ->
        DestinationPickerDialog(
            title = stringResource(R.string.dialog_pick_extract_dir),
            currentPath = state.currentPath,
            recentDestinations = state.recentDestinations,
            onDismiss = { pendingExtractDestination = null },
            onBrowseAndPaste = {
                onExtractArchive(archPath, state.currentPath)
                pendingExtractDestination = null
            },
            onSelectDestination = { dest ->
                onExtractArchive(archPath, dest)
                pendingExtractDestination = null
            }
        )
    }

    state.activeArchiveForViewing?.let { (archivePath, entries) ->
        ArchiveBrowserSheet(
            archivePath = archivePath,
            archiveName = archivePath.substringAfterLast('/'),
            entries = entries,
            isLoading = state.isLoadingArchive,
            currentBrowsePath = state.currentPath,
            recentDestinations = state.recentDestinations,
            clipboardCount = state.clipboard?.count ?: 0,
            onDismiss = onDismissArchiveViewer,
            onOpenEntry = { entry -> onOpenArchiveEntry(archivePath, entry) },
            onExtractAll = { onExtractAllFromArchive(archivePath) },
            onExtractSelected = { selectedPaths, stripPrefix, destDir, removeAfter ->
                onExtractSelectedFromArchive(archivePath, selectedPaths, stripPrefix, destDir, removeAfter)
            },
            onDeleteZipEntries = { selectedPaths ->
                onDeleteZipEntries(archivePath, selectedPaths)
            },
            onCopyOrMoveInsideZip = { selectedPaths, sourceSubPath, targetFolderInZip, isMove ->
                onCopyOrMoveInsideZip(archivePath, selectedPaths, sourceSubPath, targetFolderInZip, isMove)
            },
            onPasteClipboardIntoZip = { targetFolderInZip ->
                onPasteClipboardIntoZip(archivePath, targetFolderInZip)
            },
        )
    }

    state.folderDiffSnapshot?.let { diff ->
        FolderDiffDialog(
            snapshot = diff,
            onCopyMissingRight = { onCopyMissingDiffItems(true) },
            onCopyMissingLeft = { onCopyMissingDiffItems(false) },
            onDismiss = onDismissFolderDiff,
        )
    }

    if (showInteractivePasteDialog && state.clipboard != null) {
        InteractivePasteDialog(
            count = state.clipboard.count,
            isMove = state.clipboard.isMove,
            sourceDir = state.clipboard.sourceDir,
            destinationDir = state.currentPath,
            onDismiss = { showInteractivePasteDialog = false },
            onConfirm = {
                showInteractivePasteDialog = false
                onPasteClipboardHere()
            }
        )
    }

    state.activeConflict?.let { conflict ->
        ConflictResolutionDialog(
            targetFileName = conflict.fileName,
            onDismiss = {
                onResolveConflict(com.nexo.filemanager.orchestrator.FileErrorResolution.SKIP, false)
            },
            onResolve = { resolution, applyToAll ->
                onResolveConflict(resolution, applyToAll)
            },
        )
    }

    if (showNewFolderDialog) {
        TextPromptDialog(
            title = stringResource(R.string.action_new_folder),
            initialValue = "",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = { name ->
                if (name.isNotBlank()) onCreateFolder(name)
                showNewFolderDialog = false
            },
        )
    }

    if (showNewFileDialog) {
        TextPromptDialog(
            title = stringResource(R.string.action_new_file),
            initialValue = "note.txt",
            onDismiss = { showNewFileDialog = false },
            onConfirm = { name ->
                if (name.isNotBlank()) onCreateEmptyFile(name)
                showNewFileDialog = false
            },
        )
    }

    if (showPathInputDialog) {
        TextPromptDialog(
            title = stringResource(R.string.browse_go_to_path),
            initialValue = state.currentPath,
            onDismiss = { showPathInputDialog = false },
            onConfirm = { path ->
                if (path.isNotBlank()) onNavigateToPath(path.trim())
                showPathInputDialog = false
            },
        )
    }

    renameTarget?.let { target ->
        TextPromptDialog(
            title = stringResource(R.string.action_rename),
            initialValue = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                if (newName.isNotBlank() && newName != target.name) {
                    onRenameEntry(target, newName)
                }
                renameTarget = null
            },
        )
    }

    if (showBatchRenameDialog) {
        val selectedEntries = remember(state.entries, state.selectedPaths) {
            state.entries.filter { it.path in state.selectedPaths }
        }
        BatchRenameDialog(
            entries = selectedEntries,
            onDismiss = { showBatchRenameDialog = false },
            onApply = { items ->
                showBatchRenameDialog = false
                onBatchRename(items)
            },
        )
    }

    state.deepPropertiesTarget?.let { target ->
        DeepPropertiesDialog(
            target = target,
            deepProps = state.deepProperties,
            isInVault = target.path in state.vaultPaths,
            onComputeChecksums = onComputeChecksums,
            onApplyChmod = onApplyChmod,
            onCopyText = onCopyPathToClipboard,
            onPinHomeShortcut = onPinHomeShortcut,
            onToggleVault = onToggleVault,
            onDismiss = onDismissDeepProperties,
        )
    }

    pendingTransferMode?.let { mode ->
        DestinationPickerDialog(
            title = if (mode == "COPY") stringResource(R.string.action_copy) else stringResource(R.string.action_move),
            currentPath = state.currentPath,
            recentDestinations = state.recentDestinations,
            onDismiss = { pendingTransferMode = null },
            onBrowseAndPaste = {
                if (mode == "COPY") onStartClipboardCopy() else onStartClipboardMove()
            },
            onSelectDestination = { dest ->
                if (mode == "COPY") onCopySelected(dest) else onMoveSelected(dest)
                pendingTransferMode = null
            },
        )
    }
}

@Composable
private fun ToolbarPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: ImageVector? = null,
) {
    val surfaces = LocalNexoSurfaces.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        } else {
            surfaces.panelBase
        },
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else surfaces.subtleBorder,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (trailingIcon != null) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun ContextualSelectionBar(
    singleEntry: FileEntry?,
    onClearSelection: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onCompress: () -> Unit,
    onDelete: () -> Unit,
    onRename: (FileEntry) -> Unit,
    onProperties: (FileEntry) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    Surface(
        color = surfaces.panelElevated,
        border = BorderStroke(1.dp, surfaces.subtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ContextualActionButton(
                icon = Icons.Rounded.Close,
                label = stringResource(R.string.action_close),
                onClick = onClearSelection,
                modifier = Modifier.weight(1f),
            )
            ContextualActionButton(
                icon = Icons.Rounded.Share,
                label = stringResource(R.string.action_share),
                onClick = onShare,
                modifier = Modifier.weight(1f).testTag("action_share"),
            )
            ContextualActionButton(
                icon = Icons.Rounded.ContentCopy,
                label = stringResource(R.string.action_copy),
                onClick = onCopy,
                modifier = Modifier.weight(1f).testTag("action_copy"),
            )
            ContextualActionButton(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                label = stringResource(R.string.action_move),
                onClick = onMove,
                modifier = Modifier.weight(1f).testTag("action_move"),
            )
            ContextualActionButton(
                icon = Icons.Rounded.FolderZip,
                label = stringResource(R.string.action_compress),
                onClick = onCompress,
                modifier = Modifier.weight(1f).testTag("action_compress"),
            )
            if (singleEntry != null) {
                ContextualActionButton(
                    icon = Icons.Rounded.DriveFileRenameOutline,
                    label = stringResource(R.string.action_rename),
                    onClick = { onRename(singleEntry) },
                    modifier = Modifier.weight(1f),
                )
                ContextualActionButton(
                    icon = Icons.Rounded.Info,
                    label = stringResource(R.string.action_properties),
                    onClick = { onProperties(singleEntry) },
                    modifier = Modifier.weight(1f),
                )
            }
            ContextualActionButton(
                icon = Icons.Rounded.Delete,
                label = stringResource(R.string.action_delete),
                tint = MaterialTheme.colorScheme.error,
                onClick = onDelete,
                modifier = Modifier.weight(1f).testTag("action_delete"),
            )
        }
    }
}

@Composable
private fun ContextualActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FloatingPasteBar(
    clipboard: BrowseClipboardUi,
    onPasteHere: () -> Unit,
    onCancel: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("browse_paste_bar"),
        shape = MaterialTheme.shapes.medium,
        color = surfaces.panelElevated,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentPaste,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (clipboard.isMove) {
                    stringResource(R.string.browse_clipboard_move, clipboard.count)
                } else {
                    stringResource(R.string.browse_clipboard_copy, clipboard.count)
                },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text(stringResource(R.string.action_cancel))
            }
            Button(
                onClick = onPasteHere,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("browse_paste_here_button"),
            ) {
                Text(stringResource(R.string.browse_paste_here))
            }
        }
    }
}

@Composable
private fun sortFieldLabel(field: SortField): String = when (field) {
    SortField.NAME -> stringResource(R.string.sort_name)
    SortField.SIZE -> stringResource(R.string.sort_size)
    SortField.MODIFIED -> stringResource(R.string.sort_date)
    SortField.TYPE -> stringResource(R.string.sort_type)
    SortField.FREQUENCY -> stringResource(R.string.sort_frequency)
}

@Preview(name = "Browse Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun BrowseScreenPreview() {
    NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        BrowseScreen(
            state = BrowseUiState(
                currentPath = "/storage/emulated/0/Documents",
                entries = listOf(
                    FileEntry(
                        volumeId = "internal",
                        parentPath = "/storage/emulated/0/Documents",
                        name = "Work",
                        path = "/storage/emulated/0/Documents/Work",
                        extension = "",
                        sizeBytes = 0L,
                        modifiedAtMillis = 1765238400000L,
                        isDirectory = true,
                        isHidden = false,
                        category = FileCategory.FOLDERS,
                        mimeType = "vnd.android.document/directory",
                        childCount = 12,
                    ),
                    FileEntry(
                        volumeId = "internal",
                        parentPath = "/storage/emulated/0/Documents",
                        name = "Design_Presentation.pptx",
                        path = "/storage/emulated/0/Documents/Design_Presentation.pptx",
                        extension = "pptx",
                        sizeBytes = 8_700_000L,
                        modifiedAtMillis = 1765238400000L,
                        isDirectory = false,
                        isHidden = false,
                        category = FileCategory.DOCUMENTS,
                        mimeType = "application/vnd.ms-powerpoint",
                    ),
                ),
            ),
            isExpandedScreen = false,
            onNavigateToPath = {},
            onNavigateUp = {},
            onCopyPathToClipboard = {},
            onRefresh = {},
            onChangeViewMode = {},
            onChangeSort = {},
            onToggleHidden = {},
            onTogglePin = {},
            onCreateFolder = {},
            onEntryClick = {},
            onToggleSelect = {},
            onSelectAll = {},
            onInvertSelection = {},
            onClearSelection = {},
            onCopySelected = {},
            onMoveSelected = {},
            onDeleteSelected = {},
            onShareSelected = {},
            onRenameEntry = { _, _ -> },
            onDismissPreview = {},
            onDismissCoachmark = {},
        )
    }
}
