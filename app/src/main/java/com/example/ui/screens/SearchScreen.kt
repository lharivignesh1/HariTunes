package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import com.example.data.music.HariCatalog
import com.example.data.music.MusicSource
import com.example.data.music.PodcastShow
import com.example.data.music.SearchFilter
import com.example.data.music.Track
import com.example.player.PlaybackUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassChip
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerGlassBlock
import com.example.ui.components.TrackArtwork
import com.example.ui.components.TrackRowItem
import com.example.ui.theme.HariGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalHariGlass
import com.example.viewmodel.SearchUiState

private val QUICK_SUGGESTIONS = listOf(
    "Aasa Kooda", "Anirudh Ravichander", "A.R. Rahman", "Yuvan Shankar Raja",
    "Harris Jayaraj", "Sid Sriram", "Ilaiyaraaja", "Arijit Singh"
)

@Composable
fun SearchScreen(
    searchState: SearchUiState,
    recentSearches: List<String>,
    playbackState: PlaybackUiState,
    isTrackLiked: (String) -> Boolean,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onSelectSource: (MusicSource) -> Unit,
    onSelectFilter: (SearchFilter) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onToggleRemix: () -> Unit,
    onLoadMore: () -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearHistory: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPodcast: (PodcastShow) -> Unit,
    bottomPadding: Dp
) {
    val glass = LocalHariGlass.current
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()

    val shouldTriggerLoadMore by remember(searchState.hasMore, searchState.isLoadingMore, searchState.isSearching, searchState.tracks.size) {
        derivedStateOf {
            if (!searchState.hasMore || searchState.isLoadingMore || searchState.isSearching || searchState.tracks.isEmpty()) {
                false
            } else {
                val layoutInfo = listState.layoutInfo
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                val totalItems = layoutInfo.totalItemsCount
                totalItems > 0 && lastVisible >= totalItems - 5
            }
        }
    }

    LaunchedEffect(shouldTriggerLoadMore) {
        if (shouldTriggerLoadMore) {
            onLoadMore()
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("search_screen"),
        contentPadding = PaddingValues(top = 14.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                    color = glass.textPrimary
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchState.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input"),
                    placeholder = { Text("Search songs, artists, albums, podcasts...") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = glass.cardFill,
                        unfocusedContainerColor = glass.cardFill,
                        focusedBorderColor = glass.rimTop,
                        unfocusedBorderColor = glass.border
                    ),
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingIcon = {
                        if (searchState.query.isNotEmpty()) {
                            IconButton(
                                onClick = { onQueryChange("") },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboard?.hide()
                            onSubmitSearch(searchState.query)
                        }
                    )
                )
            }
        }

        // Music Source Provider Filter Chips (All, JioSaavn, Audius, Jamendo, Spotify, YouTube, Internet Archive)
        if (searchState.activeFilter != SearchFilter.PODCASTS) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(MusicSource.entries) { source ->
                        GlassChip(
                            label = source.displayName,
                            selected = searchState.selectedSource == source,
                            onClick = { onSelectSource(source) },
                            modifier = Modifier.testTag("source_filter_${source.id}")
                        )
                    }
                }
            }
        }

        // Category Filter Chips
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(SearchFilter.entries) { filter ->
                    GlassChip(
                        label = filter.label,
                        selected = searchState.activeFilter == filter,
                        onClick = { onSelectFilter(filter) }
                    )
                }
            }
        }

        // Language & Original-Only Filter Row
        if (searchState.activeFilter != SearchFilter.PODCASTS) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        GlassChip(
                            label = if (!searchState.allowRemix) "Originals Only" else "All Songs",
                            selected = !searchState.allowRemix,
                            onClick = onToggleRemix
                        )
                    }
                    items(listOf("All") + HariCatalog.regionalLanguages) { lang ->
                        GlassChip(
                            label = lang,
                            selected = searchState.languageFilter == lang,
                            onClick = { onSelectLanguage(lang) }
                        )
                    }
                }
            }
        }

        // Live Search Suggestions Row while typing
        if (searchState.query.trim().length >= 2 && searchState.suggestions.isNotEmpty() && searchState.activeFilter != SearchFilter.PODCASTS) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(searchState.suggestions, key = { "sug_$it" }) { suggestion ->
                        GlassChip(
                            label = suggestion,
                            selected = false,
                            onClick = {
                                keyboard?.hide()
                                onSubmitSearch(suggestion)
                            },
                            modifier = Modifier.testTag("search_suggestion_chip")
                        )
                    }
                }
            }
        }

        // Empty query: show Recent Searches & Quick Suggestions
        if (searchState.query.trim().length < 2) {
            if (recentSearches.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Recent Searches",
                        actionLabel = "Clear",
                        onActionClick = onClearHistory
                    )
                }
                items(recentSearches, key = { "rec_$it" }) { item ->
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        onClick = { onSubmitSearch(item) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.History,
                                contentDescription = null,
                                tint = glass.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = item,
                                style = MaterialTheme.typography.bodyLarge,
                                color = glass.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onRemoveRecent(item) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Remove",
                                    tint = glass.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Popular Searches", subtitle = "Exact original studio tracks ranked first")
                Spacer(Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(QUICK_SUGGESTIONS) { suggestion ->
                        GlassChip(
                            label = suggestion,
                            selected = false,
                            onClick = { onSubmitSearch(suggestion) }
                        )
                    }
                }
            }
        } else if (searchState.isSearching) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    repeat(5) {
                        ShimmerGlassBlock(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(70.dp),
                            cornerRadius = 22.dp
                        )
                    }
                }
            }
        } else {
            // Pass info banner
            if (searchState.passUsed.isNotBlank()) {
                item {
                    Surface(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        shape = CircleShape,
                        color = glass.cardFill,
                        border = BorderStroke(0.8.dp, glass.border)
                    ) {
                        Text(
                            text = "ENGINE • ${searchState.passUsed.uppercase()} • ${if (!searchState.allowRemix) "ORIGINAL MATCH" else "ALL VERSIONS"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = HariGold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Provider Notices (e.g., Spotify sign-in or Jamendo/YouTube Secrets setup)
            if (searchState.providerNotices.isNotEmpty()) {
                item {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        cornerRadius = 18.dp
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            searchState.providerNotices.forEach { notice ->
                                Text(
                                    text = notice,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HariGold
                                )
                            }
                        }
                    }
                }
            }

            if (searchState.errorMessage != null && searchState.tracks.isEmpty() && searchState.podcasts.isEmpty()) {
                item {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = searchState.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = glass.textSecondary
                        )
                    }
                }
            }

            // Podcast results
            if (searchState.activeFilter == SearchFilter.PODCASTS) {
                items(searchState.podcasts, key = { "spod_${it.id}" }) { show ->
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        cornerRadius = 22.dp,
                        onClick = { onOpenPodcast(show) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TrackArtwork(url = show.artworkUrl, contentDescription = show.title, size = 56.dp, cornerRadius = 14.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(show.title, style = MaterialTheme.typography.titleMedium, color = glass.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(show.author, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Filled.Podcasts, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            } else {
                // Matching Artists Strip
                if (searchState.artists.isNotEmpty() && (searchState.activeFilter == SearchFilter.ALL || searchState.activeFilter == SearchFilter.ARTISTS)) {
                    item {
                        SectionHeader(title = "Artists")
                        Spacer(Modifier.height(4.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(searchState.artists) { artist ->
                                GlassCard(
                                    cornerRadius = 22.dp,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    onClick = { onOpenArtist(artist) }
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(artist, style = MaterialTheme.typography.labelLarge, color = glass.textPrimary)
                                    }
                                }
                            }
                        }
                    }
                }

                // Matching Songs
                if (searchState.tracks.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "Songs",
                            subtitle = "${searchState.tracks.size} deduplicated results • ${searchState.selectedSource.displayName}"
                        )
                    }
                    items(searchState.tracks, key = { "st_${it.id}" }) { track ->
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            TrackRowItem(
                                track = track,
                                isCurrent = playbackState.currentTrack?.id == track.id,
                                isPlaying = playbackState.isPlaying,
                                isLiked = isTrackLiked(track.id),
                                showProviderBadge = true,
                                onClick = { onPlayTrack(track, searchState.tracks) },
                                onToggleLike = { onToggleLike(track) },
                                onPlayNext = { onPlayNext(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onAddToPlaylist = { onAddToPlaylist(track) },
                                onOpenArtist = onOpenArtist
                            )
                        }
                    }

                    if (searchState.hasMore) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                OutlinedButton(
                                    onClick = onLoadMore,
                                    enabled = !searchState.isLoadingMore,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("search_load_more_button")
                                ) {
                                    if (searchState.isLoadingMore) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Loading more...")
                                    } else {
                                        Text("Load More Results")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
