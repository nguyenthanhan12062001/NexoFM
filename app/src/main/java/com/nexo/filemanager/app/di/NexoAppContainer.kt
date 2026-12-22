package com.nexo.filemanager.app.di

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.nexo.filemanager.app.NexoMainViewModel
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.core.coroutines.DispatcherProvider
import com.nexo.filemanager.core.features.NexoFeatureFlagCatalog
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.journal.FileOpJournalRecord
import com.nexo.filemanager.core.model.ArchiveEntry
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.LanConnectionConfig
import com.nexo.filemanager.core.model.LanProtocol
import com.nexo.filemanager.core.model.SortSpec
import com.nexo.filemanager.core.model.ViewMode
import com.nexo.filemanager.core.plugin.PluginRegistry
import com.nexo.filemanager.core.repository.JournalRepository
import com.nexo.filemanager.core.repository.SearchRepository
import com.nexo.filemanager.core.repository.TrashSummaryRepository
import com.nexo.filemanager.core.search.NaturalLanguageSearchParser
import com.nexo.filemanager.core.search.ParsedSearchQuery
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.theme.ThemeMode
import com.nexo.filemanager.feature.browse.BrowseDisplayPrefs
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.feature.browse.BrowseOverlayState
import com.nexo.filemanager.feature.browse.BrowseRepository
import com.nexo.filemanager.feature.browse.BrowseSelectionState
import com.nexo.filemanager.feature.browse.BrowseViewModel
import com.nexo.filemanager.feature.browse.ShelfUiState
import com.nexo.filemanager.feature.home.HomeBreakdownUiState
import com.nexo.filemanager.feature.home.HomeRepository
import com.nexo.filemanager.feature.home.HomeUiState
import com.nexo.filemanager.feature.home.HomeViewModel
import com.nexo.filemanager.feature.search.SearchViewModel
import com.nexo.filemanager.feature.settings.SettingsBooleanKey
import com.nexo.filemanager.feature.settings.SettingsIntKey
import com.nexo.filemanager.feature.settings.SettingsRepository
import com.nexo.filemanager.feature.settings.SettingsStringKey
import com.nexo.filemanager.feature.settings.SettingsUiState
import com.nexo.filemanager.feature.settings.SettingsViewModel
import com.nexo.filemanager.feature.tasks.TasksPolicy
import com.nexo.filemanager.feature.tasks.TasksViewModel
import com.nexo.filemanager.fileaccess.AppInventoryManager
import com.nexo.filemanager.fileaccess.ArchiveManager
import com.nexo.filemanager.fileaccess.CacheBudgetManager
import com.nexo.filemanager.fileaccess.LanNetworkManager
import com.nexo.filemanager.fileaccess.ShizukuManager
import com.nexo.filemanager.fileaccess.StorageSourceRegistry
import com.nexo.filemanager.fileaccess.fs.ArchiveFs
import com.nexo.filemanager.fileaccess.fs.FileSystemRouter
import com.nexo.filemanager.fileaccess.fs.LanRemoteFs
import com.nexo.filemanager.fileaccess.fs.LocalNativeFs
import com.nexo.filemanager.fileaccess.fs.SafFs
import com.nexo.filemanager.fileaccess.fs.ShizukuFs
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.FileOpJournalStore
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.nativecore.NativeCore
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.FileErrorResolution
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

class DefaultDispatcherProvider : DispatcherProvider {
    override val main: CoroutineDispatcher = Dispatchers.Main.immediate
    override val io: CoroutineDispatcher = Dispatchers.IO
    override val default: CoroutineDispatcher = Dispatchers.Default
}

/**
 * Manual dependency container anchored to [Application] lifecycle.
 * Centralizes shared managers, SQLite index, [FileSystemRouter], repository bridges,
 * and [ViewModelProvider.Factory] creation without heavyweight reflection/kapt overhead.
 */
class NexoAppContainer(private val application: Application) {

    private val context = application.applicationContext

    val dispatchers: DispatcherProvider = DefaultDispatcherProvider()
    val prefsRepo = NexoPreferencesRepository(context)
    val orchestrator = CentralTaskOrchestrator(
        ioDispatcher = dispatchers.io,
        defaultDispatcher = dispatchers.default,
    )
    val storageRegistry = StorageSourceRegistry(context)
    val shizukuManager = ShizukuManager(context)
    val cacheBudgetManager = CacheBudgetManager(context)
    val cacheEngine = CacheEngine()
    val archiveManager = ArchiveManager(context)
    val storageAnalyzer = com.nexo.filemanager.index.StorageAnalyzerEngine()
    val appInventory = AppInventoryManager(context)
    val lanManager = LanNetworkManager()

    val sqliteDriver: SQLiteDriver = runCatching {
        BundledSQLiteDriver()
    }.getOrElse { AndroidSQLiteDriver() }

