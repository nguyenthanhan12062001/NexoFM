package com.nexo.filemanager.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.IndexProgress
import com.nexo.filemanager.core.model.NexoStorageBreakdown
import com.nexo.filemanager.core.model.NexoStorageCategory
import com.nexo.filemanager.core.model.ShizukuAccessStatus
import com.nexo.filemanager.core.model.ShizukuStatusSnapshot
import com.nexo.filemanager.core.model.TrashEntry
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoBrandMark
import com.nexo.filemanager.designsystem.components.NexoEmptyOrErrorState
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoCategories
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.ThemeMode
import kotlinx.coroutines.flow.StateFlow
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
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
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
                .size(36.dp)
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    var editingPathTitle by remember { mutableStateOf<String?>(null) }
    var editingPathValue by remember { mutableStateOf("") }
    var editingPathCommit by remember { mutableStateOf<(String) -> Unit>({}) }

    val sourceTitle = stringResource(R.string.settings_source_dir)
    val archiveTitle = stringResource(R.string.settings_archive_dir)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_storage_config)) {
                ListItem(
                    headlineContent = { Text(sourceTitle) },
                    supportingContent = { Text(state.sourceDirectory, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    modifier = Modifier.clickable {
                        editingPathTitle = sourceTitle
                        editingPathValue = state.sourceDirectory
                        editingPathCommit = onSetSourceDirectory
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_ext_storage_action)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Browse", "Prompt").forEach { action ->
                                FilterChip(
                                    selected = state.externalStorageAction == action,
                                    onClick = { onSetExternalStorageAction(action) },
                                    label = {
                                        Text(
                                            when (action) {
                                                "Browse" -> stringResource(R.string.opt_browse)
                                                else -> stringResource(R.string.opt_prompt)
                                            }
                                        )
                                    },
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_file_open_action)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("View", "Edit", "System").forEach { action ->
                                FilterChip(
                                    selected = state.fileOpenAction == action,
                                    onClick = { onSetFileOpenAction(action) },
                                    label = {
                                        Text(
                                            when (action) {
                                                "View" -> stringResource(R.string.opt_view)
                                                "Edit" -> stringResource(R.string.opt_edit)
                                                else -> stringResource(R.string.opt_system)
                                            }
                                        )
                                    },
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
                    headlineContent = { Text(stringResource(R.string.settings_interactive_paste)) },
                    trailingContent = { Switch(checked = state.interactivePaste, onCheckedChange = onSetInteractivePaste) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_delete_after_comp)) },
                    trailingContent = { Switch(checked = state.deleteAfterCompression, onCheckedChange = onSetDeleteAfterCompression) },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_back_behavior)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Parent Folder", "Storage Root").forEach { beh ->
                                val selected = state.backButtonBehavior == beh ||
                                    (beh == "Parent Folder" && state.backButtonBehavior == "Parent") ||
                                    (beh == "Storage Root" && state.backButtonBehavior == "Root")
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSetBackButtonBehavior(beh) },
                                    label = {
                                        Text(
                                            when (beh) {
                                                "Parent Folder" -> stringResource(R.string.opt_parent_folder)
                                                else -> stringResource(R.string.opt_storage_root)
                                            }
                                        )
                                    },
                                )
                            }
                        }
                    },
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
                    headlineContent = { Text(archiveTitle) },
                    supportingContent = { Text(state.archiveDirectory, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    modifier = Modifier
                        .alpha(if (state.useCustomArchiveDir) 1f else 0.5f)
                        .clickable(enabled = state.useCustomArchiveDir) {
                            editingPathTitle = archiveTitle
                            editingPathValue = state.archiveDirectory
                            editingPathCommit = onSetArchiveDirectory
                        },
                )
            }
        }
    }

    editingPathTitle?.let { dialogTitle ->
        AlertDialog(
            onDismissRequest = { editingPathTitle = null },
            title = { Text(dialogTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editingPathValue,
                        onValueChange = { editingPathValue = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            stringResource(R.string.opt_internal) to "/storage/emulated/0",
                            stringResource(R.string.cat_downloads) to "/storage/emulated/0/Download",
                            stringResource(R.string.cat_documents) to "/storage/emulated/0/Documents",
                        ).forEach { (label, preset) ->
                            FilterChip(
                                selected = editingPathValue == preset,
                                onClick = { editingPathValue = preset },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val trimmed = editingPathValue.trim()
                    if (trimmed.isNotBlank()) editingPathCommit(trimmed)
                    editingPathTitle = null
                }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingPathTitle = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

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
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.themeMode == mode,
                                    onClick = { onChangeThemeMode(mode) },
                                    label = { Text(themeModeLabel(mode)) },
                                )
                            }
                        }
                    },
                )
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
                    headlineContent = { Text(stringResource(R.string.settings_font_size)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Small", "Normal", "Large").forEach { font ->
                                FilterChip(
                                    selected = state.fontSize == font,
                                    onClick = { onSetFontSize(font) },
                                    label = { Text(fontSizeLabel(font)) },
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

@OptIn(ExperimentalLayoutApi::class)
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
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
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
                    headlineContent = { Text(stringResource(R.string.settings_force_all_levels)) },
                    trailingContent = { Switch(checked = state.forceAllCompressionLevels, onCheckedChange = onSetForceAllCompressionLevels) },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_perf_encoding)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_default_encoding)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            steps = 6,
                        )
                    },
                )
            }
        }
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_sec_7z_advanced)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_comp_method)) },
                    supportingContent = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
