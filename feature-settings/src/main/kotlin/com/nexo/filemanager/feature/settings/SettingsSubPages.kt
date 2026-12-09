package com.nexo.filemanager.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.ShizukuAccessStatus
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.ThemeMode
import java.io.File

@Composable
internal fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        NexoWorkspacePanel {
            content()
        }
    }
}

@Composable
internal fun SettingsRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
internal fun GeneralDetailPage(
    state: SettingsUiState,
    onSetSourceDirectory: (String) -> Unit,
    onSetExternalStorageAction: (String) -> Unit,
    onSetStorageOpenAction: (String) -> Unit,
    onSetFileOpenAction: (String) -> Unit,
    onSetConfirmBeforeCancel: (Boolean) -> Unit,
    onSetConfirmBeforeOverwrite: (Boolean) -> Unit,
    onSetBackButtonBehavior: (String) -> Unit,
    onSetDeleteAfterCompression: (Boolean) -> Unit,
    onSetInteractivePaste: (Boolean) -> Unit,
    onSetUseCustomArchiveDir: (Boolean) -> Unit,
    onSetArchiveDirectory: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_storage_config)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_source_dir)) },
                    supportingContent = { Text(state.sourceDirectory) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_ext_storage_action)) },
                    supportingContent = { Text(state.externalStorageAction) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("Browse", "Prompt").forEach { action ->
                                FilterChip(
                                    selected = state.externalStorageAction == action,
                                    onClick = { onSetExternalStorageAction(action) },
                                    label = { Text(action) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_file_open_action)) },
                    supportingContent = { Text(state.fileOpenAction) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("View", "Edit", "System").forEach { action ->
                                FilterChip(
                                    selected = state.fileOpenAction == action,
                                    onClick = { onSetFileOpenAction(action) },
                                    label = { Text(action) },
                                )
                            }
                        }
                    },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_operation_behavior)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_confirm_cancel)) },
                    trailingContent = { Switch(checked = state.confirmBeforeCancel, onCheckedChange = onSetConfirmBeforeCancel) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_confirm_overwrite)) },
                    trailingContent = { Switch(checked = state.confirmBeforeOverwrite, onCheckedChange = onSetConfirmBeforeOverwrite) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_back_behavior)) },
                    supportingContent = { Text(state.backButtonBehavior) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("Parent", "Root").forEach { beh ->
                                FilterChip(
                                    selected = state.backButtonBehavior == beh,
                                    onClick = { onSetBackButtonBehavior(beh) },
                                    label = { Text(beh) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_delete_after_comp)) },
                    trailingContent = { Switch(checked = state.deleteAfterCompression, onCheckedChange = onSetDeleteAfterCompression) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_interactive_paste)) },
                    trailingContent = { Switch(checked = state.interactivePaste, onCheckedChange = onSetInteractivePaste) },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_archive_storage)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_custom_archive_dir)) },
                    trailingContent = { Switch(checked = state.useCustomArchiveDir, onCheckedChange = onSetUseCustomArchiveDir) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_archive_dir)) },
                    supportingContent = { Text(state.archiveDirectory) },
                )
            }
        }
    }
}

@Composable
internal fun InterfaceDetailPage(
    state: SettingsUiState,
    onSetToolbarColor: (String) -> Unit,
    onSetFileIconTheme: (String) -> Unit,
    onSetFolderColor: (String) -> Unit,
    onSetShowFab: (Boolean) -> Unit,
    onSetTransparentAddButtons: (Boolean) -> Unit,
    onSetListItemSize: (String) -> Unit,
    onSetFontSize: (String) -> Unit,
    onSetBackgroundStyle: (String) -> Unit,
    onSetEnableAnimations: (Boolean) -> Unit,
    onSetEnableFastScroll: (Boolean) -> Unit,
    onSetShowFavoritesPanel: (Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_appearance)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_fab)) },
                    trailingContent = { Switch(checked = state.showFab, onCheckedChange = onSetShowFab) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_transparent_add)) },
                    trailingContent = { Switch(checked = state.transparentAddButtons, onCheckedChange = onSetTransparentAddButtons) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_list_item_size)) },
                    supportingContent = { Text(state.listItemSize) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("Compact", "Medium", "Expanded").forEach { size ->
                                FilterChip(
                                    selected = state.listItemSize == size,
                                    onClick = { onSetListItemSize(size) },
                                    label = { Text(size) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_font_size)) },
                    supportingContent = { Text(state.fontSize) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("Small", "Normal", "Large").forEach { font ->
                                FilterChip(
                                    selected = state.fontSize == font,
                                    onClick = { onSetFontSize(font) },
                                    label = { Text(font) },
                                )
                            }
                        }
                    },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_bg_effects)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_animations)) },
                    trailingContent = { Switch(checked = state.enableAnimations, onCheckedChange = onSetEnableAnimations) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_fast_scroll)) },
                    trailingContent = { Switch(checked = state.enableFastScroll, onCheckedChange = onSetEnableFastScroll) },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_additional_ui)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_favorites_panel)) },
                    trailingContent = { Switch(checked = state.showFavoritesPanel, onCheckedChange = onSetShowFavoritesPanel) },
                )
            }
        }
    }
}

