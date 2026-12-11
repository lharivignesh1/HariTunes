package com.example.data.music.providers

import com.example.data.music.MusicSource
import com.example.data.music.PlaybackType
import com.example.data.music.ProviderStatus
import com.example.data.music.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class SpotifyCatalogItem(
    val id: String,
    val type: String, // artist, album, playlist
    val name: String,
    val subtitle: String,
    val artworkUrl: String,
    val externalUrl: String
)

data class SpotifySearchBundle(
    val tracks: List<Track> = emptyList(),
    val artists: List<SpotifyCatalogItem> = emptyList(),
    val albums: List<SpotifyCatalogItem> = emptyList(),
    val playlists: List<SpotifyCatalogItem> = emptyList()
)

/**
 * Official Spotify Web API provider (https://developer.spotify.com/documentation/web-api).
 * Uses OAuth 2.0 Authorization Code with PKCE via [SpotifyAuthManager].
 *
 * Strictly complies with Spotify policy:
 * - Never extracts audio streams or downloads protected audio.
 * - Returns [PlaybackType.EXTERNAL_PLAYBACK] with official `https://open.spotify.com/...` links
 *   and clear playback-unavailable messaging inside HARI TUNES.
 */
class SpotifyProvider(
    val authManager: SpotifyAuthManager,
    private val http: ProviderHttpClient = OkHttpProviderClient(),
    private val tokenOverrideProvider: (suspend () -> String?)? = null
) : MusicSourceProvider {

    override val providerId: String = "spotify"
    override val displayName: String = "Spotify"
    override val source: MusicSource = MusicSource.SPOTIFY
    override val isConfigured: Boolean get() = authManager.isConfigured

    companion object {
        private const val API_BASE = "https://api.spotify.com/v1"
        const val PLAYBACK_NOTICE =
            "Full playback is not streamed directly via Spotify Web API. Tap 'Open in Spotify' to listen."
    }

    override fun getStatus(): ProviderStatus {
        val authed = authManager.isAuthenticated.value
        val detail = when {
            !isConfigured -> "Add SPOTIFY_CLIENT_ID in Secrets panel to enable Spotify OAuth PKCE"
            authed -> "Connected via Spotify OAuth PKCE (Metadata & Open in Spotify)"
            else -> "Configured — tap Connect Spotify in Settings to search Spotify catalog"
        }
        return ProviderStatus(
            id = providerId,
            name = displayName,
            category = "Metadata & External Playback",
            configured = isConfigured,
            requiresCredentials = true,
            requiresUserAuth = true,
            authenticated = authed,
            playbackCapability = "Open in Spotify",
            statusDetail = detail
        )
    }

    private suspend fun resolveToken(): String? =
        tokenOverrideProvider?.invoke() ?: authManager.getValidAccessToken()

    override suspend fun searchTracks(query: String, limit: Int, page: Int): ProviderSearchResult =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) {
                return@withContext ProviderSearchResult(providerId, displayName, emptyList())
            }
            if (!isConfigured && tokenOverrideProvider == null) {
                return@withContext ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    notice = "Configure SPOTIFY_CLIENT_ID in Secrets panel to enable Spotify search."
                )
            }
            val token = resolveToken()
            if (token.isNullOrBlank()) {
                return@withContext ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    notice = "Connect your Spotify account in Settings to search Spotify metadata."
                )
            }
            try {
                val safeLimit = limit.coerceIn(1, 50)
                val offset = page.coerceAtLeast(0) * safeLimit
                val url = "$API_BASE/search?q=${urlEncode(trimmed)}&type=track&limit=$safeLimit&offset=$offset"
                val resp = http.get(url, headers = mapOf("Authorization" to "Bearer $token"))
                if (resp.code == 401) {
                    return@withContext ProviderSearchResult(
                        providerId = providerId,
                        providerName = displayName,
                        notice = "Spotify session expired. Reconnect Spotify in Settings."
                    )
                }
                if (resp.isRateLimited) {
                    return@withContext ProviderSearchResult(
                        providerId = providerId,
                        providerName = displayName,
                        error = "Spotify rate limit reached. Please retry shortly."
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext ProviderSearchResult(
                        providerId = providerId,
                        providerName = displayName,
                        error = "Spotify search unavailable (HTTP ${resp.code})."
                    )
                }
                val bundle = parseSearchResponse(resp.body)
                ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    tracks = bundle.tracks,
                    hasMore = bundle.tracks.size >= safeLimit
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    error = "Spotify request failed: ${e.message ?: "network error"}"
                )
            }
        }

    suspend fun searchFullCatalog(query: String, limit: Int = 10): Result<SpotifySearchBundle> =
        withContext(Dispatchers.IO) {
            val token = resolveToken()
                ?: return@withContext Result.failure(IllegalStateException("Spotify not authenticated"))
            try {
                val url = "$API_BASE/search?q=${urlEncode(query.trim())}&type=track,artist,album,playlist&limit=${limit.coerceIn(1, 20)}"
                val resp = http.get(url, headers = mapOf("Authorization" to "Bearer $token"))
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Spotify HTTP ${resp.code}"))
                }
                Result.success(parseSearchResponse(resp.body))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun getTrackDetails(trackId: String): Track? = withContext(Dispatchers.IO) {
        val rawId = trackId.removePrefix("spotify_").trim()
        if (rawId.isBlank()) return@withContext null
        val token = resolveToken() ?: return@withContext null
        try {
            val resp = http.get("$API_BASE/tracks/${urlEncode(rawId)}", headers = mapOf("Authorization" to "Bearer $token"))
            if (!resp.isSuccessful) return@withContext null
            normalizeTrack(JSONObject(resp.body))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseSearchResponse(rawJson: String): SpotifySearchBundle {
        val root = JSONObject(rawJson)
        val tracksArr = root.optJSONObject("tracks")?.optJSONArray("items") ?: JSONArray()
        val tracks = buildList {
            for (i in 0 until tracksArr.length()) {
                val item = tracksArr.optJSONObject(i) ?: continue
                normalizeTrack(item)?.let { add(it) }
            }
        }

        val artistsArr = root.optJSONObject("artists")?.optJSONArray("items") ?: JSONArray()
        val artists = buildList {
            for (i in 0 until artistsArr.length()) {
                val item = artistsArr.optJSONObject(i) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                add(
                    SpotifyCatalogItem(
                        id = id,
                        type = "artist",
                        name = item.optString("name"),
                        subtitle = item.optJSONArray("genres")?.optString(0).orEmpty().ifBlank { "Spotify Artist" },
                        artworkUrl = pickBestImage(item.optJSONArray("images")),
                        externalUrl = item.optJSONObject("external_urls")?.optString("spotify").orEmpty()
                    )
                )
            }
        }

        val albumsArr = root.optJSONObject("albums")?.optJSONArray("items") ?: JSONArray()
        val albums = buildList {
            for (i in 0 until albumsArr.length()) {
                val item = albumsArr.optJSONObject(i) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                add(
                    SpotifyCatalogItem(
                        id = id,
                        type = "album",
                        name = item.optString("name"),
                        subtitle = joinArtists(item.optJSONArray("artists")),
                        artworkUrl = pickBestImage(item.optJSONArray("images")),
                        externalUrl = item.optJSONObject("external_urls")?.optString("spotify").orEmpty()
                    )
                )
            }
        }

        val playlistsArr = root.optJSONObject("playlists")?.optJSONArray("items") ?: JSONArray()
        val playlists = buildList {
            for (i in 0 until playlistsArr.length()) {
                val item = playlistsArr.optJSONObject(i) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                add(
                    SpotifyCatalogItem(
                        id = id,
                        type = "playlist",
                        name = item.optString("name"),
                        subtitle = item.optJSONObject("owner")?.optString("display_name").orEmpty(),
                        artworkUrl = pickBestImage(item.optJSONArray("images")),
                        externalUrl = item.optJSONObject("external_urls")?.optString("spotify").orEmpty()
                    )
                )
            }
        }

        return SpotifySearchBundle(tracks = tracks, artists = artists, albums = albums, playlists = playlists)
    }

    internal fun normalizeTrack(item: JSONObject): Track? {
        val rawId = item.optString("id").trim()
        val title = item.optString("name").trim()
        if (rawId.isBlank() || title.isBlank()) return null

        val artist = joinArtists(item.optJSONArray("artists")).ifBlank { "Spotify Artist" }
        val albumObj = item.optJSONObject("album")
        val albumName = albumObj?.optString("name").orEmpty()
        val releaseDate = albumObj?.optString("release_date").orEmpty()
        val artwork = pickBestImage(albumObj?.optJSONArray("images"))
        val durationSec = (item.optLong("duration_ms", 0L) / 1000L).toInt().coerceAtLeast(0)
        val externalUrl = item.optJSONObject("external_urls")?.optString("spotify")?.trim()
            ?.takeIf { it.startsWith("https://open.spotify.com/") }
            ?: "https://open.spotify.com/track/$rawId"

        return Track(
            id = "spotify_$rawId",
            title = title,
            artist = artist,
            album = albumName,
            artworkUrl = artwork,
            durationSec = durationSec,
            year = releaseDate.take(4),
            streamOptions = emptyList(), // NEVER extract or fabricate Spotify audio streams
            explicitContent = item.optBoolean("explicit", false),
            sourceProvider = displayName,
            playbackType = PlaybackType.EXTERNAL_PLAYBACK,
            externalUrl = externalUrl,
            isPlayable = false,
            isDownloadable = false,
            releaseDate = releaseDate,
            playbackNote = PLAYBACK_NOTICE
        )
    }

    private fun joinArtists(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return ""
        return buildList {
            for (i in 0 until arr.length()) {
                val name = arr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                if (name.isNotBlank()) add(name)
            }
        }.joinToString(", ")
    }

    private fun pickBestImage(images: JSONArray?): String {
        if (images == null || images.length() == 0) return ""
        return images.optJSONObject(0)?.optString("url").orEmpty()
    }
}
