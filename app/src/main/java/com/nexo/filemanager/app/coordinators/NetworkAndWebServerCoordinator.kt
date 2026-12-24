package com.nexo.filemanager.app.coordinators

import com.nexo.filemanager.app.MainUiEvent
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.app.runtime.NexoRuntimeManager
import com.nexo.filemanager.core.model.LanConnectionConfig
import com.nexo.filemanager.core.model.LanFileEntry
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.webserver.WebAuthCredentialCodec
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.feature.browse.BrowseListState
import com.nexo.filemanager.feature.home.LanBrowserUiState
import com.nexo.filemanager.fileaccess.LanNetworkManager
import com.nexo.filemanager.fileaccess.WebServerEngine
import com.nexo.filemanager.index.CacheEngine
import com.nexo.filemanager.orchestrator.CentralTaskOrchestrator
import com.nexo.filemanager.orchestrator.TaskGroup
import com.nexo.filemanager.orchestrator.TaskPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

private data class CachedLanListing(
    val entries: List<LanFileEntry>,
    val cachedAtMillis: Long,
)

internal class NetworkAndWebServerCoordinator(
    private val prefsRepo: NexoPreferencesRepository,
    private val orchestrator: CentralTaskOrchestrator,
    private val lanManager: LanNetworkManager,
    private val runtimeManager: NexoRuntimeManager,
    private val webServerEngine: WebServerEngine,
    private val cacheEngine: CacheEngine,
    private val appPrefs: StateFlow<NexoAppPreferences>,
    private val browseListRaw: MutableStateFlow<BrowseListState>,
    private val lanRawState: MutableStateFlow<LanBrowserUiState>,
    private val events: MutableSharedFlow<MainUiEvent>,
    private val scope: CoroutineScope,
    private val isPluginEnabled: (String) -> Boolean,
    private val emitPluginDisabledSnackbar: (String) -> Unit,
    private val volumeKeysForPaths: (List<String>) -> List<String>,
    private val onLoadDirectory: (String, Boolean) -> Unit,
    private val str: (Int, Array<out Any>) -> String,
) {
    private val lanListingCache = object : LinkedHashMap<String, CachedLanListing>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedLanListing>?): Boolean = size > 64
    }

    fun startWifiShare(rootDir: String, pinCode: String) {
        if (!isPluginEnabled(BuiltInPluginIds.WIFI_TRANSFER)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_wifi_transfer, emptyArray()))
            return
        }
        scope.launch {
            runtimeManager.startWifiTransfer(rootDir = rootDir, pinCode = pinCode).onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun stopWifiShare() {
        scope.launch {
            runtimeManager.stopWifiTransfer()
        }
    }

    fun addLanServer(config: LanConnectionConfig) {
        if (!isPluginEnabled(BuiltInPluginIds.LAN_CLIENT)) return
        scope.launch {
            val updated = appPrefs.value.lanConnections.filterNot { it.id == config.id } + config
            prefsRepo.saveLanConnections(updated)
        }
    }

    fun deleteLanServer(id: String) {
        if (!isPluginEnabled(BuiltInPluginIds.LAN_CLIENT)) return
        scope.launch {
            val updated = appPrefs.value.lanConnections.filterNot { it.id == id }
            prefsRepo.saveLanConnections(updated)
        }
    }

    fun connectLanServer(config: LanConnectionConfig) {
        if (!isPluginEnabled(BuiltInPluginIds.LAN_CLIENT)) {
            emitPluginDisabledSnackbar(str(DesignR.string.tool_lan_client, emptyArray()))
            return
        }
        lanRawState.update {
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
        lanRawState.update { LanBrowserUiState(savedServers = it.savedServers) }
    }

    fun openLanDir(remotePath: String) {
        val server = lanRawState.value.activeServer ?: return
        val cacheKey = "${server.id}::$remotePath"
        scope.launch {
            lanRawState.update {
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
                lanRawState.update {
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
                    lanRawState.update {
                        it.copy(
                            entries = cached.entries,
                            isLoading = false,
                            isOfflineCache = true,
                            cachedAtMillis = cached.cachedAtMillis,
                            errorMessage = err.message ?: "Connection failed",
                        )
                    }
                } else {
                    lanRawState.update {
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
        val cur = lanRawState.value.remotePath.trimEnd('/')
        if (cur.isEmpty() || cur == "/") return
        val parent = cur.substringBeforeLast('/').ifBlank { "/" }
        openLanDir(parent)
    }

    fun refreshLanDir() {
        openLanDir(lanRawState.value.remotePath)
    }

    fun downloadLanFile(entry: LanFileEntry) {
        val server = lanRawState.value.activeServer ?: return
        val destDir = browseListRaw.value.currentPath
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
                onLoadDirectory(destDir, true)
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_lan_downloaded, arrayOf(entry.name))))
            }.onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun uploadLocalFileToLan(localPath: String) {
        val server = lanRawState.value.activeServer ?: return
        val remoteDir = lanRawState.value.remotePath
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
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.msg_lan_uploaded, arrayOf(file.name))))
            }.onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun createLanFolder(folderName: String) {
        val server = lanRawState.value.activeServer ?: return
        val remoteDir = lanRawState.value.remotePath
        scope.launch {
            lanManager.createFolder(server, remoteDir, folderName).onSuccess {
                openLanDir(remoteDir)
            }.onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun deleteLanEntry(entry: LanFileEntry) {
        val server = lanRawState.value.activeServer ?: return
        scope.launch {
            lanManager.deleteEntry(server, entry).onSuccess {
                openLanDir(lanRawState.value.remotePath)
            }.onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun selectActiveWebsiteProfile(profileId: String) {
        scope.launch {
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
        scope.launch {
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
        scope.launch {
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
            emitPluginDisabledSnackbar(str(DesignR.string.tool_web_server, emptyArray()))
            return
        }
        scope.launch {
            val profiles = appPrefs.value.websiteProfiles
            val targetId = profileId ?: appPrefs.value.activeWebsiteProfileId
            val target = profiles.firstOrNull { it.id == targetId } ?: profiles.firstOrNull()
            if (target == null) {
                events.tryEmit(MainUiEvent.Snackbar("No website profile configured."))
                return@launch
            }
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
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun stopWebServer() {
        scope.launch {
            runtimeManager.stopWebServer()
            prefsRepo.setWebServerWasRunning(false)
            events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.webserver_msg_stopped, emptyArray())))
        }
    }

    fun refreshWebServerDiagnostics(rootPath: String? = null) {
        scope.launch(Dispatchers.IO) {
            val active = appPrefs.value.websiteProfiles.firstOrNull {
                it.id == appPrefs.value.activeWebsiteProfileId
            } ?: appPrefs.value.websiteProfiles.firstOrNull()
            webServerEngine.refreshDiagnostics(rootPath ?: active?.rootPath)
        }
    }

    fun createWebSqliteDatabase(rootPath: String, dbName: String) {
        if (!isPluginEnabled(BuiltInPluginIds.WEB_SERVER)) return
        scope.launch(Dispatchers.IO) {
            webServerEngine.createSqliteDatabaseFile(rootPath, dbName).onSuccess { file ->
                cacheEngine.invalidateDirectory(rootPath)
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.webserver_msg_db_created, arrayOf(file.name))))
            }.onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun createSampleWebsiteFiles(rootPath: String, mode: WebHostingMode) {
        scope.launch(Dispatchers.IO) {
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
                events.tryEmit(MainUiEvent.Snackbar(str(DesignR.string.webserver_msg_starter_created, arrayOf(rootPath))))
            }.onFailure { err ->
                events.tryEmit(MainUiEvent.Snackbar(err.message ?: str(DesignR.string.msg_access_error, emptyArray())))
            }
        }
    }

    fun clearWebServerLogs() {
        webServerEngine.clearLogs()
    }
}
