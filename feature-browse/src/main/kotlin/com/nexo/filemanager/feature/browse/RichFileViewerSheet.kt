package com.nexo.filemanager.feature.browse

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.media.MediaPlayer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.KeyStoreInspectResult
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import kotlinx.coroutines.delay
import java.io.File
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RichFileViewerDialog(
    entry: FileEntry,
    siblingImages: List<FileEntry>,
    initialText: String?,
    hexContent: String?,
    keyStoreResult: KeyStoreInspectResult?,
    selectedCharset: String,
    isMarkdownMode: Boolean,
    isEditMode: Boolean,
    onChangeCharset: (FileEntry, String) -> Unit,
    onSaveText: (FileEntry, String, String) -> Unit,
    onInspectKeyStore: (FileEntry, String?) -> Unit,
    onLoadHex: (FileEntry) -> Unit,
    onCopyText: (String) -> Unit,
    onOpenWithSystem: (FileEntry) -> Unit,
    onShare: (FileEntry) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val ext = entry.extension.lowercase()
    val isMarkdown = FileClassifier.isMarkdown(ext)
    val isKeyStore = FileClassifier.isKeyStoreOrCert(ext)
    val isPdf = ext == "pdf"
    val isImage = entry.category == FileCategory.IMAGES
    val isAudio = entry.category == FileCategory.AUDIO
    val isVideo = entry.category == FileCategory.VIDEOS
    val isText = initialText != null || FileClassifier.isTextPreviewable(ext)

    var showHex by remember(entry.path) { mutableStateOf(!isImage && !isPdf && !isAudio && !isVideo && !isKeyStore && !isText) }
    var markdownPreview by remember(entry.path, isMarkdownMode) { mutableStateOf(isMarkdown && isMarkdownMode && !isEditMode) }
    var editableText by remember(entry.path, initialText) { mutableStateOf(initialText.orEmpty()) }
    var isDirty by remember(entry.path, initialText) { mutableStateOf(false) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = LocalNexoSurfaces.current.panelBase),
                    navigationIcon = {
                        IconButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (isDirty) stringResource(R.string.viewer_unsaved_changes) else ByteSizeFormatter.format(entry.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    actions = {
                        if (isText && !isKeyStore) {
                            IconButton(onClick = { showFindBar = !showFindBar }) {
                                Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.nav_search))
                            }
                            if (isDirty) {
                                IconButton(
                                    onClick = {
                                        onSaveText(entry, editableText, selectedCharset)
                                        isDirty = false
                                    },
                                    modifier = Modifier.testTag("viewer_save_button"),
                                ) {
                                    Icon(Icons.Rounded.Save, contentDescription = stringResource(R.string.action_save), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        if (!isImage && !isPdf && !isAudio && !isVideo) {
                            IconButton(
                                onClick = {
                                    showHex = !showHex
                                    if (showHex && hexContent == null) {
                                        onLoadHex(entry)
                                    }
                                },
                                modifier = Modifier.testTag("viewer_hex_toggle"),
                            ) {
                                Icon(
                                    Icons.Rounded.Code,
                                    contentDescription = stringResource(R.string.viewer_hex),
                                    tint = if (showHex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(onClick = { onShare(entry) }) {
                            Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share))
                        }
                        IconButton(onClick = { onOpenWithSystem(entry) }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(R.string.browse_open_with))
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when {
                    showHex -> {
                        HexDumpViewerPane(hexText = hexContent.orEmpty())
                    }
                    isKeyStore -> {
                        KeyStoreInspectorPane(
                            entry = entry,
                            result = keyStoreResult,
                            onUnlock = { pwd -> onInspectKeyStore(entry, pwd) },
                            onCopy = onCopyText,
                        )
                    }
                    isImage -> {
                        ImageGalleryViewerPane(
                            initialEntry = entry,
                            images = siblingImages.ifEmpty { listOf(entry) },
                        )
                    }
                    isPdf -> {
                        PdfDocumentViewerPane(entry = entry)
                    }
                    isAudio -> {
                        AudioMiniPlayerPane(entry = entry)
                    }
                    isVideo -> {
                        VideoMiniPlayerPane(entry = entry)
                    }
                    isText -> {
                        if (isMarkdown) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = markdownPreview,
                                    onClick = { markdownPreview = true },
                                    label = { Text(stringResource(R.string.viewer_preview)) },
                                )
                                FilterChip(
                                    selected = !markdownPreview,
                                    onClick = { markdownPreview = false },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(stringResource(R.string.viewer_edit_source)) },
                                )
                            }
                        }

                        if (showFindBar) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = findQuery,
                                    onValueChange = { findQuery = it },
                                    placeholder = { Text(stringResource(R.string.viewer_find_hint)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                if (findQuery.isNotBlank()) {
                                    val count = Regex(Regex.escape(findQuery), RegexOption.IGNORE_CASE)
                                        .findAll(editableText)
                                        .count()
                                    Text("$count", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }

                        if (!markdownPreview) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(R.string.viewer_encoding) + ":",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                listOf("UTF-8", "ISO-8859-1", "Shift_JIS", "GBK").forEach { cs ->
                                    FilterChip(
                                        selected = selectedCharset.equals(cs, ignoreCase = true),
                                        onClick = { onChangeCharset(entry, cs) },
                                        label = { Text(cs, style = MaterialTheme.typography.labelSmall) },
                                    )
                                }
                            }
                        }

                        if (markdownPreview) {
                            MarkdownRendererPane(text = editableText)
                        } else {
                            CodeTextEditorPane(
                                content = editableText,
                                highlightQuery = findQuery,
                                onValueChange = {
                                    editableText = it
                                    isDirty = true
                                },
                            )
                        }
                    }
                    else -> {
                        HexDumpViewerPane(hexText = hexContent.orEmpty())
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeTextEditorPane(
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
private fun MarkdownRendererPane(text: String) {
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
private fun KeyStoreInspectorPane(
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
private fun HexDumpViewerPane(hexText: String) {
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

@Composable
private fun ImageGalleryViewerPane(
    initialEntry: FileEntry,
    images: List<FileEntry>,
) {
    val context = LocalContext.current
    val startIdx = remember(initialEntry.path, images) {
        images.indexOfFirst { it.path == initialEntry.path }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = startIdx, pageCount = { images.size })
    var showExif by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val img = images[page]
            var scale by remember(img.path) { mutableFloatStateOf(1f) }
            var offsetX by remember(img.path) { mutableFloatStateOf(0f) }
            var offsetY by remember(img.path) { mutableFloatStateOf(0f) }
            var isLoading by remember(img.path) { mutableStateOf(true) }

            val imageRequest = remember(img.path, img.modifiedAtMillis, img.sizeBytes) {
                ImageRequest.Builder(context)
                    .data(if (img.isSafUri) img.path else File(img.path))
                    .memoryCacheKey("viewer_${img.path}_${img.sizeBytes}_${img.modifiedAtMillis}")
                    .size(1920, 1920)
                    .precision(Precision.INEXACT)
                    .scale(Scale.FIT)
                    .crossfade(false)
                    .build()
            }

            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = img.name,
                    contentScale = ContentScale.Fit,
                    onSuccess = { isLoading = false },
                    onError = { isLoading = false },
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(img.path) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        scale = 1f
                                        offsetX = 0f
                                        offsetY = 0f
                                    } else {
                                        scale = 2.5f
                                    }
                                },
                            )
                        }
                        .pointerInput(img.path) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale
                                if (newScale > 1f) {
                                    offsetX += pan.x
                                    offsetY += pan.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        }
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offsetX,
                            translationY = offsetY,
                        ),
                )
                if (isLoading) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                }
            }
        }

        val currentImg = images[pagerState.currentPage]
        Surface(
            color = Color.Black.copy(alpha = 0.65f),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${currentImg.name} (${pagerState.currentPage + 1}/${images.size})",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { showExif = !showExif }) {
                        Icon(Icons.Rounded.Info, contentDescription = stringResource(R.string.viewer_exif_title), tint = Color.White)
                    }
                }
                if (showExif && !currentImg.isSafUri) {
                    val exifSummary = remember(currentImg.path) { readExifSummary(currentImg.path) }
                    Text(
                        text = exifSummary,
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

private fun readExifSummary(path: String): String = runCatching {
    val exif = ExifInterface(path)
    val w = exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH) ?: "?"
    val h = exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH) ?: "?"
    val model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: "-"
    val date = exif.getAttribute(ExifInterface.TAG_DATETIME) ?: "-"
    "${w}×${h} · $model · $date"
}.getOrDefault("EXIF unavailable")

@Composable
private fun PdfDocumentViewerPane(entry: FileEntry) {
    val context = LocalContext.current
    var pageIndex by remember(entry.path) { mutableIntStateOf(0) }
    var pageCount by remember(entry.path) { mutableIntStateOf(0) }
    var bitmap by remember(entry.path) { mutableStateOf<Bitmap?>(null) }

    DisposableEffect(entry.path, pageIndex) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        runCatching {
            pfd = if (entry.isSafUri) {
                context.contentResolver.openFileDescriptor(Uri.parse(entry.path), "r")
            } else {
                ParcelFileDescriptor.open(File(entry.path), ParcelFileDescriptor.MODE_READ_ONLY)
            }
            pfd?.let { fd ->
                renderer = PdfRenderer(fd)
                val r = renderer!!
                pageCount = r.pageCount
                val clamped = pageIndex.coerceIn(0, (r.pageCount - 1).coerceAtLeast(0))
                if (r.pageCount > 0) {
                    r.openPage(clamped).use { page ->
                        val bmp = Bitmap.createBitmap(
                            (page.width * 2).coerceIn(400, 2000),
                            (page.height * 2).coerceIn(400, 2800),
                            Bitmap.Config.ARGB_8888,
                        )
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap = bmp
                    }
                }
            }
        }
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = { if (pageIndex > 0) pageIndex-- }, enabled = pageIndex > 0) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null)
            }
            Text(
                text = stringResource(R.string.viewer_pdf_page, (pageIndex + 1).coerceAtMost(pageCount.coerceAtLeast(1)), pageCount),
                style = MaterialTheme.typography.titleSmall,
            )
            OutlinedButton(onClick = { if (pageIndex < pageCount - 1) pageIndex++ }, enabled = pageIndex < pageCount - 1) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            bitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = entry.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun AudioMiniPlayerPane(entry: FileEntry) {
    val context = LocalContext.current
    var isPlaying by remember(entry.path) { mutableStateOf(false) }
    var isPrepared by remember(entry.path) { mutableStateOf(false) }
    var durationMs by remember(entry.path) { mutableIntStateOf(1) }
    var positionMs by remember(entry.path) { mutableIntStateOf(0) }
    val player = remember(entry.path) { MediaPlayer() }

    DisposableEffect(entry.path) {
        runCatching {
            if (entry.isSafUri) player.setDataSource(context, Uri.parse(entry.path))
            else player.setDataSource(entry.path)
            player.setOnPreparedListener { mp ->
                isPrepared = true
                durationMs = mp.duration.coerceAtLeast(1)
                mp.start()
                isPlaying = true
            }
            player.setOnCompletionListener { isPlaying = false }
            player.prepareAsync()
        }
        onDispose {
            runCatching { if (player.isPlaying) player.stop() }
            runCatching { player.release() }
        }
    }

    LaunchedEffect(isPlaying, isPrepared) {
        while (isPlaying && isPrepared) {
            positionMs = runCatching { player.currentPosition }.getOrDefault(0)
            delay(250L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(entry.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        Slider(
            value = positionMs.toFloat(),
            onValueChange = {
                positionMs = it.toInt()
                if (isPrepared) runCatching { player.seekTo(positionMs) }
            },
            valueRange = 0f..durationMs.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatMillis(positionMs), style = MaterialTheme.typography.labelSmall)
            Text(formatMillis(durationMs), style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            enabled = isPrepared,
            onClick = {
                if (isPlaying) {
                    runCatching { player.pause() }
                    isPlaying = false
                } else {
                    runCatching { player.start() }
                    isPlaying = true
                }
            },
        ) {
            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (isPlaying) R.string.viewer_audio_pause else R.string.viewer_audio_play))
        }
    }
}

@Composable
private fun VideoMiniPlayerPane(entry: FileEntry) {
    val context = LocalContext.current
    var isPrepared by remember(entry.path) { mutableStateOf(false) }
    var isPlaying by remember(entry.path) { mutableStateOf(false) }
    var durationMs by remember(entry.path) { mutableIntStateOf(1) }
    var positionMs by remember(entry.path) { mutableIntStateOf(0) }
    var videoWidth by remember(entry.path) { mutableIntStateOf(16) }
    var videoHeight by remember(entry.path) { mutableIntStateOf(9) }
    var showControls by remember { mutableStateOf(true) }
    val player = remember(entry.path) { MediaPlayer() }

    DisposableEffect(entry.path) {
        var disposed = false
        runCatching {
            if (entry.isSafUri) player.setDataSource(context, Uri.parse(entry.path))
            else player.setDataSource(entry.path)
            player.setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) {
                    videoWidth = w
                    videoHeight = h
                }
            }
            player.setOnPreparedListener { mp ->
                if (!disposed) {
                    isPrepared = true
                    durationMs = mp.duration.coerceAtLeast(1)
                    mp.start()
                    isPlaying = true
                }
            }
            player.setOnCompletionListener {
                isPlaying = false
                showControls = true
            }
            player.prepareAsync()
        }
        onDispose {
            disposed = true
            runCatching { player.setDisplay(null) }
            runCatching { if (player.isPlaying) player.stop() }
            runCatching { player.release() }
        }
    }

    LaunchedEffect(isPlaying, isPrepared) {
        while (isPlaying && isPrepared) {
            positionMs = runCatching { player.currentPosition }.getOrDefault(0)
            delay(250L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { showControls = !showControls })
            },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            runCatching { player.setDisplay(holder) }
                        }

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            runCatching { player.setDisplay(null) }
                        }
                    })
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (videoWidth > 0 && videoHeight > 0) {
                        Modifier
                    } else Modifier
                ),
            update = { surfaceView ->
                val parent = surfaceView.parent as? android.view.View
                val pw = parent?.width ?: 0
                val ph = parent?.height ?: 0
                if (pw > 0 && ph > 0 && videoWidth > 0 && videoHeight > 0) {
                    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
                    val parentRatio = pw.toFloat() / ph.toFloat()
                    val lp = surfaceView.layoutParams
                    if (videoRatio > parentRatio) {
                        lp.width = pw
                        lp.height = (pw / videoRatio).toInt().coerceAtLeast(1)
                    } else {
                        lp.height = ph
                        lp.width = (ph * videoRatio).toInt().coerceAtLeast(1)
                    }
                    surfaceView.layoutParams = lp
                }
            },
        )

        if (!isPrepared) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
        }

        if (showControls && isPrepared) {
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (isPlaying) {
                                    runCatching { player.pause() }
                                    isPlaying = false
                                } else {
                                    runCatching { player.start() }
                                    isPlaying = true
                                }
                            },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (isPlaying) R.string.viewer_audio_pause else R.string.viewer_audio_play
                                ),
                                tint = Color.White,
                            )
                        }
                        Slider(
                            value = positionMs.toFloat(),
                            onValueChange = {
                                positionMs = it.toInt()
                                runCatching { player.seekTo(positionMs) }
                            },
                            valueRange = 0f..durationMs.toFloat(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(formatMillis(positionMs), style = MaterialTheme.typography.labelSmall, color = Color.White)
                        Text(formatMillis(durationMs), style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
        }
    }
}

private fun formatMillis(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}
