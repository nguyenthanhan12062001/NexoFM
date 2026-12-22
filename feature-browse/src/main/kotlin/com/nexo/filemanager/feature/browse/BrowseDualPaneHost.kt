package com.nexo.filemanager.feature.browse

import android.content.ClipData
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FileRowUiModel
import com.nexo.filemanager.designsystem.components.NexoBreadcrumbBar
import com.nexo.filemanager.designsystem.components.NexoFileRow
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.io.File

internal const val NEXO_DND_MIME_PATHS = "application/x-nexo-paths"

internal fun buildNexoDragClipData(paths: List<String>): ClipData =
    ClipData.newPlainText(NEXO_DND_MIME_PATHS, paths.joinToString("\n"))

internal fun extractDraggedPaths(event: DragAndDropEvent): List<String> {
    val clipData = event.toAndroidDragEvent().clipData ?: return emptyList()
    if (clipData.itemCount <= 0) return emptyList()
    val raw = clipData.getItemAt(0)?.text?.toString().orEmpty()
    return raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
}

@Composable
internal fun BrowseDualPaneLayout(
    dualPaneEnabled: Boolean,
    isExpandedScreen: Boolean,
    listState: BrowseListState,
    displayPrefs: BrowseDisplayPrefs,
    onSetActivePane: (Int) -> Unit,
    onNavigateSecondaryPath: (String) -> Unit,
    onCompareDualPanes: () -> Unit,
    onEntryClick: (FileEntry) -> Unit,
    onToggleSecondarySelect: (String) -> Unit,
    onClearSecondarySelection: () -> Unit,
    onCopyOrMoveSecondaryToPrimary: (Boolean) -> Unit,
    onCopyPathToClipboard: (String) -> Unit,
    onListSubfolders: (String) -> List<Pair<String, String>>,
    onDropPathsToPrimary: (List<String>) -> Unit,
    onDropPathsToSecondary: (List<String>) -> Unit,
    primaryContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!dualPaneEnabled) {
        Box(modifier = modifier.fillMaxSize()) { primaryContent() }
        return
    }

    val surfaces = LocalNexoSurfaces.current
    val density = LocalDensity.current
    var splitFraction by remember { mutableFloatStateOf(0.5f) }

    if (isExpandedScreen) {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val totalWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            Row(modifier = Modifier.fillMaxSize()) {
                PaneDropWrapper(
                    modifier = Modifier
                        .weight(splitFraction.coerceIn(0.28f, 0.72f))
                        .fillMaxHeight()
                        .border(
                            width = if (listState.activePane == 0) 1.5.dp else 0.dp,
                            color = if (listState.activePane == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else surfaces.subtleBorder,
                        ),
                    onDropPaths = onDropPathsToPrimary,
                ) {
                    primaryContent()
                }

                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .fillMaxHeight()
                        .background(surfaces.panelBase)
                        .draggable(
                            orientation = Orientation.Horizontal,
                            state = rememberDraggableState { deltaPx ->
                                splitFraction = (splitFraction + deltaPx / totalWidthPx).coerceIn(0.28f, 0.72f)
                            },
                        )
                        .testTag("dual_pane_divider"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragIndicator,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }

                PaneDropWrapper(
                    modifier = Modifier
                        .weight((1f - splitFraction).coerceIn(0.28f, 0.72f))
                        .fillMaxHeight(),
                    onDropPaths = onDropPathsToSecondary,
                ) {
                    SecondaryBrowsePane(
                        listState = listState,
                        displayPrefs = displayPrefs,
                        onSetActivePane = { onSetActivePane(1) },
                        onNavigateSecondaryPath = onNavigateSecondaryPath,
                        onCompareDualPanes = onCompareDualPanes,
                        onEntryClick = onEntryClick,
                        onToggleSecondarySelect = onToggleSecondarySelect,
                        onClearSecondarySelection = onClearSecondarySelection,
                        onCopyOrMoveSecondaryToPrimary = onCopyOrMoveSecondaryToPrimary,
                        onCopyPathToClipboard = onCopyPathToClipboard,
                        onListSubfolders = onListSubfolders,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            PaneDropWrapper(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                onDropPaths = onDropPathsToPrimary,
            ) {
                primaryContent()
            }
            HorizontalDivider(thickness = 1.dp, color = surfaces.subtleBorder)
            PaneDropWrapper(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp),
                onDropPaths = onDropPathsToSecondary,
            ) {
                SecondaryBrowsePane(
                    listState = listState,
                    displayPrefs = displayPrefs,
                    onSetActivePane = { onSetActivePane(1) },
                    onNavigateSecondaryPath = onNavigateSecondaryPath,
                    onCompareDualPanes = onCompareDualPanes,
                    onEntryClick = onEntryClick,
                    onToggleSecondarySelect = onToggleSecondarySelect,
                    onClearSecondarySelection = onClearSecondarySelection,
                    onCopyOrMoveSecondaryToPrimary = onCopyOrMoveSecondaryToPrimary,
                    onCopyPathToClipboard = onCopyPathToClipboard,
                    onListSubfolders = onListSubfolders,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PaneDropWrapper(
    onDropPaths: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var isDragHovered by remember { mutableStateOf(false) }
    val dropTarget = remember(onDropPaths) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                isDragHovered = true
            }

            override fun onExited(event: DragAndDropEvent) {
                isDragHovered = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                isDragHovered = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDragHovered = false
                val paths = extractDraggedPaths(event)
                if (paths.isEmpty()) return false
                onDropPaths(paths)
                return true
            }
        }
    }

    Box(
        modifier = modifier
            .dragAndDropTarget(
                shouldStartDragAndDrop = { startEvent ->
                    startEvent.mimeTypes().any { it.startsWith("text/") || it == NEXO_DND_MIME_PATHS }
                },
                target = dropTarget,
            )
            .then(
                if (isDragHovered) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                } else {
                    Modifier
                }
            ),
    ) {
        content()
    }
}

@Composable
private fun SecondaryBrowsePane(
    listState: BrowseListState,
    displayPrefs: BrowseDisplayPrefs,
    onSetActivePane: () -> Unit,
    onNavigateSecondaryPath: (String) -> Unit,
    onCompareDualPanes: () -> Unit,
    onEntryClick: (FileEntry) -> Unit,
    onToggleSecondarySelect: (String) -> Unit,
    onClearSecondarySelection: () -> Unit,
    onCopyOrMoveSecondaryToPrimary: (Boolean) -> Unit,
    onCopyPathToClipboard: (String) -> Unit,
    onListSubfolders: (String) -> List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    val isActive = listState.activePane == 1
    val secSelected = listState.secondarySelectedPaths

    Surface(
        color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.06f) else surfaces.panelBase,
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else surfaces.subtleBorder,
        ),
        modifier = modifier
            .clickable(onClick = onSetActivePane)
            .testTag("dual_pane_secondary_container"),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (secSelected.isNotEmpty()) {
                        stringResource(R.string.browse_selected_count, secSelected.size)
                    } else {
                        stringResource(R.string.browse_dual_pane_secondary_label)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (secSelected.isNotEmpty()) {
                    IconButton(
                        onClick = onClearSecondarySelection,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onCopyOrMoveSecondaryToPrimary(false) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.browse_copy_to_other_pane), modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onCopyOrMoveSecondaryToPrimary(true) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = stringResource(R.string.browse_move_to_other_pane), modifier = Modifier.size(18.dp))
                    }
                } else {
                    IconButton(
                        onClick = onCompareDualPanes,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dual_pane_compare_button"),
                    ) {
                        Icon(
                            Icons.Rounded.CompareArrows,
                            contentDescription = stringResource(R.string.diff_action_compare),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    val parentSec = File(listState.secondaryPath.trimEnd('/')).parent
                    if (!parentSec.isNullOrBlank() && listState.secondaryPath.trimEnd('/') != "/storage/emulated/0") {
                        IconButton(
                            onClick = { onNavigateSecondaryPath(parentSec) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.cd_parent_folder), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            NexoBreadcrumbBar(
                currentPath = listState.secondaryPath,
                volumes = listState.volumes,
                onSegmentClick = {
                    onSetActivePane()
                    onNavigateSecondaryPath(it)
                },
                onSegmentLongClick = onCopyPathToClipboard,
                onEditPathClick = {},
                onListSubfolders = onListSubfolders,
            )

            HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(listState.secondaryEntries, key = { it.path }) { secEntry ->
                    val isSecSelected = secEntry.path in secSelected
                    val rowModel = remember(secEntry, isSecSelected, secSelected.isNotEmpty(), displayPrefs) {
                        FileRowUiModel(
                            entry = secEntry,
                            isSelected = isSecSelected,
                            isSelectionMode = secSelected.isNotEmpty(),
                            listItemSize = "Compact",
                            fontSize = displayPrefs.fontSize,
                            showFileSize = displayPrefs.showFileSize,
                            showFileDate = false,
                            showFileTime = false,
                            showThumbnails = displayPrefs.showThumbnails,
                        )
                    }
                    NexoFileRow(
                        model = rowModel,
                        onClick = {
                            onSetActivePane()
                            if (secSelected.isNotEmpty()) {
                                onToggleSecondarySelect(secEntry.path)
                            } else if (secEntry.isDirectory) {
                                onNavigateSecondaryPath(secEntry.path)
                            } else {
                                onEntryClick(secEntry)
                            }
                        },
                        onLongClick = {
                            onSetActivePane()
                            onToggleSecondarySelect(secEntry.path)
                        },
                        onMoreClick = {
                            onSetActivePane()
                            onToggleSecondarySelect(secEntry.path)
                        },
                        onToggleSelectIconClick = {
                            onSetActivePane()
                            onToggleSecondarySelect(secEntry.path)
                        },
                    )
                }
            }
        }
    }
}
