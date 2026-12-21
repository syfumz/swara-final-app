package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.firebase.getAppSigningSha1
import com.example.data.firebase.getAppVersionCode
import com.example.data.firebase.getAppVersionName
import com.example.data.firebase.isFirebaseConfigured
import com.example.data.firebase.onGoogleSignInClicked
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import com.example.model.AudioSourcePriority
import com.example.model.AudioSourcePriority
import com.example.model.LiquidGlassIntensity
import com.example.model.PlaybackEngineMode
import com.example.model.TrackProvider
import com.example.ui.components.GlassPillButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassPanel
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberLiquidGlassBackdropState
import kotlinx.coroutines.delay
import com.example.ui.theme.SwaraBackground
import com.example.ui.theme.SwaraGlassBorder
import com.example.ui.theme.SwaraGlassBorderBright
import com.example.ui.theme.SwaraGlassSurface
import com.example.ui.theme.SwaraMonoFont
import com.example.ui.theme.SwaraSheetBackground
import com.example.ui.theme.SwaraTextMuted
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTextSecondary
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSettingsSheet(
    isSignedIn: Boolean,
    userDisplayName: String?,
    userEmail: String?,
    userPhotoUrl: String?,
    swaraId: String?,
    isSyncingCloud: Boolean,
    isGoogleSignInLoading: Boolean,
    authError: String?,
    autoSkipUnavailable: Boolean,
    onGoogleSignInLoading: (Boolean) -> Unit,
    onAuthError: (String?) -> Unit,
    onGoogleSignedIn: (FirebaseUser) -> Unit,
    onSignOutGoogle: () -> Unit,
    onSwaraIdCopied: (String) -> Unit,
    onOpenInfoSheet: () -> Unit,
    onToggleAutoSkip: (Boolean) -> Unit,
    onResetProxyCooldowns: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
            Text(
                text = "Pengaturan",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = SwaraTextPrimary,
                modifier = Modifier.testTag("profile_sheet_pengaturan"),
            )

            // Firebase Cloud Sync Card (moved into Settings)
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorderBright,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.profile_sync_section_title),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = SwaraMonoFont),
                        color = SwaraTextMuted,
                    )

                    if (isSignedIn) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (!userPhotoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = userPhotoUrl,
                                    contentDescription = userDisplayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AccountCircle,
                                        contentDescription = null,
                                        tint = SwaraTextPrimary,
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = userDisplayName?.takeIf { it.isNotBlank() } ?: "Swara Listener",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = SwaraTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!userEmail.isNullOrBlank()) {
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SwaraTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isSyncingCloud) Icons.Rounded.CloudSync else Icons.Rounded.CloudDone,
                                        contentDescription = null,
                                        tint = if (isSyncingCloud) SwaraTextPrimary else Color(0xFF4ADE80),
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = stringResource(
                                            if (isSyncingCloud) R.string.account_syncing else R.string.account_synced
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SwaraTextSecondary,
                                    )
                                }
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("swara_member_id_card"),
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, SwaraGlassBorderBright),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.profile_member_id_label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SwaraTextMuted,
                                    )
                                    Text(
                                        text = swaraId ?: "Assigning…",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = SwaraMonoFont,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = SwaraTextPrimary,
                                        modifier = Modifier.testTag("swara_member_id_value"),
                                    )
                                }
                                if (!swaraId.isNullOrBlank()) {
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(swaraId))
                                            onSwaraIdCopied(swaraId)
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("copy_swara_id_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = stringResource(R.string.profile_copy_id),
                                            tint = SwaraTextPrimary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                } else {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(end = 12.dp)
                                            .size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = SwaraTextPrimary,
                                    )
                                }
                            }
                        }

                        GlassPillButton(
                            text = stringResource(R.string.account_sign_out_google),
                            onClick = onSignOutGoogle,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = null,
                                    tint = SwaraTextPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            modifier = Modifier.testTag("sign_out_google_button"),
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudOff,
                                    contentDescription = null,
                                    tint = SwaraTextPrimary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Mode lokal",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = SwaraTextPrimary,
                                )
                                Text(
                                    text = "Masuk Google (Firebase) untuk backup favorit, riwayat, & SWARA-ID. Terpisah dari sesi YouTube Web.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SwaraTextSecondary,
                                )
                            }
                        }

                        if (!authError.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = authError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SwaraTextPrimary,
                                    )
                                    GlassPillButton(
                                        text = "Lihat SHA-1 di Informasi",
                                        onClick = onOpenInfoSheet,
                                        modifier = Modifier.testTag("auth_error_open_info_button"),
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                if (!isGoogleSignInLoading) {
                                    scope.launch {
                                        onGoogleSignInClicked(
                                            context = context,
                                            onLoadingChange = onGoogleSignInLoading,
                                            onError = onAuthError,
                                            onSignedIn = onGoogleSignedIn,
                                        )
                                    }
                                }
                            },
                            enabled = !isGoogleSignInLoading,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SwaraTextPrimary,
                                contentColor = SwaraBackground,
                                disabledContainerColor = SwaraTextPrimary.copy(alpha = 0.65f),
                                disabledContentColor = SwaraBackground,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("google_sign_in_button"),
                        ) {
                            if (isGoogleSignInLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = SwaraBackground,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.size(10.dp))
                                Text(
                                    text = stringResource(R.string.auth_signing_in),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AccountCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.size(10.dp))
                                Text(
                                    text = stringResource(R.string.auth_sign_in_google),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                )
                            }
                        }
                    }
                }
            }

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorder,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                tint = SwaraTextPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Auto-skip lagu gagal",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = SwaraTextPrimary,
                            )
                            Text(
                                text = "Lanjut otomatis ke lagu berikutnya jika lagu tidak tersedia di semua sumber full-length.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SwaraTextSecondary,
                            )
                        }
                        Switch(
                            checked = autoSkipUnavailable,
                            onCheckedChange = onToggleAutoSkip,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = SwaraSheetBackground,
                                checkedTrackColor = SwaraTextPrimary,
                                uncheckedThumbColor = SwaraTextSecondary,
                                uncheckedTrackColor = Color.White.copy(alpha = 0.12f),
                            ),
                            modifier = Modifier.testTag("settings_auto_skip_switch"),
                        )
                    }

                    HorizontalDivider(color = SwaraGlassBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = SwaraTextPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Reset cooldown server",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = SwaraTextPrimary,
                            )
                            Text(
                                text = "Bersihkan jeda instance Piped / Invidious dan coba ulang dari awal.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SwaraTextSecondary,
                            )
                        }
                    }

                    GlassPillButton(
                        text = "Reset sekarang",
                        onClick = onResetProxyCooldowns,
                        modifier = Modifier.testTag("settings_reset_proxy_button"),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilePlaybackSheet(
    engineMode: PlaybackEngineMode,
    onSelectEngineMode: (PlaybackEngineMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Pemutaran",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = SwaraTextPrimary,
                modifier = Modifier.testTag("profile_sheet_pemutaran"),
            )
            Text(
                text = "Pilih mesin pemutar audio utama. Mode Auto akan otomatis berpindah ke sumber full-length lain jika jalur utama gagal.",
                style = MaterialTheme.typography.bodySmall,
                color = SwaraTextSecondary,
            )

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorder,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlaybackEngineMode.entries.forEach { mode ->
                        val selected = engineMode == mode
                        val shape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(shape)
                                .background(
                                    if (selected) Color.White.copy(alpha = 0.12f)
                                    else Color.White.copy(alpha = 0.04f)
                                )
                                .border(
                                    1.dp,
                                    if (selected) SwaraGlassBorderBright else Color.Transparent,
                                    shape,
                                )
                                .clickable { onSelectEngineMode(mode) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("profile_engine_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (selected) SwaraTextPrimary else SwaraTextMuted,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = mode.displayName,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (selected) SwaraTextPrimary else SwaraTextSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSourceSheet(
    audioSourcePriority: AudioSourcePriority = AudioSourcePriority.AUTO,
    customProxyUrl: String,
    customProxyError: String?,
    customMonochromeUrl: String = "",
    customMonochromeError: String? = null,
    onSelectAudioSourcePriority: (AudioSourcePriority) -> Unit = {},
    onSaveCustomProxyUrl: (String) -> Unit,
    onClearCustomProxyUrl: () -> Unit,
    onClearCustomProxyError: () -> Unit,
    onSaveCustomMonochromeUrl: (String) -> Unit = {},
    onClearCustomMonochromeUrl: () -> Unit = {},
    onClearCustomMonochromeError: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var serverDraft by rememberSaveable(customProxyUrl) { mutableStateOf(customProxyUrl) }
    var monoServerDraft by rememberSaveable(customMonochromeUrl) { mutableStateOf(customMonochromeUrl) }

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
            Text(
                text = "Source",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = SwaraTextPrimary,
                modifier = Modifier.testTag("profile_sheet_source"),
            )

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorder,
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
                            imageVector = Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Sumber musik full-length aktif",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = SwaraTextPrimary,
                        )
                    }

                    TrackProvider.entries.forEach { provider ->
                        val desc = when (provider) {
                            TrackProvider.MONOCHROME -> "Streaming audio via Monochrome / hifi-api HTTPS (FLAC/Hi-Res/AAC sesuai respons server)"
                            TrackProvider.YOUTUBE -> "Katalog utama via InnerTube / InnerTubeX / NewPipe / Piped"
                            TrackProvider.AUDIUS -> "Streaming penuh MP3 resmi & mendukung download offline"
                            TrackProvider.LOCAL -> "File audio di perangkat Anda melalui MediaStore"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF4ADE80)),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = provider.displayName,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = SwaraTextPrimary,
                                )
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SwaraTextSecondary,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, SwaraGlassBorder),
                            ) {
                                Text(
                                    text = "Full",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SwaraTextPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    Text(
                        text = "Semua provider preview 30 detik sudah dihapus. Login YouTube tersedia di bagian atas tab Profile maupun di Stream info lagu.",
                        style = MaterialTheme.typography.labelSmall,
                        color = SwaraTextMuted,
                    )
                }
            }

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorder,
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
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Server Piped / Invidious kustom",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = SwaraTextPrimary,
                        )
                    }
                    Text(
                        text = "Opsional. Gunakan URL server HTTPS Anda sendiri jika instance publik sedang sibuk.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SwaraTextSecondary,
                    )
                    OutlinedTextField(
                        value = serverDraft,
                        onValueChange = {
                            serverDraft = it
                            if (customProxyError != null) onClearCustomProxyError()
                        },
                        label = { Text("URL server HTTPS") },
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
                            .testTag("profile_custom_server_input"),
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
                            text = "Simpan",
                            onClick = { onSaveCustomProxyUrl(serverDraft) },
                            modifier = Modifier.testTag("profile_save_custom_server_button"),
                        )
                        if (customProxyUrl.isNotBlank() || serverDraft.isNotBlank()) {
                            GlassPillButton(
                                text = "Reset",
                                onClick = {
                                    serverDraft = ""
                                    onClearCustomProxyUrl()
                                },
                                modifier = Modifier.testTag("profile_reset_custom_server_button"),
                            )
                        }
                    }
                }
            }

            // Prioritas Sumber Audio
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorder,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Prioritas sumber audio",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = SwaraTextPrimary,
                    )
                    Text(
                        text = "Swara tetap hanya berpindah ke lagu yang cocok (judul, artis, & durasi).",
                        style = MaterialTheme.typography.bodySmall,
                        color = SwaraTextSecondary,
                    )
                    AudioSourcePriority.entries.forEach { option ->
                        val selected = option == audioSourcePriority
                        Surface(
                            onClick = { onSelectAudioSourcePriority(option) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) Color.White.copy(alpha = 0.6f) else SwaraGlassBorder,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("audio_priority_${option.name.lowercase()}"),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = option.displayName,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = SwaraTextPrimary,
                                )
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SwaraTextSecondary,
                                )
                            }
                        }
                    }
                }
            }

            // Custom Monochrome / HiFi API Server Card
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorder,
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
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Server Monochrome / HiFi API kustom",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = SwaraTextPrimary,
                        )
                    }
                    Text(
                        text = "Opsional. Masukkan URL instance Monochrome / hifi-api HTTPS publik Anda sendiri jika instance publik meminta verifikasi Cloudflare atau sedang sibuk.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SwaraTextSecondary,
                    )
                    OutlinedTextField(
                        value = monoServerDraft,
                        onValueChange = {
                            monoServerDraft = it
                            if (customMonochromeError != null) onClearCustomMonochromeError()
                        },
                        label = { Text("URL server Monochrome HTTPS") },
                        placeholder = { Text("https://api.monochrome.st") },
                        singleLine = true,
                        isError = customMonochromeError != null,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = SwaraGlassBorderBright,
                            focusedTextColor = SwaraTextPrimary,
                            unfocusedTextColor = SwaraTextPrimary,
                            cursorColor = Color.White,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_custom_monochrome_input"),
                    )
                    if (customMonochromeError != null) {
                        Text(
                            text = customMonochromeError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassPillButton(
                            text = "Simpan",
                            onClick = { onSaveCustomMonochromeUrl(monoServerDraft) },
                            modifier = Modifier.testTag("profile_save_custom_monochrome_button"),
                        )
                        if (customMonochromeUrl.isNotBlank() || monoServerDraft.isNotBlank()) {
                            GlassPillButton(
                                text = "Reset",
                                onClick = {
                                    monoServerDraft = ""
                                    onClearCustomMonochromeUrl()
                                },
                                modifier = Modifier.testTag("profile_reset_custom_monochrome_button"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileInfoSheet(
    onSha1Copied: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val versionName = remember(context) { getAppVersionName(context) }
    val versionCode = remember(context) { getAppVersionCode(context) }
    val packageName = remember(context) { context.packageName }
    val firebaseReady = remember(context) { isFirebaseConfigured(context) }
    val sha1 = remember(context) { getAppSigningSha1(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
            Text(
                text = "Informasi",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = SwaraTextPrimary,
                modifier = Modifier.testTag("profile_sheet_informasi"),
            )

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorder,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ProfileInfoRow(label = "Aplikasi", value = "Swara", mono = false)
                    ProfileInfoRow(label = "Versi", value = "$versionName ($versionCode)", mono = true)
                    ProfileInfoRow(label = "Package ID", value = packageName, mono = true)
                    ProfileInfoRow(
                        label = "Firebase",
                        value = if (firebaseReady) "Terhubung" else "Belum tersedia",
                        mono = false,
                        valueColor = if (firebaseReady) Color(0xFF4ADE80) else MaterialTheme.colorScheme.error,
                    )
                }
            }

            // SHA-1 Fingerprint Diagnostic Card (solves real-device Google Sign-In mismatch)
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorderBright,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "APK SHA-1 FINGERPRINT",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = SwaraMonoFont),
                                color = SwaraTextMuted,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = sha1 ?: "Tidak tersedia",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = SwaraMonoFont,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = SwaraTextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("info_sha1_value"),
                            )
                        }
                        if (!sha1.isNullOrBlank()) {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(sha1))
                                    onSha1Copied()
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("copy_sha1_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Salin SHA-1",
                                    tint = SwaraTextPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = "Jika login Google gagal setelah memilih akun di HP asli (build GitHub Actions), salin SHA-1 ini lalu tambahkan ke Firebase Console → Project Settings → Android App.",
                        style = MaterialTheme.typography.labelSmall,
                        color = SwaraTextSecondary,
                    )
                }
            }

            Text(
                text = "Mendengarkan musik berjalan tanpa login. Favorit & riwayat lokal otomatis disinkronkan setelah masuk dengan Google.",
                style = MaterialTheme.typography.labelSmall,
                color = SwaraTextMuted,
            )
        }
    }
}

