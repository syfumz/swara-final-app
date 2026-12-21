package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableIntStateOf
import coil.compose.AsyncImage
import com.example.model.LiquidGlassIntensity
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.ui.components.CodecBadgePill
import com.example.ui.components.GlassCircleButton
import com.example.ui.components.LiquidGlassPanel
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.LocalLiquidGlassIntensity
import com.example.ui.components.formatDurationMs
import com.example.ui.components.liquidGlassBackdropSource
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
    volume: Float,
    isLiked: Boolean,
    lyricsState: LyricsUiState,
    isLyricsSheetOpen: Boolean,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenStreamInfo: () -> Unit,
    onOpenLyricsSheet: () -> Unit,
    onCloseLyricsSheet: () -> Unit,
) {
    BackHandler(onBack = onClose)

    val intensity = LocalLiquidGlassIntensity.current
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }
    var lastNonZeroVolume by remember { mutableFloatStateOf(1f) }
    if (volume > 0.01f) {
        lastNonZeroVolume = volume
    }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val effectivePositionMs = if (isScrubbing) scrubPosition.toLong() else currentPositionMs

    // Keep derivedStateOf keyed ONLY on lyricsState so it is NOT recreated every 250ms tick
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
            LyricsUiState.Idle -> "Tap for lyrics"
            LyricsUiState.Loading -> "Fetching synced lyrics..."
            LyricsUiState.Unavailable -> "Lirik belum tersedia"
            is LyricsUiState.Loaded -> {
                val result = lyricsState.result
                if (result.isSynced && activeLyricIndex in result.lines.indices) {
                    result.lines[activeLyricIndex].text
                } else {
                    result.plainLyrics
                        ?.lines()
                        ?.firstOrNull { it.isNotBlank() }
                        ?: "Tap to view lyrics"
                }
            }
        }
    }

    val backdropState = rememberLiquidGlassBackdropState()
    val useLiveBackdrop = intensity != LiquidGlassIntensity.LIGHT
    val backdropBlurRadius = when (intensity) {
        LiquidGlassIntensity.LIGHT -> 0.dp
        LiquidGlassIntensity.BALANCED -> 34.dp
        LiquidGlassIntensity.STRONG -> 56.dp
    }

    LaunchedEffect(track.thumbnailUrl, useLiveBackdrop) {
        if (!useLiveBackdrop) return@LaunchedEffect
        delay(220L)
        backdropState.invalidate()
        delay(550L)
        backdropState.invalidate()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SwaraBackground)
            .testTag("now_playing_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        // Blurred album artwork backdrop captured for live liquid glass refraction
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(backdropState, enabled = useLiveBackdrop),
        ) {
            if (track.thumbnailUrl.isNotBlank()) {
                val artworkModifier = if (backdropBlurRadius > 0.dp) {
                    Modifier.fillMaxSize().blur(backdropBlurRadius)
                } else {
                    Modifier.fillMaxSize()
                }
                AsyncImage(
                    model = track.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = artworkModifier,
                    onSuccess = {
                        if (useLiveBackdrop) backdropState.invalidate()
                    },
                )
            }

            // Atmospheric dark gradient overlay — deeper in Ringan mode for clean contrast without GPU blur
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = if (intensity == LiquidGlassIntensity.LIGHT) {
                                listOf(
                                    Color(0xD00D0D10),
                                    Color(0xE00D0D10),
                                    Color(0xEE0D0D10),
                                    Color(0xFA0D0D10),
                                )
                            } else {
                                listOf(
                                    Color(0x740D0D10),
                                    Color(0x960D0D10),
                                    Color(0xCC0D0D10),
                                    Color(0xEC0D0D10),
                                )
                            }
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
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    GlassCircleButton(
                        onClick = onClose,
                        size = 42.dp,
                        useLiveBackdrop = true,
                        modifier = Modifier.testTag("close_now_playing_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Minimize player",
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    val headerLabel = when {
                        isExtractingStream -> "EXTRACTING AUDIO"
                        streamMetadata?.isFallback == true -> "FALLBACK • ${streamMetadata.playerKind.label.uppercase()}"
                        else -> "NOW PLAYING"
                    }
                    Text(
                        text = headerLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = SwaraMonoFont),
                        color = SwaraTextPrimary.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )

                    Spacer(modifier = Modifier.size(48.dp))
                }

                Spacer(modifier = Modifier.weight(0.55f))

                // Large Centered Album Artwork
                val artworkShadow = if (intensity == LiquidGlassIntensity.LIGHT) 12.dp else 28.dp
                Box(
                    modifier = Modifier
                        .widthIn(max = 340.dp)
                        .fillMaxWidth(0.88f)
                        .aspectRatio(1f)
                        .shadow(artworkShadow, RoundedCornerShape(22.dp), spotColor = Color.Black)
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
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

                Spacer(modifier = Modifier.weight(0.7f))

                // Track title + Codec Badge + Like & Stream Info buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = SwaraTextPrimary,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .basicMarquee(),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = track.artist,
                                style = MaterialTheme.typography.bodyLarge,
                                color = SwaraTextPrimary.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            CodecBadgePill(
                                label = streamMetadata?.badgeLabel ?: "OPUS • 48,0 kHz",
                                onClick = onOpenStreamInfo,
                                modifier = Modifier.testTag("codec_badge_pill"),
                            )
                        }
                    }

                    GlassCircleButton(
                        onClick = onToggleLike,
                        size = 42.dp,
                        useLiveBackdrop = true,
                        modifier = Modifier.testTag("like_button"),
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isLiked) "Remove from favorites" else "Like track",
                            tint = if (isLiked) SwaraHeartRed else SwaraTextPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    GlassCircleButton(
                        onClick = onOpenStreamInfo,
                        size = 42.dp,
                        useLiveBackdrop = true,
                        modifier = Modifier.testTag("stream_info_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Open stream info",
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Sleek Liquid Glass White Progress Bar + Duration Labels
                Column(modifier = Modifier.fillMaxWidth()) {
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
                        showThumb = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("playback_slider"),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatDurationMs(effectivePositionMs),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = SwaraMonoFont),
                            color = SwaraTextPrimary.copy(alpha = 0.85f),
                        )
                        Text(
                            text = formatDurationMs(durationMs),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = SwaraMonoFont),
                            color = SwaraTextPrimary.copy(alpha = 0.85f),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 3 Large Centered Controls (Previous, Frosted Liquid Glass Play/Pause, Next)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onSkipPrevious,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(64.dp)
                            .testTag("previous_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastRewind,
                            contentDescription = "Previous track",
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(40.dp),
                        )
                    }

                    GlassCircleButton(
                        onClick = onTogglePlayPause,
                        size = 76.dp,
                        backgroundColor = Color.White.copy(alpha = 0.16f),
                        borderColor = Color.White.copy(alpha = 0.30f),
                        useLiveBackdrop = true,
                        modifier = Modifier.testTag("play_pause_button"),
                    ) {
                        if (isExtractingStream || isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(34.dp),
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
                                    contentDescription = if (playing) "Pause" else "Play",
                                    tint = SwaraTextPrimary,
                                    modifier = Modifier.size(44.dp),
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onSkipNext,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(64.dp)
                            .testTag("next_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = "Next track",
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Volume Control Row (Mute toggle + Liquid Glass white slider)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val volumeIcon = when {
                        volume <= 0.01f -> Icons.AutoMirrored.Rounded.VolumeOff
                        volume < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                        else -> Icons.AutoMirrored.Rounded.VolumeUp
                    }
                    IconButton(
                        onClick = {
                            if (volume <= 0.01f) {
                                onVolumeChange(lastNonZeroVolume.coerceIn(0.1f, 1f))
                            } else {
                                onVolumeChange(0f)
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("volume_mute_button"),
                    ) {
                        Icon(
                            imageVector = volumeIcon,
                            contentDescription = if (volume <= 0.01f) "Unmute volume" else "Mute volume",
                            tint = SwaraTextPrimary.copy(alpha = 0.82f),
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    SwaraSlimSlider(
                        value = volume.coerceIn(0f, 1f),
                        onValueChange = onVolumeChange,
                        showThumb = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("volume_slider"),
                    )

                    Text(
                        text = "${(volume.coerceIn(0f, 1f) * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = SwaraMonoFont),
                        color = SwaraTextPrimary.copy(alpha = 0.72f),
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(38.dp),
                    )
                }

                Spacer(modifier = Modifier.weight(0.55f))

                // Real-Time Synced Lyrics Liquid Glass Capsule at the bottom
                LiquidGlassPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenLyricsSheet)
                        .testTag("lyrics_capsule"),
                    shape = RoundedCornerShape(24.dp),
                    cornerRadius = 24.dp,
                    blurRadius = 24.dp,
                    tintColor = Color.White.copy(alpha = 0.08f),
                    refractionHeight = 14.dp,
                    refractionAmount = 16.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = "Lyrics",
                            tint = SwaraTextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        AnimatedContent(
                            targetState = currentLyricPreview,
                            label = "lyric_line_transition",
                            modifier = Modifier.weight(1f),
                        ) { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = SwaraTextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    // Full Synced Lyrics Modal Sheet when lyrics capsule is tapped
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
        // Inactive track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.22f)),
        ) {
            // Active white glass track
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.94f)),
            )
        }

        // Compact circular white thumb (no vertical bar or stop-indicator dot)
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
