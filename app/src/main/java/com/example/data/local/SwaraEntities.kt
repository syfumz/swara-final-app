package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.model.DownloadStatus
import com.example.model.DownloadedTrack
import com.example.model.MusicBrainzMetadata
import com.example.model.SwaraTrack

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "playlist_items",
    primaryKeys = ["playlistId", "videoUrl"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlistId")],
)
data class PlaylistItemEntity(
    val playlistId: Long,
    val videoUrl: String,
    val title: String,
    val artist: String,
    val durationSeconds: Long,
    val thumbnailUrl: String,
    val album: String = "",
    val viewCount: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val position: Int = 0,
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
        fun fromDomain(playlistId: Long, track: SwaraTrack, position: Int): PlaylistItemEntity =
            PlaylistItemEntity(
                playlistId = playlistId,
                videoUrl = track.videoUrl,
                title = track.title,
                artist = track.artist,
                durationSeconds = track.durationSeconds,
                thumbnailUrl = track.thumbnailUrl,
                album = track.album,
                viewCount = track.viewCount,
                addedAt = System.currentTimeMillis(),
                position = position,
            )
    }
}

@Entity(tableName = "lyrics_cache")
data class LyricsCacheEntity(
    @PrimaryKey val cacheKey: String,
    val rawSyncedLines: String = "",
    val plainLyrics: String = "",
    val isSynced: Boolean = false,
    val fetchedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "musicbrainz_cache")
data class MusicBrainzCacheEntity(
    @PrimaryKey val cacheKey: String,
    val recordingId: String,
    val matchedTitle: String,
    val matchedArtist: String,
    val album: String = "",
    val releaseYear: String = "",
    val fetchedAt: Long = System.currentTimeMillis(),
) {
    fun toDomain(): MusicBrainzMetadata = MusicBrainzMetadata(
        recordingId = recordingId,
        matchedTitle = matchedTitle,
        matchedArtist = matchedArtist,
        album = album,
        releaseYear = releaseYear,
        fetchedAt = fetchedAt,
    )

    companion object {
        fun fromDomain(cacheKey: String, meta: MusicBrainzMetadata): MusicBrainzCacheEntity =
            MusicBrainzCacheEntity(
                cacheKey = cacheKey,
                recordingId = meta.recordingId,
                matchedTitle = meta.matchedTitle,
                matchedArtist = meta.matchedArtist,
                album = meta.album,
                releaseYear = meta.releaseYear,
                fetchedAt = if (meta.fetchedAt > 0L) meta.fetchedAt else System.currentTimeMillis(),
            )
    }
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val videoUrl: String,
    val title: String,
    val artist: String,
    val durationSeconds: Long,
    val thumbnailUrl: String,
    val album: String = "",
    val localFilePath: String,
    val status: String,
    val progressPercent: Int = 0,
    val fileSizeBytes: Long = 0L,
    val downloadedAt: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
) {
    fun toDomain(): DownloadedTrack = DownloadedTrack(
        track = SwaraTrack(
            videoUrl = videoUrl,
            title = title,
            artist = artist,
            durationSeconds = durationSeconds,
            thumbnailUrl = thumbnailUrl,
            album = album,
        ),
        localFilePath = localFilePath,
        status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.FAILED),
        progressPercent = progressPercent,
        fileSizeBytes = fileSizeBytes,
        downloadedAt = downloadedAt,
        errorMessage = errorMessage,
    )

    companion object {
        fun fromDomain(
            track: SwaraTrack,
            localFilePath: String,
            status: DownloadStatus,
            progressPercent: Int,
            fileSizeBytes: Long = 0L,
            errorMessage: String? = null,
        ): DownloadEntity = DownloadEntity(
            videoUrl = track.videoUrl,
            title = track.title,
            artist = track.artist,
            durationSeconds = track.durationSeconds,
            thumbnailUrl = track.thumbnailUrl,
            album = track.album,
            localFilePath = localFilePath,
            status = status.name,
            progressPercent = progressPercent,
            fileSizeBytes = fileSizeBytes,
            downloadedAt = System.currentTimeMillis(),
            errorMessage = errorMessage,
        )
    }
}
