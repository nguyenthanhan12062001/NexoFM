package com.nexo.filemanager.app.coordinators

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.nexo.filemanager.app.MainUiEvent
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.feature.browse.BrowseSelectionState
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import com.nexo.filemanager.nativecore.NativeCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

internal class FileSelectionAndShelfCoordinator(
    private val context: Context,
    private val fileOps: FileOperationsExecutor,
    private val browseListRaw: MutableStateFlow<BrowseListState>,
    private val browseSelectionState: MutableStateFlow<BrowseSelectionState>,
    private val browseFolderPrefs: MutableStateFlow<ActiveFolderDisplayState>,
    private val clipboard: MutableStateFlow<ClipboardPayload?>,
    private val events: MutableSharedFlow<MainUiEvent>,
    private val scope: CoroutineScope,
    private val onExecuteTransfer: (List<String>, String, String, Boolean) -> Unit,
    private val onCompressSelected: (String, String, String, String?, List<String>) -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    private var selectionStatsJob: Job? = null
    private val shelfCacheLock = Any()
    private val shelfEntryMap = LinkedHashMap<String, FileEntry>()
    private val _shelfEntries = MutableStateFlow<List<FileEntry>>(emptyList())
    private val _isShelfOpen = MutableStateFlow(false)

    val shelfEntries: StateFlow<List<FileEntry>> = _shelfEntries.asStateFlow()
    val isShelfOpen: StateFlow<Boolean> = _isShelfOpen.asStateFlow()
    val shelfState = combine(_isShelfOpen, _shelfEntries) { open, items ->
        com.nexo.filemanager.feature.browse.ShelfUiState(isOpen = open, items = items)
    }.stateIn(scope, SharingStarted.Eagerly, com.nexo.filemanager.feature.browse.ShelfUiState())

    fun computeSelectionStatsAsync(selected: Set<String>) {
        selectionStatsJob?.cancel()
        if (selected.isEmpty()) {
            browseSelectionState.update { it.copy(selectedTotalBytes = 0L, isComputingSelectedSize = false) }
            return
        }
        browseSelectionState.update { it.copy(isComputingSelectedSize = true) }
        selectionStatsJob = scope.launch(Dispatchers.IO) {
            val entriesByPath = browseListRaw.value.entries.associateBy { it.path }
            val localPaths = selected.filterNot { it.startsWith("archive://") || it.startsWith("content://") }
            val virtualBytes = selected
                .filter { it.startsWith("archive://") || it.startsWith("content://") }
                .sumOf { entriesByPath[it]?.sizeBytes ?: 0L }
            val includeHidden = browseFolderPrefs.value.showHidden
            val localBytes = if (localPaths.isEmpty()) {
                0L
            } else {
                val res = runCatching { NativeCore.computeSelectionStats(localPaths, includeHidden = includeHidden) }.getOrNull()
                res?.totalBytes ?: localPaths.sumOf { entriesByPath[it]?.sizeBytes ?: 0L }
            }
            ensureActive()
            browseSelectionState.update { sel ->
                if (sel.selectedPaths == selected) {
                    sel.copy(selectedTotalBytes = localBytes + virtualBytes, isComputingSelectedSize = false)
                } else sel
            }
        }
    }

    fun setSelectedPaths(paths: Set<String>) {
        browseSelectionState.update { it.copy(selectedPaths = paths) }
    }

    fun toggleSelect(path: String) {
        browseSelectionState.update { sel ->
            val next = if (path in sel.selectedPaths) sel.selectedPaths - path else sel.selectedPaths + path
            sel.copy(selectedPaths = next)
        }
    }

    fun selectAll() {
        val entries = browseListRaw.value.entries
        browseSelectionState.value = BrowseSelectionState(
            selectedPaths = entries.mapTo(HashSet(entries.size)) { it.path },
        )
    }

    fun invertSelection() {
        val all = browseListRaw.value.entries.mapTo(HashSet()) { it.path }
        browseSelectionState.update { sel ->
            sel.copy(selectedPaths = all - sel.selectedPaths)
        }
    }

    fun clearSelection() {
        browseSelectionState.value = BrowseSelectionState()
    }

    fun rangeSelect() {
        val entries = browseListRaw.value.entries
        val selected = browseSelectionState.value.selectedPaths
        if (selected.size < 2 || entries.isEmpty()) return
        val indices = entries.mapIndexedNotNull { idx, e ->
            if (e.path in selected) idx else null
        }
        val first = indices.minOrNull() ?: return
        val last = indices.maxOrNull() ?: return
        val rangeSet = entries.subList(first, last + 1).mapTo(HashSet()) { it.path }
        browseSelectionState.update { it.copy(selectedPaths = it.selectedPaths + rangeSet) }
    }

    fun stageClipboardFromSelection(move: Boolean) {
        val selected = browseSelectionState.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        val sourceDir = browseListRaw.value.currentPath
        clearSelection()
        clipboard.value = ClipboardPayload(
            paths = selected,
            isMove = move,
            sourceDir = sourceDir,
        )
    }

    fun stageClipboardSingle(entry: FileEntry, move: Boolean) {
        clipboard.value = ClipboardPayload(
            paths = listOf(entry.path),
            isMove = move,
            sourceDir = entry.parentPath,
        )
    }

    fun clearClipboard() {
        clipboard.value = null
    }

    fun pasteClipboardHere() {
        val clip = clipboard.value ?: return
        val destDir = browseListRaw.value.currentPath
        clipboard.value = null
        onExecuteTransfer(clip.paths, clip.sourceDir, destDir, clip.isMove)
    }

    fun addSelectedToShelf() {
        val selectedPaths = browseSelectionState.value.selectedPaths
        if (selectedPaths.isEmpty()) return
        val selectedEntries = browseListRaw.value.entries.filter { it.path in selectedPaths }
        clearSelection()
        if (selectedEntries.isEmpty()) return
        val addedCount = addEntriesToShelfInternal(selectedEntries)
        if (addedCount > 0) {
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.shelf_added_msg, arrayOf(addedCount))))
        }
    }

    fun addEntryToShelf(entry: FileEntry) {
        val addedCount = addEntriesToShelfInternal(listOf(entry))
        if (addedCount > 0) {
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.shelf_added_msg, arrayOf(addedCount))))
        }
    }

    private fun addEntriesToShelfInternal(entries: List<FileEntry>): Int {
        var added = 0
        synchronized(shelfCacheLock) {
            for (entry in entries) {
                if (!shelfEntryMap.containsKey(entry.path)) added++
                shelfEntryMap[entry.path] = entry
            }
            _shelfEntries.value = shelfEntryMap.values.toList()
        }
        return added
    }

    fun openShelf() {
        scope.launch(Dispatchers.IO) {
            val pruned = synchronized(shelfCacheLock) {
                val it = shelfEntryMap.entries.iterator()
                while (it.hasNext()) {
                    val (path, entry) = it.next()
                    if (!entry.isSafUri && !File(path).exists()) {
                        it.remove()
                    }
                }
                shelfEntryMap.values.toList()
            }
            _shelfEntries.value = pruned
            _isShelfOpen.value = true
        }
    }

    fun dismissShelf() {
        _isShelfOpen.value = false
    }

    fun removeFromShelf(path: String) {
        synchronized(shelfCacheLock) {
            shelfEntryMap.remove(path)
            _shelfEntries.value = shelfEntryMap.values.toList()
        }
    }

    fun clearShelf() {
        synchronized(shelfCacheLock) {
            shelfEntryMap.clear()
            _shelfEntries.value = emptyList()
        }
    }

    fun transferShelfToCurrentFolder(move: Boolean) {
        scope.launch(Dispatchers.IO) {
            val destDir = browseListRaw.value.currentPath
            val valid = synchronized(shelfCacheLock) {
                val it = shelfEntryMap.entries.iterator()
                val kept = ArrayList<FileEntry>()
                while (it.hasNext()) {
                    val (path, entry) = it.next()
                    if (!entry.isSafUri && !File(path).exists()) {
                        it.remove()
                    } else {
                        kept.add(entry)
                    }
                }
                if (kept.isNotEmpty()) {
                    shelfEntryMap.clear()
                    _shelfEntries.value = emptyList()
                } else {
                    _shelfEntries.value = emptyList()
                }
                kept
            }
            _isShelfOpen.value = false
            if (valid.isEmpty()) return@launch
            val srcParent = valid.first().parentPath.ifBlank { destDir }
            onExecuteTransfer(valid.map { it.path }, srcParent, destDir, move)
        }
    }

    fun shareShelf() {
        val entries = synchronized(shelfCacheLock) {
            shelfEntryMap.values.filter { it.isSafUri || File(it.path).exists() }
        }
        if (entries.isNotEmpty()) {
            _isShelfOpen.value = false
            runCatching { fileOps.shareEntries(entries) }
        }
    }

    fun compressShelf(name: String, format: String, destDir: String, password: String? = null) {
        val sources = synchronized(shelfCacheLock) {
            val valid = shelfEntryMap.values.filter { it.isSafUri || File(it.path).exists() }.map { it.path }
            shelfEntryMap.clear()
            _shelfEntries.value = emptyList()
            valid
        }
        _isShelfOpen.value = false
        if (sources.isNotEmpty()) {
            onCompressSelected(name, format, destDir, password, sources)
        }
    }

    fun shareSelected() {
        val selectedPaths = browseSelectionState.value.selectedPaths
        val selected = browseListRaw.value.entries.filter { it.path in selectedPaths }
        if (selected.isNotEmpty()) {
            runCatching { fileOps.shareEntries(selected) }
        }
    }

    fun shareEntry(entry: FileEntry) {
        runCatching { fileOps.shareEntries(listOf(entry)) }
    }

    fun copyPathToClipboard(path: String) {
        val clipboardMgr = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboardMgr?.setPrimaryClip(ClipData.newPlainText("Path", path))
        events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_copied_path, arrayOf(path))))
    }

    fun shareFile(filePath: String) {
        val file = File(filePath)
        if (!file.exists()) return
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(
                Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { err ->
            events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
        }
    }
}
