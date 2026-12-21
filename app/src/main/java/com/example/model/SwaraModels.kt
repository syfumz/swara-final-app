package com.example.model

enum class PlaybackEngineMode(
    val displayName: String,
    val shortLabel: String,
) {
    AUTO("Auto (Smart Fallback)", "Auto"),
    INNERTUBEX("InnerTubeX (Library)", "InnerTubeX"),
    INNERTUBE("InnerTube API", "InnerTube"),
    NEWPIPE("NewPipeExtractor", "NewPipe"),
    PIPED_INVIDIOUS("Piped / Invidious", "Piped"),
    WEB_EMBED("YouTube Web Player", "Web Player"),
}

enum class ActivePlayerKind(val label: String) {
    EXOPLAYER("ExoPlayer"),
    WEB_EMBED("Web Player"),
}

enum class LiquidGlassIntensity(
    val displayName: String,
    val description: String,
) {
    LIGHT(
        displayName = "Ringan",
        description = "Frosted halus tanpa blur real-time • paling hemat baterai & lancar",
    ),
    BALANCED(
        displayName = "Seimbang",
        description = "Blur kaca lembut & pembiasan tipis • tajam dan tetap ringan",
    ),
    STRONG(
        displayName = "Kuat",
        description = "Refraksi AGSL penuh, aberasi kromatik & kilau tepi lebih dalam",
    );

    companion object {
        fun fromStoredName(raw: String?): LiquidGlassIntensity {
            if (raw.isNullOrBlank()) return BALANCED
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BALANCED
        }
    }
}

enum class TrackProvider(
    val displayName: String,
    val badgeLabel: String,
) {
    MONOCHROME("Monochrome", "MONOCHROME"),
    YOUTUBE("YouTube Music", "YOUTUBE MUSIC"),
    AUDIUS("Audius", "AUDIUS"),
    LOCAL("Musik Lokal", "LOCAL");

    companion object {
        fun fromUrl(url: String): TrackProvider {
            val lower = url.lowercase()
            return when {
                lower.startsWith("content://") || lower.startsWith("file://") -> LOCAL
                lower.startsWith("https://monochrome.st/track/") ||
                    lower.startsWith("https://monochrome.tf/track/") -> MONOCHROME
                lower.startsWith("https://audius.co/swara-track/") -> AUDIUS
                else -> YOUTUBE
            }
        }
    }
}

enum class SearchSourceFilter(val label: String) {
    ALL("Semua sumber"),
    MONOCHROME("Monochrome"),
    YOUTUBE("YouTube Music"),
    AUDIUS("Audius"),
    LOCAL("Lokal"),
}

enum class AudioSourcePriority(
    val displayName: String,
    val description: String,
) {
    AUTO(
        displayName = "Otomatis",
        description = "Putar sesuai sumber lagu, dengan fallback aman jika gagal",
    ),
    MONOCHROME(
        displayName = "Prioritaskan Monochrome",
        description = "Cari kecocokan ketat di Monochrome terlebih dahulu",
    ),
    YOUTUBE(
        displayName = "Prioritaskan YouTube Music",
        description = "Utamakan InnerTube / InnerTubeX / NewPipe / Piped",
    ),
    LOCAL(
        displayName = "Prioritaskan Musik Lokal",
        description = "Utamakan file audio lokal di perangkat jika tersedia",
    );

    companion object {
        fun fromStoredName(raw: String?): AudioSourcePriority {
            if (raw.isNullOrBlank()) return AUTO
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AUTO
        }
    }
}

data class MonochromeCloudflareChallenge(
    val verifyUrl: String,
    val instanceUrl: String,
    val message: String,
    val detectedAtMs: Long,
    val postReturnNote: String? = null,
)

enum class DownloadStatus {
    IDLE,
    DOWNLOADING,
    COMPLETED,
    FAILED,
}

enum class LibrarySection(val label: String) {
    LIKED("Disukai"),
    PLAYLISTS("Playlist"),
    LOCAL("Lokal"),
    DOWNLOADS("Download"),
    HISTORY("Riwayat"),
}

data class DownloadedTrack(
    val track: SwaraTrack,
    val localFilePath: String,
    val status: DownloadStatus,
    val progressPercent: Int = 0,
    val fileSizeBytes: Long = 0L,
    val downloadedAt: Long = 0L,
    val errorMessage: String? = null,
)

data class SwaraPlaylist(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val tracks: List<SwaraTrack> = emptyList(),
)

