package com.example.data.music

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.math.max

private const val SEARCH_TAG = "HariSearchEngine"

enum class SearchFilter(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    PODCASTS("Podcasts")
}

data class SearchDiagnostics(
    val query: String = "",
    val endpointsUsed: List<String> = emptyList(),
    val rawReturnedCount: Int = 0,
    val displayedCount: Int = 0,
    val rejectedByFilterCount: Int = 0,
    val rejectedTitles: List<String> = emptyList(),
    val totalAvailable: Int = 0,
    val page: Int = 0,
    val hasMore: Boolean = false,
    val passUsed: String = "",
    val error: String? = null
)

data class RankedSearchResult(
    val tracks: List<Track>,
    val artists: List<String>,
    val albums: List<Pair<String, Track>>,
    val passUsed: String,
    val hasMore: Boolean = false,
    val totalAvailable: Int = tracks.size,
    val suggestions: List<String> = emptyList(),
    val diagnostics: SearchDiagnostics = SearchDiagnostics()
)

class SearchEngine(private val api: JioSaavnApiClient) {

    fun normalizeQuery(query: String): String = QueryNormalizer.normalizeUnicode(query)

    fun stripStopWords(query: String): String = QueryNormalizer.stripStopWords(query)

    fun stringSimilarity(str1: String, str2: String): Double {
        val a = normalizeQuery(str1)
        val b = normalizeQuery(str2)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        if (a.contains(b) || b.contains(a)) return 0.90

        val phoneticA = QueryNormalizer.phoneticCanonical(a)
        val phoneticB = QueryNormalizer.phoneticCanonical(b)
        if (phoneticA.isNotEmpty() && phoneticB.isNotEmpty()) {
            if (phoneticA == phoneticB) return 0.96
            if (phoneticA.contains(phoneticB) || phoneticB.contains(phoneticA)) return 0.86
        }

        val bigramsA = bigrams(phoneticA.ifEmpty { a })
        val bigramsB = bigrams(phoneticB.ifEmpty { b })
        if (bigramsA.isEmpty() || bigramsB.isEmpty()) return 0.0

        val countsB = bigramsB.groupingBy { it }.eachCount().toMutableMap()
        var intersection = 0
        for (bg in bigramsA) {
            val count = countsB[bg] ?: 0
            if (count > 0) {
                intersection++
                countsB[bg] = count - 1
            }
        }
        return (2.0 * intersection) / (bigramsA.size + bigramsB.size)
    }

    private fun bigrams(s: String): List<String> =
        if (s.length < 2) listOf(s) else (0 until s.length - 1).map { s.substring(it, it + 2) }

    fun tokenOverlapRatio(queryTokens: List<String>, targetText: String): Double {
        if (queryTokens.isEmpty()) return 0.0
        val targetTokens = normalizeQuery(targetText).split(" ").filter { it.isNotBlank() }
        if (targetTokens.isEmpty()) return 0.0
        val targetSet = targetTokens.toSet()
        val phoneticTargetTokens = targetTokens.map { QueryNormalizer.phoneticCanonical(it) }.toSet()

        var matched = 0.0
        for (qt in queryTokens) {
            val pQt = QueryNormalizer.phoneticCanonical(qt)
            when {
                qt in targetSet -> matched += 1.0
                pQt.length >= 2 && pQt in phoneticTargetTokens -> matched += 0.92
                targetTokens.any { it.startsWith(qt) || qt.startsWith(it) } -> matched += 0.78
                pQt.length >= 3 && phoneticTargetTokens.any { it.startsWith(pQt) || pQt.startsWith(it) } -> matched += 0.72
            }
        }
        return matched / queryTokens.size
    }

