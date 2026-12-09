package com.nexo.filemanager.feature.settings

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.NexoTheme
import com.nexo.filemanager.designsystem.theme.ThemeMode
import java.io.File

enum class SettingsSubPage {
    HUB,
    APPEARANCE,
    INDEXING,
    ACCESS,
    UPDATES,
    TRASH,
    ABOUT,
}

data class AppLanguageOption(val tag: String, val displayName: String)

val SUPPORTED_LANGUAGES = listOf(
    AppLanguageOption("", "System Default"),
    AppLanguageOption("vi", "Tiếng Việt"),
    AppLanguageOption("en", "English"),
    AppLanguageOption("in", "Bahasa Indonesia"),
    AppLanguageOption("es", "Español"),
    AppLanguageOption("fr", "Français"),
    AppLanguageOption("de", "Deutsch"),
    AppLanguageOption("ja", "日本語"),
    AppLanguageOption("ko", "한국어"),
    AppLanguageOption("zh-CN", "简体中文"),
    AppLanguageOption("pt-BR", "Português (Brasil)"),
)

@Immutable
data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val selectedLanguageTag: String = "",
    val verifyAfterCopy: Boolean = false,
    val boostFrequentSearch: Boolean = true,
    val saveSearchHistory: Boolean = true,
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    val updateStatus: UpdateStatus = UpdateStatus.Idle,
    val appVersionName: String = "1.0.0",
    val appVersionCode: Int = 10000,
    val trashEntries: List<TrashEntry> = emptyList(),
    val trashRetentionDays: Int = 14,
    val shizukuStatus: ShizukuStatusSnapshot = ShizukuStatusSnapshot(),
    val indexProgress: IndexProgress = IndexProgress(),
    val hasStoragePermission: Boolean = true,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onChangeLanguage: (String) -> Unit,
    onToggleVerifyCopy: (Boolean) -> Unit,
    onToggleBoostFrequent: (Boolean) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onRebuildIndex: () -> Unit,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (UpdateStatus.UpdateAvailable) -> Unit,
    onInstallUpdate: (File) -> Unit,
    onRestoreTrashEntry: (TrashEntry) -> Unit,
    onDeleteTrashForever: (TrashEntry) -> Unit,
    onReplayOnboarding: () -> Unit,
    onWipeAllData: () -> Unit,
    onRequestShizukuPermission: () -> Unit = {},
    onOpenShizukuApp: () -> Unit = {},
    onToggleUseShizuku: (Boolean) -> Unit = {},
    onGrantStoragePermission: () -> Unit = {},
    onAddSafFolder: () -> Unit = {},
    onClearUpdateCache: () -> Unit = {},
    onOpenReleaseUrl: (String) -> Unit = {},
    initialSubPage: SettingsSubPage = SettingsSubPage.HUB,
    modifier: Modifier = Modifier,
) {
    val surfaces = LocalNexoSurfaces.current
    val palette = LocalNexoCategories.current

    var activePage by rememberSaveable { mutableStateOf(initialSubPage) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }

    // Back priority inside Settings: Dialogs -> Search field -> SubPage back to Hub -> Exit Settings
    BackHandler(enabled = showLanguageDialog) { showLanguageDialog = false }
    BackHandler(enabled = showWipeConfirm) { showWipeConfirm = false }
    BackHandler(enabled = searchOpen && !showLanguageDialog && !showWipeConfirm) {
        searchOpen = false
        searchQuery = ""
    }
    BackHandler(enabled = activePage != SettingsSubPage.HUB && !showLanguageDialog && !showWipeConfirm) {
        activePage = SettingsSubPage.HUB
    }

    val topBarTitle = when (activePage) {
        SettingsSubPage.HUB -> stringResource(R.string.settings_title)
        SettingsSubPage.APPEARANCE -> stringResource(R.string.settings_appearance)
        SettingsSubPage.INDEXING -> stringResource(R.string.settings_indexing)
        SettingsSubPage.ACCESS -> stringResource(R.string.settings_access_permissions)
        SettingsSubPage.UPDATES -> stringResource(R.string.settings_updates)
        SettingsSubPage.TRASH -> stringResource(R.string.settings_trash)
        SettingsSubPage.ABOUT -> stringResource(R.string.settings_about_title)
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Text(
                        text = topBarTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (activePage != SettingsSubPage.HUB) {
                                activePage = SettingsSubPage.HUB
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (activePage == SettingsSubPage.HUB) {
                        IconButton(
                            onClick = {
                                searchOpen = !searchOpen
                                if (!searchOpen) searchQuery = ""
                            },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.nav_search))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (activePage == SettingsSubPage.HUB) {
                AnimatedVisibility(visible = searchOpen) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.settings_search_hint)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }

            when (activePage) {
                SettingsSubPage.HUB -> {
                    val q = searchQuery.trim().lowercase()
                    val showAppearance = q.isEmpty() || "appearance theme dynamic language".contains(q)
                    val showIndexing = q.isEmpty() || "storage indexing cache verify copy search".contains(q)
                    val showAccess = q.isEmpty() || "access permissions shizuku storage saf".contains(q)
                    val showUpdates = q.isEmpty() || "updates channel github beta stable".contains(q)
                    val showApp = q.isEmpty() || "application trash about author nguyen thanh an wipe".contains(q)

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (showAppearance) {
                            item(key = "group_appearance") {
                                SettingsGroupCard(title = stringResource(R.string.settings_appearance)) {
                                    SettingsRow(
                                        icon = Icons.Rounded.DarkMode,
                                        iconTint = MaterialTheme.colorScheme.primary,
                                        title = stringResource(R.string.settings_theme_mode),
                                        subtitle = state.themeMode.name,
                                        onClick = { activePage = SettingsSubPage.APPEARANCE },
                                        trailing = { Chevron() },
                                    )
                                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.5f))
                                    SettingsRow(
                                        icon = Icons.Rounded.Palette,
                                        iconTint = palette.archiveTint,
                                        title = stringResource(R.string.settings_dynamic_color),
                                        trailing = {
                                            Switch(
                                                checked = state.dynamicColor,
                                                onCheckedChange = onToggleDynamicColor,
                                            )
                                        },
                                    )
                                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.5f))
                                    val currentLang = SUPPORTED_LANGUAGES.firstOrNull { it.tag == state.selectedLanguageTag }?.displayName
                                        ?: state.selectedLanguageTag
                                    SettingsRow(
                                        icon = Icons.Rounded.Language,
                                        iconTint = palette.docTint,
                                        title = stringResource(R.string.settings_language),
                                        subtitle = currentLang,
                                        onClick = { showLanguageDialog = true },
                                        trailing = { Chevron() },
                                        modifier = Modifier.testTag("settings_language_item"),
                                    )
                                }
                            }
                        }

                        if (showIndexing) {
                            item(key = "group_indexing") {
                                SettingsGroupCard(title = stringResource(R.string.settings_indexing)) {
                                    SettingsRow(
                                        icon = Icons.Rounded.Storage,
                                        iconTint = MaterialTheme.colorScheme.primary,
                                        title = stringResource(R.string.settings_rebuild_index),
                                        subtitle = stringResource(R.string.index_ready, state.indexProgress.indexedCount),
                                        onClick = { activePage = SettingsSubPage.INDEXING },
                                        trailing = { Chevron() },
                                    )
                                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.5f))
                                    SettingsRow(
                                        icon = Icons.Rounded.Cached,
                                        iconTint = palette.codeTint,
                                        title = stringResource(R.string.settings_clear_cache),
                                        onClick = onClearCache,
                                        trailing = { Chevron() },
                                    )
                                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.5f))
                                    SettingsRow(
                                        icon = Icons.Rounded.VerifiedUser,
                                        iconTint = palette.apkTint,
                                        title = stringResource(R.string.settings_verify_copy),
                                        trailing = {
                                            Switch(
                                                checked = state.verifyAfterCopy,
                                                onCheckedChange = onToggleVerifyCopy,
                                            )
                                        },
                                    )
                                }
                            }
                        }

                        if (showAccess) {
                            item(key = "group_access") {
                                SettingsGroupCard(title = stringResource(R.string.settings_access_permissions)) {
                                    SettingsRow(
                                        icon = Icons.Rounded.Security,
                                        iconTint = MaterialTheme.colorScheme.primary,
                                        title = stringResource(R.string.settings_shizuku_section),
                                        subtitle = if (state.shizukuStatus.isActive) {
                                            stringResource(R.string.home_shizuku_active)
                                        } else {
                                            stringResource(R.string.home_shizuku_setup)
                                        },
                                        onClick = { activePage = SettingsSubPage.ACCESS },
                                        trailing = { Chevron() },
                                        modifier = Modifier.testTag("settings_shizuku_card"),
                                    )
                                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.5f))
                                    SettingsRow(
                                        icon = Icons.Rounded.FolderShared,
                                        iconTint = palette.docTint,
                                        title = stringResource(R.string.settings_storage_permission),
                                        subtitle = if (state.hasStoragePermission) {
                                            stringResource(R.string.settings_storage_granted)
                                        } else {
                                            stringResource(R.string.settings_storage_missing)
                                        },
                                        onClick = { activePage = SettingsSubPage.ACCESS },
                                        trailing = {
                                            if (state.hasStoragePermission) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            } else {
                                                Chevron()
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        if (showUpdates) {
                            item(key = "group_updates") {
                                val updateSubtitle = when (val upd = state.updateStatus) {
                                    is UpdateStatus.UpdateAvailable -> "${upd.release.versionName} available · ${state.updateChannel.name}"
                                    is UpdateStatus.ReadyToInstall -> "Ready to install: ${upd.release.versionName}"
                                    is UpdateStatus.Downloading -> "Downloading ${(upd.progress * 100).toInt()}%"
                                    is UpdateStatus.UpToDate -> "Up to date · ${state.updateChannel.name}"
                                    else -> "${state.updateChannel.name} · v${state.appVersionName}"
                                }
                                SettingsGroupCard(title = stringResource(R.string.settings_updates)) {
                                    SettingsRow(
                                        icon = Icons.Rounded.SystemUpdate,
                                        iconTint = palette.codeTint,
                                        title = stringResource(R.string.settings_update_channel),
                                        subtitle = updateSubtitle,
                                        onClick = { activePage = SettingsSubPage.UPDATES },
                                        trailing = { Chevron() },
                                    )
                                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.5f))
                                    SettingsRow(
                                        icon = Icons.Rounded.Refresh,
                                        iconTint = MaterialTheme.colorScheme.primary,
                                        title = stringResource(R.string.settings_check_updates),
                                        onClick = {
                                            activePage = SettingsSubPage.UPDATES
                                            onCheckUpdates()
                                        },
                                        trailing = { Chevron() },
                                        modifier = Modifier.testTag("check_updates_button"),
                                    )
                                }
                            }
                        }

                        if (showApp) {
                            item(key = "group_application") {
                                SettingsGroupCard(title = stringResource(R.string.settings_app_section)) {
                                    SettingsRow(
                                        icon = Icons.Rounded.DeleteOutline,
                                        iconTint = palette.audioTint,
                                        title = stringResource(R.string.settings_open_trash),
                                        subtitle = "${state.trashEntries.size} items · Auto-clean ${state.trashRetentionDays}d",
                                        onClick = { activePage = SettingsSubPage.TRASH },
                                        trailing = { Chevron() },
                                        modifier = Modifier.testTag("settings_open_trash"),
                                    )
                                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder.copy(alpha = 0.5f))
                                    SettingsRow(
                                        icon = Icons.Rounded.Info,
                                        iconTint = MaterialTheme.colorScheme.primary,
                                        title = stringResource(R.string.settings_about),
                                        subtitle = "${stringResource(R.string.settings_author_name)} · v${state.appVersionName}",
                                        onClick = { activePage = SettingsSubPage.ABOUT },
                                        trailing = { Chevron() },
                                    )
                                }
                            }
                        }
                    }
                }
                SettingsSubPage.APPEARANCE -> AppearanceDetailPage(
                    state = state,
                    onChangeThemeMode = onChangeThemeMode,
                    onToggleDynamicColor = onToggleDynamicColor,
                    onOpenLanguageDialog = { showLanguageDialog = true },
                )
                SettingsSubPage.INDEXING -> IndexingDetailPage(
                    state = state,
                    onToggleVerifyCopy = onToggleVerifyCopy,
                    onToggleBoostFrequent = onToggleBoostFrequent,
                    onToggleSaveHistory = onToggleSaveHistory,
                    onClearCache = onClearCache,
                    onRebuildIndex = onRebuildIndex,
                )
                SettingsSubPage.ACCESS -> AccessDetailPage(
                    state = state,
                    onGrantStoragePermission = onGrantStoragePermission,
                    onAddSafFolder = onAddSafFolder,
                    onRequestShizukuPermission = onRequestShizukuPermission,
                    onOpenShizukuApp = onOpenShizukuApp,
                    onToggleUseShizuku = onToggleUseShizuku,
                    onReplayOnboarding = onReplayOnboarding,
                )
                SettingsSubPage.UPDATES -> UpdatesDetailPage(
                    state = state,
                    onChangeUpdateChannel = onChangeUpdateChannel,
                    onCheckUpdates = onCheckUpdates,
                    onDownloadUpdate = onDownloadUpdate,
                    onInstallUpdate = onInstallUpdate,
                    onClearUpdateCache = onClearUpdateCache,
                    onOpenReleaseUrl = onOpenReleaseUrl,
                )
                SettingsSubPage.TRASH -> TrashDetailPage(
                    entries = state.trashEntries,
                    onRestore = onRestoreTrashEntry,
                    onDeleteForever = onDeleteTrashForever,
                )
                SettingsSubPage.ABOUT -> AboutDetailPage(
                    state = state,
                    onWipeConfirmRequest = { showWipeConfirm = true },
                )
            }
        }
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(SUPPORTED_LANGUAGES, key = { it.tag }) { lang ->
                        ListItem(
                            headlineContent = { Text(lang.displayName) },
                            trailingContent = if (lang.tag == state.selectedLanguageTag) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                            } else null,
                            modifier = Modifier.clickable {
                                onChangeLanguage(lang.tag)
                                showLanguageDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text(stringResource(R.string.settings_wipe_data)) },
            text = { Text("This permanently deletes the local index, search history, preferences, and trash items.") },
            confirmButton = {
                Button(
                    onClick = {
                        onWipeAllData()
                        showWipeConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun Chevron() {
    Icon(
        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp),
    )
}

@Preview(name = "Settings Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    NexoTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        SettingsScreen(
            state = SettingsUiState(),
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
