package com.nexo.filemanager.designsystem.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Image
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
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

object NexoThumbnailCache {
    private const val THUMB_DIR_NAME = "nexo_thumbs"
    private const val MAX_DISK_CACHE_BYTES = 36L * 1024L * 1024L
    private const val TARGET_DISK_CACHE_BYTES = 24L * 1024L * 1024L
    private const val MAX_DISK_CACHE_FILES = 1_000
    private const val TARGET_DISK_CACHE_FILES = 750
    private const val PRUNE_INTERVAL_MS = 60_000L

    private val memoryCache = object : LruCache<String, ImageBitmap>(180) {}
    internal val decodeSemaphore = Semaphore(3)
    @Volatile
    private var lastPruneAttemptMs: Long = 0L
    private val pruneLock = Any()

    fun keyFor(entry: FileEntry): String =
        "${entry.path}|${entry.sizeBytes}|${entry.modifiedAtMillis}"

    fun get(key: String): ImageBitmap? = memoryCache.get(key)

    fun put(key: String, bitmap: ImageBitmap) {
        memoryCache.put(key, bitmap)
    }

    internal fun diskDir(context: Context): File =
        File(context.cacheDir, THUMB_DIR_NAME).apply { if (!exists()) mkdirs() }

    internal fun diskFileFor(context: Context, cacheKey: String, isPng: Boolean): File {
        val dir = diskDir(context)
        val digest = MessageDigest.getInstance("SHA-1").digest(cacheKey.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }
        return File(dir, "$hex.${if (isPng) "png" else "jpg"}")
    }

    fun pruneDiskCacheIfNeeded(context: Context, force: Boolean = false): Long {
        val now = System.currentTimeMillis()
        if (!force && now - lastPruneAttemptMs < PRUNE_INTERVAL_MS) return 0L
        synchronized(pruneLock) {
            if (!force && System.currentTimeMillis() - lastPruneAttemptMs < PRUNE_INTERVAL_MS) return 0L
            lastPruneAttemptMs = System.currentTimeMillis()
            val dir = File(context.cacheDir, THUMB_DIR_NAME)
            if (!dir.exists()) return 0L
            val files = dir.listFiles()?.filter { it.isFile } ?: return 0L
            var totalBytes = 0L
            for (f in files) {
                totalBytes += f.length()
            }
            if (files.size <= MAX_DISK_CACHE_FILES && totalBytes <= MAX_DISK_CACHE_BYTES) {
                return 0L
            }
            val sortedOldestFirst = files.sortedBy { it.lastModified() }
            var remainingFiles = files.size
            var remainingBytes = totalBytes
            var reclaimed = 0L
            for (candidate in sortedOldestFirst) {
                if (remainingFiles <= TARGET_DISK_CACHE_FILES && remainingBytes <= TARGET_DISK_CACHE_BYTES) {
                    break
                }
                val len = candidate.length()
                if (candidate.delete()) {
                    remainingFiles--
                    remainingBytes = (remainingBytes - len).coerceAtLeast(0L)
                    reclaimed += len
                }
            }
            return reclaimed
        }
    }

