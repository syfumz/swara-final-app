package com.example.ui.screens

import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.DownloadStatus
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.model.TrackProvider
import com.example.ui.components.GlassPillButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.SwaraBackground
import com.example.ui.theme.SwaraForestAccent
import com.example.ui.theme.SwaraForestMuted
import com.example.ui.theme.SwaraGlassBorder
import com.example.ui.theme.SwaraGlassBorderBright
import com.example.ui.theme.SwaraHeartRed
import com.example.ui.theme.SwaraSheetBackground
import com.example.ui.theme.SwaraTextMuted
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreOptionsBottomSheet(
    track: SwaraTrack,
    isLiked: Boolean,
    downloadStatus: DownloadStatus,
    onSongInfo: () -> Unit,
    onAudioSettings: () -> Unit,
    onToggleAmbientMode: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onPlaySimilar: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenLibrary: () -> Unit,
    onShare: () -> Unit,
    onViewLyrics: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val downloadLabel = when {
        track.provider == TrackProvider.LOCAL -> "Tersimpan lokal di perangkat"
        downloadStatus == DownloadStatus.COMPLETED -> "Sudah diunduh (offline siap)"
        downloadStatus == DownloadStatus.DOWNLOADING -> "Sedang mengunduh…"
        track.provider == TrackProvider.AUDIUS -> "Download offline (MP3)"
        else -> "Download (khusus Audius)"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    model = track.thumbnailUrl,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = SwaraTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${track.artist} • ${track.sourceBadgeLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = SwaraTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(
                color = SwaraGlassBorder,
                modifier = Modifier.padding(vertical = 8.dp),
            )

            MoreSheetActionRow("Informasi lagu & stream", Icons.Rounded.Info, testTag = "more_info") {
                onDismiss(); onSongInfo()
            }
            MoreSheetActionRow("Pengaturan audio", Icons.Rounded.Tune, testTag = "more_audio_settings") {
                onDismiss(); onAudioSettings()
            }
            MoreSheetActionRow("Mode Ambient", Icons.Rounded.AutoAwesome, testTag = "more_ambient") {
                onDismiss(); onToggleAmbientMode()
            }
            MoreSheetActionRow("Putar berikutnya", Icons.Rounded.PlaylistPlay, testTag = "more_play_next") {
                onDismiss(); onPlayNext()
            }
            MoreSheetActionRow("Tambah ke antrean", Icons.Rounded.QueueMusic, testTag = "more_add_queue") {
                onDismiss(); onAddToQueue()
            }
            MoreSheetActionRow("Putar lagu serupa", Icons.Rounded.Radio, testTag = "more_similar") {
                onDismiss(); onPlaySimilar()
            }
            MoreSheetActionRow("Tambah ke playlist", Icons.Rounded.PlaylistAdd, testTag = "more_add_playlist") {
                onDismiss(); onAddToPlaylist()
            }
            MoreSheetActionRow(
                label = downloadLabel,
                icon = Icons.Rounded.Download,
                iconTint = if (downloadStatus == DownloadStatus.COMPLETED || track.provider == TrackProvider.LOCAL) {
                    SwaraForestAccent
                } else {
                    SwaraTextPrimary
                },
                testTag = "more_download",
            ) {
                onDismiss(); onDownload()
            }
            MoreSheetActionRow(
                label = if (isLiked) "Hapus dari favorit" else "Tambah ke favorit",
                icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                iconTint = if (isLiked) SwaraHeartRed else SwaraTextPrimary,
                testTag = "more_like",
            ) {
                onDismiss(); onToggleLike()
            }
            MoreSheetActionRow("Buka di Library", Icons.Rounded.LibraryMusic, testTag = "more_open_library") {
                onDismiss(); onOpenLibrary()
            }
            MoreSheetActionRow("Bagikan lagu", Icons.Rounded.Share, testTag = "more_share") {
                onDismiss(); onShare()
            }
            MoreSheetActionRow("Lihat lirik", Icons.Rounded.Lyrics, testTag = "more_lyrics") {
                onDismiss(); onViewLyrics()
            }
        }
    }
}

