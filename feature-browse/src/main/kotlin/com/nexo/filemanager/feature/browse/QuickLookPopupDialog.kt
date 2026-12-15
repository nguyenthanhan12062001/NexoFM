package com.nexo.filemanager.feature.browse

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.nexo.filemanager.core.format.ByteSizeFormatter
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R
import com.nexo.filemanager.designsystem.components.NexoFileBadgeIcon
import com.nexo.filemanager.designsystem.theme.JetBrainsMono
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

private val QUICK_LOOK_TEXT_EXTENSIONS = setOf(
    "txt", "md", "markdown", "json", "xml", "yaml", "yml", "ini", "conf", "cfg",
    "log", "csv", "tsv", "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx",
    "html", "htm", "css", "scss", "sh", "bash", "sql", "gradle", "properties", "php",
)

private val QUICK_LOOK_ZIP_EXTENSIONS = setOf(
    "zip", "jar", "apk", "apks", "xapk", "epub",
)

private data class QuickLookZipRow(
    val path: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
)

@Composable
fun QuickLookPopupDialog(
    entry: FileEntry,
    onDismiss: () -> Unit,
    onOpenFullViewer: (FileEntry) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val context = LocalContext.current
    val surfaces = LocalNexoSurfaces.current
    val ext = entry.extension.lowercase()
    val isPdf = !entry.isDirectory && ext == "pdf"
    val isImage = !entry.isDirectory && entry.category == FileCategory.IMAGES
    val isText = !entry.isDirectory && (ext in QUICK_LOOK_TEXT_EXTENSIONS || entry.mimeType.startsWith("text/"))
    val isZip = !entry.isDirectory && ext in QUICK_LOOK_ZIP_EXTENSIONS

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
                .heightIn(max = 560.dp)
                .testTag("quick_look_dialog"),
            shape = MaterialTheme.shapes.large,
            color = surfaces.panelElevated,
            border = BorderStroke(1.dp, surfaces.subtleBorder),
            tonalElevation = 6.dp,
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NexoFileBadgeIcon(entry = entry, contentDescription = null, boxSize = 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = if (entry.isDirectory) {
                            stringResource(R.string.folder_label)
                        } else {
                            "${ByteSizeFormatter.format(entry.sizeBytes)} · ${entry.mimeType}"
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_look_close_btn"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(thickness = 0.5.dp, color = surfaces.subtleBorder)
                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 360.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(surfaces.panelBase),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        entry.isCloudOnly -> {
                            Text(
                                text = stringResource(R.string.browse_cloud_only_preview),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                        isImage -> {
                            val req = remember(entry.path, entry.modifiedAtMillis) {
                                ImageRequest.Builder(context)
                                    .data(if (entry.isSafUri) entry.path else File(entry.path))
                                    .size(1200, 1200)
                                    .precision(Precision.INEXACT)
                                    .scale(Scale.FIT)
                                    .crossfade(true)
                                    .build()
                            }
                            AsyncImage(
                                model = req,
                                contentDescription = entry.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 180.dp, max = 340.dp)
                                    .padding(6.dp),
                            )
                        }
                        isPdf -> {
                            QuickLookPdfPageOne(entry = entry)
                        }
                        isText -> {
                            var previewText by remember(entry.path) { mutableStateOf<String?>(null) }
                            LaunchedEffect(entry.path) {
                                previewText = withContext(Dispatchers.IO) {
                                    readQuickLookText(context, entry)
                                }
                            }
                            val loaded = previewText
                            if (loaded == null) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                            } else {
                                Text(
                                    text = loaded.ifEmpty { stringResource(R.string.browse_empty_file) },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(12.dp),
                                )
                            }
                        }
                        isZip && !entry.isSafUri -> {
                            var entries by remember(entry.path) { mutableStateOf<List<QuickLookZipRow>?>(null) }
                            LaunchedEffect(entry.path) {
                                entries = withContext(Dispatchers.IO) {
                                    runCatching {
                                        ZipFile(File(entry.path)).use { zip ->
                                            val list = ArrayList<QuickLookZipRow>(60)
                                            val enumEntries = zip.entries()
                                            while (enumEntries.hasMoreElements() && list.size < 60) {
                                                val z = enumEntries.nextElement()
                                                list.add(
                                                    QuickLookZipRow(
                                                        path = z.name,
                                                        sizeBytes = z.size.coerceAtLeast(0L),
                                                        isDirectory = z.isDirectory,
                                                    )
                                                )
                                            }
                                            list
                                        }
                                    }.getOrDefault(emptyList())
                                }
                            }
                            val list = entries
                            if (list == null) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                            } else if (list.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.quick_look_unsupported),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    items(list, key = { it.path }) { item ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = if (item.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = item.path,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (!item.isDirectory) {
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = ByteSizeFormatter.format(item.sizeBytes),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                NexoFileBadgeIcon(entry = entry, contentDescription = null, boxSize = 52.dp)
                                Text(
                                    text = stringResource(R.string.quick_look_unsupported),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize(),
                    ) {
                        Text(stringResource(R.string.action_close))
                    }
                    Button(
                        onClick = { onOpenFullViewer(entry) },
                        modifier = Modifier
                            .weight(1.4f)
                            .minimumInteractiveComponentSize()
                            .testTag("quick_look_open_full_btn"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.quick_look_open_full),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickLookPdfPageOne(entry: FileEntry) {
    val context = LocalContext.current
    var bitmap by remember(entry.path) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(entry.path) { mutableStateOf(false) }

    DisposableEffect(entry.path) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var createdBitmap: Bitmap? = null
        runCatching {
            pfd = if (entry.isSafUri) {
                context.contentResolver.openFileDescriptor(Uri.parse(entry.path), "r")
            } else {
                ParcelFileDescriptor.open(File(entry.path), ParcelFileDescriptor.MODE_READ_ONLY)
            }
            pfd?.let { fd ->
                val r = PdfRenderer(fd)
                renderer = r
                if (r.pageCount > 0) {
                    r.openPage(0).use { page ->
                        val w = (page.width * 2).coerceIn(320, 1280)
                        val h = (page.height * 2).coerceIn(320, 1800)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        createdBitmap = bmp
                        bitmap = bmp
                    }
                } else {
                    failed = true
                }
            } ?: run { failed = true }
        }.onFailure {
            failed = true
        }
        onDispose {
            bitmap = null
            runCatching { createdBitmap?.recycle() }
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        val rendered = bitmap
        when {
            rendered != null -> Image(
                bitmap = rendered.asImageBitmap(),
                contentDescription = entry.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(6.dp),
            )
            failed -> Text(
                text = stringResource(R.string.quick_look_unsupported),
                style = MaterialTheme.typography.bodySmall,
                color = Color.DarkGray,
                modifier = Modifier.padding(16.dp),
            )
            else -> CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
        }
    }
}

private fun readQuickLookText(context: android.content.Context, entry: FileEntry): String {
    return runCatching {
        val maxBytes = 128 * 1024
        val buf = ByteArray(maxBytes)
        val input = if (entry.isSafUri) {
            context.contentResolver.openInputStream(Uri.parse(entry.path))
        } else {
            File(entry.path).inputStream()
        }
        input?.use { stream ->
            var total = 0
            while (total < maxBytes) {
                val read = stream.read(buf, total, maxBytes - total)
                if (read <= 0) break
                total += read
            }
            String(buf, 0, total, Charsets.UTF_8)
        }.orEmpty()
    }.getOrDefault("")
}
