package com.nexo.filemanager.feature.browse

import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.designsystem.text.UiText
import com.nexo.filemanager.orchestrator.FileErrorResolution
import kotlinx.coroutines.flow.StateFlow

interface BrowseRepository {
    val listState: StateFlow<BrowseListState>
    val selectionState: StateFlow<BrowseSelectionState>
    val displayPrefs: StateFlow<BrowseDisplayPrefs>
    val overlayState: StateFlow<BrowseOverlayState>
    val shelfState: StateFlow<ShelfUiState>

    fun currentPath(): String
    fun canNavigateUp(): Boolean
    fun getScrollPosition(path: String): Pair<Int, Int>
    fun saveScrollPosition(path: String, firstVisibleItemIndex: Int, offsetPx: Int)

    fun loadDirectory(path: String, forceDiskRefresh: Boolean = false)
    fun navigateUp(): Boolean
    fun loadSecondaryDirectory(path: String)
    fun toggleDualPane()
    fun setActivePane(pane: Int)
    fun newBrowseTab()
    fun selectBrowseTab(tabId: String)
    fun closeBrowseTab(tabId: String)

    fun copyPathToClipboard(path: String)
    fun changeViewMode(mode: ViewMode)
    fun changeSort(sortSpec: SortSpec)
    fun toggleShowHidden()
    fun togglePinCurrentFolder()
    fun togglePinFolder(path: String)
    fun createFolder(name: String)
    fun createEmptyFile(name: String)
    fun openEntry(entry: FileEntry)
    fun openWithSystem(entry: FileEntry)
    fun toggleSelect(path: String)
    fun selectAll()
    fun invertSelection()
    fun rangeSelect()
    fun clearSelection()
    fun copyOrMoveSelected(destDir: String, move: Boolean)
    fun copyOrMoveToOtherPane(move: Boolean)
    fun stageClipboardFromSelection(move: Boolean)
    fun stageClipboardSingle(entry: FileEntry, move: Boolean)
    fun pasteClipboardHere()
    fun clearClipboard()
    fun deleteSelectedToTrash()
    fun deleteEntryToTrash(entry: FileEntry)
    fun shareSelected()
    fun shareEntry(entry: FileEntry)
    fun renameEntry(entry: FileEntry, newName: String)
    fun executeBatchRename(items: List<BatchRenamePreviewItem>)
    fun pinFolderShortcut(entry: FileEntry)
    fun toggleVaultEntry(entry: FileEntry)
    fun dismissPreview()
    fun dismissCoachmark()
    fun requestShizuku()
    fun compressSelected(name: String, format: String, destDir: String, password: String?)
    fun extractArchive(archivePath: String, destDir: String)
    fun browseArchiveContents(entry: FileEntry)
    fun promptArchiveOrApkAction(entry: FileEntry)
    fun openArchiveEntry(archivePath: String, entry: ArchiveEntry)
    fun extractAllFromArchive(archivePath: String)
    fun dismissArchiveViewer()
    fun resolveConflict(resolution: FileErrorResolution, applyToAll: Boolean)
    fun openDeepProperties(entry: FileEntry)
    fun dismissDeepProperties()
    fun computeChecksums(entry: FileEntry)
    fun applyChmod(entry: FileEntry, mode: Int)
    fun changePreviewCharset(entry: FileEntry, charset: String)
    fun saveEditedText(entry: FileEntry, content: String, charset: String)
    fun inspectKeyStore(entry: FileEntry, password: String?)
    fun loadHexPreview(entry: FileEntry)
    fun submitArchivePassword(password: String)
    fun dismissArchivePasswordPrompt()
    fun toggleShowFolderSizes()
    fun extractSelectedFromArchive(
        archivePath: String,
        selectedPaths: List<String>,
        stripPrefix: String,
        destDir: String,
        removeAfterExtract: Boolean,
    )
    fun deleteZipEntries(archivePath: String, selectedPaths: List<String>)
    fun copyOrMoveInsideZip(
        archivePath: String,
        selectedPaths: List<String>,
        sourceSubPath: String,
        targetFolderInZip: String,
        isMove: Boolean,
    )
    fun pasteClipboardIntoZip(archivePath: String, targetFolderInZip: String)
    fun setEntryTagColor(entry: FileEntry, color: Int)
    fun compareDualPanes()
    fun dismissFolderDiff()
    fun copyMissingDiffItems(toRight: Boolean)
    fun promptEncryptToNxVault(entry: FileEntry)
    fun promptDecryptNxVault(entry: FileEntry)
    fun openShelf()
    fun dismissShelf()
    fun addSelectedToShelf()
    fun addEntryToShelf(entry: FileEntry)
    fun removeFromShelf(path: String)
    fun clearShelf()
    fun transferShelfToCurrentFolder(move: Boolean)
    fun shareShelf()
    fun compressShelf(name: String, format: String, destDir: String, password: String?)
    fun setSelectedPaths(paths: Set<String>) {}
    fun setQuickFilter(query: String, category: FileCategory?) {}
    fun toggleMediaGrid() {}
    fun toggleFolderSpecificPref() {}
    fun listSubfolders(parentPath: String): List<Pair<String, String>> = emptyList()
    fun openArchiveAsTab(entry: FileEntry) {}
    fun cycleBrowseTab(delta: Int) {}
    fun dropEntriesIntoFolder(sourcePaths: List<String>, targetFolderPath: String, isMove: Boolean) {}
    fun toggleSecondarySelect(path: String) {}
    fun clearSecondarySelection() {}
    fun copyOrMoveSecondaryToPrimary(move: Boolean) {}
    fun minimizeAudioPlayer(entry: FileEntry, positionMs: Int, durationMs: Int, isPlaying: Boolean) {}
}

