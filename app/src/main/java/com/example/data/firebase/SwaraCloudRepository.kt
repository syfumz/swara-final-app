package com.example.data.firebase

import android.util.Log
import com.example.data.local.TrackEntity
import com.example.model.PlaybackEngineMode
import com.example.model.SwaraTrack
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SwaraCloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) {
    private fun profileDoc(userId: String) =
        db.collection(USERS_COLLECTION).document(userId)

    private fun counterDoc() =
        db.collection(COUNTERS_COLLECTION).document(USERS_COUNTER_DOC)

    private fun tracksCol(userId: String) =
        db.collection(USERS_COLLECTION).document(userId).collection(TRACKS_COLLECTION)

    fun observeProfile(userId: String): Flow<UserProfileDoc?> {
        return profileDoc(userId)
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) {
                    null
                } else {
                    snapshot.toObject(
                        UserProfileDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
            }
    }

    fun observeTracks(userId: String): Flow<List<TrackActivityDoc>> {
        return tracksCol(userId)
            .snapshots()
            .map { querySnapshot ->
                querySnapshot.documents.mapNotNull { doc ->
                    doc.toObject(
                        TrackActivityDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
            }
    }

    suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        photoUrl: String?,
        defaultEngineMode: PlaybackEngineMode,
    ): Result<UserProfileDoc?> {
        val path = "$USERS_COLLECTION/$userId"
        val uid = auth.currentUser?.uid
        if (uid == null || uid != userId) {
            return Result.failure(IllegalStateException("Not authenticated for profile sync"))
        }

        val safeName = displayName.trim().ifBlank { "Swara Listener" }.take(MAX_DISPLAY_NAME)
        val safePhoto = photoUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_URL)

        return try {
            val resultProfile = db.runTransaction { transaction ->
                val userRef = profileDoc(userId)
                val cRef = counterDoc()

                // Firestore transactions require all reads before any writes
                val userSnap = transaction.get(userRef)
                val counterSnap = transaction.get(cRef)

                val existingProfile = if (userSnap.exists()) {
                    userSnap.toObject(
                        UserProfileDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                } else {
                    null
                }

                val existingNumber = existingProfile?.memberNumber
                val existingSwaraId = existingProfile?.swaraId

                if (userSnap.exists() && existingNumber != null && existingNumber >= 1 && !existingSwaraId.isNullOrBlank()) {
                    val updates = mutableMapOf<String, Any>(
                        "displayName" to safeName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    if (safePhoto != null) {
                        updates["photoUrl"] = safePhoto
                    }
                    transaction.update(userRef, updates)
                    existingProfile.copy(
                        displayName = safeName,
                        photoUrl = safePhoto ?: existingProfile.photoUrl,
                    )
                } else {
                    val currentCounter = counterSnap.getLong("lastNumber")?.toInt() ?: 0
                    val nextNumber = (currentCounter + 1).coerceAtLeast(1)
                    val assignedSwaraId = formatSwaraId(nextNumber)

                    if (counterSnap.exists()) {
                        transaction.update(
                            cRef,
                            mapOf(
                                "lastNumber" to nextNumber,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    } else {
                        transaction.set(
                            cRef,
                            mapOf(
                                "lastNumber" to nextNumber,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }

                    if (userSnap.exists()) {
                        val updates = mutableMapOf<String, Any>(
                            "displayName" to safeName,
                            "memberNumber" to nextNumber,
                            "swaraId" to assignedSwaraId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                        if (safePhoto != null) {
                            updates["photoUrl"] = safePhoto
                        }
                        transaction.update(userRef, updates)
                        (existingProfile ?: UserProfileDoc(id = userId, userId = userId)).copy(
                            displayName = safeName,
                            photoUrl = safePhoto ?: existingProfile?.photoUrl,
                            memberNumber = nextNumber,
                            swaraId = assignedSwaraId,
                        )
                    } else {
                        val payload = buildMap<String, Any?> {
                            put("userId", userId)
                            put("displayName", safeName)
                            put("photoUrl", safePhoto)
                            put("preferredEngineMode", defaultEngineMode.name)
                            put("localDataMigrated", false)
                            put("memberNumber", nextNumber)
                            put("swaraId", assignedSwaraId)
                            put("createdAt", FieldValue.serverTimestamp())
                            put("updatedAt", FieldValue.serverTimestamp())
                        }.filterValues { it != null }
                        transaction.set(userRef, payload)
                        UserProfileDoc(
                            id = userId,
                            userId = userId,
                            displayName = safeName,
                            photoUrl = safePhoto,
                            preferredEngineMode = defaultEngineMode.name,
                            localDataMigrated = false,
                            memberNumber = nextNumber,
                            swaraId = assignedSwaraId,
                        )
                    }
                }
            }.await()

            Result.success(resultProfile)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val msg = handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(msg, e))
        }
    }

    suspend fun updateEngineMode(
        userId: String,
        mode: PlaybackEngineMode,
        displayNameFallback: String = "Swara Listener",
        photoUrlFallback: String? = null,
    ): Result<Unit> {
        val path = "$USERS_COLLECTION/$userId"
        val uid = auth.currentUser?.uid
        if (uid == null || uid != userId) {
            return Result.failure(IllegalStateException("Not authenticated"))
        }

        return try {
            val ref = profileDoc(userId)
            val snapshot = ref.get().await()
            if (snapshot.exists()) {
                ref.update(
                    mapOf(
                        "preferredEngineMode" to mode.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                val payload = buildMap<String, Any?> {
                    put("userId", userId)
                    put("displayName", displayNameFallback.trim().ifBlank { "Swara Listener" }.take(MAX_DISPLAY_NAME))
                    put("photoUrl", photoUrlFallback?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_URL))
                    put("preferredEngineMode", mode.name)
                    put("localDataMigrated", false)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val msg = handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(msg, e))
        }
    }

    suspend fun markLocalMigrated(userId: String): Result<Unit> {
        val path = "$USERS_COLLECTION/$userId"
        val uid = auth.currentUser?.uid
        if (uid == null || uid != userId) {
            return Result.failure(IllegalStateException("Not authenticated"))
        }

        return try {
            profileDoc(userId).update(
                mapOf(
                    "localDataMigrated" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val msg = handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(Exception(msg, e))
        }
    }

    suspend fun recordPlay(userId: String, track: SwaraTrack): Result<Unit> {
        val docId = sanitizeTrackDocId(track.videoUrl)
        val path = "$USERS_COLLECTION/$userId/$TRACKS_COLLECTION/$docId"
        val uid = auth.currentUser?.uid
        if (uid == null || uid != userId || track.videoUrl.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid track or user"))
        }

        val nowMs = System.currentTimeMillis().coerceAtLeast(0L)
        return try {
            val ref = tracksCol(userId).document(docId)
            val snapshot = ref.get().await()
            if (snapshot.exists()) {
                val existing = snapshot.toObject(
                    TrackActivityDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
                val nextCount = ((existing?.playCount ?: 0) + 1).coerceIn(0, MAX_PLAY_COUNT)
                val safeThumb = track.thumbnailUrl.ifBlank { existing?.thumbnailUrl.orEmpty() }.take(MAX_URL)
                val safeAlbum = track.album.ifBlank { existing?.album.orEmpty() }.take(MAX_ALBUM)
                ref.update(
                    mapOf(
                        "title" to track.title.trim().ifBlank { "Untitled" }.take(MAX_TITLE),
                        "artist" to track.artist.trim().take(MAX_ARTIST),
                        "durationSeconds" to track.durationSeconds.coerceIn(0L, MAX_DURATION_SEC),
                        "thumbnailUrl" to safeThumb,
                        "album" to safeAlbum,
                        "viewCount" to maxOf(track.viewCount, existing?.viewCount ?: 0L).coerceAtLeast(0L),
                        "playCount" to nextCount,
                        "lastPlayedAt" to nowMs,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                val payload = buildNewTrackPayload(
                    userId = userId,
                    track = track,
                    liked = false,
                    playCount = 1,
                    lastPlayedAt = nowMs,
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val msg = handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(msg, e))
        }
    }

    suspend fun toggleLike(userId: String, track: SwaraTrack): Result<Boolean> {
        val docId = sanitizeTrackDocId(track.videoUrl)
        val path = "$USERS_COLLECTION/$userId/$TRACKS_COLLECTION/$docId"
        val uid = auth.currentUser?.uid
        if (uid == null || uid != userId || track.videoUrl.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid track or user"))
        }

        val nowMs = System.currentTimeMillis().coerceAtLeast(0L)
        return try {
            val ref = tracksCol(userId).document(docId)
            val snapshot = ref.get().await()
            val newLiked = if (snapshot.exists()) {
                val existing = snapshot.toObject(
                    TrackActivityDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
                val targetLiked = !(existing?.liked ?: false)
                val preservedLastPlayed = existing?.lastPlayedAt?.takeIf { it > 0L } ?: nowMs
                ref.update(
                    mapOf(
                        "title" to track.title.trim().ifBlank { "Untitled" }.take(MAX_TITLE),
                        "artist" to track.artist.trim().take(MAX_ARTIST),
                        "durationSeconds" to track.durationSeconds.coerceIn(0L, MAX_DURATION_SEC),
                        "thumbnailUrl" to track.thumbnailUrl.ifBlank { existing?.thumbnailUrl.orEmpty() }.take(MAX_URL),
                        "album" to track.album.ifBlank { existing?.album.orEmpty() }.take(MAX_ALBUM),
                        "liked" to targetLiked,
                        "lastPlayedAt" to preservedLastPlayed,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                targetLiked
            } else {
                val payload = buildNewTrackPayload(
                    userId = userId,
                    track = track,
                    liked = true,
                    playCount = 0,
                    lastPlayedAt = nowMs,
                )
                ref.set(payload).await()
                true
            }
            Result.success(newLiked)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val msg = handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(Exception(msg, e))
        }
    }

    /**
     * One-time idempotent merge of pre-existing local Room records into Firestore.
     * Merges playCount via max, lastPlayedAt via max, and liked via logical OR.
     */
    suspend fun mergeLocalTracks(
        userId: String,
        localTracks: List<TrackEntity>,
    ): Result<Int> {
        val uid = auth.currentUser?.uid
        if (uid == null || uid != userId) {
            return Result.failure(IllegalStateException("Not authenticated"))
        }
        if (localTracks.isEmpty()) return Result.success(0)

        var mergedCount = 0
        return try {
            for (entity in localTracks) {
                if (entity.videoUrl.isBlank()) continue
                val docId = sanitizeTrackDocId(entity.videoUrl)
                val ref = tracksCol(userId).document(docId)
                val snapshot = ref.get().await()
                if (snapshot.exists()) {
                    val existing = snapshot.toObject(
                        TrackActivityDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                    val mergedPlayCount = maxOf(existing?.playCount ?: 0, entity.playCount).coerceIn(0, MAX_PLAY_COUNT)
                    val mergedLastPlayed = maxOf(existing?.lastPlayedAt ?: 0L, entity.lastPlayedAt).coerceAtLeast(0L)
                    val mergedLiked = (existing?.liked ?: false) || entity.isLiked
                    ref.update(
                        mapOf(
                            "title" to existing?.title?.ifBlank { entity.title }.orEmpty().ifBlank { "Untitled" }.take(MAX_TITLE),
                            "artist" to existing?.artist?.ifBlank { entity.artist }.orEmpty().take(MAX_ARTIST),
                            "durationSeconds" to maxOf(existing?.durationSeconds ?: 0L, entity.durationSeconds).coerceIn(0L, MAX_DURATION_SEC),
                            "thumbnailUrl" to existing?.thumbnailUrl?.ifBlank { entity.thumbnailUrl }.orEmpty().take(MAX_URL),
                            "album" to existing?.album?.ifBlank { entity.album }.orEmpty().take(MAX_ALBUM),
                            "viewCount" to maxOf(existing?.viewCount ?: 0L, entity.viewCount).coerceAtLeast(0L),
                            "liked" to mergedLiked,
                            "playCount" to mergedPlayCount,
                            "lastPlayedAt" to mergedLastPlayed,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                } else {
                    val payload = buildNewTrackPayload(
                        userId = userId,
                        track = entity.toDomain(),
                        liked = entity.isLiked,
                        playCount = entity.playCount,
                        lastPlayedAt = entity.lastPlayedAt,
                    )
                    ref.set(payload).await()
                }
                mergedCount++
            }
            Log.i("SwaraCloudSync", "Merged $mergedCount local Room track(s) into Firestore")
            Result.success(mergedCount)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val msg = handleFirestoreError(e, OperationType.WRITE, "$USERS_COLLECTION/$userId/$TRACKS_COLLECTION")
            Result.failure(Exception(msg, e))
        }
    }

    private fun buildNewTrackPayload(
        userId: String,
        track: SwaraTrack,
        liked: Boolean,
        playCount: Int,
        lastPlayedAt: Long,
    ): Map<String, Any> = mapOf(
        "userId" to userId,
        "videoUrl" to track.videoUrl.trim().take(MAX_VIDEO_URL),
        "title" to track.title.trim().ifBlank { "Untitled" }.take(MAX_TITLE),
        "artist" to track.artist.trim().take(MAX_ARTIST),
        "durationSeconds" to track.durationSeconds.coerceIn(0L, MAX_DURATION_SEC),
        "thumbnailUrl" to track.thumbnailUrl.trim().take(MAX_URL),
        "album" to track.album.trim().take(MAX_ALBUM),
        "viewCount" to track.viewCount.coerceAtLeast(0L),
        "liked" to liked,
        "playCount" to playCount.coerceIn(0, MAX_PLAY_COUNT),
        "lastPlayedAt" to lastPlayedAt.coerceAtLeast(0L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    companion object {
        private const val COUNTERS_COLLECTION = "counters"
        private const val USERS_COUNTER_DOC = "users"
        private const val USERS_COLLECTION = "users"
        private const val TRACKS_COLLECTION = "tracks"
        private const val MAX_DISPLAY_NAME = 120
        private const val MAX_VIDEO_URL = 500
        private const val MAX_TITLE = 300
        private const val MAX_ARTIST = 200
        private const val MAX_ALBUM = 200
        private const val MAX_URL = 1000
        private const val MAX_DURATION_SEC = 86_400L
        private const val MAX_PLAY_COUNT = 1_000_000
    }
}
