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
import com.example.model.ActivePlayerKind
import com.example.model.LiquidGlassIntensity
import com.example.model.NowPlayingMediaMode
import com.example.model.PlaybackEngineMode
import com.example.model.RepeatModeState
import com.example.model.StreamMetadata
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
    val customProxyUrl: String = "",
    val customProxyError: String? = null,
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
    private val youtubeRepository = app.youtubeRepository
    private val lyricsRepository = app.lyricsRepository
    private val localRepository = app.localRepository
    private val cloudRepository = app.cloudRepository
    private val auth: FirebaseAuth? = app.firebaseAuth

    val embeddedController = EmbeddedYouTubeController()

    private val _currentUserId = MutableStateFlow(auth?.currentUser?.uid)

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            engineMode = sessionManager.engineMode.value,
            customProxyUrl = sessionManager.customProxyUrl.value,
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

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var progressJob: Job? = null
    private var playJob: Job? = null
    private var videoJob: Job? = null
    private var lyricsJob: Job? = null
    private var searchJob: Job? = null
    private var bannerJob: Job? = null
    private var profileJob: Job? = null
    private var cloudSyncJob: Job? = null
    private var lastHandledUid: String? = null
    private var lastLocalEngineChangeMs: Long = 0L
    private var attemptedDirectEngines = mutableSetOf<PlaybackEngineMode>()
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
            }
            _uiState.update {
                it.copy(
                    isPlaying = isPlaying,
                    playbackError = if (isPlaying) null else it.playbackError,
                )
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (_uiState.value.activePlayerKind != ActivePlayerKind.EXOPLAYER) return
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _uiState.update { it.copy(isBuffering = true) }
                }
                Player.STATE_READY -> {
                    consecutiveAutoSkips = 0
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
                    _uiState.update { it.copy(isBuffering = false, isPlaying = false) }
                    handleTrackEnded()
                }
                Player.STATE_IDLE -> {
                    _uiState.update { it.copy(isBuffering = false) }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val state = _uiState.value
            if (state.activePlayerKind != ActivePlayerKind.EXOPLAYER) return

            val currentTrack = state.currentTrack
            val currentSource = state.streamMetadata?.extractionSource.orEmpty()
            val failedEngine = resolveEngineFromSource(currentSource)

            if (state.engineMode == PlaybackEngineMode.AUTO && currentTrack != null && failedEngine != null) {
                attemptedDirectEngines.add(failedEngine)
                showTransientBanner("Switching to fallback player...")
                retryExtractionWithAutoFallback(currentTrack)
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

    fun submitSearch(query: String = _uiState.value.searchQuery) {
        searchJob?.cancel()
        if (query.isBlank()) return
        viewModelScope.launch {
            executeSearch(query)
        }
    }

    private suspend fun executeSearch(query: String) {
        _uiState.update { it.copy(isSearching = true, searchError = null) }
        youtubeRepository.searchAllProviders(query)
            .onSuccess { results ->
                _uiState.update {
                    it.copy(
                        searchResults = results,
                        isSearching = false,
                        searchError = null,
                    )
                }
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchError = err.localizedMessage ?: "Search failed. Check your connection.",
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
        videoJob?.cancel()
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
            if (uid != null && repo != null) {
                repo.recordPlay(uid, track)
                    .onFailure { err ->
                        _uiState.update { it.copy(syncError = err.message) }
                    }
            }
        }

        fetchLyricsForTrack(track)
        extractAndPlay(track, modeToUse, emptySet())
        if (keepVideoMode) {
            fetchVideoOverlayForTrack(track)
        }
    }

    private fun retryExtractionWithAutoFallback(track: SwaraTrack) {
        val skipSnapshot = attemptedDirectEngines.toSet()
        _uiState.update {
            it.copy(
                isExtractingStream = true,
                isBuffering = true,
                playbackError = null,
            )
        }
        extractAndPlay(track, PlaybackEngineMode.AUTO, skipSnapshot)
    }

    private fun extractAndPlay(
        track: SwaraTrack,
        mode: PlaybackEngineMode,
        skipEngines: Set<PlaybackEngineMode>,
    ) {
        playJob?.cancel()
        playJob = viewModelScope.launch {
            val result = youtubeRepository.extractStreamForTrack(
                track = track,
                mode = mode,
                skipEngines = skipEngines,
            )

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
        controller.prepare()
        controller.play()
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
        showTransientBanner("Cooldown server proxy direset")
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
            if (uid != null && repo != null) {
                repo.toggleLike(uid, track)
                    .onFailure { err ->
                        _uiState.update { it.copy(syncError = err.message) }
                    }
            }
        }
    }

    fun openNowPlaying() {
        if (_uiState.value.currentTrack != null) {
            _uiState.update { it.copy(isNowPlayingOpen = true) }
        }
    }

    fun closeNowPlaying() {
        _uiState.update { it.copy(isNowPlayingOpen = false, isStreamInfoOpen = false, isLyricsSheetOpen = false) }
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
        lyricsJob?.cancel()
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
    }
}
