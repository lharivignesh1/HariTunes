package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiDjResponse
import com.example.ai.HariAiDjService
import com.example.data.firebase.CloudLibraryRepository
import com.example.data.firebase.FollowedArtistDoc
import com.example.data.firebase.LikedSongDoc
import com.example.data.firebase.PlaybackHistoryDoc
import com.example.data.firebase.PlaylistTrackDoc
import com.example.data.firebase.UserPlaylistDoc
import com.example.data.firebase.UserProfileDoc
import com.example.data.local.HariThemeMode
import com.example.data.local.LocalMusicRepository
import com.example.data.local.PlayerSettingsState
import com.example.data.local.PreferencesRepository
import com.example.data.music.ApiHealthStatus
import com.example.data.music.CuratedArtist
import com.example.data.music.ExploreCategory
import com.example.data.music.HariCatalog
import com.example.data.music.JioSaavnApiClient
import com.example.data.music.LyricsResult
import com.example.data.music.MusicBrainzMetadata
import com.example.data.music.MusicSource
import com.example.data.music.PlaybackType
import com.example.data.music.PodcastEpisode
import com.example.data.music.PodcastRssService
import com.example.data.music.PodcastShow
import com.example.data.music.ProviderStatus
import com.example.data.music.SearchEngine
import com.example.data.music.SearchFilter
import com.example.data.music.SyncedLyricsService
import com.example.data.music.Track
import com.example.data.music.providers.MusicProviderManager
import com.example.data.music.providers.ProviderApiConfig
import com.example.data.music.providers.SpotifyAuthManager
import com.example.player.HariAudioEngine
import com.example.player.PlaybackPositionState
import com.example.player.PlaybackUiState
import com.example.player.SleepTimerAction
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val VM_TAG = "HariTunesVM"

data class HomeUiState(
    val isLoading: Boolean = true,
    val selectedLanguage: String = "Tamil",
    val featuredBanner: Track? = null,
    val trendingSongs: List<Track> = emptyList(),
    val newReleases: List<Track> = emptyList(),
    val topCharts: List<Track> = emptyList(),
    val madeForYou: List<Track> = emptyList(),
    val dailyMix: List<Track> = emptyList(),
    val regionalTracks: List<Track> = emptyList(),
    val artistSpotlightTracks: List<Track> = emptyList(),
    val errorMessage: String? = null
)

data class SearchUiState(
    val query: String = "",
    val selectedSource: MusicSource = MusicSource.ALL,
    val activeFilter: SearchFilter = SearchFilter.ALL,
    val languageFilter: String = "All",
    val allowRemix: Boolean = true,
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val page: Int = 0,
    val hasMore: Boolean = false,
    val suggestions: List<String> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val artists: List<String> = emptyList(),
    val albums: List<Pair<String, Track>> = emptyList(),
    val podcasts: List<PodcastShow> = emptyList(),
    val passUsed: String = "",
    val providerNotices: List<String> = emptyList(),
    val providerErrors: Map<String, String> = emptyMap(),
    val errorMessage: String? = null
)

data class AiDjUiState(
    val isLoading: Boolean = false,
    val statusText: String = "",
    val lastPrompt: String = "",
    val history: List<Pair<String, AiDjResponse>> = emptyList(),
    val errorMessage: String? = null
)

data class ExploreUiState(
    val selectedCategory: ExploreCategory = HariCatalog.exploreCategories.first(),
    val categoryTracks: List<Track> = emptyList(),
    val isLoadingCategory: Boolean = false,
    val podcastShows: List<PodcastShow> = emptyList(),
    val isLoadingPodcasts: Boolean = false,
    val podcastQuery: String = "music",
    val errorMessage: String? = null
)

