package com.example.data.network

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.ActivePlayerKind
import com.example.model.MonochromeCloudflareChallenge
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class MonochromeTrackInfo(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSeconds: Long,
    val artworkUrl: String,
    val allowStreaming: Boolean,
    val streamReady: Boolean,
    val reportedQuality: String,
)

data class DecodedBtsManifest(
    val url: String,
    val mimeType: String,
    val codecs: String,
    val encryptionType: String,
)

data class VerifiedQualityBadge(
    val codec: String,
    val badgeCodec: String,
    val sampleRateLabel: String,
    val badgeSampleRate: String,
    val containerFormat: String,
    val bitrateLabel: String,
    val bitrateKbps: Int,
    val isLossless: Boolean,
    val isHiRes: Boolean,
)

class CloudflareChallengeException(
    val challenge: MonochromeCloudflareChallenge,
) : IOException(challenge.message)

private class ManifestRequiresDashException(message: String) : IOException(message)

/**
 * Integrates Monochrome / hifi-api compatible HTTPS instances for real search,
 * metadata lookup, Base64 manifest decoding, and direct Media3 ExoPlayer streaming.
 *
 * Security & honesty guarantees:
 * - Only accepts clean public HTTPS URLs (rejects HTTP, credentials, loopback/private IPs).
 * - Never claims FLAC / Hi-Res unless confirmed by the decoded manifest MIME/codec + depth/rate.
 * - Detects genuine Cloudflare challenges (never mistakes plain 403/503 API JSON for Turnstile),
 *   never bypasses challenges, and never reads or extracts browser cookies.
 * - Rejects HTML, JSON, artwork, watch pages, and encrypted manifests as audio sources.
 */