@Composable
internal fun FileManagementDetailPage(
    state: SettingsUiState,
    onSetDefaultSortField: (String) -> Unit,
    onSetDefaultSortDirection: (String) -> Unit,
    onSetShowParentDirectory: (Boolean) -> Unit,
    onSetShowHiddenFiles: (Boolean) -> Unit,
    onSetDefaultViewMode: (String) -> Unit,
    onSetShowFileSize: (Boolean) -> Unit,
    onSetShowFileDate: (Boolean) -> Unit,
    onSetShowThumbnails: (Boolean) -> Unit,
    onSetPdfThumbnails: (Boolean) -> Unit,
    onSetVideoThumbnails: (Boolean) -> Unit,
    onSetMusicArtwork: (Boolean) -> Unit,
    onSetApkIcons: (Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_sorting)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_default_sort_field)) },
                    supportingContent = { Text(state.defaultSortField) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("NAME", "SIZE", "DATE").forEach { field ->
                                FilterChip(
                                    selected = state.defaultSortField == field,
                                    onClick = { onSetDefaultSortField(field) },
                                    label = { Text(field) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_sort_direction)) },
                    supportingContent = { Text(state.defaultSortDirection) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("ASCENDING", "DESCENDING").forEach { dir ->
                                FilterChip(
                                    selected = state.defaultSortDirection == dir,
                                    onClick = { onSetDefaultSortDirection(dir) },
                                    label = { Text(if (dir == "ASCENDING") "Asc" else "Desc") },
                                )
                            }
                        }
                    },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_directory_display)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_parent_dir)) },
                    trailingContent = { Switch(checked = state.showParentDirectory, onCheckedChange = onSetShowParentDirectory) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_hidden_files)) },
                    trailingContent = { Switch(checked = state.showHiddenFiles, onCheckedChange = onSetShowHiddenFiles) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_default_view_mode)) },
                    supportingContent = { Text(state.defaultViewMode) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("DETAILS", "GRID", "COLUMNS").forEach { mode ->
                                FilterChip(
                                    selected = state.defaultViewMode == mode,
                                    onClick = { onSetDefaultViewMode(mode) },
                                    label = { Text(mode) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_file_size)) },
                    trailingContent = { Switch(checked = state.showFileSize, onCheckedChange = onSetShowFileSize) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_file_date)) },
                    trailingContent = { Switch(checked = state.showFileDate, onCheckedChange = onSetShowFileDate) },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_thumbnails)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_thumbnails)) },
                    trailingContent = { Switch(checked = state.showThumbnails, onCheckedChange = onSetShowThumbnails) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_pdf_thumbnails)) },
                    trailingContent = { Switch(checked = state.pdfThumbnails, onCheckedChange = onSetPdfThumbnails) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_video_thumbnails)) },
                    trailingContent = { Switch(checked = state.videoThumbnails, onCheckedChange = onSetVideoThumbnails) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_music_artwork)) },
                    trailingContent = { Switch(checked = state.musicArtwork, onCheckedChange = onSetMusicArtwork) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_apk_icons)) },
                    trailingContent = { Switch(checked = state.apkIcons, onCheckedChange = onSetApkIcons) },
                )
            }
        }
    }
}

