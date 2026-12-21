package com.example.ui.viewmodel

import android.content.ComponentName
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.SwaraApplication
import com.example.data.firebase.OperationType
import com.example.data.firebase.TrackActivityDoc
import com.example.data.firebase.handleFirestoreError
import com.example.data.local.DownloadStartResult
import com.example.model.ActivePlayerKind
import com.example.model.AudioSourcePriority
import com.example.model.DownloadStatus
import com.example.model.DownloadedTrack
import com.example.model.LibrarySection
import com.example.model.LiquidGlassIntensity
import com.example.model.MonochromeCloudflareChallenge
import com.example.model.MusicBrainzMetadata
import com.example.model.NowPlayingMediaMode
import com.example.model.PlaybackEngineMode
import com.example.model.RepeatModeState
import com.example.model.SearchSourceFilter
import com.example.model.StreamMetadata
import com.example.model.SwaraPlaylist
import com.example.model.SwaraTrack
import com.example.model.SyncedLyricsResult
import com.example.model.TrackProvider
import com.example.model.VideoStreamInfo
import com.example.model.computeNextTrackIndex
import com.example.service.StreamPlaybackHeaders
import com.example.service.SwaraPlaybackService
import com.example.ui.components.EmbeddedYouTubeController
import com.example.ui.components.EmbeddedYouTubeListener
import android.content.Context
import com.example.data.firebase.signOutWithCredentialClear
import com.google.common.util.concurrent.ListenableFuture
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class SwaraTab {
    HOME, SEARCH, LIBRARY, PROFILE
}

sealed interface LyricsUiState {
    data object Idle : LyricsUiState
    data object Loading : LyricsUiState
    data class Loaded(val result: SyncedLyricsResult) : LyricsUiState
    data object Unavailable : LyricsUiState
}

