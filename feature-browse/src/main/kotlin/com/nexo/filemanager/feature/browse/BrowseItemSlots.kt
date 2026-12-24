package com.nexo.filemanager.feature.browse

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.components.FileRowUiModel
import com.nexo.filemanager.designsystem.components.NexoFileRow
import com.nexo.filemanager.designsystem.components.NexoGridTile
import kotlinx.coroutines.flow.StateFlow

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