internal fun IndexingDetailPage(
    state: SettingsUiState,
    indexProgressFlow: StateFlow<IndexProgress>? = null,
    onToggleVerifyCopy: (Boolean) -> Unit,
    onToggleBoostFrequent: (Boolean) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onRebuildIndex: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            val progress = if (indexProgressFlow != null) {
                indexProgressFlow.collectAsStateWithLifecycle().value
            } else {
                state.indexProgress
            }
            NexoWorkspacePanel {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (progress.isScanning) {
                            stringResource(R.string.index_scanning, progress.indexedCount)
                        } else {
                            stringResource(R.string.index_ready, progress.indexedCount)
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (progress.isScanning) {
                        if (progress.currentPath.isNotBlank()) {
                            Text(
                                text = progress.currentPath,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onClearCache, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_clear_cache))
                        }
                        Button(
                            onClick = onRebuildIndex,
                            enabled = !progress.isScanning,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_rebuild_index_button"),
                        ) {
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

private data class NexoStorageCategoryRow(
    val category: NexoStorageCategory,
    val titleRes: Int,
    val descRes: Int,
    val icon: ImageVector,
    val tint: Color,
    val bytes: Long,
    val actionLabelRes: Int,
    val testTag: String,
)

@Composable
internal fun NexoStorageDetailPage(
    breakdown: NexoStorageBreakdown,
    onRefresh: () -> Unit,
    onClearCategory: (NexoStorageCategory) -> Unit,
    onClearAllCaches: () -> Unit,
) {
    LaunchedEffect(Unit) {
        onRefresh()
    }
    val palette = LocalNexoCategories.current
    val surfaces = LocalNexoSurfaces.current
    val progress = if (breakdown.sharedBudgetLimitBytes > 0L) {
        (breakdown.sharedRegenerableBytes.toFloat() / breakdown.sharedBudgetLimitBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val rows = listOf(
        NexoStorageCategoryRow(
            category = NexoStorageCategory.IMAGE_THUMBNAIL_CACHE,
            titleRes = R.string.nexo_storage_cat_thumbnails,
            descRes = R.string.nexo_storage_cat_thumbnails_desc,
            icon = Icons.Rounded.Image,
            tint = palette.imageTint,
            bytes = breakdown.imageThumbnailBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_thumbnails",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.ARCHIVE_PREVIEW_CACHE,
            titleRes = R.string.nexo_storage_cat_archive,
            descRes = R.string.nexo_storage_cat_archive_desc,
            icon = Icons.Rounded.Archive,
            tint = palette.archiveTint,
            bytes = breakdown.archivePreviewBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_archive",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.INTENT_STAGING_CACHE,
            titleRes = R.string.nexo_storage_cat_intent,
            descRes = R.string.nexo_storage_cat_intent_desc,
            icon = Icons.Rounded.Share,
            tint = palette.docTint,
            bytes = breakdown.intentStagingBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_intent",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.WEB_SERVER_TEMP_AND_SESSIONS,
            titleRes = R.string.nexo_storage_cat_webserver,
            descRes = R.string.nexo_storage_cat_webserver_desc,
            icon = Icons.Rounded.Dns,
            tint = palette.codeTint,
            bytes = breakdown.webServerBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_webserver",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.UPDATE_APKS,
            titleRes = R.string.nexo_storage_cat_updates,
            descRes = R.string.nexo_storage_cat_updates_desc,
            icon = Icons.Rounded.InstallMobile,
            tint = palette.apkTint,
            bytes = breakdown.updateApkBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_updates",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.INDEX_DATABASE,
            titleRes = R.string.nexo_storage_cat_index_db,
            descRes = R.string.nexo_storage_cat_index_db_desc,
            icon = Icons.Rounded.Storage,
            tint = MaterialTheme.colorScheme.primary,
            bytes = breakdown.indexDbBytes,
            actionLabelRes = R.string.nexo_storage_action_compact,
            testTag = "compact_storage_index_db",
        ),
        NexoStorageCategoryRow(
            category = NexoStorageCategory.INTERNAL_APP_TRASH,
            titleRes = R.string.nexo_storage_cat_internal_trash,
            descRes = R.string.nexo_storage_cat_internal_trash_desc,
            icon = Icons.Rounded.DeleteOutline,
            tint = palette.audioTint,
            bytes = breakdown.internalTrashBytes,
            actionLabelRes = R.string.nexo_storage_action_clear,
            testTag = "clear_storage_internal_trash",
        ),
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("nexo_storage_page"),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "nexo_storage_summary") {
            NexoWorkspacePanel {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.nexo_storage_budget_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(
                                    R.string.nexo_storage_budget_usage,
                                    ByteSizeFormatter.format(breakdown.sharedRegenerableBytes),
                                    ByteSizeFormatter.format(breakdown.sharedBudgetLimitBytes),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("nexo_storage_refresh_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.nexo_storage_action_refresh),
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = surfaces.subtleBorder,
                    )

                    Text(
                        text = stringResource(
                            R.string.nexo_storage_total_managed,
                            ByteSizeFormatter.format(breakdown.totalManagedBytes),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Button(
                        onClick = onClearAllCaches,
                        enabled = !breakdown.isLoading && breakdown.sharedRegenerableBytes > 0L,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("nexo_storage_clear_all_btn"),
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.nexo_storage_clear_all_caches))
                    }
                }
            }
        }

        item(key = "nexo_storage_categories") {
            NexoWorkspacePanel {
                rows.forEachIndexed { idx, row ->
                    if (idx > 0) {
                        HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(row.tint.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = row.icon,
                                contentDescription = null,
                                tint = row.tint,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(row.titleRes),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Text(
                                    text = ByteSizeFormatter.format(row.bytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = stringResource(row.descRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { onClearCategory(row.category) },
                            enabled = !breakdown.isLoading && row.bytes > 0L,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag(row.testTag),
                        ) {
                            Text(stringResource(row.actionLabelRes), maxLines = 1)
                        }
                    }
                }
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
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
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
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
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
                                label = { Text(updateChannelLabel(ch)) },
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
                            val currentLang = LocalConfiguration.current.locales[0]?.language ?: Locale.getDefault().language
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrashDetailPage(
    entries: List<TrashEntry>,
    trashRetentionDays: Int = 14,
    onChangeRetentionDays: (Int) -> Unit = {},
    onRestore: (TrashEntry) -> Unit,
    onDeleteForever: (TrashEntry) -> Unit,
    onRestoreAll: () -> Unit = {},
    onClearAll: () -> Unit = {},
) {
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    val retentionOptions = listOf(
        7 to R.string.trash_retention_7d,
        14 to R.string.trash_retention_14d,
        30 to R.string.trash_retention_30d,
        -1 to R.string.trash_retention_never,
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "trash_retention_schedule") {
            NexoWorkspacePanel {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.trash_auto_cleanup_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.trash_auto_cleanup_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        retentionOptions.forEach { (days, labelRes) ->
                            FilterChip(
                                selected = trashRetentionDays == days,
                                onClick = { onChangeRetentionDays(days) },
                                label = { Text(stringResource(labelRes)) },
                                modifier = Modifier.testTag("trash_retention_$days"),
                            )
                        }
                    }
                }
            }
        }
        if (entries.isNotEmpty()) {
            item(key = "trash_batch_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onRestoreAll,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("trash_restore_all_button"),
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.trash_restore_all), maxLines = 1)
                    }
                    Button(
                        onClick = { showClearConfirmDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("trash_clear_all_button"),
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.trash_clear_all), maxLines = 1)
                    }
                }
            }
        }
        if (entries.isEmpty()) {
            item(key = "trash_empty") {
                NexoEmptyOrErrorState(
                    title = stringResource(R.string.trash_empty_title),
                    subtitle = stringResource(R.string.trash_empty_desc),
                    icon = Icons.Rounded.DeleteOutline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                )
            }
        } else {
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
                                text = stringResource(
                                    R.string.trash_item_meta,
                                    ByteSizeFormatter.format(entry.sizeBytes),
                                    DateFormat.getDateTimeInstance().format(Date(entry.deletedAtMillis)),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onRestore(entry) }) {
                            Icon(
                                Icons.Rounded.Restore,
                                contentDescription = stringResource(R.string.action_restore),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = { onDeleteForever(entry) }) {
                            Icon(
                                Icons.Rounded.DeleteForever,
                                contentDescription = stringResource(R.string.action_delete_forever),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text(stringResource(R.string.trash_clear_confirm_title)) },
            text = { Text(stringResource(R.string.trash_clear_confirm_msg, entries.size)) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearAll()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.trash_clear_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
internal fun AboutDetailPage(
    state: SettingsUiState,
    onSelectDiagnosticsPreset: (com.nexo.filemanager.core.diagnostics.BenchmarkPreset) -> Unit = {},
    onRunDiagnosticsBenchmark: (com.nexo.filemanager.core.diagnostics.BenchmarkPreset) -> Unit = {},
    onShareDiagnosticsReport: (String) -> Unit = {},
    onOpenLicenses: () -> Unit = {},
    onWipeConfirmRequest: () -> Unit,
) {
    var versionTapCount by remember { mutableIntStateOf(0) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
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
                        text = "${stringResource(R.string.settings_version_label)}: ${state.appVersionName} (${state.appVersionCode})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val next = versionTapCount + 1
                                if (next >= 7) {
                                    versionTapCount = 0
                                    showDiagnosticsDialog = true
                                } else {
                                    versionTapCount = next
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("about_version_tap_target"),
                    )
                    if (versionTapCount in 3..6) {
                        Text(
                            text = stringResource(R.string.about_diag_tap_remaining, 7 - versionTapCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "${stringResource(R.string.settings_author_label)}:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.settings_author_name),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_app_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            val isNativeLoaded = com.nexo.filemanager.nativecore.NativeCore.isNativeLoaded
            NexoWorkspacePanel {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_native_core_label)) },
                    supportingContent = {
                        Text(
                            text = if (isNativeLoaded) stringResource(R.string.settings_native_core_active)
                            else stringResource(R.string.settings_native_core_fallback),
                        )
                    },
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(if (isNativeLoaded) Color(0xFF22C55E) else Color.Gray),
                        )
                    },
                )
            }
        }
        item {
            NexoWorkspacePanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(onClick = onOpenLicenses)
                    .testTag("about_licenses_button"),
            ) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_open_source_licenses)) },
                    supportingContent = {
                        Text(stringResource(R.string.settings_open_source_licenses_sub, state.licenses.size))
                    },
                    leadingContent = {
                        Icon(
                            Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                )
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
                            modifier = Modifier.testTag("wipe_all_data_button"),
                        ) {
                            Text(stringResource(R.string.settings_wipe_btn))
                        }
                    },
                )
            }
        }
    }

    if (showDiagnosticsDialog) {
        DiagnosticsBenchmarkDialog(
            state = state.diagnosticsState,
            onSelectPreset = onSelectDiagnosticsPreset,
            onRunBenchmark = onRunDiagnosticsBenchmark,
            onShareReport = onShareDiagnosticsReport,
            onDismiss = { showDiagnosticsDialog = false },
        )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SecurityDetailPage(
    state: SettingsUiState,
    onSetAppLockEnabled: (Boolean) -> Unit,
    onSetBiometricUnlockEnabled: (Boolean) -> Unit,
    onSetVaultAutoLockTimeout: (Int) -> Unit = {},
    onOpenSetupPinWizard: () -> Unit,
    onDisableAppLock: () -> Unit,
    onOpenSafeVault: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsGroupCard(title = stringResource(R.string.settings_security_section)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_app_lock)) },
                    trailingContent = {
                        Switch(
                            checked = state.appLockEnabled,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable && !state.hasPinConfigured) {
                                    onOpenSetupPinWizard()
                                } else {
                                    onSetAppLockEnabled(wantEnable)
                                }
                            },
                        )
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_biometric_unlock)) },
                    trailingContent = {
                        Switch(
                            checked = state.biometricUnlockEnabled,
                            enabled = state.hasPinConfigured,
                            onCheckedChange = onSetBiometricUnlockEnabled,
                        )
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                Column(modifier = Modifier.padding(horizontal = LocalNexoSpacing.current.screenHorizontal, vertical = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_vault_autolock),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(Modifier.height(8.dp))
                    val timeoutOptions = listOf(
                        0 to R.string.autolock_immediate,
                        1 to R.string.autolock_1m,
                        5 to R.string.autolock_5m,
                        15 to R.string.autolock_15m,
                        -1 to R.string.autolock_never,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        timeoutOptions.forEach { (minutes, labelRes) ->
                            FilterChip(
                                selected = state.vaultAutoLockTimeoutMinutes == minutes,
                                enabled = state.hasPinConfigured,
                                onClick = { onSetVaultAutoLockTimeout(minutes) },
                                label = { Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("autolock_chip_$minutes"),
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_setup_change_pin)) },
                    supportingContent = if (state.securityQuestionSummary.isNotBlank()) {
                        { Text(stringResource(R.string.settings_change_question, state.securityQuestionSummary), maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    } else null,
                    modifier = Modifier.clickable(onClick = onOpenSetupPinWizard),
                )
                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.security_vault_title)) },
                    supportingContent = {
                        Text(
                            if (state.isSafeVaultEnabled) {
                                stringResource(R.string.archive_items_count, state.vaultItemCount)
                            } else {
                                stringResource(R.string.plugin_vault_disabled_hint)
                            }
                        )
                    },
                    modifier = Modifier
                        .alpha(if (state.isSafeVaultEnabled) 1f else 0.5f)
                        .then(if (state.isSafeVaultEnabled) Modifier.clickable(onClick = onOpenSafeVault) else Modifier)
                        .testTag("settings_security_vault_item"),
                )
                if (state.hasPinConfigured) {
                    HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)
                    ListItem(
                        headlineContent = {
                            Text(stringResource(R.string.settings_disable_lock), color = MaterialTheme.colorScheme.error)
                        },
                        modifier = Modifier.clickable(onClick = onDisableAppLock),
                    )
                }
            }
        }
    }
}

