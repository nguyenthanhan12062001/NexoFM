package com.nexo.filemanager.app

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.AndroidViewModel
import com.nexo.filemanager.designsystem.R as DesignR
import androidx.lifecycle.viewModelScope
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.nexo.filemanager.app.coordinators.ArchiveOperationsCoordinator
import com.nexo.filemanager.app.coordinators.CleanupAndJournalCoordinator
import com.nexo.filemanager.app.coordinators.DiagnosticsAndBenchmarkCoordinator
import com.nexo.filemanager.app.coordinators.VaultSecurityCoordinator
import com.nexo.filemanager.app.dev.DeveloperConsoleCoordinator
import com.nexo.filemanager.app.di.NexoAppContainer
import com.nexo.filemanager.app.plugins.BuiltInPluginCatalog
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.app.prefs.NexoSecurityManager
import com.nexo.filemanager.app.runtime.NexoRuntimeManager
import coil.imageLoader
import com.nexo.filemanager.core.archive.ArchiveTreeIndexer
import com.nexo.filemanager.core.cleanup.CleanupUiState
import com.nexo.filemanager.core.diagnostics.DiagnosticsBenchmarkUiState
import com.nexo.filemanager.core.diagnostics.OpenSourceLicenseItem
import com.nexo.filemanager.core.features.NexoFeatureFlagCatalog
import com.nexo.filemanager.core.flow.sampleWithTrailing
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.format.NaturalOrderComparator
import com.nexo.filemanager.core.fs.FileRef
import com.nexo.filemanager.core.journal.FileOpJournalRecord
import com.nexo.filemanager.core.journal.JournalOpItem
import com.nexo.filemanager.core.journal.JournalOpType
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.AudioMiniPlayerState
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.BrowseTabUi
import com.nexo.filemanager.core.model.DeepFileProperties
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderDiffItem
import com.nexo.filemanager.core.model.FolderDiffSnapshot
import com.nexo.filemanager.core.model.FolderDiffStatus
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.HomeCategorySummary
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.InstalledAppEntry
import com.nexo.filemanager.core.model.LanConnectionConfig
import com.nexo.filemanager.core.model.LanFileEntry
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.model.NexoStorageCategory
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.SortDirection
import com.nexo.filemanager.core.model.SortField
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageAnalysisSnapshot
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.core.model.WifiShareStatus
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.PluginRecord
import com.nexo.filemanager.core.plugin.PluginRegistry
import com.nexo.filemanager.core.search.NaturalLanguageSearchParser
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.core.webserver.WebAuthCredentialCodec
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebRequestLogEntry
import com.nexo.filemanager.core.webserver.WebServerRuntimeStatus
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.feature.browse.ArchiveViewerUiState
import com.nexo.filemanager.feature.browse.BrowseClipboardUi
import com.nexo.filemanager.feature.browse.BrowseDisplayPrefs
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.feature.browse.BrowseOverlayState
import com.nexo.filemanager.feature.browse.BrowseSelectionState
import com.nexo.filemanager.feature.browse.ConflictPromptUi
import com.nexo.filemanager.feature.browse.ShelfUiState
import com.nexo.filemanager.feature.home.HomeUiState
import com.nexo.filemanager.feature.home.LanBrowserUiState
import com.nexo.filemanager.feature.search.SearchUiState
import com.nexo.filemanager.feature.settings.SettingsUiState
import com.nexo.filemanager.fileaccess.ArchiveIsolationClient
import com.nexo.filemanager.fileaccess.CacheBudgetManager
import com.nexo.filemanager.fileaccess.CleanupScanner
import com.nexo.filemanager.fileaccess.AppInventoryManager
import com.nexo.filemanager.fileaccess.ArchiveManager
import com.nexo.filemanager.fileaccess.FileAccessGateway
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import com.nexo.filemanager.fileaccess.GitHubAutoUpdater
import com.nexo.filemanager.fileaccess.KeyStoreInspector
import com.nexo.filemanager.fileaccess.LanNetworkManager
import com.nexo.filemanager.fileaccess.PowerFileTools
import com.nexo.filemanager.fileaccess.ShizukuManager
import com.nexo.filemanager.fileaccess.ShizukuPathPolicy
import com.nexo.filemanager.fileaccess.StorageSourceRegistry
import com.nexo.filemanager.fileaccess.WebServerEngine
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.FileOpJournalStore
import com.nexo.filemanager.index.IndexingEngine
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.index.StorageAnalyzerEngine
import com.nexo.filemanager.nativecore.NativeCore
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.FileErrorResolution
import com.nexo.filemanager.orchestrator.ManagedRuntimeRecord
import com.nexo.filemanager.orchestrator.ResourcePressure
import com.nexo.filemanager.orchestrator.RuntimeRegistry
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import com.nexo.filemanager.orchestrator.TaskRecord
import com.nexo.filemanager.orchestrator.TaskStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

sealed interface MainUiEvent {
    data class Snackbar(
        val message: String,
        val withUndoTrash: Boolean = false,
        val undoJournalRecordId: Long? = null,
        val fileActionPath: String? = null,
    ) : MainUiEvent
    data object NavigateToBrowse : MainUiEvent
    data object NavigateToDeveloperConsole : MainUiEvent
}

private data class ClipboardPayload(
    val paths: List<String>,
    val isMove: Boolean,
    val sourceDir: String,
)

data class NxVaultPromptUi(
    val entry: FileEntry,
    val isEncrypt: Boolean,
)

private data class CachedLanListing(
    val entries: List<LanFileEntry>,
    val cachedAtMillis: Long,
)

