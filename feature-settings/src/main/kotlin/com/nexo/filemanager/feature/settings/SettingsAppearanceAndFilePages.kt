package com.nexo.filemanager.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.clickable
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.HackerAccentVariant
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.ThemeMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InterfaceDetailPage(
    state: SettingsUiState,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onSetToolbarColor: (String) -> Unit,
    onSetFileIconTheme: (String) -> Unit,
    onSetFolderColor: (String) -> Unit,
    onSetShowFab: (Boolean) -> Unit,
    onSetTransparentAddButtons: (Boolean) -> Unit,
    onSetListItemSize: (String) -> Unit,
    onSetFontSize: (String) -> Unit,
    onSetHackerAccentVariant: (String) -> Unit = {},
    onSetHackerCursorEnabled: (Boolean) -> Unit = {},
    onSetBackgroundStyle: (String) -> Unit,
    onSetEnableAnimations: (Boolean) -> Unit,
    onSetEnableFastScroll: (Boolean) -> Unit,
    onSetShowFavoritesPanel: (Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_appearance)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_theme_mode)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries
                                .filter { it != ThemeMode.HACKER || state.developerModeUnlocked || state.themeMode == ThemeMode.HACKER }
                                .forEach { mode ->
                                    FilterChip(
                                        selected = state.themeMode == mode,
                                        onClick = { onChangeThemeMode(mode) },
                                        label = { Text(themeModeLabel(mode)) },
                                    )
                                }
                        }
                    },
                )
                if (state.themeMode == ThemeMode.HACKER) {
                    HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_hacker_variant)) },
                        supportingContent = {
                            val selectedVariant = HackerAccentVariant.fromToken(state.hackerAccentVariant)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HackerAccentVariant.entries.forEach { variant ->
                                    FilterChip(
                                        selected = selectedVariant == variant,
                                        onClick = { onSetHackerAccentVariant(variant.storageToken) },
                                        label = {
                                            Text(
                                                when (variant) {
                                                    HackerAccentVariant.GREEN -> stringResource(R.string.settings_hacker_green)
                                                    HackerAccentVariant.AMBER -> stringResource(R.string.settings_hacker_amber)
                                                    HackerAccentVariant.CYAN -> stringResource(R.string.settings_hacker_cyan)
                                                },
                                            )
                                        },
                                    )
                                }
                            }
                        },
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_hacker_cursor)) },
                        trailingContent = {
                            Switch(checked = state.hackerCursorEnabled, onCheckedChange = onSetHackerCursorEnabled)
                        },
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_dynamic_color)) },
                    trailingContent = { Switch(checked = state.dynamicColor, onCheckedChange = onToggleDynamicColor) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_toolbar_color)) },
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_toolbar_color_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ColorSwatchRow(
                                options = listOf(
                                    "Default" to Color(0xFF14E0D0),
                                    "Cyan" to Color(0xFF00BCD4),
                                    "Blue" to Color(0xFF2563EB),
                                    "Green" to Color(0xFF16A34A),
                                    "Amber" to Color(0xFFD97706),
                                    "Orange" to Color(0xFFEA580C),
                                    "Purple" to Color(0xFF7C3AED),
                                    "Red" to Color(0xFFDC2626),
                                    "Pink" to Color(0xFFDB2777),
                                    "Teal" to Color(0xFF0D9488),
                                ),
                                selectedKey = state.toolbarColor,
                                onSelect = onSetToolbarColor,
                                testTagPrefix = "toolbar_color",
                                isFolderSwatch = false,
                            )
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_folder_color)) },
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_folder_color_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ColorSwatchRow(
                                options = listOf(
                                    "Default" to Color(0xFFF6BD41),
                                    "Cyan" to Color(0xFF22D3EE),
                                    "Blue" to Color(0xFF60A5FA),
                                    "Green" to Color(0xFF4ADE80),
                                    "Amber" to Color(0xFFFBBF24),
                                    "Orange" to Color(0xFFFB923C),
                                    "Purple" to Color(0xFFA78BFA),
                                    "Red" to Color(0xFFF87171),
                                    "Teal" to Color(0xFF2DD4BF),
                                ),
                                selectedKey = state.folderColor,
                                onSelect = onSetFolderColor,
                                testTagPrefix = "folder_color",
                                isFolderSwatch = true,
                            )
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_icon_style)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "Modern" to R.string.settings_icon_style_modern,
                                "Classic" to R.string.settings_icon_style_classic,
                                "Minimal" to R.string.settings_icon_style_minimal,
                            ).forEach { (key, labelRes) ->
                                FilterChip(
                                    selected = state.fileIconTheme.equals(key, ignoreCase = true),
                                    onClick = { onSetFileIconTheme(key) },
                                    label = { Text(stringResource(labelRes)) },
                                    modifier = Modifier.testTag("icon_style_$key"),
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_language)) },
                    supportingContent = {
                        Text(languageDisplayName(state.selectedLanguageTag))
                    },
                    modifier = Modifier
                        .clickable(onClick = onOpenLanguageDialog)
                        .testTag("settings_language_item"),
                )
            }
        }
        item {
            FontSizeCard(
                fontSize = state.fontSize,
                onSetFontSize = onSetFontSize,
            )
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_appearance)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_list_item_size)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Compact", "Medium", "Expanded").forEach { size ->
                                FilterChip(
                                    selected = state.listItemSize == size,
                                    onClick = { onSetListItemSize(size) },
                                    label = { Text(listItemSizeLabel(size)) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_fab)) },
                    trailingContent = { Switch(checked = state.showFab, onCheckedChange = onSetShowFab) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_transparent_add)) },
                    trailingContent = {
                        Switch(
                            checked = state.transparentAddButtons,
                            enabled = state.showFab,
                            onCheckedChange = onSetTransparentAddButtons,
                        )
                    },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_bg_effects)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_fast_scroll)) },
                    trailingContent = { Switch(checked = state.enableFastScroll, onCheckedChange = onSetEnableFastScroll) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_animations)) },
                    trailingContent = { Switch(checked = state.enableAnimations, onCheckedChange = onSetEnableAnimations) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_favorites_panel)) },
                    trailingContent = { Switch(checked = state.showFavoritesPanel, onCheckedChange = onSetShowFavoritesPanel) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    onSetShowFileTime: (Boolean) -> Unit,
    onSetShowThumbnails: (Boolean) -> Unit,
    onSetPdfThumbnails: (Boolean) -> Unit,
    onSetVideoThumbnails: (Boolean) -> Unit,
    onSetMusicArtwork: (Boolean) -> Unit,
    onSetApkIcons: (Boolean) -> Unit,
    onSetShowFolderSizes: (Boolean) -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_sorting)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_default_sort_field)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("NAME", "SIZE", "DATE", "TYPE").forEach { field ->
                                FilterChip(
                                    selected = state.defaultSortField == field,
                                    onClick = { onSetDefaultSortField(field) },
                                    label = { Text(sortFieldKeyLabel(field)) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_sort_direction)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "ASCENDING" to stringResource(R.string.opt_asc),
                                "DESCENDING" to stringResource(R.string.opt_desc),
                            ).forEach { (dir, label) ->
                                FilterChip(
                                    selected = state.defaultSortDirection == dir,
                                    onClick = { onSetDefaultSortDirection(dir) },
                                    label = { Text(label) },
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
                    headlineContent = { Text(stringResource(R.string.settings_default_view_mode)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("DETAILS", "GRID", "COLUMNS").forEach { mode ->
                                FilterChip(
                                    selected = state.defaultViewMode == mode,
                                    onClick = { onSetDefaultViewMode(mode) },
                                    label = { Text(viewModeLabel(mode)) },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_hidden_files)) },
                    trailingContent = { Switch(checked = state.showHiddenFiles, onCheckedChange = onSetShowHiddenFiles) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_parent_dir)) },
                    trailingContent = { Switch(checked = state.showParentDirectory, onCheckedChange = onSetShowParentDirectory) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_file_size)) },
                    trailingContent = { Switch(checked = state.showFileSize, onCheckedChange = onSetShowFileSize) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_folder_sizes)) },
                    supportingContent = { Text(stringResource(R.string.settings_show_folder_sizes_sub)) },
                    trailingContent = { Switch(checked = state.showFolderSizes, onCheckedChange = onSetShowFolderSizes) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_file_date)) },
                    trailingContent = { Switch(checked = state.showFileDate, onCheckedChange = onSetShowFileDate) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_file_time)) },
                    trailingContent = { Switch(checked = state.showFileTime, onCheckedChange = onSetShowFileTime) },
                )
            }
        }
        item {
            val thumbsEnabled = state.showThumbnails
            SettingsGroupCard(title = stringResource(R.string.settings_sec_thumbnails)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_thumbnails)) },
                    trailingContent = { Switch(checked = state.showThumbnails, onCheckedChange = onSetShowThumbnails) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_pdf_thumbnails)) },
                    trailingContent = {
                        Switch(checked = state.pdfThumbnails, enabled = thumbsEnabled, onCheckedChange = onSetPdfThumbnails)
                    },
                    modifier = Modifier.alpha(if (thumbsEnabled) 1f else 0.5f),
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_video_thumbnails)) },
                    trailingContent = {
                        Switch(checked = state.videoThumbnails, enabled = thumbsEnabled, onCheckedChange = onSetVideoThumbnails)
                    },
                    modifier = Modifier.alpha(if (thumbsEnabled) 1f else 0.5f),
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_music_artwork)) },
                    trailingContent = {
                        Switch(checked = state.musicArtwork, enabled = thumbsEnabled, onCheckedChange = onSetMusicArtwork)
                    },
                    modifier = Modifier.alpha(if (thumbsEnabled) 1f else 0.5f),
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_apk_icons)) },
                    trailingContent = {
                        Switch(checked = state.apkIcons, enabled = thumbsEnabled, onCheckedChange = onSetApkIcons)
                    },
                    modifier = Modifier.alpha(if (thumbsEnabled) 1f else 0.5f),
                )
            }
        }
    }
}
