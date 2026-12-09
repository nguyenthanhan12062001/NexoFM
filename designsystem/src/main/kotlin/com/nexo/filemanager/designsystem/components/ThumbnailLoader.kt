package com.nexo.filemanager.designsystem.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object NexoThumbnailCache {
    private val memoryCache = object : LruCache<String, ImageBitmap>(120) {}

    fun get(key: String): ImageBitmap? = memoryCache.get(key)
    fun put(key: String, bitmap: ImageBitmap) {
        memoryCache.put(key, bitmap)
    }
}

@Composable
fun NexoFileThumbnailOrBadge(
    entry: FileEntry,
    showThumbnails: Boolean = true,
    pdfThumbnails: Boolean = true,
    videoThumbnails: Boolean = true,
    musicArtwork: Boolean = true,
    apkIcons: Boolean = true,
    boxSize: Dp = 42.dp,
    modifier: Modifier = Modifier,
) {
    if (!showThumbnails || entry.isDirectory || entry.isCloudOnly) {
        NexoFileBadgeIcon(entry = entry, contentDescription = entry.category.name, boxSize = boxSize, modifier = modifier)
        return
    }

    val context = LocalContext.current
    val corner = (boxSize.value * 0.28f).dp

    when (entry.category) {
        FileCategory.IMAGES -> {
            Box(
                modifier = modifier
                    .size(boxSize)
                    .clip(RoundedCornerShape(corner)),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = if (entry.isSafUri) entry.path else File(entry.path),
                    contentDescription = entry.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        FileCategory.DOCUMENTS -> {
            if (pdfThumbnails && entry.extension.equals("pdf", ignoreCase = true)) {
                CustomThumbnailRenderer(
                    entry = entry,
                    boxSize = boxSize,
                    corner = corner,
                    modifier = modifier,
                ) { loadPdfThumbnail(context, entry.path) }
            } else {
                NexoFileBadgeIcon(entry = entry, contentDescription = entry.category.name, boxSize = boxSize, modifier = modifier)
            }
        }
        FileCategory.VIDEOS -> {
            if (videoThumbnails) {
                CustomThumbnailRenderer(
                    entry = entry,
                    boxSize = boxSize,
                    corner = corner,
                    modifier = modifier,
                ) { loadVideoThumbnail(entry.path) }
            } else {
                NexoFileBadgeIcon(entry = entry, contentDescription = entry.category.name, boxSize = boxSize, modifier = modifier)
            }
        }
        FileCategory.AUDIO -> {
            if (musicArtwork) {
                CustomThumbnailRenderer(
                    entry = entry,
                    boxSize = boxSize,
                    corner = corner,
                    modifier = modifier,
                ) { loadAudioArtwork(entry.path) }
            } else {
                NexoFileBadgeIcon(entry = entry, contentDescription = entry.category.name, boxSize = boxSize, modifier = modifier)
            }
        }
        FileCategory.APK -> {
            if (apkIcons) {
                CustomThumbnailRenderer(
                    entry = entry,
                    boxSize = boxSize,
                    corner = corner,
                    modifier = modifier,
                ) { loadApkIcon(context, entry.path) }
            } else {
                NexoFileBadgeIcon(entry = entry, contentDescription = entry.category.name, boxSize = boxSize, modifier = modifier)
            }
        }
        else -> {
            NexoFileBadgeIcon(entry = entry, contentDescription = entry.category.name, boxSize = boxSize, modifier = modifier)
        }
    }
}

@Composable
private fun CustomThumbnailRenderer(
    entry: FileEntry,
    boxSize: Dp,
    corner: Dp,
    modifier: Modifier = Modifier,
    loader: suspend () -> ImageBitmap?,
) {
    var bitmap by remember(entry.path) { mutableStateOf(NexoThumbnailCache.get(entry.path)) }

    LaunchedEffect(entry.path) {
        if (bitmap == null) {
            val loaded = loader()
            if (loaded != null) {
                NexoThumbnailCache.put(entry.path, loaded)
                bitmap = loaded
            }
        }
    }

    if (bitmap != null) {
        Box(
            modifier = modifier
                .size(boxSize)
                .clip(RoundedCornerShape(corner)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bitmap!!,
                contentDescription = entry.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else {
        NexoFileBadgeIcon(entry = entry, contentDescription = entry.category.name, boxSize = boxSize, modifier = modifier)
    }
}

private suspend fun loadPdfThumbnail(context: Context, path: String): ImageBitmap? = withContext(Dispatchers.IO) {
    val file = File(path)
    if (!file.exists() || !file.canRead()) return@withContext null
    runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return@use null
                renderer.openPage(0).use { page ->
                    val width = 160
                    val height = ((page.height.toFloat() / page.width.toFloat()) * width).toInt().coerceIn(120, 240)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap.asImageBitmap()
                }
            }
        }
    }.getOrNull()
}

private suspend fun loadVideoThumbnail(path: String): ImageBitmap? = withContext(Dispatchers.IO) {
    val file = File(path)
    if (!file.exists() || !file.canRead()) return@withContext null
    runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            val bmp = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            bmp?.asImageBitmap()
        } finally {
            retriever.release()
        }
    }.getOrNull()
}

private suspend fun loadAudioArtwork(path: String): ImageBitmap? = withContext(Dispatchers.IO) {
    val file = File(path)
    if (!file.exists() || !file.canRead()) return@withContext null
    runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            val art = retriever.embeddedPicture ?: return@withContext null
            val bmp = BitmapFactory.decodeByteArray(art, 0, art.size)
            bmp?.asImageBitmap()
        } finally {
            retriever.release()
        }
    }.getOrNull()
}

private suspend fun loadApkIcon(context: Context, path: String): ImageBitmap? = withContext(Dispatchers.IO) {
    val file = File(path)
    if (!file.exists() || !file.canRead()) return@withContext null
    runCatching {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(path, 0) ?: return@withContext null
        val appInfo = info.applicationInfo ?: return@withContext null
        appInfo.sourceDir = path
        appInfo.publicSourceDir = path
        val drawable: Drawable = appInfo.loadIcon(pm)
        drawableToBitmap(drawable)?.asImageBitmap()
    }.getOrNull()
}

private fun drawableToBitmap(drawable: Drawable): Bitmap? {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }
    val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else 96
    val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else 96
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}
