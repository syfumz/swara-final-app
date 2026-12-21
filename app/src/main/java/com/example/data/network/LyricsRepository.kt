package com.example.data.network

import com.example.data.local.SwaraLocalRepository
import com.example.model.LyricLine
import com.example.model.SyncedLyricsResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

class LyricsRepository(
    private val localRepository: SwaraLocalRepository? = null,
) {

    private val client = OkHttpDownloader.sharedClient

    suspend fun fetchLyrics(trackName: String, artistName: String): SyncedLyricsResult? =
        withContext(Dispatchers.IO) {
            val cleanTitle = cleanQueryPart(trackName)
            val cleanArtist = cleanArtistPart(artistName)
            if (cleanTitle.isBlank()) return@withContext null

            val cacheKey = "${cleanTitle.lowercase(Locale.ROOT)}::${cleanArtist.lowercase(Locale.ROOT)}"
            localRepository?.getCachedLyrics(cacheKey)?.let { cached ->
                return@withContext cached
            }

            val directResult = fetchDirect(cleanTitle, cleanArtist)
            val resolved = if (
                directResult != null &&
                (directResult.lines.isNotEmpty() || !directResult.plainLyrics.isNullOrBlank())
            ) {
                directResult
            } else {
                // Fallback to lrclib search endpoint for YouTube-formatted titles
                fetchBySearch("$cleanTitle $cleanArtist")
                    ?: if (cleanArtist.isNotBlank()) fetchBySearch(cleanTitle) else null
            }

            if (resolved != null && (resolved.lines.isNotEmpty() || !resolved.plainLyrics.isNullOrBlank())) {
                localRepository?.cacheLyrics(cacheKey, resolved)
            }
            resolved
        }

    private fun fetchDirect(trackName: String, artistName: String): SyncedLyricsResult? {
        val encodedTrack = URLEncoder.encode(trackName, StandardCharsets.UTF_8.name())
        val encodedArtist = URLEncoder.encode(artistName, StandardCharsets.UTF_8.name())
        val url = "https://lrclib.net/api/get?track_name=$encodedTrack&artist_name=$encodedArtist"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "SwaraMusicPlayer/1.0 (Android)")
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val body = response.body?.string() ?: return@runCatching null
                parseLyricsJson(JSONObject(body))
            }
        }.getOrNull()
    }

    private fun fetchBySearch(query: String): SyncedLyricsResult? {
        val encodedQuery = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
        val url = "https://lrclib.net/api/search?q=$encodedQuery"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "SwaraMusicPlayer/1.0 (Android)")
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val body = response.body?.string() ?: return@runCatching null
                val array = JSONArray(body)
                if (array.length() == 0) return@runCatching null
                // Prefer an entry with syncedLyrics
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val synced = obj.optString("syncedLyrics", "")
                    if (synced.isNotBlank() && synced != "null") {
                        return@runCatching parseLyricsJson(obj)
                    }
                }
                parseLyricsJson(array.getJSONObject(0))
            }
        }.getOrNull()
    }

    private fun parseLyricsJson(json: JSONObject): SyncedLyricsResult? {
        val syncedRaw = json.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val plainRaw = json.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }

        val parsedLines = if (syncedRaw != null) parseLrc(syncedRaw) else emptyList()
        if (parsedLines.isEmpty() && plainRaw.isNullOrBlank()) return null

        return SyncedLyricsResult(
            lines = parsedLines,
            plainLyrics = plainRaw,
            isSynced = parsedLines.isNotEmpty(),
        )
    }

    private fun parseLrc(lrc: String): List<LyricLine> {
        val regex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]\s*(.*)""")
        return lrc.lines()
            .mapNotNull { line ->
                val match = regex.find(line.trim()) ?: return@mapNotNull null
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fracStr = match.groupValues[3]
                val millis = when (fracStr.length) {
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    3 -> fracStr.toLongOrNull() ?: 0L
                    else -> 0L
                }
                val text = match.groupValues[4].trim()
                if (text.isEmpty()) return@mapNotNull null
                LyricLine(
                    timeMs = minutes * 60_000L + seconds * 1_000L + millis,
                    text = text,
                )
            }
            .sortedBy { it.timeMs }
    }

    private fun cleanQueryPart(raw: String): String {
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
            .replace(Regex("""\s+-\s+.*(?:audio|video|lyric).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { raw.trim() }
    }

    private fun cleanArtistPart(raw: String): String {
        return raw
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""VEVO$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { raw.trim() }
    }
}