data class ArtistDetailState(
    val artistName: String = "",
    val subtitle: String = "",
    val tracks: List<Track> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

data class PodcastDetailState(
    val show: PodcastShow? = null,
    val episodes: List<PodcastEpisode> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

data class ListeningInsights(
    val totalListeningMinutes: Int = 0,
    val totalPlays: Int = 0,
    val topTracks: List<Pair<Track, Int>> = emptyList(),
    val topArtists: List<Pair<String, Int>> = emptyList(),
    val languageDistribution: List<Pair<String, Float>> = emptyList(),
    val streakDays: Int = 1,
    val topVibeLabel: String = "Eclectic Explorer"
)

class HariTunesViewModel(
    appContext: Context,
    val userId: String,
    private val cloudRepo: CloudLibraryRepository,
    private val prefsRepo: PreferencesRepository,
    private val localRepo: LocalMusicRepository
) : ViewModel() {

    val musicApi = JioSaavnApiClient(appContext)
    private val searchEngine = SearchEngine(musicApi)
    val providerManager = MusicProviderManager.create(appContext, musicApi, searchEngine)
    private val podcastService = PodcastRssService()
    private val aiDjService = HariAiDjService(musicApi)
    private val syncedLyricsService = SyncedLyricsService(musicApi, providerManager.lrclibProvider)

    val audioEngine = HariAudioEngine(
        context = appContext,
        musicApi = musicApi,
        onTrackPlayed = { track, listenedSec ->
            viewModelScope.launch {
                cloudRepo.recordPlayback(track, listenedSec)
            }
        },
        resolveProviderTrack = { track ->
            providerManager.resolveTrackDetails(track)
        }
    )

    val playbackState: StateFlow<PlaybackUiState> = audioEngine.state
    val playbackPosition: StateFlow<PlaybackPositionState> = audioEngine.playbackPosition
    val apiHealth: StateFlow<ApiHealthStatus> = musicApi.healthStatus
    val spotifyAuthenticated: StateFlow<Boolean> = providerManager.spotifyAuthManager.isAuthenticated

    val settings: StateFlow<PlayerSettingsState> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PlayerSettingsState())

    val localTracks: StateFlow<List<Track>> = localRepo.localTracksFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _cloudError = MutableStateFlow<String?>(null)
    val cloudError: StateFlow<String?> = _cloudError.asStateFlow()

    val userProfile: StateFlow<UserProfileDoc?> = cloudRepo.observeUserProfile()
        .catch { err -> handleFlowError(err, "profile"); emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val likedSongs: StateFlow<List<LikedSongDoc>> = cloudRepo.observeLikedSongs()
        .catch { err -> handleFlowError(err, "liked songs"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val playlists: StateFlow<List<UserPlaylistDoc>> = cloudRepo.observePlaylists()
        .catch { err -> handleFlowError(err, "playlists"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val history: StateFlow<List<PlaybackHistoryDoc>> = cloudRepo.observeHistory()
        .catch { err -> handleFlowError(err, "history"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val followedArtists: StateFlow<List<FollowedArtistDoc>> = cloudRepo.observeFollowedArtists()
        .catch { err -> handleFlowError(err, "followed artists"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _aiDjState = MutableStateFlow(AiDjUiState())
    val aiDjState: StateFlow<AiDjUiState> = _aiDjState.asStateFlow()

    private val _exploreState = MutableStateFlow(ExploreUiState())
    val exploreState: StateFlow<ExploreUiState> = _exploreState.asStateFlow()

    private val _artistDetail = MutableStateFlow(ArtistDetailState())
    val artistDetail: StateFlow<ArtistDetailState> = _artistDetail.asStateFlow()

    private val _podcastDetail = MutableStateFlow(PodcastDetailState())
    val podcastDetail: StateFlow<PodcastDetailState> = _podcastDetail.asStateFlow()

    private val _lyricsState = MutableStateFlow<LyricsResult?>(null)
    val lyricsState: StateFlow<LyricsResult?> = _lyricsState.asStateFlow()

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics: StateFlow<Boolean> = _isLoadingLyrics.asStateFlow()

    private val _activePlaylistTracks = MutableStateFlow<List<PlaylistTrackDoc>>(emptyList())
    val activePlaylistTracks: StateFlow<List<PlaylistTrackDoc>> = _activePlaylistTracks.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _providerStatuses = MutableStateFlow(providerManager.getAllProviderStatuses())
    val providerStatuses: StateFlow<List<ProviderStatus>> = _providerStatuses.asStateFlow()

    private val _activeEmbeddedTrack = MutableStateFlow<Track?>(null)
    val activeEmbeddedTrack: StateFlow<Track?> = _activeEmbeddedTrack.asStateFlow()

    private val _trackEnrichment = MutableStateFlow<Pair<String, MusicBrainzMetadata>?>(null)
    val trackEnrichment: StateFlow<Pair<String, MusicBrainzMetadata>?> = _trackEnrichment.asStateFlow()

    private val _isEnrichingMetadata = MutableStateFlow(false)
    val isEnrichingMetadata: StateFlow<Boolean> = _isEnrichingMetadata.asStateFlow()

    private var homeLoadJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var playlistTracksJob: Job? = null
    private var lyricsFetchJob: Job? = null
    private var aiDjJob: Job? = null
    private var enrichJob: Job? = null

    init {
        viewModelScope.launch {
            // Allow MainActivity's initial SurfaceSyncGroup frame to commit before I/O & network startup
            delay(180L)
            withContext(Dispatchers.IO) {
                musicApi.startNetworkMonitoring()
                providerManager.spotifyAuthManager.hydrateSessionState()
            }
            val savedLang = prefsRepo.settingsFlow.first().preferredLanguage.ifBlank { "Tamil" }
            initializeUserAndSync()
            loadHomeDiscovery(savedLang)
            loadExploreCategory(HariCatalog.exploreCategories.first())
            loadPodcasts("music")
            checkPendingSpotifyCallback()
            refreshProviderStatuses()
        }
    }

    private fun handleFlowError(error: Throwable, label: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.e(VM_TAG, "Cloud stream error ($label): ${root.message}", root)
        _cloudError.value = "Cloud sync ($label): ${root.message ?: "unavailable"}"
    }

    private fun initializeUserAndSync() {
        viewModelScope.launch {
            val currentSettings = prefsRepo.settingsFlow.first()
            audioEngine.setPreferredQuality(currentSettings.preferredQuality)
            audioEngine.setAutoplay(currentSettings.autoplayEnabled)
            audioEngine.setCrossfadeSeconds(currentSettings.crossfadeSeconds)
            audioEngine.setPlaybackSpeed(currentSettings.playbackSpeed)
            audioEngine.applyEqualizerPreset(currentSettings.equalizerPreset)

            val firebaseUser = Firebase.auth.currentUser
            if (firebaseUser != null) {
                cloudRepo.ensureUserProfile(
                    displayName = firebaseUser.displayName ?: "Hari Listener",
                    photoUrl = firebaseUser.photoUrl?.toString(),
                    themeMode = currentSettings.themeMode.name,
                    audioQuality = currentSettings.preferredQuality,
                    preferredLanguage = currentSettings.preferredLanguage
                )
            }
        }
    }

    private fun prioritizeTracksForLanguage(tracks: List<Track>, language: String): List<Track> {
        if (tracks.isEmpty()) return tracks
        val target = language.trim().lowercase()
        val matching = tracks.filter { it.language.trim().lowercase() == target }
        if (matching.size >= 5) return matching
        val rest = tracks.filterNot { it.language.trim().lowercase() == target }
        return (matching + rest).distinctBy { it.id }
    }

    fun loadHomeDiscovery(language: String) {
        val cleanLang = language.trim().ifBlank { "Tamil" }
        val config = HariCatalog.homeConfigForLanguage(cleanLang)
        homeLoadJob?.cancel()
        homeLoadJob = viewModelScope.launch {
            val isSwitchingLanguage = !_homeState.value.selectedLanguage.equals(cleanLang, ignoreCase = true)
            _homeState.update { current ->
                if (isSwitchingLanguage) {
                    HomeUiState(
                        isLoading = true,
                        selectedLanguage = cleanLang,
                        errorMessage = null
                    )
                } else {
                    current.copy(isLoading = true, selectedLanguage = cleanLang, errorMessage = null)
                }
            }
            try {
                val trendingDeferred = async { musicApi.fetchCategorySongs(config.trendingQuery, 16) }
                val newRelDeferred = async { musicApi.fetchCategorySongs(config.newReleasesQuery, 14) }
                val chartsDeferred = async { musicApi.fetchCategorySongs(config.topChartsQuery, 14) }
                val madeForYouDeferred = async { musicApi.fetchCategorySongs(config.madeForYouQuery, 14) }
                val dailyMixDeferred = async { musicApi.fetchCategorySongs(config.dailyMixQuery, 14) }

                val trending = prioritizeTracksForLanguage(trendingDeferred.await().getOrDefault(emptyList()), cleanLang)
                val newRel = prioritizeTracksForLanguage(newRelDeferred.await().getOrDefault(emptyList()), cleanLang)
                val charts = prioritizeTracksForLanguage(chartsDeferred.await().getOrDefault(emptyList()), cleanLang)
                val madeForYou = prioritizeTracksForLanguage(madeForYouDeferred.await().getOrDefault(emptyList()), cleanLang)
                val dailyMix = prioritizeTracksForLanguage(dailyMixDeferred.await().getOrDefault(emptyList()), cleanLang)

                val anyLoaded = trending.isNotEmpty() || newRel.isNotEmpty() || charts.isNotEmpty() || madeForYou.isNotEmpty()
                _homeState.update {
                    it.copy(
                        isLoading = false,
                        selectedLanguage = cleanLang,
                        featuredBanner = trending.firstOrNull() ?: charts.firstOrNull() ?: newRel.firstOrNull() ?: madeForYou.firstOrNull(),
                        trendingSongs = trending,
                        newReleases = newRel,
                        topCharts = charts,
                        madeForYou = madeForYou,
                        dailyMix = dailyMix,
                        regionalTracks = trending.ifEmpty { charts },
                        errorMessage = if (!anyLoaded) {
                            "Unable to reach music streaming endpoints for $cleanLang. Check internet connection and tap Retry."
                        } else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _homeState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Failed to load $cleanLang discovery feeds."
                    )
                }
            }
        }
    }

    fun selectHomeLanguage(language: String) {
        val cleanLang = language.trim().ifBlank { "Tamil" }
        viewModelScope.launch {
            prefsRepo.setPreferredLanguage(cleanLang)
            cloudRepo.updateProfilePreferences(preferredLanguage = cleanLang)
        }
        loadHomeDiscovery(cleanLang)
    }

    fun loadExploreCategory(category: ExploreCategory) {
        viewModelScope.launch {
            _exploreState.update { it.copy(selectedCategory = category, isLoadingCategory = true, errorMessage = null) }
            val result = musicApi.fetchCategorySongs(category.query, 18)
            result.fold(
                onSuccess = { tracks ->
                    _exploreState.update { it.copy(categoryTracks = tracks, isLoadingCategory = false) }
                },
                onFailure = { err ->
                    _exploreState.update {
                        it.copy(isLoadingCategory = false, errorMessage = err.localizedMessage ?: "Failed to load ${category.title}")
                    }
                }
            )
        }
    }

    fun loadPodcasts(query: String) {
        viewModelScope.launch {
            _exploreState.update { it.copy(isLoadingPodcasts = true, podcastQuery = query) }
            val result = podcastService.searchPodcasts(query)
            result.fold(
                onSuccess = { shows ->
                    _exploreState.update { it.copy(podcastShows = shows, isLoadingPodcasts = false) }
                },
                onFailure = { err ->
                    _exploreState.update {
                        it.copy(isLoadingPodcasts = false, errorMessage = err.localizedMessage ?: "Podcasts unavailable")
                    }
                }
            )
        }
    }

    fun openPodcastShow(show: PodcastShow) {
        viewModelScope.launch {
            _podcastDetail.value = PodcastDetailState(show = show, isLoading = true)
            val res = podcastService.fetchEpisodes(show, 20)
            res.fold(
                onSuccess = { eps ->
                    _podcastDetail.update { it.copy(episodes = eps, isLoading = false) }
                },
                onFailure = { err ->
                    _podcastDetail.update {
                        it.copy(isLoading = false, errorMessage = err.localizedMessage ?: "Could not load RSS feed")
                    }
                }
            )
        }
    }

    fun playPodcastEpisode(episode: PodcastEpisode, allEpisodes: List<PodcastEpisode>) {
        val track = episode.toPlayableTrack()
        val queue = allEpisodes.map { it.toPlayableTrack() }
        audioEngine.playTrack(track, queue)
    }

    private var suggestionJob: Job? = null

    fun onSearchQueryChanged(newQuery: String) {
        _searchState.update { it.copy(query = newQuery) }
        searchDebounceJob?.cancel()
        suggestionJob?.cancel()
        val trimmed = newQuery.trim()
        if (trimmed.length < 2) {
            _searchState.update { it.copy(isSearching = false, suggestions = emptyList(), errorMessage = null) }
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(180L)
            val liveSuggestions = searchEngine.fetchSuggestions(trimmed)
            if (_searchState.value.query.trim() == trimmed && liveSuggestions.isNotEmpty()) {
                _searchState.update { it.copy(suggestions = liveSuggestions) }
            }
        }
        searchDebounceJob = viewModelScope.launch {
            delay(360L)
            executeSearch(newQuery)
        }
    }

    fun submitSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        searchDebounceJob?.cancel()
        suggestionJob?.cancel()
        _searchState.update { it.copy(query = clean) }
        viewModelScope.launch {
            prefsRepo.addSearchQuery(clean)
            executeSearch(clean)
        }
    }

    fun setSearchSource(source: MusicSource) {
        _searchState.update { it.copy(selectedSource = source, page = 0, hasMore = false) }
        val q = _searchState.value.query.trim()
        if (q.length >= 2) {
            viewModelScope.launch { executeSearch(q, page = 0, append = false) }
        }
    }

    fun setSearchFilter(filter: SearchFilter) {
        _searchState.update { it.copy(activeFilter = filter, page = 0) }
        val q = _searchState.value.query.trim()
        if (q.length >= 2) {
            viewModelScope.launch { executeSearch(q, page = 0, append = false) }
        }
    }

    fun setSearchLanguageFilter(lang: String) {
        _searchState.update { it.copy(languageFilter = lang, page = 0) }
        val q = _searchState.value.query.trim()
        if (q.length >= 2) {
            viewModelScope.launch { executeSearch(q, page = 0, append = false) }
        }
    }

    fun toggleAllowRemix() {
        _searchState.update { it.copy(allowRemix = !it.allowRemix, page = 0) }
        val q = _searchState.value.query.trim()
        if (q.length >= 2) {
            viewModelScope.launch { executeSearch(q, page = 0, append = false) }
        }
    }

    fun loadMoreSearchResults() {
        val st = _searchState.value
        val q = st.query.trim()
        if (q.length < 2 || st.isSearching || st.isLoadingMore || !st.hasMore) return
        viewModelScope.launch {
            executeSearch(q, page = st.page + 1, append = true)
        }
    }

    private suspend fun executeSearch(query: String, page: Int = 0, append: Boolean = false) {
        val st = _searchState.value
        _searchState.update {
            if (append) it.copy(isLoadingMore = true, errorMessage = null)
            else it.copy(isSearching = true, errorMessage = null, page = 0)
        }

        if (st.activeFilter == SearchFilter.PODCASTS) {
            val pods = podcastService.searchPodcasts(query)
            pods.fold(
                onSuccess = { shows ->
                    _searchState.update {
                        it.copy(
                            podcasts = shows,
                            isSearching = false,
                            isLoadingMore = false,
                            hasMore = false,
                            passUsed = "Podcast Directory"
                        )
                    }
                },
                onFailure = { err ->
                    _searchState.update {
                        it.copy(
                            isSearching = false,
                            isLoadingMore = false,
                            errorMessage = err.localizedMessage
                        )
                    }
                }
            )
            return
        }

        val unified = providerManager.searchGlobal(
            query = query,
            source = st.selectedSource,
            activeFilter = st.activeFilter,
            languageFilter = st.languageFilter,
            allowRemix = st.allowRemix,
            limitPerProvider = 12,
            page = page
        )

        _searchState.update { current ->
            val combinedTracks = if (append) {
                MusicProviderManager.deduplicateTracks(current.tracks + unified.tracks)
            } else {
                unified.tracks
            }
            val emptyMessage = if (combinedTracks.isEmpty() && unified.providerNotices.isEmpty()) {
                unified.providerErrors.values.firstOrNull()
                    ?: "No songs matched \"$query\"."
            } else {
                null
            }
            current.copy(
                isSearching = false,
                isLoadingMore = false,
                page = page,
                hasMore = unified.hasMore,
                suggestions = if (unified.suggestions.isNotEmpty()) unified.suggestions else current.suggestions,
                tracks = combinedTracks,
                artists = if (append) (current.artists + unified.artists).distinct().take(16) else unified.artists,
                albums = if (append) (current.albums + unified.albums).distinctBy { it.first.lowercase() }.take(14) else unified.albums,
                passUsed = unified.passUsed,
                providerNotices = unified.providerNotices,
                providerErrors = unified.providerErrors,
                errorMessage = emptyMessage
            )
        }
    }

    /**
     * Unified playback router supporting all 4 playback modes:
     * - DIRECT_STREAM: plays directly in HariAudioEngine (ExoPlayer).
     * - EMBEDDED_PLAYER: pauses ExoPlayer and opens the official YouTube embedded player.
     * - EXTERNAL_PLAYBACK / UNAVAILABLE: updates Now Playing without pretending to stream in-app.
     */
    fun playSelectedTrack(track: Track, queue: List<Track>? = null) {
        when (track.playbackType) {
            PlaybackType.DIRECT_STREAM -> {
                _activeEmbeddedTrack.value = null
                audioEngine.playTrack(track, queue)
            }
            PlaybackType.EMBEDDED_PLAYER -> {
                audioEngine.pause()
                audioEngine.playTrack(track, queue)
                _activeEmbeddedTrack.value = track
            }
            PlaybackType.EXTERNAL_PLAYBACK -> {
                _activeEmbeddedTrack.value = null
                audioEngine.playTrack(track, queue)
                showToast(
                    track.playbackNote.ifBlank {
                        "${track.sourceProvider} requires opening in its external app."
                    }
                )
            }
            PlaybackType.UNAVAILABLE -> {
                _activeEmbeddedTrack.value = null
                audioEngine.playTrack(track, queue)
                showToast(
                    track.playbackNote.ifBlank {
                        "Playback is unavailable for \"${track.title}\"."
                    }
                )
            }
        }
    }

    fun openEmbeddedPlayerForTrack(track: Track) {
        if (track.playbackType == PlaybackType.EMBEDDED_PLAYER &&
            ProviderApiConfig.isValidYouTubeVideoId(track.embedVideoId)
        ) {
            audioEngine.pause()
            _activeEmbeddedTrack.value = track
        }
    }

    fun closeEmbeddedPlayer() {
        _activeEmbeddedTrack.value = null
    }

    fun connectSpotify(context: Context) {
        val launched = providerManager.spotifyAuthManager.launchAuthorization(context)
        if (!launched) {
            showToast(
                providerManager.spotifyAuthManager.authMessage.value
                    ?: "Configure SPOTIFY_CLIENT_ID in Secrets panel to connect Spotify."
            )
        }
    }

    fun disconnectSpotify() {
        providerManager.spotifyAuthManager.disconnect()
        refreshProviderStatuses()
        showToast("Disconnected from Spotify")
    }

    fun checkPendingSpotifyCallback() {
        val uri = SpotifyAuthManager.consumePendingCallbackUri() ?: return
        viewModelScope.launch {
            val ok = providerManager.spotifyAuthManager.handleAuthorizationCallback(uri)
            refreshProviderStatuses()
            showToast(
                providerManager.spotifyAuthManager.authMessage.value
                    ?: if (ok) "Spotify connected" else "Spotify sign-in could not be completed"
            )
        }
    }

    fun refreshProviderStatuses() {
        _providerStatuses.value = providerManager.getAllProviderStatuses()
    }

    fun enrichCurrentTrackWithMusicBrainz() {
        val current = playbackState.value.currentTrack ?: return
        if (_trackEnrichment.value?.first == current.id) return
        enrichJob?.cancel()
        enrichJob = viewModelScope.launch {
            _isEnrichingMetadata.value = true
            val meta = providerManager.enrichTrackMetadata(current)
            if (playbackState.value.currentTrack?.id == current.id) {
                if (meta != null) {
                    _trackEnrichment.value = current.id to meta
                } else {
                    showToast("No MusicBrainz recording match found for \"${current.title}\"")
                }
            }
            _isEnrichingMetadata.value = false
        }
    }

    fun removeRecentSearch(query: String) {
        viewModelScope.launch { prefsRepo.removeSearchQuery(query) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            prefsRepo.clearSearchHistory()
            showToast("Search history cleared")
        }
    }

    fun loadArtistDetail(artistName: String, subtitle: String = "Artist Radio") {
        viewModelScope.launch {
            _artistDetail.value = ArtistDetailState(artistName = artistName, subtitle = subtitle, isLoading = true)
            val res = musicApi.searchSongs(artistName, limit = 25)
            res.fold(
                onSuccess = { tracks ->
                    _artistDetail.update { it.copy(tracks = tracks, isLoading = false) }
                },
                onFailure = { err ->
                    _artistDetail.update {
                        it.copy(isLoading = false, errorMessage = err.localizedMessage ?: "Unable to load artist tracks")
                    }
                }
            )
        }
    }

    fun loadCuratedArtist(artist: CuratedArtist) {
        loadArtistDetail(artist.name, artist.subtitle)
    }

    fun loadLyricsForCurrentTrack(forceRefresh: Boolean = false) {
        val current = playbackState.value.currentTrack ?: return
        if (!forceRefresh && _lyricsState.value?.songId == current.id && _lyricsState.value?.available == true) return
        lyricsFetchJob?.cancel()
        lyricsFetchJob = viewModelScope.launch {
            _isLoadingLyrics.value = true
            if (_lyricsState.value?.songId != current.id) {
                _lyricsState.value = null
            }
            val res = syncedLyricsService.fetchSyncedLyrics(
                track = current,
                durationMs = playbackPosition.value.durationMs.takeIf { it > 0L } ?: playbackState.value.durationMs
            )
            // Ensure track hasn't changed while loading
            if (playbackState.value.currentTrack?.id == current.id) {
                _lyricsState.value = res
            }
            _isLoadingLyrics.value = false
        }
    }

    fun askAiDj(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        aiDjJob?.cancel()
        aiDjJob = viewModelScope.launch {
            _aiDjState.update {
                it.copy(
                    isLoading = true,
                    lastPrompt = clean,
                    statusText = "Connecting to HARI AI DJ...",
                    errorMessage = null
                )
            }
            val recentArtists = history.value.map { it.artist }.distinct().take(6)
            val recentSessionContext = _aiDjState.value.history.take(3).map { (prevPrompt, prevResp) ->
                "\"$prevPrompt\" -> ${prevResp.playlistTitle} (${prevResp.moodTag})"
            }
            val result = aiDjService.askAiDj(
                userPrompt = clean,
                preferredLanguage = settings.value.preferredLanguage,
                recentArtists = recentArtists,
                recentSessionContext = recentSessionContext,
                onStatusUpdate = { status ->
                    _aiDjState.update { it.copy(statusText = status) }
                }
            )
            result.fold(
                onSuccess = { response ->
                    _aiDjState.update {
                        it.copy(
                            isLoading = false,
                            statusText = "",
                            errorMessage = null,
                            history = listOf(clean to response) + it.history.take(14)
                        )
                    }
                },
                onFailure = { err ->
                    _aiDjState.update {
                        it.copy(
                            isLoading = false,
                            statusText = "",
                            errorMessage = err.localizedMessage ?: "AI DJ request failed. Please try again."
                        )
                    }
                }
            )
        }
    }

    fun cancelAiDj() {
        aiDjJob?.cancel()
        _aiDjState.update { it.copy(isLoading = false, statusText = "") }
    }

    fun retryLastAiDj() {
        val last = _aiDjState.value.lastPrompt
        if (last.isNotBlank()) askAiDj(last)
    }

    fun clearAiDjHistory() {
        _aiDjState.update { it.copy(history = emptyList(), errorMessage = null) }
    }

    fun playTracksShuffled(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val shuffled = tracks.shuffled()
        audioEngine.playTrack(shuffled.first(), shuffled)
    }

    fun isTrackLiked(songId: String): Boolean =
        likedSongs.value.any { it.songId == songId }

    fun toggleLikeTrack(track: Track) {
        val currentlyLiked = isTrackLiked(track.id)
        viewModelScope.launch {
            val res = cloudRepo.toggleLikeSong(track, currentlyLiked)
            res.fold(
                onSuccess = { nowLiked ->
                    showToast(if (nowLiked) "Added to Liked Songs" else "Removed from Liked Songs")
                },
                onFailure = { err ->
                    showToast(err.localizedMessage ?: "Failed to update Liked Songs")
                }
            )
        }
    }

    fun isArtistFollowed(name: String): Boolean =
        followedArtists.value.any { it.name.equals(name, ignoreCase = true) }

    fun toggleFollowArtist(name: String, artworkUrl: String) {
        val following = isArtistFollowed(name)
        viewModelScope.launch {
            val res = cloudRepo.toggleFollowArtist(name, artworkUrl, following)
            res.fold(
                onSuccess = { nowFollowing ->
                    showToast(if (nowFollowing) "Following $name" else "Unfollowed $name")
                },
                onFailure = { err ->
                    showToast(err.localizedMessage ?: "Unable to update artist follow")
                }
            )
        }
    }

    fun createPlaylist(
        name: String,
        description: String = "",
        visibility: String = "PRIVATE",
        folder: String = "",
        tracks: List<Track> = emptyList()
    ) {
        viewModelScope.launch {
            val res = cloudRepo.createPlaylist(name, description, visibility, folder, tracks)
            res.fold(
                onSuccess = { showToast("Playlist \"$name\" saved to cloud") },
                onFailure = { err -> showToast(err.localizedMessage ?: "Failed to create playlist") }
            )
        }
    }

    fun renameOrUpdatePlaylist(playlistId: String, name: String, description: String, visibility: String, folder: String) {
        viewModelScope.launch {
            val res = cloudRepo.updatePlaylist(playlistId, name, description, visibility, folder)
            res.fold(
                onSuccess = { showToast("Playlist updated") },
                onFailure = { err -> showToast(err.localizedMessage ?: "Update failed") }
            )
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            val res = cloudRepo.deletePlaylist(playlistId)
            res.fold(
                onSuccess = { showToast("Playlist deleted") },
                onFailure = { err -> showToast(err.localizedMessage ?: "Delete failed") }
            )
        }
    }

    fun observePlaylist(playlistId: String) {
        playlistTracksJob?.cancel()
        playlistTracksJob = viewModelScope.launch {
            cloudRepo.observePlaylistTracks(playlistId)
                .catch { err -> handleFlowError(err, "playlist tracks"); emit(emptyList()) }
                .collect { _activePlaylistTracks.value = it }
        }
    }

    fun addTrackToPlaylist(playlist: UserPlaylistDoc, track: Track) {
        viewModelScope.launch {
            val res = cloudRepo.addTrackToPlaylist(playlist.id, track, playlist.trackCount)
            res.fold(
                onSuccess = { showToast("Added to \"${playlist.name}\"") },
                onFailure = { err -> showToast(err.localizedMessage ?: "Could not add track") }
            )
        }
    }

    fun removeTrackFromPlaylist(playlist: UserPlaylistDoc, trackDocId: String) {
        viewModelScope.launch {
            val newCount = (playlist.trackCount - 1).coerceAtLeast(0)
            val res = cloudRepo.removeTrackFromPlaylist(playlist.id, trackDocId, newCount)
            res.fold(
                onSuccess = { showToast("Removed from playlist") },
                onFailure = { err -> showToast(err.localizedMessage ?: "Could not remove track") }
            )
        }
    }

    fun movePlaylistTrack(playlistId: String, tracks: List<PlaylistTrackDoc>, fromIdx: Int, toIdx: Int) {
        if (fromIdx !in tracks.indices || toIdx !in tracks.indices) return
        viewModelScope.launch {
            val reordered = tracks.toMutableList().apply {
                val item = removeAt(fromIdx)
                add(toIdx, item)
            }
            reordered.forEachIndexed { idx, doc ->
                if (doc.position != idx) {
                    cloudRepo.reorderPlaylistTrack(playlistId, doc.id, idx)
                }
            }
        }
    }

    fun importLocalAudio(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val count = localRepo.importLocalAudioUris(uris)
            showToast("Imported $count local audio file(s)")
        }
    }

    fun removeLocalTrack(uriString: String) {
        viewModelScope.launch {
            localRepo.removeLocalTrack(uriString)
            showToast("Removed local track")
        }
    }

    fun setThemeMode(mode: HariThemeMode) {
        viewModelScope.launch {
            prefsRepo.setThemeMode(mode)
            cloudRepo.updateProfilePreferences(themeMode = mode.name)
        }
    }

    fun setAudioQuality(quality: String) {
        audioEngine.setPreferredQuality(quality)
        viewModelScope.launch {
            prefsRepo.setAudioQuality(quality)
            cloudRepo.updateProfilePreferences(audioQuality = quality)
            showToast("Preferred quality set to $quality")
        }
    }

    fun setAutoplay(enabled: Boolean) {
        audioEngine.setAutoplay(enabled)
        viewModelScope.launch {
            prefsRepo.setAutoplay(enabled)
            cloudRepo.updateProfilePreferences(autoplayEnabled = enabled)
        }
    }

    fun setCrossfade(seconds: Int) {
        audioEngine.setCrossfadeSeconds(seconds)
        viewModelScope.launch {
            prefsRepo.setCrossfade(seconds)
            cloudRepo.updateProfilePreferences(crossfadeSeconds = seconds)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        audioEngine.setPlaybackSpeed(speed)
        viewModelScope.launch {
            prefsRepo.setPlaybackSpeed(speed)
            cloudRepo.updateProfilePreferences(playbackSpeed = speed.toDouble())
        }
    }

    fun applyEqualizerPreset(preset: String) {
        val st = audioEngine.applyEqualizerPreset(preset)
        viewModelScope.launch {
            prefsRepo.setEqualizer(st.presetName, st.bandLevelsDb, st.bassBoostStrength)
        }
    }

    fun updateEqualizerBand(index: Int, db: Int) {
        val st = audioEngine.setEqualizerBand(index, db)
        viewModelScope.launch {
            prefsRepo.setEqualizer(st.presetName, st.bandLevelsDb, st.bassBoostStrength)
        }
    }

    fun updateBassBoost(strength: Int) {
        val st = audioEngine.setBassBoost(strength)
        viewModelScope.launch {
            prefsRepo.setEqualizer(st.presetName, st.bandLevelsDb, st.bassBoostStrength)
        }
    }

    fun setSleepTimer(minutes: Int, action: SleepTimerAction) {
        audioEngine.setSleepTimer(minutes, action)
        val msg = when {
            action == SleepTimerAction.STOP_AFTER_TRACK -> "Sleep timer: Stop after current track"
            minutes > 0 -> "Sleep timer set for $minutes min (${action.label})"
            else -> "Sleep timer cancelled"
        }
        showToast(msg)
    }

    fun clearPlaybackHistory() {
        val ids = history.value.map { it.id }
        viewModelScope.launch {
            cloudRepo.clearHistory(ids)
            showToast("Playback history cleared")
        }
    }

    fun clearApiCache() {
        musicApi.clearCaches()
        showToast("API memory cache cleared")
    }

    fun computeInsights(): ListeningInsights {
        val entries = history.value
        val profileSec = userProfile.value?.totalListeningSeconds ?: 0
        val historySec = entries.sumOf { it.listenedSec }
        val totalMin = (maxOf(profileSec, historySec) / 60).coerceAtLeast(if (entries.isNotEmpty()) 1 else 0)

        val topTracks = entries.groupBy { it.songId }
            .values
            .map { group ->
                val sample = group.first()
                Track(
                    id = sample.songId,
                    title = sample.title,
                    artist = sample.artist,
                    album = sample.album,
                    artworkUrl = sample.artworkUrl,
                    durationSec = sample.durationSec,
                    language = sample.language
                ) to group.size
            }
            .sortedByDescending { it.second }
            .take(5)

        val topArtists = entries.flatMap { it.artist.split(",") }
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "Unknown Artist" }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key to it.value }

        val langCounts = entries.map { it.language.ifBlank { "Tamil" } }
            .groupingBy { it }
            .eachCount()
        val langTotal = langCounts.values.sum().coerceAtLeast(1).toFloat()
        val langDist = langCounts.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key to (it.value / langTotal) }

        val topLang = langDist.firstOrNull()?.first ?: settings.value.preferredLanguage
        val vibe = when {
            entries.size >= 15 -> "$topLang Audiophile"
            entries.size >= 5 -> "$topLang Rhythm Seeker"
            else -> "Fresh Discovery Mode"
        }

        return ListeningInsights(
            totalListeningMinutes = totalMin,
            totalPlays = entries.size,
            topTracks = topTracks,
            topArtists = topArtists,
            languageDistribution = langDist,
            streakDays = userProfile.value?.streakDays ?: 1,
            topVibeLabel = vibe
        )
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun clearCloudError() {
        _cloudError.value = null
    }

    fun likedDocToTrack(doc: LikedSongDoc): Track = Track(
        id = doc.songId,
        title = doc.title,
        artist = doc.artist,
        album = doc.album,
        artworkUrl = doc.artworkUrl,
        durationSec = doc.durationSec,
        language = doc.language,
        year = doc.year
    )

    fun historyDocToTrack(doc: PlaybackHistoryDoc): Track = Track(
        id = doc.songId,
        title = doc.title,
        artist = doc.artist,
        album = doc.album,
        artworkUrl = doc.artworkUrl,
        durationSec = doc.durationSec,
        language = doc.language
    )

    fun playlistTrackDocToTrack(doc: PlaylistTrackDoc): Track = Track(
        id = doc.songId,
        title = doc.title,
        artist = doc.artist,
        album = doc.album,
        artworkUrl = doc.artworkUrl,
        durationSec = doc.durationSec,
        language = doc.language
    )

    override fun onCleared() {
        audioEngine.shutdown()
        super.onCleared()
    }
}