@Composable
private fun MoreSheetActionRow(
    label: String,
    icon: ImageVector,
    iconTint: Color = SwaraTextPrimary,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = SwaraTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioSettingsBottomSheet(
    playbackSpeed: Float,
    streamMetadata: StreamMetadata?,
    onSelectSpeed: (Float) -> Unit,
    onOpenStreamInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var eqFeedback by remember { mutableStateOf<String?>(null) }
    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Pengaturan audio",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = SwaraTextPrimary,
            )

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Kecepatan putar",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = SwaraTextPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        speeds.forEach { speed ->
                            val selected = kotlin.math.abs(playbackSpeed - speed) < 0.01f
                            Surface(
                                onClick = { onSelectSpeed(speed) },
                                shape = RoundedCornerShape(50),
                                color = if (selected) SwaraForestAccent else Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) SwaraForestAccent else SwaraGlassBorderBright,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("speed_chip_$speed"),
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "${speed}x".replace(".0x", "x"),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) SwaraBackground else SwaraTextPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Equalizer,
                            contentDescription = null,
                            tint = SwaraForestAccent,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Equalizer perangkat",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = SwaraTextPrimary,
                        )
                    }
                    Text(
                        text = "Buka panel equalizer / Dolby / efek audio bawaan HP Anda.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SwaraTextSecondary,
                    )
                    GlassPillButton(
                        text = "Buka Equalizer",
                        onClick = {
                            val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                            }
                            val launched = runCatching {
                                context.startActivity(intent)
                                true
                            }.getOrDefault(false)
                            eqFeedback = if (launched) {
                                null
                            } else {
                                "Equalizer sistem tidak tersedia di perangkat ini."
                            }
                        },
                        modifier = Modifier.testTag("open_equalizer_button"),
                    )
                    if (!eqFeedback.isNullOrBlank()) {
                        Text(
                            text = eqFeedback.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = SwaraTextMuted,
                        )
                    }
                }
            }

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Kualitas stream aktif",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = SwaraTextPrimary,
                        )
                        Text(
                            text = if (streamMetadata != null) {
                                "${streamMetadata.codec} • ${streamMetadata.bitrate} • ${streamMetadata.sampleRate}"
                            } else {
                                "Menunggu informasi stream aktual"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = SwaraTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GlassPillButton(
                        text = "Detail",
                        onClick = {
                            onDismiss()
                            onOpenStreamInfo()
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun AmbientModeOverlay(
    track: SwaraTrack,
    dominantColor: Color,
    isPlaying: Boolean,
    activeLyricLine: String,
    onTogglePlayPause: () -> Unit,
    onExit: () -> Unit,
) {
    val infinite = rememberInfiniteTransition(label = "ambient_pulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ambient_scale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040A07))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onExit,
            )
            .testTag("ambient_mode_overlay"),
    ) {
        if (track.thumbnailUrl.isNotBlank()) {
            AsyncImage(
                model = track.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                        alpha = 0.42f
                    }
                    .blur(48.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            dominantColor.copy(alpha = 0.40f),
                            Color(0xFF040A07).copy(alpha = 0.72f),
                            Color(0xFF040A07).copy(alpha = 0.90f),
                        ),
                    ),
                ),
        )

        IconButton(
            onClick = onExit,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(16.dp)
                .minimumInteractiveComponentSize(),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Keluar mode ambient",
                tint = SwaraTextPrimary.copy(alpha = 0.78f),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 420.dp)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            AsyncImage(
                model = track.thumbnailUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(210.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(SwaraForestMuted),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = SwaraTextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = SwaraTextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            if (activeLyricLine.isNotBlank()) {
                Text(
                    text = activeLyricLine,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = SwaraForestAccent.copy(alpha = 0.92f),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Surface(
            onClick = onTogglePlayPause,
            shape = CircleShape,
            color = Color.White.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 44.dp)
                .size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Jeda" else "Putar",
                    tint = SwaraTextPrimary,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
    }
}
