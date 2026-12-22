package com.nexo.filemanager.feature.settings

import com.nexo.filemanager.core.coroutines.DispatcherProvider
import com.nexo.filemanager.core.diagnostics.BenchmarkPreset
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.model.NexoStorageCategory
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.text.UiText
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.designsystem.theme.ThemeMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testDispatchers(): DispatcherProvider = object : DispatcherProvider {
        override val main: CoroutineDispatcher = testDispatcher
        override val io: CoroutineDispatcher = testDispatcher
        override val default: CoroutineDispatcher = testDispatcher
    }

    private class FakeSettingsRepository : SettingsRepository {
        val stateFlow = MutableStateFlow(SettingsUiState())
        override val settingsState: Flow<SettingsUiState> = stateFlow
        override val indexProgress: StateFlow<IndexProgress> = MutableStateFlow(IndexProgress())
        override val storageBreakdown: StateFlow<NexoStorageBreakdown> = MutableStateFlow(NexoStorageBreakdown())

        var lastTheme: ThemeMode? = null
        var lastFlagChanged: Pair<String, Boolean>? = null
        var lastBoolChanged: Pair<SettingsBooleanKey, Boolean>? = null
        var cacheCleared = false

        override suspend fun setThemeMode(mode: ThemeMode) {
            lastTheme = mode
            stateFlow.value = stateFlow.value.copy(themeMode = mode)
        }

        override suspend fun setDynamicColor(enabled: Boolean) {}
        override suspend fun setLanguageTag(tag: String) {
            stateFlow.value = stateFlow.value.copy(selectedLanguageTag = tag)
        }

        override suspend fun setVerifyAfterCopy(enabled: Boolean) {}
        override suspend fun setBoostFrequentSearch(enabled: Boolean) {}
        override suspend fun setSaveSearchHistory(enabled: Boolean) {}
        override suspend fun clearCache() {
            cacheCleared = true
        }

        override suspend fun rebuildIndex() {}
        override suspend fun setUpdateChannel(channel: UpdateChannel) {}
        override suspend fun checkUpdates() {}
        override suspend fun downloadUpdate(update: UpdateStatus.UpdateAvailable) {}
        override fun installUpdateApk(file: File) {}
        override suspend fun clearUpdateCache() {}
        override fun openExternalUrl(url: String) {}
        override suspend fun restoreTrashEntry(entry: TrashEntry) {}
        override suspend fun deleteTrashForever(entry: TrashEntry) {}
        override suspend fun restoreAllTrash() {}
        override suspend fun clearAllTrash() {}
        override suspend fun replayOnboarding() {}
        override suspend fun wipeAllAppData(includeSafeVault: Boolean) {}
        override fun requestShizukuPermission() {}
        override fun openShizukuApp() {}
        override suspend fun setUseShizuku(enabled: Boolean) {}
        override suspend fun setStringPref(key: SettingsStringKey, value: String) {}
        override suspend fun setBooleanPref(key: SettingsBooleanKey, value: Boolean) {
            lastBoolChanged = key to value
        }

        override suspend fun setIntPref(key: SettingsIntKey, value: Int) {}
        override suspend fun disableAppLock() {}
        override suspend fun refreshStorageBreakdown() {}
        override suspend fun clearStorageCategory(category: NexoStorageCategory) {}
        override suspend fun clearAllRegenerableCaches() {}
        override suspend fun setFeatureFlag(flagId: String, enabled: Boolean) {
            lastFlagChanged = flagId to enabled
        }

        var lastFontImport: Pair<CustomFontSlot, String>? = null
        var lastClearedFontSlot: CustomFontSlot? = null
        var fontResetCalled = false

        override fun selectDiagnosticsPreset(preset: BenchmarkPreset) {}
        override suspend fun runDiagnosticsBenchmark(preset: BenchmarkPreset) {}
        override fun shareDiagnosticsReport(report: String) {}
        override suspend fun loadOpenSourceLicenses() {}
        override suspend fun importCustomFont(slot: CustomFontSlot, uriString: String): UiText {
            lastFontImport = slot to uriString
            return UiText.DynamicString("Imported")
        }
        override suspend fun clearCustomFontSlot(slot: CustomFontSlot) {
            lastClearedFontSlot = slot
        }
        override suspend fun resetCustomFont(): UiText {
            fontResetCalled = true
            return UiText.DynamicString("Reset")
        }
    }

    @Test
    fun `applies preferences, toggles feature flags, and emits language event`() = runTest(testDispatcher) {
        Dispatchers.setMain(testDispatcher)
        val repo = FakeSettingsRepository()
        val vm = SettingsViewModel(repo, testDispatchers())
        val job = backgroundScope.launch { vm.uiState.collect {} }

        vm.onAction(SettingsUiAction.ChangeThemeMode(ThemeMode.AMOLED))
        vm.onAction(SettingsUiAction.SetBoolean(SettingsBooleanKey.SHOW_HIDDEN_FILES, true))
        vm.onAction(SettingsUiAction.ToggleFeatureFlag("flag_undo", true))
        vm.onAction(SettingsUiAction.ClearCache)
        advanceUntilIdle()

        assertEquals(ThemeMode.AMOLED, vm.uiState.value.themeMode)
        assertEquals(SettingsBooleanKey.SHOW_HIDDEN_FILES to true, repo.lastBoolChanged)
        assertEquals("flag_undo" to true, repo.lastFlagChanged)
        assertTrue(repo.cacheCleared)

        val langEvent = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { vm.events.first() }
        vm.onAction(SettingsUiAction.ChangeLanguage("vi"))
        assertEquals(SettingsUiEvent.LanguageChanged("vi"), langEvent.await())

        val importEvent = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { vm.events.first() }
        vm.onAction(SettingsUiAction.ImportCustomFont(CustomFontSlot.REGULAR, "content://fonts/inter.ttf"))
        assertEquals(SettingsUiEvent.Feedback(UiText.DynamicString("Imported")), importEvent.await())
        assertEquals(CustomFontSlot.REGULAR to "content://fonts/inter.ttf", repo.lastFontImport)

        vm.onAction(SettingsUiAction.ClearCustomFontSlot(CustomFontSlot.BOLD))
        advanceUntilIdle()
        assertEquals(CustomFontSlot.BOLD, repo.lastClearedFontSlot)

        val resetEvent = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { vm.events.first() }
        vm.onAction(SettingsUiAction.ResetCustomFont)
        assertEquals(SettingsUiEvent.Feedback(UiText.DynamicString("Reset")), resetEvent.await())
        assertTrue(repo.fontResetCalled)
        job.cancel()
    }
}