class NexoMainViewModel(
    application: Application,
    val container: NexoAppContainer,
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        container = (application as? NexoApplication)?.container ?: NexoAppContainer(application),
    )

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

    val prefsRepo = container.prefsRepo
    val orchestrator = container.orchestrator
    val storageRegistry = container.storageRegistry
    val shizukuManager = container.shizukuManager
    val gateway = FileAccessGateway(
        context = context,
        shizukuManager = shizukuManager,
        isShizukuEnabled = { appPrefs.value.useShizuku },
    )
    val fileOps = FileOperationsExecutor(
        context = context,
        shizukuManager = shizukuManager,
        isShizukuEnabled = { appPrefs.value.useShizuku },
        volumeRootsProvider = { _volumes.value.map { it.rootPath } },
    )
    val cacheBudgetManager = container.cacheBudgetManager
    val cacheEngine = container.cacheEngine
    val archiveManager = container.archiveManager
    val storageAnalyzer = container.storageAnalyzer
    val powerTools = PowerFileTools(
        context = context,
        shizukuManager = shizukuManager,
        isShizukuEnabled = { appPrefs.value.useShizuku },
        fileOps = fileOps,
    )
    val appInventory = container.appInventory
    val lanManager = container.lanManager

    val database = container.database

    val developerConsoleCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        DeveloperConsoleCoordinator(
            context = context,
            scope = viewModelScope,
            prefsRepo = prefsRepo,
            shizukuManager = shizukuManager,
            database = database,
            currentBrowsePath = { currentBrowsePath() },
            localizedString = { resId, args -> str(resId, *args) },
            onSnackbar = { msg -> _events.tryEmit(MainUiEvent.Snackbar(msg)) },
            onOpenConsoleEvent = { _events.tryEmit(MainUiEvent.NavigateToDeveloperConsole) },
            onFileSavedSnackbar = { msg, path ->
                _events.tryEmit(MainUiEvent.Snackbar(message = msg, fileActionPath = path))
            },
        )
    }

    val developerConsoleState get() = developerConsoleCoordinator.state
    val developerConsoleCallbacks by lazy(LazyThreadSafetyMode.NONE) {
        developerConsoleCoordinator.buildCallbacks()
    }

    val journalStore = container.journalStore
    val cleanupScanner = CleanupScanner(fileOps = fileOps)
    val archiveIsolationClient = ArchiveIsolationClient(
        context = context,
        fallbackManager = archiveManager,
        isIsolationEnabled = { isFlagEnabled(NexoFeatureFlagCatalog.FLAG_ISOLATED_ARCHIVE_PROCESS) },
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

    private val startupSnapshot = prefsRepo.readStartupSnapshot()

    private val _appPrefs = MutableStateFlow(startupSnapshot.preferences)
    val appPrefs: StateFlow<NexoAppPreferences> = _appPrefs.asStateFlow()

    private val _isPrefsReady = MutableStateFlow(
        startupSnapshot.isCachePrimed && !startupSnapshot.preferences.appLockEnabled
    )
    val isPrefsReady: StateFlow<Boolean> = _isPrefsReady.asStateFlow()

    private val _volumes = MutableStateFlow<List<StorageVolumeInfo>>(emptyList())
    private val _pinned = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    private val _frequent = MutableStateFlow<List<FileEntry>>(emptyList())
    private val _recent = MutableStateFlow<List<FileEntry>>(emptyList())
    private val _trash = MutableStateFlow<List<TrashEntry>>(emptyList())
    private val _hasPermission = MutableStateFlow(storageRegistry.hasStoragePermission())
    val hasStoragePermission: StateFlow<Boolean> = _hasPermission.asStateFlow()
    private val _clipboard = MutableStateFlow<ClipboardPayload?>(null)
    private val _analyzerSnapshot = MutableStateFlow(StorageAnalysisSnapshot())
    val analyzerSnapshot: StateFlow<StorageAnalysisSnapshot> = _analyzerSnapshot.asStateFlow()
    private val _homeCategorySummary = MutableStateFlow(HomeCategorySummary())
    private val _audioMiniState = MutableStateFlow(AudioMiniPlayerState())
    val audioMiniState: StateFlow<AudioMiniPlayerState> = _audioMiniState.asStateFlow()

    val sampledIndexProgress: StateFlow<IndexProgress> = indexingEngine.progress
        .sampleWithTrailing(250L)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), indexingEngine.progress.value)

    private val _storageBreakdown = MutableStateFlow(NexoStorageBreakdown(isLoading = true))
    val storageBreakdown: StateFlow<NexoStorageBreakdown> = _storageBreakdown.asStateFlow()

    val wifiShareStatus: StateFlow<WifiShareStatus> = WifiTransferService.server.status

    val pluginRegistry = container.pluginRegistry
    val runtimeRegistry = RuntimeRegistry(pluginRegistry)
    val runtimeManager = NexoRuntimeManager(
        context = context,
        pluginRegistry = pluginRegistry,
        runtimeRegistry = runtimeRegistry,
        scope = viewModelScope,
    )
    val webServerEngine: WebServerEngine = WebServerService.engine(context)
    val pluginRecords: StateFlow<List<PluginRecord>> = pluginRegistry.plugins
    val runtimeRecords: StateFlow<Map<String, ManagedRuntimeRecord>> = runtimeManager.runtimes
    val webServerStatus: StateFlow<WebServerRuntimeStatus> = webServerEngine.status
    val webServerLogs: StateFlow<List<WebRequestLogEntry>> = webServerEngine.logs

    private val _lanRawState = MutableStateFlow(LanBrowserUiState())
    val lanState: StateFlow<LanBrowserUiState> = combine(_lanRawState, appPrefs) { raw, prefs ->
        raw.copy(savedServers = prefs.lanConnections)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LanBrowserUiState())

    private val _installedApps = MutableStateFlow<List<InstalledAppEntry>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppEntry>> = _installedApps.asStateFlow()
    private val _appsLoading = MutableStateFlow(false)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()
    private val _showSystemApps = MutableStateFlow(false)
    val showSystemApps: StateFlow<Boolean> = _showSystemApps.asStateFlow()

    private val _isAppLocked = MutableStateFlow(false)
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()

    private val _nxVaultPromptState = MutableStateFlow<NxVaultPromptUi?>(null)
    val nxVaultPromptState: StateFlow<NxVaultPromptUi?> = _nxVaultPromptState.asStateFlow()

    private val _showCleanupDialog = MutableStateFlow(false)
    val showCleanupDialog: StateFlow<Boolean> = _showCleanupDialog.asStateFlow()

    private val lanListingCache = object : LinkedHashMap<String, CachedLanListing>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedLanListing>?): Boolean = size > 64
    }

    private val folderScrollPositions = ConcurrentHashMap<String, Pair<Int, Int>>()
    private var analyzerScanJob: Job? = null
    private var folderSizeJob: Job? = null
    private var selectionStatsJob: Job? = null
    private var quickFilterJob: Job? = null
    private var miniMediaPlayer: MediaPlayer? = null
    private var miniAudioTickerJob: Job? = null
    private var miniAudioEntry: FileEntry? = null
    @Volatile
    private var isSearchScreenActive: Boolean = false
    @Volatile
    private var lastEnvRefreshAtMillis: Long = 0L
    @Volatile
    private var lastFgNotificationKey: String = ""
    @Volatile
    private var hasEvaluatedInitialAutoIndex: Boolean = false

    fun setSearchScreenActive(active: Boolean) {
        isSearchScreenActive = active
    }

    private val archiveCoordinator = ArchiveOperationsCoordinator(
        archiveManager = archiveManager,
        archiveIsolationClient = archiveIsolationClient,
        cacheEngine = cacheEngine,
        database = database,
        orchestrator = orchestrator,
        fileOps = fileOps,
        appPrefs = appPrefs,
        scope = viewModelScope,
        currentBrowsePath = { _browseListRaw.value.currentPath },
        onUpdateOverlay = { transform -> _browseOverlayRaw.update(transform) },
        getCurrentOverlay = { _browseOverlayRaw.value },
        onUpdateViewer = { _archiveViewerState.value = it },
        getCurrentViewer = { _archiveViewerState.value },
        onRefreshDirectory = { path -> loadDirectory(path, forceDiskRefresh = true) },
        onRefreshHomeLists = { refreshHomeLists() },
        onEmitSnackbar = { msg -> _events.tryEmit(MainUiEvent.Snackbar(msg)) },
        onOpenExtractedFile = { entry -> openEntry(entry) },
        str = { resId, args -> str(resId, *args) },
    )

    private val cleanupJournalCoordinator = CleanupAndJournalCoordinator(
        cleanupScanner = cleanupScanner,
        journalStore = journalStore,
        fileOps = fileOps,
        database = database,
        cacheEngine = cacheEngine,
        scope = viewModelScope,
        currentBrowsePath = { _browseListRaw.value.currentPath },
        onRefreshDirectory = { path -> loadDirectory(path, forceDiskRefresh = true) },
        onRefreshHomeLists = { refreshHomeLists() },
        onEmitSnackbar = { msg -> _events.tryEmit(MainUiEvent.Snackbar(msg)) },
        str = { resId, args -> str(resId, *args) },
    )

    private val vaultSecurityCoordinator = VaultSecurityCoordinator(
        prefsRepo = prefsRepo,
        cacheEngine = cacheEngine,
        appPrefs = appPrefs,
        isAppLocked = _isAppLocked,
        scope = viewModelScope,
        currentBrowsePath = { _browseListRaw.value.currentPath },
        onRefreshDirectory = { path -> loadDirectory(path, forceDiskRefresh = true) },
        onEmitSnackbar = { msg -> _events.tryEmit(MainUiEvent.Snackbar(msg)) },
        str = { resId, args -> str(resId, *args) },
    )

    private val diagnosticsCoordinator = DiagnosticsAndBenchmarkCoordinator(
        context = context,
        scope = viewModelScope,
    )

    val cleanupState: StateFlow<CleanupUiState> get() = cleanupJournalCoordinator.cleanupState
    val journalRecords: StateFlow<List<FileOpJournalRecord>> get() = cleanupJournalCoordinator.journalRecords
    val benchmarkState: StateFlow<DiagnosticsBenchmarkUiState> get() = diagnosticsCoordinator.benchmarkState
    val openSourceLicenses: StateFlow<List<OpenSourceLicenseItem>> get() = diagnosticsCoordinator.licenses

    fun isFlagEnabled(
        flagId: String,
        overrides: Map<String, Boolean> = appPrefs.value.featureFlagOverrides,
    ): Boolean = NexoFeatureFlagCatalog.isEnabled(flagId, overrides)

    val shizukuStatus: StateFlow<ShizukuStatusSnapshot> = combine(
        shizukuManager.state,
        appPrefs,
    ) { raw, prefs ->
        raw.copy(useShizuku = prefs.useShizuku)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ShizukuStatusSnapshot())

    private data class ActiveFolderDisplayState(
        val viewMode: ViewMode = ViewMode.DETAILS,
        val sortSpec: SortSpec = SortSpec(),
        val showHidden: Boolean = false,
    )

    private val _browseListRaw = MutableStateFlow(
        BrowseListState(
            tabs = listOf(BrowseTabUi(id = "tab_1", title = "Internal", path = "/storage/emulated/0")),
            activeTabId = "tab_1",
        )
    )
    val browseListState: StateFlow<BrowseListState> = combine(
        _browseListRaw,
        shizukuStatus,
        _volumes,
        appPrefs,
    ) { raw, shizuku, vols, prefs ->
        raw.copy(
            volumes = vols,
            isRestrictedScopedFolder = ShizukuPathPolicy.isRestrictedScopedPath(raw.currentPath),
            shizukuStatus = shizuku,
            showDiscoveryCoachmark = prefs.onboardingCompleted && "browse" !in prefs.discoveredFeatures,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BrowseListState())

    private val _browseSelectionState = MutableStateFlow(BrowseSelectionState())
    val browseSelectionState: StateFlow<BrowseSelectionState> = _browseSelectionState.asStateFlow()

    private val _browseFolderPrefs = MutableStateFlow(ActiveFolderDisplayState())
    val browseDisplayPrefs: StateFlow<BrowseDisplayPrefs> = combine(
        _browseFolderPrefs,
        appPrefs,
        _pinned,
    ) { folder, prefs, pinned ->
        BrowseDisplayPrefs(
            viewMode = folder.viewMode,
            sortSpec = folder.sortSpec,
            showHidden = folder.showHidden,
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
            vaultPaths = prefs.vaultPaths,
            isSafeVaultEnabled = BuiltInPluginIds.SAFE_VAULT !in prefs.disabledPluginIds,
            isNxVaultEnabled = isFlagEnabled(NexoFeatureFlagCatalog.FLAG_NXVAULT_CONTAINER, prefs.featureFlagOverrides),
            showFolderSizes = prefs.showFolderSizes,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BrowseDisplayPrefs())

    private val _browseOverlayRaw = MutableStateFlow(BrowseOverlayState())
    val browseOverlayState: StateFlow<BrowseOverlayState> = combine(
        _browseOverlayRaw,
        _clipboard,
        appPrefs,
    ) { raw, clip, prefs ->
        raw.copy(
            clipboard = clip?.let {
                BrowseClipboardUi(
                    count = it.paths.size,
                    isMove = it.isMove,
                    sourceDir = it.sourceDir,
                )
            },
            recentDestinations = prefs.recentDestinations,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BrowseOverlayState())

    private val _archiveViewerState = MutableStateFlow<ArchiveViewerUiState?>(null)
    val archiveViewerState: StateFlow<ArchiveViewerUiState?> = _archiveViewerState.asStateFlow()

    val clipboardCount: StateFlow<Int> = _clipboard
        .map { it?.paths?.size ?: 0 }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun currentBrowsePath(): String = _browseListRaw.value.currentPath
    fun hasActiveBrowseSelection(): Boolean = _browseSelectionState.value.selectedPaths.isNotEmpty()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    val tasksState: StateFlow<List<TaskRecord>> = orchestrator.tasks
    val activeRunningTaskCount: StateFlow<Int> = orchestrator.tasks
        .map { list ->
            list.count {
                it.status == TaskStatus.RUNNING ||
                    it.status == TaskStatus.QUEUED ||
                    it.status == TaskStatus.PAUSED
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private var lastTrashedUndoItems: List<TrashEntry> = emptyList()
    private var pendingInstallApk: File? = null
    private var hasAutoCheckedUpdates: Boolean = false
    private var hasRunStorageHygiene: Boolean = false
    private var checkUpdateJob: Job? = null
    private var loadDirectoryJob: Job? = null
    private var homeRefreshJob: Job? = null
    private var searchJob: Job? = null
    private var isDownloadingUpdate: Boolean = false
    private var pendingConflictDeferred: CompletableDeferred<Pair<FileErrorResolution, Boolean>>? = null

    private val shelfCacheLock = Any()
    private val shelfEntryMap = LinkedHashMap<String, FileEntry>()
    private val _shelfEntries = MutableStateFlow<List<FileEntry>>(emptyList())
    private val _isShelfOpen = MutableStateFlow(false)
    val shelfState: StateFlow<ShelfUiState> = combine(_isShelfOpen, _shelfEntries) { open, items ->
        ShelfUiState(isOpen = open, items = items)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ShelfUiState())

    val homeState: StateFlow<HomeUiState> = combine(
        _volumes,
        _pinned,
        _frequent,
        _recent,
        _hasPermission,
        autoUpdater.status,
        appPrefs,
        shizukuStatus,
        wifiShareStatus,
        pluginRecords,
        webServerStatus,
        _homeCategorySummary,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val vols = values[0] as List<StorageVolumeInfo>
        @Suppress("UNCHECKED_CAST")
        val pinned = values[1] as List<Pair<String, String>>
        @Suppress("UNCHECKED_CAST")
        val freq = values[2] as List<FileEntry>
        @Suppress("UNCHECKED_CAST")
        val rec = values[3] as List<FileEntry>
        val hasPerm = values[4] as Boolean
        val upd = values[5] as UpdateStatus
        val prefs = values[6] as NexoAppPreferences
        val shizuku = values[7] as ShizukuStatusSnapshot
        val wifi = values[8] as WifiShareStatus
        @Suppress("UNCHECKED_CAST")
        val plugins = values[9] as List<PluginRecord>
        val webStatus = values[10] as WebServerRuntimeStatus
        val catSummary = values[11] as HomeCategorySummary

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
            pinnedFolders = pinned,
            frequentFiles = freq,
            recentFiles = rec,
            hasStoragePermission = hasPerm,
            updateBannerText = banner,
            showDiscoveryCoachmark = prefs.onboardingCompleted && "home" !in prefs.discoveredFeatures,
            shizukuStatus = shizuku,
            isWifiShareRunning = wifi.isRunning,
            isWebServerRunning = webStatus.isRunning,
            enabledPlugins = plugins.filter { it.enabled },
            categorySummary = catSummary,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    val settingsState: StateFlow<SettingsUiState> = combine(
        appPrefs,
        autoUpdater.status,
        _trash,
        shizukuStatus,
        _hasPermission,
        pluginRecords,
        _storageBreakdown,
        diagnosticsCoordinator.benchmarkState,
        diagnosticsCoordinator.licenses,
    ) { values ->
        val prefs = values[0] as NexoAppPreferences
        val upd = values[1] as UpdateStatus
        @Suppress("UNCHECKED_CAST")
        val trash = values[2] as List<TrashEntry>
        val shizuku = values[3] as ShizukuStatusSnapshot
        val hasPerm = values[4] as Boolean
        @Suppress("UNCHECKED_CAST")
        val plugins = values[5] as List<PluginRecord>
        val breakdown = values[6] as NexoStorageBreakdown
        val diagState = values[7] as DiagnosticsBenchmarkUiState
        @Suppress("UNCHECKED_CAST")
        val licensesList = values[8] as List<OpenSourceLicenseItem>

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
            customFontConfig = prefs.toCustomFontConfig(),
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

            appLockEnabled = prefs.appLockEnabled,
            biometricUnlockEnabled = prefs.biometricUnlockEnabled,
            hasPinConfigured = prefs.pinHash.isNotBlank(),
            securityQuestionSummary = prefs.securityQuestion,
            vaultItemCount = prefs.vaultPaths.size,

            enabledPluginCount = plugins.count { it.enabled },
            totalPluginCount = plugins.size,
            isSafeVaultEnabled = BuiltInPluginIds.SAFE_VAULT !in prefs.disabledPluginIds,

            storageBreakdown = breakdown,
            vaultAutoLockTimeoutMinutes = prefs.vaultAutoLockTimeoutMinutes,
            featureFlags = NexoFeatureFlagCatalog.resolve(prefs.featureFlagOverrides),
            licenses = licensesList,
            diagnosticsState = diagState,
            cachedBytesForWipe = breakdown.sharedRegenerableBytes,
            indexDbBytesForWipe = breakdown.indexDbBytes,
            developerModeUnlocked = prefs.developerModeUnlocked,
            hackerAccentVariant = prefs.hackerAccentVariant,
            hackerCursorEnabled = prefs.hackerCursorEnabled,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsUiState())

    val trashCount: StateFlow<Int> = combine(_trash) { it.first().size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    init {
        BuiltInPluginCatalog.registerAllImmediate(
            registry = pluginRegistry,
            disabledPluginIds = startupSnapshot.preferences.disabledPluginIds,
            onStopWifiTransfer = { runtimeManager.stopWifiTransfer() },
            onStopWebServer = { runtimeManager.stopWebServer() },
            onDisableStorageAnalyzer = { cancelStorageAnalysis() },
            onDisableLanClient = { disconnectLanServer() },
        )
        viewModelScope.launch {
            var handledInitial = false
            prefsRepo.preferences.collect { loaded ->
                _appPrefs.value = loaded
                pluginRegistry.syncEnabledSet(loaded.disabledPluginIds)
                developerConsoleCoordinator.syncPreferences(loaded)
                if (!handledInitial) {
                    handledInitial = true
                    if (loaded.appLockEnabled && loaded.pinHash.isNotBlank()) {
                        _isAppLocked.value = true
                    }
                    _isPrefsReady.value = true
                    val profiles = if (loaded.websiteProfiles.isEmpty()) {
                        val defaultRoot = File(
                            loaded.sourceDirectory.ifBlank { "/storage/emulated/0" },
                            "NexoWeb",
                        ).absolutePath
                        val defaultSite = WebsiteProfile(
                            id = "site_default",
                            name = "Default Website",
                            rootPath = defaultRoot,
                            mode = WebHostingMode.STATIC,
                            port = 8080,
                            defaultDocument = "index.html",
                        )
                        prefsRepo.saveWebsiteProfiles(listOf(defaultSite), activeId = defaultSite.id)
                        listOf(defaultSite)
                    } else {
                        loaded.websiteProfiles
                    }
                    val activeSite = profiles.firstOrNull { it.id == loaded.activeWebsiteProfileId }
                        ?: profiles.firstOrNull()
                    launch(Dispatchers.IO) {
                        webServerEngine.refreshDiagnostics(activeSite?.rootPath)
                    }
                    if (BuiltInPluginIds.WEB_SERVER !in loaded.disabledPluginIds &&
                        !webServerEngine.status.value.isRunning &&
                        activeSite != null &&
                        activeSite.autoStart
                    ) {
                        startWebServer(activeSite.id)
                    }
                }
            }
        }
        shizukuManager.setOnPermissionGrantedListener {
            viewModelScope.launch {
                prefsRepo.setUseShizuku(true)
                val currentPath = _browseListRaw.value.currentPath
                cacheEngine.invalidateDirectory(currentPath)
                loadDirectory(currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_shizuku_granted)))
            }
        }
        TaskForegroundService.onCancelAllRequested = {
            orchestrator.tasks.value
                .filter {
                    it.group != TaskGroup.INDEXING &&
                        (it.status == TaskStatus.RUNNING || it.status == TaskStatus.QUEUED || it.status == TaskStatus.PAUSED)
                }
                .forEach { orchestrator.cancel(it.id) }
        }
        viewModelScope.launch {
            orchestrator.tasks.collect { list ->
                val activeTasks = list.filter {
                    it.group != TaskGroup.INDEXING &&
                        it.group != TaskGroup.DIRECTORY_LOAD &&
                        it.group != TaskGroup.SEARCH_QUERY &&
                        (it.status == TaskStatus.RUNNING || it.status == TaskStatus.QUEUED)
                }
                if (activeTasks.isNotEmpty()) {
                    val primary = activeTasks.first()
                    val pctBucket = (primary.progress * 25f).toInt()
                    val fgKey = "${activeTasks.size}|${primary.id}|$pctBucket"
                    if (fgKey != lastFgNotificationKey) {
                        lastFgNotificationKey = fgKey
                        TaskForegroundService.updateProgress(
                            context = context,
                            activeCount = activeTasks.size,
                            title = primary.title,
                            progressFraction = primary.progress,
                        )
                    }
                } else if (lastFgNotificationKey.isNotEmpty()) {
                    lastFgNotificationKey = ""
                    TaskForegroundService.stop(context)
                }
            }
        }
        viewModelScope.launch {
            _browseSelectionState
                .map { it.selectedPaths }
                .distinctUntilChanged()
                .collect { selected ->
                    computeSelectionStatsAsync(selected)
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

    fun startBackgroundIndex(
        rebuild: Boolean,
        volumes: List<StorageVolumeInfo> = _volumes.value,
        ignoreMtimeCache: Boolean = false,
    ) {
        val title = if (rebuild) {
            str(DesignR.string.task_rebuilding_index)
        } else {
            str(DesignR.string.task_indexing_storage)
        }
        val targetVolumes = volumes.ifEmpty { _volumes.value }
        if (targetVolumes.isNotEmpty()) {
            indexingEngine.startBackgroundIndex(
                volumes = targetVolumes,
                rebuild = rebuild,
                taskTitle = title,
                ignoreMtimeCache = ignoreMtimeCache,
            )
        } else {
            viewModelScope.launch(Dispatchers.IO) {
                val discovered = runCatching { storageRegistry.discoverVolumes() }.getOrDefault(emptyList())
                if (discovered.isNotEmpty()) {
                    _volumes.value = discovered
                    indexingEngine.startBackgroundIndex(
                        volumes = discovered,
                        rebuild = rebuild,
                        taskTitle = title,
                        ignoreMtimeCache = ignoreMtimeCache,
                    )
                }
            }
        }
    }

    fun refreshActiveDirectory() {
        loadDirectory(_browseListRaw.value.currentPath, forceDiskRefresh = true)
    }

    fun refreshEnvironmentAndIndex(forceActiveDirRefresh: Boolean = false) {
        lastEnvRefreshAtMillis = System.currentTimeMillis()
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
            if (_browseListRaw.value.currentPath == "/storage/emulated/0" && effectiveStart != "/storage/emulated/0") {
                _browseListRaw.update { it.copy(currentPath = effectiveStart) }
            }

            // Start browsing the active directory immediately without waiting for DB stats/housekeeping
            loadDirectory(_browseListRaw.value.currentPath, forceDiskRefresh = forceActiveDirRefresh)

            // Run DB initialization, home queries, and trash retention cleanup concurrently
            val dbInitJob = launch(Dispatchers.IO) {
                runCatching { indexingEngine.refreshProgressFromDb() }
                runCatching { refreshHomeLists() }
                runCatching { purgeExpiredTrash() }
            }

            // Defer background auto-index and silent update check so cold startup & first folder paint get 100% CPU/IO priority
            launch(Dispatchers.IO) {
                delay(1_500L)
                dbInitJob.join()
                if (_hasPermission.value && !hasEvaluatedInitialAutoIndex) {
                    hasEvaluatedInitialAutoIndex = true
                    val existingCount = runCatching { database.countTotalIndexedEntries() }.getOrDefault(0L)
                    val lastCompleted = runCatching {
                        database.getIndexCheckpoint("last_completed_at")?.toLongOrNull() ?: 0L
                    }.getOrDefault(0L)
                    if (existingCount == 0L && lastCompleted == 0L && !indexingEngine.progress.value.isScanning) {
                        startBackgroundIndex(rebuild = false, volumes = vols)
                    }
                }
                if (!hasRunStorageHygiene) {
                    hasRunStorageHygiene = true
                    runStartupStorageHygiene()
                }
                if (!hasAutoCheckedUpdates) {
                    hasAutoCheckedUpdates = true
                    val channel = runCatching { prefsRepo.preferences.first().updateChannel }
                        .getOrDefault(appPrefs.value.updateChannel)
                    autoUpdater.checkForUpdate(channel, silent = true)
                }
            }
        }
    }

    private suspend fun runStartupStorageHygiene() {
        runCatching { autoUpdater.cleanupStaleUpdatesOnStartup() }
        runCatching { cacheBudgetManager.enforceBudget() }
        runCatching { reconcileOrphanedTrashFiles() }
        runCatching { database.compactIfBloated() }
        refreshStorageBreakdownInternal()
    }

    fun refreshStorageBreakdown() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshStorageBreakdownInternal()
        }
    }

    private fun refreshStorageBreakdownInternal() {
        val dbFile = File(context.filesDir, "nexo_index.db")
        val internalTrashDirs = listOfNotNull(
            File(context.filesDir, ".nexo_trash"),
            context.getExternalFilesDir(".nexo_trash"),
        )
        _storageBreakdown.value = cacheBudgetManager.inspectStorageUsage(
            databaseFile = dbFile,
            internalTrashDirs = internalTrashDirs,
        )
    }

    private suspend fun reconcileOrphanedTrashFiles() {
        val activePaths = runCatching {
            database.getTrashEntries().map { File(it.trashPath).absolutePath }.toSet()
        }.getOrNull() ?: return
        val cutoffMillis = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1)
        for (dir in fileOps.allTrashDirectories()) {
            dir.listFiles()?.forEach { item ->
                if (item.name == ".nomedia") return@forEach
                val abs = item.absolutePath
                if (abs !in activePaths && item.lastModified() < cutoffMillis) {
                    runCatching { item.deleteRecursively() }
                }
            }
        }
    }

    fun navigateToSourceRoot() {
        val primaryRoot = _volumes.value.firstOrNull()?.rootPath ?: "/storage/emulated/0"
        val preferredSource = appPrefs.value.sourceDirectory
        val targetRoot = if (preferredSource.isNotBlank() && File(preferredSource).exists()) {
            preferredSource
        } else {
            primaryRoot
        }
        loadDirectory(targetRoot)
    }

    private suspend fun purgeExpiredTrash() {
        val days = runCatching { prefsRepo.preferences.first().trashRetentionDays }
            .getOrDefault(appPrefs.value.trashRetentionDays)
        if (days <= 0) return
        val cutoffMillis = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
        val expired = runCatching { database.deleteExpiredTrash(cutoffMillis) }.getOrDefault(emptyList())
        if (expired.isEmpty()) return
        for (item in expired) {
            runCatching { fileOps.permanentlyDelete(item.trashPath) }
        }
        runCatching { _trash.value = database.getTrashEntries() }
        _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_trash_auto_cleaned, expired.size)))
    }

    fun onAppBackgrounded() {
        vaultSecurityCoordinator.onAppBackgrounded()
    }

    fun onAppResumed() {
        vaultSecurityCoordinator.onAppForegrounded()
        val now = System.currentTimeMillis()
        val permChanged = storageRegistry.hasStoragePermission() != _hasPermission.value
        if (permChanged || now - lastEnvRefreshAtMillis >= 3_000L) {
            refreshEnvironmentAndIndex(forceActiveDirRefresh = permChanged)
        }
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
        runCatching { _homeCategorySummary.value = database.queryHomeCategorySummary() }
        runCatching { _searchState.update { it.copy(history = database.getSearchHistory()) } }
        cleanupJournalCoordinator.refreshJournal()
    }

    private fun scheduleHomeListsRefresh(delayMs: Long = 450L) {
        homeRefreshJob?.cancel()
        homeRefreshJob = viewModelScope.launch(Dispatchers.IO) {
            delay(delayMs)
            refreshHomeLists()
        }
    }

    fun loadDirectory(path: String, forceDiskRefresh: Boolean = false) {
        loadDirectoryJob?.cancel()
        loadDirectoryJob = viewModelScope.launch {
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
                val prevPath = _browseListRaw.value.currentPath
                _browseFolderPrefs.value = ActiveFolderDisplayState(
                    viewMode = folderPref.viewMode,
                    sortSpec = folderPref.sortSpec,
                    showHidden = folderPref.showHidden,
                )
                if (prevPath != path) {
                    _browseSelectionState.value = BrowseSelectionState()
                    quickFilterJob?.cancel()
                }
                _browseListRaw.update {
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
                val prevPath = _browseListRaw.value.currentPath
                _browseFolderPrefs.value = ActiveFolderDisplayState(
                    viewMode = folderPref.viewMode,
                    sortSpec = folderPref.sortSpec,
                    showHidden = folderPref.showHidden,
                )
                if (prevPath != path) {
                    _browseSelectionState.value = BrowseSelectionState()
                    quickFilterJob?.cancel()
                }
                _browseListRaw.update {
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
                        _browseListRaw.update {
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

            // 2. Always reconcile with live filesystem (or virtual archive FS) via UI-critical orchestrator gate
            val liveResult = orchestrator.runUiCritical(
                coalesceKey = "dir_$path",
                timeoutMillis = if (isArchiveVirtual || path.startsWith("content://")) 25_000L else 10_000L,
            ) {
                val raw = if (isArchiveVirtual) {
                    container.createFileSystemRouter { archPath -> archiveCoordinator.passwordFor(archPath) }
                        .listAll(FileRef.fromPathOrUri(path), folderPref.showHidden)
                } else {
                    val volumeId = _volumes.value.firstOrNull { path.startsWith(it.rootPath) }?.id ?: "internal"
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
                val changed = _browseListRaw.value.entries != sorted
                var updatedActiveList = false
                _browseListRaw.update {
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
                    val qFilter = _browseListRaw.value.quickFilterQuery
                    val qCat = _browseListRaw.value.quickFilterCategory
                    if (qFilter.isNotBlank() || qCat != null) {
                        setQuickFilter(qFilter, qCat)
                    }
                }
                if (updatedActiveList && _browseSelectionState.value.selectedPaths.isNotEmpty()) {
                    val validPaths = sorted.mapTo(HashSet(sorted.size * 2 + 1)) { entry -> entry.path }
                    _browseSelectionState.update { sel ->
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
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching { database.replaceDirectoryEntries(path, sorted) }
                        scheduleHomeListsRefresh()
                    }
                }
            }.onFailure { err ->
                _browseListRaw.update {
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
            } finally {
                if (loadDirectoryJob === thisJob) {
                    _browseListRaw.update {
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
        val current = _browseListRaw.value.currentPath.trimEnd('/')
        if (current.isEmpty() || current == "/") return false
        if (current.startsWith("content://")) return false
        if (current.startsWith("archive://")) return true

        val normalizedVolRoots = _volumes.value.map { it.rootPath.trimEnd('/') } + "/storage/emulated/0"
        if (current in normalizedVolRoots) return false

        val parent = File(current).parent ?: return false
        return parent != current
    }

    fun navigateUp(): Boolean {
        if (!canNavigateUp()) return false
        val current = _browseListRaw.value.currentPath.trimEnd('/')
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
            promptDecryptNxVault(entry)
            return
        }
        if (archiveCoordinator.isApkPackage(entry.path)) {
            promptArchiveOrApkAction(entry)
            return
        }
        if (archiveCoordinator.isArchive(entry.path)) {
            if (appPrefs.value.openFilesDirectlyFromArchive) {
                browseArchiveContents(entry)
            } else {
                promptArchiveOrApkAction(entry)
            }
            return
        }

        val openAction = appPrefs.value.fileOpenAction
        if (openAction == "System") {
            viewModelScope.launch(Dispatchers.IO) { runCatching { database.recordOpenStat(entry.path) } }
            openWithSystem(entry)
            return
        }

        // Fast-path media & PDF: open viewer synchronously on caller thread without blocking on SQLite writes
        if (entry.category == FileCategory.IMAGES ||
            entry.category == FileCategory.AUDIO ||
            entry.category == FileCategory.VIDEOS ||
            ext == "pdf"
        ) {
            if (entry.category == FileCategory.AUDIO || entry.category == FileCategory.VIDEOS) {
                closeMiniAudioPlayer()
            }
            _browseOverlayRaw.update {
                it.copy(
                    previewEntry = entry,
                    previewTextContent = null,
                    previewHexContent = null,
                    previewKeyStoreResult = null,
                )
            }
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { database.recordOpenStat(entry.path) }
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            launch(Dispatchers.IO) {
                runCatching { database.recordOpenStat(entry.path) }
            }

            when {
                FileClassifier.isKeyStoreOrCert(ext) -> {
                    val ksResult = KeyStoreInspector.inspect(File(entry.path), null)
                    _browseOverlayRaw.update {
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
                    _browseOverlayRaw.update {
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
                    _browseOverlayRaw.update {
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
        viewModelScope.launch(Dispatchers.IO) {
            val text = powerTools.readEditableText(entry, charset).getOrNull() ?: return@launch
            _browseOverlayRaw.update {
                it.copy(previewTextContent = text, previewCharset = charset)
            }
        }
    }

    fun saveEditedTextFile(entry: FileEntry, content: String, charset: String) {
        viewModelScope.launch(Dispatchers.IO) {
            powerTools.saveTextFile(entry, content, charset).onSuccess {
                cacheEngine.invalidateDirectory(entry.parentPath)
                _browseOverlayRaw.update {
                    it.copy(previewTextContent = content, previewCharset = charset)
                }
                loadDirectory(entry.parentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.viewer_file_saved, entry.name)))
            }.onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun inspectKeyStoreFile(entry: FileEntry, password: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = KeyStoreInspector.inspect(File(entry.path), password)
            _browseOverlayRaw.update { it.copy(previewKeyStoreResult = res) }
        }
    }

    fun loadHexPreview(entry: FileEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            val hex = powerTools.readHexPreview(entry)
            _browseOverlayRaw.update { it.copy(previewHexContent = hex) }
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
        _browseOverlayRaw.update {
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
        _browseOverlayRaw.update { it.copy(pendingArchiveActionEntry = entry) }
    }

    fun dismissArchiveActionPrompt() {
        _browseOverlayRaw.update { it.copy(pendingArchiveActionEntry = null) }
    }

    fun changeViewMode(mode: ViewMode) {
        viewModelScope.launch(Dispatchers.IO) {
            val path = _browseListRaw.value.currentPath
            val folder = _browseFolderPrefs.value
            database.saveFolderPreference(
                FolderPreference(path, mode, folder.sortSpec, folder.showHidden)
            )
            _browseFolderPrefs.update { it.copy(viewMode = mode) }
            _browseListRaw.update { if (it.currentPath == path) it.copy(hasCustomFolderPref = true) else it }
        }
    }

    fun changeSort(sortSpec: SortSpec) {
        viewModelScope.launch(Dispatchers.IO) {
            val listSnap = _browseListRaw.value
            val folder = _browseFolderPrefs.value
            database.saveFolderPreference(
                FolderPreference(listSnap.currentPath, folder.viewMode, sortSpec, folder.showHidden)
            )
            val sorted = sortEntries(listSnap.entries, sortSpec)
            _browseFolderPrefs.update { it.copy(sortSpec = sortSpec) }
            _browseListRaw.update {
                it.copy(
                    entries = sorted,
                    hasCustomFolderPref = if (it.currentPath == listSnap.currentPath) true else it.hasCustomFolderPref,
                )
            }
        }
    }

    fun toggleShowHidden() {
        viewModelScope.launch(Dispatchers.IO) {
            val path = _browseListRaw.value.currentPath
            val folder = _browseFolderPrefs.value
            val next = !folder.showHidden
            database.saveFolderPreference(
                FolderPreference(path, folder.viewMode, folder.sortSpec, next)
            )
            _browseFolderPrefs.update { it.copy(showHidden = next) }
            _browseListRaw.update { if (it.currentPath == path) it.copy(hasCustomFolderPref = true) else it }
            loadDirectory(path, forceDiskRefresh = true)
        }
    }

    fun togglePinCurrentFolder() {
        val path = _browseListRaw.value.currentPath
        togglePinFolder(path)
    }

    fun togglePinFolder(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val label = File(path).name.ifBlank { path }
            val pinned = database.togglePinFolder(path, label)
            if (path == _browseListRaw.value.currentPath) {
                _browseListRaw.update { it.copy(isPinned = pinned) }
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
        _browseSelectionState.update { sel ->
            val next = if (path in sel.selectedPaths) sel.selectedPaths - path else sel.selectedPaths + path
            sel.copy(selectedPaths = next)
        }
    }

    fun selectAll() {
        val entries = _browseListRaw.value.entries
        _browseSelectionState.value = BrowseSelectionState(
            selectedPaths = entries.mapTo(HashSet(entries.size)) { it.path },
        )
    }

    fun invertSelection() {
        val all = _browseListRaw.value.entries.mapTo(HashSet()) { it.path }
        _browseSelectionState.update { sel ->
            sel.copy(selectedPaths = all - sel.selectedPaths)
        }
    }

    fun clearSelection() {
        _browseSelectionState.value = BrowseSelectionState()
    }

    fun stageClipboardFromSelection(move: Boolean) {
        val selected = _browseSelectionState.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        val sourceDir = _browseListRaw.value.currentPath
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
        val destDir = _browseListRaw.value.currentPath
        _clipboard.value = null
        executeTransfer(
            sources = clip.paths,
            sourceParent = clip.sourceDir,
            destinationDir = destDir,
            move = clip.isMove,
        )
    }

    fun addSelectedToShelf() {
        val selectedPaths = _browseSelectionState.value.selectedPaths
        if (selectedPaths.isEmpty()) return
        val selectedEntries = _browseListRaw.value.entries.filter { it.path in selectedPaths }
        clearSelection()
        if (selectedEntries.isEmpty()) return
        val addedCount = addEntriesToShelfInternal(selectedEntries)
        if (addedCount > 0) {
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.shelf_added_msg, addedCount)))
        }
    }

    fun addEntryToShelf(entry: FileEntry) {
        val addedCount = addEntriesToShelfInternal(listOf(entry))
        if (addedCount > 0) {
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.shelf_added_msg, addedCount)))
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
        viewModelScope.launch(Dispatchers.IO) {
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
        viewModelScope.launch(Dispatchers.IO) {
            val destDir = _browseListRaw.value.currentPath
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
            executeTransfer(
                sources = valid.map { it.path },
                sourceParent = srcParent,
                destinationDir = destDir,
                move = move,
            )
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
            compressSelected(
                name = name,
                format = format,
                destDir = destDir,
                password = password,
                explicitSources = sources,
            )
        }
    }

    fun createFolder(name: String) {
        val parent = _browseListRaw.value.currentPath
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
            val expectedSize = if (!entry.isDirectory) {
                File(entry.path).takeIf { it.exists() }?.length() ?: entry.sizeBytes
            } else 0L
            fileOps.rename(entry.path, newName).onSuccess { renamedFile ->
                val recordedId = if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL) && !entry.isSafUri) {
                    cleanupJournalCoordinator.recordOperation(
                        opType = JournalOpType.RENAME,
                        items = listOf(
                            JournalOpItem(
                                sourcePath = entry.path,
                                destPath = renamedFile.absolutePath,
                                expectedSizeBytes = if (!entry.isDirectory && renamedFile.isFile) renamedFile.length() else expectedSize,
                                expectedMtimeMillis = renamedFile.lastModified(),
                                isDirectory = entry.isDirectory,
                            )
                        ),
                        destFolder = entry.parentPath,
                    )
                } else -1L
                runCatching { database.deleteEntriesByPaths(listOf(entry.path)) }
                cacheEngine.invalidateDirectory(entry.parentPath)
                clearSelection()
                loadDirectory(entry.parentPath, forceDiskRefresh = true)
                if (_searchState.value.query.isNotBlank()) {
                    executeSearch(_searchState.value.query, _searchState.value.scope)
                }
                _events.tryEmit(
                    MainUiEvent.Snackbar(
                        message = "${str(DesignR.string.action_rename)}: $newName",
                        undoJournalRecordId = recordedId.takeIf { it > 0L },
                    )
                )
            }.onFailure {
                _events.tryEmit(MainUiEvent.Snackbar(it.message ?: str(DesignR.string.msg_rename_failed)))
            }
        }
    }

    fun copyOrMoveSelected(destinationDir: String, move: Boolean) {
        val sources = _browseSelectionState.value.selectedPaths.toList()
        if (sources.isEmpty()) return
        val sourceParent = _browseListRaw.value.currentPath
        clearSelection()
        executeTransfer(sources, sourceParent, destinationDir, move)
    }

    fun copyOrMoveSingle(entry: FileEntry, destinationDir: String, move: Boolean) {
        executeTransfer(listOf(entry.path), entry.parentPath, destinationDir, move)
    }

    fun resolveFileConflict(resolution: FileErrorResolution, applyToAll: Boolean) {
        _browseOverlayRaw.update { it.copy(activeConflict = null) }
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
        }

        orchestrator.submit(
            title = if (move) str(DesignR.string.task_moving_items, sources.size) else str(DesignR.string.task_copying_items, sources.size),
            subtitle = destinationDir,
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = sources.size.toLong(),
            volumeKeys = volumeKeysForPaths(sources + destinationDir),
        ) { ctx ->
            var applyAllResolution: FileErrorResolution? = null
            var hasByteTotal = false
            val outcome = fileOps.copyOrMove(
                sources = sources,
                destinationDir = destinationDir,
                move = move,
                verifyAfterCopy = appPrefs.value.verifyAfterCopy,
                onProgress = { done, total, currentName ->
                    if (!hasByteTotal) {
                        val frac = if (total > 0) done.toFloat() / total.toFloat() else 0f
                        ctx.updateProgress(frac, done.toLong(), total.toLong(), currentName)
                    }
                },
                onByteProgress = { bytesCopied, totalBytes, bytesPerSecond, currentName ->
                    if (totalBytes > 0L) {
                        hasByteTotal = true
                        val frac = (bytesCopied.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                        val detail = buildString {
                            append(ByteSizeFormatter.format(bytesCopied))
                            append(" / ")
                            append(ByteSizeFormatter.format(totalBytes))
                            if (bytesPerSecond > 0L) {
                                append(" · ")
                                append(ByteSizeFormatter.format(bytesPerSecond))
                                append("/s")
                            }
                            if (currentName.isNotBlank()) {
                                append(" · ")
                                append(currentName)
                            }
                        }
                        ctx.updateProgress(frac, bytesCopied, totalBytes, detail, bytesPerSecond)
                    }
                },
                onCheckPauseOrCancel = { ctx.checkPauseOrCancel() },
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
                            _browseOverlayRaw.update {
                                it.copy(activeConflict = ConflictPromptUi(conflictPath, File(conflictPath).name))
                            }
                            val (choice, applyAll) = try {
                                deferred.await()
                            } finally {
                                _browseOverlayRaw.update { it.copy(activeConflict = null) }
                                if (pendingConflictDeferred === deferred) pendingConflictDeferred = null
                            }
                            if (applyAll) applyAllResolution = choice
                            choice
                        }
                    }
                },
            )
            var recordedJournalId = -1L
            if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL) && outcome.succeededPaths.isNotEmpty()) {
                val journalItems = outcome.succeededPaths.zip(outcome.createdDestPaths).mapNotNull { (srcP, dstP) ->
                    if (srcP.startsWith("content://") || dstP.startsWith("content://")) null
                    else {
                        val dstFile = File(dstP)
                        JournalOpItem(
                            sourcePath = srcP,
                            destPath = dstP,
                            expectedSizeBytes = if (dstFile.isFile) dstFile.length() else 0L,
                            expectedMtimeMillis = dstFile.lastModified(),
                            isDirectory = dstFile.isDirectory,
                        )
                    }
                }
                if (journalItems.isNotEmpty()) {
                    recordedJournalId = cleanupJournalCoordinator.recordOperation(
                        opType = if (move) JournalOpType.MOVE else JournalOpType.COPY,
                        items = journalItems,
                        destFolder = destinationDir,
                    )
                }
            }
            if (move && outcome.succeededPaths.isNotEmpty()) {
                runCatching { database.deleteEntriesByPaths(outcome.succeededPaths) }
            }
            cacheEngine.invalidateDirectory(sourceParent)
            cacheEngine.invalidateDirectory(destinationDir)
            refreshHomeLists()
            loadDirectory(_browseListRaw.value.currentPath, forceDiskRefresh = true)
            if (_browseListRaw.value.dualPaneEnabled) {
                loadSecondaryDirectory(_browseListRaw.value.secondaryPath)
            }
            if (outcome.failedErrors.isNotEmpty()) {
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_items_failed, outcome.failedErrors.size)))
            } else {
                _events.tryEmit(
                    MainUiEvent.Snackbar(
                        message = if (move) str(DesignR.string.msg_moved_items, outcome.succeededPaths.size)
                        else str(DesignR.string.msg_copied_items, outcome.succeededPaths.size),
                        undoJournalRecordId = if (move) recordedJournalId.takeIf { it > 0L } else null,
                    )
                )
            }
        }
    }

    fun deleteSelectedToTrash() {
        val selected = _browseSelectionState.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        val currentDir = _browseListRaw.value.currentPath
        val entriesMap = _browseListRaw.value.entries.associateBy { it.path }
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
        val pathsToRemove = paths.toSet()
        if (_browseListRaw.value.currentPath == parentDir) {
            _browseListRaw.update { state ->
                state.copy(entries = state.entries.filterNot { it.path in pathsToRemove })
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = fileOps.moveToTrash(paths)
            if (outcome.trashedPairs.isNotEmpty()) {
                val now = System.currentTimeMillis()
                val trashRows = outcome.trashedPairs.map { (orig, trashPath) ->
                    val meta = entriesMap[orig]
                    NexoIndexDatabase.TrashInsertRow(
                        originalPath = orig,
                        trashPath = trashPath,
                        name = meta?.name ?: orig.substringAfterLast('/'),
                        size = meta?.sizeBytes ?: 0L,
                        isDir = meta?.isDirectory ?: false,
                        deletedAtMillis = now,
                    )
                }
                runCatching { database.insertTrashEntries(trashRows) }
            }
            if (outcome.allSucceededPaths.isNotEmpty()) {
                runCatching { database.deleteEntriesByPaths(outcome.allSucceededPaths) }
                val deletedSet = outcome.allSucceededPaths.toSet()
                _searchState.update { s ->
                    s.copy(results = s.results.filterNot { it.path in deletedSet })
                }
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
            val activeDir = _browseListRaw.value.currentPath
            if (activeDir != parentDir) {
                cacheEngine.invalidateDirectory(activeDir)
            }
            if (outcome.failedErrors.isNotEmpty() || activeDir != parentDir) {
                loadDirectory(activeDir, forceDiskRefresh = true)
            }
            if (isSearchScreenActive && _searchState.value.query.isNotBlank()) {
                executeSearch(_searchState.value.query, _searchState.value.scope)
            }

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
            loadDirectory(_browseListRaw.value.currentPath, forceDiskRefresh = true)
        }
    }

    fun shareSelected() {
        val selectedPaths = _browseSelectionState.value.selectedPaths
        val selected = _browseListRaw.value.entries.filter { it.path in selectedPaths }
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

    // Archive Operations (delegated to ArchiveOperationsCoordinator with :archive process isolation)
    fun compressSelected(
        name: String,
        format: String,
        destDir: String,
        password: String? = null,
        explicitSources: List<String>? = null,
    ) {
        val selected = explicitSources ?: _browseSelectionState.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        if (explicitSources == null) clearSelection()
        archiveCoordinator.compressFiles(selected, name, format, destDir, password)
    }

    fun extractArchive(
        archivePath: String,
        destDir: String,
        password: String? = archiveCoordinator.passwordFor(archivePath),
    ) = archiveCoordinator.extractArchive(archivePath, destDir, password)

    fun browseArchiveContents(
        entry: FileEntry,
        password: String? = archiveCoordinator.passwordFor(entry.path),
    ) = archiveCoordinator.browseArchiveContents(entry, password)

    fun openArchiveEntry(
        archivePath: String,
        entry: ArchiveEntry,
        password: String? = archiveCoordinator.passwordFor(archivePath),
    ) = archiveCoordinator.openArchiveEntry(archivePath, entry, password)

    fun submitArchivePassword(password: String) = archiveCoordinator.submitArchivePassword(password)

    fun dismissArchivePasswordPrompt() = archiveCoordinator.dismissArchivePasswordPrompt()

    fun extractAllFromArchive(archivePath: String) = archiveCoordinator.extractAllFromArchive(archivePath)

    fun dismissArchiveViewer() = archiveCoordinator.dismissArchiveViewer()

    fun extractSelectedFromArchive(
        archivePath: String,
        selectedPaths: List<String>,
        stripPrefix: String,
        destDir: String,
        removeAfterExtract: Boolean,
        password: String? = archiveCoordinator.passwordFor(archivePath),
    ) = archiveCoordinator.extractSelectedFromArchive(
        archivePath,
        selectedPaths,
        stripPrefix,
        destDir,
        removeAfterExtract,
        password,
    )

    fun deleteZipEntries(
        archivePath: String,
        selectedPaths: List<String>,
        password: String? = archiveCoordinator.passwordFor(archivePath),
    ) = archiveCoordinator.deleteZipEntries(archivePath, selectedPaths, password)

    fun copyOrMoveInsideZip(
        archivePath: String,
        selectedPaths: List<String>,
        sourceSubPath: String,
        targetFolderInZip: String,
        isMove: Boolean,
        password: String? = archiveCoordinator.passwordFor(archivePath),
    ) = archiveCoordinator.copyOrMoveInsideZip(
        archivePath,
        selectedPaths,
        sourceSubPath,
        targetFolderInZip,
        isMove,
        password,
    )

    fun pasteClipboardIntoZip(
        archivePath: String,
        targetFolderInZip: String,
        password: String? = archiveCoordinator.passwordFor(archivePath),
    ) {
        val clip = _clipboard.value ?: return
        _clipboard.value = null
        archiveCoordinator.pasteClipboardIntoZip(
            archivePath = archivePath,
            clipPaths = clip.paths,
            clipSourceDir = clip.sourceDir,
            clipIsMove = clip.isMove,
            targetFolderInZip = targetFolderInZip,
            password = password,
        )
    }

    // Search
    fun openSearchFromBrowse() {
        val curPath = _browseListRaw.value.currentPath
        val folderName = File(curPath).name.ifBlank { curPath }
        _searchState.update {
            it.copy(
                scope = SearchScope.CURRENT_WITH_SUBFOLDERS,
                currentFolderName = folderName,
                autoFocusOnEnter = false,
            )
        }
        executeSearch(_searchState.value.query, SearchScope.CURRENT_WITH_SUBFOLDERS)
    }

    fun updateSearchQuery(newQuery: String) {
        val curPath = _browseListRaw.value.currentPath
        val folderName = File(curPath).name.ifBlank { curPath }
        _searchState.update { it.copy(query = newQuery, currentFolderName = folderName) }
        executeSearch(newQuery, _searchState.value.scope)
    }

    fun updateSearchScope(newScope: SearchScope) {
        val curPath = _browseListRaw.value.currentPath
        val folderName = File(curPath).name.ifBlank { curPath }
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
        searchJob?.cancel()
        if (query.isBlank()) {
            _searchState.update { it.copy(results = emptyList(), interpretedChips = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            val curPath = _browseListRaw.value.currentPath
            val (parsed, chips) = if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_NATURAL_LANGUAGE_SEARCH)) {
                val nl = NaturalLanguageSearchParser.parse(query)
                nl.parsedQuery to nl.interpretedChips
            } else {
                SearchQueryParser.parse(query) to emptyList()
            }
            val cacheKey = "${parsed.toCanonicalQuery()}|${scope.name}|$curPath"
            val cached = cacheEngine.getSearch(cacheKey)
            if (cached != null) {
                _searchState.update { it.copy(results = cached, interpretedChips = chips) }
                return@launch
            }
            val found = database.searchEntries(
                parsed = parsed,
                scope = scope,
                currentFolderPath = curPath,
                boostFrequent = appPrefs.value.boostFrequentSearch,
                limit = 250,
            )
            val combined = if (found.size < 5 && parsed.textTerms.isNotEmpty() && parsed.contentTerm == null) {
                ensureActive()
                val candidates = database.queryFuzzyCandidates(
                    parsed = parsed,
                    scope = scope,
                    currentFolderPath = curPath,
                    limit = 20_000,
                )
                val existingPaths = found.mapTo(HashSet(found.size * 2)) { it.path }
                val boostFreq = appPrefs.value.boostFrequentSearch
                val fuzzyMatches = withContext(Dispatchers.Default) {
                    val scored = ArrayList<Pair<Int, FileEntry>>()
                    for (entry in candidates) {
                        ensureActive()
                        if (entry.path in existingPaths) continue
                        val score = SearchQueryParser.fuzzySubsequenceScore(entry.name, parsed.textTerms)
                        if (score != null) {
                            scored.add(score to entry)
                        }
                    }
                    scored.sortWith(
                        compareByDescending<Pair<Int, FileEntry>> { it.first }
                            .thenByDescending { if (boostFreq) it.second.openCount else 0 }
                            .thenByDescending { it.second.modifiedAtMillis }
                    )
                    scored.take((250 - found.size).coerceAtLeast(0)).map { it.second }
                }
                (found + fuzzyMatches).take(250)
            } else {
                found
            }
            cacheEngine.putSearch(cacheKey, combined)
            if (appPrefs.value.saveSearchHistory && query.length >= 2) {
                database.addSearchHistory(query)
                _searchState.update { it.copy(history = database.getSearchHistory()) }
            }
            _searchState.update {
                it.copy(
                    results = combined,
                    interpretedChips = chips,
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
                loadDirectory(_browseListRaw.value.currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_restored_item, item.name)))
            }
        }
    }

    fun deleteTrashForever(item: TrashEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            fileOps.permanentlyDelete(item.trashPath)
            runCatching { database.deleteTrashRow(item.id) }
            refreshHomeLists()
            refreshStorageBreakdownInternal()
        }
    }

    fun restoreAllTrash() {
        val items = _trash.value
        if (items.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            var restored = 0
            items.forEach { item ->
                if (fileOps.restoreFromTrash(item.trashPath, item.originalPath)) {
                    runCatching { database.deleteTrashRow(item.id) }
                    File(item.originalPath).parent?.let { cacheEngine.invalidateDirectory(it) }
                    restored++
                }
            }
            refreshHomeLists()
            loadDirectory(_browseListRaw.value.currentPath, forceDiskRefresh = true)
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_trash_restored_all, restored)))
        }
    }

    fun clearAllTrash() {
        val items = _trash.value
        if (items.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val total = items.size
            items.forEach { item ->
                runCatching { fileOps.permanentlyDelete(item.trashPath) }
            }
            runCatching { database.clearAllTrash() }
            _trash.value = emptyList()
            refreshHomeLists()
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_trash_cleared_all, total)))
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
        _appPrefs.update { it.copy(onboardingCompleted = true) }
        viewModelScope.launch { prefsRepo.completeOnboarding() }
    }

    fun markFeatureDiscovered(feature: String) {
        _appPrefs.update { it.copy(discoveredFeatures = it.discoveredFeatures + feature) }
        viewModelScope.launch { prefsRepo.markFeatureDiscovered(feature) }
    }

    fun replayOnboarding() {
        _appPrefs.update { it.copy(onboardingCompleted = false, discoveredFeatures = emptySet()) }
        viewModelScope.launch { prefsRepo.resetOnboardingAndDiscovery() }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearAppCache() {
        viewModelScope.launch(Dispatchers.IO) {
            var freedBytes = 0L
            cacheEngine.clearAll()
            runCatching {
                val loader = context.imageLoader
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            freedBytes += runCatching { cacheBudgetManager.clearAllRegenerableCaches() }.getOrDefault(0L)
            val updatesDir = File(context.cacheDir, CacheBudgetManager.UPDATES_DIR)
            if (updatesDir.exists()) {
                val updatesSize = updatesDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                autoUpdater.clearCachedUpdates()
                freedBytes += updatesSize
            }
            runCatching { database.compactDatabase(forceVacuum = false) }
            refreshStorageBreakdownInternal()
            val formatted = ByteSizeFormatter.format(freedBytes)
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, formatted)))
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearAllRegenerableCaches() {
        viewModelScope.launch(Dispatchers.IO) {
            cacheEngine.clearAll()
            runCatching {
                val loader = context.imageLoader
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            val freed = runCatching { cacheBudgetManager.clearAllRegenerableCaches() }.getOrDefault(0L)
            refreshStorageBreakdownInternal()
            val formatted = ByteSizeFormatter.format(freed)
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, formatted)))
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearStorageCategory(category: NexoStorageCategory) {
        viewModelScope.launch(Dispatchers.IO) {
            when (category) {
                NexoStorageCategory.IMAGE_THUMBNAIL_CACHE -> {
                    runCatching {
                        val loader = context.imageLoader
                        loader.memoryCache?.clear()
                        loader.diskCache?.clear()
                    }
                    val freed = runCatching { cacheBudgetManager.clearCategory(category) }.getOrDefault(0L)
                    refreshStorageBreakdownInternal()
                    _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, ByteSizeFormatter.format(freed))))
                }
                NexoStorageCategory.ARCHIVE_PREVIEW_CACHE,
                NexoStorageCategory.INTENT_STAGING_CACHE,
                NexoStorageCategory.WEB_SERVER_TEMP_AND_SESSIONS -> {
                    val freed = runCatching { cacheBudgetManager.clearCategory(category) }.getOrDefault(0L)
                    refreshStorageBreakdownInternal()
                    _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, ByteSizeFormatter.format(freed))))
                }
                NexoStorageCategory.UPDATE_APKS -> {
                    val before = File(context.cacheDir, CacheBudgetManager.UPDATES_DIR)
                        .takeIf { it.exists() }
                        ?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
                    autoUpdater.clearCachedUpdates()
                    cacheBudgetManager.clearCategory(category)
                    refreshStorageBreakdownInternal()
                    _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, ByteSizeFormatter.format(before))))
                }
                NexoStorageCategory.INDEX_DATABASE -> {
                    val dbFile = File(context.filesDir, "nexo_index.db")
                    val before = (dbFile.takeIf { it.exists() }?.length() ?: 0L) +
                        (File(context.filesDir, "nexo_index.db-wal").takeIf { it.exists() }?.length() ?: 0L)
                    runCatching { database.compactDatabase(forceVacuum = true) }
                    val after = (dbFile.takeIf { it.exists() }?.length() ?: 0L) +
                        (File(context.filesDir, "nexo_index.db-wal").takeIf { it.exists() }?.length() ?: 0L)
                    val reclaimed = (before - after).coerceAtLeast(0L)
                    refreshStorageBreakdownInternal()
                    _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_nexo_storage_compacted, ByteSizeFormatter.format(reclaimed))))
                }
                NexoStorageCategory.INTERNAL_APP_TRASH -> {
                    val internalTrashDirs = listOfNotNull(
                        File(context.filesDir, ".nexo_trash"),
                        context.getExternalFilesDir(".nexo_trash"),
                    )
                    val internalPrefixes = internalTrashDirs.map { it.absolutePath.trimEnd('/') + "/" }
                    val freed = runCatching {
                        cacheBudgetManager.clearCategory(category, internalTrashDirs)
                    }.getOrDefault(0L)
                    val staleRows = runCatching { database.getTrashEntries() }.getOrDefault(emptyList())
                        .filter { entry ->
                            internalPrefixes.any { prefix -> entry.trashPath.startsWith(prefix) }
                        }
                    staleRows.forEach { row -> runCatching { database.deleteTrashRow(row.id) } }
                    refreshHomeLists()
                    refreshStorageBreakdownInternal()
                    _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, ByteSizeFormatter.format(freed))))
                }
            }
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun wipeAllAppData(includeSafeVault: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { database.clearAllIndexData() }
            cleanupJournalCoordinator.clearJournal()
            cacheEngine.clearAll()
            runCatching {
                val loader = context.imageLoader
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            runCatching { cacheBudgetManager.clearAllRegenerableCaches() }
            runCatching { cacheBudgetManager.clearCategory(NexoStorageCategory.WEB_SERVER_TEMP_AND_SESSIONS) }
            runCatching { autoUpdater.clearCachedUpdates() }
            fileOps.allTrashDirectories().forEach { dir ->
                runCatching { dir.deleteRecursively() }
            }
            fileOps.trashRootDir.deleteRecursively()
            fileOps.externalTrashRootDir?.deleteRecursively()
            runCatching { com.nexo.filemanager.app.prefs.CustomFontStorage.clearAllFonts(context) }
            prefsRepo.clearAll(preserveVaultAndLock = !includeSafeVault)
            if (includeSafeVault) {
                _isAppLocked.value = false
            }
            refreshHomeLists()
            refreshStorageBreakdownInternal()
            loadDirectory(_browseListRaw.value.currentPath, forceDiskRefresh = true)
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
                com.nexo.filemanager.core.model.SortField.NAME -> NaturalOrderComparator.compare(a.name, b.name)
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
                val currentPath = _browseListRaw.value.currentPath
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
            val currentPath = _browseListRaw.value.currentPath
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
    suspend fun importCustomFont(
        slot: com.nexo.filemanager.designsystem.theme.CustomFontSlot,
        uriString: String,
    ): com.nexo.filemanager.designsystem.text.UiText = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return@withContext com.nexo.filemanager.designsystem.text.UiText.StringResource(
                DesignR.string.settings_font_error_invalid,
            )
        val currentConfig = appPrefs.value.toCustomFontConfig()
        val oldSlotPath = currentConfig.pathFor(slot)
        when (
            val result = com.nexo.filemanager.app.prefs.CustomFontStorage.importFromUri(
                context = context,
                uri = uri,
                slot = slot,
                oldSlotPath = oldSlotPath,
            )
        ) {
            is com.nexo.filemanager.app.prefs.CustomFontImportResult.Success -> {
                prefsRepo.saveCustomFontSlot(
                    slot = slot,
                    filePath = result.filePath,
                    displayName = if (slot == com.nexo.filemanager.designsystem.theme.CustomFontSlot.REGULAR) result.displayName else null,
                    isVariableWeight = if (slot == com.nexo.filemanager.designsystem.theme.CustomFontSlot.REGULAR) result.isVariableWeight else null,
                )
                com.nexo.filemanager.designsystem.text.UiText.StringResource(
                    DesignR.string.settings_font_import_success,
                    result.displayName,
                )
            }
            com.nexo.filemanager.app.prefs.CustomFontImportResult.TooLarge ->
                com.nexo.filemanager.designsystem.text.UiText.StringResource(DesignR.string.settings_font_error_too_large)
            com.nexo.filemanager.app.prefs.CustomFontImportResult.InvalidFormat ->
                com.nexo.filemanager.designsystem.text.UiText.StringResource(DesignR.string.settings_font_error_invalid)
            com.nexo.filemanager.app.prefs.CustomFontImportResult.IoError ->
                com.nexo.filemanager.designsystem.text.UiText.StringResource(DesignR.string.settings_font_error_io)
        }
    }
    suspend fun clearCustomFontSlot(slot: com.nexo.filemanager.designsystem.theme.CustomFontSlot) {
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val currentPath = appPrefs.value.toCustomFontConfig().pathFor(slot)
            if (slot == com.nexo.filemanager.designsystem.theme.CustomFontSlot.REGULAR) {
                com.nexo.filemanager.app.prefs.CustomFontStorage.clearAllFonts(context)
            } else {
                com.nexo.filemanager.app.prefs.CustomFontStorage.deleteOwnedFile(context, currentPath)
            }
            prefsRepo.clearCustomFontSlot(slot)
        }
    }
    suspend fun resetCustomFont(): com.nexo.filemanager.designsystem.text.UiText = kotlinx.coroutines.withContext(Dispatchers.IO) {
        com.nexo.filemanager.app.prefs.CustomFontStorage.clearAllFonts(context)
        prefsRepo.resetCustomFont()
        com.nexo.filemanager.designsystem.text.UiText.StringResource(DesignR.string.settings_font_reset_success)
    }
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
            val currentPath = _browseListRaw.value.currentPath
            val folderPrefs = _browseFolderPrefs.value
            database.saveFolderPreference(
                FolderPreference(currentPath, folderPrefs.viewMode, folderPrefs.sortSpec, v)
            )
            _browseFolderPrefs.update { it.copy(showHidden = v) }
            cacheEngine.invalidateDirectory(currentPath)
            loadDirectory(currentPath, forceDiskRefresh = true)
        }
    }
    fun setDefaultViewMode(v: String) {
        viewModelScope.launch {
            prefsRepo.setDefaultViewMode(v)
            val mode = runCatching { ViewMode.valueOf(v) }.getOrNull()
            if (mode != null) {
                _browseFolderPrefs.update { it.copy(viewMode = mode) }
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
    fun setShowFolderSizes(v: Boolean) {
        viewModelScope.launch {
            prefsRepo.setShowFolderSizes(v)
            if (v) {
                val st = _browseListRaw.value
                enrichFolderSizesIfEnabled(st.currentPath, st.entries, _browseFolderPrefs.value.showHidden)
            } else {
                folderSizeJob?.cancel()
            }
        }
    }
    fun toggleShowFolderSizes() {
        setShowFolderSizes(!appPrefs.value.showFolderSizes)
    }
    fun setTrashRetentionDays(days: Int) {
        viewModelScope.launch { prefsRepo.setTrashRetentionDays(days) }
    }

    private fun enrichFolderSizesIfEnabled(
        folderPath: String,
        entries: List<FileEntry>,
        showHidden: Boolean,
    ) {
        folderSizeJob?.cancel()
        val dirs = entries.filter { it.isDirectory && !it.isSafUri && !it.path.startsWith("content://") }
        if (dirs.isEmpty()) return
        folderSizeJob = viewModelScope.launch(Dispatchers.IO) {
            val updates = HashMap<String, Pair<Long, Int>>()
            var pendingApply = 0
            for (dir in dirs.take(80)) {
                ensureActive()
                if (_browseListRaw.value.currentPath != folderPath) return@launch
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
        _browseListRaw.update { state ->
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

    fun setOpenFilesDirectlyFromArchive(v: Boolean) { viewModelScope.launch { prefsRepo.setOpenFilesDirectlyFromArchive(v) } }
    fun setSevenZipCompressionLevel(v: Int) { viewModelScope.launch { prefsRepo.setSevenZipCompressionLevel(v) } }
    fun setZipCompressionLevel(v: Int) { viewModelScope.launch { prefsRepo.setZipCompressionLevel(v) } }
    fun setForceAllCompressionLevels(v: Boolean) { viewModelScope.launch { prefsRepo.setForceAllCompressionLevels(v) } }
    fun setDefaultCharacterEncoding(v: String) { viewModelScope.launch { prefsRepo.setDefaultCharacterEncoding(v) } }
    fun setCompressionParallelism(v: Int) { viewModelScope.launch { prefsRepo.setCompressionParallelism(v) } }
    fun setSevenZipMethod(v: String) { viewModelScope.launch { prefsRepo.setSevenZipMethod(v) } }
    fun setSolidCompression(v: Boolean) { viewModelScope.launch { prefsRepo.setSolidCompression(v) } }
    fun setCombinePipelineOperations(v: Boolean) { viewModelScope.launch { prefsRepo.setCombinePipelineOperations(v) } }

    // -------------------------------------------------------------------------
    // Multi-Tab & Dual-Pane Browsing
    // -------------------------------------------------------------------------
    fun newBrowseTab() {
        val cur = _browseListRaw.value
        val curPath = cur.currentPath
        val newId = "tab_${UUID.randomUUID().toString().take(8)}"
        val activeArch = cur.tabs.firstOrNull { it.id == cur.activeTabId }?.archivePath
        val title = File(curPath).name.ifBlank { "Internal" }
        _browseListRaw.update {
            it.copy(
                tabs = it.tabs + BrowseTabUi(id = newId, title = title, path = curPath, archivePath = activeArch),
                activeTabId = newId,
            )
        }
    }

    fun selectBrowseTab(tabId: String) {
        val target = _browseListRaw.value.tabs.firstOrNull { it.id == tabId } ?: return
        _browseListRaw.update { it.copy(activeTabId = tabId) }
        loadDirectory(target.path)
    }

    fun closeBrowseTab(tabId: String) {
        val currentTabs = _browseListRaw.value.tabs
        if (currentTabs.size <= 1) return
        val remaining = currentTabs.filterNot { it.id == tabId }
        val wasActive = _browseListRaw.value.activeTabId == tabId
        val nextActive = if (wasActive) remaining.last() else remaining.firstOrNull { it.id == _browseListRaw.value.activeTabId } ?: remaining.last()
        _browseListRaw.update { it.copy(tabs = remaining, activeTabId = nextActive.id) }
        if (wasActive) {
            loadDirectory(nextActive.path)
        }
    }

    fun toggleDualPane() {
        val next = !_browseListRaw.value.dualPaneEnabled
        _browseListRaw.update { it.copy(dualPaneEnabled = next, activePane = 0) }
        if (next) {
            loadSecondaryDirectory(_browseListRaw.value.secondaryPath)
        }
    }

    fun setActivePane(pane: Int) {
        _browseListRaw.update { it.copy(activePane = pane) }
    }

    fun loadSecondaryDirectory(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val prevSecondary = _browseListRaw.value.secondaryPath
            val folderPrefs = _browseFolderPrefs.value
            val cacheKey = "$path|${folderPrefs.sortSpec.primary}|${folderPrefs.sortSpec.direction}|${folderPrefs.showHidden}"
            val memCached = cacheEngine.getDirectory(cacheKey)
            if (memCached != null) {
                _browseListRaw.update {
                    it.copy(
                        secondaryPath = path,
                        secondaryEntries = memCached,
                        secondarySelectedPaths = if (prevSecondary != path) emptySet() else it.secondarySelectedPaths,
                    )
                }
            }
            val volumeId = _volumes.value.firstOrNull { path.startsWith(it.rootPath) }?.id ?: "internal"
            val raw = runCatching {
                gateway.listDirectory(path, volumeId, folderPrefs.showHidden)
                    .map { entry ->
                        val tag = database.getTagColorFast(entry.path)
                        if (tag > 0) entry.copy(tagColor = tag) else entry
                    }
            }.getOrDefault(emptyList())
            val sorted = sortEntries(raw, folderPrefs.sortSpec)
            cacheEngine.putDirectory(cacheKey, sorted)
            _browseListRaw.update {
                it.copy(
                    secondaryPath = path,
                    secondaryEntries = sorted,
                    secondarySelectedPaths = if (prevSecondary != path) emptySet() else it.secondarySelectedPaths,
                )
            }
        }
    }

    fun copyOrMoveToOtherPane(move: Boolean) {
        val destDir = _browseListRaw.value.secondaryPath
        copyOrMoveSelected(destDir, move = move)
        viewModelScope.launch(Dispatchers.IO) {
            delay(500L)
            loadSecondaryDirectory(destDir)
        }
    }

    fun compareDualPanes() {
        viewModelScope.launch(Dispatchers.IO) {
            val st = _browseListRaw.value
            val showHidden = _browseFolderPrefs.value.showHidden
            val leftPath = st.currentPath
            val rightPath = st.secondaryPath
            val leftEntries = st.entries
            val rightEntries = st.secondaryEntries.ifEmpty {
                val volumeId = _volumes.value.firstOrNull { rightPath.startsWith(it.rootPath) }?.id ?: "internal"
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

            _browseOverlayRaw.update {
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
        _browseOverlayRaw.update { it.copy(folderDiffSnapshot = null) }
    }

    fun copyMissingDiffItems(toRight: Boolean) {
        val diff = _browseOverlayRaw.value.folderDiffSnapshot ?: return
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
        executeTransfer(sources = sources, sourceParent = srcParent, destinationDir = destDir, move = false)
        viewModelScope.launch(Dispatchers.IO) {
            delay(500L)
            loadSecondaryDirectory(diff.rightPath)
        }
    }

    fun setEntryTagColor(entry: FileEntry, tagColor: Int) {
        _browseListRaw.update { state ->
            state.copy(
                entries = state.entries.map { if (it.path == entry.path) it.copy(tagColor = tagColor) else it },
                secondaryEntries = state.secondaryEntries.map { if (it.path == entry.path) it.copy(tagColor = tagColor) else it },
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { database.setFileTag(entry.path, tagColor) }
            cacheEngine.invalidateDirectory(entry.parentPath)
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_tag_updated)))
        }
    }

    // -------------------------------------------------------------------------
    // Power File Tools: Create Empty File, Range Select, Deep Properties, Batch Rename, Shortcut
    // -------------------------------------------------------------------------
    fun createEmptyFile(name: String) {
        val parent = _browseListRaw.value.currentPath
        viewModelScope.launch(Dispatchers.IO) {
            powerTools.createEmptyFile(parent, name).onSuccess { created ->
                cacheEngine.invalidateDirectory(parent)
                loadDirectory(parent, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_file_created, created.name)))
            }.onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun rangeSelect() {
        val entries = _browseListRaw.value.entries
        val selected = _browseSelectionState.value.selectedPaths
        if (selected.size < 2 || entries.isEmpty()) return
        val indices = entries.mapIndexedNotNull { idx, e ->
            if (e.path in selected) idx else null
        }
        val first = indices.minOrNull() ?: return
        val last = indices.maxOrNull() ?: return
        val rangeSet = entries.subList(first, last + 1).mapTo(HashSet()) { it.path }
        _browseSelectionState.update { it.copy(selectedPaths = it.selectedPaths + rangeSet) }
    }

    fun loadDeepProperties(entry: FileEntry) {
        _browseOverlayRaw.update {
            it.copy(
                deepPropertiesTarget = entry,
                deepProperties = DeepFileProperties(isCalculating = true),
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val props = powerTools.computeDeepProperties(entry)
            _browseOverlayRaw.update {
                if (it.deepPropertiesTarget?.path == entry.path) {
                    it.copy(deepProperties = props)
                } else it
            }
        }
    }

    fun dismissDeepProperties() {
        _browseOverlayRaw.update {
            it.copy(deepPropertiesTarget = null, deepProperties = DeepFileProperties())
        }
    }

    fun computeEntryChecksums(entry: FileEntry) {
        _browseOverlayRaw.update { it.copy(deepProperties = it.deepProperties.copy(isCalculating = true)) }
        viewModelScope.launch(Dispatchers.IO) {
            val checksums = powerTools.computeChecksums(entry)
            _browseOverlayRaw.update {
                if (it.deepPropertiesTarget?.path == entry.path) {
                    it.copy(deepProperties = it.deepProperties.copy(checksum = checksums, isCalculating = false))
                } else it
            }
        }
    }

    fun applyEntryChmod(entry: FileEntry, octalMode: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            powerTools.applyChmod(entry.path, octalMode).onSuccess {
                _browseOverlayRaw.update {
                    it.copy(deepProperties = it.deepProperties.copy(posixMode = octalMode))
                }
                val octStr = "%03o".format(Locale.ROOT, octalMode and 0x1FF)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_chmod_done, octStr)))
            }.onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun executeBatchRename(items: List<BatchRenamePreviewItem>) {
        viewModelScope.launch(Dispatchers.IO) {
            val (ok, _) = powerTools.executeBatchRename(items)
            var recordedId = -1L
            if (ok > 0 && isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) {
                val journalItems = items.mapNotNull { item ->
                    if (item.hasConflict || item.newName == item.entry.name || item.entry.isSafUri) return@mapNotNull null
                    val destFile = File(item.entry.parentPath, item.newName)
                    val srcFile = File(item.entry.path)
                    if (!srcFile.exists() && destFile.exists()) {
                        JournalOpItem(
                            sourcePath = item.entry.path,
                            destPath = destFile.absolutePath,
                            expectedSizeBytes = if (destFile.isFile) destFile.length() else 0L,
                            expectedMtimeMillis = destFile.lastModified(),
                            isDirectory = item.entry.isDirectory,
                        )
                    } else null
                }
                if (journalItems.isNotEmpty()) {
                    recordedId = cleanupJournalCoordinator.recordOperation(
                        opType = JournalOpType.BATCH_RENAME,
                        items = journalItems,
                        destFolder = _browseListRaw.value.currentPath,
                    )
                }
            }
            clearSelection()
            val cur = _browseListRaw.value.currentPath
            cacheEngine.invalidateDirectory(cur)
            loadDirectory(cur, forceDiskRefresh = true)
            _events.tryEmit(
                MainUiEvent.Snackbar(
                    message = str(DesignR.string.msg_batch_renamed, ok),
                    undoJournalRecordId = recordedId.takeIf { it > 0L },
                )
            )
        }
    }

    fun pinFolderShortcut(entry: FileEntry) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(EXTRA_OPEN_FOLDER_PATH, entry.path)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "nexo_dir_${entry.path.hashCode()}")
            .setShortLabel(entry.name.ifBlank { "Folder" })
            .setLongLabel(entry.path)
            .setIcon(IconCompat.createWithResource(context, com.nexo.filemanager.app.R.drawable.ic_launcher_foreground))
            .setIntent(launchIntent)
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_shortcut_pinned)))
    }

    // -------------------------------------------------------------------------
    // Storage Analyzer
    // -------------------------------------------------------------------------
    fun runStorageAnalysis(
        rootPath: String = _volumes.value.firstOrNull()?.rootPath ?: "/storage/emulated/0",
        forceFullScan: Boolean = false,
    ) {
        analyzerScanJob?.cancel()
        analyzerScanJob = viewModelScope.launch(Dispatchers.IO) {
            if (!forceFullScan) {
                val indexedCount = runCatching { database.countTotalIndexedEntries() }.getOrDefault(0L)
                if (indexedCount > 0L) {
                    val instant = runCatching { database.queryStorageAnalysisFromIndex(rootPath) }.getOrNull()
                    if (instant != null && (instant.totalScannedBytes > 0L || instant.folderBreakdown.isNotEmpty())) {
                        _analyzerSnapshot.value = instant
                        return@launch
                    }
                }
            }
            _analyzerSnapshot.value = StorageAnalysisSnapshot(rootPath = rootPath, isScanning = true)
            try {
                val result = storageAnalyzer.analyze(
                    rootPath = rootPath,
                    includeHidden = appPrefs.value.showHiddenFiles,
                    onProgress = { folderName ->
                        _analyzerSnapshot.update {
                            if (it.isScanning) it.copy(scanProgressMessage = folderName) else it
                        }
                    },
                )
                _analyzerSnapshot.value = result
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _analyzerSnapshot.update {
                    it.copy(isScanning = false, scanProgressMessage = "")
                }
            }
        }
    }

    fun scanAnalyzerDuplicates(rootPath: String = _analyzerSnapshot.value.rootPath) {
        analyzerScanJob?.cancel()
        analyzerScanJob = viewModelScope.launch(Dispatchers.IO) {
            _analyzerSnapshot.update {
                it.copy(isScanning = true, scanProgressMessage = "Duplicates")
            }
            try {
                val groups = storageAnalyzer.analyzeDuplicatesOnly(
                    rootPath = rootPath,
                    includeHidden = appPrefs.value.showHiddenFiles,
                    onProgress = { msg ->
                        _analyzerSnapshot.update {
                            if (it.isScanning) it.copy(scanProgressMessage = msg) else it
                        }
                    },
                )
                _analyzerSnapshot.update {
                    it.copy(isScanning = false, scanProgressMessage = "", duplicateGroups = groups)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _analyzerSnapshot.update {
                    it.copy(isScanning = false, scanProgressMessage = "")
                }
            }
        }
    }

    fun cancelStorageAnalysis() {
        analyzerScanJob?.cancel()
        analyzerScanJob = null
        _analyzerSnapshot.update {
            if (it.isScanning) it.copy(isScanning = false, scanProgressMessage = "") else it
        }
    }

    fun cleanAllDuplicates() {
        val groups = _analyzerSnapshot.value.duplicateGroups
        val pathsToDelete = groups.flatMap { group ->
            group.entries.sortedByDescending { it.modifiedAtMillis }.drop(1).map { it.path }
        }
        if (pathsToDelete.isNotEmpty()) {
            deleteAnalyzerPaths(pathsToDelete)
        }
    }

    fun cleanEmptyFolders() {
        val folders = _analyzerSnapshot.value.emptyFolders
        if (folders.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                folders.forEach { path ->
                    runCatching { File(path).delete() }
                    File(path).parent?.let { cacheEngine.invalidateDirectory(it) }
                }
                runCatching { database.deleteEntriesByPaths(folders) }
                _analyzerSnapshot.update { it.copy(emptyFolders = emptyList()) }
                refreshActiveDirectory()
            }
        }
    }

    fun deleteAnalyzerPaths(paths: List<String>) {
        if (paths.isEmpty()) return
        val pathSet = paths.toHashSet()
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = fileOps.moveToTrash(paths)
            runCatching { database.deleteEntriesByPaths(paths) }
            paths.mapNotNull { File(it).parent }.distinct().forEach { cacheEngine.invalidateDirectory(it) }
            _analyzerSnapshot.update { snap ->
                val remainingDups = snap.duplicateGroups.mapNotNull { group ->
                    val kept = group.entries.filterNot { it.path in pathSet }
                    if (kept.size >= 2) group.copy(entries = kept) else null
                }
                val remainingLarge = snap.largeFiles.filterNot { it.path in pathSet }
                val remainingApks = snap.apkFiles.filterNot { it.path in pathSet }
                snap.copy(
                    duplicateGroups = remainingDups,
                    largeFiles = remainingLarge,
                    apkFiles = remainingApks,
                )
            }
            if (outcome.trashedPairs.isNotEmpty()) {
                _events.tryEmit(
                    MainUiEvent.Snackbar(str(DesignR.string.analyzer_deleted_dups, outcome.trashedPairs.size))
                )
            }
            refreshHomeLists()
            refreshStorageBreakdownInternal()
            if (_browseListRaw.value.currentPath in paths.mapNotNull { File(it).parent }) {
                refreshActiveDirectory()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Wi-Fi Share & LAN Clients (Plugin & Runtime Managed)
    // -------------------------------------------------------------------------
    fun startWifiShare(rootDir: String, pinCode: String) {
        if (!isPluginEnabled(BuiltInPluginIds.WIFI_TRANSFER)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_wifi_transfer))
            return
        }
        viewModelScope.launch {
            runtimeManager.startWifiTransfer(rootDir = rootDir, pinCode = pinCode).onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun stopWifiShare() {
        viewModelScope.launch {
            runtimeManager.stopWifiTransfer()
        }
    }

    fun addLanServer(config: LanConnectionConfig) {
        if (!isPluginEnabled(BuiltInPluginIds.LAN_CLIENT)) return
        viewModelScope.launch {
            val updated = appPrefs.value.lanConnections.filterNot { it.id == config.id } + config
            prefsRepo.saveLanConnections(updated)
        }
    }

    fun deleteLanServer(id: String) {
        if (!isPluginEnabled(BuiltInPluginIds.LAN_CLIENT)) return
        viewModelScope.launch {
            val updated = appPrefs.value.lanConnections.filterNot { it.id == id }
            prefsRepo.saveLanConnections(updated)
        }
    }

    fun connectLanServer(config: LanConnectionConfig) {
        if (!isPluginEnabled(BuiltInPluginIds.LAN_CLIENT)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_lan_client))
            return
        }
        _lanRawState.update {
            it.copy(
                activeServer = config,
                remotePath = config.basePath.ifBlank { "/" },
                entries = emptyList(),
                isOfflineCache = false,
                cachedAtMillis = null,
                errorMessage = null,
            )
        }
        openLanDir(config.basePath.ifBlank { "/" })
    }

    fun disconnectLanServer() {
        _lanRawState.update { LanBrowserUiState(savedServers = it.savedServers) }
    }

    fun openLanDir(remotePath: String) {
        val server = _lanRawState.value.activeServer ?: return
        val cacheKey = "${server.id}::$remotePath"
        viewModelScope.launch {
            _lanRawState.update {
                it.copy(
                    remotePath = remotePath,
                    isLoading = true,
                    isOfflineCache = false,
                    cachedAtMillis = null,
                    errorMessage = null,
                )
            }
            lanManager.listDirectory(server, remotePath).onSuccess { list ->
                val now = System.currentTimeMillis()
                synchronized(lanListingCache) {
                    lanListingCache[cacheKey] = CachedLanListing(list, now)
                }
                _lanRawState.update {
                    it.copy(
                        entries = list,
                        isLoading = false,
                        isOfflineCache = false,
                        cachedAtMillis = null,
                        errorMessage = null,
                    )
                }
            }.onFailure { err ->
                val cached = synchronized(lanListingCache) { lanListingCache[cacheKey] }
                if (cached != null) {
                    _lanRawState.update {
                        it.copy(
                            entries = cached.entries,
                            isLoading = false,
                            isOfflineCache = true,
                            cachedAtMillis = cached.cachedAtMillis,
                            errorMessage = err.message ?: "Connection failed",
                        )
                    }
                } else {
                    _lanRawState.update {
                        it.copy(
                            isLoading = false,
                            isOfflineCache = false,
                            cachedAtMillis = null,
                            errorMessage = err.message ?: "Connection failed",
                        )
                    }
                }
            }
        }
    }

    fun navigateLanUp() {
        val cur = _lanRawState.value.remotePath.trimEnd('/')
        if (cur.isEmpty() || cur == "/") return
        val parent = cur.substringBeforeLast('/').ifBlank { "/" }
        openLanDir(parent)
    }

    fun refreshLanDir() {
        openLanDir(_lanRawState.value.remotePath)
    }

    private fun volumeKeysForPaths(paths: List<String>): List<String> {
        val vols = _volumes.value.sortedByDescending { it.rootPath.length }
        val keys = ArrayList<String>(paths.size)
        for (raw in paths) {
            when {
                raw.startsWith("content://") -> keys.add("saf:${Uri.parse(raw).authority ?: "provider"}")
                raw.startsWith("lan://") -> keys.add("lan")
                else -> {
                    val matched = vols.firstOrNull { vol ->
                        val root = vol.rootPath.trimEnd('/')
                        raw == root || raw.startsWith("$root/")
                    }
                    keys.add(matched?.id ?: "internal")
                }
            }
        }
        return keys.ifEmpty { listOf("internal") }.distinct()
    }

    fun downloadLanFile(entry: LanFileEntry) {
        val server = _lanRawState.value.activeServer ?: return
        val destDir = _browseListRaw.value.currentPath
        orchestrator.submit(
            title = entry.name,
            subtitle = destDir,
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = 1L,
            volumeKeys = volumeKeysForPaths(listOf(destDir)) + "lan:${server.id}",
        ) { ctx ->
            val destFile = File(destDir, entry.name)
            lanManager.downloadFile(server, entry.remotePath, destFile).onSuccess {
                ctx.updateProgress(1f, 1L, 1L, entry.name)
                cacheEngine.invalidateDirectory(destDir)
                loadDirectory(destDir, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_lan_downloaded, entry.name)))
            }.onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun uploadLocalFileToLan(localPath: String) {
        val server = _lanRawState.value.activeServer ?: return
        val remoteDir = _lanRawState.value.remotePath
        val file = File(localPath)
        orchestrator.submit(
            title = file.name,
            subtitle = remoteDir,
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = 1L,
            volumeKeys = volumeKeysForPaths(listOf(file.absolutePath)) + "lan:${server.id}",
        ) { ctx ->
            lanManager.uploadFile(server, file, remoteDir).onSuccess {
                ctx.updateProgress(1f, 1L, 1L, file.name)
                openLanDir(remoteDir)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_lan_uploaded, file.name)))
            }.onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun createLanFolder(folderName: String) {
        val server = _lanRawState.value.activeServer ?: return
        val remoteDir = _lanRawState.value.remotePath
        viewModelScope.launch {
            lanManager.createFolder(server, remoteDir, folderName).onSuccess {
                openLanDir(remoteDir)
            }.onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun deleteLanEntry(entry: LanFileEntry) {
        val server = _lanRawState.value.activeServer ?: return
        viewModelScope.launch {
            lanManager.deleteEntry(server, entry).onSuccess {
                openLanDir(_lanRawState.value.remotePath)
            }.onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    // -------------------------------------------------------------------------
    // Security Lock, PIN Quick-Peek & Recovery, Safe Vault, .nxvault, Cleanup, Journal, Diagnostics
    // -------------------------------------------------------------------------
    fun unlockWithPin(pin: String): Boolean = vaultSecurityCoordinator.unlockWithPin(pin)

    fun unlockWithBiometricsSucceeded() = vaultSecurityCoordinator.unlockWithBiometricsSucceeded()

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAppLockEnabled(enabled) }
    }

    fun setBiometricUnlockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBiometricUnlockEnabled(enabled) }
    }

    fun setVaultAutoLockTimeoutMinutes(minutes: Int) {
        viewModelScope.launch { prefsRepo.setVaultAutoLockTimeoutMinutes(minutes) }
    }

    fun setFeatureFlag(flagId: String, enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setFeatureFlagOverride(flagId, enabled) }
    }

    fun savePinSetup(pin: String, question: String, answer: String) {
        viewModelScope.launch {
            prefsRepo.savePinCredentials(
                pinHash = NexoSecurityManager.hashSecret(pin),
                securityQuestion = question,
                securityAnswerHash = NexoSecurityManager.hashSecurityAnswer(answer),
                enableAppLock = true,
            )
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_pin_saved)))
        }
    }

    fun disableAppLock() {
        viewModelScope.launch {
            prefsRepo.clearPinCredentials()
            _isAppLocked.value = false
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_pin_disabled)))
        }
    }

    fun recoverPinWithAnswer(answer: String, newPin: String): Boolean =
        vaultSecurityCoordinator.recoverPinWithAnswer(answer, newPin)

    fun promptEncryptToNxVault(entry: FileEntry) {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_NXVAULT_CONTAINER)) return
        _nxVaultPromptState.value = NxVaultPromptUi(entry = entry, isEncrypt = true)
    }

    fun promptDecryptNxVault(entry: FileEntry) {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_NXVAULT_CONTAINER)) return
        _nxVaultPromptState.value = NxVaultPromptUi(entry = entry, isEncrypt = false)
    }

    fun dismissNxVaultPrompt() {
        _nxVaultPromptState.value = null
    }

    fun confirmNxVaultPassphrase(passphrase: String) {
        val prompt = _nxVaultPromptState.value ?: return
        _nxVaultPromptState.value = null
        val targetParent = prompt.entry.parentPath.ifBlank { currentBrowsePath() }
        if (prompt.isEncrypt) {
            val destVault = File(targetParent, "${prompt.entry.name}.nxvault").absolutePath
            vaultSecurityCoordinator.encryptToNxVault(
                sourcePaths = listOf(prompt.entry.path),
                destVaultPath = destVault,
                passphrase = passphrase,
            )
        } else {
            vaultSecurityCoordinator.decryptNxVault(
                vaultPath = prompt.entry.path,
                destDirPath = targetParent,
                passphrase = passphrase,
            )
        }
    }

    fun openCleanupModal() {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_CONFIRMED_CLEANUP)) return
        _showCleanupDialog.value = true
        val root = _volumes.value.firstOrNull()?.rootPath ?: "/storage/emulated/0"
        cleanupJournalCoordinator.scanCleanup(root, appPrefs.value.vaultPaths)
    }

    fun dismissCleanupModal() {
        _showCleanupDialog.value = false
    }

    fun toggleCleanupCandidate(path: String) = cleanupJournalCoordinator.toggleCandidateSelection(path)
    fun selectAllCleanupCandidates(selectAll: Boolean) = cleanupJournalCoordinator.selectAllCandidates(selectAll)
    fun setCleanupMoveToTrash(moveToTrash: Boolean) = cleanupJournalCoordinator.setMoveToTrash(moveToTrash)
    fun executeConfirmedCleanup() = cleanupJournalCoordinator.executeConfirmedCleanup()

    fun undoJournalRecord(record: FileOpJournalRecord) {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) return
        cleanupJournalCoordinator.undoOperation(record)
    }

    fun undoJournalRecordById(id: Long) {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) return
        cleanupJournalCoordinator.undoOperationById(id)
    }

    fun undoLatestAction() {
        if (lastTrashedUndoItems.isNotEmpty()) {
            undoLastTrash()
        } else if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) {
            cleanupJournalCoordinator.undoLatestCommitted()
        }
    }

    // -------------------------------------------------------------------------
    // Power Browse Features (Selection Stats, Quick Filter, Virtual Archive Tabs, Dual-Pane DnD, Audio Mini Player)
    // -------------------------------------------------------------------------
    private fun computeSelectionStatsAsync(selected: Set<String>) {
        selectionStatsJob?.cancel()
        if (selected.isEmpty()) {
            _browseSelectionState.update { it.copy(selectedTotalBytes = 0L, isComputingSelectedSize = false) }
            return
        }
        _browseSelectionState.update { it.copy(isComputingSelectedSize = true) }
        selectionStatsJob = viewModelScope.launch(Dispatchers.IO) {
            val entriesByPath = _browseListRaw.value.entries.associateBy { it.path }
            val localPaths = selected.filterNot { it.startsWith("archive://") || it.startsWith("content://") }
            val virtualBytes = selected
                .filter { it.startsWith("archive://") || it.startsWith("content://") }
                .sumOf { entriesByPath[it]?.sizeBytes ?: 0L }
            val includeHidden = _browseFolderPrefs.value.showHidden
            val localBytes = if (localPaths.isEmpty()) {
                0L
            } else {
                val res = runCatching { NativeCore.computeSelectionStats(localPaths, includeHidden = includeHidden) }.getOrNull()
                res?.totalBytes ?: localPaths.sumOf { entriesByPath[it]?.sizeBytes ?: 0L }
            }
            ensureActive()
            _browseSelectionState.update { sel ->
                if (sel.selectedPaths == selected) {
                    sel.copy(selectedTotalBytes = localBytes + virtualBytes, isComputingSelectedSize = false)
                } else sel
            }
        }
    }

    fun setSelectedPaths(paths: Set<String>) {
        _browseSelectionState.update { it.copy(selectedPaths = paths) }
    }

    fun setQuickFilter(query: String, category: FileCategory?) {
        _browseListRaw.update { it.copy(quickFilterQuery = query, quickFilterCategory = category) }
        quickFilterJob?.cancel()
        if (query.isBlank() && category == null) {
            _browseListRaw.update { it.copy(quickFilteredEntries = null) }
            return
        }
        quickFilterJob = viewModelScope.launch(Dispatchers.Default) {
            val base = _browseListRaw.value.entries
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
            _browseListRaw.update { state ->
                if (state.quickFilterQuery == query && state.quickFilterCategory == category) {
                    state.copy(quickFilteredEntries = result)
                } else state
            }
        }
    }

    fun toggleMediaGrid() {
        val next = !_browseListRaw.value.isMediaGrid
        _browseListRaw.update { it.copy(isMediaGrid = next) }
        if (next && _browseFolderPrefs.value.viewMode == ViewMode.DETAILS) {
            changeViewMode(ViewMode.GRID)
        }
    }

    fun toggleFolderSpecificPref() {
        val path = _browseListRaw.value.currentPath
        if (path.startsWith("archive://")) return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = runCatching { database.getFolderPreference(path) }.getOrNull()
            if (existing != null) {
                runCatching { database.deleteFolderPreference(path) }
                _browseListRaw.update { if (it.currentPath == path) it.copy(hasCustomFolderPref = false) else it }
                loadDirectory(path, forceDiskRefresh = false)
            } else {
                val cur = _browseFolderPrefs.value
                runCatching {
                    database.saveFolderPreference(FolderPreference(path, cur.viewMode, cur.sortSpec, cur.showHidden))
                }
                _browseListRaw.update { if (it.currentPath == path) it.copy(hasCustomFolderPref = true) else it }
            }
        }
    }

    fun listSubfolders(parentPath: String): List<Pair<String, String>> {
        if (parentPath.isBlank()) return emptyList()
        if (parentPath.startsWith("archive://")) {
            if (parentPath == _browseListRaw.value.currentPath) {
                return _browseListRaw.value.entries
                    .filter { it.isDirectory }
                    .take(30)
                    .map { it.name to it.path }
            }
            val raw = parentPath.removePrefix("archive://")
            val sep = raw.indexOf("!/")
            val archivePath = if (sep >= 0) raw.substring(0, sep) else raw
            val inner = if (sep >= 0) raw.substring(sep + 2).trim('/') else ""
            val entries = runCatching {
                kotlinx.coroutines.runBlocking(Dispatchers.IO) {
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
        val showHidden = _browseFolderPrefs.value.showHidden
        return dir.listFiles()
            ?.asSequence()
            ?.filter { it.isDirectory && (showHidden || !it.name.startsWith(".")) }
            ?.sortedWith { a, b -> NaturalOrderComparator.compare(a.name, b.name) }
            ?.take(30)
            ?.map { it.name to it.absolutePath }
            ?.toList()
            ?: emptyList()
    }

    fun openArchiveAsTab(entry: FileEntry) {
        val virtualUri = "archive://${entry.path}"
        val newId = "tab_${UUID.randomUUID().toString().take(8)}"
        _browseListRaw.update {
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
        loadDirectory(virtualUri, forceDiskRefresh = true)
    }

    fun cycleBrowseTab(delta: Int) {
        val state = _browseListRaw.value
        val tabs = state.tabs
        if (tabs.size <= 1) return
        val idx = tabs.indexOfFirst { it.id == state.activeTabId }.takeIf { it >= 0 } ?: 0
        val nextIdx = ((idx + delta) % tabs.size + tabs.size) % tabs.size
        selectBrowseTab(tabs[nextIdx].id)
    }

    fun dropEntriesIntoFolder(sourcePaths: List<String>, targetFolderPath: String, isMove: Boolean) {
        if (sourcePaths.isEmpty() || targetFolderPath.isBlank()) return
        if (targetFolderPath.startsWith("archive://")) return
        val normalizedTarget = targetFolderPath.trimEnd('/')
        val validSources = sourcePaths.filter { src ->
            src != targetFolderPath && File(src).parent?.trimEnd('/') != normalizedTarget
        }
        if (validSources.isEmpty()) return
        val srcParent = File(validSources.first()).parent ?: _browseListRaw.value.currentPath
        clearSelection()
        clearSecondarySelection()
        executeTransfer(validSources, srcParent, targetFolderPath, isMove)
    }

    fun toggleSecondarySelect(path: String) {
        _browseListRaw.update { state ->
            val next = if (path in state.secondarySelectedPaths) {
                state.secondarySelectedPaths - path
            } else {
                state.secondarySelectedPaths + path
            }
            state.copy(secondarySelectedPaths = next)
        }
    }

    fun clearSecondarySelection() {
        _browseListRaw.update { it.copy(secondarySelectedPaths = emptySet()) }
    }

    fun copyOrMoveSecondaryToPrimary(move: Boolean) {
        val state = _browseListRaw.value
        val sources = state.secondarySelectedPaths.toList()
        if (sources.isEmpty()) return
        val srcDir = state.secondaryPath
        val destDir = state.currentPath
        if (srcDir == destDir || destDir.startsWith("archive://")) return
        clearSecondarySelection()
        executeTransfer(sources, srcDir, destDir, move)
    }

    fun minimizeAudioPlayer(entry: FileEntry, positionMs: Int, durationMs: Int, isPlaying: Boolean) {
        dismissPreview()
        stopMiniPlayerEngineOnly()
        miniAudioEntry = entry
        val player = MediaPlayer()
        miniMediaPlayer = player
        runCatching {
            if (entry.isSafUri) {
                player.setDataSource(context, Uri.parse(entry.path))
            } else {
                player.setDataSource(entry.path)
            }
            player.setOnPreparedListener { mp ->
                if (miniMediaPlayer !== mp) return@setOnPreparedListener
                val dur = mp.duration.takeIf { it > 0 } ?: durationMs.coerceAtLeast(1)
                val safePos = positionMs.coerceIn(0, dur)
                runCatching { mp.seekTo(safePos) }
                if (isPlaying) {
                    runCatching { mp.start() }
                }
                _audioMiniState.value = AudioMiniPlayerState(
                    filePath = entry.path,
                    title = entry.name,
                    artist = File(entry.parentPath).name,
                    isPlaying = isPlaying,
                    positionMs = safePos.toLong(),
                    durationMs = dur.toLong(),
                    isMinimized = true,
                )
                if (isPlaying) startMiniAudioTicker()
            }
            player.setOnCompletionListener { mp ->
                if (miniMediaPlayer !== mp) return@setOnCompletionListener
                miniAudioTickerJob?.cancel()
                _audioMiniState.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
            }
            player.prepareAsync()
        }.onFailure {
            closeMiniAudioPlayer()
        }
    }

    private fun startMiniAudioTicker() {
        miniAudioTickerJob?.cancel()
        miniAudioTickerJob = viewModelScope.launch {
            while (isActive) {
                val mp = miniMediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (!playing) break
                val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_audioMiniState.value.positionMs)
                _audioMiniState.update { it.copy(positionMs = pos, isPlaying = true) }
                delay(350L)
            }
        }
    }

    fun toggleMiniAudioPlayPause() {
        val mp = miniMediaPlayer ?: return
        val cur = _audioMiniState.value
        if (!cur.isActive) return
        if (cur.isPlaying) {
            runCatching { if (mp.isPlaying) mp.pause() }
            miniAudioTickerJob?.cancel()
            _audioMiniState.update { it.copy(isPlaying = false) }
        } else {
            runCatching { mp.start() }
            _audioMiniState.update { it.copy(isPlaying = true) }
            startMiniAudioTicker()
        }
    }

    fun expandMiniAudioPlayer() {
        val target = miniAudioEntry ?: return
        closeMiniAudioPlayer()
        openEntry(target)
    }

    fun closeMiniAudioPlayer() {
        stopMiniPlayerEngineOnly()
        miniAudioEntry = null
        _audioMiniState.value = AudioMiniPlayerState()
    }

    private fun stopMiniPlayerEngineOnly() {
        miniAudioTickerJob?.cancel()
        miniAudioTickerJob = null
        val old = miniMediaPlayer
        miniMediaPlayer = null
        if (old != null) {
            runCatching { if (old.isPlaying) old.stop() }
            runCatching { old.release() }
        }
    }

    suspend fun undoJournalRecordResult(record: FileOpJournalRecord): Result<Int> {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) {
            return Result.failure(IllegalStateException("Undo journal disabled"))
        }
        return withContext(container.dispatchers.io) {
            cleanupJournalCoordinator.undoOperationResult(record)
        }
    }

    fun redoJournalRecord(record: FileOpJournalRecord) {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) return
        cleanupJournalCoordinator.redoOperation(record)
    }

    suspend fun redoJournalRecordResult(record: FileOpJournalRecord): Result<Int> {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) {
            return Result.failure(IllegalStateException("Undo journal disabled"))
        }
        return withContext(container.dispatchers.io) {
            cleanupJournalCoordinator.redoOperationResult(record)
        }
    }

    fun loadOpenSourceLicenses() = diagnosticsCoordinator.loadOpenSourceLicenses()
    fun selectDiagnosticsPreset(preset: com.nexo.filemanager.core.diagnostics.BenchmarkPreset) =
        diagnosticsCoordinator.selectPreset(preset)
    fun runDiagnosticsBenchmark(
        preset: com.nexo.filemanager.core.diagnostics.BenchmarkPreset = diagnosticsCoordinator.benchmarkState.value.selectedPreset,
    ) = diagnosticsCoordinator.runBuiltInBenchmarks(preset)

    fun shareFile(filePath: String) {
        val file = File(filePath)
        if (!file.exists()) return
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(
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
            _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
        }
    }

    fun toggleVaultEntry(entry: FileEntry) {
        if (!isPluginEnabled(BuiltInPluginIds.SAFE_VAULT)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_safe_vault))
            return
        }
        viewModelScope.launch {
            val inVault = entry.path in appPrefs.value.vaultPaths
            if (inVault) {
                prefsRepo.removeVaultPath(entry.path)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_vault_removed)))
            } else {
                prefsRepo.addVaultPath(entry.path)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_vault_added)))
            }
        }
    }

    fun removeFromVault(path: String) {
        if (!isPluginEnabled(BuiltInPluginIds.SAFE_VAULT)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_safe_vault))
            return
        }
        viewModelScope.launch {
            prefsRepo.removeVaultPath(path)
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_vault_removed)))
        }
    }

    fun loadInstalledApps(includeSystem: Boolean = _showSystemApps.value) {
        if (!isPluginEnabled(BuiltInPluginIds.APP_MANAGER)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_app_manager))
            return
        }
        _showSystemApps.value = includeSystem
        viewModelScope.launch {
            _appsLoading.value = true
            _installedApps.value = appInventory.listLauncherApps(includeSystem)
            _appsLoading.value = false
        }
    }

    // -------------------------------------------------------------------------
    // Plugin Center & Web Server Management
    // -------------------------------------------------------------------------
    fun isPluginEnabled(pluginId: String): Boolean = pluginRegistry.isEnabled(pluginId)

    private fun emitPluginDisabledSnackbar(pluginName: String) {
        _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.plugin_disabled_message, pluginName)))
    }

    fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                prefsRepo.setPluginEnabled(pluginId, true)
                pluginRegistry.enable(pluginId)
            } else {
                runtimeManager.stopPluginRuntime(pluginId)
                pluginRegistry.disable(pluginId)
                prefsRepo.setPluginEnabled(pluginId, false)
            }
        }
    }

    fun selectActiveWebsiteProfile(profileId: String) {
        viewModelScope.launch {
            val profiles = appPrefs.value.websiteProfiles
            val target = profiles.firstOrNull { it.id == profileId } ?: return@launch
            val runningId = webServerEngine.status.value.activeProfileId
            if (webServerEngine.status.value.isRunning && runningId != null && runningId != profileId) {
                runtimeManager.stopWebServer()
            }
            prefsRepo.setActiveWebsiteProfileId(profileId)
            prefsRepo.cacheActiveWebProfileSync(target)
            webServerEngine.refreshDiagnostics(target.rootPath)
        }
    }

    fun saveWebsiteProfile(
        profile: WebsiteProfile,
        rawBasicAuthPassword: String? = null,
    ) {
        viewModelScope.launch {
            val sanitizedPort = profile.port.coerceIn(1024, 65535)
            val resolvedAuth = if (!rawBasicAuthPassword.isNullOrBlank()) {
                profile.authConfig.copy(
                    passwordSaltAndHash = WebAuthCredentialCodec.hashPassword(rawBasicAuthPassword)
                )
            } else {
                profile.authConfig
            }
            val normalized = profile.copy(
                port = sanitizedPort,
                authConfig = resolvedAuth,
                defaultDocument = profile.resolvedDefaultDocument(),
            )
            val currentList = appPrefs.value.websiteProfiles
            val updatedList = if (currentList.any { it.id == normalized.id }) {
                currentList.map { if (it.id == normalized.id) normalized else it }
            } else {
                currentList + normalized
            }
            val activeId = appPrefs.value.activeWebsiteProfileId.ifBlank { normalized.id }
            prefsRepo.saveWebsiteProfiles(updatedList, activeId = activeId)
            webServerEngine.refreshDiagnostics(normalized.rootPath)
        }
    }

    fun deleteWebsiteProfile(profileId: String) {
        viewModelScope.launch {
            if (webServerEngine.status.value.isRunning &&
                webServerEngine.status.value.activeProfileId == profileId
            ) {
                runtimeManager.stopWebServer()
            }
            val remaining = appPrefs.value.websiteProfiles.filterNot { it.id == profileId }
            val nextActive = if (appPrefs.value.activeWebsiteProfileId == profileId) {
                remaining.firstOrNull()?.id.orEmpty()
            } else {
                appPrefs.value.activeWebsiteProfileId
            }
            prefsRepo.saveWebsiteProfiles(remaining, activeId = nextActive)
        }
    }

    fun startWebServer(profileId: String? = null) {
        if (!isPluginEnabled(BuiltInPluginIds.WEB_SERVER)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_web_server))
            return
        }
        viewModelScope.launch {
            val profiles = appPrefs.value.websiteProfiles
            val targetId = profileId ?: appPrefs.value.activeWebsiteProfileId
            val target = profiles.firstOrNull { it.id == targetId } ?: profiles.firstOrNull()
            if (target == null) {
                _events.tryEmit(MainUiEvent.Snackbar("No website profile configured."))
                return@launch
            }
            // Enforce one active site at a time when switching profiles
            if (webServerEngine.status.value.isRunning) {
                runtimeManager.stopWebServer()
            }
            prefsRepo.setActiveWebsiteProfileId(target.id)
            prefsRepo.cacheActiveWebProfileSync(target)

            val rootDir = File(target.rootPath)
            if (!rootDir.exists()) {
                runCatching { rootDir.mkdirs() }
            }

            runtimeManager.startWebServer(target).onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun stopWebServer() {
        viewModelScope.launch {
            runtimeManager.stopWebServer()
            prefsRepo.setWebServerWasRunning(false)
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.webserver_msg_stopped)))
        }
    }

    fun refreshWebServerDiagnostics(rootPath: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val active = appPrefs.value.websiteProfiles.firstOrNull {
                it.id == appPrefs.value.activeWebsiteProfileId
            } ?: appPrefs.value.websiteProfiles.firstOrNull()
            webServerEngine.refreshDiagnostics(rootPath ?: active?.rootPath)
        }
    }

    fun createWebSqliteDatabase(rootPath: String, dbName: String) {
        if (!isPluginEnabled(BuiltInPluginIds.WEB_SERVER)) return
        viewModelScope.launch(Dispatchers.IO) {
            webServerEngine.createSqliteDatabaseFile(rootPath, dbName).onSuccess { file ->
                cacheEngine.invalidateDirectory(rootPath)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.webserver_msg_db_created, file.name)))
            }.onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun createSampleWebsiteFiles(rootPath: String, mode: WebHostingMode) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dir = File(rootPath).apply { mkdirs() }
                val indexHtml = File(dir, "index.html")
                if (!indexHtml.exists()) {
                    indexHtml.writeText(
                        """
                        <!doctype html>
                        <html lang="en">
                        <head><meta charset="utf-8"><title>Nexo Web Server</title></head>
                        <body style="font-family:sans-serif;padding:24px;">
                        <h1>Nexo File Web Server</h1>
                        <p>Static hosting is active from <code>${dir.absolutePath}</code>.</p>
                        </body>
                        </html>
                        """.trimIndent(),
                        Charsets.UTF_8,
                    )
                }
                if (mode == WebHostingMode.PHP) {
                    val indexPhp = File(dir, "index.php")
                    if (!indexPhp.exists()) {
                        indexPhp.writeText(
                            """
                            <?php
                            echo "<h1>Nexo PHP " . phpversion() . "</h1>";
                            echo "<p>PDO SQLite: " . (extension_loaded('pdo_sqlite') ? 'enabled' : 'disabled') . "</p>";
                            ?>
                            """.trimIndent(),
                            Charsets.UTF_8,
                        )
                    }
                }
            }.onSuccess {
                cacheEngine.invalidateDirectory(rootPath)
                webServerEngine.refreshDiagnostics(rootPath)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.webserver_msg_starter_created, rootPath)))
            }.onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun clearWebServerLogs() {
        webServerEngine.clearLogs()
    }

    fun backupInstalledApp(app: InstalledAppEntry) {
        viewModelScope.launch {
            val dest = appPrefs.value.archiveDirectory.ifBlank { "/storage/emulated/0/Download" }
            appInventory.backupApkToFolder(app, dest).onSuccess { file ->
                cacheEngine.invalidateDirectory(dest)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_apk_backed_up, file.absolutePath)))
            }.onFailure { err ->
                _events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error)))
            }
        }
    }

    fun shareInstalledApp(app: InstalledAppEntry) {
        runCatching { appInventory.shareAppApk(app) }
    }

    fun openAppInfo(app: InstalledAppEntry) {
        runCatching { appInventory.openAppInfoSettings(app.packageName) }
    }

    fun openAppDataFolder(app: InstalledAppEntry) {
        val target = "/storage/emulated/0/Android/data/${app.packageName}"
        loadDirectory(target, forceDiskRefresh = true)
        _events.tryEmit(MainUiEvent.NavigateToBrowse)
    }

    // -------------------------------------------------------------------------
    // OS Intents (ACTION_VIEW / ACTION_SEND / Home Shortcut Deep-Link)
    // -------------------------------------------------------------------------
    fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == DeveloperConsoleCoordinator.ACTION_OPEN_TERMINAL ||
            intent.getBooleanExtra(DeveloperConsoleCoordinator.EXTRA_OPEN_TERMINAL, false)
        ) {
            if (appPrefs.value.developerModeUnlocked) {
                _events.tryEmit(MainUiEvent.NavigateToDeveloperConsole)
            }
            return
        }
        val folderExtra = intent.getStringExtra(EXTRA_OPEN_FOLDER_PATH)
        if (!folderExtra.isNullOrBlank()) {
            loadDirectory(folderExtra, forceDiskRefresh = true)
            _events.tryEmit(MainUiEvent.NavigateToBrowse)
            return
        }

        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                viewModelScope.launch(Dispatchers.IO) {
                    val file = materializeUri(uri) ?: return@launch
                    val ext = FileClassifier.extractExtension(file.name, false)
                    val (cat, mime) = FileClassifier.classifyAndMimeNormalized(ext, false)
                    val entry = FileEntry(
                        volumeId = "intent",
                        parentPath = file.parent ?: "/storage/emulated/0/Download",
                        name = file.name,
                        path = file.absolutePath,
                        extension = ext,
                        sizeBytes = file.length(),
                        modifiedAtMillis = file.lastModified(),
                        isDirectory = false,
                        isHidden = false,
                        category = cat,
                        mimeType = mime,
                    )
                    if (archiveManager.isArchive(file.absolutePath)) {
                        browseArchiveContents(entry)
                    } else {
                        openEntry(entry)
                    }
                    _events.tryEmit(MainUiEvent.NavigateToBrowse)
                }
            }
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                } ?: return
                importSharedUrisToCurrentFolder(listOf(uri))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                } ?: return
                importSharedUrisToCurrentFolder(uris)
            }
        }
    }

    private fun importSharedUrisToCurrentFolder(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val destDirPath = _browseListRaw.value.currentPath.ifBlank { "/storage/emulated/0/Download" }
        viewModelScope.launch(Dispatchers.IO) {
            var count = 0
            for (uri in uris) {
                val destDir = File(destDirPath).apply { mkdirs() }
                val displayName = queryUriDisplayName(uri) ?: "shared_${System.currentTimeMillis()}"
                var target = File(destDir, displayName)
                var suffix = 1
                while (target.exists()) {
                    val base = displayName.substringBeforeLast('.')
                    val ext = if ('.' in displayName) ".${displayName.substringAfterLast('.')}" else ""
                    target = File(destDir, "${base}_$suffix$ext")
                    suffix++
                }
                val ok = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(target).use { out -> input.copyTo(out) }
                    }
                    target.exists()
                }.getOrDefault(false)
                if (ok) count++
            }
            if (count > 0) {
                cacheEngine.invalidateDirectory(destDirPath)
                loadDirectory(destDirPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_copied_items, count)))
                _events.tryEmit(MainUiEvent.NavigateToBrowse)
            }
        }
    }

    private fun materializeUri(uri: Uri): File? {
        if (uri.scheme == "file") {
            val f = File(uri.path ?: return null)
            if (f.exists() && f.canRead()) return f
        }
        val name = queryUriDisplayName(uri) ?: "opened_${System.currentTimeMillis()}"
        val cacheDir = File(context.cacheDir, "nexo_intent_files").apply { mkdirs() }
        val target = File(cacheDir, name)
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { out -> input.copyTo(out) }
            }
            if (target.exists()) target else null
        }.getOrNull()
    }

    private fun queryUriDisplayName(uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    override fun onCleared() {
        super.onCleared()
        developerConsoleCoordinator.release()
        stopMiniPlayerEngineOnly()
        shizukuManager.release()
        indexingEngine.stopWatching()
        database.close()
    }

    companion object {
        const val EXTRA_OPEN_FOLDER_PATH = "extra_open_folder_path"
    }
}
