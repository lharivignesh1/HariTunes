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

data class JamendoArtistSummary(
    val id: String,
    val name: String,
    val imageUrl: String,
    val shareUrl: String
)

data class JamendoAlbumSummary(
    val id: String,
    val name: String,
    val artistName: String,
    val imageUrl: String,
    val releaseDate: String
)

/**
 * Official Jamendo API v3.0 provider (https://developer.jamendo.com/v3.0/docs).
 * Uses GET /tracks/, /artists/, /albums/ with include=licenses and audioformat=mp32.
 * Strictly evaluates each track's Creative Commons license and audiodownload_allowed flag.
 */
class JamendoProvider(
    private val http: ProviderHttpClient = OkHttpProviderClient(),
    private val clientIdProvider: () -> String = { ProviderApiConfig.jamendoClientId }
) : MusicSourceProvider {

    override val providerId: String = "jamendo"
    override val displayName: String = "Jamendo"
    override val source: MusicSource = MusicSource.JAMENDO
    override val isConfigured: Boolean get() = ProviderApiConfig.isConfiguredValue(clientIdProvider())

    companion object {
        const val API_BASE = "https://api.jamendo.com/v3.0"
        const val DEFAULT_AUDIO_FORMAT = "mp32"

        /**
         * Parses a Jamendo Creative Commons license URL (e.g., https://creativecommons.org/licenses/by-nc-sa/3.0/)
         * into structured rights metadata. Never assumes commercial use or downloads are permitted.
         */
        fun parseCreativeCommonsLicense(
            licenseUrl: String,
            audioDownloadAllowed: Boolean
        ): TrackLicenseInfo {
            val cleanUrl = licenseUrl.trim()
            val lower = cleanUrl.lowercase()

            if (cleanUrl.isBlank()) {
                return TrackLicenseInfo(
                    name = "License Unspecified",
                    url = "",
                    commercialAllowed = false,
                    attributionRequired = true,
                    shareAlike = false,
                    noDerivatives = false,
                    downloadAllowed = false,
                    summary = "No verified Creative Commons license URL provided; downloads disabled."
                )
            }

            val isCc = lower.contains("creativecommons.org/licenses/") || lower.contains("creativecommons.org/publicdomain/")
            val isPublicDomain = lower.contains("/publicdomain/zero") || lower.contains("/cc0/")
            val hasBy = lower.contains("/by") || lower.contains("-by")
            val hasNc = lower.contains("-nc") || lower.contains("/nc")
            val hasSa = lower.contains("-sa") || lower.contains("/sa")
            val hasNd = lower.contains("-nd") || lower.contains("/nd")

            val label = when {
                isPublicDomain -> "CC0 Public Domain"
                isCc -> {
                    val parts = buildList {
                        if (hasBy) add("BY")
                        if (hasNc) add("NC")
                        if (hasSa) add("SA")
                        if (hasNd) add("ND")
                    }
                    if (parts.isEmpty()) "Creative Commons" else "CC ${parts.joinToString("-")}"
                }
                else -> "Standard License"
            }

            val commercialAllowed = isPublicDomain || (isCc && !hasNc)
            val canDownload = audioDownloadAllowed && (isPublicDomain || isCc)
            val restrictions = buildList {
                if (hasBy) add("Attribution required")
                if (hasNc) add("Non-commercial only")
                if (hasSa) add("Share-Alike")
                if (hasNd) add("No Derivatives")
                if (isPublicDomain) add("Public Domain")
            }

            return TrackLicenseInfo(
                name = label,
                url = cleanUrl,
                commercialAllowed = commercialAllowed,
                attributionRequired = !isPublicDomain && (hasBy || !isCc),
                shareAlike = hasSa,
                noDerivatives = hasNd,
                downloadAllowed = canDownload,
                summary = restrictions.joinToString(" • ").ifBlank { label }
            )
        }
    }

    override fun getStatus(): ProviderStatus = ProviderStatus(
        id = providerId,
        name = displayName,
        category = "Creative Commons Music",
        configured = isConfigured,
        requiresCredentials = true,
        playbackCapability = "Authorised Direct Stream (CC Licensed)",
        statusDetail = if (isConfigured) {
            "Configured (Jamendo API v3.0)"
        } else {
            "Add JAMENDO_CLIENT_ID in Secrets panel to enable Jamendo search & streaming"
        }
    )

    override suspend fun searchTracks(query: String, limit: Int, page: Int): ProviderSearchResult =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) {
                return@withContext ProviderSearchResult(providerId, displayName, emptyList())
            }
            val clientId = clientIdProvider()
            if (!ProviderApiConfig.isConfiguredValue(clientId)) {
                return@withContext ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    notice = "Jamendo requires JAMENDO_CLIENT_ID configured in AI Studio Secrets."
                )
            }
            try {
                val safeLimit = limit.coerceIn(1, 50)
                val offset = page.coerceAtLeast(0) * safeLimit
                val url = "$API_BASE/tracks/?client_id=${urlEncode(clientId)}" +
                    "&format=json&search=${urlEncode(trimmed)}&limit=$safeLimit&offset=$offset" +
                    "&audioformat=$DEFAULT_AUDIO_FORMAT&include=licenses"
                val resp = http.get(url)
                if (resp.isRateLimited) {
                    return@withContext ProviderSearchResult(
                        providerId,
                        displayName,
                        error = "Jamendo rate limit reached. Please retry shortly."
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext ProviderSearchResult(
                        providerId,
                        displayName,
                        error = "Jamendo search failed (HTTP ${resp.code})."
                    )
                }
                val parsed = parseTracksResponse(resp.body, clientId)
                ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    tracks = parsed,
                    hasMore = parsed.size >= safeLimit
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    error = "Jamendo request failed: ${e.message ?: "network error"}"
                )
            }
        }

    suspend fun discoverByGenre(genreTag: String, limit: Int = 15): Result<List<Track>> =
        withContext(Dispatchers.IO) {
            val clientId = clientIdProvider()
            if (!ProviderApiConfig.isConfiguredValue(clientId)) {
                return@withContext Result.failure(IllegalStateException("JAMENDO_CLIENT_ID not configured"))
            }
            try {
                val url = "$API_BASE/tracks/?client_id=${urlEncode(clientId)}" +
                    "&format=json&tags=${urlEncode(genreTag.trim())}&limit=${limit.coerceIn(1, 50)}" +
                    "&audioformat=$DEFAULT_AUDIO_FORMAT&include=licenses&order=popularity_week"
                val resp = http.get(url)
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Jamendo genre HTTP ${resp.code}"))
                }
                Result.success(parseTracksResponse(resp.body, clientId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun getTrackDetails(trackId: String): Track? = withContext(Dispatchers.IO) {
        val clientId = clientIdProvider()
        if (!ProviderApiConfig.isConfiguredValue(clientId)) return@withContext null
        val rawId = trackId.removePrefix("jamendo_").trim()
        if (rawId.isBlank()) return@withContext null
        try {
            val url = "$API_BASE/tracks/?client_id=${urlEncode(clientId)}" +
                "&format=json&id=${urlEncode(rawId)}&audioformat=$DEFAULT_AUDIO_FORMAT&include=licenses"
            val resp = http.get(url)
            if (!resp.isSuccessful) return@withContext null
            parseTracksResponse(resp.body, clientId).firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun searchArtists(query: String, limit: Int = 10): List<JamendoArtistSummary> =
        withContext(Dispatchers.IO) {
            val clientId = clientIdProvider()
            if (!ProviderApiConfig.isConfiguredValue(clientId) || query.isBlank()) return@withContext emptyList()
            try {
                val url = "$API_BASE/artists/?client_id=${urlEncode(clientId)}&format=json&namesearch=${urlEncode(query.trim())}&limit=${limit.coerceIn(1, 25)}"
                val resp = http.get(url)
                if (!resp.isSuccessful) return@withContext emptyList()
                val arr = JSONObject(resp.body).optJSONArray("results") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                        add(
                            JamendoArtistSummary(
                                id = id,
                                name = obj.optString("name"),
                                imageUrl = obj.optString("image"),
                                shareUrl = obj.optString("shareurl")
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

    suspend fun browseAlbums(query: String, limit: Int = 10): List<JamendoAlbumSummary> =
        withContext(Dispatchers.IO) {
            val clientId = clientIdProvider()
            if (!ProviderApiConfig.isConfiguredValue(clientId) || query.isBlank()) return@withContext emptyList()
            try {
                val url = "$API_BASE/albums/?client_id=${urlEncode(clientId)}&format=json&namesearch=${urlEncode(query.trim())}&limit=${limit.coerceIn(1, 25)}"
                val resp = http.get(url)
                if (!resp.isSuccessful) return@withContext emptyList()
                val arr = JSONObject(resp.body).optJSONArray("results") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                        add(
                            JamendoAlbumSummary(
                                id = id,
                                name = obj.optString("name"),
                                artistName = obj.optString("artist_name"),
                                imageUrl = obj.optString("image"),
                                releaseDate = obj.optString("releasedate")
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

    internal fun parseTracksResponse(rawJson: String, clientId: String): List<Track> {
        val root = JSONObject(rawJson)
        val headers = root.optJSONObject("headers")
        if (headers != null && headers.optString("status") == "failed") {
            return emptyList()
        }
        val arr = root.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                normalizeTrack(item, clientId)?.let { add(it) }
            }
        }
    }

    internal fun normalizeTrack(item: JSONObject, clientId: String): Track? {
        val rawId = item.optString("id").trim()
        val title = item.optString("name").trim()
        if (rawId.isBlank() || title.isBlank()) return null

        val artist = item.optString("artist_name").ifBlank { "Independent Artist" }
        val album = item.optString("album_name").ifBlank { "Jamendo Release" }
        val artwork = item.optString("album_image").ifBlank { item.optString("image") }
        val durationSec = item.optInt("duration", 0).coerceAtLeast(0)
        val releaseDate = item.optString("releasedate").trim()
        val licenseUrl = item.optString("license_ccurl").trim()
        val downloadAllowedFlag = item.optBoolean("audiodownload_allowed", false)
        val licenseInfo = parseCreativeCommonsLicense(licenseUrl, downloadAllowedFlag)

        // Jamendo returns an authorised streaming URL in `audio`, or /tracks/file/ when `audio` is present
        val directAudio = item.optString("audio").trim().takeIf { it.startsWith("https://") }.orEmpty()
        val fileStreamFallback = if (directAudio.isBlank() && ProviderApiConfig.isConfiguredValue(clientId)) {
            "$API_BASE/tracks/file/?client_id=${urlEncode(clientId)}&id=${urlEncode(rawId)}&audioformat=$DEFAULT_AUDIO_FORMAT"
        } else {
            ""
        }
        val streamUrl = directAudio.ifBlank { fileStreamFallback }
        val shareUrl = item.optString("shareurl").trim().ifBlank { "https://www.jamendo.com/track/$rawId" }

        val canPlay = streamUrl.startsWith("https://")
        val playbackType = if (canPlay) PlaybackType.DIRECT_STREAM else PlaybackType.EXTERNAL_PLAYBACK

        return Track(
            id = "jamendo_$rawId",
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artwork,
            durationSec = durationSec,
            year = releaseDate.take(4),
            streamOptions = if (canPlay) listOf(StreamOption("MP3", streamUrl)) else emptyList(),
            sourceProvider = displayName,
            playbackType = playbackType,
            externalUrl = shareUrl,
            isPlayable = canPlay,
            isDownloadable = licenseInfo.downloadAllowed,
            license = licenseInfo,
            releaseDate = releaseDate,
            playbackNote = if (canPlay) licenseInfo.summary else "Stream unavailable; open on Jamendo."
        )
    }
}
