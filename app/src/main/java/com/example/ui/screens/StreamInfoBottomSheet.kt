package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.MusicBrainzMetadata
import com.example.model.PlaybackEngineMode
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.model.TrackProvider
import com.example.ui.components.GlassPillButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.formatDurationSeconds
import com.example.ui.theme.SwaraForestAccent
import com.example.ui.theme.SwaraForestMuted
import com.example.ui.theme.SwaraGlassBorder
import com.example.ui.theme.SwaraGlassBorderBright
import com.example.ui.theme.SwaraMonoFont
import com.example.ui.theme.SwaraSheetBackground
import com.example.ui.theme.SwaraTextMuted
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTextSecondary
import com.example.ui.theme.SwaraYouTubeRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamInfoBottomSheet(
    track: SwaraTrack,
    streamMetadata: StreamMetadata?,
    engineMode: PlaybackEngineMode,
    isYouTubeSignedIn: Boolean,
    isWebPlayerActive: Boolean,
    alternativeSources: List<SwaraTrack>,
    isLoadingAlternatives: Boolean,
    alternativesError: String?,
    onSelectEngineMode: (PlaybackEngineMode) -> Unit,
    onOpenWebPlayer: () -> Unit,
    onOpenSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit,
    onRequestForceChange: () -> Unit,
    onSelectAlternativeSource: (SwaraTrack) -> Unit,
    onRetryStream: () -> Unit = {},
    customProxyUrl: String = "",
    customProxyError: String? = null,
    onSaveCustomProxyUrl: (String) -> Unit = {},
    onClearCustomProxyUrl: () -> Unit = {},
    onClearCustomProxyError: () -> Unit = {},
    openAlternativesSignal: Int = 0,
    musicBrainzInfo: MusicBrainzMetadata? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAudioFileInfo by rememberSaveable { mutableStateOf(false) }
    var showAlternatives by rememberSaveable { mutableStateOf(openAlternativesSignal > 0) }
    var showCustomServer by rememberSaveable { mutableStateOf(customProxyUrl.isNotBlank() || customProxyError != null) }
    var customServerDraft by rememberSaveable(customProxyUrl) { mutableStateOf(customProxyUrl) }

    LaunchedEffect(openAlternativesSignal) {
        if (openAlternativesSignal > 0) {
            showAlternatives = true
        }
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Large Title
            Text(
                text = "Stream info",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = SwaraTextPrimary,
                modifier = Modifier.testTag("stream_info_heading"),
            )

            // Active Track Thumbnail & Title Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AsyncImage(
                    model = track.thumbnailUrl,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = SwaraTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SwaraTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Playback Engine Selector Card
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = SwaraTextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Playback engine",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = SwaraTextPrimary,
                            )
                        }
                        if (streamMetadata != null) {
                            Text(
                                text = streamMetadata.playerKind.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = SwaraMonoFont),
                                color = SwaraTextSecondary,
                            )
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(PlaybackEngineMode.entries, key = { it.name }) { mode ->
                            val selected = mode == engineMode
                            Surface(
                                onClick = { onSelectEngineMode(mode) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("engine_mode_${mode.name.lowercase()}"),
                                shape = RoundedCornerShape(50),
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) Color.White else SwaraGlassBorderBright,
                                ),
                            ) {
                                Text(
                                    text = mode.shortLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) Color.Black else SwaraTextPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                )
                            }
                        }
                    }

                    Text(
                        text = if (engineMode == PlaybackEngineMode.PIPED_INVIDIOUS) {
                            "${engineMode.displayName} • Auto-rotating active public instances (no login needed)"
                        } else {
                            engineMode.displayName
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = SwaraTextMuted,
                    )

                    if (streamMetadata?.isFallback == true && !streamMetadata.fallbackNote.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.07f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "Fallback active: ${streamMetadata.fallbackNote}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SwaraTextSecondary,
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isWebPlayerActive) {
                            GlassPillButton(
                                text = "Show Web Player",
                                onClick = onOpenWebPlayer,
                                modifier = Modifier.testTag("open_web_player_button"),
                            )
                        }
                        if (
                            isWebPlayerActive ||
                            streamMetadata?.isFallback == true ||
                            engineMode == PlaybackEngineMode.PIPED_INVIDIOUS
                        ) {
                            GlassPillButton(
                                text = "Retry",
                                onClick = onRetryStream,
                                modifier = Modifier.testTag("retry_stream_rotation_button"),
                            )
                        }
                    }

                    HorizontalDivider(color = SwaraGlassBorder)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .minimumInteractiveComponentSize()
                            .clickable { showCustomServer = !showCustomServer }
                            .padding(vertical = 4.dp)
                            .testTag("toggle_custom_server_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Custom Piped / Invidious server",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                color = SwaraTextPrimary,
                            )
                            Text(
                                text = if (customProxyUrl.isNotBlank()) {
                                    customProxyUrl.removePrefix("https://")
                                } else {
                                    "Optional • Using public auto-rotation"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = SwaraTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = if (showCustomServer) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle custom server settings",
                            tint = SwaraTextSecondary,
                        )
                    }

                    AnimatedVisibility(visible = showCustomServer) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = customServerDraft,
                                onValueChange = {
                                    customServerDraft = it
                                    if (customProxyError != null) onClearCustomProxyError()
                                },
                                label = { Text("HTTPS server URL") },
                                placeholder = { Text("https://piped.example.com") },
                                singleLine = true,
                                isError = customProxyError != null,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = SwaraGlassBorderBright,
                                    focusedTextColor = SwaraTextPrimary,
                                    unfocusedTextColor = SwaraTextPrimary,
                                    cursorColor = Color.White,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("custom_server_url_input"),
                            )
                            if (customProxyError != null) {
                                Text(
                                    text = customProxyError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GlassPillButton(
                                    text = "Save",
                                    onClick = { onSaveCustomProxyUrl(customServerDraft) },
                                    modifier = Modifier.testTag("save_custom_server_button"),
                                )
                                if (customProxyUrl.isNotBlank() || customServerDraft.isNotBlank()) {
                                    GlassPillButton(
                                        text = "Reset",
                                        onClick = {
                                            customServerDraft = ""
                                            onClearCustomProxyUrl()
                                        },
                                        modifier = Modifier.testTag("reset_custom_server_button"),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Provider Card
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Provider",
                        style = MaterialTheme.typography.labelMedium,
                        color = SwaraTextSecondary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val isMonoActive = streamMetadata?.sourceLabel == "MONOCHROME" ||
                                streamMetadata?.extractionSource?.contains("Monochrome", ignoreCase = true) == true ||
                                (streamMetadata == null && track.provider == TrackProvider.MONOCHROME)
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (isMonoActive) SwaraForestMuted else SwaraYouTubeRed),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isMonoActive) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isMonoActive) "Monochrome" else track.provider.displayName,
                                    tint = if (isMonoActive) SwaraForestAccent else Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = streamMetadata?.extractionSource?.substringBefore(" •")
                                        ?: track.provider.displayName,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = SwaraTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = streamMetadata?.extractionSource
                                        ?: if (isWebPlayerActive) "YouTube Web Player" else "${track.sourceBadgeLabel} • Resolving...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SwaraTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        GlassPillButton(
                            text = "Force change",
                            onClick = {
                                showAlternatives = !showAlternatives
                                if (showAlternatives && alternativeSources.isEmpty()) {
                                    onRequestForceChange()
                                }
                            },
                            modifier = Modifier.testTag("force_change_button"),
                        )
                    }

                    HorizontalDivider(color = SwaraGlassBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = SwaraTextSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                            Column {
                                Text(
                                    text = "YouTube session",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                    color = SwaraTextPrimary,
                                )
                                Text(
                                    text = if (isYouTubeSignedIn) "Signed in • Helps bypass bot checks" else "Not signed in (optional)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SwaraTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        GlassPillButton(
                            text = if (isYouTubeSignedIn) "Sign out" else "Sign in",
                            onClick = {
                                if (isYouTubeSignedIn) onSignOut() else onOpenSignIn()
                            },
                            modifier = Modifier.testTag("yt_session_button"),
                        )
                    }

                    AnimatedVisibility(visible = showAlternatives) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HorizontalDivider(color = SwaraGlassBorder)
                            Text(
                                text = "Alternative Full-Length Sources",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = SwaraTextPrimary,
                            )
                            when {
                                isLoadingAlternatives -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = SwaraTextPrimary,
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Searching alternative streams...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = SwaraTextSecondary,
                                        )
                                    }
                                }
                                alternativesError != null -> {
                                    Text(
                                        text = alternativesError,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SwaraTextSecondary,
                                    )
                                }
                                alternativeSources.isNotEmpty() -> {
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 230.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        items(alternativeSources, key = { it.videoUrl }) { alt ->
                                            val isSelected = alt.videoUrl == track.videoUrl
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(
                                                        if (isSelected) Color.White.copy(alpha = 0.12f)
                                                        else Color.White.copy(alpha = 0.04f)
                                                    )
                                                    .clickable {
                                                        onSelectAlternativeSource(alt)
                                                        showAlternatives = false
                                                    }
                                                    .padding(10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                AsyncImage(
                                                    model = alt.thumbnailUrl,
                                                    contentDescription = alt.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(RoundedCornerShape(10.dp)),
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = alt.title,
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontWeight = FontWeight.SemiBold
                                                        ),
                                                        color = SwaraTextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = buildString {
                                                            append(alt.artist)
                                                            if (alt.durationSeconds > 0L) {
                                                                append(" • ")
                                                                append(formatDurationSeconds(alt.durationSeconds))
                                                            }
                                                            append(" • ")
                                                            append(alt.sourceBadgeLabel)
                                                        },
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = SwaraTextSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.CheckCircle,
                                                        contentDescription = "Active",
                                                        tint = SwaraTextPrimary,
                                                        modifier = Modifier.size(18.dp),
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
            }

            // STATS FOR NERDS Card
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
                        text = "STATS FOR NERDS",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = SwaraMonoFont),
                        color = SwaraTextMuted,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showAudioFileInfo = !showAudioFileInfo }
                            .padding(vertical = 6.dp)
                            .testTag("view_audio_file_info_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = SwaraTextPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "View audio file info",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                color = SwaraTextPrimary,
                            )
                        }
                        Icon(
                            imageVector = if (showAudioFileInfo) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle audio file info",
                            tint = SwaraTextSecondary,
                        )
                    }

                    AnimatedVisibility(visible = showAudioFileInfo) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.28f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoKeyValueRow(
                                label = "Engine",
                                value = streamMetadata?.extractionSource
                                    ?: if (isWebPlayerActive) "YouTube Web Player" else engineMode.shortLabel,
                                mono = true,
                            )
                            InfoKeyValueRow(
                                label = "Player",
                                value = streamMetadata?.playerKind?.label
                                    ?: if (isWebPlayerActive) "Web Player" else "ExoPlayer",
                                mono = true,
                            )
                            InfoKeyValueRow(
                                label = "Source ID",
                                value = streamMetadata?.sourceId ?: track.videoId,
                                mono = true,
                            )
                            InfoKeyValueRow(
                                label = "Container",
                                value = streamMetadata?.containerFormat ?: "Resolving...",
                                mono = true,
                            )
                            InfoKeyValueRow(
                                label = "Actual Bitrate",
                                value = streamMetadata?.bitrate ?: "Resolving...",
                                mono = true,
                            )
                            InfoKeyValueRow(
                                label = "iTag",
                                value = streamMetadata?.itag?.toString() ?: "—",
                                mono = true,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Active Stream URL",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SwaraTextMuted,
                                )
                                Text(
                                    text = streamMetadata?.streamUrl ?: track.videoUrl,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = SwaraMonoFont),
                                    color = SwaraTextSecondary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Format & about Card
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Format & about",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = SwaraTextPrimary,
                        )
                    }

                    HorizontalDivider(color = SwaraGlassBorder)

                    InfoKeyValueRow(
                        label = "Format",
                        value = streamMetadata?.codec ?: "—",
                        mono = true,
                    )
                    InfoKeyValueRow(
                        label = "Sample rate",
                        value = streamMetadata?.sampleRate?.ifBlank { "—" } ?: "—",
                        mono = true,
                    )
                    if ((streamMetadata?.bitDepth ?: 0) > 0) {
                        InfoKeyValueRow(
                            label = "Bit depth",
                            value = "${streamMetadata?.bitDepth}-bit",
                            mono = true,
                        )
                    }
                    InfoKeyValueRow(
                        label = "Bitrate",
                        value = streamMetadata?.bitrate ?: "—",
                        mono = true,
                    )
                    InfoKeyValueRow(
                        label = "Channel type",
                        value = streamMetadata?.channelType ?: "Stereo",
                        mono = false,
                    )
                    if (musicBrainzInfo != null) {
                        HorizontalDivider(color = SwaraGlassBorder)
                        if (musicBrainzInfo.album.isNotBlank()) {
                            InfoKeyValueRow(
                                label = "Album (MusicBrainz)",
                                value = musicBrainzInfo.album,
                                mono = false,
                            )
                        }
                        if (musicBrainzInfo.releaseYear.isNotBlank()) {
                            InfoKeyValueRow(
                                label = "Tahun rilis",
                                value = musicBrainzInfo.releaseYear,
                                mono = true,
                            )
                        }
                        InfoKeyValueRow(
                            label = "MBID",
                            value = musicBrainzInfo.recordingId.take(13) + "…",
                            mono = true,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun InfoKeyValueRow(
    label: String,
    value: String,
    mono: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = SwaraTextSecondary,
        )
        Text(
            text = value,
            style = if (mono) {
                MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = SwaraMonoFont,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
            },
            color = SwaraTextPrimary,
        )
    }
}
