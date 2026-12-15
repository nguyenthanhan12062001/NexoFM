package com.nexo.filemanager.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.model.NexoStorageCategory
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CompressionDetailPage(
    state: SettingsUiState,
    onSetOpenFilesDirectlyFromArchive: (Boolean) -> Unit,
    onSetSevenZipCompressionLevel: (Int) -> Unit,
    onSetZipCompressionLevel: (Int) -> Unit,
    onSetForceAllCompressionLevels: (Boolean) -> Unit,
    onSetDefaultCharacterEncoding: (String) -> Unit,
    onSetCompressionParallelism: (Int) -> Unit,
    onSetSevenZipMethod: (String) -> Unit,
    onSetSolidCompression: (Boolean) -> Unit,
    onSetCombinePipelineOperations: (Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_general_archive)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_open_files_directly)) },
                    trailingContent = { Switch(checked = state.openFilesDirectlyFromArchive, onCheckedChange = onSetOpenFilesDirectlyFromArchive) },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_comp_levels)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_zip_level, state.zipCompressionLevel)) },
                    supportingContent = {
                        Slider(
                            value = state.zipCompressionLevel.toFloat(),
                            onValueChange = { onSetZipCompressionLevel(it.toInt()) },
                            valueRange = 0f..9f,
                            steps = 8,
                        )
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_7z_level, state.sevenZipCompressionLevel)) },
                    supportingContent = {
                        Slider(
                            value = state.sevenZipCompressionLevel.toFloat(),
                            onValueChange = { onSetSevenZipCompressionLevel(it.toInt()) },
                            valueRange = 0f..9f,
                            steps = 8,
                        )
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_force_all_levels)) },
                    trailingContent = { Switch(checked = state.forceAllCompressionLevels, onCheckedChange = onSetForceAllCompressionLevels) },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_perf_encoding)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_default_encoding)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("UTF-8", "GBK").forEach { enc ->
                                FilterChip(
                                    selected = state.defaultCharacterEncoding == enc,
                                    onClick = { onSetDefaultCharacterEncoding(enc) },
                                    label = { Text(enc) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_parallelism, state.compressionParallelism)) },
                    supportingContent = {
                        Slider(
                            value = state.compressionParallelism.toFloat(),
                            onValueChange = { onSetCompressionParallelism(it.toInt()) },
                            valueRange = 1f..8f,
                            steps = 6,
                        )
                    },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_7z_advanced)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_comp_method)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("LZMA2", "LZMA").forEach { method ->
                                FilterChip(
                                    selected = state.sevenZipMethod == method,
                                    onClick = { onSetSevenZipMethod(method) },
                                    label = { Text(method) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_solid_comp)) },
                    trailingContent = { Switch(checked = state.solidCompression, onCheckedChange = onSetSolidCompression) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_combine_pipeline)) },
                    trailingContent = { Switch(checked = state.combinePipelineOperations, onCheckedChange = onSetCombinePipelineOperations) },
                )
            }
        }
    }
}

@Composable
internal fun IndexingDetailPage(
    state: SettingsUiState,
    indexProgressFlow: StateFlow<IndexProgress>? = null,
    onToggleVerifyCopy: (Boolean) -> Unit,
    onToggleBoostFrequent: (Boolean) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onRebuildIndex: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            val progress = if (indexProgressFlow != null) {
                indexProgressFlow.collectAsStateWithLifecycle().value
            } else {
                state.indexProgress
            }
            NexoWorkspacePanel {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (progress.isScanning) {
                            stringResource(R.string.index_scanning, progress.indexedCount)
                        } else {
                            stringResource(R.string.index_ready, progress.indexedCount)
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (progress.isScanning) {
                        if (progress.currentPath.isNotBlank()) {
                            Text(
                                text = progress.currentPath,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onClearCache, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_clear_cache))
                        }
                        Button(
                            onClick = onRebuildIndex,
                            enabled = !progress.isScanning,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_rebuild_index_button"),
                        ) {
                            Text(stringResource(R.string.settings_rebuild_index))
                        }
                    }
                }
            }
        }
        item {
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_verify_copy)) },
                    trailingContent = { Switch(checked = state.verifyAfterCopy, onCheckedChange = onToggleVerifyCopy) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_boost_frequent)) },
                    trailingContent = { Switch(checked = state.boostFrequentSearch, onCheckedChange = onToggleBoostFrequent) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_search_history)) },
                    trailingContent = { Switch(checked = state.saveSearchHistory, onCheckedChange = onToggleSaveHistory) },
                )
            }
        }
    }
}

