package com.example

import android.Manifest
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.apps.AppManagerModal
import com.example.onboarding.OnboardingScreen
import com.example.prefs.NexoPreferencesRepository
import com.example.security.RecoverPinDialog
import com.example.security.SafeVaultModal
import com.example.security.SecurityLockOverlay
import com.example.security.SetupPinWizardDialog
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.StorageAnalysisSnapshot
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.feature.browse.ArchiveBrowserSheet
import com.nexo.filemanager.feature.browse.ArchivePasswordPromptDialog
import com.nexo.filemanager.feature.browse.BrowseScreen
import com.nexo.filemanager.feature.browse.DeepPropertiesDialog
import com.nexo.filemanager.feature.browse.DestinationPickerDialog
import com.nexo.filemanager.feature.browse.EntryContextMenuSheet
import com.nexo.filemanager.feature.browse.ExtractActionDialog
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.feature.browse.RichFileViewerDialog
import com.nexo.filemanager.feature.browse.TextPromptDialog
import com.nexo.filemanager.feature.home.HomeScreen
import com.nexo.filemanager.feature.home.LanClientsModal
import com.nexo.filemanager.feature.home.PluginCenterModal
import com.nexo.filemanager.feature.home.StorageAnalyzerModal
import com.nexo.filemanager.feature.home.WebServerModal
import com.nexo.filemanager.feature.home.WifiTransferDialog
import com.nexo.filemanager.feature.search.SearchScreen
import com.nexo.filemanager.feature.settings.SettingsScreen
import com.nexo.filemanager.feature.settings.SettingsSubPage
import com.nexo.filemanager.feature.tasks.TasksScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
sealed interface NexoRoute {
    @Serializable data object Home : NexoRoute
    @Serializable data object Browse : NexoRoute
    @Serializable data object Search : NexoRoute
    @Serializable data object Tasks : NexoRoute
    @Serializable data class Settings(val initialPage: String = SettingsSubPage.HUB.name) : NexoRoute
}

class MainActivity : FragmentActivity() {

