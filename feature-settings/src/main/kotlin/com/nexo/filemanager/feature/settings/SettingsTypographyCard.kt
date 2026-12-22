package com.nexo.filemanager.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.CustomFontConfig
import com.nexo.filemanager.designsystem.theme.CustomFontSlot
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.io.File

/**
 * Public Font Size card kept outside in Interface settings.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FontSizeCard(
    fontSize: String,
    onSetFontSize: (String) -> Unit,
) {
    SettingsGroupCard(title = stringResource(R.string.settings_sec_typography)) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.settings_font_size)) },
            supportingContent = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Small", "Normal", "Large").forEach { size ->
                        FilterChip(
                            selected = fontSize == size,
                            onClick = { onSetFontSize(size) },
                            label = { Text(fontSizeLabel(size)) },
                            modifier = Modifier.testTag("settings_font_size_$size"),
                        )
                    }
                }
            },
        )
    }
}

/**
 * Custom font importer (.ttf/.otf + optional weights + live preview + reset),
 * housed exclusively inside the hidden Developer Console.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomFontImportCard(
    customFontConfig: CustomFontConfig,
    onImportCustomFont: (CustomFontSlot, String) -> Unit,
    onClearCustomFontSlot: (CustomFontSlot) -> Unit,
    onResetCustomFont: () -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    var pendingSlot by remember { mutableStateOf(CustomFontSlot.REGULAR) }
    var weightsExpanded by remember(customFontConfig.isActive, customFontConfig.isVariableWeight) {
        mutableStateOf(customFontConfig.isActive && !customFontConfig.isVariableWeight)
    }

    // Use */* so .ttf/.otf files stay selectable regardless of third-party file manager MIME tags;
    // the importer validates SFNT magic headers and Typeface loading before applying.
    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onImportCustomFont(pendingSlot, uri.toString())
        }
    }

    val openPicker: (CustomFontSlot) -> Unit = { slot ->
        pendingSlot = slot
        fontPickerLauncher.launch(arrayOf("*/*"))
    }

    SettingsGroupCard(title = stringResource(R.string.settings_app_font)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FontDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_app_font),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (customFontConfig.isActive) {
                            customFontConfig.displayName.ifBlank { File(customFontConfig.regularPath).nameWithoutExtension }
                        } else {
                            stringResource(R.string.settings_app_font_default)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (customFontConfig.isActive) {
                        Text(
                            text = stringResource(
                                if (customFontConfig.isVariableWeight) {
                                    R.string.settings_font_type_variable
                                } else {
                                    R.string.settings_font_type_static
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { openPicker(CustomFontSlot.REGULAR) },
                    modifier = Modifier.testTag("settings_font_import"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(
                            if (customFontConfig.isActive) {
                                R.string.settings_font_change
                            } else {
                                R.string.settings_font_import
                            },
                        ),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                if (customFontConfig.isActive) {
                    TextButton(
                        onClick = onResetCustomFont,
                        modifier = Modifier.testTag("settings_font_reset"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.settings_font_reset),
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = surfaces.panelInteractive,
                border = BorderStroke(0.5.dp, surfaces.subtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_font_preview_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.settings_font_preview_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.settings_font_preview_folder),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.settings_font_preview_file),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = stringResource(R.string.settings_font_preview_meta),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = stringResource(R.string.dev_font_moved_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.settings_font_mono_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (customFontConfig.isActive) {
            HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_font_weights_title)) },
                supportingContent = { Text(stringResource(R.string.settings_font_weights_sub)) },
                trailingContent = {
                    Icon(
                        imageVector = if (weightsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = stringResource(R.string.settings_font_weights_title),
                    )
                },
                modifier = Modifier
                    .clickable { weightsExpanded = !weightsExpanded }
                    .testTag("settings_font_weights_toggle"),
            )
            AnimatedVisibility(visible = weightsExpanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FontWeightSlotRow(
                        label = stringResource(R.string.settings_font_slot_medium),
                        slot = CustomFontSlot.MEDIUM,
                        path = customFontConfig.mediumPath,
                        onPick = openPicker,
                        onClear = onClearCustomFontSlot,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                    FontWeightSlotRow(
                        label = stringResource(R.string.settings_font_slot_semibold),
                        slot = CustomFontSlot.SEMIBOLD,
                        path = customFontConfig.semiBoldPath,
                        onPick = openPicker,
                        onClear = onClearCustomFontSlot,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                    FontWeightSlotRow(
                        label = stringResource(R.string.settings_font_slot_bold),
                        slot = CustomFontSlot.BOLD,
                        path = customFontConfig.boldPath,
                        onPick = openPicker,
                        onClear = onClearCustomFontSlot,
                    )
                }
            }
        }
    }
}

@Composable
private fun FontWeightSlotRow(
    label: String,
    slot: CustomFontSlot,
    path: String,
    onPick: (CustomFontSlot) -> Unit,
    onClear: (CustomFontSlot) -> Unit,
) {
    val fileName = remember(path) {
        if (path.isNotBlank()) File(path).name else ""
    }
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = {
            Text(
                text = fileName.ifBlank { stringResource(R.string.settings_font_slot_unset) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { onPick(slot) },
                    modifier = Modifier.testTag("settings_font_slot_pick_${slot.fileStem}"),
                ) {
                    Text(stringResource(R.string.settings_font_slot_pick))
                }
                if (fileName.isNotBlank()) {
                    IconButton(
                        onClick = { onClear(slot) },
                        modifier = Modifier.testTag("settings_font_slot_clear_${slot.fileStem}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.settings_font_slot_clear),
                        )
                    }
                }
            }
        },
    )
}
