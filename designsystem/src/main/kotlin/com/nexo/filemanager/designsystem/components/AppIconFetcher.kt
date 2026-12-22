package com.nexo.filemanager.designsystem.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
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

@Immutable
data class NexoAppIconRequest(
    val packageName: String,
)

class NexoAppIconKeyer : Keyer<NexoAppIconRequest> {
    override fun key(data: NexoAppIconRequest, options: Options): String =
        "nexo_app_icon_${data.packageName}"
}

@OptIn(ExperimentalCoilApi::class)
class NexoAppIconFetcher(
    private val data: NexoAppIconRequest,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val appContext: Context,
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val cacheKey = options.diskCacheKey ?: "nexo_app_icon_${data.packageName}"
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
                    mimeType = "image/webp",
                    dataSource = DataSource.DISK,
                )
            }
        }

        val bitmap = runCatching {
            val pm = appContext.packageManager
            val appInfo = pm.getApplicationInfo(data.packageName, 0)
            val drawable = pm.getApplicationIcon(appInfo)
            drawableToBitmap(drawable)
        }.getOrNull() ?: return@withContext null

        val webpBytes = encodeBitmapToWebp192(bitmap) ?: return@withContext null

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
                            mimeType = "image/webp",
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
            mimeType = "image/webp",
            dataSource = DataSource.DISK,
        )
    }

    class Factory(context: Context) : Fetcher.Factory<NexoAppIconRequest> {
        private val appContext = context.applicationContext
        override fun create(
            data: NexoAppIconRequest,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = NexoAppIconFetcher(data, options, imageLoader, appContext)
    }
}

fun buildAppIconRequest(context: Context, entry: FileEntry): ImageRequest? {
    if (!entry.isDirectory) return null
    val path = entry.path.replace('\\', '/')
    val segments = path.split('/').filter { it.isNotEmpty() }
    val androidIdx = segments.indexOf("Android")
    // Only match direct package root under Android/data or Android/obb (e.g., /Android/data/com.pkg)
    if (androidIdx >= 0 && segments.size == androidIdx + 3) {
        val parentFolder = segments[androidIdx + 1]
        if (parentFolder.equals("data", ignoreCase = true) || parentFolder.equals("obb", ignoreCase = true)) {
            val pkg = segments[androidIdx + 2]
            if (pkg.contains('.')) {
                val req = NexoAppIconRequest(packageName = pkg)
                val key = "nexo_app_icon_$pkg"
                return ImageRequest.Builder(context)
                    .data(req)
                    .memoryCacheKey(key)
                    .diskCacheKey(key)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .size(192, 192)
                    .precision(Precision.INEXACT)
                    .scale(Scale.FILL)
                    .crossfade(false)
                    .build()
            }
        }
    }
    return null
}

@Composable
fun NexoFolderThumbnailOrBadge(
    entry: FileEntry,
    boxSize: Dp = 42.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(entry.path) {
        buildAppIconRequest(context, entry)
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

    val corner = (boxSize.value * 0.28f).dp
    val painter = coil.compose.rememberAsyncImagePainter(model = request)

    Box(
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(corner)),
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
