package com.nexo.filemanager.feature.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoFileBadgeIcon
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
internal fun PreviewPanelContent(
    entry: FileEntry,
    textContent: String?,
    onOpenWithSystem: () -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            entry.isCloudOnly -> {
                Text(
                    text = "Cloud-only file: automatic download skipped to protect data and latency.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            entry.category == FileCategory.IMAGES -> {
                AsyncImage(
                    model = if (entry.isSafUri) entry.path else File(entry.path),
                    contentDescription = entry.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                )
            }
            textContent != null -> {
                Surface(
                    color = LocalNexoSurfaces.current.panelElevated,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(290.dp),
                ) {
                    Text(
                        text = textContent.ifEmpty { "(Empty file)" },
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                        modifier = Modifier
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
            else -> {
                Text(
                    text = "${ByteSizeFormatter.format(entry.sizeBytes)} · ${entry.mimeType}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onShare,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize(),
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_share))
            }
            Button(
                onClick = onOpenWithSystem,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize(),
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.browse_open_with))
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun EntryContextMenuSheet(
    entry: FileEntry,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onCopyPath: () -> Unit,
    onPinFolder: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NexoFileBadgeIcon(entry = entry, contentDescription = null, boxSize = 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Text(
                        text = if (entry.isDirectory) "Folder" else ByteSizeFormatter.format(entry.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            ListItem(
                headlineContent = {
                    Text(
                        if (entry.isDirectory) stringResource(R.string.action_open_folder)
                        else stringResource(R.string.browse_open_with)
                    )
                },
                leadingContent = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                modifier = Modifier.clickableRow { onDismiss(); onOpen() },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_copy)) },
                leadingContent = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                modifier = Modifier.clickableRow { onDismiss(); onCopy() },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_move)) },
                leadingContent = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                modifier = Modifier.clickableRow { onDismiss(); onMove() },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_rename)) },
                leadingContent = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                modifier = Modifier.clickableRow { onDismiss(); onRename() },
            )
            if (!entry.isDirectory) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_share)) },
                    leadingContent = { Icon(Icons.Rounded.Share, contentDescription = null) },
                    modifier = Modifier.clickableRow { onDismiss(); onShare() },
                )
            } else {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.browse_pin_folder)) },
                    leadingContent = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                    modifier = Modifier.clickableRow { onDismiss(); onPinFolder() },
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.browse_copy_path)) },
                leadingContent = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                modifier = Modifier.clickableRow { onDismiss(); onCopyPath() },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_properties)) },
                leadingContent = { Icon(Icons.Rounded.Info, contentDescription = null) },
                modifier = Modifier.clickableRow { onDismiss(); onProperties() },
            )
            ListItem(
                headlineContent = {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                },
                leadingContent = {
                    Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                },
                modifier = Modifier.clickableRow { onDismiss(); onDelete() },
            )
        }
    }
}

private fun Modifier.clickableRow(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)

@Composable
internal fun TextPromptDialog(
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
internal fun PropertiesDialog(
    target: FileEntry,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(target.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Path: ${target.path}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Size: ${ByteSizeFormatter.format(target.sizeBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "MIME: ${target.mimeType}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Modified: ${DateFormat.getDateTimeInstance().format(Date(target.modifiedAtMillis))}",
                    style = MaterialTheme.typography.bodyMedium,
                )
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
internal fun DestinationPickerDialog(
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
                    label = { Text("Destination folder") },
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
