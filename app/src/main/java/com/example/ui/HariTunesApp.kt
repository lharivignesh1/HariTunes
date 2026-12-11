package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firebase.UserPlaylistDoc
import com.example.data.music.Track
import com.example.ui.components.GlassBackdrop
import com.example.ui.components.HariLogoBadge
import com.example.ui.components.YouTubeEmbedPlayerDialog
import com.example.ui.screens.AiDjScreen
import com.example.ui.screens.ArtistDetailScreen
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.FloatingGlassMiniPlayer
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MusicInsightsScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.PodcastDetailScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.HariGold
import com.example.ui.theme.LocalHariGlass
import com.example.viewmodel.HariTunesViewModel

enum class MainNavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("Home", Icons.Filled.Home, Icons.Outlined.Home),
    EXPLORE("Explore", Icons.Filled.Explore, Icons.Outlined.Explore),
    SEARCH("Search", Icons.Filled.Search, Icons.Outlined.Search),
    AI_DJ("AI DJ", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    LIBRARY("Library", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic)
}

private sealed interface SubDestination {
    data object None : SubDestination
    data object ArtistDetail : SubDestination
    data class PlaylistDetail(val playlistId: String) : SubDestination
    data object PodcastDetail : SubDestination
    data object Insights : SubDestination
    data object Settings : SubDestination
}

