package com.nexo.filemanager.feature.browse

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomOutMap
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
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.imageLoader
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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

    var activeMediaEntry by remember(entry.path) { mutableStateOf(entry) }
    var showMediaChrome by remember(entry.path) { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        if (isImage || isVideo) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                if (isImage) {
                    ImageGalleryViewerPane(
                        initialEntry = entry,
                        images = siblingImages.ifEmpty { listOf(entry) },
                        showChrome = showMediaChrome,
                        onToggleChrome = { showMediaChrome = !showMediaChrome },
                        onCurrentImageChanged = { current -> activeMediaEntry = current },
                        onOpenWithSystem = onOpenWithSystem,
                    )
                } else {
                    VideoMiniPlayerPane(
                        entry = entry,
                        showChrome = showMediaChrome,
                        onToggleChrome = { showMediaChrome = !showMediaChrome },
                        onSetChromeVisible = { visible -> showMediaChrome = visible },
                        onOpenWithSystem = onOpenWithSystem,
                    )
                }

                AnimatedVisibility(
                    visible = showMediaChrome,
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut() + slideOutVertically { -it / 2 },
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    TopAppBar(
                        windowInsets = WindowInsets.statusBars,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Black.copy(alpha = 0.62f),
                            titleContentColor = Color.White,
                            navigationIconContentColor = Color.White,
                            actionIconContentColor = Color.White,
                        ),
                        navigationIcon = {
                            IconButton(onClick = onClose, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = activeMediaEntry.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = ByteSizeFormatter.format(activeMediaEntry.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = { onShare(activeMediaEntry) }) {
                                Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share))
                            }
                            IconButton(onClick = { onOpenWithSystem(activeMediaEntry) }) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(R.string.browse_open_with))
                            }
                        },
                    )
                }
            }
        } else {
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
                            if (!isPdf && !isAudio) {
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
                        isPdf -> {
                            PdfDocumentViewerPane(entry = entry)
                        }
                        isAudio -> {
                            AudioMiniPlayerPane(entry = entry)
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
    showChrome: Boolean,
    onToggleChrome: () -> Unit,
    onCurrentImageChanged: (FileEntry) -> Unit,
    onOpenWithSystem: (FileEntry) -> Unit,
) {
    val context = LocalContext.current
    val startIdx = remember(initialEntry.path, images) {
        images.indexOfFirst { it.path == initialEntry.path }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = startIdx, pageCount = { images.size })
    var showExif by remember { mutableStateOf(false) }
    var activeScale by remember(pagerState.currentPage) { mutableFloatStateOf(1f) }
    var activeRotation by remember(pagerState.currentPage) { mutableFloatStateOf(0f) }
    var resetSignal by remember { mutableIntStateOf(0) }
    var rotateSignal by remember { mutableIntStateOf(0) }

    LaunchedEffect(pagerState.currentPage, images) {
        activeScale = 1f
        activeRotation = 0f
        images.getOrNull(pagerState.currentPage)?.let(onCurrentImageChanged)

        // Preload adjacent gallery images in background for zero-spinner swiping
        listOf(pagerState.currentPage - 1, pagerState.currentPage + 1)
            .filter { it in images.indices }
            .forEach { adjIdx ->
                val adj = images[adjIdx]
                val req = ImageRequest.Builder(context)
                    .data(if (adj.isSafUri) adj.path else File(adj.path))
                    .memoryCacheKey("viewer_${adj.path}_${adj.sizeBytes}_${adj.modifiedAtMillis}")
                    .size(2048, 2048)
                    .precision(Precision.INEXACT)
                    .scale(Scale.FIT)
                    .allowHardware(true)
                    .build()
                context.imageLoader.enqueue(req)
            }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = activeScale <= 1.02f,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val img = images[page]
            var scale by remember(img.path) { mutableFloatStateOf(1f) }
            var offsetX by remember(img.path) { mutableFloatStateOf(0f) }
            var offsetY by remember(img.path) { mutableFloatStateOf(0f) }
            var rotationDeg by remember(img.path) { mutableFloatStateOf(0f) }
            var containerSize by remember(img.path) { mutableStateOf(IntSize.Zero) }
            var isLoading by remember(img.path) { mutableStateOf(true) }
            var isError by remember(img.path) { mutableStateOf(false) }

            val animatedRotation by animateFloatAsState(
                targetValue = rotationDeg,
                label = "imageRotation",
            )

            LaunchedEffect(pagerState.currentPage) {
                if (pagerState.currentPage != page) {
                    scale = 1f
                    offsetX = 0f
                    offsetY = 0f
                    rotationDeg = 0f
                }
            }

            LaunchedEffect(resetSignal) {
                if (pagerState.currentPage == page && resetSignal > 0) {
                    scale = 1f
                    offsetX = 0f
                    offsetY = 0f
                    rotationDeg = 0f
                    activeScale = 1f
                    activeRotation = 0f
                }
            }

            LaunchedEffect(rotateSignal) {
                if (pagerState.currentPage == page && rotateSignal > 0) {
                    rotationDeg += 90f
                    activeRotation = rotationDeg
                }
            }

            val imageRequest = remember(img.path, img.modifiedAtMillis, img.sizeBytes) {
                ImageRequest.Builder(context)
                    .data(if (img.isSafUri) img.path else File(img.path))
                    .memoryCacheKey("viewer_${img.path}_${img.sizeBytes}_${img.modifiedAtMillis}")
                    .size(2400, 2400)
                    .precision(Precision.INEXACT)
                    .scale(Scale.FIT)
                    .allowHardware(true)
                    .crossfade(false)
                    .build()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged { containerSize = it },
                contentAlignment = Alignment.Center,
            ) {
                if (isError) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(56.dp),
                        )
                        Text(
                            text = stringResource(R.string.viewer_image_error),
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        OutlinedButton(onClick = { onOpenWithSystem(img) }) {
                            Text(stringResource(R.string.browse_open_with), color = Color.White)
                        }
                    }
                } else {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = img.name,
                        contentScale = ContentScale.Fit,
                        onSuccess = {
                            isLoading = false
                            isError = false
                        },
                        onError = {
                            isLoading = false
                            isError = true
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(img.path) {
                                detectTapGestures(
                                    onTap = { onToggleChrome() },
                                    onDoubleTap = { tapOffset ->
                                        if (scale > 1.2f) {
                                            scale = 1f
                                            offsetX = 0f
                                            offsetY = 0f
                                        } else {
                                            val targetScale = 2.5f
                                            scale = targetScale
                                            val cx = containerSize.width / 2f
                                            val cy = containerSize.height / 2f
                                            val maxOx = ((targetScale - 1f) * containerSize.width / 2f).coerceAtLeast(0f)
                                            val maxOy = ((targetScale - 1f) * containerSize.height / 2f).coerceAtLeast(0f)
                                            offsetX = ((cx - tapOffset.x) * (targetScale - 1f)).coerceIn(-maxOx, maxOx)
                                            offsetY = ((cy - tapOffset.y) * (targetScale - 1f)).coerceIn(-maxOy, maxOy)
                                        }
                                        if (pagerState.currentPage == page) {
                                            activeScale = scale
                                        }
                                    },
                                )
                            }
                            .pointerInput(img.path) {
                                // Only intercept pan/zoom when pinch-zooming or already zoomed in,
                                // letting single-finger horizontal swipes pass cleanly to HorizontalPager.
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        val pressedCount = event.changes.count { it.pressed }
                                        val isPinching = pressedCount >= 2
                                        if (isPinching || scale > 1.02f) {
                                            val zoom = event.calculateZoom()
                                            val pan = event.calculatePan()
                                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                                            scale = newScale
                                            if (pagerState.currentPage == page) {
                                                activeScale = newScale
                                            }
                                            if (newScale > 1.02f) {
                                                val maxOx = ((newScale - 1f) * containerSize.width / 2f).coerceAtLeast(0f)
                                                val maxOy = ((newScale - 1f) * containerSize.height / 2f).coerceAtLeast(0f)
                                                offsetX = (offsetX + pan.x).coerceIn(-maxOx, maxOx)
                                                offsetY = (offsetY + pan.y).coerceIn(-maxOy, maxOy)
                                            } else {
                                                offsetX = 0f
                                                offsetY = 0f
                                            }
                                            if (isPinching || scale > 1.02f) {
                                                event.changes.forEach { change ->
                                                    if (change.positionChanged()) change.consume()
                                                }
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY,
                                rotationZ = animatedRotation,
                            ),
                    )
                    if (isLoading) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                    }
                }
            }
        }

        val currentImg = images[pagerState.currentPage]
        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${pagerState.currentPage + 1} / ${images.size}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = currentImg.name,
                                color = Color.White.copy(alpha = 0.8f),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (activeScale > 1.02f || abs(activeRotation % 360f) > 0.5f) {
                            IconButton(
                                onClick = { resetSignal++ },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    Icons.Rounded.ZoomOutMap,
                                    contentDescription = stringResource(R.string.viewer_reset_zoom),
                                    tint = Color.White,
                                )
                            }
                        }
                        IconButton(
                            onClick = { rotateSignal++ },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.RotateRight,
                                contentDescription = stringResource(R.string.viewer_rotate_image),
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = { showExif = !showExif },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = stringResource(R.string.viewer_exif_title),
                                tint = if (showExif) MaterialTheme.colorScheme.primary else Color.White,
                            )
                        }
                    }
                    if (showExif && !currentImg.isSafUri) {
                        val exifSummary = remember(currentImg.path) { readExifSummary(currentImg.path) }
                        Text(
                            text = exifSummary,
                            color = Color.White.copy(alpha = 0.88f),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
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
    val aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" }
    val iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)?.let { "ISO $it" }
    val date = exif.getAttribute(ExifInterface.TAG_DATETIME) ?: "-"
    listOfNotNull("${w}×${h}", model, aperture, iso, date).joinToString(" · ")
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
    var isScrubbing by remember(entry.path) { mutableStateOf(false) }
    var scrubMs by remember(entry.path) { mutableIntStateOf(0) }
    var playbackSpeed by remember(entry.path) { mutableFloatStateOf(1f) }
    val player = remember(entry.path) { MediaPlayer() }

    DisposableEffect(entry.path) {
        var disposed = false
        runCatching {
            if (entry.isSafUri) player.setDataSource(context, Uri.parse(entry.path))
            else player.setDataSource(entry.path)
            player.setOnPreparedListener { mp ->
                if (!disposed) {
                    isPrepared = true
                    durationMs = mp.duration.coerceAtLeast(1)
                    mp.start()
                    isPlaying = true
                }
            }
            player.setOnCompletionListener { isPlaying = false }
            player.prepareAsync()
        }
        onDispose {
            disposed = true
            runCatching { if (player.isPlaying) player.stop() }
            runCatching { player.release() }
        }
    }

    LaunchedEffect(isPlaying, isPrepared, isScrubbing) {
        while (isPlaying && isPrepared) {
            if (!isScrubbing) {
                positionMs = runCatching { player.currentPosition }.getOrDefault(0)
            }
            delay(250L)
        }
    }

    val displayedPos = if (isScrubbing) scrubMs else positionMs

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = entry.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(16.dp))
        Slider(
            value = displayedPos.toFloat().coerceIn(0f, durationMs.toFloat()),
            onValueChange = {
                isScrubbing = true
                scrubMs = it.toInt()
            },
            onValueChangeFinished = {
                positionMs = scrubMs
                if (isPrepared) runCatching { player.seekTo(scrubMs) }
                isScrubbing = false
            },
            valueRange = 0f..durationMs.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatMillis(displayedPos), style = MaterialTheme.typography.labelSmall)
            Text(formatMillis(durationMs), style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(16.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                enabled = isPrepared,
                onClick = {
                    val target = (positionMs - 10_000).coerceAtLeast(0)
                    positionMs = target
                    runCatching { player.seekTo(target) }
                },
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(Icons.Rounded.Replay10, contentDescription = stringResource(R.string.viewer_seek_back_10))
            }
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
            IconButton(
                enabled = isPrepared,
                onClick = {
                    val target = (positionMs + 10_000).coerceAtMost(durationMs)
                    positionMs = target
                    runCatching { player.seekTo(target) }
                },
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(Icons.Rounded.Forward10, contentDescription = stringResource(R.string.viewer_seek_fwd_10))
            }
            OutlinedButton(
                enabled = isPrepared,
                onClick = {
                    val nextSpeed = nextPlaybackSpeed(playbackSpeed)
                    playbackSpeed = nextSpeed
                    runCatching {
                        player.playbackParams = PlaybackParams().setSpeed(nextSpeed)
                        if (!isPlaying) {
                            player.pause()
                        }
                    }
                },
            ) {
                Text(formatSpeedLabel(playbackSpeed))
            }
        }
    }
}

