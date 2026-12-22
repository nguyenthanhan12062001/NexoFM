package com.nexo.filemanager.feature.browse

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.imageLoader
import coil.request.ImageRequest
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FeatureDiscoveryCoachmark
import com.nexo.filemanager.designsystem.components.NexoBreadcrumbBar
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.components.NexoFileMetadataFormatter
import com.nexo.filemanager.designsystem.components.NexoSkeletonFileList
import com.nexo.filemanager.designsystem.components.NexoThumbnailHelper
import com.nexo.filemanager.designsystem.components.NexoVerticalScrollbar
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import com.nexo.filemanager.orchestrator.FileErrorResolution
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BrowseScreen(
    listState: BrowseListState,
    selectionStateFlow: StateFlow<BrowseSelectionState>,
    displayPrefs: BrowseDisplayPrefs,
    overlayStateFlow: StateFlow<BrowseOverlayState>,
    isExpandedScreen: Boolean,
    canNavigateUp: Boolean,
    getScrollPosition: (String) -> Pair<Int, Int>,
    shelfStateFlow: StateFlow<ShelfUiState>,
    onAction: (BrowseUiAction) -> Unit,
    modifier: Modifier = Modifier,
    listSubfolders: (String) -> List<Pair<String, String>> = { emptyList() },
) {
    BrowseScreen(
        listState = listState,
        selectionStateFlow = selectionStateFlow,
        displayPrefs = displayPrefs,
        overlayStateFlow = overlayStateFlow,
        isExpandedScreen = isExpandedScreen,
        onNavigateToPath = { onAction(BrowseUiAction.NavigateTo(it)) },
        onNavigateUp = { onAction(BrowseUiAction.NavigateUp) },
        onCopyPathToClipboard = { onAction(BrowseUiAction.CopyPath(it)) },
        onRefresh = { onAction(BrowseUiAction.Refresh) },
        onChangeViewMode = { onAction(BrowseUiAction.ChangeViewMode(it)) },
        onChangeSort = { onAction(BrowseUiAction.ChangeSort(it)) },
        onToggleHidden = { onAction(BrowseUiAction.ToggleHidden) },
        onTogglePin = { onAction(BrowseUiAction.TogglePinCurrent) },
        onCreateFolder = { onAction(BrowseUiAction.CreateFolder(it)) },
        onEntryClick = { onAction(BrowseUiAction.EntryClick(it)) },
        onToggleSelect = { onAction(BrowseUiAction.ToggleSelect(it)) },
        onSelectAll = { onAction(BrowseUiAction.SelectAll) },
        onInvertSelection = { onAction(BrowseUiAction.InvertSelection) },
        onClearSelection = { onAction(BrowseUiAction.ClearSelection) },
        onCopySelected = { onAction(BrowseUiAction.CopySelected(it)) },
        onMoveSelected = { onAction(BrowseUiAction.MoveSelected(it)) },
        onDeleteSelected = { onAction(BrowseUiAction.DeleteSelected) },
        onShareSelected = { onAction(BrowseUiAction.ShareSelected) },
        onRenameEntry = { e, n -> onAction(BrowseUiAction.RenameEntry(e, n)) },
        onDismissCoachmark = { onAction(BrowseUiAction.DismissCoachmark) },
        onRequestShizuku = { onAction(BrowseUiAction.RequestShizuku) },
        canNavigateUp = canNavigateUp,
        getScrollPosition = getScrollPosition,
        onSaveScrollPosition = { p, i, o -> onAction(BrowseUiAction.SaveScrollPosition(p, i, o)) },
        onNavigateBackDestination = { onAction(BrowseUiAction.NavigateBackDestination) },
        onOpenSearchInFolder = { onAction(BrowseUiAction.OpenSearchInFolder) },
        onOpenWithSystem = { onAction(BrowseUiAction.OpenWithSystem(it)) },
        onTogglePinPath = { onAction(BrowseUiAction.TogglePinPath(it)) },
        onStartClipboardCopy = { onAction(BrowseUiAction.StartClipboardCopy) },
        onStartClipboardMove = { onAction(BrowseUiAction.StartClipboardMove) },
        onStartClipboardSingle = { e, m -> onAction(BrowseUiAction.StartClipboardSingle(e, m)) },
        onPasteClipboardHere = { onAction(BrowseUiAction.PasteClipboardHere) },
        onCancelClipboard = { onAction(BrowseUiAction.CancelClipboard) },
        onDeleteSingle = { onAction(BrowseUiAction.DeleteSingle(it)) },
        onShareSingle = { onAction(BrowseUiAction.ShareSingle(it)) },
        onCompressSelected = { n, f, d, pw -> onAction(BrowseUiAction.CompressSelected(n, f, d, pw)) },
        onBrowseArchiveContents = { onAction(BrowseUiAction.BrowseArchiveContents(it)) },
        onPromptArchiveOrApk = { onAction(BrowseUiAction.PromptArchiveOrApk(it)) },
        onResolveConflict = { r, all -> onAction(BrowseUiAction.ResolveConflict(r, all)) },
        onNewTab = { onAction(BrowseUiAction.NewTab) },
        onSelectTab = { onAction(BrowseUiAction.SelectTab(it)) },
        onCloseTab = { onAction(BrowseUiAction.CloseTab(it)) },
        onToggleDualPane = { onAction(BrowseUiAction.ToggleDualPane) },
        onSetActivePane = { onAction(BrowseUiAction.SetActivePane(it)) },
        onNavigateSecondaryPath = { onAction(BrowseUiAction.NavigateSecondaryPath(it)) },
        onCopyOrMoveToOtherPane = { onAction(BrowseUiAction.CopyOrMoveToOtherPane(it)) },
        onCreateEmptyFile = { onAction(BrowseUiAction.CreateEmptyFile(it)) },
        onRangeSelect = { onAction(BrowseUiAction.RangeSelect) },
        onBatchRename = { onAction(BrowseUiAction.BatchRename(it)) },
        onPinHomeShortcut = { onAction(BrowseUiAction.PinHomeShortcut(it)) },
        onToggleVault = { onAction(BrowseUiAction.ToggleVault(it)) },
        onOpenDeepProperties = { onAction(BrowseUiAction.OpenDeepProperties(it)) },
        onToggleShowFolderSizes = { onAction(BrowseUiAction.ToggleShowFolderSizes) },
        onSetEntryTagColor = { e, c -> onAction(BrowseUiAction.SetEntryTagColor(e, c)) },
        onCompareDualPanes = { onAction(BrowseUiAction.CompareDualPanes) },
        onDismissFolderDiff = { onAction(BrowseUiAction.DismissFolderDiff) },
        onCopyMissingDiffItems = { onAction(BrowseUiAction.CopyMissingDiffItems(it)) },
        onEncryptToNxVault = { onAction(BrowseUiAction.EncryptToNxVault(it)) },
        onDecryptNxVault = { onAction(BrowseUiAction.DecryptNxVault(it)) },
        shelfStateFlow = shelfStateFlow,
        onOpenShelf = { onAction(BrowseUiAction.OpenShelf) },
        onDismissShelf = { onAction(BrowseUiAction.DismissShelf) },
        onAddSelectedToShelf = { onAction(BrowseUiAction.AddSelectedToShelf) },
        onAddEntryToShelf = { onAction(BrowseUiAction.AddEntryToShelf(it)) },
        onRemoveShelfItem = { onAction(BrowseUiAction.RemoveShelfItem(it)) },
        onClearShelf = { onAction(BrowseUiAction.ClearShelf) },
        onCopyShelfHere = { onAction(BrowseUiAction.CopyShelfHere) },
        onMoveShelfHere = { onAction(BrowseUiAction.MoveShelfHere) },
        onShareShelf = { onAction(BrowseUiAction.ShareShelf) },
        onCompressShelf = { n, f, d, pw -> onAction(BrowseUiAction.CompressShelf(n, f, d, pw)) },
        listSubfolders = listSubfolders,
        onOpenArchiveAsTab = { onAction(BrowseUiAction.OpenArchiveAsTab(it)) },
        onCycleBrowseTab = { onAction(BrowseUiAction.CycleBrowseTab(it)) },
        onSetSelectedPaths = { onAction(BrowseUiAction.SetSelectedPaths(it)) },
        onSetQuickFilter = { q, cat -> onAction(BrowseUiAction.SetQuickFilter(q, cat)) },
        onToggleMediaGrid = { onAction(BrowseUiAction.ToggleMediaGrid) },
        onToggleFolderSpecificPref = { onAction(BrowseUiAction.ToggleFolderSpecificPref) },
        onDropEntriesIntoFolder = { srcs, dst, mv -> onAction(BrowseUiAction.DropEntriesIntoFolder(srcs, dst, mv)) },
        onToggleSecondarySelect = { onAction(BrowseUiAction.ToggleSecondarySelect(it)) },
        onClearSecondarySelection = { onAction(BrowseUiAction.ClearSecondarySelection) },
        onCopyOrMoveSecondaryToPrimary = { onAction(BrowseUiAction.CopyOrMoveSecondaryToPrimary(it)) },
        onDropToShelf = { paths ->
            val byPath = (listState.entries + listState.secondaryEntries).associateBy { it.path }
            paths.mapNotNull { byPath[it] }.forEach { onAction(BrowseUiAction.AddEntryToShelf(it)) }
        },
        modifier = modifier,
    )
}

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
    onPromptArchiveOrApk: (FileEntry) -> Unit = { onBrowseArchiveContents(it) },
    onOpenArchiveEntry: (archivePath: String, entry: ArchiveEntry) -> Unit = { _, _ -> },
    onExtractAllFromArchive: (archivePath: String) -> Unit = {},
    onDismissArchiveViewer: () -> Unit = {},
    onResolveConflict: (resolution: FileErrorResolution, applyToAll: Boolean) -> Unit = { _, _ -> },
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
    onEncryptToNxVault: (FileEntry) -> Unit = {},
    onDecryptNxVault: (FileEntry) -> Unit = {},
    shelfStateFlow: StateFlow<ShelfUiState> = MutableStateFlow(ShelfUiState()),
    onOpenShelf: () -> Unit = {},
    onDismissShelf: () -> Unit = {},
    onAddSelectedToShelf: () -> Unit = {},
    onAddEntryToShelf: (FileEntry) -> Unit = {},
    onRemoveShelfItem: (String) -> Unit = {},
    onClearShelf: () -> Unit = {},
    onCopyShelfHere: () -> Unit = {},
    onMoveShelfHere: () -> Unit = {},
    onShareShelf: () -> Unit = {},
    onCompressShelf: (name: String, format: String, destDir: String, password: String?) -> Unit = { _, _, _, _ -> },
    listSubfolders: (String) -> List<Pair<String, String>> = { emptyList() },
    onOpenArchiveAsTab: (FileEntry) -> Unit = {},
    onCycleBrowseTab: (Int) -> Unit = {},
    onSetSelectedPaths: (Set<String>) -> Unit = {},
    onSetQuickFilter: (String, FileCategory?) -> Unit = { _, _ -> },
    onToggleMediaGrid: () -> Unit = {},
    onToggleFolderSpecificPref: () -> Unit = {},
    onDropEntriesIntoFolder: (List<String>, String, Boolean) -> Unit = { _, _, _ -> },
    onToggleSecondarySelect: (String) -> Unit = {},
    onClearSecondarySelection: () -> Unit = {},
    onCopyOrMoveSecondaryToPrimary: (Boolean) -> Unit = {},
    onDropToShelf: (List<String>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val listState = remember(state) { state.toListState() }
    val displayPrefs = remember(state) { state.toDisplayPrefs() }
    val selectionFlow = remember { MutableStateFlow(state.toSelectionState()) }
    val overlayFlow = remember { MutableStateFlow(state.toOverlayState()) }
    LaunchedEffect(state.selectedPaths) {
        selectionFlow.value = state.toSelectionState()
    }
    LaunchedEffect(state) {
        overlayFlow.value = state.toOverlayState()
    }

    BrowseScreen(
        listState = listState,
        selectionStateFlow = selectionFlow,
        displayPrefs = displayPrefs,
        overlayStateFlow = overlayFlow,
        isExpandedScreen = isExpandedScreen,
        onNavigateToPath = onNavigateToPath,
        onNavigateUp = onNavigateUp,
        onCopyPathToClipboard = onCopyPathToClipboard,
        onRefresh = onRefresh,
        onChangeViewMode = onChangeViewMode,
        onChangeSort = onChangeSort,
        onToggleHidden = onToggleHidden,
        onTogglePin = onTogglePin,
        onCreateFolder = onCreateFolder,
        onEntryClick = onEntryClick,
        onToggleSelect = onToggleSelect,
        onSelectAll = onSelectAll,
        onInvertSelection = onInvertSelection,
        onClearSelection = onClearSelection,
        onCopySelected = onCopySelected,
        onMoveSelected = onMoveSelected,
        onDeleteSelected = onDeleteSelected,
        onShareSelected = onShareSelected,
        onRenameEntry = onRenameEntry,
        onDismissCoachmark = onDismissCoachmark,
        onRequestShizuku = onRequestShizuku,
        canNavigateUp = canNavigateUp,
        getScrollPosition = getScrollPosition,
        onSaveScrollPosition = onSaveScrollPosition,
        onNavigateBackDestination = onNavigateBackDestination,
        onOpenSearchInFolder = onOpenSearchInFolder,
        onOpenWithSystem = onOpenWithSystem,
        onTogglePinPath = onTogglePinPath,
        onStartClipboardCopy = onStartClipboardCopy,
        onStartClipboardMove = onStartClipboardMove,
        onStartClipboardSingle = onStartClipboardSingle,
        onPasteClipboardHere = onPasteClipboardHere,
        onCancelClipboard = onCancelClipboard,
        onDeleteSingle = onDeleteSingle,
        onShareSingle = onShareSingle,
        onCompressSelected = onCompressSelected,
        onBrowseArchiveContents = onBrowseArchiveContents,
        onPromptArchiveOrApk = onPromptArchiveOrApk,
        onResolveConflict = onResolveConflict,
        onNewTab = onNewTab,
        onSelectTab = onSelectTab,
        onCloseTab = onCloseTab,
        onToggleDualPane = onToggleDualPane,
        onSetActivePane = onSetActivePane,
        onNavigateSecondaryPath = onNavigateSecondaryPath,
        onCopyOrMoveToOtherPane = onCopyOrMoveToOtherPane,
        onCreateEmptyFile = onCreateEmptyFile,
        onRangeSelect = onRangeSelect,
        onBatchRename = onBatchRename,
        onPinHomeShortcut = onPinHomeShortcut,
        onToggleVault = onToggleVault,
        onOpenDeepProperties = onOpenDeepProperties,
        onToggleShowFolderSizes = onToggleShowFolderSizes,
        onSetEntryTagColor = onSetEntryTagColor,
        onCompareDualPanes = onCompareDualPanes,
        onDismissFolderDiff = onDismissFolderDiff,
        onCopyMissingDiffItems = onCopyMissingDiffItems,
        onEncryptToNxVault = onEncryptToNxVault,
        onDecryptNxVault = onDecryptNxVault,
        shelfStateFlow = shelfStateFlow,
        onOpenShelf = onOpenShelf,
        onDismissShelf = onDismissShelf,
        onAddSelectedToShelf = onAddSelectedToShelf,
        onAddEntryToShelf = onAddEntryToShelf,
        onRemoveShelfItem = onRemoveShelfItem,
        onClearShelf = onClearShelf,
        onCopyShelfHere = onCopyShelfHere,
        onMoveShelfHere = onMoveShelfHere,
        onShareShelf = onShareShelf,
        onCompressShelf = onCompressShelf,
        listSubfolders = listSubfolders,
        onOpenArchiveAsTab = onOpenArchiveAsTab,
        onCycleBrowseTab = onCycleBrowseTab,
        onSetSelectedPaths = onSetSelectedPaths,
        onSetQuickFilter = onSetQuickFilter,
        onToggleMediaGrid = onToggleMediaGrid,
        onToggleFolderSpecificPref = onToggleFolderSpecificPref,
        onDropEntriesIntoFolder = onDropEntriesIntoFolder,
        onToggleSecondarySelect = onToggleSecondarySelect,
        onClearSecondarySelection = onClearSecondarySelection,
        onCopyOrMoveSecondaryToPrimary = onCopyOrMoveSecondaryToPrimary,
        onDropToShelf = onDropToShelf,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    listState: BrowseListState,
    selectionStateFlow: StateFlow<BrowseSelectionState>,
    displayPrefs: BrowseDisplayPrefs,
    overlayStateFlow: StateFlow<BrowseOverlayState>,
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
    onBrowseArchiveContents: (FileEntry) -> Unit = {},
    onPromptArchiveOrApk: (FileEntry) -> Unit = { onBrowseArchiveContents(it) },
    onResolveConflict: (resolution: FileErrorResolution, applyToAll: Boolean) -> Unit = { _, _ -> },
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
    onToggleShowFolderSizes: () -> Unit = {},
    onSetEntryTagColor: (FileEntry, Int) -> Unit = { _, _ -> },
    onCompareDualPanes: () -> Unit = {},
    onDismissFolderDiff: () -> Unit = {},
    onCopyMissingDiffItems: (toRight: Boolean) -> Unit = {},
    onEncryptToNxVault: (FileEntry) -> Unit = {},
    onDecryptNxVault: (FileEntry) -> Unit = {},
    shelfStateFlow: StateFlow<ShelfUiState> = MutableStateFlow(ShelfUiState()),
    onOpenShelf: () -> Unit = {},
    onDismissShelf: () -> Unit = {},
    onAddSelectedToShelf: () -> Unit = {},
    onAddEntryToShelf: (FileEntry) -> Unit = {},
    onRemoveShelfItem: (String) -> Unit = {},
    onClearShelf: () -> Unit = {},
    onCopyShelfHere: () -> Unit = {},
    onMoveShelfHere: () -> Unit = {},
    onShareShelf: () -> Unit = {},
    onCompressShelf: (name: String, format: String, destDir: String, password: String?) -> Unit = { _, _, _, _ -> },
    listSubfolders: (String) -> List<Pair<String, String>> = { emptyList() },
    onOpenArchiveAsTab: (FileEntry) -> Unit = {},
    onCycleBrowseTab: (Int) -> Unit = {},
    onSetSelectedPaths: (Set<String>) -> Unit = {},
    onSetQuickFilter: (String, FileCategory?) -> Unit = { _, _ -> },
    onToggleMediaGrid: () -> Unit = {},
    onToggleFolderSpecificPref: () -> Unit = {},
    onDropEntriesIntoFolder: (List<String>, String, Boolean) -> Unit = { _, _, _ -> },
    onToggleSecondarySelect: (String) -> Unit = {},
    onClearSecondarySelection: () -> Unit = {},
    onCopyOrMoveSecondaryToPrimary: (Boolean) -> Unit = {},
    onDropToShelf: (List<String>) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    val context = LocalContext.current
    val shelfState by shelfStateFlow.collectAsStateWithLifecycle()
    val selectionStateSnapshot by selectionStateFlow.collectAsStateWithLifecycle()
    val overlayStateSnapshot by overlayStateFlow.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    var showSortMenu by remember { mutableStateOf(false) }
    var showViewMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showPathInputDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var contextMenuTarget by remember { mutableStateOf<FileEntry?>(null) }
    var colorTagTarget by remember { mutableStateOf<FileEntry?>(null) }
    var pendingTransferMode by remember { mutableStateOf<String?>(null) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var showBatchRenameDialog by remember { mutableStateOf(false) }
    var showInteractivePasteDialog by remember { mutableStateOf(false) }
    var quickLookTarget by remember { mutableStateOf<FileEntry?>(null) }
    var showQuickFilter by remember(listState.currentPath) { mutableStateOf(false) }
    var isDragSelectActive by remember { mutableStateOf(false) }
    var gridColumns by remember(isExpandedScreen) { mutableIntStateOf(if (isExpandedScreen) 4 else 2) }
    var showGridColsHint by remember { mutableStateOf(false) }

    LaunchedEffect(selectionStateSnapshot.selectedPaths.isEmpty()) {
        if (selectionStateSnapshot.selectedPaths.isEmpty()) {
            isDragSelectActive = false
        }
    }
    LaunchedEffect(showGridColsHint) {
        if (showGridColsHint) {
            delay(1100L)
            showGridColsHint = false
        }
    }

    val baseEntries = listState.quickFilteredEntries ?: listState.entries
    var renderedLimit by remember(listState.currentPath) { mutableIntStateOf(500) }
    val displayedEntries = remember(baseEntries, renderedLimit) {
        if (baseEntries.size <= renderedLimit) baseEntries else baseEntries.take(renderedLimit)
    }
    val orderedKeys = remember(displayedEntries) { displayedEntries.map { it.path } }

    // Incremental off-main-thread metadata formatting so expanding renderedLimit only formats new tail items
    val metaFormatKey = remember(
        listState.currentPath,
        displayPrefs.showFileSize,
        displayPrefs.showFileDate,
        displayPrefs.showFileTime,
    ) {
        "${listState.currentPath}|${displayPrefs.showFileSize}|${displayPrefs.showFileDate}|${displayPrefs.showFileTime}"
    }
    var metaCacheState by remember(metaFormatKey) {
        mutableStateOf(Pair(emptyList<FileEntry>(), emptyMap<String, String>()))
    }
    LaunchedEffect(displayedEntries, metaFormatKey) {
        val (prevEntries, prevMap) = metaCacheState
        val isPureAppend = prevEntries.isNotEmpty() &&
            displayedEntries.size > prevEntries.size &&
            prevEntries.indices.all { i ->
                val a = prevEntries[i]
                val b = displayedEntries[i]
                a.path == b.path && a.sizeBytes == b.sizeBytes && a.modifiedAtMillis == b.modifiedAtMillis && a.childCount == b.childCount
            }
        val toFormat = if (isPureAppend) {
            displayedEntries.subList(prevEntries.size, displayedEntries.size)
        } else if (prevEntries.size == displayedEntries.size && prevEntries.indices.all { i ->
                val a = prevEntries[i]
                val b = displayedEntries[i]
                a.path == b.path && a.sizeBytes == b.sizeBytes && a.modifiedAtMillis == b.modifiedAtMillis && a.childCount == b.childCount
            }
        ) {
            emptyList()
        } else {
            displayedEntries
        }
        if (toFormat.isEmpty()) return@LaunchedEffect
        val formattedDelta = withContext(Dispatchers.Default) {
            NexoFileMetadataFormatter.formatBatch(
                context = context,
                entries = toFormat,
                showParentPath = false,
                showFileSize = displayPrefs.showFileSize,
                showFileDate = displayPrefs.showFileDate,
                showFileTime = displayPrefs.showFileTime,
            )
        }
        val merged = if (isPureAppend) {
            LinkedHashMap<String, String>(prevMap.size + formattedDelta.size).apply {
                putAll(prevMap)
                putAll(formattedDelta)
            }
        } else {
            formattedDelta
        }
        metaCacheState = Pair(displayedEntries, merged)
    }
    val precomputedMetaByPath = metaCacheState.second

    val lazyListState = rememberLazyListState()
    val lazyGridState = rememberLazyGridState()
    val scrollScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val toolbarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(snapAnimationSpec = null)
    var toolbarFullHeightPx by remember { mutableIntStateOf(0) }
    val toolbarFullHeightDp = remember(toolbarFullHeightPx, density) {
        with(density) { toolbarFullHeightPx.toDp() }
    }
    val pullToRefreshState = rememberPullToRefreshState()

    val showScrollToTop by remember(displayPrefs.viewMode) {
        derivedStateOf {
            val firstIdx = if (displayPrefs.viewMode == ViewMode.DETAILS) {
                lazyListState.firstVisibleItemIndex
            } else {
                lazyGridState.firstVisibleItemIndex
            }
            firstIdx > 10
        }
    }

    val monthYearFmt = remember { SimpleDateFormat("MM/yyyy", Locale.getDefault()) }
    val sectionLabelProvider: (Int) -> String = remember(displayedEntries, displayPrefs.sortSpec.primary) {
        { idx ->
            val entry = displayedEntries.getOrNull(idx)
            if (entry == null) {
                ""
            } else {
                when (displayPrefs.sortSpec.primary) {
                    SortField.NAME -> {
                        val first = entry.name.firstOrNull()?.uppercaseChar()
                        if (first != null && first.isLetter()) first.toString() else "#"
                    }
                    SortField.MODIFIED -> {
                        if (entry.modifiedAtMillis > 0L) {
                            monthYearFmt.format(Date(entry.modifiedAtMillis))
                        } else ""
                    }
                    SortField.SIZE -> {
                        if (entry.isDirectory) "DIR" else ByteSizeFormatter.format(entry.sizeBytes)
                    }
                    SortField.TYPE -> {
                        if (entry.isDirectory) "DIR" else entry.extension.uppercase(Locale.ROOT).take(4).ifBlank { "FILE" }
                    }
                    SortField.FREQUENCY -> "#${idx + 1}"
                }
            }
        }
    }

    LaunchedEffect(listState.currentPath) {
        toolbarScrollBehavior.state.heightOffset = 0f
    }

    // Incrementally reveal huge folders in 500-item slices as user scrolls
    LaunchedEffect(baseEntries.size, displayPrefs.viewMode) {
        snapshotFlow {
            if (displayPrefs.viewMode == ViewMode.DETAILS) {
                lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            } else {
                lazyGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            }
        }.distinctUntilChanged().collect { lastIdx ->
            if (renderedLimit < baseEntries.size && lastIdx >= renderedLimit - 60) {
                renderedLimit = (renderedLimit + 500).coerceAtMost(baseEntries.size)
            }
        }
    }

    // Fling-aware prefetch: wait briefly while scrolling fast so Coil never floods decode queues
    LaunchedEffect(
        displayedEntries,
        listState.currentPath,
        displayPrefs.viewMode,
        displayPrefs.showThumbnails,
        displayPrefs.pdfThumbnails,
        displayPrefs.videoThumbnails,
        displayPrefs.musicArtwork,
        displayPrefs.apkIcons,
    ) {
        if (!displayPrefs.showThumbnails || displayedEntries.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            val isList = displayPrefs.viewMode == ViewMode.DETAILS
            val lastVisible = if (isList) {
                lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            } else {
                lazyGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            }
            val isScrolling = if (isList) {
                lazyListState.isScrollInProgress
            } else {
                lazyGridState.isScrollInProgress
            }
            lastVisible to isScrolling
        }.distinctUntilChanged().collectLatest { (lastVisible, isScrolling) ->
            if (displayedEntries.isEmpty()) return@collectLatest
            if (isScrolling) {
                delay(80L)
            }
            val start = (lastVisible + 1).coerceAtLeast(0)
            val end = (lastVisible + 20).coerceAtMost(displayedEntries.lastIndex)
            if (start > end) return@collectLatest
            val requests = withContext(Dispatchers.Default) {
                val list = ArrayList<ImageRequest>(end - start + 1)
                for (i in start..end) {
                    val req = NexoThumbnailHelper.buildRequest(
                        context = context,
                        entry = displayedEntries[i],
                        showThumbnails = true,
                        pdfThumbnails = displayPrefs.pdfThumbnails,
                        videoThumbnails = displayPrefs.videoThumbnails,
                        musicArtwork = displayPrefs.musicArtwork,
                        apkIcons = displayPrefs.apkIcons,
                    )
                    if (req != null) list.add(req)
                }
                list
            }
            val loader = context.imageLoader
            for (req in requests) {
                loader.enqueue(req)
            }
        }
    }

    // Restore scroll position when returning to a directory
    LaunchedEffect(listState.currentPath, listState.entries.isNotEmpty()) {
        if (listState.entries.isNotEmpty()) {
            val (idx, offset) = getScrollPosition(listState.currentPath)
            if (idx + 60 > renderedLimit) {
                renderedLimit = (idx + 120).coerceAtMost(listState.entries.size)
            }
            val clampedIdx = idx.coerceIn(0, (listState.entries.size - 1).coerceAtLeast(0))
            if (displayPrefs.viewMode == ViewMode.DETAILS) {
                lazyListState.scrollToItem(clampedIdx, offset)
            } else {
                lazyGridState.scrollToItem(clampedIdx, offset)
            }
        }
    }

    // Continuously persist scroll offset for the active path
    LaunchedEffect(listState.currentPath, displayPrefs.viewMode) {
        snapshotFlow {
            if (displayPrefs.viewMode == ViewMode.DETAILS) {
                lazyListState.firstVisibleItemIndex to lazyListState.firstVisibleItemScrollOffset
            } else {
                lazyGridState.firstVisibleItemIndex to lazyGridState.firstVisibleItemScrollOffset
            }
        }.distinctUntilChanged().collect { (idx, offset) ->
            if (listState.entries.isNotEmpty()) {
                onSaveScrollPosition(listState.currentPath, idx, offset)
            }
        }
    }

    BrowseBackHandlers(
        selectionStateFlow = selectionStateFlow,
        overlayStateFlow = overlayStateFlow,
        currentPath = listState.currentPath,
        volumes = listState.volumes,
        backButtonBehavior = displayPrefs.backButtonBehavior,
        canNavigateUp = canNavigateUp,
        onClearSelection = onClearSelection,
        onNavigateToPath = onNavigateToPath,
        onNavigateUp = onNavigateUp,
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !listState.dualPaneEnabled && !isDragSelectActive,
        drawerContent = {
            BrowseStorageDrawerContent(
                currentPath = listState.currentPath,
                volumes = listState.volumes,
                pinnedFolders = displayPrefs.pinnedFolders,
                onSelectPath = onNavigateToPath,
                onCloseDrawer = { scrollScope.launch { drawerState.close() } },
            )
        },
    ) {
        Scaffold(
            modifier = modifier,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                BrowseTopBarHost(
                    listState = listState,
                    selectionStateFlow = selectionStateFlow,
                    canNavigateUp = canNavigateUp,
                    onNavigateUp = onNavigateUp,
                    onNavigateBackDestination = onNavigateBackDestination,
                    onClearSelection = onClearSelection,
                    onRangeSelect = onRangeSelect,
                    onOpenBatchRename = { showBatchRenameDialog = true },
                    onSelectAll = onSelectAll,
                    onInvertSelection = onInvertSelection,
                    onToggleDualPane = onToggleDualPane,
                    onOpenSearchInFolder = onOpenSearchInFolder,
                    onOpenNewFolder = { showNewFolderDialog = true },
                    onOpenNewFile = { showNewFileDialog = true },
                    onNewTab = onNewTab,
                    onTogglePin = onTogglePin,
                    onPinHomeShortcut = onPinHomeShortcut,
                    onOpenPathInput = { showPathInputDialog = true },
                    onRefresh = onRefresh,
                    shelfCount = shelfState.items.size,
                    onOpenShelf = onOpenShelf,
                    isDragSelectActive = isDragSelectActive,
                    onToggleDragSelect = { isDragSelectActive = !isDragSelectActive },
                    showQuickFilter = showQuickFilter,
                    onToggleQuickFilter = {
                        val next = !showQuickFilter
                        showQuickFilter = next
                        if (!next && (listState.quickFilterQuery.isNotEmpty() || listState.quickFilterCategory != null)) {
                            onSetQuickFilter("", null)
                        }
                    },
                    onOpenDrawer = { scrollScope.launch { drawerState.open() } },
                )
            },
            bottomBar = {
                BrowseBottomBarHost(
                    listState = listState,
                    selectionStateFlow = selectionStateFlow,
                    displayPrefs = displayPrefs,
                    overlayStateFlow = overlayStateFlow,
                    onCopyOrMoveToOtherPane = onCopyOrMoveToOtherPane,
                    onClearSelection = onClearSelection,
                    onShareSelected = onShareSelected,
                    onStartClipboardCopy = onStartClipboardCopy,
                    onStartClipboardMove = onStartClipboardMove,
                    onPendingTransfer = { pendingTransferMode = it },
                    onOpenCompress = { showCompressDialog = true },
                    onDeleteSelected = onDeleteSelected,
                    onRename = { renameTarget = it },
                    onOpenDeepProperties = onOpenDeepProperties,
                    onOpenInteractivePaste = { showInteractivePasteDialog = true },
                    onPasteClipboardHere = onPasteClipboardHere,
                    onCancelClipboard = onCancelClipboard,
                    onAddSelectedToShelf = onAddSelectedToShelf,
                    shelfCount = shelfState.items.size,
                    onOpenShelf = onOpenShelf,
                    onDropToShelf = onDropToShelf,
                )
            },
            floatingActionButton = {
                BrowseFabHost(
                    displayPrefs = displayPrefs,
                    selectionStateFlow = selectionStateFlow,
                    overlayStateFlow = overlayStateFlow,
                    onOpenNewFolder = { showNewFolderDialog = true },
                    onOpenNewFile = { showNewFileDialog = true },
                    onPasteClipboard = {
                        if (displayPrefs.interactivePaste) {
                            showInteractivePasteDialog = true
                        } else {
                            onPasteClipboardHere()
                        }
                    },
                )
            },
        ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (isExpandedScreen && displayPrefs.showFavoritesPanel && displayPrefs.pinnedFolders.isNotEmpty()) {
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
                            items(displayPrefs.pinnedFolders) { (pinName, pinPath) ->
                                val isCur = listState.currentPath.trimEnd('/') == pinPath.trimEnd('/')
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
            BrowseDualPaneLayout(
                dualPaneEnabled = listState.dualPaneEnabled,
                isExpandedScreen = isExpandedScreen,
                listState = listState,
                displayPrefs = displayPrefs,
                onSetActivePane = onSetActivePane,
                onNavigateSecondaryPath = onNavigateSecondaryPath,
                onCompareDualPanes = onCompareDualPanes,
                onEntryClick = onEntryClick,
                onToggleSecondarySelect = onToggleSecondarySelect,
                onClearSecondarySelection = onClearSecondarySelection,
                onCopyOrMoveSecondaryToPrimary = onCopyOrMoveSecondaryToPrimary,
                onCopyPathToClipboard = onCopyPathToClipboard,
                onListSubfolders = listSubfolders,
                onDropPathsToPrimary = { srcs ->
                    onDropEntriesIntoFolder(srcs, listState.currentPath, true)
                },
                onDropPathsToSecondary = { srcs ->
                    onDropEntriesIntoFolder(srcs, listState.secondaryPath, true)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                primaryContent = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = if (listState.dualPaneEnabled) 1200.dp else 840.dp)
                                .nestedScroll(toolbarScrollBehavior.nestedScrollConnection),
                        ) {
                            BrowseTabStrip(
                                tabs = listState.tabs,
                                activeTabId = listState.activeTabId,
                                onSelectTab = onSelectTab,
                                onCloseTab = onCloseTab,
                                onNewTab = onNewTab,
                                onCycleTab = onCycleBrowseTab,
                            )

                            NexoBreadcrumbBar(
                                currentPath = listState.currentPath,
                                volumes = listState.volumes,
                                onSegmentClick = onNavigateToPath,
                                onSegmentLongClick = onCopyPathToClipboard,
                                onEditPathClick = { showPathInputDialog = true },
                                onListSubfolders = listSubfolders,
                            )

                            BrowseQuickFilterBar(
                                visible = showQuickFilter,
                                query = listState.quickFilterQuery,
                                selectedCategory = listState.quickFilterCategory,
                                onQueryChange = { onSetQuickFilter(it, listState.quickFilterCategory) },
                                onCategorySelect = { onSetQuickFilter(listState.quickFilterQuery, it) },
                                onClearFilter = { onSetQuickFilter("", null) },
                                onSearchAllDevice = onOpenSearchInFolder,
                            )

                    if (listState.isRestrictedScopedFolder) {
                        Surface(
                            color = if (listState.shizukuStatus.isActive) {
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
                                    text = if (listState.shizukuStatus.isActive) {
                                        stringResource(
                                            R.string.browse_shizuku_banner_active,
                                            listState.shizukuStatus.privilegeLabel,
                                        )
                                    } else {
                                        stringResource(R.string.browse_shizuku_banner_needed)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!listState.shizukuStatus.isActive) {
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

                    if (listState.showDiscoveryCoachmark) {
                        FeatureDiscoveryCoachmark(
                            visible = true,
                            title = stringResource(R.string.coach_browse_title),
                            description = stringResource(R.string.coach_browse_desc),
                            dismissLabel = stringResource(R.string.action_got_it),
                            onDismiss = onDismissCoachmark,
                        )
                    }

                    // Overlay container: list viewport height stays constant so collapsing toolbar never re-measures LazyColumn/Grid
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        PullToRefreshBox(
                            state = pullToRefreshState,
                            isRefreshing = listState.isRefreshing,
                            onRefresh = onRefresh,
                            indicator = {
                                PullToRefreshDefaults.Indicator(
                                    state = pullToRefreshState,
                                    isRefreshing = listState.isRefreshing,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = toolbarFullHeightDp),
                                )
                            },
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            when {
                                listState.isLoading && listState.entries.isEmpty() -> {
                                    NexoSkeletonFileList(
                                        rowCount = 10,
                                        modifier = Modifier.padding(top = toolbarFullHeightDp),
                                    )
                                }
                                listState.errorMessage != null && listState.entries.isEmpty() -> {
                                    NexoEmptyOrErrorState(
                                        title = stringResource(R.string.browse_error_title),
                                        subtitle = listState.errorMessage,
                                        actionLabel = stringResource(R.string.action_retry),
                                        onAction = onRefresh,
                                        modifier = Modifier.padding(top = toolbarFullHeightDp),
                                    )
                                }
                                baseEntries.isEmpty() -> {
                                    val clip = overlayStateSnapshot.clipboard
                                    val isFiltered = listState.quickFilterQuery.isNotBlank() || listState.quickFilterCategory != null
                                    val emptyActionLabel: String
                                    val emptyActionCallback: () -> Unit
                                    when {
                                        isFiltered -> {
                                            emptyActionLabel = stringResource(R.string.browse_quick_filter_clear)
                                            emptyActionCallback = { onSetQuickFilter("", null) }
                                        }
                                        clip != null -> {
                                            emptyActionLabel = stringResource(R.string.browse_empty_paste_cta, clip.count)
                                            emptyActionCallback = {
                                                if (displayPrefs.interactivePaste) showInteractivePasteDialog = true
                                                else onPasteClipboardHere()
                                            }
                                        }
                                        shelfState.items.isNotEmpty() -> {
                                            emptyActionLabel = stringResource(R.string.browse_empty_paste_shelf_cta, shelfState.items.size)
                                            emptyActionCallback = onCopyShelfHere
                                        }
                                        else -> {
                                            emptyActionLabel = stringResource(R.string.action_new_folder)
                                            emptyActionCallback = { showNewFolderDialog = true }
                                        }
                                    }
                                    NexoEmptyOrErrorState(
                                        title = stringResource(R.string.browse_empty_title),
                                        subtitle = stringResource(R.string.browse_empty_desc),
                                        actionLabel = emptyActionLabel,
                                        onAction = emptyActionCallback,
                                        modifier = Modifier.padding(top = toolbarFullHeightDp),
                                    )
                                }
                                displayPrefs.viewMode == ViewMode.GRID || displayPrefs.viewMode == ViewMode.COLUMNS -> {
                                    val dropHandler: ((List<String>, String) -> Unit)? = if (!listState.currentPath.startsWith("archive://")) {
                                        { srcs, target -> onDropEntriesIntoFolder(srcs, target, true) }
                                    } else null
                                    val gridCells = if (displayPrefs.viewMode == ViewMode.COLUMNS) {
                                        GridCells.Adaptive(210.dp)
                                    } else {
                                        GridCells.Fixed(gridColumns)
                                    }
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        LazyVerticalGrid(
                                            state = lazyGridState,
                                            columns = gridCells,
                                            contentPadding = PaddingValues(
                                                start = 8.dp,
                                                end = 8.dp,
                                                top = toolbarFullHeightDp + 6.dp,
                                                bottom = 84.dp,
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .pinchGridColumns(
                                                    enabled = displayPrefs.viewMode == ViewMode.GRID && !isDragSelectActive,
                                                    currentColumns = gridColumns,
                                                ) { nextCols ->
                                                    gridColumns = nextCols
                                                    showGridColsHint = true
                                                }
                                                .dragToSelectGrid(
                                                    enabled = isDragSelectActive,
                                                    gridState = lazyGridState,
                                                    orderedKeys = orderedKeys,
                                                    selectedKeys = selectionStateSnapshot.selectedPaths,
                                                    scope = scrollScope,
                                                    onUpdateSelection = onSetSelectedPaths,
                                                ),
                                        ) {
                                            items(
                                                items = displayedEntries,
                                                key = { it.path },
                                                contentType = { if (it.isDirectory) "dir_grid" else "file_grid" },
                                            ) { entry ->
                                                val meta = precomputedMetaByPath[entry.path]
                                                if (displayPrefs.viewMode == ViewMode.COLUMNS) {
                                                    BrowseSelectableRowSlot(
                                                        entry = entry,
                                                        precomputedMeta = meta,
                                                        isColumnCard = true,
                                                        selectionStateFlow = selectionStateFlow,
                                                        displayPrefs = displayPrefs,
                                                        onToggleSelect = onToggleSelect,
                                                        onEntryClick = onEntryClick,
                                                        onMoreClick = { contextMenuTarget = it },
                                                        onThumbnailLongClick = { quickLookTarget = it },
                                                        enableSwipeActions = !isDragSelectActive && !listState.currentPath.startsWith("archive://"),
                                                        onDeleteSingle = onDeleteSingle,
                                                        onDropEntriesIntoFolder = dropHandler,
                                                    )
                                                } else {
                                                    BrowseSelectableGridSlot(
                                                        entry = entry,
                                                        precomputedMeta = meta,
                                                        isMediaGrid = listState.isMediaGrid,
                                                        selectionStateFlow = selectionStateFlow,
                                                        displayPrefs = displayPrefs,
                                                        onToggleSelect = onToggleSelect,
                                                        onEntryClick = onEntryClick,
                                                        onMoreClick = { contextMenuTarget = it },
                                                        onThumbnailLongClick = { quickLookTarget = it },
                                                        onDropEntriesIntoFolder = dropHandler,
                                                    )
                                                }
                                            }
                                        }
                                        NexoVerticalScrollbar(
                                            state = lazyGridState,
                                            enableFastScroll = displayPrefs.enableFastScroll,
                                            sectionLabelProvider = sectionLabelProvider,
                                            modifier = Modifier.padding(top = toolbarFullHeightDp),
                                        )
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = showGridColsHint,
                                            enter = fadeIn() + scaleIn(initialScale = 0.9f),
                                            exit = fadeOut() + scaleOut(targetScale = 0.9f),
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .padding(top = toolbarFullHeightDp + 10.dp),
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = surfaces.panelElevated,
                                                shadowElevation = 4.dp,
                                                border = BorderStroke(1.dp, surfaces.subtleBorder),
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.browse_pinch_columns_hint, gridColumns),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    val dropHandler: ((List<String>, String) -> Unit)? = if (!listState.currentPath.startsWith("archive://")) {
                                        { srcs, target -> onDropEntriesIntoFolder(srcs, target, true) }
                                    } else null
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        LazyColumn(
                                            state = lazyListState,
                                            contentPadding = PaddingValues(
                                                start = 4.dp,
                                                end = 4.dp,
                                                top = toolbarFullHeightDp + 2.dp,
                                                bottom = 84.dp,
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .dragToSelectList(
                                                    enabled = isDragSelectActive,
                                                    listState = lazyListState,
                                                    orderedKeys = orderedKeys,
                                                    selectedKeys = selectionStateSnapshot.selectedPaths,
                                                    scope = scrollScope,
                                                    onUpdateSelection = onSetSelectedPaths,
                                                ),
                                        ) {
                                            if (displayPrefs.showParentDirectory && canNavigateUp) {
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
                                                BrowseSelectableRowSlot(
                                                    entry = entry,
                                                    precomputedMeta = precomputedMetaByPath[entry.path],
                                                    isColumnCard = false,
                                                    selectionStateFlow = selectionStateFlow,
                                                    displayPrefs = displayPrefs,
                                                    onToggleSelect = onToggleSelect,
                                                    onEntryClick = onEntryClick,
                                                    onMoreClick = { contextMenuTarget = it },
                                                    onThumbnailLongClick = { quickLookTarget = it },
                                                    enableSwipeActions = !isDragSelectActive && !listState.currentPath.startsWith("archive://"),
                                                    onDeleteSingle = onDeleteSingle,
                                                    onDropEntriesIntoFolder = dropHandler,
                                                )
                                            }
                                        }
                                        NexoVerticalScrollbar(
                                            state = lazyListState,
                                            enableFastScroll = displayPrefs.enableFastScroll,
                                            sectionLabelProvider = sectionLabelProvider,
                                            modifier = Modifier.padding(top = toolbarFullHeightDp),
                                        )
                                    }
                                }
                            }
                        }

                        // Collapsible toolbar overlay: updates heightOffsetLimit from placeable.height directly (zero feedback loop)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .clipToBounds()
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    if (placeable.height > 0 && toolbarFullHeightPx != placeable.height) {
                                        toolbarFullHeightPx = placeable.height
                                    }
                                    val targetLimit = -placeable.height.toFloat()
                                    if (placeable.height > 0 && toolbarScrollBehavior.state.heightOffsetLimit != targetLimit) {
                                        toolbarScrollBehavior.state.heightOffsetLimit = targetLimit
                                    }
                                    val offset = toolbarScrollBehavior.state.heightOffset.coerceIn(targetLimit, 0f)
                                    val visibleHeight = (placeable.height + offset).roundToInt().coerceIn(0, placeable.height)
                                    layout(placeable.width, visibleHeight) {
                                        placeable.placeRelative(0, offset.roundToInt())
                                    }
                                }
                                .graphicsLayer {
                                    alpha = (1f - toolbarScrollBehavior.state.collapsedFraction).coerceIn(0f, 1f)
                                }
                                .background(MaterialTheme.colorScheme.background),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box {
                                    val activeSortLabel = sortFieldLabel(displayPrefs.sortSpec.primary)
                                    ToolbarPill(
                                        icon = Icons.AutoMirrored.Rounded.Sort,
                                        label = "${stringResource(R.string.browse_sort)} · $activeSortLabel",
                                        trailingIcon = if (displayPrefs.sortSpec.direction == SortDirection.ASC) {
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
                                            val selected = displayPrefs.sortSpec.primary == field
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
                                                            imageVector = if (displayPrefs.sortSpec.direction == SortDirection.ASC) {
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
                                                    val dir = if (selected && displayPrefs.sortSpec.direction == SortDirection.ASC) {
                                                        SortDirection.DESC
                                                    } else {
                                                        SortDirection.ASC
                                                    }
                                                    onChangeSort(displayPrefs.sortSpec.copy(primary = field, direction = dir))
                                                    showSortMenu = false
                                                },
                                            )
                                        }
                                    }
                                }

                                Box {
                                    val viewIcon = when (displayPrefs.viewMode) {
                                        ViewMode.DETAILS -> Icons.AutoMirrored.Rounded.ViewList
                                        ViewMode.GRID -> Icons.Rounded.GridView
                                        ViewMode.COLUMNS -> Icons.Rounded.ViewColumn
                                    }
                                    val viewLabel = when (displayPrefs.viewMode) {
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
                                            trailingIcon = if (displayPrefs.showFolderSizes) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                            } else null,
                                            onClick = {
                                                showViewMenu = false
                                                onToggleShowFolderSizes()
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browse_media_grid_toggle)) },
                                            trailingIcon = if (listState.isMediaGrid) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                            } else null,
                                            onClick = {
                                                showViewMenu = false
                                                onToggleMediaGrid()
                                            },
                                            modifier = Modifier.testTag("browse_media_grid_toggle"),
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browse_folder_pref_toggle)) },
                                            trailingIcon = if (listState.hasCustomFolderPref) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                            } else null,
                                            onClick = {
                                                showViewMenu = false
                                                onToggleFolderSpecificPref()
                                            },
                                            modifier = Modifier.testTag("browse_folder_pref_toggle"),
                                        )
                                    }
                                }

                                ToolbarPill(
                                    icon = if (displayPrefs.showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                    label = stringResource(R.string.browse_hidden),
                                    active = displayPrefs.showHidden,
                                    onClick = onToggleHidden,
                                    modifier = Modifier.testTag("browse_hidden_pill"),
                                )

                                if (listState.entries.isNotEmpty()) {
                                    Text(
                                        text = stringResource(R.string.browse_items_count, listState.entries.size),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.7f))
                        }

                        // Scroll-to-top floating mini pill when scrolled deep into folder
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showScrollToTop,
                            enter = fadeIn() + scaleIn(initialScale = 0.85f),
                            exit = fadeOut() + scaleOut(targetScale = 0.85f),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 20.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = surfaces.panelElevated,
                                shadowElevation = 4.dp,
                                border = BorderStroke(1.dp, surfaces.subtleBorder),
                                onClick = {
                                    scrollScope.launch {
                                        toolbarScrollBehavior.state.heightOffset = 0f
                                        if (displayPrefs.viewMode == ViewMode.DETAILS) {
                                            lazyListState.animateScrollToItem(0)
                                        } else {
                                            lazyGridState.animateScrollToItem(0)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("browse_scroll_to_top"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = stringResource(R.string.browse_scroll_to_top),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.browse_scroll_to_top),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                        }
                    }
                }
                },
            )
        }
    }
    }

    BrowseOverlayDialogsHost(
        listState = listState,
        selectionStateFlow = selectionStateFlow,
        displayPrefs = displayPrefs,
        overlayStateFlow = overlayStateFlow,
        contextMenuTarget = contextMenuTarget,
        onDismissContextMenu = { contextMenuTarget = null },
        colorTagTarget = colorTagTarget,
        onSetColorTagTarget = { colorTagTarget = it },
        showCompressDialog = showCompressDialog,
        onDismissCompressDialog = { showCompressDialog = false },
        onOpenCompressDialog = { showCompressDialog = true },
        showInteractivePasteDialog = showInteractivePasteDialog,
        onDismissInteractivePasteDialog = { showInteractivePasteDialog = false },
        showNewFolderDialog = showNewFolderDialog,
        onDismissNewFolderDialog = { showNewFolderDialog = false },
        showNewFileDialog = showNewFileDialog,
        onDismissNewFileDialog = { showNewFileDialog = false },
        showPathInputDialog = showPathInputDialog,
        onDismissPathInputDialog = { showPathInputDialog = false },
        renameTarget = renameTarget,
        onSetRenameTarget = { renameTarget = it },
        showBatchRenameDialog = showBatchRenameDialog,
        onDismissBatchRenameDialog = { showBatchRenameDialog = false },
        pendingTransferMode = pendingTransferMode,
        onDismissTransferMode = { pendingTransferMode = null },
        onEntryClick = onEntryClick,
        onOpenWithSystem = onOpenWithSystem,
        onStartClipboardSingle = onStartClipboardSingle,
        onToggleSelect = onToggleSelect,
        onPromptArchiveOrApk = onPromptArchiveOrApk,
        onBrowseArchiveContents = onBrowseArchiveContents,
        onOpenArchiveAsTab = onOpenArchiveAsTab,
        onShareSingle = onShareSingle,
        onCopyPathToClipboard = onCopyPathToClipboard,
        onTogglePinPath = onTogglePinPath,
        onPinHomeShortcut = onPinHomeShortcut,
        onToggleVault = onToggleVault,
        onOpenDeepProperties = onOpenDeepProperties,
        onDeleteSingle = onDeleteSingle,
        onSetEntryTagColor = onSetEntryTagColor,
        onCompressSelected = onCompressSelected,
        onCopyMissingDiffItems = onCopyMissingDiffItems,
        onDismissFolderDiff = onDismissFolderDiff,
        onPasteClipboardHere = onPasteClipboardHere,
        onResolveConflict = onResolveConflict,
        onCreateFolder = onCreateFolder,
        onCreateEmptyFile = onCreateEmptyFile,
        onNavigateToPath = onNavigateToPath,
        onRenameEntry = onRenameEntry,
        onBatchRename = onBatchRename,
        onStartClipboardCopy = onStartClipboardCopy,
        onStartClipboardMove = onStartClipboardMove,
        onCopySelected = onCopySelected,
        onMoveSelected = onMoveSelected,
        onEncryptToNxVault = onEncryptToNxVault,
        onDecryptNxVault = onDecryptNxVault,
        shelfStateFlow = shelfStateFlow,
        onAddEntryToShelf = onAddEntryToShelf,
        onDismissShelf = onDismissShelf,
        onRemoveShelfItem = onRemoveShelfItem,
        onClearShelf = onClearShelf,
        onCopyShelfHere = onCopyShelfHere,
        onMoveShelfHere = onMoveShelfHere,
        onShareShelf = onShareShelf,
        onCompressShelf = onCompressShelf,
    )

    quickLookTarget?.let { target ->
        QuickLookPopupDialog(
            entry = target,
            siblingEntries = displayedEntries,
            onDismiss = { quickLookTarget = null },
            onOpenFullViewer = { opened ->
                quickLookTarget = null
                onEntryClick(opened)
            },
            onShare = onShareSingle,
            onAddToShelf = onAddEntryToShelf,
            onTrash = { trashed ->
                quickLookTarget = null
                onDeleteSingle(trashed)
            },
        )
    }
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
