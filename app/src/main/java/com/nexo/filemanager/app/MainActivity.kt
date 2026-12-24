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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.app.di.NexoAppContainer
import com.nexo.filemanager.app.onboarding.OnboardingScreen
import com.nexo.filemanager.app.prefs.NexoPreferencesRepository
import com.nexo.filemanager.app.security.SecurityLockOverlay
import com.nexo.filemanager.app.ui.MainPluginModalsHost
import com.nexo.filemanager.app.ui.PluginDisabledModalSyncHost
import com.nexo.filemanager.core.model.HackerAccentVariant
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.designsystem.theme.NexoTheme
import java.util.Locale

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

            val snackbarHostState = remember { SnackbarHostState() }
            var pendingSnackbarFilePath by remember { mutableStateOf<String?>(null) }
            val undoLabel = stringResource(DesignR.string.action_undo)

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
                        is MainUiEvent.NavigateToBrowse -> Unit
                        is MainUiEvent.NavigateToDeveloperConsole -> Unit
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

                    MainPluginModalsHost(
                        viewModel = viewModel,
                        prefs = prefs,
                        showStorageAnalyzer = showStorageAnalyzer,
                        onDismissStorageAnalyzer = { showStorageAnalyzer = false },
                        showWifiTransfer = showWifiTransfer,
                        onDismissWifiTransfer = { showWifiTransfer = false },
                        showLanClients = showLanClients,
                        onDismissLanClients = { showLanClients = false },
                        showAppManager = showAppManager,
                        onDismissAppManager = { showAppManager = false },
                        showSafeVault = showSafeVault,
                        onDismissSafeVault = { showSafeVault = false },
                        showWebServer = showWebServer,
                        onDismissWebServer = { showWebServer = false },
                        showPluginCenter = showPluginCenter,
                        onDismissPluginCenter = { showPluginCenter = false },
                        showSetupPinWizard = showSetupPinWizard,
                        onDismissSetupPinWizard = { showSetupPinWizard = false },
                        openPluginById = openPluginById,
                    )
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
