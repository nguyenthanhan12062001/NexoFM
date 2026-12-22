package com.nexo.filemanager.feature.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.nexo.filemanager.designsystem.components.nexoTagColor
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
                    text = stringResource(R.string.browse_cloud_only_preview),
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
                        text = textContent.ifEmpty { stringResource(R.string.browse_empty_file) },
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
fun EntryContextMenuSheet(
    entry: FileEntry,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onGoToFolder: (() -> Unit)? = null,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onCompress: () -> Unit = {},
    onExtract: (() -> Unit)? = null,
    onBrowseAsZip: (() -> Unit)? = null,
    onOpenArchiveAsTab: (() -> Unit)? = null,
    onCopyPath: () -> Unit,
    onPinFolder: () -> Unit = {},
    isInVault: Boolean = false,
    showVaultAction: Boolean = true,
    onPinHomeShortcut: () -> Unit = {},
    onToggleVault: () -> Unit = {},
    onColorTag: (() -> Unit)? = null,
    onAddToShelf: (() -> Unit)? = null,
    onEncryptToNxVault: (() -> Unit)? = null,
    onDecryptNxVault: (() -> Unit)? = null,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extLower = entry.extension.lowercase()
    val isApkPkg = !entry.isDirectory && extLower in setOf("apk", "apks", "xapk")
    val isArch = !entry.isDirectory && (
        entry.category == FileCategory.ARCHIVES ||
            extLower in listOf("zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "rar") ||
            isApkPkg
        )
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
                        text = if (entry.isDirectory) stringResource(R.string.folder_label) else ByteSizeFormatter.format(entry.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("ctx_quick_actions_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ContextQuickActionPill(
                    icon = Icons.Rounded.ContentCopy,
                    label = stringResource(R.string.action_copy),
                    onClick = { onDismiss(); onCopy() },
                    modifier = Modifier.weight(1f).testTag("ctx_quick_copy"),
                )
                ContextQuickActionPill(
                    icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                    label = stringResource(R.string.action_move),
                    onClick = { onDismiss(); onMove() },
                    modifier = Modifier.weight(1f).testTag("ctx_quick_move"),
                )
                ContextQuickActionPill(
                    icon = Icons.Rounded.DriveFileRenameOutline,
                    label = stringResource(R.string.action_rename),
                    onClick = { onDismiss(); onRename() },
                    modifier = Modifier.weight(1f).testTag("ctx_quick_rename"),
                )
                if (!entry.isDirectory) {
                    ContextQuickActionPill(
                        icon = Icons.Rounded.Share,
                        label = stringResource(R.string.action_share),
                        onClick = { onDismiss(); onShare() },
                        modifier = Modifier.weight(1f).testTag("ctx_quick_share"),
                    )
                } else {
                    ContextQuickActionPill(
                        icon = Icons.Rounded.PushPin,
                        label = stringResource(R.string.browse_favorites),
                        onClick = { onDismiss(); onPinFolder() },
                        modifier = Modifier.weight(1f).testTag("ctx_quick_pin"),
                    )
                }
                ContextQuickActionPill(
                    icon = Icons.Rounded.Delete,
                    label = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.error,
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    onClick = { onDismiss(); onDelete() },
                    modifier = Modifier.weight(1f).testTag("ctx_quick_delete"),
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            ListItem(
                headlineContent = {
                    Text(
                        if (entry.isDirectory) stringResource(R.string.action_open_folder)
                        else if (isApkPkg) stringResource(R.string.apk_install_open)
                        else stringResource(R.string.browse_open_with)
                    )
                },
                leadingContent = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                modifier = Modifier.clickableRow { onDismiss(); onOpen() },
            )
            if (onGoToFolder != null && !entry.isDirectory) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.search_open_parent)) },
                    leadingContent = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickableRow { onDismiss(); onGoToFolder() },
                )
            }
            if (onBrowseAsZip != null && isArch) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.apk_view_as_zip)) },
                    leadingContent = { Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickableRow { onDismiss(); onBrowseAsZip() },
                )
            }
            if (onOpenArchiveAsTab != null && isArch) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.browse_open_archive_as_tab)) },
                    leadingContent = { Icon(Icons.Rounded.Tab, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier
                        .clickableRow { onDismiss(); onOpenArchiveAsTab() }
                        .testTag("ctx_open_archive_tab"),
                )
            }
            if (onExtract != null || isArch) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_extract)) },
                    leadingContent = { Icon(Icons.Rounded.Unarchive, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickableRow { onDismiss(); onExtract?.invoke() ?: onOpen() },
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.action_compress)) },
                leadingContent = { Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                modifier = Modifier.clickableRow { onDismiss(); onCompress() },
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
                if (!entry.isSafUri) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.action_pin_home_shortcut)) },
                        leadingContent = { Icon(Icons.Rounded.Home, contentDescription = null) },
                        modifier = Modifier.clickableRow { onDismiss(); onPinHomeShortcut() },
                    )
                }
            }
            if (showVaultAction) {
                ListItem(
                    headlineContent = {
                        Text(stringResource(if (isInVault) R.string.action_remove_vault else R.string.action_add_vault))
                    },
                    leadingContent = {
                        Icon(if (isInVault) Icons.Rounded.LockOpen else Icons.Rounded.Lock, contentDescription = null)
                    },
                    modifier = Modifier.clickableRow { onDismiss(); onToggleVault() },
                )
            }
            if (!entry.isDirectory && extLower == "nxvault" && onDecryptNxVault != null) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_decrypt_nxvault)) },
                    leadingContent = { Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier
                        .clickableRow { onDismiss(); onDecryptNxVault() }
                        .testTag("ctx_decrypt_nxvault"),
                )
            } else if (!entry.isSafUri && extLower != "nxvault" && onEncryptToNxVault != null) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_encrypt_nxvault)) },
                    leadingContent = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier
                        .clickableRow { onDismiss(); onEncryptToNxVault() }
                        .testTag("ctx_encrypt_nxvault"),
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.browse_copy_path)) },
                leadingContent = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                modifier = Modifier.clickableRow { onDismiss(); onCopyPath() },
            )
            if (onAddToShelf != null) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.shelf_add_action)) },
                    leadingContent = { Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier
                        .clickableRow { onDismiss(); onAddToShelf() }
                        .testTag("ctx_add_to_shelf"),
                )
            }
            if (onColorTag != null) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_color_tag)) },
                    leadingContent = {
                        if (entry.tagColor > 0) {
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .height(18.dp)
                                    .width(18.dp)
                                    .clip(CircleShape)
                                    .background(nexoTagColor(entry.tagColor)),
                            )
                        } else {
                            Icon(Icons.Rounded.Palette, contentDescription = null)
                        }
                    },
                    modifier = Modifier.clickableRow { onDismiss(); onColorTag() },
                )
            }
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
private fun ContextQuickActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    containerColor: Color = LocalNexoSurfaces.current.panelElevated,
) {
    Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        color = containerColor,
        modifier = modifier.minimumInteractiveComponentSize(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.height(20.dp).width(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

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
internal fun CompressDialog(
    initialName: String,
    destinationDir: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, format: String, destDir: String, password: String?) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var name by remember(initialName) { mutableStateOf(initialName) }
    var selectedFormat by remember { mutableStateOf("ZIP") }
    var destDir by remember(destinationDir) { mutableStateOf(destinationDir) }
    var password by remember { mutableStateOf("") }
    var pwdVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_compress_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.dialog_compress_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.dialog_compress_format),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("ZIP", "7Z", "TAR", "TAR.GZ").forEach { fmt ->
                        FilterChip(
                            selected = selectedFormat == fmt,
                            onClick = { selectedFormat = fmt },
                            label = { Text(fmt, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                if (selectedFormat == "ZIP") {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.archive_password_optional)) },
                        singleLine = true,
                        visualTransformation = if (pwdVisible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { pwdVisible = !pwdVisible }) {
                                Icon(
                                    if (pwdVisible) androidx.compose.material.icons.Icons.Rounded.VisibilityOff
                                    else androidx.compose.material.icons.Icons.Rounded.Visibility,
                                    contentDescription = null,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = destDir,
                    onValueChange = { destDir = it },
                    label = { Text(stringResource(R.string.dialog_compress_dest)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        val ext = selectedFormat.lowercase()
                        val finalName = if (name.endsWith(".$ext", ignoreCase = true)) name else "$name.$ext"
                        onConfirm(
                            finalName,
                            selectedFormat,
                            destDir.trim(),
                            password.takeIf { it.isNotBlank() && selectedFormat == "ZIP" },
                        )
                    }
                }
            ) {
                Text(stringResource(R.string.action_compress))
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
fun ArchivePasswordPromptDialog(
    archiveName: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var pwd by remember { mutableStateOf("") }
    var pwdVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.archive_password_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "$archiveName · ${stringResource(R.string.archive_password_required_msg)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pwd,
                    onValueChange = { pwd = it },
                    label = { Text(stringResource(R.string.archive_password_hint)) },
                    singleLine = true,
                    visualTransformation = if (pwdVisible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { pwdVisible = !pwdVisible }) {
                            Icon(
                                if (pwdVisible) androidx.compose.material.icons.Icons.Rounded.VisibilityOff
                                else androidx.compose.material.icons.Icons.Rounded.Visibility,
                                contentDescription = null,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { if (pwd.isNotEmpty()) onSubmit(pwd) }) {
                Text(stringResource(R.string.viewer_unlock))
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
fun ExtractActionDialog(
    archiveEntry: FileEntry,
    isApkPackage: Boolean = archiveEntry.extension.lowercase() in setOf("apk", "apks", "xapk"),
    onInstallApk: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractTo: () -> Unit,
    onBrowseContents: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(archiveEntry.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isApkPackage && onInstallApk != null) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.apk_install_open)) },
                        leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable { onDismiss(); onInstallApk() },
                    )
                }
                ListItem(
                    headlineContent = {
                        Text(
                            if (isApkPackage) stringResource(R.string.apk_view_as_zip)
                            else stringResource(R.string.dialog_browse_contents)
                        )
                    },
                    leadingContent = { Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { onDismiss(); onBrowseContents() },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.dialog_extract_here)) },
                    leadingContent = { Icon(Icons.Rounded.Unarchive, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onExtractHere() },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.dialog_extract_to)) },
                    leadingContent = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                    modifier = Modifier.clickable { onDismiss(); onExtractTo() },
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun ColorTagPickerDialog(
    entryName: String,
    currentTag: Int,
    onDismiss: () -> Unit,
    onSelectTag: (Int) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val options = listOf(
        0 to R.string.tag_none,
        1 to R.string.tag_red,
        2 to R.string.tag_amber,
        3 to R.string.tag_green,
        4 to R.string.tag_blue,
        5 to R.string.tag_purple,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tag_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = entryName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                options.forEach { (tagId, labelRes) ->
                    val isSelected = currentTag == tagId
                    ListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(labelRes),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        leadingContent = {
                            if (tagId == 0) {
                                Icon(Icons.Rounded.Close, contentDescription = null)
                            } else {
                                Box(
                                    modifier = Modifier
                                        .height(22.dp)
                                        .width(22.dp)
                                        .clip(CircleShape)
                                        .background(nexoTagColor(tagId))
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            } else Modifier
                                        ),
                                )
                            }
                        },
                        modifier = Modifier.clickable {
                            onSelectTag(tagId)
                            onDismiss()
                        },
                    )
                }
            }
        },
        confirmButton = {},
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
    onResolve: (resolution: com.nexo.filemanager.orchestrator.FileErrorResolution, applyToAll: Boolean) -> Unit,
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
                    onResolve(com.nexo.filemanager.orchestrator.FileErrorResolution.KEEP_BOTH, applyToAll)
                }) {
                    Text(stringResource(R.string.conflict_keep_both))
                }
                Button(onClick = {
                    onResolve(com.nexo.filemanager.orchestrator.FileErrorResolution.OVERWRITE, applyToAll)
                }) {
                    Text(stringResource(R.string.conflict_overwrite))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                onResolve(com.nexo.filemanager.orchestrator.FileErrorResolution.SKIP, applyToAll)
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
                    stringResource(R.string.prop_path, target.path),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.prop_size, ByteSizeFormatter.format(target.sizeBytes)),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.prop_mime, target.mimeType),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.prop_modified, DateFormat.getDateTimeInstance().format(Date(target.modifiedAtMillis))),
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
