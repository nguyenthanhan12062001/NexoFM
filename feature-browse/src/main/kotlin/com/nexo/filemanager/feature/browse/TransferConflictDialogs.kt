package com.nexo.filemanager.feature.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.orchestrator.FileErrorResolution

@Composable
fun TextPromptDialog(
    title: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(value) }) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun ConflictResolutionDialog(
    targetFileName: String,
    onDismiss: () -> Unit,
    onResolve: (resolution: FileErrorResolution, applyToAll: Boolean) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var applyToAll by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.conflict_title))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.conflict_message, targetFileName),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { applyToAll = !applyToAll },
                ) {
                    Checkbox(checked = applyToAll, onCheckedChange = { applyToAll = it })
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.conflict_apply_all), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    onResolve(FileErrorResolution.KEEP_BOTH, applyToAll)
                }) {
                    Text(stringResource(R.string.conflict_keep_both))
                }
                Button(onClick = {
                    onResolve(FileErrorResolution.OVERWRITE, applyToAll)
                }) {
                    Text(stringResource(R.string.conflict_overwrite))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                onResolve(FileErrorResolution.SKIP, applyToAll)
            }) {
                Text(stringResource(R.string.conflict_skip))
            }
        },
    )
}

@Composable
internal fun InteractivePasteDialog(
    count: Int,
    isMove: Boolean,
    sourceDir: String,
    destinationDir: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isMove) R.string.paste_confirm_move_title else R.string.paste_confirm_copy_title
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        if (isMove) R.string.paste_confirm_move_desc else R.string.paste_confirm_copy_desc,
                        count,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.paste_source_dir, sourceDir),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.paste_dest_dir, destinationDir),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onDismiss(); onConfirm() }) {
                Text(stringResource(R.string.action_paste))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun DestinationPickerDialog(
    title: String,
    currentPath: String,
    recentDestinations: List<String>,
    onDismiss: () -> Unit,
    onBrowseAndPaste: () -> Unit,
    onSelectDestination: (String) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var customDest by remember(currentPath) { mutableStateOf(currentPath) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customDest,
                    onValueChange = { customDest = it },
                    label = { Text(stringResource(R.string.dialog_compress_dest)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                recentDestinations.take(4).forEach { dest ->
                    AssistChip(
                        onClick = { customDest = dest },
                        label = { Text(dest, maxLines = 1) },
                    )
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onBrowseAndPaste()
                    },
                ) {
                    Text(stringResource(R.string.browse_paste_here))
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSelectDestination(customDest.trim()) }) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
