package com.example.data.music.providers

import com.example.data.music.MusicSource
import com.example.data.music.PlaybackType
import com.example.data.music.ProviderStatus
import com.example.data.music.StreamOption
import com.example.data.music.Track
import com.example.data.music.TrackLicenseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AudiusArtistSummary(
    val id: String,
    val name: String,
    val handle: String,
    val profileImageUrl: String,
    val followerCount: Int
)

data class AudiusPlaylistSummary(
    val id: String,
    val name: String,
    val creatorName: String,
    val artworkUrl: String,
    val trackCount: Int
)

/**
 * Official Audius API provider (https://docs.audius.co/).
 * Supports dynamic discovery node resolution, track/artist/playlist search,
 * trending tracks, pagination, and authorised stream URL generation while
 * respecting track streamability, access gates, and download restrictions.
 */
class AudiusProvider(
    private val http: ProviderHttpClient = OkHttpProviderClient(),
    private val appNameProvider: () -> String = { ProviderApiConfig.audiusAppName }
) : MusicSourceProvider {

    override val providerId: String = "audius"
    override val displayName: String = "Audius"
    override val source: MusicSource = MusicSource.AUDIUS
    override val isConfigured: Boolean get() = true

    @Volatile
    private var cachedHost: String? = null
    @Volatile
    private var hostFetchedAtMs: Long = 0L

    companion object {
        private const val DISCOVERY_BOOTSTRAP = "https://api.audius.co"
        private const val FALLBACK_HOST = "https://discoveryprovider.audius.co"
        private const val HOST_TTL_MS = 10 * 60 * 1000L
    }

    override fun getStatus(): ProviderStatus = ProviderStatus(
        id = providerId,
        name = displayName,
        category = "Primary Streaming",
        configured = true,
        requiresCredentials = false,
        playbackCapability = "Authorised Direct Stream",
        statusDetail = "Active (app_name=${appNameProvider()})"
    )

    private suspend fun resolveHost(): String {
        val now = System.currentTimeMillis()
        val cached = cachedHost
        if (!cached.isNullOrBlank() && now - hostFetchedAtMs < HOST_TTL_MS) {
            return cached
        }
        return try {
            val resp = http.get(DISCOVERY_BOOTSTRAP)
            if (resp.isSuccessful) {
                val arr = JSONObject(resp.body).optJSONArray("data")
                val picked = if (arr != null && arr.length() > 0) {
                    arr.optString(0).trimEnd('/')
                } else ""
                if (picked.startsWith("https://")) {
                    cachedHost = picked
                    hostFetchedAtMs = now
                    picked
                } else {
                    FALLBACK_HOST
                }
            } else {
                FALLBACK_HOST
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            FALLBACK_HOST
        }
    }

    override suspend fun searchTracks(query: String, limit: Int, page: Int): ProviderSearchResult =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) {
                return@withContext ProviderSearchResult(providerId, displayName, emptyList())
            }
            try {
                val host = resolveHost()
                val appName = urlEncode(appNameProvider())
                val safeLimit = limit.coerceIn(1, 50)
                val offset = (page.coerceAtLeast(0)) * safeLimit
                val url = "$host/v1/tracks/search?query=${urlEncode(trimmed)}&limit=$safeLimit&offset=$offset&app_name=$appName"
                val resp = http.get(url)
                if (resp.isRateLimited) {
                    return@withContext ProviderSearchResult(
                        providerId,
                        displayName,
                        error = "Audius rate limit reached. Please retry shortly."
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext ProviderSearchResult(
                        providerId,
                        displayName,
                        error = "Audius search unavailable (HTTP ${resp.code})."
                    )
                }
                val tracks = parseTracksResponse(resp.body, host, appNameProvider())
                ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    tracks = tracks,
                    hasMore = tracks.size >= safeLimit
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    error = "Audius request failed: ${e.message ?: "network error"}"
                )
            }
        }

    suspend fun getTrendingTracks(limit: Int = 15, genre: String? = null): Result<List<Track>> =
        withContext(Dispatchers.IO) {
            try {
                val host = resolveHost()
                val appName = urlEncode(appNameProvider())
                val safeLimit = limit.coerceIn(1, 50)
                val genreParam = genre?.takeIf { it.isNotBlank() }?.let { "&genre=${urlEncode(it)}" }.orEmpty()
                val url = "$host/v1/tracks/trending?limit=$safeLimit$genreParam&app_name=$appName"
                val resp = http.get(url)
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Audius trending HTTP ${resp.code}"))
                }
                Result.success(parseTracksResponse(resp.body, host, appNameProvider()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun getTrackDetails(trackId: String): Track? = withContext(Dispatchers.IO) {
        val rawId = trackId.removePrefix("audius_").trim()
        if (rawId.isBlank()) return@withContext null
        try {
            val host = resolveHost()
            val appName = appNameProvider()
            val url = "$host/v1/tracks/${urlEncode(rawId)}?app_name=${urlEncode(appName)}"
            val resp = http.get(url)
            if (!resp.isSuccessful) return@withContext null
            val data = JSONObject(resp.body).optJSONObject("data") ?: return@withContext null
            normalizeTrack(data, host, appName)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun searchArtists(query: String, limit: Int = 10): List<AudiusArtistSummary> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            try {
                val host = resolveHost()
                val url = "$host/v1/users/search?query=${urlEncode(query.trim())}&limit=${limit.coerceIn(1, 25)}&app_name=${urlEncode(appNameProvider())}"
                val resp = http.get(url)
                if (!resp.isSuccessful) return@withContext emptyList()
                val arr = JSONObject(resp.body).optJSONArray("data") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                        val name = obj.optString("name").ifBlank { obj.optString("handle") }
                        val pic = obj.optJSONObject("profile_picture")
                        val imageUrl = pic?.optString("480x480")?.takeIf { it.isNotBlank() }
                            ?: pic?.optString("150x150").orEmpty()
                        add(
                            AudiusArtistSummary(
                                id = id,
                                name = name,
                                handle = obj.optString("handle"),
                                profileImageUrl = imageUrl,
                                followerCount = obj.optInt("follower_count", 0)
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    suspend fun searchPlaylists(query: String, limit: Int = 10): List<AudiusPlaylistSummary> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            try {
                val host = resolveHost()
                val url = "$host/v1/playlists/search?query=${urlEncode(query.trim())}&limit=${limit.coerceIn(1, 25)}&app_name=${urlEncode(appNameProvider())}"
                val resp = http.get(url)
                if (!resp.isSuccessful) return@withContext emptyList()
                val arr = JSONObject(resp.body).optJSONArray("data") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                        val name = obj.optString("playlist_name").ifBlank { continue }
                        val user = obj.optJSONObject("user")
                        val art = obj.optJSONObject("artwork")
                        add(
                            AudiusPlaylistSummary(
                                id = id,
                                name = name,
                                creatorName = user?.optString("name").orEmpty(),
                                artworkUrl = art?.optString("480x480")?.takeIf { it.isNotBlank() }
                                    ?: art?.optString("150x150").orEmpty(),
                                trackCount = obj.optInt("track_count", 0)
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    internal fun parseTracksResponse(rawJson: String, host: String, appName: String): List<Track> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("data") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                normalizeTrack(item, host, appName)?.let { add(it) }
            }
        }
    }

    internal fun normalizeTrack(item: JSONObject, host: String, appName: String): Track? {
        val rawId = item.optString("id").trim()
        val title = item.optString("title").trim()
        if (rawId.isBlank() || title.isBlank()) return null

        val userObj = item.optJSONObject("user")
        val artist = userObj?.optString("name")?.takeIf { it.isNotBlank() }
            ?: userObj?.optString("handle")?.takeIf { it.isNotBlank() }
            ?: "Unknown Artist"

        val artworkObj = item.optJSONObject("artwork")
        val art1000 = artworkObj?.optString("1000x1000")?.takeIf { it.startsWith("http") }.orEmpty()
        val art480 = artworkObj?.optString("480x480")?.takeIf { it.startsWith("http") }.orEmpty()
        val art150 = artworkObj?.optString("150x150")?.takeIf { it.startsWith("http") }.orEmpty()
        val primaryArtwork = art480.ifBlank { art1000 }.ifBlank { art150 }

        val artworkVariants = buildMap {
            if (art150.isNotBlank()) put("150x150", art150)
            if (art480.isNotBlank()) put("480x480", art480)
            if (art1000.isNotBlank()) put("1000x1000", art1000)
        }

        val durationSec = item.optInt("duration", 0).coerceAtLeast(0)
        val releaseDate = item.optString("release_date").takeUnless { it == "null" }.orEmpty()
        val year = releaseDate.take(4)
        val genre = item.optString("genre").takeUnless { it == "null" }.orEmpty()
        val permalink = item.optString("permalink").trim()
        val externalUrl = when {
            permalink.startsWith("https://") -> permalink
            permalink.startsWith("/") -> "https://audius.co$permalink"
            permalink.isNotBlank() -> "https://audius.co/$permalink"
            else -> ""
        }

        val accessObj = item.optJSONObject("access")
        val isStreamableFlag = item.optBoolean("is_streamable", true)
        val isStreamGated = item.optBoolean("is_stream_gated", false)
        val accessStream = accessObj?.optBoolean("stream", !isStreamGated) ?: !isStreamGated
        val canStream = isStreamableFlag && !isStreamGated && accessStream

        val isDownloadableFlag = item.optBoolean("is_downloadable", false)
        val isDownloadGated = item.optBoolean("is_download_gated", false)
        val accessDownload = accessObj?.optBoolean("download", isDownloadableFlag && !isDownloadGated)
            ?: (isDownloadableFlag && !isDownloadGated)
        val downloadable = isDownloadableFlag && !isDownloadGated && accessDownload

        val streamUrl = if (canStream) {
            "${host.trimEnd('/')}/v1/tracks/${urlEncode(rawId)}/stream?app_name=${urlEncode(appName)}"
        } else {
            ""
        }

        val playbackType = when {
            canStream && streamUrl.isNotBlank() -> PlaybackType.DIRECT_STREAM
            externalUrl.isNotBlank() -> PlaybackType.EXTERNAL_PLAYBACK
            else -> PlaybackType.UNAVAILABLE
        }

        val playbackNote = when (playbackType) {
            PlaybackType.DIRECT_STREAM -> ""
            PlaybackType.EXTERNAL_PLAYBACK -> "This Audius track is gated or restricted for direct streaming. Open on Audius."
            else -> "This Audius track is currently unavailable for streaming."
        }

        return Track(
            id = "audius_$rawId",
            title = title,
            artist = artist,
            album = genre.ifBlank { "Audius" },
            artworkUrl = primaryArtwork,
            artworkVariants = artworkVariants,
            durationSec = durationSec,
            language = "",
            year = year,
            streamOptions = if (streamUrl.isNotBlank()) listOf(StreamOption("Stream", streamUrl)) else emptyList(),
            playCount = item.optLong("play_count", 0L),
            sourceProvider = displayName,
            playbackType = playbackType,
            externalUrl = externalUrl,
            isPlayable = playbackType == PlaybackType.DIRECT_STREAM,
            isDownloadable = downloadable,
            license = TrackLicenseInfo(
                name = if (downloadable) "Audius Artist Authorised (Download Enabled)" else "Audius Streaming Rights",
                url = externalUrl,
                commercialAllowed = false,
                attributionRequired = true,
                downloadAllowed = downloadable,
                summary = if (downloadable) "Stream & download enabled by artist on Audius." else "Authorised streaming via Audius API; downloads disabled by artist."
            ),
            releaseDate = releaseDate,
            playbackNote = playbackNote
        )
    }
}