sealed interface BrowseUiAction {
    data class NavigateTo(val path: String, val forceDiskRefresh: Boolean = false) : BrowseUiAction
    data object NavigateUp : BrowseUiAction
    data object NavigateBackDestination : BrowseUiAction
    data object Refresh : BrowseUiAction
    data class SaveScrollPosition(val path: String, val index: Int, val offset: Int) : BrowseUiAction
    data class CopyPath(val path: String) : BrowseUiAction
    data class ChangeViewMode(val mode: ViewMode) : BrowseUiAction
    data class ChangeSort(val sortSpec: SortSpec) : BrowseUiAction
    data object ToggleHidden : BrowseUiAction
    data object TogglePinCurrent : BrowseUiAction
    data class TogglePinPath(val path: String) : BrowseUiAction
    data class CreateFolder(val name: String) : BrowseUiAction
    data class CreateEmptyFile(val name: String) : BrowseUiAction
    data class EntryClick(val entry: FileEntry) : BrowseUiAction
    data class OpenWithSystem(val entry: FileEntry) : BrowseUiAction
    data class ToggleSelect(val path: String) : BrowseUiAction
    data object SelectAll : BrowseUiAction
    data object InvertSelection : BrowseUiAction
    data object RangeSelect : BrowseUiAction
    data object ClearSelection : BrowseUiAction
    data class CopySelected(val destDir: String) : BrowseUiAction
    data class MoveSelected(val destDir: String) : BrowseUiAction
    data object StartClipboardCopy : BrowseUiAction
    data object StartClipboardMove : BrowseUiAction
    data class StartClipboardSingle(val entry: FileEntry, val move: Boolean) : BrowseUiAction
    data object PasteClipboardHere : BrowseUiAction
    data object CancelClipboard : BrowseUiAction
    data object DeleteSelected : BrowseUiAction
    data class DeleteSingle(val entry: FileEntry) : BrowseUiAction
    data object ShareSelected : BrowseUiAction
    data class ShareSingle(val entry: FileEntry) : BrowseUiAction
    data class RenameEntry(val entry: FileEntry, val newName: String) : BrowseUiAction
    data class BatchRename(val items: List<BatchRenamePreviewItem>) : BrowseUiAction
    data class PinHomeShortcut(val entry: FileEntry) : BrowseUiAction
    data class ToggleVault(val entry: FileEntry) : BrowseUiAction
    data object DismissPreview : BrowseUiAction
    data object DismissCoachmark : BrowseUiAction
    data object RequestShizuku : BrowseUiAction
    data class CompressSelected(val name: String, val format: String, val destDir: String, val password: String?) : BrowseUiAction
    data class ExtractArchive(val archivePath: String, val destDir: String) : BrowseUiAction
    data class BrowseArchiveContents(val entry: FileEntry) : BrowseUiAction
    data class PromptArchiveOrApk(val entry: FileEntry) : BrowseUiAction
    data class OpenArchiveEntry(val archivePath: String, val entry: ArchiveEntry) : BrowseUiAction
    data class ExtractAllFromArchive(val archivePath: String) : BrowseUiAction
    data object DismissArchiveViewer : BrowseUiAction
    data class ResolveConflict(val resolution: FileErrorResolution, val applyToAll: Boolean) : BrowseUiAction
    data object OpenSearchInFolder : BrowseUiAction
    data object NewTab : BrowseUiAction
    data class SelectTab(val tabId: String) : BrowseUiAction
    data class CloseTab(val tabId: String) : BrowseUiAction
    data object ToggleDualPane : BrowseUiAction
    data class SetActivePane(val pane: Int) : BrowseUiAction
    data class NavigateSecondaryPath(val path: String) : BrowseUiAction
    data class CopyOrMoveToOtherPane(val move: Boolean) : BrowseUiAction
    data class OpenDeepProperties(val entry: FileEntry) : BrowseUiAction
    data object DismissDeepProperties : BrowseUiAction
    data class ComputeChecksums(val entry: FileEntry) : BrowseUiAction
    data class ApplyChmod(val entry: FileEntry, val mode: Int) : BrowseUiAction
    data class ChangePreviewCharset(val entry: FileEntry, val charset: String) : BrowseUiAction
    data class SaveEditedText(val entry: FileEntry, val content: String, val charset: String) : BrowseUiAction
    data class InspectKeyStore(val entry: FileEntry, val password: String?) : BrowseUiAction
    data class LoadHexPreview(val entry: FileEntry) : BrowseUiAction
    data class SubmitArchivePassword(val password: String) : BrowseUiAction
    data object DismissArchivePasswordPrompt : BrowseUiAction
    data object ToggleShowFolderSizes : BrowseUiAction
    data class ExtractSelectedFromArchive(
        val archivePath: String,
        val selectedPaths: List<String>,
        val stripPrefix: String,
        val destDir: String,
        val removeAfterExtract: Boolean,
    ) : BrowseUiAction
    data class DeleteZipEntries(val archivePath: String, val selectedPaths: List<String>) : BrowseUiAction
    data class CopyOrMoveInsideZip(
        val archivePath: String,
        val selectedPaths: List<String>,
        val sourceSubPath: String,
        val targetFolderInZip: String,
        val isMove: Boolean,
    ) : BrowseUiAction
    data class PasteClipboardIntoZip(val archivePath: String, val targetFolderInZip: String) : BrowseUiAction
    data class SetEntryTagColor(val entry: FileEntry, val color: Int) : BrowseUiAction
    data object CompareDualPanes : BrowseUiAction
    data object DismissFolderDiff : BrowseUiAction
    data class CopyMissingDiffItems(val toRight: Boolean) : BrowseUiAction
    data class EncryptToNxVault(val entry: FileEntry) : BrowseUiAction
    data class DecryptNxVault(val entry: FileEntry) : BrowseUiAction
    data object OpenShelf : BrowseUiAction
    data object DismissShelf : BrowseUiAction
    data object AddSelectedToShelf : BrowseUiAction
    data class AddEntryToShelf(val entry: FileEntry) : BrowseUiAction
    data class RemoveShelfItem(val path: String) : BrowseUiAction
    data object ClearShelf : BrowseUiAction
    data object CopyShelfHere : BrowseUiAction
    data object MoveShelfHere : BrowseUiAction
    data object ShareShelf : BrowseUiAction
    data class CompressShelf(val name: String, val format: String, val destDir: String, val password: String?) : BrowseUiAction
    data class SetSelectedPaths(val paths: Set<String>) : BrowseUiAction
    data class SetQuickFilter(val query: String, val category: FileCategory?) : BrowseUiAction
    data object ToggleMediaGrid : BrowseUiAction
    data object ToggleFolderSpecificPref : BrowseUiAction
    data class OpenArchiveAsTab(val entry: FileEntry) : BrowseUiAction
    data class CycleBrowseTab(val delta: Int) : BrowseUiAction
    data class DropEntriesIntoFolder(val sourcePaths: List<String>, val targetFolderPath: String, val isMove: Boolean) : BrowseUiAction
    data class ToggleSecondarySelect(val path: String) : BrowseUiAction
    data object ClearSecondarySelection : BrowseUiAction
    data class CopyOrMoveSecondaryToPrimary(val move: Boolean) : BrowseUiAction
    data class MinimizeAudioPlayer(val entry: FileEntry, val positionMs: Int, val durationMs: Int, val isPlaying: Boolean) : BrowseUiAction
}

sealed interface BrowseUiEvent {
    data object NavigateBackDestinationRequested : BrowseUiEvent
    data object OpenSearchRequested : BrowseUiEvent
    data class Feedback(val text: UiText) : BrowseUiEvent
}
