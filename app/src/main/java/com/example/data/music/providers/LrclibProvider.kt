package com.example.data.music.providers

import com.example.data.music.LyricsResult
import com.example.data.music.ProviderStatus
import com.example.data.music.SyncedLyricsService
import com.example.data.music.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Official LRCLIB API provider (https://github.com/tranxuanthang/lrclib).
 * Performs exact `/api/get` lookup (title + artist + album + duration) followed by
 * ranked `/api/search` matching. Returns synchronized LRC lines or plain lyrics when
 * available, and NEVER fabricates fake lyrics when no result exists.
 */
class LrclibProvider(
    private val http: ProviderHttpClient = OkHttpProviderClient()
) {
    val providerId: String = "lrclib"
    val displayName: String = "LRCLIB"

    companion object {
        private const val API_BASE = "https://lrclib.net/api"
    }

    fun getStatus(): ProviderStatus = ProviderStatus(
        id = providerId,
        name = displayName,
        category = "Synchronized Lyrics",
        configured = true,
        requiresCredentials = false,
        playbackCapability = "Synced LRC & Plain Lyrics",
        statusDetail = "Active (Title, Artist & Duration Matching)"
    )

    suspend fun fetchLyrics(track: Track, durationMs: Long): LyricsResult? = withContext(Dispatchers.IO) {
        val cleanTitle = cleanTitleForLookup(track.title)
        val primaryArtist = track.artist.split(",", "&", "feat.", "ft.").firstOrNull()?.trim().orEmpty()
        val durationSec = (durationMs / 1000L).toInt().takeIf { it > 0 } ?: track.durationSec

        // Pass 1: Exact /api/get match with title + artist + album + duration
        if (cleanTitle.isNotBlank() && primaryArtist.isNotBlank()) {
            try {
                val url = buildString {
                    append("$API_BASE/get?")
                    append("track_name=").append(urlEncode(cleanTitle))
                    append("&artist_name=").append(urlEncode(primaryArtist))
                    if (track.album.isNotBlank()) {
                        append("&album_name=").append(urlEncode(cleanTitleForLookup(track.album)))
                    }
                    if (durationSec > 0) {
                        append("&duration=").append(durationSec)
                    }
                }
                val resp = http.get(url)
                if (resp.isSuccessful && resp.body.isNotBlank()) {
                    parseEntry(track.id, JSONObject(resp.body))?.let { return@withContext it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Fall through to Pass 2 search
            }
        }

        // Pass 2: /api/search with title + artist + duration scoring
        try {
            val query = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
            if (query.isBlank()) return@withContext null
            val resp = http.get("$API_BASE/search?q=${urlEncode(query)}")
            if (!resp.isSuccessful || resp.body.isBlank()) return@withContext null
            selectBestSearchMatch(track.id, resp.body, cleanTitle, primaryArtist, durationSec)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun selectBestSearchMatch(
        songId: String,
        rawJsonArray: String,
        cleanTitle: String,
        primaryArtist: String,
        durationSec: Int
    ): LyricsResult? {
        val arr = JSONArray(rawJsonArray)
        if (arr.length() == 0) return null

        var bestSynced: Pair<Double, LyricsResult>? = null
        var bestPlain: Pair<Double, LyricsResult>? = null

        val lowerTitle = cleanTitle.lowercase()
        val lowerArtist = primaryArtist.lowercase()

        for (i in 0 until arr.length().coerceAtMost(12)) {
            val item = arr.optJSONObject(i) ?: continue
            val parsed = parseEntry(songId, item) ?: continue
            val itemDur = item.optDouble("duration", 0.0).toInt()
            val itemName = item.optString("trackName", "").lowercase()
            val itemArtist = item.optString("artistName", "").lowercase()

            var score = 0.0
            if (itemName == lowerTitle) score += 50.0
            else if (itemName.contains(lowerTitle) || lowerTitle.contains(itemName)) score += 30.0
            if (lowerArtist.isNotBlank() && itemArtist.contains(lowerArtist)) score += 25.0
            if (durationSec > 0 && itemDur > 0) {
                val diff = abs(durationSec - itemDur)
                score += when {
                    diff <= 3 -> 30.0
                    diff <= 8 -> 18.0
                    diff <= 20 -> 6.0
                    else -> -15.0
                }
            }

            if (parsed.isTimeSynced) {
                if (bestSynced == null || score > bestSynced.first) {
                    bestSynced = score to parsed
                }
            } else {
                if (bestPlain == null || score > bestPlain.first) {
                    bestPlain = score to parsed
                }
            }
        }
        return bestSynced?.second ?: bestPlain?.second
    }

    internal fun parseEntry(songId: String, obj: JSONObject): LyricsResult? {
        if (obj.optBoolean("instrumental", false)) return null
        val syncedRaw = obj.optString("syncedLyrics", "").takeUnless { it == "null" }.orEmpty()
        val plainRaw = obj.optString("plainLyrics", "").takeUnless { it == "null" }.orEmpty()

        val syncedLines = SyncedLyricsService.parseLrc(syncedRaw)
        if (syncedLines.isNotEmpty()) {
            return LyricsResult(
                songId = songId,
                lyrics = syncedLines.joinToString("\n") { it.text },
                lines = syncedLines.map { it.text },
                syncedLines = syncedLines,
                isTimeSynced = true,
                sourceLabel = "LRCLIB • Synced LRC",
                available = true
            )
        }

        val plainLines = plainRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (plainLines.isNotEmpty()) {
            return LyricsResult(
                songId = songId,
                lyrics = plainLines.joinToString("\n"),
                lines = plainLines,
                syncedLines = emptyList(),
                isTimeSynced = false,
                sourceLabel = "LRCLIB",
                available = true
            )
        }
        return null
    }

    private fun cleanTitleForLookup(raw: String): String =
        raw.replace(Regex("\\s*\\(From\\s+\"[^\"]+\"\\)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*\\[[^\\]]+\\]"), "")
            .replace(Regex("\\s*-\\s*From\\s+.*$", RegexOption.IGNORE_CASE), "")
            .trim()
}
