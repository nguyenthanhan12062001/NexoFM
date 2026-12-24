package com.nexo.filemanager.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexo.filemanager.app.coordinators.ActiveFolderDisplayState
import com.nexo.filemanager.app.coordinators.AppManagerAndMiniPlayerCoordinator
import com.nexo.filemanager.app.coordinators.AppUpdateAndPreferencesCoordinator
import com.nexo.filemanager.app.coordinators.ArchiveOperationsCoordinator
import com.nexo.filemanager.app.coordinators.BrowseNavigationCoordinator
import com.nexo.filemanager.app.coordinators.BrowseTabsAndDualPaneCoordinator
import com.nexo.filemanager.app.coordinators.CleanupAndJournalCoordinator
import com.nexo.filemanager.app.coordinators.ClipboardPayload
import com.nexo.filemanager.app.coordinators.DiagnosticsAndBenchmarkCoordinator
import com.nexo.filemanager.app.coordinators.FileMutationAndTrashCoordinator
import com.nexo.filemanager.app.coordinators.FileSelectionAndShelfCoordinator
import com.nexo.filemanager.app.coordinators.IncomingIntentCoordinator
import com.nexo.filemanager.app.coordinators.NetworkAndWebServerCoordinator
import com.nexo.filemanager.app.coordinators.SearchAndStorageCoordinator
import com.nexo.filemanager.app.coordinators.VaultSecurityCoordinator
import com.nexo.filemanager.app.dev.DeveloperConsoleCoordinator
import com.nexo.filemanager.app.di.NexoAppContainer
import com.nexo.filemanager.app.plugins.BuiltInPluginCatalog
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.prefs.NexoSecurityManager
import com.nexo.filemanager.app.runtime.NexoRuntimeManager
import com.nexo.filemanager.core.cleanup.CleanupUiState
import com.nexo.filemanager.core.diagnostics.BenchmarkPreset
import com.nexo.filemanager.core.diagnostics.DiagnosticsBenchmarkUiState
import com.nexo.filemanager.core.diagnostics.OpenSourceLicenseItem
import com.nexo.filemanager.core.features.NexoFeatureFlagCatalog
import com.nexo.filemanager.core.flow.sampleWithTrailing
import com.nexo.filemanager.core.journal.FileOpJournalRecord
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.AudioMiniPlayerState
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.BrowseTabUi
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.HomeCategorySummary
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.InstalledAppEntry
import com.nexo.filemanager.core.model.LanConnectionConfig
import com.nexo.filemanager.core.model.LanFileEntry
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.model.NexoStorageCategory
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.StorageAnalysisSnapshot
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.core.model.WifiShareStatus
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.PluginRecord
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebRequestLogEntry
import com.nexo.filemanager.core.webserver.WebServerRuntimeStatus
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.designsystem.text.UiText
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.feature.browse.ArchiveViewerUiState
import com.nexo.filemanager.feature.browse.BrowseClipboardUi
import com.nexo.filemanager.feature.browse.BrowseDisplayPrefs
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.feature.browse.BrowseOverlayState
import com.nexo.filemanager.feature.browse.BrowseSelectionState
import com.nexo.filemanager.feature.browse.ShelfUiState
import com.nexo.filemanager.feature.home.HomeUiState
import com.nexo.filemanager.feature.home.LanBrowserUiState
import com.nexo.filemanager.feature.search.SearchUiState
import com.nexo.filemanager.feature.settings.SettingsUiState
import com.nexo.filemanager.fileaccess.ArchiveIsolationClient
import com.nexo.filemanager.fileaccess.CleanupScanner
import com.nexo.filemanager.fileaccess.FileAccessGateway
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import com.nexo.filemanager.fileaccess.GitHubAutoUpdater
import com.nexo.filemanager.fileaccess.PowerFileTools
import com.nexo.filemanager.fileaccess.ShizukuPathPolicy
import com.nexo.filemanager.fileaccess.WebServerEngine
import com.nexo.filemanager.index.IndexingEngine
import com.nexo.filemanager.orchestrator.FileErrorResolution
import com.nexo.filemanager.orchestrator.ManagedRuntimeRecord
import com.nexo.filemanager.orchestrator.RuntimeRegistry
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskRecord
import com.nexo.filemanager.orchestrator.TaskStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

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