    val database = NexoIndexDatabase(
        dbPath = File(context.filesDir, "nexo_index.db").absolutePath,
        driver = sqliteDriver,
    )
    val journalStore = FileOpJournalStore(database = database)
    val pluginRegistry = PluginRegistry()

    fun createFileSystemRouter(
        lanConfigResolver: (com.nexo.filemanager.core.fs.FileRef) -> LanConnectionConfig? = { ref ->
            val host = ref.uri.substringAfter("://", "").substringBefore('/').substringBefore(':')
            val proto = when (ref.scheme) {
                com.nexo.filemanager.core.fs.FileRef.SCHEME_SMB -> LanProtocol.SMB
                com.nexo.filemanager.core.fs.FileRef.SCHEME_FTP -> LanProtocol.FTP
                com.nexo.filemanager.core.fs.FileRef.SCHEME_SFTP -> LanProtocol.SFTP
                com.nexo.filemanager.core.fs.FileRef.SCHEME_WEBDAV -> LanProtocol.WEBDAV
                else -> null
            }
            if (proto != null && host.isNotBlank()) {
                LanConnectionConfig(id = host, name = host, protocol = proto, host = host)
            } else {
                null
            }
        },
        archivePasswordProvider: (String) -> String? = { null },
    ): FileSystemRouter {
        val stagingDir = File(context.cacheDir, "fs_staging")
        return FileSystemRouter(
            providers = listOf(
                LocalNativeFs(),
                SafFs(context),
                ShizukuFs(shizukuManager, stagingDir),
                ArchiveFs(archiveManager, archivePasswordProvider),
                LanRemoteFs(com.nexo.filemanager.core.fs.FileRef.SCHEME_SMB, lanManager, stagingDir, lanConfigResolver),
                LanRemoteFs(com.nexo.filemanager.core.fs.FileRef.SCHEME_FTP, lanManager, stagingDir, lanConfigResolver),
                LanRemoteFs(com.nexo.filemanager.core.fs.FileRef.SCHEME_SFTP, lanManager, stagingDir, lanConfigResolver),
                LanRemoteFs(com.nexo.filemanager.core.fs.FileRef.SCHEME_WEBDAV, lanManager, stagingDir, lanConfigResolver),
            )
        )
    }

    val fileSystemRouter: FileSystemRouter by lazy { createFileSystemRouter() }