data class MusicBrainzMetadata(
    val recordingId: String,
    val matchedTitle: String,
    val matchedArtist: String,
    val album: String = "",
    val releaseYear: String = "",
    val fetchedAt: Long = 0L,
)

enum class NowPlayingMediaMode(val label: String) {
    AUDIO("Audio"),
    VIDEO("Video"),
}

enum class RepeatModeState(val label: String) {
    OFF("Repeat off"),
    ALL("Repeat all"),
    ONE("Repeat one");

    fun next(): RepeatModeState = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

/**
 * Computes the next queue index respecting Repeat and Shuffle modes.
 * Returns -1 when auto-advance reaches the end with RepeatModeState.OFF.
 */
fun computeNextTrackIndex(
    queueSize: Int,
    currentIndex: Int,
    isShuffleEnabled: Boolean,
    repeatMode: RepeatModeState,
    isAutoAdvance: Boolean,
    randomIndexProvider: (Int) -> Int = { size -> (0 until size).random() },
): Int {
    if (queueSize <= 0) return -1
    val safeCurrent = currentIndex.coerceIn(0, queueSize - 1)
    if (isAutoAdvance && repeatMode == RepeatModeState.ONE) {
        return safeCurrent
    }
    if (queueSize == 1) {
        return if (!isAutoAdvance || repeatMode == RepeatModeState.ALL) 0 else -1
    }
    if (isShuffleEnabled) {
        val candidate = randomIndexProvider(queueSize).coerceIn(0, queueSize - 1)
        return if (candidate == safeCurrent) (safeCurrent + 1) % queueSize else candidate
    }
    val next = safeCurrent + 1
    return when {
        next < queueSize -> next
        !isAutoAdvance || repeatMode == RepeatModeState.ALL -> 0
        else -> -1
    }
}

data class SwaraTrack(
    val videoUrl: String,
    val title: String,
    val artist: String,
    val durationSeconds: Long,
    val thumbnailUrl: String,
    val album: String = "",
    val viewCount: Long = 0L,
    val directStreamUrl: String? = null,
) {
    val videoId: String
        get() = extractVideoId(videoUrl)

    val provider: TrackProvider
        get() = TrackProvider.fromUrl(videoUrl)

    val sourceBadgeLabel: String
        get() = provider.badgeLabel

    companion object {
        fun extractVideoId(url: String): String {
            if (url.startsWith("content://") || url.startsWith("file://")) {
                return url.substringAfterLast("/").ifBlank { url.hashCode().toString() }
            }
            val monoRegex = Regex("^https://monochrome\\.(?:st|tf)/track/([A-Za-z0-9_-]{1,32})", RegexOption.IGNORE_CASE)
            monoRegex.find(url)?.groupValues?.getOrNull(1)?.let { return it }
            val regex = Regex("(?:v=|youtu\\.be/|shorts/|embed/)([A-Za-z0-9_-]{6,})")
            return regex.find(url)?.groupValues?.getOrNull(1) ?: url.substringAfterLast("/")
        }
    }
}

data class StreamMetadata(
    val streamUrl: String,
    val codec: String,
    val badgeCodec: String,
    val sampleRate: String,
    val badgeSampleRate: String,
    val bitrate: String,
    val bitrateKbps: Int,
    val channelType: String,
    val containerFormat: String,
    val sourceId: String,
    val videoUrl: String,
    val itag: Int,
    val extractionSource: String = "InnerTube API",
    val userAgent: String = "",
    val playerKind: ActivePlayerKind = ActivePlayerKind.EXOPLAYER,
    val isFallback: Boolean = false,
    val fallbackNote: String? = null,
    val bitDepth: Int = 0,
    val sampleRateHz: Int = 0,
    val isLossless: Boolean = false,
    val isHiRes: Boolean = false,
    val sourceLabel: String = "",
    val expiresHint: Boolean = false,
) {
    val badgeLabel: String
        get() = if (badgeSampleRate.isBlank()) badgeCodec else "$badgeCodec • $badgeSampleRate"
}

data class LyricLine(
    val timeMs: Long,
    val text: String,
)

data class SyncedLyricsResult(
    val lines: List<LyricLine>,
    val plainLyrics: String? = null,
    val isSynced: Boolean = false,
)

data class VideoStreamInfo(
    val url: String,
    val userAgent: String = "",
    val qualityLabel: String = "",
    val source: String = "",
)
