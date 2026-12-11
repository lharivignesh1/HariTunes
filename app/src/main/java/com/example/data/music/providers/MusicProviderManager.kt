package com.example.data.music.providers

import android.content.Context
import com.example.data.music.JioSaavnApiClient
import com.example.data.music.MusicBrainzMetadata
import com.example.data.music.MusicSource
import com.example.data.music.PlaybackType
import com.example.data.music.ProviderStatus
import com.example.data.music.SearchEngine
import com.example.data.music.SearchFilter
import com.example.data.music.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.abs

data class UnifiedSearchResult(
    val tracks: List<Track> = emptyList(),
    val artists: List<String> = emptyList(),
    val albums: List<Pair<String, Track>> = emptyList(),
    val passUsed: String = "",
    val hasMore: Boolean = false,
    val suggestions: List<String> = emptyList(),
    val providerNotices: List<String> = emptyList(),
    val providerErrors: Map<String, String> = emptyMap()
)

/**
 * Central orchestrator for all music, metadata, and lyrics providers in HARI TUNES:
 *
 * MusicProviderManager
 *  |-- JioSaavnApiClient (existing primary regional catalog)
 *  |-- AudiusProvider
 *  |-- JamendoProvider
 *  |-- SpotifyProvider (+ SpotifyAuthManager)
 *  |-- YouTubeProvider
 *  |-- InternetArchiveProvider
 *  |-- MusicBrainzProvider (metadata enrichment)
 *  |-- LrclibProvider (synchronized lyrics)
 */