    fun mainViewModelFactory(): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(NexoMainViewModel::class.java)) {
                return NexoMainViewModel(application, this@NexoAppContainer) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    fun featureViewModelFactory(mainViewModel: NexoMainViewModel): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                return when {
                    modelClass.isAssignableFrom(TasksViewModel::class.java) -> {
                        TasksViewModel(
                            orchestrator = orchestrator,
                            journalRepository = createJournalRepository(mainViewModel),
                            trashSummaryRepository = createTrashSummaryRepository(mainViewModel),
                            dispatchers = dispatchers,
                            policyFlow = mainViewModel.appPrefs.map { prefs ->
                                TasksPolicy(
                                    confirmBeforeCancel = prefs.confirmBeforeCancel,
                                    showUndoJournal = NexoFeatureFlagCatalog.isEnabled(
                                        NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL,
                                        prefs.featureFlagOverrides,
                                    ),
                                )
                            },
                            coachmarkFlow = mainViewModel.appPrefs.map { prefs ->
                                prefs.onboardingCompleted && "tasks" !in prefs.discoveredFeatures
                            },
                            onDismissCoachmark = {
                                prefsRepo.markFeatureDiscovered("tasks")
                            },
                        ) as T
                    }
                    modelClass.isAssignableFrom(SearchViewModel::class.java) -> {
                        SearchViewModel(
                            searchRepository = createSearchRepository(mainViewModel),
                            dispatchers = dispatchers,
                            isIndexScanningFlow = mainViewModel.indexingEngine.progress.map { it.isScanning },
                            boostFrequentFlow = mainViewModel.appPrefs.map { it.boostFrequentSearch },
                            coachmarkFlow = mainViewModel.appPrefs.map { prefs ->
                                prefs.onboardingCompleted && "search" !in prefs.discoveredFeatures
                            },
                            onDismissCoachmark = {
                                prefsRepo.markFeatureDiscovered("search")
                            },
                        ) as T
                    }
                    modelClass.isAssignableFrom(HomeViewModel::class.java) -> {
                        HomeViewModel(
                            repository = createHomeRepository(mainViewModel),
                            dispatchers = dispatchers,
                        ) as T
                    }
                    modelClass.isAssignableFrom(SettingsViewModel::class.java) -> {
                        SettingsViewModel(
                            repository = createSettingsRepository(mainViewModel),
                            dispatchers = dispatchers,
                        ) as T
                    }
                    modelClass.isAssignableFrom(BrowseViewModel::class.java) -> {
                        val savedStateHandle = extras.createSavedStateHandle()
                        BrowseViewModel(
                            savedStateHandle = savedStateHandle,
                            repository = createBrowseRepository(mainViewModel),
                            dispatchers = dispatchers,
                        ) as T
                    }
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }

    private fun createJournalRepository(mainViewModel: NexoMainViewModel): JournalRepository =
        object : JournalRepository {
            override val recentRecords: Flow<List<FileOpJournalRecord>> = mainViewModel.journalRecords

            override suspend fun undo(record: FileOpJournalRecord): Result<Int> =
                mainViewModel.undoJournalRecordResult(record)

            override suspend fun redo(record: FileOpJournalRecord): Result<Int> =
                mainViewModel.redoJournalRecordResult(record)
        }

    private fun createTrashSummaryRepository(mainViewModel: NexoMainViewModel): TrashSummaryRepository =
        object : TrashSummaryRepository {
            override val trashCount: Flow<Int> = mainViewModel.trashCount
        }

    private fun createSearchRepository(mainViewModel: NexoMainViewModel): SearchRepository {
        val historyFlow = MutableStateFlow<List<String>>(emptyList())
        return object : SearchRepository {
            override val history: Flow<List<String>> = kotlinx.coroutines.flow.flow {
                val initial = runCatching { database.getSearchHistory() }.getOrDefault(emptyList())
                if (historyFlow.value.isEmpty() && initial.isNotEmpty()) {
                    historyFlow.value = initial
                }
                historyFlow.collect { emit(it) }
            }

            override suspend fun search(
                query: String,
                parsed: ParsedSearchQuery,
                scope: SearchScope,
                currentFolderPath: String,
                boostFrequent: Boolean,
            ): List<FileEntry> {
                val effectiveParsed = if (mainViewModel.isFlagEnabled(NexoFeatureFlagCatalog.FLAG_NATURAL_LANGUAGE_SEARCH)) {
                    NaturalLanguageSearchParser.parse(query).parsedQuery
                } else {
                    parsed
                }
                val cacheKey = "${effectiveParsed.toCanonicalQuery()}|${scope.name}|$currentFolderPath"
                cacheEngine.getSearch(cacheKey)?.let { cached ->
                    historyFlow.value = runCatching { database.getSearchHistory() }.getOrDefault(historyFlow.value)
                    return cached
                }
                val found = database.searchEntries(
                    parsed = effectiveParsed,
                    scope = scope,
                    currentFolderPath = currentFolderPath,
                    boostFrequent = boostFrequent,
                    limit = 250,
                )
                val combined = if (found.size < 5 && effectiveParsed.textTerms.isNotEmpty() && effectiveParsed.contentTerm == null) {
                    val candidates = database.queryFuzzyCandidates(
                        parsed = effectiveParsed,
                        scope = scope,
                        currentFolderPath = currentFolderPath,
                        limit = 20_000,
                    )
                    val existingPaths = found.mapTo(HashSet(found.size * 2)) { it.path }
                    val fuzzyMatches = withContext(dispatchers.default) {
                        val filteredCandidates = candidates.filterNot { it.path in existingPaths }
                        if (filteredCandidates.isEmpty()) {
                            emptyList()
                        } else {
                            val names = filteredCandidates.map { it.name }
                            val scores = NativeCore.fuzzyScoreBatch(names, effectiveParsed.textTerms)
                            val scored = ArrayList<Pair<Int, FileEntry>>()
                            for (i in filteredCandidates.indices) {
                                val score = scores[i]
                                if (score != Int.MIN_VALUE) {
                                    scored.add(score to filteredCandidates[i])
                                }
                            }
                            scored.sortWith(
                                compareByDescending<Pair<Int, FileEntry>> { it.first }
                                    .thenByDescending { if (boostFrequent) it.second.openCount else 0 }
                                    .thenByDescending { it.second.modifiedAtMillis }
                            )
                            scored.take((250 - found.size).coerceAtLeast(0)).map { it.second }
                        }
                    }
                    (found + fuzzyMatches).take(250)
                } else {
                    found
                }
                cacheEngine.putSearch(cacheKey, combined)
                historyFlow.value = runCatching { database.getSearchHistory() }.getOrDefault(historyFlow.value)
                return combined
            }

            override suspend fun recordHistory(query: String) {
                if (mainViewModel.appPrefs.value.saveSearchHistory) {
                    runCatching {
                        database.addSearchHistory(query)
                        historyFlow.value = database.getSearchHistory()
                    }
                }
            }

            override suspend fun clearHistory() {
                runCatching { database.clearSearchHistory() }
                historyFlow.value = emptyList()
            }
        }
    }

    private fun createHomeRepository(mainViewModel: NexoMainViewModel): HomeRepository =
        object : HomeRepository {
            override val homeState: Flow<HomeUiState> = mainViewModel.homeState
            override val breakdownState: Flow<HomeBreakdownUiState> = combine(
                mainViewModel.analyzerSnapshot,
                mainViewModel.appPrefs,
            ) { snap, prefs ->
                HomeBreakdownUiState(
                    categoryBreakdown = snap.categorySizes,
                    totalAnalyzedBytes = snap.totalScannedBytes,
                    isAnalyzingBreakdown = snap.isScanning,
                    showCleanupAction = mainViewModel.isFlagEnabled(
                        NexoFeatureFlagCatalog.FLAG_CONFIRMED_CLEANUP,
                        prefs.featureFlagOverrides,
                    ),
                )
            }
            override val indexProgress = mainViewModel.sampledIndexProgress

            override fun pauseIndex() = mainViewModel.indexingEngine.pauseIndex()
            override fun resumeIndex() = mainViewModel.indexingEngine.resumeIndex()
            override suspend fun rescanIndex() {
                mainViewModel.startBackgroundIndex(
                    rebuild = false,
                    volumes = mainViewModel.homeState.value.volumes,
                    ignoreMtimeCache = true,
                )
            }

            override suspend fun loadStorageBreakdown() {
                mainViewModel.runStorageAnalysis(forceFullScan = false)
            }

            override suspend fun dismissCoachmark() {
                prefsRepo.markFeatureDiscovered("home")
            }

            override fun requestShizuku() {
                mainViewModel.requestShizukuPermission()
            }
        }

    private fun createSettingsRepository(mainViewModel: NexoMainViewModel): SettingsRepository =
        object : SettingsRepository {
            override val settingsState: Flow<SettingsUiState> = mainViewModel.settingsState
            override val indexProgress = mainViewModel.sampledIndexProgress
            override val storageBreakdown = mainViewModel.storageBreakdown

            override suspend fun setThemeMode(mode: ThemeMode) = prefsRepo.setThemeMode(mode)
            override suspend fun setDynamicColor(enabled: Boolean) = prefsRepo.setDynamicColor(enabled)
            override suspend fun setLanguageTag(tag: String) = prefsRepo.setLanguageTag(tag)
            override suspend fun setVerifyAfterCopy(enabled: Boolean) = prefsRepo.setVerifyAfterCopy(enabled)
            override suspend fun setBoostFrequentSearch(enabled: Boolean) = prefsRepo.setBoostFrequentSearch(enabled)
            override suspend fun setSaveSearchHistory(enabled: Boolean) = prefsRepo.setSaveSearchHistory(enabled)
            override suspend fun clearCache() = mainViewModel.clearAppCache()
            override suspend fun rebuildIndex() {
                mainViewModel.startBackgroundIndex(rebuild = true)
            }
            override suspend fun setUpdateChannel(channel: UpdateChannel) = mainViewModel.setUpdateChannel(channel)
            override suspend fun checkUpdates() = mainViewModel.checkUpdates()
            override suspend fun downloadUpdate(update: UpdateStatus.UpdateAvailable) = mainViewModel.downloadUpdate(update)
            override fun installUpdateApk(file: File) = mainViewModel.installUpdateApk(file)
            override suspend fun clearUpdateCache() = mainViewModel.clearUpdateCache()
            override fun openExternalUrl(url: String) = mainViewModel.openExternalUrl(url)
            override suspend fun restoreTrashEntry(entry: com.nexo.filemanager.core.model.TrashEntry) =
                mainViewModel.restoreTrashItem(entry)
            override suspend fun deleteTrashForever(entry: com.nexo.filemanager.core.model.TrashEntry) =
                mainViewModel.deleteTrashForever(entry)
            override suspend fun restoreAllTrash() = mainViewModel.restoreAllTrash()
            override suspend fun clearAllTrash() = mainViewModel.clearAllTrash()
            override suspend fun replayOnboarding() = mainViewModel.replayOnboarding()
            override suspend fun wipeAllAppData(includeSafeVault: Boolean) =
                mainViewModel.wipeAllAppData(includeSafeVault = includeSafeVault)
            override fun requestShizukuPermission() = mainViewModel.requestShizukuPermission()
            override fun openShizukuApp() = mainViewModel.openShizukuApp()
            override suspend fun setUseShizuku(enabled: Boolean) = mainViewModel.setUseShizuku(enabled)

            override suspend fun setStringPref(key: SettingsStringKey, value: String) {
                when (key) {
                    SettingsStringKey.SOURCE_DIRECTORY -> mainViewModel.setSourceDirectory(value)
                    SettingsStringKey.EXTERNAL_STORAGE_ACTION -> mainViewModel.setExternalStorageAction(value)
                    SettingsStringKey.STORAGE_OPEN_ACTION -> mainViewModel.setStorageOpenAction(value)
                    SettingsStringKey.FILE_OPEN_ACTION -> mainViewModel.setFileOpenAction(value)
                    SettingsStringKey.BACK_BUTTON_BEHAVIOR -> mainViewModel.setBackButtonBehavior(value)
                    SettingsStringKey.ARCHIVE_DIRECTORY -> mainViewModel.setArchiveDirectory(value)
                    SettingsStringKey.TOOLBAR_COLOR -> mainViewModel.setToolbarColor(value)
                    SettingsStringKey.FILE_ICON_THEME -> mainViewModel.setFileIconTheme(value)
                    SettingsStringKey.FOLDER_COLOR -> mainViewModel.setFolderColor(value)
                    SettingsStringKey.LIST_ITEM_SIZE -> mainViewModel.setListItemSize(value)
                    SettingsStringKey.FONT_SIZE -> mainViewModel.setFontSize(value)
                    SettingsStringKey.BACKGROUND_STYLE -> mainViewModel.setBackgroundStyle(value)
                    SettingsStringKey.DEFAULT_SORT_FIELD -> mainViewModel.setDefaultSortField(value)
                    SettingsStringKey.DEFAULT_SORT_DIRECTION -> mainViewModel.setDefaultSortDirection(value)
                    SettingsStringKey.DEFAULT_VIEW_MODE -> mainViewModel.setDefaultViewMode(value)
                    SettingsStringKey.DEFAULT_CHARACTER_ENCODING -> mainViewModel.setDefaultCharacterEncoding(value)
                    SettingsStringKey.SEVEN_ZIP_METHOD -> mainViewModel.setSevenZipMethod(value)
                }
            }

            override suspend fun setBooleanPref(key: SettingsBooleanKey, value: Boolean) {
                when (key) {
                    SettingsBooleanKey.CONFIRM_BEFORE_CANCEL -> mainViewModel.setConfirmBeforeCancel(value)
                    SettingsBooleanKey.CONFIRM_BEFORE_OVERWRITE -> mainViewModel.setConfirmBeforeOverwrite(value)
                    SettingsBooleanKey.DELETE_AFTER_COMPRESSION -> mainViewModel.setDeleteAfterCompression(value)
                    SettingsBooleanKey.INTERACTIVE_PASTE -> mainViewModel.setInteractivePaste(value)
                    SettingsBooleanKey.USE_CUSTOM_ARCHIVE_DIR -> mainViewModel.setUseCustomArchiveDir(value)
                    SettingsBooleanKey.SHOW_FAB -> mainViewModel.setShowFab(value)
                    SettingsBooleanKey.TRANSPARENT_ADD_BUTTONS -> mainViewModel.setTransparentAddButtons(value)
                    SettingsBooleanKey.ENABLE_ANIMATIONS -> mainViewModel.setEnableAnimations(value)
                    SettingsBooleanKey.ENABLE_FAST_SCROLL -> mainViewModel.setEnableFastScroll(value)
                    SettingsBooleanKey.SHOW_FAVORITES_PANEL -> mainViewModel.setShowFavoritesPanel(value)
                    SettingsBooleanKey.SHOW_PARENT_DIRECTORY -> mainViewModel.setShowParentDirectory(value)
                    SettingsBooleanKey.SHOW_HIDDEN_FILES -> mainViewModel.setShowHiddenFiles(value)
                    SettingsBooleanKey.SHOW_FILE_SIZE -> mainViewModel.setShowFileSize(value)
                    SettingsBooleanKey.SHOW_FILE_DATE -> mainViewModel.setShowFileDate(value)
                    SettingsBooleanKey.SHOW_FILE_TIME -> mainViewModel.setShowFileTime(value)
                    SettingsBooleanKey.SHOW_THUMBNAILS -> mainViewModel.setShowThumbnails(value)
                    SettingsBooleanKey.PDF_THUMBNAILS -> mainViewModel.setPdfThumbnails(value)
                    SettingsBooleanKey.VIDEO_THUMBNAILS -> mainViewModel.setVideoThumbnails(value)
                    SettingsBooleanKey.MUSIC_ARTWORK -> mainViewModel.setMusicArtwork(value)
                    SettingsBooleanKey.APK_ICONS -> mainViewModel.setApkIcons(value)
                    SettingsBooleanKey.SHOW_FOLDER_SIZES -> mainViewModel.setShowFolderSizes(value)
                    SettingsBooleanKey.OPEN_FILES_DIRECTLY_FROM_ARCHIVE -> mainViewModel.setOpenFilesDirectlyFromArchive(value)
                    SettingsBooleanKey.FORCE_ALL_COMPRESSION_LEVELS -> mainViewModel.setForceAllCompressionLevels(value)
                    SettingsBooleanKey.SOLID_COMPRESSION -> mainViewModel.setSolidCompression(value)
                    SettingsBooleanKey.COMBINE_PIPELINE_OPERATIONS -> mainViewModel.setCombinePipelineOperations(value)
                    SettingsBooleanKey.APP_LOCK_ENABLED -> mainViewModel.setAppLockEnabled(value)
                    SettingsBooleanKey.BIOMETRIC_UNLOCK_ENABLED -> mainViewModel.setBiometricUnlockEnabled(value)
                }
            }

            override suspend fun setIntPref(key: SettingsIntKey, value: Int) {
                when (key) {
                    SettingsIntKey.TRASH_RETENTION_DAYS -> mainViewModel.setTrashRetentionDays(value)
                    SettingsIntKey.SEVEN_ZIP_COMPRESSION_LEVEL -> mainViewModel.setSevenZipCompressionLevel(value)
                    SettingsIntKey.ZIP_COMPRESSION_LEVEL -> mainViewModel.setZipCompressionLevel(value)
                    SettingsIntKey.COMPRESSION_PARALLELISM -> mainViewModel.setCompressionParallelism(value)
                    SettingsIntKey.VAULT_AUTO_LOCK_TIMEOUT_MINUTES -> mainViewModel.setVaultAutoLockTimeoutMinutes(value)
                }
            }

            override suspend fun disableAppLock() = mainViewModel.disableAppLock()
            override suspend fun refreshStorageBreakdown() = mainViewModel.refreshStorageBreakdown()
            override suspend fun clearStorageCategory(category: com.nexo.filemanager.core.model.NexoStorageCategory) =
                mainViewModel.clearStorageCategory(category)
            override suspend fun clearAllRegenerableCaches() = mainViewModel.clearAllRegenerableCaches()
            override suspend fun setFeatureFlag(flagId: String, enabled: Boolean) =
                mainViewModel.setFeatureFlag(flagId, enabled)
            override fun selectDiagnosticsPreset(preset: com.nexo.filemanager.core.diagnostics.BenchmarkPreset) =
                mainViewModel.selectDiagnosticsPreset(preset)
            override suspend fun runDiagnosticsBenchmark(preset: com.nexo.filemanager.core.diagnostics.BenchmarkPreset) =
                mainViewModel.runDiagnosticsBenchmark(preset)
            override fun shareDiagnosticsReport(report: String) = mainViewModel.shareFile(report)
            override suspend fun loadOpenSourceLicenses() = mainViewModel.loadOpenSourceLicenses()
            override suspend fun importCustomFont(
                slot: com.nexo.filemanager.designsystem.theme.CustomFontSlot,
                uriString: String,
            ) = mainViewModel.importCustomFont(slot, uriString)
            override suspend fun clearCustomFontSlot(
                slot: com.nexo.filemanager.designsystem.theme.CustomFontSlot,
            ) = mainViewModel.clearCustomFontSlot(slot)
            override suspend fun resetCustomFont() = mainViewModel.resetCustomFont()
        }

    private fun createBrowseRepository(mainViewModel: NexoMainViewModel): BrowseRepository =
        object : BrowseRepository {
            override val listState: StateFlow<BrowseListState> = mainViewModel.browseListState
            override val selectionState: StateFlow<BrowseSelectionState> = mainViewModel.browseSelectionState
            override val displayPrefs: StateFlow<BrowseDisplayPrefs> = mainViewModel.browseDisplayPrefs
            override val overlayState: StateFlow<BrowseOverlayState> = mainViewModel.browseOverlayState
            override val shelfState: StateFlow<ShelfUiState> = mainViewModel.shelfState

            override fun currentPath(): String = mainViewModel.currentBrowsePath()
            override fun canNavigateUp(): Boolean = mainViewModel.canNavigateUp()
            override fun getScrollPosition(path: String): Pair<Int, Int> = mainViewModel.getScrollPosition(path)
            override fun saveScrollPosition(path: String, firstVisibleItemIndex: Int, offsetPx: Int) =
                mainViewModel.saveScrollPosition(path, firstVisibleItemIndex, offsetPx)

            override fun loadDirectory(path: String, forceDiskRefresh: Boolean) =
                mainViewModel.loadDirectory(path, forceDiskRefresh)
            override fun navigateUp(): Boolean = mainViewModel.navigateUp()
            override fun loadSecondaryDirectory(path: String) = mainViewModel.loadSecondaryDirectory(path)
            override fun toggleDualPane() = mainViewModel.toggleDualPane()
            override fun setActivePane(pane: Int) = mainViewModel.setActivePane(pane)
            override fun newBrowseTab() = mainViewModel.newBrowseTab()
            override fun selectBrowseTab(tabId: String) = mainViewModel.selectBrowseTab(tabId)
            override fun closeBrowseTab(tabId: String) = mainViewModel.closeBrowseTab(tabId)
            override fun copyPathToClipboard(path: String) = mainViewModel.copyPathToClipboard(path)
            override fun changeViewMode(mode: ViewMode) = mainViewModel.changeViewMode(mode)
            override fun changeSort(sortSpec: SortSpec) = mainViewModel.changeSort(sortSpec)
            override fun toggleShowHidden() = mainViewModel.toggleShowHidden()
            override fun togglePinCurrentFolder() = mainViewModel.togglePinCurrentFolder()
            override fun togglePinFolder(path: String) = mainViewModel.togglePinFolder(path)
            override fun createFolder(name: String) = mainViewModel.createFolder(name)
            override fun createEmptyFile(name: String) = mainViewModel.createEmptyFile(name)
            override fun openEntry(entry: FileEntry) = mainViewModel.openEntry(entry)
            override fun openWithSystem(entry: FileEntry) = mainViewModel.openWithSystem(entry)
            override fun toggleSelect(path: String) = mainViewModel.toggleSelect(path)
            override fun selectAll() = mainViewModel.selectAll()
            override fun invertSelection() = mainViewModel.invertSelection()
            override fun rangeSelect() = mainViewModel.rangeSelect()
            override fun clearSelection() = mainViewModel.clearSelection()
            override fun copyOrMoveSelected(destDir: String, move: Boolean) =
                mainViewModel.copyOrMoveSelected(destDir, move)
            override fun copyOrMoveToOtherPane(move: Boolean) = mainViewModel.copyOrMoveToOtherPane(move)
            override fun stageClipboardFromSelection(move: Boolean) =
                mainViewModel.stageClipboardFromSelection(move)
            override fun stageClipboardSingle(entry: FileEntry, move: Boolean) =
                mainViewModel.stageClipboardSingle(entry, move)
            override fun pasteClipboardHere() = mainViewModel.pasteClipboardHere()
            override fun clearClipboard() = mainViewModel.clearClipboard()
            override fun deleteSelectedToTrash() = mainViewModel.deleteSelectedToTrash()
            override fun deleteEntryToTrash(entry: FileEntry) = mainViewModel.deleteEntryToTrash(entry)
            override fun shareSelected() = mainViewModel.shareSelected()
            override fun shareEntry(entry: FileEntry) = mainViewModel.shareEntry(entry)
            override fun renameEntry(entry: FileEntry, newName: String) = mainViewModel.renameEntry(entry, newName)
            override fun executeBatchRename(items: List<BatchRenamePreviewItem>) =
                mainViewModel.executeBatchRename(items)
            override fun pinFolderShortcut(entry: FileEntry) = mainViewModel.pinFolderShortcut(entry)
            override fun toggleVaultEntry(entry: FileEntry) = mainViewModel.toggleVaultEntry(entry)
            override fun dismissPreview() = mainViewModel.dismissPreview()
            override fun dismissCoachmark() = mainViewModel.markFeatureDiscovered("browse")
            override fun requestShizuku() = mainViewModel.requestShizukuPermission()
            override fun compressSelected(name: String, format: String, destDir: String, password: String?) =
                mainViewModel.compressSelected(name, format, destDir, password)
            override fun extractArchive(archivePath: String, destDir: String) =
                mainViewModel.extractArchive(archivePath, destDir)
            override fun browseArchiveContents(entry: FileEntry) = mainViewModel.browseArchiveContents(entry)
            override fun promptArchiveOrApkAction(entry: FileEntry) = mainViewModel.promptArchiveOrApkAction(entry)
            override fun openArchiveEntry(archivePath: String, entry: ArchiveEntry) =
                mainViewModel.openArchiveEntry(archivePath, entry)
            override fun extractAllFromArchive(archivePath: String) = mainViewModel.extractAllFromArchive(archivePath)
            override fun dismissArchiveViewer() = mainViewModel.dismissArchiveViewer()
            override fun resolveConflict(resolution: FileErrorResolution, applyToAll: Boolean) =
                mainViewModel.resolveFileConflict(resolution, applyToAll)
            override fun openDeepProperties(entry: FileEntry) = mainViewModel.loadDeepProperties(entry)
            override fun dismissDeepProperties() = mainViewModel.dismissDeepProperties()
            override fun computeChecksums(entry: FileEntry) = mainViewModel.computeEntryChecksums(entry)
            override fun applyChmod(entry: FileEntry, mode: Int) = mainViewModel.applyEntryChmod(entry, mode)
            override fun changePreviewCharset(entry: FileEntry, charset: String) =
                mainViewModel.changePreviewCharset(entry, charset)
            override fun saveEditedText(entry: FileEntry, content: String, charset: String) =
                mainViewModel.saveEditedTextFile(entry, content, charset)
            override fun inspectKeyStore(entry: FileEntry, password: String?) =
                mainViewModel.inspectKeyStoreFile(entry, password)
            override fun loadHexPreview(entry: FileEntry) = mainViewModel.loadHexPreview(entry)
            override fun submitArchivePassword(password: String) = mainViewModel.submitArchivePassword(password)
            override fun dismissArchivePasswordPrompt() = mainViewModel.dismissArchivePasswordPrompt()
            override fun toggleShowFolderSizes() = mainViewModel.toggleShowFolderSizes()
            override fun extractSelectedFromArchive(
                archivePath: String,
                selectedPaths: List<String>,
                stripPrefix: String,
                destDir: String,
                removeAfterExtract: Boolean,
            ) = mainViewModel.extractSelectedFromArchive(archivePath, selectedPaths, stripPrefix, destDir, removeAfterExtract)
            override fun deleteZipEntries(archivePath: String, selectedPaths: List<String>) =
                mainViewModel.deleteZipEntries(archivePath, selectedPaths)
            override fun copyOrMoveInsideZip(
                archivePath: String,
                selectedPaths: List<String>,
                sourceSubPath: String,
                targetFolderInZip: String,
                isMove: Boolean,
            ) = mainViewModel.copyOrMoveInsideZip(archivePath, selectedPaths, sourceSubPath, targetFolderInZip, isMove)
            override fun pasteClipboardIntoZip(archivePath: String, targetFolderInZip: String) =
                mainViewModel.pasteClipboardIntoZip(archivePath, targetFolderInZip)
            override fun setEntryTagColor(entry: FileEntry, color: Int) = mainViewModel.setEntryTagColor(entry, color)
            override fun compareDualPanes() = mainViewModel.compareDualPanes()
            override fun dismissFolderDiff() = mainViewModel.dismissFolderDiff()
            override fun copyMissingDiffItems(toRight: Boolean) = mainViewModel.copyMissingDiffItems(toRight)
            override fun promptEncryptToNxVault(entry: FileEntry) = mainViewModel.promptEncryptToNxVault(entry)
            override fun promptDecryptNxVault(entry: FileEntry) = mainViewModel.promptDecryptNxVault(entry)
            override fun openShelf() = mainViewModel.openShelf()
            override fun dismissShelf() = mainViewModel.dismissShelf()
            override fun addSelectedToShelf() = mainViewModel.addSelectedToShelf()
            override fun addEntryToShelf(entry: FileEntry) = mainViewModel.addEntryToShelf(entry)
            override fun removeFromShelf(path: String) = mainViewModel.removeFromShelf(path)
            override fun clearShelf() = mainViewModel.clearShelf()
            override fun transferShelfToCurrentFolder(move: Boolean) =
                mainViewModel.transferShelfToCurrentFolder(move)
            override fun shareShelf() = mainViewModel.shareShelf()
            override fun compressShelf(name: String, format: String, destDir: String, password: String?) =
                mainViewModel.compressShelf(name, format, destDir, password)
            override fun setSelectedPaths(paths: Set<String>) = mainViewModel.setSelectedPaths(paths)
            override fun setQuickFilter(query: String, category: com.nexo.filemanager.core.model.FileCategory?) =
                mainViewModel.setQuickFilter(query, category)
            override fun toggleMediaGrid() = mainViewModel.toggleMediaGrid()
            override fun toggleFolderSpecificPref() = mainViewModel.toggleFolderSpecificPref()
            override fun listSubfolders(parentPath: String): List<Pair<String, String>> =
                mainViewModel.listSubfolders(parentPath)
            override fun openArchiveAsTab(entry: FileEntry) = mainViewModel.openArchiveAsTab(entry)
            override fun cycleBrowseTab(delta: Int) = mainViewModel.cycleBrowseTab(delta)
            override fun dropEntriesIntoFolder(sourcePaths: List<String>, targetFolderPath: String, isMove: Boolean) =
                mainViewModel.dropEntriesIntoFolder(sourcePaths, targetFolderPath, isMove)
            override fun toggleSecondarySelect(path: String) = mainViewModel.toggleSecondarySelect(path)
            override fun clearSecondarySelection() = mainViewModel.clearSecondarySelection()
            override fun copyOrMoveSecondaryToPrimary(move: Boolean) =
                mainViewModel.copyOrMoveSecondaryToPrimary(move)
            override fun minimizeAudioPlayer(entry: FileEntry, positionMs: Int, durationMs: Int, isPlaying: Boolean) =
                mainViewModel.minimizeAudioPlayer(entry, positionMs, durationMs, isPlaying)
        }
}
