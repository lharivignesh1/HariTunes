package com.example.data.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.music.StreamOption
import com.example.data.music.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Entity(tableName = "local_tracks")
data class LocalTrackEntity(
    @PrimaryKey val uriString: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val addedAt: Long = System.currentTimeMillis()
)

@Dao
interface LocalTrackDao {
    @Query("SELECT * FROM local_tracks ORDER BY addedAt DESC")
    fun observeLocalTracks(): Flow<List<LocalTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tracks: List<LocalTrackEntity>)

    @Query("DELETE FROM local_tracks WHERE uriString = :uriString")
    suspend fun deleteByUri(uriString: String)

    @Query("DELETE FROM local_tracks")
    suspend fun clearAll()
}

@Database(entities = [LocalTrackEntity::class], version = 1, exportSchema = false)
abstract class HariLocalDatabase : RoomDatabase() {
    abstract fun localTrackDao(): LocalTrackDao

    companion object {
        @Volatile
        private var INSTANCE: HariLocalDatabase? = null

        fun getInstance(context: Context): HariLocalDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HariLocalDatabase::class.java,
                    "hari_tunes_local.db"
                ).build().also { INSTANCE = it }
            }
    }
}

class LocalMusicRepository(private val context: Context) {
    private val dao = HariLocalDatabase.getInstance(context).localTrackDao()

    val localTracksFlow: Flow<List<Track>> = dao.observeLocalTracks().map { list ->
        list.map { entity ->
            Track(
                id = "local_${entity.uriString.hashCode().toUInt()}",
                title = entity.title,
                artist = entity.artist,
                album = entity.album,
                artworkUrl = "",
                durationSec = entity.durationSec,
                language = "Local",
                year = "",
                streamOptions = listOf(StreamOption(quality = "Local", url = entity.uriString)),
                localUri = entity.uriString,
                sourceProvider = "Local Storage"
            )
        }
    }

    suspend fun importLocalAudioUris(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        val entities = mutableListOf<LocalTrackEntity>()
        val contentResolver = context.contentResolver
        for (uri in uris) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
                // Some document providers do not grant persistable permissions; still playable in session.
            }

            var displayName = "Local Audio"
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            displayName = cursor.getString(idx)
                                ?.substringBeforeLast('.')
                                ?.ifBlank { "Local Audio" }
                                ?: "Local Audio"
                        }
                    }
                }

            var title = displayName
            var artist = "Local Artist"
            var album = "Device Library"
            var durationSec = 0

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.takeIf { it.isNotBlank() }?.let { title = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.takeIf { it.isNotBlank() }?.let { artist = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.takeIf { it.isNotBlank() }?.let { album = it }
                durationSec = ((retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L) / 1000L).toInt()
            } catch (_: Exception) {
                // Keep fallback file name metadata
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }

            entities.add(
                LocalTrackEntity(
                    uriString = uri.toString(),
                    title = title,
                    artist = artist,
                    album = album,
                    durationSec = durationSec
                )
            )
        }
        if (entities.isNotEmpty()) {
            dao.insertAll(entities)
        }
        entities.size
    }

    suspend fun removeLocalTrack(uriString: String) {
        dao.deleteByUri(uriString)
    }
}