@Composable
internal fun CompressionDetailPage(
    state: SettingsUiState,
    onSetOpenFilesDirectlyFromArchive: (Boolean) -> Unit,
    onSetSevenZipCompressionLevel: (Int) -> Unit,
    onSetZipCompressionLevel: (Int) -> Unit,
    onSetForceAllCompressionLevels: (Boolean) -> Unit,
    onSetDefaultCharacterEncoding: (String) -> Unit,
    onSetCompressionParallelism: (Int) -> Unit,
    onSetSevenZipMethod: (String) -> Unit,
    onSetSolidCompression: (Boolean) -> Unit,
    onSetCombinePipelineOperations: (Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_general_archive)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_open_files_directly)) },
                    trailingContent = { Switch(checked = state.openFilesDirectlyFromArchive, onCheckedChange = onSetOpenFilesDirectlyFromArchive) },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_comp_levels)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_7z_level, state.sevenZipCompressionLevel)) },
                    supportingContent = {
                        Slider(
                            value = state.sevenZipCompressionLevel.toFloat(),
                            onValueChange = { onSetSevenZipCompressionLevel(it.toInt()) },
                            valueRange = 0f..9f,
                            steps = 8,
                        )
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_zip_level, state.zipCompressionLevel)) },
                    supportingContent = {
                        Slider(
                            value = state.zipCompressionLevel.toFloat(),
                            onValueChange = { onSetZipCompressionLevel(it.toInt()) },
                            valueRange = 0f..9f,
                            steps = 8,
                        )
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_force_all_levels)) },
                    trailingContent = { Switch(checked = state.forceAllCompressionLevels, onCheckedChange = onSetForceAllCompressionLevels) },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_perf_encoding)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_default_encoding)) },
                    supportingContent = { Text(state.defaultCharacterEncoding) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("UTF-8", "GBK").forEach { enc ->
                                FilterChip(
                                    selected = state.defaultCharacterEncoding == enc,
                                    onClick = { onSetDefaultCharacterEncoding(enc) },
                                    label = { Text(enc) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_parallelism, state.compressionParallelism)) },
                    supportingContent = {
                        Slider(
                            value = state.compressionParallelism.toFloat(),
                            onValueChange = { onSetCompressionParallelism(it.toInt()) },
                            valueRange = 1f..8f,
                            steps = 7,
                        )
                    },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_7z_advanced)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_comp_method)) },
                    supportingContent = { Text(state.sevenZipMethod) },
                    trailingContent = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("LZMA2", "LZMA").forEach { method ->
                                FilterChip(
                                    selected = state.sevenZipMethod == method,
                                    onClick = { onSetSevenZipMethod(method) },
                                    label = { Text(method) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_solid_comp)) },
                    trailingContent = { Switch(checked = state.solidCompression, onCheckedChange = onSetSolidCompression) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_combine_pipeline)) },
                    trailingContent = { Switch(checked = state.combinePipelineOperations, onCheckedChange = onSetCombinePipelineOperations) },
                )
            }
        }
    }
}

@Composable
internal fun AppearanceDetailPage(
    state: SettingsUiState,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onOpenLanguageDialog: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_theme_mode)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.themeMode == mode,
                                onClick = { onChangeThemeMode(mode) },
                                label = { Text(mode.name) },
                            )
                        }
                    }
                }
            }
        }
        item {
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_dynamic_color)) },
                    trailingContent = {
                        Switch(checked = state.dynamicColor, onCheckedChange = onToggleDynamicColor)
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_language)) },
                    supportingContent = {
                        val currentLang = SUPPORTED_LANGUAGES.firstOrNull { it.tag == state.selectedLanguageTag }?.displayName
                            ?: state.selectedLanguageTag
                        Text(currentLang)
                    },
                    modifier = Modifier
                        .clickable(onClick = onOpenLanguageDialog)
                        .testTag("settings_language_item"),
                )
            }
        }
    }
}

