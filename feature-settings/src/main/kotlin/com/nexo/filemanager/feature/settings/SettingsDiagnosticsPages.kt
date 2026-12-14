package com.nexo.filemanager.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.diagnostics.DiagnosticsBenchmarkUiState
import com.nexo.filemanager.core.diagnostics.OpenSourceLicenseItem
import com.nexo.filemanager.core.features.FeatureFlagState
import com.nexo.filemanager.core.features.FeatureStability
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.util.Locale

@Composable
internal fun FeatureFlagsDetailPage(
    flags: List<FeatureFlagState>,
    onToggleFlag: (String, Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(flags, key = { it.spec.id }) { item ->
            val stabilityLabel = when (item.spec.stability) {
                FeatureStability.STABLE -> stringResource(R.string.flag_stability_stable)
                FeatureStability.EXPERIMENTAL -> stringResource(R.string.flag_stability_experimental)
                FeatureStability.DISABLED -> stringResource(R.string.flag_stability_disabled)
            }
            val badgeColor = when (item.spec.stability) {
                FeatureStability.STABLE -> MaterialTheme.colorScheme.primary
                FeatureStability.EXPERIMENTAL -> MaterialTheme.colorScheme.tertiary
                FeatureStability.DISABLED -> MaterialTheme.colorScheme.outline
            }

            NexoWorkspacePanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("feature_flag_card_${item.spec.id}"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Science,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = item.spec.defaultTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = badgeColor.copy(alpha = 0.14f),
                            ) {
                                Text(
                                    text = stabilityLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.spec.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = item.enabled,
                        enabled = item.spec.stability != FeatureStability.DISABLED,
                        onCheckedChange = { checked -> onToggleFlag(item.spec.id, checked) },
                        modifier = Modifier.testTag("feature_flag_switch_${item.spec.id}"),
                    )
                }
            }
        }
    }
}

@Composable
internal fun LicensesDetailPage(
    licenses: List<OpenSourceLicenseItem>,
    onLoadLicenses: () -> Unit,
) {
    LaunchedEffect(Unit) {
        if (licenses.isEmpty()) {
            onLoadLicenses()
        }
    }

    if (licenses.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.licenses_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("open_source_licenses_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(licenses, key = { it.coordinate.ifBlank { it.name } }) { lib ->
            NexoWorkspacePanel(modifier = Modifier.fillMaxWidth()) {
                ListItem(
                    headlineContent = {
                        Text(
                            text = lib.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    supportingContent = {
                        Text(
                            text = "${lib.coordinate} (${lib.version})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        ) {
                            Text(
                                text = lib.license.ifBlank { "Apache-2.0" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun DiagnosticsBenchmarkDialog(
    state: DiagnosticsBenchmarkUiState,
    onRunBenchmark: () -> Unit,
    onShareReport: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        title = {
            Text(
                text = stringResource(R.string.diag_title),
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.isRunning) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text(
                            text = state.progressLabel.ifBlank { stringResource(R.string.diag_running) },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else if (state.result == null) {
                    Text(
                        text = state.errorMessage ?: stringResource(R.string.diag_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                state.result?.let { res ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = surfaces.panelElevated,
                        border = BorderStroke(1.dp, surfaces.subtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.diag_device_info),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "${res.deviceModel} · ${res.abi} · ${res.cpuCores} cores · ${res.heapLimitMb} MB heap",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = surfaces.panelElevated,
                        border = BorderStroke(1.dp, surfaces.subtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.diag_archive_metrics),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Entries: %d\nBG Index Build: %.2f ms\nCold Lookup (10 navs): %.3f ms\nWarm Median (10 navs): %.3f ms",
                                    res.archiveEntriesCount,
                                    res.archiveBgIndexMs,
                                    res.archiveColdLookup10NavsMs,
                                    res.archiveWarmMedian10NavsMs,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = surfaces.panelElevated,
                        border = BorderStroke(1.dp, surfaces.subtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.diag_db_metrics),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Entries: %d\nBulk Insert + FTS5: %.2f ms\nOpen 1st Page (100): %.2f ms\nFTS5 Filtered Search: %.2f ms",
                                    res.dbEntriesCount,
                                    res.dbInsertMs,
                                    res.dbOpenFirstPageMs,
                                    res.dbFtsSearchMs,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (res.savedReportPath.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.diag_saved_path, res.savedReportPath),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = { onShareReport(res.savedReportPath) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("diag_share_json_button"),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.diag_share_json))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onRunBenchmark,
                enabled = !state.isRunning,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("diag_run_benchmark_button"),
            ) {
                Text(stringResource(R.string.diag_run_btn))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
internal fun ItemizedDeviceWipeDialog(
    cacheBytes: Long,
    indexDbBytes: Long,
    onDismiss: () -> Unit,
    onConfirmWipe: (includeSafeVault: Boolean) -> Unit,
) {
    var includeSafeVault by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.settings_wipe_device_title),
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_wipe_device_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                Text(
                    text = "• ${stringResource(R.string.settings_wipe_item_cache, ByteSizeFormatter.format(cacheBytes))}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "• ${stringResource(R.string.settings_wipe_item_db, ByteSizeFormatter.format(indexDbBytes))}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "• ${stringResource(R.string.settings_wipe_item_prefs)}",
                    style = MaterialTheme.typography.bodySmall,
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = includeSafeVault,
                        onCheckedChange = { includeSafeVault = it },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("wipe_include_vault_checkbox"),
                    )
                    Text(
                        text = stringResource(R.string.settings_wipe_vault_checkbox),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmWipe(includeSafeVault) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("confirm_wipe_device_button"),
            ) {
                Text(stringResource(R.string.settings_wipe_btn))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
