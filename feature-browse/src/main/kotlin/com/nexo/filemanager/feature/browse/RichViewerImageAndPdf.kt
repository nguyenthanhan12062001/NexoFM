package com.nexo.filemanager.feature.browse

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R
import java.io.File
import kotlin.math.abs

@Composable
internal fun ImageGalleryViewerPane(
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
internal fun PdfDocumentViewerPane(entry: FileEntry) {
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
                val r = PdfRenderer(fd).also { renderer = it }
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
