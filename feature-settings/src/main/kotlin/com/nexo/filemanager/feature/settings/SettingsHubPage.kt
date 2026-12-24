package com.nexo.filemanager.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun SettingsHubPage(
    state: SettingsUiState,
    searchQuery: String,
    indexProgressFlow: StateFlow<IndexProgress>?,
    storageBreakdownFlow: StateFlow<NexoStorageBreakdown>?,
    onNavigateToPage: (SettingsSubPage) -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onRefreshStorageBreakdown: () -> Unit,
    onToggleVerifyCopy: (Boolean) -> Unit,
    onOpenPluginCenter: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val palette = LocalNexoCategories.current
    val spacing = LocalNexoSpacing.current

    val titleGeneral = stringResource(R.string.settings_group_general)
    val titleInterface = stringResource(R.string.settings_group_interface)
    val titleFileMgmt = stringResource(R.string.settings_group_file_mgmt)
    val titleComp = stringResource(R.string.settings_group_compression)
    val titleLanguage = stringResource(R.string.settings_language)
    val titleIndexing = stringResource(R.string.settings_indexing)
    val titleNexoStorage = stringResource(R.string.settings_nexo_storage)
    val titleVerifyCopy = stringResource(R.string.settings_verify_copy)
    val titleAccess = stringResource(R.string.settings_access_permissions)
    val titleSecurity = stringResource(R.string.settings_security_section)
    val titlePluginCenter = stringResource(R.string.plugin_center_title)
    val titleFeatureFlags = stringResource(R.string.settings_feature_flags)
    val titleUpdates = stringResource(R.string.settings_updates)
    val titleTrash = stringResource(R.string.settings_open_trash)
    val titleAbout = stringResource(R.string.settings_about)
    val titleDevConsole = stringResource(R.string.dev_console_title)

    val q = searchQuery.trim().lowercase()
    fun matches(keywords: String) = q.isEmpty() || keywords.contains(q)

    val showGeneral = matches("${titleGeneral.lowercase()} general storage source directory overwrite cancel paste back archive chung lưu trữ nguồn ghi đè dán")
    val showInterface = matches("${titleInterface.lowercase()} interface appearance theme dark light dynamic color fab size font animation fast scroll favorites giao diện chủ đề màu động nút nổi cỡ chữ cuộn nhanh yêu thích")
    val showFileMgmt = matches("${titleFileMgmt.lowercase()} file management sort directory hidden parent view mode size date time thumbnail pdf video audio apk quản lý tệp sắp xếp ẩn dung lượng ngày giờ ảnh thu nhỏ")
    val showComp = matches("${titleComp.lowercase()} compression 7z zip encoding threads solid lzma2 archive nén giải nén mức nén đa luồng")
    val showLanguage = matches("${titleLanguage.lowercase()} language locale tiếng việt english ngôn ngữ")

    val showIndexing = matches("${titleIndexing.lowercase()} storage indexing cache search history boost rebuild chỉ mục đệm lịch sử tìm kiếm")
    val showNexoStorage = matches("${titleNexoStorage.lowercase()} nexo storage cache thumbnails archive preview database wal dung lượng bộ nhớ đệm ảnh thu nhỏ")
    val showVerifyCopy = matches("${titleVerifyCopy.lowercase()} verify copy checksum hash sao chép kiểm tra mã băm")
    val showAccess = matches("${titleAccess.lowercase()} access permissions shizuku storage saf folder onboarding quyền truy cập bộ nhớ hướng dẫn")
    val showSecurity = matches("${titleSecurity.lowercase()} security pin lock biometric fingerprint recovery question vault auto lock bảo mật khóa vân tay két an toàn")
    val showPluginCenter = matches("${titlePluginCenter.lowercase()} plugin plugins extension web server php sqlite analyzer wifi transfer lan vault app manager trung tâm tiện ích máy chủ")
    val showFeatureFlags = matches("${titleFeatureFlags.lowercase()} feature flags experimental archive nxvault nl search undo journal cleanup cờ tính năng thử nghiệm")

    val showUpdates = matches("${titleUpdates.lowercase()} updates channel github beta stable download apk cập nhật kênh tải")
    val showTrash = matches("${titleTrash.lowercase()} trash delete restore retention thùng rác xóa khôi phục")
    val showAbout = matches("${titleAbout.lowercase()} about author nguyen thanh an version license benchmark wipe data reset giới thiệu tác giả phiên bản xóa dữ liệu giấy phép")
    val showDevConsole = state.developerModeUnlocked && matches("${titleDevConsole.lowercase()} developer console terminal adb shizuku logcat font hacker macro nhà phát triển")

    val showWorkspaceCard = showGeneral || showInterface || showFileMgmt || showComp || showLanguage
    val showSystemCard = showIndexing || showNexoStorage || showVerifyCopy || showAccess || showSecurity || showPluginCenter || showFeatureFlags || showDevConsole
    val showAppCard = showUpdates || showTrash || showAbout

    val currentLang = languageDisplayName(state.selectedLanguageTag)
    val dividerColor = surfaces.subtleBorder.copy(alpha = 0.5f)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showWorkspaceCard) {
            item(key = "group_workspace") {
                SettingsGroupCard(title = stringResource(R.string.settings_hub_workspace)) {
                    var hasPrev = false
                    if (showGeneral) {
                        hasPrev = true
                        SettingsRow(
                            icon = Icons.Rounded.Settings,
                            iconTint = MaterialTheme.colorScheme.primary,
                            title = titleGeneral,
                            subtitle = state.sourceDirectory,
                            onClick = { onNavigateToPage(SettingsSubPage.GENERAL) },
                            trailing = { Chevron() },
                        )
                    }
                    if (showInterface) {
                        if (hasPrev) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        hasPrev = true
                        SettingsRow(
                            icon = Icons.Rounded.Palette,
                            iconTint = palette.archiveTint,
                            title = titleInterface,
                            subtitle = "${themeModeLabel(state.themeMode)} · ${listItemSizeLabel(state.listItemSize)} · ${fontSizeLabel(state.fontSize)}",
                            onClick = { onNavigateToPage(SettingsSubPage.INTERFACE) },
                            trailing = { Chevron() },
                        )
                    }
                    if (showFileMgmt) {
                        if (hasPrev) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        hasPrev = true
                        SettingsRow(
                            icon = Icons.Rounded.Storage,
                            iconTint = palette.docTint,
                            title = titleFileMgmt,
                            subtitle = "${viewModeLabel(state.defaultViewMode)} · ${sortFieldKeyLabel(state.defaultSortField)}",
                            onClick = { onNavigateToPage(SettingsSubPage.FILE_MANAGEMENT) },
                            trailing = { Chevron() },
                        )
                    }
                    if (showComp) {
                        if (hasPrev) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        hasPrev = true
                        SettingsRow(
                            icon = Icons.Rounded.Download,
                            iconTint = palette.codeTint,
                            title = titleComp,
                            subtitle = "ZIP L${state.zipCompressionLevel} · 7z L${state.sevenZipCompressionLevel} (${state.sevenZipMethod})",
                            onClick = { onNavigateToPage(SettingsSubPage.COMPRESSION) },
                            trailing = { Chevron() },
                        )
                    }
                    if (showLanguage) {
                        if (hasPrev) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        SettingsRow(
                            icon = Icons.Rounded.Language,
                            iconTint = palette.docTint,
                            title = titleLanguage,
                            subtitle = currentLang,
                            onClick = onOpenLanguageDialog,
                            trailing = { Chevron() },
                            modifier = Modifier.testTag("settings_language_item"),
                        )
                    }
                }
            }
        }

        if (showSystemCard) {
            item(key = "group_system") {
                SettingsGroupCard(title = stringResource(R.string.settings_hub_system)) {
                    var hasPrev = false
                    if (showIndexing) {
                        hasPrev = true
                        IndexingHubSettingsRow(
                            title = titleIndexing,
                            fallbackProgress = state.indexProgress,
                            indexProgressFlow = indexProgressFlow,
                            onClick = { onNavigateToPage(SettingsSubPage.INDEXING) },
                        )
                    }
                    if (showNexoStorage) {
                        if (hasPrev) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        hasPrev = true
                        NexoStorageHubSettingsRow(
                            title = titleNexoStorage,
                            tint = palette.imageTint,
                            fallbackBreakdown = state.storageBreakdown,
                            storageBreakdownFlow = storageBreakdownFlow,
                            onClick = {
                                onRefreshStorageBreakdown()
                                onNavigateToPage(SettingsSubPage.NEXO_STORAGE)
                            },
                        )
                    }
                    if (showVerifyCopy) {
                        if (hasPrev) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        hasPrev = true
                        SettingsRow(
                            icon = Icons.Rounded.VerifiedUser,
                            iconTint = palette.apkTint,
                            title = titleVerifyCopy,
                            trailing = {
                                Switch(
                                    checked = state.verifyAfterCopy,
                                    onCheckedChange = onToggleVerifyCopy,
                                )
                            },
                        )
                    }
                    if (showAccess) {
                        if (hasPrev) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        val shizukuSummary = if (state.shizukuStatus.isActive) {
                            stringResource(R.string.home_shizuku_active)
                        } else {
                            stringResource(R.string.home_shizuku_setup)
                        }
                        val storageSummary = if (state.hasStoragePermission) {
                            stringResource(R.string.settings_storage_granted)
                        } else {
                            stringResource(R.string.settings_storage_missing)
                        }
                        SettingsRow(
                            icon = Icons.Rounded.Security,
                            iconTint = MaterialTheme.colorScheme.primary,
                            title = titleAccess,
                            subtitle = "$storageSummary · $shizukuSummary",
                            onClick = { onNavigateToPage(SettingsSubPage.ACCESS) },
                            trailing = { Chevron() },
                            modifier = Modifier.testTag("settings_shizuku_card"),
                        )
                    }
                    if (showSecurity) {
                        if (hasPrev || showAccess) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        SettingsRow(
                            icon = Icons.Rounded.Lock,
                            iconTint = palette.codeTint,
                            title = titleSecurity,
                            subtitle = stringResource(R.string.settings_security_desc),
                            onClick = { onNavigateToPage(SettingsSubPage.SECURITY) },
                            trailing = { Chevron() },
                            modifier = Modifier.testTag("settings_security_card"),
                        )
                    }
                    if (showPluginCenter) {
                        if (hasPrev || showAccess || showSecurity) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        SettingsRow(
                            icon = Icons.Rounded.Extension,
                            iconTint = MaterialTheme.colorScheme.primary,
                            title = titlePluginCenter,
                            subtitle = stringResource(
                                R.string.plugin_center_summary,
                                state.enabledPluginCount,
                                state.totalPluginCount,
                            ),
                            onClick = onOpenPluginCenter,
                            trailing = { Chevron() },
                            modifier = Modifier.testTag("settings_plugin_center_card"),
                        )
                    }
                    if (showFeatureFlags) {
                        if (hasPrev || showAccess || showSecurity || showPluginCenter) {
                            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        }
                        SettingsRow(
                            icon = Icons.Rounded.Science,
                            iconTint = MaterialTheme.colorScheme.tertiary,
                            title = titleFeatureFlags,
                            subtitle = stringResource(R.string.settings_feature_flags_sub),
                            onClick = { onNavigateToPage(SettingsSubPage.FEATURE_FLAGS) },
                            trailing = { Chevron() },
                            modifier = Modifier.testTag("settings_feature_flags_card"),
                        )
                    }
                    if (showDevConsole) {
                        if (hasPrev || showAccess || showSecurity || showPluginCenter || showFeatureFlags) {
                            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        }
                        SettingsRow(
                            icon = Icons.Rounded.Terminal,
                            iconTint = MaterialTheme.colorScheme.primary,
                            title = titleDevConsole,
                            subtitle = stringResource(R.string.dev_console_subtitle),
                            onClick = { onNavigateToPage(SettingsSubPage.DEVELOPER_CONSOLE) },
                            trailing = { Chevron() },
                            modifier = Modifier.testTag("settings_dev_console_card"),
                        )
                    }
                }
            }
        }

        if (showAppCard) {
            item(key = "group_application") {
                val channelLabel = updateChannelLabel(state.updateChannel)
                val updateSubtitle = when (val upd = state.updateStatus) {
                    is UpdateStatus.UpdateAvailable ->
                        stringResource(R.string.settings_update_sub_avail, upd.release.versionName, channelLabel)
                    is UpdateStatus.ReadyToInstall ->
                        stringResource(R.string.settings_update_sub_ready, upd.release.versionName)
                    is UpdateStatus.Downloading ->
                        stringResource(R.string.settings_update_sub_downloading, (upd.progress * 100).toInt())
                    is UpdateStatus.UpToDate ->
                        stringResource(R.string.settings_update_sub_uptodate, channelLabel)
                    else -> "$channelLabel · v${state.appVersionName}"
                }
                SettingsGroupCard(title = stringResource(R.string.settings_app_section)) {
                    var hasPrev = false
                    if (showUpdates) {
                        hasPrev = true
                        SettingsRow(
                            icon = Icons.Rounded.SystemUpdate,
                            iconTint = palette.codeTint,
                            title = titleUpdates,
                            subtitle = updateSubtitle,
                            onClick = { onNavigateToPage(SettingsSubPage.UPDATES) },
                            trailing = { Chevron() },
                            modifier = Modifier.testTag("check_updates_button"),
                        )
                    }
                    if (showTrash) {
                        if (hasPrev) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        hasPrev = true
                        SettingsRow(
                            icon = Icons.Rounded.DeleteOutline,
                            iconTint = palette.audioTint,
                            title = titleTrash,
                            subtitle = if (state.trashRetentionDays > 0) {
                                stringResource(
                                    R.string.settings_trash_summary,
                                    state.trashEntries.size,
                                    state.trashRetentionDays,
                                )
                            } else {
                                "${state.trashEntries.size} · ${stringResource(R.string.trash_retention_never)}"
                            },
                            onClick = { onNavigateToPage(SettingsSubPage.TRASH) },
                            trailing = { Chevron() },
                            modifier = Modifier.testTag("settings_open_trash"),
                        )
                    }
                    if (showAbout) {
                        if (hasPrev) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                        SettingsRow(
                            icon = Icons.Rounded.Info,
                            iconTint = MaterialTheme.colorScheme.primary,
                            title = titleAbout,
                            subtitle = "${stringResource(R.string.settings_author_name)} · v${state.appVersionName}",
                            onClick = { onNavigateToPage(SettingsSubPage.ABOUT) },
                            trailing = { Chevron() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsLanguageDialog(
    selectedLanguageTag: String,
    onSelectLanguage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_language)) },
        text = {
            LazyColumn(modifier = Modifier.height(320.dp)) {
                items(SUPPORTED_LANGUAGES, key = { it.tag }) { lang ->
                    ListItem(
                        headlineContent = { Text(languageDisplayName(lang.tag)) },
                        trailingContent = if (lang.tag == selectedLanguageTag) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                        } else null,
                        modifier = Modifier.clickable {
                            onSelectLanguage(lang.tag)
                            onDismiss()
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
private fun Chevron() {
    Icon(
        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
    )
}

@Composable
private fun IndexingHubSettingsRow(
    title: String,
    fallbackProgress: IndexProgress,
    indexProgressFlow: StateFlow<IndexProgress>?,
    onClick: () -> Unit,
) {
    val progress = if (indexProgressFlow != null) {
        indexProgressFlow.collectAsStateWithLifecycle().value
    } else {
        fallbackProgress
    }
    val subtitle = if (progress.isScanning) {
        stringResource(R.string.index_scanning, progress.indexedCount)
    } else {
        stringResource(R.string.index_ready, progress.indexedCount)
    }
    SettingsRow(
        icon = Icons.Rounded.Search,
        iconTint = MaterialTheme.colorScheme.primary,
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        trailing = { Chevron() },
        modifier = Modifier.testTag("settings_indexing_card"),
    )
}

@Composable
private fun NexoStorageHubSettingsRow(
    title: String,
    tint: Color,
    fallbackBreakdown: NexoStorageBreakdown,
    storageBreakdownFlow: StateFlow<NexoStorageBreakdown>?,
    onClick: () -> Unit,
) {
    val breakdown = if (storageBreakdownFlow != null) {
        storageBreakdownFlow.collectAsStateWithLifecycle().value
    } else {
        fallbackBreakdown
    }
    val subtitle = if (breakdown.isLoading && breakdown.totalManagedBytes == 0L) {
        stringResource(R.string.settings_nexo_storage_desc)
    } else {
        stringResource(
            R.string.settings_nexo_storage_summary,
            ByteSizeFormatter.format(breakdown.totalManagedBytes),
            ByteSizeFormatter.format(breakdown.sharedRegenerableBytes),
            ByteSizeFormatter.format(breakdown.sharedBudgetLimitBytes),
        )
    }
    SettingsRow(
        icon = Icons.Rounded.Storage,
        iconTint = tint,
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        trailing = { Chevron() },
        modifier = Modifier.testTag("settings_nexo_storage_card"),
    )
}
