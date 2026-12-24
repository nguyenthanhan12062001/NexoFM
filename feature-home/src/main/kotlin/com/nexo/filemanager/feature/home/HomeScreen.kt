package com.nexo.filemanager.feature.home

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.HomeCategorySummary
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.StorageSourceType
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.PluginRecord
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FeatureDiscoveryCoachmark
import com.nexo.filemanager.designsystem.components.FileRowUiModel
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.components.NexoFileRow
import com.nexo.filemanager.designsystem.components.NexoSectionHeader
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import kotlinx.coroutines.flow.StateFlow

@Immutable
data class HomeUiState(
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val indexProgress: IndexProgress = IndexProgress(),
    val pinnedFolders: List<Pair<String, String>> = emptyList(),
    val frequentFiles: List<FileEntry> = emptyList(),
    val recentFiles: List<FileEntry> = emptyList(),
    val hasStoragePermission: Boolean = true,
    val updateBannerText: String? = null,
    val showDiscoveryCoachmark: Boolean = false,
    val shizukuStatus: ShizukuStatusSnapshot = ShizukuStatusSnapshot(),
    val isWifiShareRunning: Boolean = false,
    val isWebServerRunning: Boolean = false,
    val enabledPlugins: List<PluginRecord> = emptyList(),
    val categorySummary: HomeCategorySummary = HomeCategorySummary(),
)

