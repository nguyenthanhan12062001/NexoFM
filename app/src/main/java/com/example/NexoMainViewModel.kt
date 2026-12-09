package com.example

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import com.nexo.filemanager.designsystem.R as DesignR
import androidx.lifecycle.viewModelScope
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.example.prefs.NexoAppPreferences
import com.example.prefs.NexoPreferencesRepository
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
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
import com.nexo.filemanager.feature.browse.ConflictPromptUi
import com.nexo.filemanager.feature.home.HomeUiState
import com.nexo.filemanager.feature.search.SearchUiState
import com.nexo.filemanager.feature.settings.SettingsUiState
import com.nexo.filemanager.fileaccess.ArchiveManager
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
import com.nexo.filemanager.orchestrator.FileErrorResolution
import com.nexo.filemanager.orchestrator.ResourcePressure
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import com.nexo.filemanager.orchestrator.TaskRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
import java.util.Locale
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

    private fun localizedContext(languageTag: String = appPrefs.value.languageTag): Context {
        if (languageTag.isBlank()) return context
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.forLanguageTag(languageTag))
        return context.createConfigurationContext(config)
    }

    private fun str(@StringRes resId: Int, vararg args: Any): String {
        val resCtx = localizedContext()
        return if (args.isEmpty()) resCtx.getString(resId) else resCtx.getString(resId, *args)
    }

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
    val archiveManager = ArchiveManager(context)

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
        _pinned,
    ) { values ->
        val browse = values[0] as BrowseUiState
        val shizuku = values[1] as ShizukuStatusSnapshot
        @Suppress("UNCHECKED_CAST")
        val vols = values[2] as List<StorageVolumeInfo>
        val clip = values[3] as ClipboardPayload?
        val prefs = values[4] as NexoAppPreferences
        @Suppress("UNCHECKED_CAST")
        val pinned = values[5] as List<Pair<String, String>>

        browse.copy(
            volumes = vols,
            showHidden = browse.showHidden,
            isRestrictedScopedFolder = ShizukuPathPolicy.isRestrictedScopedPath(browse.currentPath),
            shizukuStatus = shizuku,
            clipboard = clip?.let {
                BrowseClipboardUi(
                    count = it.paths.size,
                    isMove = it.isMove,
                    sourceDir = it.sourceDir,
                )
            },
            showFab = prefs.showFab,
            transparentAddButtons = prefs.transparentAddButtons,
            listItemSize = prefs.listItemSize,
            fontSize = prefs.fontSize,
            enableFastScroll = prefs.enableFastScroll,
            showFavoritesPanel = prefs.showFavoritesPanel,
            showParentDirectory = prefs.showParentDirectory,
            showFileSize = prefs.showFileSize,
            showFileDate = prefs.showFileDate,
            showFileTime = prefs.showFileTime,
            showThumbnails = prefs.showThumbnails,
            pdfThumbnails = prefs.pdfThumbnails,
            videoThumbnails = prefs.videoThumbnails,
            musicArtwork = prefs.musicArtwork,
            apkIcons = prefs.apkIcons,
            openFilesDirectlyFromArchive = prefs.openFilesDirectlyFromArchive,
            archiveDirectory = prefs.archiveDirectory,
            useCustomArchiveDir = prefs.useCustomArchiveDir,
            confirmBeforeOverwrite = prefs.confirmBeforeOverwrite,
            interactivePaste = prefs.interactivePaste,
            backButtonBehavior = prefs.backButtonBehavior,
            pinnedFolders = pinned,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BrowseUiState())

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    val tasksState: StateFlow<List<TaskRecord>> = orchestrator.tasks

    private var lastTrashedUndoItems: List<TrashEntry> = emptyList()
    private var pendingInstallApk: File? = null
    private var hasAutoCheckedUpdates: Boolean = false
    private var checkUpdateJob: Job? = null
    private var loadDirectoryJob: Job? = null
    private var isDownloadingUpdate: Boolean = false
    private var pendingConflictDeferred: CompletableDeferred<Pair<FileErrorResolution, Boolean>>? = null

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
            val locCtx = localizedContext(prefs.languageTag)
            val channelLabel = when (upd.channel) {
                UpdateChannel.STABLE -> locCtx.getString(DesignR.string.opt_channel_stable)
                UpdateChannel.BETA -> locCtx.getString(DesignR.string.opt_channel_beta)
            }
            locCtx.getString(DesignR.string.home_update_banner, upd.release.versionName, channelLabel)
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
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_shizuku_granted)))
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

    fun startBackgroundIndex(rebuild: Boolean, volumes: List<StorageVolumeInfo> = _volumes.value) {
        val targetVolumes = if (volumes.isNotEmpty()) volumes else _volumes.value
        val title = if (rebuild) {
            str(DesignR.string.task_rebuilding_index)
        } else {
            str(DesignR.string.task_indexing_storage)
        }
        indexingEngine.startBackgroundIndex(targetVolumes, rebuild = rebuild, taskTitle = title)
    }

    fun refreshActiveDirectory() {
        loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
    }

    fun refreshEnvironmentAndIndex(forceActiveDirRefresh: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            _hasPermission.value = storageRegistry.hasStoragePermission()
            shizukuManager.refreshState()
            if (shizukuManager.state.value.isGranted && appPrefs.value.useShizuku) {
                shizukuManager.ensureServiceBoundAsync()
            }
            val vols = storageRegistry.discoverVolumes()
            _volumes.value = vols

            val primaryRoot = vols.firstOrNull()?.rootPath ?: "/storage/emulated/0"
            val preferredSource = appPrefs.value.sourceDirectory
            val effectiveStart = if (preferredSource.isNotBlank() && File(preferredSource).exists()) {
                preferredSource
            } else {
                primaryRoot
            }
            if (_browseState.value.currentPath == "/storage/emulated/0" && effectiveStart != "/storage/emulated/0") {
                _browseState.update { it.copy(currentPath = effectiveStart) }
            }

            runCatching { indexingEngine.refreshProgressFromDb() }
            runCatching { refreshHomeLists() }
            loadDirectory(_browseState.value.currentPath, forceDiskRefresh = forceActiveDirRefresh)

            if (_hasPermission.value && indexingEngine.progress.value.indexedCount == 0L && !indexingEngine.progress.value.isScanning) {
                startBackgroundIndex(rebuild = false, volumes = vols)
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
        refreshEnvironmentAndIndex(forceActiveDirRefresh = true)
        val pending = pendingInstallApk ?: return
        if (fileOps.canRequestPackageInstalls()) {
            pendingInstallApk = null
            if (pending.exists() && pending.length() > 0L) {
                runCatching { fileOps.launchApkInstall(pending) }
                    .onFailure {
                        _events.tryEmit(
                            MainUiEvent.Snackbar(
                                str(DesignR.string.msg_installer_open_error, it.message.orEmpty())
                            )
                        )
                    }
            }
        }
    }

    private suspend fun refreshHomeLists() {
        runCatching { _pinned.value = database.getPinnedFolders() }
        runCatching { _frequent.value = database.queryFrequentFiles(10) }
        runCatching { _recent.value = database.queryRecentFiles(15) }
        runCatching { _trash.value = database.getTrashEntries() }
        runCatching { _searchState.update { it.copy(history = database.getSearchHistory()) } }
    }

    fun loadDirectory(path: String, forceDiskRefresh: Boolean = false) {
        loadDirectoryJob?.cancel()
        loadDirectoryJob = viewModelScope.launch {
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
            val folderPref = runCatching { database.getFolderPreference(path) }.getOrNull() ?: FolderPreference(
                path = path,
                viewMode = defaultViewMode,
                sortSpec = SortSpec(primary = defaultSortField, direction = defaultSortDirection),
                showHidden = prefsSnapshot.showHiddenFiles,
            )
            val cacheKey = "$path|${folderPref.sortSpec.primary}|${folderPref.sortSpec.direction}|${folderPref.showHidden}"
            val pinnedList = runCatching { database.getPinnedFolders().any { it.first == path } }.getOrDefault(false)

            // Always watch active directory regardless of cache hits
            indexingEngine.watchActiveDirectory(path) {
                loadDirectory(path, forceDiskRefresh = true)
            }

            // 1. Instant cache / DB index read (< 50ms), never aborting live disk reconciliation
            val memCached = if (!forceDiskRefresh) cacheEngine.getDirectory(cacheKey) else null
            if (memCached != null) {
                _browseState.update {
                    it.copy(
                        currentPath = path,
                        entries = memCached,
                        viewMode = folderPref.viewMode,
                        sortSpec = folderPref.sortSpec,
                        showHidden = folderPref.showHidden,
                        isLoading = false,
                        isRefreshing = false,
                        isCachedData = true,
                        isPinned = pinnedList,
                        errorMessage = null,
                        selectedPaths = if (it.currentPath == path) it.selectedPaths else emptySet(),
                    )
                }
            } else {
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
                        selectedPaths = if (it.currentPath == path) it.selectedPaths else emptySet(),
                    )
                }

                if (!forceDiskRefresh) {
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
                        _browseState.update {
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

            // 2. Always reconcile with live filesystem via UI-critical orchestrator gate
            val liveResult = orchestrator.runUiCritical(coalesceKey = "dir_$path") {
                val volumeId = _volumes.value.firstOrNull { path.startsWith(it.rootPath) }?.id ?: "internal"
                val raw = gateway.listDirectory(path, volumeId, folderPref.showHidden)
                val sorted = sortEntries(raw, folderPref.sortSpec)
                cacheEngine.putDirectory(cacheKey, sorted)
                sorted
            }

            liveResult.onSuccess { sorted ->
                val changed = _browseState.value.entries != sorted
                _browseState.update {
                    if (it.currentPath != path) {
                        it
                    } else {
                        val validPaths = sorted.mapTo(HashSet(sorted.size * 2 + 1)) { entry -> entry.path }
                        it.copy(
                            entries = sorted,
                            isLoading = false,
                            isRefreshing = false,
                            isCachedData = false,
                            errorMessage = null,
                            selectedPaths = if (it.selectedPaths.isEmpty()) emptySet()
                            else it.selectedPaths.filterTo(HashSet()) { p -> p in validPaths },
                        )
                    }
                }
                if (changed) {
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching { database.replaceDirectoryEntries(path, sorted) }
                        refreshHomeLists()
                    }
                }
            }.onFailure { err ->
                _browseState.update {
                    if (it.currentPath != path) {
                        it
                    } else {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = if (it.entries.isEmpty()) (err.message ?: str(DesignR.string.msg_access_error)) else null,
                        )
                    }
                }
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

            val openAction = appPrefs.value.fileOpenAction
            if (openAction != "System" &&
                (entry.category == FileCategory.IMAGES || FileClassifier.isTextPreviewable(entry.extension))
            ) {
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
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_no_app_to_open, entry.name)))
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
                MainUiEvent.Snackbar(
                    if (pinned) str(DesignR.string.msg_pinned_folder, label)
                    else str(DesignR.string.msg_unpinned_folder, label)
                )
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
                _events.tryEmit(MainUiEvent.Snackbar(it.message ?: str(DesignR.string.msg_create_folder_failed)))
            }
        }
    }

    fun renameEntry(entry: FileEntry, newName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            fileOps.rename(entry.path, newName).onSuccess {
                runCatching { database.deleteEntriesByPaths(listOf(entry.path)) }
                cacheEngine.invalidateDirectory(entry.parentPath)
                clearSelection()
                loadDirectory(entry.parentPath, forceDiskRefresh = true)
            }.onFailure {
                _events.tryEmit(MainUiEvent.Snackbar(it.message ?: str(DesignR.string.msg_rename_failed)))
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

    fun resolveFileConflict(resolution: FileErrorResolution, applyToAll: Boolean) {
        _browseState.update { it.copy(activeConflict = null) }
        pendingConflictDeferred?.complete(resolution to applyToAll)
        pendingConflictDeferred = null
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
            title = if (move) str(DesignR.string.task_moving_items, sources.size) else str(DesignR.string.task_copying_items, sources.size),
            subtitle = destinationDir,
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = sources.size.toLong(),
        ) { ctx ->
            var applyAllResolution: FileErrorResolution? = null
            val outcome = fileOps.copyOrMove(
                sources = sources,
                destinationDir = destinationDir,
                move = move,
                verifyAfterCopy = appPrefs.value.verifyAfterCopy,
                onProgress = { done, total, currentName ->
                    val frac = if (total > 0) done.toFloat() / total.toFloat() else 0f
                    ctx.updateProgress(frac, done.toLong(), total.toLong(), currentName)
                },
                onConflictOrError = { conflictPath, _ ->
                    ctx.checkPauseOrCancel()
                    if (!appPrefs.value.confirmBeforeOverwrite) {
                        FileErrorResolution.KEEP_BOTH
                    } else {
                        val cached = applyAllResolution
                        if (cached != null) {
                            cached
                        } else {
                            val deferred = CompletableDeferred<Pair<FileErrorResolution, Boolean>>()
                            pendingConflictDeferred = deferred
                            _browseState.update {
                                it.copy(activeConflict = ConflictPromptUi(conflictPath, File(conflictPath).name))
                            }
                            val (choice, applyAll) = try {
                                deferred.await()
                            } finally {
                                _browseState.update { it.copy(activeConflict = null) }
                                if (pendingConflictDeferred === deferred) pendingConflictDeferred = null
                            }
                            if (applyAll) applyAllResolution = choice
                            choice
                        }
                    }
                },
            )
            if (move && outcome.succeededPaths.isNotEmpty()) {
                runCatching { database.deleteEntriesByPaths(outcome.succeededPaths) }
            }
            cacheEngine.invalidateDirectory(sourceParent)
            cacheEngine.invalidateDirectory(destinationDir)
            refreshHomeLists()
            loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
            if (outcome.failedErrors.isNotEmpty()) {
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_items_failed, outcome.failedErrors.size)))
            } else {
                _events.tryEmit(
                    MainUiEvent.Snackbar(
                        if (move) str(DesignR.string.msg_moved_items, outcome.succeededPaths.size)
                        else str(DesignR.string.msg_copied_items, outcome.succeededPaths.size)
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
            val outcome = fileOps.moveToTrash(paths)
            for ((orig, trashPath) in outcome.trashedPairs) {
                val meta = entriesMap[orig]
                runCatching {
                    database.insertTrashEntry(
                        originalPath = orig,
                        trashPath = trashPath,
                        name = meta?.name ?: orig.substringAfterLast('/'),
                        size = meta?.sizeBytes ?: 0L,
                        isDir = meta?.isDirectory ?: false,
                    )
                }
            }
            if (outcome.allSucceededPaths.isNotEmpty()) {
                runCatching { database.deleteEntriesByPaths(outcome.allSucceededPaths) }
            }
            val latestTrash = runCatching { database.getTrashEntries() }.getOrElse { _trash.value }
            lastTrashedUndoItems = if (outcome.trashedPairs.isNotEmpty()) {
                latestTrash.take(outcome.trashedPairs.size)
            } else {
                emptyList()
            }
            _trash.value = latestTrash
            refreshHomeLists()
            cacheEngine.invalidateDirectory(parentDir)
            val activeDir = _browseState.value.currentPath
            if (activeDir != parentDir) {
                cacheEngine.invalidateDirectory(activeDir)
            }
            loadDirectory(activeDir, forceDiskRefresh = true)

            when {
                outcome.trashedPairs.isNotEmpty() && outcome.failedErrors.isEmpty() -> {
                    _events.tryEmit(
                        MainUiEvent.Snackbar(
                            str(DesignR.string.msg_moved_to_trash, outcome.trashedPairs.size),
                            withUndoTrash = true,
                        )
                    )
                }
                outcome.totalSucceededCount > 0 && outcome.failedErrors.isEmpty() -> {
                    _events.tryEmit(
                        MainUiEvent.Snackbar(
                            str(DesignR.string.msg_deleted_items, outcome.totalSucceededCount),
                            withUndoTrash = false,
                        )
                    )
                }
                outcome.totalSucceededCount > 0 && outcome.failedErrors.isNotEmpty() -> {
                    _events.tryEmit(
                        MainUiEvent.Snackbar(
                            str(DesignR.string.msg_items_failed, outcome.failedErrors.size),
                            withUndoTrash = outcome.trashedPairs.isNotEmpty(),
                        )
                    )
                }
                outcome.failedErrors.isNotEmpty() -> {
                    val firstErr = outcome.failedErrors.values.firstOrNull().orEmpty()
                    _events.tryEmit(
                        MainUiEvent.Snackbar(
                            str(DesignR.string.msg_delete_failed, firstErr),
                            withUndoTrash = false,
                        )
                    )
                }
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
                    runCatching { database.deleteTrashRow(item.id) }
                    File(item.originalPath).parent?.let { cacheEngine.invalidateDirectory(it) }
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
        _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_copied_path, path)))
    }

    // Archive Operations
    fun compressSelected(name: String, format: String, destDir: String) {
        val selected = _browseState.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        clearSelection()
        val archiveExt = if (format.lowercase().contains("7z")) ".7z" else ".zip"
        val cleanName = if (name.endsWith(archiveExt, ignoreCase = true)) name else "$name$archiveExt"
        val targetArchiveFile = File(destDir, cleanName)

        orchestrator.submit(
            title = str(DesignR.string.task_compressing, cleanName),
            subtitle = destDir,
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = selected.size.toLong(),
        ) { ctx ->
            val level = if (archiveExt == ".7z") {
                appPrefs.value.sevenZipCompressionLevel
            } else {
                appPrefs.value.zipCompressionLevel
            }
            try {
                archiveManager.compressFiles(
                    sources = selected,
                    destArchivePath = targetArchiveFile.absolutePath,
                    compressionLevel = level,
                    deleteAfterCompression = appPrefs.value.deleteAfterCompression,
                    onProgress = { bytesWritten, totalBytes, currentEntry, bytesPerSec ->
                        val frac = if (totalBytes > 0L) (bytesWritten.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                        ctx.updateProgress(frac, bytesWritten, totalBytes, currentEntry, bytesPerSec)
                    },
                    checkCancel = { ctx.checkPauseOrCancel() },
                )
                if (appPrefs.value.deleteAfterCompression) {
                    runCatching { database.deleteEntriesByPaths(selected) }
                }
                cacheEngine.invalidateDirectory(destDir)
                cacheEngine.invalidateDirectory(_browseState.value.currentPath)
                refreshHomeLists()
                loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_compress_done, cleanName)))
            } catch (ce: CancellationException) {
                cacheEngine.invalidateDirectory(destDir)
                loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_compress_cancelled)))
                throw ce
            } catch (t: Throwable) {
                _events.tryEmit(MainUiEvent.Snackbar(t.message ?: str(DesignR.string.msg_compress_failed)))
                throw t
            }
        }
    }

    fun extractArchive(archivePath: String, destDir: String) {
        val archiveFile = File(archivePath)
        orchestrator.submit(
            title = str(DesignR.string.task_extracting, archiveFile.name),
            subtitle = destDir,
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = 100L,
        ) { ctx ->
            try {
                archiveManager.extractArchive(
                    archivePath = archivePath,
                    destDirPath = destDir,
                    onProgress = { bytesExtracted, totalBytes, currentEntry, bytesPerSec ->
                        val frac = if (totalBytes > 0L) (bytesExtracted.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                        ctx.updateProgress(frac, bytesExtracted, totalBytes, currentEntry, bytesPerSec)
                    },
                    checkCancel = { ctx.checkPauseOrCancel() },
                )
                cacheEngine.invalidateDirectory(destDir)
                refreshHomeLists()
                loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_extract_done, archiveFile.name)))
            } catch (ce: CancellationException) {
                cacheEngine.invalidateDirectory(destDir)
                loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_extract_cancelled)))
                throw ce
            } catch (t: Throwable) {
                _events.tryEmit(MainUiEvent.Snackbar(t.message ?: str(DesignR.string.msg_extract_failed)))
                throw t
            }
        }
    }

    fun browseArchiveContents(entry: FileEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            _browseState.update { it.copy(isLoadingArchive = true, activeArchiveForViewing = entry.path to emptyList()) }
            val entries = archiveManager.listArchiveEntries(entry.path)
            _browseState.update {
                it.copy(
                    activeArchiveForViewing = entry.path to entries,
                    isLoadingArchive = false,
                )
            }
        }
    }

    fun openArchiveEntry(archivePath: String, entry: ArchiveEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            val extracted = archiveManager.extractSingleEntry(
                archivePath = archivePath,
                entryPath = entry.path,
            )
            if (extracted != null && extracted.exists()) {
                val ext = FileClassifier.extractExtension(extracted.name, extracted.isDirectory)
                val (category, mimeType) = FileClassifier.classifyAndMimeNormalized(ext, extracted.isDirectory)
                val fakeEntry = FileEntry(
                    volumeId = "cache",
                    parentPath = extracted.parent ?: "",
                    name = extracted.name,
                    path = extracted.absolutePath,
                    extension = ext,
                    sizeBytes = extracted.length(),
                    modifiedAtMillis = extracted.lastModified(),
                    isDirectory = extracted.isDirectory,
                    isHidden = false,
                    category = category,
                    mimeType = mimeType,
                )
                openEntry(fakeEntry)
            } else {
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_archive_open_failed)))
            }
        }
    }

    fun extractAllFromArchive(archivePath: String) {
        val destDir = _browseState.value.currentPath
        dismissArchiveViewer()
        extractArchive(archivePath, destDir)
    }

    fun dismissArchiveViewer() {
        _browseState.update { it.copy(activeArchiveForViewing = null) }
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
                runCatching { database.deleteTrashRow(item.id) }
                File(item.originalPath).parent?.let { cacheEngine.invalidateDirectory(it) }
                refreshHomeLists()
                loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_restored_item, item.name)))
            }
        }
    }

    fun deleteTrashForever(item: TrashEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            fileOps.permanentlyDelete(item.trashPath)
            runCatching { database.deleteTrashRow(item.id) }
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
            title = str(DesignR.string.task_downloading_update, available.release.versionName),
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
                        _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_update_ready)))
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
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_apk_not_found)))
            return
        }
        if (!fileOps.canRequestPackageInstalls()) {
            pendingInstallApk = apkFile
            runCatching { fileOps.openInstallUnknownAppsSettings() }
                .onFailure {
                    _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_enable_unknown_apps)))
                }
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_allow_install_source)))
        } else {
            pendingInstallApk = null
            runCatching { fileOps.launchApkInstall(apkFile) }
                .onFailure { err ->
                    _events.tryEmit(
                        MainUiEvent.Snackbar(
                            str(DesignR.string.msg_installer_launch_failed, err.message.orEmpty())
                        )
                    )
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
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_unable_open_link)))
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
            runCatching { database.clearAllIndexData() }
            cacheEngine.clearAll()
            fileOps.trashRootDir.deleteRecursively()
            fileOps.externalTrashRootDir?.deleteRecursively()
            prefsRepo.clearAll()
            refreshHomeLists()
            loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_all_data_cleared)))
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
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.setShowHiddenFiles(v)
            val state = _browseState.value
            database.saveFolderPreference(
                FolderPreference(state.currentPath, state.viewMode, state.sortSpec, v)
            )
            _browseState.update { it.copy(showHidden = v) }
            cacheEngine.invalidateDirectory(state.currentPath)
            loadDirectory(state.currentPath, forceDiskRefresh = true)
        }
    }
    fun setDefaultViewMode(v: String) {
        viewModelScope.launch {
            prefsRepo.setDefaultViewMode(v)
            val mode = runCatching { ViewMode.valueOf(v) }.getOrNull()
            if (mode != null) {
                _browseState.update { it.copy(viewMode = mode) }
            }
        }
    }
    fun setShowFileSize(v: Boolean) { viewModelScope.launch { prefsRepo.setShowFileSize(v) } }
    fun setShowFileDate(v: Boolean) { viewModelScope.launch { prefsRepo.setShowFileDate(v) } }
    fun setShowFileTime(v: Boolean) { viewModelScope.launch { prefsRepo.setShowFileTime(v) } }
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
