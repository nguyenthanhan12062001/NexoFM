package com.nexo.filemanager.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import com.nexo.filemanager.core.model.AudioMiniPlayerState
import com.nexo.filemanager.core.search.SearchScope
import com.nexo.filemanager.designsystem.R as DesignR
import com.nexo.filemanager.designsystem.components.AudioMiniPlayerBar
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.feature.search.SearchViewModel

internal fun Modifier.nexoMainKeyboardShortcuts(
    currentDest: NavDestination?,
    isBrowseActive: Boolean,
    viewModel: NexoMainViewModel,
    searchViewModel: SearchViewModel,
    navController: NavHostController,
    navigateTab: (NexoRoute) -> Unit,
): Modifier = onPreviewKeyEvent { event ->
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
}

@Composable
internal fun MainAppSnackbarHost(
    snackbarHostState: SnackbarHostState,
    snackbarFilePath: String?,
    onOpenExportedFile: (String) -> Unit,
    onShareExportedFile: (String) -> Unit,
) {
    SnackbarHost(snackbarHostState) { data ->
        if (snackbarFilePath != null && data.visuals.actionLabel == null) {
            Snackbar(
                modifier = Modifier.padding(12.dp),
                action = {
                    Row {
                        TextButton(
                            onClick = {
                                data.dismiss()
                                onOpenExportedFile(snackbarFilePath)
                            },
                        ) {
                            Text(stringResource(DesignR.string.plugin_action_open))
                        }
                        TextButton(
                            onClick = {
                                data.dismiss()
                                onShareExportedFile(snackbarFilePath)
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
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Snackbar(snackbarData = data)
        }
    }
}

@Composable
internal fun MainBottomNavigationChrome(
    currentDest: NavDestination?,
    activeRunningTaskCount: Int,
    audioMiniState: AudioMiniPlayerState,
    onToggleMiniPlayPause: () -> Unit,
    onExpandMiniPlayer: () -> Unit,
    onCloseMiniPlayer: () -> Unit,
    onNavigateTab: (NexoRoute) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val navBarColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Column {
        if (audioMiniState.isActive) {
            AudioMiniPlayerBar(
                state = audioMiniState,
                onTogglePlayPause = onToggleMiniPlayPause,
                onExpand = onExpandMiniPlayer,
                onClose = onCloseMiniPlayer,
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
                onClick = { onNavigateTab(NexoRoute.Home) },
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
                onClick = { onNavigateTab(NexoRoute.Browse) },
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
                onClick = { onNavigateTab(NexoRoute.Search) },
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
                onClick = { onNavigateTab(NexoRoute.Tasks) },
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

@Composable
internal fun MainExpandedNavigationRail(
    currentDest: NavDestination?,
    activeRunningTaskCount: Int,
    onNavigateTab: (NexoRoute) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val railColors = NavigationRailItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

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
            onClick = { onNavigateTab(NexoRoute.Home) },
            icon = { Icon(if (homeSelected) Icons.Rounded.Home else Icons.Outlined.Home, contentDescription = stringResource(DesignR.string.nav_home)) },
            label = { Text(stringResource(DesignR.string.nav_home)) },
            colors = railColors,
        )
        NavigationRailItem(
            selected = browseSelected,
            onClick = { onNavigateTab(NexoRoute.Browse) },
            icon = { Icon(if (browseSelected) Icons.Rounded.Folder else Icons.Outlined.Folder, contentDescription = stringResource(DesignR.string.nav_browse)) },
            label = { Text(stringResource(DesignR.string.nav_browse)) },
            colors = railColors,
        )
        NavigationRailItem(
            selected = searchSelected,
            onClick = { onNavigateTab(NexoRoute.Search) },
            icon = { Icon(if (searchSelected) Icons.Rounded.Search else Icons.Outlined.Search, contentDescription = stringResource(DesignR.string.nav_search)) },
            label = { Text(stringResource(DesignR.string.nav_search)) },
            colors = railColors,
        )
        NavigationRailItem(
            selected = tasksSelected,
            onClick = { onNavigateTab(NexoRoute.Tasks) },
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
            onClick = onOpenSettings,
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
