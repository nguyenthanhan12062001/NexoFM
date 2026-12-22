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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.compose.AsyncImage
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.Options
import coil.size.Precision
import coil.size.Scale
import com.nexo.filemanager.core.model.FileCategory
import com.nexo.filemanager.core.model.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.io.File

enum class NexoThumbKind {
    PDF,
    VIDEO,
    AUDIO,
    APK,
}

@Immutable
data class NexoMediaThumbRequest(
    val path: String,
    val sizeBytes: Long,
    val modifiedAtMillis: Long,
    val kind: NexoThumbKind,
)

class NexoMediaThumbKeyer : Keyer<NexoMediaThumbRequest> {
    override fun key(data: NexoMediaThumbRequest, options: Options): String =
        cacheKeyFor(data)

    companion object {
        fun cacheKeyFor(data: NexoMediaThumbRequest): String =
            "nexo_webp_${data.kind.name}_${data.path}_${data.sizeBytes}_${data.modifiedAtMillis}"
    }
}

/**
 * Unified Coil Fetcher producing 192px WebP (quality 70) thumbnails for PDF, Video, Audio,
 * and APK entries, storing encoded bytes directly inside Coil's shared `image_cache` DiskCache.
 */
@OptIn(ExperimentalCoilApi::class)
class NexoMediaThumbFetcher(
    private val data: NexoMediaThumbRequest,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val appContext: Context,
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val cacheKey = options.diskCacheKey ?: NexoMediaThumbKeyer.cacheKeyFor(data)
        val diskCache = imageLoader.diskCache

        if (diskCache != null && options.diskCachePolicy.readEnabled) {
            val snapshot = runCatching { diskCache.openSnapshot(cacheKey) }.getOrNull()
            if (snapshot != null) {
                return@withContext SourceResult(
                    source = ImageSource(
                        file = snapshot.data,
                        fileSystem = diskCache.fileSystem,
                        diskCacheKey = cacheKey,
                        closeable = snapshot,
                    ),
                    mimeType = MIME_WEBP,
                    dataSource = DataSource.DISK,
                )
            }
        }

        val rawBitmap = decodeSemaphore.withPermit {
            when (data.kind) {
                NexoThumbKind.PDF -> loadPdfThumbnail(data.path)
                NexoThumbKind.VIDEO -> loadVideoThumbnail(data.path)
                NexoThumbKind.AUDIO -> loadAudioArtwork(data.path)
                NexoThumbKind.APK -> loadApkIcon(appContext, data.path)
            }
        } ?: return@withContext null

        val webpBytes = encodeBitmapToWebp192(rawBitmap)
            ?: return@withContext null

        if (diskCache != null && options.diskCachePolicy.writeEnabled) {
            val editor = runCatching { diskCache.openEditor(cacheKey) }.getOrNull()
            if (editor != null) {
                try {
                    diskCache.fileSystem.write(editor.data) {
                        write(webpBytes)
                    }
                    val snapshot = editor.commitAndOpenSnapshot()
                    if (snapshot != null) {
                        return@withContext SourceResult(
                            source = ImageSource(
                                file = snapshot.data,
                                fileSystem = diskCache.fileSystem,
                                diskCacheKey = cacheKey,
                                closeable = snapshot,
                            ),
                            mimeType = MIME_WEBP,
                            dataSource = DataSource.DISK,
                        )
                    }
                } catch (_: Throwable) {
                    runCatching { editor.abort() }
                }
            }
        }

        val buffer = Buffer().apply { write(webpBytes) }
        SourceResult(
            source = ImageSource(buffer, appContext),
            mimeType = MIME_WEBP,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(context: Context) : Fetcher.Factory<NexoMediaThumbRequest> {
        private val appContext = context.applicationContext

        override fun create(
            data: NexoMediaThumbRequest,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = NexoMediaThumbFetcher(data, options, imageLoader, appContext)
    }

    companion object {
        const val THUMB_MAX_EDGE_PX = 192
        const val THUMB_WEBP_QUALITY = 70
        private const val MIME_WEBP = "image/webp"
        private val decodeSemaphore = Semaphore(3)
    }
}

object NexoThumbnailHelper {

    fun buildRequest(
        context: Context,
        entry: FileEntry,
        showThumbnails: Boolean = true,
        pdfThumbnails: Boolean = true,
        videoThumbnails: Boolean = true,
        musicArtwork: Boolean = true,
        apkIcons: Boolean = true,
    ): ImageRequest? {
        if (!showThumbnails || entry.isDirectory || entry.isCloudOnly) return null

        return when (entry.category) {
            FileCategory.IMAGES -> {
                val key = "img_${entry.path}_${entry.sizeBytes}_${entry.modifiedAtMillis}"
                ImageRequest.Builder(context)
                    .data(if (entry.isSafUri) entry.path else File(entry.path))
                    .memoryCacheKey(key)
                    .diskCacheKey(key)
                    .size(NexoMediaThumbFetcher.THUMB_MAX_EDGE_PX, NexoMediaThumbFetcher.THUMB_MAX_EDGE_PX)
                    .precision(Precision.INEXACT)
                    .scale(Scale.FILL)
                    .crossfade(false)
                    .build()
            }
            FileCategory.DOCUMENTS -> {
                if (pdfThumbnails && entry.extension.equals("pdf", ignoreCase = true) && !entry.isSafUri) {
                    buildCustomMediaRequest(context, entry, NexoThumbKind.PDF)
                } else null
            }
            FileCategory.VIDEOS -> {
                if (videoThumbnails && !entry.isSafUri) {
                    buildCustomMediaRequest(context, entry, NexoThumbKind.VIDEO)
                } else null
            }
            FileCategory.AUDIO -> {
                if (musicArtwork && !entry.isSafUri) {
                    buildCustomMediaRequest(context, entry, NexoThumbKind.AUDIO)
                } else null
            }
            FileCategory.APK -> {
                if (apkIcons && !entry.isSafUri) {
                    buildCustomMediaRequest(context, entry, NexoThumbKind.APK)
                } else null
            }
            else -> null
        }
    }

    private fun buildCustomMediaRequest(
        context: Context,
        entry: FileEntry,
        kind: NexoThumbKind,
    ): ImageRequest {
        val payload = NexoMediaThumbRequest(
            path = entry.path,
            sizeBytes = entry.sizeBytes,
            modifiedAtMillis = entry.modifiedAtMillis,
            kind = kind,
        )
        val cacheKey = NexoMediaThumbKeyer.cacheKeyFor(payload)
        return ImageRequest.Builder(context)
            .data(payload)
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .size(NexoMediaThumbFetcher.THUMB_MAX_EDGE_PX, NexoMediaThumbFetcher.THUMB_MAX_EDGE_PX)
            .precision(Precision.INEXACT)
            .scale(Scale.FILL)
            .crossfade(false)
            .build()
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
    fillContainer: Boolean = false,
    cornerRadius: Dp? = null,
) {
    val context = LocalContext.current
    val request = remember(
        entry.path,
        entry.sizeBytes,
        entry.modifiedAtMillis,
        entry.category,
        entry.extension,
        entry.isDirectory,
        entry.isCloudOnly,
        entry.isSafUri,
        showThumbnails,
        pdfThumbnails,
        videoThumbnails,
        musicArtwork,
        apkIcons,
    ) {
        NexoThumbnailHelper.buildRequest(
            context = context,
            entry = entry,
            showThumbnails = showThumbnails,
            pdfThumbnails = pdfThumbnails,
            videoThumbnails = videoThumbnails,
            musicArtwork = musicArtwork,
            apkIcons = apkIcons,
        )
    }

    if (request == null) {
        NexoFileBadgeIcon(
            entry = entry,
            contentDescription = entry.category.name,
            boxSize = boxSize,
            modifier = modifier,
        )
        return
    }

    val corner = cornerRadius ?: (boxSize.value * 0.28f).dp
    val painter = coil.compose.rememberAsyncImagePainter(model = request)

    val containerModifier = if (fillContainer) {
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(corner))
    } else {
        modifier
            .size(boxSize)
            .clip(RoundedCornerShape(corner))
    }

    Box(
        modifier = containerModifier,
        contentAlignment = Alignment.Center,
    ) {
        NexoFileBadgeIcon(
            entry = entry,
            contentDescription = entry.category.name,
            boxSize = boxSize,
            modifier = Modifier.graphicsLayer {
                alpha = if (painter.state is coil.compose.AsyncImagePainter.State.Success) 0f else 1f
            },
        )
        androidx.compose.foundation.Image(
            painter = painter,
            contentDescription = entry.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

internal fun encodeBitmapToWebp192(source: Bitmap): ByteArray? {
    val scaled = downscaleBitmap(source, NexoMediaThumbFetcher.THUMB_MAX_EDGE_PX)
    return try {
        val baos = ByteArrayOutputStream(8192)
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        val ok = scaled.compress(format, NexoMediaThumbFetcher.THUMB_WEBP_QUALITY, baos)
        if (ok) baos.toByteArray() else null
    } finally {
        if (scaled !== source && !scaled.isRecycled) {
            scaled.recycle()
        }
        if (!source.isRecycled) {
            source.recycle()
        }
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
                    val targetEdge = NexoMediaThumbFetcher.THUMB_MAX_EDGE_PX
                    val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                    val (width, height) = if (ratio >= 1f) {
                        ((targetEdge / ratio).toInt().coerceIn(96, targetEdge)) to targetEdge
                    } else {
                        targetEdge to ((targetEdge * ratio).toInt().coerceIn(96, targetEdge))
                    }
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
    val targetEdge = NexoMediaThumbFetcher.THUMB_MAX_EDGE_PX
    return runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetEdge,
                    targetEdge,
                ) ?: retriever.frameAtTime
            } else {
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
            }
        } finally {
            retriever.release()
        }
    }.getOrNull()
}

private fun loadAudioArtwork(path: String): Bitmap? {
    val file = File(path)
    if (!file.exists() || !file.canRead()) return null
    val targetEdge = NexoMediaThumbFetcher.THUMB_MAX_EDGE_PX
    return runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(path)
            val art = retriever.embeddedPicture ?: return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(art, 0, art.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > targetEdge) {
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
        drawableToBitmap(drawable)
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

internal fun drawableToBitmap(drawable: Drawable): Bitmap? {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        val bmp = drawable.bitmap
        return bmp.copy(bmp.config ?: Bitmap.Config.ARGB_8888, false)
    }
    val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else 96
    val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else 96
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}
