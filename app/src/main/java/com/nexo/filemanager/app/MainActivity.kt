package com.nexo.filemanager.app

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as composeViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.nexo.filemanager.core.model.HackerAccentVariant
import com.nexo.filemanager.app.apps.AppManagerModal
import com.nexo.filemanager.app.di.NexoAppContainer
import com.nexo.filemanager.app.onboarding.OnboardingScreen
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.app.security.RecoverPinDialog
import com.nexo.filemanager.app.security.SafeVaultModal
import com.nexo.filemanager.app.security.SecurityLockOverlay
import com.nexo.filemanager.app.security.SetupPinWizardDialog
import com.nexo.filemanager.app.ui.GlobalBrowseAndSearchOverlaysHost
import com.nexo.filemanager.app.ui.PluginDisabledModalSyncHost
import com.nexo.filemanager.core.features.NexoFeatureFlagCatalog
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.designsystem.components.AudioMiniPlayerBar
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.feature.browse.BrowseScreen
import com.nexo.filemanager.feature.browse.BrowseUiEvent
import com.nexo.filemanager.feature.browse.BrowseViewModel
import com.nexo.filemanager.feature.home.HomeScreen
import com.nexo.filemanager.feature.home.HomeUiEvent
import com.nexo.filemanager.feature.home.HomeViewModel
import com.nexo.filemanager.feature.home.LanClientsModal
import com.nexo.filemanager.feature.home.PluginCenterModal
import com.nexo.filemanager.feature.home.StorageAnalyzerModal
import com.nexo.filemanager.feature.home.WebServerModal
import com.nexo.filemanager.feature.home.WifiTransferDialog
import com.nexo.filemanager.feature.search.SearchScreen
import com.nexo.filemanager.feature.search.SearchUiEvent
import com.nexo.filemanager.feature.search.SearchViewModel
import com.nexo.filemanager.feature.settings.SettingsScreen
import com.nexo.filemanager.feature.settings.SettingsSubPage
import com.nexo.filemanager.feature.settings.SettingsUiEvent
import com.nexo.filemanager.feature.settings.SettingsViewModel
import com.nexo.filemanager.feature.tasks.TasksScreen
import com.nexo.filemanager.feature.tasks.TasksUiEvent
import com.nexo.filemanager.feature.tasks.TasksViewModel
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

    private val appContainer: NexoAppContainer by lazy {
        (application as? NexoApplication)?.container ?: NexoAppContainer(application)
    }

    private val viewModel: NexoMainViewModel by viewModels {
        appContainer.mainViewModelFactory()
    }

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
            var pendingSnackbarFilePath by remember { mutableStateOf<String?>(null) }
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
                            val hasUndo = event.withUndoTrash || event.undoJournalRecordId != null
                            snackbarHostState.currentSnackbarData?.dismiss()
                            pendingSnackbarFilePath = if (!hasUndo) event.fileActionPath else null
                            try {
                                val res = snackbarHostState.showSnackbar(
                                    message = event.message,
                                    actionLabel = if (hasUndo) undoLabel else null,
                                    duration = if (pendingSnackbarFilePath != null) SnackbarDuration.Long else SnackbarDuration.Short,
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    if (event.withUndoTrash) {
                                        viewModel.undoLastTrash()
                                    } else {
                                        event.undoJournalRecordId?.let { viewModel.undoJournalRecordById(it) }
                                    }
                                }
                            } finally {
                                if (pendingSnackbarFilePath == event.fileActionPath) {
                                    pendingSnackbarFilePath = null
                                }
                            }
                        }
                        is MainUiEvent.NavigateToBrowse -> {
                            // Handled by nav
                        }
                        is MainUiEvent.NavigateToDeveloperConsole -> {
                            // Handled inside MainAppShell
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

            val customFontConfig = remember(
                prefs.customFontDisplayName,
                prefs.customFontRegularPath,
                prefs.customFontMediumPath,
                prefs.customFontSemiBoldPath,
                prefs.customFontBoldPath,
                prefs.customFontIsVariable,
            ) {
                prefs.toCustomFontConfig()
            }

            NexoTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColor,
                toolbarColor = prefs.toolbarColor,
                folderColor = prefs.folderColor,
                iconStyle = prefs.fileIconTheme,
                customFontConfig = customFontConfig,
                hackerAccentVariant = HackerAccentVariant.fromToken(prefs.hackerAccentVariant),
                hackerCursorEnabled = prefs.hackerCursorEnabled,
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
                            snackbarHostState = snackbarHostState,
                            snackbarFilePath = pendingSnackbarFilePath,
                            onGrantStoragePermission = requestStoragePermission,
                            onAddSafFolder = { safTreeLauncher.launch(null) },
                            onApplyLanguage = { tag -> applyRuntimeLocale(tag) },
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
    snackbarHostState: SnackbarHostState,
    snackbarFilePath: String?,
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
    val context = androidx.compose.ui.platform.LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val scope = rememberCoroutineScope()
    val surfaces = LocalNexoSurfaces.current

    val featureFactory = remember(viewModel) {
        viewModel.container.featureViewModelFactory(viewModel)
    }
    val homeViewModel: HomeViewModel = composeViewModel(factory = featureFactory)
    val browseViewModel: BrowseViewModel = composeViewModel(factory = featureFactory)
    val searchViewModel: SearchViewModel = composeViewModel(factory = featureFactory)
    val tasksViewModel: TasksViewModel = composeViewModel(factory = featureFactory)
    val settingsViewModel: SettingsViewModel = composeViewModel(factory = featureFactory)

    val exitPromptMessage = stringResource(DesignR.string.back_press_again_to_exit)
    var lastHomeBackMillis by remember { mutableLongStateOf(0L) }
    var searchContextEntry by remember { mutableStateOf<FileEntry?>(null) }
    val activeRunningTaskCount by viewModel.activeRunningTaskCount.collectAsStateWithLifecycle()
    val audioMiniState by viewModel.audioMiniState.collectAsStateWithLifecycle()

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

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            if (event is MainUiEvent.NavigateToDeveloperConsole) {
                navController.navigate(NexoRoute.Settings(SettingsSubPage.DEVELOPER_CONSOLE.name)) {
                    launchSingleTop = true
                }
            }
        }
    }

    LaunchedEffect(homeViewModel) {
        homeViewModel.events.collect { event ->
            when (event) {
                is HomeUiEvent.NavigateToPath -> {
                    viewModel.loadDirectory(event.path)
                    navigateTab(NexoRoute.Browse)
                }
                is HomeUiEvent.OpenFileRequested -> viewModel.openEntry(event.file)
                is HomeUiEvent.OpenCategorySearch -> {
                    searchViewModel.configureContext(
                        currentFolderPath = viewModel.currentBrowsePath(),
                        scope = SearchScope.ALL_DEVICE,
                        initialQuery = categorySearchToken(event.category),
                        autoFocus = false,
                    )
                    navigateTab(NexoRoute.Search)
                }
                HomeUiEvent.OpenRecentFilesSearch -> {
                    searchViewModel.configureContext(
                        currentFolderPath = viewModel.currentBrowsePath(),
                        scope = SearchScope.ALL_DEVICE,
                        initialQuery = "dm:7d",
                        autoFocus = false,
                    )
                    navigateTab(NexoRoute.Search)
                }
                HomeUiEvent.GrantStoragePermissionRequested -> onGrantStoragePermission()
                HomeUiEvent.AddSafFolderRequested -> onAddSafFolder()
                HomeUiEvent.OpenSettingsRequested -> navController.navigate(NexoRoute.Settings())
                HomeUiEvent.OpenUpdatesRequested -> navController.navigate(NexoRoute.Settings(SettingsSubPage.UPDATES.name))
                HomeUiEvent.OpenStorageAnalyzerRequested -> onOpenStorageAnalyzer()
                HomeUiEvent.OpenWifiTransferRequested -> onOpenWifiTransfer()
                HomeUiEvent.OpenLanClientsRequested -> onOpenLanClients()
                HomeUiEvent.OpenAppManagerRequested -> onOpenAppManager()
                HomeUiEvent.OpenVaultRequested -> onOpenVault()
                HomeUiEvent.OpenWebServerRequested -> onOpenWebServer()
                HomeUiEvent.OpenPluginCenterRequested -> onOpenPluginCenter()
                is HomeUiEvent.OpenPluginRequested -> onOpenPlugin(event.pluginId)
                HomeUiEvent.OpenCleanupRequested -> viewModel.openCleanupModal()
                HomeUiEvent.OpenSearchRequested -> {
                    searchViewModel.configureContext(
                        currentFolderPath = viewModel.currentBrowsePath(),
                        scope = SearchScope.ALL_DEVICE,
                        initialQuery = "",
                        autoFocus = true,
                    )
                    navigateTab(NexoRoute.Search)
                }
                HomeUiEvent.OpenTaggedSearchRequested -> {
                    searchViewModel.configureContext(
                        currentFolderPath = viewModel.currentBrowsePath(),
                        scope = SearchScope.ALL_DEVICE,
                        initialQuery = "tag:any",
                        autoFocus = false,
                    )
                    navigateTab(NexoRoute.Search)
                }
                is HomeUiEvent.MoreActionRequested -> {
                    searchContextEntry = event.file
                }
            }
        }
    }

    LaunchedEffect(browseViewModel) {
        browseViewModel.events.collect { event ->
            when (event) {
                BrowseUiEvent.NavigateBackDestinationRequested -> navController.popBackStack()
                BrowseUiEvent.OpenSearchRequested -> {
                    searchViewModel.configureContext(
                        currentFolderPath = viewModel.currentBrowsePath(),
                        scope = SearchScope.CURRENT_WITH_SUBFOLDERS,
                        autoFocus = true,
                    )
                    navController.navigate(NexoRoute.Search) { launchSingleTop = true }
                }
                is BrowseUiEvent.Feedback -> {
                    scope.launch {
                        snackbarHostState.showSnackbar(event.text.asString(context))
                    }
                }
            }
        }
    }

    LaunchedEffect(searchViewModel) {
        searchViewModel.events.collect { event ->
            when (event) {
                is SearchUiEvent.OpenEntryRequested -> {
                    if (event.entry.isDirectory) {
                        viewModel.openEntry(event.entry)
                        navigateTab(NexoRoute.Browse)
                    } else {
                        viewModel.openEntry(event.entry)
                    }
                }
                is SearchUiEvent.OpenContainingFolderRequested -> {
                    viewModel.loadDirectory(event.entry.parentPath)
                    navigateTab(NexoRoute.Browse)
                }
                is SearchUiEvent.MoreActionRequested -> {
                    searchContextEntry = event.entry
                }
                SearchUiEvent.DismissCoachmarkRequested -> Unit
            }
        }
    }

    LaunchedEffect(tasksViewModel) {
        tasksViewModel.events.collect { event ->
            when (event) {
                TasksUiEvent.OpenTrashRequested -> {
                    navController.navigate(NexoRoute.Settings(SettingsSubPage.TRASH.name))
                }
                TasksUiEvent.DismissCoachmarkRequested -> Unit
                is TasksUiEvent.Feedback -> {
                    scope.launch {
                        snackbarHostState.showSnackbar(event.text.asString(context))
                    }
                }
            }
        }
    }

    LaunchedEffect(settingsViewModel) {
        settingsViewModel.events.collect { event ->
            when (event) {
                SettingsUiEvent.NavigateBack -> navController.popBackStack()
                is SettingsUiEvent.LanguageChanged -> onApplyLanguage(event.tag)
                SettingsUiEvent.GrantStoragePermissionRequested -> onGrantStoragePermission()
                SettingsUiEvent.AddSafFolderRequested -> onAddSafFolder()
                SettingsUiEvent.OpenSetupPinWizardRequested -> onOpenSetupPinWizard()
                SettingsUiEvent.OpenSafeVaultRequested -> onOpenVault()
                SettingsUiEvent.OpenPluginCenterRequested -> onOpenPluginCenter()
                is SettingsUiEvent.Feedback -> {
                    scope.launch {
                        snackbarHostState.showSnackbar(event.text.asString(context))
                    }
                }
            }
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
                                searchViewModel.configureContext(
                                    currentFolderPath = viewModel.currentBrowsePath(),
                                    scope = SearchScope.CURRENT_WITH_SUBFOLDERS,
                                    autoFocus = false,
                                )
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
                        event.key == Key.Escape && isBrowseActive && viewModel.hasActiveBrowseSelection() -> {
                            viewModel.clearSelection()
                            true
                        }
                        event.isCtrlPressed && event.key == Key.A && isBrowseActive -> {
                            viewModel.selectAll()
                            true
                        }
                        event.isCtrlPressed && event.key == Key.C && isBrowseActive && viewModel.hasActiveBrowseSelection() -> {
                            viewModel.stageClipboardFromSelection(move = false)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.X && isBrowseActive && viewModel.hasActiveBrowseSelection() -> {
                            viewModel.stageClipboardFromSelection(move = true)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.V && isBrowseActive && viewModel.browseOverlayState.value.clipboard != null -> {
                            viewModel.pasteClipboardHere()
                            true
                        }
                        event.isCtrlPressed && event.key == Key.Z && isBrowseActive -> {
                            viewModel.undoLatestAction()
                            true
                        }
                        event.isCtrlPressed && event.key == Key.T && isBrowseActive -> {
                            viewModel.newBrowseTab()
                            true
                        }
                        event.isCtrlPressed && event.key == Key.W && isBrowseActive && viewModel.browseListState.value.tabs.size > 1 -> {
                            viewModel.closeBrowseTab(viewModel.browseListState.value.activeTabId)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.Tab && isBrowseActive -> {
                            viewModel.cycleBrowseTab(if (event.isShiftPressed) -1 else 1)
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
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    if (snackbarFilePath != null && data.visuals.actionLabel == null) {
                        Snackbar(
                            modifier = Modifier.padding(12.dp),
                            action = {
                                Row {
                                    TextButton(
                                        onClick = {
                                            data.dismiss()
                                            viewModel.developerConsoleCoordinator.openExportedFile(snackbarFilePath)
                                        },
                                    ) {
                                        Text(stringResource(DesignR.string.plugin_action_open))
                                    }
                                    TextButton(
                                        onClick = {
                                            data.dismiss()
                                            viewModel.developerConsoleCoordinator.shareExportedFile(snackbarFilePath)
                                        },
                                    ) {
                                        Text(stringResource(DesignR.string.action_share))
                                    }
                                }
                            },
                            dismissAction = {
                                IconButton(
                                    onClick = { data.dismiss() },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = stringResource(DesignR.string.action_close),
                                    )
                                }
                            },
                        ) {
                            Text(
                                text = data.visuals.message,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Snackbar(snackbarData = data)
                    }
                }
            },
            bottomBar = {
                if (showBottomOrRail && !isExpanded) {
                    Column {
                        if (audioMiniState.isActive) {
                            AudioMiniPlayerBar(
                                state = audioMiniState,
                                onTogglePlayPause = viewModel::toggleMiniAudioPlayPause,
                                onExpand = viewModel::expandMiniAudioPlayer,
                                onClose = viewModel::closeMiniAudioPlayer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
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
                                    BadgedBox(
                                        badge = {
                                            if (activeRunningTaskCount > 0) {
                                                Badge {
                                                    Text(if (activeRunningTaskCount > 99) "99+" else activeRunningTaskCount.toString())
                                                }
                                            }
                                        },
                                    ) {
                                        Icon(
                                            if (tasksSelected) Icons.Rounded.TaskAlt else Icons.Outlined.TaskAlt,
                                            contentDescription = stringResource(DesignR.string.nav_tasks),
                                        )
                                    }
                                },
                                label = { Text(stringResource(DesignR.string.nav_tasks), maxLines = 1) },
                                colors = navBarColors,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
            ) {
            Row(modifier = Modifier.fillMaxSize()) {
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
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (activeRunningTaskCount > 0) {
                                            Badge {
                                                Text(if (activeRunningTaskCount > 99) "99+" else activeRunningTaskCount.toString())
                                            }
                                        }
                                    },
                                ) {
                                    Icon(
                                        if (tasksSelected) Icons.Rounded.TaskAlt else Icons.Outlined.TaskAlt,
                                        contentDescription = stringResource(DesignR.string.nav_tasks),
                                    )
                                }
                            },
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
                        val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
                        val breakdownState by homeViewModel.breakdownState.collectAsStateWithLifecycle()
                        HomeScreen(
                            state = homeState,
                            onAction = homeViewModel::onAction,
                            categoryBreakdown = breakdownState.categoryBreakdown,
                            totalAnalyzedBytes = breakdownState.totalAnalyzedBytes,
                            isAnalyzingBreakdown = breakdownState.isAnalyzingBreakdown,
                            onLoadStorageBreakdown = { homeViewModel.onAction(com.nexo.filemanager.feature.home.HomeUiAction.LoadStorageBreakdown) },
                            showCleanupAction = breakdownState.showCleanupAction,
                            onOpenCleanup = { homeViewModel.onAction(com.nexo.filemanager.feature.home.HomeUiAction.OpenCleanup) },
                            indexProgressFlow = homeViewModel.indexProgress,
                        )
                    }

                    composable<NexoRoute.Browse> {
                        val browseListState by browseViewModel.listState.collectAsStateWithLifecycle()
                        val displayPrefs by browseViewModel.displayPrefs.collectAsStateWithLifecycle()
                        BrowseScreen(
                            listState = browseListState,
                            selectionStateFlow = browseViewModel.selectionState,
                            displayPrefs = displayPrefs,
                            overlayStateFlow = browseViewModel.overlayState,
                            isExpandedScreen = isExpanded,
                            canNavigateUp = browseViewModel.canNavigateUp(),
                            getScrollPosition = browseViewModel::getScrollPosition,
                            shelfStateFlow = browseViewModel.shelfState,
                            listSubfolders = browseViewModel::listSubfolders,
                            onAction = browseViewModel::onAction,
                        )
                    }

                    composable<NexoRoute.Search> {
                        val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()
                        SearchScreen(
                            state = searchState,
                            onAction = searchViewModel::onAction,
                        )
                    }

                    composable<NexoRoute.Tasks> {
                        val tasksState by tasksViewModel.uiState.collectAsStateWithLifecycle()
                        TasksScreen(
                            state = tasksState,
                            onAction = tasksViewModel::onAction,
                        )
                    }

                    composable<NexoRoute.Settings> { entry ->
                        val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
                        val routeArgs = entry.toRoute<NexoRoute.Settings>()
                        val initialSubPage = runCatching {
                            SettingsSubPage.valueOf(routeArgs.initialPage)
                        }.getOrDefault(SettingsSubPage.HUB)

                        SettingsScreen(
                            state = settingsState,
                            onAction = settingsViewModel::onAction,
                            indexProgressFlow = settingsViewModel.indexProgress,
                            storageBreakdownFlow = settingsViewModel.storageBreakdown,
                            developerStateFlow = viewModel.developerConsoleState,
                            developerCallbacks = viewModel.developerConsoleCallbacks,
                            initialSubPage = initialSubPage,
                        )
                    }
                }
            }
            if ((isExpanded || !showBottomOrRail) && audioMiniState.isActive) {
                AudioMiniPlayerBar(
                    state = audioMiniState,
                    onTogglePlayPause = viewModel::toggleMiniAudioPlayPause,
                    onExpand = viewModel::expandMiniAudioPlayer,
                    onClose = viewModel::closeMiniAudioPlayer,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = 520.dp)
                        .padding(12.dp),
                )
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

private fun categorySearchToken(category: FileCategory): String = when (category) {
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


