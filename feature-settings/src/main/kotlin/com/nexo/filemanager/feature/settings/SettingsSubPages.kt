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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoWorkspacePanel
import com.nexo.filemanager.designsystem.theme.LocalNexoSpacing
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import com.nexo.filemanager.designsystem.theme.ThemeMode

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
    ThemeMode.HACKER -> stringResource(R.string.settings_theme_hacker)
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
internal fun ColorSwatchRow(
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
