package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.SwaraTrack

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val videoUrl: String,
    val title: String,
    val artist: String,
    val durationSeconds: Long,
    val thumbnailUrl: String,
    val album: String = "",
    val viewCount: Long = 0L,
    val isLiked: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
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

    companion object {
        fun fromDomain(
            track: SwaraTrack,
            isLiked: Boolean = false,
            playCount: Int = 0,
            lastPlayedAt: Long = 0L,
        ): TrackEntity = TrackEntity(
            videoUrl = track.videoUrl,
            title = track.title,
            artist = track.artist,
            durationSeconds = track.durationSeconds,
            thumbnailUrl = track.thumbnailUrl,
            album = track.album,
            viewCount = track.viewCount,
            isLiked = isLiked,
            playCount = playCount,
            lastPlayedAt = lastPlayedAt,
        )
    }
}