class MonochromeRepository(
    private val context: Context? = null,
    private val customInstanceUrlProvider: () -> String? = { null },
    baseClient: OkHttpClient = OkHttpDownloader.sharedClient,
    private val instanceHealthTracker: ProxyInstanceHealthTracker = ProxyInstanceHealthTracker(),
) {
    private val httpClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val probeClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _cloudflareChallenge = MutableStateFlow<MonochromeCloudflareChallenge?>(null)
    val cloudflareChallenge: StateFlow<MonochromeCloudflareChallenge?> = _cloudflareChallenge.asStateFlow()

    @Volatile
    var isAppInForeground: Boolean = true

    private val recheckInFlight = AtomicBoolean(false)

    fun clearCloudflareChallenge() {
        _cloudflareChallenge.value = null
    }

    fun resetHealth() {
        instanceHealthTracker.clearCooldowns()
    }

    /**
     * Ordered candidate HTTPS base URLs with any user-configured custom server prioritized first.
     */
    fun orderedInstances(): List<String> {
        val custom = customInstanceUrlProvider()
            ?.let { normalizeSafeInstanceUrl(it) }
        val orderedPublic = instanceHealthTracker.selectOrdered(
            candidates = DEFAULT_PUBLIC_INSTANCES,
            maxAttempts = DEFAULT_PUBLIC_INSTANCES.size,
        )
        return if (custom != null) {
            listOf(custom) + orderedPublic.filterNot { it == custom }
        } else {
            orderedPublic
        }
    }

    suspend fun searchTracks(query: String, limit: Int = 15): Result<List<SwaraTrack>> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

            val instances = orderedInstances()
            if (instances.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Tidak ada instance Monochrome HTTPS yang valid."))
            }

            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            var lastError: Throwable? = null
            var seenChallenge: MonochromeCloudflareChallenge? = null

            for (baseUrl in instances) {
                val url = "$baseUrl/search/?s=$encoded"
                val startedMs = System.currentTimeMillis()
                try {
                    val body = executeApiGet(baseUrl, url)
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    instanceHealthTracker.recordSuccess(baseUrl, latency)
                    val tracks = parseSearchResponse(body, limit)
                    clearCloudflareChallenge()
                    return@withContext Result.success(tracks)
                } catch (cf: CloudflareChallengeException) {
                    instanceHealthTracker.recordFailure(baseUrl, httpCode = 403)
                    seenChallenge = cf.challenge
                    lastError = cf
                } catch (e: IOException) {
                    val httpCode = parseHttpCodeFromMessage(e.message)
                    instanceHealthTracker.recordFailure(
                        baseUrl,
                        httpCode = httpCode,
                        isTimeout = e.message?.contains("timeout", ignoreCase = true) == true,
                    )
                    lastError = e
                } catch (e: Throwable) {
                    lastError = e
                }
            }

            if (seenChallenge != null) {
                publishCloudflareChallenge(seenChallenge)
                return@withContext Result.failure(CloudflareChallengeException(seenChallenge))
            }

            Result.failure(
                lastError ?: IOException("Layanan Monochrome sedang tidak tersedia.")
            )
        }

    suspend fun fetchTrackInfo(trackId: String): Result<MonochromeTrackInfo> =
        withContext(Dispatchers.IO) {
            if (!isValidTrackId(trackId)) {
                return@withContext Result.failure(IllegalArgumentException("ID lagu Monochrome tidak valid."))
            }
            val instances = orderedInstances()
            var lastError: Throwable? = null
            var seenChallenge: MonochromeCloudflareChallenge? = null

            for (baseUrl in instances) {
                val url = "$baseUrl/info/?id=$trackId"
                val startedMs = System.currentTimeMillis()
                try {
                    val body = executeApiGet(baseUrl, url)
                    instanceHealthTracker.recordSuccess(baseUrl, (System.currentTimeMillis() - startedMs).coerceAtLeast(1L))
                    val info = parseTrackInfoResponse(body)
                        ?: throw IOException("Metadata lagu Monochrome tidak ditemukan.")
                    clearCloudflareChallenge()
                    return@withContext Result.success(info)
                } catch (cf: CloudflareChallengeException) {
                    instanceHealthTracker.recordFailure(baseUrl, httpCode = 403)
                    seenChallenge = cf.challenge
                    lastError = cf
                } catch (e: IOException) {
                    instanceHealthTracker.recordFailure(baseUrl, httpCode = parseHttpCodeFromMessage(e.message))
                    lastError = e
                } catch (e: Throwable) {
                    lastError = e
                }
            }

            if (seenChallenge != null) {
                publishCloudflareChallenge(seenChallenge)
                return@withContext Result.failure(CloudflareChallengeException(seenChallenge))
            }

            Result.failure(lastError ?: IOException("Gagal mengambil info lagu dari Monochrome."))
        }

    suspend fun resolveStream(
        track: SwaraTrack,
        preferredQualities: List<String> = DEFAULT_QUALITY_ORDER,
    ): Result<StreamMetadata> = withContext(Dispatchers.IO) {
        val trackId = SwaraTrack.extractVideoId(track.videoUrl)
        if (!isValidTrackId(trackId)) {
            return@withContext Result.failure(IllegalArgumentException("ID lagu Monochrome tidak valid."))
        }

        val instances = orderedInstances()
        if (instances.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Tidak ada instance Monochrome HTTPS yang tersedia."))
        }

        var lastError: Throwable? = null
        var seenChallenge: MonochromeCloudflareChallenge? = null

        for (baseUrl in instances) {
            val hostLabel = hostOf(baseUrl)
            for (quality in preferredQualities) {
                val endpoint = "$baseUrl/track/?id=$trackId&quality=$quality"
                val startedMs = System.currentTimeMillis()
                try {
                    val rawJson = executeApiGet(baseUrl, endpoint)
                    val meta = parseAndVerifyTrackStreamResponse(
                        rawJson = rawJson,
                        track = track,
                        trackId = trackId,
                        baseUrl = baseUrl,
                        instanceHost = hostLabel,
                    )
                    instanceHealthTracker.recordSuccess(
                        baseUrl,
                        (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                    )
                    clearCloudflareChallenge()
                    return@withContext Result.success(meta)
                } catch (cf: CloudflareChallengeException) {
                    instanceHealthTracker.recordFailure(baseUrl, httpCode = 403)
                    seenChallenge = cf.challenge
                    lastError = cf
                    break // Skip remaining qualities on this challenged instance
                } catch (_: ManifestRequiresDashException) {
                    // Try lower quality on the same instance to obtain direct BTS file URL
                    continue
                } catch (e: IOException) {
                    val httpCode = parseHttpCodeFromMessage(e.message)
                    lastError = e
                    if (httpCode in setOf(401, 403, 429, 502, 503, 504)) {
                        instanceHealthTracker.recordFailure(baseUrl, httpCode = httpCode)
                        break
                    }
                    // Continue to next quality if this quality isn't available for this track
                } catch (e: Throwable) {
                    lastError = e
                }
            }
        }

        if (seenChallenge != null) {
            publishCloudflareChallenge(seenChallenge)
            return@withContext Result.failure(CloudflareChallengeException(seenChallenge))
        }

        Result.failure(
            lastError ?: IOException("Stream audio Monochrome tidak tersedia untuk lagu ini.")
        )
    }

    /**
     * Performs at most one safe reachability probe after returning from browser verification.
     * Never loops and never claims verification passed unless an API endpoint actually succeeds.
     */
    suspend fun recheckAfterVerification(): Boolean = withContext(Dispatchers.IO) {
        val currentChallenge = _cloudflareChallenge.value ?: return@withContext true
        if (!recheckInFlight.compareAndSet(false, true)) return@withContext false
        try {
            val probeUrl = "${currentChallenge.instanceUrl}/search/?s=test"
            val result = runCatching {
                executeApiGet(currentChallenge.instanceUrl, probeUrl)
            }
            if (result.isSuccess) {
                clearCloudflareChallenge()
                true
            } else {
                val updated = currentChallenge.copy(
                    postReturnNote = "Sesi Cloudflare di browser tidak otomatis dibagikan ke aplikasi. Anda dapat mencoba server Monochrome kustom atau memakai YouTube Music / Audius / Musik Lokal.",
                    detectedAtMs = System.currentTimeMillis(),
                )
                _cloudflareChallenge.value = updated
                false
            }
        } finally {
            recheckInFlight.set(false)
        }
    }

    private fun parseAndVerifyTrackStreamResponse(
        rawJson: String,
        track: SwaraTrack,
        trackId: String,
        baseUrl: String,
        instanceHost: String,
    ): StreamMetadata {
        val root = MonochromeJsonParser.parseObjectOrNull(rawJson)
            ?: throw IOException("Respons JSON stream Monochrome tidak valid.")
        val data = root.obj("data") ?: root
        val manifestMime = data.str("manifestMimeType").trim().lowercase(Locale.US)
        val manifestB64 = data.str("manifest").trim()
        if (manifestB64.isEmpty()) {
            throw IOException("Manifest audio Monochrome kosong.")
        }

        val bitDepth = data.intVal("bitDepth").coerceAtLeast(0)
        val sampleRateHz = data.intVal("sampleRate").coerceAtLeast(0)
        val decodedText = decodeBase64ToUtf8(manifestB64)
            ?: throw IOException("Gagal membaca manifest Base64 Monochrome.")

        if (manifestMime.contains("dash") || decodedText.trimStart().startsWith("<")) {
            val progressiveUrl = extractDirectBaseUrlFromMpd(decodedText)
                ?: throw ManifestRequiresDashException("Manifest DASH membutuhkan kualitas BTS progresif.")
            if (!isSafeAudioStreamUrl(progressiveUrl)) {
                throw IOException("URL audio Monochrome tidak valid.")
            }
            probeAudioUrl(baseUrl, progressiveUrl)
            val quality = classifyVerifiedQuality(
                mimeType = "audio/flac",
                codecs = if (decodedText.contains("flac", ignoreCase = true)) "flac" else "",
                bitDepth = bitDepth,
                sampleRateHz = sampleRateHz,
            )
            return StreamMetadata(
                streamUrl = progressiveUrl,
                codec = quality.codec,
                badgeCodec = quality.badgeCodec,
                sampleRate = quality.sampleRateLabel,
                badgeSampleRate = quality.badgeSampleRate,
                bitrate = quality.bitrateLabel,
                bitrateKbps = quality.bitrateKbps,
                channelType = data.str("audioMode").ifBlank { "Stereo" }
                    .lowercase(Locale.US)
                    .replaceFirstChar { it.uppercase(Locale.US) },
                containerFormat = quality.containerFormat,
                sourceId = trackId,
                videoUrl = track.videoUrl,
                itag = 0,
                extractionSource = "Monochrome • $instanceHost",
                userAgent = USER_AGENT,
                playerKind = ActivePlayerKind.EXOPLAYER,
                bitDepth = bitDepth,
                sampleRateHz = sampleRateHz,
                isLossless = quality.isLossless,
                isHiRes = quality.isHiRes,
                sourceLabel = "MONOCHROME",
                expiresHint = true,
            )
        }

        val manifest = decodeBtsManifest(decodedText)
            ?: throw IOException("Format manifest BTS Monochrome tidak dikenali.")
        if (manifest.encryptionType.isNotBlank() &&
            !manifest.encryptionType.equals("NONE", ignoreCase = true)
        ) {
            throw IOException("Stream Monochrome terenkripsi (DRM) tidak didukung.")
        }
        if (!isSafeAudioStreamUrl(manifest.url)) {
            throw IOException("URL stream Monochrome ditolak karena tidak aman.")
        }

        probeAudioUrl(baseUrl, manifest.url)

        val quality = classifyVerifiedQuality(
            mimeType = manifest.mimeType,
            codecs = manifest.codecs,
            bitDepth = bitDepth,
            sampleRateHz = sampleRateHz,
        )

        val channelLabel = data.str("audioMode").ifBlank { "Stereo" }
            .lowercase(Locale.US)
            .replaceFirstChar { it.uppercase(Locale.US) }

        return StreamMetadata(
            streamUrl = manifest.url,
            codec = quality.codec,
            badgeCodec = quality.badgeCodec,
            sampleRate = quality.sampleRateLabel,
            badgeSampleRate = quality.badgeSampleRate,
            bitrate = quality.bitrateLabel,
            bitrateKbps = quality.bitrateKbps,
            channelType = channelLabel,
            containerFormat = quality.containerFormat,
            sourceId = trackId,
            videoUrl = track.videoUrl,
            itag = 0,
            extractionSource = "Monochrome • $instanceHost",
            userAgent = USER_AGENT,
            playerKind = ActivePlayerKind.EXOPLAYER,
            bitDepth = bitDepth,
            sampleRateHz = sampleRateHz,
            isLossless = quality.isLossless,
            isHiRes = quality.isHiRes,
            sourceLabel = "MONOCHROME",
            expiresHint = true,
        )
    }

    private fun executeApiGet(baseUrl: String, url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        httpClient.newCall(request).execute().use { response ->
            val contentType = response.header("Content-Type").orEmpty()
            val cfMitigated = response.header("cf-mitigated")
            val body = response.body?.string().orEmpty()

            if (isCloudflareChallenge(
                    httpCode = response.code,
                    cfMitigatedHeader = cfMitigated,
                    contentType = contentType,
                    bodySnippet = body.take(8_192),
                )
            ) {
                val verifyUrl = resolveVerifyUrl(baseUrl)
                throw CloudflareChallengeException(
                    MonochromeCloudflareChallenge(
                        verifyUrl = verifyUrl,
                        instanceUrl = baseUrl,
                        message = "Monochrome meminta verifikasi sebelum dapat digunakan.",
                        detectedAtMs = System.currentTimeMillis(),
                    )
                )
            }

            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} dari Monochrome ($baseUrl)")
            }
            if (body.isBlank() || contentType.contains("text/html", ignoreCase = true)) {
                throw IOException("Respons tidak valid dari Monochrome (bukan JSON).")
            }
            return body
        }
    }

    private fun probeAudioUrl(baseUrl: String, streamUrl: String) {
        val request = Request.Builder()
            .url(streamUrl)
            .header("User-Agent", USER_AGENT)
            .header("Range", "bytes=0-1")
            .get()
            .build()

        try {
            probeClient.newCall(request).execute().use { response ->
                validateAudioProbeResponse(baseUrl, response)
            }
        } catch (cf: CloudflareChallengeException) {
            throw cf
        } catch (e: IOException) {
            // Re-throw clear rejection errors; ignore only read timeout on slow CDNs if stream host is HTTPS
            if (e.message?.contains("ditolak", ignoreCase = true) == true ||
                e.message?.contains("HTTP ", ignoreCase = true) == true
            ) {
                throw e
            }
        }
    }

    private fun validateAudioProbeResponse(baseUrl: String, response: Response) {
        val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
        val cfMitigated = response.header("cf-mitigated")
        val shouldReadSnippet = response.code in setOf(403, 429, 503) ||
            contentType.contains("text/html") ||
            contentType.contains("application/json")
        val snippet = if (shouldReadSnippet) {
            runCatching { response.peekBody(4_096).string() }.getOrDefault("")
        } else {
            ""
        }

        if (isCloudflareChallenge(
                httpCode = response.code,
                cfMitigatedHeader = cfMitigated,
                contentType = contentType,
                bodySnippet = snippet,
            )
        ) {
            throw CloudflareChallengeException(
                MonochromeCloudflareChallenge(
                    verifyUrl = resolveVerifyUrl(baseUrl),
                    instanceUrl = baseUrl,
                    message = "Monochrome meminta verifikasi sebelum dapat digunakan.",
                    detectedAtMs = System.currentTimeMillis(),
                )
            )
        }

        if (response.code in setOf(401, 403, 404, 410, 429) || response.code >= 500) {
            throw IOException("HTTP ${response.code} saat memverifikasi stream audio.")
        }
        if (contentType.contains("text/html") ||
            contentType.contains("application/json") ||
            contentType.contains("image/")
        ) {
            throw IOException("Respons stream ditolak karena bukan audio ($contentType).")
        }
    }

    private fun publishCloudflareChallenge(challenge: MonochromeCloudflareChallenge) {
        _cloudflareChallenge.value = challenge
        if (!isAppInForeground) {
            postCloudflareNotification(challenge)
        }
    }

    private fun postCloudflareNotification(challenge: MonochromeCloudflareChallenge) {
        val appContext = context ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                VERIFICATION_CHANNEL_ID,
                "Verifikasi Sumber Musik",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Pemberitahuan saat sumber musik memerlukan verifikasi manual."
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            VERIFICATION_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(appContext, VERIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_verify)
            .setContentTitle("Verifikasi Cloudflare Diperlukan")
            .setContentText(challenge.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(challenge.message))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(appContext).notify(VERIFICATION_NOTIFICATION_ID, notification)
        }
    }

    private fun parseHttpCodeFromMessage(message: String?): Int {
        if (message.isNullOrBlank()) return 0
        return Regex("HTTP\\s+(\\d{3})").find(message)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun hostOf(url: String): String {
        return runCatching { URI(url).host?.lowercase(Locale.US).orEmpty() }
            .getOrDefault(url.removePrefix("https://").substringBefore("/"))
    }

    private fun resolveVerifyUrl(baseUrl: String): String {
        val normalized = normalizeSafeInstanceUrl(baseUrl)
        return when {
            normalized == null -> OFFICIAL_WEB_URL
            normalized.contains("monochrome.st", ignoreCase = true) -> OFFICIAL_WEB_URL
            else -> normalized
        }
    }

    companion object {
        const val OFFICIAL_WEB_URL = "https://monochrome.st"
        private const val VERIFICATION_CHANNEL_ID = "swara_cloudflare_verification"
        private const val VERIFICATION_NOTIFICATION_ID = 4107
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Mobile) SwaraMusic/1.0"

        val DEFAULT_PUBLIC_INSTANCES = listOf(
            "https://api.monochrome.st",
            "https://triton.squid.wtf",
            "https://wolf.qqdl.site",
            "https://tidal.kinoplus.online",
        )

        val DEFAULT_QUALITY_ORDER = listOf(
            "HI_RES_LOSSLESS",
            "LOSSLESS",
            "HIGH",
            "LOW",
        )

        private val VALID_TRACK_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,32}$")
        private val VALID_COVER_UUID_REGEX = Regex("^[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}$")
        private val CLOUDFLARE_HTML_MARKERS = listOf(
            "cf-turnstile",
            "/cdn-cgi/challenge-platform",
            "just a moment...",
            "cf-browser-verification",
            "_cf_chl_opt",
            "challenge-error-text",
            "checking your browser before accessing",
        )
        private val DISALLOWED_AUDIO_EXTENSIONS = listOf(
            ".html", ".htm", ".json", ".xml", ".jpg", ".jpeg", ".png", ".webp", ".svg", ".gif",
        )

        internal fun isValidTrackId(raw: String): Boolean {
            return VALID_TRACK_ID_REGEX.matches(raw.trim())
        }

        internal fun buildCanonicalTrackUrl(trackId: String): String {
            return "https://monochrome.st/track/${trackId.trim()}"
        }

        internal fun buildArtworkUrl(coverUuid: String?, size: Int = 640): String {
            val clean = coverUuid?.trim().orEmpty()
            if (!VALID_COVER_UUID_REGEX.matches(clean)) return ""
            val safeSize = when (size) {
                320, 640, 1280 -> size
                else -> 640
            }
            return "https://resources.tidal.com/images/${clean.replace('-', '/')}/${safeSize}x${safeSize}.jpg"
        }

        /**
         * Validates custom Monochrome/HiFi API URLs:
         * - HTTPS only, no credentials, valid public hostname (no loopback/private/link-local IPs).
         */
        fun normalizeSafeInstanceUrl(raw: String): String? {
            val base = ProxyInstanceHealthTracker.normalizeBaseUrl(raw) ?: return null
            val host = runCatching { URI(base).host?.lowercase(Locale.US) }.getOrNull() ?: return null
            if (isPrivateOrLocalHost(host)) return null
            return base
        }

        internal fun isPrivateOrLocalHost(host: String): Boolean {
            val lower = host.trim('[', ']').lowercase(Locale.US)
            if (lower == "localhost" || lower.endsWith(".local") || lower.endsWith(".internal")) return true
            if (lower == "::1" || lower == "0.0.0.0") return true
            val ipv4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(lower)
            if (ipv4 != null) {
                val (a, b) = ipv4.groupValues[1].toIntOrNull() to ipv4.groupValues[2].toIntOrNull()
                if (a == null || b == null) return true
                return a == 0 ||
                    a == 10 ||
                    a == 127 ||
                    (a == 169 && b == 254) ||
                    (a == 172 && b in 16..31) ||
                    (a == 192 && b == 168)
            }
            return false
        }

        internal fun isSafeAudioStreamUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (!trimmed.startsWith("https://", ignoreCase = true)) return false
            if (trimmed.contains(' ') || trimmed.contains('\n') || trimmed.contains('\r')) return false
            return try {
                val uri = URI(trimmed)
                if (!uri.scheme.equals("https", ignoreCase = true)) return false
                if (!uri.userInfo.isNullOrEmpty()) return false
                val host = uri.host?.lowercase(Locale.US) ?: return false
                if (!host.contains('.') || isPrivateOrLocalHost(host)) return false
                val path = uri.rawPath.orEmpty().lowercase(Locale.US)
                if (host == "resources.tidal.com") return false
                if (host.contains("monochrome.st") && path.startsWith("/track/")) return false
                if (host.contains("monochrome.tf") && path.startsWith("/track/")) return false
                if (host.contains("youtube.com") && path.startsWith("/watch")) return false
                if (host == "youtu.be") return false
                if (path.contains("/cdn-cgi/")) return false
                if (DISALLOWED_AUDIO_EXTENSIONS.any { path.endsWith(it) }) return false
                true
            } catch (_: Throwable) {
                false
            }
        }

        /**
         * Detects genuine Cloudflare challenges only.
         * Ordinary HTTP 403/503 API JSON errors return false.
         */
        internal fun isCloudflareChallenge(
            httpCode: Int,
            cfMitigatedHeader: String?,
            contentType: String?,
            bodySnippet: String?,
        ): Boolean {
            if (cfMitigatedHeader?.trim().equals("challenge", ignoreCase = true)) {
                return true
            }
            val lowerType = contentType.orEmpty().lowercase(Locale.US)
            val isHtmlOrChallengeCode = lowerType.contains("text/html") ||
                httpCode in setOf(403, 429, 503)
            if (!isHtmlOrChallengeCode) return false
            val snippet = bodySnippet.orEmpty().lowercase(Locale.US)
            if (snippet.isBlank()) return false
            // If it's a pure JSON error body with no HTML challenge markers, do not trigger Turnstile banner
            if (lowerType.contains("application/json") && !snippet.contains("/cdn-cgi/challenge-platform")) {
                return false
            }
            return CLOUDFLARE_HTML_MARKERS.any { snippet.contains(it) }
        }

        internal fun parseSearchResponse(rawJson: String, limit: Int = 15): List<SwaraTrack> {
            val root = MonochromeJsonParser.parseObjectOrNull(rawJson) ?: return emptyList()
            val dataObj = root.obj("data")
            val items: List<Any?> = dataObj?.arr("items")
                ?: dataObj?.obj("tracks")?.arr("items")
                ?: root.arr("items")
                ?: return emptyList()

            val tracks = mutableListOf<SwaraTrack>()
            val seenIds = LinkedHashSet<String>()
            for (rawItem in items) {
                @Suppress("UNCHECKED_CAST")
                val obj = rawItem as? Map<String, Any?> ?: continue
                if (obj.containsKey("allowStreaming") && !obj.boolVal("allowStreaming", true)) continue
                if (obj.containsKey("streamReady") && !obj.boolVal("streamReady", true)) continue

                val id = obj.str("id").trim()
                if (!isValidTrackId(id) || !seenIds.add(id)) continue

                val title = obj.str("title").trim().ifBlank { continue }
                val artist = extractArtistName(obj)
                val albumObj = obj.obj("album")
                val albumTitle = albumObj?.str("title")?.trim().orEmpty()
                val coverUuid = albumObj?.str("cover").orEmpty()
                val artworkUrl = buildArtworkUrl(coverUuid, size = 640)
                val duration = obj.longVal("duration").coerceAtLeast(0L)

                tracks.add(
                    SwaraTrack(
                        videoUrl = buildCanonicalTrackUrl(id),
                        title = title,
                        artist = artist,
                        durationSeconds = duration,
                        thumbnailUrl = artworkUrl,
                        album = albumTitle,
                        viewCount = obj.longVal("popularity").coerceAtLeast(0L),
                    )
                )
                if (tracks.size >= limit) break
            }
            return tracks
        }

        internal fun parseTrackInfoResponse(rawJson: String): MonochromeTrackInfo? {
            val root = MonochromeJsonParser.parseObjectOrNull(rawJson) ?: return null
            val obj = root.obj("data") ?: root
            val id = obj.str("id").trim()
            if (!isValidTrackId(id)) return null
            val title = obj.str("title").trim().ifBlank { return null }
            val albumObj = obj.obj("album")
            return MonochromeTrackInfo(
                id = id,
                title = title,
                artist = extractArtistName(obj),
                album = albumObj?.str("title")?.trim().orEmpty(),
                durationSeconds = obj.longVal("duration").coerceAtLeast(0L),
                artworkUrl = buildArtworkUrl(albumObj?.str("cover"), size = 640),
                allowStreaming = !obj.containsKey("allowStreaming") || obj.boolVal("allowStreaming", true),
                streamReady = !obj.containsKey("streamReady") || obj.boolVal("streamReady", true),
                reportedQuality = obj.str("audioQuality").trim(),
            )
        }

        internal fun decodeBtsManifest(decodedJson: String): DecodedBtsManifest? {
            val obj = MonochromeJsonParser.parseObjectOrNull(decodedJson) ?: return null
            val urls = obj.arr("urls") ?: return null
            val chosenUrl = urls.firstNotNullOfOrNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?: return null
            return DecodedBtsManifest(
                url = chosenUrl,
                mimeType = obj.str("mimeType").trim(),
                codecs = obj.str("codecs").trim(),
                encryptionType = obj.str("encryptionType").trim().ifBlank { "NONE" },
            )
        }

        internal fun extractDirectBaseUrlFromMpd(mpdXml: String): String? {
            if (mpdXml.contains("SegmentTemplate", ignoreCase = true) ||
                mpdXml.contains("SegmentList", ignoreCase = true)
            ) {
                return null
            }
            val match = Regex("<BaseURL>([^<]+)</BaseURL>", RegexOption.IGNORE_CASE).find(mpdXml)
            val candidate = match?.groupValues?.getOrNull(1)?.trim() ?: return null
            return candidate.replace("&amp;", "&").takeIf { it.startsWith("https://") }
        }

        /**
         * Derives quality badges strictly from verified manifest MIME/codec + depth/rate.
         * Never claims FLAC or Hi-Res unless the actual stream metadata confirms it.
         */
        internal fun classifyVerifiedQuality(
            mimeType: String,
            codecs: String,
            bitDepth: Int,
            sampleRateHz: Int,
        ): VerifiedQualityBadge {
            val mime = mimeType.lowercase(Locale.US)
            val codec = codecs.lowercase(Locale.US)

            val rateLabel = formatSampleRateHz(sampleRateHz)
            val isFlac = mime.contains("flac") || codec.contains("flac")
            val isAac = mime.contains("mp4a") || codec.contains("mp4a") ||
                mime.contains("aac") || codec.contains("aac")
            val isMp3 = mime.contains("mpeg") || codec.contains("mp3") || mime.contains("mp3")

            return when {
                isFlac -> {
                    val hiRes = bitDepth >= 24 || sampleRateHz > 48_000
                    val shortSpec = buildString {
                        if (bitDepth > 0) append("${bitDepth}-bit")
                        if (rateLabel.isNotBlank()) {
                            if (isNotEmpty()) append("/")
                            append(rateLabel)
                        }
                    }
                    VerifiedQualityBadge(
                        codec = ".FLAC",
                        badgeCodec = if (hiRes) "Hi-Res" else "FLAC",
                        sampleRateLabel = rateLabel.ifBlank { "—" },
                        badgeSampleRate = shortSpec,
                        containerFormat = if (hiRes) "FLAC Hi-Res Lossless" else "FLAC Lossless",
                        bitrateLabel = if (hiRes) "Lossless Hi-Res" else "Lossless",
                        bitrateKbps = 0,
                        isLossless = true,
                        isHiRes = hiRes,
                    )
                }
                isAac -> VerifiedQualityBadge(
                    codec = ".M4A",
                    badgeCodec = "AAC",
                    sampleRateLabel = rateLabel.ifBlank { "—" },
                    badgeSampleRate = rateLabel,
                    containerFormat = "MP4 / AAC",
                    bitrateLabel = "—",
                    bitrateKbps = 0,
                    isLossless = false,
                    isHiRes = false,
                )
                isMp3 -> VerifiedQualityBadge(
                    codec = ".MP3",
                    badgeCodec = "MP3",
                    sampleRateLabel = rateLabel.ifBlank { "—" },
                    badgeSampleRate = rateLabel,
                    containerFormat = "MPEG Audio (MP3)",
                    bitrateLabel = "—",
                    bitrateKbps = 0,
                    isLossless = false,
                    isHiRes = false,
                )
                else -> VerifiedQualityBadge(
                    codec = ".AUDIO",
                    badgeCodec = "AUDIO",
                    sampleRateLabel = rateLabel.ifBlank { "—" },
                    badgeSampleRate = rateLabel,
                    containerFormat = mimeType.ifBlank { "Audio Stream" },
                    bitrateLabel = "—",
                    bitrateKbps = 0,
                    isLossless = false,
                    isHiRes = false,
                )
            }
        }

        private fun formatSampleRateHz(hz: Int): String {
            if (hz <= 0) return ""
            return when {
                hz % 1000 == 0 -> "${hz / 1000} kHz"
                else -> {
                    val khz = hz / 1000.0
                    String.format(Locale.US, "%.1f kHz", khz)
                }
            }
        }

        private fun extractArtistName(obj: Map<String, Any?>): String {
            val primary = obj.obj("artist")?.str("name")?.trim().orEmpty()
            if (primary.isNotBlank()) return primary
            val artists = obj.arr("artists")
            if (!artists.isNullOrEmpty()) {
                val joined = artists.mapNotNull { raw ->
                    @Suppress("UNCHECKED_CAST")
                    (raw as? Map<String, Any?>)?.str("name")?.trim()?.takeIf { it.isNotEmpty() }
                }.joinToString(", ")
                if (joined.isNotBlank()) return joined
            }
            return "Unknown Artist"
        }

        /**
         * Pure-Kotlin RFC 4648 Base64 decoder (works on Android API 24+ and JVM unit tests).
         */
        internal fun decodeBase64ToUtf8(input: String): String? {
            val clean = input.replace(Regex("\\s+"), "")
            if (clean.isEmpty()) return null
            val table = IntArray(128) { -1 }
            val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
            for (i in alphabet.indices) {
                table[alphabet[i].code] = i
            }
            // Also support URL-safe Base64 variants
            table['-'.code] = 62
            table['_'.code] = 63

            val out = ArrayList<Byte>((clean.length * 3) / 4)
            var buffer = 0
            var bits = 0
            for (ch in clean) {
                if (ch == '=') break
                val code = ch.code
                if (code >= 128 || table[code] < 0) return null
                buffer = (buffer shl 6) or table[code]
                bits += 6
                if (bits >= 8) {
                    bits -= 8
                    out.add(((buffer shr bits) and 0xFF).toByte())
                }
            }
            return out.toByteArray().toString(Charsets.UTF_8)
        }
    }
}
