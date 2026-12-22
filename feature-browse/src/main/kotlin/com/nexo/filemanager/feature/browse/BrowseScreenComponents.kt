package com.nexo.filemanager.feature.browse

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.SwipeVertical
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FileRowUiModel
import com.nexo.filemanager.designsystem.components.NexoFileRow
import com.nexo.filemanager.designsystem.components.NexoGridTile
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.orchestrator.FileErrorResolution
import kotlinx.coroutines.flow.StateFlow
import java.io.File

@Composable
internal fun BrowseBackHandlers(
    selectionStateFlow: StateFlow<BrowseSelectionState>,
    overlayStateFlow: StateFlow<BrowseOverlayState>,
    currentPath: String,
    volumes: List<StorageVolumeInfo>,
    backButtonBehavior: String,
    canNavigateUp: Boolean,
    onClearSelection: () -> Unit,
    onNavigateToPath: (String) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val selectionState by selectionStateFlow.collectAsStateWithLifecycle()
    val overlayState by overlayStateFlow.collectAsStateWithLifecycle()
    val isSelectionMode = selectionState.selectedPaths.isNotEmpty()
    BackHandler(enabled = isSelectionMode) {
        onClearSelection()
    }
    BackHandler(
        enabled = !isSelectionMode &&
            overlayState.previewEntry == null &&
            !overlayState.isArchiveViewerOpen &&
            overlayState.pendingArchiveActionEntry == null &&
            canNavigateUp,
    ) {
        if (backButtonBehavior == "Storage Root" || backButtonBehavior == "Root") {
            val root = volumes.firstOrNull()?.rootPath ?: "/storage/emulated/0"
            if (currentPath.trimEnd('/') != root.trimEnd('/')) {
                onNavigateToPath(root)
            } else {
                onNavigateUp()
            }
        } else {
            onNavigateUp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseTopBarHost(
    listState: BrowseListState,
    selectionStateFlow: StateFlow<BrowseSelectionState>,
    canNavigateUp: Boolean,
    onNavigateUp: () -> Unit,
    onNavigateBackDestination: () -> Unit,
    onClearSelection: () -> Unit,
    onRangeSelect: () -> Unit,
    onOpenBatchRename: () -> Unit,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onToggleDualPane: () -> Unit,
    onOpenSearchInFolder: () -> Unit,
    onOpenNewFolder: () -> Unit,
    onOpenNewFile: () -> Unit,
    onNewTab: () -> Unit,
    onTogglePin: () -> Unit,
    onPinHomeShortcut: (FileEntry) -> Unit,
    onOpenPathInput: () -> Unit,
    onRefresh: () -> Unit,
    shelfCount: Int = 0,
    onOpenShelf: () -> Unit = {},
    isDragSelectActive: Boolean = false,
    onToggleDragSelect: () -> Unit = {},
    showQuickFilter: Boolean = false,
    onToggleQuickFilter: () -> Unit = {},
    onOpenDrawer: (() -> Unit)? = null,
) {
    val surfaces = LocalNexoSurfaces.current
    val spacing = LocalNexoSpacing.current
    val selectionState by selectionStateFlow.collectAsStateWithLifecycle()
    val selectedCount = selectionState.selectedPaths.size
    var showOverflowMenu by remember { mutableStateOf(false) }

    if (selectedCount > 0) {
        val selectedLabel = if (selectionState.isComputingSelectedSize && selectionState.selectedTotalBytes == 0L) {
            "${stringResource(R.string.browse_selected_count, selectedCount)} · ${stringResource(R.string.browse_computing_size)}"
        } else {
            stringResource(
                R.string.browse_selected_count_with_size,
                selectedCount,
                ByteSizeFormatter.format(selectionState.selectedTotalBytes),
            )
        }
        TopAppBar(
            expandedHeight = spacing.compactBarHeight,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = surfaces.panelElevated),
            title = {
                Text(
                    text = selectedLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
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
                IconButton(
                    onClick = onToggleDragSelect,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("drag_to_select_toggle"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwipeVertical,
                        contentDescription = stringResource(R.string.browse_drag_to_select),
                        tint = if (isDragSelectActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (selectedCount >= 2) {
                    IconButton(
                        onClick = onRangeSelect,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.LinearScale, contentDescription = stringResource(R.string.action_range_select))
                    }
                    IconButton(
                        onClick = onOpenBatchRename,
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
        val isVirtualArchive = listState.currentPath.startsWith("archive://")
        TopAppBar(
            expandedHeight = spacing.compactBarHeight,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            navigationIcon = {
                if (canNavigateUp) {
                    IconButton(
                        onClick = onNavigateUp,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                } else if (onOpenDrawer != null) {
                    IconButton(
                        onClick = onOpenDrawer,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("browse_open_drawer_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = stringResource(R.string.browse_drawer_open),
                        )
                    }
                } else {
                    IconButton(
                        onClick = onNavigateBackDestination,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isVirtualArchive) {
                        Icon(
                            imageVector = Icons.Rounded.FolderZip,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    val titleText = listState.volumes
                        .firstOrNull { it.rootPath.trimEnd('/') == listState.currentPath.trimEnd('/') }
                        ?.label
                        ?: listState.currentPath.removePrefix("archive://").trimEnd('/').substringAfterLast('/').ifBlank { "/" }
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (listState.isCachedData) {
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
                    onClick = onOpenShelf,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("browse_shelf_button"),
                ) {
                    if (shelfCount > 0) {
                        BadgedBox(
                            badge = {
                                Badge {
                                    Text(if (shelfCount > 99) "99+" else "$shelfCount")
                                }
                            },
                        ) {
                            Icon(
                                Icons.Rounded.Inventory2,
                                contentDescription = stringResource(R.string.shelf_cd_open),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        Icon(
                            Icons.Rounded.Inventory2,
                            contentDescription = stringResource(R.string.shelf_cd_open),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = onToggleDualPane,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("browse_dual_pane_button"),
                ) {
                    Icon(
                        Icons.Rounded.Splitscreen,
                        contentDescription = stringResource(R.string.browse_dual_pane),
                        tint = if (listState.dualPaneEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onToggleQuickFilter,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("browse_quick_filter_toggle"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = stringResource(R.string.browse_quick_filter_hint),
                        tint = if (showQuickFilter || listState.quickFilterQuery.isNotEmpty() || listState.quickFilterCategory != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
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
                                onOpenNewFile()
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
                                    if (listState.isPinned) stringResource(R.string.browse_unpin_folder)
                                    else stringResource(R.string.browse_pin_folder)
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.PushPin,
                                    contentDescription = null,
                                    tint = if (listState.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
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
                                    parentPath = File(listState.currentPath).parent ?: "/",
                                    name = File(listState.currentPath).name.ifBlank { listState.currentPath },
                                    path = listState.currentPath,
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
                                onOpenPathInput()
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
}

@Composable
internal fun BrowseBottomBarHost(
    listState: BrowseListState,
    selectionStateFlow: StateFlow<BrowseSelectionState>,
    displayPrefs: BrowseDisplayPrefs,
    overlayStateFlow: StateFlow<BrowseOverlayState>,
    onCopyOrMoveToOtherPane: (Boolean) -> Unit,
    onClearSelection: () -> Unit,
    onShareSelected: () -> Unit,
    onStartClipboardCopy: () -> Unit,
    onStartClipboardMove: () -> Unit,
    onPendingTransfer: (String) -> Unit,
    onOpenCompress: () -> Unit,
    onDeleteSelected: () -> Unit,
    onRename: (FileEntry) -> Unit,
    onOpenDeepProperties: (FileEntry) -> Unit,
    onOpenInteractivePaste: () -> Unit,
    onPasteClipboardHere: () -> Unit,
    onCancelClipboard: () -> Unit,
    onAddSelectedToShelf: () -> Unit = {},
    shelfCount: Int = 0,
    onOpenShelf: () -> Unit = {},
    onDropToShelf: (List<String>) -> Unit = {},
) {
    val surfaces = LocalNexoSurfaces.current
    val selectionState by selectionStateFlow.collectAsStateWithLifecycle()
    val overlayState by overlayStateFlow.collectAsStateWithLifecycle()
    val selectedPaths = selectionState.selectedPaths

    when {
        selectedPaths.isNotEmpty() -> {
            Column(modifier = Modifier.navigationBarsPadding()) {
                if (listState.dualPaneEnabled) {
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
                    singleEntry = if (selectedPaths.size == 1) {
                        listState.entries.firstOrNull { it.path in selectedPaths }
                    } else null,
                    onClearSelection = onClearSelection,
                    onShare = onShareSelected,
                    onCopy = {
                        if (listState.entries.isNotEmpty()) onStartClipboardCopy()
                        else onPendingTransfer("COPY")
                    },
                    onMove = {
                        if (listState.entries.isNotEmpty()) onStartClipboardMove()
                        else onPendingTransfer("MOVE")
                    },
                    onAddToShelf = onAddSelectedToShelf,
                    onCompress = onOpenCompress,
                    onDelete = onDeleteSelected,
                    onRename = onRename,
                    onProperties = onOpenDeepProperties,
                )
            }
        }
        overlayState.clipboard != null -> {
            FloatingPasteBar(
                clipboard = overlayState.clipboard!!,
                onPasteHere = {
                    if (displayPrefs.interactivePaste) {
                        onOpenInteractivePaste()
                    } else {
                        onPasteClipboardHere()
                    }
                },
                onCancel = onCancelClipboard,
            )
        }
        shelfCount > 0 -> {
            FloatingShelfPillBar(
                shelfCount = shelfCount,
                onOpenShelf = onOpenShelf,
                onDropToShelf = onDropToShelf,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingShelfPillBar(
    shelfCount: Int,
    onOpenShelf: () -> Unit,
    onDropToShelf: (List<String>) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    var isHovered by remember { mutableStateOf(false) }
    val dropTarget = remember(onDropToShelf) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { isHovered = true }
            override fun onExited(event: DragAndDropEvent) { isHovered = false }
            override fun onEnded(event: DragAndDropEvent) { isHovered = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                isHovered = false
                val paths = extractDraggedPaths(event)
                if (paths.isEmpty()) return false
                onDropToShelf(paths)
                return true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            onClick = onOpenShelf,
            shape = RoundedCornerShape(24.dp),
            color = if (isHovered) MaterialTheme.colorScheme.primaryContainer else surfaces.panelElevated,
            shadowElevation = 6.dp,
            border = BorderStroke(
                width = if (isHovered) 2.dp else 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
            ),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .dragAndDropTarget(
                    shouldStartDragAndDrop = { start ->
                        start.mimeTypes().any { it.startsWith("text/") || it == NEXO_DND_MIME_PATHS }
                    },
                    target = dropTarget,
                )
                .testTag("floating_shelf_pill"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Inventory2,
                    contentDescription = stringResource(R.string.shelf_cd_open),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.shelf_title, shelfCount),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
internal fun BrowseFabHost(
    displayPrefs: BrowseDisplayPrefs,
    selectionStateFlow: StateFlow<BrowseSelectionState>,
    overlayStateFlow: StateFlow<BrowseOverlayState>,
    onOpenNewFolder: () -> Unit,
    onOpenNewFile: () -> Unit = {},
    onPasteClipboard: () -> Unit = {},
) {
    if (!displayPrefs.showFab) return
    val selectionState by selectionStateFlow.collectAsStateWithLifecycle()
    val overlayState by overlayStateFlow.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }

    if (selectionState.selectedPaths.isEmpty()) {
        val rotation by animateFloatAsState(if (expanded) 45f else 0f, label = "fab_rot")
        val fabAlpha = if (displayPrefs.transparentAddButtons) 0.78f else 1f
        val containerColor = MaterialTheme.colorScheme.primary.copy(alpha = fabAlpha)
        val clipboard = overlayState.clipboard

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + scaleIn(initialScale = 0.85f),
                exit = fadeOut() + scaleOut(targetScale = 0.85f),
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (clipboard != null) {
                        SpeedDialItem(
                            label = stringResource(R.string.browse_fab_paste_items, clipboard.count),
                            icon = Icons.Rounded.ContentPaste,
                            onClick = {
                                expanded = false
                                onPasteClipboard()
                            },
                            testTag = "fab_paste_item",
                        )
                    }
                    SpeedDialItem(
                        label = stringResource(R.string.browse_fab_new_file),
                        icon = Icons.Rounded.NoteAdd,
                        onClick = {
                            expanded = false
                            onOpenNewFile()
                        },
                        testTag = "fab_new_file",
                    )
                    SpeedDialItem(
                        label = stringResource(R.string.browse_fab_new_folder),
                        icon = Icons.Rounded.CreateNewFolder,
                        onClick = {
                            expanded = false
                            onOpenNewFolder()
                        },
                        testTag = "new_folder_button",
                    )
                }
            }

            FloatingActionButton(
                onClick = { expanded = !expanded },
                containerColor = containerColor,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.testTag("browse_speed_dial_fab"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.browse_fab_create_menu),
                    modifier = Modifier.rotate(rotation),
                )
            }
        }
    }
}

@Composable
private fun SpeedDialItem(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String,
) {
    val surfaces = LocalNexoSurfaces.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(10.dp),
            color = surfaces.panelElevated,
            shadowElevation = 3.dp,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        SmallFloatingActionButton(
            onClick = onClick,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(testTag),
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BrowseSelectableRowSlot(
    entry: FileEntry,
    precomputedMeta: String?,
    isColumnCard: Boolean,
    selectionStateFlow: StateFlow<BrowseSelectionState>,
    displayPrefs: BrowseDisplayPrefs,
    onToggleSelect: (String) -> Unit,
    onEntryClick: (FileEntry) -> Unit,
    onMoreClick: (FileEntry) -> Unit,
    onThumbnailLongClick: ((FileEntry) -> Unit)? = null,
    enableSwipeActions: Boolean = true,
    onDeleteSingle: ((FileEntry) -> Unit)? = null,
    onDropEntriesIntoFolder: ((sourcePaths: List<String>, targetFolderPath: String) -> Unit)? = null,
) {
    val selectionState = selectionStateFlow.collectAsStateWithLifecycle()
    val isSelected by remember(entry.path) {
        derivedStateOf { entry.path in selectionState.value.selectedPaths }
    }
    val isSelectionMode by remember {
        derivedStateOf { selectionState.value.selectedPaths.isNotEmpty() }
    }
    val rowModel = remember(
        entry,
        isSelected,
        isSelectionMode,
        displayPrefs.listItemSize,
        displayPrefs.fontSize,
        displayPrefs.showFileSize,
        displayPrefs.showFileDate,
        displayPrefs.showFileTime,
        displayPrefs.showThumbnails,
        displayPrefs.pdfThumbnails,
        displayPrefs.videoThumbnails,
        displayPrefs.musicArtwork,
        displayPrefs.apkIcons,
        precomputedMeta,
    ) {
        FileRowUiModel(
            entry = entry,
            isSelected = isSelected,
            isSelectionMode = isSelectionMode,
            listItemSize = displayPrefs.listItemSize,
            fontSize = displayPrefs.fontSize,
            showFileSize = displayPrefs.showFileSize,
            showFileDate = displayPrefs.showFileDate,
            showFileTime = displayPrefs.showFileTime,
            showThumbnails = displayPrefs.showThumbnails,
            pdfThumbnails = displayPrefs.pdfThumbnails,
            videoThumbnails = displayPrefs.videoThumbnails,
            musicArtwork = displayPrefs.musicArtwork,
            apkIcons = displayPrefs.apkIcons,
            precomputedMeta = precomputedMeta,
        )
    }
    val onClick = remember(entry, isSelectionMode, onToggleSelect, onEntryClick) {
        {
            if (isSelectionMode) {
                onToggleSelect(entry.path)
            } else {
                onEntryClick(entry)
            }
        }
    }
    val onLongClick = remember(entry.path, onToggleSelect) { { onToggleSelect(entry.path) } }
    val onMore = remember(entry, onMoreClick) { { onMoreClick(entry) } }
    val onThumbLong = remember(entry, onThumbnailLongClick) {
        onThumbnailLongClick?.let { cb -> { cb(entry) } }
    }
    val onToggleIcon = remember(entry.path, onToggleSelect) { { onToggleSelect(entry.path) } }
    val onSwipeLeftCb = remember(entry, onDeleteSingle) {
        onDeleteSingle?.let { del -> { del(entry) } }
    }

    var folderHovered by remember { mutableStateOf(false) }
    val dragPaths = remember(entry.path, selectionState.value.selectedPaths) {
        if (entry.path in selectionState.value.selectedPaths) {
            selectionState.value.selectedPaths.toList()
        } else {
            listOf(entry.path)
        }
    }
    val dndSourceMod = Modifier.dragAndDropSource { _ ->
        DragAndDropTransferData(
            clipData = buildNexoDragClipData(dragPaths),
        )
    }
    val dndTargetMod = if (entry.isDirectory && onDropEntriesIntoFolder != null) {
        val target = remember(entry.path, onDropEntriesIntoFolder) {
            object : DragAndDropTarget {
                override fun onEntered(event: DragAndDropEvent) { folderHovered = true }
                override fun onExited(event: DragAndDropEvent) { folderHovered = false }
                override fun onEnded(event: DragAndDropEvent) { folderHovered = false }
                override fun onDrop(event: DragAndDropEvent): Boolean {
                    folderHovered = false
                    val sources = extractDraggedPaths(event).filter { it != entry.path }
                    if (sources.isEmpty()) return false
                    onDropEntriesIntoFolder(sources, entry.path)
                    return true
                }
            }
        }
        Modifier.dragAndDropTarget(
            shouldStartDragAndDrop = { start ->
                start.mimeTypes().any { it.startsWith("text/") || it == NEXO_DND_MIME_PATHS }
            },
            target = target,
        )
    } else {
        Modifier
    }

    NexoFileRow(
        model = rowModel,
        onClick = onClick,
        onLongClick = onLongClick,
        onMoreClick = onMore,
        showDivider = !isColumnCard,
        onThumbnailLongClick = onThumbLong,
        onToggleSelectIconClick = onToggleIcon,
        enableSwipeActions = enableSwipeActions,
        onSwipeRight = onToggleIcon,
        onSwipeLeft = onSwipeLeftCb,
        onSecondaryClick = onMore,
        modifier = dndSourceMod
            .then(dndTargetMod)
            .then(
                if (folderHovered) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                }
            ),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BrowseSelectableGridSlot(
    entry: FileEntry,
    precomputedMeta: String?,
    isMediaGrid: Boolean = false,
    selectionStateFlow: StateFlow<BrowseSelectionState>,
    displayPrefs: BrowseDisplayPrefs,
    onToggleSelect: (String) -> Unit,
    onEntryClick: (FileEntry) -> Unit,
    onMoreClick: (FileEntry) -> Unit,
    onThumbnailLongClick: ((FileEntry) -> Unit)? = null,
    onDropEntriesIntoFolder: ((sourcePaths: List<String>, targetFolderPath: String) -> Unit)? = null,
) {
    val selectionState = selectionStateFlow.collectAsStateWithLifecycle()
    val isSelected by remember(entry.path) {
        derivedStateOf { entry.path in selectionState.value.selectedPaths }
    }
    val isSelectionMode by remember {
        derivedStateOf { selectionState.value.selectedPaths.isNotEmpty() }
    }
    val rowModel = remember(
        entry,
        isSelected,
        isSelectionMode,
        isMediaGrid,
        displayPrefs.listItemSize,
        displayPrefs.fontSize,
        displayPrefs.showFileSize,
        displayPrefs.showFileDate,
        displayPrefs.showFileTime,
        displayPrefs.showThumbnails,
        displayPrefs.pdfThumbnails,
        displayPrefs.videoThumbnails,
        displayPrefs.musicArtwork,
        displayPrefs.apkIcons,
        precomputedMeta,
    ) {
        FileRowUiModel(
            entry = entry,
            isSelected = isSelected,
            isSelectionMode = isSelectionMode,
            listItemSize = displayPrefs.listItemSize,
            fontSize = displayPrefs.fontSize,
            showFileSize = displayPrefs.showFileSize,
            showFileDate = displayPrefs.showFileDate,
            showFileTime = displayPrefs.showFileTime,
            showThumbnails = displayPrefs.showThumbnails,
            pdfThumbnails = displayPrefs.pdfThumbnails,
            videoThumbnails = displayPrefs.videoThumbnails,
            musicArtwork = displayPrefs.musicArtwork,
            apkIcons = displayPrefs.apkIcons,
            precomputedMeta = precomputedMeta,
            isMediaGrid = isMediaGrid,
        )
    }
    val onClick = remember(entry, isSelectionMode, onToggleSelect, onEntryClick) {
        {
            if (isSelectionMode) {
                onToggleSelect(entry.path)
            } else {
                onEntryClick(entry)
            }
        }
    }
    val onLongClick = remember(entry.path, onToggleSelect) { { onToggleSelect(entry.path) } }
    val onMore = remember(entry, onMoreClick) { { onMoreClick(entry) } }
    val onThumbLong = remember(entry, onThumbnailLongClick) {
        onThumbnailLongClick?.let { cb -> { cb(entry) } }
    }
    val onToggleIcon = remember(entry.path, onToggleSelect) { { onToggleSelect(entry.path) } }

    var folderHovered by remember { mutableStateOf(false) }
    val dragPaths = remember(entry.path, selectionState.value.selectedPaths) {
        if (entry.path in selectionState.value.selectedPaths) {
            selectionState.value.selectedPaths.toList()
        } else {
            listOf(entry.path)
        }
    }
    val dndSourceMod = Modifier.dragAndDropSource { _ ->
        DragAndDropTransferData(
            clipData = buildNexoDragClipData(dragPaths),
        )
    }
    val dndTargetMod = if (entry.isDirectory && onDropEntriesIntoFolder != null) {
        val target = remember(entry.path, onDropEntriesIntoFolder) {
            object : DragAndDropTarget {
                override fun onEntered(event: DragAndDropEvent) { folderHovered = true }
                override fun onExited(event: DragAndDropEvent) { folderHovered = false }
                override fun onEnded(event: DragAndDropEvent) { folderHovered = false }
                override fun onDrop(event: DragAndDropEvent): Boolean {
                    folderHovered = false
                    val sources = extractDraggedPaths(event).filter { it != entry.path }
                    if (sources.isEmpty()) return false
                    onDropEntriesIntoFolder(sources, entry.path)
                    return true
                }
            }
        }
        Modifier.dragAndDropTarget(
            shouldStartDragAndDrop = { start ->
                start.mimeTypes().any { it.startsWith("text/") || it == NEXO_DND_MIME_PATHS }
            },
            target = target,
        )
    } else {
        Modifier
    }

    NexoGridTile(
        model = rowModel,
        onClick = onClick,
        onLongClick = onLongClick,
        onMoreClick = onMore,
        onThumbnailLongClick = onThumbLong,
        onToggleSelectClick = onToggleIcon,
        onSecondaryClick = onMore,
        modifier = dndSourceMod
            .then(dndTargetMod)
            .then(
                if (folderHovered) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium)
                } else {
                    Modifier
                }
            ),
    )
}

@Composable
internal fun BrowseOverlayDialogsHost(
    listState: BrowseListState,
    selectionStateFlow: StateFlow<BrowseSelectionState>,
    displayPrefs: BrowseDisplayPrefs,
    overlayStateFlow: StateFlow<BrowseOverlayState>,
    contextMenuTarget: FileEntry?,
    onDismissContextMenu: () -> Unit,
    colorTagTarget: FileEntry?,
    onSetColorTagTarget: (FileEntry?) -> Unit,
    showCompressDialog: Boolean,
    onDismissCompressDialog: () -> Unit,
    onOpenCompressDialog: () -> Unit,
    showInteractivePasteDialog: Boolean,
    onDismissInteractivePasteDialog: () -> Unit,
    showNewFolderDialog: Boolean,
    onDismissNewFolderDialog: () -> Unit,
    showNewFileDialog: Boolean,
    onDismissNewFileDialog: () -> Unit,
    showPathInputDialog: Boolean,
    onDismissPathInputDialog: () -> Unit,
    renameTarget: FileEntry?,
    onSetRenameTarget: (FileEntry?) -> Unit,
    showBatchRenameDialog: Boolean,
    onDismissBatchRenameDialog: () -> Unit,
    pendingTransferMode: String?,
    onDismissTransferMode: () -> Unit,
    onEntryClick: (FileEntry) -> Unit,
    onOpenWithSystem: (FileEntry) -> Unit,
    onStartClipboardSingle: (FileEntry, Boolean) -> Unit,
    onToggleSelect: (String) -> Unit,
    onPromptArchiveOrApk: (FileEntry) -> Unit,
    onBrowseArchiveContents: (FileEntry) -> Unit,
    onOpenArchiveAsTab: (FileEntry) -> Unit = {},
    onShareSingle: (FileEntry) -> Unit,
    onCopyPathToClipboard: (String) -> Unit,
    onTogglePinPath: (String) -> Unit,
    onPinHomeShortcut: (FileEntry) -> Unit,
    onToggleVault: (FileEntry) -> Unit,
    onOpenDeepProperties: (FileEntry) -> Unit,
    onDeleteSingle: (FileEntry) -> Unit,
    onSetEntryTagColor: (FileEntry, Int) -> Unit,
    onCompressSelected: (name: String, format: String, destDir: String, password: String?) -> Unit,
    onCopyMissingDiffItems: (toRight: Boolean) -> Unit,
    onDismissFolderDiff: () -> Unit,
    onPasteClipboardHere: () -> Unit,
    onResolveConflict: (resolution: FileErrorResolution, applyToAll: Boolean) -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateEmptyFile: (String) -> Unit,
    onNavigateToPath: (String) -> Unit,
    onRenameEntry: (FileEntry, String) -> Unit,
    onBatchRename: (List<BatchRenamePreviewItem>) -> Unit,
    onStartClipboardCopy: () -> Unit,
    onStartClipboardMove: () -> Unit,
    onCopySelected: (String) -> Unit,
    onMoveSelected: (String) -> Unit,
    onEncryptToNxVault: (FileEntry) -> Unit = {},
    onDecryptNxVault: (FileEntry) -> Unit = {},
    shelfStateFlow: StateFlow<ShelfUiState> = kotlinx.coroutines.flow.MutableStateFlow(ShelfUiState()),
    onAddEntryToShelf: (FileEntry) -> Unit = {},
    onDismissShelf: () -> Unit = {},
    onRemoveShelfItem: (String) -> Unit = {},
    onClearShelf: () -> Unit = {},
    onCopyShelfHere: () -> Unit = {},
    onMoveShelfHere: () -> Unit = {},
    onShareShelf: () -> Unit = {},
    onCompressShelf: (name: String, format: String, destDir: String, password: String?) -> Unit = { _, _, _, _ -> },
) {
    val overlayState by overlayStateFlow.collectAsStateWithLifecycle()
    val shelfState by shelfStateFlow.collectAsStateWithLifecycle()
    var showCompressShelfDialog by remember { mutableStateOf(false) }

    contextMenuTarget?.let { target ->
        val extLower = target.extension.lowercase()
        val isArch = !target.isDirectory && (
            target.category == FileCategory.ARCHIVES ||
                extLower in setOf("zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "rar", "apk", "apks", "xapk")
            )
        EntryContextMenuSheet(
            entry = target,
            onDismiss = onDismissContextMenu,
            onOpen = {
                if (target.isDirectory) onEntryClick(target) else onOpenWithSystem(target)
            },
            onCopy = { onStartClipboardSingle(target, false) },
            onMove = { onStartClipboardSingle(target, true) },
            onCompress = {
                onDismissContextMenu()
                if (target.path !in selectionStateFlow.value.selectedPaths) {
                    onToggleSelect(target.path)
                }
                onOpenCompressDialog()
            },
            onExtract = if (isArch) {
                {
                    onDismissContextMenu()
                    onPromptArchiveOrApk(target)
                }
            } else null,
            onBrowseAsZip = if (isArch) {
                {
                    onDismissContextMenu()
                    onBrowseArchiveContents(target)
                }
            } else null,
            onOpenArchiveAsTab = if (isArch && !target.isSafUri) {
                {
                    onDismissContextMenu()
                    onOpenArchiveAsTab(target)
                }
            } else null,
            onRename = { onSetRenameTarget(target) },
            onShare = { onShareSingle(target) },
            onCopyPath = { onCopyPathToClipboard(target.path) },
            onPinFolder = { onTogglePinPath(target.path) },
            isInVault = target.path in displayPrefs.vaultPaths,
            showVaultAction = displayPrefs.isSafeVaultEnabled,
            onPinHomeShortcut = { onPinHomeShortcut(target) },
            onToggleVault = { onToggleVault(target) },
            onColorTag = { onSetColorTagTarget(target) },
            onAddToShelf = { onAddEntryToShelf(target) },
            onEncryptToNxVault = if (displayPrefs.isNxVaultEnabled && !target.isSafUri && extLower != "nxvault") {
                { onEncryptToNxVault(target) }
            } else null,
            onDecryptNxVault = if (displayPrefs.isNxVaultEnabled && !target.isDirectory && extLower == "nxvault") {
                { onDecryptNxVault(target) }
            } else null,
            onProperties = { onOpenDeepProperties(target) },
            onDelete = { onDeleteSingle(target) },
        )
    }

    colorTagTarget?.let { target ->
        ColorTagPickerDialog(
            entryName = target.name,
            currentTag = target.tagColor,
            onDismiss = { onSetColorTagTarget(null) },
            onSelectTag = { tagColor ->
                onSetEntryTagColor(target, tagColor)
            },
        )
    }

    if (showCompressDialog) {
        val selectedPaths = selectionStateFlow.collectAsStateWithLifecycle().value.selectedPaths
        val initialName = if (selectedPaths.size == 1) {
            listState.entries.firstOrNull { it.path in selectedPaths }?.name ?: "archive"
        } else {
            "archive_${System.currentTimeMillis() / 1000}"
        }
        val defaultDest = if (displayPrefs.useCustomArchiveDir && displayPrefs.archiveDirectory.isNotBlank()) {
            displayPrefs.archiveDirectory
        } else {
            listState.currentPath
        }
        CompressDialog(
            initialName = initialName,
            destinationDir = defaultDest,
            onDismiss = onDismissCompressDialog,
            onConfirm = { name, format, destDir, password ->
                onDismissCompressDialog()
                onCompressSelected(name, format, destDir, password)
            },
        )
    }

    overlayState.folderDiffSnapshot?.let { diff ->
        FolderDiffDialog(
            snapshot = diff,
            onCopyMissingRight = { onCopyMissingDiffItems(true) },
            onCopyMissingLeft = { onCopyMissingDiffItems(false) },
            onDismiss = onDismissFolderDiff,
        )
    }

    if (showInteractivePasteDialog && overlayState.clipboard != null) {
        val clip = overlayState.clipboard!!
        InteractivePasteDialog(
            count = clip.count,
            isMove = clip.isMove,
            sourceDir = clip.sourceDir,
            destinationDir = listState.currentPath,
            onDismiss = onDismissInteractivePasteDialog,
            onConfirm = {
                onDismissInteractivePasteDialog()
                onPasteClipboardHere()
            },
        )
    }

    overlayState.activeConflict?.let { conflict ->
        ConflictResolutionDialog(
            targetFileName = conflict.fileName,
            onDismiss = {
                onResolveConflict(FileErrorResolution.SKIP, false)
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
            onDismiss = onDismissNewFolderDialog,
            onConfirm = { name ->
                if (name.isNotBlank()) onCreateFolder(name)
                onDismissNewFolderDialog()
            },
        )
    }

    if (showNewFileDialog) {
        TextPromptDialog(
            title = stringResource(R.string.action_new_file),
            initialValue = "note.txt",
            onDismiss = onDismissNewFileDialog,
            onConfirm = { name ->
                if (name.isNotBlank()) onCreateEmptyFile(name)
                onDismissNewFileDialog()
            },
        )
    }

    if (showPathInputDialog) {
        TextPromptDialog(
            title = stringResource(R.string.browse_go_to_path),
            initialValue = listState.currentPath,
            onDismiss = onDismissPathInputDialog,
            onConfirm = { path ->
                if (path.isNotBlank()) onNavigateToPath(path.trim())
                onDismissPathInputDialog()
            },
        )
    }

    renameTarget?.let { target ->
        TextPromptDialog(
            title = stringResource(R.string.action_rename),
            initialValue = target.name,
            onDismiss = { onSetRenameTarget(null) },
            onConfirm = { newName ->
                if (newName.isNotBlank() && newName != target.name) {
                    onRenameEntry(target, newName)
                }
                onSetRenameTarget(null)
            },
        )
    }

    if (showBatchRenameDialog) {
        val selectedPaths = selectionStateFlow.collectAsStateWithLifecycle().value.selectedPaths
        val selectedEntries = remember(listState.entries, selectedPaths) {
            listState.entries.filter { it.path in selectedPaths }
        }
        BatchRenameDialog(
            entries = selectedEntries,
            onDismiss = onDismissBatchRenameDialog,
            onApply = { items ->
                onDismissBatchRenameDialog()
                onBatchRename(items)
            },
        )
    }

    pendingTransferMode?.let { mode ->
        DestinationPickerDialog(
            title = if (mode == "COPY") stringResource(R.string.action_copy) else stringResource(R.string.action_move),
            currentPath = listState.currentPath,
            recentDestinations = overlayState.recentDestinations,
            onDismiss = onDismissTransferMode,
            onBrowseAndPaste = {
                if (mode == "COPY") onStartClipboardCopy() else onStartClipboardMove()
            },
            onSelectDestination = { dest ->
                if (mode == "COPY") onCopySelected(dest) else onMoveSelected(dest)
                onDismissTransferMode()
            },
        )
    }

    ShelfModalSheet(
        shelfState = shelfState,
        currentFolderPath = listState.currentPath,
        onDismiss = onDismissShelf,
        onRemoveItem = onRemoveShelfItem,
        onClearShelf = onClearShelf,
        onCopyHere = onCopyShelfHere,
        onMoveHere = onMoveShelfHere,
        onShareShelf = onShareShelf,
        onCompressShelf = { showCompressShelfDialog = true },
    )

    if (showCompressShelfDialog && shelfState.items.isNotEmpty()) {
        val defaultDest = if (displayPrefs.useCustomArchiveDir && displayPrefs.archiveDirectory.isNotBlank()) {
            displayPrefs.archiveDirectory
        } else {
            listState.currentPath
        }
        CompressDialog(
            initialName = if (shelfState.items.size == 1) {
                shelfState.items.first().name
            } else {
                "shelf_${System.currentTimeMillis() / 1000}"
            },
            destinationDir = defaultDest,
            onDismiss = { showCompressShelfDialog = false },
            onConfirm = { name, format, destDir, password ->
                showCompressShelfDialog = false
                onCompressShelf(name, format, destDir, password)
            },
        )
    }
}

@Composable
internal fun ToolbarPill(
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
internal fun ContextualSelectionBar(
    singleEntry: FileEntry?,
    onClearSelection: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onAddToShelf: () -> Unit = {},
    onCompress: () -> Unit,
    onDelete: () -> Unit,
    onRename: (FileEntry) -> Unit,
    onProperties: (FileEntry) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = surfaces.panelElevated,
            shape = RoundedCornerShape(24.dp),
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("browse_floating_selection_pill"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ContextualActionButton(
                    icon = Icons.Rounded.Close,
                    label = stringResource(R.string.action_close),
                    onClick = onClearSelection,
                )
                ContextualActionButton(
                    icon = Icons.Rounded.Share,
                    label = stringResource(R.string.action_share),
                    onClick = onShare,
                    modifier = Modifier.testTag("action_share"),
                )
                ContextualActionButton(
                    icon = Icons.Rounded.ContentCopy,
                    label = stringResource(R.string.action_copy),
                    onClick = onCopy,
                    modifier = Modifier.testTag("action_copy"),
                )
                ContextualActionButton(
                    icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                    label = stringResource(R.string.action_move),
                    onClick = onMove,
                    modifier = Modifier.testTag("action_move"),
                )
                ContextualActionButton(
                    icon = Icons.Rounded.Inventory2,
                    label = stringResource(R.string.shelf_add_action),
                    onClick = onAddToShelf,
                    modifier = Modifier.testTag("selection_add_to_shelf"),
                )
                ContextualActionButton(
                    icon = Icons.Rounded.FolderZip,
                    label = stringResource(R.string.action_compress),
                    onClick = onCompress,
                    modifier = Modifier.testTag("action_compress"),
                )
                if (singleEntry != null) {
                    ContextualActionButton(
                        icon = Icons.Rounded.DriveFileRenameOutline,
                        label = stringResource(R.string.action_rename),
                        onClick = { onRename(singleEntry) },
                    )
                    ContextualActionButton(
                        icon = Icons.Rounded.Info,
                        label = stringResource(R.string.action_properties),
                        onClick = { onProperties(singleEntry) },
                    )
                }
                ContextualActionButton(
                    icon = Icons.Rounded.Delete,
                    label = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.error,
                    onClick = onDelete,
                    modifier = Modifier.testTag("action_delete"),
                )
            }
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
            .minimumInteractiveComponentSize()
            .widthIn(min = 58.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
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
internal fun FloatingPasteBar(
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
internal fun sortFieldLabel(field: SortField): String = when (field) {
    SortField.NAME -> stringResource(R.string.sort_name)
    SortField.SIZE -> stringResource(R.string.sort_size)
    SortField.MODIFIED -> stringResource(R.string.sort_date)
    SortField.TYPE -> stringResource(R.string.sort_type)
    SortField.FREQUENCY -> stringResource(R.string.sort_frequency)
}
