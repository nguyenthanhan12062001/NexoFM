package com.nexo.filemanager.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.ShizukuAccessStatus
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.ThemeMode
import java.io.File

@Composable
internal fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        NexoWorkspacePanel {
            content()
        }
    }
}

@Composable
internal fun SettingsRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
internal fun AppearanceDetailPage(
    state: SettingsUiState,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onOpenLanguageDialog: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_theme_mode)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.themeMode == mode,
                                onClick = { onChangeThemeMode(mode) },
                                label = { Text(mode.name) },
                            )
                        }
                    }
                }
            }
        }
        item {
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_dynamic_color)) },
                    trailingContent = {
                        Switch(checked = state.dynamicColor, onCheckedChange = onToggleDynamicColor)
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_language)) },
                    supportingContent = {
                        val currentLang = SUPPORTED_LANGUAGES.firstOrNull { it.tag == state.selectedLanguageTag }?.displayName
                            ?: state.selectedLanguageTag
                        Text(currentLang)
                    },
                    modifier = Modifier
                        .clickable(onClick = onOpenLanguageDialog)
                        .testTag("settings_language_item"),
                )
            }
        }
    }
}

@Composable
internal fun IndexingDetailPage(
    state: SettingsUiState,
    onToggleVerifyCopy: (Boolean) -> Unit,
    onToggleBoostFrequent: (Boolean) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onRebuildIndex: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            NexoWorkspacePanel {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (state.indexProgress.isScanning) {
                            stringResource(R.string.index_scanning, state.indexProgress.indexedCount)
                        } else {
                            stringResource(R.string.index_ready, state.indexProgress.indexedCount)
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onClearCache, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_clear_cache))
                        }
                        Button(onClick = onRebuildIndex, modifier = Modifier.weight(1f)) {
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

@Composable
internal fun AccessDetailPage(
    state: SettingsUiState,
    onGrantStoragePermission: () -> Unit,
    onAddSafFolder: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onToggleUseShizuku: (Boolean) -> Unit,
    onReplayOnboarding: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_storage_permission)) },
                    supportingContent = {
                        Text(
                            if (state.hasStoragePermission) stringResource(R.string.settings_storage_granted)
                            else stringResource(R.string.settings_storage_missing)
                        )
                    },
                    leadingContent = { Icon(Icons.Rounded.FolderShared, contentDescription = null) },
                    trailingContent = {
                        if (!state.hasStoragePermission) {
                            OutlinedButton(onClick = onGrantStoragePermission) {
                                Text(stringResource(R.string.home_grant_permission))
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.home_add_saf)) },
                    leadingContent = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onAddSafFolder),
                )
            }
        }
        item {
            ShizukuSettingsCard(
                shizuku = state.shizukuStatus,
                onRequestPermission = onRequestShizukuPermission,
                onOpenShizukuApp = onOpenShizukuApp,
                onToggleUseShizuku = onToggleUseShizuku,
            )
        }
        item {
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_replay_onboarding)) },
                    modifier = Modifier.clickable(onClick = onReplayOnboarding),
                )
            }
        }
    }
}

@Composable
internal fun UpdatesDetailPage(
    state: SettingsUiState,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (UpdateStatus.UpdateAvailable) -> Unit,
    onInstallUpdate: (File) -> Unit,
    onClearUpdateCache: () -> Unit = {},
    onOpenReleaseUrl: (String) -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            NexoWorkspacePanel(elevated = true) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NexoBrandMark(size = 24.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${stringResource(R.string.app_name)} v${state.appVersionName}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Build ${state.appVersionCode} · ${state.updateChannel.name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UpdateChannel.entries.forEach { ch ->
                            FilterChip(
                                selected = state.updateChannel == ch,
                                onClick = { onChangeUpdateChannel(ch) },
                                label = { Text(ch.name) },
                                modifier = Modifier.testTag("channel_chip_${ch.name}"),
                            )
                        }
                    }
                }
            }
        }
        item {
            UpdateStatusCard(
                status = state.updateStatus,
                onCheck = onCheckUpdates,
                onDownload = onDownloadUpdate,
                onInstall = onInstallUpdate,
                onClearCache = onClearUpdateCache,
                onOpenReleaseUrl = onOpenReleaseUrl,
            )
        }
    }
}

@Composable
internal fun TrashDetailPage(
    entries: List<TrashEntry>,
    onRestore: (TrashEntry) -> Unit,
    onDeleteForever: (TrashEntry) -> Unit,
) {
    if (entries.isEmpty()) {
        NexoEmptyOrErrorState(
            title = stringResource(R.string.settings_trash),
            subtitle = "Trash is empty.",
            icon = Icons.Rounded.DeleteOutline,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(entries, key = { it.id }) { item ->
                NexoWorkspacePanel {
                    ListItem(
                        headlineContent = { Text(item.name) },
                        supportingContent = { Text("${ByteSizeFormatter.format(item.sizeBytes)} · ${item.originalPath}") },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { onRestore(item) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                    Icon(Icons.Rounded.Restore, contentDescription = "Restore")
                                }
                                IconButton(onClick = { onDeleteForever(item) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                    Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete forever", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun AboutDetailPage(
    state: SettingsUiState,
    onWipeConfirmRequest: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            NexoWorkspacePanel(elevated = true) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NexoBrandMark(size = 34.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "v${state.appVersionName} (${state.appVersionCode})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_app_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_author_label)) },
                    supportingContent = { Text(stringResource(R.string.settings_author_name), fontWeight = FontWeight.SemiBold) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_version_label)) },
                    supportingContent = { Text("${state.appVersionName} (${state.appVersionCode})") },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_license_label)) },
                    supportingContent = { Text("Apache-2.0 · github.com/nguyenthanhan12062001/NexoFM") },
                )
            }
        }
        item {
            OutlinedButton(
                onClick = onWipeConfirmRequest,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("wipe_all_data_button"),
            ) {
                Text(stringResource(R.string.settings_wipe_data))
            }
        }
    }
}

