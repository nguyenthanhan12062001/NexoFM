package com.nexo.filemanager.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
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
import com.nexo.filemanager.app.ui.GlobalBrowseAndSearchOverlaysHost
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.designsystem.components.AudioMiniPlayerBar
import com.nexo.filemanager.feature.browse.BrowseScreen
import com.nexo.filemanager.feature.browse.BrowseUiEvent
import com.nexo.filemanager.feature.browse.BrowseViewModel
import com.nexo.filemanager.feature.home.HomeScreen
import com.nexo.filemanager.feature.home.HomeUiAction
import com.nexo.filemanager.feature.home.HomeUiEvent
import com.nexo.filemanager.feature.home.HomeViewModel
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

@Composable
internal fun MainAppShell(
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
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val scope = rememberCoroutineScope()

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
            .nexoMainKeyboardShortcuts(
                currentDest = currentDest,
                isBrowseActive = isBrowseActive,
                viewModel = viewModel,
                searchViewModel = searchViewModel,
                navController = navController,
                navigateTab = navigateTab,
            ),
    ) {
        val isExpanded = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                MainAppSnackbarHost(
                    snackbarHostState = snackbarHostState,
                    snackbarFilePath = snackbarFilePath,
                    onOpenExportedFile = { viewModel.developerConsoleCoordinator.openExportedFile(it) },
                    onShareExportedFile = { viewModel.developerConsoleCoordinator.shareExportedFile(it) },
                )
            },
            bottomBar = {
                if (showBottomOrRail && !isExpanded) {
                    MainBottomNavigationChrome(
                        currentDest = currentDest,
                        activeRunningTaskCount = activeRunningTaskCount,
                        audioMiniState = audioMiniState,
                        onToggleMiniPlayPause = viewModel::toggleMiniAudioPlayPause,
                        onExpandMiniPlayer = viewModel::expandMiniAudioPlayer,
                        onCloseMiniPlayer = viewModel::closeMiniAudioPlayer,
                        onNavigateTab = navigateTab,
                    )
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
                        MainExpandedNavigationRail(
                            currentDest = currentDest,
                            activeRunningTaskCount = activeRunningTaskCount,
                            onNavigateTab = navigateTab,
                            onOpenSettings = { navController.navigate(NexoRoute.Settings()) },
                        )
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
                                onLoadStorageBreakdown = { homeViewModel.onAction(HomeUiAction.LoadStorageBreakdown) },
                                showCleanupAction = breakdownState.showCleanupAction,
                                onOpenCleanup = { homeViewModel.onAction(HomeUiAction.OpenCleanup) },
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
