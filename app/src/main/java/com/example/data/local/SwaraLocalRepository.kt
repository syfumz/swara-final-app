package com.example.data.local

import com.example.model.SwaraTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SwaraLocalRepository(private val trackDao: TrackDao) {

    val recentlyPlayed: Flow<List<SwaraTrack>> =
        trackDao.getRecentlyPlayed().map { list -> list.map { it.toDomain() } }

    val mostPlayed: Flow<List<SwaraTrack>> =
        trackDao.getMostPlayed().map { list -> list.map { it.toDomain() } }

    val likedTracks: Flow<List<SwaraTrack>> =
        trackDao.getLikedTracks().map { list -> list.map { it.toDomain() } }

    val likedVideoUrls: Flow<Set<String>> =
        trackDao.getLikedVideoUrls().map { it.toSet() }

    suspend fun recordPlay(track: SwaraTrack) {
        val existing = trackDao.getByUrl(track.videoUrl)
        val updated = if (existing != null) {
            existing.copy(
                title = track.title,
                artist = track.artist,
                durationSeconds = track.durationSeconds,
                thumbnailUrl = track.thumbnailUrl.ifBlank { existing.thumbnailUrl },
                playCount = existing.playCount + 1,
                lastPlayedAt = System.currentTimeMillis(),
            )
        } else {
            TrackEntity.fromDomain(
                track = track,
                isLiked = false,
                playCount = 1,
                lastPlayedAt = System.currentTimeMillis(),
            )
        }
        trackDao.upsert(updated)
    }

    suspend fun toggleLike(track: SwaraTrack) {
        val existing = trackDao.getByUrl(track.videoUrl)
        val updated = if (existing != null) {
            existing.copy(
                isLiked = !existing.isLiked,
                lastPlayedAt = if (existing.lastPlayedAt == 0L) System.currentTimeMillis() else existing.lastPlayedAt,
            )
        } else {
            TrackEntity.fromDomain(
                track = track,
                isLiked = true,
                playCount = 0,
                lastPlayedAt = System.currentTimeMillis(),
            )
        }
        trackDao.upsert(updated)
    }

    suspend fun getAllTracksSnapshot(): List<TrackEntity> = trackDao.getAllTracks()
}
