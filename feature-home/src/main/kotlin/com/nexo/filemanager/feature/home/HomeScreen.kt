package com.nexo.filemanager.feature.home

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.ShizukuAccessStatus
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.StorageSourceType
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.FeatureDiscoveryCoachmark
import com.nexo.filemanager.designsystem.components.FileRowUiModel
import com.nexo.filemanager.designsystem.components.NexoFileBadgeIcon
import com.nexo.filemanager.designsystem.components.NexoFileRow
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.NexoTheme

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
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    modifier: Modifier = Modifier,
) {
    val spacing = LocalNexoSpacing.current

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.home_title),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                actions = {
                    IconButton(
                        onClick = onAddSafFolder,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_add_saf_button"),
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = stringResource(R.string.home_add_saf))
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_settings_button"),
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.action_settings))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            if (!state.hasStoragePermission) {
                item(key = "permission_banner", contentType = "banner") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.md),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Column(modifier = Modifier.padding(spacing.md)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null)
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
                item(key = "update_banner", contentType = "banner") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.md)
                            .clickable(onClick = onOpenUpdates)
                            .testTag("home_update_banner"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    ) {
                        Row(
                            modifier = Modifier.padding(spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = state.updateBannerText,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (state.showDiscoveryCoachmark) {
                item(key = "home_coachmark", contentType = "coachmark") {
                    FeatureDiscoveryCoachmark(
                        visible = true,
                        title = stringResource(R.string.coach_home_title),
                        description = stringResource(R.string.coach_home_desc),
                        dismissLabel = stringResource(R.string.action_got_it),
                        onDismiss = onDismissCoachmark,
                    )
                }
            }

            // Storage Volumes
            item(key = "volumes_header", contentType = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.md, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.home_storage_sources),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (state.shizukuStatus.status != ShizukuAccessStatus.NOT_INSTALLED) {
                        AssistChip(
                            onClick = onRequestShizuku,
                            label = {
                                Text(
                                    if (state.shizukuStatus.isActive) {
                                        stringResource(R.string.home_shizuku_active)
                                    } else {
                                        stringResource(R.string.home_shizuku_setup)
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (state.shizukuStatus.isActive) {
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
            }

            item(key = "volumes_row", contentType = "volumes") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    items(state.volumes, key = { it.id }) { vol ->
                        StorageVolumeCard(volume = vol, onClick = { onOpenVolume(vol) })
                    }
                }
            }

            // Index Status Card
            item(key = "index_status_card", contentType = "index_card") {
                IndexStatusCard(
                    progress = state.indexProgress,
                    onPause = onPauseIndex,
                    onResume = onResumeIndex,
                    onRescan = onRescanIndex,
                    modifier = Modifier.padding(horizontal = spacing.md),
                )
            }

            // Category Shortcuts
            item(key = "categories_header", contentType = "header") {
                Text(
                    text = stringResource(R.string.home_categories),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp),
                )
            }

            item(key = "categories_grid", contentType = "categories") {
                val categories = listOf(
                    FileCategory.DOWNLOADS to stringResource(R.string.cat_downloads),
                    FileCategory.IMAGES to stringResource(R.string.cat_images),
                    FileCategory.VIDEOS to stringResource(R.string.cat_videos),
                    FileCategory.AUDIO to stringResource(R.string.cat_audio),
                    FileCategory.DOCUMENTS to stringResource(R.string.cat_documents),
                    FileCategory.ARCHIVES to stringResource(R.string.cat_archives),
                    FileCategory.APK to stringResource(R.string.cat_apk),
                )
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categories.forEach { (cat, label) ->
                        FilterChip(
                            selected = false,
                            onClick = { onOpenCategory(cat) },
                            label = { Text(label) },
                            leadingIcon = {
                                NexoFileBadgeIcon(category = cat, contentDescription = null, boxSize = 24.dp)
                            },
                            modifier = Modifier.testTag("cat_chip_${cat.name}"),
                        )
                    }
                }
            }

            // Pinned Folders
            if (state.pinnedFolders.isNotEmpty()) {
                item(key = "pinned_header", contentType = "header") {
                    Text(
                        text = stringResource(R.string.home_pinned),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp),
                    )
                }
                item(key = "pinned_row", contentType = "pinned") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = spacing.md),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.pinnedFolders, key = { it.first }) { (path, label) ->
                            AssistChip(
                                onClick = { onOpenPath(path) },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                            )
                        }
                    }
                }
            }

            // Frequent Files
            if (state.frequentFiles.isNotEmpty()) {
                item(key = "frequent_header", contentType = "header") {
                    Text(
                        text = stringResource(R.string.home_frequent),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp),
                    )
                }
                items(state.frequentFiles.take(5), key = { "freq_${it.path}" }, contentType = { "file_row" }) { entry ->
                    NexoFileRow(
                        model = FileRowUiModel(entry = entry),
                        onClick = { onOpenFile(entry) },
                        onLongClick = {},
                        onMoreClick = { onOpenPath(entry.parentPath) },
                        modifier = Modifier.padding(horizontal = spacing.xs),
                    )
                }
            }

            // Recent Files
            if (state.recentFiles.isNotEmpty()) {
                item(key = "recent_header", contentType = "header") {
                    Text(
                        text = stringResource(R.string.home_recent),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp),
                    )
                }
                items(state.recentFiles.take(10), key = { "rec_${it.path}" }, contentType = { "file_row" }) { entry ->
                    NexoFileRow(
                        model = FileRowUiModel(entry = entry),
                        onClick = { onOpenFile(entry) },
                        onLongClick = {},
                        onMoreClick = { onOpenPath(entry.parentPath) },
                        modifier = Modifier.padding(horizontal = spacing.xs),
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageVolumeCard(
    volume: StorageVolumeInfo,
    onClick: () -> Unit,
) {
    val icon = when (volume.type) {
        StorageSourceType.INTERNAL -> Icons.Rounded.Smartphone
        StorageSourceType.SD_CARD -> Icons.Rounded.SdStorage
        StorageSourceType.USB_OTG -> Icons.Rounded.Usb
        StorageSourceType.SAF -> Icons.Rounded.Folder
    }
    Card(
        modifier = Modifier
            .width(220.dp)
            .clickable(onClick = onClick)
            .testTag("volume_card_${volume.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = volume.label, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = volume.label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { volume.usageFraction },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (volume.totalBytes > 0L) {
                    "${ByteSizeFormatter.format(volume.usedBytes)} / ${ByteSizeFormatter.format(volume.totalBytes)}"
                } else {
                    volume.rootPath
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun IndexStatusCard(
    progress: IndexProgress,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusText = when {
        progress.isPaused -> stringResource(R.string.index_paused, progress.indexedCount)
        progress.isScanning -> stringResource(R.string.index_scanning, progress.indexedCount)
        progress.indexedCount > 0L -> stringResource(R.string.index_ready, progress.indexedCount)
        else -> stringResource(R.string.index_not_started)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("index_status_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_index_status),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (progress.isScanning && !progress.isPaused) {
                        OutlinedButton(
                            onClick = onPause,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_pause))
                        }
                    } else if (progress.isPaused) {
                        Button(
                            onClick = onResume,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_resume))
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRescan,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("index_rescan_button"),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_rescan))
                        }
                    }
                }
            }
            if (progress.isScanning && !progress.isPaused) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (progress.currentPath.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = progress.currentPath,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Preview(name = "Home Light", showBackground = true)
@Preview(name = "Home Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun HomeScreenPreview() {
    NexoTheme(dynamicColor = false) {
        HomeScreen(
            state = HomeUiState(
                volumes = listOf(
                    StorageVolumeInfo(
                        id = "internal",
                        label = "Internal Storage",
                        rootPath = "/storage/emulated/0",
                        type = StorageSourceType.INTERNAL,
                        totalBytes = 128_000_000_000L,
                        availableBytes = 46_000_000_000L,
                    )
                ),
                indexProgress = IndexProgress(indexedCount = 248_910L, isComplete = true),
                pinnedFolders = listOf("/storage/emulated/0/Download" to "Download"),
                showDiscoveryCoachmark = true,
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
