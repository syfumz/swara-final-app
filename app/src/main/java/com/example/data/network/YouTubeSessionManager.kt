package com.example.data.network

import android.content.Context
import android.webkit.CookieManager
import com.example.model.AudioSourcePriority
import com.example.model.LiquidGlassIntensity
import com.example.model.PlaybackEngineMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

/**
 * Manages optional YouTube WebView session cookies, SAPISIDHASH authentication headers,
 * fresh visitorData caching, and persisted PlaybackEngineMode preference.
 */
class YouTubeSessionManager(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cookieEngineTouched: Boolean = prefs.getBoolean(KEY_YT_SESSION_ACTIVE, false)

    private val _isSignedIn = MutableStateFlow(
        if (cookieEngineTouched) checkSignedInInternal() else false
    )
    val isSignedIn: StateFlow<Boolean> = _isSignedIn.asStateFlow()

    private val _engineMode = MutableStateFlow(loadEngineMode())
    val engineMode: StateFlow<PlaybackEngineMode> = _engineMode.asStateFlow()

    private val _customProxyUrl = MutableStateFlow(loadCustomProxyUrl())
    val customProxyUrl: StateFlow<String> = _customProxyUrl.asStateFlow()

    private val _autoSkipUnavailable = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_SKIP_UNAVAILABLE, true)
    )
    val autoSkipUnavailable: StateFlow<Boolean> = _autoSkipUnavailable.asStateFlow()

    private val _glassIntensity = MutableStateFlow(
        LiquidGlassIntensity.fromStoredName(prefs.getString(KEY_GLASS_INTENSITY, null))
    )
    val glassIntensity: StateFlow<LiquidGlassIntensity> = _glassIntensity.asStateFlow()

    private val _audioSourcePriority = MutableStateFlow(
        AudioSourcePriority.fromStoredName(prefs.getString(KEY_AUDIO_SOURCE_PRIORITY, null))
    )
    val audioSourcePriority: StateFlow<AudioSourcePriority> = _audioSourcePriority.asStateFlow()

    private val _customMonochromeUrl = MutableStateFlow(loadCustomMonochromeUrl())
    val customMonochromeUrl: StateFlow<String> = _customMonochromeUrl.asStateFlow()

    @Volatile
    private var cachedVisitorData: String? = prefs.getString(KEY_VISITOR_DATA, null)

    @Volatile
    private var visitorDataFetchedAt: Long = prefs.getLong(KEY_VISITOR_TIME, 0L)

    @Volatile
    private var directBotBlockedUntilMs: Long = 0L

    fun isDirectExtractionBlocked(): Boolean {
        return System.currentTimeMillis() < directBotBlockedUntilMs
    }

    fun markDirectExtractionBlocked(ttlMs: Long = BOT_BLOCK_TTL_MS) {
        directBotBlockedUntilMs = System.currentTimeMillis() + ttlMs
    }

    fun clearDirectExtractionBlock() {
        directBotBlockedUntilMs = 0L
    }

    fun setEngineMode(mode: PlaybackEngineMode) {
        _engineMode.value = mode
        prefs.edit().putString(KEY_ENGINE_MODE, mode.name).apply()
    }

    private fun loadEngineMode(): PlaybackEngineMode {
        if (!prefs.getBoolean(KEY_AUTO_MIGRATED_V2, false)) {
            prefs.edit()
                .putString(KEY_ENGINE_MODE, PlaybackEngineMode.AUTO.name)
                .putBoolean(KEY_AUTO_MIGRATED_V2, true)
                .apply()
            return PlaybackEngineMode.AUTO
        }
        val raw = prefs.getString(KEY_ENGINE_MODE, PlaybackEngineMode.AUTO.name)
        return runCatching { PlaybackEngineMode.valueOf(raw ?: PlaybackEngineMode.AUTO.name) }
            .getOrDefault(PlaybackEngineMode.AUTO)
    }

    private fun loadCustomProxyUrl(): String {
        val raw = prefs.getString(KEY_CUSTOM_PROXY_URL, "").orEmpty()
        return ProxyInstanceHealthTracker.normalizeBaseUrl(raw).orEmpty()
    }

    /**
     * Persists a user-supplied self-hosted HTTPS Piped/Invidious base URL.
     * Blank input clears the override and restores automatic public rotation.
     */
    fun setCustomProxyUrl(raw: String): Boolean {
        if (raw.isBlank()) {
            _customProxyUrl.value = ""
            prefs.edit().remove(KEY_CUSTOM_PROXY_URL).apply()
            return true
        }
        val normalized = ProxyInstanceHealthTracker.normalizeBaseUrl(raw) ?: return false
        _customProxyUrl.value = normalized
        prefs.edit().putString(KEY_CUSTOM_PROXY_URL, normalized).apply()
        return true
    }

    fun setAutoSkipUnavailable(enabled: Boolean) {
        _autoSkipUnavailable.value = enabled
        prefs.edit().putBoolean(KEY_AUTO_SKIP_UNAVAILABLE, enabled).apply()
    }

    fun setGlassIntensity(intensity: LiquidGlassIntensity) {
        _glassIntensity.value = intensity
        prefs.edit().putString(KEY_GLASS_INTENSITY, intensity.name).apply()
    }

    fun setAudioSourcePriority(priority: AudioSourcePriority) {
        _audioSourcePriority.value = priority
        prefs.edit().putString(KEY_AUDIO_SOURCE_PRIORITY, priority.name).apply()
    }

    private fun loadCustomMonochromeUrl(): String {
        val raw = prefs.getString(KEY_CUSTOM_MONOCHROME_URL, "").orEmpty()
        return MonochromeRepository.normalizeSafeInstanceUrl(raw).orEmpty()
    }

    fun setCustomMonochromeUrl(raw: String): Boolean {
        if (raw.isBlank()) {
            _customMonochromeUrl.value = ""
            prefs.edit().remove(KEY_CUSTOM_MONOCHROME_URL).apply()
            return true
        }
        val normalized = MonochromeRepository.normalizeSafeInstanceUrl(raw) ?: return false
        _customMonochromeUrl.value = normalized
        prefs.edit().putString(KEY_CUSTOM_MONOCHROME_URL, normalized).apply()
        return true
    }

    fun getYouTubeCookies(): String {
        if (!cookieEngineTouched) return ""
        return runCatching {
            val manager = CookieManager.getInstance()
            val ytCookies = manager.getCookie("https://www.youtube.com").orEmpty()
            val musicCookies = manager.getCookie("https://music.youtube.com").orEmpty()
            mergeCookieStrings(ytCookies, musicCookies)
        }.getOrDefault("")
    }

    fun refreshSessionState(): Boolean {
        cookieEngineTouched = true
        val signedIn = checkSignedInInternal()
        val wasSignedIn = _isSignedIn.value
        _isSignedIn.value = signedIn
        prefs.edit().putBoolean(KEY_YT_SESSION_ACTIVE, signedIn).apply()
        if (signedIn) {
            runCatching { CookieManager.getInstance().flush() }
            if (!wasSignedIn) {
                clearDirectExtractionBlock()
            }
        }
        return signedIn
    }

    fun signOut() {
        if (cookieEngineTouched) {
            runCatching {
                val manager = CookieManager.getInstance()
                manager.removeAllCookies(null)
                manager.flush()
            }
        }
        cookieEngineTouched = false
        cachedVisitorData = null
        visitorDataFetchedAt = 0L
        clearDirectExtractionBlock()
        prefs.edit()
            .remove(KEY_VISITOR_DATA)
            .remove(KEY_VISITOR_TIME)
            .putBoolean(KEY_YT_SESSION_ACTIVE, false)
            .apply()
        _isSignedIn.value = false
    }

    fun buildSapisidAuthHeader(origin: String = "https://www.youtube.com"): String? {
        val cookies = getYouTubeCookies()
        if (cookies.isBlank()) return null
        val cookieMap = parseCookieMap(cookies)
        val sapisid = cookieMap["__Secure-3PAPISID"]
            ?: cookieMap["SAPISID"]
            ?: cookieMap["__Secure-1PAPISID"]
            ?: return null

        val timestampSec = System.currentTimeMillis() / 1000L
        val hash = sha1("$timestampSec $sapisid $origin")
        return "SAPISIDHASH ${timestampSec}_$hash"
    }

    suspend fun getOrFetchVisitorData(client: OkHttpClient): String? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = cachedVisitorData
        if (!existing.isNullOrBlank() && (now - visitorDataFetchedAt) < VISITOR_TTL_MS) {
            return@withContext existing
        }

        val fetched = runCatching { fetchVisitorDataFromEndpoint(client) }.getOrNull()
            ?: runCatching { fetchVisitorDataFromSwJs(client) }.getOrNull()

        if (!fetched.isNullOrBlank()) {
            cachedVisitorData = fetched
            visitorDataFetchedAt = now
            prefs.edit()
                .putString(KEY_VISITOR_DATA, fetched)
                .putLong(KEY_VISITOR_TIME, now)
                .apply()
            return@withContext fetched
        }
        existing
    }

    private fun fetchVisitorDataFromEndpoint(client: OkHttpClient): String? {
        val body = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20250401.01.00")
                    put("hl", "en")
                    put("gl", "US")
                })
            })
        }.toString().toRequestBody(JSON_TYPE)

        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
            .post(body)
            .header("User-Agent", DESKTOP_UA)
            .header("Origin", "https://www.youtube.com")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val json = JSONObject(response.body?.string().orEmpty())
            return json.optJSONObject("responseContext")
                ?.optString("visitorData")
                ?.takeIf { it.isNotBlank() }
        }
    }

    private fun fetchVisitorDataFromSwJs(client: OkHttpClient): String? {
        val request = Request.Builder()
            .url("https://www.youtube.com/sw.js_data")
            .get()
            .header("User-Agent", DESKTOP_UA)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val raw = response.body?.string().orEmpty()
            val match = Regex("\"visitorData\":\"([^\"]+)\"").find(raw)
                ?: Regex("Cg[A-Za-z0-9_%-]{20,}").find(raw)
            return match?.let { if (it.groupValues.size > 1) it.groupValues[1] else it.value }
        }
    }

    private fun checkSignedInInternal(): Boolean {
        val cookies = getYouTubeCookies()
        if (cookies.isBlank()) return false
        val map = parseCookieMap(cookies)
        return map.containsKey("SAPISID") ||
            map.containsKey("__Secure-3PAPISID") ||
            map.containsKey("__Secure-1PAPISID")
    }

    private fun parseCookieMap(raw: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        raw.split(";").forEach { segment ->
            val trimmed = segment.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx > 0) {
                val key = trimmed.substring(0, eqIdx).trim()
                val value = trimmed.substring(eqIdx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    result[key] = value
                }
            }
        }
        return result
    }

    private fun mergeCookieStrings(first: String, second: String): String {
        val merged = LinkedHashMap<String, String>()
        parseCookieMap(first).forEach { (k, v) -> merged[k] = v }
        parseCookieMap(second).forEach { (k, v) -> merged[k] = v }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun sha1(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.US, it) }
    }

    companion object {
        private const val PREFS_NAME = "swara_session_prefs"
        private const val KEY_ENGINE_MODE = "playback_engine_mode"
        private const val KEY_AUTO_MIGRATED_V2 = "playback_engine_auto_migrated_v2"
        private const val KEY_CUSTOM_PROXY_URL = "custom_proxy_base_url"
        private const val KEY_AUTO_SKIP_UNAVAILABLE = "auto_skip_unavailable_tracks"
        private const val KEY_GLASS_INTENSITY = "liquid_glass_intensity"
        private const val KEY_AUDIO_SOURCE_PRIORITY = "audio_source_priority"
        private const val KEY_CUSTOM_MONOCHROME_URL = "custom_monochrome_base_url"
        private const val KEY_VISITOR_DATA = "yt_visitor_data"
        private const val KEY_VISITOR_TIME = "yt_visitor_time"
        private const val KEY_YT_SESSION_ACTIVE = "yt_session_active"
        private const val VISITOR_TTL_MS = 6 * 60 * 60 * 1000L // 6 hours
        private const val BOT_BLOCK_TTL_MS = 10 * 60 * 1000L // 10 minutes fast-path
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

        @Volatile
        var sharedSessionManager: YouTubeSessionManager? = null
    }
}