@Composable
private fun ProfileInfoRow(
    label: String,
    value: String,
    mono: Boolean,
    valueColor: Color = SwaraTextPrimary,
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
                MaterialTheme.typography.bodySmall.copy(
                    fontFamily = SwaraMonoFont,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
            },
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileThemeSheet(
    glassIntensity: LiquidGlassIntensity,
    onSelectGlassIntensity: (LiquidGlassIntensity) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val previewBackdropState = rememberLiquidGlassBackdropState()
    LaunchedEffect(glassIntensity) {
        delay(60L)
        previewBackdropState.invalidate()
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
            Text(
                text = stringResource(R.string.profile_theme_sheet_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = SwaraTextPrimary,
                modifier = Modifier.testTag("profile_sheet_tema"),
            )
            Text(
                text = stringResource(R.string.profile_theme_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = SwaraTextSecondary,
            )

            // Live Liquid Glass Preview Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, SwaraGlassBorder, RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .liquidGlassBackdropSource(
                            state = previewBackdropState,
                            enabled = glassIntensity != LiquidGlassIntensity.LIGHT,
                        )
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF1E1B4B),
                                    Color(0xFF0F172A),
                                    Color(0xFF4C1D3D),
                                )
                            )
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .align(Alignment.TopStart)
                            .padding(start = 12.dp, top = 8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF38BDF8).copy(alpha = 0.55f))
                            .blur(18.dp),
                    )
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFB7185).copy(alpha = 0.52f))
                            .blur(20.dp),
                    )
                }

                LiquidGlassPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    shape = RoundedCornerShape(22.dp),
                    cornerRadius = 22.dp,
                    blurRadius = 24.dp,
                    tintColor = Color(0xFF121216).copy(alpha = 0.36f),
                    refractionHeight = 14.dp,
                    refractionAmount = 18.dp,
                    backdropState = previewBackdropState,
                    intensity = glassIntensity,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = SwaraTextPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Preview • ${glassIntensity.displayName}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = SwaraTextPrimary,
                                maxLines = 1,
                            )
                            Text(
                                text = when (glassIntensity) {
                                    LiquidGlassIntensity.LIGHT -> "Frosted cepat • Hemat GPU"
                                    LiquidGlassIntensity.BALANCED -> "Blur lembut • Seimbang"
                                    LiquidGlassIntensity.STRONG -> "Refraksi AGSL • Penuh"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = SwaraTextSecondary,
                                maxLines = 1,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = SwaraTextPrimary.copy(alpha = 0.9f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorder,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LiquidGlassIntensity.entries.forEach { mode ->
                        val selected = glassIntensity == mode
                        val shape = RoundedCornerShape(16.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(shape)
                                .background(
                                    if (selected) Color.White.copy(alpha = 0.13f)
                                    else Color.White.copy(alpha = 0.04f)
                                )
                                .border(
                                    1.dp,
                                    if (selected) SwaraGlassBorderBright else Color.Transparent,
                                    shape,
                                )
                                .clickable { onSelectGlassIntensity(mode) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("theme_option_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (selected) SwaraTextPrimary else SwaraTextMuted,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = mode.displayName,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        ),
                                        color = if (selected) SwaraTextPrimary else SwaraTextSecondary,
                                    )
                                    if (mode == LiquidGlassIntensity.BALANCED) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = Color.White.copy(alpha = 0.10f),
                                            border = BorderStroke(1.dp, SwaraGlassBorder),
                                        ) {
                                            Text(
                                                text = "Default",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SwaraTextPrimary,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SwaraTextSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
