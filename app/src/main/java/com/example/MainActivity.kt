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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.example.data.firebase.signOutWithCredentialClear
import com.example.model.ActivePlayerKind
import com.example.ui.components.EmbeddedYouTubeWebViewHost
import com.example.ui.components.FloatingMiniPlayerAndNav
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.YouTubeSignInDialog
import com.example.ui.components.liquidGlassBackdropSource
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.StreamInfoBottomSheet
import com.example.ui.theme.SwaraBackground
import com.example.ui.theme.SwaraGlassBorderBright
import com.example.ui.theme.SwaraSheetBackground
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTheme
import com.example.ui.viewmodel.PlayerViewModel
import com.example.ui.viewmodel.SwaraTab
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val activeUser = currentUser
    if (activeUser == null) {
        AuthScreen(
            onSignedIn = { user -> currentUser = user },
        )
    } else {
        key(activeUser.uid) {
            SwaraAuthenticatedApp(user = activeUser)
        }
    }
}

@Composable
private fun SwaraAuthenticatedApp(
    user: FirebaseUser,
) {
    val context = LocalContext.current
    val app = context.applicationContext as SwaraApplication
    val scope = rememberCoroutineScope()
    val displayName = user.displayName
        ?.takeIf { it.isNotBlank() }
        ?: user.email?.substringBefore("@")
        ?: "Swara Listener"
    val photoUrl = user.photoUrl?.toString()

    val viewModel: PlayerViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                PlayerViewModel(
                    app = app,
                    currentUserId = user.uid,
                    userDisplayName = displayName,
                    userPhotoUrl = photoUrl,
                )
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
    LaunchedEffect(
        uiState.activeTab,
        uiState.discoverTracks.size,
        uiState.searchResults.size,
        uiState.currentTrack?.videoUrl,
        likedTracks.size,
        recentlyPlayed.size,
    ) {
        delay(120L)
        backdropState.invalidate()
        delay(450L)
        backdropState.invalidate()
    }

    CompositionLocalProvider(LocalLiquidGlassBackdrop provides backdropState) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SwaraBackground),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidGlassBackdropSource(backdropState),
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
                            userName = displayName,
                            userEmail = user.email,
                            userPhotoUrl = photoUrl,
                            isYouTubeSignedIn = uiState.isYouTubeSignedIn,
                            isSyncingCloud = uiState.isSyncingCloud,
                            onOpenYouTubeSignIn = viewModel::openSignInDialog,
                            onSignOutYouTube = viewModel::signOutYouTube,
                            onSignOutGoogle = {
                                scope.launch {
                                    viewModel.prepareForSignOut()
                                    signOutWithCredentialClear(context)
                                }
                            },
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
                    onClose = viewModel::closeNowPlaying,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSeekTo = viewModel::seekTo,
                    onSkipPrevious = viewModel::skipPrevious,
                    onSkipNext = viewModel::skipNext,
                    onToggleLike = { viewModel.toggleLike(activeTrack) },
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
            )
        }

        // Single persistent Watch-Page WebView host (hidden background audio or expandable live modal)
        BackHandler(enabled = uiState.isWebPlayerSheetOpen) {
            viewModel.closeWebPlayerSheet()
        }
        EmbeddedYouTubeWebViewHost(
            controller = viewModel.embeddedController,
            isActive = uiState.activePlayerKind == ActivePlayerKind.WEB_EMBED,
            isExpanded = uiState.isWebPlayerSheetOpen,
            onCollapse = viewModel::closeWebPlayerSheet,
            modifier = Modifier.align(Alignment.TopStart),
        )

        // Optional YouTube Sign-In modal dialog
        if (uiState.isSignInDialogOpen) {
            YouTubeSignInDialog(
                sessionManager = viewModel.sessionManager,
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
            Snackbar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                shape = RoundedCornerShape(18.dp),
                containerColor = SwaraSheetBackground,
                contentColor = SwaraTextPrimary,
                action = {
                    Row {
                        if (uiState.activePlayerKind == ActivePlayerKind.WEB_EMBED) {
                            TextButton(onClick = viewModel::openWebPlayerSheet) {
                                Text("Show Player", color = Color.White)
                            }
                        } else if (uiState.currentTrack != null) {
                            TextButton(onClick = viewModel::retryWithWebEmbed) {
                                Text("Web Player", color = Color.White)
                            }
                        }
                        TextButton(onClick = viewModel::clearPlaybackError) {
                            Text("Dismiss", color = Color.White)
                        }
                    }
                },
            ) {
                Text(
                    text = playbackError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SwaraTextPrimary,
                )
            }
        } else if (syncError != null) {
            Snackbar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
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
