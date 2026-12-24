package com.nexo.filemanager.feature.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R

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
                        visualTransformation = if (pwdVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { pwdVisible = !pwdVisible }) {
                                Icon(
                                    if (pwdVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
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
                },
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
                    visualTransformation = if (pwdVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { pwdVisible = !pwdVisible }) {
                            Icon(
                                if (pwdVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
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
