package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.LiquidGlassIntensity
import com.example.model.NowPlayingMediaMode
import com.example.model.RepeatModeState
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.model.TrackProvider
import com.example.model.VideoStreamInfo
import com.example.ui.components.CodecBadgePill
import com.example.ui.components.GlassCircleButton
import com.example.ui.components.LiquidGlassPanel
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.LocalLiquidGlassIntensity
import com.example.ui.components.MutedVideoOverlay
import com.example.ui.components.formatDurationMs
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberDominantArtworkColor
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.theme.SwaraBackground
import com.example.ui.theme.SwaraHeartRed
import com.example.ui.theme.SwaraMonoFont
import com.example.ui.theme.SwaraSheetBackground
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTextSecondary
import com.example.ui.viewmodel.LyricsUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    track: SwaraTrack,
    streamMetadata: StreamMetadata?,
    isPlaying: Boolean,
    isBuffering: Boolean,
    isExtractingStream: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    isLiked: Boolean,
    lyricsState: LyricsUiState,
    isLyricsSheetOpen: Boolean,
    mediaMode: NowPlayingMediaMode,
    videoStreamInfo: VideoStreamInfo?,
    isLoadingVideoStream: Boolean,
    videoStreamError: String?,
    nextTrack: SwaraTrack?,
    isShuffleEnabled: Boolean,
    repeatMode: RepeatModeState,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleLike: () -> Unit,
    onSelectMediaMode: (NowPlayingMediaMode) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenStreamInfo: () -> Unit,
    onOpenLyricsSheet: () -> Unit,
    onCloseLyricsSheet: () -> Unit,
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val intensity = LocalLiquidGlassIntensity.current
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }
    var isMoreMenuOpen by remember { mutableStateOf(false) }
    var verticalDragOffset by remember { mutableFloatStateOf(0f) }

    val shareTrack: () -> Unit = {
        val shareText = buildString {
            append("${track.title} — ${track.artist}")
            if (track.videoUrl.isNotBlank()) {
                append("\n${track.videoUrl}")
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, track.title)
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Bagikan lagu"))
        }
    }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val effectivePositionMs = if (isScrubbing) scrubPosition.toLong() else currentPositionMs
    val remainingMs = (durationMs - effectivePositionMs).coerceAtLeast(0L)

    val latestPositionMs by rememberUpdatedState(currentPositionMs)
    val activeLyricIndex by remember(lyricsState) {
        derivedStateOf {
            if (lyricsState is LyricsUiState.Loaded && lyricsState.result.isSynced) {
                val lines = lyricsState.result.lines
                val idx = lines.indexOfLast { it.timeMs <= latestPositionMs + 150L }
                idx.coerceAtLeast(0)
            } else {
                -1
            }
        }
    }

    val currentLyricPreview = remember(lyricsState, activeLyricIndex) {
        when (lyricsState) {
            LyricsUiState.Idle -> "Tap lirik untuk melihat"
            LyricsUiState.Loading -> "Memuat lirik..."
            LyricsUiState.Unavailable -> "Lirik belum tersedia"
            is LyricsUiState.Loaded -> {
                val result = lyricsState.result
                if (result.isSynced && activeLyricIndex in result.lines.indices) {
                    result.lines[activeLyricIndex].text
                } else {
                    result.plainLyrics?.lines()?.firstOrNull { it.isNotBlank() } ?: "Lihat lirik lagu"
                }
            }
        }
    }

    val isVideoEligible = track.provider == TrackProvider.YOUTUBE
    val activeMode = if (isVideoEligible) mediaMode else NowPlayingMediaMode.AUDIO

    // Dynamic dominant cover color blended with Liquid Glass intensity
    val rawDominant = rememberDominantArtworkColor(track.thumbnailUrl, fallback = SwaraBackground)
    val animatedDominant by animateColorAsState(
        targetValue = rawDominant,
        animationSpec = tween(durationMillis = 520),
        label = "now_playing_dominant_color",
    )

    val backdropState = rememberLiquidGlassBackdropState()
    val useLiveBackdrop = intensity != LiquidGlassIntensity.LIGHT
    val backdropBlurRadius = when (intensity) {
        LiquidGlassIntensity.LIGHT -> 0.dp
        LiquidGlassIntensity.BALANCED -> 38.dp
        LiquidGlassIntensity.STRONG -> 60.dp
    }

    LaunchedEffect(track.thumbnailUrl, useLiveBackdrop, activeMode) {
        if (!useLiveBackdrop) return@LaunchedEffect
        delay(200L)
        backdropState.invalidate()
        delay(520L)
        backdropState.invalidate()
    }

    val centerCodecLabel = remember(streamMetadata, isExtractingStream) {
        when {
            isExtractingStream -> "Memuat stream…"
            streamMetadata == null -> "OPUS • Auto"
            streamMetadata.bitrateKbps > 0 -> "${streamMetadata.badgeCodec} • ${streamMetadata.bitrateKbps} kbps"
            streamMetadata.badgeLabel.isNotBlank() -> streamMetadata.badgeLabel
            else -> streamMetadata.extractionSource
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SwaraBackground)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (verticalDragOffset > 140f) {
                            onClose()
                        }
                        verticalDragOffset = 0f
                    },
                    onDragCancel = { verticalDragOffset = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        if (dragAmount > 0f || verticalDragOffset > 0f) {
                            verticalDragOffset = (verticalDragOffset + dragAmount).coerceAtLeast(0f)
                        }
                    },
                )
            }
            .testTag("now_playing_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        // Dynamic dominant cover color + optional live-blurred artwork backdrop
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(backdropState, enabled = useLiveBackdrop),
        ) {
            if (intensity != LiquidGlassIntensity.LIGHT && track.thumbnailUrl.isNotBlank()) {
                AsyncImage(
                    model = track.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(backdropBlurRadius),
                    onSuccess = { if (useLiveBackdrop) backdropState.invalidate() },
                )
            }

            // Dominant color atmospheric wash tuned per Liquid Glass intensity
            val topAlpha = when (intensity) {
                LiquidGlassIntensity.LIGHT -> 0.94f
                LiquidGlassIntensity.BALANCED -> 0.72f
                LiquidGlassIntensity.STRONG -> 0.58f
            }
            val midAlpha = when (intensity) {
                LiquidGlassIntensity.LIGHT -> 0.96f
                LiquidGlassIntensity.BALANCED -> 0.80f
                LiquidGlassIntensity.STRONG -> 0.68f
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                animatedDominant.copy(alpha = topAlpha),
                                animatedDominant.copy(alpha = midAlpha),
                                Color(0xFF0A0A0D).copy(alpha = 0.86f),
                                Color(0xFF09090C).copy(alpha = 0.94f),
                            )
                        )
                    ),
            )
        }

        CompositionLocalProvider(LocalLiquidGlassBackdrop provides backdropState) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 6.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Centered drag handle pill (tap to minimize)
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClose,
                        )
                        .padding(vertical = 4.dp)
                        .testTag("close_now_playing_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.34f)),
                    )
                }

                // Top Header Row: "Lagu sekarang" + track title | Right pill (Share | ...)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = when {
                                isExtractingStream -> "Menyiapkan audio…"
                                streamMetadata?.isFallback == true -> "Lagu sekarang • Cadangan"
                                else -> "Lagu sekarang"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = SwaraTextPrimary.copy(alpha = 0.72f),
                            maxLines = 1,
                        )
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = SwaraTextPrimary,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .basicMarquee(),
                        )
                    }

                    // Frosted glass action pill (Share + More)
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = if (intensity == LiquidGlassIntensity.STRONG) 0.14f else 0.10f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = shareTrack,
                                modifier = Modifier.testTag("top_share_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "Bagikan lagu",
                                    tint = SwaraTextPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(18.dp)
                                    .background(Color.White.copy(alpha = 0.18f)),
                            )
                            IconButton(
                                onClick = { isMoreMenuOpen = true },
                                modifier = Modifier.testTag("more_menu_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreHoriz,
                                    contentDescription = "Menu lainnya",
                                    tint = SwaraTextPrimary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(0.55f))

                // Hero Media Area: Square artwork in Audio mode, seamless 16:9 MutedVideoOverlay in Video mode
                AnimatedContent(
                    targetState = activeMode,
                    transitionSpec = {
                        (fadeIn(tween(240)) + scaleIn(initialScale = 0.96f)) togetherWith
                            (fadeOut(tween(180)) + scaleOut(targetScale = 0.96f))
                    },
                    label = "now_playing_media_stage",
                    modifier = Modifier.fillMaxWidth(),
                ) { mode ->
                    if (mode == NowPlayingMediaMode.VIDEO && isVideoEligible) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .background(Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            // Keep artwork visible underneath while video buffers so there is never a black flash
                            AsyncImage(
                                model = track.thumbnailUrl,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )

                            if (videoStreamInfo != null) {
                                MutedVideoOverlay(
                                    videoInfo = videoStreamInfo,
                                    isPlaying = isPlaying,
                                    audioPositionMs = currentPositionMs,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            if (isLoadingVideoStream) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.Black.copy(alpha = 0.58f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                        )
                                        Text(
                                            text = "Menyelaraskan video…",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                        )
                                    }
                                }
                            } else if (videoStreamInfo == null && !videoStreamError.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.Black.copy(alpha = 0.68f),
                                ) {
                                    Text(
                                        text = "Video belum tersedia • audio tetap berjalan",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.92f),
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val artworkShadow = if (intensity == LiquidGlassIntensity.LIGHT) 10.dp else 26.dp
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 340.dp)
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .shadow(artworkShadow, RoundedCornerShape(24.dp), spotColor = Color.Black)
                                    .clip(RoundedCornerShape(24.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                                    .background(Color.White.copy(alpha = 0.06f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                AsyncImage(
                                    model = track.thumbnailUrl,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(0.5f))

                // Audio | Video Capsule Toggle (hidden for Audius audio-only tracks)
                if (isVideoEligible) {
                    AudioVideoToggleCapsule(
                        selectedMode = activeMode,
                        onSelectMode = onSelectMediaMode,
                        modifier = Modifier.testTag("audio_video_toggle"),
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Title / Artist + Like button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = SwaraTextPrimary,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .basicMarquee(),
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodyLarge,
                            color = SwaraTextPrimary.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    GlassCircleButton(
                        onClick = onToggleLike,
                        size = 44.dp,
                        backgroundColor = Color.White.copy(alpha = 0.10f),
                        borderColor = Color.White.copy(alpha = 0.18f),
                        useLiveBackdrop = true,
                        modifier = Modifier.testTag("like_button"),
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isLiked) "Hapus dari disukai" else "Sukai lagu",
                            tint = if (isLiked) SwaraHeartRed else SwaraTextPrimary,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Slim Slider + Elapsed | Codec Badge | -Remaining
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                ) {
                    SwaraSlimSlider(
                        value = (effectivePositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { fraction ->
                            isScrubbing = true
                            scrubPosition = fraction * safeDuration.toFloat()
                        },
                        onValueChangeFinished = {
                            onSeekTo(scrubPosition.toLong())
                            isScrubbing = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("playback_slider"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatDurationMs(effectivePositionMs),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = SwaraMonoFont),
                            color = SwaraTextPrimary.copy(alpha = 0.85f),
                        )

                        CodecBadgePill(
                            label = centerCodecLabel,
                            onClick = onOpenStreamInfo,
                            modifier = Modifier.testTag("codec_badge_pill"),
                        )

                        Text(
                            text = "-${formatDurationMs(remainingMs)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = SwaraMonoFont),
                            color = SwaraTextPrimary.copy(alpha = 0.85f),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 5-Icon Transport Row: Lyrics | Prev | Play/Pause | Next | EQ/Stream Info
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onOpenLyricsSheet,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(52.dp)
                            .testTag("lyrics_capsule"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = "Lirik lagu",
                            tint = SwaraTextPrimary.copy(alpha = 0.9f),
                            modifier = Modifier.size(26.dp),
                        )
                    }

                    IconButton(
                        onClick = onSkipPrevious,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(58.dp)
                            .testTag("previous_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastRewind,
                            contentDescription = "Lagu sebelumnya",
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(38.dp),
                        )
                    }

                    GlassCircleButton(
                        onClick = onTogglePlayPause,
                        size = 74.dp,
                        backgroundColor = Color.White.copy(alpha = 0.16f),
                        borderColor = Color.White.copy(alpha = 0.28f),
                        useLiveBackdrop = true,
                        modifier = Modifier.testTag("play_pause_button"),
                    ) {
                        if (isExtractingStream || isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp),
                                color = SwaraTextPrimary,
                                strokeWidth = 3.dp,
                            )
                        } else {
                            AnimatedContent(
                                targetState = isPlaying,
                                transitionSpec = {
                                    (fadeIn(tween(130)) + scaleIn(initialScale = 0.8f)) togetherWith
                                        (fadeOut(tween(100)) + scaleOut(targetScale = 0.8f))
                                },
                                label = "now_playing_play_pause_icon",
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playing) "Jeda" else "Putar",
                                    tint = SwaraTextPrimary,
                                    modifier = Modifier.size(42.dp),
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onSkipNext,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(58.dp)
                            .testTag("next_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = "Lagu berikutnya",
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(38.dp),
                        )
                    }

                    IconButton(
                        onClick = onOpenStreamInfo,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(52.dp)
                            .testTag("stream_info_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Info stream & sumber",
                            tint = SwaraTextPrimary.copy(alpha = 0.9f),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(0.5f))

                // Bottom "Setelah ini" Capsule with Shuffle & Repeat controls
                LiquidGlassPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .testTag("up_next_capsule"),
                    shape = RoundedCornerShape(28.dp),
                    cornerRadius = 28.dp,
                    blurRadius = 24.dp,
                    tintColor = Color.White.copy(alpha = 0.08f),
                    refractionHeight = 12.dp,
                    refractionAmount = 14.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    if (nextTrack != null) onSkipNext() else onOpenLyricsSheet()
                                }
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AsyncImage(
                                model = nextTrack?.thumbnailUrl ?: track.thumbnailUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.08f)),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (nextTrack != null) "Setelah ini" else "Lirik",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SwaraTextPrimary.copy(alpha = 0.68f),
                                    maxLines = 1,
                                )
                                Text(
                                    text = nextTrack?.title ?: currentLyricPreview,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = SwaraTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .width(1.dp)
                                .height(24.dp)
                                .background(Color.White.copy(alpha = 0.16f)),
                        )

                        IconButton(
                            onClick = onToggleShuffle,
                            modifier = Modifier.testTag("shuffle_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = if (isShuffleEnabled) "Matikan shuffle" else "Aktifkan shuffle",
                                tint = if (isShuffleEnabled) SwaraTextPrimary else SwaraTextPrimary.copy(alpha = 0.55f),
                                modifier = Modifier.size(21.dp),
                            )
                        }

                        IconButton(
                            onClick = onCycleRepeat,
                            modifier = Modifier.testTag("repeat_button"),
                        ) {
                            val repeatIcon = if (repeatMode == RepeatModeState.ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            }
                            Icon(
                                imageVector = repeatIcon,
                                contentDescription = repeatMode.label,
                                tint = if (repeatMode != RepeatModeState.OFF) {
                                    SwaraTextPrimary
                                } else {
                                    SwaraTextPrimary.copy(alpha = 0.55f)
                                },
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                }
            }

            // Floating Liquid Glass "..." popup menu (concise: Info, Disukai, Share only)
            AnimatedVisibility(
                visible = isMoreMenuOpen,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(120)),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.25f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { isMoreMenuOpen = false },
                        ),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    val menuScale by animateFloatAsState(
                        targetValue = if (isMoreMenuOpen) 1f else 0.92f,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "more_menu_scale",
                    )
                    Surface(
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(top = 74.dp, end = 20.dp)
                            .width(248.dp)
                            .graphicsLayer {
                                scaleX = menuScale
                                scaleY = menuScale
                                transformOrigin = TransformOrigin(1f, 0f)
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .testTag("now_playing_more_menu"),
                        shape = RoundedCornerShape(24.dp),
                        color = SwaraSheetBackground.copy(alpha = 0.94f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        shadowElevation = 18.dp,
                    ) {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            // Mini track preview header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AsyncImage(
                                    model = track.thumbnailUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = SwaraTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = track.artist,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SwaraTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                            MoreMenuRow(
                                label = "Info lagu & sumber",
                                icon = Icons.Rounded.Info,
                                onClick = {
                                    isMoreMenuOpen = false
                                    onOpenStreamInfo()
                                },
                                modifier = Modifier.testTag("more_menu_info"),
                            )
                            MoreMenuRow(
                                label = if (isLiked) "Hapus dari disukai" else "Disukai",
                                icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                iconTint = if (isLiked) SwaraHeartRed else SwaraTextPrimary,
                                onClick = {
                                    isMoreMenuOpen = false
                                    onToggleLike()
                                },
                                modifier = Modifier.testTag("more_menu_like"),
                            )
                            MoreMenuRow(
                                label = "Share",
                                icon = Icons.Rounded.Share,
                                onClick = {
                                    isMoreMenuOpen = false
                                    shareTrack()
                                },
                                modifier = Modifier.testTag("more_menu_share"),
                            )
                        }
                    }
                }
            }
        }
    }

    // Full Synced Lyrics Modal Sheet
    if (isLyricsSheetOpen) {
        val lyricsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onCloseLyricsSheet,
            sheetState = lyricsSheetState,
            containerColor = SwaraSheetBackground,
            contentColor = SwaraTextPrimary,
            scrimColor = Color.Black.copy(alpha = 0.65f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = SwaraTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SwaraTextSecondary,
                )
                Spacer(modifier = Modifier.height(16.dp))

                when (lyricsState) {
                    LyricsUiState.Idle, LyricsUiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = SwaraTextPrimary)
                        }
                    }
                    LyricsUiState.Unavailable -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Lirik belum tersedia untuk lagu ini.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = SwaraTextSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    is LyricsUiState.Loaded -> {
                        val result = lyricsState.result
                        if (result.isSynced) {
                            val listState = rememberLazyListState()
                            LaunchedEffect(activeLyricIndex) {
                                if (activeLyricIndex >= 0) {
                                    listState.animateScrollToItem((activeLyricIndex - 2).coerceAtLeast(0))
                                }
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(420.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                itemsIndexed(result.lines) { idx, line ->
                                    val isActive = idx == activeLyricIndex
                                    Text(
                                        text = line.text,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (isActive) SwaraTextPrimary else SwaraTextSecondary.copy(alpha = 0.48f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onSeekTo(line.timeMs) }
                                            .padding(vertical = 4.dp),
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(420.dp),
                            ) {
                                item {
                                    Text(
                                        text = result.plainLyrics.orEmpty(),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = SwaraTextPrimary.copy(alpha = 0.9f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioVideoToggleCapsule(
    selectedMode: NowPlayingMediaMode,
    onSelectMode: (NowPlayingMediaMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.10f),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            NowPlayingMediaMode.entries.forEach { mode ->
                val isSelected = selectedMode == mode
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White.copy(alpha = 0.22f) else Color.Transparent,
                    animationSpec = tween(180),
                    label = "audio_video_pill_bg",
                )
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White.copy(alpha = 0.28f) else Color.Transparent,
                    animationSpec = tween(180),
                    label = "audio_video_pill_border",
                )
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .background(bgColor)
                        .border(1.dp, borderColor, RoundedCornerShape(50))
                        .clickable { onSelectMode(mode) }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("toggle_mode_${mode.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (mode == NowPlayingMediaMode.AUDIO) {
                            Icons.Rounded.GraphicEq
                        } else {
                            Icons.Rounded.SmartDisplay
                        },
                        contentDescription = null,
                        tint = if (isSelected) SwaraTextPrimary else SwaraTextPrimary.copy(alpha = 0.68f),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) SwaraTextPrimary else SwaraTextPrimary.copy(alpha = 0.72f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreMenuRow(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = SwaraTextPrimary,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = SwaraTextPrimary,
        )
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SwaraSlimSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    showThumb: Boolean = true,
) {
    val clamped = value.coerceIn(0f, 1f)
    var isDragging by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableIntStateOf(1) }
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinish by rememberUpdatedState(onValueChangeFinished)
    val density = LocalDensity.current

    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 6.dp else 4.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "slim_slider_track_height",
    )
    val thumbSize by animateDpAsState(
        targetValue = when {
            !showThumb && !isDragging -> 0.dp
            isDragging -> 16.dp
            else -> 12.dp
        },
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "slim_slider_thumb_size",
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(48.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
            }
            .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val fraction = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                    latestOnChange(fraction)
                    latestOnFinish?.invoke()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val fraction = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                        latestOnChange(fraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val fraction = (change.position.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                        latestOnChange(fraction)
                    },
                    onDragEnd = {
                        isDragging = false
                        latestOnFinish?.invoke()
                    },
                    onDragCancel = {
                        isDragging = false
                        latestOnFinish?.invoke()
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.22f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.94f)),
            )
        }

        if (thumbSize > 0.dp) {
            val usableWidthPx = (trackWidthPx - with(density) { thumbSize.toPx() }).coerceAtLeast(0f)
            val thumbOffsetDp = with(density) { (usableWidthPx * clamped).toDp() }
            Box(
                modifier = Modifier
                    .padding(start = thumbOffsetDp)
                    .size(thumbSize)
                    .shadow(4.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.5f))
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}