private enum class VideoScaleMode {
    FIT,
    FILL,
}

@Composable
private fun VideoMiniPlayerPane(
    entry: FileEntry,
    showChrome: Boolean,
    onToggleChrome: () -> Unit,
    onSetChromeVisible: (Boolean) -> Unit,
    onOpenWithSystem: (FileEntry) -> Unit,
) {
    val context = LocalContext.current
    var isPrepared by remember(entry.path) { mutableStateOf(false) }
    var isPlaying by remember(entry.path) { mutableStateOf(false) }
    var hasError by remember(entry.path) { mutableStateOf(false) }
    var durationMs by remember(entry.path) { mutableIntStateOf(1) }
    var positionMs by remember(entry.path) { mutableIntStateOf(0) }
    var isScrubbing by remember(entry.path) { mutableStateOf(false) }
    var scrubMs by remember(entry.path) { mutableIntStateOf(0) }
    var videoWidth by remember(entry.path) { mutableIntStateOf(16) }
    var videoHeight by remember(entry.path) { mutableIntStateOf(9) }
    var metaRawWidth by remember(entry.path) { mutableIntStateOf(0) }
    var metaRawHeight by remember(entry.path) { mutableIntStateOf(0) }
    var metaRotation by remember(entry.path) { mutableIntStateOf(0) }
    var scaleMode by remember(entry.path) { mutableStateOf(VideoScaleMode.FIT) }
    var isMuted by remember(entry.path) { mutableStateOf(false) }
    var isLooping by remember(entry.path) { mutableStateOf(false) }
    var playbackSpeed by remember(entry.path) { mutableFloatStateOf(1f) }
    var videoZoom by remember(entry.path) { mutableFloatStateOf(1f) }
    var videoPanX by remember(entry.path) { mutableFloatStateOf(0f) }
    var videoPanY by remember(entry.path) { mutableFloatStateOf(0f) }
    var containerSize by remember(entry.path) { mutableStateOf(IntSize.Zero) }
    var seekBadgeText by remember { mutableStateOf<String?>(null) }
    var activeSurface by remember(entry.path) { mutableStateOf<Surface?>(null) }
    val player = remember(entry.path) { MediaPlayer() }

    // Read accurate container aspect ratio & rotation before playback starts
    LaunchedEffect(entry.path) {
        val meta = withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    if (entry.isSafUri) retriever.setDataSource(context, Uri.parse(entry.path))
                    else retriever.setDataSource(entry.path)
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    Triple(w, h, rot)
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()
        }
        if (meta != null && meta.first > 0 && meta.second > 0) {
            val (rawW, rawH, rot) = meta
            metaRawWidth = rawW
            metaRawHeight = rawH
            metaRotation = rot
            val isSwapped = rot == 90 || rot == 270
            videoWidth = if (isSwapped) rawH else rawW
            videoHeight = if (isSwapped) rawW else rawH
        }
    }

    DisposableEffect(entry.path) {
        var disposed = false
        runCatching {
            if (entry.isSafUri) player.setDataSource(context, Uri.parse(entry.path))
            else player.setDataSource(entry.path)
            player.setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0 && !disposed) {
                    val shouldSwap = (metaRotation == 90 || metaRotation == 270) &&
                        metaRawWidth > 0 && metaRawHeight > 0 &&
                        w == metaRawWidth && h == metaRawHeight && w != h
                    videoWidth = if (shouldSwap) h else w
                    videoHeight = if (shouldSwap) w else h
                }
            }
            player.setOnPreparedListener { mp ->
                if (!disposed) {
                    runCatching { mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT) }
                    isPrepared = true
                    hasError = false
                    durationMs = mp.duration.coerceAtLeast(1)
                    mp.isLooping = isLooping
                    if (isMuted) mp.setVolume(0f, 0f)
                    mp.start()
                    isPlaying = true
                }
            }
            player.setOnCompletionListener {
                if (!disposed && !isLooping) {
                    isPlaying = false
                    onSetChromeVisible(true)
                }
            }
            player.setOnErrorListener { _, _, _ ->
                if (!disposed) {
                    hasError = true
                    isPrepared = true
                    isPlaying = false
                    onSetChromeVisible(true)
                }
                true
            }
            player.prepareAsync()
        }.onFailure {
            hasError = true
            isPrepared = true
        }
        onDispose {
            disposed = true
            runCatching { player.setSurface(null) }
            runCatching { activeSurface?.release() }
            activeSurface = null
            runCatching { if (player.isPlaying) player.stop() }
            runCatching { player.release() }
        }
    }

    LaunchedEffect(isPlaying, isPrepared, isScrubbing) {
        while (isPlaying && isPrepared) {
            if (!isScrubbing) {
                positionMs = runCatching { player.currentPosition }.getOrDefault(0)
            }
            delay(200L)
        }
    }

    // Auto-hide controls cleanly while watching
    LaunchedEffect(showChrome, isPlaying, isPrepared, isScrubbing, hasError) {
        if (showChrome && isPlaying && isPrepared && !isScrubbing && !hasError) {
            delay(3_500L)
            onSetChromeVisible(false)
        }
    }

    LaunchedEffect(seekBadgeText) {
        if (seekBadgeText != null) {
            delay(750L)
            seekBadgeText = null
        }
    }

    val displayedPos = if (isScrubbing) scrubMs else positionMs

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
            .pointerInput(entry.path, durationMs, isPrepared) {
                detectTapGestures(
                    onTap = { onToggleChrome() },
                    onDoubleTap = { offset ->
                        if (!isPrepared || hasError) return@detectTapGestures
                        val width = containerSize.width.toFloat().coerceAtLeast(1f)
                        when {
                            offset.x < width * 0.35f -> {
                                val next = (positionMs - 10_000).coerceAtLeast(0)
                                positionMs = next
                                runCatching { player.seekTo(next) }
                                seekBadgeText = "-10s"
                            }
                            offset.x > width * 0.65f -> {
                                val next = (positionMs + 10_000).coerceAtMost(durationMs)
                                positionMs = next
                                runCatching { player.seekTo(next) }
                                seekBadgeText = "+10s"
                            }
                            else -> {
                                if (isPlaying) {
                                    runCatching { player.pause() }
                                    isPlaying = false
                                    onSetChromeVisible(true)
                                } else {
                                    runCatching { player.start() }
                                    isPlaying = true
                                }
                            }
                        }
                    },
                )
            }
            .pointerInput(entry.path) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2 || videoZoom > 1.02f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val nextZoom = (videoZoom * zoom).coerceIn(1f, 4f)
                            videoZoom = nextZoom
                            if (nextZoom > 1.02f) {
                                val maxOx = ((nextZoom - 1f) * containerSize.width / 2f).coerceAtLeast(0f)
                                val maxOy = ((nextZoom - 1f) * containerSize.height / 2f).coerceAtLeast(0f)
                                videoPanX = (videoPanX + pan.x).coerceIn(-maxOx, maxOx)
                                videoPanY = (videoPanY + pan.y).coerceIn(-maxOy, maxOy)
                            } else {
                                videoPanX = 0f
                                videoPanY = 0f
                            }
                            if (pressedCount >= 2 || videoZoom > 1.02f) {
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (hasError) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(56.dp),
                )
                Text(
                    text = stringResource(R.string.viewer_video_error),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = { onOpenWithSystem(entry) }) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.browse_open_with))
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                contentAlignment = Alignment.Center,
            ) {
                val safeW = videoWidth.coerceAtLeast(1)
                val safeH = videoHeight.coerceAtLeast(1)
                val videoRatio = (safeW.toFloat() / safeH.toFloat()).coerceIn(0.1f, 10f)
                val boxRatio = if (maxHeight > 0.dp) maxWidth.value / maxHeight.value else 1f
                val fillByWidth = when (scaleMode) {
                    VideoScaleMode.FIT -> videoRatio >= boxRatio
                    VideoScaleMode.FILL -> videoRatio < boxRatio
                }
                val aspectModifier = if (fillByWidth) {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(videoRatio)
                } else {
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(videoRatio)
                }

                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            isOpaque = true
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                    val surface = Surface(st)
                                    activeSurface?.release()
                                    activeSurface = surface
                                    runCatching { player.setSurface(surface) }
                                }

                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    runCatching { player.setSurface(null) }
                                    runCatching { activeSurface?.release() }
                                    activeSurface = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                            }
                        }
                    },
                    modifier = aspectModifier.graphicsLayer(
                        scaleX = videoZoom,
                        scaleY = videoZoom,
                        translationX = videoPanX,
                        translationY = videoPanY,
                    ),
                )
            }
        }

        if (!isPrepared) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
        }

        seekBadgeText?.let { badge ->
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(20.dp),
            ) {
                Text(
                    text = badge,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = showChrome && isPrepared && !hasError,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.74f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatMillis(displayedPos),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                        Slider(
                            value = displayedPos.toFloat().coerceIn(0f, durationMs.toFloat()),
                            onValueChange = {
                                isScrubbing = true
                                scrubMs = it.toInt()
                            },
                            onValueChangeFinished = {
                                positionMs = scrubMs
                                runCatching { player.seekTo(scrubMs) }
                                isScrubbing = false
                            },
                            valueRange = 0f..durationMs.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                        )
                        Text(
                            text = formatMillis(durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val next = (positionMs - 10_000).coerceAtLeast(0)
                                    positionMs = next
                                    runCatching { player.seekTo(next) }
                                    seekBadgeText = "-10s"
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    Icons.Rounded.Replay10,
                                    contentDescription = stringResource(R.string.viewer_seek_back_10),
                                    tint = Color.White,
                                )
                            }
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
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    val next = (positionMs + 10_000).coerceAtMost(durationMs)
                                    positionMs = next
                                    runCatching { player.seekTo(next) }
                                    seekBadgeText = "+10s"
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    Icons.Rounded.Forward10,
                                    contentDescription = stringResource(R.string.viewer_seek_fwd_10),
                                    tint = Color.White,
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    isMuted = !isMuted
                                    val vol = if (isMuted) 0f else 1f
                                    runCatching { player.setVolume(vol, vol) }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = stringResource(
                                        if (isMuted) R.string.viewer_video_unmute else R.string.viewer_video_mute
                                    ),
                                    tint = if (isMuted) MaterialTheme.colorScheme.error else Color.White,
                                )
                            }
                            IconButton(
                                onClick = {
                                    isLooping = !isLooping
                                    runCatching { player.isLooping = isLooping }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Repeat,
                                    contentDescription = stringResource(R.string.viewer_video_loop),
                                    tint = if (isLooping) MaterialTheme.colorScheme.primary else Color.White,
                                )
                            }
                            Surface(
                                onClick = {
                                    val nextSpeed = nextPlaybackSpeed(playbackSpeed)
                                    playbackSpeed = nextSpeed
                                    runCatching {
                                        player.playbackParams = PlaybackParams().setSpeed(nextSpeed)
                                        if (!isPlaying) {
                                            player.pause()
                                        }
                                    }
                                },
                                color = Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.padding(end = 4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.Speed, contentDescription = stringResource(R.string.viewer_video_speed), tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(formatSpeedLabel(playbackSpeed), style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                            }
                            IconButton(
                                onClick = {
                                    videoZoom = 1f
                                    videoPanX = 0f
                                    videoPanY = 0f
                                    scaleMode = if (scaleMode == VideoScaleMode.FIT) VideoScaleMode.FILL else VideoScaleMode.FIT
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    imageVector = if (scaleMode == VideoScaleMode.FIT) Icons.Rounded.CropFree else Icons.Rounded.FitScreen,
                                    contentDescription = stringResource(
                                        if (scaleMode == VideoScaleMode.FIT) R.string.viewer_video_fill else R.string.viewer_video_fit
                                    ),
                                    tint = if (scaleMode == VideoScaleMode.FILL) MaterialTheme.colorScheme.primary else Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun nextPlaybackSpeed(current: Float): Float = when {
    current < 0.7f -> 0.75f
    current < 0.9f -> 1.0f
    current < 1.2f -> 1.25f
    current < 1.4f -> 1.5f
    current < 1.9f -> 2.0f
    else -> 0.5f
}

private fun formatSpeedLabel(speed: Float): String {
    return if (speed == 1.0f || speed == 2.0f) {
        "${speed.toInt()}x"
    } else {
        String.format(Locale.US, "%.2gx", speed)
    }
}

private fun formatMillis(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val hrs = totalSec / 3600
    val min = (totalSec % 3600) / 60
    val sec = totalSec % 60
    return if (hrs > 0) {
        "%d:%02d:%02d".format(hrs, min, sec)
    } else {
        "%02d:%02d".format(min, sec)
    }
}
