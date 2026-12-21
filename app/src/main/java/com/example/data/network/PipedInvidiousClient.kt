package com.example.data.network

import com.example.model.ActivePlayerKind
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.model.VideoStreamInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private enum class ProxyPoolKind {
    PIPED, INVIDIOUS
}

private class ProxyHttpException(
    val code: Int,
    message: String,
) : IOException(message)

/**
 * Health-aware, auto-rotating client for public Piped and Invidious API instances.
 * Improves guest (no-login) audio playback reliability without bypassing YouTube protections.
 */
class PipedInvidiousClient(
    baseClient: OkHttpClient = OkHttpDownloader.sharedClient,
    private val pipedHealth: ProxyInstanceHealthTracker = ProxyInstanceHealthTracker(),
    private val invidiousHealth: ProxyInstanceHealthTracker = ProxyInstanceHealthTracker(),
    private val customProxyUrlProvider: () -> String? = { null },
) {
    private val fastClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4500, TimeUnit.MILLISECONDS)
        .build()

    private val directoryClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    private val directoryLock = Any()

    @Volatile
    private var lastWorkingPool: ProxyPoolKind? = null

    @Volatile
    private var pipedInstances: List<String> = DEFAULT_PIPED_INSTANCES

    @Volatile
    private var invidiousInstances: List<String> = DEFAULT_INVIDIOUS_INSTANCES

    @Volatile
    private var nextDirectoryRefreshMs: Long = 0L

    /**
     * Clears failure cooldowns and marks the public instance directory stale so the next
     * request refreshes active instances and retries cleanly.
     */
    fun resetHealthAndRefresh() {
        pipedHealth.clearCooldowns()
        invidiousHealth.clearCooldowns()
        nextDirectoryRefreshMs = 0L
    }

    suspend fun extractBestAudioStream(videoUrl: String): Result<StreamMetadata> =
        withContext(Dispatchers.IO) {
            runCatching {
                val videoId = SwaraTrack.extractVideoId(videoUrl)
                require(videoId.isNotBlank()) { "Invalid YouTube video ID." }

                var lastError: Throwable? = null

                val customBase = customProxyUrlProvider()
                    ?.let { ProxyInstanceHealthTracker.normalizeBaseUrl(it) }
                if (customBase != null) {
                    val customResult = tryCustomServerStream(customBase, videoId, videoUrl)
                    customResult.first?.let { return@runCatching it }
                    if (customResult.second != null) {
                        lastError = customResult.second
                    }
                }

                ensureDirectoriesFresh()

                val poolOrder = resolvePoolOrder()

                for (pool in poolOrder) {
                    val result = when (pool) {
                        ProxyPoolKind.PIPED -> tryPipedStreamPool(videoId, videoUrl)
                        ProxyPoolKind.INVIDIOUS -> tryInvidiousStreamPool(videoId, videoUrl)
                    }
                    result.first?.let { meta ->
                        lastWorkingPool = pool
                        return@runCatching meta
                    }
                    if (result.second != null) {
                        lastError = result.second
                    }
                }

                throw lastError ?: IOException(
                    "All active Piped/Invidious instances are busy or unavailable right now."
                )
            }
        }

    suspend fun extractBestVideoStream(videoUrl: String): Result<VideoStreamInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val videoId = SwaraTrack.extractVideoId(videoUrl)
                require(videoId.isNotBlank()) { "Invalid YouTube video ID." }
                ensureDirectoriesFresh()

                var lastError: Throwable? = null
                val pools = resolvePoolOrder()
                for (pool in pools) {
                    val ordered = when (pool) {
                        ProxyPoolKind.PIPED -> pipedHealth.selectOrdered(pipedInstances, maxAttempts = 4)
                        ProxyPoolKind.INVIDIOUS -> invidiousHealth.selectOrdered(invidiousInstances, maxAttempts = 4)
                    }
                    for (instance in ordered) {
                        try {
                            val info = when (pool) {
                                ProxyPoolKind.PIPED -> fetchPipedVideoStream(instance, videoId)
                                ProxyPoolKind.INVIDIOUS -> fetchInvidiousVideoStream(instance, videoId)
                            }
                            if (info != null) return@runCatching info
                        } catch (e: Throwable) {
                            lastError = e
                        }
                    }
                }
                throw lastError ?: IOException("Video stream unavailable from Piped/Invidious right now.")
            }
        }

    private fun fetchPipedVideoStream(baseUrl: String, videoId: String): VideoStreamInfo? {
        val request = Request.Builder()
            .url("$baseUrl/streams/$videoId")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ProxyHttpException(response.code, "Piped HTTP ${response.code}")
            val json = JSONObject(response.body?.string().orEmpty())
            val videoStreams = json.optJSONArray("videoStreams") ?: return null
            val candidates = mutableListOf<JSONObject>()
            for (i in 0 until videoStreams.length()) {
                val obj = videoStreams.optJSONObject(i) ?: continue
                val url = obj.optString("url", "")
                if (isPlayableAudioUrl(url) && !url.contains(".m3u8", ignoreCase = true)) {
                    candidates.add(obj)
                }
            }
            val selected = candidates.sortedWith(
                compareBy<JSONObject>(
                    { if (it.optString("mimeType", "").contains("mp4", true) || it.optString("format", "").contains("MP4", true)) 0 else 1 },
                    { if (!it.optBoolean("videoOnly", true)) 0 else 1 },
                    {
                        val h = it.optInt("height", 0)
                        if (h in 360..720) 0 else 1
                    },
                    { kotlin.math.abs(it.optInt("height", 480) - 480) },
                )
            ).firstOrNull() ?: return null
            val host = baseUrl.removePrefix("https://").substringBefore("/")
            val quality = selected.optString("quality", "").ifBlank { "Video" }
            return VideoStreamInfo(
                url = selected.optString("url"),
                userAgent = USER_AGENT,
                qualityLabel = quality,
                source = "Piped • $host",
            )
        }
    }

    private fun fetchInvidiousVideoStream(baseUrl: String, videoId: String): VideoStreamInfo? {
        val request = Request.Builder()
            .url("$baseUrl/api/v1/videos/$videoId?local=true")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ProxyHttpException(response.code, "Invidious HTTP ${response.code}")
            val json = JSONObject(response.body?.string().orEmpty())
            val candidates = mutableListOf<JSONObject>()
            val adaptive = json.optJSONArray("adaptiveFormats")
            if (adaptive != null) {
                for (i in 0 until adaptive.length()) {
                    val obj = adaptive.optJSONObject(i) ?: continue
                    val type = obj.optString("type", "")
                    val url = obj.optString("url", "")
                    if (type.startsWith("video/") && isPlayableAudioUrl(url) && !url.contains(".m3u8", true)) {
                        candidates.add(obj)
                    }
                }
            }
            val muxed = json.optJSONArray("formatStreams")
            if (muxed != null) {
                for (i in 0 until muxed.length()) {
                    val obj = muxed.optJSONObject(i) ?: continue
                    val url = obj.optString("url", "")
                    if (isPlayableAudioUrl(url) && !url.contains(".m3u8", true)) {
                        candidates.add(obj)
                    }
                }
            }
            val selected = candidates.sortedWith(
                compareBy<JSONObject>(
                    { if (it.optString("type", "").contains("mp4", true) || it.optString("container", "").equals("mp4", true)) 0 else 1 },
                    { kotlin.math.abs((it.optString("qualityLabel", "").substringBefore("p").toIntOrNull() ?: 480) - 480) },
                )
            ).firstOrNull() ?: return null
            val host = baseUrl.removePrefix("https://").substringBefore("/")
            val quality = selected.optString("qualityLabel", "").ifBlank { "Video" }
            return VideoStreamInfo(
                url = selected.optString("url"),
                userAgent = USER_AGENT,
                qualityLabel = quality,
                source = "Invidious • $host",
            )
        }
    }

    suspend fun searchTracks(query: String): Result<List<SwaraTrack>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = query.trim()
                if (trimmed.isEmpty()) return@runCatching emptyList()

                var lastError: Throwable? = null

                val customBase = customProxyUrlProvider()
                    ?.let { ProxyInstanceHealthTracker.normalizeBaseUrl(it) }
                if (customBase != null) {
                    val customResult = tryCustomServerSearch(customBase, trimmed)
                    val customTracks = customResult.first
                    if (!customTracks.isNullOrEmpty()) {
                        return@runCatching customTracks
                    }
                    if (customResult.second != null) {
                        lastError = customResult.second
                    }
                }

                ensureDirectoriesFresh()

                val poolOrder = resolvePoolOrder()

                for (pool in poolOrder) {
                    val result = when (pool) {
                        ProxyPoolKind.PIPED -> tryPipedSearchPool(trimmed)
                        ProxyPoolKind.INVIDIOUS -> tryInvidiousSearchPool(trimmed)
                    }
                    val tracks = result.first
                    if (!tracks.isNullOrEmpty()) {
                        lastWorkingPool = pool
                        return@runCatching tracks
                    }
                    if (result.second != null) {
                        lastError = result.second
                    }
                }

                if (lastError != null) {
                    throw lastError
                }
                emptyList()
            }
        }

    private fun tryCustomServerStream(
        baseUrl: String,
        videoId: String,
        videoUrl: String,
    ): Pair<StreamMetadata?, Throwable?> {
        var lastError: Throwable? = null
        try {
            fetchPipedStream(baseUrl, videoId, videoUrl)?.let { return it to null }
        } catch (e: Throwable) {
            lastError = e
        }
        try {
            fetchInvidiousStream(baseUrl, videoId, videoUrl)?.let { return it to null }
        } catch (e: Throwable) {
            lastError = e
        }
        return null to lastError
    }

    private fun tryCustomServerSearch(
        baseUrl: String,
        query: String,
    ): Pair<List<SwaraTrack>?, Throwable?> {
        var lastError: Throwable? = null
        try {
            val piped = fetchPipedSearch(baseUrl, query)
            if (piped.isNotEmpty()) return piped to null
        } catch (e: Throwable) {
            lastError = e
        }
        try {
            val inv = fetchInvidiousSearch(baseUrl, query)
            if (inv.isNotEmpty()) return inv to null
        } catch (e: Throwable) {
            lastError = e
        }
        return null to lastError
    }

    private fun resolvePoolOrder(): List<ProxyPoolKind> {
        val pipedReady = pipedHealth.hasHealthyCandidate(pipedInstances)
        val invReady = invidiousHealth.hasHealthyCandidate(invidiousInstances)
        return when {
            lastWorkingPool == ProxyPoolKind.INVIDIOUS && invReady ->
                listOf(ProxyPoolKind.INVIDIOUS, ProxyPoolKind.PIPED)
            lastWorkingPool == ProxyPoolKind.PIPED && pipedReady ->
                listOf(ProxyPoolKind.PIPED, ProxyPoolKind.INVIDIOUS)
            !pipedReady && invReady ->
                listOf(ProxyPoolKind.INVIDIOUS, ProxyPoolKind.PIPED)
            else ->
                listOf(ProxyPoolKind.PIPED, ProxyPoolKind.INVIDIOUS)
        }
    }

    private fun tryPipedStreamPool(videoId: String, videoUrl: String): Pair<StreamMetadata?, Throwable?> {
        var lastError: Throwable? = null
        val ordered = pipedHealth.selectOrdered(pipedInstances, maxAttempts = MAX_ATTEMPTS_PER_POOL)
        for (instance in ordered) {
            val startMs = System.currentTimeMillis()
            try {
                val meta = fetchPipedStream(instance, videoId, videoUrl)
                if (meta != null) {
                    pipedHealth.recordSuccess(instance, System.currentTimeMillis() - startMs)
                    return meta to null
                }
                pipedHealth.recordFailure(instance)
            } catch (e: Throwable) {
                pipedHealth.recordFailure(
                    rawUrl = instance,
                    httpCode = (e as? ProxyHttpException)?.code ?: 0,
                    isTimeout = e is SocketTimeoutException,
                )
                lastError = e
            }
        }
        return null to lastError
    }

    private fun tryInvidiousStreamPool(videoId: String, videoUrl: String): Pair<StreamMetadata?, Throwable?> {
        var lastError: Throwable? = null
        val ordered = invidiousHealth.selectOrdered(invidiousInstances, maxAttempts = MAX_ATTEMPTS_PER_POOL)
        for (instance in ordered) {
            val startMs = System.currentTimeMillis()
            try {
                val meta = fetchInvidiousStream(instance, videoId, videoUrl)
                if (meta != null) {
                    invidiousHealth.recordSuccess(instance, System.currentTimeMillis() - startMs)
                    return meta to null
                }
                invidiousHealth.recordFailure(instance)
            } catch (e: Throwable) {
                invidiousHealth.recordFailure(
                    rawUrl = instance,
                    httpCode = (e as? ProxyHttpException)?.code ?: 0,
                    isTimeout = e is SocketTimeoutException,
                )
                lastError = e
            }
        }
        return null to lastError
    }

    private fun tryPipedSearchPool(query: String): Pair<List<SwaraTrack>?, Throwable?> {
        var lastError: Throwable? = null
        val ordered = pipedHealth.selectOrdered(pipedInstances, maxAttempts = MAX_SEARCH_ATTEMPTS_PER_POOL)
        for (instance in ordered) {
            val startMs = System.currentTimeMillis()
            try {
                val tracks = fetchPipedSearch(instance, query)
                if (tracks.isNotEmpty()) {
                    pipedHealth.recordSuccess(instance, System.currentTimeMillis() - startMs)
                    return tracks to null
                }
                pipedHealth.recordFailure(instance)
            } catch (e: Throwable) {
                pipedHealth.recordFailure(
                    rawUrl = instance,
                    httpCode = (e as? ProxyHttpException)?.code ?: 0,
                    isTimeout = e is SocketTimeoutException,
                )
                lastError = e
            }
        }
        return null to lastError
    }

    private fun tryInvidiousSearchPool(query: String): Pair<List<SwaraTrack>?, Throwable?> {
        var lastError: Throwable? = null
        val ordered = invidiousHealth.selectOrdered(invidiousInstances, maxAttempts = MAX_SEARCH_ATTEMPTS_PER_POOL)
        for (instance in ordered) {
            val startMs = System.currentTimeMillis()
            try {
                val tracks = fetchInvidiousSearch(instance, query)
                if (tracks.isNotEmpty()) {
                    invidiousHealth.recordSuccess(instance, System.currentTimeMillis() - startMs)
                    return tracks to null
                }
                invidiousHealth.recordFailure(instance)
            } catch (e: Throwable) {
                invidiousHealth.recordFailure(
                    rawUrl = instance,
                    httpCode = (e as? ProxyHttpException)?.code ?: 0,
                    isTimeout = e is SocketTimeoutException,
                )
                lastError = e
            }
        }
        return null to lastError
    }

    private fun ensureDirectoriesFresh() {
        val now = System.currentTimeMillis()
        if (now < nextDirectoryRefreshMs) return
        synchronized(directoryLock) {
            val lockedNow = System.currentTimeMillis()
            if (lockedNow < nextDirectoryRefreshMs) return
            var fetchedAny = false

            val discoveredInvidious = fetchInvidiousDirectory()
            if (discoveredInvidious.isNotEmpty()) {
                invidiousInstances = ProxyInstanceHealthTracker.normalizeAll(
                    discoveredInvidious + DEFAULT_INVIDIOUS_INSTANCES
                )
                fetchedAny = true
            }

            val discoveredPiped = fetchPipedDirectory()
            if (discoveredPiped.isNotEmpty()) {
                pipedInstances = ProxyInstanceHealthTracker.normalizeAll(
                    discoveredPiped + DEFAULT_PIPED_INSTANCES
                )
                fetchedAny = true
            }

            nextDirectoryRefreshMs = lockedNow + if (fetchedAny) DIRECTORY_TTL_MS else DIRECTORY_RETRY_MS
        }
    }

    private fun fetchInvidiousDirectory(): List<String> {
        return runCatching {
            val request = Request.Builder()
                .url(INVIDIOUS_DIRECTORY_URL)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
            directoryClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching emptyList()
                val body = response.body?.string().orEmpty()
                parseInvidiousDirectoryJson(body)
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchPipedDirectory(): List<String> {
        return runCatching {
            val request = Request.Builder()
                .url(PIPED_DIRECTORY_URL)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
            directoryClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching emptyList()
                val body = response.body?.string().orEmpty()
                parsePipedDirectoryJson(body)
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchPipedStream(baseUrl: String, videoId: String, videoUrl: String): StreamMetadata? {
        val request = Request.Builder()
            .url("$baseUrl/streams/$videoId")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw ProxyHttpException(response.code, "Piped HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            val json = JSONObject(body)
            val host = baseUrl.removePrefix("https://").substringBefore("/")

            // 1) Prefer audio-only streams when provided
            val audioStreams = json.optJSONArray("audioStreams")
            if (audioStreams != null && audioStreams.length() > 0) {
                val candidates = mutableListOf<JSONObject>()
                for (i in 0 until audioStreams.length()) {
                    val obj = audioStreams.optJSONObject(i) ?: continue
                    val url = obj.optString("url", "")
                    if (isPlayableAudioUrl(url)) {
                        candidates.add(obj)
                    }
                }
                if (candidates.isNotEmpty()) {
                    val opus = candidates.filter {
                        it.optString("mimeType", "").contains("webm", true) ||
                            it.optString("codec", "").contains("opus", true)
                    }
                    val m4a = candidates.filter {
                        it.optString("mimeType", "").contains("mp4", true) ||
                            it.optString("format", "").equals("M4A", true)
                    }
                    val selected = opus.maxByOrNull { it.optInt("bitrate", 0) }
                        ?: m4a.maxByOrNull { it.optInt("bitrate", 0) }
                        ?: candidates.maxByOrNull { it.optInt("bitrate", 0) }
                    if (selected != null) {
                        val mime = selected.optString("mimeType", "")
                        val isOpus = mime.contains("opus", true) || selected.optString("codec", "").contains("opus", true)
                        val bitrateKbps = normalizeBitrateKbps(selected.optInt("bitrate", 0), isOpus)
                        return StreamMetadata(
                            streamUrl = selected.optString("url"),
                            codec = if (isOpus) ".Opus" else ".M4A",
                            badgeCodec = if (isOpus) "OPUS" else "M4A",
                            sampleRate = if (isOpus) "48 kHz" else "44.1 kHz",
                            badgeSampleRate = if (isOpus) "48,0 kHz" else "44,1 kHz",
                            bitrate = "$bitrateKbps kbps",
                            bitrateKbps = bitrateKbps,
                            channelType = "Stereo",
                            containerFormat = if (isOpus) "WebM / Opus" else "MPEG-4 / AAC",
                            sourceId = videoId,
                            videoUrl = videoUrl,
                            itag = selected.optInt("itag", 0),
                            extractionSource = "Piped • $host",
                            userAgent = USER_AGENT,
                            playerKind = ActivePlayerKind.EXOPLAYER,
                            isFallback = true,
                        )
                    }
                }
            }

            // 2) Fallback: progressive muxed MP4 stream (videoOnly == false) containing audio + video
            val videoStreams = json.optJSONArray("videoStreams") ?: return null
            val muxedCandidates = mutableListOf<JSONObject>()
            for (i in 0 until videoStreams.length()) {
                val obj = videoStreams.optJSONObject(i) ?: continue
                val url = obj.optString("url", "")
                val isVideoOnly = obj.optBoolean("videoOnly", true)
                val mime = obj.optString("mimeType", "")
                val format = obj.optString("format", "")
                if (isMuxedMp4Candidate(url, isVideoOnly, mime, format)) {
                    muxedCandidates.add(obj)
                }
            }
            val selectedMuxed = muxedCandidates
                .sortedWith(
                    compareBy<JSONObject>(
                        { if (it.optString("url", "").contains("piped", true)) 0 else 1 },
                        { it.optInt("height", Int.MAX_VALUE).takeIf { h -> h > 0 } ?: Int.MAX_VALUE },
                    )
                )
                .firstOrNull() ?: return null

            val bitrateKbps = normalizeBitrateKbps(selectedMuxed.optInt("bitrate", 0), isOpus = false)
            val quality = selectedMuxed.optString("quality", "").ifBlank { "360p" }
            return StreamMetadata(
                streamUrl = selectedMuxed.optString("url"),
                codec = ".MP4",
                badgeCodec = "MP4",
                sampleRate = "44.1 kHz",
                badgeSampleRate = "Muxed",
                bitrate = if (selectedMuxed.optInt("bitrate", 0) > 0) "$bitrateKbps kbps" else quality,
                bitrateKbps = bitrateKbps,
                channelType = "Stereo",
                containerFormat = "MP4 Audio (Muxed $quality)",
                sourceId = videoId,
                videoUrl = videoUrl,
                itag = selectedMuxed.optInt("itag", 0),
                extractionSource = "Piped • $host",
                userAgent = USER_AGENT,
                playerKind = ActivePlayerKind.EXOPLAYER,
                isFallback = true,
                fallbackNote = "Playing audio from muxed MP4 stream ($host)",
            )
        }
    }

    private fun fetchInvidiousStream(baseUrl: String, videoId: String, videoUrl: String): StreamMetadata? {
        val request = Request.Builder()
            .url("$baseUrl/api/v1/videos/$videoId?local=true")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw ProxyHttpException(response.code, "Invidious HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            val json = JSONObject(body)
            val host = baseUrl.removePrefix("https://").substringBefore("/")

            // 1) Prefer audio-only adaptive formats when provided
            val adaptive = json.optJSONArray("adaptiveFormats")
            if (adaptive != null && adaptive.length() > 0) {
                val candidates = mutableListOf<JSONObject>()
                for (i in 0 until adaptive.length()) {
                    val obj = adaptive.optJSONObject(i) ?: continue
                    val type = obj.optString("type", "")
                    val url = obj.optString("url", "")
                    if (type.startsWith("audio/") && isPlayableAudioUrl(url)) {
                        candidates.add(obj)
                    }
                }
                if (candidates.isNotEmpty()) {
                    val opus = candidates.filter { it.optString("type", "").contains("opus", true) }
                    val m4a = candidates.filter { it.optString("type", "").contains("mp4", true) }
                    val selected = opus.maxByOrNull { it.optString("bitrate", "0").toIntOrNull() ?: 0 }
                        ?: m4a.maxByOrNull { it.optString("bitrate", "0").toIntOrNull() ?: 0 }
                        ?: candidates.maxByOrNull { it.optString("bitrate", "0").toIntOrNull() ?: 0 }
                    if (selected != null) {
                        val type = selected.optString("type", "")
                        val isOpus = type.contains("opus", true)
                        val bitrateKbps = normalizeBitrateKbps(selected.optString("bitrate", "0").toIntOrNull() ?: 0, isOpus)
                        return StreamMetadata(
                            streamUrl = selected.optString("url"),
                            codec = if (isOpus) ".Opus" else ".M4A",
                            badgeCodec = if (isOpus) "OPUS" else "M4A",
                            sampleRate = if (isOpus) "48 kHz" else "44.1 kHz",
                            badgeSampleRate = if (isOpus) "48,0 kHz" else "44,1 kHz",
                            bitrate = "$bitrateKbps kbps",
                            bitrateKbps = bitrateKbps,
                            channelType = "Stereo",
                            containerFormat = if (isOpus) "WebM / Opus" else "MPEG-4 / AAC",
                            sourceId = videoId,
                            videoUrl = videoUrl,
                            itag = selected.optString("itag", "0").toIntOrNull() ?: 0,
                            extractionSource = "Invidious • $host",
                            userAgent = USER_AGENT,
                            playerKind = ActivePlayerKind.EXOPLAYER,
                            isFallback = true,
                        )
                    }
                }
            }

            // 2) Fallback: progressive muxed MP4 formatStreams containing audio + video
            val formatStreams = json.optJSONArray("formatStreams") ?: return null
            val muxedCandidates = mutableListOf<JSONObject>()
            for (i in 0 until formatStreams.length()) {
                val obj = formatStreams.optJSONObject(i) ?: continue
                val url = obj.optString("url", "")
                val type = obj.optString("type", "")
                val container = obj.optString("container", "")
                if (isMuxedMp4Candidate(url, isVideoOnly = false, mime = type, format = container)) {
                    muxedCandidates.add(obj)
                }
            }
            val selectedMuxed = muxedCandidates
                .minByOrNull { it.optString("itag", "999").toIntOrNull() ?: 999 }
                ?: return null

            val quality = selectedMuxed.optString("qualityLabel", "").ifBlank { "360p" }
            return StreamMetadata(
                streamUrl = selectedMuxed.optString("url"),
                codec = ".MP4",
                badgeCodec = "MP4",
                sampleRate = "44.1 kHz",
                badgeSampleRate = "Muxed",
                bitrate = quality,
                bitrateKbps = 128,
                channelType = "Stereo",
                containerFormat = "MP4 Audio (Muxed $quality)",
                sourceId = videoId,
                videoUrl = videoUrl,
                itag = selectedMuxed.optString("itag", "0").toIntOrNull() ?: 0,
                extractionSource = "Invidious • $host",
                userAgent = USER_AGENT,
                playerKind = ActivePlayerKind.EXOPLAYER,
                isFallback = true,
                fallbackNote = "Playing audio from muxed MP4 stream ($host)",
            )
        }
    }

    private fun fetchPipedSearch(baseUrl: String, query: String): List<SwaraTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val request = Request.Builder()
            .url("$baseUrl/search?q=$encoded&filter=music_songs")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw ProxyHttpException(response.code, "Piped search HTTP ${response.code}")
            }
            val json = JSONObject(response.body?.string().orEmpty())
            val items = json.optJSONArray("items") ?: return emptyList()
            val results = mutableListOf<SwaraTrack>()
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val type = obj.optString("type", "")
                if (type.isNotBlank() && !type.equals("stream", ignoreCase = true)) continue
                val duration = obj.optLong("duration", 0L)
                if (duration <= 0L) continue
                val rawUrl = obj.optString("url", "")
                val videoId = SwaraTrack.extractVideoId(
                    if (rawUrl.startsWith("/")) "https://www.youtube.com$rawUrl" else rawUrl
                )
                if (videoId.isBlank()) continue
                val watchUrl = "https://www.youtube.com/watch?v=$videoId"
                val rawThumb = obj.optString("thumbnail", "")
                results.add(
                    SwaraTrack(
                        videoUrl = watchUrl,
                        title = obj.optString("title").ifBlank { "Untitled Track" },
                        artist = obj.optString("uploaderName").ifBlank { "Unknown Artist" },
                        durationSeconds = duration,
                        thumbnailUrl = normalizeThumbnailUrl(rawThumb, videoId),
                        viewCount = obj.optLong("views", 0L).coerceAtLeast(0L),
                    )
                )
                if (results.size >= MAX_SEARCH_RESULTS) break
            }
            return results
        }
    }

    private fun fetchInvidiousSearch(baseUrl: String, query: String): List<SwaraTrack> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val request = Request.Builder()
            .url("$baseUrl/api/v1/search?q=$encoded&type=video")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw ProxyHttpException(response.code, "Invidious search HTTP ${response.code}")
            }
            val arr = JSONArray(response.body?.string().orEmpty())
            val results = mutableListOf<SwaraTrack>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val videoId = obj.optString("videoId", "")
                val duration = obj.optLong("lengthSeconds", 0L)
                if (videoId.isBlank() || duration <= 0L) continue
                val watchUrl = "https://www.youtube.com/watch?v=$videoId"
                val thumbs = obj.optJSONArray("videoThumbnails")
                var bestThumb = ""
                var bestWidth = 0
                if (thumbs != null) {
                    for (t in 0 until thumbs.length()) {
                        val thumbObj = thumbs.optJSONObject(t) ?: continue
                        val url = thumbObj.optString("url", "")
                        val width = thumbObj.optInt("width", 0)
                        if (url.isNotBlank() && width >= bestWidth) {
                            bestWidth = width
                            bestThumb = url
                        }
                    }
                }
                results.add(
                    SwaraTrack(
                        videoUrl = watchUrl,
                        title = obj.optString("title").ifBlank { "Untitled Track" },
                        artist = obj.optString("author").ifBlank { "Unknown Artist" },
                        durationSeconds = duration,
                        thumbnailUrl = normalizeThumbnailUrl(bestThumb, videoId),
                        viewCount = obj.optLong("viewCount", 0L).coerceAtLeast(0L),
                    )
                )
                if (results.size >= MAX_SEARCH_RESULTS) break
            }
            return results
        }
    }

    private fun normalizeBitrateKbps(rawBitrate: Int, isOpus: Boolean): Int {
        return when {
            rawBitrate > 1000 -> rawBitrate / 1000
            rawBitrate > 0 -> rawBitrate
            isOpus -> 141
            else -> 128
        }
    }

    private fun normalizeThumbnailUrl(rawUrl: String, videoId: String): String {
        val trimmed = rawUrl.trim()
        return when {
            trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("http://") -> trimmed.replaceFirst("http://", "https://")
            else -> "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        }
    }

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

        private const val INVIDIOUS_DIRECTORY_URL = "https://api.invidious.io/instances.json"
        private const val PIPED_DIRECTORY_URL = "https://piped-instances.kavin.rocks/"

        private const val DIRECTORY_TTL_MS = 30 * 60 * 1000L
        private const val DIRECTORY_RETRY_MS = 5 * 60 * 1000L
        private const val MAX_ATTEMPTS_PER_POOL = 5
        private const val MAX_SEARCH_ATTEMPTS_PER_POOL = 4
        private const val MAX_SEARCH_RESULTS = 25

        private val DEFAULT_PIPED_INSTANCES = listOf(
            "https://pipedapi.ducks.party",
            "https://api.piped.private.coffee",
            "https://pipedapi-libre.kavin.rocks",
            "https://pipedapi.leptons.xyz",
            "https://pipedapi.owo.si",
        )

        private val DEFAULT_INVIDIOUS_INSTANCES = listOf(
            "https://invidious.tiekoetter.com",
            "https://yt.artemislena.eu",
            "https://invidious.nerdvpn.de",
            "https://inv.nadeko.net",
            "https://yt.chocolatemoo53.com",
        )

        internal fun isMuxedMp4Candidate(
            url: String,
            isVideoOnly: Boolean,
            mime: String,
            format: String,
        ): Boolean {
            if (isVideoOnly) return false
            if (!isPlayableAudioUrl(url)) return false
            val lowerUrl = url.lowercase()
            if (lowerUrl.contains(".m3u8")) return false
            return mime.contains("video/mp4", ignoreCase = true) ||
                format.equals("MP4", ignoreCase = true) ||
                format.equals("MPEG_4", ignoreCase = true)
        }

        internal fun isPlayableAudioUrl(url: String): Boolean {
            if (!url.startsWith("https://", ignoreCase = true)) return false
            val lower = url.lowercase()
            val isWatchPage = (lower.contains("youtube.com/watch") ||
                lower.contains("youtu.be/") ||
                lower.contains("music.youtube.com/watch")) &&
                !lower.contains("googlevideo.com")
            return !isWatchPage
        }

        internal fun parseInvidiousDirectoryJson(rawJson: String): List<String> {
            if (rawJson.isBlank()) return emptyList()
            val root = JSONArray(rawJson)
            val entries = mutableListOf<Pair<String, Double>>()
            for (i in 0 until root.length()) {
                val pair = root.optJSONArray(i) ?: continue
                val info = pair.optJSONObject(1) ?: continue
                if (!info.optBoolean("api", false)) continue
                if (!info.optString("type", "").equals("https", ignoreCase = true)) continue
                val monitor = info.optJSONObject("monitor")
                if (monitor?.optBoolean("down", false) == true) continue
                val uri = ProxyInstanceHealthTracker.normalizeBaseUrl(info.optString("uri", "")) ?: continue
                val uptime = monitor?.optDouble("uptime", 0.0) ?: 0.0
                entries.add(uri to uptime)
            }
            return entries
                .sortedByDescending { it.second }
                .map { it.first }
        }

        internal fun parsePipedDirectoryJson(rawJson: String): List<String> {
            if (rawJson.isBlank()) return emptyList()
            val root = JSONArray(rawJson)
            val urls = mutableListOf<String>()
            for (i in 0 until root.length()) {
                val obj = root.optJSONObject(i) ?: continue
                if (obj.optBoolean("cdn", false)) continue
                val apiUrl = ProxyInstanceHealthTracker.normalizeBaseUrl(obj.optString("api_url", "")) ?: continue
                urls.add(apiUrl)
            }
            return urls
        }
    }
}
