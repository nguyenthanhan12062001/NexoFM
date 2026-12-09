package com.example

import android.Manifest
import android.app.LocaleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.onboarding.OnboardingScreen
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.feature.browse.BrowseScreen
import com.nexo.filemanager.feature.home.HomeScreen
import com.nexo.filemanager.feature.search.SearchScreen
import com.nexo.filemanager.feature.settings.SettingsScreen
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
    @Serializable data object Settings : NexoRoute
}

class MainActivity : ComponentActivity() {

    private val viewModel: NexoMainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val prefs by viewModel.appPrefs.collectAsStateWithLifecycle()
            val homeState by viewModel.homeState.collectAsStateWithLifecycle()
            val browseState by viewModel.browseState.collectAsStateWithLifecycle()
            val searchState by viewModel.searchState.collectAsStateWithLifecycle()
            val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
            val trashCount by viewModel.trashCount.collectAsStateWithLifecycle()
            val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()

            val scope = rememberCoroutineScope()
            val snackbarHostState = remember { SnackbarHostState() }
            val undoLabel = stringResource(DesignR.string.action_undo)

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
            ) {
                if (!prefs.onboardingCompleted) {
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
                        viewModel = viewModel,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshEnvironmentAndIndex()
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
            val locale = if (tag.isBlank()) Locale.getDefault() else Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            val config = resources.configuration
            config.setLocale(locale)
            @Suppress("DEPRECATION")
            resources.updateConfiguration(config, resources.displayMetrics)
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
    discoveredFeatures: Set<String>,
    snackbarHostState: SnackbarHostState,
    onGrantStoragePermission: () -> Unit,
    onAddSafFolder: () -> Unit,
    onApplyLanguage: (String) -> Unit,
    viewModel: NexoMainViewModel,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val scope = rememberCoroutineScope()

    val navigateTab: (NexoRoute) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val showBottomOrRail = currentDest?.hasRoute<NexoRoute.Settings>() != true

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when {
                        event.isCtrlPressed && event.key == Key.F -> {
                            navigateTab(NexoRoute.Search)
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

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showBottomOrRail && !isExpanded) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentDest?.hasRoute<NexoRoute.Home>() == true,
                            onClick = { navigateTab(NexoRoute.Home) },
                            icon = { Icon(Icons.Rounded.Home, contentDescription = stringResource(DesignR.string.nav_home)) },
                            label = { Text(stringResource(DesignR.string.nav_home)) },
                        )
                        NavigationBarItem(
                            selected = currentDest?.hasRoute<NexoRoute.Browse>() == true,
                            onClick = { navigateTab(NexoRoute.Browse) },
                            icon = { Icon(Icons.Rounded.Folder, contentDescription = stringResource(DesignR.string.nav_browse)) },
                            label = { Text(stringResource(DesignR.string.nav_browse)) },
                        )
                        NavigationBarItem(
                            selected = currentDest?.hasRoute<NexoRoute.Search>() == true,
                            onClick = { navigateTab(NexoRoute.Search) },
                            icon = { Icon(Icons.Rounded.Search, contentDescription = stringResource(DesignR.string.nav_search)) },
                            label = { Text(stringResource(DesignR.string.nav_search)) },
                        )
                        NavigationBarItem(
                            selected = currentDest?.hasRoute<NexoRoute.Tasks>() == true,
                            onClick = { navigateTab(NexoRoute.Tasks) },
                            icon = { Icon(Icons.Rounded.TaskAlt, contentDescription = stringResource(DesignR.string.nav_tasks)) },
                            label = { Text(stringResource(DesignR.string.nav_tasks)) },
                        )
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
                    NavigationRail {
                        NavigationRailItem(
                            selected = currentDest?.hasRoute<NexoRoute.Home>() == true,
                            onClick = { navigateTab(NexoRoute.Home) },
                            icon = { Icon(Icons.Rounded.Home, contentDescription = stringResource(DesignR.string.nav_home)) },
                            label = { Text(stringResource(DesignR.string.nav_home)) },
                        )
                        NavigationRailItem(
                            selected = currentDest?.hasRoute<NexoRoute.Browse>() == true,
                            onClick = { navigateTab(NexoRoute.Browse) },
                            icon = { Icon(Icons.Rounded.Folder, contentDescription = stringResource(DesignR.string.nav_browse)) },
                            label = { Text(stringResource(DesignR.string.nav_browse)) },
                        )
                        NavigationRailItem(
                            selected = currentDest?.hasRoute<NexoRoute.Search>() == true,
                            onClick = { navigateTab(NexoRoute.Search) },
                            icon = { Icon(Icons.Rounded.Search, contentDescription = stringResource(DesignR.string.nav_search)) },
                            label = { Text(stringResource(DesignR.string.nav_search)) },
                        )
                        NavigationRailItem(
                            selected = currentDest?.hasRoute<NexoRoute.Tasks>() == true,
                            onClick = { navigateTab(NexoRoute.Tasks) },
                            icon = { Icon(Icons.Rounded.TaskAlt, contentDescription = stringResource(DesignR.string.nav_tasks)) },
                            label = { Text(stringResource(DesignR.string.nav_tasks)) },
                        )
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
                                viewModel.openEntry(entry)
                                navigateTab(NexoRoute.Browse)
                            },
                            onPauseIndex = { viewModel.indexingEngine.pauseIndex() },
                            onResumeIndex = { viewModel.indexingEngine.resumeIndex() },
                            onRescanIndex = {
                                viewModel.indexingEngine.startBackgroundIndex(homeState.volumes, rebuild = false)
                            },
                            onGrantStoragePermission = onGrantStoragePermission,
                            onAddSafFolder = onAddSafFolder,
                            onOpenSettings = { navController.navigate(NexoRoute.Settings) },
                            onOpenUpdates = { navController.navigate(NexoRoute.Settings) },
                            onDismissCoachmark = { viewModel.markFeatureDiscovered("home") },
                            onRequestShizuku = { viewModel.requestShizukuPermission() },
                        )
                    }

                    composable<NexoRoute.Browse> {
                        BrowseScreen(
                            state = browseState.copy(
                                showDiscoveryCoachmark = "browse" !in discoveredFeatures,
                            ),
                            isExpandedScreen = isExpanded,
                            onNavigateToPath = { viewModel.loadDirectory(it) },
                            onNavigateUp = { viewModel.navigateUp() },
                            onCopyPathToClipboard = { viewModel.copyPathToClipboard(it) },
                            onRefresh = { viewModel.loadDirectory(browseState.currentPath, forceDiskRefresh = true) },
                            onChangeViewMode = { viewModel.changeViewMode(it) },
                            onChangeSort = { viewModel.changeSort(it) },
                            onToggleHidden = { viewModel.toggleShowHidden() },
                            onTogglePin = { viewModel.togglePinCurrentFolder() },
                            onCreateFolder = { viewModel.createFolder(it) },
                            onEntryClick = { viewModel.openEntry(it) },
                            onToggleSelect = { viewModel.toggleSelect(it) },
                            onSelectAll = { viewModel.selectAll() },
                            onInvertSelection = { viewModel.invertSelection() },
                            onClearSelection = { viewModel.clearSelection() },
                            onCopySelected = { viewModel.copyOrMoveSelected(it, move = false) },
                            onMoveSelected = { viewModel.copyOrMoveSelected(it, move = true) },
                            onDeleteSelected = { viewModel.deleteSelectedToTrash() },
                            onShareSelected = { viewModel.shareSelected() },
                            onRenameEntry = { entry, newName -> viewModel.renameEntry(entry, newName) },
                            onDismissPreview = { viewModel.dismissPreview() },
                            onDismissCoachmark = { viewModel.markFeatureDiscovered("browse") },
                            onRequestShizuku = { viewModel.requestShizukuPermission() },
                        )
                    }

                    composable<NexoRoute.Search> {
                        SearchScreen(
                            state = searchState.copy(
                                showDiscoveryCoachmark = "search" !in discoveredFeatures,
                            ),
                            onQueryChange = { viewModel.updateSearchQuery(it) },
                            onScopeChange = { viewModel.updateSearchScope(it) },
                            onToggleFilterToken = { viewModel.toggleSearchFilterToken(it) },
                            onClearHistory = { viewModel.clearSearchHistory() },
                            onOpenEntry = { viewModel.openEntry(it) },
                            onOpenContainingFolder = { entry ->
                                viewModel.loadDirectory(entry.parentPath)
                                navigateTab(NexoRoute.Browse)
                            },
                            onDismissCoachmark = { viewModel.markFeatureDiscovered("search") },
                        )
                    }

                    composable<NexoRoute.Tasks> {
                        TasksScreen(
                            tasks = tasksState,
                            trashItemCount = trashCount,
                            showDiscoveryCoachmark = "tasks" !in discoveredFeatures,
                            onPauseTask = { viewModel.orchestrator.pause(it) },
                            onResumeTask = { viewModel.orchestrator.resume(it) },
                            onCancelTask = { viewModel.orchestrator.cancel(it) },
                            onClearCompleted = { viewModel.orchestrator.clearCompleted() },
                            onOpenTrash = { navController.navigate(NexoRoute.Settings) },
                            onDismissCoachmark = { viewModel.markFeatureDiscovered("tasks") },
                        )
                    }

                    composable<NexoRoute.Settings> {
                        SettingsScreen(
                            state = settingsState,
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
                            onClearCache = { viewModel.cacheEngine.clearAll() },
                            onRebuildIndex = {
                                viewModel.indexingEngine.startBackgroundIndex(homeState.volumes, rebuild = true)
                            },
                            onChangeUpdateChannel = { channel ->
                                scope.launch { viewModel.prefsRepo.setUpdateChannel(channel) }
                            },
                            onCheckUpdates = { viewModel.checkUpdates() },
                            onDownloadUpdate = { viewModel.downloadUpdate(it) },
                            onInstallUpdate = { viewModel.installUpdateApk(it) },
                            onRestoreTrashEntry = { viewModel.restoreTrashItem(it) },
                            onDeleteTrashForever = { viewModel.deleteTrashForever(it) },
                            onReplayOnboarding = {
                                viewModel.replayOnboarding()
                                navController.popBackStack()
                            },
                            onWipeAllData = { viewModel.wipeAllAppData() },
                            onRequestShizukuPermission = { viewModel.requestShizukuPermission() },
                            onOpenShizukuApp = { viewModel.openShizukuApp() },
                            onToggleUseShizuku = { viewModel.setUseShizuku(it) },
                        )
                    }
                }
            }
        }
    }
}
