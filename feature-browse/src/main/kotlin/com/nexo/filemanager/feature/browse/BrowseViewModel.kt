package com.nexo.filemanager.feature.browse

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexo.filemanager.core.coroutines.DispatcherProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

class BrowseViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val repository: BrowseRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    companion object {
        const val KEY_CURRENT_PATH = "browse_current_path"
        const val KEY_SECONDARY_PATH = "browse_secondary_path"
        const val KEY_DUAL_PANE_ENABLED = "browse_dual_pane_enabled"
        const val KEY_ACTIVE_PANE = "browse_active_pane"
    }

    private val _events = MutableSharedFlow<BrowseUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<BrowseUiEvent> = _events.asSharedFlow()

    val listState: StateFlow<BrowseListState> = repository.listState
    val selectionState: StateFlow<BrowseSelectionState> = repository.selectionState
    val displayPrefs: StateFlow<BrowseDisplayPrefs> = repository.displayPrefs
    val overlayState: StateFlow<BrowseOverlayState> = repository.overlayState
    val shelfState: StateFlow<ShelfUiState> = repository.shelfState

    init {
        val restoredPath = savedStateHandle.get<String>(KEY_CURRENT_PATH)
        if (!restoredPath.isNullOrBlank() && restoredPath != repository.currentPath()) {
            repository.loadDirectory(restoredPath, forceDiskRefresh = false)
        }
        val restoredDual = savedStateHandle.get<Boolean>(KEY_DUAL_PANE_ENABLED) ?: false
        if (restoredDual && !repository.listState.value.dualPaneEnabled) {
            repository.toggleDualPane()
        }
        val restoredSecondary = savedStateHandle.get<String>(KEY_SECONDARY_PATH)
        if (!restoredSecondary.isNullOrBlank() && restoredSecondary != repository.listState.value.secondaryPath) {
            repository.loadSecondaryDirectory(restoredSecondary)
        }
        val restoredPane = savedStateHandle.get<Int>(KEY_ACTIVE_PANE) ?: 0
        if (restoredPane != repository.listState.value.activePane) {
            repository.setActivePane(restoredPane)
        }

        viewModelScope.launch(dispatchers.main) {
            repository.listState.collect { snap ->
                savedStateHandle[KEY_CURRENT_PATH] = snap.currentPath
                savedStateHandle[KEY_SECONDARY_PATH] = snap.secondaryPath
                savedStateHandle[KEY_DUAL_PANE_ENABLED] = snap.dualPaneEnabled
                savedStateHandle[KEY_ACTIVE_PANE] = snap.activePane
            }
        }
    }

    fun canNavigateUp(): Boolean = repository.canNavigateUp()

    fun getScrollPosition(path: String): Pair<Int, Int> = repository.getScrollPosition(path)

    fun listSubfolders(parentPath: String): List<Pair<String, String>> = repository.listSubfolders(parentPath)

    fun onAction(action: BrowseUiAction) {
        when (action) {
            is BrowseUiAction.NavigateTo -> {
                savedStateHandle[KEY_CURRENT_PATH] = action.path
                repository.loadDirectory(action.path, forceDiskRefresh = action.forceDiskRefresh)
            }
            BrowseUiAction.NavigateUp -> repository.navigateUp()
            BrowseUiAction.NavigateBackDestination -> _events.tryEmit(BrowseUiEvent.NavigateBackDestinationRequested)
            BrowseUiAction.Refresh -> repository.loadDirectory(repository.currentPath(), forceDiskRefresh = true)
            is BrowseUiAction.SaveScrollPosition -> repository.saveScrollPosition(action.path, action.index, action.offset)
            is BrowseUiAction.CopyPath -> repository.copyPathToClipboard(action.path)
            is BrowseUiAction.ChangeViewMode -> repository.changeViewMode(action.mode)
            is BrowseUiAction.ChangeSort -> repository.changeSort(action.sortSpec)
            BrowseUiAction.ToggleHidden -> repository.toggleShowHidden()
            BrowseUiAction.TogglePinCurrent -> repository.togglePinCurrentFolder()
            is BrowseUiAction.TogglePinPath -> repository.togglePinFolder(action.path)
            is BrowseUiAction.CreateFolder -> repository.createFolder(action.name)
            is BrowseUiAction.CreateEmptyFile -> repository.createEmptyFile(action.name)
            is BrowseUiAction.EntryClick -> repository.openEntry(action.entry)
            is BrowseUiAction.OpenWithSystem -> repository.openWithSystem(action.entry)
            is BrowseUiAction.ToggleSelect -> repository.toggleSelect(action.path)
            BrowseUiAction.SelectAll -> repository.selectAll()
            BrowseUiAction.InvertSelection -> repository.invertSelection()
            BrowseUiAction.RangeSelect -> repository.rangeSelect()
            BrowseUiAction.ClearSelection -> repository.clearSelection()
            is BrowseUiAction.CopySelected -> repository.copyOrMoveSelected(action.destDir, move = false)
            is BrowseUiAction.MoveSelected -> repository.copyOrMoveSelected(action.destDir, move = true)
            BrowseUiAction.StartClipboardCopy -> repository.stageClipboardFromSelection(move = false)
            BrowseUiAction.StartClipboardMove -> repository.stageClipboardFromSelection(move = true)
            is BrowseUiAction.StartClipboardSingle -> repository.stageClipboardSingle(action.entry, action.move)
            BrowseUiAction.PasteClipboardHere -> repository.pasteClipboardHere()
            BrowseUiAction.CancelClipboard -> repository.clearClipboard()
            BrowseUiAction.DeleteSelected -> repository.deleteSelectedToTrash()
            is BrowseUiAction.DeleteSingle -> repository.deleteEntryToTrash(action.entry)
            BrowseUiAction.ShareSelected -> repository.shareSelected()
            is BrowseUiAction.ShareSingle -> repository.shareEntry(action.entry)
            is BrowseUiAction.RenameEntry -> repository.renameEntry(action.entry, action.newName)
            is BrowseUiAction.BatchRename -> repository.executeBatchRename(action.items)
            is BrowseUiAction.PinHomeShortcut -> repository.pinFolderShortcut(action.entry)
            is BrowseUiAction.ToggleVault -> repository.toggleVaultEntry(action.entry)
            BrowseUiAction.DismissPreview -> repository.dismissPreview()
            BrowseUiAction.DismissCoachmark -> repository.dismissCoachmark()
            BrowseUiAction.RequestShizuku -> repository.requestShizuku()
            is BrowseUiAction.CompressSelected -> repository.compressSelected(action.name, action.format, action.destDir, action.password)
            is BrowseUiAction.ExtractArchive -> repository.extractArchive(action.archivePath, action.destDir)
            is BrowseUiAction.BrowseArchiveContents -> repository.browseArchiveContents(action.entry)
            is BrowseUiAction.PromptArchiveOrApk -> repository.promptArchiveOrApkAction(action.entry)
            is BrowseUiAction.OpenArchiveEntry -> repository.openArchiveEntry(action.archivePath, action.entry)
            is BrowseUiAction.ExtractAllFromArchive -> repository.extractAllFromArchive(action.archivePath)
            BrowseUiAction.DismissArchiveViewer -> repository.dismissArchiveViewer()
            is BrowseUiAction.ResolveConflict -> repository.resolveConflict(action.resolution, action.applyToAll)
            BrowseUiAction.OpenSearchInFolder -> _events.tryEmit(BrowseUiEvent.OpenSearchRequested)
            BrowseUiAction.NewTab -> repository.newBrowseTab()
            is BrowseUiAction.SelectTab -> repository.selectBrowseTab(action.tabId)
            is BrowseUiAction.CloseTab -> repository.closeBrowseTab(action.tabId)
            BrowseUiAction.ToggleDualPane -> {
                repository.toggleDualPane()
                savedStateHandle[KEY_DUAL_PANE_ENABLED] = repository.listState.value.dualPaneEnabled
            }
            is BrowseUiAction.SetActivePane -> {
                repository.setActivePane(action.pane)
                savedStateHandle[KEY_ACTIVE_PANE] = action.pane
            }
            is BrowseUiAction.NavigateSecondaryPath -> {
                savedStateHandle[KEY_SECONDARY_PATH] = action.path
                repository.loadSecondaryDirectory(action.path)
            }
            is BrowseUiAction.CopyOrMoveToOtherPane -> repository.copyOrMoveToOtherPane(action.move)
            is BrowseUiAction.OpenDeepProperties -> repository.openDeepProperties(action.entry)
            BrowseUiAction.DismissDeepProperties -> repository.dismissDeepProperties()
            is BrowseUiAction.ComputeChecksums -> repository.computeChecksums(action.entry)
            is BrowseUiAction.ApplyChmod -> repository.applyChmod(action.entry, action.mode)
            is BrowseUiAction.ChangePreviewCharset -> repository.changePreviewCharset(action.entry, action.charset)
            is BrowseUiAction.SaveEditedText -> repository.saveEditedText(action.entry, action.content, action.charset)
            is BrowseUiAction.InspectKeyStore -> repository.inspectKeyStore(action.entry, action.password)
            is BrowseUiAction.LoadHexPreview -> repository.loadHexPreview(action.entry)
            is BrowseUiAction.SubmitArchivePassword -> repository.submitArchivePassword(action.password)
            BrowseUiAction.DismissArchivePasswordPrompt -> repository.dismissArchivePasswordPrompt()
            BrowseUiAction.ToggleShowFolderSizes -> repository.toggleShowFolderSizes()
            is BrowseUiAction.ExtractSelectedFromArchive -> repository.extractSelectedFromArchive(
                archivePath = action.archivePath,
                selectedPaths = action.selectedPaths,
                stripPrefix = action.stripPrefix,
                destDir = action.destDir,
                removeAfterExtract = action.removeAfterExtract,
            )
            is BrowseUiAction.DeleteZipEntries -> repository.deleteZipEntries(action.archivePath, action.selectedPaths)
            is BrowseUiAction.CopyOrMoveInsideZip -> repository.copyOrMoveInsideZip(
                archivePath = action.archivePath,
                selectedPaths = action.selectedPaths,
                sourceSubPath = action.sourceSubPath,
                targetFolderInZip = action.targetFolderInZip,
                isMove = action.isMove,
            )
            is BrowseUiAction.PasteClipboardIntoZip -> repository.pasteClipboardIntoZip(action.archivePath, action.targetFolderInZip)
            is BrowseUiAction.SetEntryTagColor -> repository.setEntryTagColor(action.entry, action.color)
            BrowseUiAction.CompareDualPanes -> repository.compareDualPanes()
            BrowseUiAction.DismissFolderDiff -> repository.dismissFolderDiff()
            is BrowseUiAction.CopyMissingDiffItems -> repository.copyMissingDiffItems(action.toRight)
            is BrowseUiAction.EncryptToNxVault -> repository.promptEncryptToNxVault(action.entry)
            is BrowseUiAction.DecryptNxVault -> repository.promptDecryptNxVault(action.entry)
            BrowseUiAction.OpenShelf -> repository.openShelf()
            BrowseUiAction.DismissShelf -> repository.dismissShelf()
            BrowseUiAction.AddSelectedToShelf -> repository.addSelectedToShelf()
            is BrowseUiAction.AddEntryToShelf -> repository.addEntryToShelf(action.entry)
            is BrowseUiAction.RemoveShelfItem -> repository.removeFromShelf(action.path)
            BrowseUiAction.ClearShelf -> repository.clearShelf()
            BrowseUiAction.CopyShelfHere -> repository.transferShelfToCurrentFolder(move = false)
            BrowseUiAction.MoveShelfHere -> repository.transferShelfToCurrentFolder(move = true)
            BrowseUiAction.ShareShelf -> repository.shareShelf()
            is BrowseUiAction.CompressShelf -> repository.compressShelf(action.name, action.format, action.destDir, action.password)
            is BrowseUiAction.SetSelectedPaths -> repository.setSelectedPaths(action.paths)
            is BrowseUiAction.SetQuickFilter -> repository.setQuickFilter(action.query, action.category)
            BrowseUiAction.ToggleMediaGrid -> repository.toggleMediaGrid()
            BrowseUiAction.ToggleFolderSpecificPref -> repository.toggleFolderSpecificPref()
            is BrowseUiAction.OpenArchiveAsTab -> repository.openArchiveAsTab(action.entry)
            is BrowseUiAction.CycleBrowseTab -> repository.cycleBrowseTab(action.delta)
            is BrowseUiAction.DropEntriesIntoFolder -> repository.dropEntriesIntoFolder(
                action.sourcePaths,
                action.targetFolderPath,
                action.isMove,
            )
            is BrowseUiAction.ToggleSecondarySelect -> repository.toggleSecondarySelect(action.path)
            BrowseUiAction.ClearSecondarySelection -> repository.clearSecondarySelection()
            is BrowseUiAction.CopyOrMoveSecondaryToPrimary -> repository.copyOrMoveSecondaryToPrimary(action.move)
            is BrowseUiAction.MinimizeAudioPlayer -> repository.minimizeAudioPlayer(
                entry = action.entry,
                positionMs = action.positionMs,
                durationMs = action.durationMs,
                isPlaying = action.isPlaying,
            )
        }
    }
}