@Composable
fun HariTunesApp(
    viewModel: HariTunesViewModel,
    userDisplayName: String,
    userEmail: String,
    onSignOut: () -> Unit
) {
    val glass = LocalHariGlass.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val homeState by viewModel.homeState.collectAsStateWithLifecycle()
    val exploreState by viewModel.exploreState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val aiDjState by viewModel.aiDjState.collectAsStateWithLifecycle()
    val artistDetail by viewModel.artistDetail.collectAsStateWithLifecycle()
    val podcastDetail by viewModel.podcastDetail.collectAsStateWithLifecycle()
    val likedSongs by viewModel.likedSongs.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val activePlaylistTracks by viewModel.activePlaylistTracks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val followedArtists by viewModel.followedArtists.collectAsStateWithLifecycle()
    val localTracks by viewModel.localTracks.collectAsStateWithLifecycle()
    val lyricsResult by viewModel.lyricsState.collectAsStateWithLifecycle()
    val isLoadingLyrics by viewModel.isLoadingLyrics.collectAsStateWithLifecycle()
    val apiHealth by viewModel.apiHealth.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val providerStatuses by viewModel.providerStatuses.collectAsStateWithLifecycle()
    val spotifyAuthenticated by viewModel.spotifyAuthenticated.collectAsStateWithLifecycle()
    val activeEmbeddedTrack by viewModel.activeEmbeddedTrack.collectAsStateWithLifecycle()
    val trackEnrichment by viewModel.trackEnrichment.collectAsStateWithLifecycle()
    val isEnrichingMetadata by viewModel.isEnrichingMetadata.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.checkPendingSpotifyCallback()
                viewModel.refreshProviderStatuses()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var currentTab by remember { mutableStateOf(MainNavTab.HOME) }
    var subDestination by remember { mutableStateOf<SubDestination>(SubDestination.None) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var pendingPlaylistTrack by remember { mutableStateOf<Track?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    val openArtistByName: (String) -> Unit = { name ->
        viewModel.loadArtistDetail(name)
        subDestination = SubDestination.ArtistDetail
    }

    GlassBackdrop {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 700.dp
            val hasActiveTrack = playbackState.currentTrack != null
            val bottomContentClearance = when {
                isWideScreen && hasActiveTrack -> 94.dp
                isWideScreen -> 24.dp
                hasActiveTrack -> 158.dp
                else -> 92.dp
            }

            Row(modifier = Modifier.fillMaxSize()) {
                // Desktop / Tablet Glass Sidebar NavigationRail
                if (isWideScreen) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                        containerColor = glass.navFill,
                        header = {
                            Spacer(Modifier.height(12.dp))
                            HariLogoBadge(size = 40.dp)
                            Spacer(Modifier.height(12.dp))
                        }
                    ) {
                        MainNavTab.entries.forEach { tab ->
                            val selected = currentTab == tab && subDestination == SubDestination.None
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    currentTab = tab
                                    subDestination = SubDestination.None
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                // Main Content Area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .statusBarsPadding()
                ) {
                    when (val dest = subDestination) {
                        SubDestination.ArtistDetail -> {
                            ArtistDetailScreen(
                                state = artistDetail,
                                playbackState = playbackState,
                                isFollowing = viewModel.isArtistFollowed(artistDetail.artistName),
                                isTrackLiked = viewModel::isTrackLiked,
                                onBack = { subDestination = SubDestination.None },
                                onToggleFollow = viewModel::toggleFollowArtist,
                                onPlayTrack = { t, q -> viewModel.audioEngine.playTrack(t, q) },
                                onToggleLike = viewModel::toggleLikeTrack,
                                onPlayNext = { t -> viewModel.audioEngine.playNext(t); viewModel.showToast("Playing next") },
                                onAddToQueue = { t -> viewModel.audioEngine.addToQueue(t); viewModel.showToast("Added to queue") },
                                onAddToPlaylist = { pendingPlaylistTrack = it },
                                bottomPadding = bottomContentClearance
                            )
                        }
                        is SubDestination.PlaylistDetail -> {
                            val activePlaylist = playlists.firstOrNull { it.id == dest.playlistId }
                            if (activePlaylist != null) {
                                PlaylistDetailScreen(
                                    playlist = activePlaylist,
                                    tracks = activePlaylistTracks,
                                    playbackState = playbackState,
                                    toTrack = viewModel::playlistTrackDocToTrack,
                                    onBack = { subDestination = SubDestination.None },
                                    onPlayTrack = { t, q -> viewModel.audioEngine.playTrack(t, q) },
                                    onRenameUpdate = viewModel::renameOrUpdatePlaylist,
                                    onDeletePlaylist = viewModel::deletePlaylist,
                                    onRemoveTrack = viewModel::removeTrackFromPlaylist,
                                    onMoveTrack = viewModel::movePlaylistTrack,
                                    bottomPadding = bottomContentClearance
                                )
                            } else {
                                subDestination = SubDestination.None
                            }
                        }
                        SubDestination.PodcastDetail -> {
                            PodcastDetailScreen(
                                state = podcastDetail,
                                onBack = { subDestination = SubDestination.None },
                                onPlayEpisode = viewModel::playPodcastEpisode,
                                bottomPadding = bottomContentClearance
                            )
                        }
                        SubDestination.Insights -> {
                            val insights = remember(history, likedSongs) { viewModel.computeInsights() }
                            MusicInsightsScreen(
                                insights = insights,
                                onBack = { subDestination = SubDestination.None },
                                onPlayTrack = { t -> viewModel.audioEngine.playTrack(t) },
                                bottomPadding = bottomContentClearance
                            )
                        }
                        SubDestination.Settings -> {
                            SettingsScreen(
                                displayName = userDisplayName,
                                email = userEmail,
                                settings = settings,
                                apiHealth = apiHealth,
                                cacheSummary = viewModel.musicApi.cacheStatsSummary(),
                                providerStatuses = providerStatuses,
                                spotifyAuthenticated = spotifyAuthenticated,
                                onConnectSpotify = { viewModel.connectSpotify(context) },
                                onDisconnectSpotify = viewModel::disconnectSpotify,
                                onBack = { subDestination = SubDestination.None },
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetQuality = viewModel::setAudioQuality,
                                onSetLanguage = viewModel::selectHomeLanguage,
                                onSetAutoplay = viewModel::setAutoplay,
                                onSetCrossfade = viewModel::setCrossfade,
                                onSetSpeed = viewModel::setPlaybackSpeed,
                                onClearCache = viewModel::clearApiCache,
                                onClearSearchHistory = viewModel::clearSearchHistory,
                                onClearPlaybackHistory = viewModel::clearPlaybackHistory,
                                onSignOut = {
                                    viewModel.audioEngine.pause()
                                    onSignOut()
                                },
                                bottomPadding = bottomContentClearance
                            )
                        }
                        SubDestination.None -> {
                            Crossfade(
                                targetState = currentTab,
                                animationSpec = tween(durationMillis = 220),
                                label = "main_tab_crossfade"
                            ) { tab ->
                                when (tab) {
                                    MainNavTab.HOME -> HomeScreen(
                                    displayName = userDisplayName,
                                    homeState = homeState,
                                    playbackState = playbackState,
                                    recentHistory = history,
                                    isTrackLiked = viewModel::isTrackLiked,
                                    onSelectLanguage = viewModel::selectHomeLanguage,
                                    onRetry = { viewModel.loadHomeDiscovery(homeState.selectedLanguage) },
                                    onPlayTrack = { t, q -> viewModel.audioEngine.playTrack(t, q) },
                                    onToggleLike = viewModel::toggleLikeTrack,
                                    onPlayNext = { t -> viewModel.audioEngine.playNext(t); viewModel.showToast("Playing next") },
                                    onAddToQueue = { t -> viewModel.audioEngine.addToQueue(t); viewModel.showToast("Added to queue") },
                                    onAddToPlaylist = { pendingPlaylistTrack = it },
                                    onOpenArtist = { artist ->
                                        viewModel.loadCuratedArtist(artist)
                                        subDestination = SubDestination.ArtistDetail
                                    },
                                    onOpenArtistByName = openArtistByName,
                                    onOpenSearch = { currentTab = MainNavTab.SEARCH },
                                    onOpenSettings = { subDestination = SubDestination.Settings },
                                    onOpenInsights = { subDestination = SubDestination.Insights },
                                    historyToTrack = viewModel::historyDocToTrack,
                                    bottomPadding = bottomContentClearance
                                )
                                MainNavTab.EXPLORE -> ExploreScreen(
                                    exploreState = exploreState,
                                    playbackState = playbackState,
                                    isTrackLiked = viewModel::isTrackLiked,
                                    onSelectCategory = viewModel::loadExploreCategory,
                                    onSearchPodcasts = viewModel::loadPodcasts,
                                    onOpenPodcastShow = { show ->
                                        viewModel.openPodcastShow(show)
                                        subDestination = SubDestination.PodcastDetail
                                    },
                                    onPlayTrack = { t, q -> viewModel.audioEngine.playTrack(t, q) },
                                    onToggleLike = viewModel::toggleLikeTrack,
                                    onPlayNext = { t -> viewModel.audioEngine.playNext(t); viewModel.showToast("Playing next") },
                                    onAddToQueue = { t -> viewModel.audioEngine.addToQueue(t); viewModel.showToast("Added to queue") },
                                    onAddToPlaylist = { pendingPlaylistTrack = it },
                                    onOpenArtist = openArtistByName,
                                    bottomPadding = bottomContentClearance
                                )
                                MainNavTab.SEARCH -> SearchScreen(
                                    searchState = searchState,
                                    recentSearches = settings.recentSearches,
                                    playbackState = playbackState,
                                    isTrackLiked = viewModel::isTrackLiked,
                                    onQueryChange = viewModel::onSearchQueryChanged,
                                    onSubmitSearch = viewModel::submitSearch,
                                    onSelectSource = viewModel::setSearchSource,
                                    onSelectFilter = viewModel::setSearchFilter,
                                    onSelectLanguage = viewModel::setSearchLanguageFilter,
                                    onToggleRemix = viewModel::toggleAllowRemix,
                                    onLoadMore = viewModel::loadMoreSearchResults,
                                    onRemoveRecent = viewModel::removeRecentSearch,
                                    onClearHistory = viewModel::clearSearchHistory,
                                    onPlayTrack = { t, q -> viewModel.playSelectedTrack(t, q) },
                                    onToggleLike = viewModel::toggleLikeTrack,
                                    onPlayNext = { t -> viewModel.audioEngine.playNext(t); viewModel.showToast("Playing next") },
                                    onAddToQueue = { t -> viewModel.audioEngine.addToQueue(t); viewModel.showToast("Added to queue") },
                                    onAddToPlaylist = { pendingPlaylistTrack = it },
                                    onOpenArtist = openArtistByName,
                                    onOpenPodcast = { show ->
                                        viewModel.openPodcastShow(show)
                                        subDestination = SubDestination.PodcastDetail
                                    },
                                    bottomPadding = bottomContentClearance
                                )
                                MainNavTab.AI_DJ -> AiDjScreen(
                                    aiState = aiDjState,
                                    playbackState = playbackState,
                                    isTrackLiked = viewModel::isTrackLiked,
                                    onAskDj = viewModel::askAiDj,
                                    onRetryDj = viewModel::retryLastAiDj,
                                    onCancelDj = viewModel::cancelAiDj,
                                    onClearHistory = viewModel::clearAiDjHistory,
                                    onPlayTrack = { t, q -> viewModel.audioEngine.playTrack(t, q) },
                                    onShuffleTracks = viewModel::playTracksShuffled,
                                    onSavePlaylist = { title, intro, tracks ->
                                        viewModel.createPlaylist(title, intro, "PRIVATE", "AI DJ", tracks)
                                    },
                                    onToggleLike = viewModel::toggleLikeTrack,
                                    onPlayNext = { t -> viewModel.audioEngine.playNext(t); viewModel.showToast("Playing next") },
                                    onAddToQueue = { t -> viewModel.audioEngine.addToQueue(t); viewModel.showToast("Added to queue") },
                                    onAddToPlaylist = { pendingPlaylistTrack = it },
                                    onOpenArtist = openArtistByName,
                                    bottomPadding = bottomContentClearance
                                )
                                MainNavTab.LIBRARY -> LibraryScreen(
                                    likedSongs = likedSongs,
                                    playlists = playlists,
                                    history = history,
                                    followedArtists = followedArtists,
                                    localTracks = localTracks,
                                    playbackState = playbackState,
                                    isTrackLiked = viewModel::isTrackLiked,
                                    likedDocToTrack = viewModel::likedDocToTrack,
                                    historyDocToTrack = viewModel::historyDocToTrack,
                                    onPlayTrack = { t, q -> viewModel.audioEngine.playTrack(t, q) },
                                    onToggleLike = viewModel::toggleLikeTrack,
                                    onPlayNext = { t -> viewModel.audioEngine.playNext(t); viewModel.showToast("Playing next") },
                                    onAddToQueue = { t -> viewModel.audioEngine.addToQueue(t); viewModel.showToast("Added to queue") },
                                    onAddToPlaylist = { pendingPlaylistTrack = it },
                                    onCreatePlaylist = { n, d, v, f -> viewModel.createPlaylist(n, d, v, f) },
                                    onOpenPlaylist = { pl ->
                                        viewModel.observePlaylist(pl.id)
                                        subDestination = SubDestination.PlaylistDetail(pl.id)
                                    },
                                    onOpenArtist = openArtistByName,
                                    onUnfollowArtist = { name -> viewModel.toggleFollowArtist(name, "") },
                                    onImportLocalUris = viewModel::importLocalAudio,
                                    onRemoveLocalTrack = viewModel::removeLocalTrack,
                                    onOpenInsights = { subDestination = SubDestination.Insights },
                                    bottomPadding = bottomContentClearance
                                )
                                }
                            }
                        }
                    }

                    // Bottom Overlay: Floating Mini-Player + Floating Glass Navigation Bar
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SnackbarHost(hostState = snackbarHostState)

                        if (playbackState.currentTrack != null) {
                            FloatingGlassMiniPlayer(
                                playbackState = playbackState,
                                playbackPositionFlow = viewModel.playbackPosition,
                                isLiked = viewModel.isTrackLiked(playbackState.currentTrack!!.id),
                                onExpand = { showNowPlaying = true },
                                onTogglePlayPause = viewModel.audioEngine::togglePlayPause,
                                onNext = { viewModel.audioEngine.skipToNext() },
                                onToggleLike = { viewModel.toggleLikeTrack(playbackState.currentTrack!!) }
                            )
                        }

                        if (!isWideScreen) {
                            FloatingGlassBottomNav(
                                currentTab = currentTab,
                                onSelectTab = { tab ->
                                    currentTab = tab
                                    subDestination = SubDestination.None
                                }
                            )
                        }
                    }
                }
            }

            // Full-screen Now Playing Overlay
            AnimatedVisibility(
                visible = showNowPlaying && playbackState.currentTrack != null,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                val track = playbackState.currentTrack
                if (track != null) {
                    NowPlayingScreen(
                        playbackState = playbackState,
                        playbackPositionFlow = viewModel.playbackPosition,
                        isLiked = viewModel.isTrackLiked(track.id),
                        lyricsResult = lyricsResult,
                        isLoadingLyrics = isLoadingLyrics,
                        onCollapse = { showNowPlaying = false },
                        onTogglePlayPause = viewModel.audioEngine::togglePlayPause,
                        onNext = { viewModel.audioEngine.skipToNext() },
                        onPrevious = viewModel.audioEngine::skipToPrevious,
                        onSeek = viewModel.audioEngine::seekTo,
                        onSkipForward15s = viewModel.audioEngine::skipForward15s,
                        onSkipBackward15s = viewModel.audioEngine::skipBackward15s,
                        onToggleShuffle = viewModel.audioEngine::toggleShuffle,
                        onCycleRepeat = viewModel.audioEngine::cycleRepeatMode,
                        onToggleLike = { viewModel.toggleLikeTrack(track) },
                        onVolumeChange = viewModel.audioEngine::setVolume,
                        onToggleMute = viewModel.audioEngine::toggleMute,
                        onPlayFromQueue = viewModel.audioEngine::playFromQueue,
                        onRemoveFromQueue = viewModel.audioEngine::removeFromQueue,
                        onMoveQueueItem = viewModel.audioEngine::moveQueueItem,
                        onClearUpcoming = viewModel.audioEngine::clearUpcomingQueue,
                        onRequestLyrics = { viewModel.loadLyricsForCurrentTrack(forceRefresh = false) },
                        onRetryLyrics = { viewModel.loadLyricsForCurrentTrack(forceRefresh = true) },
                        onApplyEqPreset = viewModel::applyEqualizerPreset,
                        onSetEqBand = viewModel::updateEqualizerBand,
                        onSetBassBoost = viewModel::updateBassBoost,
                        onSetSpeed = viewModel::setPlaybackSpeed,
                        onSetCrossfade = viewModel::setCrossfade,
                        onSetSleepTimer = viewModel::setSleepTimer,
                        onSelectQuality = viewModel::setAudioQuality,
                        onAddToPlaylist = { pendingPlaylistTrack = it },
                        onOpenArtist = openArtistByName,
                        enrichedMetadata = trackEnrichment?.takeIf { it.first == track.id }?.second,
                        isEnrichingMetadata = isEnrichingMetadata,
                        onEnrichMetadata = viewModel::enrichCurrentTrackWithMusicBrainz,
                        onOpenEmbeddedPlayer = viewModel::openEmbeddedPlayerForTrack
                    )
                }
            }
        }
    }

    // Official YouTube Embedded Player Dialog
    activeEmbeddedTrack?.let { ytTrack ->
        YouTubeEmbedPlayerDialog(
            track = ytTrack,
            onDismiss = viewModel::closeEmbeddedPlayer
        )
    }

    // Add Track to Playlist Picker Dialog
    pendingPlaylistTrack?.let { trackToAdd ->
        AddToPlaylistPickerDialog(
            track = trackToAdd,
            playlists = playlists,
            onDismiss = { pendingPlaylistTrack = null },
            onSelectPlaylist = { pl ->
                viewModel.addTrackToPlaylist(pl, trackToAdd)
                pendingPlaylistTrack = null
            },
            onCreateQuickPlaylist = {
                viewModel.createPlaylist(
                    name = "${trackToAdd.artist.substringBefore(",")} Mix",
                    description = "Created from ${trackToAdd.title}",
                    tracks = listOf(trackToAdd)
                )
                pendingPlaylistTrack = null
            }
        )
    }
}

