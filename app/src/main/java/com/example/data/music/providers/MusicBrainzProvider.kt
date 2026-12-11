package com.example.data.music.providers

import com.example.data.music.MusicBrainzMetadata
import com.example.data.music.ProviderStatus
import com.example.data.music.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Official MusicBrainz WS/2 metadata provider (https://musicbrainz.org/doc/MusicBrainz_API).
 *
 * Strictly metadata-only (not an audio streaming provider).
 * - Always sends a descriptive User-Agent header as required by MusicBrainz.
 * - Enforces a >= 1.1 second minimum spacing between outgoing requests via [rateLimitMutex]
 *   to respect MusicBrainz's 1 request/second rate limit.
 */
class MusicBrainzProvider(
    private val http: ProviderHttpClient = OkHttpProviderClient(),
    private val minRequestIntervalMs: Long = 1_100L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    val providerId: String = "musicbrainz"
    val displayName: String = "MusicBrainz"

    private val rateLimitMutex = Mutex()
    @Volatile
    private var lastRequestTimestampMs: Long = 0L

    private val enrichmentCache = ConcurrentHashMap<String, MusicBrainzMetadata>()

    companion object {
        private const val API_BASE = "https://musicbrainz.org/ws/2"
    }

    fun getStatus(): ProviderStatus = ProviderStatus(
        id = providerId,
        name = displayName,
        category = "Metadata Enrichment",
        configured = true,
        requiresCredentials = false,
        playbackCapability = "Metadata Only (MBID, Release Date, Artist)",
        statusDetail = "Active (Rate-limited 1 req/sec with User-Agent)"
    )

    private suspend fun <T> rateLimited(block: suspend () -> T): T = rateLimitMutex.withLock {
        val now = clockMs()
        val elapsed = now - lastRequestTimestampMs
        if (lastRequestTimestampMs > 0L && elapsed < minRequestIntervalMs) {
            delay(minRequestIntervalMs - elapsed)
        }
        lastRequestTimestampMs = clockMs()
        block()
    }

    /**
     * Enriches a track with canonical MusicBrainz recording/artist/release IDs and release date.
     */
    suspend fun enrichTrack(track: Track): MusicBrainzMetadata? = withContext(Dispatchers.IO) {
        val cacheKey = "${track.title.lowercase().trim()}|${track.artist.lowercase().trim()}"
        enrichmentCache[cacheKey]?.let { return@withContext it }

        val cleanTitle = track.title
            .replace(Regex("\\s*\\(From\\s+\"[^\"]+\"\\)", RegexOption.IGNORE_CASE), "")
            .replace("\"", "")
            .trim()
        val primaryArtist = track.artist.split(",", "&", "feat.", "ft.")
            .firstOrNull()?.replace("\"", "")?.trim().orEmpty()
        if (cleanTitle.isBlank()) return@withContext null

        val lucene = buildString {
            append("recording:\"").append(cleanTitle).append("\"")
            if (primaryArtist.isNotBlank()) {
                append(" AND artist:\"").append(primaryArtist).append("\"")
            }
        }

        val url = "$API_BASE/recording/?query=${urlEncode(lucene)}&fmt=json&limit=5"
        try {
            val resp = rateLimited {
                http.get(url, headers = mapOf("User-Agent" to ProviderApiConfig.USER_AGENT))
            }
            if (!resp.isSuccessful) return@withContext null
            val parsed = parseRecordingResponse(resp.body, track.durationSec) ?: return@withContext null
            enrichmentCache[cacheKey] = parsed
            parsed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun searchArtist(name: String, limit: Int = 5): List<MusicBrainzMetadata> =
        withContext(Dispatchers.IO) {
            val clean = name.replace("\"", "").trim()
            if (clean.isBlank()) return@withContext emptyList()
            val url = "$API_BASE/artist/?query=${urlEncode("artist:\"$clean\"")}&fmt=json&limit=${limit.coerceIn(1, 10)}"
            try {
                val resp = rateLimited {
                    http.get(url, headers = mapOf("User-Agent" to ProviderApiConfig.USER_AGENT))
                }
                if (!resp.isSuccessful) return@withContext emptyList()
                val arr = JSONObject(resp.body).optJSONArray("artists") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        add(
                            MusicBrainzMetadata(
                                artistMbid = obj.optString("id"),
                                artist = obj.optString("name"),
                                country = obj.optString("country"),
                                disambiguation = obj.optString("disambiguation"),
                                releaseDate = obj.optJSONObject("life-span")?.optString("begin").orEmpty()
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

    internal fun parseRecordingResponse(rawJson: String, targetDurationSec: Int): MusicBrainzMetadata? {
        val recordings = JSONObject(rawJson).optJSONArray("recordings") ?: return null
        if (recordings.length() == 0) return null

        var bestObj = recordings.optJSONObject(0) ?: return null
        if (targetDurationSec > 0) {
            var bestDiff = Int.MAX_VALUE
            for (i in 0 until recordings.length()) {
                val candidate = recordings.optJSONObject(i) ?: continue
                val lenSec = (candidate.optLong("length", 0L) / 1000L).toInt()
                if (lenSec > 0) {
                    val diff = kotlin.math.abs(lenSec - targetDurationSec)
                    if (diff < bestDiff) {
                        bestDiff = diff
                        bestObj = candidate
                    }
                }
            }
        }

        val recordingId = bestObj.optString("id").trim()
        val title = bestObj.optString("title").trim()
        val artistCredit = bestObj.optJSONArray("artist-credit")
        val firstCredit = artistCredit?.optJSONObject(0)
        val artistName = firstCredit?.optString("name")?.ifBlank {
            firstCredit.optJSONObject("artist")?.optString("name")
        }.orEmpty()
        val artistMbid = firstCredit?.optJSONObject("artist")?.optString("id").orEmpty()

        val releases = bestObj.optJSONArray("releases")
        val firstRelease = releases?.optJSONObject(0)
        val releaseMbid = firstRelease?.optString("id").orEmpty()
        val albumTitle = firstRelease?.optString("title").orEmpty()
        val releaseDate = bestObj.optString("first-release-date")
            .ifBlank { firstRelease?.optString("date").orEmpty() }
        val country = firstRelease?.optString("country").orEmpty()

        val tagsArr = bestObj.optJSONArray("tags")
        val genres = buildList {
            if (tagsArr != null) {
                for (i in 0 until tagsArr.length().coerceAtMost(5)) {
                    val tagName = tagsArr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                    if (tagName.isNotBlank()) add(tagName)
                }
            }
        }

        return MusicBrainzMetadata(
            recordingMbid = recordingId,
            artistMbid = artistMbid,
            releaseMbid = releaseMbid,
            title = title,
            artist = artistName,
            album = albumTitle,
            releaseDate = releaseDate,
            country = country,
            disambiguation = bestObj.optString("disambiguation"),
            genres = genres
        )
    }
}