@Composable
internal fun UpdateStatusCard(
    status: UpdateStatus,
    onCheck: () -> Unit,
    onDownload: (UpdateStatus.UpdateAvailable) -> Unit,
    onInstall: (File) -> Unit,
    onClearCache: () -> Unit = {},
    onOpenReleaseUrl: (String) -> Unit = {},
) {
    NexoWorkspacePanel(
        accentBorder = status is UpdateStatus.UpdateAvailable || status is UpdateStatus.ReadyToInstall,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("update_status_card"),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (status) {
                is UpdateStatus.Idle -> {
                    Text(
                        text = "GitHub Releases auto-updater checks APK availability & SHA-256 before downloading.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onCheck,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("check_updates_button"),
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_check_updates))
                    }
                }
                is UpdateStatus.Checking -> {
                    Text("Checking GitHub releases…", style = MaterialTheme.typography.titleSmall)
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                is UpdateStatus.UpToDate -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Up to date (${status.currentVersionName} · ${status.channel.name})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    OutlinedButton(
                        onClick = onCheck,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Text(stringResource(R.string.settings_check_updates))
                    }
                }
                is UpdateStatus.UpdateAvailable -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "v${status.release.versionName} (${status.channel.name})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        if (status.expectedSizeBytes > 0L) {
                            Text(
                                text = ByteSizeFormatter.format(status.expectedSizeBytes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (status.isMandatory) {
                        Text(
                            text = "Recommended update for compatibility",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (status.notes.isNotBlank()) {
                        Text(
                            text = status.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onDownload(status) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_download_update))
                        }
                        if (status.releaseUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = { onOpenReleaseUrl(status.releaseUrl) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Release page")
                            }
                        }
                    }
                }
                is UpdateStatus.Downloading -> {
                    val pctText = if (status.totalBytes > 0L) "${(status.progress * 100).toInt()}%" else "…"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Downloading ${status.release.versionName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = pctText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (status.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { status.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "${ByteSizeFormatter.format(status.downloadedBytes)} / ${ByteSizeFormatter.format(status.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = ByteSizeFormatter.format(status.downloadedBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                is UpdateStatus.ReadyToInstall -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Ready to install v${status.release.versionName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val sizeLabel = if (status.fileSizeBytes > 0L) "${ByteSizeFormatter.format(status.fileSizeBytes)} · " else ""
                            Text(
                                text = "${sizeLabel}SHA-256: ${status.verifiedSha256.take(16)}…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onInstall(File(status.localApkPath)) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.InstallMobile, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_install_update))
                        }
                        OutlinedButton(
                            onClick = onClearCache,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }
                is UpdateStatus.Error -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = status.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onCheck,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Text(stringResource(R.string.action_retry))
                        }
                        if (status.fallbackUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = { onOpenReleaseUrl(status.fallbackUrl) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("GitHub Releases")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ShizukuSettingsCard(
    shizuku: ShizukuStatusSnapshot,
    onRequestPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onToggleUseShizuku: (Boolean) -> Unit,
) {
    NexoWorkspacePanel(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_shizuku_card"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = if (shizuku.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when (shizuku.status) {
                        ShizukuAccessStatus.READY -> stringResource(
                            R.string.settings_shizuku_status_ready,
                            shizuku.privilegeLabel,
                            shizuku.shizukuVersion,
                        )
                        ShizukuAccessStatus.PERMISSION_REQUIRED ->
                            stringResource(R.string.settings_shizuku_status_perm_needed)
                        ShizukuAccessStatus.PERMISSION_DENIED_PERMANENTLY ->
                            stringResource(R.string.settings_shizuku_status_perm_denied)
                        ShizukuAccessStatus.SERVICE_NOT_RUNNING ->
                            stringResource(R.string.settings_shizuku_status_not_running)
                        ShizukuAccessStatus.NOT_INSTALLED ->
                            stringResource(R.string.settings_shizuku_status_not_installed)
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.settings_shizuku_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            when (shizuku.status) {
                ShizukuAccessStatus.PERMISSION_REQUIRED -> {
                    Button(
                        onClick = onRequestPermission,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shizuku_request_button"),
                    ) {
                        Text(stringResource(R.string.settings_shizuku_request))
                    }
                }
                ShizukuAccessStatus.PERMISSION_DENIED_PERMANENTLY,
                ShizukuAccessStatus.SERVICE_NOT_RUNNING -> {
                    OutlinedButton(
                        onClick = onOpenShizukuApp,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shizuku_open_app_button"),
                    ) {
                        Text(stringResource(R.string.settings_shizuku_open_app))
                    }
                }
                ShizukuAccessStatus.NOT_INSTALLED -> {
                    OutlinedButton(
                        onClick = onOpenShizukuApp,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shizuku_open_app_button"),
                    ) {
                        Text(stringResource(R.string.settings_shizuku_get_app))
                    }
                }
                ShizukuAccessStatus.READY -> Unit
            }
            Spacer(Modifier.height(6.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_shizuku_use_toggle)) },
                trailingContent = {
                    Switch(
                        checked = shizuku.useShizuku,
                        enabled = shizuku.isGranted,
                        onCheckedChange = onToggleUseShizuku,
                        modifier = Modifier.testTag("shizuku_use_switch"),
                    )
                },
            )
        }
    }
}
