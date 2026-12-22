package com.nexo.filemanager.feature.browse

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.format.FileClassifier
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.core.model.KeyStoreInspectResult
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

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
    onMinimizeToMiniPlayer: ((entry: FileEntry, positionMs: Int, durationMs: Int, isPlaying: Boolean) -> Unit)? = null,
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
                            AudioMiniPlayerPane(
                                entry = entry,
                                onMinimizeToMiniPlayer = onMinimizeToMiniPlayer?.let { cb ->
                                    { e, pos, dur, playing ->
                                        cb(e, pos, dur, playing)
                                        onClose()
                                    }
                                },
                            )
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
