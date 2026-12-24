package com.nexo.filemanager.app.coordinators

import android.content.ComponentCallbacks2
import android.content.Context
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.nexo.filemanager.app.MainUiEvent
import com.nexo.filemanager.app.prefs.CustomFontStorage
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.core.features.NexoFeatureFlagCatalog
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.model.NexoStorageCategory
import com.nexo.filemanager.core.model.StorageAnalysisSnapshot
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.search.NaturalLanguageSearchParser
import com.nexo.filemanager.core.search.SearchQueryParser
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.feature.search.SearchUiState
import com.nexo.filemanager.fileaccess.CacheBudgetManager
import com.nexo.filemanager.fileaccess.FileOperationsExecutor
import com.nexo.filemanager.fileaccess.GitHubAutoUpdater
import com.nexo.filemanager.fileaccess.StorageSourceRegistry
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.index.IndexingEngine
import com.nexo.filemanager.index.NexoIndexDatabase
import com.nexo.filemanager.index.StorageAnalyzerEngine
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.ResourcePressure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

internal class SearchAndStorageCoordinator(
    private val context: Context,
    private val prefsRepo: NexoPreferencesRepository,
    private val orchestrator: CentralTaskOrchestrator,
    private val storageRegistry: StorageSourceRegistry,
    private val fileOps: FileOperationsExecutor,
    private val cacheBudgetManager: CacheBudgetManager,
    private val cacheEngine: CacheEngine,
    private val storageAnalyzer: StorageAnalyzerEngine,
    private val database: NexoIndexDatabase,
    private val indexingEngine: IndexingEngine,
    private val autoUpdater: GitHubAutoUpdater,
    private val cleanupJournalCoordinator: CleanupAndJournalCoordinator,
    private val appPrefs: StateFlow<NexoAppPreferences>,
    private val volumes: MutableStateFlow<List<StorageVolumeInfo>>,
    private val browseListRaw: MutableStateFlow<BrowseListState>,
    private val searchState: MutableStateFlow<SearchUiState>,
    private val analyzerSnapshot: MutableStateFlow<StorageAnalysisSnapshot>,
    private val storageBreakdown: MutableStateFlow<NexoStorageBreakdown>,
    private val trashState: MutableStateFlow<List<TrashEntry>>,
    private val isAppLocked: MutableStateFlow<Boolean>,
    private val events: MutableSharedFlow<MainUiEvent>,
    private val scope: CoroutineScope,
    private val isFlagEnabled: (String) -> Boolean,
    private val onLoadDirectory: (String, Boolean) -> Unit,
    private val onRefreshHomeLists: suspend () -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    private var searchJob: Job? = null
    private var analyzerScanJob: Job? = null

    fun openSearchFromBrowse() {
        val curPath = browseListRaw.value.currentPath
        val folderName = File(curPath).name.ifBlank { curPath }
        searchState.update {
            it.copy(
                scope = SearchScope.CURRENT_WITH_SUBFOLDERS,
                currentFolderName = folderName,
                autoFocusOnEnter = false,
            )
        }
        executeSearch(searchState.value.query, SearchScope.CURRENT_WITH_SUBFOLDERS)
    }

    fun updateSearchQuery(newQuery: String) {
        val curPath = browseListRaw.value.currentPath
        val folderName = File(curPath).name.ifBlank { curPath }
        searchState.update { it.copy(query = newQuery, currentFolderName = folderName) }
        executeSearch(newQuery, searchState.value.scope)
    }

    fun updateSearchScope(newScope: SearchScope) {
        val curPath = browseListRaw.value.currentPath
        val folderName = File(curPath).name.ifBlank { curPath }
        searchState.update { it.copy(scope = newScope, currentFolderName = folderName) }
        executeSearch(searchState.value.query, newScope)
    }

    fun toggleSearchFilterToken(token: String) {
        val current = searchState.value.query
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

    fun reRunCurrentSearch() {
        executeSearch(searchState.value.query, searchState.value.scope)
    }

    fun executeSearch(query: String, scopeType: SearchScope) {
        searchJob?.cancel()
        if (query.isBlank()) {
            searchState.update { it.copy(results = emptyList(), interpretedChips = emptyList()) }
            return
        }
        searchJob = scope.launch(Dispatchers.IO) {
            val curPath = browseListRaw.value.currentPath
            val (parsed, chips) = if (isFlagEnabled(NexoFeatureFlagCatalog.FLAG_NATURAL_LANGUAGE_SEARCH)) {
                val nl = NaturalLanguageSearchParser.parse(query)
                nl.parsedQuery to nl.interpretedChips
            } else {
                SearchQueryParser.parse(query) to emptyList()
            }
            val cacheKey = "${parsed.toCanonicalQuery()}|${scopeType.name}|$curPath"
            val cached = cacheEngine.getSearch(cacheKey)
            if (cached != null) {
                searchState.update { it.copy(results = cached, interpretedChips = chips) }
                return@launch
            }
            val found = database.searchEntries(
                parsed = parsed,
                scope = scopeType,
                currentFolderPath = curPath,
                boostFrequent = appPrefs.value.boostFrequentSearch,
                limit = 250,
            )
            val combined = if (found.size < 5 && parsed.textTerms.isNotEmpty() && parsed.contentTerm == null) {
                ensureActive()
                val candidates = database.queryFuzzyCandidates(
                    parsed = parsed,
                    scope = scopeType,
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
                searchState.update { it.copy(history = database.getSearchHistory()) }
            }
            searchState.update {
                it.copy(
                    results = combined,
                    interpretedChips = chips,
                    isIndexScanning = indexingEngine.progress.value.isScanning,
                )
            }
        }
    }

    fun clearSearchHistory() {
        scope.launch(Dispatchers.IO) {
            database.clearSearchHistory()
            searchState.update { it.copy(history = emptyList()) }
        }
    }

    fun startBackgroundIndex(
        rebuild: Boolean,
        targetVolumesList: List<StorageVolumeInfo> = volumes.value,
        ignoreMtimeCache: Boolean = false,
    ) {
        val title = if (rebuild) {
            str(DesignR.string.task_rebuilding_index, emptyArray())
        } else {
            str(DesignR.string.task_indexing_storage, emptyArray())
        }
        val targetVolumes = targetVolumesList.ifEmpty { volumes.value }
        if (targetVolumes.isNotEmpty()) {
            indexingEngine.startBackgroundIndex(
                volumes = targetVolumes,
                rebuild = rebuild,
                taskTitle = title,
                ignoreMtimeCache = ignoreMtimeCache,
            )
        } else {
            scope.launch(Dispatchers.IO) {
                val discovered = runCatching { storageRegistry.discoverVolumes() }.getOrDefault(emptyList())
                if (discovered.isNotEmpty()) {
                    volumes.value = discovered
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

    suspend fun runStartupStorageHygiene() {
        runCatching { autoUpdater.cleanupStaleUpdatesOnStartup() }
        runCatching { cacheBudgetManager.enforceBudget() }
        runCatching { reconcileOrphanedTrashFiles() }
        runCatching { database.compactIfBloated() }
        refreshStorageBreakdownInternal()
    }

    fun refreshStorageBreakdown() {
        scope.launch(Dispatchers.IO) {
            refreshStorageBreakdownInternal()
        }
    }

    fun refreshStorageBreakdownInternal() {
        val dbFile = File(context.filesDir, "nexo_index.db")
        val internalTrashDirs = listOfNotNull(
            File(context.filesDir, ".nexo_trash"),
            context.getExternalFilesDir(".nexo_trash"),
        )
        storageBreakdown.value = cacheBudgetManager.inspectStorageUsage(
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

    suspend fun purgeExpiredTrash() {
        val days = runCatching { prefsRepo.preferences.first().trashRetentionDays }
            .getOrDefault(appPrefs.value.trashRetentionDays)
        if (days <= 0) return
        val cutoffMillis = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
        val expired = runCatching { database.getExpiredTrashEntries(cutoffMillis) }.getOrDefault(emptyList())
        if (expired.isEmpty()) return
        val deletedIds = mutableListOf<Long>()
        for (item in expired) {
            val deleted = runCatching { fileOps.permanentlyDelete(item.trashPath) }.getOrDefault(false)
            if (deleted || !File(item.trashPath).exists()) {
                deletedIds.add(item.id)
            }
        }
        if (deletedIds.isNotEmpty()) {
            runCatching { database.deleteTrashRowsByIds(deletedIds) }
            runCatching { trashState.value = database.getTrashEntries() }
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_trash_auto_cleaned, arrayOf(deletedIds.size))))
        }
    }

    fun runStorageAnalysis(
        rootPath: String = volumes.value.firstOrNull()?.rootPath ?: "/storage/emulated/0",
        forceFullScan: Boolean = false,
    ) {
        analyzerScanJob?.cancel()
        analyzerScanJob = scope.launch(Dispatchers.IO) {
            if (!forceFullScan) {
                val indexedCount = runCatching { database.countTotalIndexedEntries() }.getOrDefault(0L)
                if (indexedCount > 0L) {
                    val instant = runCatching { database.queryStorageAnalysisFromIndex(rootPath) }.getOrNull()
                    if (instant != null && (instant.totalScannedBytes > 0L || instant.folderBreakdown.isNotEmpty())) {
                        analyzerSnapshot.value = instant
                        return@launch
                    }
                }
            }
            analyzerSnapshot.value = StorageAnalysisSnapshot(rootPath = rootPath, isScanning = true)
            try {
                val result = storageAnalyzer.analyze(
                    rootPath = rootPath,
                    includeHidden = appPrefs.value.showHiddenFiles,
                    onProgress = { folderName ->
                        analyzerSnapshot.update {
                            if (it.isScanning) it.copy(scanProgressMessage = folderName) else it
                        }
                    },
                )
                analyzerSnapshot.value = result
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                analyzerSnapshot.update {
                    it.copy(isScanning = false, scanProgressMessage = "")
                }
            }
        }
    }

    fun scanAnalyzerDuplicates(rootPath: String = analyzerSnapshot.value.rootPath) {
        analyzerScanJob?.cancel()
        analyzerScanJob = scope.launch(Dispatchers.IO) {
            analyzerSnapshot.update {
                it.copy(isScanning = true, scanProgressMessage = "Duplicates")
            }
            try {
                val groups = storageAnalyzer.analyzeDuplicatesOnly(
                    rootPath = rootPath,
                    includeHidden = appPrefs.value.showHiddenFiles,
                    onProgress = { msg ->
                        analyzerSnapshot.update {
                            if (it.isScanning) it.copy(scanProgressMessage = msg) else it
                        }
                    },
                )
                analyzerSnapshot.update {
                    it.copy(isScanning = false, scanProgressMessage = "", duplicateGroups = groups)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                analyzerSnapshot.update {
                    it.copy(isScanning = false, scanProgressMessage = "")
                }
            }
        }
    }

    fun cancelStorageAnalysis() {
        analyzerScanJob?.cancel()
        analyzerScanJob = null
        analyzerSnapshot.update {
            if (it.isScanning) it.copy(isScanning = false, scanProgressMessage = "") else it
        }
    }

    fun cleanAllDuplicates() {
        val groups = analyzerSnapshot.value.duplicateGroups
        val pathsToDelete = groups.flatMap { group ->
            group.entries.sortedByDescending { it.modifiedAtMillis }.drop(1).map { it.path }
        }
        if (pathsToDelete.isNotEmpty()) {
            deleteAnalyzerPaths(pathsToDelete)
        }
    }

    fun cleanEmptyFolders() {
        val folders = analyzerSnapshot.value.emptyFolders
        if (folders.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                folders.forEach { path ->
                    runCatching { File(path).delete() }
                    File(path).parent?.let { cacheEngine.invalidateDirectory(it) }
                }
                runCatching { database.deleteEntriesByPaths(folders) }
                analyzerSnapshot.update { it.copy(emptyFolders = emptyList()) }
                onLoadDirectory(browseListRaw.value.currentPath, true)
            }
        }
    }

    fun deleteAnalyzerPaths(paths: List<String>) {
        if (paths.isEmpty()) return
        val pathSet = paths.toHashSet()
        scope.launch(Dispatchers.IO) {
            val outcome = fileOps.moveToTrash(paths)
            runCatching { database.deleteEntriesByPaths(paths) }
            paths.mapNotNull { File(it).parent }.distinct().forEach { cacheEngine.invalidateDirectory(it) }
            analyzerSnapshot.update { snap ->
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
                events.tryEmit(
                    MainUiEvent.Snackbar(str(DesignR.string.analyzer_deleted_dups, arrayOf(outcome.trashedPairs.size)))
                )
            }
            onRefreshHomeLists()
            refreshStorageBreakdownInternal()
            if (browseListRaw.value.currentPath in paths.mapNotNull { File(it).parent }) {
                onLoadDirectory(browseListRaw.value.currentPath, true)
            }
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    fun clearAppCache() {
        scope.launch(Dispatchers.IO) {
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
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, arrayOf(formatted))))
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    fun clearAllRegenerableCaches() {
        scope.launch(Dispatchers.IO) {
            cacheEngine.clearAll()
            runCatching {
                val loader = context.imageLoader
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            val freed = runCatching { cacheBudgetManager.clearAllRegenerableCaches() }.getOrDefault(0L)
            refreshStorageBreakdownInternal()
            val formatted = ByteSizeFormatter.format(freed)
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, arrayOf(formatted))))
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    fun clearStorageCategory(category: NexoStorageCategory) {
        scope.launch(Dispatchers.IO) {
            when (category) {
                NexoStorageCategory.IMAGE_THUMBNAIL_CACHE -> {
                    runCatching {
                        val loader = context.imageLoader
                        loader.memoryCache?.clear()
                        loader.diskCache?.clear()
                    }
                    val freed = runCatching { cacheBudgetManager.clearCategory(category) }.getOrDefault(0L)
                    refreshStorageBreakdownInternal()
                    events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, arrayOf(ByteSizeFormatter.format(freed)))))
                }
                NexoStorageCategory.ARCHIVE_PREVIEW_CACHE,
                NexoStorageCategory.INTENT_STAGING_CACHE,
                NexoStorageCategory.WEB_SERVER_TEMP_AND_SESSIONS -> {
                    val freed = runCatching { cacheBudgetManager.clearCategory(category) }.getOrDefault(0L)
                    refreshStorageBreakdownInternal()
                    events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, arrayOf(ByteSizeFormatter.format(freed)))))
                }
                NexoStorageCategory.UPDATE_APKS -> {
                    val before = File(context.cacheDir, CacheBudgetManager.UPDATES_DIR)
                        .takeIf { it.exists() }
                        ?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
                    autoUpdater.clearCachedUpdates()
                    cacheBudgetManager.clearCategory(category)
                    refreshStorageBreakdownInternal()
                    events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, arrayOf(ByteSizeFormatter.format(before)))))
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
                    events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_nexo_storage_compacted, arrayOf(ByteSizeFormatter.format(reclaimed)))))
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
                    onRefreshHomeLists()
                    refreshStorageBreakdownInternal()
                    events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_cache_cleared, arrayOf(ByteSizeFormatter.format(freed)))))
                }
            }
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    fun wipeAllAppData(includeSafeVault: Boolean = false) {
        scope.launch(Dispatchers.IO) {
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
            runCatching { CustomFontStorage.clearAllFonts(context) }
            prefsRepo.clearAll(preserveVaultAndLock = !includeSafeVault)
            if (includeSafeVault) {
                isAppLocked.value = false
            }
            onRefreshHomeLists()
            refreshStorageBreakdownInternal()
            onLoadDirectory(browseListRaw.value.currentPath, true)
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_all_data_cleared, emptyArray())))
        }
    }

    fun onTrimMemoryLevel(level: Int) {
        val critical = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        cacheEngine.trimForLowMemory(aggressive = critical)
        orchestrator.setResourcePressure(
            if (critical) ResourcePressure.LOW_MEMORY else ResourcePressure.NORMAL
        )
    }
}
