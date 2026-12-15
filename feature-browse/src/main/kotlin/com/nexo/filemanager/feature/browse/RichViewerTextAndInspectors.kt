package com.nexo.filemanager.feature.browse

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.KeyStoreInspectResult
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import java.text.DateFormat
import java.util.Date

@Composable
internal fun CodeTextEditorPane(
    content: String,
    highlightQuery: String,
    onValueChange: (String) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val lines = remember(content) { content.split('\n').size.coerceAtLeast(1) }
    val scrollState = rememberScrollState()
    val horizScroll = rememberScrollState()

    Row(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(8.dp),
    ) {
        Text(
            text = (1..lines).joinToString("\n"),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMono,
                lineHeight = 20.sp,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier
                .background(surfaces.panelBase)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = content,
            onValueChange = onValueChange,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                fontFamily = JetBrainsMono,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 20.sp,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(horizScroll)
                .padding(vertical = 6.dp, horizontal = 4.dp),
        )
    }
}

@Composable
internal fun MarkdownRendererPane(text: String) {
    val surfaces = LocalNexoSurfaces.current
    val scroll = rememberScrollState()
    val blocks = remember(text) { text.lines() }
    var inCodeBlock = false

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val codeBuffer = StringBuilder()
        for (rawLine in blocks) {
            val line = rawLine.trimEnd()
            if (line.trimStart().startsWith("```")) {
                if (inCodeBlock) {
                    Surface(
                        color = surfaces.panelElevated,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, surfaces.subtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = codeBuffer.toString().trimEnd(),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                            modifier = Modifier
                                .padding(12.dp)
                                .horizontalScroll(rememberScrollState()),
                        )
                    }
                    codeBuffer.clear()
                    inCodeBlock = false
                } else {
                    inCodeBlock = true
                }
                continue
            }
            if (inCodeBlock) {
                codeBuffer.appendLine(rawLine)
                continue
            }

            when {
                line == "---" || line == "***" -> HorizontalDivider(thickness = 1.dp, color = surfaces.subtleBorder)
                line.startsWith("### ") -> Text(
                    text = line.removePrefix("### "),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                line.startsWith("## ") -> Text(
                    text = line.removePrefix("## "),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                line.startsWith("# ") -> Text(
                    text = line.removePrefix("# "),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                line.startsWith("- ") || line.startsWith("* ") -> Row {
                    Text("• ", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(formatInlineMarkdown(line.substring(2)), style = MaterialTheme.typography.bodyMedium)
                }
                line.startsWith("> ") -> Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = formatInlineMarkdown(line.removePrefix("> ")),
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        modifier = Modifier.padding(10.dp),
                    )
                }
                line.isNotBlank() -> Text(formatInlineMarkdown(line), style = MaterialTheme.typography.bodyMedium)
                else -> Spacer(Modifier.height(2.dp))
            }
        }
    }
}

private fun formatInlineMarkdown(line: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < line.length) {
        when {
            line.startsWith("**", i) -> {
                val end = line.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(line.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(line[i++])
                }
            }
            line[i] == '`' -> {
                val end = line.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)) {
                        append(line.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(line[i++])
                }
            }
            else -> append(line[i++])
        }
    }
}

@Composable
internal fun KeyStoreInspectorPane(
    entry: FileEntry,
    result: KeyStoreInspectResult?,
    onUnlock: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    var password by remember(entry.path) { mutableStateOf("") }
    var pwdVisible by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(stringResource(R.string.viewer_keystore_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (result != null) {
                    Text(result.format, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.viewer_keystore_pwd)) },
                singleLine = true,
                visualTransformation = if (pwdVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { pwdVisible = !pwdVisible }) {
                        Icon(if (pwdVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = null)
                    }
                },
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { onUnlock(password) }) {
                Text(stringResource(R.string.viewer_unlock))
            }
        }

        result?.errorMessage?.let { err ->
            Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        if (result != null && result.aliases.isNotEmpty()) {
            Text(
                text = stringResource(R.string.viewer_aliases_count, result.aliases.size),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            result.aliases.forEach { item ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = surfaces.panelElevated,
                    border = BorderStroke(1.dp, surfaces.subtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${item.alias} (${item.entryType})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (item.algorithm.isNotBlank()) {
                            Text(item.algorithm, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        if (item.subject.isNotBlank()) {
                            Text("Subject: ${item.subject}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (item.issuer.isNotBlank()) {
                            Text("Issuer: ${item.issuer}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (item.validUntilMillis > 0L) {
                            Text(
                                text = stringResource(R.string.viewer_valid_until, DateFormat.getDateInstance().format(Date(item.validUntilMillis))),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        if (item.sha1Fingerprint.isNotBlank()) {
                            FingerprintCopyRow("SHA-1", item.sha1Fingerprint, onCopy)
                        }
                        if (item.sha256Fingerprint.isNotBlank()) {
                            FingerprintCopyRow("SHA-256", item.sha256Fingerprint, onCopy)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FingerprintCopyRow(label: String, value: String, onCopy: (String) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { onCopy(value) }) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun HexDumpViewerPane(hexText: String) {
    Surface(
        color = LocalNexoSurfaces.current.panelElevated,
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp),
    ) {
        Text(
            text = hexText.ifBlank { stringResource(R.string.browse_empty_file) },
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, lineHeight = 18.sp),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
        )
    }
}