    private val viewModel: NexoMainViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val tag = newBase.getSharedPreferences(
                NexoPreferencesRepository.LOCALE_PREFS_NAME,
                Context.MODE_PRIVATE,
            ).getString(NexoPreferencesRepository.LOCALE_PREF_KEY, "").orEmpty()
            if (tag.isNotBlank()) {
                val locale = Locale.forLanguageTag(tag)
                Locale.setDefault(locale)
                val config = Configuration(newBase.resources.configuration)
                config.setLocale(locale)
                super.attachBaseContext(newBase.createConfigurationContext(config))
                return
            }
        }
        super.attachBaseContext(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        viewModel.handleIncomingIntent(intent)

        setContent {
            val prefs by viewModel.appPrefs.collectAsStateWithLifecycle()
            val isPrefsReady by viewModel.isPrefsReady.collectAsStateWithLifecycle()
            val homeState by viewModel.homeState.collectAsStateWithLifecycle()
            val browseState by viewModel.browseState.collectAsStateWithLifecycle()
            val searchState by viewModel.searchState.collectAsStateWithLifecycle()
            val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
            val trashCount by viewModel.trashCount.collectAsStateWithLifecycle()
            val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
            val isAppLocked by viewModel.isAppLocked.collectAsStateWithLifecycle()
            val analyzerSnapshot by viewModel.analyzerSnapshot.collectAsStateWithLifecycle()
            val wifiStatus by viewModel.wifiShareStatus.collectAsStateWithLifecycle()
            val lanState by viewModel.lanState.collectAsStateWithLifecycle()
            val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
            val appsLoading by viewModel.appsLoading.collectAsStateWithLifecycle()
            val showSystemApps by viewModel.showSystemApps.collectAsStateWithLifecycle()
            val pluginRecords by viewModel.pluginRecords.collectAsStateWithLifecycle()
            val webServerStatus by viewModel.webServerStatus.collectAsStateWithLifecycle()
            val webServerLogs by viewModel.webServerLogs.collectAsStateWithLifecycle()

            val scope = rememberCoroutineScope()
            val snackbarHostState = remember { SnackbarHostState() }
            val undoLabel = stringResource(DesignR.string.action_undo)

            // Dialog / Modal state toggles
            var showStorageAnalyzer by remember { mutableStateOf(false) }
            var showWifiTransfer by remember { mutableStateOf(false) }
            var showLanClients by remember { mutableStateOf(false) }
            var showAppManager by remember { mutableStateOf(false) }
            var showSafeVault by remember { mutableStateOf(false) }
            var showWebServer by remember { mutableStateOf(false) }
            var showPluginCenter by remember { mutableStateOf(false) }
            var showSetupPinWizard by remember { mutableStateOf(false) }
            var showRecoverPin by remember { mutableStateOf(false) }

            LaunchedEffect(pluginRecords) {
                val disabled = pluginRecords.filterNot { it.enabled }.map { it.metadata.id }.toSet()
                if (BuiltInPluginIds.STORAGE_ANALYZER in disabled) showStorageAnalyzer = false
                if (BuiltInPluginIds.WIFI_TRANSFER in disabled) showWifiTransfer = false
                if (BuiltInPluginIds.LAN_CLIENT in disabled) showLanClients = false
                if (BuiltInPluginIds.APP_MANAGER in disabled) showAppManager = false
                if (BuiltInPluginIds.SAFE_VAULT in disabled) showSafeVault = false
                if (BuiltInPluginIds.WEB_SERVER in disabled) showWebServer = false
            }

            val openPluginById: (String) -> Unit = { pluginId ->
                when (pluginId) {
                    BuiltInPluginIds.STORAGE_ANALYZER -> if (viewModel.isPluginEnabled(pluginId)) {
                        viewModel.runStorageAnalysis(forceFullScan = false)
                        showStorageAnalyzer = true
                    }
                    BuiltInPluginIds.WIFI_TRANSFER -> if (viewModel.isPluginEnabled(pluginId)) {
                        showWifiTransfer = true
                    }
                    BuiltInPluginIds.LAN_CLIENT -> if (viewModel.isPluginEnabled(pluginId)) {
                        showLanClients = true
                    }
                    BuiltInPluginIds.APP_MANAGER -> if (viewModel.isPluginEnabled(pluginId)) {
                        viewModel.loadInstalledApps(false)
                        showAppManager = true
                    }
                    BuiltInPluginIds.SAFE_VAULT -> if (viewModel.isPluginEnabled(pluginId)) {
                        showSafeVault = true
                    }
                    BuiltInPluginIds.WEB_SERVER -> if (viewModel.isPluginEnabled(pluginId)) {
                        viewModel.refreshWebServerDiagnostics()
                        showWebServer = true
                    }
                }
            }

            val triggerBiometric: () -> Unit = {
                val biometricManager = BiometricManager.from(this)
                if (biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS) {
                    val promptInfo = BiometricPrompt.PromptInfo.Builder()
                        .setTitle(getString(DesignR.string.security_biometric_prompt))
                        .setNegativeButtonText(getString(DesignR.string.action_cancel))
                        .build()
                    val biometricPrompt = BiometricPrompt(
                        this,
                        ContextCompat.getMainExecutor(this),
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                super.onAuthenticationSucceeded(result)
                                viewModel.unlockWithBiometricsSucceeded()
                            }
                        }
                    )
                    biometricPrompt.authenticate(promptInfo)
                }
            }

            LaunchedEffect(Unit) {
                viewModel.events.collect { event ->
                    when (event) {
                        is MainUiEvent.Snackbar -> {
                            val res = snackbarHostState.showSnackbar(
                                message = event.message,
                                actionLabel = if (event.withUndoTrash) undoLabel else null,
                                duration = SnackbarDuration.Short,
                            )
                            if (res == SnackbarResult.ActionPerformed && event.withUndoTrash) {
                                viewModel.undoLastTrash()
                            }
                        }
                        is MainUiEvent.NavigateToBrowse -> {
                            // Handled by nav
                        }
                    }
                }
            }

            val allFilesLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) {
                viewModel.refreshEnvironmentAndIndex()
            }

            val legacyPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) {
                viewModel.refreshEnvironmentAndIndex()
            }

            val safTreeLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                if (uri != null) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    }
                    viewModel.refreshEnvironmentAndIndex()
                    viewModel.loadDirectory(uri.toString(), forceDiskRefresh = true)
                }
            }

            val requestStoragePermission: () -> Unit = {
                val intent = viewModel.buildAllFilesAccessIntent()
                if (intent != null) {
                    allFilesLauncher.launch(intent)
                } else {
                    legacyPermLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        )
                    )
                }
            }

            NexoTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColor,
                toolbarColor = prefs.toolbarColor,
                folderColor = prefs.folderColor,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    if (!isPrefsReady) {
                        // Hold clean themed surface briefly until initial DataStore prefs arrive
                    } else if (!prefs.onboardingCompleted) {
                        OnboardingScreen(
                            hasStoragePermission = homeState.hasStoragePermission,
                            onGrantPermission = requestStoragePermission,
                            onComplete = { viewModel.completeOnboarding() },
                        )
                    } else {
                        MainAppShell(
                            homeState = homeState,
                            browseState = browseState,
                            searchState = searchState,
                            tasksState = tasksState,
                            trashCount = trashCount,
                            settingsState = settingsState,
                            analyzerSnapshot = analyzerSnapshot,
                            onboardingCompleted = prefs.onboardingCompleted,
                            discoveredFeatures = prefs.discoveredFeatures,
                            snackbarHostState = snackbarHostState,
                            onGrantStoragePermission = requestStoragePermission,
                            onAddSafFolder = { safTreeLauncher.launch(null) },
                            onApplyLanguage = { tag ->
                                scope.launch {
                                    viewModel.prefsRepo.setLanguageTag(tag)
                                    applyRuntimeLocale(tag)
                                }
                            },
                            onExitApp = { finish() },
                            viewModel = viewModel,
                            onOpenStorageAnalyzer = { openPluginById(BuiltInPluginIds.STORAGE_ANALYZER) },
                            onOpenWifiTransfer = { openPluginById(BuiltInPluginIds.WIFI_TRANSFER) },
                            onOpenLanClients = { openPluginById(BuiltInPluginIds.LAN_CLIENT) },
                            onOpenAppManager = { openPluginById(BuiltInPluginIds.APP_MANAGER) },
                            onOpenVault = { openPluginById(BuiltInPluginIds.SAFE_VAULT) },
                            onOpenWebServer = { openPluginById(BuiltInPluginIds.WEB_SERVER) },
                            onOpenPluginCenter = { showPluginCenter = true },
                            onOpenPlugin = openPluginById,
                            onOpenSetupPinWizard = { showSetupPinWizard = true },
                        )
                    }

                    // Security lock overlay if app is locked on launch
                    if (isPrefsReady && isAppLocked && prefs.appLockEnabled && prefs.pinHash.isNotBlank()) {
                        SecurityLockOverlay(
                            biometricEnabled = prefs.biometricUnlockEnabled,
                            securityQuestion = prefs.securityQuestion,
                            errorMessage = null,
                            onSubmitPin = { pin -> viewModel.unlockWithPin(pin) },
                            onTriggerBiometric = triggerBiometric,
                            onRecoverPin = { ans, newPin -> viewModel.recoverPinWithAnswer(ans, newPin) },
                        )
                    }

                    // Modals
                    if (showStorageAnalyzer) {
                        StorageAnalyzerModal(
                            snapshot = analyzerSnapshot,
                            onRescan = { viewModel.runStorageAnalysis(analyzerSnapshot.rootPath, forceFullScan = true) },
                            onScanDuplicates = { viewModel.scanAnalyzerDuplicates(analyzerSnapshot.rootPath) },
                            onOpenPath = { path ->
                                if (analyzerSnapshot.isScanning) viewModel.cancelStorageAnalysis()
                                viewModel.loadDirectory(path)
                                showStorageAnalyzer = false
                            },
                            onOpenFile = { entry ->
                                if (analyzerSnapshot.isScanning) viewModel.cancelStorageAnalysis()
                                if (entry.isDirectory) {
                                    viewModel.loadDirectory(entry.path)
                                } else {
                                    viewModel.openEntry(entry)
                                }
                                showStorageAnalyzer = false
                            },
                            onDeletePaths = { viewModel.deleteAnalyzerPaths(it) },
                            onCleanAllDuplicates = { viewModel.cleanAllDuplicates() },
                            onCleanEmptyFolders = { viewModel.cleanEmptyFolders() },
                            onDismiss = {
                                if (analyzerSnapshot.isScanning) viewModel.cancelStorageAnalysis()
                                showStorageAnalyzer = false
                            },
                        )
                    }

                    if (showWifiTransfer) {
                        WifiTransferDialog(
                            status = wifiStatus,
                            defaultRootDir = browseState.currentPath,
                            onStart = { root, pin -> viewModel.startWifiShare(root, pin) },
                            onStop = { viewModel.stopWifiShare() },
                            onCopyUrl = { url -> viewModel.copyPathToClipboard(url) },
                            onDismiss = { showWifiTransfer = false },
                        )
                    }

                    if (showLanClients) {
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
                            onDismiss = { showLanClients = false },
                        )
                    }

                    if (showAppManager) {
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
                                showAppManager = false
                            },
                            onDismiss = { showAppManager = false },
                        )
                    }

                    if (showSafeVault && viewModel.isPluginEnabled(BuiltInPluginIds.SAFE_VAULT)) {
                        SafeVaultModal(
                            vaultPaths = prefs.vaultPaths,
                            onOpenPath = { path ->
                                viewModel.loadDirectory(path)
                                showSafeVault = false
                            },
                            onRemoveFromVault = { viewModel.removeFromVault(it) },
                            onDismiss = { showSafeVault = false },
                        )
                    }

                    if (showWebServer && viewModel.isPluginEnabled(BuiltInPluginIds.WEB_SERVER)) {
                        WebServerModal(
                            status = webServerStatus,
                            profiles = prefs.websiteProfiles,
                            activeProfileId = prefs.activeWebsiteProfileId,
                            logs = webServerLogs,
                            currentBrowsePath = browseState.currentPath,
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
                            onDismiss = { showWebServer = false },
                        )
                    }

                    if (showPluginCenter) {
                        PluginCenterModal(
                            plugins = pluginRecords,
                            onTogglePlugin = { id, enabled -> viewModel.setPluginEnabled(id, enabled) },
                            onOpenPlugin = openPluginById,
                            onConfigurePlugin = { id ->
                                if (id == BuiltInPluginIds.WEB_SERVER) {
                                    openPluginById(id)
                                } else {
                                    openPluginById(id)
                                }
                            },
                            onDismiss = { showPluginCenter = false },
                        )
                    }

                    if (showSetupPinWizard) {
                        SetupPinWizardDialog(
                            existingQuestion = prefs.securityQuestion,
                            onDismiss = { showSetupPinWizard = false },
                            onSave = { pin, q, a ->
                                viewModel.savePinSetup(pin, q, a)
                                showSetupPinWizard = false
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        viewModel.onTrimMemoryLevel(level)
    }

    private fun applyRuntimeLocale(tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = getSystemService(LocaleManager::class.java)
            localeManager.applicationLocales = if (tag.isBlank()) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(tag)
            }
        } else {
            val locale = if (tag.isBlank()) {
                Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()
            } else {
                Locale.forLanguageTag(tag)
            }
            Locale.setDefault(locale)
            val config = Configuration(resources.configuration)
            config.setLocale(locale)
            @Suppress("DEPRECATION")
            resources.updateConfiguration(config, resources.displayMetrics)
            val appConfig = Configuration(applicationContext.resources.configuration)
            appConfig.setLocale(locale)
            @Suppress("DEPRECATION")
            applicationContext.resources.updateConfiguration(appConfig, applicationContext.resources.displayMetrics)
            recreate()
        }
    }
}

