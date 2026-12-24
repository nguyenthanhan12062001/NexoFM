package com.nexo.filemanager.feature.browse

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.components.NexoSkeletonFileList
import com.nexo.filemanager.designsystem.components.NexoVerticalScrollbar
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Composable
internal fun BrowseFavoritesPanel(
    pinnedFolders: List<Pair<String, String>>,
    currentPath: String,
    onNavigateToPath: (String) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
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
                items(pinnedFolders) { (pinName, pinPath) ->
                    val isCur = currentPath.trimEnd('/') == pinPath.trimEnd('/')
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

@Composable
internal fun BrowseShizukuBanner(
    listState: BrowseListState,
    onRequestShizuku: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseListViewport(
    listState: BrowseListState,
    baseEntries: List<FileEntry>,
    displayedEntries: List<FileEntry>,
    orderedKeys: List<String>,
    precomputedMetaByPath: Map<String, String>,
    selectionStateFlow: StateFlow<BrowseSelectionState>,
    displayPrefs: BrowseDisplayPrefs,
    overlayStateFlow: StateFlow<BrowseOverlayState>,
    shelfState: ShelfUiState,
    canNavigateUp: Boolean,
    isDragSelectActive: Boolean,
    gridColumns: Int,
    onGridColumnsChange: (Int) -> Unit,
    showGridColsHint: Boolean,
    lazyListState: LazyListState,
    lazyGridState: LazyGridState,
    pullToRefreshState: PullToRefreshState,
    toolbarScrollBehavior: TopAppBarScrollBehavior,
    toolbarFullHeightPx: Int,
    onToolbarHeightMeasured: (Int) -> Unit,
    sectionLabelProvider: (Int) -> String,
    showScrollToTop: Boolean,
    onRefresh: () -> Unit,
    onSetQuickFilter: (String, FileCategory?) -> Unit,
    onOpenInteractivePaste: () -> Unit,
    onPasteClipboardHere: () -> Unit,
    onCopyShelfHere: () -> Unit,
    onOpenNewFolder: () -> Unit,
    onDropEntriesIntoFolder: (List<String>, String, Boolean) -> Unit,
    onSetSelectedPaths: (Set<String>) -> Unit,
    onToggleSelect: (String) -> Unit,
    onEntryClick: (FileEntry) -> Unit,
    onOpenContextMenu: (FileEntry) -> Unit,
    onOpenQuickLook: (FileEntry) -> Unit,
    onDeleteSingle: (FileEntry) -> Unit,
    onNavigateUp: () -> Unit,
    onChangeSort: (SortSpec) -> Unit,
    onChangeViewMode: (ViewMode) -> Unit,
    onToggleShowFolderSizes: () -> Unit,
    onToggleMediaGrid: () -> Unit,
    onToggleFolderSpecificPref: () -> Unit,
    onToggleHidden: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    val density = LocalDensity.current
    val scrollScope = rememberCoroutineScope()
    val selectionStateSnapshot by selectionStateFlow.collectAsStateWithLifecycle()
    val overlayStateSnapshot by overlayStateFlow.collectAsStateWithLifecycle()
    val toolbarFullHeightDp = with(density) { toolbarFullHeightPx.toDp() }

    // Overlay container: list viewport height stays constant so collapsing toolbar never re-measures LazyColumn/Grid
    Box(modifier = modifier.fillMaxWidth()) {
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
                                if (displayPrefs.interactivePaste) onOpenInteractivePaste()
                                else onPasteClipboardHere()
                            }
                        }
                        shelfState.items.isNotEmpty() -> {
                            emptyActionLabel = stringResource(R.string.browse_empty_paste_shelf_cta, shelfState.items.size)
                            emptyActionCallback = onCopyShelfHere
                        }
                        else -> {
                            emptyActionLabel = stringResource(R.string.action_new_folder)
                            emptyActionCallback = onOpenNewFolder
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
                                    onColumnsChanged = onGridColumnsChange,
                                )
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
                                        onMoreClick = onOpenContextMenu,
                                        onThumbnailLongClick = onOpenQuickLook,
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
                                        onMoreClick = onOpenContextMenu,
                                        onThumbnailLongClick = onOpenQuickLook,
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
                        AnimatedVisibility(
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
                                    onMoreClick = onOpenContextMenu,
                                    onThumbnailLongClick = onOpenQuickLook,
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

        BrowseCollapsibleToolbar(
            displayPrefs = displayPrefs,
            listState = listState,
            toolbarScrollBehavior = toolbarScrollBehavior,
            toolbarFullHeightPx = toolbarFullHeightPx,
            onToolbarHeightMeasured = onToolbarHeightMeasured,
            onChangeSort = onChangeSort,
            onChangeViewMode = onChangeViewMode,
            onToggleShowFolderSizes = onToggleShowFolderSizes,
            onToggleMediaGrid = onToggleMediaGrid,
            onToggleFolderSpecificPref = onToggleFolderSpecificPref,
            onToggleHidden = onToggleHidden,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // Scroll-to-top floating mini pill when scrolled deep into folder
        AnimatedVisibility(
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
