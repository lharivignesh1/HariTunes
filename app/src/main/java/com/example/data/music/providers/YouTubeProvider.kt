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
import java.util.concurrent.ConcurrentHashMap

/**
 * Official YouTube Data API v3 provider (https://developers.google.com/youtube/v3).
 *
 * Strictly complies with YouTube Terms of Service:
 * - Never extracts raw audio streams or converts YouTube videos into MP3 files.
 * - Normalizes results to [PlaybackType.EMBEDDED_PLAYER] with validated 11-char videoId
 *   for playback inside the official YouTube embedded IFrame player, plus an external link
 *   to open the original YouTube video.
 */
class YouTubeProvider(
    private val http: ProviderHttpClient = OkHttpProviderClient(),
    private val apiKeyProvider: () -> String = { ProviderApiConfig.youtubeApiKey },
    private val enabledProvider: () -> Boolean = { ProviderApiConfig.isYouTubeEnabled }
) : MusicSourceProvider {

    override val providerId: String = "youtube"
    override val displayName: String = "YouTube"
    override val source: MusicSource = MusicSource.YOUTUBE
    val isEnabled: Boolean get() = enabledProvider()
    override val isConfigured: Boolean get() = isEnabled && ProviderApiConfig.isConfiguredValue(apiKeyProvider())

    // Tracks nextPageToken per query & page index for clean pagination
    private val pageTokens = ConcurrentHashMap<String, String>()

    companion object {
        private const val API_BASE = "https://www.googleapis.com/youtube/v3"
        private val ISO_DURATION_REGEX = Regex("^PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?$")

        /**
         * Parses an ISO-8601 YouTube duration string (e.g. `PT3M45S`, `PT1H2M5S`) into seconds.
         */
        fun parseIso8601DurationSec(iso: String?): Int {
            if (iso.isNullOrBlank()) return 0
            val match = ISO_DURATION_REGEX.matchEntire(iso.trim().uppercase()) ?: return 0
            val hours = match.groupValues[1].toIntOrNull() ?: 0
            val mins = match.groupValues[2].toIntOrNull() ?: 0
            val secs = match.groupValues[3].toIntOrNull() ?: 0
            return (hours * 3600) + (mins * 60) + secs
        }

        private fun unescapeHtmlBasic(raw: String): String = raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
    }

    override fun getStatus(): ProviderStatus = ProviderStatus(
        id = providerId,
        name = displayName,
        category = "Music Videos (Optional)",
        enabled = isEnabled,
        configured = isConfigured,
        requiresCredentials = true,
        playbackCapability = "Official YouTube Embedded Player",
        statusDetail = when {
            !isEnabled -> "Temporarily disabled (optional). Enable YOUTUBE_ENABLED=true and add YOUTUBE_API_KEY later when ready."
            isConfigured -> "Configured (YouTube Data API v3 + Official IFrame Embed)"
            else -> "Enabled — add YOUTUBE_API_KEY in Secrets panel to activate YouTube search."
        }
    )

    override suspend fun searchTracks(query: String, limit: Int, page: Int): ProviderSearchResult =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) {
                return@withContext ProviderSearchResult(providerId, displayName, emptyList())
            }
            if (!isEnabled) {
                return@withContext ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    tracks = emptyList(),
                    hasMore = false,
                    notice = "YouTube integration is temporarily disabled. You can enable it later once YOUTUBE_ENABLED=true and YOUTUBE_API_KEY are configured."
                )
            }
            val apiKey = apiKeyProvider()
            if (!ProviderApiConfig.isConfiguredValue(apiKey)) {
                return@withContext ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    tracks = emptyList(),
                    hasMore = false,
                    notice = "YouTube search is optional and requires YOUTUBE_API_KEY configured in AI Studio Secrets."
                )
            }
            try {
                val safeLimit = limit.coerceIn(1, 25)
                val tokenKey = "${trimmed.lowercase()}#$page"
                val pageTokenParam = if (page > 0) {
                    val token = pageTokens[tokenKey]
                    if (token.isNullOrBlank()) {
                        return@withContext ProviderSearchResult(providerId, displayName, emptyList(), hasMore = false)
                    }
                    "&pageToken=${urlEncode(token)}"
                } else {
                    ""
                }

                // videoCategoryId=10 filters to Music videos while type=video ensures embeddable video IDs
                val searchUrl = "$API_BASE/search?part=snippet&type=video&videoCategoryId=10" +
                    "&videoEmbeddable=true&q=${urlEncode(trimmed)}&maxResults=$safeLimit" +
                    "$pageTokenParam&key=${urlEncode(apiKey)}"

                val searchResp = http.get(searchUrl)
                if (searchResp.isRateLimited || searchResp.code == 403) {
                    return@withContext ProviderSearchResult(
                        providerId = providerId,
                        providerName = displayName,
                        error = "YouTube API quota or access restriction reached (HTTP ${searchResp.code})."
                    )
                }
                if (!searchResp.isSuccessful) {
                    return@withContext ProviderSearchResult(
                        providerId = providerId,
                        providerName = displayName,
                        error = "YouTube search failed (HTTP ${searchResp.code})."
                    )
                }

                val root = JSONObject(searchResp.body)
                val nextToken = root.optString("nextPageToken").trim()
                if (nextToken.isNotBlank()) {
                    pageTokens["${trimmed.lowercase()}#${page + 1}"] = nextToken
                }

                val items = root.optJSONArray("items") ?: JSONArray()
                val videoIds = buildList {
                    for (i in 0 until items.length()) {
                        val id = items.optJSONObject(i)
                            ?.optJSONObject("id")
                            ?.optString("videoId")
                            ?.trim()
                        if (ProviderApiConfig.isValidYouTubeVideoId(id)) {
                            add(id!!)
                        }
                    }
                }

                val durationsById = if (videoIds.isNotEmpty()) {
                    fetchVideoDurations(videoIds, apiKey)
                } else {
                    emptyMap()
                }

                val tracks = parseSearchItems(items, durationsById)
                ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    tracks = tracks,
                    hasMore = nextToken.isNotBlank()
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    error = "YouTube request failed: ${e.message ?: "network error"}"
                )
            }
        }

    override suspend fun getTrackDetails(trackId: String): Track? = withContext(Dispatchers.IO) {
        if (!isEnabled) return@withContext null
        val apiKey = apiKeyProvider()
        if (!ProviderApiConfig.isConfiguredValue(apiKey)) return@withContext null
        val videoId = trackId.removePrefix("youtube_").trim()
        if (!ProviderApiConfig.isValidYouTubeVideoId(videoId)) return@withContext null
        try {
            val url = "$API_BASE/videos?part=snippet,contentDetails&id=${urlEncode(videoId)}&key=${urlEncode(apiKey)}"
            val resp = http.get(url)
            if (!resp.isSuccessful) return@withContext null
            val item = JSONObject(resp.body).optJSONArray("items")?.optJSONObject(0) ?: return@withContext null
            val snippet = item.optJSONObject("snippet") ?: return@withContext null
            val durationSec = parseIso8601DurationSec(item.optJSONObject("contentDetails")?.optString("duration"))
            buildTrackFromSnippet(videoId, snippet, durationSec)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchVideoDurations(videoIds: List<String>, apiKey: String): Map<String, Int> {
        return try {
            val joined = videoIds.take(25).joinToString(",")
            val url = "$API_BASE/videos?part=contentDetails&id=${urlEncode(joined)}&key=${urlEncode(apiKey)}"
            val resp = http.get(url)
            if (!resp.isSuccessful) return emptyMap()
            val arr = JSONObject(resp.body).optJSONArray("items") ?: return emptyMap()
            buildMap {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val iso = obj.optJSONObject("contentDetails")?.optString("duration")
                    if (id.isNotBlank()) {
                        put(id, parseIso8601DurationSec(iso))
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    internal fun parseSearchItems(items: JSONArray, durationsById: Map<String, Int>): List<Track> = buildList {
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val videoId = item.optJSONObject("id")?.optString("videoId")?.trim() ?: continue
            if (!ProviderApiConfig.isValidYouTubeVideoId(videoId)) continue
            val snippet = item.optJSONObject("snippet") ?: continue
            buildTrackFromSnippet(videoId, snippet, durationsById[videoId] ?: 0)?.let { add(it) }
        }
    }

    private fun buildTrackFromSnippet(videoId: String, snippet: JSONObject, durationSec: Int): Track? {
        val title = unescapeHtmlBasic(snippet.optString("title"))
        if (title.isBlank()) return null
        val channel = unescapeHtmlBasic(snippet.optString("channelTitle")).ifBlank { "YouTube Music" }
        val publishedAt = snippet.optString("publishedAt").trim()
        val thumbs = snippet.optJSONObject("thumbnails")
        val artwork = thumbs?.optJSONObject("high")?.optString("url")?.takeIf { it.startsWith("https://") }
            ?: thumbs?.optJSONObject("medium")?.optString("url")?.takeIf { it.startsWith("https://") }
            ?: thumbs?.optJSONObject("default")?.optString("url").orEmpty()

        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        return Track(
            id = "youtube_$videoId",
            title = title,
            artist = channel,
            album = "YouTube Music Video",
            artworkUrl = artwork,
            durationSec = durationSec,
            year = publishedAt.take(4),
            streamOptions = emptyList(), // NEVER extract raw YouTube audio streams
            sourceProvider = displayName,
            playbackType = PlaybackType.EMBEDDED_PLAYER,
            externalUrl = watchUrl,
            isPlayable = true,
            isDownloadable = false,
            releaseDate = publishedAt.take(10),
            embedVideoId = videoId,
            playbackNote = "Plays via the official YouTube embedded player."
        )
    }
}
