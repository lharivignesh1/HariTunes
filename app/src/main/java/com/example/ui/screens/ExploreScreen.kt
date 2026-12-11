package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.music.ExploreCategory
import com.example.data.music.HariCatalog
import com.example.data.music.PodcastShow
import com.example.data.music.Track
import com.example.player.PlaybackUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerGlassBlock
import com.example.ui.components.TrackArtwork
import com.example.ui.components.TrackRowItem
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.HariGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalHariGlass
import com.example.viewmodel.ExploreUiState

@Composable
fun ExploreScreen(
    exploreState: ExploreUiState,
    playbackState: PlaybackUiState,
    isTrackLiked: (String) -> Boolean,
    onSelectCategory: (ExploreCategory) -> Unit,
    onSearchPodcasts: (String) -> Unit,
    onOpenPodcastShow: (PodcastShow) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenArtist: (String) -> Unit,
    bottomPadding: Dp
) {
    val glass = LocalHariGlass.current
    var podcastInput by remember { mutableStateOf(exploreState.podcastQuery) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("explore_screen"),
        contentPadding = PaddingValues(top = 14.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(
                    text = "DISCOVER • LIVE CATALOGUE",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = HariGold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Explore & Discover",
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                    color = glass.textPrimary
                )
                Text(
                    text = "Moods, genres, regional classics & live RSS podcasts",
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.textSecondary
                )
            }
        }

        // Mood & Genre Category Cards
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(HariCatalog.exploreCategories, key = { it.id }) { cat ->
                    ExploreCategoryCard(
                        category = cat,
                        selected = exploreState.selectedCategory.id == cat.id,
                        onClick = { onSelectCategory(cat) }
                    )
                }
            }
        }

        // Selected Category Live Tracks
        item {
            SectionHeader(
                title = exploreState.selectedCategory.title,
                subtitle = exploreState.selectedCategory.subtitle
            )
        }

        if (exploreState.isLoadingCategory) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    repeat(4) {
                        ShimmerGlassBlock(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(70.dp),
                            cornerRadius = 18.dp
                        )
                    }
                }
            }
        } else if (exploreState.categoryTracks.isEmpty()) {
            item {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = exploreState.errorMessage ?: "Select a category above to stream live tracks.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.textSecondary
                    )
                }
            }
        } else {
            items(exploreState.categoryTracks.take(10), key = { "exp_${it.id}" }) { track ->
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    TrackRowItem(
                        track = track,
                        isCurrent = playbackState.currentTrack?.id == track.id,
                        isPlaying = playbackState.isPlaying,
                        isLiked = isTrackLiked(track.id),
                        onClick = { onPlayTrack(track, exploreState.categoryTracks) },
                        onToggleLike = { onToggleLike(track) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) },
                        onOpenArtist = onOpenArtist
                    )
                }
            }
        }

        // Authorized Podcast Directory & RSS Streaming
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Podcasts & Audio Shows",
                subtitle = "Powered by live public RSS feeds & iTunes Podcast Directory"
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = podcastInput,
                    onValueChange = { podcastInput = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("podcast_search_input"),
                    placeholder = { Text("Search podcasts (e.g. music, tech, tamil)") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Podcasts,
                            contentDescription = null,
                            tint = CyberBlue
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { onSearchPodcasts(podcastInput) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "Search podcasts",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                )
            }
        }

        if (exploreState.isLoadingPodcasts) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(3) {
                        ShimmerGlassBlock(
                            modifier = Modifier
                                .width(168.dp)
                                .height(220.dp),
                            cornerRadius = 20.dp
                        )
                    }
                }
            }
        } else {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(exploreState.podcastShows, key = { it.id }) { show ->
                        GlassCard(
                            modifier = Modifier.width(168.dp),
                            cornerRadius = 20.dp,
                            contentPadding = PaddingValues(10.dp),
                            onClick = { onOpenPodcastShow(show) }
                        ) {
                            Column {
                                Box {
                                    TrackArtwork(
                                        url = show.artworkUrl,
                                        contentDescription = show.title,
                                        size = 148.dp,
                                        cornerRadius = 15.dp
                                    )
                                    val badgeLabel = show.genre.ifBlank { "RSS SHOW" }
                                    Surface(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.Black.copy(alpha = 0.62f)
                                    ) {
                                        Text(
                                            text = badgeLabel.uppercase().take(12),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                            color = HariGold,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(7.dp)
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(ElectricViolet, CyberBlue)))
                                            .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Podcasts,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(9.dp))
                                Text(
                                    text = show.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = glass.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = show.author,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreCategoryCard(
    category: ExploreCategory,
    selected: Boolean,
    onClick: () -> Unit
) {
    val glass = LocalHariGlass.current
    val accent = Color(category.accentHex)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cat_scale"
    )
    val shape = RoundedCornerShape(20.dp)

    Box(
        modifier = Modifier
            .scale(scale)
            .width(164.dp)
            .height(92.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = if (selected) 0.90f else if (glass.isDark) 0.34f else 0.24f),
                        accent.copy(alpha = if (selected) 0.52f else if (glass.isDark) 0.14f else 0.10f)
                    )
                )
            )
            .drawBehind {
                drawCircle(
                    color = Color.White.copy(alpha = if (selected) 0.22f else 0.10f),
                    radius = size.height * 0.65f,
                    center = Offset(size.width * 0.92f, size.height * 0.15f)
                )
            }
            .border(
                BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    brush = if (selected) {
                        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.85f), HariGold.copy(alpha = 0.7f)))
                    } else {
                        Brush.linearGradient(listOf(glass.border, accent.copy(alpha = 0.35f)))
                    }
                ),
                shape = shape
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(13.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (selected) HariGold else accent)
                )
                if (selected) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.28f)
                    ) {
                        Text(
                            text = "LIVE",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Column {
                Text(
                    text = category.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (selected || glass.isDark) Color.White else glass.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = category.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected || glass.isDark) Color.White.copy(alpha = 0.86f) else glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
