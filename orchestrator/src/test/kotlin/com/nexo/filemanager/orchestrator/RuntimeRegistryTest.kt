package com.nexo.filemanager.orchestrator

import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.NexoPlugin
import com.nexo.filemanager.core.plugin.PluginIconKey
import com.nexo.filemanager.core.plugin.PluginMetadata
import com.nexo.filemanager.core.plugin.PluginRegistry
import com.nexo.filemanager.core.plugin.PluginState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeRegistryTest {

    private fun testPlugin(id: String) = object : NexoPlugin {
        override val metadata = PluginMetadata(
            id = id,
            nameResKey = id,
            defaultName = id,
            descriptionResKey = id,
            defaultDescription = id,
            iconKey = PluginIconKey.WEB_SERVER,
            version = "1.0.0",
            supportsBackgroundRuntime = true,
        )
    }

    @Test
    fun `prevents disabled plugin start and port collisions across plugins`() = runTest {
        val pluginRegistry = PluginRegistry()
        pluginRegistry.register(testPlugin(BuiltInPluginIds.WIFI_TRANSFER), initialEnabled = true)
        pluginRegistry.register(testPlugin(BuiltInPluginIds.WEB_SERVER), initialEnabled = false)

        val runtimeRegistry = RuntimeRegistry(pluginRegistry)

        // Disabled plugin cannot start runtime
        val disabledAttempt = runtimeRegistry.requestStart(
            pluginId = BuiltInPluginIds.WEB_SERVER,
            kind = RuntimeKind.WEB_SERVER,
            requestedPorts = setOf(8080),
        )
        assertTrue(disabledAttempt.isFailure)

        // Start Wi-Fi Transfer on port 8080 & 2121
        assertTrue(
            runtimeRegistry.requestStart(
                pluginId = BuiltInPluginIds.WIFI_TRANSFER,
                kind = RuntimeKind.NETWORK_TRANSFER,
                requestedPorts = setOf(8080, 2121),
                summary = "http://192.168.1.5:8080/",
            ).isSuccess
        )
        runtimeRegistry.markRunning(
            pluginId = BuiltInPluginIds.WIFI_TRANSFER,
            kind = RuntimeKind.NETWORK_TRANSFER,
            boundPorts = setOf(8080, 2121),
            summary = "http://192.168.1.5:8080/",
        )
        assertEquals(PluginState.RUNNING, pluginRegistry.getRecord(BuiltInPluginIds.WIFI_TRANSFER)?.state)

        // Enable Web Server, then try starting it on conflicting port 8080 -> must fail
        pluginRegistry.enable(BuiltInPluginIds.WEB_SERVER)
        val conflictAttempt = runtimeRegistry.requestStart(
            pluginId = BuiltInPluginIds.WEB_SERVER,
            kind = RuntimeKind.WEB_SERVER,
            requestedPorts = setOf(8080),
        )
        assertTrue(conflictAttempt.isFailure)
        assertTrue(conflictAttempt.exceptionOrNull()?.message?.contains("8080") == true)

        // Starting Web Server on distinct port 8090 succeeds independently
        val nonConflictAttempt = runtimeRegistry.requestStart(
            pluginId = BuiltInPluginIds.WEB_SERVER,
            kind = RuntimeKind.WEB_SERVER,
            requestedPorts = setOf(8090),
            summary = "http://192.168.1.5:8090/",
        )
        assertTrue(nonConflictAttempt.isSuccess)
        runtimeRegistry.markRunning(
            pluginId = BuiltInPluginIds.WEB_SERVER,
            kind = RuntimeKind.WEB_SERVER,
            boundPorts = setOf(8090),
            summary = "http://192.168.1.5:8090/",
        )

        // Stopping Wi-Fi Transfer leaves Web Server running
        runtimeRegistry.markStopped(BuiltInPluginIds.WIFI_TRANSFER)
        assertEquals(RuntimeStatus.STOPPED, runtimeRegistry.getStatus(BuiltInPluginIds.WIFI_TRANSFER))
        assertEquals(RuntimeStatus.RUNNING, runtimeRegistry.getStatus(BuiltInPluginIds.WEB_SERVER))
        assertEquals(PluginState.ENABLED, pluginRegistry.getRecord(BuiltInPluginIds.WIFI_TRANSFER)?.state)
        assertEquals(PluginState.RUNNING, pluginRegistry.getRecord(BuiltInPluginIds.WEB_SERVER)?.state)
    }
}
