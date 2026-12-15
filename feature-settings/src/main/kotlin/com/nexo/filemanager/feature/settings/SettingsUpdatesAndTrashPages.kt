package com.nexo.filemanager.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun UpdatesDetailPage(
    state: SettingsUiState,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (UpdateStatus.UpdateAvailable) -> Unit,
    onInstallUpdate: (File) -> Unit,
    onClearUpdateCache: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            NexoWorkspacePanel {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.settings_update_channel),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        UpdateChannel.entries.forEach { ch ->
                            FilterChip(
                                selected = state.updateChannel == ch,
                                onClick = { onChangeUpdateChannel(ch) },
                                label = { Text(updateChannelLabel(ch)) },
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(stringResource(R.string.settings_current_version_label), style = MaterialTheme.typography.bodyMedium)
                            Text("v${state.appVersionName} (${state.appVersionCode})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = onCheckUpdates, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_check_updates))
                        }
                    }
                }
            }
        }
        item {
            NexoWorkspacePanel {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.settings_update_status_label), style = MaterialTheme.typography.titleSmall)
                    when (val status = state.updateStatus) {
                        is UpdateStatus.Idle -> {
                            Text(stringResource(R.string.settings_update_idle_tip), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        is UpdateStatus.Checking -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LinearProgressIndicator(modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.settings_update_checking))
                            }
                        }
                        is UpdateStatus.UpToDate -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.settings_update_up_to_date, status.currentVersionName))
                            }
                        }
                        is UpdateStatus.UpdateAvailable -> {
                            val currentLang = LocalConfiguration.current.locales[0]?.language ?: Locale.getDefault().language
                            val releaseNote = status.release.releaseNotes[if (currentLang == "vi") "vi" else "en"]
                                ?: status.release.releaseNotes.values.firstOrNull()
                                ?: ""
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.settings_update_new_version, status.release.versionName), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                if (releaseNote.isNotBlank()) {
                                    Text(releaseNote, style = MaterialTheme.typography.bodySmall)
                                }
                                Button(
                                    onClick = { onDownloadUpdate(status) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.settings_update_download_action))
                                }
                            }
                        }
                        is UpdateStatus.Downloading -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(stringResource(R.string.settings_update_downloading, (status.progress * 100).toInt()))
                                LinearProgressIndicator(progress = { status.progress }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        is UpdateStatus.ReadyToInstall -> {
                            Button(
                                onClick = { onInstallUpdate(File(status.localApkPath)) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            ) {
                                Icon(Icons.Rounded.InstallMobile, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.settings_update_install_action, status.release.versionName))
                            }
                        }
                        is UpdateStatus.Error -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.settings_update_error, status.message), color = MaterialTheme.colorScheme.error)
                                }
                                if (status.fallbackUrl.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { onOpenReleaseUrl(status.fallbackUrl) },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.settings_update_github_btn))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrashDetailPage(
    entries: List<TrashEntry>,
    trashRetentionDays: Int = 14,
    onChangeRetentionDays: (Int) -> Unit = {},
    onRestore: (TrashEntry) -> Unit,
    onDeleteForever: (TrashEntry) -> Unit,
    onRestoreAll: () -> Unit = {},
    onClearAll: () -> Unit = {},
) {
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    val retentionOptions = listOf(
        7 to R.string.trash_retention_7d,
        14 to R.string.trash_retention_14d,
        30 to R.string.trash_retention_30d,
        -1 to R.string.trash_retention_never,
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "trash_retention_schedule") {
            NexoWorkspacePanel {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.trash_auto_cleanup_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.trash_auto_cleanup_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        retentionOptions.forEach { (days, labelRes) ->
                            FilterChip(
                                selected = trashRetentionDays == days,
                                onClick = { onChangeRetentionDays(days) },
                                label = { Text(stringResource(labelRes)) },
                                modifier = Modifier.testTag("trash_retention_$days"),
                            )
                        }
                    }
                }
            }
        }
        if (entries.isNotEmpty()) {
            item(key = "trash_batch_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onRestoreAll,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("trash_restore_all_button"),
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.trash_restore_all), maxLines = 1)
                    }
                    Button(
                        onClick = { showClearConfirmDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("trash_clear_all_button"),
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.trash_clear_all), maxLines = 1)
                    }
                }
            }
        }
        if (entries.isEmpty()) {
            item(key = "trash_empty") {
                NexoEmptyOrErrorState(
                    title = stringResource(R.string.trash_empty_title),
                    subtitle = stringResource(R.string.trash_empty_desc),
                    icon = Icons.Rounded.DeleteOutline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                )
            }
        } else {
            items(entries, key = { it.originalPath }) { entry ->
                NexoWorkspacePanel {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = File(entry.originalPath).name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(
                                    R.string.trash_item_meta,
                                    ByteSizeFormatter.format(entry.sizeBytes),
                                    DateFormat.getDateTimeInstance().format(Date(entry.deletedAtMillis)),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onRestore(entry) }) {
                            Icon(
                                Icons.Rounded.Restore,
                                contentDescription = stringResource(R.string.action_restore),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = { onDeleteForever(entry) }) {
                            Icon(
                                Icons.Rounded.DeleteForever,
                                contentDescription = stringResource(R.string.action_delete_forever),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text(stringResource(R.string.trash_clear_confirm_title)) },
            text = { Text(stringResource(R.string.trash_clear_confirm_msg, entries.size)) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearAll()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.trash_clear_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
