package com.example.data.network

import com.example.model.ActivePlayerKind
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.model.TrackProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * Official public no-login full-length music providers used alongside YouTube Music:
 * - Audius (full MP3 tracks, no API key)
 * - Internet Archive opensource_audio (full MP3 tracks, no API key)
 */
class OpenMusicProvidersClient(
    baseClient: OkHttpClient = OkHttpDownloader.sharedClient,
) {
    private val httpClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun searchAudius(query: String, limit: Int = 8): Result<List<SwaraTrack>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = encode(query)
                val url = "https://api.audius.co/v1/tracks/search?query=$encoded&app_name=$AUDIUS_APP_NAME&limit=$limit"
                val json = JSONObject(executeGet(url))
                val data = json.optJSONArray("data") ?: return@runCatching emptyList()
                val tracks = mutableListOf<SwaraTrack>()
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    val title = obj.optString("title", "").trim().ifBlank { continue }
                    val user = obj.optJSONObject("user")
                    val artist = user?.optString("name", "")?.trim().orEmpty().ifBlank { "Audius Artist" }
                    val duration = obj.optLong("duration", 0L).coerceAtLeast(0L)
                    if (duration <= 0L) continue
                    val artwork = obj.optJSONObject("artwork")
                    val thumb = selectHttpsUrl(
                        artwork?.optString("480x480"),
                        artwork?.optString("1000x1000"),
                        artwork?.optString("150x150"),
                    )
                    tracks.add(
                        SwaraTrack(
                            videoUrl = "https://audius.co/swara-track/$id",
                            title = title,
                            artist = artist,
                            durationSeconds = duration,
                            thumbnailUrl = thumb,
                            viewCount = obj.optLong("play_count", 0L).coerceAtLeast(0L),
                            directStreamUrl = "https://api.audius.co/v1/tracks/$id/stream?app_name=$AUDIUS_APP_NAME",
                        )
                    )
                }
                tracks
            }
        }

    suspend fun searchInternetArchive(query: String, limit: Int = 6): Result<List<SwaraTrack>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleaned = query.trim().replace("\"", " ")
                val rawQuery = "mediatype:audio AND format:\"VBR MP3\" AND collection:opensource_audio AND NOT access-restricted-item:true AND ($cleaned)"
                val url = "https://archive.org/advancedsearch.php?q=${encode(rawQuery)}" +
                    "&fl[]=identifier,title,creator&rows=$limit&output=json"
                val json = JSONObject(executeGet(url))
                val docs = json.optJSONObject("response")?.optJSONArray("docs")
                    ?: return@runCatching emptyList()
                val tracks = mutableListOf<SwaraTrack>()
                for (i in 0 until docs.length()) {
                    val doc = docs.optJSONObject(i) ?: continue
                    val identifier = doc.optString("identifier", "").takeIf { it.isNotBlank() } ?: continue
                    val title = doc.optString("title", "").trim().ifBlank { continue }
                    val creator = when (val raw = doc.opt("creator")) {
                        is String -> raw.trim()
                        else -> doc.optJSONArray("creator")?.optString(0)?.trim().orEmpty()
                    }.ifBlank { "Internet Archive" }
                    tracks.add(
                        SwaraTrack(
                            videoUrl = "https://archive.org/details/$identifier",
                            title = title,
                            artist = creator,
                            durationSeconds = 0L,
                            thumbnailUrl = "https://archive.org/services/img/$identifier",
                        )
                    )
                }
                tracks
            }
        }

    suspend fun resolveStream(track: SwaraTrack): Result<StreamMetadata> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (track.provider) {
                    TrackProvider.AUDIUS -> {
                        val id = track.videoUrl.substringAfterLast("/").trim()
                        require(id.isNotBlank()) { "Invalid Audius track ID." }
                        val streamUrl = track.directStreamUrl?.takeIf { it.startsWith("https://") }
                            ?: "https://api.audius.co/v1/tracks/$id/stream?app_name=$AUDIUS_APP_NAME"
                        StreamMetadata(
                            streamUrl = streamUrl,
                            codec = ".MP3",
                            badgeCodec = "MP3",
                            sampleRate = "44.1 kHz",
                            badgeSampleRate = "Full",
                            bitrate = "320 kbps",
                            bitrateKbps = 320,
                            channelType = "Stereo",
                            containerFormat = "Audius Full Audio (MP3)",
                            sourceId = id,
                            videoUrl = track.videoUrl,
                            itag = 0,
                            extractionSource = "Audius",
                            userAgent = USER_AGENT,
                            playerKind = ActivePlayerKind.EXOPLAYER,
                        )
                    }
                    TrackProvider.ARCHIVE -> resolveInternetArchiveStream(track)
                    TrackProvider.YOUTUBE -> throw IllegalArgumentException("Use YouTube extractor for YouTube tracks.")
                }
            }
        }

    private fun resolveInternetArchiveStream(track: SwaraTrack): StreamMetadata {
        val identifier = track.videoUrl.substringAfterLast("/").trim()
        require(identifier.isNotBlank()) { "Invalid Internet Archive identifier." }
        val cached = track.directStreamUrl?.takeIf { it.startsWith("https://") }
        val streamUrl = if (cached != null) {
            cached
        } else {
            val json = JSONObject(executeGet("https://archive.org/metadata/${encodePathSegment(identifier)}"))
            val files = json.optJSONArray("files")
                ?: throw IOException("No audio files listed for this Internet Archive item.")
            var chosenName: String? = null
            for (i in 0 until files.length()) {
                val f = files.optJSONObject(i) ?: continue
                val name = f.optString("name", "")
                if (name.lowercase(Locale.US).endsWith(".mp3") && f.optString("private", "") != "true") {
                    chosenName = name
                    break
                }
            }
            if (chosenName.isNullOrBlank()) {
                throw IOException("No public MP3 stream available for this Archive item.")
            }
            val encodedPath = chosenName.split("/").joinToString("/") { encodePathSegment(it) }
            "https://archive.org/download/${encodePathSegment(identifier)}/$encodedPath"
        }

        return StreamMetadata(
            streamUrl = streamUrl,
            codec = ".MP3",
            badgeCodec = "MP3",
            sampleRate = "44.1 kHz",
            badgeSampleRate = "Full",
            bitrate = "VBR MP3",
            bitrateKbps = 160,
            channelType = "Stereo",
            containerFormat = "Internet Archive (MP3)",
            sourceId = identifier,
            videoUrl = track.videoUrl,
            itag = 0,
            extractionSource = "Internet Archive",
            userAgent = USER_AGENT,
            playerKind = ActivePlayerKind.EXOPLAYER,
        )
    }

    private fun executeGet(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} from provider")
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun selectHttpsUrl(vararg candidates: String?): String {
        for (raw in candidates) {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.startsWith("https://")) return trimmed
            if (trimmed.startsWith("http://")) return trimmed.replaceFirst("http://", "https://")
        }
        return ""
    }

    private fun encode(raw: String): String = URLEncoder.encode(raw, "UTF-8")

    private fun encodePathSegment(raw: String): String =
        URLEncoder.encode(raw, "UTF-8").replace("+", "%20")

    companion object {
        private const val AUDIUS_APP_NAME = "SwaraMusic"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) SwaraMusic/1.0"
        private const val MAX_DURATION_DIFF_SECONDS = 20L
        private val VARIANT_MARKERS = setOf(
            "remix", "cover", "live", "slowed", "reverb", "sped", "nightcore",
            "instrumental", "karaoke", "acoustic", "parody", "mashup", "bootleg",
            "flip", "edit", "lofi", "8d", "tribute", "dub", "vip", "rework", "demo",
        )

        internal fun isLegacyRemovedPreviewUrl(url: String): Boolean {
            val lower = url.lowercase(Locale.US)
            return lower.startsWith("https://www.deezer.com/track/") ||
                lower.startsWith("https://music.apple.com/track/")
        }

        internal fun normalizeMatchText(raw: String): String {
            return raw
                .lowercase(Locale.US)
                .replace(Regex("\\blo[\\s-]+fi\\b"), "lofi")
                .replace(Regex("\\([^)]*(official|video|audio|lyric|mv|remaster|feat|ft\\.)[^)]*\\)"), " ")
                .replace(Regex("\\[[^]]*(official|video|audio|lyric|mv|remaster|feat|ft\\.)[^]]*]"), " ")
                .replace(Regex("\\b(official|video|audio|lyrics|lyric|music|hd|4k|feat|ft|mv)\\b"), " ")
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        internal fun normalizeArtistText(raw: String): String {
            return raw
                .lowercase(Locale.US)
                .replace(Regex("\\s*-\\s*topic\\b"), " ")
                .replace(Regex("\\b(vevo|official|channel|records|music|entertainment)\\b"), " ")
                .replace(Regex("\\([^)]*\\)"), " ")
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        internal fun extractVariantTokens(rawTitle: String): Set<String> {
            val normalized = rawTitle
                .lowercase(Locale.US)
                .replace(Regex("\\blo[\\s-]+fi\\b"), "lofi")
                .replace(Regex("[^a-z0-9\\s]"), " ")
            return normalized
                .split(Regex("\\s+"))
                .filter { it in VARIANT_MARKERS }
                .toSet()
        }

        internal fun titleF1Score(targetTitle: String, candidateTitle: String): Double {
            val tNorm = normalizeMatchText(targetTitle)
            val cNorm = normalizeMatchText(candidateTitle)
            if (tNorm.isEmpty() || cNorm.isEmpty()) return 0.0
            if (tNorm == cNorm) return 1.0

            val tTokens = tNorm.split(" ").filter { it.length >= 2 }.toSet()
            val cTokens = cNorm.split(" ").filter { it.length >= 2 }.toSet()
            if (tTokens.isEmpty() || cTokens.isEmpty()) return 0.0

            val overlap = tTokens.intersect(cTokens).size.toDouble()
            if (overlap == 0.0) return 0.0
            val recall = overlap / tTokens.size.toDouble()
            val precision = overlap / cTokens.size.toDouble()
            return (2.0 * recall * precision) / (recall + precision)
        }

        internal fun artistMatchScore(targetArtist: String, candidateArtist: String): Double {
            val tNorm = normalizeArtistText(targetArtist)
            val cNorm = normalizeArtistText(candidateArtist)
            if (tNorm.isEmpty() || cNorm.isEmpty()) return 0.0
            if (tNorm == cNorm) return 1.0
            if (tNorm.length >= 3 && cNorm.length >= 3 && (tNorm.contains(cNorm) || cNorm.contains(tNorm))) {
                return 0.9
            }
            val tTokens = tNorm.split(" ").filter { it.length >= 2 }.toSet()
            val cTokens = cNorm.split(" ").filter { it.length >= 2 }.toSet()
            if (tTokens.isEmpty() || cTokens.isEmpty()) return 0.0
            return tTokens.intersect(cTokens).size.toDouble() / min(tTokens.size, cTokens.size).toDouble()
        }

        internal fun matchScore(targetTitle: String, targetArtist: String, candidate: SwaraTrack): Double {
            val titleScore = titleF1Score(targetTitle, candidate.title)
            val artistScore = artistMatchScore(targetArtist, candidate.artist)
            return (titleScore * 0.65) + (artistScore * 0.35)
        }

        /**
         * Strict cross-provider fallback gate:
         * - Rejects unrequested variants (remix, cover, live, slowed, reverb, karaoke, etc.)
         * - Requires bidirectional title F1 >= 0.78 (0.85 if candidate duration is missing)
         * - Requires artist match >= 0.60 (0.70 if candidate duration is missing) when target artist is known
         * - Requires duration difference <= 20s when both durations are known
         */
        internal fun isReliableFallbackMatch(
            targetTitle: String,
            targetArtist: String,
            targetDurationSeconds: Long,
            candidate: SwaraTrack,
        ): Boolean {
            val targetVariants = extractVariantTokens(targetTitle)
            val candidateVariants = extractVariantTokens(candidate.title)
            if ((candidateVariants - targetVariants).isNotEmpty()) {
                return false
            }

            val hasBothDurations = targetDurationSeconds > 0L && candidate.durationSeconds > 0L
            if (hasBothDurations) {
                val diff = kotlin.math.abs(targetDurationSeconds - candidate.durationSeconds)
                if (diff > MAX_DURATION_DIFF_SECONDS) {
                    return false
                }
            }

            val titleScore = titleF1Score(targetTitle, candidate.title)
            val minTitle = if (hasBothDurations) 0.78 else 0.85
            if (titleScore < minTitle) return false

            val cleanedTargetArtist = normalizeArtistText(targetArtist)
            if (cleanedTargetArtist.isNotBlank()) {
                val artistScore = artistMatchScore(targetArtist, candidate.artist)
                val minArtist = if (hasBothDurations) 0.60 else 0.70
                if (artistScore < minArtist) return false
            }

            return true
        }

        /**
         * Selects the best strict full-length cross-provider fallback match (Audius or Internet Archive)
         * when YouTube cannot play a track. Returns null if no candidate matches title, artist, and duration.
         */
        internal fun pickBestFallbackMatch(
            targetTitle: String,
            targetArtist: String,
            targetDurationSeconds: Long,
            fullCandidates: List<SwaraTrack>,
        ): SwaraTrack? {
            return fullCandidates
                .filter { isReliableFallbackMatch(targetTitle, targetArtist, targetDurationSeconds, it) }
                .maxByOrNull { matchScore(targetTitle, targetArtist, it) }
        }

        /**
         * Interleaves results from full-length providers into one unified Search list while
         * removing exact duplicates per provider + normalized title/artist.
         */
        internal fun mergeUnifiedResults(
            audius: List<SwaraTrack>,
            youtube: List<SwaraTrack>,
            archive: List<SwaraTrack>,
            maxItems: Int = 32,
        ): List<SwaraTrack> {
            val buckets = listOf(audius, youtube, archive)
            val maxLen = buckets.maxOfOrNull { it.size } ?: 0
            val seen = LinkedHashSet<String>()
            val merged = mutableListOf<SwaraTrack>()
            for (i in 0 until maxLen) {
                for (bucket in buckets) {
                    if (i >= bucket.size) continue
                    val track = bucket[i]
                    val key = "${track.provider.name}|${normalizeMatchText(track.title)}|${normalizeMatchText(track.artist)}"
                    if (seen.add(key)) {
                        merged.add(track)
                        if (merged.size >= maxItems) return merged
                    }
                }
            }
            return merged
        }
    }
}
