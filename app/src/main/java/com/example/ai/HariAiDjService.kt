package com.example.ai

import android.util.Log
import com.example.data.music.JioSaavnApiClient
import com.example.data.music.Track
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "HariAiDj"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class AiDjResponse(
    val djIntro: String,
    val playlistTitle: String,
    val moodTag: String,
    val insight: String,
    val searchQueries: List<String>,
    val resolvedTracks: List<Track>
)

class HariAiDjService(private val musicApi: JioSaavnApiClient) {

    private val djSchema = Schema.obj(
        properties = mapOf(
            "djIntro" to Schema.string(description = "Warm, concise 1-2 sentence DJ host intro for the listener"),
            "playlistTitle" to Schema.string(description = "Creative short playlist title for this music session"),
            "moodTag" to Schema.string(description = "Short 1-2 word vibe tag such as Romantic Tamil, Beast Workout, or Midnight Chill"),
            "insight" to Schema.string(description = "Optional musical trivia or personalized listening insight"),
            "searchQueries" to Schema.array(
                items = Schema.string(description = "Real song title and primary artist search query, e.g. 'Aasa Kooda Sai Abhyankkar' or 'Munbe Vaa A.R. Rahman'"),
                description = "8 to 10 real, well-known original song search queries matching the user's request"
            )
        ),
        optionalProperties = listOf("insight")
    )

