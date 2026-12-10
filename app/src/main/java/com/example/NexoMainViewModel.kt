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
import com.example.plugins.BuiltInPluginCatalog
import com.example.prefs.NexoAppPreferences
import com.example.prefs.NexoPreferencesRepository
import com.example.prefs.NexoSecurityManager
import com.example.runtime.NexoRuntimeManager
import coil.imageLoader
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.designsystem.components.NexoThumbnailCache
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.BrowseTabUi
import com.nexo.filemanager.core.model.DeepFileProperties
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.FolderDiffItem
import com.nexo.filemanager.core.model.FolderDiffSnapshot
import com.nexo.filemanager.core.model.FolderDiffStatus
import com.nexo.filemanager.core.model.FolderPreference
import com.nexo.filemanager.core.model.InstalledAppEntry
import com.nexo.filemanager.core.model.LanConnectionConfig
import com.nexo.filemanager.core.model.LanFileEntry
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
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.core.webserver.WebAuthCredentialCodec
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebRequestLogEntry
import com.nexo.filemanager.core.webserver.WebServerRuntimeStatus
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.feature.browse.BrowseClipboardUi
import com.nexo.filemanager.feature.browse.BrowseUiState
import com.nexo.filemanager.feature.browse.ConflictPromptUi
import com.nexo.filemanager.feature.home.HomeUiState
import com.nexo.filemanager.feature.home.LanBrowserUiState
import com.nexo.filemanager.feature.search.SearchUiState
import com.nexo.filemanager.feature.settings.SettingsUiState
import com.nexo.filemanager.fileaccess.AppInventoryManager
import com.nexo.filemanager.fileaccess.ArchiveManager
import com.nexo.filemanager.fileaccess.ArchivePasswordRequiredException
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

sealed interface MainUiEvent {
    data class Snackbar(val message: String, val withUndoTrash: Boolean = false) : MainUiEvent
    data object NavigateToBrowse : MainUiEvent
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
    val storageAnalyzer = StorageAnalyzerEngine()
    val powerTools = PowerFileTools(
        context = context,
        shizukuManager = shizukuManager,
        isShizukuEnabled = { appPrefs.value.useShizuku },
        fileOps = fileOps,
    )
    val appInventory = AppInventoryManager(context)
    val lanManager = LanNetworkManager()

    private val sqliteDriver: SQLiteDriver = runCatching {
        BundledSQLiteDriver()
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
    private val _clipboard = MutableStateFlow<ClipboardPayload?>(null)
    private val _analyzerSnapshot = MutableStateFlow(StorageAnalysisSnapshot())
    val analyzerSnapshot: StateFlow<StorageAnalysisSnapshot> = _analyzerSnapshot.asStateFlow()

    val wifiShareStatus: StateFlow<WifiShareStatus> = WifiTransferService.server.status

    val pluginRegistry = PluginRegistry()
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

    private val folderScrollPositions = ConcurrentHashMap<String, Pair<Int, Int>>()
    private var archivePasswordsByPath = ConcurrentHashMap<String, String>()
    private var analyzerScanJob: Job? = null
    private var folderSizeJob: Job? = null
    @Volatile
    private var lastEnvRefreshAtMillis: Long = 0L
    @Volatile
    private var lastFgNotificationKey: String = ""
    @Volatile
    private var hasEvaluatedInitialAutoIndex: Boolean = false

    val shizukuStatus: StateFlow<ShizukuStatusSnapshot> = combine(
        shizukuManager.state,
        appPrefs,
    ) { raw, prefs ->
        raw.copy(useShizuku = prefs.useShizuku)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ShizukuStatusSnapshot())

    private val _browseState = MutableStateFlow(
        BrowseUiState(
            tabs = listOf(BrowseTabUi(id = "tab_1", title = "Internal", path = "/storage/emulated/0")),
            activeTabId = "tab_1",
        )
    )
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
            vaultPaths = prefs.vaultPaths,
            isSafeVaultEnabled = BuiltInPluginIds.SAFE_VAULT !in prefs.disabledPluginIds,
            showFolderSizes = prefs.showFolderSizes,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BrowseUiState())

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    val tasksState: StateFlow<List<TaskRecord>> = orchestrator.tasks

