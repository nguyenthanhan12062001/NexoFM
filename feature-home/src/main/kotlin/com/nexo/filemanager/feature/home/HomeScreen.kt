package com.nexo.filemanager.feature.home

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.HomeCategorySummary
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.ShizukuAccessStatus
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.StorageSourceType
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.PluginIconKey
import com.nexo.filemanager.core.plugin.PluginMetadata
import com.nexo.filemanager.core.plugin.PluginRecord
import com.nexo.filemanager.core.plugin.PluginState
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FeatureDiscoveryCoachmark
import com.nexo.filemanager.designsystem.components.FileRowUiModel
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.components.NexoFileRow
import com.nexo.filemanager.designsystem.components.NexoSectionHeader
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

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

            // 0. Search Pill
            item(key = "home_search_pill") {
                HomeSearchPill(onClick = onOpenSearch)
            }

            // 1. Storage Overview Hero (Ring Gauge + Used/Free + Category Breakdown Chart trigger)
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

            // 2. Quick Categories Grid (Images, Videos, Audio, Docs, Downloads, APK, Archives, Tagged)
            item(key = "quick_categories_grid") {
                HomeQuickCategoriesGrid(
                    summary = state.categorySummary,
                    onOpenCategory = onOpenCategory,
                    onOpenTagged = onOpenTaggedSearch,
                )
            }

            // 3.5 Power Tools Strip (driven by PluginRegistry)
            item(key = "power_tools_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    NexoSectionHeader(
                        title = stringResource(R.string.home_tools_section),
                        trailing = {
                            TextButton(
                                onClick = onOpenPluginCenter,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("home_plugin_center_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Extension,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.plugin_center_title),
                                    maxLines = 1,
                                )
                            }
                        },
                    )
                    if (state.enabledPlugins.isEmpty()) {
                        NexoWorkspacePanel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable(onClick = onOpenPluginCenter)
                                .testTag("home_plugins_empty_prompt"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.Extension,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.plugin_center_no_enabled_tools),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    } else {
                        LazyRow(
                            modifier = Modifier.testTag("home_power_tools_row"),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.enabledPlugins, key = { it.metadata.id }) { plugin ->
                                val pluginId = plugin.metadata.id
                                val isActive = plugin.isRunning ||
                                    (pluginId == BuiltInPluginIds.WIFI_TRANSFER && state.isWifiShareRunning) ||
                                    (pluginId == BuiltInPluginIds.WEB_SERVER && state.isWebServerRunning)
                                PowerToolChipCard(
                                    icon = pluginIconForKey(plugin.metadata.iconKey),
                                    label = localizedPluginName(plugin.metadata),
                                    active = isActive,
                                    onClick = {
                                        when (pluginId) {
                                            BuiltInPluginIds.STORAGE_ANALYZER -> onOpenStorageAnalyzer()
                                            BuiltInPluginIds.WIFI_TRANSFER -> onOpenWifiTransfer()
                                            BuiltInPluginIds.LAN_CLIENT -> onOpenLanClients()
                                            BuiltInPluginIds.APP_MANAGER -> onOpenAppManager()
                                            BuiltInPluginIds.SAFE_VAULT -> onOpenVault()
                                            BuiltInPluginIds.WEB_SERVER -> onOpenWebServer()
                                            else -> onOpenPlugin(pluginId)
                                        }
                                    },
                                    testTag = pluginChipTestTag(pluginId),
                                )
                            }
                        }
                    }
                }
            }

            // Pinned Folders (compact strip when present)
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

            // 4. Recent Media Strip + Recent / Frequent Files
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

            // 5. Compact Indexing Status Strip (collects sampled progress locally to avoid full-screen recomposition)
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