    fun calculateRelevanceScore(
        track: Track,
        rawQuery: String,
        normalizedQuery: String,
        allowRemix: Boolean = true,
        languageFilter: String = "All"
    ): Double {
        val effectiveQueryNorm = if (QueryNormalizer.containsTamilScript(rawQuery)) {
            QueryNormalizer.normalizeUnicode(QueryNormalizer.transliterateTamilToLatin(rawQuery))
        } else {
            normalizedQuery
        }
        val queryTokens = effectiveQueryNorm.split(" ").filter { it.isNotBlank() }
        val phoneticQuery = QueryNormalizer.phoneticCanonical(effectiveQueryNorm)

        val titleNorm = normalizeQuery(track.title)
        val titleCoreNorm = normalizeQuery(track.title.replace(Regex("\\s*\\([^)]*\\)"), ""))
        val titlePhonetic = QueryNormalizer.phoneticCanonical(titleCoreNorm)
        val artistNorm = normalizeQuery(track.artist)
        val albumNorm = normalizeQuery(track.album)

        var score = 0.0

        // Exact, prefix, partial, and phonetic title matching
        when {
            titleNorm == effectiveQueryNorm || titleCoreNorm == effectiveQueryNorm -> score += 120.0
            phoneticQuery.isNotEmpty() && titlePhonetic == phoneticQuery -> score += 105.0
            titleNorm.startsWith(effectiveQueryNorm) || titleCoreNorm.startsWith(effectiveQueryNorm) -> score += 75.0
            titleNorm.contains(effectiveQueryNorm) -> score += 55.0
            phoneticQuery.length >= 3 && titlePhonetic.contains(phoneticQuery) -> score += 48.0
        }

        // Exact & partial artist and album matching
        if (artistNorm == effectiveQueryNorm || artistNorm.contains(effectiveQueryNorm)) {
            score += 42.0
        }
        if (albumNorm.isNotBlank() && (albumNorm == effectiveQueryNorm || albumNorm.contains(effectiveQueryNorm))) {
            score += 36.0
        }

        score += stringSimilarity(effectiveQueryNorm, titleCoreNorm) * 42.0
        score += tokenOverlapRatio(queryTokens, track.title) * 38.0
        score += max(
            stringSimilarity(effectiveQueryNorm, artistNorm) * 32.0,
            tokenOverlapRatio(queryTokens, track.artist) * 32.0
        )
        score += tokenOverlapRatio(queryTokens, albumNorm) * 22.0

        // Gentle preference for studio versions without hiding valid remixes/reprises/film versions
        val isCleanOriginal = api.isCleanOriginalSong(track, allowRemix = false)
        if (isCleanOriginal) {
            score += 18.0
        } else if (!allowRemix) {
            score -= 32.0
        }

        // Language boost when a specific language filter is selected
        if (languageFilter != "All" && track.language.equals(languageFilter, ignoreCase = true)) {
            score += 24.0
        }

        // Popularity & stream readiness tie-breakers
        when {
            track.playCount >= 10_000_000L -> score += 18.0
            track.playCount >= 1_000_000L -> score += 12.0
            track.playCount >= 100_000L -> score += 6.0
        }
        if (track.durationSec >= 90) score += 6.0
        if (track.streamOptions.isNotEmpty()) score += 8.0
        if (track.streamOptions.any { it.quality == "320kbps" }) score += 4.0
        if (rawQuery.trim().equals(track.title.trim(), ignoreCase = true)) score += 30.0
        return score
    }

    /**
     * Live JioSaavn search suggestions powered by `/search?query=...` plus
     * Tamil transliteration hints when Tamil script is entered.
     */
    suspend fun fetchSuggestions(rawQuery: String): List<String> {
        val trimmed = rawQuery.trim()
        if (trimmed.length < 2) return emptyList()
        val suggestions = linkedSetOf<String>()

        if (QueryNormalizer.containsTamilScript(trimmed)) {
            val translit = QueryNormalizer.transliterateTamilToLatin(trimmed)
            if (translit.isNotBlank() && !translit.equals(trimmed, ignoreCase = true)) {
                suggestions.add(translit)
            }
        }

        val apiQuery = if (QueryNormalizer.containsTamilScript(trimmed)) {
            QueryNormalizer.transliterateTamilToLatin(trimmed)
        } else {
            trimmed
        }

        api.searchGlobalAll(apiQuery).getOrNull()?.suggestions?.forEach { item ->
            if (item.isNotBlank() && !item.equals(trimmed, ignoreCase = true)) {
                suggestions.add(item)
            }
        }

        return suggestions.take(8)
    }

