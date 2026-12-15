package com.nexo.filemanager.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.PluginIconKey
import com.nexo.filemanager.core.plugin.PluginRecord
import com.nexo.filemanager.core.plugin.PluginState
import com.nexo.filemanager.core.plugin.PluginType
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginCenterModal(
    plugins: List<PluginRecord>,
    onTogglePlugin: (pluginId: String, enabled: Boolean) -> Unit,
    onOpenPlugin: (pluginId: String) -> Unit,
    onConfigurePlugin: (pluginId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val surfaces = LocalNexoSurfaces.current
    val spacing = LocalNexoSpacing.current
    var detailPluginId by remember { mutableStateOf<String?>(null) }

    val enabledCount = remember(plugins) { plugins.count { it.enabled } }
    val detailPlugin = remember(plugins, detailPluginId) {
        detailPluginId?.let { id -> plugins.firstOrNull { it.metadata.id == id } }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("plugin_center_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 680.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenHorizontal, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Extension,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.plugin_center_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.plugin_center_summary, enabledCount, plugins.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("plugin_center_close_button"),
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                    )
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)

            LazyColumn(
                modifier = Modifier.testTag("plugin_center_list"),
                contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "plugin_center_banner") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = surfaces.panelElevated,
                        border = BorderStroke(1.dp, surfaces.subtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_center_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.plugin_future_external_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                items(plugins, key = { it.metadata.id }) { record ->
                    PluginListCard(
                        record = record,
                        onToggle = { enabled -> onTogglePlugin(record.metadata.id, enabled) },
                        onOpen = {
                            onOpenPlugin(record.metadata.id)
                            onDismiss()
                        },
                        onConfigure = {
                            onConfigurePlugin(record.metadata.id)
                            onDismiss()
                        },
                        onInspectDetails = { detailPluginId = record.metadata.id },
                    )
                }
            }
        }
    }

    if (detailPlugin != null) {
        PluginDetailsDialog(
            record = detailPlugin,
            onToggle = { enabled -> onTogglePlugin(detailPlugin.metadata.id, enabled) },
            onOpen = {
                detailPluginId = null
                onOpenPlugin(detailPlugin.metadata.id)
                onDismiss()
            },
            onConfigure = {
                detailPluginId = null
                onConfigurePlugin(detailPlugin.metadata.id)
                onDismiss()
            },
            onDismiss = { detailPluginId = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginListCard(
    record: PluginRecord,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onConfigure: () -> Unit,
    onInspectDetails: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val meta = record.metadata
    val displayName = pluginDisplayName(meta.id, meta.defaultName)
    val displayDesc = pluginDisplayDescription(meta.id, meta.defaultDescription)
    val icon = pluginVectorIcon(meta.iconKey)
    val (stateLabel, stateColor) = pluginStateBadge(record.state)

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (record.enabled) surfaces.panelElevated else surfaces.panelBase,
        border = BorderStroke(
            width = 1.dp,
            color = if (record.isRunning) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                surfaces.subtleBorder
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onInspectDetails)
            .testTag("plugin_card_${meta.id}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (record.enabled) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    } else {
                        surfaces.subtleBorder.copy(alpha = 0.35f)
                    },
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (record.enabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        PluginBadgeChip(
                            text = stateLabel,
                            tint = stateColor,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = displayDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!record.statusMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = record.statusMessage!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!record.lastError.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = record.lastError!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Switch(
                    checked = record.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("plugin_switch_${meta.id}"),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                PluginBadgeChip(
                    text = if (meta.type == PluginType.BUILT_IN) {
                        stringResource(R.string.plugin_type_builtin)
                    } else {
                        stringResource(R.string.plugin_type_external)
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PluginBadgeChip(
                    text = stringResource(R.string.plugin_version_label, meta.version),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.weight(1f))

                if (record.enabled) {
                    if (meta.hasSettings) {
                        OutlinedButton(
                            onClick = onConfigure,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("plugin_config_${meta.id}"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.plugin_action_settings))
                        }
                    }
                    Button(
                        onClick = onOpen,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("plugin_open_${meta.id}"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(stringResource(R.string.plugin_action_open))
                    }
                } else {
                    TextButton(
                        onClick = onInspectDetails,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("plugin_details_${meta.id}"),
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_properties))
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginDetailsDialog(
    record: PluginRecord,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onConfigure: () -> Unit,
    onDismiss: () -> Unit,
) {
    val meta = record.metadata
    val displayName = pluginDisplayName(meta.id, meta.defaultName)
    val displayDesc = pluginDisplayDescription(meta.id, meta.defaultDescription)
    val (stateLabel, stateColor) = pluginStateBadge(record.state)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = pluginVectorIcon(meta.iconKey),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${meta.id} · ${stringResource(R.string.plugin_version_label, meta.version)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PluginBadgeChip(text = stateLabel, tint = stateColor)
                    PluginBadgeChip(
                        text = if (meta.type == PluginType.BUILT_IN) {
                            stringResource(R.string.plugin_type_builtin)
                        } else {
                            stringResource(R.string.plugin_type_external)
                        },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = displayDesc,
                    style = MaterialTheme.typography.bodyMedium,
                )

                if (!record.statusMessage.isNullOrBlank()) {
                    Text(
                        text = record.statusMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (!record.lastError.isNullOrBlank()) {
                    Text(
                        text = record.lastError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                if (meta.requiredPermissions.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.plugin_permissions_label),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        meta.requiredPermissions.forEach { perm ->
                            Text(
                                text = "• $perm",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (meta.type == PluginType.BUILT_IN) {
                    Text(
                        text = stringResource(R.string.plugin_builtin_no_uninstall),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable(role = Role.Switch) { onToggle(!record.enabled) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (record.enabled) {
                            stringResource(R.string.plugin_action_disable)
                        } else {
                            stringResource(R.string.plugin_action_enable)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = record.enabled,
                        onCheckedChange = onToggle,
                    )
                }
            }
        },
        confirmButton = {
            if (record.enabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (meta.hasSettings) {
                        TextButton(onClick = onConfigure) {
                            Text(stringResource(R.string.plugin_action_settings))
                        }
                    }
                    Button(onClick = onOpen) {
                        Text(stringResource(R.string.plugin_action_open))
                    }
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        },
        dismissButton = {
            if (record.enabled) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        },
    )
}

@Composable
private fun PluginBadgeChip(
    text: String,
    tint: Color,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = tint.copy(alpha = 0.14f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1,
        )
    }
}

@Composable
internal fun pluginDisplayName(pluginId: String, fallback: String): String = when (pluginId) {
    BuiltInPluginIds.STORAGE_ANALYZER -> stringResource(R.string.tool_storage_analyzer)
    BuiltInPluginIds.WIFI_TRANSFER -> stringResource(R.string.tool_wifi_transfer)
    BuiltInPluginIds.LAN_CLIENT -> stringResource(R.string.tool_lan_client)
    BuiltInPluginIds.APP_MANAGER -> stringResource(R.string.tool_app_manager)
    BuiltInPluginIds.SAFE_VAULT -> stringResource(R.string.tool_safe_vault)
    BuiltInPluginIds.WEB_SERVER -> stringResource(R.string.tool_web_server)
    else -> fallback
}

@Composable
internal fun pluginDisplayDescription(pluginId: String, fallback: String): String = when (pluginId) {
    BuiltInPluginIds.STORAGE_ANALYZER -> stringResource(R.string.plugin_desc_storage_analyzer)
    BuiltInPluginIds.WIFI_TRANSFER -> stringResource(R.string.plugin_desc_wifi_transfer)
    BuiltInPluginIds.LAN_CLIENT -> stringResource(R.string.plugin_desc_lan_client)
    BuiltInPluginIds.APP_MANAGER -> stringResource(R.string.plugin_desc_app_manager)
    BuiltInPluginIds.SAFE_VAULT -> stringResource(R.string.plugin_desc_safe_vault)
    BuiltInPluginIds.WEB_SERVER -> stringResource(R.string.plugin_desc_web_server)
    else -> fallback
}

internal fun pluginVectorIcon(iconKey: PluginIconKey): ImageVector = when (iconKey) {
    PluginIconKey.STORAGE_ANALYZER -> Icons.Rounded.PieChart
    PluginIconKey.WIFI_TRANSFER -> Icons.Rounded.WifiTethering
    PluginIconKey.LAN_CLIENT -> Icons.Rounded.Lan
    PluginIconKey.APP_MANAGER -> Icons.Rounded.Apps
    PluginIconKey.SAFE_VAULT -> Icons.Rounded.Lock
    PluginIconKey.WEB_SERVER -> Icons.Rounded.Public
    PluginIconKey.EXTENSION -> Icons.Rounded.Extension
}

@Composable
private fun pluginStateBadge(state: PluginState): Pair<String, Color> = when (state) {
    PluginState.RUNNING -> stringResource(R.string.plugin_state_running) to MaterialTheme.colorScheme.tertiary
    PluginState.STARTING -> stringResource(R.string.plugin_state_starting) to MaterialTheme.colorScheme.primary
    PluginState.STOPPING -> stringResource(R.string.plugin_state_stopping) to MaterialTheme.colorScheme.secondary
    PluginState.ENABLED, PluginState.INSTALLED -> stringResource(R.string.plugin_state_enabled) to MaterialTheme.colorScheme.primary
    PluginState.DISABLED -> stringResource(R.string.plugin_state_disabled) to MaterialTheme.colorScheme.onSurfaceVariant
    PluginState.ERROR -> stringResource(R.string.plugin_state_error) to MaterialTheme.colorScheme.error
}
