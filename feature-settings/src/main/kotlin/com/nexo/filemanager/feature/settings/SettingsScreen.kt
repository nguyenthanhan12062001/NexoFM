package com.nexo.filemanager.feature.settings

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.ShizukuAccessStatus
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import java.io.File

data class AppLanguageOption(val tag: String, val displayName: String)

val SUPPORTED_LANGUAGES = listOf(
    AppLanguageOption("", "System Default"),
    AppLanguageOption("vi", "Tiếng Việt"),
    AppLanguageOption("en", "English"),
    AppLanguageOption("in", "Bahasa Indonesia"),
    AppLanguageOption("es", "Español"),
    AppLanguageOption("fr", "Français"),
    AppLanguageOption("de", "Deutsch"),
    AppLanguageOption("ja", "日本語"),
    AppLanguageOption("ko", "한국어"),
    AppLanguageOption("zh-CN", "简体中文"),
    AppLanguageOption("pt-BR", "Português (Brasil)"),
)

@Immutable
data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val selectedLanguageTag: String = "",
    val verifyAfterCopy: Boolean = false,
    val boostFrequentSearch: Boolean = true,
    val saveSearchHistory: Boolean = true,
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    val updateStatus: UpdateStatus = UpdateStatus.Idle,
    val appVersionName: String = "1.0.0",
    val appVersionCode: Int = 10000,
    val trashEntries: List<TrashEntry> = emptyList(),
    val trashRetentionDays: Int = 14,
    val shizukuStatus: ShizukuStatusSnapshot = ShizukuStatusSnapshot(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onChangeLanguage: (String) -> Unit,
    onToggleVerifyCopy: (Boolean) -> Unit,
    onToggleBoostFrequent: (Boolean) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onRebuildIndex: () -> Unit,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (UpdateStatus.UpdateAvailable) -> Unit,
    onInstallUpdate: (File) -> Unit,
    onRestoreTrashEntry: (TrashEntry) -> Unit,
    onDeleteTrashForever: (TrashEntry) -> Unit,
    onReplayOnboarding: () -> Unit,
    onWipeAllData: () -> Unit,
    onRequestShizukuPermission: () -> Unit = {},
    onOpenShizukuApp: () -> Unit = {},
    onToggleUseShizuku: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showTrashSheet by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "section_appearance") {
                Text(stringResource(R.string.settings_appearance), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.themeMode == mode,
                            onClick = { onChangeThemeMode(mode) },
                            label = { Text(mode.name) },
                        )
                    }
                }
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_dynamic_color)) },
                    trailingContent = {
                        Switch(checked = state.dynamicColor, onCheckedChange = onToggleDynamicColor)
                    },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_language)) },
                    supportingContent = {
                        val currentLang = SUPPORTED_LANGUAGES.firstOrNull { it.tag == state.selectedLanguageTag }?.displayName
                            ?: state.selectedLanguageTag
                        Text(currentLang)
                    },
                    modifier = Modifier
                        .clickable { showLanguageDialog = true }
                        .testTag("settings_language_item"),
                )
            }

            item(key = "divider_1") { HorizontalDivider() }

            item(key = "section_updates") {
                Text(stringResource(R.string.settings_updates), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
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
                Spacer(Modifier.height(8.dp))
                UpdateStatusCard(
                    status = state.updateStatus,
                    onCheck = onCheckUpdates,
                    onDownload = onDownloadUpdate,
                    onInstall = onInstallUpdate,
                )
            }

            item(key = "divider_2") { HorizontalDivider() }

            item(key = "section_shizuku") {
                ShizukuSettingsSection(
                    shizuku = state.shizukuStatus,
                    onRequestPermission = onRequestShizukuPermission,
                    onOpenShizukuApp = onOpenShizukuApp,
                    onToggleUseShizuku = onToggleUseShizuku,
                )
            }

            item(key = "divider_shizuku") { HorizontalDivider() }

            item(key = "section_perf") {
                Text(stringResource(R.string.settings_indexing), style = MaterialTheme.typography.titleMedium)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_verify_copy)) },
                    trailingContent = { Switch(checked = state.verifyAfterCopy, onCheckedChange = onToggleVerifyCopy) },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_boost_frequent)) },
                    trailingContent = { Switch(checked = state.boostFrequentSearch, onCheckedChange = onToggleBoostFrequent) },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_search_history)) },
                    trailingContent = { Switch(checked = state.saveSearchHistory, onCheckedChange = onToggleSaveHistory) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onClearCache, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_clear_cache))
                    }
                    Button(onClick = onRebuildIndex, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_rebuild_index))
                    }
                }
            }

            item(key = "divider_3") { HorizontalDivider() }

            item(key = "section_trash_and_data") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_open_trash)) },
                    supportingContent = { Text("${state.trashEntries.size} items · Auto-clean ${state.trashRetentionDays}d") },
                    leadingContent = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                    modifier = Modifier
                        .clickable { showTrashSheet = true }
                        .testTag("settings_open_trash"),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_replay_onboarding)) },
                    modifier = Modifier.clickable(onClick = onReplayOnboarding),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_about)) },
                    supportingContent = {
                        Text("Nexo File v${state.appVersionName} (${state.appVersionCode}) · Apache-2.0 / GitHub")
                    },
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showWipeConfirm = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wipe_all_data_button"),
                ) {
                    Text(stringResource(R.string.settings_wipe_data))
                }
            }
        }
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(SUPPORTED_LANGUAGES, key = { it.tag }) { lang ->
                        ListItem(
                            headlineContent = { Text(lang.displayName) },
                            modifier = Modifier.clickable {
                                onChangeLanguage(lang.tag)
                                showLanguageDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }

    if (showTrashSheet) {
        ModalBottomSheet(onDismissRequest = { showTrashSheet = false }) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.settings_trash), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                if (state.trashEntries.isEmpty()) {
                    Text("Trash is empty.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(modifier = Modifier.height(300.dp)) {
                        items(state.trashEntries, key = { it.id }) { item ->
                            ListItem(
                                headlineContent = { Text(item.name) },
                                supportingContent = { Text("${ByteSizeFormatter.format(item.sizeBytes)} · ${item.originalPath}") },
                                trailingContent = {
                                    Row {
                                        IconButton(onClick = { onRestoreTrashEntry(item) }) {
                                            Icon(Icons.Rounded.Restore, contentDescription = "Restore")
                                        }
                                        IconButton(onClick = { onDeleteTrashForever(item) }) {
                                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete forever")
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text(stringResource(R.string.settings_wipe_data)) },
            text = { Text("This permanently deletes the local index, search history, preferences, and trash items.") },
            confirmButton = {
                Button(
                    onClick = {
                        onWipeAllData()
                        showWipeConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun UpdateStatusCard(
    status: UpdateStatus,
    onCheck: () -> Unit,
    onDownload: (UpdateStatus.UpdateAvailable) -> Unit,
    onInstall: (File) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("update_status_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            when (status) {
                is UpdateStatus.Idle -> {
                    Button(
                        onClick = onCheck,
                        modifier = Modifier.testTag("check_updates_button"),
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_check_updates))
                    }
                }
                is UpdateStatus.Checking -> {
                    Text("Checking GitHub releases…", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                is UpdateStatus.UpToDate -> {
                    Text("Up to date (${status.currentVersionName} · ${status.channel.name})", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onCheck) {
                        Text(stringResource(R.string.settings_check_updates))
                    }
                }
                is UpdateStatus.UpdateAvailable -> {
                    Text(
                        text = "${status.release.versionName} (${status.channel.name})",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (status.notes.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(status.notes, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { onDownload(status) }) {
                        Text(stringResource(R.string.settings_download_update))
                    }
                }
                is UpdateStatus.Downloading -> {
                    Text(
                        text = "Downloading ${status.release.apkName}…",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { status.progress }, modifier = Modifier.fillMaxWidth())
                }
                is UpdateStatus.ReadyToInstall -> {
                    Text(
                        text = "Verified SHA-256: ${status.verifiedSha256.take(16)}…",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { onInstall(File(status.localApkPath)) }) {
                        Text(stringResource(R.string.settings_install_update))
                    }
                }
                is UpdateStatus.Error -> {
                    Text(status.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onCheck) {
                        Text(stringResource(R.string.action_retry))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShizukuSettingsSection(
    shizuku: ShizukuStatusSnapshot,
    onRequestPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onToggleUseShizuku: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.settings_shizuku_section),
            style = MaterialTheme.typography.titleMedium,
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_shizuku_card"),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ),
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
            }
        }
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

@Preview(name = "Settings Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    NexoTheme(dynamicColor = false) {
        SettingsScreen(
            state = SettingsUiState(),
            onBack = {},
            onChangeThemeMode = {},
            onToggleDynamicColor = {},
            onChangeLanguage = {},
            onToggleVerifyCopy = {},
            onToggleBoostFrequent = {},
            onToggleSaveHistory = {},
            onClearCache = {},
            onRebuildIndex = {},
            onChangeUpdateChannel = {},
            onCheckUpdates = {},
            onDownloadUpdate = {},
            onInstallUpdate = {},
            onRestoreTrashEntry = {},
            onDeleteTrashForever = {},
            onReplayOnboarding = {},
            onWipeAllData = {},
        )
    }
}
