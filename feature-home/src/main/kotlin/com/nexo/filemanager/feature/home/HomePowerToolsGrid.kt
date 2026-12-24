package com.nexo.filemanager.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.PluginIconKey
import com.nexo.filemanager.core.plugin.PluginMetadata
import com.nexo.filemanager.core.plugin.PluginRecord
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoSectionHeader
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

@Composable
internal fun HomePowerToolsSection(
    enabledPlugins: List<PluginRecord>,
    isWifiShareRunning: Boolean,
    isWebServerRunning: Boolean,
    onOpenPluginCenter: () -> Unit,
    onOpenStorageAnalyzer: () -> Unit,
    onOpenWifiTransfer: () -> Unit,
    onOpenLanClients: () -> Unit,
    onOpenAppManager: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenWebServer: () -> Unit,
    onOpenPlugin: (String) -> Unit,
) {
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
        if (enabledPlugins.isEmpty()) {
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
                items(enabledPlugins, key = { it.metadata.id }) { plugin ->
                    val pluginId = plugin.metadata.id
                    val isActive = plugin.isRunning ||
                        (pluginId == BuiltInPluginIds.WIFI_TRANSFER && isWifiShareRunning) ||
                        (pluginId == BuiltInPluginIds.WEB_SERVER && isWebServerRunning)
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

@Composable
private fun pluginIconForKey(key: PluginIconKey): ImageVector = when (key) {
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
    icon: ImageVector,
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
internal fun CompactIndexBanner(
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
