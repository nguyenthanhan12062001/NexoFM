package com.nexo.filemanager.feature.browse

import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.core.model.FileEntry
import com.nexo.filemanager.designsystem.R
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
internal fun AudioMiniPlayerPane(
    entry: FileEntry,
    onMinimizeToMiniPlayer: ((entry: FileEntry, positionMs: Int, durationMs: Int, isPlaying: Boolean) -> Unit)? = null,
) {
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
        if (onMinimizeToMiniPlayer != null) {
            Spacer(Modifier.height(18.dp))
            OutlinedButton(
                enabled = isPrepared,
                onClick = {
                    onMinimizeToMiniPlayer(entry, positionMs, durationMs, isPlaying)
                },
            ) {
                Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.audio_minimize_player))
            }
        }
    }
}

internal fun nextPlaybackSpeed(current: Float): Float = when {
    current < 0.7f -> 0.75f
    current < 0.9f -> 1.0f
    current < 1.2f -> 1.25f
    current < 1.4f -> 1.5f
    current < 1.9f -> 2.0f
    else -> 0.5f
}

internal fun formatSpeedLabel(speed: Float): String {
    return if (speed == 1.0f || speed == 2.0f) {
        "${speed.toInt()}x"
    } else {
        String.format(Locale.US, "%.2gx", speed)
    }
}

internal fun formatMillis(ms: Int): String {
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