private data class NexoStorageCategoryRow(
    val category: NexoStorageCategory,
    val titleRes: Int,
    val descRes: Int,
    val icon: ImageVector,
    val tint: Color,
    val bytes: Long,
    val actionLabelRes: Int,
    val testTag: String,
)

@Composable
internal fun NexoStorageDetailPage(
    breakdown: NexoStorageBreakdown,
    onRefresh: () -> Unit,
    onClearCategory: (NexoStorageCategory) -> Unit,
    onClearAllCaches: () -> Unit,
) {
    LaunchedEffect(Unit) {
        onRefresh()
    }
    val palette = LocalNexoCategories.current
    val surfaces = LocalNexoSurfaces.current
    val progress = if (breakdown.sharedBudgetLimitBytes > 0L) {
        (breakdown.sharedRegenerableBytes.toFloat() / breakdown.sharedBudgetLimitBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val rows = listOf(
        NexoStorageCategoryRow(
            category = NexoStorageCategory.IMAGE_THUMBNAIL_CACHE,
            titleRes = R.string.nexo_storage_cat_thumbnails,
            descRes = R.string.nexo_storage_cat_thumbnails_desc,
            icon = Icons.Rounded.Image,
            tint = palette.imageTint,
            bytes = breakdown.imageThumbnailBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_thumbnails",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.ARCHIVE_PREVIEW_CACHE,
            titleRes = R.string.nexo_storage_cat_archive,
            descRes = R.string.nexo_storage_cat_archive_desc,
            icon = Icons.Rounded.Archive,
            tint = palette.archiveTint,
            bytes = breakdown.archivePreviewBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_archive",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.INTENT_STAGING_CACHE,
            titleRes = R.string.nexo_storage_cat_intent,
            descRes = R.string.nexo_storage_cat_intent_desc,
            icon = Icons.Rounded.Share,
            tint = palette.docTint,
            bytes = breakdown.intentStagingBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_intent",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.WEB_SERVER_TEMP_AND_SESSIONS,
            titleRes = R.string.nexo_storage_cat_webserver,
            descRes = R.string.nexo_storage_cat_webserver_desc,
            icon = Icons.Rounded.Dns,
            tint = palette.codeTint,
            bytes = breakdown.webServerBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_webserver",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.UPDATE_APKS,
            titleRes = R.string.nexo_storage_cat_updates,
            descRes = R.string.nexo_storage_cat_updates_desc,
            icon = Icons.Rounded.InstallMobile,
            tint = palette.apkTint,
            bytes = breakdown.updateApkBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_updates",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.INDEX_DATABASE,
            titleRes = R.string.nexo_storage_cat_index_db,
            descRes = R.string.nexo_storage_cat_index_db_desc,
            icon = Icons.Rounded.Storage,
            tint = MaterialTheme.colorScheme.primary,
            bytes = breakdown.indexDbBytes,
            actionLabelRes = R.string.nexo_storage_action_compact,
            testTag = "compact_storage_index_db",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.INTERNAL_APP_TRASH,
            titleRes = R.string.nexo_storage_cat_internal_trash,
            descRes = R.string.nexo_storage_cat_internal_trash_desc,
            icon = Icons.Rounded.DeleteOutline,
            tint = palette.audioTint,
            bytes = breakdown.internalTrashBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_internal_trash",
        ),
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("nexo_storage_page"),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "nexo_storage_summary") {
            NexoWorkspacePanel {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.nexo_storage_budget_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(
                                    R.string.nexo_storage_budget_usage,
                                    ByteSizeFormatter.format(breakdown.sharedRegenerableBytes),
                                    ByteSizeFormatter.format(breakdown.sharedBudgetLimitBytes),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("nexo_storage_refresh_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.nexo_storage_action_refresh),
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = surfaces.subtleBorder,
                    )

                    Text(
                        text = stringResource(
                            R.string.nexo_storage_total_managed,
                            ByteSizeFormatter.format(breakdown.totalManagedBytes),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Button(
                        onClick = onClearAllCaches,
                        enabled = !breakdown.isLoading && breakdown.sharedRegenerableBytes > 0L,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("nexo_storage_clear_all_btn"),
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.nexo_storage_clear_all_caches))
                    }
                }
            }
        }

        item(key = "nexo_storage_categories") {
            NexoWorkspacePanel {
                rows.forEachIndexed { idx, row ->
                    if (idx > 0) {
                        HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(row.tint.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = row.icon,
                                contentDescription = null,
                                tint = row.tint,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(row.titleRes),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Text(
                                    text = ByteSizeFormatter.format(row.bytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = stringResource(row.descRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { onClearCategory(row.category) },
                            enabled = !breakdown.isLoading && row.bytes > 0L,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag(row.testTag),
                        ) {
                            Text(stringResource(row.actionLabelRes), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
