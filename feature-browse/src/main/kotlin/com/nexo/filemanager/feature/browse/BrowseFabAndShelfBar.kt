package com.nexo.filemanager.feature.browse

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import kotlinx.coroutines.flow.StateFlow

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