@Composable
private fun StorageOverviewHero(
    volumes: List<StorageVolumeInfo>,
    shizukuStatus: ShizukuStatusSnapshot,
    onRequestShizuku: () -> Unit,
    onClickPrimary: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val totalBytes = volumes.sumOf { it.totalBytes }.coerceAtLeast(1L)
    val availableBytes = volumes.sumOf { it.availableBytes }.coerceAtLeast(0L)
    val usedBytes = (totalBytes - availableBytes).coerceAtLeast(0L)
    val hasVolumes = volumes.any { it.totalBytes > 0L }
    val usedFraction = if (hasVolumes) {
        (usedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    } else 0f
    val usedPercent = (usedFraction * 100f).roundToInt()

    val glowStart = surfaces.accentGlowStart
    val glowEnd = surfaces.accentGlowEnd
    val trackColor = surfaces.subtleBorder

    NexoWorkspacePanel(
        elevated = true,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = volumes.isNotEmpty(), onClick = onClickPrimary)
            .testTag("storage_overview_card"),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(112.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 11.dp.toPx()
                        val arcSize = Size(size.width - stroke, size.height - stroke)
                        val topLeft = Offset(stroke / 2f, stroke / 2f)

                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        if (usedFraction > 0f) {
                            drawArc(
                                brush = Brush.sweepGradient(listOf(glowEnd, glowStart, glowEnd)),
                                startAngle = -90f,
                                sweepAngle = 360f * usedFraction,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$usedPercent%",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.home_used),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.width(20.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.home_storage_overview),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        if (shizukuStatus.status != ShizukuAccessStatus.NOT_INSTALLED) {
                            AssistChip(
                                onClick = onRequestShizuku,
                                label = {
                                    Text(
                                        text = if (shizukuStatus.isActive) {
                                            stringResource(R.string.home_shizuku_active)
                                        } else {
                                            stringResource(R.string.home_shizuku_setup)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Security,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = if (shizukuStatus.isActive) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                },
                                modifier = Modifier.testTag("home_shizuku_chip"),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = if (hasVolumes) ByteSizeFormatter.format(usedBytes) else "--",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.home_used),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column {
                        Text(
                            text = if (hasVolumes) ByteSizeFormatter.format(availableBytes) else "--",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.home_free),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Subtle storage activity curve matching workspace identity
            val primaryColor = MaterialTheme.colorScheme.primary
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp),
            ) {
                val points = listOf(0.55f, 0.48f, 0.62f, 0.38f, 0.78f, 0.42f, 0.34f, 0.46f, 0.52f)
                val step = size.width / (points.size - 1)
                val linePath = Path()
                val fillPath = Path()
                points.forEachIndexed { i, v ->
                    val x = i * step
                    val y = size.height * (1f - v)
                    if (i == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, size.height)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(size.width, size.height)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(primaryColor.copy(alpha = 0.22f), primaryColor.copy(alpha = 0f)),
                    ),
                )
                drawPath(
                    path = linePath,
                    color = primaryColor,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StorageDistributionSheet(
    volumes: List<StorageVolumeInfo>,
    categoryBreakdown: Map<FileCategory, Long>,
    totalAnalyzedBytes: Long,
    isAnalyzing: Boolean,
    showOpenAnalyzerButton: Boolean,
    showCleanupAction: Boolean,
    onBrowseStorage: () -> Unit,
    onOpenAnalyzer: () -> Unit,
    onOpenCleanup: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val categoriesPalette = LocalNexoCategories.current
    val surfaces = LocalNexoSurfaces.current

    val totalVolBytes = volumes.sumOf { it.totalBytes }.coerceAtLeast(1L)
    val availableBytes = volumes.sumOf { it.availableBytes }.coerceAtLeast(0L)
    val usedBytes = (totalVolBytes - availableBytes).coerceAtLeast(0L)
    val baselineBytes = totalAnalyzedBytes.coerceAtLeast(1L)

    val orderedCategories = listOf(
        FileCategory.IMAGES to Pair(stringResource(R.string.cat_images), categoriesPalette.imageTint),
        FileCategory.VIDEOS to Pair(stringResource(R.string.cat_videos), categoriesPalette.videoTint),
        FileCategory.AUDIO to Pair(stringResource(R.string.cat_audio), categoriesPalette.audioTint),
        FileCategory.DOCUMENTS to Pair(stringResource(R.string.cat_documents), categoriesPalette.docTint),
        FileCategory.ARCHIVES to Pair(stringResource(R.string.cat_archives), categoriesPalette.archiveTint),
        FileCategory.APK to Pair(stringResource(R.string.cat_apk), categoriesPalette.apkTint),
        FileCategory.OTHER to Pair(stringResource(R.string.sort_type), Color(0xFF94A3B8)),
    )

    val slices = orderedCategories.mapNotNull { (cat, labelAndColor) ->
        val bytes = categoryBreakdown[cat] ?: 0L
        if (bytes <= 0L) null else Triple(labelAndColor.first, labelAndColor.second, bytes)
    }.sortedByDescending { it.third }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("storage_distribution_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_storage_overview),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.home_storage_chart_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                }
            }

            if (isAnalyzing && slices.isEmpty()) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else if (slices.isEmpty()) {
                Text(
                    text = stringResource(R.string.home_no_index_chart_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier.size(136.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeWidth = 18.dp.toPx()
                            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                            val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                            drawArc(
                                color = surfaces.subtleBorder,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth),
                            )
                            var startAngle = -90f
                            slices.forEach { (_, color, bytes) ->
                                val sweep = (bytes.toDouble() / baselineBytes.toDouble()).toFloat() * 360f
                                if (sweep > 0.5f) {
                                    drawArc(
                                        color = color,
                                        startAngle = startAngle,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = Stroke(width = strokeWidth),
                                    )
                                    startAngle += sweep
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = ByteSizeFormatter.format(totalAnalyzedBytes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "/ ${ByteSizeFormatter.format(usedBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        slices.forEach { (label, color, bytes) ->
                            val pct = ((bytes.toDouble() / baselineBytes.toDouble()) * 100.0)
                                .coerceIn(0.0, 100.0)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(color),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = String.format("%.1f%% · %s", pct, ByteSizeFormatter.format(bytes)),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onBrowseStorage,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("chart_browse_storage_button"),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.home_browse_storage), maxLines = 1)
                }
                if (showOpenAnalyzerButton) {
                    Button(
                        onClick = onOpenAnalyzer,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("chart_open_analyzer_button"),
                    ) {
                        Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.home_open_full_analyzer), maxLines = 1)
                    }
                }
            }
            if (showCleanupAction) {
                OutlinedButton(
                    onClick = onOpenCleanup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("chart_open_cleanup_button"),
                ) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.cleanup_title), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun pluginIconForKey(key: PluginIconKey): androidx.compose.ui.graphics.vector.ImageVector = when (key) {
    PluginIconKey.STORAGE_ANALYZER -> Icons.Rounded.Analytics
    PluginIconKey.WIFI_TRANSFER -> Icons.Rounded.WifiTethering
    PluginIconKey.LAN_CLIENT -> Icons.Rounded.Lan
    PluginIconKey.APP_MANAGER -> Icons.Rounded.Apps
    PluginIconKey.SAFE_VAULT -> Icons.Rounded.Lock
    PluginIconKey.WEB_SERVER -> Icons.Rounded.Dns
    PluginIconKey.EXTENSION -> Icons.Rounded.Extension
}

@Composable
private fun localizedPluginName(metadata: PluginMetadata): String = when (metadata.id) {
    BuiltInPluginIds.STORAGE_ANALYZER -> stringResource(R.string.tool_storage_analyzer)
    BuiltInPluginIds.WIFI_TRANSFER -> stringResource(R.string.tool_wifi_transfer)
    BuiltInPluginIds.LAN_CLIENT -> stringResource(R.string.tool_lan_client)
    BuiltInPluginIds.APP_MANAGER -> stringResource(R.string.tool_app_manager)
    BuiltInPluginIds.SAFE_VAULT -> stringResource(R.string.tool_safe_vault)
    BuiltInPluginIds.WEB_SERVER -> stringResource(R.string.tool_web_server)
    else -> metadata.defaultName
}

private fun pluginChipTestTag(pluginId: String): String = when (pluginId) {
    BuiltInPluginIds.STORAGE_ANALYZER -> "home_tool_analyzer"
    BuiltInPluginIds.WIFI_TRANSFER -> "home_tool_wifi"
    BuiltInPluginIds.LAN_CLIENT -> "home_tool_lan"
    BuiltInPluginIds.APP_MANAGER -> "home_tool_apps"
    BuiltInPluginIds.SAFE_VAULT -> "home_tool_vault"
    BuiltInPluginIds.WEB_SERVER -> "home_tool_web_server"
    else -> "home_tool_$pluginId"
}

@Composable
private fun PowerToolChipCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val surfaces = LocalNexoSurfaces.current
    Surface(
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else surfaces.panelElevated,
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary else surfaces.subtleBorder.copy(alpha = 0.8f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CompactIndexBanner(
    progress: IndexProgress,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRescan: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    var dismissedCompleted by rememberSaveable { mutableStateOf(false) }

    if (progress.isScanning && !progress.isPaused) {
        dismissedCompleted = false
    }

    if (progress.isComplete && !progress.isScanning && !progress.isPaused && dismissedCompleted) {
        return
    }

    val statusText = when {
        progress.isPaused -> stringResource(R.string.index_paused, progress.indexedCount)
        progress.isScanning -> stringResource(R.string.index_scanning, progress.indexedCount)
        progress.isComplete && progress.indexedCount > 0L ->
            stringResource(R.string.index_completed_banner, progress.indexedCount)
        progress.indexedCount > 0L -> stringResource(R.string.index_ready, progress.indexedCount)
        else -> stringResource(R.string.index_not_started)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("index_status_card"),
        shape = MaterialTheme.shapes.medium,
        color = surfaces.panelElevated,
        border = BorderStroke(1.dp, surfaces.subtleBorder),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (progress.isScanning && !progress.isPaused) {
                    IconButton(onClick = onPause, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Rounded.Pause, contentDescription = stringResource(R.string.action_pause))
                    }
                } else if (progress.isPaused) {
                    IconButton(onClick = onResume, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_resume))
                    }
                } else {
                    IconButton(
                        onClick = onRescan,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("index_rescan_button"),
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_rescan),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (progress.isComplete) {
                        IconButton(
                            onClick = { dismissedCompleted = true },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            if (progress.isScanning && !progress.isPaused) {
                if (progress.currentPath.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = progress.currentPath,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = surfaces.subtleBorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                )
            }
        }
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