    fun clearDiskCache(context: Context): Long {
        memoryCache.evictAll()
        val dir = File(context.cacheDir, THUMB_DIR_NAME)
        if (!dir.exists()) return 0L
        var reclaimed = 0L
        dir.listFiles()?.forEach { file ->
            val len = file.length()
            if (file.deleteRecursively()) {
                reclaimed += len
            }
        }
        return reclaimed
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
            val imageModel = remember(entry.path, entry.modifiedAtMillis, entry.sizeBytes) {
                ImageRequest.Builder(context)
                    .data(if (entry.isSafUri) entry.path else File(entry.path))
                    .memoryCacheKey("thumb_${entry.path}_${entry.sizeBytes}_${entry.modifiedAtMillis}")
                    .size(256, 256)
                    .precision(Precision.INEXACT)
                    .scale(Scale.FILL)
                    .crossfade(false)
                    .build()
            }
            Box(
                modifier = modifier
                    .size(boxSize)
                    .clip(RoundedCornerShape(corner)),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = imageModel,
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
                    preferPng = false,
                    modifier = modifier,
                ) { loadPdfThumbnail(entry.path) }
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
                    preferPng = false,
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
                    preferPng = false,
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
                    preferPng = true,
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
    preferPng: Boolean,
    modifier: Modifier = Modifier,
    loader: suspend () -> Bitmap?,
) {
    val context = LocalContext.current
    val cacheKey = remember(entry.path, entry.sizeBytes, entry.modifiedAtMillis) {
        NexoThumbnailCache.keyFor(entry)
    }
    var bitmap by remember(cacheKey) { mutableStateOf(NexoThumbnailCache.get(cacheKey)) }

    LaunchedEffect(cacheKey) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                val diskFile = NexoThumbnailCache.diskFileFor(context, cacheKey, preferPng)
                if (diskFile.exists() && diskFile.length() > 0L) {
                    val cached = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
                    if (cached != null) {
                        val now = System.currentTimeMillis()
                        if (now - diskFile.lastModified() > 600_000L) {
                            runCatching { diskFile.setLastModified(now) }
                        }
                        return@withContext cached.asImageBitmap()
                    }
                }
                val raw = NexoThumbnailCache.decodeSemaphore.withPermit {
                    loader()
                } ?: return@withContext null
                runCatching {
                    FileOutputStream(diskFile).use { fos ->
                        val fmt = if (preferPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                        raw.compress(fmt, if (preferPng) 92 else 80, fos)
                    }
                    NexoThumbnailCache.pruneDiskCacheIfNeeded(context)
                }
                raw.asImageBitmap()
            }
            if (loaded != null) {
                NexoThumbnailCache.put(cacheKey, loaded)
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

private fun loadPdfThumbnail(path: String): Bitmap? {
    val file = File(path)
    if (!file.exists() || !file.canRead()) return null
    return runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return@use null
                renderer.openPage(0).use { page ->
                    val width = 160
                    val height = ((page.height.toFloat() / page.width.toFloat()) * width).toInt().coerceIn(120, 240)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    }.getOrNull()
}

private fun loadVideoThumbnail(path: String): Bitmap? {
    val file = File(path)
    if (!file.exists() || !file.canRead()) return null
    return runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    240,
                    240,
                ) ?: retriever.frameAtTime?.let { downscaleBitmap(it, 240) }
            } else {
                val raw = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                raw?.let { downscaleBitmap(it, 240) }
            }
        } finally {
            retriever.release()
        }
    }.getOrNull()
}

private fun loadAudioArtwork(path: String): Bitmap? {
    val file = File(path)
    if (!file.exists() || !file.canRead()) return null
    return runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            val art = retriever.embeddedPicture ?: return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(art, 0, art.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > 192) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeByteArray(art, 0, art.size, opts)
        } finally {
            retriever.release()
        }
    }.getOrNull()
}

private fun loadApkIcon(context: Context, path: String): Bitmap? {
    val file = File(path)
    if (!file.exists() || !file.canRead()) return null
    return runCatching {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(path, 0) ?: return@runCatching null
        val appInfo = info.applicationInfo ?: return@runCatching null
        appInfo.sourceDir = path
        appInfo.publicSourceDir = path
        val drawable: Drawable = appInfo.loadIcon(pm)
        drawableToBitmap(drawable)?.let { downscaleBitmap(it, 128) }
    }.getOrNull()
}

private fun downscaleBitmap(src: Bitmap, maxEdge: Int): Bitmap {
    val w = src.width
    val h = src.height
    if (w <= maxEdge && h <= maxEdge) return src
    val scale = maxEdge.toFloat() / maxOf(w, h).toFloat()
    val nw = (w * scale).toInt().coerceAtLeast(1)
    val nh = (h * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(src, nw, nh, true)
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
