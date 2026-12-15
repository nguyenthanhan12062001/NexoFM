package com.nexo.filemanager.app

import android.content.Context
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.nexo.filemanager.app.onboarding.OnboardingScreen
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.StorageSourceType
import com.nexo.filemanager.core.model.StorageVolumeInfo
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import com.nexo.filemanager.feature.browse.BrowseClipboardUi
import com.nexo.filemanager.feature.browse.BrowseScreen
import com.nexo.filemanager.feature.browse.BrowseUiState
import com.nexo.filemanager.feature.home.HomeScreen
import com.nexo.filemanager.feature.home.HomeUiState
import com.nexo.filemanager.feature.settings.SettingsScreen
import com.nexo.filemanager.feature.settings.SettingsSubPage
import com.nexo.filemanager.feature.settings.SettingsUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Nexo File", appName)
    }

    @Test
    fun `onboarding displays hero and start actions`() {
        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                OnboardingScreen(
                    hasStoragePermission = false,
                    onGrantPermission = {},
                    onComplete = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_skip_button").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_grant_button").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_start_button").assertIsDisplayed()
    }

    @Test
    fun `home renders storage overview and opens percentage chart sheet`() {
        var loadedBreakdown = 0
        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                HomeScreen(
                    state = HomeUiState(
                        volumes = listOf(
                            StorageVolumeInfo(
                                id = "internal",
                                label = "Internal Storage",
                                rootPath = "/storage/emulated/0",
                                type = StorageSourceType.INTERNAL,
                                totalBytes = 128_000_000_000L,
                                availableBytes = 34_600_000_000L,
                            ),
                        ),
                        indexProgress = IndexProgress(indexedCount = 1200L, isComplete = true),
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
                    categoryBreakdown = mapOf(
                        FileCategory.IMAGES to 600_000_000L,
                        FileCategory.VIDEOS to 400_000_000L,
                    ),
                    totalAnalyzedBytes = 1_000_000_000L,
                    onLoadStorageBreakdown = { loadedBreakdown++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("storage_overview_card").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, loadedBreakdown)
        composeRule.onNodeWithTag("storage_distribution_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("chart_browse_storage_button").assertIsDisplayed()
    }

    @Test
    fun `browse shows paste bar and context menu`() {
        val sampleFile = FileEntry(
            volumeId = "internal",
            parentPath = "/storage/emulated/0/Documents",
            name = "Design_Plan.pdf",
            path = "/storage/emulated/0/Documents/Design_Plan.pdf",
            extension = "pdf",
            sizeBytes = 2_048_000L,
            modifiedAtMillis = 1765238400000L,
            isDirectory = false,
            isHidden = false,
            category = FileCategory.DOCUMENTS,
            mimeType = "application/pdf",
        )
        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                BrowseScreen(
                    state = BrowseUiState(
                        currentPath = "/storage/emulated/0/Documents",
                        entries = listOf(sampleFile),
                        clipboard = BrowseClipboardUi(
                            count = 2,
                            isMove = false,
                            sourceDir = "/storage/emulated/0/Download",
                        ),
                    ),
                    isExpandedScreen = false,
                    onNavigateToPath = {},
                    onNavigateUp = {},
                    onCopyPathToClipboard = {},
                    onRefresh = {},
                    onChangeViewMode = {},
                    onChangeSort = {},
                    onToggleHidden = {},
                    onTogglePin = {},
                    onCreateFolder = {},
                    onEntryClick = {},
                    onToggleSelect = {},
                    onSelectAll = {},
                    onInvertSelection = {},
                    onClearSelection = {},
                    onCopySelected = {},
                    onMoveSelected = {},
                    onDeleteSelected = {},
                    onShareSelected = {},
                    onRenameEntry = { _, _ -> },
                    onDismissPreview = {},
                    onDismissCoachmark = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse_sort_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("browse_paste_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("file_row_more_Design_Plan.pdf").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Copy path").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `browse back clears selection before navigating up`() {
        var clearedSelection = 0
        var navigatedUp = 0
        val selectedState = mutableStateOf(setOf("/storage/emulated/0/Documents/a.txt"))
        var backDispatcher: androidx.activity.OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                BrowseScreen(
                    state = BrowseUiState(
                        currentPath = "/storage/emulated/0/Documents",
                        selectedPaths = selectedState.value,
                    ),
                    isExpandedScreen = false,
                    canNavigateUp = true,
                    onNavigateToPath = {},
                    onNavigateUp = { navigatedUp++ },
                    onCopyPathToClipboard = {},
                    onRefresh = {},
                    onChangeViewMode = {},
                    onChangeSort = {},
                    onToggleHidden = {},
                    onTogglePin = {},
                    onCreateFolder = {},
                    onEntryClick = {},
                    onToggleSelect = {},
                    onSelectAll = {},
                    onInvertSelection = {},
                    onClearSelection = {
                        clearedSelection++
                        selectedState.value = emptySet()
                    },
                    onCopySelected = {},
                    onMoveSelected = {},
                    onDeleteSelected = {},
                    onShareSelected = {},
                    onRenameEntry = { _, _ -> },
                    onDismissPreview = {},
                    onDismissCoachmark = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnUiThread { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, clearedSelection)
        assertEquals(0, navigatedUp)

        composeRule.runOnUiThread { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, navigatedUp)
    }

    @Test
    fun `settings about displays author Nguyen Thanh An`() {
        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                SettingsScreen(
                    state = SettingsUiState(appVersionName = "2.0.0", appVersionCode = 20000),
                    initialSubPage = SettingsSubPage.ABOUT,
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
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Nguyen Thanh An").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("wipe_all_data_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `startup snapshot persists onboarding and discovered features synchronously`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.nexo.filemanager.app.prefs.NexoPreferencesRepository(context)
        repo.clearAll()

        repo.completeOnboarding()
        repo.markFeatureDiscovered("home")

        val primed = repo.readStartupSnapshot()
        assertEquals(true, primed.isCachePrimed)
        assertEquals(true, primed.preferences.onboardingCompleted)
        assertEquals(setOf("home"), primed.preferences.discoveredFeatures)

        repo.resetOnboardingAndDiscovery()
        val reset = repo.readStartupSnapshot()
        assertEquals(false, reset.preferences.onboardingCompleted)
        assertEquals(emptySet<String>(), reset.preferences.discoveredFeatures)
    }

    @Test
    fun `settings trash restore all and clear all trigger callbacks`() {
        var restoredAll = 0
        var clearedAll = 0
        val item = com.nexo.filemanager.core.model.TrashEntry(
            id = 1L,
            originalPath = "/storage/emulated/0/Download/old.zip",
            trashPath = "/data/user/0/com.example/files/trash/old.zip",
            name = "old.zip",
            sizeBytes = 4096L,
            deletedAtMillis = 1765000000000L,
            isDirectory = false,
        )
        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                SettingsScreen(
                    state = SettingsUiState(trashEntries = listOf(item)),
                    initialSubPage = SettingsSubPage.TRASH,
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
                    onRestoreAllTrash = { restoredAll++ },
                    onClearAllTrash = { clearedAll++ },
                    onReplayOnboarding = {},
                    onWipeAllData = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trash_restore_all_button").assertIsDisplayed().performClick()
        assertEquals(1, restoredAll)

        composeRule.onNodeWithTag("trash_clear_all_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        // Confirm alert dialog Clear All action
        composeRule.onNodeWithText("Empty Trash?").assertIsDisplayed()
    }

    @Test
    fun `settings interface shows toolbar and folder color swatches`() {
        var selectedToolbar = ""
        var selectedFolder = ""
        composeRule.setContent {
            NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                SettingsScreen(
                    state = SettingsUiState(),
                    initialSubPage = SettingsSubPage.INTERFACE,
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
                    onSetToolbarColor = { selectedToolbar = it },
                    onSetFolderColor = { selectedFolder = it },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolbar_color_blue").performScrollTo().performClick()
        composeRule.onNodeWithTag("folder_color_purple").performScrollTo().performClick()
        assertEquals("Blue", selectedToolbar)
        assertEquals("Purple", selectedFolder)
    }
}
