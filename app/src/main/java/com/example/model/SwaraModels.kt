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
    YOUTUBE("YouTube Music", "YouTube"),
    AUDIUS("Audius", "Audius"),
    ARCHIVE("Internet Archive", "Archive");

    companion object {
        fun fromUrl(url: String): TrackProvider {
            val lower = url.lowercase()
            return when {
                lower.startsWith("https://audius.co/swara-track/") -> AUDIUS
                lower.startsWith("https://archive.org/details/") -> ARCHIVE
                else -> YOUTUBE
            }
        }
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