    suspend fun executeMultiPassSearch(
        rawQuery: String,
        activeFilter: SearchFilter = SearchFilter.ALL,
        languageFilter: String = "All",
        allowRemix: Boolean = true,
        page: Int = 0,
        limit: Int = JioSaavnApiClient.MAX_SEARCH_LIMIT
    ): Result<RankedSearchResult> = coroutineScope {
        val trimmed = rawQuery.trim()
        val normalized = normalizeQuery(trimmed)
        if (normalized.isEmpty()) {
            return@coroutineScope Result.success(
                RankedSearchResult(emptyList(), emptyList(), emptyList(), "Empty")
            )
        }

        val hasTamil = QueryNormalizer.containsTamilScript(trimmed)
        val tamilTransliterated = if (hasTamil) QueryNormalizer.transliterateTamilToLatin(trimmed) else ""

        // Keep the user's exact query intact for Pass 1 (do NOT blindly append language keyword
        // on Pass 1 because appending "Tamil" or "Hindi" can prevent exact song title matches!).
        val primaryQuery = trimmed
        val endpointsUsed = mutableListOf<String>()
        val mergedById = linkedMapOf<String, Track>()
        val extraArtists = linkedSetOf<String>()
        val suggestions = linkedSetOf<String>()
        var totalAvailable = 0
        var hasMore = false
        var passUsed = if (page > 0) "Paginated Page ${page + 1}" else "Direct Match"
        var lastError: Throwable? = null

        fun mergeTracks(incoming: List<Track>) {
            for (track in incoming) {
                val existing = mergedById[track.id]
                if (existing == null) {
                    mergedById[track.id] = track
                } else {
                    mergedById[track.id] = mergeTrackDetails(existing, track)
                }
            }
        }

        if (page > 0) {
            val pageQuery = if (hasTamil && tamilTransliterated.isNotBlank()) tamilTransliterated else primaryQuery
            val pageRes = api.searchSongsPage(pageQuery, page = page, limit = limit)
            val searchPage = pageRes.getOrElse { err ->
                safeLogE("Search page=$page failed query='$trimmed': ${err.message}")
                return@coroutineScope Result.failure(err)
            }
            if (searchPage.endpointUsed.isNotBlank()) endpointsUsed.add(searchPage.endpointUsed)
            mergeTracks(searchPage.tracks)
            totalAvailable = searchPage.total
            hasMore = searchPage.hasMore
        } else {
            // Page 0: Run paginated /search/songs (limit=40) AND global /search in parallel
            // plus transliterated Tamil query if Tamil script was typed.
            val songsDeferred = async { api.searchSongsPage(primaryQuery, page = 0, limit = limit) }
            val globalDeferred = async {
                try {
                    api.searchGlobalAll(primaryQuery).getOrNull()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            val tamilDeferred = async {
                if (hasTamil && tamilTransliterated.isNotBlank()) {
                    try {
                        api.searchSongsPage(tamilTransliterated, page = 0, limit = limit).getOrNull()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                } else null
            }

            val pass1Result = songsDeferred.await()
            val pass1Page = pass1Result.getOrNull()
            if (pass1Result.isFailure) {
                lastError = pass1Result.exceptionOrNull()
            }
            if (pass1Page != null) {
                if (pass1Page.endpointUsed.isNotBlank()) endpointsUsed.add(pass1Page.endpointUsed)
                mergeTracks(pass1Page.tracks)
                totalAvailable = max(totalAvailable, pass1Page.total)
                hasMore = pass1Page.hasMore
            }

            val globalRes = globalDeferred.await()
            if (globalRes != null) {
                if (globalRes.endpointUsed.isNotBlank()) endpointsUsed.add(globalRes.endpointUsed)
                mergeTracks(globalRes.topTracks)
                mergeTracks(globalRes.songs)
                extraArtists.addAll(globalRes.artists)
                suggestions.addAll(globalRes.suggestions)
            }

            val tamilPage = tamilDeferred.await()
            if (tamilPage != null) {
                if (tamilPage.endpointUsed.isNotBlank()) endpointsUsed.add(tamilPage.endpointUsed)
                mergeTracks(tamilPage.tracks)
                totalAvailable = max(totalAvailable, tamilPage.total)
                if (tamilPage.hasMore) hasMore = true
                if (tamilPage.tracks.isNotEmpty()) {
                    passUsed = "Tamil Transliteration + Direct"
                }
            }

            // If user selected a specific language chip and results are sparse for that language,
            // also run a language-scoped pass so regional tracks aren't drowned out.
            if (languageFilter != "All") {
                val langMatches = mergedById.values.count { it.language.equals(languageFilter, ignoreCase = true) }
                if (langMatches < 5 && !normalized.contains(languageFilter.lowercase())) {
                    val langQuery = "$trimmed $languageFilter"
                    val langPage = api.searchSongsPage(langQuery, page = 0, limit = 25).getOrNull()
                    if (langPage != null && langPage.tracks.isNotEmpty()) {
                        if (langPage.endpointUsed.isNotBlank()) endpointsUsed.add(langPage.endpointUsed)
                        mergeTracks(langPage.tracks)
                        totalAvailable = max(totalAvailable, langPage.total)
                        passUsed = "Language-Enhanced ($languageFilter)"
                    }
                }
            }

            // Album enrichment: if searching albums or exact movie/album title with sparse song results,
            // pull songs directly from the top matching album via /albums?id=...
            if (globalRes != null && globalRes.albums.isNotEmpty() &&
                (activeFilter == SearchFilter.ALBUMS || mergedById.size < 8)
            ) {
                val topAlbum = globalRes.albums.first()
                val albumTracks = api.fetchAlbumSongs(topAlbum.id).getOrNull().orEmpty()
                if (albumTracks.isNotEmpty()) {
                    endpointsUsed.add("/albums?id=${topAlbum.id}")
                    mergeTracks(albumTracks)
                    if (passUsed == "Direct Match") passUsed = "Songs + Album Match"
                }
            }

            // Multi-pass fallback chain if results are empty, sparse, or missing a close match
            val hasCloseMatch = mergedById.values.any { track ->
                val targetTitle = normalizeQuery(track.title)
                val targetArtist = normalizeQuery(track.artist)
                val targetAlbum = normalizeQuery(track.album)
                val cmp = if (hasTamil && tamilTransliterated.isNotBlank()) normalizeQuery(tamilTransliterated) else normalized
                targetTitle.contains(cmp) ||
                    targetArtist.contains(cmp) ||
                    targetAlbum.contains(cmp) ||
                    stringSimilarity(cmp, targetTitle) >= 0.72
            }

            if (mergedById.size < 6 || !hasCloseMatch) {
                val fallbacks = QueryNormalizer.generateFallbackQueries(trimmed).take(6)
                for (fallbackQuery in fallbacks) {
                    val fbRes = api.searchSongsPage(fallbackQuery, page = 0, limit = 30)
                    val fbPage = fbRes.getOrNull()
                    if (fbPage != null && fbPage.tracks.isNotEmpty()) {
                        if (fbPage.endpointUsed.isNotBlank()) endpointsUsed.add(fbPage.endpointUsed)
                        val before = mergedById.size
                        mergeTracks(fbPage.tracks)
                        totalAvailable = max(totalAvailable, fbPage.total)
                        if (fbPage.hasMore) hasMore = true
                        if (mergedById.size > before) {
                            passUsed = if (before == 0) "Fallback Match ($fallbackQuery)" else "Smart Multi-Pass"
                        }
                        // Stop once we have a healthy pool of results
                        if (mergedById.size >= 15) break
                    }
                }
            }

            // If every single network attempt failed with an exception and we have 0 tracks, surface the error
            if (mergedById.isEmpty() && lastError != null) {
                return@coroutineScope Result.failure(lastError)
            }
        }

        val allRawCandidates = mergedById.values.toList()
        val rawCount = allRawCandidates.size

        // Language filtering: keep matching language when present; never wipe out all valid tracks if tags differ
        val afterLanguage = if (languageFilter != "All") {
            val strict = allRawCandidates.filter { it.language.equals(languageFilter, ignoreCase = true) }
            if (strict.isNotEmpty()) strict else allRawCandidates
        } else {
            allRawCandidates
        }

        // Remix/derivative filtering: ONLY when allowRemix == false ("Originals Only"),
        // and NEVER reject an exact/near-exact title match!
        val queryRequestsVariant = listOf(
            "remix", "lofi", "lo-fi", "slowed", "reverb", "cover",
            "unplugged", "karaoke", "instrumental", "bgm", "mashup", "reprise"
        ).any { it in normalized }
        val effectiveAllowRemix = allowRemix || queryRequestsVariant

        val rejectedTitles = mutableListOf<String>()
        val filteredCandidates = if (!effectiveAllowRemix) {
            val kept = mutableListOf<Track>()
            val queryForExact = if (hasTamil && tamilTransliterated.isNotBlank()) tamilTransliterated else trimmed
            for (track in afterLanguage) {
                val isExactOrStrongMatch = stringSimilarity(queryForExact, track.title) >= 0.85
                if (isExactOrStrongMatch || api.isCleanOriginalSong(track, allowRemix = false)) {
                    kept.add(track)
                } else {
                    rejectedTitles.add("${track.title} (${track.id})")
                }
            }
            if (kept.isNotEmpty()) kept else afterLanguage
        } else {
            afterLanguage
        }

        // Deduplicate strictly by song ID (never collapse distinct JioSaavn tracks)
        val uniqueById = filteredCandidates.distinctBy { it.id }

        val ranked = uniqueById.sortedByDescending {
            calculateRelevanceScore(it, trimmed, normalized, effectiveAllowRemix, languageFilter)
        }

        val artists = (extraArtists + ranked.flatMap { it.artist.split(",") })
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }
            .distinctBy { it.lowercase() }
            .take(14)

        val albums = ranked
            .filter { it.album.isNotBlank() }
            .distinctBy { it.album.lowercase() }
            .map { it.album to it }
            .take(14)

        val effectiveTokens = (if (hasTamil && tamilTransliterated.isNotBlank()) {
            normalizeQuery(tamilTransliterated)
        } else {
            normalized
        }).split(" ").filter { it.isNotBlank() }

        val finalTracks = when (activeFilter) {
            SearchFilter.ARTISTS -> ranked.sortedByDescending {
                tokenOverlapRatio(effectiveTokens, it.artist) * 100.0 +
                    calculateRelevanceScore(it, trimmed, normalized, effectiveAllowRemix, languageFilter) * 0.25
            }
            SearchFilter.ALBUMS -> ranked.sortedByDescending {
                tokenOverlapRatio(effectiveTokens, it.album) * 100.0 +
                    calculateRelevanceScore(it, trimmed, normalized, effectiveAllowRemix, languageFilter) * 0.25
            }
            else -> ranked
        }

        val diagnostics = SearchDiagnostics(
            query = trimmed,
            endpointsUsed = endpointsUsed.distinct(),
            rawReturnedCount = rawCount,
            displayedCount = finalTracks.size,
            rejectedByFilterCount = rejectedTitles.size,
            rejectedTitles = rejectedTitles.take(10),
            totalAvailable = max(totalAvailable, finalTracks.size),
            page = page,
            hasMore = hasMore,
            passUsed = passUsed
        )

        safeLogD(
            "JioSaavnSearchDiagnostics query='${diagnostics.query}' page=$page " +
                "endpoints=${diagnostics.endpointsUsed} rawReturned=${diagnostics.rawReturnedCount} " +
                "displayed=${diagnostics.displayedCount} rejectedByFilter=${diagnostics.rejectedByFilterCount} " +
                "hasMore=${diagnostics.hasMore} pass='${diagnostics.passUsed}'" +
                if (rejectedTitles.isNotEmpty()) " rejectedSample=${rejectedTitles.take(5)}" else ""
        )

        Result.success(
            RankedSearchResult(
                tracks = finalTracks,
                artists = artists,
                albums = albums,
                passUsed = passUsed,
                hasMore = hasMore,
                totalAvailable = diagnostics.totalAvailable,
                suggestions = suggestions.toList(),
                diagnostics = diagnostics
            )
        )
    }

    /**
     * Merges duplicate Track entries sharing the exact same JioSaavn song ID (for example,
     * when `/search` returns a lightweight track without `downloadUrl` and `/search/songs`
     * returns the full track with streams and duration).
     */
    private fun mergeTrackDetails(existing: Track, incoming: Track): Track {
        val streams = if (existing.streamOptions.isNotEmpty()) existing.streamOptions else incoming.streamOptions
        val artwork = existing.artworkUrl.ifBlank { incoming.artworkUrl }
        val variants = if (existing.artworkVariants.isNotEmpty()) existing.artworkVariants else incoming.artworkVariants
        val artist = if (existing.artist.isNotBlank() && existing.artist != "Unknown Artist") existing.artist else incoming.artist
        val album = existing.album.ifBlank { incoming.album }
        val duration = if (existing.durationSec > 0) existing.durationSec else incoming.durationSec
        val language = existing.language.ifBlank { incoming.language }
        val year = existing.year.ifBlank { incoming.year }
        val playCount = max(existing.playCount, incoming.playCount)
        return existing.copy(
            artist = artist,
            album = album,
            artworkUrl = artwork,
            artworkVariants = variants,
            durationSec = duration,
            language = language,
            year = year,
            streamOptions = streams,
            playCount = playCount,
            hasLyrics = existing.hasLyrics || incoming.hasLyrics,
            externalUrl = existing.externalUrl.ifBlank { incoming.externalUrl }
        )
    }

    private fun safeLogD(msg: String) {
        try { Log.d(SEARCH_TAG, msg) } catch (_: Throwable) { }
    }

    private fun safeLogE(msg: String) {
        try { Log.e(SEARCH_TAG, msg) } catch (_: Throwable) { }
    }
}
