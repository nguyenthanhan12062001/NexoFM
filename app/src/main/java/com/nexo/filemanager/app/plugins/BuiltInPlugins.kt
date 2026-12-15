package com.nexo.filemanager.app.plugins

import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.NexoPlugin
import com.nexo.filemanager.core.plugin.PluginIconKey
import com.nexo.filemanager.core.plugin.PluginMetadata
import com.nexo.filemanager.core.plugin.PluginRegistry
import com.nexo.filemanager.core.plugin.PluginType

class SimpleBuiltInPlugin(
    override val metadata: PluginMetadata,
    private val onStopRuntime: suspend () -> Unit = {},
    private val onDisablePlugin: suspend () -> Unit = {},
) : NexoPlugin {
    override suspend fun onStop() {
        onStopRuntime()
    }

    override suspend fun onDisable() {
        onDisablePlugin()
    }
}

object BuiltInPluginCatalog {

    fun createAll(
        onStopWifiTransfer: suspend () -> Unit,
        onStopWebServer: suspend () -> Unit,
        onDisableStorageAnalyzer: suspend () -> Unit,
        onDisableLanClient: suspend () -> Unit,
    ): List<NexoPlugin> = listOf(
        SimpleBuiltInPlugin(
            metadata = PluginMetadata(
                id = BuiltInPluginIds.STORAGE_ANALYZER,
                nameResKey = "tool_storage_analyzer",
                defaultName = "Storage Analyzer",
                descriptionResKey = "plugin_desc_storage_analyzer",
                defaultDescription = "Inspect category usage, large files, duplicates, and empty folders.",
                iconKey = PluginIconKey.STORAGE_ANALYZER,
                version = "1.0.0",
                type = PluginType.BUILT_IN,
                requiredPermissions = listOf("MANAGE_EXTERNAL_STORAGE"),
                supportsBackgroundRuntime = false,
                hasSettings = false,
            ),
            onDisablePlugin = onDisableStorageAnalyzer,
        ),
        SimpleBuiltInPlugin(
            metadata = PluginMetadata(
                id = BuiltInPluginIds.WIFI_TRANSFER,
                nameResKey = "tool_wifi_transfer",
                defaultName = "Wi-Fi Transfer",
                descriptionResKey = "plugin_desc_wifi_transfer",
                defaultDescription = "Share and transfer device files over local Wi-Fi via HTTP and FTP.",
                iconKey = PluginIconKey.WIFI_TRANSFER,
                version = "1.0.0",
                type = PluginType.BUILT_IN,
                requiredPermissions = listOf("INTERNET", "FOREGROUND_SERVICE_DATA_SYNC"),
                supportsBackgroundRuntime = true,
                hasSettings = false,
            ),
            onStopRuntime = onStopWifiTransfer,
        ),
        SimpleBuiltInPlugin(
            metadata = PluginMetadata(
                id = BuiltInPluginIds.LAN_CLIENT,
                nameResKey = "tool_lan_client",
                defaultName = "LAN Clients",
                descriptionResKey = "plugin_desc_lan_client",
                defaultDescription = "Browse and transfer files with FTP, FTPS, SFTP, and WebDAV servers.",
                iconKey = PluginIconKey.LAN_CLIENT,
                version = "1.0.0",
                type = PluginType.BUILT_IN,
                requiredPermissions = listOf("INTERNET"),
                supportsBackgroundRuntime = false,
                hasSettings = false,
            ),
            onDisablePlugin = onDisableLanClient,
        ),
        SimpleBuiltInPlugin(
            metadata = PluginMetadata(
                id = BuiltInPluginIds.APP_MANAGER,
                nameResKey = "tool_app_manager",
                defaultName = "App Manager",
                descriptionResKey = "plugin_desc_app_manager",
                defaultDescription = "Inspect installed apps, export APK backups, and access app data folders.",
                iconKey = PluginIconKey.APP_MANAGER,
                version = "1.0.0",
                type = PluginType.BUILT_IN,
                requiredPermissions = listOf("QUERY_ALL_PACKAGES", "REQUEST_INSTALL_PACKAGES"),
                supportsBackgroundRuntime = false,
                hasSettings = false,
            ),
        ),
        SimpleBuiltInPlugin(
            metadata = PluginMetadata(
                id = BuiltInPluginIds.SAFE_VAULT,
                nameResKey = "tool_safe_vault",
                defaultName = "Safe Vault",
                descriptionResKey = "plugin_desc_safe_vault",
                defaultDescription = "Protect sensitive folders and files with PIN and biometric vault lock.",
                iconKey = PluginIconKey.SAFE_VAULT,
                version = "1.0.0",
                type = PluginType.BUILT_IN,
                requiredPermissions = listOf("USE_BIOMETRIC"),
                supportsBackgroundRuntime = false,
                hasSettings = false,
            ),
            // Intentionally does NOT delete vaultPaths so re-enabling restores data intact.
        ),
        SimpleBuiltInPlugin(
            metadata = PluginMetadata(
                id = BuiltInPluginIds.WEB_SERVER,
                nameResKey = "tool_web_server",
                defaultName = "Web Server",
                descriptionResKey = "plugin_desc_web_server",
                defaultDescription = "Host local Static & PHP 8 websites with SQLite/PDO_SQLITE and background runtime.",
                iconKey = PluginIconKey.WEB_SERVER,
                version = "1.0.0",
                type = PluginType.BUILT_IN,
                requiredPermissions = listOf("INTERNET", "FOREGROUND_SERVICE_DATA_SYNC"),
                supportsBackgroundRuntime = true,
                hasSettings = true,
            ),
            onStopRuntime = onStopWebServer,
        ),
    )

    fun registerAllImmediate(
        registry: PluginRegistry,
        disabledPluginIds: Set<String>,
        onStopWifiTransfer: suspend () -> Unit,
        onStopWebServer: suspend () -> Unit,
        onDisableStorageAnalyzer: suspend () -> Unit,
        onDisableLanClient: suspend () -> Unit,
    ) {
        val plugins = createAll(
            onStopWifiTransfer = onStopWifiTransfer,
            onStopWebServer = onStopWebServer,
            onDisableStorageAnalyzer = onDisableStorageAnalyzer,
            onDisableLanClient = onDisableLanClient,
        )
        for (plugin in plugins) {
            if (registry.getPlugin(plugin.metadata.id) == null) {
                registry.registerImmediate(
                    plugin = plugin,
                    initialEnabled = plugin.metadata.id !in disabledPluginIds,
                )
            }
        }
    }

    suspend fun registerAll(
        registry: PluginRegistry,
        disabledPluginIds: Set<String>,
        onStopWifiTransfer: suspend () -> Unit,
        onStopWebServer: suspend () -> Unit,
        onDisableStorageAnalyzer: suspend () -> Unit,
        onDisableLanClient: suspend () -> Unit,
    ) {
        val plugins = createAll(
            onStopWifiTransfer = onStopWifiTransfer,
            onStopWebServer = onStopWebServer,
            onDisableStorageAnalyzer = onDisableStorageAnalyzer,
            onDisableLanClient = onDisableLanClient,
        )
        for (plugin in plugins) {
            if (registry.getPlugin(plugin.metadata.id) == null) {
                registry.register(
                    plugin = plugin,
                    initialEnabled = plugin.metadata.id !in disabledPluginIds,
                )
            }
        }
    }
}
