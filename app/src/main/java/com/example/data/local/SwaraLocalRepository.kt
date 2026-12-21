package com.example.data.local

import com.example.model.DownloadStatus
import com.example.model.DownloadedTrack
import com.example.model.LyricLine
import com.example.model.MusicBrainzMetadata
import com.example.model.SwaraPlaylist
import com.example.model.SwaraTrack
import com.example.model.SyncedLyricsResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class SwaraLocalRepository(
    private val trackDao: TrackDao,
    private val libraryDao: SwaraLibraryDao,
) {

    val recentlyPlayed: Flow<List<SwaraTrack>> =
        trackDao.getRecentlyPlayed().map { list -> list.map { it.toDomain() } }

    val mostPlayed: Flow<List<SwaraTrack>> =
        trackDao.getMostPlayed().map { list -> list.map { it.toDomain() } }

    val likedTracks: Flow<List<SwaraTrack>> =
        trackDao.getLikedTracks().map { list -> list.map { it.toDomain() } }

    val likedVideoUrls: Flow<Set<String>> =
        trackDao.getLikedVideoUrls().map { it.toSet() }

    val playlists: Flow<List<SwaraPlaylist>> =
        combine(
            libraryDao.observePlaylists(),
            libraryDao.observeAllPlaylistItems(),
        ) { playlistRows, itemRows ->
            val grouped = itemRows.groupBy { it.playlistId }
            playlistRows.map { entity ->
                SwaraPlaylist(
                    id = entity.id,
                    name = entity.name,
                    createdAt = entity.createdAt,
                    tracks = grouped[entity.id].orEmpty().map { it.toDomain() },
                )
            }
        }

    val downloads: Flow<List<DownloadedTrack>> =
        libraryDao.observeDownloads().map { list -> list.map { it.toDomain() } }

    suspend fun recordPlay(track: SwaraTrack) {
        val existing = trackDao.getByUrl(track.videoUrl)
        val updated = if (existing != null) {
            existing.copy(
                title = track.title,
                artist = track.artist,
                durationSeconds = track.durationSeconds,
                thumbnailUrl = track.thumbnailUrl.ifBlank { existing.thumbnailUrl },
                album = track.album.ifBlank { existing.album },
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

    // --- Playlists ---
    suspend fun createPlaylist(name: String): Long {
        val clean = name.trim()
        if (clean.isEmpty()) return -1L
        return libraryDao.insertPlaylist(PlaylistEntity(name = clean))
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        libraryDao.renamePlaylist(playlistId, clean)
    }

    suspend fun deletePlaylist(playlistId: Long) {
        libraryDao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, track: SwaraTrack) {
        val nextPos = libraryDao.nextPlaylistPosition(playlistId)
        libraryDao.insertPlaylistItem(PlaylistItemEntity.fromDomain(playlistId, track, nextPos))
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, videoUrl: String) {
        libraryDao.removePlaylistItem(playlistId, videoUrl)
    }

    // --- Lyrics Cache ---
    suspend fun getCachedLyrics(cacheKey: String): SyncedLyricsResult? {
        val row = libraryDao.getLyricsCache(cacheKey) ?: return null
        val lines = if (row.rawSyncedLines.isNotBlank()) {
            row.rawSyncedLines.lines().mapNotNull { line ->
                val sep = line.indexOf('\t')
                if (sep <= 0) return@mapNotNull null
                val timeMs = line.substring(0, sep).toLongOrNull() ?: return@mapNotNull null
                val text = line.substring(sep + 1)
                if (text.isBlank()) null else LyricLine(timeMs, text)
            }
        } else {
            emptyList()
        }
        if (lines.isEmpty() && row.plainLyrics.isBlank()) return null
        return SyncedLyricsResult(
            lines = lines,
            plainLyrics = row.plainLyrics.ifBlank { null },
            isSynced = row.isSynced && lines.isNotEmpty(),
        )
    }

    suspend fun cacheLyrics(cacheKey: String, result: SyncedLyricsResult) {
        val serializedLines = result.lines.joinToString("\n") { "${it.timeMs}\t${it.text}" }
        libraryDao.upsertLyricsCache(
            LyricsCacheEntity(
                cacheKey = cacheKey,
                rawSyncedLines = serializedLines,
                plainLyrics = result.plainLyrics.orEmpty(),
                isSynced = result.isSynced,
                fetchedAt = System.currentTimeMillis(),
            ),
        )
    }

    // --- MusicBrainz Cache ---
    suspend fun getCachedMusicBrainz(cacheKey: String): MusicBrainzMetadata? {
        return libraryDao.getMusicBrainzCache(cacheKey)?.toDomain()
    }

    suspend fun cacheMusicBrainz(cacheKey: String, metadata: MusicBrainzMetadata) {
        libraryDao.upsertMusicBrainzCache(MusicBrainzCacheEntity.fromDomain(cacheKey, metadata))
    }

    // --- Downloads ---
    suspend fun getDownload(videoUrl: String): DownloadedTrack? {
        return libraryDao.getDownload(videoUrl)?.toDomain()
    }

    suspend fun upsertDownload(
        track: SwaraTrack,
        localFilePath: String,
        status: DownloadStatus,
        progressPercent: Int,
        fileSizeBytes: Long = 0L,
        errorMessage: String? = null,
    ) {
        libraryDao.upsertDownload(
            DownloadEntity.fromDomain(
                track = track,
                localFilePath = localFilePath,
                status = status,
                progressPercent = progressPercent,
                fileSizeBytes = fileSizeBytes,
                errorMessage = errorMessage,
            ),
        )
    }

    suspend fun deleteDownloadRecord(videoUrl: String) {
        libraryDao.deleteDownload(videoUrl)
    }
}
