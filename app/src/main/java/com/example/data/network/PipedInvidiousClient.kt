package com.example.data.network

import com.example.model.ActivePlayerKind
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Rotates through public Piped and Invidious API instances as an anti-bot fallback
 * when direct YouTube InnerTube and NewPipeExtractor requests are blocked by IP reputation.
 */
class PipedInvidiousClient(
    baseClient: OkHttpClient = OkHttpDownloader.sharedClient
) {
    private val fastClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    suspend fun extractBestAudioStream(videoUrl: String): Result<StreamMetadata> =
        withContext(Dispatchers.IO) {
            runCatching {
                val videoId = SwaraTrack.extractVideoId(videoUrl)
                require(videoId.isNotBlank()) { "Invalid YouTube video ID." }

                var lastError: Throwable? = null

                for (instance in PIPED_INSTANCES) {
                    try {
                        val meta = fetchPipedStream(instance, videoId, videoUrl)
                        if (meta != null) return@runCatching meta
                    } catch (e: Throwable) {
                        lastError = e
                    }
                }

                for (instance in INVIDIOUS_INSTANCES) {
                    try {
                        val meta = fetchInvidiousStream(instance, videoId, videoUrl)
                        if (meta != null) return@runCatching meta
                    } catch (e: Throwable) {
                        lastError = e
                    }
                }

                throw lastError ?: IOException("No Piped or Invidious instance returned a playable stream.")
            }
        }

    private fun fetchPipedStream(baseUrl: String, videoId: String, videoUrl: String): StreamMetadata? {
        val request = Request.Builder()
            .url("$baseUrl/streams/$videoId")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Piped HTTP ${response.code}")
            }
            val json = JSONObject(response.body?.string().orEmpty())
            val audioStreams = json.optJSONArray("audioStreams") ?: return null
            if (audioStreams.length() == 0) return null

            val candidates = mutableListOf<JSONObject>()
            for (i in 0 until audioStreams.length()) {
                val obj = audioStreams.optJSONObject(i) ?: continue
                val url = obj.optString("url", "")
                if (url.startsWith("https://")) {
                    candidates.add(obj)
                }
            }
            if (candidates.isEmpty()) return null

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
                ?: return null

            val mime = selected.optString("mimeType", "")
            val isOpus = mime.contains("opus", true) || selected.optString("codec", "").contains("opus", true)
            val rawBitrate = selected.optInt("bitrate", 0)
            val bitrateKbps = when {
                rawBitrate > 1000 -> rawBitrate / 1000
                rawBitrate > 0 -> rawBitrate
                else -> if (isOpus) 141 else 128
            }

            val host = baseUrl.removePrefix("https://").substringBefore("/")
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

    private fun fetchInvidiousStream(baseUrl: String, videoId: String, videoUrl: String): StreamMetadata? {
        val request = Request.Builder()
            .url("$baseUrl/api/v1/videos/$videoId?local=true")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Invidious HTTP ${response.code}")
            }
            val json = JSONObject(response.body?.string().orEmpty())
            val adaptive = json.optJSONArray("adaptiveFormats") ?: return null

            val candidates = mutableListOf<JSONObject>()
            for (i in 0 until adaptive.length()) {
                val obj = adaptive.optJSONObject(i) ?: continue
                val type = obj.optString("type", "")
                val url = obj.optString("url", "")
                if (type.startsWith("audio/") && url.startsWith("https://")) {
                    candidates.add(obj)
                }
            }
            if (candidates.isEmpty()) return null

            val opus = candidates.filter { it.optString("type", "").contains("opus", true) }
            val m4a = candidates.filter { it.optString("type", "").contains("mp4", true) }

            val selected = opus.maxByOrNull { it.optString("bitrate", "0").toIntOrNull() ?: 0 }
                ?: m4a.maxByOrNull { it.optString("bitrate", "0").toIntOrNull() ?: 0 }
                ?: candidates.maxByOrNull { it.optString("bitrate", "0").toIntOrNull() ?: 0 }
                ?: return null

            val type = selected.optString("type", "")
            val isOpus = type.contains("opus", true)
            val rawBitrate = selected.optString("bitrate", "0").toIntOrNull() ?: 0
            val bitrateKbps = when {
                rawBitrate > 1000 -> rawBitrate / 1000
                rawBitrate > 0 -> rawBitrate
                else -> if (isOpus) 141 else 128
            }

            val host = baseUrl.removePrefix("https://").substringBefore("/")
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

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

        private val PIPED_INSTANCES = listOf(
            "https://pipedapi-libre.kavin.rocks",
            "https://pipedapi.leptons.xyz",
            "https://pipedapi.owo.si",
            "https://api.piped.private.coffee",
            "https://pipedapi.ducks.party",
        )

        private val INVIDIOUS_INSTANCES = listOf(
            "https://invidious.tiekoetter.com",
            "https://yt.artemislena.eu",
            "https://invidious.nerdvpn.de",
            "https://inv.nadeko.net",
        )
    }
}
