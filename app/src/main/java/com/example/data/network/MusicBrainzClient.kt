package com.example.data.network

import com.example.data.local.SwaraLocalRepository
import com.example.model.MusicBrainzMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

class MusicBrainzClient(
    private val localRepository: SwaraLocalRepository? = null,
) {
    private val client = OkHttpDownloader.sharedClient
    private val rateLimitMutex = Mutex()
    @Volatile
    private var lastRequestAtMs: Long = 0L

    suspend fun lookupMetadata(title: String, artist: String): MusicBrainzMetadata? =
        withContext(Dispatchers.IO) {
            val cleanTitle = cleanTitle(title)
            val cleanArtist = cleanArtist(artist)
            if (cleanTitle.isBlank()) return@withContext null

            val cacheKey = buildCacheKey(cleanTitle, cleanArtist)
            localRepository?.getCachedMusicBrainz(cacheKey)?.let { cached ->
                return@withContext cached
            }

            // MusicBrainz asks for max 1 request/second with a descriptive User-Agent.
            rateLimitMutex.withLock {
                val now = System.currentTimeMillis()
                val elapsed = now - lastRequestAtMs
                if (elapsed < 1_100L) {
                    delay(1_100L - elapsed)
                }
                lastRequestAtMs = System.currentTimeMillis()
            }

            val luceneQuery = buildString {
                append("recording:\"").append(cleanTitle.replace("\"", "")).append("\"")
                if (cleanArtist.isNotBlank()) {
                    append(" AND artist:\"").append(cleanArtist.replace("\"", "")).append("\"")
                }
            }
            val encoded = URLEncoder.encode(luceneQuery, StandardCharsets.UTF_8.name())
            val url = "https://musicbrainz.org/ws/2/recording/?query=$encoded&fmt=json&limit=5"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "SwaraMusicPlayer/1.0 (https://github.com/syfumz/swara-final-app)")
                .header("Accept", "application/json")
                .build()

            val result = runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body?.string() ?: return@use null
                    parseBestMatchingRecording(body, cleanTitle, cleanArtist)
                }
            }.getOrNull()

            if (result != null) {
                localRepository?.cacheMusicBrainz(cacheKey, result)
            }
            result
        }

    internal fun parseBestMatchingRecording(
        jsonBody: String,
        targetTitle: String,
        targetArtist: String,
    ): MusicBrainzMetadata? {
        val root = JSONObject(jsonBody)
        val recordings = root.optJSONArray("recordings") ?: return null
        val normTargetTitle = normalize(targetTitle)
        val normTargetArtist = normalize(targetArtist)

        for (i in 0 until recordings.length()) {
            val rec = recordings.optJSONObject(i) ?: continue
            val score = rec.optInt("score", 0)
            if (score < 85) continue

            val recTitle = rec.optString("title", "").trim()
            val normRecTitle = normalize(recTitle)
            if (!titlesMatch(normTargetTitle, normRecTitle)) continue

            val artistCredits = rec.optJSONArray("artist-credit")
            val primaryArtist = buildString {
                if (artistCredits != null) {
                    for (j in 0 until artistCredits.length()) {
                        val item = artistCredits.optJSONObject(j) ?: continue
                        val name = item.optString("name", "")
                            .ifBlank { item.optJSONObject("artist")?.optString("name", "").orEmpty() }
                        if (name.isNotBlank()) {
                            append(name)
                            append(item.optString("joinphrase", ""))
                        }
                    }
                }
            }.trim()

            if (normTargetArtist.isNotBlank() && primaryArtist.isNotBlank()) {
                val normRecArtist = normalize(primaryArtist)
                val artistMatches = normRecArtist.contains(normTargetArtist) ||
                    normTargetArtist.contains(normRecArtist) ||
                    tokenOverlapRatio(normTargetArtist, normRecArtist) >= 0.5
                if (!artistMatches) continue
            }

            val recordingId = rec.optString("id", "").trim()
            if (recordingId.isBlank()) continue

            val releases = rec.optJSONArray("releases")
            var album = ""
            var releaseYear = rec.optString("first-release-date", "").take(4)
            if (releases != null && releases.length() > 0) {
                val firstRelease = releases.optJSONObject(0)
                if (firstRelease != null) {
                    album = firstRelease.optString("title", "").trim()
                    if (releaseYear.isBlank()) {
                        releaseYear = firstRelease.optString("date", "").take(4)
                    }
                }
            }

            return MusicBrainzMetadata(
                recordingId = recordingId,
                matchedTitle = recTitle,
                matchedArtist = primaryArtist.ifBlank { targetArtist },
                album = album,
                releaseYear = releaseYear.filter { it.isDigit() }.take(4),
                fetchedAt = System.currentTimeMillis(),
            )
        }
        return null
    }

    internal fun titlesMatch(target: String, candidate: String): Boolean {
        if (target.isBlank() || candidate.isBlank()) return false
        if (target == candidate) return true
        return tokenOverlapRatio(target, candidate) >= 0.8
    }

    private fun tokenOverlapRatio(a: String, b: String): Double {
        val tokensA = a.split(" ").filter { it.length > 1 }.toSet()
        val tokensB = b.split(" ").filter { it.length > 1 }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0
        val overlap = tokensA.intersect(tokensB).size.toDouble()
        return overlap / minOf(tokensA.size, tokensB.size).toDouble()
    }

    private fun buildCacheKey(title: String, artist: String): String {
        return "${normalize(title)}::${normalize(artist)}"
    }

    private fun normalize(raw: String): String {
        return raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun cleanTitle(raw: String): String {
        return raw
            .replace(
                Regex(
                    """\((?:official\s*(?:music\s*)?(?:video|audio|lyric(?:s)?|visualizer)|lyrics?|hd|4k|audio|mv)\)""",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .replace(
                Regex(
                    """\[(?:official\s*(?:music\s*)?(?:video|audio|lyric(?:s)?|visualizer)|lyrics?|hd|4k|audio|mv)\]""",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .replace(Regex("""\s+(?:ft\.?|feat\.?)\s+.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { raw.trim() }
    }

    private fun cleanArtist(raw: String): String {
        return raw
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""VEVO$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }
}
