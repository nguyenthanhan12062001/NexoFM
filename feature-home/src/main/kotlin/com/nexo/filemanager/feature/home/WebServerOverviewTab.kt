package com.nexo.filemanager.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebServerRuntimeStatus
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WebServerOverviewTab(
    status: WebServerRuntimeStatus,
    activeProfile: WebsiteProfile?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onCreateSampleFiles: (rootPath: String, mode: WebHostingMode) -> Unit,
    onOpenFolder: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val effectiveRoot = if (status.isRunning) status.rootPath else activeProfile?.rootPath.orEmpty()
    val effectiveMode = if (status.isRunning) status.mode else (activeProfile?.mode ?: WebHostingMode.STATIC)
    val effectivePort = if (status.isRunning) status.port else (activeProfile?.port ?: 8080)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (status.isRunning) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            } else {
                surfaces.panelElevated
            },
            border = BorderStroke(
                1.dp,
                if (status.isRunning) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else surfaces.subtleBorder,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeProfile?.name ?: status.activeProfileName.ifBlank { "-" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${webModeLabel(effectiveMode)} · ${stringResource(R.string.webserver_port)} $effectivePort",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = if (status.isRunning) onStop else onStart,
                        colors = if (status.isRunning) {
                            ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("webserver_start_stop_btn"),
                    ) {
                        Icon(
                            imageVector = if (status.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (status.isRunning) {
                                stringResource(R.string.webserver_stop_action)
                            } else {
                                stringResource(R.string.webserver_start_action)
                            }
                        )
                    }
                }

                if (status.isRunning && status.accessUrl.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.webserver_access_url),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = status.accessUrl,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        IconButton(
                            onClick = { onCopyUrl(status.accessUrl) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("webserver_copy_url_btn"),
                        ) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.action_copy),
                            )
                        }
                    }
                }

                if (!status.lastError.isNullOrBlank()) {
                    Text(
                        text = status.lastError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // Metrics row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WebMetricTile(
                label = stringResource(R.string.webserver_requests_total),
                value = status.totalRequests.toString(),
                modifier = Modifier.weight(1f),
            )
            WebMetricTile(
                label = stringResource(R.string.webserver_active_conns),
                value = status.activeConnections.toString(),
                modifier = Modifier.weight(1f),
            )
            WebMetricTile(
                label = stringResource(R.string.webserver_errors_total),
                value = status.errorRequests.toString(),
                modifier = Modifier.weight(1f),
            )
        }

        // Root Folder & Quick Actions
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = surfaces.panelElevated,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.webserver_root_path),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = effectiveRoot.ifBlank { "-" },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMono,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenFolder,
                        enabled = effectiveRoot.isNotBlank(),
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_open_folder))
                    }
                    OutlinedButton(
                        onClick = { if (effectiveRoot.isNotBlank()) onCreateSampleFiles(effectiveRoot, effectiveMode) },
                        enabled = effectiveRoot.isNotBlank(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("webserver_create_starter_btn"),
                    ) {
                        Text(stringResource(R.string.webserver_create_starter))
                    }
                }
            }
        }

        // PHP & SQLite Diagnostics Card
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = surfaces.panelElevated,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("webserver_php_diagnostic_card"),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val php = status.phpRuntime
                Text(
                    text = stringResource(R.string.webserver_php_runtime),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (php.isAvailable) {
                    Text(
                        text = stringResource(R.string.webserver_php_available, php.versionString, php.sapiName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.Medium,
                    )
                    if (php.abi.isNotBlank() || php.binaryPath.isNotBlank()) {
                        Text(
                            text = "${php.abi} · ${php.binaryPath}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (php.extensions.isNotEmpty()) {
                        Text(
                            text = php.extensions.joinToString(", "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.webserver_php_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (php.diagnosticMessage.isNotBlank()) {
                        Text(
                            text = php.diagnosticMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
