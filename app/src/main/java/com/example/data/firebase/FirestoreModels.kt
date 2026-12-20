package com.example.data.firebase

import androidx.annotation.Keep
import com.example.model.PlaybackEngineMode
import com.example.model.SwaraTrack
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.security.MessageDigest

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val preferredEngineMode: String = PlaybackEngineMode.AUTO.name,
    val localDataMigrated: Boolean = false,
    val memberNumber: Int? = null,
    val swaraId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun resolveEngineMode(): PlaybackEngineMode {
        return runCatching { PlaybackEngineMode.valueOf(preferredEngineMode) }
            .getOrDefault(PlaybackEngineMode.AUTO)
    }
}

fun formatSwaraId(memberNumber: Int): String {
    val safeNumber = memberNumber.coerceAtLeast(1)
    return "SWARA-${safeNumber.toString().padStart(3, '0')}"
}

@Keep
@IgnoreExtraProperties
data class TrackActivityDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val videoUrl: String = "",
    val title: String = "",
    val artist: String = "",
    val durationSeconds: Long = 0L,
    val thumbnailUrl: String = "",
    val album: String = "",
    val viewCount: Long = 0L,
    val liked: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toDomain(): SwaraTrack = SwaraTrack(
        videoUrl = videoUrl,
        title = title,
        artist = artist,
        durationSeconds = durationSeconds,
        thumbnailUrl = thumbnailUrl,
        album = album,
        viewCount = viewCount,
    )
}

private val SAFE_DOC_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,128}$")

/**
 * Produces a deterministic, rules-safe Firestore document ID matching ^[a-zA-Z0-9_-]{1,128}$.
 */
fun sanitizeTrackDocId(videoUrl: String): String {
    val candidate = SwaraTrack.extractVideoId(videoUrl).trim()
    if (SAFE_DOC_ID_REGEX.matches(candidate)) {
        return candidate
    }
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(videoUrl.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(32)
}
