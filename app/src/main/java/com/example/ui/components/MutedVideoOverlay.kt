package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.model.VideoStreamInfo
import com.example.service.StreamPlaybackHeaders
import com.example.ui.theme.SwaraBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Muted, video-only ExoPlayer overlay bound to a [TextureView].
 *
 * Audio playback stays untouched on SwaraPlaybackService so switching Audio ↔ Video
 * in Now Playing never causes an audio gap, reload, or pop.
 */
@OptIn(UnstableApi::class)
@Composable
fun MutedVideoOverlay(
    videoInfo: VideoStreamInfo,
    isPlaying: Boolean,
    audioPositionMs: Long,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val latestAudioPos by rememberUpdatedState(audioPositionMs)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    var isVideoReady by remember(videoInfo.url) { mutableStateOf(false) }

    val exoPlayer = remember(videoInfo.url) {
        val userAgent = videoInfo.userAgent.ifBlank { StreamPlaybackHeaders.DEFAULT_USER_AGENT }
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                volume = 0f
                trackSelectionParameters = trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .build()
                repeatMode = Player.REPEAT_MODE_OFF
                setMediaItem(MediaItem.fromUri(videoInfo.url))
                prepare()
                seekTo(latestAudioPos.coerceAtLeast(0L))
                playWhenReady = latestIsPlaying
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                isVideoReady = true
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val drift = abs(exoPlayer.currentPosition - latestAudioPos)
                    if (drift > 1_200L) {
                        exoPlayer.seekTo(latestAudioPos.coerceAtLeast(0L))
                    }
                    if (latestIsPlaying && !exoPlayer.isPlaying) {
                        exoPlayer.play()
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Keep play/pause locked to the master audio player
    LaunchedEffect(exoPlayer, isPlaying) {
        exoPlayer.playWhenReady = isPlaying
        if (isPlaying) exoPlayer.play() else exoPlayer.pause()
    }

    // Gently correct drift or manual seeks without micro-stutter
    LaunchedEffect(exoPlayer, audioPositionMs) {
        if (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.playbackState == Player.STATE_BUFFERING) {
            val drift = abs(exoPlayer.currentPosition - audioPositionMs)
            if (drift > 1_650L) {
                exoPlayer.seekTo(audioPositionMs.coerceAtLeast(0L))
            }
        }
    }

    val videoAlpha by animateFloatAsState(
        targetValue = if (isVideoReady) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "video_overlay_fade_in",
    )

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { view ->
                    exoPlayer.setVideoTextureView(view)
                }
            },
            update = { view ->
                exoPlayer.setVideoTextureView(view)
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = videoAlpha },
        )
    }
}

/**
 * Extracts a rich, dark-adapted dominant color from the track artwork URL for the
 * Now Playing atmospheric Liquid Glass backdrop.
 */
@Composable
fun rememberDominantArtworkColor(
    artworkUrl: String,
    fallback: Color = SwaraBackground,
): Color {
    val context = LocalContext.current
    var dominantColor by remember(artworkUrl) { mutableStateOf(fallback) }

    LaunchedEffect(artworkUrl) {
        if (artworkUrl.isBlank()) {
            dominantColor = fallback
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val loader = ImageLoader(context)
                val request = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .size(64, 64)
                    .allowHardware(false)
                    .build()
                val result = loader.execute(request)
                val bmp = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                    ?: return@runCatching fallback
                extractRichDominantColor(bmp, fallback)
            }.getOrDefault(fallback)
        }
        dominantColor = extracted
    }
    return dominantColor
}

private fun extractRichDominantColor(bitmap: Bitmap, fallback: Color): Color {
    var weightedR = 0f
    var weightedG = 0f
    var weightedB = 0f
    var totalWeight = 0f
    val hsv = FloatArray(3)
    val step = 2
    for (y in 0 until bitmap.height step step) {
        for (x in 0 until bitmap.width step step) {
            val pixel = bitmap.getPixel(x, y)
            val a = (pixel ushr 24) and 0xFF
            if (a < 180) continue
            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF
            android.graphics.Color.RGBToHSV(r, g, b, hsv)
            val sat = hsv[1]
            val value = hsv[2]
            if (value < 0.08f || value > 0.96f) continue
            val weight = 0.25f + (sat * 1.6f) * value
            weightedR += r * weight
            weightedG += g * weight
            weightedB += b * weight
            totalWeight += weight
        }
    }
    if (totalWeight <= 0f) return fallback
    val avgR = (weightedR / totalWeight) / 255f
    val avgG = (weightedG / totalWeight) / 255f
    val avgB = (weightedB / totalWeight) / 255f

    // Tune into a moody, deep atmospheric backdrop tone with strong white-text contrast
    val outHsv = FloatArray(3)
    android.graphics.Color.colorToHSV(
        android.graphics.Color.rgb(
            (avgR * 255f).toInt().coerceIn(0, 255),
            (avgG * 255f).toInt().coerceIn(0, 255),
            (avgB * 255f).toInt().coerceIn(0, 255),
        ),
        outHsv,
    )
    outHsv[1] = outHsv[1].coerceIn(0.22f, 0.72f)
    outHsv[2] = outHsv[2].coerceIn(0.18f, 0.36f)
    return Color(android.graphics.Color.HSVToColor(outHsv))
}
