package com.nexo.filemanager.app.coordinators

import com.nexo.filemanager.core.archive.ArchiveTreeIndexer
import com.nexo.filemanager.core.format.NaturalOrderComparator
import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.model.BrowseTabUi
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderDiffItem
import com.nexo.filemanager.core.model.FolderDiffSnapshot
import com.nexo.filemanager.core.model.FolderDiffStatus
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.feature.browse.BrowseOverlayState
import com.nexo.filemanager.fileaccess.ArchiveManager
import com.nexo.filemanager.fileaccess.FileAccessGateway
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.nativecore.NativeCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

internal class BrowseTabsAndDualPaneCoordinator(
    private val gateway: FileAccessGateway,
    private val archiveManager: ArchiveManager,
    private val cacheEngine: CacheEngine,
    private val database: NexoIndexDatabase,
    private val archiveCoordinator: ArchiveOperationsCoordinator,
    private val volumes: StateFlow<List<StorageVolumeInfo>>,
    private val browseListRaw: MutableStateFlow<BrowseListState>,
    private val browseFolderPrefs: MutableStateFlow<ActiveFolderDisplayState>,
    private val browseOverlayRaw: MutableStateFlow<BrowseOverlayState>,
    private val scope: CoroutineScope,
    private val onLoadDirectory: (String, Boolean) -> Unit,
    private val onSortEntries: (List<FileEntry>, SortSpec) -> List<FileEntry>,
    private val onChangeViewMode: (ViewMode) -> Unit,
    private val onCopyOrMoveSelected: (String, Boolean) -> Unit,
    private val onExecuteTransfer: (List<String>, String, String, Boolean) -> Unit,
) {
    private var quickFilterJob: Job? = null

    fun cancelQuickFilter() {
        quickFilterJob?.cancel()
    }

    fun newBrowseTab() {
        val cur = browseListRaw.value
        val curPath = cur.currentPath
        val newId = "tab_${UUID.randomUUID().toString().take(8)}"
        val activeArch = cur.tabs.firstOrNull { it.id == cur.activeTabId }?.archivePath
        val title = File(curPath).name.ifBlank { "Internal" }
        browseListRaw.update {
            it.copy(
                tabs = it.tabs + BrowseTabUi(id = newId, title = title, path = curPath, archivePath = activeArch),
                activeTabId = newId,
            )
        }
    }

    fun selectBrowseTab(tabId: String) {
        val target = browseListRaw.value.tabs.firstOrNull { it.id == tabId } ?: return
        browseListRaw.update { it.copy(activeTabId = tabId) }
        onLoadDirectory(target.path, false)
    }

    fun closeBrowseTab(tabId: String) {
        val currentTabs = browseListRaw.value.tabs
        if (currentTabs.size <= 1) return
        val remaining = currentTabs.filterNot { it.id == tabId }
        val wasActive = browseListRaw.value.activeTabId == tabId
        val nextActive = if (wasActive) remaining.last() else remaining.firstOrNull { it.id == browseListRaw.value.activeTabId } ?: remaining.last()
        browseListRaw.update { it.copy(tabs = remaining, activeTabId = nextActive.id) }
        if (wasActive) {
            onLoadDirectory(nextActive.path, false)
        }
    }

    fun openArchiveAsTab(entry: FileEntry) {
        val virtualUri = "archive://${entry.path}"
        val newId = "tab_${UUID.randomUUID().toString().take(8)}"
        browseListRaw.update {
            it.copy(
                tabs = it.tabs + BrowseTabUi(
                    id = newId,
                    title = entry.name,
                    path = virtualUri,
                    archivePath = entry.path,
                ),
                activeTabId = newId,
            )
        }
        onLoadDirectory(virtualUri, true)
    }

    fun cycleBrowseTab(delta: Int) {
        val state = browseListRaw.value
        val tabs = state.tabs
        if (tabs.size <= 1) return
        val idx = tabs.indexOfFirst { it.id == state.activeTabId }.takeIf { it >= 0 } ?: 0
        val nextIdx = ((idx + delta) % tabs.size + tabs.size) % tabs.size
        selectBrowseTab(tabs[nextIdx].id)
    }

    fun toggleDualPane() {
        val next = !browseListRaw.value.dualPaneEnabled
        browseListRaw.update { it.copy(dualPaneEnabled = next, activePane = 0) }
        if (next) {
            loadSecondaryDirectory(browseListRaw.value.secondaryPath)
        }
    }

    fun setActivePane(pane: Int) {
        browseListRaw.update { it.copy(activePane = pane) }
    }

    fun loadSecondaryDirectory(path: String) {
        scope.launch(Dispatchers.IO) {
            val prevSecondary = browseListRaw.value.secondaryPath
            val folderPrefs = browseFolderPrefs.value
            val cacheKey = "$path|${folderPrefs.sortSpec.primary}|${folderPrefs.sortSpec.direction}|${folderPrefs.showHidden}"
            val memCached = cacheEngine.getDirectory(cacheKey)
            if (memCached != null) {
                browseListRaw.update {
                    it.copy(
                        secondaryPath = path,
                        secondaryEntries = memCached,
                        secondarySelectedPaths = if (prevSecondary != path) emptySet() else it.secondarySelectedPaths,
                    )
                }
            }
            val volumeId = volumes.value.firstOrNull { path.startsWith(it.rootPath) }?.id ?: "internal"
            val raw = runCatching {
                gateway.listDirectory(path, volumeId, folderPrefs.showHidden)
                    .map { entry ->
                        val tag = database.getTagColorFast(entry.path)
                        if (tag > 0) entry.copy(tagColor = tag) else entry
                    }
            }.getOrDefault(emptyList())
            val sorted = onSortEntries(raw, folderPrefs.sortSpec)
            cacheEngine.putDirectory(cacheKey, sorted)
            browseListRaw.update {
                it.copy(
                    secondaryPath = path,
                    secondaryEntries = sorted,
                    secondarySelectedPaths = if (prevSecondary != path) emptySet() else it.secondarySelectedPaths,
                )
            }
        }
    }

    fun copyOrMoveToOtherPane(move: Boolean) {
        val destDir = browseListRaw.value.secondaryPath
        onCopyOrMoveSelected(destDir, move)
        scope.launch(Dispatchers.IO) {
            delay(500L)
            loadSecondaryDirectory(destDir)
        }
    }

    fun compareDualPanes() {
        scope.launch(Dispatchers.IO) {
            val st = browseListRaw.value
            val showHidden = browseFolderPrefs.value.showHidden
            val leftPath = st.currentPath
            val rightPath = st.secondaryPath
            val leftEntries = st.entries
            val rightEntries = st.secondaryEntries.ifEmpty {
                val volumeId = volumes.value.firstOrNull { rightPath.startsWith(it.rootPath) }?.id ?: "internal"
                runCatching { gateway.listDirectory(rightPath, volumeId, showHidden) }.getOrDefault(emptyList())
            }
            val leftByName = leftEntries.associateBy { it.name }
            val rightByName = rightEntries.associateBy { it.name }
            val allNames = (leftByName.keys + rightByName.keys).sortedWith(String.CASE_INSENSITIVE_ORDER)

            val items = ArrayList<FolderDiffItem>(allNames.size)
            var onlyLeft = 0
            var onlyRight = 0
            var diffCount = 0
            var sameCount = 0

            for (name in allNames) {
                val l = leftByName[name]
                val r = rightByName[name]
                val status = when {
                    l != null && r == null -> {
                        onlyLeft++
                        FolderDiffStatus.ONLY_LEFT
                    }
                    l == null && r != null -> {
                        onlyRight++
                        FolderDiffStatus.ONLY_RIGHT
                    }
                    l != null && r != null -> {
                        val isDiff = l.isDirectory != r.isDirectory ||
                            (!l.isDirectory && (l.sizeBytes != r.sizeBytes || abs(l.modifiedAtMillis - r.modifiedAtMillis) > 2_000L))
                        if (isDiff) {
                            diffCount++
                            FolderDiffStatus.DIFFERENT
                        } else {
                            sameCount++
                            FolderDiffStatus.SAME
                        }
                    }
                    else -> continue
                }
                items.add(FolderDiffItem(relativeName = name, leftEntry = l, rightEntry = r, status = status))
            }

            browseOverlayRaw.update {
                it.copy(
                    folderDiffSnapshot = FolderDiffSnapshot(
                        leftPath = leftPath,
                        rightPath = rightPath,
                        items = items,
                        onlyLeftCount = onlyLeft,
                        onlyRightCount = onlyRight,
                        differentCount = diffCount,
                        sameCount = sameCount,
                    )
                )
            }
        }
    }

    fun dismissFolderDiff() {
        browseOverlayRaw.update { it.copy(folderDiffSnapshot = null) }
    }

    fun copyMissingDiffItems(toRight: Boolean) {
        val diff = browseOverlayRaw.value.folderDiffSnapshot ?: return
        val sources = if (toRight) {
            diff.items
                .filter { it.status == FolderDiffStatus.ONLY_LEFT || it.status == FolderDiffStatus.DIFFERENT }
                .mapNotNull { it.leftEntry?.path }
        } else {
            diff.items
                .filter { it.status == FolderDiffStatus.ONLY_RIGHT || it.status == FolderDiffStatus.DIFFERENT }
                .mapNotNull { it.rightEntry?.path }
        }
        dismissFolderDiff()
        if (sources.isEmpty()) return
        val srcParent = if (toRight) diff.leftPath else diff.rightPath
        val destDir = if (toRight) diff.rightPath else diff.leftPath
        onExecuteTransfer(sources, srcParent, destDir, false)
        scope.launch(Dispatchers.IO) {
            delay(500L)
            loadSecondaryDirectory(diff.rightPath)
        }
    }

    fun toggleSecondarySelect(path: String) {
        browseListRaw.update { state ->
            val next = if (path in state.secondarySelectedPaths) {
                state.secondarySelectedPaths - path
            } else {
                state.secondarySelectedPaths + path
            }
            state.copy(secondarySelectedPaths = next)
        }
    }

    fun clearSecondarySelection() {
        browseListRaw.update { it.copy(secondarySelectedPaths = emptySet()) }
    }

    fun copyOrMoveSecondaryToPrimary(move: Boolean) {
        val state = browseListRaw.value
        val sources = state.secondarySelectedPaths.toList()
        if (sources.isEmpty()) return
        val srcDir = state.secondaryPath
        val destDir = state.currentPath
        if (srcDir == destDir || destDir.startsWith("archive://")) return
        clearSecondarySelection()
        onExecuteTransfer(sources, srcDir, destDir, move)
    }

    fun setQuickFilter(query: String, category: FileCategory?) {
        browseListRaw.update { it.copy(quickFilterQuery = query, quickFilterCategory = category) }
        quickFilterJob?.cancel()
        if (query.isBlank() && category == null) {
            browseListRaw.update { it.copy(quickFilteredEntries = null) }
            return
        }
        quickFilterJob = scope.launch(Dispatchers.Default) {
            val base = browseListRaw.value.entries
            val catFiltered = if (category != null) base.filter { it.category == category } else base
            val result = if (query.isBlank() || catFiltered.isEmpty()) {
                catFiltered
            } else {
                val lowerTerms = query.trim().lowercase(Locale.ROOT)
                    .split(Regex("\\s+"))
                    .filter { it.isNotEmpty() }
                if (lowerTerms.isEmpty()) {
                    catFiltered
                } else {
                    val names = catFiltered.map { it.name }
                    val scores = NativeCore.fuzzyScoreBatch(names = names, lowerTerms = lowerTerms)
                    val matched = ArrayList<Pair<Int, FileEntry>>()
                    for (i in catFiltered.indices) {
                        val s = scores.getOrElse(i) { Int.MIN_VALUE }
                        if (s != Int.MIN_VALUE) matched.add(s to catFiltered[i])
                    }
                    matched.sortWith(compareByDescending { it.first })
                    matched.map { it.second }
                }
            }
            ensureActive()
            browseListRaw.update { state ->
                if (state.quickFilterQuery == query && state.quickFilterCategory == category) {
                    state.copy(quickFilteredEntries = result)
                } else state
            }
        }
    }

    fun toggleMediaGrid() {
        val next = !browseListRaw.value.isMediaGrid
        browseListRaw.update { it.copy(isMediaGrid = next) }
        if (next && browseFolderPrefs.value.viewMode == ViewMode.DETAILS) {
            onChangeViewMode(ViewMode.GRID)
        }
    }

    fun toggleFolderSpecificPref() {
        val path = browseListRaw.value.currentPath
        if (path.startsWith("archive://")) return
        scope.launch(Dispatchers.IO) {
            val existing = runCatching { database.getFolderPreference(path) }.getOrNull()
            if (existing != null) {
                runCatching { database.deleteFolderPreference(path) }
                browseListRaw.update { if (it.currentPath == path) it.copy(hasCustomFolderPref = false) else it }
                onLoadDirectory(path, false)
            } else {
                val cur = browseFolderPrefs.value
                runCatching {
                    database.saveFolderPreference(FolderPreference(path, cur.viewMode, cur.sortSpec, cur.showHidden))
                }
                browseListRaw.update { if (it.currentPath == path) it.copy(hasCustomFolderPref = true) else it }
            }
        }
    }

    fun listSubfolders(parentPath: String): List<Pair<String, String>> {
        if (parentPath.isBlank()) return emptyList()
        if (parentPath.startsWith("archive://")) {
            if (parentPath == browseListRaw.value.currentPath) {
                return browseListRaw.value.entries
                    .filter { it.isDirectory }
                    .take(30)
                    .map { it.name to it.path }
            }
            val raw = parentPath.removePrefix("archive://")
            val sep = raw.indexOf("!/")
            val archivePath = if (sep >= 0) raw.substring(0, sep) else raw
            val inner = if (sep >= 0) raw.substring(sep + 2).trim('/') else ""
            val entries = runCatching {
                runBlocking(Dispatchers.IO) {
                    archiveManager.listArchiveEntries(archivePath, archiveCoordinator.passwordFor(archivePath))
                }
            }.getOrDefault(emptyList())
            val indexed = ArchiveTreeIndexer.build(archivePath, entries)
            return indexed.childrenOf(inner)
                .filter { it.isDirectory }
                .take(30)
                .map { it.name.trimEnd('/') to FileRef.archiveEntry(archivePath, it.entryPath).uri }
        }
        val dir = File(parentPath)
        if (!dir.isDirectory || !dir.canRead()) return emptyList()
        val showHidden = browseFolderPrefs.value.showHidden
        return dir.listFiles()
            ?.asSequence()
            ?.filter { it.isDirectory && (showHidden || !it.name.startsWith(".")) }
            ?.sortedWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }
            ?.take(30)
            ?.map { it.name to it.absolutePath }
            ?.toList()
            ?: emptyList()
    }
}
