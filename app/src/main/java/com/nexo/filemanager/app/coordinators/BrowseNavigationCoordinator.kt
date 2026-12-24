package com.nexo.filemanager.app.coordinators

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.nexo.filemanager.app.MainUiEvent
import com.nexo.filemanager.app.di.NexoAppContainer
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.core.features.NexoFeatureFlagCatalog
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.format.NaturalOrderComparator
import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.feature.browse.BrowseOverlayState
import com.nexo.filemanager.feature.browse.BrowseSelectionState
import com.nexo.filemanager.fileaccess.FileAccessGateway
import com.nexo.filemanager.fileaccess.KeyStoreInspector
import com.nexo.filemanager.fileaccess.PowerFileTools
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.IndexingEngine
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.nativecore.NativeCore
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal class BrowseNavigationCoordinator(
    private val context: Context,
    private val container: NexoAppContainer,
    private val gateway: FileAccessGateway,
    private val powerTools: PowerFileTools,
    private val cacheEngine: CacheEngine,
    private val database: NexoIndexDatabase,
    private val indexingEngine: IndexingEngine,
    private val orchestrator: CentralTaskOrchestrator,
    private val archiveCoordinator: ArchiveOperationsCoordinator,
    private val appPrefs: StateFlow<NexoAppPreferences>,
    private val volumes: StateFlow<List<StorageVolumeInfo>>,
    private val browseListRaw: MutableStateFlow<BrowseListState>,
    private val browseSelectionState: MutableStateFlow<BrowseSelectionState>,
    private val browseFolderPrefs: MutableStateFlow<ActiveFolderDisplayState>,
    private val browseOverlayRaw: MutableStateFlow<BrowseOverlayState>,
    private val events: MutableSharedFlow<MainUiEvent>,
    private val scope: CoroutineScope,
    private val isFlagEnabled: (String) -> Boolean,
    private val onCancelQuickFilter: () -> Unit,
    private val onApplyQuickFilter: (String, FileCategory?) -> Unit,
    private val onRefreshHomeLists: suspend () -> Unit,
    private val onScheduleHomeListsRefresh: () -> Unit,
    private val onPromptDecryptNxVault: (FileEntry) -> Unit,
    private val onCloseMiniAudioPlayer: () -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    private val folderScrollPositions = ConcurrentHashMap<String, Pair<Int, Int>>()
    private var loadDirectoryJob: Job? = null
    private var folderSizeJob: Job? = null

    fun saveScrollPosition(path: String, index: Int, offset: Int) {
        if (path.isNotBlank()) {
            folderScrollPositions[path] = index to offset
        }
    }

    fun getScrollPosition(path: String): Pair<Int, Int> {
        return folderScrollPositions[path] ?: (0 to 0)
    }

    fun cancelFolderSizeJob() {
        folderSizeJob?.cancel()
    }

    fun loadDirectory(path: String, forceDiskRefresh: Boolean = false) {
        loadDirectoryJob?.cancel()
        loadDirectoryJob = scope.launch {
            val thisJob = kotlin.coroutines.coroutineContext[Job]
            try {
                val isArchiveVirtual = path.startsWith("archive://")
                val prefsSnapshot = appPrefs.value
                val defaultViewMode = runCatching { ViewMode.valueOf(prefsSnapshot.defaultViewMode) }
                    .getOrDefault(ViewMode.DETAILS)
                val defaultSortField = when (prefsSnapshot.defaultSortField.uppercase()) {
                    "SIZE" -> SortField.SIZE
                    "DATE", "MODIFIED" -> SortField.MODIFIED
                    "TYPE" -> SortField.TYPE
                    "FREQUENCY" -> SortField.FREQUENCY
                    else -> SortField.NAME
                }
                val defaultSortDirection = if (prefsSnapshot.defaultSortDirection.startsWith("DESC", ignoreCase = true)) {
                    SortDirection.DESC
                } else {
                    SortDirection.ASC
                }
                val savedFolderPref = runCatching { database.getFolderPreference(path) }.getOrNull()
                val hasCustomPref = savedFolderPref != null
                val folderPref = savedFolderPref ?: FolderPreference(
                    path = path,
                    viewMode = defaultViewMode,
                    sortSpec = SortSpec(primary = defaultSortField, direction = defaultSortDirection),
                    showHidden = prefsSnapshot.showHiddenFiles,
                )
                val cacheKey = "$path|${folderPref.sortSpec.primary}|${folderPref.sortSpec.direction}|${folderPref.showHidden}"
                val pinnedList = if (isArchiveVirtual) false else {
                    runCatching { database.getPinnedFolders().any { it.first == path } }.getOrDefault(false)
                }

                if (!isArchiveVirtual) {
                    indexingEngine.watchActiveDirectory(path) {
                        loadDirectory(path, forceDiskRefresh = true)
                    }
                }

                val memCached = if (!forceDiskRefresh && !isArchiveVirtual) cacheEngine.getDirectory(cacheKey) else null
                val tabTitle = if (isArchiveVirtual) {
                    val raw = path.removePrefix("archive://")
                    val sep = raw.indexOf("!/")
                    if (sep >= 0) {
                        raw.substring(sep + 2).trim('/').substringAfterLast('/')
                            .ifBlank { File(raw.substring(0, sep)).name }
                    } else {
                        File(raw).name.ifBlank { "Archive" }
                    }
                } else {
                    File(path).name.ifBlank { "Internal" }
                }
                if (memCached != null) {
                    val prevPath = browseListRaw.value.currentPath
                    browseFolderPrefs.value = ActiveFolderDisplayState(
                        viewMode = folderPref.viewMode,
                        sortSpec = folderPref.sortSpec,
                        showHidden = folderPref.showHidden,
                    )
                    if (prevPath != path) {
                        browseSelectionState.value = BrowseSelectionState()
                        onCancelQuickFilter()
                    }
                    browseListRaw.update {
                        val updatedTabs = it.tabs.map { t ->
                            if (t.id == it.activeTabId) {
                                t.copy(
                                    title = tabTitle,
                                    path = path,
                                    archivePath = if (isArchiveVirtual) {
                                        t.archivePath ?: path.removePrefix("archive://").substringBefore("!/")
                                    } else null,
                                )
                            } else t
                        }
                        it.copy(
                            currentPath = path,
                            tabs = updatedTabs,
                            entries = memCached,
                            isLoading = false,
                            isRefreshing = false,
                            isCachedData = true,
                            isPinned = pinnedList,
                            errorMessage = null,
                            hasCustomFolderPref = hasCustomPref,
                            quickFilterQuery = if (prevPath != path) "" else it.quickFilterQuery,
                            quickFilterCategory = if (prevPath != path) null else it.quickFilterCategory,
                            quickFilteredEntries = if (prevPath != path) null else it.quickFilteredEntries,
                        )
                    }
                } else {
                    val prevPath = browseListRaw.value.currentPath
                    browseFolderPrefs.value = ActiveFolderDisplayState(
                        viewMode = folderPref.viewMode,
                        sortSpec = folderPref.sortSpec,
                        showHidden = folderPref.showHidden,
                    )
                    if (prevPath != path) {
                        browseSelectionState.value = BrowseSelectionState()
                        onCancelQuickFilter()
                    }
                    browseListRaw.update {
                        val updatedTabs = it.tabs.map { t ->
                            if (t.id == it.activeTabId) {
                                t.copy(
                                    title = tabTitle,
                                    path = path,
                                    archivePath = if (isArchiveVirtual) {
                                        t.archivePath ?: path.removePrefix("archive://").substringBefore("!/")
                                    } else null,
                                )
                            } else t
                        }
                        it.copy(
                            currentPath = path,
                            tabs = updatedTabs,
                            isLoading = it.currentPath != path || it.entries.isEmpty(),
                            isRefreshing = forceDiskRefresh,
                            isPinned = pinnedList,
                            errorMessage = null,
                            hasCustomFolderPref = hasCustomPref,
                            quickFilterQuery = if (prevPath != path) "" else it.quickFilterQuery,
                            quickFilterCategory = if (prevPath != path) null else it.quickFilterCategory,
                            quickFilteredEntries = if (prevPath != path) null else it.quickFilteredEntries,
                        )
                    }

                    if (!forceDiskRefresh && !isArchiveVirtual) {
                        val indexedRows = runCatching {
                            database.queryDirectoryPaginated(
                                parentPath = path,
                                sortSpec = folderPref.sortSpec,
                                showHidden = folderPref.showHidden,
                                limit = 1_000,
                                offset = 0,
                            )
                        }.getOrDefault(emptyList())

                        if (indexedRows.isNotEmpty()) {
                            cacheEngine.putDirectory(cacheKey, indexedRows)
                            browseListRaw.update {
                                if (it.currentPath != path) it else it.copy(
                                    entries = indexedRows,
                                    isLoading = false,
                                    isRefreshing = false,
                                    isCachedData = true,
                                )
                            }
                        }
                    }
                }

                // Always reconcile with live filesystem (or virtual archive FS) via UI-critical orchestrator gate
                val liveResult = orchestrator.runUiCritical(
                    coalesceKey = "dir_$path",
                    timeoutMillis = if (isArchiveVirtual || path.startsWith("content://")) 25_000L else 10_000L,
                ) {
                    val raw = if (isArchiveVirtual) {
                        container.createFileSystemRouter { archPath -> archiveCoordinator.passwordFor(archPath) }
                            .listAll(FileRef.fromPathOrUri(path), folderPref.showHidden)
                    } else {
                        val volumeId = volumes.value.firstOrNull { path.startsWith(it.rootPath) }?.id ?: "internal"
                        gateway.listDirectory(path, volumeId, folderPref.showHidden)
                            .map { entry ->
                                val cachedTag = database.getTagColorFast(entry.path)
                                val cachedStats = if (entry.isDirectory && prefsSnapshot.showFolderSizes) {
                                    cacheEngine.getFolderStats(entry.path)
                                } else null
                                var updated = if (cachedTag > 0) entry.copy(tagColor = cachedTag) else entry
                                if (cachedStats != null) {
                                    updated = updated.copy(
                                        sizeBytes = cachedStats.first,
                                        childCount = (cachedStats.second + cachedStats.third).toInt(),
                                    )
                                }
                                updated
                            }
                    }
                    val sorted = sortEntries(raw, folderPref.sortSpec)
                    if (!isArchiveVirtual) {
                        cacheEngine.putDirectory(cacheKey, sorted)
                    }
                    sorted
                }

                liveResult.onSuccess { sorted ->
                    val changed = browseListRaw.value.entries != sorted
                    var updatedActiveList = false
                    browseListRaw.update {
                        if (it.currentPath != path) {
                            it
                        } else {
                            updatedActiveList = true
                            it.copy(
                                entries = sorted,
                                isLoading = false,
                                isRefreshing = false,
                                isCachedData = false,
                                errorMessage = null,
                            )
                        }
                    }
                    if (updatedActiveList) {
                        val qFilter = browseListRaw.value.quickFilterQuery
                        val qCat = browseListRaw.value.quickFilterCategory
                        if (qFilter.isNotBlank() || qCat != null) {
                            onApplyQuickFilter(qFilter, qCat)
                        }
                    }
                    if (updatedActiveList && browseSelectionState.value.selectedPaths.isNotEmpty()) {
                        val validPaths = sorted.mapTo(HashSet(sorted.size * 2 + 1)) { entry -> entry.path }
                        browseSelectionState.update { sel ->
                            if (sel.selectedPaths.isEmpty()) sel
                            else sel.copy(selectedPaths = sel.selectedPaths.filterTo(HashSet()) { p -> p in validPaths })
                        }
                    }
                    if (!isArchiveVirtual && prefsSnapshot.showFolderSizes) {
                        enrichFolderSizesIfEnabled(path, sorted, folderPref.showHidden)
                    } else {
                        folderSizeJob?.cancel()
                    }
                    if (changed && !isArchiveVirtual) {
                        scope.launch(Dispatchers.IO) {
                            runCatching { database.replaceDirectoryEntries(path, sorted) }
                            onScheduleHomeListsRefresh()
                        }
                    }
                }.onFailure { err ->
                    browseListRaw.update {
                        if (it.currentPath != path) {
                            it
                        } else {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = if (it.entries.isEmpty()) (err.message ?: str(DesignR.string.msg_access_error, emptyArray())) else null,
                            )
                        }
                    }
                }
            } finally {
                if (loadDirectoryJob === thisJob) {
                    browseListRaw.update {
                        if (it.currentPath != path || (!it.isLoading && !it.isRefreshing)) {
                            it
                        } else {
                            it.copy(isLoading = false, isRefreshing = false)
                        }
                    }
                }
            }
        }
    }

    fun canNavigateUp(): Boolean {
        val current = browseListRaw.value.currentPath.trimEnd('/')
        if (current.isEmpty() || current == "/") return false
        if (current.startsWith("content://")) return false
        if (current.startsWith("archive://")) return true

        val normalizedVolRoots = volumes.value.map { it.rootPath.trimEnd('/') } + "/storage/emulated/0"
        if (current in normalizedVolRoots) return false

        val parent = File(current).parent ?: return false
        return parent != current
    }

    fun navigateUp(): Boolean {
        if (!canNavigateUp()) return false
        val current = browseListRaw.value.currentPath.trimEnd('/')
        if (current.startsWith("archive://")) {
            val raw = current.removePrefix("archive://")
            val sep = raw.indexOf("!/")
            if (sep >= 0) {
                val archivePath = raw.substring(0, sep)
                val inner = raw.substring(sep + 2).trim('/')
                val parentInner = inner.substringBeforeLast('/', "")
                val target = if (parentInner.isEmpty()) "archive://$archivePath" else "archive://$archivePath!/$parentInner"
                loadDirectory(target)
                return true
            } else {
                val localParent = File(raw).parent ?: return false
                loadDirectory(localParent)
                return true
            }
        }
        val parent = File(current).parent ?: return false
        if (parent == current) return false
        loadDirectory(parent)
        return true
    }

    fun openEntry(entry: FileEntry) {
        if (entry.isDirectory) {
            loadDirectory(entry.path)
            return
        }
        if (entry.path.startsWith("archive://")) {
            val raw = entry.path.removePrefix("archive://")
            val sep = raw.indexOf("!/")
            if (sep >= 0) {
                val archivePath = raw.substring(0, sep)
                val innerPath = raw.substring(sep + 2).trim('/')
                archiveCoordinator.openArchiveEntry(
                    archivePath = archivePath,
                    entry = ArchiveEntry(
                        name = entry.name,
                        path = innerPath,
                        sizeBytes = entry.sizeBytes,
                        compressedSizeBytes = entry.sizeBytes,
                        modifiedAtMillis = entry.modifiedAtMillis,
                        isDirectory = false,
                    ),
                )
            }
            return
        }

        val ext = entry.extension.lowercase()
        if (!entry.isDirectory && ext == "nxvault" && isFlagEnabled(NexoFeatureFlagCatalog.FLAG_NXVAULT_CONTAINER)) {
            onPromptDecryptNxVault(entry)
            return
        }
        if (archiveCoordinator.isApkPackage(entry.path)) {
            promptArchiveOrApkAction(entry)
            return
        }
        if (archiveCoordinator.isArchive(entry.path)) {
            if (appPrefs.value.openFilesDirectlyFromArchive) {
                archiveCoordinator.browseArchiveContents(entry, archiveCoordinator.passwordFor(entry.path))
            } else {
                promptArchiveOrApkAction(entry)
            }
            return
        }

        val openAction = appPrefs.value.fileOpenAction
        if (openAction == "System") {
            scope.launch(Dispatchers.IO) { runCatching { database.recordOpenStat(entry.path) } }
            openWithSystem(entry)
            return
        }

        if (entry.category == FileCategory.IMAGES ||
            entry.category == FileCategory.AUDIO ||
            entry.category == FileCategory.VIDEOS ||
            ext == "pdf"
        ) {
            if (entry.category == FileCategory.AUDIO || entry.category == FileCategory.VIDEOS) {
                onCloseMiniAudioPlayer()
            }
            browseOverlayRaw.update {
                it.copy(
                    previewEntry = entry,
                    previewTextContent = null,
                    previewHexContent = null,
                    previewKeyStoreResult = null,
                )
            }
            scope.launch(Dispatchers.IO) {
                runCatching { database.recordOpenStat(entry.path) }
            }
            return
        }

        scope.launch(Dispatchers.IO) {
            launch(Dispatchers.IO) {
                runCatching { database.recordOpenStat(entry.path) }
            }

            when {
                FileClassifier.isKeyStoreOrCert(ext) -> {
                    val ksResult = KeyStoreInspector.inspect(File(entry.path), null)
                    browseOverlayRaw.update {
                        it.copy(
                            previewEntry = entry,
                            previewTextContent = null,
                            previewHexContent = null,
                            previewKeyStoreResult = ksResult,
                        )
                    }
                }
                FileClassifier.isTextPreviewable(ext) -> {
                    val charset = appPrefs.value.defaultCharacterEncoding
                    val text = powerTools.readEditableText(entry, charset).getOrNull()
                        ?: gateway.readTextPreview(entry)
                    browseOverlayRaw.update {
                        it.copy(
                            previewEntry = entry,
                            previewTextContent = text,
                            previewHexContent = null,
                            previewKeyStoreResult = null,
                            previewCharset = charset,
                            previewOpenInEditMode = openAction == "Edit",
                        )
                    }
                }
                ext in setOf("bin", "dat", "so", "o", "hex", "db", "sqlite") -> {
                    val hex = powerTools.readHexPreview(entry)
                    browseOverlayRaw.update {
                        it.copy(
                            previewEntry = entry,
                            previewTextContent = null,
                            previewHexContent = hex,
                            previewKeyStoreResult = null,
                        )
                    }
                }
                else -> openWithSystem(entry)
            }
        }
    }

    fun changePreviewCharset(entry: FileEntry, charset: String) {
        scope.launch(Dispatchers.IO) {
            val text = powerTools.readEditableText(entry, charset).getOrNull() ?: return@launch
            browseOverlayRaw.update {
                it.copy(previewTextContent = text, previewCharset = charset)
            }
        }
    }

    fun saveEditedTextFile(entry: FileEntry, content: String, charset: String) {
        scope.launch(Dispatchers.IO) {
            powerTools.saveTextFile(entry, content, charset).onSuccess {
                cacheEngine.invalidateDirectory(entry.parentPath)
                browseOverlayRaw.update {
                    it.copy(previewTextContent = content, previewCharset = charset)
                }
                loadDirectory(entry.parentPath, forceDiskRefresh = true)
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.viewer_file_saved, arrayOf(entry.name))))
            }.onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun inspectKeyStoreFile(entry: FileEntry, password: String?) {
        scope.launch(Dispatchers.IO) {
            val res = KeyStoreInspector.inspect(File(entry.path), password)
            browseOverlayRaw.update { it.copy(previewKeyStoreResult = res) }
        }
    }

    fun loadHexPreview(entry: FileEntry) {
        scope.launch(Dispatchers.IO) {
            val hex = powerTools.readHexPreview(entry)
            browseOverlayRaw.update { it.copy(previewHexContent = hex) }
        }
    }

    fun openWithSystem(entry: FileEntry) {
        runCatching {
            val uri = if (entry.isSafUri) Uri.parse(entry.path) else {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    File(entry.path),
                )
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, entry.mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_no_app_to_open, arrayOf(entry.name))))
        }
    }

    fun dismissPreview() {
        browseOverlayRaw.update {
            it.copy(
                previewEntry = null,
                previewTextContent = null,
                previewHexContent = null,
                previewKeyStoreResult = null,
                previewOpenInEditMode = false,
            )
        }
    }

    fun promptArchiveOrApkAction(entry: FileEntry) {
        browseOverlayRaw.update { it.copy(pendingArchiveActionEntry = entry) }
    }

    fun dismissArchiveActionPrompt() {
        browseOverlayRaw.update { it.copy(pendingArchiveActionEntry = null) }
    }

    fun changeViewMode(mode: ViewMode) {
        scope.launch(Dispatchers.IO) {
            val path = browseListRaw.value.currentPath
            val folder = browseFolderPrefs.value
            database.saveFolderPreference(
                FolderPreference(path, mode, folder.sortSpec, folder.showHidden)
            )
            browseFolderPrefs.update { it.copy(viewMode = mode) }
            browseListRaw.update { if (it.currentPath == path) it.copy(hasCustomFolderPref = true) else it }
        }
    }

    fun changeSort(sortSpec: SortSpec) {
        scope.launch(Dispatchers.IO) {
            val listSnap = browseListRaw.value
            val folder = browseFolderPrefs.value
            database.saveFolderPreference(
                FolderPreference(listSnap.currentPath, folder.viewMode, sortSpec, folder.showHidden)
            )
            val sorted = sortEntries(listSnap.entries, sortSpec)
            browseFolderPrefs.update { it.copy(sortSpec = sortSpec) }
            browseListRaw.update {
                it.copy(
                    entries = sorted,
                    hasCustomFolderPref = if (it.currentPath == listSnap.currentPath) true else it.hasCustomFolderPref,
                )
            }
        }
    }

    fun toggleShowHidden() {
        scope.launch(Dispatchers.IO) {
            val path = browseListRaw.value.currentPath
            val folder = browseFolderPrefs.value
            val next = !folder.showHidden
            database.saveFolderPreference(
                FolderPreference(path, folder.viewMode, folder.sortSpec, next)
            )
            browseFolderPrefs.update { it.copy(showHidden = next) }
            browseListRaw.update { if (it.currentPath == path) it.copy(hasCustomFolderPref = true) else it }
            loadDirectory(path, forceDiskRefresh = true)
        }
    }

    fun togglePinCurrentFolder() {
        togglePinFolder(browseListRaw.value.currentPath)
    }

    fun togglePinFolder(path: String) {
        scope.launch(Dispatchers.IO) {
            val label = File(path).name.ifBlank { path }
            val pinned = database.togglePinFolder(path, label)
            if (path == browseListRaw.value.currentPath) {
                browseListRaw.update { it.copy(isPinned = pinned) }
            }
            onRefreshHomeLists()
            events.tryEmit(
                MainUiEvent.Snackbar(
                    if (pinned) str(DesignR.string.msg_pinned_folder, arrayOf(label))
                    else str(DesignR.string.msg_unpinned_folder, arrayOf(label))
                )
            )
        }
    }

    fun sortEntries(entries: List<FileEntry>, spec: SortSpec): List<FileEntry> {
        if (entries.size > 10_000 && spec.primary == SortField.NAME) {
            val names = entries.map { it.name }
            val isDirs = BooleanArray(entries.size) { entries[it].isDirectory }
            val indices = runCatching {
                NativeCore.naturalSortIndices(
                    names = names,
                    isDirs = isDirs,
                    foldersFirst = spec.foldersFirst,
                    ascending = spec.direction == SortDirection.ASC,
                )
            }.getOrNull()
            if (indices != null && indices.size == entries.size) {
                return ArrayList<FileEntry>(entries.size).apply {
                    for (idx in indices) add(entries[idx])
                }
            }
        }
        val comparator = Comparator<FileEntry> { a, b ->
            if (spec.foldersFirst && a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            val cmp = when (spec.primary) {
                SortField.NAME -> NaturalOrderComparator.compare(a.name, b.name)
                SortField.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                SortField.MODIFIED -> a.modifiedAtMillis.compareTo(b.modifiedAtMillis)
                SortField.TYPE -> a.extension.compareTo(b.extension, ignoreCase = true)
                SortField.FREQUENCY -> a.openCount.compareTo(b.openCount)
            }
            if (spec.direction == SortDirection.ASC) cmp else -cmp
        }
        return entries.sortedWith(comparator)
    }

    fun enrichFolderSizesIfEnabled(
        folderPath: String,
        entries: List<FileEntry>,
        showHidden: Boolean,
    ) {
        folderSizeJob?.cancel()
        val dirs = entries.filter { it.isDirectory && !it.isSafUri && !it.path.startsWith("content://") }
        if (dirs.isEmpty()) return
        folderSizeJob = scope.launch(Dispatchers.IO) {
            val updates = HashMap<String, Pair<Long, Int>>()
            var pendingApply = 0
            for (dir in dirs.take(80)) {
                ensureActive()
                if (browseListRaw.value.currentPath != folderPath) return@launch
                val cached = cacheEngine.getFolderStats(dir.path)
                val statsTriple = cached ?: runCatching {
                    val rec = NativeCore.computeRecursiveStats(dir.path, includeHidden = showHidden)
                    Triple(rec.totalBytes, rec.fileCount, rec.dirCount).also {
                        cacheEngine.putFolderStats(dir.path, it)
                    }
                }.getOrNull()
                if (statsTriple != null) {
                    updates[dir.path] = statsTriple.first to (statsTriple.second + statsTriple.third).toInt()
                    pendingApply++
                    if (pendingApply >= 6) {
                        applyFolderSizeUpdates(folderPath, updates)
                        pendingApply = 0
                    }
                }
            }
            if (updates.isNotEmpty()) {
                applyFolderSizeUpdates(folderPath, updates)
            }
        }
    }

    private fun applyFolderSizeUpdates(folderPath: String, updates: Map<String, Pair<Long, Int>>) {
        browseListRaw.update { state ->
            if (state.currentPath != folderPath) state
            else state.copy(
                entries = state.entries.map { entry ->
                    val stats = updates[entry.path]
                    if (stats != null && entry.isDirectory) {
                        entry.copy(sizeBytes = stats.first, childCount = stats.second)
                    } else entry
                }
            )
        }
    }
}