data class NxVaultPromptUi(
    val entry: FileEntry,
    val isEncrypt: Boolean,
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

    private val _isAppLocked = MutableStateFlow(startupSnapshot.preferences.appLockEnabled)
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()

    private val _nxVaultPromptState = MutableStateFlow<NxVaultPromptUi?>(null)
    val nxVaultPromptState: StateFlow<NxVaultPromptUi?> = _nxVaultPromptState.asStateFlow()

    private val _showCleanupDialog = MutableStateFlow(false)
    val showCleanupDialog: StateFlow<Boolean> = _showCleanupDialog.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _browseListRaw = MutableStateFlow(
        BrowseListState(
            tabs = listOf(BrowseTabUi(id = "tab_1", title = "Internal", path = "/storage/emulated/0")),
            activeTabId = "tab_1",
        )
    )
    private val _browseSelectionState = MutableStateFlow(BrowseSelectionState())
    val browseSelectionState: StateFlow<BrowseSelectionState> = _browseSelectionState.asStateFlow()
    private val _browseFolderPrefs = MutableStateFlow(ActiveFolderDisplayState())
    private val _browseOverlayRaw = MutableStateFlow(BrowseOverlayState())
    private val _archiveViewerState = MutableStateFlow<ArchiveViewerUiState?>(null)
    val archiveViewerState: StateFlow<ArchiveViewerUiState?> = _archiveViewerState.asStateFlow()

    @Volatile private var isSearchScreenActive: Boolean = false
    @Volatile private var lastEnvRefreshAtMillis: Long = 0L
    @Volatile private var lastFgNotificationKey: String = ""
    @Volatile private var hasEvaluatedInitialAutoIndex: Boolean = false
    private var hasAutoCheckedUpdates: Boolean = false
    private var hasRunStorageHygiene: Boolean = false
    private var homeRefreshJob: Job? = null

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

    private val browseNavigationCoordinator: BrowseNavigationCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        BrowseNavigationCoordinator(
            context = context,
            container = container,
            gateway = gateway,
            powerTools = powerTools,
            cacheEngine = cacheEngine,
            database = database,
            indexingEngine = indexingEngine,
            orchestrator = orchestrator,
            archiveCoordinator = archiveCoordinator,
            appPrefs = appPrefs,
            volumes = _volumes,
            browseListRaw = _browseListRaw,
            browseSelectionState = _browseSelectionState,
            browseFolderPrefs = _browseFolderPrefs,
            browseOverlayRaw = _browseOverlayRaw,
            events = _events,
            scope = viewModelScope,
            isFlagEnabled = { flag -> isFlagEnabled(flag) },
            onCancelQuickFilter = { browseTabsCoordinator.cancelQuickFilter() },
            onApplyQuickFilter = { q, cat -> browseTabsCoordinator.setQuickFilter(q, cat) },
            onRefreshHomeLists = { refreshHomeLists() },
            onScheduleHomeListsRefresh = { scheduleHomeListsRefresh() },
            onPromptDecryptNxVault = { entry -> promptDecryptNxVault(entry) },
            onCloseMiniAudioPlayer = { appManagerMiniPlayerCoordinator.closeMiniAudioPlayer() },
            str = { resId, args -> str(resId, *args) },
        )
    }

    private val browseTabsCoordinator: BrowseTabsAndDualPaneCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        BrowseTabsAndDualPaneCoordinator(
            gateway = gateway,
            archiveManager = archiveManager,
            cacheEngine = cacheEngine,
            database = database,
            archiveCoordinator = archiveCoordinator,
            volumes = _volumes,
            browseListRaw = _browseListRaw,
            browseFolderPrefs = _browseFolderPrefs,
            browseOverlayRaw = _browseOverlayRaw,
            scope = viewModelScope,
            onLoadDirectory = { path, force -> loadDirectory(path, force) },
            onSortEntries = { entries, spec -> browseNavigationCoordinator.sortEntries(entries, spec) },
            onChangeViewMode = { mode -> changeViewMode(mode) },
            onCopyOrMoveSelected = { dest, move -> copyOrMoveSelected(dest, move) },
            onExecuteTransfer = { srcs, srcParent, dest, move ->
                fileMutationCoordinator.executeTransfer(srcs, srcParent, dest, move)
            },
        )
    }

    private val selectionShelfCoordinator = FileSelectionAndShelfCoordinator(
        context = context,
        fileOps = fileOps,
        browseListRaw = _browseListRaw,
        browseSelectionState = _browseSelectionState,
        browseFolderPrefs = _browseFolderPrefs,
        clipboard = _clipboard,
        events = _events,
        scope = viewModelScope,
        onExecuteTransfer = { srcs, srcParent, dest, move ->
            fileMutationCoordinator.executeTransfer(srcs, srcParent, dest, move)
        },
        onCompressSelected = { name, format, destDir, password, sources ->
            compressSelected(name, format, destDir, password, sources)
        },
        str = { resId, args -> str(resId, *args) },
    )

    private val fileMutationCoordinator: FileMutationAndTrashCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        FileMutationAndTrashCoordinator(
            context = context,
            prefsRepo = prefsRepo,
            orchestrator = orchestrator,
            fileOps = fileOps,
            powerTools = powerTools,
            cacheEngine = cacheEngine,
            database = database,
            cleanupJournalCoordinator = cleanupJournalCoordinator,
            appPrefs = appPrefs,
            volumes = _volumes,
            browseListRaw = _browseListRaw,
            browseSelectionState = _browseSelectionState,
            browseOverlayRaw = _browseOverlayRaw,
            searchState = _searchState,
            trashState = _trash,
            events = _events,
            scope = viewModelScope,
            isFlagEnabled = { flag -> isFlagEnabled(flag) },
            isSearchScreenActive = { isSearchScreenActive },
            onClearSelection = { selectionShelfCoordinator.clearSelection() },
            onClearSecondarySelection = { browseTabsCoordinator.clearSecondarySelection() },
            onLoadDirectory = { path, force -> loadDirectory(path, force) },
            onLoadSecondaryDirectory = { path -> browseTabsCoordinator.loadSecondaryDirectory(path) },
            onRefreshHomeLists = { refreshHomeLists() },
            onRefreshStorageBreakdown = { searchStorageCoordinator.refreshStorageBreakdownInternal() },
            onReRunSearch = { searchStorageCoordinator.reRunCurrentSearch() },
            str = { resId, args -> str(resId, *args) },
        )
    }

    private val searchStorageCoordinator: SearchAndStorageCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        SearchAndStorageCoordinator(
            context = context,
            prefsRepo = prefsRepo,
            orchestrator = orchestrator,
            storageRegistry = storageRegistry,
            fileOps = fileOps,
            cacheBudgetManager = cacheBudgetManager,
            cacheEngine = cacheEngine,
            storageAnalyzer = storageAnalyzer,
            database = database,
            indexingEngine = indexingEngine,
            autoUpdater = autoUpdater,
            cleanupJournalCoordinator = cleanupJournalCoordinator,
            appPrefs = appPrefs,
            volumes = _volumes,
            browseListRaw = _browseListRaw,
            searchState = _searchState,
            analyzerSnapshot = _analyzerSnapshot,
            storageBreakdown = _storageBreakdown,
            trashState = _trash,
            isAppLocked = _isAppLocked,
            events = _events,
            scope = viewModelScope,
            isFlagEnabled = { flag -> isFlagEnabled(flag) },
            onLoadDirectory = { path, force -> loadDirectory(path, force) },
            onRefreshHomeLists = { refreshHomeLists() },
            str = { resId, args -> str(resId, *args) },
        )
    }

    private val networkWebCoordinator: NetworkAndWebServerCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        NetworkAndWebServerCoordinator(
            prefsRepo = prefsRepo,
            orchestrator = orchestrator,
            lanManager = lanManager,
            runtimeManager = runtimeManager,
            webServerEngine = webServerEngine,
            cacheEngine = cacheEngine,
            appPrefs = appPrefs,
            browseListRaw = _browseListRaw,
            lanRawState = _lanRawState,
            events = _events,
            scope = viewModelScope,
            isPluginEnabled = { id -> isPluginEnabled(id) },
            emitPluginDisabledSnackbar = { name -> appManagerMiniPlayerCoordinator.emitPluginDisabledSnackbar(name) },
            volumeKeysForPaths = { paths -> fileMutationCoordinator.volumeKeysForPaths(paths) },
            onLoadDirectory = { path, force -> loadDirectory(path, force) },
            str = { resId, args -> str(resId, *args) },
        )
    }

    private val updateAndPrefsCoordinator: AppUpdateAndPreferencesCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        AppUpdateAndPreferencesCoordinator(
            context = context,
            prefsRepo = prefsRepo,
            autoUpdater = autoUpdater,
            orchestrator = orchestrator,
            fileOps = fileOps,
            shizukuManager = shizukuManager,
            cacheEngine = cacheEngine,
            database = database,
            appPrefs = _appPrefs,
            browseListRaw = _browseListRaw,
            browseFolderPrefs = _browseFolderPrefs,
            events = _events,
            scope = viewModelScope,
            onLoadDirectory = { path, force -> loadDirectory(path, force) },
            onEnrichFolderSizes = { path, entries, showHidden ->
                browseNavigationCoordinator.enrichFolderSizesIfEnabled(path, entries, showHidden)
            },
            onCancelFolderSizeJob = { browseNavigationCoordinator.cancelFolderSizeJob() },
            str = { resId, args -> str(resId, *args) },
        )
    }

    private val appManagerMiniPlayerCoordinator: AppManagerAndMiniPlayerCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        AppManagerAndMiniPlayerCoordinator(
            context = context,
            prefsRepo = prefsRepo,
            appInventory = appInventory,
            pluginRegistry = pluginRegistry,
            runtimeManager = runtimeManager,
            cacheEngine = cacheEngine,
            appPrefs = appPrefs,
            installedApps = _installedApps,
            appsLoading = _appsLoading,
            showSystemApps = _showSystemApps,
            audioMiniState = _audioMiniState,
            events = _events,
            scope = viewModelScope,
            onDismissPreview = { dismissPreview() },
            onOpenEntry = { entry -> openEntry(entry) },
            onLoadDirectory = { path, force -> loadDirectory(path, force) },
            str = { resId, args -> str(resId, *args) },
        )
    }

    private val incomingIntentCoordinator: IncomingIntentCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        IncomingIntentCoordinator(
            context = context,
            archiveManager = archiveManager,
            cacheEngine = cacheEngine,
            appPrefs = appPrefs,
            isPrefsReady = isPrefsReady,
            isAppLocked = isAppLocked,
            browseListRaw = _browseListRaw,
            events = _events,
            scope = viewModelScope,
            onLoadDirectory = { path, force -> loadDirectory(path, force) },
            onBrowseArchiveContents = { entry -> browseArchiveContents(entry) },
            onOpenEntry = { entry -> openEntry(entry) },
            str = { resId, args -> str(resId, *args) },
        )
    }

    val cleanupState: StateFlow<CleanupUiState> get() = cleanupJournalCoordinator.cleanupState
    val journalRecords: StateFlow<List<FileOpJournalRecord>> get() = cleanupJournalCoordinator.journalRecords
    val benchmarkState: StateFlow<DiagnosticsBenchmarkUiState> get() = diagnosticsCoordinator.benchmarkState
    val openSourceLicenses: StateFlow<List<OpenSourceLicenseItem>> get() = diagnosticsCoordinator.licenses
    val shelfState: StateFlow<ShelfUiState> get() = selectionShelfCoordinator.shelfState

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

    val clipboardCount: StateFlow<Int> = _clipboard
        .map { it?.paths?.size ?: 0 }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun currentBrowsePath(): String = _browseListRaw.value.currentPath
    fun hasActiveBrowseSelection(): Boolean = _browseSelectionState.value.selectedPaths.isNotEmpty()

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
        @Suppress("UNCHECKED_CAST") val vols = values[0] as List<StorageVolumeInfo>
        @Suppress("UNCHECKED_CAST") val pinned = values[1] as List<Pair<String, String>>
        @Suppress("UNCHECKED_CAST") val freq = values[2] as List<FileEntry>
        @Suppress("UNCHECKED_CAST") val rec = values[3] as List<FileEntry>
        val hasPerm = values[4] as Boolean
        val upd = values[5] as UpdateStatus
        val prefs = values[6] as NexoAppPreferences
        val shizuku = values[7] as ShizukuStatusSnapshot
        val wifi = values[8] as WifiShareStatus
        @Suppress("UNCHECKED_CAST") val plugins = values[9] as List<PluginRecord>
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
        @Suppress("UNCHECKED_CAST") val trash = values[2] as List<TrashEntry>
        val shizuku = values[3] as ShizukuStatusSnapshot
        val hasPerm = values[4] as Boolean
        @Suppress("UNCHECKED_CAST") val plugins = values[5] as List<PluginRecord>
        val breakdown = values[6] as NexoStorageBreakdown
        val diagState = values[7] as DiagnosticsBenchmarkUiState
        @Suppress("UNCHECKED_CAST") val licensesList = values[8] as List<OpenSourceLicenseItem>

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
            combine(_isPrefsReady, _isAppLocked) { ready, locked -> ready && !locked }
                .distinctUntilChanged()
                .filter { it }
                .collect { incomingIntentCoordinator.flushPendingIncomingIntent() }
        }
        viewModelScope.launch {
            var handledInitial = false
            prefsRepo.preferences.collect { loaded ->
                _appPrefs.value = loaded
                pluginRegistry.syncEnabledSet(loaded.disabledPluginIds)
                developerConsoleCoordinator.syncPreferences(loaded)
                if (!handledInitial) {
                    handledInitial = true
                    _isAppLocked.value = loaded.appLockEnabled && loaded.pinHash.isNotBlank()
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
                .collect { selected -> selectionShelfCoordinator.computeSelectionStatsAsync(selected) }
        }
        refreshEnvironmentAndIndex()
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

            loadDirectory(_browseListRaw.value.currentPath, forceDiskRefresh = forceActiveDirRefresh)

            val dbInitJob = launch(Dispatchers.IO) {
                runCatching { indexingEngine.refreshProgressFromDb() }
                runCatching { refreshHomeLists() }
                runCatching { purgeExpiredTrash() }
            }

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
                    searchStorageCoordinator.runStartupStorageHygiene()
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

    fun refreshActiveDirectory() {
        loadDirectory(_browseListRaw.value.currentPath, forceDiskRefresh = true)
    }

    fun onAppBackgrounded() = vaultSecurityCoordinator.onAppBackgrounded()

    fun onAppResumed() {
        vaultSecurityCoordinator.onAppForegrounded()
        val now = System.currentTimeMillis()
        val permChanged = storageRegistry.hasStoragePermission() != _hasPermission.value
        if (permChanged || now - lastEnvRefreshAtMillis >= 3_000L) {
            refreshEnvironmentAndIndex(forceActiveDirRefresh = permChanged)
        }
        updateAndPrefsCoordinator.resumePendingApkInstallIfAllowed()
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

    // Browse Navigation & Preview
    fun saveScrollPosition(path: String, index: Int, offset: Int) = browseNavigationCoordinator.saveScrollPosition(path, index, offset)
    fun getScrollPosition(path: String): Pair<Int, Int> = browseNavigationCoordinator.getScrollPosition(path)
    fun loadDirectory(path: String, forceDiskRefresh: Boolean = false) = browseNavigationCoordinator.loadDirectory(path, forceDiskRefresh)
    fun canNavigateUp(): Boolean = browseNavigationCoordinator.canNavigateUp()
    fun navigateUp(): Boolean = browseNavigationCoordinator.navigateUp()
    fun openEntry(entry: FileEntry) = browseNavigationCoordinator.openEntry(entry)
    fun changePreviewCharset(entry: FileEntry, charset: String) = browseNavigationCoordinator.changePreviewCharset(entry, charset)
    fun saveEditedTextFile(entry: FileEntry, content: String, charset: String) = browseNavigationCoordinator.saveEditedTextFile(entry, content, charset)
    fun inspectKeyStoreFile(entry: FileEntry, password: String?) = browseNavigationCoordinator.inspectKeyStoreFile(entry, password)
    fun loadHexPreview(entry: FileEntry) = browseNavigationCoordinator.loadHexPreview(entry)
    fun openWithSystem(entry: FileEntry) = browseNavigationCoordinator.openWithSystem(entry)
    fun dismissPreview() = browseNavigationCoordinator.dismissPreview()
    fun promptArchiveOrApkAction(entry: FileEntry) = browseNavigationCoordinator.promptArchiveOrApkAction(entry)
    fun dismissArchiveActionPrompt() = browseNavigationCoordinator.dismissArchiveActionPrompt()
    fun changeViewMode(mode: ViewMode) = browseNavigationCoordinator.changeViewMode(mode)
    fun changeSort(sortSpec: SortSpec) = browseNavigationCoordinator.changeSort(sortSpec)
    fun toggleShowHidden() = browseNavigationCoordinator.toggleShowHidden()
    fun togglePinCurrentFolder() = browseNavigationCoordinator.togglePinCurrentFolder()
    fun togglePinFolder(path: String) = browseNavigationCoordinator.togglePinFolder(path)

    // Tabs, Dual-Pane, Quick Filter & Folder Diff
    fun newBrowseTab() = browseTabsCoordinator.newBrowseTab()
    fun selectBrowseTab(tabId: String) = browseTabsCoordinator.selectBrowseTab(tabId)
    fun closeBrowseTab(tabId: String) = browseTabsCoordinator.closeBrowseTab(tabId)
    fun openArchiveAsTab(entry: FileEntry) = browseTabsCoordinator.openArchiveAsTab(entry)
    fun cycleBrowseTab(delta: Int) = browseTabsCoordinator.cycleBrowseTab(delta)
    fun toggleDualPane() = browseTabsCoordinator.toggleDualPane()
    fun setActivePane(pane: Int) = browseTabsCoordinator.setActivePane(pane)
    fun loadSecondaryDirectory(path: String) = browseTabsCoordinator.loadSecondaryDirectory(path)
    fun copyOrMoveToOtherPane(move: Boolean) = browseTabsCoordinator.copyOrMoveToOtherPane(move)
    fun compareDualPanes() = browseTabsCoordinator.compareDualPanes()
    fun dismissFolderDiff() = browseTabsCoordinator.dismissFolderDiff()
    fun copyMissingDiffItems(toRight: Boolean) = browseTabsCoordinator.copyMissingDiffItems(toRight)
    fun toggleSecondarySelect(path: String) = browseTabsCoordinator.toggleSecondarySelect(path)
    fun clearSecondarySelection() = browseTabsCoordinator.clearSecondarySelection()
    fun copyOrMoveSecondaryToPrimary(move: Boolean) = browseTabsCoordinator.copyOrMoveSecondaryToPrimary(move)
    fun setQuickFilter(query: String, category: FileCategory?) = browseTabsCoordinator.setQuickFilter(query, category)
    fun toggleMediaGrid() = browseTabsCoordinator.toggleMediaGrid()
    fun toggleFolderSpecificPref() = browseTabsCoordinator.toggleFolderSpecificPref()
    fun listSubfolders(parentPath: String): List<Pair<String, String>> = browseTabsCoordinator.listSubfolders(parentPath)

    // Selection, Clipboard, Shelf & File Sharing
    fun setSelectedPaths(paths: Set<String>) = selectionShelfCoordinator.setSelectedPaths(paths)
    fun toggleSelect(path: String) = selectionShelfCoordinator.toggleSelect(path)
    fun selectAll() = selectionShelfCoordinator.selectAll()
    fun invertSelection() = selectionShelfCoordinator.invertSelection()
    fun clearSelection() = selectionShelfCoordinator.clearSelection()
    fun rangeSelect() = selectionShelfCoordinator.rangeSelect()
    fun stageClipboardFromSelection(move: Boolean) = selectionShelfCoordinator.stageClipboardFromSelection(move)
    fun stageClipboardSingle(entry: FileEntry, move: Boolean) = selectionShelfCoordinator.stageClipboardSingle(entry, move)
    fun clearClipboard() = selectionShelfCoordinator.clearClipboard()
    fun pasteClipboardHere() = selectionShelfCoordinator.pasteClipboardHere()
    fun addSelectedToShelf() = selectionShelfCoordinator.addSelectedToShelf()
    fun addEntryToShelf(entry: FileEntry) = selectionShelfCoordinator.addEntryToShelf(entry)
    fun openShelf() = selectionShelfCoordinator.openShelf()
    fun dismissShelf() = selectionShelfCoordinator.dismissShelf()
    fun removeFromShelf(path: String) = selectionShelfCoordinator.removeFromShelf(path)
    fun clearShelf() = selectionShelfCoordinator.clearShelf()
    fun transferShelfToCurrentFolder(move: Boolean) = selectionShelfCoordinator.transferShelfToCurrentFolder(move)
    fun shareShelf() = selectionShelfCoordinator.shareShelf()
    fun compressShelf(name: String, format: String, destDir: String, password: String? = null) = selectionShelfCoordinator.compressShelf(name, format, destDir, password)
    fun shareSelected() = selectionShelfCoordinator.shareSelected()
    fun shareEntry(entry: FileEntry) = selectionShelfCoordinator.shareEntry(entry)
    fun copyPathToClipboard(path: String) = selectionShelfCoordinator.copyPathToClipboard(path)
    fun shareFile(filePath: String) = selectionShelfCoordinator.shareFile(filePath)

    // File Mutations, Trash & Power Tools
    fun createFolder(name: String) = fileMutationCoordinator.createFolder(name)
    fun createEmptyFile(name: String) = fileMutationCoordinator.createEmptyFile(name)
    fun renameEntry(entry: FileEntry, newName: String) = fileMutationCoordinator.renameEntry(entry, newName)
    fun copyOrMoveSelected(destinationDir: String, move: Boolean) = fileMutationCoordinator.copyOrMoveSelected(destinationDir, move)
    fun copyOrMoveSingle(entry: FileEntry, destinationDir: String, move: Boolean) = fileMutationCoordinator.copyOrMoveSingle(entry, destinationDir, move)
    fun dropEntriesIntoFolder(sourcePaths: List<String>, targetFolderPath: String, isMove: Boolean) = fileMutationCoordinator.dropEntriesIntoFolder(sourcePaths, targetFolderPath, isMove)
    fun resolveFileConflict(resolution: FileErrorResolution, applyToAll: Boolean) = fileMutationCoordinator.resolveFileConflict(resolution, applyToAll)
    fun deleteSelectedToTrash() = fileMutationCoordinator.deleteSelectedToTrash()
    fun deleteEntryToTrash(entry: FileEntry) = fileMutationCoordinator.deleteEntryToTrash(entry)
    fun undoLastTrash() = fileMutationCoordinator.undoLastTrash()
    fun restoreTrashItem(item: TrashEntry) = fileMutationCoordinator.restoreTrashItem(item)
    fun deleteTrashForever(item: TrashEntry) = fileMutationCoordinator.deleteTrashForever(item)
    fun restoreAllTrash() = fileMutationCoordinator.restoreAllTrash()
    fun clearAllTrash() = fileMutationCoordinator.clearAllTrash()
    fun setEntryTagColor(entry: FileEntry, tagColor: Int) = fileMutationCoordinator.setEntryTagColor(entry, tagColor)
    fun loadDeepProperties(entry: FileEntry) = fileMutationCoordinator.loadDeepProperties(entry)
    fun dismissDeepProperties() = fileMutationCoordinator.dismissDeepProperties()
    fun computeEntryChecksums(entry: FileEntry) = fileMutationCoordinator.computeEntryChecksums(entry)
    fun applyEntryChmod(entry: FileEntry, octalMode: Int) = fileMutationCoordinator.applyEntryChmod(entry, octalMode)
    fun executeBatchRename(items: List<BatchRenamePreviewItem>) = fileMutationCoordinator.executeBatchRename(items)
    fun pinFolderShortcut(entry: FileEntry) = fileMutationCoordinator.pinFolderShortcut(entry)

    // Archive Operations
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

    fun extractArchive(archivePath: String, destDir: String, password: String? = archiveCoordinator.passwordFor(archivePath)) =
        archiveCoordinator.extractArchive(archivePath, destDir, password)
    fun browseArchiveContents(entry: FileEntry, password: String? = archiveCoordinator.passwordFor(entry.path)) =
        archiveCoordinator.browseArchiveContents(entry, password)
    fun openArchiveEntry(archivePath: String, entry: ArchiveEntry, password: String? = archiveCoordinator.passwordFor(archivePath)) =
        archiveCoordinator.openArchiveEntry(archivePath, entry, password)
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
    ) = archiveCoordinator.extractSelectedFromArchive(archivePath, selectedPaths, stripPrefix, destDir, removeAfterExtract, password)
    fun deleteZipEntries(archivePath: String, selectedPaths: List<String>, password: String? = archiveCoordinator.passwordFor(archivePath)) =
        archiveCoordinator.deleteZipEntries(archivePath, selectedPaths, password)
    fun copyOrMoveInsideZip(
        archivePath: String,
        selectedPaths: List<String>,
        sourceSubPath: String,
        targetFolderInZip: String,
        isMove: Boolean,
        password: String? = archiveCoordinator.passwordFor(archivePath),
    ) = archiveCoordinator.copyOrMoveInsideZip(archivePath, selectedPaths, sourceSubPath, targetFolderInZip, isMove, password)
    fun pasteClipboardIntoZip(archivePath: String, targetFolderInZip: String, password: String? = archiveCoordinator.passwordFor(archivePath)) {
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

    // Search, Indexing, Analyzer & Storage Hygiene
    fun openSearchFromBrowse() = searchStorageCoordinator.openSearchFromBrowse()
    fun updateSearchQuery(newQuery: String) = searchStorageCoordinator.updateSearchQuery(newQuery)
    fun updateSearchScope(newScope: SearchScope) = searchStorageCoordinator.updateSearchScope(newScope)
    fun toggleSearchFilterToken(token: String) = searchStorageCoordinator.toggleSearchFilterToken(token)
    fun openCategorySearch(category: FileCategory) = searchStorageCoordinator.openCategorySearch(category)
    fun openRecentFilesSearch() = searchStorageCoordinator.openRecentFilesSearch()
    fun clearSearchHistory() = searchStorageCoordinator.clearSearchHistory()
    fun startBackgroundIndex(rebuild: Boolean, volumes: List<StorageVolumeInfo> = _volumes.value, ignoreMtimeCache: Boolean = false) =
        searchStorageCoordinator.startBackgroundIndex(rebuild, volumes, ignoreMtimeCache)
    fun refreshStorageBreakdown() = searchStorageCoordinator.refreshStorageBreakdown()
    internal suspend fun purgeExpiredTrash() = searchStorageCoordinator.purgeExpiredTrash()
    fun runStorageAnalysis(rootPath: String = _volumes.value.firstOrNull()?.rootPath ?: "/storage/emulated/0", forceFullScan: Boolean = false) =
        searchStorageCoordinator.runStorageAnalysis(rootPath, forceFullScan)
    fun scanAnalyzerDuplicates(rootPath: String = _analyzerSnapshot.value.rootPath) = searchStorageCoordinator.scanAnalyzerDuplicates(rootPath)
    fun cancelStorageAnalysis() = searchStorageCoordinator.cancelStorageAnalysis()
    fun cleanAllDuplicates() = searchStorageCoordinator.cleanAllDuplicates()
    fun cleanEmptyFolders() = searchStorageCoordinator.cleanEmptyFolders()
    fun deleteAnalyzerPaths(paths: List<String>) = searchStorageCoordinator.deleteAnalyzerPaths(paths)
    fun clearAppCache() = searchStorageCoordinator.clearAppCache()
    fun clearAllRegenerableCaches() = searchStorageCoordinator.clearAllRegenerableCaches()
    fun clearStorageCategory(category: NexoStorageCategory) = searchStorageCoordinator.clearStorageCategory(category)
    fun wipeAllAppData(includeSafeVault: Boolean = false) = searchStorageCoordinator.wipeAllAppData(includeSafeVault)
    fun onTrimMemoryLevel(level: Int) = searchStorageCoordinator.onTrimMemoryLevel(level)

    // Wi-Fi Share, LAN & Web Server
    fun startWifiShare(rootDir: String, pinCode: String) = networkWebCoordinator.startWifiShare(rootDir, pinCode)
    fun stopWifiShare() = networkWebCoordinator.stopWifiShare()
    fun addLanServer(config: LanConnectionConfig) = networkWebCoordinator.addLanServer(config)
    fun deleteLanServer(id: String) = networkWebCoordinator.deleteLanServer(id)
    fun connectLanServer(config: LanConnectionConfig) = networkWebCoordinator.connectLanServer(config)
    fun disconnectLanServer() = networkWebCoordinator.disconnectLanServer()
    fun openLanDir(remotePath: String) = networkWebCoordinator.openLanDir(remotePath)
    fun navigateLanUp() = networkWebCoordinator.navigateLanUp()
    fun refreshLanDir() = networkWebCoordinator.refreshLanDir()
    fun downloadLanFile(entry: LanFileEntry) = networkWebCoordinator.downloadLanFile(entry)
    fun uploadLocalFileToLan(localPath: String) = networkWebCoordinator.uploadLocalFileToLan(localPath)
    fun createLanFolder(folderName: String) = networkWebCoordinator.createLanFolder(folderName)
    fun deleteLanEntry(entry: LanFileEntry) = networkWebCoordinator.deleteLanEntry(entry)
    fun selectActiveWebsiteProfile(profileId: String) = networkWebCoordinator.selectActiveWebsiteProfile(profileId)
    fun saveWebsiteProfile(profile: WebsiteProfile, rawBasicAuthPassword: String? = null) = networkWebCoordinator.saveWebsiteProfile(profile, rawBasicAuthPassword)
    fun deleteWebsiteProfile(profileId: String) = networkWebCoordinator.deleteWebsiteProfile(profileId)
    fun startWebServer(profileId: String? = null) = networkWebCoordinator.startWebServer(profileId)
    fun stopWebServer() = networkWebCoordinator.stopWebServer()
    fun refreshWebServerDiagnostics(rootPath: String? = null) = networkWebCoordinator.refreshWebServerDiagnostics(rootPath)
    fun createWebSqliteDatabase(rootPath: String, dbName: String) = networkWebCoordinator.createWebSqliteDatabase(rootPath, dbName)
    fun createSampleWebsiteFiles(rootPath: String, mode: WebHostingMode) = networkWebCoordinator.createSampleWebsiteFiles(rootPath, mode)
    fun clearWebServerLogs() = networkWebCoordinator.clearWebServerLogs()

    // Updates, Permissions, Fonts & Onboarding
    fun checkUpdates() = updateAndPrefsCoordinator.checkUpdates()
    fun setUpdateChannel(channel: UpdateChannel) = updateAndPrefsCoordinator.setUpdateChannel(channel)
    fun downloadUpdate(available: UpdateStatus.UpdateAvailable) = updateAndPrefsCoordinator.downloadUpdate(available)
    fun installUpdateApk(apkFile: File) = updateAndPrefsCoordinator.installUpdateApk(apkFile)
    fun clearUpdateCache() = updateAndPrefsCoordinator.clearUpdateCache()
    fun openExternalUrl(url: String) = updateAndPrefsCoordinator.openExternalUrl(url)
    fun completeOnboarding() = updateAndPrefsCoordinator.completeOnboarding()
    fun markFeatureDiscovered(feature: String) = updateAndPrefsCoordinator.markFeatureDiscovered(feature)
    fun replayOnboarding() = updateAndPrefsCoordinator.replayOnboarding()
    fun buildAllFilesAccessIntent(): Intent? = updateAndPrefsCoordinator.buildAllFilesAccessIntent()
    fun requestShizukuPermission() = updateAndPrefsCoordinator.requestShizukuPermission()
    fun openShizukuApp() = updateAndPrefsCoordinator.openShizukuApp()
    fun setUseShizuku(enabled: Boolean) = updateAndPrefsCoordinator.setUseShizuku(enabled)
    suspend fun importCustomFont(slot: CustomFontSlot, uriString: String): UiText = updateAndPrefsCoordinator.importCustomFont(slot, uriString)
    suspend fun clearCustomFontSlot(slot: CustomFontSlot) = updateAndPrefsCoordinator.clearCustomFontSlot(slot)
    suspend fun resetCustomFont(): UiText = updateAndPrefsCoordinator.resetCustomFont()
    fun setShowHiddenFiles(v: Boolean) = updateAndPrefsCoordinator.setShowHiddenFiles(v)
    fun setDefaultViewMode(v: String) = updateAndPrefsCoordinator.setDefaultViewMode(v)
    fun setShowFolderSizes(v: Boolean) = updateAndPrefsCoordinator.setShowFolderSizes(v)
    fun toggleShowFolderSizes() = updateAndPrefsCoordinator.toggleShowFolderSizes()

    // Simple Preferences Setters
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
    fun setShowFileSize(v: Boolean) { viewModelScope.launch { prefsRepo.setShowFileSize(v) } }
    fun setShowFileDate(v: Boolean) { viewModelScope.launch { prefsRepo.setShowFileDate(v) } }
    fun setShowFileTime(v: Boolean) { viewModelScope.launch { prefsRepo.setShowFileTime(v) } }
    fun setShowThumbnails(v: Boolean) { viewModelScope.launch { prefsRepo.setShowThumbnails(v) } }
    fun setPdfThumbnails(v: Boolean) { viewModelScope.launch { prefsRepo.setPdfThumbnails(v) } }
    fun setVideoThumbnails(v: Boolean) { viewModelScope.launch { prefsRepo.setVideoThumbnails(v) } }
    fun setMusicArtwork(v: Boolean) { viewModelScope.launch { prefsRepo.setMusicArtwork(v) } }
    fun setApkIcons(v: Boolean) { viewModelScope.launch { prefsRepo.setApkIcons(v) } }
    fun setTrashRetentionDays(days: Int) { viewModelScope.launch { prefsRepo.setTrashRetentionDays(days) } }
    fun setOpenFilesDirectlyFromArchive(v: Boolean) { viewModelScope.launch { prefsRepo.setOpenFilesDirectlyFromArchive(v) } }
    fun setSevenZipCompressionLevel(v: Int) { viewModelScope.launch { prefsRepo.setSevenZipCompressionLevel(v) } }
    fun setZipCompressionLevel(v: Int) { viewModelScope.launch { prefsRepo.setZipCompressionLevel(v) } }
    fun setForceAllCompressionLevels(v: Boolean) { viewModelScope.launch { prefsRepo.setForceAllCompressionLevels(v) } }
    fun setDefaultCharacterEncoding(v: String) { viewModelScope.launch { prefsRepo.setDefaultCharacterEncoding(v) } }
    fun setCompressionParallelism(v: Int) { viewModelScope.launch { prefsRepo.setCompressionParallelism(v) } }
    fun setSevenZipMethod(v: String) { viewModelScope.launch { prefsRepo.setSevenZipMethod(v) } }
    fun setSolidCompression(v: Boolean) { viewModelScope.launch { prefsRepo.setSolidCompression(v) } }
    fun setCombinePipelineOperations(v: Boolean) { viewModelScope.launch { prefsRepo.setCombinePipelineOperations(v) } }

    // Security, Vault, Cleanup, Journal & Diagnostics
    fun unlockWithPin(pin: String): Boolean = vaultSecurityCoordinator.unlockWithPin(pin)
    fun unlockWithBiometricsSucceeded() = vaultSecurityCoordinator.unlockWithBiometricsSucceeded()
    fun setAppLockEnabled(enabled: Boolean) { viewModelScope.launch { prefsRepo.setAppLockEnabled(enabled) } }
    fun setBiometricUnlockEnabled(enabled: Boolean) { viewModelScope.launch { prefsRepo.setBiometricUnlockEnabled(enabled) } }
    fun setVaultAutoLockTimeoutMinutes(minutes: Int) { viewModelScope.launch { prefsRepo.setVaultAutoLockTimeoutMinutes(minutes) } }
    fun setFeatureFlag(flagId: String, enabled: Boolean) { viewModelScope.launch { prefsRepo.setFeatureFlagOverride(flagId, enabled) } }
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
    fun dismissNxVaultPrompt() { _nxVaultPromptState.value = null }
    fun confirmNxVaultPassphrase(passphrase: String) {
        val prompt = _nxVaultPromptState.value ?: return
        _nxVaultPromptState.value = null
        val targetParent = prompt.entry.parentPath.ifBlank { currentBrowsePath() }
        if (prompt.isEncrypt) {
            val destVault = File(targetParent, "${prompt.entry.name}.nxvault").absolutePath
            vaultSecurityCoordinator.encryptToNxVault(listOf(prompt.entry.path), destVault, passphrase)
        } else {
            vaultSecurityCoordinator.decryptNxVault(prompt.entry.path, targetParent, passphrase)
        }
    }
    fun openCleanupModal() {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_CONFIRMED_CLEANUP)) return
        _showCleanupDialog.value = true
        val root = _volumes.value.firstOrNull()?.rootPath ?: "/storage/emulated/0"
        cleanupJournalCoordinator.scanCleanup(root, appPrefs.value.vaultPaths)
    }
    fun dismissCleanupModal() { _showCleanupDialog.value = false }
    fun toggleCleanupCandidate(path: String) = cleanupJournalCoordinator.toggleCandidateSelection(path)
    fun selectAllCleanupCandidates(selectAll: Boolean) = cleanupJournalCoordinator.selectAllCandidates(selectAll)
    fun setCleanupMoveToTrash(moveToTrash: Boolean) = cleanupJournalCoordinator.setMoveToTrash(moveToTrash)
    fun executeConfirmedCleanup() = cleanupJournalCoordinator.executeConfirmedCleanup()
    fun undoJournalRecord(record: FileOpJournalRecord) {
        if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) cleanupJournalCoordinator.undoOperation(record)
    }
    fun undoJournalRecordById(id: Long) {
        if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) cleanupJournalCoordinator.undoOperationById(id)
    }
    fun undoLatestAction() {
        if (fileMutationCoordinator.hasUndoableTrash()) {
            undoLastTrash()
        } else if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) {
            cleanupJournalCoordinator.undoLatestCommitted()
        }
    }
    suspend fun undoJournalRecordResult(record: FileOpJournalRecord): Result<Int> {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) {
            return Result.failure(IllegalStateException("Undo journal disabled"))
        }
        return withContext(container.dispatchers.io) { cleanupJournalCoordinator.undoOperationResult(record) }
    }
    fun redoJournalRecord(record: FileOpJournalRecord) {
        if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) cleanupJournalCoordinator.redoOperation(record)
    }
    suspend fun redoJournalRecordResult(record: FileOpJournalRecord): Result<Int> {
        if (!isFlagEnabled(NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL)) {
            return Result.failure(IllegalStateException("Undo journal disabled"))
        }
        return withContext(container.dispatchers.io) { cleanupJournalCoordinator.redoOperationResult(record) }
    }
    fun loadOpenSourceLicenses() = diagnosticsCoordinator.loadOpenSourceLicenses()
    fun selectDiagnosticsPreset(preset: BenchmarkPreset) = diagnosticsCoordinator.selectPreset(preset)
    fun runDiagnosticsBenchmark(preset: BenchmarkPreset = diagnosticsCoordinator.benchmarkState.value.selectedPreset) =
        diagnosticsCoordinator.runBuiltInBenchmarks(preset)

    // Plugins, Safe Vault, App Manager & Mini Audio Player
    fun isPluginEnabled(pluginId: String): Boolean = appManagerMiniPlayerCoordinator.isPluginEnabled(pluginId)
    fun setPluginEnabled(pluginId: String, enabled: Boolean) = appManagerMiniPlayerCoordinator.setPluginEnabled(pluginId, enabled)
    fun toggleVaultEntry(entry: FileEntry) = appManagerMiniPlayerCoordinator.toggleVaultEntry(entry)
    fun removeFromVault(path: String) = appManagerMiniPlayerCoordinator.removeFromVault(path)
    fun loadInstalledApps(includeSystem: Boolean = _showSystemApps.value) = appManagerMiniPlayerCoordinator.loadInstalledApps(includeSystem)
    fun backupInstalledApp(app: InstalledAppEntry) = appManagerMiniPlayerCoordinator.backupInstalledApp(app)
    fun shareInstalledApp(app: InstalledAppEntry) = appManagerMiniPlayerCoordinator.shareInstalledApp(app)
    fun openAppInfo(app: InstalledAppEntry) = appManagerMiniPlayerCoordinator.openAppInfo(app)
    fun openAppDataFolder(app: InstalledAppEntry) = appManagerMiniPlayerCoordinator.openAppDataFolder(app)
    fun minimizeAudioPlayer(entry: FileEntry, positionMs: Int, durationMs: Int, isPlaying: Boolean) =
        appManagerMiniPlayerCoordinator.minimizeAudioPlayer(entry, positionMs, durationMs, isPlaying)
    fun toggleMiniAudioPlayPause() = appManagerMiniPlayerCoordinator.toggleMiniAudioPlayPause()
    fun expandMiniAudioPlayer() = appManagerMiniPlayerCoordinator.expandMiniAudioPlayer()
    fun closeMiniAudioPlayer() = appManagerMiniPlayerCoordinator.closeMiniAudioPlayer()

    // OS Intents
    fun handleIncomingIntent(intent: Intent?) = incomingIntentCoordinator.handleIncomingIntent(intent)
    internal fun materializeUri(uri: Uri): File? = incomingIntentCoordinator.materializeUri(uri)
    internal fun queryUriDisplayName(uri: Uri): String? = incomingIntentCoordinator.queryUriDisplayName(uri)
    internal fun sanitizeIncomingFileName(rawName: String?, fallbackPrefix: String = "file"): String =
        incomingIntentCoordinator.sanitizeIncomingFileName(rawName, fallbackPrefix)

    override fun onCleared() {
        super.onCleared()
        developerConsoleCoordinator.release()
        appManagerMiniPlayerCoordinator.stopMiniPlayerEngineOnly()
        shizukuManager.release()
        indexingEngine.stopWatching()
        database.close()
    }

    companion object {
        const val EXTRA_OPEN_FOLDER_PATH = "extra_open_folder_path"
    }
}
