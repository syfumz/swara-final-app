package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.ui.components.CodecBadgePill
import com.example.ui.components.GlassCircleButton
import com.example.ui.components.LiquidGlassPanel
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.formatDurationMs
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberLiquidGlassBackdropState
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.delay
import com.example.ui.theme.SwaraBackground
import com.example.ui.theme.SwaraHeartRed
import com.example.ui.theme.SwaraMonoFont
import com.example.ui.theme.SwaraSheetBackground
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTextSecondary
import com.example.ui.viewmodel.LyricsUiState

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

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }
    var lastNonZeroVolume by remember { mutableFloatStateOf(1f) }
    if (volume > 0.01f) {
        lastNonZeroVolume = volume
    }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val effectivePositionMs = if (isScrubbing) scrubPosition.toLong() else currentPositionMs

    val activeLyricIndex by remember(lyricsState, currentPositionMs) {
        derivedStateOf {
            if (lyricsState is LyricsUiState.Loaded && lyricsState.result.isSynced) {
                val lines = lyricsState.result.lines
                val idx = lines.indexOfLast { it.timeMs <= currentPositionMs + 150L }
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
            LyricsUiState.Unavailable -> "No synced lyrics found"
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
    LaunchedEffect(track.thumbnailUrl) {
        delay(250L)
        backdropState.invalidate()
        delay(600L)
        backdropState.invalidate()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SwaraBackground)
            .testTag("now_playing_screen"),
    ) {
        // Enlarged blurred album artwork backdrop captured for live liquid glass refraction
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(backdropState),
        ) {
            if (track.thumbnailUrl.isNotBlank()) {
                AsyncImage(
                    model = track.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(50.dp),
                    onSuccess = { backdropState.invalidate() },
                )
            }

            // Translucent dark gradient overlay for Mochy Music liquid glass depth & contrast
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0x770D0D10),
                                Color(0x990D0D10),
                                Color(0xCC0D0D10),
                                Color(0xEB0D0D10),
                            )
                        )
                    ),
            )
        }

        CompositionLocalProvider(LocalLiquidGlassBackdrop provides backdropState) {

        Column(
            modifier = Modifier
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
                    color = SwaraTextPrimary.copy(alpha = 0.72f),
                )

                Spacer(modifier = Modifier.size(40.dp))
            }

            Spacer(modifier = Modifier.weight(0.6f))

            // Large Centered Album Artwork
            Box(
                modifier = Modifier
                    .widthIn(max = 340.dp)
                    .fillMaxWidth(0.88f)
                    .aspectRatio(1f)
                    .shadow(28.dp, RoundedCornerShape(20.dp), spotColor = Color.Black)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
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

            Spacer(modifier = Modifier.weight(0.75f))

            // Track title + Codec Badge + Like & Stream Info buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = SwaraTextPrimary,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .basicMarquee(),
                        )

                        CodecBadgePill(
                            label = streamMetadata?.badgeLabel ?: "OPUS • 48,0 kHz",
                            onClick = onOpenStreamInfo,
                            modifier = Modifier.testTag("codec_badge_pill"),
                        )
                    }

                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyLarge,
                        color = SwaraTextPrimary.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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

            Spacer(modifier = Modifier.height(14.dp))

            // Clean White Progress Slider + Duration Labels
            Column(modifier = Modifier.fillMaxWidth()) {
                Slider(
                    value = effectivePositionMs.toFloat().coerceIn(0f, safeDuration.toFloat()),
                    onValueChange = { newValue ->
                        isScrubbing = true
                        scrubPosition = newValue
                    },
                    onValueChangeFinished = {
                        onSeekTo(scrubPosition.toLong())
                        isScrubbing = false
                    },
                    valueRange = 0f..safeDuration.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                    ),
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

            Spacer(modifier = Modifier.height(18.dp))

            // 3 Large Centered Controls (Previous, Play/Pause, Next)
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
                        modifier = Modifier.size(44.dp),
                    )
                }

                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(76.dp)
                        .testTag("play_pause_button"),
                ) {
                    if (isExtractingStream || isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(38.dp),
                            color = SwaraTextPrimary,
                            strokeWidth = 3.dp,
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(56.dp),
                        )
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
                        modifier = Modifier.size(44.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Volume Control Row (Mute toggle + Liquid Glass white slider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                        tint = SwaraTextPrimary.copy(alpha = 0.8f),
                        modifier = Modifier.size(20.dp),
                    )
                }

                Slider(
                    value = volume.coerceIn(0f, 1f),
                    onValueChange = onVolumeChange,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White.copy(alpha = 0.9f),
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("volume_slider"),
                )

                Text(
                    text = "${(volume.coerceIn(0f, 1f) * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = SwaraMonoFont),
                    color = SwaraTextPrimary.copy(alpha = 0.72f),
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(36.dp),
                )
            }

            Spacer(modifier = Modifier.weight(0.6f))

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
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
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
                                text = "Lyrics are not available for this track yet.",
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
