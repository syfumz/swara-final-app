package com.example.data.network

import com.example.model.ActivePlayerKind
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.model.VideoStreamInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

/**
 * Custom YouTube / YouTube Music InnerTube API client with:
 * - Automatic fresh visitorData injection (reduces bot challenges)
 * - Optional signed-in WebView cookie + SAPISIDHASH Authorization header
 * - Multi-client rotation (ANDROID_VR, IOS, TVHTML5_SIMPLY_EMBEDDED_PLAYER, WEB_EMBEDDED_PLAYER, MWEB, ANDROID)
 */
class InnerTubeClient(
    private val client: okhttp3.OkHttpClient = OkHttpDownloader.sharedClient,
    private val sessionManager: YouTubeSessionManager? = null,
) {
    private val fastPlayerClient: okhttp3.OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(3500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(4500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .writeTimeout(4500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
    }

    data class ClientProfile(
        val name: String,
        val version: String,
        val clientNameHeader: String,
        val userAgent: String,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null,
        val androidSdkVersion: Int? = null,
        val embedUrl: String? = null,
        val host: String = "www.youtube.com",
        val allowAuthHeaders: Boolean = true,
    )

    suspend fun searchMusic(query: String): Result<List<SwaraTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@runCatching emptyList()

            val visitorData = currentSession()?.getOrFetchVisitorData(client)

            val webRemixResult = runCatching { searchWebRemix(trimmed, visitorData) }.getOrNull().orEmpty()
            if (webRemixResult.isNotEmpty()) {
                return@runCatching webRemixResult
            }

            val webResult = runCatching { searchYouTubeWeb(trimmed, visitorData) }.getOrNull().orEmpty()
            if (webResult.isNotEmpty()) {
                return@runCatching webResult
            }

            error("InnerTube search returned no tracks.")
        }
    }

    private fun searchWebRemix(query: String, visitorData: String?): List<SwaraTrack> {
        val bodyJson = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", WEB_REMIX_VERSION)
                    put("hl", "en")
                    put("gl", "US")
                    visitorData?.let { put("visitorData", it) }
                })
            })
            put("query", query)
            put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D")
        }

        val headers = buildMutableHeaders(
            origin = "https://music.youtube.com",
            clientNameHeader = "67",
            clientVersion = WEB_REMIX_VERSION,
            visitorData = visitorData,
            includeAuth = true,
        )

        val responseJson = executePost(
            url = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
            body = bodyJson,
            userAgent = WEB_USER_AGENT,
            extraHeaders = headers,
        )

        val tracks = mutableListOf<SwaraTrack>()
        collectMusicListItems(responseJson, tracks)
        if (tracks.isNotEmpty()) {
            return tracks.distinctBy { it.videoUrl }
        }

        bodyJson.remove("params")
        val fallbackJson = executePost(
            url = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
            body = bodyJson,
            userAgent = WEB_USER_AGENT,
            extraHeaders = headers,
        )
        collectMusicListItems(fallbackJson, tracks)
        return tracks.distinctBy { it.videoUrl }
    }

    private fun searchYouTubeWeb(query: String, visitorData: String?): List<SwaraTrack> {
        val bodyJson = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB")
                    put("clientVersion", WEB_VERSION)
                    put("hl", "en")
                    put("gl", "US")
                    visitorData?.let { put("visitorData", it) }
                })
            })
            put("query", query)
        }

        val headers = buildMutableHeaders(
            origin = "https://www.youtube.com",
            clientNameHeader = "1",
            clientVersion = WEB_VERSION,
            visitorData = visitorData,
            includeAuth = true,
        )

        val responseJson = executePost(
            url = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
            body = bodyJson,
            userAgent = WEB_USER_AGENT,
            extraHeaders = headers,
        )

        val tracks = mutableListOf<SwaraTrack>()
        collectVideoRenderers(responseJson, tracks)
        return tracks.distinctBy { it.videoUrl }
    }

    suspend fun extractBestAudioStream(
        videoUrl: String,
        excludeProfiles: Set<String> = emptySet(),
        preferM4a: Boolean = false,
        onStatus: ((String) -> Unit)? = null,
    ): Result<StreamMetadata> =
        withContext(Dispatchers.IO) {
            runCatching {
                val videoId = SwaraTrack.extractVideoId(videoUrl)
                require(videoId.isNotBlank()) { "Invalid YouTube video ID." }

                val session = currentSession()
                val isSignedIn = session?.isSignedIn?.value == true
                val visitorData = session?.getOrFetchVisitorData(client)
                val errors = mutableListOf<String>()

                val profiles = orderedPlayerProfiles(isSignedIn = isSignedIn)
                    .filterNot { it.name in excludeProfiles }

                for (profile in profiles) {
                    onStatus?.invoke("Mencoba InnerTube (${profile.name})…")
                    try {
                        val metadata = fetchPlayerStream(
                            videoId = videoId,
                            videoUrl = videoUrl,
                            profile = profile,
                            visitorData = visitorData,
                            preferM4a = preferM4a,
                        )
                        if (metadata != null) {
                            session?.clearDirectExtractionBlock()
                            return@runCatching metadata
                        }
                    } catch (e: Throwable) {
                        val msg = e.localizedMessage ?: profile.name
                        errors.add(msg)
                    }
                }

                throw IOException(
                    errors.lastOrNull() ?: "InnerTube player returned no direct audio stream."
                )
            }
        }

    suspend fun extractBestVideoStream(videoUrl: String): Result<VideoStreamInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val videoId = SwaraTrack.extractVideoId(videoUrl)
                require(videoId.isNotBlank()) { "Invalid YouTube video ID." }

                val session = currentSession()
                val isSignedIn = session?.isSignedIn?.value == true
                val visitorData = session?.getOrFetchVisitorData(client)
                var lastError: Throwable? = null

                for (profile in orderedPlayerProfiles(isSignedIn = isSignedIn)) {
                    try {
                        val videoInfo = fetchPlayerVideoStream(videoId, profile, visitorData)
                        if (videoInfo != null) {
                            session?.clearDirectExtractionBlock()
                            return@runCatching videoInfo
                        }
                    } catch (e: Throwable) {
                        lastError = e
                    }
                }

                throw lastError ?: IOException("No direct video stream available from InnerTube.")
            }
        }

    private fun fetchPlayerStream(
        videoId: String,
        videoUrl: String,
        profile: ClientProfile,
        visitorData: String?,
        preferM4a: Boolean = false,
    ): StreamMetadata? {
        val clientObj = JSONObject().apply {
            put("clientName", profile.name)
            put("clientVersion", profile.version)
            put("hl", "en")
            put("gl", "US")
            profile.deviceMake?.let { put("deviceMake", it) }
            profile.deviceModel?.let { put("deviceModel", it) }
            profile.osName?.let { put("osName", it) }
            profile.osVersion?.let { put("osVersion", it) }
            profile.androidSdkVersion?.let { put("androidSdkVersion", it) }
            put("userAgent", profile.userAgent)
            visitorData?.let { put("visitorData", it) }
        }

        val contextObj = JSONObject().apply {
            put("client", clientObj)
            if (profile.embedUrl != null) {
                put("thirdParty", JSONObject().apply {
                    put("embedUrl", profile.embedUrl)
                })
            }
        }

        val bodyJson = JSONObject().apply {
            put("context", contextObj)
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val headers = buildMutableHeaders(
            origin = "https://${profile.host}",
            clientNameHeader = profile.clientNameHeader,
            clientVersion = profile.version,
            visitorData = visitorData,
            includeAuth = profile.allowAuthHeaders,
        )

        val responseJson = executePost(
            url = "https://${profile.host}/youtubei/v1/player?prettyPrint=false",
            body = bodyJson,
            userAgent = profile.userAgent,
            extraHeaders = headers,
            useFastClient = true,
        )

        val playability = responseJson.optJSONObject("playabilityStatus")
        val status = playability?.optString("status")
        if (status != null && status != "OK") {
            val reason = playability.optString("reason").orEmpty()
            throw IOException("${profile.name}: $status $reason".trim())
        }

        val streamingData = responseJson.optJSONObject("streamingData") ?: return null
        val adaptiveFormats = streamingData.optJSONArray("adaptiveFormats") ?: return null

        val directAudioFormats = mutableListOf<JSONObject>()
        for (i in 0 until adaptiveFormats.length()) {
            val format = adaptiveFormats.optJSONObject(i) ?: continue
            val mimeType = format.optString("mimeType", "")
            val directUrl = format.optString("url", "")
            if (mimeType.startsWith("audio/") && directUrl.startsWith("https://")) {
                directAudioFormats.add(format)
            }
        }

        if (directAudioFormats.isEmpty()) return null

        val opusCandidates = directAudioFormats.filter {
            val mime = it.optString("mimeType", "")
            mime.contains("webm", ignoreCase = true) && mime.contains("opus", ignoreCase = true)
        }
        val m4aCandidates = directAudioFormats.filter {
            val mime = it.optString("mimeType", "")
            mime.contains("mp4", ignoreCase = true) || mime.contains("mp4a", ignoreCase = true)
        }

        val selected = if (preferM4a) {
            m4aCandidates.maxByOrNull { formatBitrate(it) }
                ?: opusCandidates.maxByOrNull { formatBitrate(it) }
                ?: directAudioFormats.maxByOrNull { formatBitrate(it) }
        } else {
            opusCandidates.maxByOrNull { formatBitrate(it) }
                ?: m4aCandidates.maxByOrNull { formatBitrate(it) }
                ?: directAudioFormats.maxByOrNull { formatBitrate(it) }
        } ?: return null

        val mime = selected.optString("mimeType", "")
        val isOpus = mime.contains("opus", ignoreCase = true)
        val isM4a = mime.contains("mp4", ignoreCase = true) || mime.contains("mp4a", ignoreCase = true)

        val rawBitrate = formatBitrate(selected)
        val bitrateKbps = when {
            rawBitrate > 1000 -> rawBitrate / 1000
            rawBitrate > 0 -> rawBitrate
            isOpus -> 141
            else -> 128
        }

        val sampleRateHz = selected.optString("audioSampleRate", "").toIntOrNull()
        val (sampleRate, badgeSampleRate) = when {
            sampleRateHz == 48000 -> "48 kHz" to "48,0 kHz"
            sampleRateHz == 44100 -> "44.1 kHz" to "44,1 kHz"
            sampleRateHz != null && sampleRateHz > 0 -> {
                val khz = sampleRateHz / 1000.0
                val formatted = if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", khz)
                formatted to formatted.replace('.', ',')
            }
            isOpus -> "48 kHz" to "48,0 kHz"
            else -> "44.1 kHz" to "44,1 kHz"
        }

        val channels = selected.optInt("audioChannels", 2)
        val channelType = when (channels) {
            1 -> "Mono"
            2 -> "Stereo"
            6 -> "5.1 Surround"
            else -> "$channels ch"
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
            else -> mime.substringBefore(";")
        }

        return StreamMetadata(
            streamUrl = selected.optString("url"),
            codec = codecLabel,
            badgeCodec = badgeCodec,
            sampleRate = sampleRate,
            badgeSampleRate = badgeSampleRate,
            bitrate = "$bitrateKbps kbps",
            bitrateKbps = bitrateKbps,
            channelType = channelType,
            containerFormat = containerFormat,
            sourceId = videoId,
            videoUrl = videoUrl,
            itag = selected.optInt("itag", 0),
            extractionSource = "InnerTube • ${profile.name}",
            userAgent = profile.userAgent,
            playerKind = ActivePlayerKind.EXOPLAYER,
        )
    }

    private fun fetchPlayerVideoStream(
        videoId: String,
        profile: ClientProfile,
        visitorData: String?,
    ): VideoStreamInfo? {
        val clientObj = JSONObject().apply {
            put("clientName", profile.name)
            put("clientVersion", profile.version)
            put("hl", "en")
            put("gl", "US")
            profile.deviceMake?.let { put("deviceMake", it) }
            profile.deviceModel?.let { put("deviceModel", it) }
            profile.osName?.let { put("osName", it) }
            profile.osVersion?.let { put("osVersion", it) }
            profile.androidSdkVersion?.let { put("androidSdkVersion", it) }
            put("userAgent", profile.userAgent)
            visitorData?.let { put("visitorData", it) }
        }
        val contextObj = JSONObject().apply {
            put("client", clientObj)
            if (profile.embedUrl != null) {
                put("thirdParty", JSONObject().apply {
                    put("embedUrl", profile.embedUrl)
                })
            }
        }
        val bodyJson = JSONObject().apply {
            put("context", contextObj)
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val headers = buildMutableHeaders(
            origin = "https://${profile.host}",
            clientNameHeader = profile.clientNameHeader,
            clientVersion = profile.version,
            visitorData = visitorData,
            includeAuth = profile.allowAuthHeaders,
        )
        val responseJson = executePost(
            url = "https://${profile.host}/youtubei/v1/player?prettyPrint=false",
            body = bodyJson,
            userAgent = profile.userAgent,
            extraHeaders = headers,
            useFastClient = true,
        )
        val status = responseJson.optJSONObject("playabilityStatus")?.optString("status")
        if (status != null && status != "OK") {
            throw IOException("${profile.name}: $status")
        }
        val streamingData = responseJson.optJSONObject("streamingData") ?: return null
        val candidates = mutableListOf<JSONObject>()

        val adaptive = streamingData.optJSONArray("adaptiveFormats")
        if (adaptive != null) {
            for (i in 0 until adaptive.length()) {
                val f = adaptive.optJSONObject(i) ?: continue
                val mime = f.optString("mimeType", "")
                val url = f.optString("url", "")
                if (mime.startsWith("video/") && url.startsWith("https://")) {
                    candidates.add(f)
                }
            }
        }
        val muxed = streamingData.optJSONArray("formats")
        if (muxed != null) {
            for (i in 0 until muxed.length()) {
                val f = muxed.optJSONObject(i) ?: continue
                val mime = f.optString("mimeType", "")
                val url = f.optString("url", "")
                if (mime.startsWith("video/") && url.startsWith("https://")) {
                    candidates.add(f)
                }
            }
        }
        if (candidates.isEmpty()) return null

        val selected = candidates.sortedWith(
            compareBy<JSONObject>(
                {
                    val mime = it.optString("mimeType", "")
                    if (mime.contains("video/mp4", true) && mime.contains("avc1", true)) 0
                    else if (mime.contains("video/mp4", true)) 1
                    else 2
                },
                {
                    val h = it.optInt("height", 0)
                    when {
                        h in 360..720 -> 0
                        h in 240..1080 -> 1
                        else -> 2
                    }
                },
                { kotlin.math.abs(it.optInt("height", 360) - 480) },
            )
        ).firstOrNull() ?: return null

        val quality = selected.optString("qualityLabel", "")
            .ifBlank { selected.optInt("height", 0).takeIf { it > 0 }?.let { "${it}p" } ?: "Video" }
        return VideoStreamInfo(
            url = selected.optString("url"),
            userAgent = profile.userAgent,
            qualityLabel = quality,
            source = "InnerTube • ${profile.name}",
        )
    }

    private fun buildMutableHeaders(
        origin: String,
        clientNameHeader: String,
        clientVersion: String,
        visitorData: String?,
        includeAuth: Boolean,
    ): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        map["Origin"] = origin
        map["Referer"] = "$origin/"
        map["X-Origin"] = origin
        map["X-YouTube-Client-Name"] = clientNameHeader
        map["X-YouTube-Client-Version"] = clientVersion
        if (!visitorData.isNullOrBlank()) {
            map["X-Goog-Visitor-Id"] = visitorData
        }
        if (includeAuth) {
            val session = currentSession()
            val cookies = session?.getYouTubeCookies().orEmpty()
            if (cookies.isNotBlank()) {
                map["Cookie"] = cookies
                session?.buildSapisidAuthHeader(origin)?.let { auth ->
                    map["Authorization"] = auth
                    map["X-Goog-AuthUser"] = "0"
                }
            }
        }
        return map
    }

    private fun currentSession(): YouTubeSessionManager? =
        sessionManager ?: YouTubeSessionManager.sharedSessionManager

    private fun formatBitrate(format: JSONObject): Int {
        val avg = format.optInt("averageBitrate", 0)
        return if (avg > 0) avg else format.optInt("bitrate", 0)
    }

    private fun executePost(
        url: String,
        body: JSONObject,
        userAgent: String,
        extraHeaders: Map<String, String>,
        useFastClient: Boolean = false,
    ): JSONObject {
        val reqBody = body.toString().toRequestBody(JSON_MEDIA_TYPE)
        val builder = Request.Builder()
            .url(url)
            .post(reqBody)
            .header("User-Agent", userAgent)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }

        val activeClient = if (useFastClient) fastPlayerClient else client
        activeClient.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("InnerTube HTTP ${response.code}")
            }
            return JSONObject(raw)
        }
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
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val DURATION_REGEX = Regex("""^\d{1,2}:\d{2}(:\d{2})?$""")

        private const val WEB_REMIX_VERSION = "1.20250401.01.00"
        private const val WEB_VERSION = "2.20250401.01.00"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

        val PLAYER_PROFILES = listOf(
            ClientProfile(
                name = "ANDROID_VR",
                version = "1.65.10",
                clientNameHeader = "28",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                osName = "Android",
                osVersion = "12L",
                androidSdkVersion = 32,
                allowAuthHeaders = false,
            ),
            ClientProfile(
                name = "IOS",
                version = "20.10.4",
                clientNameHeader = "5",
                userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                deviceMake = "Apple",
                deviceModel = "iPhone16,2",
                osName = "iPhone",
                osVersion = "18.3.2.22D82",
                allowAuthHeaders = false,
            ),
            ClientProfile(
                name = "WEB_EMBEDDED_PLAYER",
                version = "1.20250401.01.00",
                clientNameHeader = "56",
                userAgent = WEB_USER_AGENT,
                embedUrl = "https://www.youtube.com",
            ),
            ClientProfile(
                name = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                version = "2.0",
                clientNameHeader = "85",
                userAgent = "Mozilla/5.0 (PlayStation; PlayStation 4/12.02) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.4 Safari/605.1.15",
                embedUrl = "https://www.youtube.com",
            ),
            ClientProfile(
                name = "MWEB",
                version = "2.20250401.01.00",
                clientNameHeader = "2",
                userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36",
            ),
            ClientProfile(
                name = "ANDROID",
                version = "20.10.38",
                clientNameHeader = "3",
                userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 15; US) gzip",
                osName = "Android",
                osVersion = "15",
                androidSdkVersion = 35,
            ),
        )

        fun orderedPlayerProfiles(isSignedIn: Boolean): List<ClientProfile> {
            val priorityNames = if (isSignedIn) {
                listOf(
                    "ANDROID_VR",
                    "MWEB",
                    "WEB_EMBEDDED_PLAYER",
                    "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                    "ANDROID",
                    "IOS",
                )
            } else {
                listOf(
                    "ANDROID_VR",
                    "IOS",
                    "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                    "WEB_EMBEDDED_PLAYER",
                    "MWEB",
                    "ANDROID",
                )
            }
            val byName = PLAYER_PROFILES.associateBy { it.name }
            return priorityNames.mapNotNull { byName[it] } +
                PLAYER_PROFILES.filterNot { it.name in priorityNames }
        }
    }
}