    private var lastTrashedUndoItems: List<TrashEntry> = emptyList()
    private var pendingInstallApk: File? = null
    private var hasAutoCheckedUpdates: Boolean = false
    private var hasRunStorageHygiene: Boolean = false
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
        wifiShareStatus,
        pluginRecords,
        webServerStatus,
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
        val wifi = values[9] as WifiShareStatus
        @Suppress("UNCHECKED_CAST")
        val plugins = values[10] as List<PluginRecord>
        val webStatus = values[11] as WebServerRuntimeStatus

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
            isWifiShareRunning = wifi.isRunning,
            isWebServerRunning = webStatus.isRunning,
            enabledPlugins = plugins.filter { it.enabled },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    val settingsState: StateFlow<SettingsUiState> = combine(
        appPrefs,
        autoUpdater.status,
        _trash,
        shizukuStatus,
        indexingEngine.progress,
        _hasPermission,
        pluginRecords,
    ) { values ->
        val prefs = values[0] as NexoAppPreferences
        val upd = values[1] as UpdateStatus
        @Suppress("UNCHECKED_CAST")
        val trash = values[2] as List<TrashEntry>
        val shizuku = values[3] as ShizukuStatusSnapshot
        val idxProg = values[4] as com.nexo.filemanager.core.model.IndexProgress
        val hasPerm = values[5] as Boolean
        @Suppress("UNCHECKED_CAST")
        val plugins = values[6] as List<PluginRecord>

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

            appLockEnabled = prefs.appLockEnabled,
            biometricUnlockEnabled = prefs.biometricUnlockEnabled,
            hasPinConfigured = prefs.pinHash.isNotBlank(),
            securityQuestionSummary = prefs.securityQuestion,
            vaultItemCount = prefs.vaultPaths.size,

            enabledPluginCount = plugins.count { it.enabled },
            totalPluginCount = plugins.size,
            isSafeVaultEnabled = BuiltInPluginIds.SAFE_VAULT !in prefs.disabledPluginIds,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsUiState())

