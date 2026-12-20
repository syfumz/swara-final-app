package com.example.data.network

import java.net.URI

/**
 * Tracks runtime health metrics for a single public Piped or Invidious API instance.
 */
data class ProxyInstanceHealth(
    val failureCount: Int = 0,
    val cooldownUntilMs: Long = 0L,
    val lastSuccessMs: Long = 0L,
    val lastLatencyMs: Long = Long.MAX_VALUE,
    val lastHttpCode: Int = 0,
)

/**
 * Thread-safe, bounded health tracker that prioritizes sticky last-working and low-latency
 * public proxy instances while temporarily cooling down failing, rate-limited, or timed-out ones.
 */
class ProxyInstanceHealthTracker(
    private val maxTrackedEntries: Int = MAX_TRACKED_ENTRIES,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()
    private val healthByUrl = LinkedHashMap<String, ProxyInstanceHealth>()

    @Volatile
    var lastWorkingUrl: String? = null
        private set

    fun recordSuccess(
        rawUrl: String,
        latencyMs: Long,
        nowMs: Long = clock(),
    ) {
        val url = normalizeBaseUrl(rawUrl) ?: return
        synchronized(lock) {
            healthByUrl[url] = ProxyInstanceHealth(
                failureCount = 0,
                cooldownUntilMs = 0L,
                lastSuccessMs = nowMs,
                lastLatencyMs = latencyMs.coerceAtLeast(1L),
                lastHttpCode = 200,
            )
            lastWorkingUrl = url
            trimIfNeeded()
        }
    }

    fun recordFailure(
        rawUrl: String,
        httpCode: Int = 0,
        isTimeout: Boolean = false,
        nowMs: Long = clock(),
    ) {
        if (isPerVideoError(httpCode)) {
            // HTTP 404/500 from Piped/Invidious is frequently specific to one video ID rather
            // than the entire instance being down; keep the instance eligible for other songs.
            return
        }
        val url = normalizeBaseUrl(rawUrl) ?: return
        synchronized(lock) {
            val prev = healthByUrl[url] ?: ProxyInstanceHealth()
            val failures = (prev.failureCount + 1).coerceAtMost(10)
            val cooldownMs = computeCooldownMs(
                failureCount = failures,
                httpCode = httpCode,
                isTimeout = isTimeout,
            )
            healthByUrl[url] = prev.copy(
                failureCount = failures,
                cooldownUntilMs = nowMs + cooldownMs,
                lastHttpCode = httpCode,
            )
            if (lastWorkingUrl == url) {
                lastWorkingUrl = null
            }
            trimIfNeeded()
        }
    }

    fun clearCooldowns() {
        synchronized(lock) {
            val cleared = healthByUrl.mapValues { (_, h) ->
                h.copy(failureCount = 0, cooldownUntilMs = 0L)
            }
            healthByUrl.clear()
            healthByUrl.putAll(cleared)
        }
    }

    fun snapshot(rawUrl: String): ProxyInstanceHealth? {
        val url = normalizeBaseUrl(rawUrl) ?: return null
        synchronized(lock) {
            return healthByUrl[url]
        }
    }

    fun hasHealthyCandidate(
        candidates: List<String>,
        nowMs: Long = clock(),
    ): Boolean {
        val normalized = normalizeAll(candidates)
        if (normalized.isEmpty()) return false
        synchronized(lock) {
            return normalized.any { url ->
                val h = healthByUrl[url]
                h == null || h.cooldownUntilMs <= nowMs
            }
        }
    }

    /**
     * Orders candidates for rotation:
     * 1) Healthy sticky last-working instance
     * 2) Healthy previously-successful instances ordered by lowest latency, then newest success
     * 3) Untested healthy instances in provided order
     * If all instances are currently on cooldown, falls back to those expiring soonest so
     * playback is never permanently locked out.
     */
    fun selectOrdered(
        candidates: List<String>,
        maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
        nowMs: Long = clock(),
    ): List<String> {
        val normalized = normalizeAll(candidates)
        if (normalized.isEmpty() || maxAttempts <= 0) return emptyList()

        synchronized(lock) {
            val sticky = lastWorkingUrl
            val indexed = normalized.mapIndexed { idx, url ->
                Triple(url, idx, healthByUrl[url])
            }
            val healthy = indexed.filter { (_, _, h) -> h == null || h.cooldownUntilMs <= nowMs }
            val chosen = if (healthy.isNotEmpty()) {
                healthy.sortedWith(
                    compareBy<Triple<String, Int, ProxyInstanceHealth?>>(
                        { (url, _, h) ->
                            when {
                                sticky != null && url == sticky -> 0
                                h != null && h.lastSuccessMs > 0L -> 1
                                else -> 2
                            }
                        },
                        { (_, _, h) -> h?.lastLatencyMs ?: Long.MAX_VALUE },
                        { (_, _, h) -> -(h?.lastSuccessMs ?: 0L) },
                        { (_, idx, _) -> idx },
                    )
                )
            } else {
                indexed.sortedWith(
                    compareBy<Triple<String, Int, ProxyInstanceHealth?>>(
                        { (_, _, h) -> h?.cooldownUntilMs ?: Long.MAX_VALUE },
                        { (_, idx, _) -> idx },
                    )
                )
            }
            return chosen.take(maxAttempts).map { it.first }
        }
    }

    private fun trimIfNeeded() {
        while (healthByUrl.size > maxTrackedEntries) {
            val eldestKey = healthByUrl.keys.firstOrNull { it != lastWorkingUrl }
                ?: healthByUrl.keys.firstOrNull()
                ?: break
            healthByUrl.remove(eldestKey)
        }
    }

    companion object {
        const val MAX_TRACKED_ENTRIES = 40
        const val DEFAULT_MAX_ATTEMPTS = 5
        private const val RATE_LIMIT_BASE_COOLDOWN_MS = 60_000L
        private const val RATE_LIMIT_MAX_COOLDOWN_MS = 10 * 60_000L
        private const val TRANSIENT_BASE_COOLDOWN_MS = 30_000L
        private const val TRANSIENT_MAX_COOLDOWN_MS = 5 * 60_000L

        internal fun isPerVideoError(httpCode: Int): Boolean {
            return httpCode == 404 || httpCode == 500
        }

        internal fun computeCooldownMs(
            failureCount: Int,
            httpCode: Int,
            isTimeout: Boolean,
        ): Long {
            val isServerOrBlock = httpCode == 403 || httpCode == 429 || httpCode in 502..599
            val base = if (isServerOrBlock) RATE_LIMIT_BASE_COOLDOWN_MS else TRANSIENT_BASE_COOLDOWN_MS
            val cap = if (isServerOrBlock) RATE_LIMIT_MAX_COOLDOWN_MS else TRANSIENT_MAX_COOLDOWN_MS
            val exponent = (failureCount - 1).coerceIn(0, 5)
            val multiplier = 1L shl exponent
            return (base * multiplier).coerceAtMost(cap)
        }

        internal fun normalizeAll(candidates: List<String>): List<String> {
            val seen = LinkedHashSet<String>()
            for (raw in candidates) {
                val clean = normalizeBaseUrl(raw) ?: continue
                seen.add(clean)
            }
            return seen.toList()
        }

        /**
         * Accepts only clean HTTPS base URLs with a valid public-looking host and no credentials.
         */
        fun normalizeBaseUrl(raw: String): String? {
            val trimmed = raw.trim().trimEnd('/')
            if (!trimmed.startsWith("https://", ignoreCase = true)) return null
            if (trimmed.contains(' ') || trimmed.contains('\n') || trimmed.contains('\r')) return null
            return try {
                val uri = URI(trimmed)
                if (!uri.scheme.equals("https", ignoreCase = true)) return null
                if (!uri.userInfo.isNullOrEmpty()) return null
                val host = uri.host?.lowercase() ?: return null
                if (host.isBlank() || !host.contains('.')) return null
                val portPart = if (uri.port != -1 && uri.port != 443) ":${uri.port}" else ""
                val pathPart = uri.rawPath?.trimEnd('/').orEmpty()
                "https://$host$portPart$pathPart"
            } catch (_: Throwable) {
                null
            }
        }
    }
}
