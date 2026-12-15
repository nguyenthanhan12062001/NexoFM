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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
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
import com.example.ui.GlobalBrowseAndSearchOverlaysHost
import com.example.ui.PluginDisabledModalSyncHost
import com.nexo.filemanager.core.features.NexoFeatureFlagCatalog
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.feature.browse.BrowseScreen
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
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
            val isAppLocked by viewModel.isAppLocked.collectAsStateWithLifecycle()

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

            PluginDisabledModalSyncHost(
                pluginRecordsFlow = viewModel.pluginRecords,
                onDisableStorageAnalyzer = { showStorageAnalyzer = false },
                onDisableWifiTransfer = { showWifiTransfer = false },
                onDisableLanClients = { showLanClients = false },
                onDisableAppManager = { showAppManager = false },
                onDisableSafeVault = { showSafeVault = false },
                onDisableWebServer = { showWebServer = false },
            )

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
                        val hasStoragePermission by viewModel.hasStoragePermission.collectAsStateWithLifecycle()
                        OnboardingScreen(
                            hasStoragePermission = hasStoragePermission,
                            onGrantPermission = requestStoragePermission,
                            onComplete = { viewModel.completeOnboarding() },
                        )
                    } else {
                        MainAppShell(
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

                    // Modals (each modal collects its own StateFlows only while shown)
                    if (showStorageAnalyzer) {
                        val analyzerSnapshot by viewModel.analyzerSnapshot.collectAsStateWithLifecycle()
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
                            showCleanupAction = viewModel.isFlagEnabled(
                                NexoFeatureFlagCatalog.FLAG_CONFIRMED_CLEANUP,
                                prefs.featureFlagOverrides,
                            ),
                            onOpenCleanup = {
                                if (analyzerSnapshot.isScanning) viewModel.cancelStorageAnalysis()
                                showStorageAnalyzer = false
                                viewModel.openCleanupModal()
                            },
                            onDismiss = {
                                if (analyzerSnapshot.isScanning) viewModel.cancelStorageAnalysis()
                                showStorageAnalyzer = false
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
                            onDismiss = { showWifiTransfer = false },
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
                            onDismiss = { showLanClients = false },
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
                            onDismiss = { showWebServer = false },
                        )
                    }

                    if (showPluginCenter) {
                        val pluginRecords by viewModel.pluginRecords.collectAsStateWithLifecycle()
                        PluginCenterModal(
                            plugins = pluginRecords,
                            onTogglePlugin = { id, enabled -> viewModel.setPluginEnabled(id, enabled) },
                            onOpenPlugin = openPluginById,
                            onConfigurePlugin = { id ->
                                openPluginById(id)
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

    override fun onPause() {
        super.onPause()
        viewModel.onAppBackgrounded()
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
    val isSearchActive = currentDest?.hasRoute<NexoRoute.Search>() == true
    val showBottomOrRail = currentDest?.hasRoute<NexoRoute.Settings>() != true

    LaunchedEffect(isSearchActive) {
        viewModel.setSearchScreenActive(isSearchActive)
    }

    LaunchedEffect(isBrowseActive) {
        val currentBrowse = viewModel.browseListState.value
        if (isBrowseActive && currentBrowse.entries.isEmpty() && !currentBrowse.isLoading) {
            viewModel.loadDirectory(currentBrowse.currentPath, forceDiskRefresh = false)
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
                        event.key == Key.Delete && viewModel.hasActiveBrowseSelection() -> {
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
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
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
                        val homeState by viewModel.homeState.collectAsStateWithLifecycle()
                        val analyzerSnapshot by viewModel.analyzerSnapshot.collectAsStateWithLifecycle()
                        val appPrefs by viewModel.appPrefs.collectAsStateWithLifecycle()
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
                            showCleanupAction = viewModel.isFlagEnabled(
                                NexoFeatureFlagCatalog.FLAG_CONFIRMED_CLEANUP,
                                appPrefs.featureFlagOverrides,
                            ),
                            onOpenCleanup = { viewModel.openCleanupModal() },
                            indexProgressFlow = viewModel.sampledIndexProgress,
                        )
                    }

                    composable<NexoRoute.Browse> {
                        val rawListState by viewModel.browseListState.collectAsStateWithLifecycle()
                        val displayPrefs by viewModel.browseDisplayPrefs.collectAsStateWithLifecycle()
                        val showCoachmark = onboardingCompleted && "browse" !in discoveredFeatures
                        val effectiveListState = remember(rawListState, showCoachmark) {
                            if (rawListState.showDiscoveryCoachmark == showCoachmark) {
                                rawListState
                            } else {
                                rawListState.copy(showDiscoveryCoachmark = showCoachmark)
                            }
                        }
                        BrowseScreen(
                            listState = effectiveListState,
                            selectionStateFlow = viewModel.browseSelectionState,
                            displayPrefs = displayPrefs,
                            overlayStateFlow = viewModel.browseOverlayState,
                            isExpandedScreen = isExpanded,
                            canNavigateUp = viewModel.canNavigateUp(),
                            getScrollPosition = { path -> viewModel.getScrollPosition(path) },
                            onSaveScrollPosition = { path, idx, offset -> viewModel.saveScrollPosition(path, idx, offset) },
                            onNavigateBackDestination = { navController.popBackStack() },
                            onNavigateToPath = { viewModel.loadDirectory(it) },
                            onNavigateUp = { viewModel.navigateUp() },
                            onCopyPathToClipboard = { viewModel.copyPathToClipboard(it) },
                            onRefresh = { viewModel.loadDirectory(viewModel.currentBrowsePath(), forceDiskRefresh = true) },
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
                            onDismissCoachmark = { viewModel.markFeatureDiscovered("browse") },
                            onRequestShizuku = { viewModel.requestShizukuPermission() },
                            onCompressSelected = { name, format, destDir, password ->
                                viewModel.compressSelected(name, format, destDir, password)
                            },
                            onBrowseArchiveContents = { viewModel.browseArchiveContents(it) },
                            onPromptArchiveOrApk = { viewModel.promptArchiveOrApkAction(it) },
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
                            onToggleShowFolderSizes = { viewModel.toggleShowFolderSizes() },
                            onSetEntryTagColor = { entry, color ->
                                viewModel.setEntryTagColor(entry, color)
                            },
                            onCompareDualPanes = { viewModel.compareDualPanes() },
                            onDismissFolderDiff = { viewModel.dismissFolderDiff() },
                            onCopyMissingDiffItems = { toRight -> viewModel.copyMissingDiffItems(toRight) },
                            onEncryptToNxVault = { viewModel.promptEncryptToNxVault(it) },
                            onDecryptNxVault = { viewModel.promptDecryptNxVault(it) },
                            shelfStateFlow = viewModel.shelfState,
                            onOpenShelf = { viewModel.openShelf() },
                            onDismissShelf = { viewModel.dismissShelf() },
                            onAddSelectedToShelf = { viewModel.addSelectedToShelf() },
                            onAddEntryToShelf = { viewModel.addEntryToShelf(it) },
                            onRemoveShelfItem = { viewModel.removeFromShelf(it) },
                            onClearShelf = { viewModel.clearShelf() },
                            onCopyShelfHere = { viewModel.transferShelfToCurrentFolder(move = false) },
                            onMoveShelfHere = { viewModel.transferShelfToCurrentFolder(move = true) },
                            onShareShelf = { viewModel.shareShelf() },
                            onCompressShelf = { name, format, destDir, password ->
                                viewModel.compressShelf(name, format, destDir, password)
                            },
                        )
                    }

                    composable<NexoRoute.Search> {
                        val searchState by viewModel.searchState.collectAsStateWithLifecycle()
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
                        val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
                        val trashCount by viewModel.trashCount.collectAsStateWithLifecycle()
                        val appPrefs by viewModel.appPrefs.collectAsStateWithLifecycle()
                        val journalRecords by viewModel.journalRecords.collectAsStateWithLifecycle()
                        TasksScreen(
                            tasks = tasksState,
                            trashItemCount = trashCount,
                            showDiscoveryCoachmark = onboardingCompleted && "tasks" !in discoveredFeatures,
                            confirmBeforeCancel = appPrefs.confirmBeforeCancel,
                            journalRecords = journalRecords,
                            showUndoJournal = viewModel.isFlagEnabled(
                                NexoFeatureFlagCatalog.FLAG_FILE_OPS_UNDO_JOURNAL,
                                appPrefs.featureFlagOverrides,
                            ),
                            onUndoJournalRecord = { viewModel.undoJournalRecord(it) },
                            onRedoJournalRecord = { viewModel.redoJournalRecord(it) },
                            onPauseTask = { viewModel.orchestrator.pause(it) },
                            onResumeTask = { viewModel.orchestrator.resume(it) },
                            onCancelTask = { viewModel.orchestrator.cancel(it) },
                            onClearCompleted = { viewModel.orchestrator.clearCompleted() },
                            onOpenTrash = { navController.navigate(NexoRoute.Settings(SettingsSubPage.TRASH.name)) },
                            onDismissCoachmark = { viewModel.markFeatureDiscovered("tasks") },
                        )
                    }

                    composable<NexoRoute.Settings> { entry ->
                        val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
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
                            onRebuildIndex = { viewModel.startBackgroundIndex(rebuild = true) },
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
                            onRefreshStorageBreakdown = { viewModel.refreshStorageBreakdown() },
                            onClearStorageCategory = { viewModel.clearStorageCategory(it) },
                            onClearAllRegenerableCaches = { viewModel.clearAllRegenerableCaches() },
                            onSetVaultAutoLockTimeout = { viewModel.setVaultAutoLockTimeoutMinutes(it) },
                            onToggleFeatureFlag = { flagId, enabled -> viewModel.setFeatureFlag(flagId, enabled) },
                            onSelectDiagnosticsPreset = { preset -> viewModel.selectDiagnosticsPreset(preset) },
                            onRunDiagnosticsBenchmark = { preset -> viewModel.runDiagnosticsBenchmark(preset) },
                            onShareDiagnosticsReport = { viewModel.shareFile(it) },
                            onLoadLicenses = { viewModel.loadOpenSourceLicenses() },
                            onWipeDeviceWithOptions = { includeSafeVault ->
                                viewModel.wipeAllAppData(includeSafeVault = includeSafeVault)
                            },
                            indexProgressFlow = viewModel.sampledIndexProgress,
                            storageBreakdownFlow = viewModel.storageBreakdown,
                        )
                    }
                }
            }

            GlobalBrowseAndSearchOverlaysHost(
                viewModel = viewModel,
                searchContextEntry = searchContextEntry,
                onClearSearchContextEntry = { searchContextEntry = null },
                onNavigateToBrowse = { navigateTab(NexoRoute.Browse) },
            )
        }
    }
}


