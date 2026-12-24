package com.nexo.filemanager.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.app.NexoMainViewModel
import com.nexo.filemanager.app.apps.AppManagerModal
import com.nexo.filemanager.app.prefs.NexoAppPreferences
import com.nexo.filemanager.app.security.SafeVaultModal
import com.nexo.filemanager.app.security.SetupPinWizardDialog
import com.nexo.filemanager.core.features.NexoFeatureFlagCatalog
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.feature.home.LanClientsModal
import com.nexo.filemanager.feature.home.PluginCenterModal
import com.nexo.filemanager.feature.home.StorageAnalyzerModal
import com.nexo.filemanager.feature.home.WebServerModal
import com.nexo.filemanager.feature.home.WifiTransferDialog

@Composable
internal fun MainPluginModalsHost(
    viewModel: NexoMainViewModel,
    prefs: NexoAppPreferences,
    showStorageAnalyzer: Boolean,
    onDismissStorageAnalyzer: () -> Unit,
    showWifiTransfer: Boolean,
    onDismissWifiTransfer: () -> Unit,
    showLanClients: Boolean,
    onDismissLanClients: () -> Unit,
    showAppManager: Boolean,
    onDismissAppManager: () -> Unit,
    showSafeVault: Boolean,
    onDismissSafeVault: () -> Unit,
    showWebServer: Boolean,
    onDismissWebServer: () -> Unit,
    showPluginCenter: Boolean,
    onDismissPluginCenter: () -> Unit,
    showSetupPinWizard: Boolean,
    onDismissSetupPinWizard: () -> Unit,
    openPluginById: (String) -> Unit,
) {
    if (showStorageAnalyzer) {
        val analyzerSnapshot by viewModel.analyzerSnapshot.collectAsStateWithLifecycle()
        StorageAnalyzerModal(
            snapshot = analyzerSnapshot,
            onRescan = { viewModel.runStorageAnalysis(analyzerSnapshot.rootPath, forceFullScan = true) },
            onScanDuplicates = { viewModel.scanAnalyzerDuplicates(analyzerSnapshot.rootPath) },
            onOpenPath = { path ->
                if (analyzerSnapshot.isScanning) viewModel.cancelStorageAnalysis()
                viewModel.loadDirectory(path)
                onDismissStorageAnalyzer()
            },
            onOpenFile = { entry ->
                if (analyzerSnapshot.isScanning) viewModel.cancelStorageAnalysis()
                if (entry.isDirectory) {
                    viewModel.loadDirectory(entry.path)
                } else {
                    viewModel.openEntry(entry)
                }
                onDismissStorageAnalyzer()
            },
            onDeletePaths = { viewModel.deleteAnalyzerPaths(it) },
            onCleanAllDuplicates = { viewModel.cleanAllDuplicates() },
            onCleanEmptyFolders = { viewModel.cleanEmptyFolders() },
            showCleanupAction = viewModel.isFlagEnabled(
                NexoFeatureFlagCatalog.FLAG_CONFIRMED_CLEANUP,
                prefs.featureFlagOverrides,
            ),
            onOpenCleanup = {
                if (analyzerSnapshot.isScanning) viewModel.cancelStorageAnalysis()
                onDismissStorageAnalyzer()
                viewModel.openCleanupModal()
            },
            onDismiss = {
                if (analyzerSnapshot.isScanning) viewModel.cancelStorageAnalysis()
                onDismissStorageAnalyzer()
            },
        )
    }

    if (showWifiTransfer) {
        val wifiStatus by viewModel.wifiShareStatus.collectAsStateWithLifecycle()
        WifiTransferDialog(
            status = wifiStatus,
            defaultRootDir = viewModel.currentBrowsePath(),
            onStart = { root, pin -> viewModel.startWifiShare(root, pin) },
            onStop = { viewModel.stopWifiShare() },
            onCopyUrl = { url -> viewModel.copyPathToClipboard(url) },
            onDismiss = onDismissWifiTransfer,
        )
    }

    if (showLanClients) {
        val lanState by viewModel.lanState.collectAsStateWithLifecycle()
        LanClientsModal(
            state = lanState,
            onAddServer = { viewModel.addLanServer(it) },
            onDeleteServer = { viewModel.deleteLanServer(it) },
            onConnectServer = { viewModel.connectLanServer(it) },
            onDisconnectServer = { viewModel.disconnectLanServer() },
            onOpenRemoteDir = { viewModel.openLanDir(it) },
            onNavigateRemoteUp = { viewModel.navigateLanUp() },
            onRefreshRemote = { viewModel.refreshLanDir() },
            onDownloadFile = { viewModel.downloadLanFile(it) },
            onUploadLocalFile = { viewModel.uploadLocalFileToLan(it) },
            onCreateRemoteFolder = { viewModel.createLanFolder(it) },
            onDeleteRemoteEntry = { viewModel.deleteLanEntry(it) },
            onDismiss = onDismissLanClients,
        )
    }

    if (showAppManager) {
        val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
        val appsLoading by viewModel.appsLoading.collectAsStateWithLifecycle()
        val showSystemApps by viewModel.showSystemApps.collectAsStateWithLifecycle()
        AppManagerModal(
            apps = installedApps,
            isLoading = appsLoading,
            showSystemApps = showSystemApps,
            onToggleShowSystem = { viewModel.loadInstalledApps(it) },
            onBackupApk = { viewModel.backupInstalledApp(it) },
            onShareApk = { viewModel.shareInstalledApp(it) },
            onOpenAppInfo = { viewModel.openAppInfo(it) },
            onOpenAppDataFolder = {
                viewModel.openAppDataFolder(it)
                onDismissAppManager()
            },
            onDismiss = onDismissAppManager,
        )
    }

    if (showSafeVault && viewModel.isPluginEnabled(BuiltInPluginIds.SAFE_VAULT)) {
        SafeVaultModal(
            vaultPaths = prefs.vaultPaths,
            onOpenPath = { path ->
                viewModel.loadDirectory(path)
                onDismissSafeVault()
            },
            onRemoveFromVault = { viewModel.removeFromVault(it) },
            onDismiss = onDismissSafeVault,
        )
    }

    if (showWebServer && viewModel.isPluginEnabled(BuiltInPluginIds.WEB_SERVER)) {
        val webServerStatus by viewModel.webServerStatus.collectAsStateWithLifecycle()
        val webServerLogs by viewModel.webServerLogs.collectAsStateWithLifecycle()
        WebServerModal(
            status = webServerStatus,
            profiles = prefs.websiteProfiles,
            activeProfileId = prefs.activeWebsiteProfileId,
            logs = webServerLogs,
            currentBrowsePath = viewModel.currentBrowsePath(),
            onSelectProfile = { viewModel.selectActiveWebsiteProfile(it) },
            onSaveProfile = { profile, rawPassword ->
                viewModel.saveWebsiteProfile(profile, rawPassword)
            },
            onDeleteProfile = { viewModel.deleteWebsiteProfile(it) },
            onStartServer = { profileId -> viewModel.startWebServer(profileId) },
            onStopServer = { viewModel.stopWebServer() },
            onRefreshDiagnostics = { root -> viewModel.refreshWebServerDiagnostics(root) },
            onCreateSampleFiles = { root, mode -> viewModel.createSampleWebsiteFiles(root, mode) },
            onCreateSqliteDatabase = { root, dbName -> viewModel.createWebSqliteDatabase(root, dbName) },
            onClearLogs = { viewModel.clearWebServerLogs() },
            onCopyUrl = { url -> viewModel.copyPathToClipboard(url) },
            onOpenWebsiteRootInBrowse = { path -> viewModel.loadDirectory(path) },
            onDismiss = onDismissWebServer,
        )
    }

    if (showPluginCenter) {
        val pluginRecords by viewModel.pluginRecords.collectAsStateWithLifecycle()
        PluginCenterModal(
            plugins = pluginRecords,
            onTogglePlugin = { id, enabled -> viewModel.setPluginEnabled(id, enabled) },
            onOpenPlugin = openPluginById,
            onConfigurePlugin = openPluginById,
            onDismiss = onDismissPluginCenter,
        )
    }

    if (showSetupPinWizard) {
        SetupPinWizardDialog(
            existingQuestion = prefs.securityQuestion,
            onDismiss = onDismissSetupPinWizard,
            onSave = { pin, q, a ->
                viewModel.savePinSetup(pin, q, a)
                onDismissSetupPinWizard()
            },
        )
    }
}
