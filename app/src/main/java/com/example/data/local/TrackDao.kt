package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT 20")
    fun getRecentlyPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE playCount > 0 ORDER BY playCount DESC, lastPlayedAt DESC LIMIT 20")
    fun getMostPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isLiked = 1 ORDER BY lastPlayedAt DESC")
    fun getLikedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT videoUrl FROM tracks WHERE isLiked = 1")
    fun getLikedVideoUrls(): Flow<List<String>>

    @Query("SELECT * FROM tracks WHERE videoUrl = :videoUrl LIMIT 1")
    suspend fun getByUrl(videoUrl: String): TrackEntity?

    @Query("SELECT * FROM tracks")
    suspend fun getAllTracks(): List<TrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TrackEntity)
}
