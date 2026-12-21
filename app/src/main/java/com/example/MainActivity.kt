package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.model.ActivePlayerKind
import com.example.model.LiquidGlassIntensity
import com.example.ui.components.EmbeddedYouTubeWebViewHost
import com.example.ui.components.FloatingMiniPlayerAndNav
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.LocalLiquidGlassIntensity
import com.example.ui.components.YouTubeSignInDialog
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.StreamInfoBottomSheet
import com.example.ui.theme.SwaraBackground
import com.example.ui.theme.SwaraGlassBorderBright
import com.example.ui.theme.SwaraSheetBackground
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTheme
import com.example.ui.viewmodel.PlayerViewModel
import com.example.ui.viewmodel.SwaraTab
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            SwaraTheme {
                SwaraRootApp()
            }
        }
    }
}

@Composable
fun SwaraRootApp() {
    val context = LocalContext.current
    val app = context.applicationContext as SwaraApplication

    val viewModel: PlayerViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                PlayerViewModel(app = app)
            }
        },
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val mostPlayed by viewModel.mostPlayed.collectAsStateWithLifecycle()
    val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
    val likedUrls by viewModel.likedVideoUrls.collectAsStateWithLifecycle()

    // Request notification permission on Android 13+ so Media3 background playback notification is visible
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val bottomContentPadding = if (uiState.currentTrack != null) 184 else 110
    val progressFraction = if (uiState.durationMs > 0L) {
        (uiState.currentPositionMs.toFloat() / uiState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val backdropState = rememberLiquidGlassBackdropState()
    val useLiveBackdrop = uiState.glassIntensity != LiquidGlassIntensity.LIGHT
    LaunchedEffect(
        useLiveBackdrop,
        uiState.activeTab,
        uiState.discoverTracks.size,
        uiState.searchResults.size,
        uiState.currentTrack?.videoUrl,
        likedTracks.size,
        recentlyPlayed.size,
    ) {
        if (!useLiveBackdrop) return@LaunchedEffect
        delay(120L)
        backdropState.invalidate()
        delay(450L)
        backdropState.invalidate()
    }

    CompositionLocalProvider(
        LocalLiquidGlassBackdrop provides backdropState,
        LocalLiquidGlassIntensity provides uiState.glassIntensity,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SwaraBackground),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidGlassBackdropSource(backdropState, enabled = useLiveBackdrop),
            ) {
                when (uiState.activeTab) {
                    SwaraTab.HOME -> {
                        HomeScreen(
                            searchQuery = uiState.searchQuery,
                            searchResults = uiState.searchResults,
                            isSearching = uiState.isSearching,
                            searchError = uiState.searchError,
                            discoverTracks = uiState.discoverTracks,
                            isDiscoverLoading = uiState.isDiscoverLoading,
                            discoverError = uiState.discoverError,
                            recentlyPlayed = recentlyPlayed,
                            mostPlayed = mostPlayed,
                            currentTrack = uiState.currentTrack,
                            likedUrls = likedUrls,
                            onSearchQueryChange = viewModel::onSearchQueryChanged,
                            onSearchSubmit = viewModel::submitSearch,
                            onRetryDiscovery = viewModel::loadInitialDiscovery,
                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                            onToggleLike = viewModel::toggleLike,
                            bottomInsetPadding = bottomContentPadding,
                        )
                    }
                    SwaraTab.SEARCH -> {
                        SearchScreen(
                            searchQuery = uiState.searchQuery,
                            searchResults = uiState.searchResults,
                            isSearching = uiState.isSearching,
                            searchError = uiState.searchError,
                            currentTrack = uiState.currentTrack,
                            likedUrls = likedUrls,
                            onSearchQueryChange = viewModel::onSearchQueryChanged,
                            onSearchSubmit = viewModel::submitSearch,
                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                            onToggleLike = viewModel::toggleLike,
                            bottomInsetPadding = bottomContentPadding,
                        )
                    }
                    SwaraTab.LIBRARY -> {
                        LibraryScreen(
                            likedTracks = likedTracks,
                            recentlyPlayed = recentlyPlayed,
                            currentTrack = uiState.currentTrack,
                            likedUrls = likedUrls,
                            onPlayTrack = { track, queue -> viewModel.playTrack(track, queue) },
                            onToggleLike = viewModel::toggleLike,
                            bottomInsetPadding = bottomContentPadding,
                        )
                    }
                    SwaraTab.PROFILE -> {
                        ProfileScreen(
                            isYouTubeSignedIn = uiState.isYouTubeSignedIn,
                            isSignedIn = uiState.signedInUserId != null,
                            userDisplayName = uiState.userDisplayName,
                            userEmail = uiState.userEmail,
                            userPhotoUrl = uiState.userPhotoUrl,
                            swaraId = uiState.swaraId,
                            isSyncingCloud = uiState.isSyncingCloud,
                            isGoogleSignInLoading = uiState.isGoogleSignInLoading,
                            authError = uiState.authError,
                            engineMode = uiState.engineMode,
                            glassIntensity = uiState.glassIntensity,
                            autoSkipUnavailable = uiState.autoSkipUnavailable,
                            customProxyUrl = uiState.customProxyUrl,
                            customProxyError = uiState.customProxyError,
                            bottomInsetPadding = bottomContentPadding,
                            onOpenYouTubeSignIn = viewModel::openSignInDialog,
                            onSignOutYouTube = viewModel::signOutYouTube,
                            onGoogleSignInLoading = viewModel::setGoogleSignInLoading,
                            onAuthError = viewModel::setAuthError,
                            onGoogleSignedIn = viewModel::onGoogleSignedIn,
                            onSignOutGoogle = { viewModel.signOutGoogle(context) },
                            onSwaraIdCopied = viewModel::onSwaraIdCopied,
                            onSha1Copied = { viewModel.onSwaraIdCopied("SHA-1") },
                            onSelectEngineMode = viewModel::selectEngineMode,
                            onSelectGlassIntensity = viewModel::setGlassIntensity,
                            onToggleAutoSkip = viewModel::setAutoSkipUnavailable,
                            onResetProxyCooldowns = viewModel::resetProxyCooldowns,
                            onSaveCustomProxyUrl = viewModel::saveCustomProxyUrl,
                            onClearCustomProxyUrl = viewModel::clearCustomProxyUrl,
                            onClearCustomProxyError = viewModel::clearCustomProxyError,
                        )
                    }
                }
            }

            // Floating Mini Player + Floating Liquid Glass Bottom Nav (refract sibling backdrop)
            FloatingMiniPlayerAndNav(
                currentTrack = uiState.currentTrack,
                streamMetadata = uiState.streamMetadata,
                isPlaying = uiState.isPlaying,
                isLoading = uiState.isExtractingStream || uiState.isBuffering,
                progressFraction = progressFraction,
                activeTab = uiState.activeTab,
                onSelectTab = viewModel::selectTab,
                onOpenNowPlaying = viewModel::openNowPlaying,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                modifier = Modifier.align(Alignment.BottomCenter),
            )

        // Full-Screen Now Playing Overlay
        AnimatedVisibility(
            visible = uiState.isNowPlayingOpen && uiState.currentTrack != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            val activeTrack = uiState.currentTrack
            if (activeTrack != null) {
                NowPlayingScreen(
                    track = activeTrack,
                    streamMetadata = uiState.streamMetadata,
                    isPlaying = uiState.isPlaying,
                    isBuffering = uiState.isBuffering,
                    isExtractingStream = uiState.isExtractingStream,
                    currentPositionMs = uiState.currentPositionMs,
                    durationMs = uiState.durationMs,
                    isLiked = likedUrls.contains(activeTrack.videoUrl),
                    lyricsState = uiState.lyricsState,
                    isLyricsSheetOpen = uiState.isLyricsSheetOpen,
                    mediaMode = uiState.mediaMode,
                    videoStreamInfo = uiState.videoStreamInfo,
                    isLoadingVideoStream = uiState.isLoadingVideoStream,
                    videoStreamError = uiState.videoStreamError,
                    nextTrack = uiState.nextTrack,
                    isShuffleEnabled = uiState.isShuffleEnabled,
                    repeatMode = uiState.repeatMode,
                    onClose = viewModel::closeNowPlaying,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSeekTo = viewModel::seekTo,
                    onSkipPrevious = viewModel::skipPrevious,
                    onSkipNext = viewModel::skipNext,
                    onToggleLike = { viewModel.toggleLike(activeTrack) },
                    onSelectMediaMode = viewModel::setMediaMode,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onOpenStreamInfo = viewModel::openStreamInfo,
                    onOpenLyricsSheet = viewModel::openLyricsSheet,
                    onCloseLyricsSheet = viewModel::closeLyricsSheet,
                )
            }
        }

        // Stream Info ModalBottomSheet
        val currentTrack = uiState.currentTrack
        if (uiState.isStreamInfoOpen && currentTrack != null) {
            StreamInfoBottomSheet(
                track = currentTrack,
                streamMetadata = uiState.streamMetadata,
                engineMode = uiState.engineMode,
                isYouTubeSignedIn = uiState.isYouTubeSignedIn,
                isWebPlayerActive = uiState.activePlayerKind == ActivePlayerKind.WEB_EMBED,
                alternativeSources = uiState.alternativeSources,
                isLoadingAlternatives = uiState.isLoadingAlternatives,
                alternativesError = uiState.alternativesError,
                onSelectEngineMode = viewModel::selectEngineMode,
                onOpenWebPlayer = {
                    viewModel.closeStreamInfo()
                    viewModel.openWebPlayerSheet()
                },
                onOpenSignIn = viewModel::openSignInDialog,
                onSignOut = viewModel::signOutYouTube,
                onDismiss = viewModel::closeStreamInfo,
                onRequestForceChange = viewModel::loadAlternativeSources,
                onSelectAlternativeSource = viewModel::switchToAlternativeSource,
                onRetryStream = viewModel::retryCurrentTrack,
                customProxyUrl = uiState.customProxyUrl,
                customProxyError = uiState.customProxyError,
                onSaveCustomProxyUrl = viewModel::saveCustomProxyUrl,
                onClearCustomProxyUrl = viewModel::clearCustomProxyUrl,
                onClearCustomProxyError = viewModel::clearCustomProxyError,
                openAlternativesSignal = uiState.openAlternativesSignal,
            )
        }

        // Single persistent Watch-Page WebView host (hidden background audio or expandable live modal)
        BackHandler(enabled = uiState.isWebPlayerSheetOpen) {
            viewModel.closeWebPlayerSheet()
        }
        val needsYouTubeConnect = !uiState.isYouTubeSignedIn && (
            uiState.webPlayerNeedsInteraction ||
                uiState.playbackError?.contains("bot", ignoreCase = true) == true ||
                uiState.playbackError?.contains("verification", ignoreCase = true) == true ||
                uiState.playbackError?.contains("LOGIN_REQUIRED", ignoreCase = true) == true
            )
        EmbeddedYouTubeWebViewHost(
            controller = viewModel.embeddedController,
            isActive = uiState.activePlayerKind == ActivePlayerKind.WEB_EMBED,
            isExpanded = uiState.isWebPlayerSheetOpen,
            showConnectYouTubeBanner = needsYouTubeConnect,
            onConnectYouTube = viewModel::openSignInDialog,
            onCollapse = viewModel::closeWebPlayerSheet,
            modifier = Modifier.align(Alignment.TopStart),
        )

        // Optional YouTube Sign-In modal dialog
        if (uiState.isSignInDialogOpen) {
            YouTubeSignInDialog(
                sessionManager = viewModel.sessionManager,
                firebaseEmail = uiState.userEmail,
                onEmailCopied = viewModel::onSwaraIdCopied,
                onSignedIn = viewModel::onYouTubeSignedIn,
                onDismiss = viewModel::closeSignInDialog,
            )
        }

        // Transient status pill (e.g., fallback engine switch notifications)
        val statusBanner = uiState.statusBanner
        AnimatedVisibility(
            visible = statusBanner != null && uiState.playbackError == null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp, start = 20.dp, end = 20.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = SwaraSheetBackground.copy(alpha = 0.94f),
                border = androidx.compose.foundation.BorderStroke(1.dp, SwaraGlassBorderBright),
            ) {
                Text(
                    text = statusBanner.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = SwaraTextPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }

        // Non-intrusive playback / cloud sync error banner with quick fallback actions
        val playbackError = uiState.playbackError
        val syncError = uiState.syncError
        if (playbackError != null) {
            val isBotCheckError = !uiState.isYouTubeSignedIn && (
                uiState.webPlayerNeedsInteraction ||
                    playbackError.contains("bot", ignoreCase = true) ||
                    playbackError.contains("verification", ignoreCase = true) ||
                    playbackError.contains("LOGIN_REQUIRED", ignoreCase = true)
                )
            Snackbar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 560.dp)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                shape = RoundedCornerShape(18.dp),
                containerColor = SwaraSheetBackground,
                contentColor = SwaraTextPrimary,
                actionOnNewLine = true,
                action = {
                    Row {
                        if (uiState.currentTrack != null) {
                            TextButton(onClick = viewModel::retryCurrentTrack) {
                                Text("Retry", color = Color.White)
                            }
                            TextButton(onClick = viewModel::openAlternativeSources) {
                                Text("Other source", color = Color.White)
                            }
                        }
                        if (isBotCheckError) {
                            TextButton(onClick = viewModel::openSignInDialog) {
                                Text("Connect", color = Color.White)
                            }
                        }
                        if (uiState.activePlayerKind == ActivePlayerKind.WEB_EMBED) {
                            TextButton(onClick = viewModel::openWebPlayerSheet) {
                                Text("Player", color = Color.White)
                            }
                        } else if (uiState.currentTrack != null && !isBotCheckError) {
                            TextButton(onClick = viewModel::retryWithWebEmbed) {
                                Text("Web", color = Color.White)
                            }
                        }
                        TextButton(onClick = viewModel::clearPlaybackError) {
                            Text("Dismiss", color = Color.White)
                        }
                    }
                },
            ) {
                Column {
                    Text(
                        text = if (isBotCheckError) {
                            "YouTube requested bot verification. Your Swara Google login is separate from YouTube Web cookies."
                        } else {
                            playbackError
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = SwaraTextPrimary,
                    )
                }
            }
        } else if (syncError != null) {
            Snackbar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 560.dp)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                shape = RoundedCornerShape(18.dp),
                containerColor = SwaraSheetBackground,
                contentColor = SwaraTextPrimary,
                action = {
                    TextButton(onClick = viewModel::clearSyncError) {
                        Text("Dismiss", color = Color.White)
                    }
                },
            ) {
                Text(
                    text = syncError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SwaraTextPrimary,
                )
            }
        }
        }
    }
}
