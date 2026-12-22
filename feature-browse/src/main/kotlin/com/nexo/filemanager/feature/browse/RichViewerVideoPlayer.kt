package com.nexo.filemanager.feature.browse

import android.app.Activity
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class VideoScaleMode {
    FIT,
    FILL,
}

@Composable
internal fun VideoMiniPlayerPane(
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
            .pointerInput(entry.path, durationMs, isPrepared) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var gestureAxis = 0 // 0=undecided, 1=horizontal seek, 2=left brightness, 3=right volume
                    var accumDx = 0f
                    var accumDy = 0f
                    var pendingSeekMs = positionMs
                    val activity = context as? Activity
                    val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    val startBrightness = activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
                    val maxVol = audioMgr?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                    val startVol = audioMgr?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                    val touchSlopPx = viewConfiguration.touchSlop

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
                        } else if (pressedCount == 1) {
                            val change = event.changes.firstOrNull { it.pressed } ?: continue
                            val delta = change.position - change.previousPosition
                            accumDx += delta.x
                            accumDy += delta.y
                            if (gestureAxis == 0 && (abs(accumDx) > touchSlopPx || abs(accumDy) > touchSlopPx)) {
                                gestureAxis = if (abs(accumDx) > abs(accumDy)) {
                                    1
                                } else if (down.position.x < containerSize.width * 0.5f) {
                                    2
                                } else {
                                    3
                                }
                                pendingSeekMs = positionMs
                            }
                            when (gestureAxis) {
                                1 -> if (isPrepared && !hasError) {
                                    val w = containerSize.width.toFloat().coerceAtLeast(1f)
                                    val deltaSec = ((accumDx / w) * 60f).roundToInt()
                                    pendingSeekMs = (positionMs + deltaSec * 1000).coerceIn(0, durationMs)
                                    seekBadgeText = if (deltaSec >= 0) {
                                        context.getString(R.string.video_gesture_seek_forward, deltaSec)
                                    } else {
                                        context.getString(R.string.video_gesture_seek_backward, abs(deltaSec))
                                    }
                                    change.consume()
                                }
                                2 -> {
                                    val h = containerSize.height.toFloat().coerceAtLeast(1f)
                                    val newBr = (startBrightness - accumDy / h).coerceIn(0.05f, 1f)
                                    activity?.window?.let { win ->
                                        val lp = win.attributes
                                        lp.screenBrightness = newBr
                                        win.attributes = lp
                                    }
                                    seekBadgeText = context.getString(
                                        R.string.video_gesture_brightness,
                                        (newBr * 100f).roundToInt().coerceIn(5, 100),
                                    )
                                    change.consume()
                                }
                                3 -> if (audioMgr != null) {
                                    val h = containerSize.height.toFloat().coerceAtLeast(1f)
                                    val deltaSteps = ((-accumDy / (h * 0.7f)) * maxVol).roundToInt()
                                    val nextVol = (startVol + deltaSteps).coerceIn(0, maxVol)
                                    runCatching { audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0) }
                                    seekBadgeText = context.getString(
                                        R.string.video_gesture_volume,
                                        ((nextVol.toFloat() / maxVol) * 100f).roundToInt().coerceIn(0, 100),
                                    )
                                    change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (gestureAxis == 1 && isPrepared && !hasError) {
                        positionMs = pendingSeekMs
                        runCatching { player.seekTo(pendingSeekMs) }
                    }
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
