package com.nexo.filemanager.feature.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.orchestrator.FileErrorResolution
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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
    shelfStateFlow: StateFlow<ShelfUiState> = MutableStateFlow(ShelfUiState()),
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
