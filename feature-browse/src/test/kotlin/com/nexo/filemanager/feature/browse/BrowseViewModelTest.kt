package com.nexo.filemanager.feature.browse

import androidx.lifecycle.SavedStateHandle
import com.nexo.filemanager.core.coroutines.DispatcherProvider
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.orchestrator.FileErrorResolution
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testDispatchers(): DispatcherProvider = object : DispatcherProvider {
        override val main: CoroutineDispatcher = testDispatcher
        override val io: CoroutineDispatcher = testDispatcher
        override val default: CoroutineDispatcher = testDispatcher
    }

    private class FakeBrowseRepository : BrowseRepository {
        override val listState = MutableStateFlow(BrowseListState(currentPath = "/storage/emulated/0"))
        override val selectionState = MutableStateFlow(BrowseSelectionState())
        override val displayPrefs = MutableStateFlow(BrowseDisplayPrefs())
        override val overlayState = MutableStateFlow(BrowseOverlayState())
        override val shelfState = MutableStateFlow(ShelfUiState())

        override fun currentPath(): String = listState.value.currentPath
        override fun canNavigateUp(): Boolean = listState.value.currentPath != "/storage/emulated/0"
        override fun getScrollPosition(path: String): Pair<Int, Int> = 0 to 0
        override fun saveScrollPosition(path: String, firstVisibleItemIndex: Int, offsetPx: Int) {}

        override fun loadDirectory(path: String, forceDiskRefresh: Boolean) {
            listState.value = listState.value.copy(currentPath = path)
        }

        override fun navigateUp(): Boolean = true
        override fun loadSecondaryDirectory(path: String) {
            listState.value = listState.value.copy(secondaryPath = path)
        }

        override fun toggleDualPane() {
            listState.value = listState.value.copy(dualPaneEnabled = !listState.value.dualPaneEnabled)
        }

        override fun setActivePane(pane: Int) {
            listState.value = listState.value.copy(activePane = pane)
        }

        override fun newBrowseTab() {}
        override fun selectBrowseTab(tabId: String) {}
        override fun closeBrowseTab(tabId: String) {}
        override fun copyPathToClipboard(path: String) {}
        override fun changeViewMode(mode: ViewMode) {}
        override fun changeSort(sortSpec: SortSpec) {}
        override fun toggleShowHidden() {}
        override fun togglePinCurrentFolder() {}
        override fun togglePinFolder(path: String) {}
        override fun createFolder(name: String) {}
        override fun createEmptyFile(name: String) {}
        override fun openEntry(entry: FileEntry) {}
        override fun openWithSystem(entry: FileEntry) {}
        override fun toggleSelect(path: String) {
            val current = selectionState.value.selectedPaths
            selectionState.value = BrowseSelectionState(
                if (path in current) current - path else current + path
            )
        }

        override fun selectAll() {}
        override fun invertSelection() {}
        override fun rangeSelect() {}
        override fun clearSelection() {
            selectionState.value = BrowseSelectionState()
        }

        override fun copyOrMoveSelected(destDir: String, move: Boolean) {}
        override fun copyOrMoveToOtherPane(move: Boolean) {}
        override fun stageClipboardFromSelection(move: Boolean) {}
        override fun stageClipboardSingle(entry: FileEntry, move: Boolean) {}
        override fun pasteClipboardHere() {}
        override fun clearClipboard() {}
        override fun deleteSelectedToTrash() {}
        override fun deleteEntryToTrash(entry: FileEntry) {}
        override fun shareSelected() {}
        override fun shareEntry(entry: FileEntry) {}
        override fun renameEntry(entry: FileEntry, newName: String) {}
        override fun executeBatchRename(items: List<BatchRenamePreviewItem>) {}
        override fun pinFolderShortcut(entry: FileEntry) {}
        override fun toggleVaultEntry(entry: FileEntry) {}
        override fun dismissPreview() {}
        override fun dismissCoachmark() {}
        override fun requestShizuku() {}
        override fun compressSelected(name: String, format: String, destDir: String, password: String?) {}
        override fun extractArchive(archivePath: String, destDir: String) {}
        override fun browseArchiveContents(entry: FileEntry) {}
        override fun promptArchiveOrApkAction(entry: FileEntry) {}
        override fun openArchiveEntry(archivePath: String, entry: ArchiveEntry) {}
        override fun extractAllFromArchive(archivePath: String) {}
        override fun dismissArchiveViewer() {}
        override fun resolveConflict(resolution: FileErrorResolution, applyToAll: Boolean) {}
        override fun openDeepProperties(entry: FileEntry) {}
        override fun dismissDeepProperties() {}
        override fun computeChecksums(entry: FileEntry) {}
        override fun applyChmod(entry: FileEntry, mode: Int) {}
        override fun changePreviewCharset(entry: FileEntry, charset: String) {}
        override fun saveEditedText(entry: FileEntry, content: String, charset: String) {}
        override fun inspectKeyStore(entry: FileEntry, password: String?) {}
        override fun loadHexPreview(entry: FileEntry) {}
        override fun submitArchivePassword(password: String) {}
        override fun dismissArchivePasswordPrompt() {}
        override fun toggleShowFolderSizes() {}
        override fun extractSelectedFromArchive(
            archivePath: String,
            selectedPaths: List<String>,
            stripPrefix: String,
            destDir: String,
            removeAfterExtract: Boolean,
        ) {}

        override fun deleteZipEntries(archivePath: String, selectedPaths: List<String>) {}
        override fun copyOrMoveInsideZip(
            archivePath: String,
            selectedPaths: List<String>,
            sourceSubPath: String,
            targetFolderInZip: String,
            isMove: Boolean,
        ) {}

        override fun pasteClipboardIntoZip(archivePath: String, targetFolderInZip: String) {}
        override fun setEntryTagColor(entry: FileEntry, color: Int) {}
        override fun compareDualPanes() {}
        override fun dismissFolderDiff() {}
        override fun copyMissingDiffItems(toRight: Boolean) {}
        override fun promptEncryptToNxVault(entry: FileEntry) {}
        override fun promptDecryptNxVault(entry: FileEntry) {}
        override fun openShelf() {}
        override fun dismissShelf() {}
        override fun addSelectedToShelf() {}
        override fun addEntryToShelf(entry: FileEntry) {}
        override fun removeFromShelf(path: String) {}
        override fun clearShelf() {}
        override fun transferShelfToCurrentFolder(move: Boolean) {}
        override fun shareShelf() {}
        override fun compressShelf(name: String, format: String, destDir: String, password: String?) {}
    }

    @Test
    fun `restores currentPath and dualPane state from SavedStateHandle`() = runTest(testDispatcher) {
        Dispatchers.setMain(testDispatcher)
        val saved = SavedStateHandle(
            mapOf(
                BrowseViewModel.KEY_CURRENT_PATH to "/storage/emulated/0/Documents",
                BrowseViewModel.KEY_SECONDARY_PATH to "/storage/emulated/0/Pictures",
                BrowseViewModel.KEY_DUAL_PANE_ENABLED to true,
                BrowseViewModel.KEY_ACTIVE_PANE to 1,
            )
        )
        val repo = FakeBrowseRepository()
        val vm = BrowseViewModel(saved, repo, testDispatchers())
        advanceUntilIdle()

        assertEquals("/storage/emulated/0/Documents", vm.listState.value.currentPath)
        assertEquals("/storage/emulated/0/Pictures", vm.listState.value.secondaryPath)
        assertTrue(vm.listState.value.dualPaneEnabled)
        assertEquals(1, vm.listState.value.activePane)

        vm.onAction(BrowseUiAction.NavigateTo("/storage/emulated/0/Music"))
        assertEquals("/storage/emulated/0/Music", saved.get<String>(BrowseViewModel.KEY_CURRENT_PATH))

        vm.onAction(BrowseUiAction.ToggleSelect("/storage/emulated/0/Music/song.mp3"))
        assertEquals(setOf("/storage/emulated/0/Music/song.mp3"), vm.selectionState.value.selectedPaths)

        val searchEvent = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { vm.events.first() }
        vm.onAction(BrowseUiAction.OpenSearchInFolder)
        assertEquals(BrowseUiEvent.OpenSearchRequested, searchEvent.await())
    }
}