@Composable
fun HomeScreen(
    state: HomeUiState,
    onAction: (HomeUiAction) -> Unit,
    categoryBreakdown: Map<FileCategory, Long> = emptyMap(),
    totalAnalyzedBytes: Long = 0L,
    isAnalyzingBreakdown: Boolean = false,
    onLoadStorageBreakdown: () -> Unit = {},
    showCleanupAction: Boolean = false,
    onOpenCleanup: () -> Unit = {},
    indexProgressFlow: StateFlow<IndexProgress>? = null,
    modifier: Modifier = Modifier,
) {
    HomeScreen(
        state = state,
        onOpenVolume = { onAction(HomeUiAction.OpenVolume(it)) },
        onOpenCategory = { onAction(HomeUiAction.OpenCategory(it)) },
        onOpenPath = { onAction(HomeUiAction.OpenPath(it)) },
        onOpenFile = { onAction(HomeUiAction.OpenFile(it)) },
        onPauseIndex = { onAction(HomeUiAction.PauseIndex) },
        onResumeIndex = { onAction(HomeUiAction.ResumeIndex) },
        onRescanIndex = { onAction(HomeUiAction.RescanIndex) },
        onGrantStoragePermission = { onAction(HomeUiAction.GrantStoragePermission) },
        onAddSafFolder = { onAction(HomeUiAction.AddSafFolder) },
        onOpenSettings = { onAction(HomeUiAction.OpenSettings) },
        onOpenUpdates = { onAction(HomeUiAction.OpenUpdates) },
        onDismissCoachmark = { onAction(HomeUiAction.DismissCoachmark) },
        onRequestShizuku = { onAction(HomeUiAction.RequestShizuku) },
        onOpenContainingFolder = { onAction(HomeUiAction.OpenContainingFolder(it)) },
        onSeeAllRecent = { onAction(HomeUiAction.SeeAllRecent) },
        onOpenStorageAnalyzer = { onAction(HomeUiAction.OpenStorageAnalyzer) },
        onOpenWifiTransfer = { onAction(HomeUiAction.OpenWifiTransfer) },
        onOpenLanClients = { onAction(HomeUiAction.OpenLanClients) },
        onOpenAppManager = { onAction(HomeUiAction.OpenAppManager) },
        onOpenVault = { onAction(HomeUiAction.OpenVault) },
        onOpenWebServer = { onAction(HomeUiAction.OpenWebServer) },
        onOpenPluginCenter = { onAction(HomeUiAction.OpenPluginCenter) },
        onOpenPlugin = { onAction(HomeUiAction.OpenPlugin(it)) },
        categoryBreakdown = categoryBreakdown,
        totalAnalyzedBytes = totalAnalyzedBytes,
        isAnalyzingBreakdown = isAnalyzingBreakdown,
        onLoadStorageBreakdown = onLoadStorageBreakdown,
        showCleanupAction = showCleanupAction,
        onOpenCleanup = onOpenCleanup,
        indexProgressFlow = indexProgressFlow,
        onOpenSearch = { onAction(HomeUiAction.OpenSearch) },
        onOpenTaggedSearch = { onAction(HomeUiAction.OpenTaggedSearch) },
        onOpenEntryContextMenu = { onAction(HomeUiAction.OpenEntryContextMenu(it)) },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onOpenVolume: (StorageVolumeInfo) -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenPath: (String) -> Unit,
    onOpenFile: (FileEntry) -> Unit,
    onPauseIndex: () -> Unit,
    onResumeIndex: () -> Unit,
    onRescanIndex: () -> Unit,
    onGrantStoragePermission: () -> Unit,
    onAddSafFolder: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdates: () -> Unit,
    onDismissCoachmark: () -> Unit,
    onRequestShizuku: () -> Unit = {},
    onOpenContainingFolder: (FileEntry) -> Unit = { onOpenPath(it.parentPath) },
    onSeeAllRecent: () -> Unit = { onOpenCategory(FileCategory.DOWNLOADS) },
    onOpenStorageAnalyzer: () -> Unit = {},
    onOpenWifiTransfer: () -> Unit = {},
    onOpenLanClients: () -> Unit = {},
    onOpenAppManager: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    onOpenWebServer: () -> Unit = {},
    onOpenPluginCenter: () -> Unit = {},
    onOpenPlugin: (String) -> Unit = {},
    categoryBreakdown: Map<FileCategory, Long> = emptyMap(),
    totalAnalyzedBytes: Long = 0L,
    isAnalyzingBreakdown: Boolean = false,
    onLoadStorageBreakdown: () -> Unit = {},
    showCleanupAction: Boolean = false,
    onOpenCleanup: () -> Unit = {},
    indexProgressFlow: StateFlow<IndexProgress>? = null,
    onOpenSearch: () -> Unit = {},
    onOpenTaggedSearch: () -> Unit = {},
    onOpenEntryContextMenu: (FileEntry) -> Unit = onOpenContainingFolder,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalNexoSpacing.current
    var showStorageChartSheet by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                expandedHeight = spacing.compactBarHeight,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NexoBrandMark(size = 24.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.home_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onAddSafFolder,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_add_saf_button"),
                    ) {
                        Icon(
                            Icons.Rounded.CreateNewFolder,
                            contentDescription = stringResource(R.string.home_add_saf),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_settings_button"),
                    ) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.action_settings),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp),
                contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                if (!state.hasStoragePermission) {
                    item(key = "permission_banner") {
                        NexoWorkspacePanel(
                            accentBorder = true,
                            backgroundColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                        ) {
                            Column(modifier = Modifier.padding(spacing.md)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.home_permission_title),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.home_permission_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = onGrantStoragePermission,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("grant_storage_button"),
                                ) {
                                    Text(stringResource(R.string.home_grant_permission))
                                }
                            }
                        }
                    }
                }

                if (state.updateBannerText != null) {
                    item(key = "update_banner") {
                        NexoWorkspacePanel(
                            accentBorder = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable(onClick = onOpenUpdates)
                                .testTag("home_update_banner"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = state.updateBannerText,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (state.showDiscoveryCoachmark) {
                    item(key = "home_coachmark") {
                        FeatureDiscoveryCoachmark(
                            visible = true,
                            title = stringResource(R.string.coach_home_title),
                            description = stringResource(R.string.coach_home_desc),
                            dismissLabel = stringResource(R.string.action_got_it),
                            onDismiss = onDismissCoachmark,
                            horizontalPadding = 0.dp,
                        )
                    }
                }

                item(key = "home_search_pill") {
                    HomeSearchPill(onClick = onOpenSearch)
                }

                item(key = "storage_overview_hero") {
                    StorageOverviewHero(
                        volumes = state.volumes,
                        shizukuStatus = state.shizukuStatus,
                        onRequestShizuku = onRequestShizuku,
                        onClickPrimary = {
                            onLoadStorageBreakdown()
                            showStorageChartSheet = true
                        },
                    )
                }

                item(key = "quick_categories_grid") {
                    HomeQuickCategoriesGrid(
                        summary = state.categorySummary,
                        onOpenCategory = onOpenCategory,
                        onOpenTagged = onOpenTaggedSearch,
                    )
                }

                item(key = "power_tools_strip") {
                    HomePowerToolsSection(
                        enabledPlugins = state.enabledPlugins,
                        isWifiShareRunning = state.isWifiShareRunning,
                        isWebServerRunning = state.isWebServerRunning,
                        onOpenPluginCenter = onOpenPluginCenter,
                        onOpenStorageAnalyzer = onOpenStorageAnalyzer,
                        onOpenWifiTransfer = onOpenWifiTransfer,
                        onOpenLanClients = onOpenLanClients,
                        onOpenAppManager = onOpenAppManager,
                        onOpenVault = onOpenVault,
                        onOpenWebServer = onOpenWebServer,
                        onOpenPlugin = onOpenPlugin,
                    )
                }

                if (state.pinnedFolders.isNotEmpty()) {
                    item(key = "pinned_folders") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NexoSectionHeader(title = stringResource(R.string.home_pinned))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.pinnedFolders, key = { it.first }) { (path, label) ->
                                    AssistChip(
                                        onClick = { onOpenPath(path) },
                                        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.PushPin,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                val recentMedia = state.recentFiles.filter {
                    !it.isDirectory && (it.category == FileCategory.IMAGES || it.category == FileCategory.VIDEOS)
                }
                if (recentMedia.isNotEmpty()) {
                    item(key = "recent_media_strip") {
                        HomeRecentMediaStrip(
                            mediaFiles = recentMedia,
                            onOpenFile = onOpenFile,
                            onLongPressFile = onOpenEntryContextMenu,
                        )
                    }
                }

                if (state.recentFiles.isNotEmpty()) {
                    item(key = "recent_header") {
                        NexoSectionHeader(
                            title = stringResource(R.string.home_recent),
                            trailing = {
                                TextButton(
                                    onClick = onSeeAllRecent,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Text(stringResource(R.string.home_see_all))
                                    Spacer(Modifier.width(2.dp))
                                    Icon(
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            },
                        )
                    }
                    items(state.recentFiles.take(4), key = { "rec_${it.path}" }) { entry ->
                        NexoFileRow(
                            model = FileRowUiModel(entry = entry, showParentPath = true),
                            onClick = { onOpenFile(entry) },
                            onLongClick = { onOpenEntryContextMenu(entry) },
                            onMoreClick = { onOpenEntryContextMenu(entry) },
                            onToggleSelectIconClick = { onOpenEntryContextMenu(entry) },
                            onSecondaryClick = { onOpenEntryContextMenu(entry) },
                            showDivider = true,
                        )
                    }
                } else if (state.frequentFiles.isNotEmpty()) {
                    item(key = "frequent_header") {
                        NexoSectionHeader(title = stringResource(R.string.home_frequent))
                    }
                    items(state.frequentFiles.take(4), key = { "freq_${it.path}" }) { entry ->
                        NexoFileRow(
                            model = FileRowUiModel(entry = entry, showParentPath = true),
                            onClick = { onOpenFile(entry) },
                            onLongClick = { onOpenEntryContextMenu(entry) },
                            onMoreClick = { onOpenEntryContextMenu(entry) },
                            onToggleSelectIconClick = { onOpenEntryContextMenu(entry) },
                            onSecondaryClick = { onOpenEntryContextMenu(entry) },
                            showDivider = true,
                        )
                    }
                }

                item(key = "index_status_compact") {
                    val progress = if (indexProgressFlow != null) {
                        indexProgressFlow.collectAsStateWithLifecycle().value
                    } else {
                        state.indexProgress
                    }
                    CompactIndexBanner(
                        progress = progress,
                        onPause = onPauseIndex,
                        onResume = onResumeIndex,
                        onRescan = onRescanIndex,
                    )
                }
            }
        }
    }

    if (showStorageChartSheet) {
        val canOpenAnalyzer = state.enabledPlugins.any { it.metadata.id == BuiltInPluginIds.STORAGE_ANALYZER }
        StorageDistributionSheet(
            volumes = state.volumes,
            categoryBreakdown = categoryBreakdown,
            totalAnalyzedBytes = totalAnalyzedBytes,
            isAnalyzing = isAnalyzingBreakdown,
            showOpenAnalyzerButton = canOpenAnalyzer,
            showCleanupAction = showCleanupAction,
            onBrowseStorage = {
                showStorageChartSheet = false
                state.volumes.firstOrNull()?.let(onOpenVolume)
            },
            onOpenAnalyzer = {
                showStorageChartSheet = false
                onOpenStorageAnalyzer()
            },
            onOpenCleanup = {
                showStorageChartSheet = false
                onOpenCleanup()
            },
            onDismiss = { showStorageChartSheet = false },
        )
    }
}

@Preview(name = "Home Light", showBackground = true)
@Preview(name = "Home Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun HomeScreenPreview() {
    NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        HomeScreen(
            state = HomeUiState(
                volumes = listOf(
                    StorageVolumeInfo(
                        id = "internal",
                        label = "Internal Storage",
                        rootPath = "/storage/emulated/0",
                        type = StorageSourceType.INTERNAL,
                        totalBytes = 128_000_000_000L,
                        availableBytes = 34_600_000_000L,
                    ),
                    StorageVolumeInfo(
                        id = "sd",
                        label = "SD Card",
                        rootPath = "/storage/9016-4EF8",
                        type = StorageSourceType.SD_CARD,
                        totalBytes = 64_000_000_000L,
                        availableBytes = 42_000_000_000L,
                    ),
                ),
                indexProgress = IndexProgress(indexedCount = 1_240L, isComplete = true),
                pinnedFolders = listOf("/storage/emulated/0/Download" to "Download"),
            ),
            onOpenVolume = {},
            onOpenCategory = {},
            onOpenPath = {},
            onOpenFile = {},
            onPauseIndex = {},
            onResumeIndex = {},
            onRescanIndex = {},
            onGrantStoragePermission = {},
            onAddSafFolder = {},
            onOpenSettings = {},
            onOpenUpdates = {},
            onDismissCoachmark = {},
        )
    }
}