@Composable
internal fun languageDisplayName(tag: String): String {
    if (tag.isBlank()) return stringResource(R.string.opt_system_default)
    return SUPPORTED_LANGUAGES.firstOrNull { it.tag == tag }?.displayName ?: tag
}

@Composable
internal fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> stringResource(R.string.opt_theme_system)
    ThemeMode.LIGHT -> stringResource(R.string.opt_theme_light)
    ThemeMode.DARK -> stringResource(R.string.opt_theme_dark)
    ThemeMode.AMOLED -> "AMOLED"
}

@Composable
internal fun updateChannelLabel(channel: UpdateChannel): String = when (channel) {
    UpdateChannel.STABLE -> stringResource(R.string.opt_channel_stable)
    UpdateChannel.BETA -> stringResource(R.string.opt_channel_beta)
}

@Composable
internal fun listItemSizeLabel(size: String): String = when (size) {
    "Compact" -> stringResource(R.string.opt_size_compact)
    "Expanded" -> stringResource(R.string.opt_size_expanded)
    else -> stringResource(R.string.opt_size_medium)
}

@Composable
internal fun fontSizeLabel(size: String): String = when (size) {
    "Small" -> stringResource(R.string.opt_font_small)
    "Large" -> stringResource(R.string.opt_font_large)
    else -> stringResource(R.string.opt_font_normal)
}

