package com.example.data.network

import com.example.model.ActivePlayerKind
import com.example.model.PlaybackEngineMode
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/**
 * Multi-engine YouTube audio repository supporting:
 * 1) InnerTube API (with visitorData + optional WebView session cookies)
 * 2) NewPipeExtractor
 * 3) Piped & Invidious rotating public instances
 * 4) Embedded YT.Player WebView metadata fallback (handled by PlayerViewModel)
 */
class YouTubeAudioRepository(
    private val sessionManager: YouTubeSessionManager? = null,
    private val innerTubeClient: InnerTubeClient = InnerTubeClient(sessionManager = sessionManager),
    private val pipedInvidiousClient: PipedInvidiousClient = PipedInvidiousClient(),
) {

    init {
        ensureInitialized()
    }

    suspend fun searchTracks(query: String): Result<List<SwaraTrack>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        val innerTubeResult = innerTubeClient.searchMusic(trimmed)
        if (innerTubeResult.isSuccess) {
            val items = innerTubeResult.getOrNull().orEmpty()
            if (items.isNotEmpty()) {
                return@withContext Result.success(items)
            }
        }

        searchTracksWithNewPipe(trimmed)
    }

    suspend fun extractBestAudioStream(
        videoUrl: String,
        mode: PlaybackEngineMode = PlaybackEngineMode.AUTO,
        skipEngines: Set<PlaybackEngineMode> = emptySet(),
    ): Result<StreamMetadata> = withContext(Dispatchers.IO) {
        val videoId = SwaraTrack.extractVideoId(videoUrl)

        // Direct web player mode skips remote stream extraction completely
        if (mode == PlaybackEngineMode.WEB_EMBED) {
            return@withContext Result.success(buildWebEmbedMetadata(videoId, videoUrl, isFallback = false, fallbackNote = null))
        }

        // Fast-path: if bot-check was already detected on this session/IP in AUTO mode,
        // jump directly to the Watch-Page Web Player instead of stalling 10-30s per track.
        if (mode == PlaybackEngineMode.AUTO && currentSession()?.isDirectExtractionBlocked() == true) {
            return@withContext Result.success(
                buildWebEmbedMetadata(
                    videoId = videoId,
                    videoUrl = videoUrl,
                    isFallback = true,
                    fallbackNote = "YouTube bot check active • Fast jump to Web Player",
                )
            )
        }

        val orderedEngines = when (mode) {
            PlaybackEngineMode.AUTO -> listOf(
                PlaybackEngineMode.INNERTUBE,
                PlaybackEngineMode.NEWPIPE,
                PlaybackEngineMode.PIPED_INVIDIOUS,
                PlaybackEngineMode.WEB_EMBED,
            )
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
                    val res = innerTubeClient.extractBestAudioStream(videoUrl)
                    if (res.isSuccess) {
                        return@withContext res
                    }
                    val rawErr = res.exceptionOrNull()?.localizedMessage
                    lastReason = summarizeError(rawErr)
                    if (mode == PlaybackEngineMode.AUTO && isBotCheckError(rawErr)) {
                        currentSession()?.markDirectExtractionBlocked()
                        return@withContext Result.success(
                            buildWebEmbedMetadata(
                                videoId = videoId,
                                videoUrl = videoUrl,
                                isFallback = true,
                                fallbackNote = "Bot check detected • Fast jump to Web Player",
                            )
                        )
                    }
                }
                PlaybackEngineMode.NEWPIPE -> {
                    attemptedAnyDirect = true
                    val res = extractBestAudioWithNewPipe(videoUrl)
                    if (res.isSuccess) {
                        val meta = res.getOrThrow()
                        return@withContext Result.success(
                            meta.copy(
                                isFallback = mode == PlaybackEngineMode.AUTO && lastReason != null,
                                fallbackNote = if (mode == PlaybackEngineMode.AUTO) lastReason else null,
                            )
                        )
                    }
                    val rawErr = res.exceptionOrNull()?.localizedMessage
                    lastReason = summarizeError(rawErr) ?: lastReason
                    if (mode == PlaybackEngineMode.AUTO && isBotCheckError(rawErr)) {
                        currentSession()?.markDirectExtractionBlocked()
                        return@withContext Result.success(
                            buildWebEmbedMetadata(
                                videoId = videoId,
                                videoUrl = videoUrl,
                                isFallback = true,
                                fallbackNote = "Bot check detected • Fast jump to Web Player",
                            )
                        )
                    }
                }
                PlaybackEngineMode.PIPED_INVIDIOUS -> {
                    attemptedAnyDirect = true
                    val res = pipedInvidiousClient.extractBestAudioStream(videoUrl)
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
                PlaybackEngineMode.WEB_EMBED -> {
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

    private fun isBotCheckError(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return raw.contains("not a bot", ignoreCase = true) ||
            raw.contains("LOGIN_REQUIRED", ignoreCase = true) ||
            raw.contains("confirm you're not", ignoreCase = true)
    }

    private fun summarizeError(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return when {
            raw.contains("not a bot", ignoreCase = true) || raw.contains("LOGIN_REQUIRED", ignoreCase = true) ->
                "YouTube bot check triggered (sign in or fallback active)"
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

    private fun normalizeThumbnailUrl(rawUrl: String, videoUrl: String): String {
        if (rawUrl.startsWith("https://")) return rawUrl
        if (rawUrl.startsWith("http://")) return rawUrl.replaceFirst("http://", "https://")
        val id = SwaraTrack.extractVideoId(videoUrl)
        return if (id.isNotBlank()) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else rawUrl
    }

    companion object {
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