@Composable
internal fun IndexingDetailPage(
    state: SettingsUiState,
    onToggleVerifyCopy: (Boolean) -> Unit,
    onToggleBoostFrequent: (Boolean) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onRebuildIndex: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            NexoWorkspacePanel {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (state.indexProgress.isScanning) {
                            stringResource(R.string.index_scanning, state.indexProgress.indexedCount)
                        } else {
                            stringResource(R.string.index_ready, state.indexProgress.indexedCount)
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onClearCache, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_clear_cache))
                        }
                        Button(onClick = onRebuildIndex, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_rebuild_index))
                        }
                    }
                }
            }
        }
        item {
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_verify_copy)) },
                    trailingContent = { Switch(checked = state.verifyAfterCopy, onCheckedChange = onToggleVerifyCopy) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_boost_frequent)) },
                    trailingContent = { Switch(checked = state.boostFrequentSearch, onCheckedChange = onToggleBoostFrequent) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_search_history)) },
                    trailingContent = { Switch(checked = state.saveSearchHistory, onCheckedChange = onToggleSaveHistory) },
                )
            }
        }
    }
}

@Composable
internal fun AccessDetailPage(
    state: SettingsUiState,
    onGrantStoragePermission: () -> Unit,
    onAddSafFolder: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onToggleUseShizuku: (Boolean) -> Unit,
    onReplayOnboarding: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ShizukuSettingsCard(
                shizuku = state.shizukuStatus,
                onRequestPermission = onRequestShizukuPermission,
                onOpenShizukuApp = onOpenShizukuApp,
                onToggleUseShizuku = onToggleUseShizuku,
            )
        }
        item {
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_storage_permission)) },
                    supportingContent = {
                        Text(
                            if (state.hasStoragePermission) {
                                stringResource(R.string.settings_storage_granted)
                            } else {
                                stringResource(R.string.settings_storage_missing)
                            }
                        )
                    },
                    trailingContent = {
                        if (!state.hasStoragePermission) {
                            Button(onClick = onGrantStoragePermission) {
                                Text(stringResource(R.string.action_grant))
                            }
                        } else {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_saf_folder)) },
                    supportingContent = { Text(stringResource(R.string.settings_saf_desc)) },
                    trailingContent = {
                        OutlinedButton(onClick = onAddSafFolder) {
                            Text(stringResource(R.string.action_add_folder))
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_replay_onboarding)) },
                    trailingContent = {
                        OutlinedButton(onClick = onReplayOnboarding) {
                            Text(stringResource(R.string.action_start))
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun UpdatesDetailPage(
    state: SettingsUiState,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (UpdateStatus.UpdateAvailable) -> Unit,
    onInstallUpdate: (File) -> Unit,
    onClearUpdateCache: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            NexoWorkspacePanel {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.settings_update_channel),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        UpdateChannel.entries.forEach { ch ->
                            FilterChip(
                                selected = state.updateChannel == ch,
                                onClick = { onChangeUpdateChannel(ch) },
                                label = { Text(ch.name) },
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(stringResource(R.string.settings_current_version_label), style = MaterialTheme.typography.bodyMedium)
                            Text("v${state.appVersionName} (${state.appVersionCode})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = onCheckUpdates, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_check_updates))
                        }
                    }
                }
            }
        }
        item {
            NexoWorkspacePanel {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.settings_update_status_label), style = MaterialTheme.typography.titleSmall)
                    when (val status = state.updateStatus) {
                        is UpdateStatus.Idle -> {
                            Text(stringResource(R.string.settings_update_idle_tip), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        is UpdateStatus.Checking -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LinearProgressIndicator(modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.settings_update_checking))
                            }
                        }
                        is UpdateStatus.UpToDate -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.settings_update_up_to_date, status.currentVersionName))
                            }
                        }
                        is UpdateStatus.UpdateAvailable -> {
                            val currentLang = java.util.Locale.getDefault().language
                            val releaseNote = status.release.releaseNotes[if (currentLang == "vi") "vi" else "en"]
                                ?: status.release.releaseNotes.values.firstOrNull()
                                ?: ""
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.settings_update_new_version, status.release.versionName), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                if (releaseNote.isNotBlank()) {
                                    Text(releaseNote, style = MaterialTheme.typography.bodySmall)
                                }
                                Button(
                                    onClick = { onDownloadUpdate(status) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.settings_update_download_action))
                                }
                            }
                        }
                        is UpdateStatus.Downloading -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(stringResource(R.string.settings_update_downloading, (status.progress * 100).toInt()))
                                LinearProgressIndicator(progress = { status.progress }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        is UpdateStatus.ReadyToInstall -> {
                            Button(
                                onClick = { onInstallUpdate(File(status.localApkPath)) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            ) {
                                Icon(Icons.Rounded.InstallMobile, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.settings_update_install_action, status.release.versionName))
                            }
                        }
                        is UpdateStatus.Error -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.settings_update_error, status.message), color = MaterialTheme.colorScheme.error)
                                }
                                if (status.fallbackUrl.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { onOpenReleaseUrl(status.fallbackUrl) },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.settings_update_github_btn))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrashDetailPage(
    entries: List<TrashEntry>,
    onRestore: (TrashEntry) -> Unit,
    onDeleteForever: (TrashEntry) -> Unit,
) {
    if (entries.isEmpty()) {
        NexoEmptyOrErrorState(
            title = "Trash is Empty",
            subtitle = "Deleted files appear here before permanent removal.",
            icon = Icons.Rounded.DeleteOutline,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(entries, key = { it.originalPath }) { entry ->
                NexoWorkspacePanel {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = File(entry.originalPath).name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "${ByteSizeFormatter.format(entry.sizeBytes)} · Trashed on ${java.time.Instant.ofEpochMilli(entry.deletedAtMillis)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onRestore(entry) }) {
                            Icon(Icons.Rounded.Restore, contentDescription = "Restore", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { onDeleteForever(entry) }) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete Forever", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AboutDetailPage(
    state: SettingsUiState,
    onWipeConfirmRequest: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            NexoWorkspacePanel {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NexoBrandMark(modifier = Modifier.size(64.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Version ${state.appVersionName} (${state.appVersionCode})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Author: Nguyen Thanh An",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = stringResource(R.string.settings_app_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_wipe_data)) },
                    supportingContent = { Text(stringResource(R.string.settings_wipe_dialog_text)) },
                    trailingContent = {
                        Button(
                            onClick = onWipeConfirmRequest,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        ) {
                            Text(stringResource(R.string.settings_wipe_btn))
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun ShizukuSettingsCard(
    shizuku: ShizukuStatusSnapshot,
    onRequestPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onToggleUseShizuku: (Boolean) -> Unit,
) {
    NexoWorkspacePanel(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_shizuku_card"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = if (shizuku.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when (shizuku.status) {
                        ShizukuAccessStatus.READY -> stringResource(
                            R.string.settings_shizuku_status_ready,
                            shizuku.privilegeLabel,
                            shizuku.shizukuVersion,
                        )
                        ShizukuAccessStatus.PERMISSION_REQUIRED ->
                            stringResource(R.string.settings_shizuku_status_perm_needed)
                        ShizukuAccessStatus.PERMISSION_DENIED_PERMANENTLY ->
                            stringResource(R.string.settings_shizuku_status_perm_denied)
                        ShizukuAccessStatus.SERVICE_NOT_RUNNING ->
                            stringResource(R.string.settings_shizuku_status_not_running)
                        ShizukuAccessStatus.NOT_INSTALLED ->
                            stringResource(R.string.settings_shizuku_status_not_installed)
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.settings_shizuku_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            when (shizuku.status) {
                ShizukuAccessStatus.PERMISSION_REQUIRED -> {
                    Button(
                        onClick = onRequestPermission,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shizuku_request_button"),
                    ) {
                        Text(stringResource(R.string.settings_shizuku_request))
                    }
                }
                ShizukuAccessStatus.PERMISSION_DENIED_PERMANENTLY,
                ShizukuAccessStatus.SERVICE_NOT_RUNNING -> {
                    OutlinedButton(
                        onClick = onOpenShizukuApp,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shizuku_open_app_button"),
                    ) {
                        Text(stringResource(R.string.settings_shizuku_open_app))
                    }
                }
                ShizukuAccessStatus.NOT_INSTALLED -> {
                    OutlinedButton(
                        onClick = onOpenShizukuApp,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shizuku_open_app_button"),
                    ) {
                        Text(stringResource(R.string.settings_shizuku_get_app))
                    }
                }
                ShizukuAccessStatus.READY -> Unit
            }
            Spacer(Modifier.height(6.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_shizuku_use_toggle)) },
                trailingContent = {
                    Switch(
                        checked = shizuku.useShizuku,
                        enabled = shizuku.isGranted,
                        onCheckedChange = onToggleUseShizuku,
                        modifier = Modifier.testTag("shizuku_use_switch"),
                    )
                },
            )
        }
    }
}
