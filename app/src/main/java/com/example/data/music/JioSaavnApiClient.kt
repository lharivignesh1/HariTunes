package com.example.data.music

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.text.Html
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "JioSaavnApi"

data class JioSaavnSearchPage(
    val tracks: List<Track> = emptyList(),
    val total: Int = 0,
    val start: Int = 0,
    val page: Int = 0,
    val hasMore: Boolean = false,
    val endpointUsed: String = ""
)

data class JioSaavnAlbumRef(
    val id: String,
    val title: String,
    val artist: String = "",
    val artworkUrl: String = ""
)

data class JioSaavnGlobalSearchResult(
    val topTracks: List<Track> = emptyList(),
    val songs: List<Track> = emptyList(),
    val artists: List<String> = emptyList(),
    val albums: List<JioSaavnAlbumRef> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val endpointUsed: String = ""
)

class JioSaavnApiClient(
    context: Context? = null,
    private val customJsonFetcher: (suspend (String) -> JSONObject?)? = null
) : MusicProvider {

    companion object {
        const val PRIMARY_BASE_URL = "https://jiosaavn-api.kirankumar-14-v.workers.dev/api"
        const val FALLBACK_BASE_URL = "https://saavn.sumit.co/api"

        const val MAX_SEARCH_LIMIT = 40
        val QUALITY_PRIORITY = listOf("320kbps", "160kbps", "96kbps", "48kbps", "12kbps")
        private const val SEARCH_CACHE_TTL_MS = 5 * 60 * 1000L
        private const val STREAM_CACHE_TTL_MS = 12 * 60 * 1000L

        // Word-boundary patterns for genuine non-original spam/derivatives when user selects "Originals Only".
        // Avoids raw substring matches like "cover" (which wrongly rejected "Discover", "Undercover", "Recover")
        // and preserves valid film versions, BGMs, themes, reprises, unplugged, indie, and regional tracks.
        private val SPAM_DERIVATIVE_REGEX = Regex(
            "\\b(remix|lofi|lo-fi|lo\\s+fi|slowed|sped\\s+up|speed\\s+up|8d\\s+audio|3d\\s+audio|" +
                "mashup|karaoke|ringtone|callertune|dj\\s+mix|bootleg|nightcore|whatsapp\\s+status|" +
                "fan\\s*made|tribute\\s+to)\\b",
            RegexOption.IGNORE_CASE
        )

        private val NON_ORIGINAL_ARTIST_REGEX = Regex(
            "\\b(karaoke|lofi|lo-fi|ringtone|tribute\\s+band)\\b",
            RegexOption.IGNORE_CASE
        )
    }

    override val providerName: String = "JioSaavn API"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private data class CacheEntry<T>(val data: T, val expiresAt: Long)

    private val searchPageCache = ConcurrentHashMap<String, CacheEntry<JioSaavnSearchPage>>()
    private val globalSearchCache = ConcurrentHashMap<String, CacheEntry<JioSaavnGlobalSearchResult>>()
    private val categoryCache = ConcurrentHashMap<String, CacheEntry<List<Track>>>()
    private val songDetailsCache = ConcurrentHashMap<String, CacheEntry<Track>>()
    private val albumSongsCache = ConcurrentHashMap<String, CacheEntry<List<Track>>>()
    private val lyricsCache = ConcurrentHashMap<String, CacheEntry<LyricsResult>>()
    private val inFlightRequests = ConcurrentHashMap<String, CompletableDeferred<Pair<JSONObject?, String>>>()

    private val _healthStatus = MutableStateFlow(ApiHealthStatus())
    val healthStatus: StateFlow<ApiHealthStatus> = _healthStatus.asStateFlow()

    private val appContext: Context? = context?.applicationContext
    @Volatile
    private var networkMonitoringStarted = false

    fun startNetworkMonitoring() {
        val ctx = appContext ?: return
        if (networkMonitoringStarted) return
        networkMonitoringStarted = true
        observeNetwork(ctx)
    }

    private fun observeNetwork(appContext: Context) {
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val active = cm.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            _healthStatus.value = _healthStatus.value.copy(networkConnected = connected)

            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _healthStatus.value = _healthStatus.value.copy(networkConnected = true)
                }

                override fun onLost(network: Network) {
                    _healthStatus.value = _healthStatus.value.copy(networkConnected = false)
                }
            })
        } catch (e: Exception) {
            safeLogW("Network monitoring unavailable: ${e.message}")
        }
    }

    fun clearCaches() {
        searchPageCache.clear()
        globalSearchCache.clear()
        categoryCache.clear()
        songDetailsCache.clear()
        albumSongsCache.clear()
        lyricsCache.clear()
    }

    fun cacheStatsSummary(): String {
        val total = searchPageCache.size + globalSearchCache.size + categoryCache.size +
            songDetailsCache.size + albumSongsCache.size + lyricsCache.size
        return "$total cached API entries (memory-only, expiring stream URLs auto-refresh)"
    }

    suspend fun apiFetch(endpoint: String): JSONObject? =
        apiFetchWithSource(endpoint).first

    suspend fun apiFetchWithSource(endpoint: String): Pair<JSONObject?, String> {
        val existing = inFlightRequests[endpoint]
        if (existing != null && !existing.isCompleted) {
            return existing.await()
        }

        val deferred = CompletableDeferred<Pair<JSONObject?, String>>()
        val prev = inFlightRequests.putIfAbsent(endpoint, deferred)
        if (prev != null && !prev.isCompleted) {
            return prev.await()
        }

        try {
            val result = executeWithFailover(endpoint)
            deferred.complete(result)
            return result
        } catch (e: CancellationException) {
            deferred.cancel(e)
            throw e
        } catch (e: Exception) {
            deferred.completeExceptionally(e)
            throw e
        } finally {
            inFlightRequests.remove(endpoint, deferred)
        }
    }

    private suspend fun executeWithFailover(endpoint: String): Pair<JSONObject?, String> = withContext(Dispatchers.IO) {
        val cleanEndpoint = if (endpoint.startsWith("/")) endpoint else "/$endpoint"
        val primaryUrl = "$PRIMARY_BASE_URL$cleanEndpoint"
        val primaryStart = System.currentTimeMillis()
        try {
            val primaryJson = fetchJson(primaryUrl)
            val latency = System.currentTimeMillis() - primaryStart
            if (primaryJson != null && isValidApiPayload(primaryJson)) {
                _healthStatus.value = _healthStatus.value.copy(
                    activeEndpoint = "Primary (Workers)",
                    primaryHealthy = true,
                    lastLatencyMs = latency,
                    lastError = null
                )
                return@withContext primaryJson to "Primary ($cleanEndpoint)"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogW("Primary API failed for $cleanEndpoint: ${e.message}")
            _healthStatus.value = _healthStatus.value.copy(
                primaryHealthy = false,
                lastError = "Primary API error: ${e.message}"
            )
        }

        val fallbackUrl = "$FALLBACK_BASE_URL$cleanEndpoint"
        val fallbackStart = System.currentTimeMillis()
        try {
            val fallbackJson = fetchJson(fallbackUrl)
            val latency = System.currentTimeMillis() - fallbackStart
            if (fallbackJson != null && isValidApiPayload(fallbackJson)) {
                _healthStatus.value = _healthStatus.value.copy(
                    activeEndpoint = "Fallback (Saavn Sumit)",
                    fallbackHealthy = true,
                    lastLatencyMs = latency,
                    lastError = null
                )
                return@withContext fallbackJson to "Fallback ($cleanEndpoint)"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogE("Fallback API failed for $cleanEndpoint: ${e.message}")
            _healthStatus.value = _healthStatus.value.copy(
                activeEndpoint = "Unavailable",
                fallbackHealthy = false,
                lastError = "Both primary and fallback APIs unavailable: ${e.message}"
            )
            throw e
        }
        null to "Unavailable ($cleanEndpoint)"
    }

    private suspend fun fetchFromFallbackOnly(endpoint: String): JSONObject? = withContext(Dispatchers.IO) {
        val cleanEndpoint = if (endpoint.startsWith("/")) endpoint else "/$endpoint"
        try {
            val json = fetchJson("$FALLBACK_BASE_URL$cleanEndpoint")
            if (json != null && isValidApiPayload(json)) json else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogW("Secondary fallback check failed for $cleanEndpoint: ${e.message}")
            null
        }
    }

    private fun isValidApiPayload(json: JSONObject): Boolean {
        if (json.has("data") && !json.isNull("data")) return true
        if (json.has("results") && !json.isNull("results")) return true
        return json.optBoolean("success", false)
    }

    private suspend fun fetchJson(url: String): JSONObject? {
        customJsonFetcher?.let { return it(url) }
        return suspendCancellableCoroutine { cont ->
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "HariTunes-Android/1.0")
                .build()
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }

            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        if (!resp.isSuccessful) {
                            if (cont.isActive) {
                                cont.resumeWithException(IOException("HTTP ${resp.code} from $url"))
                            }
                            return
                        }
                        val body = resp.body?.string().orEmpty()
                        if (body.isBlank()) {
                            if (cont.isActive) cont.resume(null)
                            return
                        }
                        try {
                            val parsed = JSONObject(body)
                            if (cont.isActive) cont.resume(parsed)
                        } catch (e: Exception) {
                            if (cont.isActive) cont.resumeWithException(IOException("Invalid JSON response: ${e.message}"))
                        }
                    }
                }
            })
        }
    }

    /**
     * Paginated JioSaavn song search supporting up to [MAX_SEARCH_LIMIT] (40) results per page
     * with automatic failover to the configured fallback endpoint when primary fails or returns empty.
     */
    suspend fun searchSongsPage(
        query: String,
        page: Int = 0,
        limit: Int = MAX_SEARCH_LIMIT
    ): Result<JioSaavnSearchPage> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Result.success(JioSaavnSearchPage(page = page))
        val effectiveLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)
        val safePage = page.coerceAtLeast(0)
        val cacheKey = "${trimmed.lowercase()}_p${safePage}_l$effectiveLimit"
        val now = System.currentTimeMillis()
        searchPageCache[cacheKey]?.takeIf { it.expiresAt > now }?.let {
            return Result.success(it.data)
        }

        return try {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val endpoint = "/search/songs?query=$encoded&page=$safePage&limit=$effectiveLimit"
            val (primaryPayload, sourceLabel) = apiFetchWithSource(endpoint)
            if (primaryPayload == null) {
                return Result.failure(IOException("Empty search response from music API."))
            }

            var parsedPage = parseSearchPage(primaryPayload, safePage, effectiveLimit, sourceLabel)

            // If primary returned 0 results on page 0, check fallback endpoint in case primary mirror dropped results
            if (parsedPage.tracks.isEmpty() && safePage == 0 && sourceLabel.startsWith("Primary")) {
                val fallbackJson = fetchFromFallbackOnly(endpoint)
                if (fallbackJson != null) {
                    val fbPage = parseSearchPage(fallbackJson, safePage, effectiveLimit, "Fallback ($endpoint)")
                    if (fbPage.tracks.isNotEmpty()) {
                        parsedPage = fbPage
                    }
                }
            }

            safeLogD(
                "SearchSongs query='$trimmed' page=$safePage limit=$effectiveLimit " +
                    "endpoint=${parsedPage.endpointUsed} returned=${parsedPage.tracks.size} " +
                    "total=${parsedPage.total} hasMore=${parsedPage.hasMore}"
            )

            if (parsedPage.tracks.isNotEmpty()) {
                searchPageCache[cacheKey] = CacheEntry(parsedPage, now + SEARCH_CACHE_TTL_MS)
                parsedPage.tracks.forEach { t ->
                    if (t.streamOptions.isNotEmpty()) {
                        songDetailsCache[t.id] = CacheEntry(t, now + STREAM_CACHE_TTL_MS)
                    }
                }
            }
            Result.success(parsedPage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogE("SearchSongs error query='$trimmed' page=$safePage: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Queries JioSaavn's global `/search?query=...` endpoint, which surfaces topQuery matches,
     * songs, albums, artists, and autocomplete suggestions that `/search/songs` alone can miss.
     */
    suspend fun searchGlobalAll(query: String): Result<JioSaavnGlobalSearchResult> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Result.success(JioSaavnGlobalSearchResult())
        val cacheKey = "global_${trimmed.lowercase()}"
        val now = System.currentTimeMillis()
        globalSearchCache[cacheKey]?.takeIf { it.expiresAt > now }?.let {
            return Result.success(it.data)
        }

        return try {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val endpoint = "/search?query=$encoded"
            val (json, sourceLabel) = apiFetchWithSource(endpoint)
            if (json == null) return Result.success(JioSaavnGlobalSearchResult(endpointUsed = sourceLabel))
            val parsed = parseGlobalSearchResult(json, sourceLabel)
            safeLogD(
                "GlobalSearch query='$trimmed' endpoint=$sourceLabel " +
                    "topTracks=${parsed.topTracks.size} songs=${parsed.songs.size} " +
                    "albums=${parsed.albums.size} artists=${parsed.artists.size} suggestions=${parsed.suggestions.size}"
            )
            globalSearchCache[cacheKey] = CacheEntry(parsed, now + SEARCH_CACHE_TTL_MS)
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogW("GlobalSearch failed query='$trimmed': ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Fetches the full tracklist for an album ID (e.g., when a user searches by movie or album name).
     */
    suspend fun fetchAlbumSongs(albumId: String): Result<List<Track>> {
        val cleanId = albumId.trim()
        if (cleanId.isEmpty()) return Result.success(emptyList())
        val now = System.currentTimeMillis()
        albumSongsCache[cleanId]?.takeIf { it.expiresAt > now }?.let {
            return Result.success(it.data)
        }
        return try {
            val encoded = URLEncoder.encode(cleanId, "UTF-8")
            val json = apiFetch("/albums?id=$encoded") ?: return Result.success(emptyList())
            val dataObj = json.optJSONObject("data")
            val songsArr = dataObj?.optJSONArray("songs")
                ?: json.optJSONArray("songs")
                ?: return Result.success(emptyList())
            val tracks = parseTrackArray(songsArr).distinctBy { it.id }
            if (tracks.isNotEmpty()) {
                albumSongsCache[cleanId] = CacheEntry(tracks, now + SEARCH_CACHE_TTL_MS)
                tracks.forEach { t ->
                    if (t.streamOptions.isNotEmpty()) {
                        songDetailsCache[t.id] = CacheEntry(t, now + STREAM_CACHE_TTL_MS)
                    }
                }
            }
            Result.success(tracks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogW("fetchAlbumSongs failed id='$cleanId': ${e.message}")
            Result.failure(e)
        }
    }

    override suspend fun searchSongs(query: String, limit: Int): Result<List<Track>> =
        searchSongsPage(query = query, page = 0, limit = limit).map { it.tracks }

    override suspend fun fetchSongDetails(songId: String): Result<Track?> {
        if (songId.isBlank() || songId.startsWith("local_") || songId.startsWith("pod_")) {
            return Result.success(null)
        }
        val now = System.currentTimeMillis()
        songDetailsCache[songId]?.takeIf { it.expiresAt > now && it.data.streamOptions.isNotEmpty() }?.let {
            return Result.success(it.data)
        }

        return try {
            val encoded = URLEncoder.encode(songId, "UTF-8")
            var track = try {
                apiFetch("/songs/$encoded")?.let { parseSongDetail(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

            // Secondary JioSaavn mirror route format: `/songs?ids=<id>`
            if (track == null || track.streamOptions.isEmpty()) {
                val altTrack = try {
                    apiFetch("/songs?ids=$encoded")?.let { parseSongDetail(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (altTrack != null && (track == null || altTrack.streamOptions.isNotEmpty())) {
                    track = altTrack
                }
            }

            if (track != null && track.streamOptions.isNotEmpty()) {
                songDetailsCache[songId] = CacheEntry(track, now + STREAM_CACHE_TTL_MS)
            }
            safeLogD(
                "SongDetails id='$songId' resolved=${track != null} streams=${track?.streamOptions?.size ?: 0}"
            )
            Result.success(track)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogE("SongDetails error id='$songId': ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun refreshTrackStream(songId: String): Result<Track?> {
        songDetailsCache.remove(songId)
        return fetchSongDetails(songId)
    }

    override suspend fun fetchRecommendations(currentTrack: Track, limit: Int): Result<RecommendationResult> {
        if (currentTrack.id.isBlank() || currentTrack.isLocal) {
            return Result.success(RecommendationResult(emptyList(), "Local Library", false))
        }
        return try {
            val encodedId = URLEncoder.encode(currentTrack.id, "UTF-8")
            val suggestionJson = try {
                apiFetch("/songs/$encodedId/suggestions?limit=$limit")
            } catch (_: Exception) {
                null
            }

            val suggestedTracks = suggestionJson?.let { parseSongArrayFromData(it) }
                ?.filter { it.id != currentTrack.id }
                ?.distinctBy { it.id }
                .orEmpty()
                .let { filterOriginalSongs(it, allowRemix = false) }

            if (suggestedTracks.isNotEmpty()) {
                return Result.success(
                    RecommendationResult(
                        tracks = suggestedTracks,
                        sourceLabel = "Provider Suggestions",
                        fromProviderSuggestions = true
                    )
                )
            }

            // Fallback: search by current primary artist, then language
            val primaryArtist = currentTrack.artist.split(",", "&").firstOrNull()?.trim().orEmpty()
            val fallbackQuery = if (primaryArtist.isNotBlank() && primaryArtist != "Unknown Artist") {
                primaryArtist
            } else {
                "${currentTrack.language} hits".trim()
            }
            val artistSearch = searchSongs(fallbackQuery, limit = limit + 8).getOrDefault(emptyList())
                .filter { it.id != currentTrack.id && !it.title.equals(currentTrack.title, ignoreCase = true) }
                .distinctBy { it.id }
                .let { filterOriginalSongs(it, allowRemix = false) }
                .take(limit)

            Result.success(
                RecommendationResult(
                    tracks = artistSearch,
                    sourceLabel = "Artist Radio Fallback",
                    fromProviderSuggestions = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun fetchLyrics(songId: String): Result<LyricsResult> {
        if (songId.isBlank() || songId.startsWith("local_") || songId.startsWith("pod_")) {
            return Result.success(
                LyricsResult(songId, "", available = false, message = "Lyrics are unavailable for this audio source.")
            )
        }
        val now = System.currentTimeMillis()
        lyricsCache[songId]?.takeIf { it.expiresAt > now }?.let {
            return Result.success(it.data)
        }

        return try {
            val encoded = URLEncoder.encode(songId, "UTF-8")
            val json = apiFetch("/lyrics?id=$encoded")
            val dataObj = json?.optJSONObject("data")
            val rawLyrics = dataObj?.optString("lyrics", "").orEmpty()
            val cleaned = cleanHtmlText(rawLyrics.replace("<br>", "\n").replace("<br/>", "\n").replace("<br />", "\n"))
            val copyright = cleanHtmlText(dataObj?.optString("copyright", "").orEmpty())
            val snippet = cleanHtmlText(dataObj?.optString("snippet", "").orEmpty())

            val result = if (cleaned.isNotBlank()) {
                LyricsResult(
                    songId = songId,
                    lyrics = cleaned,
                    copyright = copyright,
                    snippet = snippet,
                    lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() },
                    available = true
                )
            } else {
                LyricsResult(
                    songId = songId,
                    lyrics = "",
                    available = false,
                    message = "Lyrics are not available from the music provider for this track."
                )
            }
            lyricsCache[songId] = CacheEntry(result, now + SEARCH_CACHE_TTL_MS)
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.success(
                LyricsResult(
                    songId = songId,
                    lyrics = "",
                    available = false,
                    message = "Unable to load lyrics right now (${e.message ?: "provider unavailable"})."
                )
            )
        }
    }

    override suspend fun fetchCategorySongs(query: String, limit: Int): Result<List<Track>> {
        val key = "${query.lowercase()}_$limit"
        val now = System.currentTimeMillis()
        categoryCache[key]?.takeIf { it.expiresAt > now }?.let {
            return Result.success(it.data)
        }
        val requestLimit = (limit + 10).coerceAtMost(MAX_SEARCH_LIMIT)
        val result = searchSongs(query, requestLimit).map { raw ->
            filterOriginalSongs(raw, allowRemix = false).take(limit)
        }
        result.getOrNull()?.takeIf { it.isNotEmpty() }?.let {
            categoryCache[key] = CacheEntry(it, now + SEARCH_CACHE_TTL_MS)
        }
        return result
    }

    fun getBestStreamUrl(track: Track, preferredQuality: String = "320kbps"): StreamOption? {
        if (track.isLocal && !track.localUri.isNullOrBlank()) {
            return StreamOption("Local", track.localUri)
        }
        if (track.streamOptions.isEmpty()) return null
        track.streamOptions.firstOrNull {
            it.quality.equals(preferredQuality, ignoreCase = true) && it.url.isNotBlank()
        }?.let { return it }

        for (quality in QUALITY_PRIORITY) {
            track.streamOptions.firstOrNull {
                it.quality.equals(quality, ignoreCase = true) && it.url.isNotBlank()
            }?.let { return it }
        }
        return track.streamOptions.lastOrNull { it.url.isNotBlank() }
    }

    fun getTrackArtwork(track: Track, preferredSize: String = "500x500"): String {
        track.artworkVariants[preferredSize]?.takeIf { it.isNotBlank() }?.let { return it }
        track.artworkVariants["500x500"]?.takeIf { it.isNotBlank() }?.let { return it }
        track.artworkVariants["150x150"]?.takeIf { it.isNotBlank() }?.let { return it }
        return track.artworkUrl
    }

    fun getTrackArtist(track: Track): String =
        track.artist.ifBlank { "Unknown Artist" }

    /**
     * Conservative original-song check used ONLY when the user explicitly opts into "Originals Only"
     * or for curated Home carousels. Uses word boundaries so valid songs like "Discover" / "Undercover"
     * or regional film tracks (reprise, BGM, unplugged, female/male version) are NEVER rejected.
     */
    fun isCleanOriginalSong(track: Track, allowRemix: Boolean = false): Boolean {
        if (allowRemix) return true
        // Only filter ultra-short ringtones/clips under 30s when duration is reported
        if (track.durationSec in 1..29) return false

        val titleAndAlbum = "${track.title} ${track.album}"
        if (SPAM_DERIVATIVE_REGEX.containsMatchIn(titleAndAlbum)) return false
        if (NON_ORIGINAL_ARTIST_REGEX.containsMatchIn(track.artist)) return false

        return true
    }

    fun filterOriginalSongs(tracks: List<Track>, allowRemix: Boolean = false): List<Track> {
        if (tracks.isEmpty()) return emptyList()
        val dedupedById = tracks.distinctBy { it.id }
        val playable = dedupedById.filter { it.streamOptions.isNotEmpty() }.ifEmpty { dedupedById }
        val filtered = if (allowRemix) {
            playable
        } else {
            playable.filter { isCleanOriginalSong(it, allowRemix = false) }.ifEmpty { playable }
        }
        // Group only identical (title + primaryArtist) pairs for Home/Explore carousels so different songs
        // sharing a title by different artists are never collapsed.
        return filtered
            .groupBy { t ->
                val cleanTitle = t.title.lowercase().replace(Regex("\\s*\\(.*?\\)"), "").trim()
                val primaryArtist = t.artist.lowercase().split(",", "&").firstOrNull().orEmpty().trim()
                "$cleanTitle|$primaryArtist"
            }
            .values
            .map { group -> group.maxByOrNull { it.playCount } ?: group.first() }
            .sortedByDescending { t ->
                val cleanBonus = if (isCleanOriginalSong(t, allowRemix = false)) 1_000_000_000L else 0L
                cleanBonus + t.playCount
            }
    }

    internal fun parseSearchPage(
        json: JSONObject,
        page: Int,
        limit: Int,
        endpointUsed: String
    ): JioSaavnSearchPage {
        val dataObj = json.optJSONObject("data")
        val resultsArr = dataObj?.optJSONArray("results")
            ?: json.optJSONArray("results")
            ?: json.optJSONArray("data")
            ?: return JioSaavnSearchPage(page = page, endpointUsed = endpointUsed)

        val tracks = parseTrackArray(resultsArr).distinctBy { it.id }
        val total = dataObj?.optInt("total", json.optInt("total", 0)) ?: json.optInt("total", 0)
        val start = dataObj?.optInt("start", json.optInt("start", page * limit)) ?: (page * limit)
        val hasMore = when {
            tracks.isEmpty() -> false
            total > 0 -> (start + tracks.size) < total
            else -> tracks.size >= limit
        }

        return JioSaavnSearchPage(
            tracks = tracks,
            total = total.coerceAtLeast(tracks.size),
            start = start.coerceAtLeast(0),
            page = page,
            hasMore = hasMore,
            endpointUsed = endpointUsed
        )
    }

    internal fun parseGlobalSearchResult(
        json: JSONObject,
        endpointUsed: String
    ): JioSaavnGlobalSearchResult {
        val dataObj = json.optJSONObject("data") ?: json
        val topTracks = mutableListOf<Track>()
        val songs = mutableListOf<Track>()
        val artists = linkedSetOf<String>()
        val albums = mutableListOf<JioSaavnAlbumRef>()
        val suggestions = linkedSetOf<String>()

        fun extractResultsArray(sectionKey: String): JSONArray? {
            val section = dataObj.optJSONObject(sectionKey)
            if (section != null) return section.optJSONArray("results")
            return dataObj.optJSONArray(sectionKey)
        }

        extractResultsArray("topQuery")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val type = obj.optString("type", "").lowercase()
                val title = cleanHtmlText(obj.optString("title", obj.optString("name", "")).trim())
                if (title.isNotBlank()) suggestions.add(title)
                when (type) {
                    "song" -> parseSingleTrack(obj)?.let { topTracks.add(it) }
                    "artist" -> if (title.isNotBlank()) artists.add(title)
                    "album" -> {
                        val id = obj.optString("id", "").trim()
                        if (id.isNotBlank() && title.isNotBlank()) {
                            val art = extractImages(obj).values.firstOrNull().orEmpty()
                            albums.add(JioSaavnAlbumRef(id, title, extractArtistName(obj), art))
                        }
                    }
                }
            }
        }

        extractResultsArray("songs")?.let { arr ->
            parseTrackArray(arr).forEach { track ->
                songs.add(track)
                if (track.title.isNotBlank()) suggestions.add(track.title)
            }
        }

        extractResultsArray("albums")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val title = cleanHtmlText(obj.optString("title", obj.optString("name", "")).trim())
                if (id.isNotBlank() && title.isNotBlank()) {
                    val art = extractImages(obj).values.firstOrNull().orEmpty()
                    val artist = extractArtistName(obj)
                    albums.add(JioSaavnAlbumRef(id, title, artist, art))
                    suggestions.add(title)
                }
            }
        }

        extractResultsArray("artists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = cleanHtmlText(obj.optString("title", obj.optString("name", "")).trim())
                if (name.isNotBlank()) {
                    artists.add(name)
                    suggestions.add(name)
                }
            }
        }

        return JioSaavnGlobalSearchResult(
            topTracks = topTracks.distinctBy { it.id },
            songs = songs.distinctBy { it.id },
            artists = artists.toList(),
            albums = albums.distinctBy { it.id },
            suggestions = suggestions.take(10),
            endpointUsed = endpointUsed
        )
    }

    private fun parseSongDetail(json: JSONObject): Track? {
        val tracks = parseSongArrayFromData(json)
        return tracks.firstOrNull()
    }

    private fun parseSongArrayFromData(json: JSONObject): List<Track> {
        val dataArr = json.optJSONArray("data")
        if (dataArr != null) return parseTrackArray(dataArr)
        val dataObj = json.optJSONObject("data")
        if (dataObj != null) {
            dataObj.optJSONArray("results")?.let { return parseTrackArray(it) }
            dataObj.optJSONArray("songs")?.let { return parseTrackArray(it) }
            parseSingleTrack(dataObj)?.let { return listOf(it) }
        }
        json.optJSONArray("songs")?.let { return parseTrackArray(it) }
        return emptyList()
    }

    private fun parseTrackArray(array: JSONArray): List<Track> {
        val list = mutableListOf<Track>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            parseSingleTrack(obj)?.let { list.add(it) }
        }
        return list
    }

    internal fun parseSingleTrack(obj: JSONObject): Track? {
        val id = obj.optString("id", obj.optString("songId", obj.optString("song_id", ""))).trim()
        val rawTitle = obj.optString("name", obj.optString("title", obj.optString("song", ""))).trim()
        if (id.isEmpty() || rawTitle.isEmpty()) return null

        val moreInfo = obj.optJSONObject("more_info")
        val title = cleanHtmlText(rawTitle)
        val artist = extractArtistName(obj, moreInfo)
        val album = extractAlbumName(obj, moreInfo)
        val artworkMap = extractImages(obj)
        val bestArtwork = artworkMap["500x500"]
            ?: artworkMap["150x150"]
            ?: artworkMap.values.firstOrNull()
            ?: ""
        val streams = extractStreams(obj, moreInfo)
        val duration = extractDurationSeconds(obj, moreInfo)
        val playCount = extractPlayCount(obj)
        val rawLang = obj.optString("language", moreInfo?.optString("language", "").orEmpty()).trim()
        val language = rawLang.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val year = obj.optString("year", moreInfo?.optString("year", "").orEmpty()).trim()
        val releaseDate = obj.optString(
            "releaseDate",
            obj.optString("release_date", moreInfo?.optString("release_date", "").orEmpty())
        ).trim()
        val permaUrl = obj.optString("url", obj.optString("perma_url", "")).trim()
            .takeIf { it.startsWith("http") && isWebPageUrl(it) }
            .orEmpty()
        val hasLyrics = obj.optBoolean("hasLyrics", false) ||
            obj.optString("hasLyrics", "").equals("true", ignoreCase = true) ||
            moreInfo?.optString("has_lyrics", "").equals("true", ignoreCase = true)

        return Track(
            id = id,
            title = title,
            artist = artist,
            album = album,
            artworkUrl = bestArtwork,
            artworkVariants = artworkMap,
            durationSec = duration.coerceAtLeast(0),
            language = language,
            year = year,
            releaseDate = releaseDate,
            streamOptions = streams,
            externalUrl = permaUrl,
            hasLyrics = hasLyrics,
            playCount = playCount,
            explicitContent = obj.optBoolean("explicitContent", false) ||
                obj.optString("explicit_content", "") == "1",
            sourceProvider = "JioSaavn",
            playbackType = PlaybackType.DIRECT_STREAM,
            isPlayable = true
        )
    }

    private fun extractDurationSeconds(obj: JSONObject, moreInfo: JSONObject?): Int {
        fun parseDur(value: Any?): Int? = when (value) {
            is Number -> value.toInt()
            is String -> {
                val trimmed = value.trim()
                trimmed.toIntOrNull()
                    ?: trimmed.toDoubleOrNull()?.toInt()
                    ?: parseClockDuration(trimmed)
            }
            else -> null
        }
        return parseDur(obj.opt("duration"))
            ?: parseDur(moreInfo?.opt("duration"))
            ?: 0
    }

    private fun parseClockDuration(raw: String): Int? {
        if (!raw.contains(":")) return null
        val parts = raw.split(":").mapNotNull { it.trim().toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> null
        }
    }

    private fun extractPlayCount(obj: JSONObject): Long {
        fun parseLongVal(value: Any?): Long? = when (value) {
            is Number -> value.toLong()
            is String -> value.replace(",", "").trim().toLongOrNull()
            else -> null
        }
        return parseLongVal(obj.opt("playCount"))
            ?: parseLongVal(obj.opt("play_count"))
            ?: 0L
    }

    private fun extractArtistName(obj: JSONObject, moreInfo: JSONObject? = null): String {
        val artistsObj = obj.optJSONObject("artists")
        if (artistsObj != null) {
            val primaryArr = artistsObj.optJSONArray("primary")
            if (primaryArr != null && primaryArr.length() > 0) {
                val names = (0 until primaryArr.length()).mapNotNull { idx ->
                    primaryArr.optJSONObject(idx)?.optString("name", "")?.takeIf { it.isNotBlank() }
                        ?: primaryArr.optString(idx, "").takeIf { it.isNotBlank() && !it.startsWith("{") }
                }.distinct()
                if (names.isNotEmpty()) return cleanHtmlText(names.joinToString(", "))
            }
            val featuredArr = artistsObj.optJSONArray("featured")
            if (featuredArr != null && featuredArr.length() > 0) {
                val names = (0 until featuredArr.length()).mapNotNull { idx ->
                    featuredArr.optJSONObject(idx)?.optString("name", "")?.takeIf { it.isNotBlank() }
                }.distinct().take(3)
                if (names.isNotEmpty()) return cleanHtmlText(names.joinToString(", "))
            }
            val allArr = artistsObj.optJSONArray("all")
            if (allArr != null && allArr.length() > 0) {
                val names = (0 until allArr.length()).mapNotNull { idx ->
                    allArr.optJSONObject(idx)?.optString("name", "")?.takeIf { it.isNotBlank() }
                }.distinct().take(3)
                if (names.isNotEmpty()) return cleanHtmlText(names.joinToString(", "))
            }
        }

        // Legacy / alternate array or string fields across JioSaavn mirrors
        val primaryArtistsArr = obj.optJSONArray("primaryArtists")
        if (primaryArtistsArr != null && primaryArtistsArr.length() > 0) {
            val names = (0 until primaryArtistsArr.length()).mapNotNull { idx ->
                primaryArtistsArr.optJSONObject(idx)?.optString("name", "")?.takeIf { it.isNotBlank() }
                    ?: primaryArtistsArr.optString(idx, "").takeIf { it.isNotBlank() && !it.startsWith("{") }
            }.distinct()
            if (names.isNotEmpty()) return cleanHtmlText(names.joinToString(", "))
        }

        moreInfo?.optJSONObject("artistMap")?.optJSONArray("primary_artists")?.let { arr ->
            val names = (0 until arr.length()).mapNotNull { idx ->
                arr.optJSONObject(idx)?.optString("name", "")?.takeIf { it.isNotBlank() }
            }.distinct()
            if (names.isNotEmpty()) return cleanHtmlText(names.joinToString(", "))
        }

        val stringCandidates = listOf(
            obj.optString("primaryArtists", ""),
            obj.optString("primary_artists", ""),
            obj.optString("singers", ""),
            moreInfo?.optString("music", "").orEmpty(),
            obj.optString("subtitle", ""),
            obj.optString("description", "")
        )
        for (cand in stringCandidates) {
            val trimmed = cand.trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("{") && !trimmed.startsWith("[")) {
                return cleanHtmlText(trimmed)
            }
        }
        return "Unknown Artist"
    }

    private fun extractAlbumName(obj: JSONObject, moreInfo: JSONObject? = null): String {
        val albumObj = obj.optJSONObject("album")
        if (albumObj != null) {
            val name = albumObj.optString("name", albumObj.optString("title", "")).trim()
            if (name.isNotEmpty()) return cleanHtmlText(name)
        }
        val albumStr = obj.optString("album", "").trim()
        if (albumStr.isNotEmpty() && !albumStr.startsWith("{") && !albumStr.startsWith("[")) {
            return cleanHtmlText(albumStr)
        }
        val moreAlbum = moreInfo?.optString("album", "").orEmpty().trim()
        if (moreAlbum.isNotEmpty()) return cleanHtmlText(moreAlbum)
        return ""
    }

    private fun extractImages(obj: JSONObject): Map<String, String> {
        val map = linkedMapOf<String, String>()
        val imageArr = obj.optJSONArray("image") ?: obj.optJSONArray("images")
        if (imageArr != null) {
            for (i in 0 until imageArr.length()) {
                val item = imageArr.optJSONObject(i)
                if (item != null) {
                    val quality = item.optString("quality", "").trim()
                    val url = item.optString("url", item.optString("link", "")).trim()
                    if (url.startsWith("http")) {
                        map[quality.ifEmpty { "default_$i" }] = upgradeHttps(url)
                    }
                } else {
                    val raw = imageArr.optString(i, "").trim()
                    if (raw.startsWith("http")) {
                        map["default_$i"] = upgradeHttps(raw)
                    }
                }
            }
        } else {
            val single = obj.optString("image", obj.optString("artwork", "")).trim()
            if (single.startsWith("http")) {
                map["500x500"] = upgradeHttps(single)
            }
        }
        return map
    }

    private fun extractStreams(obj: JSONObject, moreInfo: JSONObject? = null): List<StreamOption> {
        val list = mutableListOf<StreamOption>()
        val arr = obj.optJSONArray("downloadUrl")
            ?: obj.optJSONArray("download_url")
            ?: moreInfo?.optJSONArray("downloadUrl")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val quality = item.optString("quality", "stream").trim().ifEmpty { "stream" }
                val url = item.optString("url", item.optString("link", "")).trim()
                if (url.startsWith("http") && !isWebPageUrl(url)) {
                    list.add(StreamOption(quality = quality, url = upgradeHttps(url)))
                }
            }
        } else {
            val singleMedia = obj.optString("media_url", moreInfo?.optString("media_url", "").orEmpty()).trim()
            if (singleMedia.startsWith("http") && !isWebPageUrl(singleMedia)) {
                list.add(StreamOption(quality = "320kbps", url = upgradeHttps(singleMedia)))
            }
        }
        return list
            .distinctBy { it.url }
            .sortedBy { opt ->
                val idx = QUALITY_PRIORITY.indexOfFirst { it.equals(opt.quality, ignoreCase = true) }
                if (idx == -1) 99 else idx
            }
    }

    private fun isWebPageUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("jiosaavn.com/song/") ||
            lower.contains("jiosaavn.com/album/") ||
            lower.contains("jiosaavn.com/artist/") ||
            lower.contains("saavn.com/s/")
    }

    private fun upgradeHttps(url: String): String =
        if (url.startsWith("http://")) "https://${url.removePrefix("http://")}" else url

    private fun cleanHtmlText(raw: String): String {
        if (raw.isBlank()) return ""
        val fallbackClean = raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
        return try {
            Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().trim().ifBlank { fallbackClean }
        } catch (_: Throwable) {
            fallbackClean
        }
    }

    private fun safeLogD(msg: String) {
        try { Log.d(TAG, msg) } catch (_: Throwable) { }
    }

    private fun safeLogW(msg: String) {
        try { Log.w(TAG, msg) } catch (_: Throwable) { }
    }

    private fun safeLogE(msg: String) {
        try { Log.e(TAG, msg) } catch (_: Throwable) { }
    }
}
