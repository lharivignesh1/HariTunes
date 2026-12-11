package com.example.data.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Hari Listener",
    val photoUrl: String? = null,
    val themeMode: String = "DARK_GLASS",
    val audioQuality: String = "320kbps",
    val preferredLanguage: String = "Tamil",
    val autoplayEnabled: Boolean = true,
    val crossfadeSeconds: Int = 0,
    val playbackSpeed: Double = 1.0,
    val totalListeningSeconds: Int = 0,
    val streakDays: Int = 1,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LikedSongDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val songId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String = "",
    val durationSec: Int = 0,
    val language: String = "",
    val year: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPlaylistDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val artworkUrl: String = "",
    val visibility: String = "PRIVATE",
    val folder: String = "",
    val trackCount: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PlaylistTrackDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val songId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String = "",
    val durationSec: Int = 0,
    val language: String = "",
    val position: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PlaybackHistoryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val songId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String = "",
    val durationSec: Int = 0,
    val listenedSec: Int = 0,
    val language: String = "",
    val genre: String = "",
    @ServerTimestamp val playedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FollowedArtistDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val artworkUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

fun sanitizeFirestoreId(raw: String): String {
    val cleaned = raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
    val nonEmpty = cleaned.ifBlank { "id_${System.currentTimeMillis()}" }
    return nonEmpty.take(120)
}