    private val systemPrompt = content {
        text(
            """
            You are HARI AI DJ, the resident intelligent music curator inside Hari Tunes.
            Your job is to understand natural-language music requests (including Tamil, Telugu, Hindi, Malayalam, Kannada, Punjabi, English, and global music), moods, workout/study durations, artist vibes, follow-up refinements, and listening insights.
            CRITICAL RULES:
            - NEVER invent song IDs, fake streaming URLs, or fake links.
            - Return 8 to 10 real, accurate 'Song Title Primary Artist' strings in searchQueries (avoid parentheses, remix tags, or years) so the Hari Tunes JioSaavn music provider can resolve genuine original playable tracks.
            - Match the user's requested language, era, artist, or mood closely.
            - Keep djIntro warm, energetic, and concise (1-2 sentences).
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = djSchema
        maxOutputTokens = 6144
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException || e is ResponseStoppedException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        onFallback: () -> Unit = {},
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI model timed out; failing over to gemini-3.5-flash-lite", e)
            onFallback()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary AI model hit transient error (${e.message}); failing over", e)
            onFallback()
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun parseStructuredJson(rawJson: String): JSONObject {
        val trimmed = rawJson.trim()
        return try {
            JSONObject(trimmed)
        } catch (firstErr: Exception) {
            // Safely extract outermost JSON object if whitespace/noise surrounded the payload
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start >= 0 && end > start) {
                JSONObject(trimmed.substring(start, end + 1))
            } else {
                throw firstErr
            }
        }
    }

    private fun cleanQuery(raw: String): String {
        return raw
            .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
            .replace(Regex("[\"']"), "")
            .replace(Regex("\\s+-\\s+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    suspend fun askAiDj(
        userPrompt: String,
        preferredLanguage: String,
        recentArtists: List<String>,
        recentSessionContext: List<String> = emptyList(),
        onStatusUpdate: (String) -> Unit = {}
    ): Result<AiDjResponse> {
        return try {
            onStatusUpdate("HARI AI DJ is reading your vibe...")
            val contextText = buildString {
                append("User request: ").append(userPrompt.trim())
                append("\nPreferred regional language: ").append(preferredLanguage)
                if (recentArtists.isNotEmpty()) {
                    append("\nUser's recently played artists: ").append(recentArtists.take(6).joinToString(", "))
                }
                if (recentSessionContext.isNotEmpty()) {
                    append("\nPrevious DJ session context (for follow-up continuity): ")
                        .append(recentSessionContext.take(3).joinToString(" | "))
                }
            }

            val rawJson = runWithFallback(
                onFallback = { onStatusUpdate("Switching to fast AI model...") }
            ) { model ->
                val buffer = StringBuilder()
                var receivedFirstChunk = false
                model.generateContentStream(contextText).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        if (!receivedFirstChunk) {
                            receivedFirstChunk = true
                            onStatusUpdate("Crafting your personalized tracklist...")
                        }
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("AI DJ returned an empty response. Please try again."))
            }

            val obj = parseStructuredJson(rawJson)
            val djIntro = obj.optString("djIntro", "Here is a fresh mix curated just for you.")
                .ifBlank { "Here is a fresh mix curated just for you." }
            val playlistTitle = obj.optString("playlistTitle", "HARI AI Mix")
                .ifBlank { "HARI AI Mix" }
            val moodTag = obj.optString("moodTag", "Curated Mix")
                .ifBlank { "Curated Mix" }
            val insight = obj.optString("insight", "").trim()
            val queriesArr = obj.optJSONArray("searchQueries")
            val queries = mutableListOf<String>()
            if (queriesArr != null) {
                for (i in 0 until queriesArr.length()) {
                    val q = cleanQuery(queriesArr.optString(i, ""))
                    if (q.isNotEmpty() && q !in queries) queries.add(q)
                }
            }

            onStatusUpdate("Resolving ${queries.size.coerceAtLeast(1)} verified original tracks...")
            val resolvedTracks = resolveQueriesToTracks(
                queries = queries,
                fallbackKeywords = listOf(
                    cleanQuery("$moodTag $preferredLanguage hits"),
                    cleanQuery(userPrompt),
                    cleanQuery(playlistTitle)
                ).filter { it.isNotBlank() }
            )

            Result.success(
                AiDjResponse(
                    djIntro = djIntro,
                    playlistTitle = playlistTitle,
                    moodTag = moodTag,
                    insight = insight,
                    searchQueries = queries,
                    resolvedTracks = resolvedTracks
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI DJ request timed out after fallback", e)
            Result.failure(Exception("AI DJ timed out. Please check your connection and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI DJ failed", e)
            Result.failure(Exception(formatFriendlyAiError(e), e))
        }
    }

    /**
     * Resolves Gemini's curated queries into real, verified playable original tracks
     * using bounded concurrency (Semaphore(3)) so the JioSaavn provider is never
     * overwhelmed, with graceful fallback queries if any exact string misses.
     */
    private suspend fun resolveQueriesToTracks(
        queries: List<String>,
        fallbackKeywords: List<String>
    ): List<Track> = withContext(Dispatchers.IO) {
        val semaphore = Semaphore(3)
        val primaryTracks = coroutineScope {
            queries.take(10).map { query ->
                async {
                    semaphore.withPermit {
                        resolveSingleQuery(query)
                    }
                }
            }.awaitAll()
                .filterNotNull()
                .distinctBy { it.id }
                .toMutableList()
        }

        // If fewer than 4 playable tracks matched verbatim, supplement with broader mood/prompt search
        if (primaryTracks.size < 4) {
            val seenIds = primaryTracks.map { it.id }.toMutableSet()
            for (keyword in fallbackKeywords) {
                if (primaryTracks.size >= 8) break
                val extras = musicApi.searchSongs(keyword, limit = 10).getOrDefault(emptyList())
                val filtered = musicApi.filterOriginalSongs(extras, allowRemix = false)
                val pool = filtered.ifEmpty { extras }
                for (candidate in pool) {
                    if (primaryTracks.size >= 8) break
                    if (candidate.id in seenIds) continue
                    val hydrated = ensurePlayableStream(candidate) ?: continue
                    seenIds.add(hydrated.id)
                    primaryTracks.add(hydrated)
                }
            }
        }

        primaryTracks
    }

    private suspend fun resolveSingleQuery(query: String): Track? {
        val firstTry = musicApi.searchSongs(query, limit = 8).getOrDefault(emptyList())
        pickBestOriginalTrack(firstTry)?.let { return ensurePlayableStream(it) }

        // Retry once with shorter 3-word query if full "Title Artist" string was too strict
        val words = query.split(" ").filter { it.isNotBlank() }
        if (words.size > 3) {
            val shorter = words.take(3).joinToString(" ")
            val retryCandidates = musicApi.searchSongs(shorter, limit = 6).getOrDefault(emptyList())
            pickBestOriginalTrack(retryCandidates)?.let { return ensurePlayableStream(it) }
        }
        return null
    }

    private fun pickBestOriginalTrack(candidates: List<Track>): Track? {
        if (candidates.isEmpty()) return null
        val originals = musicApi.filterOriginalSongs(candidates, allowRemix = false)
        return originals.firstOrNull { it.streamOptions.isNotEmpty() }
            ?: candidates.firstOrNull { it.streamOptions.isNotEmpty() }
            ?: originals.firstOrNull()
            ?: candidates.firstOrNull()
    }

    private suspend fun ensurePlayableStream(track: Track): Track? {
        if (track.streamOptions.isNotEmpty() || track.isLocal) return track
        val detailed = musicApi.fetchSongDetails(track.id).getOrNull()
        return detailed?.takeIf { it.streamOptions.isNotEmpty() } ?: track
    }

    private fun formatFriendlyAiError(e: Exception): String {
        val msg = e.localizedMessage.orEmpty()
        val lower = msg.lowercase()
        return when {
            "app check" in lower || "403" in lower ->
                "AI DJ attestation error (HTTP 403). Please restart the app from AI Studio preview so App Check refreshes."
            "429" in lower || "quota" in lower || "rate limit" in lower ->
                "AI DJ is experiencing high demand right now. Tap Retry in a few seconds."
            "network" in lower || "unable to resolve host" in lower || "timeout" in lower ->
                "Couldn't reach AI DJ. Check your internet connection and tap Retry."
            msg.isNotBlank() -> msg
            else -> "AI DJ couldn't build that mix. Tap Retry to try again."
        }
    }
}
