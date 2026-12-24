package com.nexo.filemanager.feature.browse

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.imageLoader
import coil.request.ImageRequest
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FeatureDiscoveryCoachmark
import com.nexo.filemanager.designsystem.components.NexoBreadcrumbBar
import com.nexo.filemanager.designsystem.components.NexoFileMetadataFormatter
import com.nexo.filemanager.designsystem.components.NexoThumbnailHelper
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val context = LocalContext.current
    val shelfState by shelfStateFlow.collectAsStateWithLifecycle()
    val selectionStateSnapshot by selectionStateFlow.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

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
    val toolbarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(snapAnimationSpec = null)
    var toolbarFullHeightPx by remember { mutableIntStateOf(0) }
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
                    BrowseFavoritesPanel(
                        pinnedFolders = displayPrefs.pinnedFolders,
                        currentPath = listState.currentPath,
                        onNavigateToPath = onNavigateToPath,
                    )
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
                                    BrowseShizukuBanner(
                                        listState = listState,
                                        onRequestShizuku = onRequestShizuku,
                                    )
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

                                BrowseListViewport(
                                    listState = listState,
                                    baseEntries = baseEntries,
                                    displayedEntries = displayedEntries,
                                    orderedKeys = orderedKeys,
                                    precomputedMetaByPath = precomputedMetaByPath,
                                    selectionStateFlow = selectionStateFlow,
                                    displayPrefs = displayPrefs,
                                    overlayStateFlow = overlayStateFlow,
                                    shelfState = shelfState,
                                    canNavigateUp = canNavigateUp,
                                    isDragSelectActive = isDragSelectActive,
                                    gridColumns = gridColumns,
                                    onGridColumnsChange = { nextCols ->
                                        gridColumns = nextCols
                                        showGridColsHint = true
                                    },
                                    showGridColsHint = showGridColsHint,
                                    lazyListState = lazyListState,
                                    lazyGridState = lazyGridState,
                                    pullToRefreshState = pullToRefreshState,
                                    toolbarScrollBehavior = toolbarScrollBehavior,
                                    toolbarFullHeightPx = toolbarFullHeightPx,
                                    onToolbarHeightMeasured = { toolbarFullHeightPx = it },
                                    sectionLabelProvider = sectionLabelProvider,
                                    showScrollToTop = showScrollToTop,
                                    onRefresh = onRefresh,
                                    onSetQuickFilter = onSetQuickFilter,
                                    onOpenInteractivePaste = { showInteractivePasteDialog = true },
                                    onPasteClipboardHere = onPasteClipboardHere,
                                    onCopyShelfHere = onCopyShelfHere,
                                    onOpenNewFolder = { showNewFolderDialog = true },
                                    onDropEntriesIntoFolder = onDropEntriesIntoFolder,
                                    onSetSelectedPaths = onSetSelectedPaths,
                                    onToggleSelect = onToggleSelect,
                                    onEntryClick = onEntryClick,
                                    onOpenContextMenu = { contextMenuTarget = it },
                                    onOpenQuickLook = { quickLookTarget = it },
                                    onDeleteSingle = onDeleteSingle,
                                    onNavigateUp = onNavigateUp,
                                    onChangeSort = onChangeSort,
                                    onChangeViewMode = onChangeViewMode,
                                    onToggleShowFolderSizes = onToggleShowFolderSizes,
                                    onToggleMediaGrid = onToggleMediaGrid,
                                    onToggleFolderSpecificPref = onToggleFolderSpecificPref,
                                    onToggleHidden = onToggleHidden,
                                    modifier = Modifier.weight(1f),
                                )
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