@Composable
internal fun sortFieldKeyLabel(field: String): String = when (field.uppercase()) {
    "SIZE" -> stringResource(R.string.sort_size)
    "DATE", "MODIFIED" -> stringResource(R.string.sort_date)
    "TYPE" -> stringResource(R.string.sort_type)
    "FREQUENCY" -> stringResource(R.string.sort_frequency)
    else -> stringResource(R.string.sort_name)
}

@Composable
internal fun viewModeLabel(mode: String): String = when (mode.uppercase()) {
    "GRID" -> stringResource(R.string.browse_view_grid)
    "COLUMNS" -> stringResource(R.string.browse_view_columns)
    else -> stringResource(R.string.browse_view_list)
}

@Composable
private fun ColorSwatchRow(
    options: List<Pair<String, Color>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    testTagPrefix: String,
    isFolderSwatch: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (key, color) ->
            val selected = selectedKey.equals(key, ignoreCase = true)
            val label = colorOptionLabel(key)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onSelect(key) }
                    .testTag("${testTagPrefix}_${key.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (isFolderSwatch) color.copy(alpha = 0.2f) else color)
                        .then(
                            if (selected) {
                                Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            } else {
                                Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isFolderSwatch) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = label,
                            tint = color,
                            modifier = Modifier.size(20.dp),
                        )
                    } else if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = label,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun colorOptionLabel(key: String): String = when (key) {
    "Cyan" -> stringResource(R.string.color_opt_cyan)
    "Blue" -> stringResource(R.string.color_opt_blue)
    "Green" -> stringResource(R.string.color_opt_green)
    "Amber" -> stringResource(R.string.color_opt_amber)
    "Orange" -> stringResource(R.string.color_opt_orange)
    "Purple" -> stringResource(R.string.color_opt_purple)
    "Red" -> stringResource(R.string.color_opt_red)
    "Pink" -> stringResource(R.string.color_opt_pink)
    "Teal" -> stringResource(R.string.color_opt_teal)
    else -> stringResource(R.string.color_opt_default)
}
