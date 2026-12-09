package com.example

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.prefs.NexoAppPreferences
import com.example.prefs.NexoPreferencesRepository
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.feature.browse.BrowseClipboardUi
import com.nexo.filemanager.feature.browse.BrowseUiState
import com.nexo.filemanager.feature.home.HomeUiState
import com.nexo.filemanager.feature.search.SearchUiState
import com.nexo.filemanager.feature.settings.SettingsUiState
import com.nexo.filemanager.fileaccess.FileAccessGateway
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import com.nexo.filemanager.fileaccess.GitHubAutoUpdater
import com.nexo.filemanager.fileaccess.ShizukuManager
import com.nexo.filemanager.fileaccess.ShizukuPathPolicy
import com.nexo.filemanager.fileaccess.StorageSourceRegistry
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.IndexingEngine
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.ResourcePressure
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import com.nexo.filemanager.orchestrator.TaskRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

sealed interface MainUiEvent {
    data class Snackbar(val message: String, val withUndoTrash: Boolean = false) : MainUiEvent
}

private data class ClipboardPayload(
    val paths: List<String>,
    val isMove: Boolean,
    val sourceDir: String,
)

class NexoMainViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    val prefsRepo = NexoPreferencesRepository(context)
    val orchestrator = CentralTaskOrchestrator()
    val storageRegistry = StorageSourceRegistry(context)
    val shizukuManager = ShizukuManager(context)
    val gateway = FileAccessGateway(
        context = context,
        shizukuManager = shizukuManager,
        isShizukuEnabled = { appPrefs.value.useShizuku },
    )
    val fileOps = FileOperationsExecutor(
        context = context,
        shizukuManager = shizukuManager,
        isShizukuEnabled = { appPrefs.value.useShizuku },
    )
    val cacheEngine = CacheEngine()

    private val sqliteDriver: SQLiteDriver = runCatching {
        BundledSQLiteDriver().also { it.open(":memory:").close() }
    }.getOrElse { AndroidSQLiteDriver() }

    val database = NexoIndexDatabase(
        dbPath = File(context.filesDir, "nexo_index.db").absolutePath,
        driver = sqliteDriver,
    )

    val indexingEngine = IndexingEngine(
        database = database,
        gateway = gateway,
        cache = cacheEngine,
        orchestrator = orchestrator,
        context = context,
    )

    val autoUpdater = GitHubAutoUpdater(
        context = context,
        currentVersionCode = BuildConfig.VERSION_CODE,
        currentVersionName = BuildConfig.VERSION_NAME,
        repository = BuildConfig.GITHUB_REPO,
    )

    private val _events = MutableSharedFlow<MainUiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<MainUiEvent> = _events.asSharedFlow()

    val appPrefs: StateFlow<NexoAppPreferences> = prefsRepo.preferences.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        NexoAppPreferences(),
    )

    private val _volumes = MutableStateFlow<List<StorageVolumeInfo>>(emptyList())
    private val _pinned = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    private val _frequent = MutableStateFlow<List<FileEntry>>(emptyList())
    private val _recent = MutableStateFlow<List<FileEntry>>(emptyList())
    private val _trash = MutableStateFlow<List<TrashEntry>>(emptyList())
    private val _hasPermission = MutableStateFlow(storageRegistry.hasStoragePermission())
    private val _clipboard = MutableStateFlow<ClipboardPayload?>(null)

    private val folderScrollPositions = ConcurrentHashMap<String, Pair<Int, Int>>()

    val shizukuStatus: StateFlow<ShizukuStatusSnapshot> = combine(
        shizukuManager.state,
        appPrefs,
    ) { raw, prefs ->
        raw.copy(useShizuku = prefs.useShizuku)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ShizukuStatusSnapshot())

    private val _browseState = MutableStateFlow(BrowseUiState())
    val browseState: StateFlow<BrowseUiState> = combine(
        _browseState,
        shizukuStatus,
        _volumes,
        _clipboard,
        appPrefs,
    ) { browse, shizuku, vols, clip, prefs ->
        browse.copy(
            volumes = vols,
            showHidden = browse.showHidden || prefs.showHiddenFiles,
            viewMode = runCatching { ViewMode.valueOf(prefs.defaultViewMode) }.getOrDefault(browse.viewMode),
            isRestrictedScopedFolder = ShizukuPathPolicy.isRestrictedScopedPath(browse.currentPath),
            shizukuStatus = shizuku,
            clipboard = clip?.let {
                BrowseClipboardUi(
                    count = it.paths.size,
                    isMove = it.isMove,
                    sourceDir = it.sourceDir,
                )
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BrowseUiState())

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    val tasksState: StateFlow<List<TaskRecord>> = orchestrator.tasks

    private var lastTrashedUndoItems: List<TrashEntry> = emptyList()
    private var pendingInstallApk: File? = null
    private var hasAutoCheckedUpdates: Boolean = false
    private var checkUpdateJob: Job? = null
    private var isDownloadingUpdate: Boolean = false

    val homeState: StateFlow<HomeUiState> = combine(
        _volumes,
        indexingEngine.progress,
        _pinned,
        _frequent,
        _recent,
        _hasPermission,
        autoUpdater.status,
        appPrefs,
        shizukuStatus,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val vols = values[0] as List<StorageVolumeInfo>
        val idxProg = values[1] as com.nexo.filemanager.core.model.IndexProgress
        @Suppress("UNCHECKED_CAST")
        val pinned = values[2] as List<Pair<String, String>>
        @Suppress("UNCHECKED_CAST")
        val freq = values[3] as List<FileEntry>
        @Suppress("UNCHECKED_CAST")
        val rec = values[4] as List<FileEntry>
        val hasPerm = values[5] as Boolean
        val upd = values[6] as UpdateStatus
        val prefs = values[7] as NexoAppPreferences
        val shizuku = values[8] as ShizukuStatusSnapshot

        val banner = if (upd is UpdateStatus.UpdateAvailable) {
            "Update ${upd.release.versionName} available (${upd.channel.name})"
        } else null

        HomeUiState(
            volumes = vols,
            indexProgress = idxProg,
            pinnedFolders = pinned,
            frequentFiles = freq,
            recentFiles = rec,
            hasStoragePermission = hasPerm,
            updateBannerText = banner,
            showDiscoveryCoachmark = prefs.onboardingCompleted && "home" !in prefs.discoveredFeatures,
            shizukuStatus = shizuku,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    val settingsState: StateFlow<SettingsUiState> = combine(
        appPrefs,
        autoUpdater.status,
        _trash,
        shizukuStatus,
        indexingEngine.progress,
        _hasPermission,
    ) { values ->
        val prefs = values[0] as NexoAppPreferences
        val upd = values[1] as UpdateStatus
        @Suppress("UNCHECKED_CAST")
        val trash = values[2] as List<TrashEntry>
        val shizuku = values[3] as ShizukuStatusSnapshot
        val idxProg = values[4] as com.nexo.filemanager.core.model.IndexProgress
        val hasPerm = values[5] as Boolean

        SettingsUiState(
            themeMode = prefs.themeMode,
            dynamicColor = prefs.dynamicColor,
            selectedLanguageTag = prefs.languageTag,
            verifyAfterCopy = prefs.verifyAfterCopy,
            boostFrequentSearch = prefs.boostFrequentSearch,
            saveSearchHistory = prefs.saveSearchHistory,
            updateChannel = prefs.updateChannel,
            updateStatus = upd,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            trashEntries = trash,
            trashRetentionDays = prefs.trashRetentionDays,
            shizukuStatus = shizuku,
            indexProgress = idxProg,
            hasStoragePermission = hasPerm,

            sourceDirectory = prefs.sourceDirectory,
            externalStorageAction = prefs.externalStorageAction,
            storageOpenAction = prefs.storageOpenAction,
            fileOpenAction = prefs.fileOpenAction,
            confirmBeforeCancel = prefs.confirmBeforeCancel,
            confirmBeforeOverwrite = prefs.confirmBeforeOverwrite,
            backButtonBehavior = prefs.backButtonBehavior,
            deleteAfterCompression = prefs.deleteAfterCompression,
            interactivePaste = prefs.interactivePaste,
            useCustomArchiveDir = prefs.useCustomArchiveDir,
            archiveDirectory = prefs.archiveDirectory,

            toolbarColor = prefs.toolbarColor,
            fileIconTheme = prefs.fileIconTheme,
            folderColor = prefs.folderColor,
            showFab = prefs.showFab,
            transparentAddButtons = prefs.transparentAddButtons,
            listItemSize = prefs.listItemSize,
            fontSize = prefs.fontSize,
            backgroundStyle = prefs.backgroundStyle,
            customBackgroundPath = prefs.customBackgroundPath,
            enableAnimations = prefs.enableAnimations,
            enableFastScroll = prefs.enableFastScroll,
            showFavoritesPanel = prefs.showFavoritesPanel,

            defaultSortField = prefs.defaultSortField,
            defaultSortDirection = prefs.defaultSortDirection,
            showParentDirectory = prefs.showParentDirectory,
            showHiddenFiles = prefs.showHiddenFiles,
            defaultViewMode = prefs.defaultViewMode,
            showFileSize = prefs.showFileSize,
            showFileDate = prefs.showFileDate,
            showFileTime = prefs.showFileTime,
            showThumbnails = prefs.showThumbnails,
            pdfThumbnails = prefs.pdfThumbnails,
            videoThumbnails = prefs.videoThumbnails,
            musicArtwork = prefs.musicArtwork,
            apkIcons = prefs.apkIcons,

            openFilesDirectlyFromArchive = prefs.openFilesDirectlyFromArchive,
            sevenZipCompressionLevel = prefs.sevenZipCompressionLevel,
            zipCompressionLevel = prefs.zipCompressionLevel,
            forceAllCompressionLevels = prefs.forceAllCompressionLevels,
            defaultCharacterEncoding = prefs.defaultCharacterEncoding,
            compressionParallelism = prefs.compressionParallelism,
            sevenZipMethod = prefs.sevenZipMethod,
            solidCompression = prefs.solidCompression,
            combinePipelineOperations = prefs.combinePipelineOperations,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsUiState())

    val trashCount: StateFlow<Int> = combine(_trash) { it.first().size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    init {
        shizukuManager.setOnPermissionGrantedListener {
            viewModelScope.launch {
                prefsRepo.setUseShizuku(true)
                val currentPath = _browseState.value.currentPath
                cacheEngine.invalidateDirectory(currentPath)
                loadDirectory(currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar("Shizuku access granted"))
            }
        }
        refreshEnvironmentAndIndex()
    }

    fun saveScrollPosition(path: String, index: Int, offset: Int) {
        if (path.isNotBlank()) {
            folderScrollPositions[path] = index to offset
        }
    }

    fun getScrollPosition(path: String): Pair<Int, Int> {
        return folderScrollPositions[path] ?: (0 to 0)
    }

    fun refreshEnvironmentAndIndex() {
        viewModelScope.launch(Dispatchers.IO) {
            _hasPermission.value = storageRegistry.hasStoragePermission()
            shizukuManager.refreshState()
            if (shizukuManager.state.value.isGranted && appPrefs.value.useShizuku) {
                shizukuManager.ensureServiceBoundAsync()
            }
            val vols = storageRegistry.discoverVolumes()
            _volumes.value = vols

            val primaryRoot = vols.firstOrNull()?.rootPath ?: "/storage/emulated/0"
            if (_browseState.value.currentPath == "/storage/emulated/0" && primaryRoot != "/storage/emulated/0") {
                _browseState.update { it.copy(currentPath = primaryRoot) }
            }

            indexingEngine.refreshProgressFromDb()
            refreshHomeLists()
            loadDirectory(_browseState.value.currentPath)

            if (_hasPermission.value && indexingEngine.progress.value.indexedCount == 0L) {
                indexingEngine.startBackgroundIndex(vols, rebuild = false)
            }

            if (!hasAutoCheckedUpdates) {
                hasAutoCheckedUpdates = true
                val channel = runCatching { prefsRepo.preferences.first().updateChannel }
                    .getOrDefault(appPrefs.value.updateChannel)
                autoUpdater.checkForUpdate(channel, silent = true)
            }
        }
    }

    fun onAppResumed() {
        refreshEnvironmentAndIndex()
        val pending = pendingInstallApk ?: return
        if (fileOps.canRequestPackageInstalls()) {
            pendingInstallApk = null
            if (pending.exists() && pending.length() > 0L) {
                runCatching { fileOps.launchApkInstall(pending) }
                    .onFailure {
                        _events.tryEmit(MainUiEvent.Snackbar("Unable to open installer: ${it.message}"))
                    }
            }
        }
    }

    private suspend fun refreshHomeLists() {
        _pinned.value = database.getPinnedFolders()
        _frequent.value = database.queryFrequentFiles(10)
        _recent.value = database.queryRecentFiles(15)
        _trash.value = database.getTrashEntries()
        _searchState.update { it.copy(history = database.getSearchHistory()) }
    }

    fun loadDirectory(path: String, forceDiskRefresh: Boolean = false) {
        val currentSnapshot = _browseState.value
        if (!forceDiskRefresh &&
            currentSnapshot.currentPath == path &&
            currentSnapshot.entries.isNotEmpty() &&
            !currentSnapshot.isLoading
        ) {
            return
        }

        viewModelScope.launch {
            val folderPref = database.getFolderPreference(path) ?: FolderPreference(path)
            val cacheKey = "$path|${folderPref.sortSpec.primary}|${folderPref.sortSpec.direction}|${folderPref.showHidden}"
            val pinnedList = database.getPinnedFolders().any { it.first == path }

            // 1. Instant cache / DB index read (< 100ms)
            if (!forceDiskRefresh) {
                val memCached = cacheEngine.getDirectory(cacheKey)
                if (memCached != null) {
                    _browseState.update {
                        it.copy(
                            currentPath = path,
                            entries = memCached,
                            viewMode = folderPref.viewMode,
                            sortSpec = folderPref.sortSpec,
                            showHidden = folderPref.showHidden,
                            isLoading = false,
                            isCachedData = true,
                            isPinned = pinnedList,
                            errorMessage = null,
                            selectedPaths = emptySet(),
                        )
                    }
                    return@launch
                }
            }

            _browseState.update {
                it.copy(
                    currentPath = path,
                    viewMode = folderPref.viewMode,
                    sortSpec = folderPref.sortSpec,
                    showHidden = folderPref.showHidden,
                    isLoading = it.currentPath != path || it.entries.isEmpty(),
                    isRefreshing = forceDiskRefresh,
                    isPinned = pinnedList,
                    errorMessage = null,
                    selectedPaths = emptySet(),
                )
            }

            val indexedRows = database.queryDirectoryPaginated(
                parentPath = path,
                sortSpec = folderPref.sortSpec,
                showHidden = folderPref.showHidden,
                limit = 1_000,
                offset = 0,
            )

            if (indexedRows.isNotEmpty() && !forceDiskRefresh) {
                cacheEngine.putDirectory(cacheKey, indexedRows)
                _browseState.update {
                    it.copy(
                        entries = indexedRows,
                        isLoading = false,
                        isRefreshing = false,
                        isCachedData = true,
                    )
                }
            }

            // 2. Refresh live filesystem via UI-critical orchestrator gate with 3s fail-fast timeout
            val liveResult = orchestrator.runUiCritical(coalesceKey = "dir_$path") {
                val volumeId = _volumes.value.firstOrNull { path.startsWith(it.rootPath) }?.id ?: "internal"
                val raw = gateway.listDirectory(path, volumeId, folderPref.showHidden)
                val sorted = sortEntries(raw, folderPref.sortSpec)
                database.replaceDirectoryEntries(path, sorted)
                cacheEngine.putDirectory(cacheKey, sorted)
                sorted
            }

            liveResult.onSuccess { sorted ->
                _browseState.update {
                    it.copy(
                        entries = sorted,
                        isLoading = false,
                        isRefreshing = false,
                        isCachedData = false,
                        errorMessage = null,
                    )
                }
            }.onFailure { err ->
                _browseState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = if (it.entries.isEmpty()) (err.message ?: "Access error") else null,
                    )
                }
            }

            indexingEngine.watchActiveDirectory(path) {
                loadDirectory(path, forceDiskRefresh = true)
            }
        }
    }

    fun canNavigateUp(): Boolean {
        val current = _browseState.value.currentPath.trimEnd('/')
        if (current.isEmpty() || current == "/") return false
        if (current.startsWith("content://")) return false

        val normalizedVolRoots = _volumes.value.map { it.rootPath.trimEnd('/') } + "/storage/emulated/0"
        if (current in normalizedVolRoots) return false

        val parent = File(current).parent ?: return false
        return parent != current
    }

    fun navigateUp(): Boolean {
        if (!canNavigateUp()) return false
        val current = _browseState.value.currentPath.trimEnd('/')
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
        viewModelScope.launch(Dispatchers.IO) {
            database.recordOpenStat(entry.path)
            refreshHomeLists()

            if (entry.category == FileCategory.IMAGES || FileClassifier.isTextPreviewable(entry.extension)) {
                val text = if (FileClassifier.isTextPreviewable(entry.extension)) {
                    gateway.readTextPreview(entry)
                } else null
                _browseState.update {
                    it.copy(previewEntry = entry, previewTextContent = text)
                }
            } else {
                openWithSystem(entry)
            }
        }
    }

    fun openWithSystem(entry: FileEntry) {
        runCatching {
            val uri = if (entry.isSafUri) Uri.parse(entry.path) else {
                androidx.core.content.FileProvider.getUriForFile(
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
            _events.tryEmit(MainUiEvent.Snackbar("No app available to open ${entry.name}"))
        }
    }

    fun dismissPreview() {
        _browseState.update { it.copy(previewEntry = null, previewTextContent = null) }
    }

    fun changeViewMode(mode: ViewMode) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _browseState.value
            database.saveFolderPreference(
                FolderPreference(state.currentPath, mode, state.sortSpec, state.showHidden)
            )
            _browseState.update { it.copy(viewMode = mode) }
        }
    }

    fun changeSort(sortSpec: SortSpec) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _browseState.value
            database.saveFolderPreference(
                FolderPreference(state.currentPath, state.viewMode, sortSpec, state.showHidden)
            )
            val sorted = sortEntries(state.entries, sortSpec)
            _browseState.update { it.copy(sortSpec = sortSpec, entries = sorted) }
        }
    }

    fun toggleShowHidden() {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _browseState.value
            val next = !state.showHidden
            database.saveFolderPreference(
                FolderPreference(state.currentPath, state.viewMode, state.sortSpec, next)
            )
            _browseState.update { it.copy(showHidden = next) }
            loadDirectory(state.currentPath, forceDiskRefresh = true)
        }
    }

    fun togglePinCurrentFolder() {
        val path = _browseState.value.currentPath
        togglePinFolder(path)
    }

    fun togglePinFolder(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val label = File(path).name.ifBlank { path }
            val pinned = database.togglePinFolder(path, label)
            if (path == _browseState.value.currentPath) {
                _browseState.update { it.copy(isPinned = pinned) }
            }
            refreshHomeLists()
            _events.tryEmit(
                MainUiEvent.Snackbar(if (pinned) "Pinned $label" else "Unpinned $label")
            )
        }
    }

    fun toggleSelect(path: String) {
        _browseState.update { state ->
            val next = if (path in state.selectedPaths) state.selectedPaths - path else state.selectedPaths + path
            state.copy(selectedPaths = next)
        }
    }

    fun selectAll() {
        _browseState.update { state ->
            state.copy(selectedPaths = state.entries.map { it.path }.toSet())
        }
    }

    fun invertSelection() {
        _browseState.update { state ->
            val all = state.entries.map { it.path }.toSet()
            state.copy(selectedPaths = all - state.selectedPaths)
        }
    }

    fun clearSelection() {
        _browseState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun stageClipboardFromSelection(move: Boolean) {
        val selected = _browseState.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        val sourceDir = _browseState.value.currentPath
        clearSelection()
        _clipboard.value = ClipboardPayload(
            paths = selected,
            isMove = move,
            sourceDir = sourceDir,
        )
    }

    fun stageClipboardSingle(entry: FileEntry, move: Boolean) {
        _clipboard.value = ClipboardPayload(
            paths = listOf(entry.path),
            isMove = move,
            sourceDir = entry.parentPath,
        )
    }

    fun clearClipboard() {
        _clipboard.value = null
    }

    fun pasteClipboardHere() {
        val clip = _clipboard.value ?: return
        val destDir = _browseState.value.currentPath
        _clipboard.value = null
        executeTransfer(
            sources = clip.paths,
            sourceParent = clip.sourceDir,
            destinationDir = destDir,
            move = clip.isMove,
        )
    }

    fun createFolder(name: String) {
        val parent = _browseState.value.currentPath
        viewModelScope.launch(Dispatchers.IO) {
            fileOps.createFolder(parent, name).onSuccess {
                cacheEngine.invalidateDirectory(parent)
                loadDirectory(parent, forceDiskRefresh = true)
            }.onFailure {
                _events.tryEmit(MainUiEvent.Snackbar(it.message ?: "Failed to create folder"))
            }
        }
    }

    fun renameEntry(entry: FileEntry, newName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            fileOps.rename(entry.path, newName).onSuccess {
                cacheEngine.invalidateDirectory(entry.parentPath)
                clearSelection()
                loadDirectory(entry.parentPath, forceDiskRefresh = true)
            }.onFailure {
                _events.tryEmit(MainUiEvent.Snackbar(it.message ?: "Rename failed"))
            }
        }
    }

    fun copyOrMoveSelected(destinationDir: String, move: Boolean) {
        val sources = _browseState.value.selectedPaths.toList()
        if (sources.isEmpty()) return
        val sourceParent = _browseState.value.currentPath
        clearSelection()
        executeTransfer(sources, sourceParent, destinationDir, move)
    }

    fun copyOrMoveSingle(entry: FileEntry, destinationDir: String, move: Boolean) {
        executeTransfer(listOf(entry.path), entry.parentPath, destinationDir, move)
    }

    private fun executeTransfer(
        sources: List<String>,
        sourceParent: String,
        destinationDir: String,
        move: Boolean,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.addRecentDestination(destinationDir)
            _browseState.update { it.copy(recentDestinations = appPrefs.value.recentDestinations) }
        }

        orchestrator.submit(
            title = if (move) "Moving ${sources.size} items" else "Copying ${sources.size} items",
            subtitle = destinationDir,
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = sources.size.toLong(),
        ) { ctx ->
            val outcome = fileOps.copyOrMove(
                sources = sources,
                destinationDir = destinationDir,
                move = move,
                verifyAfterCopy = appPrefs.value.verifyAfterCopy,
                onProgress = { done, total, currentName ->
                    val frac = if (total > 0) done.toFloat() / total.toFloat() else 0f
                    ctx.updateProgress(frac, done.toLong(), total.toLong(), currentName)
                },
            )
            cacheEngine.invalidateDirectory(sourceParent)
            cacheEngine.invalidateDirectory(destinationDir)
            loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
            if (outcome.failedErrors.isNotEmpty()) {
                _events.tryEmit(MainUiEvent.Snackbar("${outcome.failedErrors.size} item(s) failed"))
            } else {
                _events.tryEmit(
                    MainUiEvent.Snackbar(
                        if (move) "Moved ${outcome.succeededPaths.size} items"
                        else "Copied ${outcome.succeededPaths.size} items"
                    )
                )
            }
        }
    }

    fun deleteSelectedToTrash() {
        val selected = _browseState.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        val currentDir = _browseState.value.currentPath
        val entriesMap = _browseState.value.entries.associateBy { it.path }
        clearSelection()
        movePathsToTrash(selected, currentDir, entriesMap)
    }

    fun deleteEntryToTrash(entry: FileEntry) {
        movePathsToTrash(listOf(entry.path), entry.parentPath, mapOf(entry.path to entry))
    }

    private fun movePathsToTrash(
        paths: List<String>,
        parentDir: String,
        entriesMap: Map<String, FileEntry>,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val moved = fileOps.moveToTrash(paths)
            for ((orig, trashPath) in moved) {
                val meta = entriesMap[orig]
                database.insertTrashEntry(
                    originalPath = orig,
                    trashPath = trashPath,
                    name = meta?.name ?: File(orig).name,
                    size = meta?.sizeBytes ?: 0L,
                    isDir = meta?.isDirectory ?: false,
                )
            }
            val latestTrash = database.getTrashEntries()
            lastTrashedUndoItems = latestTrash.take(moved.size)
            _trash.value = latestTrash
            cacheEngine.invalidateDirectory(parentDir)
            loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
            if (moved.isNotEmpty()) {
                _events.tryEmit(MainUiEvent.Snackbar("Moved ${moved.size} item(s) to Trash", withUndoTrash = true))
            }
        }
    }

    fun undoLastTrash() {
        val items = lastTrashedUndoItems
        if (items.isEmpty()) return
        lastTrashedUndoItems = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            items.forEach { item ->
                if (fileOps.restoreFromTrash(item.trashPath, item.originalPath)) {
                    database.deleteTrashRow(item.id)
                }
            }
            refreshHomeLists()
            loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
        }
    }

    fun shareSelected() {
        val selected = _browseState.value.entries.filter { it.path in _browseState.value.selectedPaths }
        if (selected.isNotEmpty()) {
            runCatching { fileOps.shareEntries(selected) }
        }
    }

    fun shareEntry(entry: FileEntry) {
        runCatching { fileOps.shareEntries(listOf(entry)) }
    }

    fun copyPathToClipboard(path: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Path", path))
        _events.tryEmit(MainUiEvent.Snackbar("Copied path: $path"))
    }

    // Search
    fun openSearchFromBrowse() {
        val folderName = File(_browseState.value.currentPath).name.ifBlank { _browseState.value.currentPath }
        _searchState.update {
            it.copy(
                scope = SearchScope.CURRENT_WITH_SUBFOLDERS,
                currentFolderName = folderName,
                autoFocusOnEnter = true,
            )
        }
        executeSearch(_searchState.value.query, SearchScope.CURRENT_WITH_SUBFOLDERS)
    }

    fun updateSearchQuery(newQuery: String) {
        val folderName = File(_browseState.value.currentPath).name.ifBlank { _browseState.value.currentPath }
        _searchState.update { it.copy(query = newQuery, currentFolderName = folderName) }
        executeSearch(newQuery, _searchState.value.scope)
    }

    fun updateSearchScope(newScope: SearchScope) {
        val folderName = File(_browseState.value.currentPath).name.ifBlank { _browseState.value.currentPath }
        _searchState.update { it.copy(scope = newScope, currentFolderName = folderName) }
        executeSearch(_searchState.value.query, newScope)
    }

    fun toggleSearchFilterToken(token: String) {
        val current = _searchState.value.query
        val next = if (current.contains(token, ignoreCase = true)) {
            current.replace(Regex("(?i)\\b${Regex.escape(token)}\\b"), "")
                .replace(token, "", ignoreCase = true)
                .replace(Regex("\\s+"), " ")
                .trim()
        } else {
            "$token $current".trim()
        }
        updateSearchQuery(next)
    }

    fun openCategorySearch(category: FileCategory) {
        val token = when (category) {
            FileCategory.DOWNLOADS -> "Download\\"
            FileCategory.IMAGES -> "type:image"
            FileCategory.VIDEOS -> "type:video"
            FileCategory.AUDIO -> "type:audio"
            FileCategory.DOCUMENTS -> "type:doc"
            FileCategory.ARCHIVES -> "type:archive"
            FileCategory.APK -> "type:apk"
            FileCategory.FOLDERS -> "folder:"
            FileCategory.OTHER -> ""
        }
        updateSearchScope(SearchScope.ALL_DEVICE)
        updateSearchQuery(token)
    }

    fun openRecentFilesSearch() {
        updateSearchScope(SearchScope.ALL_DEVICE)
        updateSearchQuery("dm:7d")
    }

    private fun executeSearch(query: String, scope: SearchScope) {
        if (query.isBlank()) {
            _searchState.update { it.copy(results = emptyList()) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val parsed = SearchQueryParser.parse(query)
            val cacheKey = "${parsed.toCanonicalQuery()}|${scope.name}|${_browseState.value.currentPath}"
            val cached = cacheEngine.getSearch(cacheKey)
            if (cached != null) {
                _searchState.update { it.copy(results = cached) }
                return@launch
            }
            val found = database.searchEntries(
                parsed = parsed,
                scope = scope,
                currentFolderPath = _browseState.value.currentPath,
                boostFrequent = appPrefs.value.boostFrequentSearch,
                limit = 250,
            )
            cacheEngine.putSearch(cacheKey, found)
            if (appPrefs.value.saveSearchHistory && query.length >= 2) {
                database.addSearchHistory(query)
                _searchState.update { it.copy(history = database.getSearchHistory()) }
            }
            _searchState.update {
                it.copy(
                    results = found,
                    isIndexScanning = indexingEngine.progress.value.isScanning,
                )
            }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            database.clearSearchHistory()
            _searchState.update { it.copy(history = emptyList()) }
        }
    }

    // Trash & Settings & Updates
    fun restoreTrashItem(item: TrashEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            if (fileOps.restoreFromTrash(item.trashPath, item.originalPath)) {
                database.deleteTrashRow(item.id)
                refreshHomeLists()
                _events.tryEmit(MainUiEvent.Snackbar("Restored ${item.name}"))
            }
        }
    }

    fun deleteTrashForever(item: TrashEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            fileOps.permanentlyDelete(item.trashPath)
            database.deleteTrashRow(item.id)
            refreshHomeLists()
        }
    }

    fun checkUpdates() {
        if (checkUpdateJob?.isActive == true || isDownloadingUpdate) return
        checkUpdateJob = viewModelScope.launch {
            val channel = runCatching { prefsRepo.preferences.first().updateChannel }
                .getOrDefault(appPrefs.value.updateChannel)
            autoUpdater.checkForUpdate(channel, silent = false)
        }
    }

    fun setUpdateChannel(channel: UpdateChannel) {
        if (appPrefs.value.updateChannel == channel) return
        checkUpdateJob?.cancel()
        viewModelScope.launch {
            prefsRepo.setUpdateChannel(channel)
            autoUpdater.resetStatus()
            autoUpdater.checkForUpdate(channel, silent = false)
        }
    }

    fun downloadUpdate(available: UpdateStatus.UpdateAvailable) {
        if (isDownloadingUpdate) return
        isDownloadingUpdate = true
        orchestrator.submit(
            title = "Downloading ${available.release.versionName}",
            subtitle = available.release.apkName,
            group = TaskGroup.UPDATE_DOWNLOAD,
            priority = TaskPriority.USER_MUTATION,
        ) { ctx ->
            try {
                val result = autoUpdater.downloadAndVerify(available) { downloaded, total ->
                    val frac = if (total > 0) downloaded.toFloat() / total.toFloat() else 0f
                    ctx.updateProgress(frac, downloaded, total)
                }
                when (result) {
                    is UpdateStatus.ReadyToInstall -> {
                        _events.tryEmit(MainUiEvent.Snackbar("Update verified & ready to install"))
                    }
                    is UpdateStatus.Error -> {
                        _events.tryEmit(MainUiEvent.Snackbar(result.message))
                    }
                    else -> Unit
                }
            } finally {
                isDownloadingUpdate = false
            }
        }
    }

    fun installUpdateApk(apkFile: File) {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            autoUpdater.clearCachedUpdates()
            _events.tryEmit(MainUiEvent.Snackbar("Downloaded APK not found. Please download again."))
            return
        }
        if (!fileOps.canRequestPackageInstalls()) {
            pendingInstallApk = apkFile
            runCatching { fileOps.openInstallUnknownAppsSettings() }
                .onFailure {
                    _events.tryEmit(MainUiEvent.Snackbar("Enable 'Install unknown apps' in system settings"))
                }
            _events.tryEmit(MainUiEvent.Snackbar("Allow app installs from this source — installation will continue automatically"))
        } else {
            pendingInstallApk = null
            runCatching { fileOps.launchApkInstall(apkFile) }
                .onFailure { err ->
                    _events.tryEmit(MainUiEvent.Snackbar("Failed to launch installer: ${err.message}"))
                }
        }
    }

    fun clearUpdateCache() {
        pendingInstallApk = null
        autoUpdater.clearCachedUpdates()
    }

    fun openExternalUrl(url: String) {
        if (url.isBlank()) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
        }.onFailure {
            _events.tryEmit(MainUiEvent.Snackbar("Unable to open link"))
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch { prefsRepo.completeOnboarding() }
    }

    fun markFeatureDiscovered(feature: String) {
        viewModelScope.launch { prefsRepo.markFeatureDiscovered(feature) }
    }

    fun replayOnboarding() {
        viewModelScope.launch { prefsRepo.resetOnboardingAndDiscovery() }
    }

    fun wipeAllAppData() {
        viewModelScope.launch(Dispatchers.IO) {
            database.clearAllIndexData()
            cacheEngine.clearAll()
            fileOps.trashRootDir.deleteRecursively()
            prefsRepo.clearAll()
            refreshHomeLists()
            _events.tryEmit(MainUiEvent.Snackbar("All local app data cleared"))
        }
    }

    fun onTrimMemoryLevel(level: Int) {
        val critical = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        cacheEngine.trimForLowMemory(aggressive = critical)
        orchestrator.setResourcePressure(
            if (critical) ResourcePressure.LOW_MEMORY else ResourcePressure.NORMAL
        )
    }

    private fun sortEntries(entries: List<FileEntry>, spec: SortSpec): List<FileEntry> {
        val comparator = Comparator<FileEntry> { a, b ->
            if (spec.foldersFirst && a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            val cmp = when (spec.primary) {
                com.nexo.filemanager.core.model.SortField.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                com.nexo.filemanager.core.model.SortField.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                com.nexo.filemanager.core.model.SortField.MODIFIED -> a.modifiedAtMillis.compareTo(b.modifiedAtMillis)
                com.nexo.filemanager.core.model.SortField.TYPE -> a.extension.compareTo(b.extension, ignoreCase = true)
                com.nexo.filemanager.core.model.SortField.FREQUENCY -> a.openCount.compareTo(b.openCount)
            }
            if (spec.direction == com.nexo.filemanager.core.model.SortDirection.ASC) cmp else -cmp
        }
        return entries.sortedWith(comparator)
    }

    fun buildAllFilesAccessIntent(): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
        } else null
    }

    fun requestShizukuPermission() {
        val granted = shizukuManager.requestPermission()
        if (granted) {
            viewModelScope.launch {
                prefsRepo.setUseShizuku(true)
                val currentPath = _browseState.value.currentPath
                cacheEngine.invalidateDirectory(currentPath)
                loadDirectory(currentPath, forceDiskRefresh = true)
            }
        }
    }

    fun openShizukuApp() {
        shizukuManager.openShizukuApp()
    }

    fun setUseShizuku(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setUseShizuku(enabled)
            if (enabled) {
                shizukuManager.ensureServiceBoundAsync()
            } else {
                shizukuManager.unbindUserService()
            }
            val currentPath = _browseState.value.currentPath
            cacheEngine.invalidateDirectory(currentPath)
            loadDirectory(currentPath, forceDiskRefresh = true)
        }
    }

    fun setSourceDirectory(v: String) { viewModelScope.launch { prefsRepo.setSourceDirectory(v) } }
    fun setExternalStorageAction(v: String) { viewModelScope.launch { prefsRepo.setExternalStorageAction(v) } }
    fun setStorageOpenAction(v: String) { viewModelScope.launch { prefsRepo.setStorageOpenAction(v) } }
    fun setFileOpenAction(v: String) { viewModelScope.launch { prefsRepo.setFileOpenAction(v) } }
    fun setConfirmBeforeCancel(v: Boolean) { viewModelScope.launch { prefsRepo.setConfirmBeforeCancel(v) } }
    fun setConfirmBeforeOverwrite(v: Boolean) { viewModelScope.launch { prefsRepo.setConfirmBeforeOverwrite(v) } }
    fun setBackButtonBehavior(v: String) { viewModelScope.launch { prefsRepo.setBackButtonBehavior(v) } }
    fun setDeleteAfterCompression(v: Boolean) { viewModelScope.launch { prefsRepo.setDeleteAfterCompression(v) } }
    fun setInteractivePaste(v: Boolean) { viewModelScope.launch { prefsRepo.setInteractivePaste(v) } }
    fun setUseCustomArchiveDir(v: Boolean) { viewModelScope.launch { prefsRepo.setUseCustomArchiveDir(v) } }
    fun setArchiveDirectory(v: String) { viewModelScope.launch { prefsRepo.setArchiveDirectory(v) } }

    fun setToolbarColor(v: String) { viewModelScope.launch { prefsRepo.setToolbarColor(v) } }
    fun setFileIconTheme(v: String) { viewModelScope.launch { prefsRepo.setFileIconTheme(v) } }
    fun setFolderColor(v: String) { viewModelScope.launch { prefsRepo.setFolderColor(v) } }
    fun setShowFab(v: Boolean) { viewModelScope.launch { prefsRepo.setShowFab(v) } }
    fun setTransparentAddButtons(v: Boolean) { viewModelScope.launch { prefsRepo.setTransparentAddButtons(v) } }
    fun setListItemSize(v: String) { viewModelScope.launch { prefsRepo.setListItemSize(v) } }
    fun setFontSize(v: String) { viewModelScope.launch { prefsRepo.setFontSize(v) } }
    fun setBackgroundStyle(v: String) { viewModelScope.launch { prefsRepo.setBackgroundStyle(v) } }
    fun setEnableAnimations(v: Boolean) { viewModelScope.launch { prefsRepo.setEnableAnimations(v) } }
    fun setEnableFastScroll(v: Boolean) { viewModelScope.launch { prefsRepo.setEnableFastScroll(v) } }
    fun setShowFavoritesPanel(v: Boolean) { viewModelScope.launch { prefsRepo.setShowFavoritesPanel(v) } }

    fun setDefaultSortField(v: String) { viewModelScope.launch { prefsRepo.setDefaultSortField(v) } }
    fun setDefaultSortDirection(v: String) { viewModelScope.launch { prefsRepo.setDefaultSortDirection(v) } }
    fun setShowParentDirectory(v: Boolean) { viewModelScope.launch { prefsRepo.setShowParentDirectory(v) } }
    fun setShowHiddenFiles(v: Boolean) {
        viewModelScope.launch {
            prefsRepo.setShowHiddenFiles(v)
            val currentPath = _browseState.value.currentPath
            cacheEngine.invalidateDirectory(currentPath)
            loadDirectory(currentPath, forceDiskRefresh = true)
        }
    }
    fun setDefaultViewMode(v: String) { viewModelScope.launch { prefsRepo.setDefaultViewMode(v) } }
    fun setShowFileSize(v: Boolean) { viewModelScope.launch { prefsRepo.setShowFileSize(v) } }
    fun setShowFileDate(v: Boolean) { viewModelScope.launch { prefsRepo.setShowFileDate(v) } }
    fun setShowThumbnails(v: Boolean) { viewModelScope.launch { prefsRepo.setShowThumbnails(v) } }
    fun setPdfThumbnails(v: Boolean) { viewModelScope.launch { prefsRepo.setPdfThumbnails(v) } }
    fun setVideoThumbnails(v: Boolean) { viewModelScope.launch { prefsRepo.setVideoThumbnails(v) } }
    fun setMusicArtwork(v: Boolean) { viewModelScope.launch { prefsRepo.setMusicArtwork(v) } }
    fun setApkIcons(v: Boolean) { viewModelScope.launch { prefsRepo.setApkIcons(v) } }

    fun setOpenFilesDirectlyFromArchive(v: Boolean) { viewModelScope.launch { prefsRepo.setOpenFilesDirectlyFromArchive(v) } }
    fun setSevenZipCompressionLevel(v: Int) { viewModelScope.launch { prefsRepo.setSevenZipCompressionLevel(v) } }
    fun setZipCompressionLevel(v: Int) { viewModelScope.launch { prefsRepo.setZipCompressionLevel(v) } }
    fun setForceAllCompressionLevels(v: Boolean) { viewModelScope.launch { prefsRepo.setForceAllCompressionLevels(v) } }
    fun setDefaultCharacterEncoding(v: String) { viewModelScope.launch { prefsRepo.setDefaultCharacterEncoding(v) } }
    fun setCompressionParallelism(v: Int) { viewModelScope.launch { prefsRepo.setCompressionParallelism(v) } }
    fun setSevenZipMethod(v: String) { viewModelScope.launch { prefsRepo.setSevenZipMethod(v) } }
    fun setSolidCompression(v: Boolean) { viewModelScope.launch { prefsRepo.setSolidCompression(v) } }
    fun setCombinePipelineOperations(v: Boolean) { viewModelScope.launch { prefsRepo.setCombinePipelineOperations(v) } }

    override fun onCleared() {
        super.onCleared()
        shizukuManager.release()
        indexingEngine.stopWatching()
        database.close()
    }
}