@Composable
private fun FloatingGlassBottomNav(
    currentTab: MainNavTab,
    onSelectTab: (MainNavTab) -> Unit
) {
    val glass = LocalHariGlass.current
    val navRim = Brush.linearGradient(
        listOf(glass.rimTop, glass.rimMid, glass.rimBottom)
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .testTag("floating_bottom_nav"),
        shape = RoundedCornerShape(26.dp),
        color = glass.navFill,
        border = BorderStroke(1.1.dp, navRim),
        shadowElevation = 16.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(glass.sheenTop, Color.Transparent, glass.sheenBottom)))
                .drawBehind {
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = if (glass.isDark) 0.45f else 0.92f),
                                Color.Transparent
                            )
                        ),
                        start = Offset(26.dp.toPx(), 1.dp.toPx()),
                        end = Offset(size.width - 26.dp.toPx(), 1.dp.toPx()),
                        strokeWidth = 0.9.dp.toPx()
                    )
                }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainNavTab.entries.forEach { tab ->
                val selected = currentTab == tab
                val tint = when {
                    selected && tab == MainNavTab.AI_DJ -> HariGold
                    selected -> MaterialTheme.colorScheme.primary
                    else -> glass.textSecondary
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .let { mod ->
                            if (selected) {
                                mod
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                tint.copy(alpha = if (glass.isDark) 0.24f else 0.16f),
                                                tint.copy(alpha = if (glass.isDark) 0.10f else 0.06f)
                                            )
                                        )
                                    )
                                    .border(
                                        width = 0.85.dp,
                                        brush = Brush.linearGradient(
                                            listOf(
                                                Color.White.copy(alpha = if (glass.isDark) 0.44f else 0.85f),
                                                tint.copy(alpha = 0.36f)
                                            )
                                        ),
                                        shape = RoundedCornerShape(18.dp)
                                    )
                            } else mod
                        }
                        .clickable { onSelectTab(tab) }
                        .padding(vertical = 6.dp)
                        .testTag("nav_tab_${tab.name.lowercase()}")
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = tint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AddToPlaylistPickerDialog(
    track: Track,
    playlists: List<UserPlaylistDoc>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (UserPlaylistDoc) -> Unit,
    onCreateQuickPlaylist: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to Playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("\"${track.title}\" by ${track.artist}", style = MaterialTheme.typography.bodySmall)
                if (playlists.isEmpty()) {
                    Text("You don't have any playlists yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    playlists.forEach { pl ->
                        Surface(
                            onClick = { onSelectPlaylist(pl) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(pl.name, style = MaterialTheme.typography.titleSmall)
                                Text("${pl.trackCount} tracks", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCreateQuickPlaylist) { Text("+ Quick New Playlist") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