@Composable
private fun MainAppShell(
    homeState: com.nexo.filemanager.feature.home.HomeUiState,
    browseState: com.nexo.filemanager.feature.browse.BrowseUiState,
    searchState: com.nexo.filemanager.feature.search.SearchUiState,
    tasksState: List<com.nexo.filemanager.orchestrator.TaskRecord>,
    trashCount: Int,
    settingsState: com.nexo.filemanager.feature.settings.SettingsUiState,
    analyzerSnapshot: StorageAnalysisSnapshot,
    onboardingCompleted: Boolean,
    discoveredFeatures: Set<String>,
    snackbarHostState: SnackbarHostState,
    onGrantStoragePermission: () -> Unit,
    onAddSafFolder: () -> Unit,
    onApplyLanguage: (String) -> Unit,
    onExitApp: () -> Unit,
    viewModel: NexoMainViewModel,
    onOpenStorageAnalyzer: () -> Unit,
    onOpenWifiTransfer: () -> Unit,
    onOpenLanClients: () -> Unit,
    onOpenAppManager: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenWebServer: () -> Unit,
    onOpenPluginCenter: () -> Unit,
    onOpenPlugin: (String) -> Unit,
    onOpenSetupPinWizard: () -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val scope = rememberCoroutineScope()
    val surfaces = LocalNexoSurfaces.current

    val exitPromptMessage = stringResource(DesignR.string.back_press_again_to_exit)
    var lastHomeBackMillis by remember { mutableLongStateOf(0L) }
    var searchContextEntry by remember { mutableStateOf<FileEntry?>(null) }
    var searchRenameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var searchPendingTransfer by remember { mutableStateOf<Pair<FileEntry, Boolean>?>(null) }
    var globalExtractDestArchivePath by remember { mutableStateOf<String?>(null) }

    val navigateTab: (NexoRoute) -> Unit = { route ->
        val alreadyOnRoute = when (route) {
            is NexoRoute.Home -> currentDest?.hasRoute<NexoRoute.Home>() == true
            is NexoRoute.Browse -> currentDest?.hasRoute<NexoRoute.Browse>() == true
            is NexoRoute.Search -> currentDest?.hasRoute<NexoRoute.Search>() == true
            is NexoRoute.Tasks -> currentDest?.hasRoute<NexoRoute.Tasks>() == true
            is NexoRoute.Settings -> currentDest?.hasRoute<NexoRoute.Settings>() == true
        }
        if (!alreadyOnRoute) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        } else if (route is NexoRoute.Browse) {
            viewModel.navigateToSourceRoot()
        }
    }

    val isOnHome = currentDest?.hasRoute<NexoRoute.Home>() == true
    val isBrowseActive = currentDest?.hasRoute<NexoRoute.Browse>() == true
    val showBottomOrRail = currentDest?.hasRoute<NexoRoute.Settings>() != true

    LaunchedEffect(isBrowseActive) {
        if (isBrowseActive && browseState.entries.isEmpty() && !browseState.isLoading) {
            viewModel.loadDirectory(browseState.currentPath, forceDiskRefresh = false)
        }
    }

    BackHandler(enabled = isOnHome) {
        val now = System.currentTimeMillis()
        if (now - lastHomeBackMillis <= 2_000L) {
            onExitApp()
        } else {
            lastHomeBackMillis = now
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = exitPromptMessage,
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when {
                        event.isCtrlPressed && event.key == Key.F -> {
                            if (currentDest?.hasRoute<NexoRoute.Browse>() == true) {
                                viewModel.openSearchFromBrowse()
                                navController.navigate(NexoRoute.Search) { launchSingleTop = true }
                            } else {
                                navigateTab(NexoRoute.Search)
                            }
                            true
                        }
                        event.isAltPressed && event.key == Key.DirectionLeft -> {
                            viewModel.navigateUp()
                        }
                        event.key == Key.Delete && browseState.selectedPaths.isNotEmpty() -> {
                            viewModel.deleteSelectedToTrash()
                            true
                        }
                        else -> false
                    }
                } else false
            },
    ) {
        val isExpanded = maxWidth >= 600.dp

        val navBarColors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val railColors = NavigationRailItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showBottomOrRail && !isExpanded) {
                    Column {
                        HorizontalDivider(thickness = 1.dp, color = surfaces.subtleBorder.copy(alpha = 0.7f))
                        NavigationBar(
                            containerColor = surfaces.panelBase,
                            tonalElevation = 0.dp,
                        ) {
                            val homeSelected = currentDest?.hasRoute<NexoRoute.Home>() == true
                            val browseSelected = currentDest?.hasRoute<NexoRoute.Browse>() == true
                            val searchSelected = currentDest?.hasRoute<NexoRoute.Search>() == true
                            val tasksSelected = currentDest?.hasRoute<NexoRoute.Tasks>() == true

                            NavigationBarItem(
                                selected = homeSelected,
                                onClick = { navigateTab(NexoRoute.Home) },
                                icon = {
                                    Icon(
                                        if (homeSelected) Icons.Rounded.Home else Icons.Outlined.Home,
                                        contentDescription = stringResource(DesignR.string.nav_home),
                                    )
                                },
                                label = { Text(stringResource(DesignR.string.nav_home), maxLines = 1) },
                                colors = navBarColors,
                            )
                            NavigationBarItem(
                                selected = browseSelected,
                                onClick = { navigateTab(NexoRoute.Browse) },
                                icon = {
                                    Icon(
                                        if (browseSelected) Icons.Rounded.Folder else Icons.Outlined.Folder,
                                        contentDescription = stringResource(DesignR.string.nav_browse),
                                    )
                                },
                                label = { Text(stringResource(DesignR.string.nav_browse), maxLines = 1) },
                                colors = navBarColors,
                            )
                            NavigationBarItem(
                                selected = searchSelected,
                                onClick = { navigateTab(NexoRoute.Search) },
                                icon = {
                                    Icon(
                                        if (searchSelected) Icons.Rounded.Search else Icons.Outlined.Search,
                                        contentDescription = stringResource(DesignR.string.nav_search),
                                    )
                                },
                                label = { Text(stringResource(DesignR.string.nav_search), maxLines = 1) },
                                colors = navBarColors,
                            )
                            NavigationBarItem(
                                selected = tasksSelected,
                                onClick = { navigateTab(NexoRoute.Tasks) },
                                icon = {
                                    Icon(
                                        if (tasksSelected) Icons.Rounded.TaskAlt else Icons.Outlined.TaskAlt,
                                        contentDescription = stringResource(DesignR.string.nav_tasks),
                                    )
                                },
                                label = { Text(stringResource(DesignR.string.nav_tasks), maxLines = 1) },
                                colors = navBarColors,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (showBottomOrRail && isExpanded) {
                    NavigationRail(
                        containerColor = surfaces.panelBase,
                        header = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Spacer(Modifier.height(8.dp))
                                NexoBrandMark(size = 28.dp)
                            }
                        },
                    ) {
                        val homeSelected = currentDest?.hasRoute<NexoRoute.Home>() == true
                        val browseSelected = currentDest?.hasRoute<NexoRoute.Browse>() == true
                        val searchSelected = currentDest?.hasRoute<NexoRoute.Search>() == true
                        val tasksSelected = currentDest?.hasRoute<NexoRoute.Tasks>() == true

                        NavigationRailItem(
                            selected = homeSelected,
                            onClick = { navigateTab(NexoRoute.Home) },
                            icon = { Icon(if (homeSelected) Icons.Rounded.Home else Icons.Outlined.Home, contentDescription = stringResource(DesignR.string.nav_home)) },
                            label = { Text(stringResource(DesignR.string.nav_home)) },
                            colors = railColors,
                        )
                        NavigationRailItem(
                            selected = browseSelected,
                            onClick = { navigateTab(NexoRoute.Browse) },
                            icon = { Icon(if (browseSelected) Icons.Rounded.Folder else Icons.Outlined.Folder, contentDescription = stringResource(DesignR.string.nav_browse)) },
                            label = { Text(stringResource(DesignR.string.nav_browse)) },
                            colors = railColors,
                        )
                        NavigationRailItem(
                            selected = searchSelected,
                            onClick = { navigateTab(NexoRoute.Search) },
                            icon = { Icon(if (searchSelected) Icons.Rounded.Search else Icons.Outlined.Search, contentDescription = stringResource(DesignR.string.nav_search)) },
                            label = { Text(stringResource(DesignR.string.nav_search)) },
                            colors = railColors,
                        )
                        NavigationRailItem(
                            selected = tasksSelected,
                            onClick = { navigateTab(NexoRoute.Tasks) },
                            icon = { Icon(if (tasksSelected) Icons.Rounded.TaskAlt else Icons.Outlined.TaskAlt, contentDescription = stringResource(DesignR.string.nav_tasks)) },
                            label = { Text(stringResource(DesignR.string.nav_tasks)) },
                            colors = railColors,
                        )
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = { navController.navigate(NexoRoute.Settings()) },
                            modifier = Modifier
                                .padding(bottom = 12.dp)
                                .minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = stringResource(DesignR.string.action_settings),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = NexoRoute.Home,
                    modifier = Modifier.weight(1f),
                ) {
                    composable<NexoRoute.Home> {
                        HomeScreen(
                            state = homeState,
                            onOpenVolume = { vol ->
                                viewModel.loadDirectory(vol.rootPath)
                                navigateTab(NexoRoute.Browse)
                            },
                            onOpenCategory = { cat ->
                                viewModel.openCategorySearch(cat)
                                navigateTab(NexoRoute.Search)
                            },
                            onOpenPath = { path ->
                                viewModel.loadDirectory(path)
                                navigateTab(NexoRoute.Browse)
                            },
                            onOpenFile = { entry ->
                                if (entry.isDirectory) {
                                    viewModel.loadDirectory(entry.path)
                                    navigateTab(NexoRoute.Browse)
                                } else {
                                    viewModel.openEntry(entry)
                                }
                            },
                            onOpenContainingFolder = { entry ->
                                viewModel.loadDirectory(entry.parentPath)
                                navigateTab(NexoRoute.Browse)
                            },
                            onSeeAllRecent = {
                                viewModel.openRecentFilesSearch()
                                navigateTab(NexoRoute.Search)
                            },
                            onPauseIndex = { viewModel.indexingEngine.pauseIndex() },
                            onResumeIndex = { viewModel.indexingEngine.resumeIndex() },
                            onRescanIndex = {
                                viewModel.startBackgroundIndex(
                                    rebuild = false,
                                    volumes = homeState.volumes,
                                    ignoreMtimeCache = true,
                                )
                            },
                            onGrantStoragePermission = onGrantStoragePermission,
                            onAddSafFolder = onAddSafFolder,
                            onOpenSettings = { navController.navigate(NexoRoute.Settings()) },
                            onOpenUpdates = { navController.navigate(NexoRoute.Settings(SettingsSubPage.UPDATES.name)) },
                            onDismissCoachmark = { viewModel.markFeatureDiscovered("home") },
                            onRequestShizuku = { viewModel.requestShizukuPermission() },
                            onOpenStorageAnalyzer = onOpenStorageAnalyzer,
                            onOpenWifiTransfer = onOpenWifiTransfer,
                            onOpenLanClients = onOpenLanClients,
                            onOpenAppManager = onOpenAppManager,
                            onOpenVault = onOpenVault,
                            onOpenWebServer = onOpenWebServer,
                            onOpenPluginCenter = onOpenPluginCenter,
                            onOpenPlugin = onOpenPlugin,
                            categoryBreakdown = analyzerSnapshot.categorySizes,
                            totalAnalyzedBytes = analyzerSnapshot.totalScannedBytes,
                            isAnalyzingBreakdown = analyzerSnapshot.isScanning,
                            onLoadStorageBreakdown = { viewModel.runStorageAnalysis(forceFullScan = false) },
                        )
                    }

                    composable<NexoRoute.Browse> {
                        BrowseScreen(
                            state = browseState.copy(
                                showDiscoveryCoachmark = onboardingCompleted && "browse" !in discoveredFeatures,
                            ),
                            isExpandedScreen = isExpanded,
                            canNavigateUp = viewModel.canNavigateUp(),
                            getScrollPosition = { path -> viewModel.getScrollPosition(path) },
                            onSaveScrollPosition = { path, idx, offset -> viewModel.saveScrollPosition(path, idx, offset) },
                            onNavigateBackDestination = { navController.popBackStack() },
                            onNavigateToPath = { viewModel.loadDirectory(it) },
                            onNavigateUp = { viewModel.navigateUp() },
                            onCopyPathToClipboard = { viewModel.copyPathToClipboard(it) },
                            onRefresh = { viewModel.loadDirectory(browseState.currentPath, forceDiskRefresh = true) },
                            onChangeViewMode = { viewModel.changeViewMode(it) },
                            onChangeSort = { viewModel.changeSort(it) },
                            onToggleHidden = { viewModel.toggleShowHidden() },
                            onTogglePin = { viewModel.togglePinCurrentFolder() },
                            onTogglePinPath = { viewModel.togglePinFolder(it) },
                            onCreateFolder = { viewModel.createFolder(it) },
                            onEntryClick = { viewModel.openEntry(it) },
                            onOpenWithSystem = { viewModel.openWithSystem(it) },
                            onToggleSelect = { viewModel.toggleSelect(it) },
                            onSelectAll = { viewModel.selectAll() },
                            onInvertSelection = { viewModel.invertSelection() },
                            onClearSelection = { viewModel.clearSelection() },
                            onCopySelected = { viewModel.copyOrMoveSelected(it, move = false) },
                            onMoveSelected = { viewModel.copyOrMoveSelected(it, move = true) },
                            onStartClipboardCopy = { viewModel.stageClipboardFromSelection(move = false) },
                            onStartClipboardMove = { viewModel.stageClipboardFromSelection(move = true) },
                            onStartClipboardSingle = { entry, move -> viewModel.stageClipboardSingle(entry, move) },
                            onPasteClipboardHere = { viewModel.pasteClipboardHere() },
                            onCancelClipboard = { viewModel.clearClipboard() },
                            onDeleteSelected = { viewModel.deleteSelectedToTrash() },
                            onDeleteSingle = { viewModel.deleteEntryToTrash(it) },
                            onShareSelected = { viewModel.shareSelected() },
                            onShareSingle = { viewModel.shareEntry(it) },
                            onRenameEntry = { entry, newName -> viewModel.renameEntry(entry, newName) },
                            onDismissPreview = { viewModel.dismissPreview() },
                            onDismissCoachmark = { viewModel.markFeatureDiscovered("browse") },
                            onRequestShizuku = { viewModel.requestShizukuPermission() },
                            onCompressSelected = { name, format, destDir, password ->
                                viewModel.compressSelected(name, format, destDir, password)
                            },
                            onExtractArchive = { archivePath, destDir ->
                                viewModel.extractArchive(archivePath, destDir)
                            },
                            onBrowseArchiveContents = { viewModel.browseArchiveContents(it) },
                            onPromptArchiveOrApk = { viewModel.promptArchiveOrApkAction(it) },
                            onOpenArchiveEntry = { archivePath, entry ->
                                viewModel.openArchiveEntry(archivePath, entry)
                            },
                            onExtractAllFromArchive = { viewModel.extractAllFromArchive(it) },
                            onDismissArchiveViewer = { viewModel.dismissArchiveViewer() },
                            onResolveConflict = { resolution, applyToAll ->
                                viewModel.resolveFileConflict(resolution, applyToAll)
                            },
                            onOpenSearchInFolder = {
                                viewModel.openSearchFromBrowse()
                                navController.navigate(NexoRoute.Search) {
                                    launchSingleTop = true
                                }
                            },
                            onNewTab = { viewModel.newBrowseTab() },
                            onSelectTab = { viewModel.selectBrowseTab(it) },
                            onCloseTab = { viewModel.closeBrowseTab(it) },
                            onToggleDualPane = { viewModel.toggleDualPane() },
                            onSetActivePane = { viewModel.setActivePane(it) },
                            onNavigateSecondaryPath = { viewModel.loadSecondaryDirectory(it) },
                            onCopyOrMoveToOtherPane = { viewModel.copyOrMoveToOtherPane(it) },
                            onCreateEmptyFile = { viewModel.createEmptyFile(it) },
                            onRangeSelect = { viewModel.rangeSelect() },
                            onBatchRename = { viewModel.executeBatchRename(it) },
                            onPinHomeShortcut = { viewModel.pinFolderShortcut(it) },
                            onToggleVault = { viewModel.toggleVaultEntry(it) },
                            onOpenDeepProperties = { viewModel.loadDeepProperties(it) },
                            onDismissDeepProperties = { viewModel.dismissDeepProperties() },
                            onComputeChecksums = { viewModel.computeEntryChecksums(it) },
                            onApplyChmod = { e, m -> viewModel.applyEntryChmod(e, m) },
                            onChangePreviewCharset = { e, c -> viewModel.changePreviewCharset(e, c) },
                            onSaveEditedText = { e, txt, c -> viewModel.saveEditedTextFile(e, txt, c) },
                            onInspectKeyStore = { e, pwd -> viewModel.inspectKeyStoreFile(e, pwd) },
                            onLoadHexPreview = { viewModel.loadHexPreview(it) },
                            onSubmitArchivePassword = { viewModel.submitArchivePassword(it) },
                            onDismissArchivePasswordPrompt = { viewModel.dismissArchivePasswordPrompt() },
                            onToggleShowFolderSizes = { viewModel.toggleShowFolderSizes() },
                            onExtractSelectedFromArchive = { arch, paths, strip, dest, remove ->
                                viewModel.extractSelectedFromArchive(arch, paths, strip, dest, remove)
                            },
                            onDeleteZipEntries = { arch, paths ->
                                viewModel.deleteZipEntries(arch, paths)
                            },
                            onCopyOrMoveInsideZip = { arch, paths, srcSub, dstSub, isMove ->
                                viewModel.copyOrMoveInsideZip(arch, paths, srcSub, dstSub, isMove)
                            },
                            onPasteClipboardIntoZip = { arch, dstSub ->
                                viewModel.pasteClipboardIntoZip(arch, dstSub)
                            },
                            onSetEntryTagColor = { entry, color ->
                                viewModel.setEntryTagColor(entry, color)
                            },
                            onCompareDualPanes = { viewModel.compareDualPanes() },
                            onDismissFolderDiff = { viewModel.dismissFolderDiff() },
                            onCopyMissingDiffItems = { toRight -> viewModel.copyMissingDiffItems(toRight) },
                        )
                    }

                    composable<NexoRoute.Search> {
                        SearchScreen(
                            state = searchState.copy(
                                showDiscoveryCoachmark = onboardingCompleted && "search" !in discoveredFeatures,
                            ),
                            onQueryChange = { viewModel.updateSearchQuery(it) },
                            onScopeChange = { viewModel.updateSearchScope(it) },
                            onToggleFilterToken = { viewModel.toggleSearchFilterToken(it) },
                            onClearHistory = { viewModel.clearSearchHistory() },
                            onOpenEntry = { entry ->
                                if (entry.isDirectory) {
                                    viewModel.openEntry(entry)
                                    navigateTab(NexoRoute.Browse)
                                } else {
                                    viewModel.openEntry(entry)
                                }
                            },
                            onOpenContainingFolder = { entry ->
                                viewModel.loadDirectory(entry.parentPath)
                                navigateTab(NexoRoute.Browse)
                            },
                            onMoreAction = { entry -> searchContextEntry = entry },
                            onDismissCoachmark = { viewModel.markFeatureDiscovered("search") },
                        )
                    }

                    composable<NexoRoute.Tasks> {
                        TasksScreen(
                            tasks = tasksState,
                            trashItemCount = trashCount,
                            showDiscoveryCoachmark = onboardingCompleted && "tasks" !in discoveredFeatures,
                            confirmBeforeCancel = settingsState.confirmBeforeCancel,
                            onPauseTask = { viewModel.orchestrator.pause(it) },
                            onResumeTask = { viewModel.orchestrator.resume(it) },
                            onCancelTask = { viewModel.orchestrator.cancel(it) },
                            onClearCompleted = { viewModel.orchestrator.clearCompleted() },
                            onOpenTrash = { navController.navigate(NexoRoute.Settings(SettingsSubPage.TRASH.name)) },
                            onDismissCoachmark = { viewModel.markFeatureDiscovered("tasks") },
                        )
                    }

                    composable<NexoRoute.Settings> { entry ->
                        val routeArgs = entry.toRoute<NexoRoute.Settings>()
                        val initialSubPage = runCatching {
                            SettingsSubPage.valueOf(routeArgs.initialPage)
                        }.getOrDefault(SettingsSubPage.HUB)

                        SettingsScreen(
                            state = settingsState,
                            initialSubPage = initialSubPage,
                            onBack = { navController.popBackStack() },
                            onChangeThemeMode = { mode ->
                                scope.launch { viewModel.prefsRepo.setThemeMode(mode) }
                            },
                            onToggleDynamicColor = { enabled ->
                                scope.launch { viewModel.prefsRepo.setDynamicColor(enabled) }
                            },
                            onChangeLanguage = onApplyLanguage,
                            onToggleVerifyCopy = { enabled ->
                                scope.launch { viewModel.prefsRepo.setVerifyAfterCopy(enabled) }
                            },
                            onToggleBoostFrequent = { enabled ->
                                scope.launch { viewModel.prefsRepo.setBoostFrequentSearch(enabled) }
                            },
                            onToggleSaveHistory = { enabled ->
                                scope.launch { viewModel.prefsRepo.setSaveSearchHistory(enabled) }
                            },
                            onClearCache = { viewModel.clearAppCache() },
                            onRebuildIndex = {
                                viewModel.startBackgroundIndex(rebuild = true, volumes = homeState.volumes)
                            },
                            onChangeUpdateChannel = { channel -> viewModel.setUpdateChannel(channel) },
                            onCheckUpdates = { viewModel.checkUpdates() },
                            onDownloadUpdate = { viewModel.downloadUpdate(it) },
                            onInstallUpdate = { viewModel.installUpdateApk(it) },
                            onClearUpdateCache = { viewModel.clearUpdateCache() },
                            onOpenReleaseUrl = { viewModel.openExternalUrl(it) },
                            onRestoreTrashEntry = { viewModel.restoreTrashItem(it) },
                            onDeleteTrashForever = { viewModel.deleteTrashForever(it) },
                            onRestoreAllTrash = { viewModel.restoreAllTrash() },
                            onClearAllTrash = { viewModel.clearAllTrash() },
                            onReplayOnboarding = {
                                viewModel.replayOnboarding()
                                navController.popBackStack()
                            },
                            onWipeAllData = { viewModel.wipeAllAppData() },
                            onRequestShizukuPermission = { viewModel.requestShizukuPermission() },
                            onOpenShizukuApp = { viewModel.openShizukuApp() },
                            onToggleUseShizuku = { viewModel.setUseShizuku(it) },
                            onGrantStoragePermission = onGrantStoragePermission,
                            onAddSafFolder = onAddSafFolder,
                            onSetSourceDirectory = { viewModel.setSourceDirectory(it) },
                            onSetExternalStorageAction = { viewModel.setExternalStorageAction(it) },
                            onSetStorageOpenAction = { viewModel.setStorageOpenAction(it) },
                            onSetFileOpenAction = { viewModel.setFileOpenAction(it) },
                            onSetConfirmBeforeCancel = { viewModel.setConfirmBeforeCancel(it) },
                            onSetConfirmBeforeOverwrite = { viewModel.setConfirmBeforeOverwrite(it) },
                            onSetBackButtonBehavior = { viewModel.setBackButtonBehavior(it) },
                            onSetDeleteAfterCompression = { viewModel.setDeleteAfterCompression(it) },
                            onSetInteractivePaste = { viewModel.setInteractivePaste(it) },
                            onSetUseCustomArchiveDir = { viewModel.setUseCustomArchiveDir(it) },
                            onSetArchiveDirectory = { viewModel.setArchiveDirectory(it) },

                            onSetToolbarColor = { viewModel.setToolbarColor(it) },
                            onSetFileIconTheme = { viewModel.setFileIconTheme(it) },
                            onSetFolderColor = { viewModel.setFolderColor(it) },
                            onSetShowFab = { viewModel.setShowFab(it) },
                            onSetTransparentAddButtons = { viewModel.setTransparentAddButtons(it) },
                            onSetListItemSize = { viewModel.setListItemSize(it) },
                            onSetFontSize = { viewModel.setFontSize(it) },
                            onSetBackgroundStyle = { viewModel.setBackgroundStyle(it) },
                            onSetEnableAnimations = { viewModel.setEnableAnimations(it) },
                            onSetEnableFastScroll = { viewModel.setEnableFastScroll(it) },
                            onSetShowFavoritesPanel = { viewModel.setShowFavoritesPanel(it) },

                            onSetDefaultSortField = { viewModel.setDefaultSortField(it) },
                            onSetDefaultSortDirection = { viewModel.setDefaultSortDirection(it) },
                            onSetShowParentDirectory = { viewModel.setShowParentDirectory(it) },
                            onSetShowHiddenFiles = { viewModel.setShowHiddenFiles(it) },
                            onSetDefaultViewMode = { viewModel.setDefaultViewMode(it) },
                            onSetShowFileSize = { viewModel.setShowFileSize(it) },
                            onSetShowFileDate = { viewModel.setShowFileDate(it) },
                            onSetShowFileTime = { viewModel.setShowFileTime(it) },
                            onSetShowThumbnails = { viewModel.setShowThumbnails(it) },
                            onSetPdfThumbnails = { viewModel.setPdfThumbnails(it) },
                            onSetVideoThumbnails = { viewModel.setVideoThumbnails(it) },
                            onSetMusicArtwork = { viewModel.setMusicArtwork(it) },
                            onSetApkIcons = { viewModel.setApkIcons(it) },
                            onSetShowFolderSizes = { viewModel.setShowFolderSizes(it) },
                            onSetTrashRetentionDays = { viewModel.setTrashRetentionDays(it) },

                            onSetOpenFilesDirectlyFromArchive = { viewModel.setOpenFilesDirectlyFromArchive(it) },
                            onSetSevenZipCompressionLevel = { viewModel.setSevenZipCompressionLevel(it) },
                            onSetZipCompressionLevel = { viewModel.setZipCompressionLevel(it) },
                            onSetForceAllCompressionLevels = { viewModel.setForceAllCompressionLevels(it) },
                            onSetDefaultCharacterEncoding = { viewModel.setDefaultCharacterEncoding(it) },
                            onSetCompressionParallelism = { viewModel.setCompressionParallelism(it) },
                            onSetSevenZipMethod = { viewModel.setSevenZipMethod(it) },
                            onSetSolidCompression = { viewModel.setSolidCompression(it) },
                            onSetCombinePipelineOperations = { viewModel.setCombinePipelineOperations(it) },

                            onSetAppLockEnabled = { viewModel.setAppLockEnabled(it) },
                            onSetBiometricUnlockEnabled = { viewModel.setBiometricUnlockEnabled(it) },
                            onOpenSetupPinWizard = onOpenSetupPinWizard,
                            onDisableAppLock = { viewModel.disableAppLock() },
                            onOpenSafeVault = onOpenVault,
                            onOpenPluginCenter = onOpenPluginCenter,
                        )
                    }
                }
            }

            // Global file preview & archive/properties modals usable across Home, Browse, and Search
            browseState.previewEntry?.let { previewTarget ->
                val siblingImages = remember(browseState.entries, searchState.results, previewTarget.path) {
                    val browseImages = browseState.entries.filter { it.category == FileCategory.IMAGES }
                    if (browseImages.any { it.path == previewTarget.path }) {
                        browseImages
                    } else {
                        val searchImages = searchState.results.filter { it.category == FileCategory.IMAGES }
                        if (searchImages.any { it.path == previewTarget.path }) searchImages else listOf(previewTarget)
                    }
                }
                val isMarkdown = previewTarget.extension.lowercase() in setOf("md", "markdown")
                RichFileViewerDialog(
                    entry = previewTarget,
                    siblingImages = siblingImages,
                    initialText = browseState.previewTextContent,
                    hexContent = browseState.previewHexContent,
                    keyStoreResult = browseState.previewKeyStoreResult,
                    selectedCharset = browseState.previewCharset,
                    isMarkdownMode = isMarkdown,
                    isEditMode = browseState.previewOpenInEditMode,
                    onChangeCharset = { e, c -> viewModel.changePreviewCharset(e, c) },
                    onSaveText = { e, txt, c -> viewModel.saveEditedTextFile(e, txt, c) },
                    onInspectKeyStore = { e, pwd -> viewModel.inspectKeyStoreFile(e, pwd) },
                    onLoadHex = { viewModel.loadHexPreview(it) },
                    onCopyText = { viewModel.copyPathToClipboard(it) },
                    onOpenWithSystem = { viewModel.openWithSystem(it) },
                    onShare = { viewModel.shareEntry(it) },
                    onClose = { viewModel.dismissPreview() },
                )
            }

            browseState.pendingPasswordArchivePath?.let { archPath ->
                ArchivePasswordPromptDialog(
                    archiveName = archPath.substringAfterLast('/'),
                    onDismiss = { viewModel.dismissArchivePasswordPrompt() },
                    onSubmit = { viewModel.submitArchivePassword(it) },
                )
            }

            browseState.pendingArchiveActionEntry?.let { target ->
                val isApkPkg = target.extension.lowercase() in setOf("apk", "apks", "xapk")
                val defaultHereDir = target.parentPath.ifBlank { browseState.currentPath }
                ExtractActionDialog(
                    archiveEntry = target,
                    isApkPackage = isApkPkg,
                    onInstallApk = if (isApkPkg) {
                        {
                            viewModel.dismissArchiveActionPrompt()
                            viewModel.openWithSystem(target)
                        }
                    } else null,
                    onDismiss = { viewModel.dismissArchiveActionPrompt() },
                    onExtractHere = {
                        viewModel.dismissArchiveActionPrompt()
                        viewModel.extractArchive(target.path, defaultHereDir)
                    },
                    onExtractTo = {
                        viewModel.dismissArchiveActionPrompt()
                        globalExtractDestArchivePath = target.path
                    },
                    onBrowseContents = {
                        viewModel.dismissArchiveActionPrompt()
                        viewModel.browseArchiveContents(target)
                    },
                )
            }

            globalExtractDestArchivePath?.let { archPath ->
                DestinationPickerDialog(
                    title = stringResource(DesignR.string.dialog_pick_extract_dir),
                    currentPath = browseState.currentPath,
                    recentDestinations = browseState.recentDestinations,
                    onDismiss = { globalExtractDestArchivePath = null },
                    onBrowseAndPaste = {
                        viewModel.extractArchive(archPath, browseState.currentPath)
                        globalExtractDestArchivePath = null
                    },
                    onSelectDestination = { dest ->
                        viewModel.extractArchive(archPath, dest)
                        globalExtractDestArchivePath = null
                    },
                )
            }

            browseState.activeArchiveForViewing?.let { (archivePath, entries) ->
                ArchiveBrowserSheet(
                    archivePath = archivePath,
                    archiveName = archivePath.substringAfterLast('/'),
                    entries = entries,
                    isLoading = browseState.isLoadingArchive,
                    currentBrowsePath = browseState.currentPath,
                    recentDestinations = browseState.recentDestinations,
                    clipboardCount = browseState.clipboard?.count ?: 0,
                    onDismiss = { viewModel.dismissArchiveViewer() },
                    onOpenEntry = { entry -> viewModel.openArchiveEntry(archivePath, entry) },
                    onExtractAll = { viewModel.extractAllFromArchive(archivePath) },
                    onExtractSelected = { selectedPaths, stripPrefix, destDir, removeAfter ->
                        viewModel.extractSelectedFromArchive(archivePath, selectedPaths, stripPrefix, destDir, removeAfter)
                    },
                    onDeleteZipEntries = { selectedPaths ->
                        viewModel.deleteZipEntries(archivePath, selectedPaths)
                    },
                    onCopyOrMoveInsideZip = { selectedPaths, sourceSubPath, targetFolderInZip, isMove ->
                        viewModel.copyOrMoveInsideZip(archivePath, selectedPaths, sourceSubPath, targetFolderInZip, isMove)
                    },
                    onPasteClipboardIntoZip = { targetFolderInZip ->
                        viewModel.pasteClipboardIntoZip(archivePath, targetFolderInZip)
                    },
                )
            }

            browseState.deepPropertiesTarget?.let { target ->
                DeepPropertiesDialog(
                    target = target,
                    deepProps = browseState.deepProperties,
                    isInVault = target.path in browseState.vaultPaths,
                    showVaultAction = browseState.isSafeVaultEnabled,
                    onComputeChecksums = { viewModel.computeEntryChecksums(it) },
                    onApplyChmod = { e, m -> viewModel.applyEntryChmod(e, m) },
                    onCopyText = { viewModel.copyPathToClipboard(it) },
                    onPinHomeShortcut = { viewModel.pinFolderShortcut(it) },
                    onToggleVault = { viewModel.toggleVaultEntry(it) },
                    onDismiss = { viewModel.dismissDeepProperties() },
                )
            }

            searchContextEntry?.let { target ->
                val extLower = target.extension.lowercase()
                val isArch = !target.isDirectory && (
                    target.category == FileCategory.ARCHIVES ||
                        extLower in setOf("zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "rar", "apk", "apks", "xapk")
                    )
                EntryContextMenuSheet(
                    entry = target,
                    onDismiss = { searchContextEntry = null },
                    onOpen = {
                        if (target.isDirectory) {
                            viewModel.loadDirectory(target.path)
                            navigateTab(NexoRoute.Browse)
                        } else {
                            viewModel.openWithSystem(target)
                        }
                    },
                    onGoToFolder = {
                        viewModel.loadDirectory(target.parentPath)
                        navigateTab(NexoRoute.Browse)
                    },
                    onCopy = { searchPendingTransfer = target to false },
                    onMove = { searchPendingTransfer = target to true },
                    onCompress = {
                        val destDir = target.parentPath.ifBlank { browseState.currentPath }
                        viewModel.compressSelected(
                            name = "${target.name}.zip",
                            format = "ZIP",
                            destDir = destDir,
                            password = null,
                            explicitSources = listOf(target.path),
                        )
                    },
                    onExtract = if (isArch) {
                        {
                            searchContextEntry = null
                            viewModel.promptArchiveOrApkAction(target)
                        }
                    } else null,
                    onBrowseAsZip = if (isArch) {
                        {
                            searchContextEntry = null
                            viewModel.browseArchiveContents(target)
                        }
                    } else null,
                    onRename = { searchRenameTarget = target },
                    onShare = { viewModel.shareEntry(target) },
                    onCopyPath = { viewModel.copyPathToClipboard(target.path) },
                    onPinFolder = { viewModel.togglePinFolder(target.path) },
                    isInVault = target.path in browseState.vaultPaths,
                    showVaultAction = browseState.isSafeVaultEnabled,
                    onPinHomeShortcut = { viewModel.pinFolderShortcut(target) },
                    onToggleVault = { viewModel.toggleVaultEntry(target) },
                    onProperties = { viewModel.loadDeepProperties(target) },
                    onDelete = { viewModel.deleteEntryToTrash(target) },
                )
            }

            searchRenameTarget?.let { target ->
                TextPromptDialog(
                    title = stringResource(DesignR.string.action_rename),
                    initialValue = target.name,
                    onDismiss = { searchRenameTarget = null },
                    onConfirm = { newName ->
                        if (newName.isNotBlank() && newName != target.name) {
                            viewModel.renameEntry(target, newName)
                        }
                        searchRenameTarget = null
                    },
                )
            }

            searchPendingTransfer?.let { (target, isMove) ->
                DestinationPickerDialog(
                    title = if (isMove) stringResource(DesignR.string.action_move) else stringResource(DesignR.string.action_copy),
                    currentPath = target.parentPath.ifBlank { browseState.currentPath },
                    recentDestinations = browseState.recentDestinations,
                    onDismiss = { searchPendingTransfer = null },
                    onBrowseAndPaste = {
                        viewModel.stageClipboardSingle(target, isMove)
                        searchPendingTransfer = null
                        navigateTab(NexoRoute.Browse)
                    },
                    onSelectDestination = { dest ->
                        viewModel.copyOrMoveSingle(target, dest, isMove)
                        searchPendingTransfer = null
                    },
                )
            }
        }
    }
}