data class PlayerUiState(
    val activeTab: SwaraTab = SwaraTab.HOME,
    val currentTrack: SwaraTrack? = null,
    val streamMetadata: StreamMetadata? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isExtractingStream: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1f,
    val queue: List<SwaraTrack> = emptyList(),
    val currentIndex: Int = -1,
    val searchQuery: String = "",
    val searchSourceFilter: SearchSourceFilter = SearchSourceFilter.ALL,
    val searchResults: List<SwaraTrack> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val discoverTracks: List<SwaraTrack> = emptyList(),
    val isDiscoverLoading: Boolean = false,
    val discoverError: String? = null,
    val lyricsState: LyricsUiState = LyricsUiState.Idle,
    val isNowPlayingOpen: Boolean = false,
    val isStreamInfoOpen: Boolean = false,
    val isLyricsSheetOpen: Boolean = false,
    val alternativeSources: List<SwaraTrack> = emptyList(),
    val isLoadingAlternatives: Boolean = false,
    val alternativesError: String? = null,
    val engineMode: PlaybackEngineMode = PlaybackEngineMode.AUTO,
    val audioSourcePriority: AudioSourcePriority = AudioSourcePriority.AUTO,
    val customProxyUrl: String = "",
    val customProxyError: String? = null,
    val customMonochromeUrl: String = "",
    val customMonochromeError: String? = null,
    val cloudflareChallenge: MonochromeCloudflareChallenge? = null,
    val isRecheckingCloudflare: Boolean = false,
    val autoSkipUnavailable: Boolean = true,
    val glassIntensity: LiquidGlassIntensity = LiquidGlassIntensity.BALANCED,
    val openAlternativesSignal: Int = 0,
    val isYouTubeSignedIn: Boolean = false,
    val isSignInDialogOpen: Boolean = false,
    val isWebPlayerSheetOpen: Boolean = false,
    val webPlayerNeedsInteraction: Boolean = false,
    val activePlayerKind: ActivePlayerKind = ActivePlayerKind.EXOPLAYER,
    val statusBanner: String? = null,
    val playbackError: String? = null,
    val isSyncingCloud: Boolean = false,
    val syncError: String? = null,
    val signedInUserId: String? = null,
    val userDisplayName: String? = null,
    val userEmail: String? = null,
    val userPhotoUrl: String? = null,
    val swaraId: String? = null,
    val isGoogleSignInLoading: Boolean = false,
    val authError: String? = null,
    val mediaMode: NowPlayingMediaMode = NowPlayingMediaMode.AUDIO,
    val videoStreamInfo: VideoStreamInfo? = null,
    val isLoadingVideoStream: Boolean = false,
    val videoStreamError: String? = null,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeState = RepeatModeState.OFF,
    val playbackSpeed: Float = 1.0f,
    val librarySection: LibrarySection = LibrarySection.LIKED,
    val hasAudioPermission: Boolean = false,
    val localTracks: List<SwaraTrack> = emptyList(),
    val musicBrainzInfo: MusicBrainzMetadata? = null,
    val isQueueSheetOpen: Boolean = false,
    val isAudioSettingsOpen: Boolean = false,
    val isAmbientModeOpen: Boolean = false,
    val playlistPickerTrack: SwaraTrack? = null,
    val selectedPlaylistId: Long? = null,
) {
    val nextTrack: SwaraTrack?
        get() {
            if (queue.size <= 1) return null
            val idx = computeNextTrackIndex(
                queueSize = queue.size,
                currentIndex = currentIndex,
                isShuffleEnabled = false,
                repeatMode = if (repeatMode == RepeatModeState.OFF) RepeatModeState.ALL else repeatMode,
                isAutoAdvance = false,
            )
            return queue.getOrNull(idx)
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModel(
    private val app: SwaraApplication,
) : ViewModel() {

    val sessionManager = app.sessionManager
    private val monochromeRepository = app.monochromeRepository
    private val youtubeRepository = app.youtubeRepository
    private val lyricsRepository = app.lyricsRepository
    private val localRepository = app.localRepository
    private val downloadManager = app.downloadManager
    private val localMusicScanner = app.localMusicScanner
    private val musicBrainzClient = app.musicBrainzClient
    private val cloudRepository = app.cloudRepository
    private val auth: FirebaseAuth? = app.firebaseAuth

    val embeddedController = EmbeddedYouTubeController()

    private val _currentUserId = MutableStateFlow(auth?.currentUser?.uid)

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            engineMode = sessionManager.engineMode.value,
            audioSourcePriority = sessionManager.audioSourcePriority.value,
            customProxyUrl = sessionManager.customProxyUrl.value,
            customMonochromeUrl = sessionManager.customMonochromeUrl.value,
            autoSkipUnavailable = sessionManager.autoSkipUnavailable.value,
            glassIntensity = sessionManager.glassIntensity.value,
            isYouTubeSignedIn = sessionManager.isSignedIn.value,
            signedInUserId = auth?.currentUser?.uid,
            userDisplayName = resolveDisplayName(auth?.currentUser),
            userEmail = auth?.currentUser?.email,
            userPhotoUrl = auth?.currentUser?.photoUrl?.toString(),
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val cloudTracks: StateFlow<List<TrackActivityDoc>> = _currentUserId
        .flatMapLatest { uid ->
            val repo = cloudRepository
            if (uid == null || repo == null) {
                flowOf(emptyList())
            } else {
                repo
                    .observeTracks(uid)
                    .catch { err ->
                        val realError = unwrapFirestoreCancellation(err)
                        val msg = handleFirestoreError(realError, OperationType.LIST, "users/$uid/tracks")
                        _uiState.update { it.copy(syncError = msg) }
                        emit(emptyList())
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyPlayed: StateFlow<List<SwaraTrack>> = _currentUserId
        .flatMapLatest { uid ->
            if (uid == null) {
                localRepository.recentlyPlayed
            } else {
                cloudTracks.map { list ->
                    list.filter { it.lastPlayedAt > 0L }
                        .sortedByDescending { it.lastPlayedAt }
                        .take(20)
                        .map { it.toDomain() }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mostPlayed: StateFlow<List<SwaraTrack>> = _currentUserId
        .flatMapLatest { uid ->
            if (uid == null) {
                localRepository.mostPlayed
            } else {
                cloudTracks.map { list ->
                    list.filter { it.playCount > 0 }
                        .sortedWith(compareByDescending<TrackActivityDoc> { it.playCount }.thenByDescending { it.lastPlayedAt })
                        .take(20)
                        .map { it.toDomain() }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val likedTracks: StateFlow<List<SwaraTrack>> = _currentUserId
        .flatMapLatest { uid ->
            if (uid == null) {
                localRepository.likedTracks
            } else {
                cloudTracks.map { list ->
                    list.filter { it.liked }
                        .sortedByDescending { it.lastPlayedAt }
                        .map { it.toDomain() }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val likedVideoUrls: StateFlow<Set<String>> = _currentUserId
        .flatMapLatest { uid ->
            if (uid == null) {
                localRepository.likedVideoUrls
            } else {
                cloudTracks.map { list ->
                    list.filter { it.liked }.mapTo(mutableSetOf()) { it.videoUrl }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val playlists: StateFlow<List<SwaraPlaylist>> = localRepository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloads: StateFlow<List<DownloadedTrack>> = localRepository.downloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadedUrls: StateFlow<Set<String>> = downloads
        .map { list ->
            list.filter { it.status == DownloadStatus.COMPLETED }
                .mapTo(mutableSetOf()) { it.track.videoUrl }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var progressJob: Job? = null
    private var playJob: Job? = null
    private var videoJob: Job? = null
    private var bufferingWatchdogJob: Job? = null
    private var lyricsJob: Job? = null
    private var musicBrainzJob: Job? = null
    private var searchJob: Job? = null
    private var bannerJob: Job? = null
    private var profileJob: Job? = null
    private var cloudSyncJob: Job? = null
    private var lastHandledUid: String? = null
    private var lastLocalEngineChangeMs: Long = 0L
    private var attemptedDirectEngines = mutableSetOf<PlaybackEngineMode>()
    private var failedInnerTubeProfiles = mutableSetOf<String>()
    private var innerTubeRetryCount: Int = 0
    private var monochromeStreamRefreshedOnce: Boolean = false
    private var awaitingCloudflareReturn: Boolean = false
    private var consecutiveAutoSkips: Int = 0

    private val embeddedListener = object : EmbeddedYouTubeListener {
        override fun onStateChanged(isPlaying: Boolean, isBuffering: Boolean) {
            if (_uiState.value.activePlayerKind != ActivePlayerKind.WEB_EMBED) return
            if (isPlaying) {
                consecutiveAutoSkips = 0
            }
            _uiState.update {
                it.copy(
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    webPlayerNeedsInteraction = if (isPlaying) false else it.webPlayerNeedsInteraction,
                    playbackError = if (isPlaying) null else it.playbackError,
                )
            }
        }

        override fun onProgress(positionMs: Long, durationMs: Long) {
            if (_uiState.value.activePlayerKind != ActivePlayerKind.WEB_EMBED) return
            _uiState.update { state ->
                val fallbackDuration = (state.currentTrack?.durationSeconds ?: 0L) * 1000L
                val resolvedDuration = when {
                    durationMs > 0L -> durationMs
                    state.durationMs > 0L -> state.durationMs
                    else -> fallbackDuration
                }
                state.copy(
                    currentPositionMs = positionMs.coerceAtLeast(0L),
                    durationMs = resolvedDuration,
                )
            }
        }

        override fun onEnded() {
            if (_uiState.value.activePlayerKind != ActivePlayerKind.WEB_EMBED) return
            _uiState.update { it.copy(isPlaying = false, isBuffering = false) }
            handleTrackEnded()
        }

        override fun onNeedsInteraction(message: String) {
            if (_uiState.value.activePlayerKind != ActivePlayerKind.WEB_EMBED) return
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    webPlayerNeedsInteraction = true,
                    playbackError = message,
                )
            }
        }

        override fun onError(errorCode: Int, message: String) {
            if (_uiState.value.activePlayerKind != ActivePlayerKind.WEB_EMBED) return
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    webPlayerNeedsInteraction = true,
                    playbackError = message,
                )
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (_uiState.value.activePlayerKind != ActivePlayerKind.EXOPLAYER) return
            if (isPlaying) {
                consecutiveAutoSkips = 0
                cancelBufferingWatchdog()
            }
            _uiState.update {
                it.copy(
                    isPlaying = isPlaying,
                    playbackError = if (isPlaying) null else it.playbackError,
                    statusBanner = if (isPlaying && it.statusBanner?.startsWith("Mencoba ") == true) null else it.statusBanner,
                )
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (_uiState.value.activePlayerKind != ActivePlayerKind.EXOPLAYER) return
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _uiState.update { it.copy(isBuffering = true) }
                    startBufferingWatchdog()
                }
                Player.STATE_READY -> {
                    consecutiveAutoSkips = 0
                    cancelBufferingWatchdog()
                    val controllerDuration = mediaController?.duration?.takeIf { it > 0 } ?: 0L
                    _uiState.update { state ->
                        val fallbackDuration = (state.currentTrack?.durationSeconds ?: 0L) * 1000L
                        state.copy(
                            isBuffering = false,
                            durationMs = if (controllerDuration > 0L) controllerDuration else fallbackDuration,
                        )
                    }
                }
                Player.STATE_ENDED -> {
                    cancelBufferingWatchdog()
                    _uiState.update { it.copy(isBuffering = false, isPlaying = false) }
                    handleTrackEnded()
                }
                Player.STATE_IDLE -> {
                    cancelBufferingWatchdog()
                    _uiState.update { it.copy(isBuffering = false) }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            cancelBufferingWatchdog()
            val state = _uiState.value
            if (state.activePlayerKind != ActivePlayerKind.EXOPLAYER) return

            val currentTrack = state.currentTrack
            val currentSource = state.streamMetadata?.extractionSource.orEmpty()
            val isMonochromePlayback = currentSource.contains("Monochrome", ignoreCase = true)

            if (isMonochromePlayback && currentTrack != null && !monochromeStreamRefreshedOnce) {
                monochromeStreamRefreshedOnce = true
                showTransientBanner("URL stream Monochrome kedaluwarsa • mengambil ulang…", durationMs = 4_500L)
                _uiState.update { it.copy(isExtractingStream = true, isBuffering = true, playbackError = null) }
                extractAndPlay(
                    track = if (state.streamMetadata?.videoUrl?.contains("monochrome.") == true) {
                        currentTrack.copy(videoUrl = state.streamMetadata.videoUrl)
                    } else {
                        currentTrack
                    },
                    mode = state.engineMode,
                    skipEngines = emptySet(),
                    bypassPriorityRouting = true,
                )
                return
            }

            val failedEngine = resolveEngineFromSource(currentSource)

            if (state.engineMode == PlaybackEngineMode.AUTO && currentTrack != null && failedEngine != null) {
                handleDirectStreamFailure(
                    track = currentTrack,
                    failedEngine = failedEngine,
                    failedSource = currentSource,
                    isStall = false,
                )
                return
            }

            if (tryAutoSkipUnavailable(summarizePlaybackError(error))) {
                return
            }

            _uiState.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    playbackError = summarizePlaybackError(error),
                )
            }
        }
    }

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        handleAuthStateChanged(firebaseAuth.currentUser)
    }

    init {
        embeddedController.listener = embeddedListener
        observeSessionState()
        auth?.addAuthStateListener(authStateListener)
        handleAuthStateChanged(auth?.currentUser)
        connectToMediaService()
        loadInitialDiscovery()
    }

    private fun resolveDisplayName(user: FirebaseUser?): String? {
        if (user == null) return null
        return user.displayName
            ?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "Swara Listener"
    }

    private fun handleAuthStateChanged(user: FirebaseUser?) {
        val newUid = user?.uid
        _currentUserId.value = newUid

        if (user == null || newUid == null) {
            profileJob?.cancel()
            cloudSyncJob?.cancel()
            lastHandledUid = null
            _uiState.update {
                it.copy(
                    signedInUserId = null,
                    userDisplayName = null,
                    userEmail = null,
                    userPhotoUrl = null,
                    swaraId = null,
                    isSyncingCloud = false,
                    syncError = null,
                )
            }
            return
        }

        val displayName = resolveDisplayName(user) ?: "Swara Listener"
        val photoUrl = user.photoUrl?.toString()
        _uiState.update {
            it.copy(
                signedInUserId = newUid,
                userDisplayName = displayName,
                userEmail = user.email,
                userPhotoUrl = photoUrl,
                authError = null,
            )
        }

        if (lastHandledUid != newUid) {
            lastHandledUid = newUid
            observeCloudProfile(newUid)
            bootstrapProfileAndMigrate(newUid, displayName, photoUrl)
        }
    }

    private fun unwrapFirestoreCancellation(err: Throwable): Throwable {
        if (err is CancellationException) {
            val cause = err.cause
            if (cause is FirebaseFirestoreException) {
                return cause
            }
            throw err
        }
        return err
    }

    private fun observeCloudProfile(userId: String) {
        val repo = cloudRepository ?: return
        profileJob?.cancel()
        profileJob = viewModelScope.launch {
            repo.observeProfile(userId)
                .catch { err ->
                    val realError = unwrapFirestoreCancellation(err)
                    val msg = handleFirestoreError(realError, OperationType.GET, "users/$userId")
                    _uiState.update { it.copy(syncError = msg) }
                }
                .collect { profile ->
                    if (profile == null) return@collect
                    _uiState.update {
                        it.copy(
                            syncError = null,
                            swaraId = profile.swaraId?.takeIf { id -> id.isNotBlank() } ?: it.swaraId,
                        )
                    }
                    val remoteMode = profile.resolveEngineMode()
                    val recentlyChangedLocally = (System.currentTimeMillis() - lastLocalEngineChangeMs) < 2500L
                    if (!recentlyChangedLocally && remoteMode != sessionManager.engineMode.value) {
                        sessionManager.setEngineMode(remoteMode)
                    }
                }
        }
    }

    private fun bootstrapProfileAndMigrate(
        userId: String,
        displayName: String,
        photoUrl: String?,
    ) {
        val repo = cloudRepository ?: return
        cloudSyncJob?.cancel()
        cloudSyncJob = viewModelScope.launch {
            _uiState.update { it.copy(isSyncingCloud = true, syncError = null) }
            val profileResult = repo.ensureUserProfile(
                userId = userId,
                displayName = displayName,
                photoUrl = photoUrl,
                defaultEngineMode = sessionManager.engineMode.value,
            )
            profileResult
                .onSuccess { profile ->
                    if (!profile?.swaraId.isNullOrBlank()) {
                        _uiState.update { it.copy(swaraId = profile?.swaraId) }
                    }
                    if (profile != null && !profile.localDataMigrated) {
                        val localTracks = localRepository.getAllTracksSnapshot()
                        repo.mergeLocalTracks(userId, localTracks)
                            .onSuccess { mergedCount ->
                                repo.markLocalMigrated(userId)
                                val idNote = profile.swaraId?.let { " • ID: $it" }.orEmpty()
                                if (mergedCount > 0) {
                                    showTransientBanner("Synced $mergedCount local tracks$idNote")
                                } else if (idNote.isNotBlank()) {
                                    showTransientBanner("Signed in$idNote")
                                }
                            }
                            .onFailure { err ->
                                _uiState.update { it.copy(syncError = err.message) }
                            }
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(syncError = err.message) }
                }
            _uiState.update { it.copy(isSyncingCloud = false) }
        }
    }

    private fun observeSessionState() {
        viewModelScope.launch {
            sessionManager.engineMode.collect { mode ->
                _uiState.update { it.copy(engineMode = mode) }
            }
        }
        viewModelScope.launch {
            sessionManager.isSignedIn.collect { signedIn ->
                _uiState.update { it.copy(isYouTubeSignedIn = signedIn) }
            }
        }
        viewModelScope.launch {
            sessionManager.customProxyUrl.collect { url ->
                _uiState.update { it.copy(customProxyUrl = url) }
            }
        }
        viewModelScope.launch {
            sessionManager.autoSkipUnavailable.collect { enabled ->
                _uiState.update { it.copy(autoSkipUnavailable = enabled) }
            }
        }
        viewModelScope.launch {
            sessionManager.audioSourcePriority.collect { priority ->
                _uiState.update { it.copy(audioSourcePriority = priority) }
            }
        }
        viewModelScope.launch {
            sessionManager.customMonochromeUrl.collect { url ->
                _uiState.update { it.copy(customMonochromeUrl = url) }
            }
        }
        viewModelScope.launch {
            monochromeRepository.cloudflareChallenge.collect { challenge ->
                _uiState.update { it.copy(cloudflareChallenge = challenge) }
            }
        }
    }

    private fun connectToMediaService() {
        val sessionToken = SessionToken(app, ComponentName(app, SwaraPlaybackService::class.java))
        val future = MediaController.Builder(app, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { controller ->
                    mediaController = controller
                    controller.volume = _uiState.value.volume.coerceIn(0f, 1f)
                    controller.setPlaybackSpeed(_uiState.value.playbackSpeed)
                    controller.addListener(playerListener)
                    if (_uiState.value.activePlayerKind == ActivePlayerKind.EXOPLAYER) {
                        _uiState.update {
                            it.copy(
                                isPlaying = controller.isPlaying,
                                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                                currentPositionMs = controller.currentPosition.coerceAtLeast(0L),
                                durationMs = controller.duration.takeIf { d -> d > 0L } ?: it.durationMs,
                            )
                        }
                    }
                    startProgressPolling()
                }
            },
            ContextCompat.getMainExecutor(app),
        )
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (isActive) {
                val state = _uiState.value
                if (state.activePlayerKind == ActivePlayerKind.EXOPLAYER) {
                    val controller = mediaController
                    if (controller != null && state.currentTrack != null) {
                        val pos = controller.currentPosition.coerceAtLeast(0L)
                        val dur = controller.duration.takeIf { d -> d > 0L }
                            ?: (state.currentTrack.durationSeconds * 1000L)
                        _uiState.update {
                            it.copy(
                                currentPositionMs = pos,
                                durationMs = dur,
                                isPlaying = controller.isPlaying,
                            )
                        }
                    }
                }
                delay(250L)
            }
        }
    }

    private fun showTransientBanner(message: String, durationMs: Long = 3500L) {
        bannerJob?.cancel()
        _uiState.update { it.copy(statusBanner = message) }
        bannerJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { if (it.statusBanner == message) it.copy(statusBanner = null) else it }
        }
    }

    private fun resolveEngineFromSource(extractionSource: String): PlaybackEngineMode? {
        return when {
            extractionSource.contains("InnerTubeX", ignoreCase = true) -> PlaybackEngineMode.INNERTUBEX
            extractionSource.contains("InnerTube", ignoreCase = true) -> PlaybackEngineMode.INNERTUBE
            extractionSource.contains("NewPipe", ignoreCase = true) -> PlaybackEngineMode.NEWPIPE
            extractionSource.contains("Piped", ignoreCase = true) ||
                extractionSource.contains("Invidious", ignoreCase = true) -> PlaybackEngineMode.PIPED_INVIDIOUS
            else -> null
        }
    }

    private fun summarizePlaybackError(error: PlaybackException): String {
        val raw = error.localizedMessage.orEmpty()
        return when {
            raw.contains("403", ignoreCase = true) ->
                "Stream blocked (HTTP 403). Try switching engine in Stream info."
            raw.contains("404", ignoreCase = true) ->
                "Audio stream expired or unavailable. Try another engine or source."
            else -> raw.ifBlank { "Unable to play this audio stream. Try Web Player fallback." }
        }
    }

    fun loadInitialDiscovery() {
        if (_uiState.value.isDiscoverLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDiscoverLoading = true, discoverError = null) }
            youtubeRepository.searchAllProviders("indie pop")
                .onSuccess { tracks ->
                    _uiState.update {
                        it.copy(
                            discoverTracks = tracks,
                            isDiscoverLoading = false,
                            discoverError = null,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isDiscoverLoading = false,
                            discoverError = err.localizedMessage ?: "Failed to load tracks",
                        )
                    }
                }
        }
    }

    fun selectTab(tab: SwaraTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query, searchError = null) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(450L)
            executeSearch(query)
        }
    }

    fun selectSearchSourceFilter(filter: SearchSourceFilter) {
        _uiState.update { it.copy(searchSourceFilter = filter, searchError = null) }
        val query = _uiState.value.searchQuery
        if (query.isNotBlank()) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                executeSearch(query)
            }
        }
    }

    fun submitSearch(query: String = _uiState.value.searchQuery) {
        searchJob?.cancel()
        if (query.isBlank()) return
        viewModelScope.launch {
            executeSearch(query)
        }
    }

    private suspend fun executeSearch(query: String) {
        val filter = _uiState.value.searchSourceFilter
        _uiState.update { it.copy(isSearching = true, searchError = null) }
        youtubeRepository.searchByFilter(
            query = query,
            filter = filter,
            localTracks = _uiState.value.localTracks,
        )
            .onSuccess { results ->
                val emptyNote = if (results.isEmpty() && filter == SearchSourceFilter.MONOCHROME) {
                    "Tidak ada hasil dari Monochrome. Coba kata kunci lain atau sumber berbeda."
                } else {
                    null
                }
                _uiState.update {
                    it.copy(
                        searchResults = results,
                        isSearching = false,
                        searchError = emptyNote,
                    )
                }
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(
                        searchResults = emptyList(),
                        isSearching = false,
                        searchError = err.localizedMessage ?: "Pencarian gagal. Periksa koneksi internet Anda.",
                    )
                }
            }
    }

    fun playTrack(
        track: SwaraTrack,
        queueContext: List<SwaraTrack>? = null,
        openFullScreen: Boolean = false,
        overrideMode: PlaybackEngineMode? = null,
    ) {
        playTrackInternal(
            track = track,
            queueContext = queueContext,
            openFullScreen = openFullScreen,
            overrideMode = overrideMode,
            isAutoSkip = false,
        )
    }

    private fun playTrackInternal(
        track: SwaraTrack,
        queueContext: List<SwaraTrack>? = null,
        openFullScreen: Boolean = false,
        overrideMode: PlaybackEngineMode? = null,
        isAutoSkip: Boolean = false,
    ) {
        if (!isAutoSkip) {
            consecutiveAutoSkips = 0
        }
        val activeQueue = when {
            !queueContext.isNullOrEmpty() -> queueContext
            _uiState.value.queue.any { it.videoUrl == track.videoUrl } -> _uiState.value.queue
            else -> listOf(track)
        }
        val index = activeQueue.indexOfFirst { it.videoUrl == track.videoUrl }.coerceAtLeast(0)
        val modeToUse = overrideMode ?: _uiState.value.engineMode
        attemptedDirectEngines.clear()
        failedInnerTubeProfiles.clear()
        innerTubeRetryCount = 0
        monochromeStreamRefreshedOnce = false
        videoJob?.cancel()
        cancelBufferingWatchdog()
        val keepVideoMode = _uiState.value.mediaMode == NowPlayingMediaMode.VIDEO &&
            track.provider == TrackProvider.YOUTUBE

        _uiState.update {
            it.copy(
                currentTrack = track,
                queue = activeQueue,
                currentIndex = index,
                isExtractingStream = true,
                isBuffering = true,
                currentPositionMs = 0L,
                durationMs = track.durationSeconds * 1000L,
                streamMetadata = null,
                playbackError = null,
                alternativeSources = emptyList(),
                isNowPlayingOpen = openFullScreen || it.isNowPlayingOpen,
                mediaMode = if (keepVideoMode) NowPlayingMediaMode.VIDEO else NowPlayingMediaMode.AUDIO,
                videoStreamInfo = null,
                isLoadingVideoStream = false,
                videoStreamError = null,
            )
        }

        viewModelScope.launch {
            localRepository.recordPlay(track)
            val uid = _currentUserId.value
            val repo = cloudRepository
            if (uid != null && repo != null && track.provider != TrackProvider.LOCAL) {
                repo.recordPlay(uid, track)
                    .onFailure { err ->
                        _uiState.update { it.copy(syncError = err.message) }
                    }
            }
        }

        _uiState.update { it.copy(musicBrainzInfo = null) }
        fetchLyricsForTrack(track)
        enrichWithMusicBrainz(track)
        extractAndPlay(track, modeToUse, emptySet())
        if (keepVideoMode) {
            fetchVideoOverlayForTrack(track)
        }
    }

    private fun handleDirectStreamFailure(
        track: SwaraTrack,
        failedEngine: PlaybackEngineMode,
        failedSource: String,
        isStall: Boolean,
    ) {
        if (failedEngine == PlaybackEngineMode.INNERTUBE && innerTubeRetryCount < MAX_INNERTUBE_PROFILE_RETRIES) {
            val failedProfile = failedSource.substringAfter("•", "").trim()
            if (failedProfile.isNotEmpty()) {
                failedInnerTubeProfiles.add(failedProfile)
            }
            innerTubeRetryCount++
            val label = if (isStall) {
                "Stream lambat • mencoba profil InnerTube lain…"
            } else {
                "Mencoba profil InnerTube / M4A lain…"
            }
            showTransientBanner(label, durationMs = 5_000L)
            retryExtractionWithAutoFallback(track, preferM4a = true)
            return
        }

        attemptedDirectEngines.add(failedEngine)
        showTransientBanner(
            if (isStall) "Stream lambat • beralih ke engine cadangan…"
            else "Beralih ke engine cadangan…",
            durationMs = 5_000L,
        )
        retryExtractionWithAutoFallback(track, preferM4a = false)
    }

    private fun retryExtractionWithAutoFallback(
        track: SwaraTrack,
        preferM4a: Boolean = false,
    ) {
        val skipSnapshot = attemptedDirectEngines.toSet()
        _uiState.update {
            it.copy(
                isExtractingStream = true,
                isBuffering = true,
                playbackError = null,
            )
        }
        extractAndPlay(
            track = track,
            mode = PlaybackEngineMode.AUTO,
            skipEngines = skipSnapshot,
            excludeInnerTubeProfiles = failedInnerTubeProfiles.toSet(),
            preferM4a = preferM4a,
        )
    }

    private fun extractAndPlay(
        track: SwaraTrack,
        mode: PlaybackEngineMode,
        skipEngines: Set<PlaybackEngineMode>,
        excludeInnerTubeProfiles: Set<String> = emptySet(),
        preferM4a: Boolean = false,
        bypassPriorityRouting: Boolean = false,
    ) {
        playJob?.cancel()
        playJob = viewModelScope.launch {
            // 1) Instant offline playback for downloaded open-source tracks
            val offlineFile = downloadManager.getLocalFileIfReady(track.videoUrl)
            if (offlineFile != null) {
                val offlineMeta = StreamMetadata(
                    streamUrl = Uri.fromFile(offlineFile).toString(),
                    codec = ".MP3",
                    badgeCodec = "OFFLINE",
                    sampleRate = "44.1 kHz",
                    badgeSampleRate = "Offline",
                    bitrate = "Lokal",
                    bitrateKbps = 0,
                    channelType = "Stereo",
                    containerFormat = "File Offline (${offlineFile.name})",
                    sourceId = track.videoId,
                    videoUrl = track.videoUrl,
                    itag = 0,
                    extractionSource = "Offline • Tersimpan",
                    playerKind = ActivePlayerKind.EXOPLAYER,
                    sourceLabel = "LOCAL",
                )
                _uiState.update {
                    it.copy(
                        streamMetadata = offlineMeta,
                        isExtractingStream = false,
                    )
                }
                startStreamPlayback(track, offlineMeta)
                return@launch
            }

            // 2) Direct local MediaStore playback (content:// or file://)
            if (track.provider == TrackProvider.LOCAL) {
                val localMeta = StreamMetadata(
                    streamUrl = track.directStreamUrl ?: track.videoUrl,
                    codec = "Audio",
                    badgeCodec = "LOCAL",
                    sampleRate = "",
                    badgeSampleRate = "Perangkat",
                    bitrate = "File lokal",
                    bitrateKbps = 0,
                    channelType = "Stereo",
                    containerFormat = "MediaStore Audio",
                    sourceId = track.videoId,
                    videoUrl = track.videoUrl,
                    itag = 0,
                    extractionSource = "Musik Lokal",
                    playerKind = ActivePlayerKind.EXOPLAYER,
                    sourceLabel = "LOCAL",
                )
                _uiState.update {
                    it.copy(
                        streamMetadata = localMeta,
                        isExtractingStream = false,
                    )
                }
                startStreamPlayback(track, localMeta)
                return@launch
            }

            val priority = _uiState.value.audioSourcePriority

            // 3) Respect AudioSourcePriority without silently swapping to a different song
            if (!bypassPriorityRouting && skipEngines.isEmpty() && mode == PlaybackEngineMode.AUTO) {
                when (priority) {
                    AudioSourcePriority.LOCAL -> {
                        val localMatch = com.example.data.network.OpenMusicProvidersClient.pickBestFallbackMatch(
                            targetTitle = track.title,
                            targetArtist = track.artist,
                            targetDurationSeconds = track.durationSeconds,
                            fullCandidates = _uiState.value.localTracks,
                        )
                        if (localMatch != null) {
                            val localMeta = StreamMetadata(
                                streamUrl = localMatch.directStreamUrl ?: localMatch.videoUrl,
                                codec = "Audio",
                                badgeCodec = "LOCAL",
                                sampleRate = "",
                                badgeSampleRate = "Perangkat",
                                bitrate = "File lokal",
                                bitrateKbps = 0,
                                channelType = "Stereo",
                                containerFormat = "MediaStore Audio",
                                sourceId = localMatch.videoId,
                                videoUrl = localMatch.videoUrl,
                                itag = 0,
                                extractionSource = "Musik Lokal",
                                playerKind = ActivePlayerKind.EXOPLAYER,
                                sourceLabel = "LOCAL",
                            )
                            showTransientBanner("Memutar file lokal yang cocok", durationMs = 3_500L)
                            _uiState.update { it.copy(streamMetadata = localMeta, isExtractingStream = false) }
                            startStreamPlayback(track, localMeta)
                            return@launch
                        }
                    }
                    AudioSourcePriority.MONOCHROME -> {
                        if (track.provider != TrackProvider.MONOCHROME) {
                            showTransientBanner("Mencari versi cocok di Monochrome…", durationMs = 5_000L)
                            val monoMatch = youtubeRepository.findAndResolveMonochromeMatch(track)
                            if (monoMatch.isSuccess) {
                                val (matchedTrack, monoMeta) = monoMatch.getOrThrow()
                                showTransientBanner("Diputar melalui Monochrome", durationMs = 3_500L)
                                _uiState.update {
                                    it.copy(
                                        streamMetadata = monoMeta,
                                        durationMs = if (matchedTrack.durationSeconds > 0L) matchedTrack.durationSeconds * 1000L else it.durationMs,
                                        isExtractingStream = false,
                                    )
                                }
                                startStreamPlayback(track, monoMeta)
                                return@launch
                            } else {
                                showTransientBanner("Monochrome tidak cocok/tersedia • memakai ${track.provider.displayName}", durationMs = 4_000L)
                            }
                        }
                    }
                    AudioSourcePriority.YOUTUBE -> {
                        if (track.provider != TrackProvider.YOUTUBE) {
                            val ytMatch = youtubeRepository.findAndResolveYouTubeMatch(
                                track = track,
                                mode = mode,
                                onStatus = { statusText ->
                                    if (_uiState.value.currentTrack?.videoUrl == track.videoUrl && _uiState.value.isExtractingStream) {
                                        showTransientBanner(statusText, durationMs = 5_500L)
                                    }
                                },
                            )
                            if (ytMatch.isSuccess) {
                                val (_, ytMeta) = ytMatch.getOrThrow()
                                showTransientBanner("Diputar melalui YouTube Music", durationMs = 3_500L)
                                _uiState.update { it.copy(streamMetadata = ytMeta, isExtractingStream = false) }
                                startStreamPlayback(track, ytMeta)
                                return@launch
                            }
                        }
                    }
                    AudioSourcePriority.AUTO -> Unit
                }
            }

            val result = youtubeRepository.extractStreamForTrack(
                track = track,
                mode = mode,
                skipEngines = skipEngines,
                excludeInnerTubeProfiles = excludeInnerTubeProfiles,
                preferM4a = preferM4a,
                onStatus = { statusText ->
                    if (_uiState.value.currentTrack?.videoUrl == track.videoUrl && _uiState.value.isExtractingStream) {
                        showTransientBanner(statusText, durationMs = 6_000L)
                    }
                },
            )

            // Fallback from a failed Monochrome track to a strict YouTube/Audius match in AUTO mode
            if (track.provider == TrackProvider.MONOCHROME && result.isFailure && !bypassPriorityRouting) {
                val ytFallback = youtubeRepository.findAndResolveYouTubeMatch(
                    track = track,
                    mode = PlaybackEngineMode.AUTO,
                    onStatus = { statusText ->
                        if (_uiState.value.currentTrack?.videoUrl == track.videoUrl && _uiState.value.isExtractingStream) {
                            showTransientBanner(statusText, durationMs = 5_500L)
                        }
                    },
                )
                if (ytFallback.isSuccess) {
                    val (_, fallbackMeta) = ytFallback.getOrThrow()
                    showTransientBanner("Monochrome tidak tersedia • beralih ke YouTube Music", durationMs = 4_500L)
                    _uiState.update { it.copy(streamMetadata = fallbackMeta, isExtractingStream = false) }
                    startStreamPlayback(track, fallbackMeta)
                    return@launch
                }

                val audiusFallback = youtubeRepository.findAndResolveCrossProviderFallback(track)
                if (audiusFallback.isSuccess) {
                    val (matchedTrack, fallbackMeta) = audiusFallback.getOrThrow()
                    showTransientBanner("Monochrome tidak tersedia • beralih ke Audius", durationMs = 4_500L)
                    _uiState.update {
                        it.copy(
                            streamMetadata = fallbackMeta,
                            durationMs = if (matchedTrack.durationSeconds > 0L) matchedTrack.durationSeconds * 1000L else it.durationMs,
                            isExtractingStream = false,
                        )
                    }
                    startStreamPlayback(track, fallbackMeta)
                    return@launch
                }
            }

            val isWebFallback = result.getOrNull()?.playerKind == ActivePlayerKind.WEB_EMBED &&
                result.getOrNull()?.isFallback == true

            val shouldTryCrossProvider = track.provider == TrackProvider.YOUTUBE &&
                mode == PlaybackEngineMode.AUTO &&
                (result.isFailure || isWebFallback)

            if (shouldTryCrossProvider) {
                val crossFallback = youtubeRepository.findAndResolveCrossProviderFallback(track)
                if (crossFallback.isSuccess) {
                    val (matchedTrack, fallbackMeta) = crossFallback.getOrThrow()
                    val resolvedDurationMs = if (matchedTrack.durationSeconds > 0L) {
                        matchedTrack.durationSeconds * 1000L
                    } else {
                        _uiState.value.durationMs
                    }
                    showTransientBanner("YouTube gagal • diputar melalui Audius", durationMs = 4_000L)
                    _uiState.update {
                        it.copy(
                            streamMetadata = fallbackMeta,
                            durationMs = resolvedDurationMs,
                            isExtractingStream = false,
                        )
                    }
                    startStreamPlayback(track, fallbackMeta)
                    return@launch
                }

                // No strict title+artist+duration match on Audius and direct YouTube hit fallback:
                // if user isn't signed in to YouTube Web, auto-skip instead of getting stuck on bot check.
                if (isWebFallback &&
                    !_uiState.value.isYouTubeSignedIn &&
                    tryAutoSkipUnavailable(
                        "Tidak ditemukan versi yang cocok di Audius."
                    )
                ) {
                    return@launch
                }
            }

            result
                .onSuccess { metadata ->
                    _uiState.update {
                        it.copy(
                            streamMetadata = metadata,
                            isExtractingStream = false,
                        )
                    }
                    startStreamPlayback(track, metadata)
                }
                .onFailure { err ->
                    val errMsg = err.localizedMessage ?: "Failed to extract audio stream."
                    if (tryAutoSkipUnavailable(errMsg)) {
                        return@launch
                    }
                    _uiState.update {
                        it.copy(
                            isExtractingStream = false,
                            isBuffering = false,
                            isPlaying = false,
                            playbackError = errMsg,
                        )
                    }
                }
        }
    }

    private fun tryAutoSkipUnavailable(reason: String): Boolean {
        val state = _uiState.value
        val queue = state.queue
        if (!state.autoSkipUnavailable || queue.size <= 1) return false

        val maxSkips = minOf(queue.size - 1, MAX_CONSECUTIVE_AUTO_SKIPS)
        if (consecutiveAutoSkips >= maxSkips) {
            consecutiveAutoSkips = 0
            _uiState.update {
                it.copy(
                    isExtractingStream = false,
                    isBuffering = false,
                    isPlaying = false,
                    playbackError = "Tidak ada lagu yang dapat diputar dari sumber full-length ($reason).",
                )
            }
            return true
        }

        consecutiveAutoSkips += 1
        val nextIndex = if (state.currentIndex + 1 < queue.size) state.currentIndex + 1 else 0
        val nextTrack = queue[nextIndex]
        _uiState.update {
            it.copy(
                isExtractingStream = true,
                isBuffering = true,
                playbackError = null,
            )
        }
        showTransientBanner("Lagu tidak tersedia • Lanjut ke lagu berikutnya…")
        playTrackInternal(nextTrack, queue, isAutoSkip = true)
        return true
    }

    private fun startStreamPlayback(track: SwaraTrack, metadata: StreamMetadata) {
        if (metadata.playerKind == ActivePlayerKind.WEB_EMBED) {
            mediaController?.pause()
            mediaController?.stop()
            _uiState.update {
                it.copy(
                    activePlayerKind = ActivePlayerKind.WEB_EMBED,
                    isBuffering = true,
                    webPlayerNeedsInteraction = false,
                    playbackError = null,
                )
            }
            if (metadata.isFallback) {
                showTransientBanner("Audio cadangan YouTube aktif")
            }
            embeddedController.loadAndPlay(track.videoId)
            return
        }

        // Direct ExoPlayer path: stop WebView first for dual-player exclusivity
        embeddedController.stop()
        _uiState.update {
            it.copy(
                activePlayerKind = ActivePlayerKind.EXOPLAYER,
                isWebPlayerSheetOpen = false,
                webPlayerNeedsInteraction = false,
                playbackError = null,
            )
        }
        if (metadata.isFallback) {
            showTransientBanner("Using ${metadata.extractionSource} fallback")
        }
        startExoPlayerPlayback(track, metadata)
    }

    private fun startExoPlayerPlayback(track: SwaraTrack, metadata: StreamMetadata) {
        val controller = mediaController
        if (controller == null) {
            connectToMediaService()
            _uiState.update {
                it.copy(isBuffering = false, playbackError = "Connecting audio service, please tap Play again.")
            }
            return
        }

        val mediaMetadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album.ifBlank { "Swara Stream • ${metadata.badgeCodec}" })
            .apply {
                if (track.thumbnailUrl.isNotBlank()) {
                    setArtworkUri(Uri.parse(track.thumbnailUrl))
                }
            }
            .build()

        // Match HTTP User-Agent to the InnerTube client profile that signed this stream URL
        StreamPlaybackHeaders.activeUserAgent = metadata.userAgent
            .ifBlank { StreamPlaybackHeaders.DEFAULT_USER_AGENT }

        val mediaItem = MediaItem.Builder()
            .setMediaId(track.videoUrl)
            .setUri(metadata.streamUrl)
            .setMediaMetadata(mediaMetadata)
            .build()

        controller.setMediaItem(mediaItem)
        controller.setPlaybackSpeed(_uiState.value.playbackSpeed)
        controller.prepare()
        controller.play()
        startBufferingWatchdog()
    }

    private fun startBufferingWatchdog() {
        cancelBufferingWatchdog()
        val track = _uiState.value.currentTrack ?: return
        val expectedTrackUrl = track.videoUrl
        bufferingWatchdogJob = viewModelScope.launch {
            delay(BUFFERING_STALL_TIMEOUT_MS)
            val state = _uiState.value
            if (state.currentTrack?.videoUrl != expectedTrackUrl) return@launch
            if (state.activePlayerKind != ActivePlayerKind.EXOPLAYER) return@launch
            if (!state.isBuffering || state.isPlaying) return@launch
            if (mediaController?.playWhenReady == false) return@launch

            val failedEngine = resolveEngineFromSource(state.streamMetadata?.extractionSource.orEmpty())
            if (state.engineMode == PlaybackEngineMode.AUTO && failedEngine != null) {
                handleDirectStreamFailure(
                    track = track,
                    failedEngine = failedEngine,
                    failedSource = state.streamMetadata?.extractionSource.orEmpty(),
                    isStall = true,
                )
                return@launch
            }
            _uiState.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    playbackError = "Stream terlalu lama merespons. Coba Retry atau ganti engine di Stream info.",
                )
            }
        }
    }

    private fun cancelBufferingWatchdog() {
        bufferingWatchdogJob?.cancel()
        bufferingWatchdogJob = null
    }

    private fun fetchLyricsForTrack(track: SwaraTrack) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _uiState.update { it.copy(lyricsState = LyricsUiState.Loading) }
            val result = lyricsRepository.fetchLyrics(track.title, track.artist)
            _uiState.update {
                it.copy(
                    lyricsState = if (result != null) LyricsUiState.Loaded(result) else LyricsUiState.Unavailable
                )
            }
        }
    }

    private fun enrichWithMusicBrainz(track: SwaraTrack) {
        musicBrainzJob?.cancel()
        musicBrainzJob = viewModelScope.launch {
            val metadata = musicBrainzClient.lookupMetadata(track.title, track.artist)
            if (metadata != null && _uiState.value.currentTrack?.videoUrl == track.videoUrl) {
                _uiState.update { state ->
                    val current = state.currentTrack
                    val updatedTrack = if (current != null && current.album.isBlank() && metadata.album.isNotBlank()) {
                        current.copy(album = metadata.album)
                    } else {
                        current
                    }
                    state.copy(
                        currentTrack = updatedTrack,
                        musicBrainzInfo = metadata,
                    )
                }
            }
        }
    }

    fun selectEngineMode(mode: PlaybackEngineMode) {
        lastLocalEngineChangeMs = System.currentTimeMillis()
        sessionManager.setEngineMode(mode)
        if (mode != PlaybackEngineMode.WEB_EMBED) {
            sessionManager.clearDirectExtractionBlock()
        }
        if (mode == PlaybackEngineMode.PIPED_INVIDIOUS || mode == PlaybackEngineMode.AUTO) {
            youtubeRepository.resetProxyRotation()
        }
        _uiState.update { it.copy(engineMode = mode, playbackError = null) }
        val uid = _currentUserId.value
        val repo = cloudRepository
        if (uid != null && repo != null) {
            val displayName = _uiState.value.userDisplayName ?: "Swara Listener"
            val photoUrl = _uiState.value.userPhotoUrl
            viewModelScope.launch {
                repo.updateEngineMode(
                    userId = uid,
                    mode = mode,
                    displayNameFallback = displayName,
                    photoUrlFallback = photoUrl,
                ).onFailure { err ->
                    _uiState.update { it.copy(syncError = err.message) }
                }
            }
        }
        val currentTrack = _uiState.value.currentTrack
        if (currentTrack != null) {
            showTransientBanner("Switching to ${mode.shortLabel}...")
            playTrack(currentTrack, _uiState.value.queue, overrideMode = mode)
        } else {
            showTransientBanner("Playback engine: ${mode.shortLabel}")
        }
    }

    fun openWebPlayerSheet() {
        if (_uiState.value.activePlayerKind == ActivePlayerKind.WEB_EMBED) {
            _uiState.update { it.copy(isWebPlayerSheetOpen = true, playbackError = null) }
        }
    }

    fun closeWebPlayerSheet() {
        _uiState.update { it.copy(isWebPlayerSheetOpen = false) }
    }

    fun retryWithWebEmbed() {
        val currentTrack = _uiState.value.currentTrack ?: return
        _uiState.update { it.copy(playbackError = null) }
        showTransientBanner("Using Web Player fallback")
        playTrack(currentTrack, _uiState.value.queue, overrideMode = PlaybackEngineMode.WEB_EMBED)
    }

    fun retryCurrentTrack() {
        val state = _uiState.value
        val currentTrack = state.currentTrack ?: return
        sessionManager.clearDirectExtractionBlock()
        youtubeRepository.resetProxyRotation()
        _uiState.update { it.copy(playbackError = null) }
        showTransientBanner("Refreshing active proxy instances...")
        playTrack(currentTrack, state.queue, overrideMode = state.engineMode)
    }

    fun saveCustomProxyUrl(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            clearCustomProxyUrl()
            return
        }
        val saved = sessionManager.setCustomProxyUrl(trimmed)
        if (!saved) {
            _uiState.update {
                it.copy(customProxyError = "Enter a valid HTTPS server URL (e.g. https://piped.example.com).")
            }
            return
        }
        youtubeRepository.resetProxyRotation()
        sessionManager.clearDirectExtractionBlock()
        _uiState.update { it.copy(customProxyError = null, playbackError = null) }
        showTransientBanner("Custom server saved")
        val currentTrack = _uiState.value.currentTrack
        if (currentTrack != null) {
            playTrack(currentTrack, _uiState.value.queue, overrideMode = _uiState.value.engineMode)
        }
    }

    fun clearCustomProxyUrl() {
        sessionManager.setCustomProxyUrl("")
        youtubeRepository.resetProxyRotation()
        _uiState.update { it.copy(customProxyError = null) }
        showTransientBanner("Using automatic public rotation")
    }

    fun clearCustomProxyError() {
        _uiState.update { it.copy(customProxyError = null) }
    }

    fun setAutoSkipUnavailable(enabled: Boolean) {
        sessionManager.setAutoSkipUnavailable(enabled)
        _uiState.update { it.copy(autoSkipUnavailable = enabled) }
        showTransientBanner(
            if (enabled) "Auto-skip lagu gagal diaktifkan" else "Auto-skip lagu gagal dimatikan"
        )
    }

    fun setGlassIntensity(intensity: LiquidGlassIntensity) {
        sessionManager.setGlassIntensity(intensity)
        _uiState.update { it.copy(glassIntensity = intensity) }
        showTransientBanner("Tema Liquid Glass: ${intensity.displayName}")
    }

    fun resetProxyCooldowns() {
        sessionManager.clearDirectExtractionBlock()
        youtubeRepository.resetProxyRotation()
        showTransientBanner("Cooldown server proxy & Monochrome direset")
    }

    fun setAudioSourcePriority(priority: AudioSourcePriority) {
        sessionManager.setAudioSourcePriority(priority)
        _uiState.update { it.copy(audioSourcePriority = priority) }
        showTransientBanner("Prioritas sumber: ${priority.displayName}")
    }

    fun saveCustomMonochromeUrl(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            clearCustomMonochromeUrl()
            return
        }
        val saved = sessionManager.setCustomMonochromeUrl(trimmed)
        if (!saved) {
            _uiState.update {
                it.copy(customMonochromeError = "Masukkan URL HTTPS publik yang valid (contoh: https://api.monochrome.st).")
            }
            return
        }
        monochromeRepository.resetHealth()
        monochromeRepository.clearCloudflareChallenge()
        _uiState.update { it.copy(customMonochromeError = null, playbackError = null) }
        showTransientBanner("Server Monochrome kustom disimpan")
    }

    fun clearCustomMonochromeUrl() {
        sessionManager.setCustomMonochromeUrl("")
        monochromeRepository.resetHealth()
        _uiState.update { it.copy(customMonochromeError = null) }
        showTransientBanner("Menggunakan daftar server Monochrome otomatis")
    }

    fun clearCustomMonochromeError() {
        _uiState.update { it.copy(customMonochromeError = null) }
    }

    fun markCloudflareVerifyOpened() {
        awaitingCloudflareReturn = true
    }

    fun dismissCloudflareChallenge() {
        awaitingCloudflareReturn = false
        monochromeRepository.clearCloudflareChallenge()
    }

    fun onAppForegroundChanged(isForeground: Boolean) {
        monochromeRepository.isAppInForeground = isForeground
        if (isForeground && awaitingCloudflareReturn && monochromeRepository.cloudflareChallenge.value != null) {
            awaitingCloudflareReturn = false
            recheckCloudflareOnce()
        }
    }

    fun recheckCloudflareOnce() {
        if (_uiState.value.isRecheckingCloudflare) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRecheckingCloudflare = true) }
            val cleared = monochromeRepository.recheckAfterVerification()
            _uiState.update { it.copy(isRecheckingCloudflare = false) }
            if (cleared) {
                showTransientBanner("Monochrome siap digunakan kembali")
            }
        }
    }

    fun openAlternativeSources() {
        _uiState.update {
            it.copy(
                isStreamInfoOpen = true,
                playbackError = null,
                openAlternativesSignal = it.openAlternativesSignal + 1,
            )
        }
        loadAlternativeSources()
    }

    fun openSignInDialog() {
        _uiState.update { it.copy(isSignInDialogOpen = true, isWebPlayerSheetOpen = false) }
    }

    fun closeSignInDialog() {
        sessionManager.refreshSessionState()
        _uiState.update { it.copy(isSignInDialogOpen = false) }
    }

    fun onYouTubeSignedIn() {
        val signedIn = sessionManager.refreshSessionState()
        _uiState.update { it.copy(isSignInDialogOpen = false, isYouTubeSignedIn = signedIn) }
        if (signedIn) {
            sessionManager.clearDirectExtractionBlock()
            showTransientBanner("YouTube session connected")
            val state = _uiState.value
            val currentTrack = state.currentTrack
            if (currentTrack != null && (
                    state.playbackError != null ||
                        state.streamMetadata?.isFallback == true ||
                        state.activePlayerKind == ActivePlayerKind.WEB_EMBED
                    )
            ) {
                playTrack(currentTrack, state.queue)
            }
        }
    }

    fun signOutYouTube() {
        sessionManager.signOut()
        _uiState.update { it.copy(isYouTubeSignedIn = false) }
        showTransientBanner("Signed out of YouTube")
    }

    fun togglePlayPause() {
        val state = _uiState.value
        if (state.activePlayerKind == ActivePlayerKind.WEB_EMBED) {
            if (state.isPlaying) {
                embeddedController.pause()
            } else {
                embeddedController.play()
            }
            return
        }

        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_IDLE && state.streamMetadata != null) {
                val track = state.currentTrack
                val meta = state.streamMetadata
                if (track != null && meta != null) {
                    startExoPlayerPlayback(track, meta)
                    return
                }
            }
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        if (_uiState.value.activePlayerKind == ActivePlayerKind.WEB_EMBED) {
            embeddedController.seekTo(safePos)
        } else {
            mediaController?.seekTo(safePos)
        }
        _uiState.update { it.copy(currentPositionMs = safePos) }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _uiState.update { it.copy(volume = clamped) }
        mediaController?.volume = clamped
        embeddedController.setVolume(clamped)
    }

    private fun handleTrackEnded() {
        val state = _uiState.value
        val queue = state.queue
        if (queue.isEmpty()) return
        if (state.repeatMode == RepeatModeState.ONE) {
            seekTo(0L)
            if (state.activePlayerKind == ActivePlayerKind.WEB_EMBED) {
                embeddedController.play()
            } else {
                mediaController?.play()
            }
            return
        }
        val nextIndex = computeNextTrackIndex(
            queueSize = queue.size,
            currentIndex = state.currentIndex,
            isShuffleEnabled = state.isShuffleEnabled,
            repeatMode = state.repeatMode,
            isAutoAdvance = true,
        )
        if (nextIndex in queue.indices) {
            playTrack(queue[nextIndex], queue)
        }
    }

    fun setMediaMode(mode: NowPlayingMediaMode) {
        val track = _uiState.value.currentTrack ?: return
        if (mode == NowPlayingMediaMode.VIDEO && track.provider != TrackProvider.YOUTUBE) {
            _uiState.update { it.copy(mediaMode = NowPlayingMediaMode.AUDIO) }
            showTransientBanner("Mode video hanya tersedia untuk lagu YouTube")
            return
        }
        _uiState.update { it.copy(mediaMode = mode, videoStreamError = null) }
        if (mode == NowPlayingMediaMode.VIDEO && _uiState.value.videoStreamInfo == null) {
            fetchVideoOverlayForTrack(track)
        }
    }

    private fun fetchVideoOverlayForTrack(track: SwaraTrack) {
        if (track.provider != TrackProvider.YOUTUBE) return
        videoJob?.cancel()
        videoJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingVideoStream = true, videoStreamError = null) }
            youtubeRepository.extractBestVideoStream(track.videoUrl)
                .onSuccess { info ->
                    if (_uiState.value.currentTrack?.videoUrl == track.videoUrl) {
                        _uiState.update {
                            it.copy(
                                videoStreamInfo = info,
                                isLoadingVideoStream = false,
                                videoStreamError = null,
                            )
                        }
                    }
                }
                .onFailure { err ->
                    if (_uiState.value.currentTrack?.videoUrl == track.videoUrl) {
                        _uiState.update {
                            it.copy(
                                isLoadingVideoStream = false,
                                videoStreamError = err.localizedMessage ?: "Video overlay belum tersedia",
                            )
                        }
                    }
                }
        }
    }

    fun toggleShuffle() {
        val next = !_uiState.value.isShuffleEnabled
        _uiState.update { it.copy(isShuffleEnabled = next) }
        showTransientBanner(if (next) "Shuffle aktif" else "Shuffle nonaktif")
    }

    fun cycleRepeatMode() {
        val next = _uiState.value.repeatMode.next()
        _uiState.update { it.copy(repeatMode = next) }
        showTransientBanner(next.label)
    }

    fun skipNext() {
        val state = _uiState.value
        val queue = state.queue
        if (queue.isEmpty()) return
        val nextIndex = computeNextTrackIndex(
            queueSize = queue.size,
            currentIndex = state.currentIndex,
            isShuffleEnabled = state.isShuffleEnabled,
            repeatMode = state.repeatMode,
            isAutoAdvance = false,
        )
        if (nextIndex in queue.indices) {
            playTrack(queue[nextIndex], queue)
        }
    }

    fun skipPrevious() {
        val state = _uiState.value
        val currentPos = if (state.activePlayerKind == ActivePlayerKind.WEB_EMBED) {
            state.currentPositionMs
        } else {
            mediaController?.currentPosition ?: state.currentPositionMs
        }
        if (currentPos > 4000L) {
            seekTo(0L)
            return
        }
        val queue = state.queue
        if (queue.isEmpty()) return
        val prevIndex = if (state.currentIndex - 1 >= 0) state.currentIndex - 1 else queue.lastIndex
        playTrack(queue[prevIndex], queue)
    }

    fun toggleLike(track: SwaraTrack) {
        viewModelScope.launch {
            localRepository.toggleLike(track)
            val uid = _currentUserId.value
            val repo = cloudRepository
            if (uid != null && repo != null && track.provider != TrackProvider.LOCAL) {
                repo.toggleLike(uid, track)
                    .onFailure { err ->
                        _uiState.update { it.copy(syncError = err.message) }
                    }
            }
        }
    }

    // --- Playback Speed ---
    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _uiState.update { it.copy(playbackSpeed = clamped) }
        mediaController?.setPlaybackSpeed(clamped)
        showTransientBanner("Kecepatan putar: ${clamped}x".replace(".0x", "x"))
    }

    // --- Queue Management ---
    fun openQueueSheet() {
        _uiState.update { it.copy(isQueueSheetOpen = true) }
    }

    fun closeQueueSheet() {
        _uiState.update { it.copy(isQueueSheetOpen = false) }
    }

    fun playNextInQueue(track: SwaraTrack) {
        val state = _uiState.value
        val currentQueue = state.queue.toMutableList()
        if (currentQueue.isEmpty()) {
            playTrack(track, listOf(track))
            return
        }
        val insertIndex = (state.currentIndex + 1).coerceIn(0, currentQueue.size)
        val existingIdx = currentQueue.indexOfFirst { it.videoUrl == track.videoUrl }
        if (existingIdx != -1 && existingIdx != state.currentIndex) {
            currentQueue.removeAt(existingIdx)
            val adjusted = if (existingIdx < insertIndex) insertIndex - 1 else insertIndex
            currentQueue.add(adjusted.coerceIn(0, currentQueue.size), track)
        } else if (existingIdx == -1) {
            currentQueue.add(insertIndex, track)
        }
        _uiState.update { it.copy(queue = currentQueue) }
        showTransientBanner("Diputar berikutnya: ${track.title}")
    }

    fun addToQueue(track: SwaraTrack) {
        val state = _uiState.value
        if (state.queue.isEmpty()) {
            playTrack(track, listOf(track))
            return
        }
        if (state.queue.any { it.videoUrl == track.videoUrl }) {
            showTransientBanner("Lagu sudah ada di antrean")
            return
        }
        _uiState.update { it.copy(queue = it.queue + track) }
        showTransientBanner("Ditambahkan ke antrean")
    }

    fun playQueueIndex(index: Int) {
        val queue = _uiState.value.queue
        val track = queue.getOrNull(index) ?: return
        _uiState.update { it.copy(isQueueSheetOpen = false) }
        playTrack(track, queue)
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val state = _uiState.value
        val mutable = state.queue.toMutableList()
        if (fromIndex !in mutable.indices || toIndex !in mutable.indices || fromIndex == toIndex) return
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        val newCurrent = when (state.currentIndex) {
            fromIndex -> toIndex
            in (minOf(fromIndex, toIndex)..maxOf(fromIndex, toIndex)) -> {
                if (fromIndex < toIndex) state.currentIndex - 1 else state.currentIndex + 1
            }
            else -> state.currentIndex
        }
        _uiState.update { it.copy(queue = mutable, currentIndex = newCurrent) }
    }

    fun removeQueueItem(index: Int) {
        val state = _uiState.value
        if (index !in state.queue.indices || index == state.currentIndex) return
        val mutable = state.queue.toMutableList()
        mutable.removeAt(index)
        val newCurrent = if (index < state.currentIndex) state.currentIndex - 1 else state.currentIndex
        _uiState.update { it.copy(queue = mutable, currentIndex = newCurrent) }
    }

    fun clearQueue() {
        val current = _uiState.value.currentTrack ?: return
        _uiState.update { it.copy(queue = listOf(current), currentIndex = 0) }
        showTransientBanner("Antrean dibersihkan")
    }

    fun playSimilarSongs(track: SwaraTrack) {
        viewModelScope.launch {
            showTransientBanner("Mencari lagu serupa…")
            youtubeRepository.searchAllProviders("${track.artist} ${track.title}")
                .onSuccess { results ->
                    val similar = results.filterNot { it.videoUrl == track.videoUrl }.take(12)
                    if (similar.isEmpty()) {
                        showTransientBanner("Tidak ditemukan lagu serupa")
                    } else {
                        val updatedQueue = listOf(track) + similar
                        _uiState.update { it.copy(queue = updatedQueue, currentIndex = 0) }
                        showTransientBanner("${similar.size} lagu serupa ditambahkan ke antrean")
                    }
                }
                .onFailure {
                    showTransientBanner("Gagal mencari lagu serupa")
                }
        }
    }

    // --- Playlists ---
    fun selectLibrarySection(section: LibrarySection) {
        _uiState.update { it.copy(librarySection = section) }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            val id = localRepository.createPlaylist(name)
            if (id > 0L) showTransientBanner("Playlist \"$name\" dibuat")
        }
    }

    fun createPlaylistAndAdd(name: String, track: SwaraTrack) {
        viewModelScope.launch {
            val id = localRepository.createPlaylist(name)
            if (id > 0L) {
                localRepository.addTrackToPlaylist(id, track)
                showTransientBanner("Ditambahkan ke \"$name\"")
            }
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            localRepository.renamePlaylist(playlistId, newName)
            showTransientBanner("Nama playlist diperbarui")
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            localRepository.deletePlaylist(playlistId)
            _uiState.update { it.copy(selectedPlaylistId = null) }
            showTransientBanner("Playlist dihapus")
        }
    }

    fun addTrackToPlaylist(playlistId: Long, track: SwaraTrack) {
        viewModelScope.launch {
            localRepository.addTrackToPlaylist(playlistId, track)
            showTransientBanner("Ditambahkan ke playlist")
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, videoUrl: String) {
        viewModelScope.launch {
            localRepository.removeTrackFromPlaylist(playlistId, videoUrl)
        }
    }

    fun playPlaylist(playlist: SwaraPlaylist, shuffle: Boolean) {
        if (playlist.tracks.isEmpty()) return
        val queue = if (shuffle) playlist.tracks.shuffled() else playlist.tracks
        _uiState.update { it.copy(isShuffleEnabled = shuffle) }
        playTrack(queue.first(), queue)
    }

    fun openPlaylistPicker(track: SwaraTrack) {
        _uiState.update { it.copy(playlistPickerTrack = track) }
    }

    fun closePlaylistPicker() {
        _uiState.update { it.copy(playlistPickerTrack = null) }
    }

    fun openPlaylistDetail(playlistId: Long) {
        _uiState.update { it.copy(selectedPlaylistId = playlistId) }
    }

    fun closePlaylistDetail() {
        _uiState.update { it.copy(selectedPlaylistId = null) }
    }

    // --- Downloads (open sources only: Audius) ---
    fun downloadTrack(track: SwaraTrack) {
        viewModelScope.launch {
            when (val res = downloadManager.downloadTrack(track)) {
                is DownloadStartResult.Success -> {
                    showTransientBanner("Tersimpan offline: ${track.title}")
                }
                is DownloadStartResult.Unsupported -> {
                    showTransientBanner(res.reason, durationMs = 4500L)
                }
                is DownloadStartResult.Failure -> {
                    showTransientBanner("Gagal download: ${res.reason}", durationMs = 4500L)
                }
            }
        }
    }

    fun deleteDownload(videoUrl: String) {
        viewModelScope.launch {
            downloadManager.deleteDownload(videoUrl)
            showTransientBanner("File offline dihapus")
        }
    }

    // --- Local MediaStore Music ---
    fun setAudioPermissionGranted(granted: Boolean) {
        _uiState.update { it.copy(hasAudioPermission = granted) }
        if (granted) scanLocalMusic()
    }

    fun scanLocalMusic() {
        viewModelScope.launch {
            val found = localMusicScanner.scanAudioTracks()
            _uiState.update { it.copy(localTracks = found) }
        }
    }

    // --- Sheets & Modes ---
    fun openAudioSettings() {
        _uiState.update { it.copy(isAudioSettingsOpen = true) }
    }

    fun closeAudioSettings() {
        _uiState.update { it.copy(isAudioSettingsOpen = false) }
    }

    fun toggleAmbientMode() {
        _uiState.update { it.copy(isAmbientModeOpen = !it.isAmbientModeOpen) }
    }

    fun closeAmbientMode() {
        _uiState.update { it.copy(isAmbientModeOpen = false) }
    }

    fun openNowPlaying() {
        if (_uiState.value.currentTrack != null) {
            _uiState.update { it.copy(isNowPlayingOpen = true) }
        }
    }

    fun closeNowPlaying() {
        _uiState.update {
            it.copy(
                isNowPlayingOpen = false,
                isStreamInfoOpen = false,
                isLyricsSheetOpen = false,
                isAmbientModeOpen = false,
                isAudioSettingsOpen = false,
                isQueueSheetOpen = false,
            )
        }
    }

    fun openStreamInfo() {
        _uiState.update { it.copy(isStreamInfoOpen = true) }
    }

    fun closeStreamInfo() {
        _uiState.update { it.copy(isStreamInfoOpen = false) }
    }

    fun openLyricsSheet() {
        _uiState.update { it.copy(isLyricsSheetOpen = true) }
    }

    fun closeLyricsSheet() {
        _uiState.update { it.copy(isLyricsSheetOpen = false) }
    }

    fun loadAlternativeSources() {
        val track = _uiState.value.currentTrack ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAlternatives = true, alternativesError = null) }
            youtubeRepository.searchAllProviders("${track.title} ${track.artist}")
                .onSuccess { results ->
                    _uiState.update {
                        it.copy(
                            alternativeSources = results.take(15),
                            isLoadingAlternatives = false,
                            alternativesError = null,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingAlternatives = false,
                            alternativesError = err.localizedMessage ?: "Failed to load alternative sources.",
                        )
                    }
                }
        }
    }

    fun switchToAlternativeSource(alternative: SwaraTrack) {
        val current = _uiState.value.currentTrack
        val updatedQueue = _uiState.value.queue.map {
            if (it.videoUrl == current?.videoUrl) alternative else it
        }.ifEmpty { listOf(alternative) }
        playTrack(alternative, updatedQueue)
    }

    fun clearPlaybackError() {
        _uiState.update { it.copy(playbackError = null) }
    }

    fun clearSyncError() {
        _uiState.update { it.copy(syncError = null) }
    }

    fun setGoogleSignInLoading(loading: Boolean) {
        _uiState.update { it.copy(isGoogleSignInLoading = loading) }
    }

    fun setAuthError(message: String?) {
        _uiState.update { it.copy(authError = message) }
    }

    fun onGoogleSignedIn(user: FirebaseUser) {
        handleAuthStateChanged(user)
    }

    fun onSwaraIdCopied(swaraId: String) {
        showTransientBanner("Copied $swaraId")
    }

    fun signOutGoogle(context: Context) {
        profileJob?.cancel()
        cloudSyncJob?.cancel()
        lastHandledUid = null
        viewModelScope.launch {
            signOutWithCredentialClear(context)
            showTransientBanner("Signed out • Local mode active")
        }
    }

    override fun onCleared() {
        auth?.removeAuthStateListener(authStateListener)
        profileJob?.cancel()
        cloudSyncJob?.cancel()
        progressJob?.cancel()
        playJob?.cancel()
        videoJob?.cancel()
        cancelBufferingWatchdog()
        lyricsJob?.cancel()
        musicBrainzJob?.cancel()
        searchJob?.cancel()
        bannerJob?.cancel()
        embeddedController.listener = null
        embeddedController.detach()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }

    companion object {
        private const val MAX_CONSECUTIVE_AUTO_SKIPS = 5
        private const val MAX_INNERTUBE_PROFILE_RETRIES = 2
        private const val BUFFERING_STALL_TIMEOUT_MS = 10_000L
    }
}
