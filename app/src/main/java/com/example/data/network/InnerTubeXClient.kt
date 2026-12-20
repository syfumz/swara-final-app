package com.example.data.network

import com.example.model.ActivePlayerKind
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

/**
 * Adapter around the official MetrolistGroup/innertubex library (JitPack v0.13.2).
 * Keeps all InnerTubeX/Ktor networking isolated so Swara's existing OkHttp, NewPipeExtractor,
 * Piped/Invidious, and Web Player fallbacks remain completely unaffected.
 */
class InnerTubeXClient(
    private val sessionManager: YouTubeSessionManager? = null,
) {
    private val httpClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000L
                requestTimeoutMillis = 18_000L
                socketTimeoutMillis = 15_000L
            }
            followRedirects = true
        }
    }

    private val innerTube: InnerTube by lazy {
        InnerTube(httpClient = httpClient)
    }

    private val extractor: InnerTubeExtractor by lazy {
        val configStore = RemotePlayerConfigStore(
            httpClient = httpClient,
            repository = PlayerConfigRepository.disabled(),
        )
        val cipher = YouTubeCipherService(httpClient, configStore)
        val configParser = YtConfigParserImpl(
            httpClient = httpClient,
            innerTube = innerTube,
            remotePlayerConfigStore = configStore,
            cipherService = cipher,
        )
        InnerTubeExtractor(
            configParser = configParser,
            cipherService = cipher,
            innerTube = innerTube,
        )
    }

    private fun currentSession(): YouTubeSessionManager? =
        sessionManager ?: YouTubeSessionManager.sharedSessionManager

    private fun syncSessionCookie() {
        val session = currentSession()
        val cookies = session?.getYouTubeCookies().orEmpty()
        runCatching {
            innerTube.cookie = cookies.takeIf { it.isNotBlank() }
        }
    }

    suspend fun searchMusic(query: String): Result<List<SwaraTrack>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        try {
            syncSessionCookie()

            val songResponseText = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                innerTube.search(
                    client = YouTubeClient.WEB_REMIX,
                    query = trimmed,
                    params = SONGS_SEARCH_PARAMS,
                ).bodyAsText()
            }

            if (!songResponseText.isNullOrBlank()) {
                val songTracks = parseSearchJson(songResponseText, isMusic = true)
                if (songTracks.isNotEmpty()) {
                    return@withContext Result.success(songTracks)
                }
            }

            val broadMusicText = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                innerTube.search(
                    client = YouTubeClient.WEB_REMIX,
                    query = trimmed,
                ).bodyAsText()
            }

            if (!broadMusicText.isNullOrBlank()) {
                val musicTracks = parseSearchJson(broadMusicText, isMusic = true)
                if (musicTracks.isNotEmpty()) {
                    return@withContext Result.success(musicTracks)
                }
            }

            val webText = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                innerTube.search(
                    client = YouTubeClient.WEB,
                    query = trimmed,
                ).bodyAsText()
            }

            if (!webText.isNullOrBlank()) {
                val webTracks = parseSearchJson(webText, isMusic = false)
                if (webTracks.isNotEmpty()) {
                    return@withContext Result.success(webTracks)
                }
            }

            Result.failure(IOException("InnerTubeX search returned no tracks."))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun extractBestAudioStream(videoUrl: String): Result<StreamMetadata> =
        withContext(Dispatchers.IO) {
            val videoId = SwaraTrack.extractVideoId(videoUrl)
            if (videoId.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Invalid YouTube video ID."))
            }

            try {
                syncSessionCookie()

                val extracted = withTimeoutOrNull(EXTRACT_TIMEOUT_MS) {
                    extractor.extract(
                        videoId = videoId,
                        hints = ContentHints(wantVideo = false),
                        audioQuality = AudioQuality.AUTO,
                    )
                } ?: return@withContext Result.failure(
                    IOException("InnerTubeX returned no playable audio stream.")
                )

                val streamUrl = extracted.audioUrl.trim()
                if (!streamUrl.startsWith("https://") || isWatchPageUrl(streamUrl)) {
                    return@withContext Result.failure(
                        IOException("InnerTubeX did not return a direct HTTPS audio URL.")
                    )
                }

                val mime = extracted.mimeType.orEmpty()
                val codecs = extracted.codecs.orEmpty()
                val isOpus = mime.contains("opus", ignoreCase = true) ||
                    codecs.contains("opus", ignoreCase = true) ||
                    mime.contains("webm", ignoreCase = true)
                val isM4a = mime.contains("mp4", ignoreCase = true) ||
                    codecs.contains("mp4a", ignoreCase = true)

                val rawBitrate = extracted.bitrate ?: 0
                val bitrateKbps = when {
                    rawBitrate > 1000 -> rawBitrate / 1000
                    rawBitrate > 0 -> rawBitrate
                    isOpus -> 141
                    else -> 128
                }

                val sampleRateHz = extracted.sampleRate
                val (sampleRate, badgeSampleRate) = when {
                    sampleRateHz == 48000 -> "48 kHz" to "48,0 kHz"
                    sampleRateHz == 44100 -> "44.1 kHz" to "44,1 kHz"
                    sampleRateHz != null && sampleRateHz > 0 -> {
                        val khz = sampleRateHz / 1000.0
                        val formatted = if (khz % 1.0 == 0.0) {
                            "${khz.toInt()} kHz"
                        } else {
                            String.format(Locale.US, "%.1f kHz", khz)
                        }
                        formatted to formatted.replace('.', ',')
                    }
                    isOpus -> "48 kHz" to "48,0 kHz"
                    else -> "44.1 kHz" to "44,1 kHz"
                }

                val codecLabel = when {
                    isOpus -> ".Opus"
                    isM4a -> ".M4A"
                    else -> ".Audio"
                }
                val badgeCodec = when {
                    isOpus -> "OPUS"
                    isM4a -> "M4A"
                    else -> "AUDIO"
                }
                val containerFormat = when {
                    isOpus -> "WebM / Opus"
                    isM4a -> "MPEG-4 / AAC"
                    mime.isNotBlank() -> mime.substringBefore(";")
                    else -> "Audio Stream"
                }

                val userAgent = extracted.headers.entries
                    .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                    ?.value
                    .orEmpty()

                currentSession()?.clearDirectExtractionBlock()

                Result.success(
                    StreamMetadata(
                        streamUrl = streamUrl,
                        codec = codecLabel,
                        badgeCodec = badgeCodec,
                        sampleRate = sampleRate,
                        badgeSampleRate = badgeSampleRate,
                        bitrate = "$bitrateKbps kbps",
                        bitrateKbps = bitrateKbps,
                        channelType = "Stereo",
                        containerFormat = containerFormat,
                        sourceId = extracted.videoId.ifBlank { videoId },
                        videoUrl = videoUrl,
                        itag = extracted.itag,
                        extractionSource = "InnerTubeX • ${extracted.clientName}",
                        userAgent = userAgent,
                        playerKind = ActivePlayerKind.EXOPLAYER,
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    fun close() {
        runCatching { innerTube.close() }
        runCatching { httpClient.close() }
    }

    private fun isWatchPageUrl(url: String): Boolean {
        return url.contains("://www.youtube.com/watch", ignoreCase = true) ||
            url.contains("://m.youtube.com/watch", ignoreCase = true) ||
            url.contains("://music.youtube.com/watch", ignoreCase = true)
    }

    private fun parseSearchJson(raw: String, isMusic: Boolean): List<SwaraTrack> {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val tracks = mutableListOf<SwaraTrack>()
        if (isMusic) {
            collectMusicListItems(json, tracks)
        } else {
            collectVideoRenderers(json, tracks)
        }
        return tracks.distinctBy { it.videoUrl }
    }

    private fun collectMusicListItems(node: Any?, out: MutableList<SwaraTrack>) {
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("musicResponsiveListItemRenderer")
                if (renderer != null) {
                    parseMusicResponsiveListItem(renderer)?.let { out.add(it) }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key != "musicResponsiveListItemRenderer") {
                        collectMusicListItems(node.opt(key), out)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectMusicListItems(node.opt(i), out)
                }
            }
        }
    }

    private fun parseMusicResponsiveListItem(renderer: JSONObject): SwaraTrack? {
        val videoId = renderer.optJSONObject("playlistItemData")?.optString("videoId")
            ?.takeIf { it.isNotBlank() }
            ?: renderer.optJSONObject("overlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
            ?: return null

        val flexColumns = renderer.optJSONArray("flexColumns") ?: return null
        val title = flexColumns.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.let(::extractRunsText)
            ?.takeIf { it.isNotBlank() }
            ?: return null

        val secondRuns = flexColumns.optJSONObject(1)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")

        var artist = "Unknown Artist"
        var album = ""
        var durationSeconds = 0L

        if (secondRuns != null) {
            val parts = mutableListOf<String>()
            for (i in 0 until secondRuns.length()) {
                val text = secondRuns.optJSONObject(i)?.optString("text", "")?.trim().orEmpty()
                if (text.isBlank() || text == "•" || text == "·" || text == "&") continue
                parts.add(text)
            }
            val filteredParts = parts.filterNot {
                it.equals("Song", true) || it.equals("Video", true) || it.equals("Episode", true)
            }
            val durationPart = filteredParts.lastOrNull { DURATION_REGEX.matches(it) }
            if (durationPart != null) {
                durationSeconds = parseDurationToSeconds(durationPart)
            }
            val metaParts = filteredParts.filterNot {
                DURATION_REGEX.matches(it) || it.contains("views", true) || it.contains("plays", true)
            }
            if (metaParts.isNotEmpty()) artist = metaParts[0]
            if (metaParts.size >= 2) album = metaParts[1]
        }

        if (durationSeconds <= 0L) {
            val fixedCols = renderer.optJSONArray("fixedColumns")
            val fixedText = fixedCols?.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                ?.optJSONObject("text")
                ?.let(::extractRunsText)
                .orEmpty()
            durationSeconds = parseDurationToSeconds(fixedText)
        }

        val thumbnails = renderer.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")

        val bestThumb = upgradeGoogleArtwork(selectBestThumbnail(thumbnails), videoId)

        return SwaraTrack(
            videoUrl = "https://www.youtube.com/watch?v=$videoId",
            title = title,
            artist = artist,
            durationSeconds = durationSeconds,
            thumbnailUrl = bestThumb,
            album = album,
        )
    }

    private fun collectVideoRenderers(node: Any?, out: MutableList<SwaraTrack>) {
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("videoRenderer")
                if (renderer != null) {
                    parseVideoRenderer(renderer)?.let { out.add(it) }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key != "videoRenderer") {
                        collectVideoRenderers(node.opt(key), out)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideoRenderers(node.opt(i), out)
                }
            }
        }
    }

    private fun parseVideoRenderer(renderer: JSONObject): SwaraTrack? {
        val videoId = renderer.optString("videoId", "").takeIf { it.isNotBlank() } ?: return null
        val title = renderer.optJSONObject("title")?.let(::extractRunsText)?.takeIf { it.isNotBlank() } ?: return null
        val artist = renderer.optJSONObject("ownerText")?.let(::extractRunsText)
            ?.takeIf { it.isNotBlank() }
            ?: renderer.optJSONObject("longBylineText")?.let(::extractRunsText)
            ?: "Unknown Artist"
        val lengthText = renderer.optJSONObject("lengthText")?.optString("simpleText", "").orEmpty()
        val durationSeconds = parseDurationToSeconds(lengthText)
        if (durationSeconds <= 0L) return null
        val thumbnails = renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumb = selectBestThumbnail(thumbnails).ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }

        return SwaraTrack(
            videoUrl = "https://www.youtube.com/watch?v=$videoId",
            title = title,
            artist = artist,
            durationSeconds = durationSeconds,
            thumbnailUrl = thumb,
        )
    }

    private fun extractRunsText(textObj: JSONObject): String {
        val simple = textObj.optString("simpleText", "")
        if (simple.isNotBlank()) return simple
        val runs = textObj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text", "").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun selectBestThumbnail(thumbnails: JSONArray?): String {
        if (thumbnails == null || thumbnails.length() == 0) return ""
        var bestUrl = ""
        var bestArea = -1
        for (i in 0 until thumbnails.length()) {
            val obj = thumbnails.optJSONObject(i) ?: continue
            val url = obj.optString("url", "")
            val area = obj.optInt("width", 1) * obj.optInt("height", 1)
            if (url.isNotBlank() && area >= bestArea) {
                bestArea = area
                bestUrl = url
            }
        }
        return if (bestUrl.startsWith("http://")) bestUrl.replaceFirst("http://", "https://") else bestUrl
    }

    private fun upgradeGoogleArtwork(rawUrl: String, videoId: String): String {
        if (rawUrl.isBlank()) {
            return "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        }
        return if (rawUrl.contains("googleusercontent.com") && rawUrl.contains("=w")) {
            rawUrl.substringBefore("=w") + "=w544-h544-l90-rj"
        } else {
            rawUrl
        }
    }

    private fun parseDurationToSeconds(raw: String): Long {
        val clean = raw.trim()
        if (!DURATION_REGEX.matches(clean)) return 0L
        val segments = clean.split(":").mapNotNull { it.toLongOrNull() }
        return when (segments.size) {
            2 -> segments[0] * 60L + segments[1]
            3 -> segments[0] * 3600L + segments[1] * 60L + segments[2]
            else -> 0L
        }
    }

    companion object {
        private val DURATION_REGEX = Regex("""^\d{1,2}:\d{2}(:\d{2})?$""")
        private const val SONGS_SEARCH_PARAMS = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"
        private const val SEARCH_TIMEOUT_MS = 14_000L
        private const val EXTRACT_TIMEOUT_MS = 22_000L
    }
}
