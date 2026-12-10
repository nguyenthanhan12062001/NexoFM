package com.nexo.filemanager.feature.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.BatchRenameMode
import com.nexo.filemanager.core.model.BatchRenamePreviewItem
import com.nexo.filemanager.core.model.DeepFileProperties
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeepPropertiesDialog(
    target: FileEntry,
    deepProps: DeepFileProperties,
    isInVault: Boolean,
    onComputeChecksums: (FileEntry) -> Unit,
    onApplyChmod: (FileEntry, Int) -> Unit,
    onCopyText: (String) -> Unit,
    onPinHomeShortcut: (FileEntry) -> Unit,
    onToggleVault: (FileEntry) -> Unit,
    showVaultAction: Boolean = true,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val surfaces = LocalNexoSurfaces.current
    var expectedHash by remember(target.path) { mutableStateOf("") }
    val resolvedSizeBytes = when {
        target.isDirectory && !deepProps.isCalculating -> deepProps.totalBytes.coerceAtLeast(target.sizeBytes)
        else -> target.sizeBytes
    }
    val sizeDisplay = if (target.isDirectory && deepProps.isCalculating) {
        "…"
    } else {
        ByteSizeFormatter.format(resolvedSizeBytes)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = target.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.prop_path, target.path),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.prop_size, sizeDisplay),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(R.string.prop_mime, target.mimeType),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(
                        R.string.prop_modified,
                        DateFormat.getDateTimeInstance().format(Date(target.modifiedAtMillis)),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )

                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)

                if (deepProps.isCalculating) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.archive_reading), style = MaterialTheme.typography.bodySmall)
                    }
                } else if (target.isDirectory) {
                    Text(
                        text = stringResource(
                            R.string.prop_recursive_stats,
                            deepProps.fileCount,
                            deepProps.dirCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (!target.isSafUri && deepProps.posixMode >= 0) {
                    val modeString = formatPosixMode(deepProps.posixMode)
                    Text(
                        text = stringResource(R.string.prop_posix_perms, modeString),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "644" to 0b110_100_100,
                            "755" to 0b111_101_101,
                            "600" to 0b110_000_000,
                            "777" to 0b111_111_111,
                        ).forEach { (label, mode) ->
                            FilterChip(
                                selected = deepProps.posixMode == mode,
                                onClick = { onApplyChmod(target, mode) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }

                if (!target.isDirectory) {
                    HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                    val checksum = deepProps.checksum
                    if (checksum == null) {
                        OutlinedButton(
                            onClick = { onComputeChecksums(target) },
                            enabled = !deepProps.isCalculating,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.prop_compute_checksums))
                        }
                    } else {
                        ChecksumRow("MD5", checksum.md5, onCopyText)
                        ChecksumRow("SHA-1", checksum.sha1, onCopyText)
                        ChecksumRow("SHA-256", checksum.sha256, onCopyText)

                        OutlinedTextField(
                            value = expectedHash,
                            onValueChange = { expectedHash = it },
                            label = { Text(stringResource(R.string.prop_verify_hash_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        val cleanExpected = expectedHash.trim().lowercase(Locale.ROOT)
                        if (cleanExpected.isNotEmpty()) {
                            val matched = cleanExpected == checksum.md5.lowercase(Locale.ROOT) ||
                                cleanExpected == checksum.sha1.lowercase(Locale.ROOT) ||
                                cleanExpected == checksum.sha256.lowercase(Locale.ROOT)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (matched) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (matched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(if (matched) R.string.prop_hash_match else R.string.prop_hash_mismatch),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (matched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (target.isDirectory && !target.isSafUri) {
                        OutlinedButton(onClick = { onPinHomeShortcut(target) }) {
                            Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_pin_home_shortcut), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (showVaultAction) {
                        OutlinedButton(onClick = { onToggleVault(target) }) {
                            Icon(
                                if (isInVault) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(if (isInVault) R.string.action_remove_vault else R.string.action_add_vault),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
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
private fun ChecksumRow(
    label: String,
    value: String,
    onCopy: (String) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = LocalNexoSurfaces.current.panelElevated,
        border = BorderStroke(0.5.dp, LocalNexoSurfaces.current.subtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = value.ifEmpty { "—" },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = { onCopy(value) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.browse_copy_path), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

private fun formatPosixMode(mode: Int): String {
    fun triad(shift: Int): String {
        val bits = (mode shr shift) and 7
        return buildString {
            append(if ((bits and 4) != 0) 'r' else '-')
            append(if ((bits and 2) != 0) 'w' else '-')
            append(if ((bits and 1) != 0) 'x' else '-')
        }
    }
    val octal = "%03o".format(Locale.ROOT, mode and 0x1FF)
    return "${triad(6)}${triad(3)}${triad(0)} ($octal)"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatchRenameDialog(
    entries: List<FileEntry>,
    onDismiss: () -> Unit,
    onApply: (List<BatchRenamePreviewItem>) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var mode by remember { mutableStateOf(BatchRenameMode.PREFIX_SUFFIX) }
    var paramA by remember { mutableStateOf("") }
    var paramB by remember { mutableStateOf("") }
    var startIndex by remember { mutableIntStateOf(1) }
    var caseChoice by remember { mutableStateOf("lower") }

    val effectiveParamA = if (mode == BatchRenameMode.LOWER_UPPER) caseChoice else paramA
    val previews = remember(entries, mode, effectiveParamA, paramB, startIndex) {
        buildBatchRenamePreviewLocal(
            entries = entries,
            mode = mode,
            paramA = effectiveParamA,
            paramB = paramB,
            startIndex = startIndex,
        )
    }
    val hasConflicts = previews.any { it.hasConflict }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.batch_rename_title, entries.size)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == BatchRenameMode.PREFIX_SUFFIX,
                        onClick = { mode = BatchRenameMode.PREFIX_SUFFIX; paramA = ""; paramB = "" },
                        label = { Text(stringResource(R.string.batch_mode_prefix_suffix), style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = mode == BatchRenameMode.FIND_REPLACE,
                        onClick = { mode = BatchRenameMode.FIND_REPLACE; paramA = ""; paramB = "" },
                        label = { Text(stringResource(R.string.batch_mode_find_replace), style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = mode == BatchRenameMode.NUMBERING,
                        onClick = { mode = BatchRenameMode.NUMBERING; paramA = "Item_"; paramB = "" },
                        label = { Text(stringResource(R.string.batch_mode_numbering), style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = mode == BatchRenameMode.LOWER_UPPER,
                        onClick = { mode = BatchRenameMode.LOWER_UPPER },
                        label = { Text(stringResource(R.string.batch_mode_case), style = MaterialTheme.typography.labelSmall) },
                    )
                }

                when (mode) {
                    BatchRenameMode.PREFIX_SUFFIX -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = paramA,
                                onValueChange = { paramA = it },
                                label = { Text(stringResource(R.string.batch_prefix)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = paramB,
                                onValueChange = { paramB = it },
                                label = { Text(stringResource(R.string.batch_suffix)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    BatchRenameMode.FIND_REPLACE -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = paramA,
                                onValueChange = { paramA = it },
                                label = { Text(stringResource(R.string.batch_find)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = paramB,
                                onValueChange = { paramB = it },
                                label = { Text(stringResource(R.string.batch_replace)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    BatchRenameMode.NUMBERING -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = paramA,
                                onValueChange = { paramA = it },
                                label = { Text(stringResource(R.string.batch_base_name)) },
                                singleLine = true,
                                modifier = Modifier.weight(2f),
                            )
                            OutlinedTextField(
                                value = startIndex.toString(),
                                onValueChange = { v -> startIndex = v.filter { it.isDigit() }.toIntOrNull() ?: 1 },
                                label = { Text(stringResource(R.string.batch_start_index)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    BatchRenameMode.LOWER_UPPER -> {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                "lower" to stringResource(R.string.batch_case_lower),
                                "upper" to stringResource(R.string.batch_case_upper),
                                "title" to stringResource(R.string.batch_case_title),
                            ).forEach { (key, label) ->
                                FilterChip(
                                    selected = caseChoice == key,
                                    onClick = { caseChoice = key },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = LocalNexoSurfaces.current.subtleBorder)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(previews, key = { it.entry.path }) { item ->
                        Column {
                            Text(
                                text = item.entry.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "→ ${item.newName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = if (item.hasConflict) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (item.hasConflict) {
                                    Text(
                                        text = stringResource(R.string.batch_preview_conflict),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(previews) },
                enabled = previews.isNotEmpty() && !hasConflicts,
            ) {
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

private fun buildBatchRenamePreviewLocal(
    entries: List<FileEntry>,
    mode: BatchRenameMode,
    paramA: String,
    paramB: String,
    startIndex: Int,
): List<BatchRenamePreviewItem> {
    val sorted = entries.sortedBy { it.name.lowercase(Locale.ROOT) }
    val proposedNames = mutableSetOf<String>()
    return sorted.mapIndexed { idx, entry ->
        val baseName = if (entry.isDirectory || entry.extension.isEmpty()) {
            entry.name
        } else {
            entry.name.substringBeforeLast('.')
        }
        val extSuffix = if (!entry.isDirectory && entry.extension.isNotEmpty()) ".${entry.extension}" else ""

        val renamedBase = when (mode) {
            BatchRenameMode.PREFIX_SUFFIX -> "${paramA}${baseName}${paramB}"
            BatchRenameMode.FIND_REPLACE -> if (paramA.isEmpty()) baseName else baseName.replace(paramA, paramB)
            BatchRenameMode.NUMBERING -> {
                val prefix = paramA.ifBlank { "File_" }
                val num = (startIndex + idx).toString().padStart(3, '0')
                "$prefix$num"
            }
            BatchRenameMode.LOWER_UPPER -> when (paramA.lowercase(Locale.ROOT)) {
                "upper" -> baseName.uppercase(Locale.ROOT)
                "title" -> baseName.split(' ', '_', '-').joinToString(" ") { w ->
                    w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
                }
                else -> baseName.lowercase(Locale.ROOT)
            }
        }
        val finalName = (renamedBase.trim().ifEmpty { baseName }) + extSuffix
        val dup = !proposedNames.add(finalName.lowercase(Locale.ROOT))
        val existsOnDisk = finalName != entry.name && !entry.isSafUri && File(entry.parentPath, finalName).exists()
        BatchRenamePreviewItem(
            entry = entry,
            newName = finalName,
            hasConflict = dup || existsOnDisk,
        )
    }
}