    val trashCount: StateFlow<Int> = combine(_trash) { it.first().size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    init {
        runBlocking {
            BuiltInPluginCatalog.registerAll(
                registry = pluginRegistry,
                disabledPluginIds = startupSnapshot.preferences.disabledPluginIds,
                onStopWifiTransfer = { runtimeManager.stopWifiTransfer() },
                onStopWebServer = { runtimeManager.stopWebServer() },
                onDisableStorageAnalyzer = { cancelStorageAnalysis() },
                onDisableLanClient = { disconnectLanServer() },
            )
        }
        viewModelScope.launch {
            var handledInitial = false
            prefsRepo.preferences.collect { loaded ->
                _appPrefs.value = loaded
                pluginRegistry.syncEnabledSet(loaded.disabledPluginIds)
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
                val currentPath = _browseState.value.currentPath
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
        loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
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
            if (_browseState.value.currentPath == "/storage/emulated/0" && effectiveStart != "/storage/emulated/0") {
                _browseState.update { it.copy(currentPath = effectiveStart) }
            }

            // Start browsing the active directory immediately without waiting for DB stats/housekeeping
            loadDirectory(_browseState.value.currentPath, forceDiskRefresh = forceActiveDirRefresh)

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
        runCatching { NexoThumbnailCache.pruneDiskCacheIfNeeded(context, force = true) }
        runCatching {
            archiveManager.clearPreviewCache(
                maxAgeMillis = TimeUnit.HOURS.toMillis(12),
                maxTotalBytes = 24L * 1024L * 1024L,
            )
        }
        runCatching { pruneTempIntentAndStagingFiles(maxAgeMillis = TimeUnit.HOURS.toMillis(24)) }
        runCatching { reconcileOrphanedTrashFiles() }
        runCatching { database.compactIfBloated() }
    }

    private fun pruneTempIntentAndStagingFiles(maxAgeMillis: Long): Long {
        var reclaimed = 0L
        val now = System.currentTimeMillis()
        val intentDir = File(context.cacheDir, "nexo_intent_files")
        if (intentDir.exists()) {
            val files = intentDir.listFiles()?.toList().orEmpty()
            var remaining = files.map { it to it.length() }.toMutableList()
            if (maxAgeMillis <= 0L) {
                for ((f, len) in remaining) {
                    if (f.deleteRecursively()) reclaimed += len
                }
                remaining.clear()
            } else {
                val kept = mutableListOf<Pair<File, Long>>()
                for ((f, len) in remaining) {
                    if (now - f.lastModified() > maxAgeMillis) {
                        if (f.deleteRecursively()) reclaimed += len
                    } else {
                        kept.add(f to len)
                    }
                }
                remaining = kept
                var total = remaining.sumOf { it.second }
                val cap = 24L * 1024L * 1024L
                if (total > cap) {
                    for ((f, len) in remaining.sortedBy { it.first.lastModified() }) {
                        if (total <= cap) break
                        if (f.deleteRecursively()) {
                            total = (total - len).coerceAtLeast(0L)
                            reclaimed += len
                        }
                    }
                }
            }
        }
        context.cacheDir.listFiles()?.forEach { file ->
            val name = file.name
            if (file.isFile && name.startsWith("nexo_") && name.endsWith(".tmp")) {
                if (maxAgeMillis <= 0L || now - file.lastModified() > TimeUnit.HOURS.toMillis(1)) {
                    val len = file.length()
                    if (file.delete()) reclaimed += len
                }
            }
        }
        return reclaimed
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

    fun onAppResumed() {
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
            val tabTitle = File(path).name.ifBlank { "Internal" }
            if (memCached != null) {
                _browseState.update {
                    val updatedTabs = it.tabs.map { t ->
                        if (t.id == it.activeTabId) t.copy(title = tabTitle, path = path) else t
                    }
                    it.copy(
                        currentPath = path,
                        tabs = updatedTabs,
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
                    val updatedTabs = it.tabs.map { t ->
                        if (t.id == it.activeTabId) t.copy(title = tabTitle, path = path) else t
                    }
                    it.copy(
                        currentPath = path,
                        tabs = updatedTabs,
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
                if (prefsSnapshot.showFolderSizes) {
                    enrichFolderSizesIfEnabled(path, sorted, folderPref.showHidden)
                } else {
                    folderSizeJob?.cancel()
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

        val ext = entry.extension.lowercase()
        if (archiveManager.isApkPackage(entry.path)) {
            promptArchiveOrApkAction(entry)
            return
        }
        if (archiveManager.isArchive(entry.path)) {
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
            _browseState.update {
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
                    _browseState.update {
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
                    _browseState.update {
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
                    _browseState.update {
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
            _browseState.update {
                it.copy(previewTextContent = text, previewCharset = charset)
            }
        }
    }

    fun saveEditedTextFile(entry: FileEntry, content: String, charset: String) {
        viewModelScope.launch(Dispatchers.IO) {
            powerTools.saveTextFile(entry, content, charset).onSuccess {
                cacheEngine.invalidateDirectory(entry.parentPath)
                _browseState.update {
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
            _browseState.update { it.copy(previewKeyStoreResult = res) }
        }
    }

    fun loadHexPreview(entry: FileEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            val hex = powerTools.readHexPreview(entry)
            _browseState.update { it.copy(previewHexContent = hex) }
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
        _browseState.update {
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
        _browseState.update { it.copy(pendingArchiveActionEntry = entry) }
    }

    fun dismissArchiveActionPrompt() {
        _browseState.update { it.copy(pendingArchiveActionEntry = null) }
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
                if (_searchState.value.query.isNotBlank()) {
                    executeSearch(_searchState.value.query, _searchState.value.scope)
                }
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
            if (_searchState.value.query.isNotBlank()) {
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
    fun compressSelected(
        name: String,
        format: String,
        destDir: String,
        password: String? = null,
        explicitSources: List<String>? = null,
    ) {
        val selected = explicitSources ?: _browseState.value.selectedPaths.toList()
        if (selected.isEmpty()) return
        if (explicitSources == null) clearSelection()
        val fmtUpper = format.uppercase(Locale.ROOT)
        val archiveExt = when {
            fmtUpper.contains("7Z") -> ".7z"
            fmtUpper.contains("TAR.GZ") || fmtUpper.contains("TGZ") -> ".tar.gz"
            fmtUpper.contains("TAR") -> ".tar"
            else -> ".zip"
        }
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
                    format = format,
                    compressionLevel = level,
                    password = password,
                    sevenZipMethodName = appPrefs.value.sevenZipMethod,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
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

    fun extractArchive(archivePath: String, destDir: String, password: String? = archivePasswordsByPath[archivePath]) {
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
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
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
            } catch (_: ArchivePasswordRequiredException) {
                _browseState.update {
                    it.copy(
                        pendingPasswordArchivePath = archivePath,
                        pendingPasswordAction = "EXTRACT:$destDir",
                    )
                }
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

    fun browseArchiveContents(entry: FileEntry, password: String? = archivePasswordsByPath[entry.path]) {
        viewModelScope.launch(Dispatchers.IO) {
            _browseState.update { it.copy(isLoadingArchive = true, activeArchiveForViewing = entry.path to emptyList()) }
            try {
                val entries = archiveManager.listArchiveEntries(
                    archivePath = entry.path,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                )
                _browseState.update {
                    it.copy(
                        activeArchiveForViewing = entry.path to entries,
                        isLoadingArchive = false,
                    )
                }
            } catch (_: ArchivePasswordRequiredException) {
                _browseState.update {
                    it.copy(
                        activeArchiveForViewing = null,
                        isLoadingArchive = false,
                        pendingPasswordArchivePath = entry.path,
                        pendingPasswordAction = "BROWSE",
                    )
                }
            } catch (t: Throwable) {
                _browseState.update { it.copy(activeArchiveForViewing = null, isLoadingArchive = false) }
                _events.tryEmit(MainUiEvent.Snackbar(t.message ?: str(DesignR.string.msg_archive_open_failed)))
            }
        }
    }

    fun openArchiveEntry(archivePath: String, entry: ArchiveEntry, password: String? = archivePasswordsByPath[archivePath]) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val extracted = archiveManager.extractSingleEntry(
                    archivePath = archivePath,
                    entryPath = entry.path,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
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
            } catch (_: ArchivePasswordRequiredException) {
                _browseState.update {
                    it.copy(
                        pendingPasswordArchivePath = archivePath,
                        pendingPasswordAction = "OPEN_ENTRY:${entry.path}",
                    )
                }
            } catch (t: Throwable) {
                _events.tryEmit(MainUiEvent.Snackbar(t.message ?: str(DesignR.string.msg_archive_open_failed)))
            }
        }
    }

    fun submitArchivePassword(password: String) {
        val archPath = _browseState.value.pendingPasswordArchivePath ?: return
        val action = _browseState.value.pendingPasswordAction.orEmpty()
        archivePasswordsByPath[archPath] = password
        _browseState.update {
            it.copy(pendingPasswordArchivePath = null, pendingPasswordAction = null)
        }
        when {
            action.startsWith("EXTRACT:") -> {
                val destDir = action.removePrefix("EXTRACT:")
                extractArchive(archPath, destDir, password)
            }
            action.startsWith("OPEN_ENTRY:") -> {
                val entryPath = action.removePrefix("OPEN_ENTRY:")
                openArchiveEntry(
                    archivePath = archPath,
                    entry = ArchiveEntry(
                        name = entryPath.substringAfterLast('/'),
                        path = entryPath,
                        sizeBytes = 0L,
                        compressedSizeBytes = 0L,
                        modifiedAtMillis = 0L,
                        isDirectory = false,
                    ),
                    password = password,
                )
            }
            else -> {
                val file = File(archPath)
                val ext = FileClassifier.extractExtension(file.name, false)
                browseArchiveContents(
                    FileEntry(
                        volumeId = "internal",
                        parentPath = file.parent ?: "/",
                        name = file.name,
                        path = archPath,
                        extension = ext,
                        sizeBytes = file.length(),
                        modifiedAtMillis = file.lastModified(),
                        isDirectory = false,
                        isHidden = false,
                        category = FileCategory.ARCHIVES,
                        mimeType = "application/zip",
                    ),
                    password = password,
                )
            }
        }
    }

    fun dismissArchivePasswordPrompt() {
        _browseState.update { it.copy(pendingPasswordArchivePath = null, pendingPasswordAction = null) }
    }

    fun extractAllFromArchive(archivePath: String) {
        val destDir = _browseState.value.currentPath
        dismissArchiveViewer()
        extractArchive(archivePath, destDir)
    }

    fun dismissArchiveViewer() {
        _browseState.update { it.copy(activeArchiveForViewing = null) }
    }

    private suspend fun reloadActiveArchiveViewerIfOpen(archivePath: String, password: String?) {
        if (_browseState.value.activeArchiveForViewing?.first != archivePath) return
        runCatching {
            val entries = archiveManager.listArchiveEntries(
                archivePath = archivePath,
                password = password,
                charsetName = appPrefs.value.defaultCharacterEncoding,
            )
            _browseState.update {
                if (it.activeArchiveForViewing?.first == archivePath) {
                    it.copy(activeArchiveForViewing = archivePath to entries)
                } else it
            }
        }
    }

    fun extractSelectedFromArchive(
        archivePath: String,
        selectedPaths: List<String>,
        stripPrefix: String,
        destDir: String,
        removeAfterExtract: Boolean,
        password: String? = archivePasswordsByPath[archivePath],
    ) {
        if (selectedPaths.isEmpty()) return
        val archiveFile = File(archivePath)
        orchestrator.submit(
            title = str(DesignR.string.task_extracting, archiveFile.name),
            subtitle = destDir,
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = selectedPaths.size.toLong(),
        ) { ctx ->
            try {
                archiveManager.extractSelectedEntries(
                    archivePath = archivePath,
                    selectedEntryPaths = selectedPaths,
                    destDirPath = destDir,
                    stripPrefix = stripPrefix,
                    removeFromZipAfterExtract = removeAfterExtract,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                    onProgress = { done, total, currentName, bytesPerSec ->
                        val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        ctx.updateProgress(frac, done, total, currentName, bytesPerSec)
                    },
                    checkCancel = { ctx.checkPauseOrCancel() },
                )
                if (removeAfterExtract) {
                    reloadActiveArchiveViewerIfOpen(archivePath, password)
                }
                cacheEngine.invalidateDirectory(destDir)
                archiveFile.parent?.let { cacheEngine.invalidateDirectory(it) }
                loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
                _events.tryEmit(
                    MainUiEvent.Snackbar(
                        if (removeAfterExtract) str(DesignR.string.msg_zip_updated)
                        else str(DesignR.string.msg_extract_done, archiveFile.name)
                    )
                )
            } catch (_: ArchivePasswordRequiredException) {
                _browseState.update {
                    it.copy(pendingPasswordArchivePath = archivePath, pendingPasswordAction = "BROWSE")
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_zip_op_failed, t.message.orEmpty())))
            }
        }
    }

    fun deleteZipEntries(
        archivePath: String,
        selectedPaths: List<String>,
        password: String? = archivePasswordsByPath[archivePath],
    ) {
        if (selectedPaths.isEmpty()) return
        val archiveFile = File(archivePath)
        orchestrator.submit(
            title = archiveFile.name,
            subtitle = str(DesignR.string.zip_action_delete_entries),
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = selectedPaths.size.toLong(),
        ) {
            try {
                archiveManager.deleteZipEntries(
                    archivePath = archivePath,
                    entryPaths = selectedPaths,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                )
                reloadActiveArchiveViewerIfOpen(archivePath, password)
                archiveFile.parent?.let { cacheEngine.invalidateDirectory(it) }
                loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_zip_updated)))
            } catch (_: ArchivePasswordRequiredException) {
                _browseState.update {
                    it.copy(pendingPasswordArchivePath = archivePath, pendingPasswordAction = "BROWSE")
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_zip_op_failed, t.message.orEmpty())))
            }
        }
    }

    fun copyOrMoveInsideZip(
        archivePath: String,
        selectedPaths: List<String>,
        sourceSubPath: String,
        targetFolderInZip: String,
        isMove: Boolean,
        password: String? = archivePasswordsByPath[archivePath],
    ) {
        if (selectedPaths.isEmpty()) return
        val archiveFile = File(archivePath)
        orchestrator.submit(
            title = archiveFile.name,
            subtitle = if (isMove) str(DesignR.string.zip_action_move_inside) else str(DesignR.string.zip_action_copy_inside),
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = selectedPaths.size.toLong(),
        ) { ctx ->
            try {
                archiveManager.copyOrMoveZipEntriesInside(
                    archivePath = archivePath,
                    selectedEntryPaths = selectedPaths,
                    sourceParentSubPath = sourceSubPath,
                    targetFolderInZip = targetFolderInZip,
                    isMove = isMove,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                    onProgress = { done, total, currentName, bytesPerSec ->
                        val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        ctx.updateProgress(frac, done, total, currentName, bytesPerSec)
                    },
                    checkCancel = { ctx.checkPauseOrCancel() },
                )
                reloadActiveArchiveViewerIfOpen(archivePath, password)
                archiveFile.parent?.let { cacheEngine.invalidateDirectory(it) }
                loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_zip_updated)))
            } catch (_: ArchivePasswordRequiredException) {
                _browseState.update {
                    it.copy(pendingPasswordArchivePath = archivePath, pendingPasswordAction = "BROWSE")
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_zip_op_failed, t.message.orEmpty())))
            }
        }
    }

    fun pasteClipboardIntoZip(
        archivePath: String,
        targetFolderInZip: String,
        password: String? = archivePasswordsByPath[archivePath],
    ) {
        val clip = _clipboard.value ?: return
        _clipboard.value = null
        val archiveFile = File(archivePath)
        orchestrator.submit(
            title = archiveFile.name,
            subtitle = str(DesignR.string.zip_action_paste_clipboard, clip.paths.size),
            group = TaskGroup.ARCHIVE_OPERATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = clip.paths.size.toLong(),
        ) { ctx ->
            try {
                archiveManager.addFilesToZip(
                    archivePath = archivePath,
                    sourcePaths = clip.paths,
                    targetFolderInZip = targetFolderInZip,
                    password = password,
                    charsetName = appPrefs.value.defaultCharacterEncoding,
                    onProgress = { done, total, currentName, bytesPerSec ->
                        val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        ctx.updateProgress(frac, done, total, currentName, bytesPerSec)
                    },
                    checkCancel = { ctx.checkPauseOrCancel() },
                )
                if (clip.isMove) {
                    clip.paths.forEach { runCatching { fileOps.permanentlyDelete(it) } }
                    runCatching { database.deleteEntriesByPaths(clip.paths) }
                    cacheEngine.invalidateDirectory(clip.sourceDir)
                }
                reloadActiveArchiveViewerIfOpen(archivePath, password)
                archiveFile.parent?.let { cacheEngine.invalidateDirectory(it) }
                loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_zip_updated)))
            } catch (_: ArchivePasswordRequiredException) {
                _browseState.update {
                    it.copy(pendingPasswordArchivePath = archivePath, pendingPasswordAction = "BROWSE")
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_zip_op_failed, t.message.orEmpty())))
            }
        }
    }

    // Search
    fun openSearchFromBrowse() {
        val folderName = File(_browseState.value.currentPath).name.ifBlank { _browseState.value.currentPath }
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
            loadDirectory(_browseState.value.currentPath, forceDiskRefresh = true)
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
            freedBytes += runCatching { NexoThumbnailCache.clearDiskCache(context) }.getOrDefault(0L)
            freedBytes += runCatching {
                archiveManager.clearPreviewCache(maxAgeMillis = 0L, maxTotalBytes = 0L)
            }.getOrDefault(0L)
            freedBytes += runCatching { pruneTempIntentAndStagingFiles(maxAgeMillis = 0L) }.getOrDefault(0L)
            val updatesDir = File(context.cacheDir, "updates")
            if (updatesDir.exists()) {
                val updatesSize = updatesDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                autoUpdater.clearCachedUpdates()
                freedBytes += updatesSize
            }
            val coilDiskDir = File(context.cacheDir, NexoApplication.COIL_DISK_CACHE_DIR)
            val coilBefore = if (coilDiskDir.exists()) {
                coilDiskDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            } else 0L
            runCatching {
                val loader = context.imageLoader
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            if (coilDiskDir.exists()) {
                runCatching { coilDiskDir.listFiles()?.forEach { it.deleteRecursively() } }
            }
            freedBytes += coilBefore
            runCatching { database.compactDatabase(forceVacuum = false) }
            val formatted = ByteSizeFormatter.format(freedBytes)
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, formatted)))
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun wipeAllAppData() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { database.clearAllIndexData() }
            cacheEngine.clearAll()
            runCatching { NexoThumbnailCache.clearDiskCache(context) }
            runCatching { archiveManager.clearPreviewCache(maxAgeMillis = 0L, maxTotalBytes = 0L) }
            runCatching { pruneTempIntentAndStagingFiles(maxAgeMillis = 0L) }
            runCatching { autoUpdater.clearCachedUpdates() }
            runCatching {
                val loader = context.imageLoader
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            fileOps.allTrashDirectories().forEach { dir ->
                runCatching { dir.deleteRecursively() }
            }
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
    fun setShowFolderSizes(v: Boolean) {
        viewModelScope.launch {
            prefsRepo.setShowFolderSizes(v)
            if (v) {
                val st = _browseState.value
                enrichFolderSizesIfEnabled(st.currentPath, st.entries, st.showHidden)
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
                if (_browseState.value.currentPath != folderPath) return@launch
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
        _browseState.update { state ->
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
        val curPath = _browseState.value.currentPath
        val newId = "tab_${UUID.randomUUID().toString().take(8)}"
        val title = File(curPath).name.ifBlank { "Internal" }
        _browseState.update {
            it.copy(
                tabs = it.tabs + BrowseTabUi(id = newId, title = title, path = curPath),
                activeTabId = newId,
            )
        }
    }

    fun selectBrowseTab(tabId: String) {
        val target = _browseState.value.tabs.firstOrNull { it.id == tabId } ?: return
        _browseState.update { it.copy(activeTabId = tabId) }
        loadDirectory(target.path)
    }

    fun closeBrowseTab(tabId: String) {
        val currentTabs = _browseState.value.tabs
        if (currentTabs.size <= 1) return
        val remaining = currentTabs.filterNot { it.id == tabId }
        val wasActive = _browseState.value.activeTabId == tabId
        val nextActive = if (wasActive) remaining.last() else remaining.firstOrNull { it.id == _browseState.value.activeTabId } ?: remaining.last()
        _browseState.update { it.copy(tabs = remaining, activeTabId = nextActive.id) }
        if (wasActive) {
            loadDirectory(nextActive.path)
        }
    }

    fun toggleDualPane() {
        val next = !_browseState.value.dualPaneEnabled
        _browseState.update { it.copy(dualPaneEnabled = next, activePane = 0) }
        if (next) {
            loadSecondaryDirectory(_browseState.value.secondaryPath)
        }
    }

    fun setActivePane(pane: Int) {
        _browseState.update { it.copy(activePane = pane) }
    }

    fun loadSecondaryDirectory(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val stateSnap = _browseState.value
            val cacheKey = "$path|${stateSnap.sortSpec.primary}|${stateSnap.sortSpec.direction}|${stateSnap.showHidden}"
            val memCached = cacheEngine.getDirectory(cacheKey)
            if (memCached != null) {
                _browseState.update { it.copy(secondaryPath = path, secondaryEntries = memCached) }
            }
            val volumeId = _volumes.value.firstOrNull { path.startsWith(it.rootPath) }?.id ?: "internal"
            val raw = runCatching {
                gateway.listDirectory(path, volumeId, stateSnap.showHidden)
                    .map { entry ->
                        val tag = database.getTagColorFast(entry.path)
                        if (tag > 0) entry.copy(tagColor = tag) else entry
                    }
            }.getOrDefault(emptyList())
            val sorted = sortEntries(raw, stateSnap.sortSpec)
            cacheEngine.putDirectory(cacheKey, sorted)
            _browseState.update { it.copy(secondaryPath = path, secondaryEntries = sorted) }
        }
    }

    fun copyOrMoveToOtherPane(move: Boolean) {
        val destDir = _browseState.value.secondaryPath
        copyOrMoveSelected(destDir, move = move)
        viewModelScope.launch(Dispatchers.IO) {
            delay(500L)
            loadSecondaryDirectory(destDir)
        }
    }

    fun compareDualPanes() {
        viewModelScope.launch(Dispatchers.IO) {
            val st = _browseState.value
            val leftPath = st.currentPath
            val rightPath = st.secondaryPath
            val leftEntries = st.entries
            val rightEntries = st.secondaryEntries.ifEmpty {
                val volumeId = _volumes.value.firstOrNull { rightPath.startsWith(it.rootPath) }?.id ?: "internal"
                runCatching { gateway.listDirectory(rightPath, volumeId, st.showHidden) }.getOrDefault(emptyList())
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

            _browseState.update {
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
        _browseState.update { it.copy(folderDiffSnapshot = null) }
    }

    fun copyMissingDiffItems(toRight: Boolean) {
        val diff = _browseState.value.folderDiffSnapshot ?: return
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
        _browseState.update { state ->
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
        val parent = _browseState.value.currentPath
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
        val state = _browseState.value
        if (state.selectedPaths.size < 2 || state.entries.isEmpty()) return
        val indices = state.entries.mapIndexedNotNull { idx, e ->
            if (e.path in state.selectedPaths) idx else null
        }
        val first = indices.minOrNull() ?: return
        val last = indices.maxOrNull() ?: return
        val rangeSet = state.entries.subList(first, last + 1).mapTo(HashSet()) { it.path }
        _browseState.update { it.copy(selectedPaths = it.selectedPaths + rangeSet) }
    }

    fun loadDeepProperties(entry: FileEntry) {
        _browseState.update {
            it.copy(
                deepPropertiesTarget = entry,
                deepProperties = DeepFileProperties(isCalculating = true),
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val props = powerTools.computeDeepProperties(entry)
            _browseState.update {
                if (it.deepPropertiesTarget?.path == entry.path) {
                    it.copy(deepProperties = props)
                } else it
            }
        }
    }

    fun dismissDeepProperties() {
        _browseState.update {
            it.copy(deepPropertiesTarget = null, deepProperties = DeepFileProperties())
        }
    }

    fun computeEntryChecksums(entry: FileEntry) {
        _browseState.update { it.copy(deepProperties = it.deepProperties.copy(isCalculating = true)) }
        viewModelScope.launch(Dispatchers.IO) {
            val checksums = powerTools.computeChecksums(entry)
            _browseState.update {
                if (it.deepPropertiesTarget?.path == entry.path) {
                    it.copy(deepProperties = it.deepProperties.copy(checksum = checksums, isCalculating = false))
                } else it
            }
        }
    }

    fun applyEntryChmod(entry: FileEntry, octalMode: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            powerTools.applyChmod(entry.path, octalMode).onSuccess {
                _browseState.update {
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
            val (ok, fail) = powerTools.executeBatchRename(items)
            clearSelection()
            val cur = _browseState.value.currentPath
            cacheEngine.invalidateDirectory(cur)
            loadDirectory(cur, forceDiskRefresh = true)
            _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_batch_renamed, ok)))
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
            .setIcon(IconCompat.createWithResource(context, com.example.R.drawable.ic_launcher_foreground))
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
            if (_browseState.value.currentPath in paths.mapNotNull { File(it).parent }) {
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
            it.copy(activeServer = config, remotePath = config.basePath.ifBlank { "/" }, entries = emptyList())
        }
        openLanDir(config.basePath.ifBlank { "/" })
    }

    fun disconnectLanServer() {
        _lanRawState.update { LanBrowserUiState(savedServers = it.savedServers) }
    }

    fun openLanDir(remotePath: String) {
        val server = _lanRawState.value.activeServer ?: return
        viewModelScope.launch {
            _lanRawState.update { it.copy(remotePath = remotePath, isLoading = true, errorMessage = null) }
            lanManager.listDirectory(server, remotePath).onSuccess { list ->
                _lanRawState.update { it.copy(entries = list, isLoading = false) }
            }.onFailure { err ->
                _lanRawState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Connection failed") }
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

    fun downloadLanFile(entry: LanFileEntry) {
        val server = _lanRawState.value.activeServer ?: return
        val destDir = _browseState.value.currentPath
        orchestrator.submit(
            title = entry.name,
            subtitle = destDir,
            group = TaskGroup.FILE_MUTATION,
            priority = TaskPriority.USER_MUTATION,
            totalItems = 1L,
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
    // Security Lock, PIN Quick-Peek & Recovery, Safe Vault, App Manager
    // -------------------------------------------------------------------------
    fun unlockWithPin(pin: String): Boolean {
        val storedHash = appPrefs.value.pinHash
        if (storedHash.isBlank()) {
            _isAppLocked.value = false
            return true
        }
        val ok = NexoSecurityManager.verifySecret(pin, storedHash)
        if (ok) _isAppLocked.value = false
        return ok
    }

    fun unlockWithBiometricsSucceeded() {
        _isAppLocked.value = false
    }

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAppLockEnabled(enabled) }
    }

    fun setBiometricUnlockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBiometricUnlockEnabled(enabled) }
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

    fun recoverPinWithAnswer(answer: String, newPin: String): Boolean {
        val storedAnswerHash = appPrefs.value.securityAnswerHash
        if (storedAnswerHash.isBlank()) return false
        val ok = NexoSecurityManager.verifySecurityAnswer(answer, storedAnswerHash)
        if (ok) {
            val newHash = NexoSecurityManager.hashSecret(newPin)
            viewModelScope.launch {
                prefsRepo.updatePinOnly(newHash)
                _isAppLocked.value = false
                _events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_pin_saved)))
            }
        }
        return ok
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
        val destDirPath = _browseState.value.currentPath.ifBlank { "/storage/emulated/0/Download" }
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
        shizukuManager.release()
        indexingEngine.stopWatching()
        database.close()
    }

    companion object {
        const val EXTRA_OPEN_FOLDER_PATH = "extra_open_folder_path"
    }
}
