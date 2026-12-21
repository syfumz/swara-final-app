package com.example.data.network

import com.example.model.ActivePlayerKind
import com.example.model.PlaybackEngineMode
import com.example.model.SearchSourceFilter
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.model.TrackProvider
import com.example.model.VideoStreamInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream

/**
 * Multi-engine YouTube audio repository supporting:
 * 1) InnerTube API (with visitorData + optional WebView session cookies)
 * 2) NewPipeExtractor
 * 3) Piped & Invidious rotating public instances
 * 4) Embedded YT.Player WebView metadata fallback (handled by PlayerViewModel)
 */
class YouTubeAudioRepository(
    private val sessionManager: YouTubeSessionManager? = null,
    private val innerTubeXClient: InnerTubeXClient = InnerTubeXClient(sessionManager = sessionManager),
    private val innerTubeClient: InnerTubeClient = InnerTubeClient(sessionManager = sessionManager),
    private val pipedInvidiousClient: PipedInvidiousClient = PipedInvidiousClient(
        customProxyUrlProvider = {
            (sessionManager ?: YouTubeSessionManager.sharedSessionManager)
                ?.customProxyUrl
                ?.value
                ?.takeIf { it.isNotBlank() }
        },
    ),
    private val openProviders: OpenMusicProvidersClient = OpenMusicProvidersClient(),
    private val monochromeRepository: MonochromeRepository = MonochromeRepository(
        customInstanceUrlProvider = {
            (sessionManager ?: YouTubeSessionManager.sharedSessionManager)
                ?.customMonochromeUrl
                ?.value
                ?.takeIf { it.isNotBlank() }
        },
    ),
) {

    init {
        ensureInitialized()
    }

    fun resetProxyRotation() {
        pipedInvidiousClient.resetHealthAndRefresh()
        monochromeRepository.resetHealth()
    }

    /**
     * Searches Monochrome, YouTube Music, and Audius in parallel, merging results
     * into one deduplicated list with fast per-provider timeouts.
     */
    suspend fun searchAllProviders(query: String): Result<List<SwaraTrack>> =
        searchByFilter(query = query, filter = SearchSourceFilter.ALL, localTracks = emptyList())

    suspend fun searchByFilter(
        query: String,
        filter: SearchSourceFilter,
        localTracks: List<SwaraTrack> = emptyList(),
    ): Result<List<SwaraTrack>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        val filterLocal: () -> List<SwaraTrack> = {
            val q = trimmed.lowercase()
            localTracks.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q)
            }
        }

        when (filter) {
            SearchSourceFilter.MONOCHROME -> {
                val res = withTimeoutOrNull(8_000L) {
                    monochromeRepository.searchTracks(trimmed, limit = 20)
                } ?: Result.failure(java.io.IOException("Pencarian Monochrome timed out."))
                res
            }
            SearchSourceFilter.YOUTUBE -> searchTracks(trimmed)
            SearchSourceFilter.AUDIUS -> {
                withTimeoutOrNull(6_500L) {
                    openProviders.searchAudius(trimmed, limit = 20)
                } ?: Result.failure(java.io.IOException("Pencarian Audius timed out."))
            }
            SearchSourceFilter.LOCAL -> Result.success(filterLocal())
            SearchSourceFilter.ALL -> coroutineScope {
                val monochromeDeferred = async {
                    withTimeoutOrNull(5_500L) {
                        monochromeRepository.searchTracks(trimmed, limit = 12).getOrNull().orEmpty()
                    }.orEmpty()
                }
                val youtubeDeferred = async {
                    withTimeoutOrNull(6_500L) {
                        searchTracks(trimmed).getOrNull().orEmpty()
                    }.orEmpty()
                }
                val audiusDeferred = async {
                    withTimeoutOrNull(5_500L) {
                        openProviders.searchAudius(trimmed, limit = 10).getOrNull().orEmpty()
                    }.orEmpty()
                }

                val merged = OpenMusicProvidersClient.mergeUnifiedResults(
                    audius = audiusDeferred.await(),
                    youtube = youtubeDeferred.await(),
                    monochrome = monochromeDeferred.await(),
                )
                Result.success(merged)
            }
        }
    }

    suspend fun extractStreamForTrack(
        track: SwaraTrack,
        mode: PlaybackEngineMode = PlaybackEngineMode.AUTO,
        skipEngines: Set<PlaybackEngineMode> = emptySet(),
        excludeInnerTubeProfiles: Set<String> = emptySet(),
        preferM4a: Boolean = false,
        onStatus: ((String) -> Unit)? = null,
    ): Result<StreamMetadata> = withContext(Dispatchers.IO) {
        if (OpenMusicProvidersClient.isLegacyRemovedPreviewUrl(track.videoUrl) ||
            OpenMusicProvidersClient.isRemovedArchiveUrl(track.videoUrl)
        ) {
            return@withContext Result.failure(
                IllegalStateException("Sumber lagu ini sudah tidak digunakan. Gunakan Monochrome, YouTube, atau Audius.")
            )
        }
        if (track.provider == TrackProvider.MONOCHROME) {
            onStatus?.invoke("Mencoba stream Monochrome…")
            return@withContext monochromeRepository.resolveStream(track)
        }
        if (track.provider != TrackProvider.YOUTUBE) {
            onStatus?.invoke("Menyiapkan audio ${track.provider.badgeLabel}…")
            return@withContext openProviders.resolveStream(track)
        }
        extractBestAudioStream(
            videoUrl = track.videoUrl,
            mode = mode,
            skipEngines = skipEngines,
            excludeInnerTubeProfiles = excludeInnerTubeProfiles,
            preferM4a = preferM4a,
            onStatus = onStatus,
        )
    }

    /**
     * Resolves a direct video stream URL (360p-720p MP4/WebM preferred) for Swara's
     * muted zero-gap video overlay in Now Playing. Audio remains untouched on ExoPlayer.
     */
    suspend fun extractBestVideoStream(videoUrl: String): Result<VideoStreamInfo> =
        withContext(Dispatchers.IO) {
            val innerTubeRes = innerTubeClient.extractBestVideoStream(videoUrl)
            if (innerTubeRes.isSuccess) return@withContext innerTubeRes

            val newPipeRes = extractBestVideoWithNewPipe(videoUrl)
            if (newPipeRes.isSuccess) return@withContext newPipeRes

            val pipedRes = pipedInvidiousClient.extractBestVideoStream(videoUrl)
            if (pipedRes.isSuccess) return@withContext pipedRes

            Result.failure(
                pipedRes.exceptionOrNull()
                    ?: newPipeRes.exceptionOrNull()
                    ?: innerTubeRes.exceptionOrNull()
                    ?: IllegalStateException("Mode video belum tersedia untuk lagu ini.")
            )
        }

    /**
     * Searches Audius for a strict full-length matching track when YouTube extraction fails.
     * Never falls back to 30s previews.
     */
    suspend fun findAndResolveCrossProviderFallback(
        track: SwaraTrack,
    ): Result<Pair<SwaraTrack, StreamMetadata>> = withContext(Dispatchers.IO) {
        val cleanTitle = OpenMusicProvidersClient.normalizeMatchText(track.title)
        val cleanArtist = OpenMusicProvidersClient.normalizeArtistText(track.artist)
        val cleanedQuery = "$cleanTitle $cleanArtist"
            .trim()
            .ifBlank { track.title }

        coroutineScope {
            val audiusPool = withTimeoutOrNull(5_000L) {
                openProviders.searchAudius(cleanedQuery, limit = 10).getOrNull().orEmpty()
            }.orEmpty()

            val orderedCandidates = audiusPool
                .filter {
                    OpenMusicProvidersClient.isReliableFallbackMatch(
                        targetTitle = track.title,
                        targetArtist = track.artist,
                        targetDurationSeconds = track.durationSeconds,
                        candidate = it,
                    )
                }
                .sortedByDescending { OpenMusicProvidersClient.matchScore(track.title, track.artist, it) }
                .take(3)

            var lastError: Throwable? = null
            for (candidate in orderedCandidates) {
                val resolved = openProviders.resolveStream(candidate)
                if (resolved.isSuccess) {
                    val baseMeta = resolved.getOrThrow()
                    return@coroutineScope Result.success(
                        candidate to baseMeta.copy(
                            isFallback = true,
                            fallbackNote = "Matched full track via ${candidate.provider.displayName}",
                        )
                    )
                }
                lastError = resolved.exceptionOrNull()
            }

            Result.failure(
                lastError ?: IllegalStateException("Tidak ditemukan versi yang cocok di Audius.")
            )
        }
    }

    /**
     * Strict Monochrome lookup for a non-Monochrome track when AudioSourcePriority.MONOCHROME
     * is selected. Never swaps silently to a different song, remix, or cover.
     */
    suspend fun findAndResolveMonochromeMatch(
        track: SwaraTrack,
    ): Result<Pair<SwaraTrack, StreamMetadata>> = withContext(Dispatchers.IO) {
        val cleanTitle = OpenMusicProvidersClient.normalizeMatchText(track.title)
        val cleanArtist = OpenMusicProvidersClient.normalizeArtistText(track.artist)
        val query = "$cleanTitle $cleanArtist".trim().ifBlank { track.title }

        val candidatesRes = withTimeoutOrNull(6_000L) {
            monochromeRepository.searchTracks(query, limit = 10)
        } ?: return@withContext Result.failure(java.io.IOException("Pencarian Monochrome timed out."))

        val candidates = candidatesRes.getOrElse { return@withContext Result.failure(it) }
        val strictMatches = candidates
            .filter {
                OpenMusicProvidersClient.isReliableFallbackMatch(
                    targetTitle = track.title,
                    targetArtist = track.artist,
                    targetDurationSeconds = track.durationSeconds,
                    candidate = it,
                )
            }
            .sortedByDescending { OpenMusicProvidersClient.matchScore(track.title, track.artist, it) }
            .take(2)

        var lastError: Throwable? = null
        for (candidate in strictMatches) {
            val resolved = monochromeRepository.resolveStream(candidate)
            if (resolved.isSuccess) {
                return@withContext Result.success(candidate to resolved.getOrThrow())
            }
            lastError = resolved.exceptionOrNull()
        }
        Result.failure(lastError ?: IllegalStateException("Tidak ditemukan versi yang cocok di Monochrome."))
    }

    suspend fun findAndResolveYouTubeMatch(
        track: SwaraTrack,
        mode: PlaybackEngineMode = PlaybackEngineMode.AUTO,
        onStatus: ((String) -> Unit)? = null,
    ): Result<Pair<SwaraTrack, StreamMetadata>> = withContext(Dispatchers.IO) {
        val cleanTitle = OpenMusicProvidersClient.normalizeMatchText(track.title)
        val cleanArtist = OpenMusicProvidersClient.normalizeArtistText(track.artist)
        val query = "$cleanTitle $cleanArtist".trim().ifBlank { track.title }
        val candidates = withTimeoutOrNull(6_500L) {
            searchTracks(query).getOrNull().orEmpty()
        }.orEmpty()

        val match = OpenMusicProvidersClient.pickBestFallbackMatch(
            targetTitle = track.title,
            targetArtist = track.artist,
            targetDurationSeconds = track.durationSeconds,
            fullCandidates = candidates,
        ) ?: return@withContext Result.failure(
            IllegalStateException("Tidak ditemukan versi yang cocok di YouTube Music.")
        )

        onStatus?.invoke("Beralih ke YouTube Music untuk lagu yang sama…")
        val resolved = extractBestAudioStream(
            videoUrl = match.videoUrl,
            mode = mode,
            onStatus = onStatus,
        )
        resolved.map { meta ->
            match to meta.copy(
                isFallback = true,
                fallbackNote = "Fallback dari ${track.provider.displayName} ke YouTube Music",
            )
        }
    }

    /**
     * Strict Monochrome lookup for a non-Monochrome track when AudioSourcePriority.MONOCHROME
     * is selected. Never swaps silently to a different song, remix, or cover.
     */
    suspend fun findAndResolveMonochromeMatch(
        track: SwaraTrack,
    ): Result<Pair<SwaraTrack, StreamMetadata>> = withContext(Dispatchers.IO) {
        val cleanTitle = OpenMusicProvidersClient.normalizeMatchText(track.title)
        val cleanArtist = OpenMusicProvidersClient.normalizeArtistText(track.artist)
        val query = "$cleanTitle $cleanArtist".trim().ifBlank { track.title }

        val candidatesRes = withTimeoutOrNull(6_000L) {
            monochromeRepository.searchTracks(query, limit = 10)
        } ?: return@withContext Result.failure(java.io.IOException("Pencarian Monochrome timed out."))

        val candidates = candidatesRes.getOrElse { return@withContext Result.failure(it) }
        val strictMatches = candidates
            .filter {
                OpenMusicProvidersClient.isReliableFallbackMatch(
                    targetTitle = track.title,
                    targetArtist = track.artist,
                    targetDurationSeconds = track.durationSeconds,
                    candidate = it,
                )
            }
            .sortedByDescending { OpenMusicProvidersClient.matchScore(track.title, track.artist, it) }
            .take(2)

        var lastError: Throwable? = null
        for (candidate in strictMatches) {
            val resolved = monochromeRepository.resolveStream(candidate)
            if (resolved.isSuccess) {
                return@withContext Result.success(candidate to resolved.getOrThrow())
            }
            lastError = resolved.exceptionOrNull()
        }
        Result.failure(lastError ?: IllegalStateException("Tidak ditemukan versi yang cocok di Monochrome."))
    }

    suspend fun findAndResolveYouTubeMatch(
        track: SwaraTrack,
        mode: PlaybackEngineMode = PlaybackEngineMode.AUTO,
        onStatus: ((String) -> Unit)? = null,
    ): Result<Pair<SwaraTrack, StreamMetadata>> = withContext(Dispatchers.IO) {
        val cleanTitle = OpenMusicProvidersClient.normalizeMatchText(track.title)
        val cleanArtist = OpenMusicProvidersClient.normalizeArtistText(track.artist)
        val query = "$cleanTitle $cleanArtist".trim().ifBlank { track.title }
        val candidates = withTimeoutOrNull(6_500L) {
            searchTracks(query).getOrNull().orEmpty()
        }.orEmpty()

        val match = OpenMusicProvidersClient.pickBestFallbackMatch(
            targetTitle = track.title,
            targetArtist = track.artist,
            targetDurationSeconds = track.durationSeconds,
            fullCandidates = candidates,
        ) ?: return@withContext Result.failure(
            IllegalStateException("Tidak ditemukan versi yang cocok di YouTube Music.")
        )

        onStatus?.invoke("Beralih ke YouTube Music untuk lagu yang sama…")
        val resolved = extractBestAudioStream(
            videoUrl = match.videoUrl,
            mode = mode,
            onStatus = onStatus,
        )
        resolved.map { meta ->
            match to meta.copy(
                isFallback = true,
                fallbackNote = "Fallback dari ${track.provider.displayName} ke YouTube Music",
            )
        }
    }

    suspend fun searchTracks(query: String): Result<List<SwaraTrack>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        val innerTubeXResult = innerTubeXClient.searchMusic(trimmed)
        if (innerTubeXResult.isSuccess) {
            val items = innerTubeXResult.getOrNull().orEmpty()
            if (items.isNotEmpty()) {
                return@withContext Result.success(items)
            }
        }

        val innerTubeResult = innerTubeClient.searchMusic(trimmed)
        if (innerTubeResult.isSuccess) {
            val items = innerTubeResult.getOrNull().orEmpty()
            if (items.isNotEmpty()) {
                return@withContext Result.success(items)
            }
        }

        val newPipeResult = searchTracksWithNewPipe(trimmed)
        if (newPipeResult.isSuccess) {
            val items = newPipeResult.getOrNull().orEmpty()
            if (items.isNotEmpty()) {
                return@withContext Result.success(items)
            }
        }

        val proxyResult = pipedInvidiousClient.searchTracks(trimmed)
        if (proxyResult.isSuccess) {
            val items = proxyResult.getOrNull().orEmpty()
            if (items.isNotEmpty()) {
                return@withContext Result.success(items)
            }
        }

        val fallbackFailure = proxyResult.exceptionOrNull()
            ?: newPipeResult.exceptionOrNull()
            ?: innerTubeResult.exceptionOrNull()
            ?: innerTubeXResult.exceptionOrNull()

        if (fallbackFailure != null) {
            Result.failure(fallbackFailure)
        } else {
            Result.success(emptyList())
        }
    }

    suspend fun extractBestAudioStream(
        videoUrl: String,
        mode: PlaybackEngineMode = PlaybackEngineMode.AUTO,
        skipEngines: Set<PlaybackEngineMode> = emptySet(),
        excludeInnerTubeProfiles: Set<String> = emptySet(),
        preferM4a: Boolean = false,
        onStatus: ((String) -> Unit)? = null,
    ): Result<StreamMetadata> = withContext(Dispatchers.IO) {
        val videoId = SwaraTrack.extractVideoId(videoUrl)

        // Direct web player mode skips remote stream extraction completely
        if (mode == PlaybackEngineMode.WEB_EMBED) {
            return@withContext Result.success(buildWebEmbedMetadata(videoId, videoUrl, isFallback = false, fallbackNote = null))
        }

        // Always try direct ExoPlayer engines thoroughly in AUTO mode — never let a prior
        // track's transient error permanently poison subsequent tracks into Web fallback.
        val orderedEngines = when (mode) {
            PlaybackEngineMode.AUTO -> listOf(
                PlaybackEngineMode.INNERTUBE,
                PlaybackEngineMode.INNERTUBEX,
                PlaybackEngineMode.NEWPIPE,
                PlaybackEngineMode.PIPED_INVIDIOUS,
                PlaybackEngineMode.WEB_EMBED,
            )
            PlaybackEngineMode.INNERTUBEX -> listOf(PlaybackEngineMode.INNERTUBEX)
            PlaybackEngineMode.INNERTUBE -> listOf(PlaybackEngineMode.INNERTUBE)
            PlaybackEngineMode.NEWPIPE -> listOf(PlaybackEngineMode.NEWPIPE)
            PlaybackEngineMode.PIPED_INVIDIOUS -> listOf(PlaybackEngineMode.PIPED_INVIDIOUS)
            PlaybackEngineMode.WEB_EMBED -> listOf(PlaybackEngineMode.WEB_EMBED)
        }.filterNot { it in skipEngines }

        var lastReason: String? = null
        var attemptedAnyDirect = false

        for (engine in orderedEngines) {
            when (engine) {
                PlaybackEngineMode.INNERTUBE -> {
                    attemptedAnyDirect = true
                    onStatus?.invoke("Mencoba InnerTube…")
                    val res = withTimeoutOrNull(INNERTUBE_TIMEOUT_MS) {
                        innerTubeClient.extractBestAudioStream(
                            videoUrl = videoUrl,
                            excludeProfiles = excludeInnerTubeProfiles,
                            preferM4a = preferM4a,
                            onStatus = onStatus,
                        )
                    } ?: Result.failure(java.io.IOException("InnerTube timed out"))
                    if (res.isSuccess) {
                        currentSession()?.clearDirectExtractionBlock()
                        return@withContext res
                    }
                    lastReason = summarizeError(res.exceptionOrNull()?.localizedMessage) ?: lastReason
                }
                PlaybackEngineMode.INNERTUBEX -> {
                    attemptedAnyDirect = true
                    onStatus?.invoke("Mencoba InnerTubeX…")
                    val res = withTimeoutOrNull(INNERTUBEX_TIMEOUT_MS) {
                        innerTubeXClient.extractBestAudioStream(videoUrl)
                    } ?: Result.failure(java.io.IOException("InnerTubeX timed out"))
                    if (res.isSuccess) {
                        currentSession()?.clearDirectExtractionBlock()
                        return@withContext res
                    }
                    lastReason = summarizeError(res.exceptionOrNull()?.localizedMessage) ?: lastReason
                }
                PlaybackEngineMode.NEWPIPE -> {
                    attemptedAnyDirect = true
                    onStatus?.invoke("Mencoba NewPipe…")
                    val res = withTimeoutOrNull(NEWPIPE_TIMEOUT_MS) {
                        extractBestAudioWithNewPipe(videoUrl)
                    } ?: Result.failure(java.io.IOException("NewPipe timed out"))
                    if (res.isSuccess) {
                        val meta = res.getOrThrow()
                        return@withContext Result.success(
                            meta.copy(
                                isFallback = mode == PlaybackEngineMode.AUTO && lastReason != null,
                                fallbackNote = if (mode == PlaybackEngineMode.AUTO) lastReason else null,
                            )
                        )
                    }
                    lastReason = summarizeError(res.exceptionOrNull()?.localizedMessage) ?: lastReason
                }
                PlaybackEngineMode.PIPED_INVIDIOUS -> {
                    attemptedAnyDirect = true
                    onStatus?.invoke("Mencoba Piped/Invidious…")
                    val res = withTimeoutOrNull(PIPED_TIMEOUT_MS) {
                        pipedInvidiousClient.extractBestAudioStream(videoUrl)
                    } ?: Result.failure(java.io.IOException("Piped/Invidious timed out"))
                    if (res.isSuccess) {
                        val meta = res.getOrThrow()
                        return@withContext Result.success(
                            meta.copy(
                                isFallback = mode == PlaybackEngineMode.AUTO,
                                fallbackNote = if (mode == PlaybackEngineMode.AUTO) lastReason else null,
                            )
                        )
                    }
                    lastReason = summarizeError(res.exceptionOrNull()?.localizedMessage) ?: lastReason
                }
                PlaybackEngineMode.WEB_EMBED -> {
                    onStatus?.invoke("Beralih ke Web Player…")
                    val note = when {
                        !lastReason.isNullOrBlank() -> lastReason
                        attemptedAnyDirect -> "Direct audio streams unavailable"
                        else -> null
                    }
                    return@withContext Result.success(
                        buildWebEmbedMetadata(
                            videoId = videoId,
                            videoUrl = videoUrl,
                            isFallback = mode == PlaybackEngineMode.AUTO,
                            fallbackNote = note,
                        )
                    )
                }
                PlaybackEngineMode.AUTO -> Unit
            }
        }

        Result.failure(
            IllegalStateException(
                lastReason ?: "Could not resolve an audio stream with the selected engine."
            )
        )
    }

    fun buildWebEmbedMetadata(
        videoId: String,
        videoUrl: String,
        isFallback: Boolean,
        fallbackNote: String?,
    ): StreamMetadata {
        return StreamMetadata(
            streamUrl = "https://m.youtube.com/watch?v=$videoId",
            codec = "Web Audio",
            badgeCodec = "WEB",
            sampleRate = "Adaptive",
            badgeSampleRate = "Watch",
            bitrate = "Adaptive",
            bitrateKbps = 0,
            channelType = "Stereo",
            containerFormat = "YouTube Mobile Watch Player",
            sourceId = videoId,
            videoUrl = videoUrl,
            itag = 0,
            extractionSource = "YouTube Web Player",
            playerKind = ActivePlayerKind.WEB_EMBED,
            isFallback = isFallback,
            fallbackNote = fallbackNote,
        )
    }

    private fun currentSession(): YouTubeSessionManager? =
        sessionManager ?: YouTubeSessionManager.sharedSessionManager

    private fun summarizeError(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return when {
            raw.contains("not a bot", ignoreCase = true) || raw.contains("LOGIN_REQUIRED", ignoreCase = true) ->
                "YouTube bot check triggered (auto-rotating active proxies)"
            raw.contains("HTTP 500", ignoreCase = true) ->
                "Public server failed for this track (HTTP 500). Try another source or retry."
            raw.contains("429", ignoreCase = true) ->
                "Proxy instance rate-limited (HTTP 429) — retrying next server"
            raw.contains("busy or unavailable", ignoreCase = true) ->
                "All active Piped/Invidious instances are busy right now"
            raw.contains("403", ignoreCase = true) -> "Stream returned HTTP 403"
            raw.contains("timeout", ignoreCase = true) -> "Connection timed out"
            else -> raw.take(110)
        }
    }

    private fun searchTracksWithNewPipe(query: String): Result<List<SwaraTrack>> = runCatching {
        ensureInitialized()
        val searchExtractor = ServiceList.YouTube.getSearchExtractor(query)
        searchExtractor.fetchPage()

        searchExtractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .filter { it.duration > 0 }
            .map { item ->
                val bestThumb = item.thumbnails
                    .maxByOrNull { it.width.coerceAtLeast(1) * it.height.coerceAtLeast(1) }
                    ?.url
                    .orEmpty()
                SwaraTrack(
                    videoUrl = item.url,
                    title = item.name.orEmpty().ifBlank { "Untitled Track" },
                    artist = item.uploaderName.orEmpty().ifBlank { "Unknown Artist" },
                    durationSeconds = item.duration,
                    thumbnailUrl = normalizeThumbnailUrl(bestThumb, item.url),
                    viewCount = item.viewCount,
                )
            }
    }

    private fun extractBestAudioWithNewPipe(videoUrl: String): Result<StreamMetadata> = runCatching {
        ensureInitialized()
        val extractor = ServiceList.YouTube.getStreamExtractor(videoUrl)
        extractor.fetchPage()

        val audioStreams = extractor.audioStreams.filter { !it.content.isNullOrBlank() }
        require(audioStreams.isNotEmpty()) { "No audio streams available for this track." }

        val opusStream = audioStreams
            .filter { it.format == MediaFormat.WEBMA_OPUS }
            .maxByOrNull { effectiveBitrate(it) }

        val m4aStream = audioStreams
            .filter { it.format == MediaFormat.M4A }
            .maxByOrNull { effectiveBitrate(it) }

        val fallbackStream = audioStreams.maxByOrNull { effectiveBitrate(it) }

        val selected = opusStream ?: m4aStream ?: fallbackStream
            ?: error("No playable audio stream found.")

        val isOpus = selected.format == MediaFormat.WEBMA_OPUS
        val isM4a = selected.format == MediaFormat.M4A

        val bitrateKbps = effectiveBitrate(selected).let { raw ->
            when {
                raw > 1000 -> raw / 1000
                raw > 0 -> raw
                isOpus -> 141
                else -> 128
            }
        }

        val codecLabel = when {
            isOpus -> ".Opus"
            isM4a -> ".M4A"
            else -> ".${selected.format?.suffix?.uppercase() ?: "AUDIO"}"
        }

        val badgeCodec = when {
            isOpus -> "OPUS"
            isM4a -> "M4A"
            else -> selected.format?.name ?: "AUDIO"
        }

        val sampleRate = if (isOpus) "48 kHz" else "44.1 kHz"
        val badgeSampleRate = if (isOpus) "48,0 kHz" else "44,1 kHz"
        val containerFormat = when {
            isOpus -> "WebM / Opus"
            isM4a -> "MPEG-4 / AAC"
            else -> selected.format?.name ?: "Audio Stream"
        }

        val sourceId = runCatching { extractor.id }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: SwaraTrack.extractVideoId(videoUrl)

        StreamMetadata(
            streamUrl = selected.content,
            codec = codecLabel,
            badgeCodec = badgeCodec,
            sampleRate = sampleRate,
            badgeSampleRate = badgeSampleRate,
            bitrate = "$bitrateKbps kbps",
            bitrateKbps = bitrateKbps,
            channelType = "Stereo",
            containerFormat = containerFormat,
            sourceId = sourceId,
            videoUrl = videoUrl,
            itag = selected.itag,
            extractionSource = "NewPipeExtractor",
            playerKind = ActivePlayerKind.EXOPLAYER,
        )
    }

    private fun effectiveBitrate(stream: AudioStream): Int {
        return if (stream.averageBitrate > 0) stream.averageBitrate else stream.bitrate
    }

    private fun extractBestVideoWithNewPipe(videoUrl: String): Result<VideoStreamInfo> = runCatching {
        ensureInitialized()
        val extractor = ServiceList.YouTube.getStreamExtractor(videoUrl)
        extractor.fetchPage()

        val allVideos: List<VideoStream> = (extractor.videoOnlyStreams + extractor.videoStreams)
            .filter { !it.content.isNullOrBlank() && it.content.startsWith("https://") }
        require(allVideos.isNotEmpty()) { "No direct video stream available via NewPipe." }

        val selected = allVideos.sortedWith(
            compareBy<VideoStream>(
                { if (it.format == MediaFormat.MPEG_4) 0 else 1 },
                {
                    val h = it.height
                    when {
                        h in 360..720 -> 0
                        h in 240..1080 -> 1
                        else -> 2
                    }
                },
                { kotlin.math.abs(it.height - 480) },
            )
        ).first()

        VideoStreamInfo(
            url = selected.content,
            qualityLabel = selected.resolution.ifBlank { "${selected.height}p" },
            source = "NewPipeExtractor",
        )
    }

    private fun normalizeThumbnailUrl(rawUrl: String, videoUrl: String): String {
        if (rawUrl.startsWith("https://")) return rawUrl
        if (rawUrl.startsWith("http://")) return rawUrl.replaceFirst("http://", "https://")
        val id = SwaraTrack.extractVideoId(videoUrl)
        return if (id.isNotBlank()) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else rawUrl
    }

    companion object {
        private const val INNERTUBE_TIMEOUT_MS = 16_000L
        private const val INNERTUBEX_TIMEOUT_MS = 13_000L
        private const val NEWPIPE_TIMEOUT_MS = 10_000L
        private const val PIPED_TIMEOUT_MS = 10_000L

        @Volatile
        private var initialized = false

        fun ensureInitialized() {
            if (!initialized) {
                synchronized(this) {
                    if (!initialized) {
                        NewPipe.init(OkHttpDownloader.instance, Localization.DEFAULT)
                        initialized = true
                    }
                }
            }
        }
    }
}
