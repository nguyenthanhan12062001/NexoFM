package com.nexo.filemanager.core.plugin

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginRegistryTest {

    private class FakePlugin(
        override val metadata: PluginMetadata,
        private val events: MutableList<String>,
    ) : NexoPlugin {
        override suspend fun onEnable() {
            events += "enable:${metadata.id}"
        }

        override suspend fun onDisable() {
            events += "disable:${metadata.id}"
        }

        override suspend fun onStart() {
            events += "start:${metadata.id}"
        }

        override suspend fun onStop() {
            events += "stop:${metadata.id}"
        }
    }

    private fun sampleMeta(id: String) = PluginMetadata(
        id = id,
        nameResKey = "tool_$id",
        defaultName = id,
        descriptionResKey = "desc_$id",
        defaultDescription = "Desc $id",
        iconKey = PluginIconKey.EXTENSION,
        version = "1.0.0",
        type = PluginType.BUILT_IN,
    )

    @Test
    fun `rejects duplicate and blank plugin ids`() = runTest {
        val registry = PluginRegistry()
        val events = mutableListOf<String>()

        val blankResult = registry.register(FakePlugin(sampleMeta("   "), events))
        assertTrue(blankResult.isFailure)

        val first = registry.register(FakePlugin(sampleMeta("safe_vault"), events), initialEnabled = true)
        assertTrue(first.isSuccess)
        assertEquals(listOf("enable:safe_vault"), events)

        val duplicate = registry.register(FakePlugin(sampleMeta("safe_vault"), events), initialEnabled = true)
        assertTrue(duplicate.isFailure)
        assertEquals(1, registry.plugins.value.size)
    }

    @Test
    fun `separates enabled config from running state and stops on disable`() = runTest {
        val registry = PluginRegistry()
        val events = mutableListOf<String>()
        registry.register(FakePlugin(sampleMeta(BuiltInPluginIds.WEB_SERVER), events), initialEnabled = true)

        assertTrue(registry.isEnabled(BuiltInPluginIds.WEB_SERVER))
        assertEquals(PluginState.ENABLED, registry.getRecord(BuiltInPluginIds.WEB_SERVER)?.state)

        registry.updateRuntimeState(
            id = BuiltInPluginIds.WEB_SERVER,
            state = PluginState.RUNNING,
            statusMessage = "http://127.0.0.1:8080/",
        )
        val runningRecord = registry.getRecord(BuiltInPluginIds.WEB_SERVER)!!
        assertTrue(runningRecord.enabled)
        assertTrue(runningRecord.isRunning)
        assertEquals(PluginState.RUNNING, runningRecord.state)

        // Disabling a running plugin must call onStop() then onDisable()
        val disabled = registry.disable(BuiltInPluginIds.WEB_SERVER)
        assertTrue(disabled.isSuccess)
        assertFalse(registry.isEnabled(BuiltInPluginIds.WEB_SERVER))
        assertEquals(PluginState.DISABLED, registry.getRecord(BuiltInPluginIds.WEB_SERVER)?.state)
        assertEquals(
            listOf("enable:web_server", "stop:web_server", "disable:web_server"),
            events,
        )

        // Re-enabling restores ENABLED state cleanly
        val reEnabled = registry.enable(BuiltInPluginIds.WEB_SERVER)
        assertTrue(reEnabled.isSuccess)
        assertTrue(registry.isEnabled(BuiltInPluginIds.WEB_SERVER))
        assertEquals(PluginState.ENABLED, registry.getRecord(BuiltInPluginIds.WEB_SERVER)?.state)
    }

    @Test
    fun `syncEnabledSet reconciles persisted disabled plugin ids`() = runTest {
        val registry = PluginRegistry()
        val events = mutableListOf<String>()
        registry.register(FakePlugin(sampleMeta(BuiltInPluginIds.STORAGE_ANALYZER), events), initialEnabled = true)
        registry.register(FakePlugin(sampleMeta(BuiltInPluginIds.SAFE_VAULT), events), initialEnabled = true)

        registry.syncEnabledSet(setOf(BuiltInPluginIds.SAFE_VAULT))
        assertTrue(registry.isEnabled(BuiltInPluginIds.STORAGE_ANALYZER))
        assertFalse(registry.isEnabled(BuiltInPluginIds.SAFE_VAULT))

        registry.syncEnabledSet(emptySet())
        assertTrue(registry.isEnabled(BuiltInPluginIds.STORAGE_ANALYZER))
        assertTrue(registry.isEnabled(BuiltInPluginIds.SAFE_VAULT))
    }
}
