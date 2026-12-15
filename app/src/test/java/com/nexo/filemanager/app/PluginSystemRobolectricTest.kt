package com.nexo.filemanager.app

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.plugin.BuiltInPluginIds
import com.nexo.filemanager.core.plugin.PluginIconKey
import com.nexo.filemanager.core.plugin.PluginMetadata
import com.nexo.filemanager.core.plugin.PluginRecord
import com.nexo.filemanager.core.plugin.PluginState
import com.nexo.filemanager.core.plugin.PluginType
import com.nexo.filemanager.core.webserver.PhpRuntimeInfo
import com.nexo.filemanager.core.webserver.WebServerRuntimeStatus
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import com.nexo.filemanager.feature.browse.EntryContextMenuSheet
import com.nexo.filemanager.feature.home.HomeScreen
import com.nexo.filemanager.feature.home.HomeUiState
import com.nexo.filemanager.feature.home.PluginCenterModal
import com.nexo.filemanager.feature.home.WebServerModal
import com.nexo.filemanager.feature.settings.SettingsScreen
import com.nexo.filemanager.feature.settings.SettingsSubPage
import com.nexo.filemanager.feature.settings.SettingsUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class PluginSystemRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun samplePluginRecords(
        disabledIds: Set<String> = emptySet(),
    ): List<PluginRecord> {
        val defs = listOf(
            BuiltInPluginIds.STORAGE_ANALYZER to PluginIconKey.STORAGE_ANALYZER,
            BuiltInPluginIds.WIFI_TRANSFER to PluginIconKey.WIFI_TRANSFER,
            BuiltInPluginIds.LAN_CLIENT to PluginIconKey.LAN_CLIENT,
            BuiltInPluginIds.APP_MANAGER to PluginIconKey.APP_MANAGER,
            BuiltInPluginIds.SAFE_VAULT to PluginIconKey.SAFE_VAULT,
            BuiltInPluginIds.WEB_SERVER to PluginIconKey.WEB_SERVER,
        )
        return defs.map { (id, icon) ->
            val enabled = id !in disabledIds
            PluginRecord(
                metadata = PluginMetadata(
                    id = id,
                    nameResKey = id,
                    defaultName = id,
                    descriptionResKey = id,
                    defaultDescription = id,
                    iconKey = icon,
                    version = "1.0.0",
                    type = PluginType.BUILT_IN,
                    requiredPermissions = listOf("INTERNET"),
                    hasSettings = id == BuiltInPluginIds.WEB_SERVER,
                ),
                enabled = enabled,
                state = if (enabled) PluginState.ENABLED else PluginState.DISABLED,
            )
        }
    }

    private suspend fun pumpMainAndIo(rounds: Int = 5) {
        repeat(rounds) {
            delay(60)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `disabling safe_vault hides entry points, blocks operations, and preserves vaultPaths`(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = NexoMainViewModel(app)
        pumpMainAndIo()

        val registeredIds = vm.pluginRecords.value.map { it.metadata.id }.toSet()
        assertTrue(BuiltInPluginIds.STORAGE_ANALYZER in registeredIds)
        assertTrue(BuiltInPluginIds.WIFI_TRANSFER in registeredIds)
        assertTrue(BuiltInPluginIds.LAN_CLIENT in registeredIds)
        assertTrue(BuiltInPluginIds.APP_MANAGER in registeredIds)
        assertTrue(BuiltInPluginIds.SAFE_VAULT in registeredIds)
        assertTrue(BuiltInPluginIds.WEB_SERVER in registeredIds)

        val vaultSample = FileEntry(
            volumeId = "internal",
            parentPath = "/storage/emulated/0",
            name = "PrivateDocs",
            path = "/storage/emulated/0/PrivateDocs",
            extension = "",
            sizeBytes = 0L,
            modifiedAtMillis = 0L,
            isDirectory = true,
            isHidden = false,
            category = FileCategory.OTHER,
            mimeType = "inode/directory",
        )
        val otherEntry = vaultSample.copy(
            name = "TempDocs",
            path = "/storage/emulated/0/TempDocs",
        )

        vm.prefsRepo.addVaultPath(vaultSample.path)
        pumpMainAndIo()
        assertTrue(vaultSample.path in vm.appPrefs.value.vaultPaths)
        assertTrue(vm.browseDisplayPrefs.value.isSafeVaultEnabled)

        // Disable safe_vault plugin
        vm.setPluginEnabled(BuiltInPluginIds.SAFE_VAULT, false)
        pumpMainAndIo()

        assertFalse(vm.isPluginEnabled(BuiltInPluginIds.SAFE_VAULT))
        assertFalse(vm.browseDisplayPrefs.value.isSafeVaultEnabled)
        assertFalse(vm.settingsState.value.isSafeVaultEnabled)

        // Vault paths MUST remain intact in DataStore
        assertTrue(vaultSample.path in vm.appPrefs.value.vaultPaths)

        // Vault mutations MUST be ignored while disabled
        vm.toggleVaultEntry(otherEntry)
        vm.removeFromVault(vaultSample.path)
        pumpMainAndIo()
        assertFalse(otherEntry.path in vm.appPrefs.value.vaultPaths)
        assertTrue(vaultSample.path in vm.appPrefs.value.vaultPaths)

        // Re-enable safe_vault -> original vaultPaths restored
        vm.setPluginEnabled(BuiltInPluginIds.SAFE_VAULT, true)
        pumpMainAndIo()
        assertTrue(vm.isPluginEnabled(BuiltInPluginIds.SAFE_VAULT))
        assertTrue(vm.browseDisplayPrefs.value.isSafeVaultEnabled)
        assertTrue(vaultSample.path in vm.appPrefs.value.vaultPaths)
    }

    @Test
    fun `home screen renders dynamic plugin chips and plugin center button`() {
        var openedCenter = 0
        var openedWebServer = 0
        val plugins = samplePluginRecords(disabledIds = setOf(BuiltInPluginIds.SAFE_VAULT))

        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                HomeScreen(
                    state = HomeUiState(
                        enabledPlugins = plugins.filter { it.enabled },
                    ),
                    onOpenVolume = {},
                    onOpenCategory = {},
                    onOpenPath = {},
                    onOpenFile = {},
                    onPauseIndex = {},
                    onResumeIndex = {},
                    onRescanIndex = {},
                    onGrantStoragePermission = {},
                    onAddSafFolder = {},
                    onOpenSettings = {},
                    onOpenUpdates = {},
                    onDismissCoachmark = {},
                    onOpenPluginCenter = { openedCenter++ },
                    onOpenWebServer = { openedWebServer++ },
                    onOpenPlugin = { id -> if (id == BuiltInPluginIds.WEB_SERVER) openedWebServer++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_plugin_center_button").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, openedCenter)

        // Disabled plugin chip MUST NOT exist in UI
        composeRule.onNodeWithTag("home_tool_vault").assertDoesNotExist()
        // Enabled Web Server chip MUST exist after scrolling horizontal Power Tools LazyRow
        composeRule.onNodeWithTag("home_power_tools_row")
            .performScrollTo()
            .performScrollToNode(hasTestTag("home_tool_web_server"))
        composeRule.onNodeWithTag("home_tool_web_server").assertIsDisplayed().performClick()
        assertEquals(1, openedWebServer)
    }

    @Test
    fun `context menu hides vault item when safe_vault plugin disabled`() {
        val sample = FileEntry(
            volumeId = "internal",
            parentPath = "/storage/emulated/0",
            name = "Report.pdf",
            path = "/storage/emulated/0/Report.pdf",
            extension = "pdf",
            sizeBytes = 1024L,
            modifiedAtMillis = 0L,
            isDirectory = false,
            isHidden = false,
            category = FileCategory.DOCUMENTS,
            mimeType = "application/pdf",
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        val addVaultLabel = context.getString(com.nexo.filemanager.designsystem.R.string.action_add_vault)

        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                EntryContextMenuSheet(
                    entry = sample,
                    showVaultAction = false,
                    onDismiss = {},
                    onOpen = {},
                    onGoToFolder = {},
                    onCopy = {},
                    onMove = {},
                    onCompress = {},
                    onExtract = null,
                    onBrowseAsZip = null,
                    onRename = {},
                    onShare = {},
                    onCopyPath = {},
                    onPinFolder = {},
                    onProperties = {},
                    onDelete = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(addVaultLabel).assertDoesNotExist()
    }

    @Test
    fun `settings hub exposes plugin center and security locks vault when disabled`() {
        var openedCenter = 0

        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                SettingsScreen(
                    state = SettingsUiState(
                        enabledPluginCount = 5,
                        totalPluginCount = 6,
                        isSafeVaultEnabled = false,
                    ),
                    initialSubPage = SettingsSubPage.HUB,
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
                    onOpenPluginCenter = { openedCenter++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_plugin_center_card").assertIsDisplayed().performClick()
        assertEquals(1, openedCenter)
    }

    @Test
    fun `settings security locks vault row when safe_vault plugin disabled`() {
        var openedVault = 0
        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                SettingsScreen(
                    state = SettingsUiState(isSafeVaultEnabled = false),
                    initialSubPage = SettingsSubPage.SECURITY,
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
                    onOpenSafeVault = { openedVault++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_security_vault_item").performClick()
        assertEquals(0, openedVault)
    }

    @Test
    fun `plugin center renders plugins and toggles safe_vault without uninstall`() {
        var toggledSafeVaultTo: Boolean? = null
        val plugins = samplePluginRecords()

        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                PluginCenterModal(
                    plugins = plugins,
                    onTogglePlugin = { id, enabled ->
                        if (id == BuiltInPluginIds.SAFE_VAULT) toggledSafeVaultTo = enabled
                    },
                    onOpenPlugin = {},
                    onConfigurePlugin = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("plugin_center_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("plugin_center_list")
            .performScrollToNode(hasTestTag("plugin_card_${BuiltInPluginIds.SAFE_VAULT}"))
        composeRule.onNodeWithTag("plugin_switch_${BuiltInPluginIds.SAFE_VAULT}").performClick()
        assertEquals(false, toggledSafeVaultTo)
    }

    @Test
    fun `web server modal displays php diagnostic and triggers start`() {
        var startedProfileId: String? = null
        val sampleSite = WebsiteProfile(
            id = "default_site",
            name = "My Local Site",
            rootPath = "/storage/emulated/0/nexo_www",
        )

        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                WebServerModal(
                    status = WebServerRuntimeStatus(
                        isRunning = false,
                        phpRuntime = PhpRuntimeInfo(
                            isAvailable = false,
                            diagnosticMessage = "libphp_cgi.so absent locally",
                        ),
                    ),
                    profiles = listOf(sampleSite),
                    activeProfileId = sampleSite.id,
                    logs = emptyList(),
                    currentBrowsePath = "/storage/emulated/0",
                    onSelectProfile = {},
                    onSaveProfile = { _, _ -> },
                    onDeleteProfile = {},
                    onStartServer = { startedProfileId = it },
                    onStopServer = {},
                    onRefreshDiagnostics = {},
                    onCreateSampleFiles = { _, _ -> },
                    onCreateSqliteDatabase = { _, _ -> },
                    onClearLogs = {},
                    onCopyUrl = {},
                    onOpenWebsiteRootInBrowse = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("webserver_modal_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("webserver_php_diagnostic_card").assertIsDisplayed()
        composeRule.onNodeWithTag("webserver_start_stop_btn").performClick()
        assertEquals("default_site", startedProfileId)
    }
}
