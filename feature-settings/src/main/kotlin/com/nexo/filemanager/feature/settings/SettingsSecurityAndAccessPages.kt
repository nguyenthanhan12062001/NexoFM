package com.nexo.filemanager.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.diagnostics.BenchmarkPreset
import com.nexo.filemanager.core.model.ShizukuAccessStatus
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.nativecore.NativeCore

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
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
                    headlineContent = { Text(stringResource(R.string.settings_storage_permission)) },
                    supportingContent = {
                        Text(
                            if (state.hasStoragePermission) {
                                stringResource(R.string.settings_storage_granted)
                            } else {
                                stringResource(R.string.settings_storage_missing)
                            }
                        )
                    },
                    trailingContent = {
                        if (!state.hasStoragePermission) {
                            Button(onClick = onGrantStoragePermission) {
                                Text(stringResource(R.string.action_grant))
                            }
                        } else {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_saf_folder)) },
                    supportingContent = { Text(stringResource(R.string.settings_saf_desc)) },
                    trailingContent = {
                        OutlinedButton(onClick = onAddSafFolder) {
                            Text(stringResource(R.string.action_add_folder))
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_replay_onboarding)) },
                    trailingContent = {
                        OutlinedButton(onClick = onReplayOnboarding) {
                            Text(stringResource(R.string.action_start))
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun AboutDetailPage(
    state: SettingsUiState,
    onSelectDiagnosticsPreset: (BenchmarkPreset) -> Unit = {},
    onRunDiagnosticsBenchmark: (BenchmarkPreset) -> Unit = {},
    onShareDiagnosticsReport: (String) -> Unit = {},
    onOpenLicenses: () -> Unit = {},
    onUnlockDeveloperConsole: () -> Unit = {},
    onWipeConfirmRequest: () -> Unit,
) {
    var versionTapCount by remember { mutableIntStateOf(0) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            NexoWorkspacePanel {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NexoBrandMark(modifier = Modifier.size(64.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${stringResource(R.string.settings_version_label)}: ${state.appVersionName} (${state.appVersionCode})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val next = versionTapCount + 1
                                if (next >= 7) {
                                    versionTapCount = 0
                                    onUnlockDeveloperConsole()
                                } else {
                                    versionTapCount = next
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("about_version_tap_target"),
                    )
                    if (versionTapCount in 3..6) {
                        Text(
                            text = stringResource(R.string.dev_tap_remaining, 7 - versionTapCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "${stringResource(R.string.settings_author_label)}:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.settings_author_name),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_app_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            val isNativeLoaded = NativeCore.isNativeLoaded
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_native_core_label)) },
                    supportingContent = {
                        Text(
                            text = if (isNativeLoaded) stringResource(R.string.settings_native_core_active)
                            else stringResource(R.string.settings_native_core_fallback),
                        )
                    },
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(if (isNativeLoaded) Color(0xFF22C55E) else Color.Gray),
                        )
                    },
                )
            }
        }
        item {
            NexoWorkspacePanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(onClick = onOpenLicenses)
                    .testTag("about_licenses_button"),
            ) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_open_source_licenses)) },
                    supportingContent = {
                        Text(stringResource(R.string.settings_open_source_licenses_sub, state.licenses.size))
                    },
                    leadingContent = {
                        Icon(
                            Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                )
            }
        }
        item {
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_wipe_data)) },
                    supportingContent = { Text(stringResource(R.string.settings_wipe_dialog_text)) },
                    trailingContent = {
                        Button(
                            onClick = onWipeConfirmRequest,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("wipe_all_data_button"),
                        ) {
                            Text(stringResource(R.string.settings_wipe_btn))
                        }
                    },
                )
            }
        }
    }

    if (showDiagnosticsDialog) {
        DiagnosticsBenchmarkDialog(
            state = state.diagnosticsState,
            onSelectPreset = onSelectDiagnosticsPreset,
            onRunBenchmark = onRunDiagnosticsBenchmark,
            onShareReport = onShareDiagnosticsReport,
            onDismiss = { showDiagnosticsDialog = false },
        )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SecurityDetailPage(
    state: SettingsUiState,
    onSetAppLockEnabled: (Boolean) -> Unit,
    onSetBiometricUnlockEnabled: (Boolean) -> Unit,
    onSetVaultAutoLockTimeout: (Int) -> Unit = {},
    onOpenSetupPinWizard: () -> Unit,
    onDisableAppLock: () -> Unit,
    onOpenSafeVault: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_security_section)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_app_lock)) },
                    trailingContent = {
                        Switch(
                            checked = state.appLockEnabled,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable && !state.hasPinConfigured) {
                                    onOpenSetupPinWizard()
                                } else {
                                    onSetAppLockEnabled(wantEnable)
                                }
                            },
                        )
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_biometric_unlock)) },
                    trailingContent = {
                        Switch(
                            checked = state.biometricUnlockEnabled,
                            enabled = state.hasPinConfigured,
                            onCheckedChange = onSetBiometricUnlockEnabled,
                        )
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                Column(modifier = Modifier.padding(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_vault_autolock),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(Modifier.height(8.dp))
                    val timeoutOptions = listOf(
                        0 to R.string.autolock_immediate,
                        1 to R.string.autolock_1m,
                        5 to R.string.autolock_5m,
                        15 to R.string.autolock_15m,
                        -1 to R.string.autolock_never,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        timeoutOptions.forEach { (minutes, labelRes) ->
                            FilterChip(
                                selected = state.vaultAutoLockTimeoutMinutes == minutes,
                                enabled = state.hasPinConfigured,
                                onClick = { onSetVaultAutoLockTimeout(minutes) },
                                label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("autolock_chip_$minutes"),
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_setup_change_pin)) },
                    supportingContent = if (state.securityQuestionSummary.isNotBlank()) {
                        { Text(stringResource(R.string.settings_change_question, state.securityQuestionSummary), maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    } else null,
                    modifier = Modifier.clickable(onClick = onOpenSetupPinWizard),
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.security_vault_title)) },
                    supportingContent = {
                        Text(
                            if (state.isSafeVaultEnabled) {
                                stringResource(R.string.archive_items_count, state.vaultItemCount)
                            } else {
                                stringResource(R.string.plugin_vault_disabled_hint)
                            }
                        )
                    },
                    modifier = Modifier
                        .alpha(if (state.isSafeVaultEnabled) 1f else 0.5f)
                        .then(if (state.isSafeVaultEnabled) Modifier.clickable(onClick = onOpenSafeVault) else Modifier)
                        .testTag("settings_security_vault_item"),
                )
                if (state.hasPinConfigured) {
                    HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                    ListItem(
                        headlineContent = {
                            Text(stringResource(R.string.settings_disable_lock), color = MaterialTheme.colorScheme.error)
                        },
                        modifier = Modifier.clickable(onClick = onDisableAppLock),
                    )
                }
            }
        }
    }
}