class MusicProviderManager(
    val jioSaavnApi: JioSaavnApiClient? = null,
    val jioSaavnSearchEngine: SearchEngine? = null,
    val audiusProvider: AudiusProvider,
    val jamendoProvider: JamendoProvider,
    val spotifyProvider: SpotifyProvider,
    val youTubeProvider: YouTubeProvider,
    val internetArchiveProvider: InternetArchiveProvider,
    val musicBrainzProvider: MusicBrainzProvider,
    val lrclibProvider: LrclibProvider
) {
    val spotifyAuthManager: SpotifyAuthManager get() = spotifyProvider.authManager

    companion object {
        private val VERSION_MARKERS = listOf(
            "remix", "live", "acoustic", "unplugged", "instrumental",
            "karaoke", "lofi", "lo-fi", "slowed", "reverb", "cover",
            "sped up", "radio edit", "extended", "club mix", "demo", "bgm", "ost"
        )

        fun create(
            context: Context,
            jioSaavnApi: JioSaavnApiClient,
            searchEngine: SearchEngine
        ): MusicProviderManager {
            val sharedHttp = OkHttpProviderClient()
            val spotifyAuth = SpotifyAuthManager(context = context, http = sharedHttp)
            return MusicProviderManager(
                jioSaavnApi = jioSaavnApi,
                jioSaavnSearchEngine = searchEngine,
                audiusProvider = AudiusProvider(http = sharedHttp),
                jamendoProvider = JamendoProvider(http = sharedHttp),
                spotifyProvider = SpotifyProvider(authManager = spotifyAuth, http = sharedHttp),
                youTubeProvider = YouTubeProvider(http = sharedHttp),
                internetArchiveProvider = InternetArchiveProvider(http = sharedHttp),
                musicBrainzProvider = MusicBrainzProvider(http = sharedHttp),
                lrclibProvider = LrclibProvider(http = sharedHttp)
            )
        }

        /**
         * Identifies and removes near-duplicate tracks across providers using normalized
         * title, primary artist, and duration (±4s), while strictly preserving distinct
         * song versions (remix, live, acoustic, instrumental, etc.).
         * When duplicates exist, prefers directly streamable tracks over external-only entries.
         */
        fun deduplicateTracks(tracks: List<Track>): List<Track> {
            if (tracks.size <= 1) return tracks
            val kept = mutableListOf<Track>()

            for (candidate in tracks) {
                val candTitle = normalizeCoreText(candidate.title)
                val candArtist = normalizePrimaryArtist(candidate.artist)
                val candVersion = extractVersionFingerprint(candidate.title)

                val existingIndex = kept.indexOfFirst { existing ->
                    if (existing.id == candidate.id) return@indexOfFirst true

                    // Never collapse two distinct song IDs returned by JioSaavn itself
                    if (existing.sourceProvider.equals("JioSaavn", ignoreCase = true) &&
                        candidate.sourceProvider.equals("JioSaavn", ignoreCase = true)
                    ) {
                        return@indexOfFirst false
                    }

                    val existTitle = normalizeCoreText(existing.title)
                    val existArtist = normalizePrimaryArtist(existing.artist)
                    val existVersion = extractVersionFingerprint(existing.title)

                    if (candTitle != existTitle) return@indexOfFirst false
                    if (candVersion != existVersion) return@indexOfFirst false

                    val artistMatches = candArtist == existArtist ||
                        (candArtist.length >= 4 && existArtist.contains(candArtist)) ||
                        (existArtist.length >= 4 && candArtist.contains(existArtist))
                    if (!artistMatches) return@indexOfFirst false

                    // Duration check: if both tracks report duration > 0, require within ±4 seconds
                    if (candidate.durationSec > 0 && existing.durationSec > 0) {
                        abs(candidate.durationSec - existing.durationSec) <= 4
                    } else {
                        true
                    }
                }

                if (existingIndex < 0) {
                    kept.add(candidate)
                } else {
                    val existing = kept[existingIndex]
                    if (playbackPreferenceScore(candidate) > playbackPreferenceScore(existing)) {
                        kept[existingIndex] = candidate
                    }
                }
            }
            return kept
        }

        private fun playbackPreferenceScore(track: Track): Int {
            var score = when (track.playbackType) {
                PlaybackType.DIRECT_STREAM -> 100
                PlaybackType.EMBEDDED_PLAYER -> 60
                PlaybackType.EXTERNAL_PLAYBACK -> 30
                PlaybackType.UNAVAILABLE -> 0
            }
            if (track.artworkUrl.startsWith("https://")) score += 10
            if (track.durationSec > 0) score += 5
            if (track.license != null) score += 2
            return score
        }

        internal fun extractVersionFingerprint(rawTitle: String): String {
            val lower = rawTitle.lowercase()
            return VERSION_MARKERS.filter { marker ->
                Regex("\\b${Regex.escape(marker)}\\b").containsMatchIn(lower)
            }.sorted().joinToString("|")
        }

        internal fun normalizeCoreText(raw: String): String =
            raw.lowercase()
                .replace(Regex("\\s*\\(from\\s+\"[^\"]+\"\\)"), "")
                .replace(Regex("\\s*\\([^)]*\\)"), "")
                .replace(Regex("\\s*\\[[^\\]]*\\]"), "")
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

        internal fun normalizePrimaryArtist(raw: String): String =
            raw.lowercase()
                .split(",", "&", "feat.", "ft.", "featuring", " x ")
                .firstOrNull()
                .orEmpty()
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
    }

    fun getAllProviderStatuses(): List<ProviderStatus> = buildList {
        if (jioSaavnApi != null) {
            val health = jioSaavnApi.healthStatus.value
            add(
                ProviderStatus(
                    id = "jiosaavn",
                    name = "JioSaavn",
                    category = "Regional & Bollywood Streaming",
                    configured = true,
                    requiresCredentials = false,
                    playbackCapability = "Direct Stream (Up to 320kbps)",
                    statusDetail = if (health.primaryHealthy || health.fallbackHealthy) {
                        "Active (${health.activeEndpoint} endpoint)"
                    } else {
                        "Degraded — check network connection"
                    }
                )
            )
        }
        add(audiusProvider.getStatus())
        add(jamendoProvider.getStatus())
        add(spotifyProvider.getStatus())
        add(youTubeProvider.getStatus())
        add(internetArchiveProvider.getStatus())
        add(musicBrainzProvider.getStatus())
        add(lrclibProvider.getStatus())
    }

    suspend fun searchGlobal(
        query: String,
        source: MusicSource = MusicSource.ALL,
        activeFilter: SearchFilter = SearchFilter.ALL,
        languageFilter: String = "All",
        allowRemix: Boolean = false,
        limitPerProvider: Int = 12,
        page: Int = 0
    ): UnifiedSearchResult = coroutineScope {
        val clean = query.trim()
        if (clean.isBlank()) return@coroutineScope UnifiedSearchResult()

        // Single-source targeted search
        if (source != MusicSource.ALL) {
            return@coroutineScope when (source) {
                MusicSource.JIOSAAVN -> searchJioSaavnOnly(clean, activeFilter, languageFilter, allowRemix, page)
                MusicSource.AUDIUS -> wrapSingleProvider(audiusProvider.searchTracks(clean, limitPerProvider, page))
                MusicSource.JAMENDO -> wrapSingleProvider(jamendoProvider.searchTracks(clean, limitPerProvider, page))
                MusicSource.SPOTIFY -> wrapSingleProvider(spotifyProvider.searchTracks(clean, limitPerProvider, page))
                MusicSource.YOUTUBE -> wrapSingleProvider(youTubeProvider.searchTracks(clean, limitPerProvider, page))
                MusicSource.INTERNET_ARCHIVE -> wrapSingleProvider(internetArchiveProvider.searchTracks(clean, limitPerProvider.coerceAtMost(8), page))
                MusicSource.ALL -> UnifiedSearchResult()
            }
        }

        // Global multi-source search in parallel with full per-provider error isolation & pagination
        val jioDeferred = async {
            if (jioSaavnSearchEngine == null) null
            else try {
                jioSaavnSearchEngine.executeMultiPassSearch(
                    rawQuery = clean,
                    activeFilter = activeFilter,
                    languageFilter = languageFilter,
                    allowRemix = allowRemix,
                    page = page,
                    limit = JioSaavnApiClient.MAX_SEARCH_LIMIT
                ).getOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

        val audiusDeferred = async { safeProviderSearch(audiusProvider, clean, limitPerProvider, page) }
        val jamendoDeferred = async {
            if (jamendoProvider.isConfigured) safeProviderSearch(jamendoProvider, clean, limitPerProvider, page)
            else null
        }
        val spotifyDeferred = async {
            if (spotifyProvider.isConfigured && spotifyAuthManager.isAuthenticated.value) {
                safeProviderSearch(spotifyProvider, clean, limitPerProvider, page)
            } else {
                null
            }
        }
        val youtubeDeferred = async {
            if (youTubeProvider.isConfigured) safeProviderSearch(youTubeProvider, clean, limitPerProvider.coerceAtMost(8), page)
            else null
        }
        val archiveDeferred = async {
            safeProviderSearch(internetArchiveProvider, clean, limitPerProvider.coerceAtMost(5), page)
        }

        val jioResult = jioDeferred.await()
        val providerResults = listOfNotNull(
            audiusDeferred.await(),
            jamendoDeferred.await(),
            spotifyDeferred.await(),
            youtubeDeferred.await(),
            archiveDeferred.await()
        )

        val notices = mutableListOf<String>()
        val errors = mutableMapOf<String, String>()
        var hasMore = jioResult?.hasMore == true

        providerResults.forEach { res ->
            if (!res.notice.isNullOrBlank()) notices.add("${res.providerName}: ${res.notice}")
            if (!res.error.isNullOrBlank()) errors[res.providerName] = res.error
            if (res.hasMore) hasMore = true
        }

        // Interleave top tracks across providers so Audius / Jamendo / YouTube / Archive / Spotify
        // surface alongside JioSaavn while preserving JioSaavn relevance at the top.
        val buckets = buildList<List<Track>> {
            jioResult?.tracks?.takeIf { it.isNotEmpty() }?.let { add(it) }
            providerResults.forEach { res ->
                if (res.tracks.isNotEmpty()) add(res.tracks)
            }
        }
        val merged = interleaveBuckets(buckets)
        val deduplicated = deduplicateTracks(merged)

        val artists = (jioResult?.artists.orEmpty() + deduplicated.map { it.artist })
            .flatMap { it.split(",") }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(14)

        val albums = (jioResult?.albums.orEmpty() + deduplicated
            .filter { it.album.isNotBlank() }
            .distinctBy { it.album.lowercase() }
            .map { it.album to it })
            .distinctBy { it.first.lowercase() }
            .take(12)

        val activeSourceNames = buildList {
            if (jioResult != null && jioResult.tracks.isNotEmpty()) add("JioSaavn")
            providerResults.filter { it.tracks.isNotEmpty() }.forEach { add(it.providerName) }
        }

        UnifiedSearchResult(
            tracks = deduplicated,
            artists = artists,
            albums = albums,
            passUsed = if (activeSourceNames.isNotEmpty()) {
                "Multi-Source (${activeSourceNames.joinToString(", ")})"
            } else {
                jioResult?.passUsed ?: "Global Search"
            },
            hasMore = hasMore,
            suggestions = jioResult?.suggestions.orEmpty(),
            providerNotices = notices,
            providerErrors = errors
        )
    }

    suspend fun resolveTrackDetails(track: Track): Track? {
        return when {
            track.id.startsWith("audius_") -> audiusProvider.getTrackDetails(track.id)
            track.id.startsWith("jamendo_") -> jamendoProvider.getTrackDetails(track.id)
            track.id.startsWith("spotify_") -> spotifyProvider.getTrackDetails(track.id)
            track.id.startsWith("youtube_") -> youTubeProvider.getTrackDetails(track.id)
            track.id.startsWith("archive_") -> internetArchiveProvider.getTrackDetails(track.id)
            !track.isLocal -> jioSaavnApi?.fetchSongDetails(track.id)?.getOrNull()
            else -> track
        }
    }

    suspend fun enrichTrackMetadata(track: Track): MusicBrainzMetadata? =
        musicBrainzProvider.enrichTrack(track)

    private suspend fun searchJioSaavnOnly(
        query: String,
        activeFilter: SearchFilter,
        languageFilter: String,
        allowRemix: Boolean,
        page: Int = 0
    ): UnifiedSearchResult {
        val engine = jioSaavnSearchEngine
            ?: return UnifiedSearchResult(providerErrors = mapOf("JioSaavn" to "JioSaavn engine unavailable"))
        val res = engine.executeMultiPassSearch(
            rawQuery = query,
            activeFilter = activeFilter,
            languageFilter = languageFilter,
            allowRemix = allowRemix,
            page = page,
            limit = JioSaavnApiClient.MAX_SEARCH_LIMIT
        )
        return res.fold(
            onSuccess = { ranked ->
                UnifiedSearchResult(
                    tracks = ranked.tracks.distinctBy { it.id },
                    artists = ranked.artists,
                    albums = ranked.albums,
                    passUsed = "JioSaavn • ${ranked.passUsed}",
                    hasMore = ranked.hasMore,
                    suggestions = ranked.suggestions
                )
            },
            onFailure = { err ->
                UnifiedSearchResult(
                    providerErrors = mapOf("JioSaavn" to (err.localizedMessage ?: "JioSaavn search failed"))
                )
            }
        )
    }

    private fun wrapSingleProvider(result: ProviderSearchResult): UnifiedSearchResult {
        val deduped = deduplicateTracks(result.tracks)
        return UnifiedSearchResult(
            tracks = deduped,
            artists = deduped.map { it.artist }.distinct().take(12),
            albums = deduped.filter { it.album.isNotBlank() }.distinctBy { it.album.lowercase() }.map { it.album to it }.take(10),
            passUsed = result.providerName,
            hasMore = result.hasMore,
            providerNotices = listOfNotNull(result.notice),
            providerErrors = if (!result.error.isNullOrBlank()) mapOf(result.providerName to result.error) else emptyMap()
        )
    }

    private suspend fun safeProviderSearch(
        provider: MusicSourceProvider,
        query: String,
        limit: Int,
        page: Int
    ): ProviderSearchResult {
        return try {
            provider.searchTracks(query, limit, page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProviderSearchResult(
                providerId = provider.providerId,
                providerName = provider.displayName,
                error = e.message ?: "Provider request failed"
            )
        }
    }

    private fun interleaveBuckets(buckets: List<List<Track>>): List<Track> {
        if (buckets.isEmpty()) return emptyList()
        if (buckets.size == 1) return buckets.first()
        val result = mutableListOf<Track>()
        // Keep top 4 from first bucket (usually JioSaavn / Audius) for strong top relevance, then round-robin
        val first = buckets.first()
        val leadCount = minOf(4, first.size)
        for (i in 0 until leadCount) result.add(first[i])

        val iterators = buckets.mapIndexed { idx, list ->
            val start = if (idx == 0) leadCount else 0
            list.drop(start).iterator()
        }
        var progressed = true
        while (progressed) {
            progressed = false
            for (it in iterators) {
                if (it.hasNext()) {
                    result.add(it.next())
                    progressed = true
                }
            }
        }
        return result
    }
}
