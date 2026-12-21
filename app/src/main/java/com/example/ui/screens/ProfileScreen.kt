package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.firebase.getAppVersionName
import com.example.model.AudioSourcePriority
import com.example.model.AudioSourcePriority
import com.example.model.LiquidGlassIntensity
import com.example.model.PlaybackEngineMode
import com.example.model.TrackProvider
import com.example.ui.components.BindLiquidGlassScroll
import com.example.ui.components.GlassPillButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.SwaraBackground
import com.example.ui.theme.SwaraGlassBorder
import com.example.ui.theme.SwaraGlassBorderBright
import com.example.ui.theme.SwaraGlassSurface
import com.example.ui.theme.SwaraTextMuted
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTextSecondary
import com.example.ui.theme.SwaraYouTubeRed
import com.google.firebase.auth.FirebaseUser

private enum class ProfileSheetType {
    SETTINGS,
    THEME,
    PLAYBACK,
    SOURCE,
    INFO,
}

@Composable
fun ProfileScreen(
    isYouTubeSignedIn: Boolean,
    isSignedIn: Boolean,
    userDisplayName: String?,
    userEmail: String?,
    userPhotoUrl: String?,
    swaraId: String?,
    isSyncingCloud: Boolean,
    isGoogleSignInLoading: Boolean,
    authError: String?,
    engineMode: PlaybackEngineMode,
    audioSourcePriority: AudioSourcePriority = AudioSourcePriority.AUTO,
    glassIntensity: LiquidGlassIntensity,
    autoSkipUnavailable: Boolean,
    customProxyUrl: String,
    customProxyError: String?,
    customMonochromeUrl: String = "",
    customMonochromeError: String? = null,
    bottomInsetPadding: Int,
    onOpenYouTubeSignIn: () -> Unit,
    onSignOutYouTube: () -> Unit,
    onGoogleSignInLoading: (Boolean) -> Unit,
    onAuthError: (String?) -> Unit,
    onGoogleSignedIn: (FirebaseUser) -> Unit,
    onSignOutGoogle: () -> Unit,
    onSwaraIdCopied: (String) -> Unit,
    onSha1Copied: () -> Unit,
    onSelectEngineMode: (PlaybackEngineMode) -> Unit,
    onSelectAudioSourcePriority: (AudioSourcePriority) -> Unit = {},
    onSelectGlassIntensity: (LiquidGlassIntensity) -> Unit,
    onToggleAutoSkip: (Boolean) -> Unit,
    onResetProxyCooldowns: () -> Unit,
    onSaveCustomProxyUrl: (String) -> Unit,
    onClearCustomProxyUrl: () -> Unit,
    onClearCustomProxyError: () -> Unit,
    onSaveCustomMonochromeUrl: (String) -> Unit = {},
    onClearCustomMonochromeUrl: () -> Unit = {},
    onClearCustomMonochromeError: () -> Unit = {},
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val appVersion = remember(context) { getAppVersionName(context) }
    var activeSheet by remember { mutableStateOf<ProfileSheetType?>(null) }

    BindLiquidGlassScroll(listState)

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(SwaraBackground)
            .statusBarsPadding()
            .testTag("profile_screen"),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 16.dp,
            bottom = bottomInsetPadding.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Text(
                text = stringResource(R.string.nav_profile),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = SwaraTextPrimary,
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth(),
            )
        }

        // Primary Card: Login YouTube (direct WebView session for playback)
        item {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(26.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorderBright,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isYouTubeSignedIn) Color(0xFF4ADE80).copy(alpha = 0.16f)
                                    else SwaraYouTubeRed.copy(alpha = 0.90f)
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isYouTubeSignedIn) Icons.Rounded.VerifiedUser else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = if (isYouTubeSignedIn) Color(0xFF4ADE80) else Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.profile_yt_login_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = SwaraTextPrimary,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isYouTubeSignedIn) Color(0xFF4ADE80)
                                            else SwaraTextMuted
                                        ),
                                )
                                Text(
                                    text = if (isYouTubeSignedIn) {
                                        "Sesi YouTube terhubung"
                                    } else {
                                        "Belum terhubung"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isYouTubeSignedIn) Color(0xFF4ADE80) else SwaraTextSecondary,
                                )
                            }
                            Text(
                                text = if (isYouTubeSignedIn) {
                                    "Sesi aktif digunakan saat memutar musik dari YouTube."
                                } else {
                                    "Masuk sekali via browser resmi Google/YouTube untuk membantu mengurangi verifikasi bot."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = SwaraTextSecondary,
                            )
                        }
                    }

                    if (isYouTubeSignedIn) {
                        GlassPillButton(
                            text = stringResource(R.string.profile_yt_logout_action),
                            onClick = onSignOutYouTube,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = null,
                                    tint = SwaraTextPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            modifier = Modifier.testTag("profile_yt_logout_button"),
                        )
                    } else {
                        Button(
                            onClick = onOpenYouTubeSignIn,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SwaraTextPrimary,
                                contentColor = SwaraBackground,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("profile_yt_login_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = stringResource(R.string.profile_yt_login_action),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }
            }
        }

        // Clean Menu List Card (Pengaturan, Pemutaran, Source, Informasi)
        item {
            val settingsSubtitle = when {
                isSignedIn && !swaraId.isNullOrBlank() -> "Tersinkronisasi • $swaraId"
                isSignedIn -> "Tersinkronisasi ke Firebase"
                autoSkipUnavailable -> "Mode lokal • Auto-skip aktif"
                else -> "Mode lokal • Sinkronkan data"
            }

            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(24.dp),
                backgroundColor = SwaraGlassSurface,
                borderColor = SwaraGlassBorder,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ProfileMenuRow(
                        icon = Icons.Rounded.Settings,
                        title = stringResource(R.string.profile_menu_settings),
                        subtitle = settingsSubtitle,
                        onClick = { activeSheet = ProfileSheetType.SETTINGS },
                        testTag = "profile_menu_settings",
                    )
                    HorizontalDivider(
                        color = SwaraGlassBorder,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                    ProfileMenuRow(
                        icon = Icons.Rounded.Palette,
                        title = stringResource(R.string.profile_menu_theme),
                        subtitle = "Liquid Glass • ${glassIntensity.displayName}",
                        onClick = { activeSheet = ProfileSheetType.THEME },
                        testTag = "profile_menu_theme",
                    )
                    HorizontalDivider(
                        color = SwaraGlassBorder,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                    ProfileMenuRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = stringResource(R.string.profile_menu_playback),
                        subtitle = engineMode.displayName,
                        onClick = { activeSheet = ProfileSheetType.PLAYBACK },
                        testTag = "profile_menu_playback",
                    )
                    HorizontalDivider(
                        color = SwaraGlassBorder,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                    ProfileMenuRow(
                        icon = Icons.Rounded.LibraryMusic,
                        title = stringResource(R.string.profile_menu_source),
                        subtitle = if (customProxyUrl.isNotBlank() || customMonochromeUrl.isNotBlank()) {
                            "${audioSourcePriority.displayName} • Server kustom"
                        } else {
                            "${TrackProvider.entries.size} sumber aktif • ${audioSourcePriority.displayName}"
                        },
                        onClick = { activeSheet = ProfileSheetType.SOURCE },
                        testTag = "profile_menu_source",
                    )
                    HorizontalDivider(
                        color = SwaraGlassBorder,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                    ProfileMenuRow(
                        icon = Icons.Rounded.Info,
                        title = stringResource(R.string.profile_menu_info),
                        subtitle = "Versi $appVersion • SHA-1 & status Firebase",
                        onClick = { activeSheet = ProfileSheetType.INFO },
                        testTag = "profile_menu_info",
                    )
                }
            }
        }
    }

    when (activeSheet) {
        ProfileSheetType.SETTINGS -> ProfileSettingsSheet(
            isSignedIn = isSignedIn,
            userDisplayName = userDisplayName,
            userEmail = userEmail,
            userPhotoUrl = userPhotoUrl,
            swaraId = swaraId,
            isSyncingCloud = isSyncingCloud,
            isGoogleSignInLoading = isGoogleSignInLoading,
            authError = authError,
            autoSkipUnavailable = autoSkipUnavailable,
            onGoogleSignInLoading = onGoogleSignInLoading,
            onAuthError = onAuthError,
            onGoogleSignedIn = onGoogleSignedIn,
            onSignOutGoogle = onSignOutGoogle,
            onSwaraIdCopied = onSwaraIdCopied,
            onOpenInfoSheet = { activeSheet = ProfileSheetType.INFO },
            onToggleAutoSkip = onToggleAutoSkip,
            onResetProxyCooldowns = onResetProxyCooldowns,
            onDismiss = { activeSheet = null },
        )
        ProfileSheetType.THEME -> ProfileThemeSheet(
            glassIntensity = glassIntensity,
            onSelectGlassIntensity = onSelectGlassIntensity,
            onDismiss = { activeSheet = null },
        )
        ProfileSheetType.PLAYBACK -> ProfilePlaybackSheet(
            engineMode = engineMode,
            onSelectEngineMode = onSelectEngineMode,
            onDismiss = { activeSheet = null },
        )
        ProfileSheetType.SOURCE -> ProfileSourceSheet(
            audioSourcePriority = audioSourcePriority,
            customProxyUrl = customProxyUrl,
            customProxyError = customProxyError,
            customMonochromeUrl = customMonochromeUrl,
            customMonochromeError = customMonochromeError,
            onSelectAudioSourcePriority = onSelectAudioSourcePriority,
            onSaveCustomProxyUrl = onSaveCustomProxyUrl,
            onClearCustomProxyUrl = onClearCustomProxyUrl,
            onClearCustomProxyError = onClearCustomProxyError,
            onSaveCustomMonochromeUrl = onSaveCustomMonochromeUrl,
            onClearCustomMonochromeUrl = onClearCustomMonochromeUrl,
            onClearCustomMonochromeError = onClearCustomMonochromeError,
            onDismiss = { activeSheet = null },
        )
        ProfileSheetType.INFO -> ProfileInfoSheet(
            onSha1Copied = onSha1Copied,
            onDismiss = { activeSheet = null },
        )
        null -> Unit
    }
}

@Composable
private fun ProfileMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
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
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = SwaraTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = SwaraTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = SwaraTextMuted,
            modifier = Modifier.size(22.dp),
        )
    }
}
