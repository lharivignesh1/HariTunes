package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.music.Track
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID

class CloudLibraryRepository(private val dbProvider: () -> FirebaseFirestore) {

    constructor(db: FirebaseFirestore) : this({ db })

    constructor(context: Context) : this(
        {
            val appCtx = context.applicationContext
            FirebaseFirestore.getInstance(
                appCtx.getString(R.string.firestore_database_id)
            )
        }
    )

    private val db: FirebaseFirestore by lazy { dbProvider() }
    private val auth by lazy { Firebase.auth }

    private suspend fun getDbOnIo(): FirebaseFirestore = withContext(Dispatchers.IO) { db }

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        require(!uid.isNullOrBlank()) { "User must be signed in with Google before accessing cloud library." }
        return uid
    }

    private fun <T> Flow<T>.wrapFirestoreFlow(uid: String, op: OperationType, path: String): Flow<T> =
        this.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, op, path)
            }
            throw error
        }

    fun observeUserProfile(): Flow<UserProfileDoc?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        val firestore = getDbOnIo()
        emitAll(
            firestore.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .wrapFirestoreFlow(uid, OperationType.GET, path)
        )
    }

    suspend fun ensureUserProfile(
        displayName: String,
        photoUrl: String?,
        themeMode: String = "DARK_GLASS",
        audioQuality: String = "320kbps",
        preferredLanguage: String = "Tamil"
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            val safeName = displayName.trim().ifBlank { "Hari Listener" }.take(80)
            if (!snap.exists()) {
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", safeName)
                    if (!photoUrl.isNullOrBlank()) put("photoUrl", photoUrl.take(1000))
                    put("themeMode", themeMode)
                    put("audioQuality", audioQuality)
                    put("preferredLanguage", preferredLanguage.take(40))
                    put("autoplayEnabled", true)
                    put("crossfadeSeconds", 0)
                    put("playbackSpeed", 1.0)
                    put("totalListeningSeconds", 0)
                    put("streakDays", 1)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            } else {
                val update = buildMap<String, Any> {
                    put("displayName", safeName)
                    if (!photoUrl.isNullOrBlank()) put("photoUrl", photoUrl.take(1000))
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(update).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(
        themeMode: String? = null,
        audioQuality: String? = null,
        preferredLanguage: String? = null,
        autoplayEnabled: Boolean? = null,
        crossfadeSeconds: Int? = null,
        playbackSpeed: Double? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            themeMode?.let { updates["themeMode"] = it }
            audioQuality?.let { updates["audioQuality"] = it }
            preferredLanguage?.let { updates["preferredLanguage"] = it.take(40) }
            autoplayEnabled?.let { updates["autoplayEnabled"] = it }
            crossfadeSeconds?.let { updates["crossfadeSeconds"] = it.coerceIn(0, 12) }
            playbackSpeed?.let { updates["playbackSpeed"] = it.coerceIn(0.5, 2.0) }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun incrementListeningSeconds(seconds: Int): Result<Unit> {
        if (seconds <= 0) return Result.success(Unit)
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "totalListeningSeconds" to FieldValue.increment(seconds.toLong()),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeLikedSongs(): Flow<List<LikedSongDoc>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/likedSongs"
        val firestore = getDbOnIo()
        emitAll(
            firestore.collection("users").document(uid).collection("likedSongs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { it.toObjects(LikedSongDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun toggleLikeSong(track: Track, currentlyLiked: Boolean): Result<Boolean> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docId = sanitizeFirestoreId(track.id)
        val path = "users/$uid/likedSongs/$docId"
        return try {
            val docRef = db.collection("users").document(uid).collection("likedSongs").document(docId)
            if (currentlyLiked) {
                docRef.delete().await()
                Result.success(false)
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "songId" to track.id.take(128),
                    "title" to track.title.ifBlank { "Untitled" }.take(200),
                    "artist" to track.artist.ifBlank { "Unknown Artist" }.take(200),
                    "album" to track.album.take(200),
                    "artworkUrl" to track.artworkUrl.take(1000),
                    "durationSec" to track.durationSec.coerceIn(0, 86400),
                    "language" to track.language.take(50),
                    "year" to track.year.take(20),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (currentlyLiked) OperationType.DELETE else OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observePlaylists(): Flow<List<UserPlaylistDoc>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/playlists"
        val firestore = getDbOnIo()
        emitAll(
            firestore.collection("users").document(uid).collection("playlists")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { it.toObjects(UserPlaylistDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun createPlaylist(
        name: String,
        description: String = "",
        visibility: String = "PRIVATE",
        folder: String = "",
        initialTracks: List<Track> = emptyList()
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeName = name.trim().take(100)
        if (safeName.isEmpty()) return Result.failure(IllegalArgumentException("Playlist name cannot be empty"))
        val playlistId = sanitizeFirestoreId("pl_${UUID.randomUUID().toString().replace("-", "").take(12)}")
        val path = "users/$uid/playlists/$playlistId"
        return try {
            val playlistRef = db.collection("users").document(uid).collection("playlists").document(playlistId)
            val safeVisibility = if (visibility == "PUBLIC") "PUBLIC" else "PRIVATE"
            val coverArt = initialTracks.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty().take(1000)
            val payload = mapOf(
                "userId" to uid,
                "name" to safeName,
                "description" to description.trim().take(300),
                "artworkUrl" to coverArt,
                "visibility" to safeVisibility,
                "folder" to folder.trim().take(60),
                "trackCount" to initialTracks.size.coerceIn(0, 500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            playlistRef.set(payload).await()
            initialTracks.take(50).forEachIndexed { index, track ->
                val trackDocId = sanitizeFirestoreId("${index}_${track.id}")
                val trackPayload = mapOf(
                    "userId" to uid,
                    "songId" to track.id.take(128),
                    "title" to track.title.ifBlank { "Untitled" }.take(200),
                    "artist" to track.artist.ifBlank { "Unknown Artist" }.take(200),
                    "album" to track.album.take(200),
                    "artworkUrl" to track.artworkUrl.take(1000),
                    "durationSec" to track.durationSec.coerceIn(0, 86400),
                    "language" to track.language.take(50),
                    "position" to index,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                playlistRef.collection("tracks").document(trackDocId).set(trackPayload).await()
            }
            Result.success(playlistId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePlaylist(
        playlistId: String,
        name: String? = null,
        description: String? = null,
        visibility: String? = null,
        folder: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeId = sanitizeFirestoreId(playlistId)
        val path = "users/$uid/playlists/$safeId"
        return try {
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            name?.trim()?.take(100)?.takeIf { it.isNotEmpty() }?.let { updates["name"] = it }
            description?.trim()?.take(300)?.let { updates["description"] = it }
            visibility?.let { updates["visibility"] = if (it == "PUBLIC") "PUBLIC" else "PRIVATE" }
            folder?.trim()?.take(60)?.let { updates["folder"] = it }
            db.collection("users").document(uid).collection("playlists").document(safeId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeId = sanitizeFirestoreId(playlistId)
        val path = "users/$uid/playlists/$safeId"
        return try {
            val playlistRef = db.collection("users").document(uid).collection("playlists").document(safeId)
            val tracks = playlistRef.collection("tracks").get().await()
            tracks.documents.forEach { it.reference.delete().await() }
            playlistRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observePlaylistTracks(playlistId: String): Flow<List<PlaylistTrackDoc>> = flow {
        val uid = requireUserId()
        val safeId = sanitizeFirestoreId(playlistId)
        val path = "users/$uid/playlists/$safeId/tracks"
        val firestore = getDbOnIo()
        emitAll(
            firestore.collection("users").document(uid)
                .collection("playlists").document(safeId)
                .collection("tracks")
                .orderBy("position", Query.Direction.ASCENDING)
                .snapshots()
                .map { it.toObjects(PlaylistTrackDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun addTrackToPlaylist(playlistId: String, track: Track, currentCount: Int): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safePlId = sanitizeFirestoreId(playlistId)
        val trackDocId = sanitizeFirestoreId("t_${track.id}")
        val path = "users/$uid/playlists/$safePlId/tracks/$trackDocId"
        return try {
            val plRef = db.collection("users").document(uid).collection("playlists").document(safePlId)
            val trackPayload = mapOf(
                "userId" to uid,
                "songId" to track.id.take(128),
                "title" to track.title.ifBlank { "Untitled" }.take(200),
                "artist" to track.artist.ifBlank { "Unknown Artist" }.take(200),
                "album" to track.album.take(200),
                "artworkUrl" to track.artworkUrl.take(1000),
                "durationSec" to track.durationSec.coerceIn(0, 86400),
                "language" to track.language.take(50),
                "position" to currentCount.coerceIn(0, 1000),
                "createdAt" to FieldValue.serverTimestamp()
            )
            plRef.collection("tracks").document(trackDocId).set(trackPayload).await()
            val plUpdates = mutableMapOf<String, Any>(
                "trackCount" to (currentCount + 1).coerceIn(0, 500),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (currentCount == 0 && track.artworkUrl.isNotBlank()) {
                plUpdates["artworkUrl"] = track.artworkUrl.take(1000)
            }
            plRef.update(plUpdates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, trackDocId: String, newCount: Int): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safePlId = sanitizeFirestoreId(playlistId)
        val safeTrackId = sanitizeFirestoreId(trackDocId)
        val path = "users/$uid/playlists/$safePlId/tracks/$safeTrackId"
        return try {
            val plRef = db.collection("users").document(uid).collection("playlists").document(safePlId)
            plRef.collection("tracks").document(safeTrackId).delete().await()
            plRef.update(
                mapOf(
                    "trackCount" to newCount.coerceIn(0, 500),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun reorderPlaylistTrack(playlistId: String, trackDocId: String, newPosition: Int): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safePlId = sanitizeFirestoreId(playlistId)
        val safeTrackId = sanitizeFirestoreId(trackDocId)
        val path = "users/$uid/playlists/$safePlId/tracks/$safeTrackId"
        return try {
            db.collection("users").document(uid)
                .collection("playlists").document(safePlId)
                .collection("tracks").document(safeTrackId)
                .update(mapOf("position" to newPosition.coerceIn(0, 1000)))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeHistory(): Flow<List<PlaybackHistoryDoc>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/history"
        val firestore = getDbOnIo()
        emitAll(
            firestore.collection("users").document(uid).collection("history")
                .orderBy("playedAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { it.toObjects(PlaybackHistoryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun recordPlayback(track: Track, listenedSec: Int, genre: String = "Music"): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val entryId = sanitizeFirestoreId("h_${System.currentTimeMillis()}_${track.id.take(16)}")
        val path = "users/$uid/history/$entryId"
        return try {
            val payload = mapOf(
                "userId" to uid,
                "songId" to track.id.take(128),
                "title" to track.title.ifBlank { "Untitled" }.take(200),
                "artist" to track.artist.ifBlank { "Unknown Artist" }.take(200),
                "album" to track.album.take(200),
                "artworkUrl" to track.artworkUrl.take(1000),
                "durationSec" to track.durationSec.coerceIn(0, 86400),
                "listenedSec" to listenedSec.coerceIn(0, 86400),
                "language" to track.language.ifBlank { "Global" }.take(50),
                "genre" to genre.take(60),
                "playedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("history").document(entryId).set(payload).await()
            if (listenedSec > 0) {
                incrementListeningSeconds(listenedSec)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearHistory(entryIds: List<String>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/history"
        return try {
            val col = db.collection("users").document(uid).collection("history")
            entryIds.take(100).forEach { id ->
                col.document(sanitizeFirestoreId(id)).delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeFollowedArtists(): Flow<List<FollowedArtistDoc>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/followedArtists"
        val firestore = getDbOnIo()
        emitAll(
            firestore.collection("users").document(uid).collection("followedArtists")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { it.toObjects(FollowedArtistDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .wrapFirestoreFlow(uid, OperationType.LIST, path)
        )
    }

    suspend fun toggleFollowArtist(name: String, artworkUrl: String, currentlyFollowing: Boolean): Result<Boolean> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val artistKey = sanitizeFirestoreId(name.lowercase())
        val path = "users/$uid/followedArtists/$artistKey"
        return try {
            val docRef = db.collection("users").document(uid).collection("followedArtists").document(artistKey)
            if (currentlyFollowing) {
                docRef.delete().await()
                Result.success(false)
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "name" to name.trim().ifBlank { "Artist" }.take(120),
                    "artworkUrl" to artworkUrl.take(1000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (currentlyFollowing) OperationType.DELETE else OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
