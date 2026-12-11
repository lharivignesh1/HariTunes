package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.firebase.PlaybackHistoryDoc
import com.example.data.music.CuratedArtist
import com.example.data.music.HariCatalog
import com.example.data.music.Track
import com.example.player.PlaybackUiState
import com.example.ui.components.AnimatedEqualizerBars
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassChip
import com.example.ui.components.HariLogoBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerGlassBlock
import com.example.ui.components.TrackArtwork
import com.example.ui.components.TrackRowItem
import com.example.ui.components.TrackSquareCard
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.HariGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalHariGlass
import com.example.viewmodel.HomeUiState
import java.util.Calendar

@Composable
fun HomeScreen(
    displayName: String,
    homeState: HomeUiState,
    playbackState: PlaybackUiState,
    recentHistory: List<PlaybackHistoryDoc>,
    isTrackLiked: (String) -> Boolean,
    onSelectLanguage: (String) -> Unit,
    onRetry: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenArtist: (CuratedArtist) -> Unit,
    onOpenArtistByName: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenInsights: () -> Unit,
    historyToTrack: (PlaybackHistoryDoc) -> Track,
    bottomPadding: Dp
) {
    val glass = LocalHariGlass.current
    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Late night vibes"
        }
    }

    val langConfig = remember(homeState.selectedLanguage) {
        HariCatalog.homeConfigForLanguage(homeState.selectedLanguage)
    }
    val distinctRecent = remember(recentHistory) {
        recentHistory.distinctBy { it.songId }.take(10)
    }
    val recentTracks = remember(distinctRecent) {
        distinctRecent.map(historyToTrack)
    }
    val quickPicks = remember(homeState.selectedLanguage, homeState.trendingSongs, homeState.topCharts, recentTracks) {
        val matchingRecent = recentTracks.filter {
            it.language.equals(homeState.selectedLanguage, ignoreCase = true)
        }
        val languagePool = (homeState.trendingSongs.drop(1) + homeState.topCharts + homeState.madeForYou)
            .distinctBy { it.id }
        val source = if (languagePool.isNotEmpty()) {
            (matchingRecent.take(2) + languagePool).distinctBy { it.id }
        } else {
            recentTracks
        }
        source.take(4)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_screen"),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Brand & Profile Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HariLogoBadge(size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greeting.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = HariGold
                    )
                    Text(
                        text = displayName.substringBefore(" "),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = glass.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(glass.cardFill)
                        .background(Brush.linearGradient(listOf(glass.sheenTop, Color.Transparent)))
                        .border(
                            1.dp,
                            Brush.linearGradient(listOf(glass.rimTop, HariGold.copy(alpha = 0.52f))),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(
                        onClick = onOpenInsights,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("open_insights_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoGraph,
                            contentDescription = "Music Statistics & Hari Wrapped",
                            tint = HariGold,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(glass.cardFill)
                        .background(Brush.linearGradient(listOf(glass.sheenTop, Color.Transparent)))
                        .border(
                            1.dp,
                            Brush.linearGradient(listOf(glass.rimTop, glass.rimBottom)),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("open_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Settings & Profile",
                            tint = glass.textPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }

        // Frosted Glass Search Lens
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("home_search_bar"),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                onClick = onOpenSearch
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Search songs, artists, albums, podcasts...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Regional Language Selector
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(HariCatalog.regionalLanguages) { lang ->
                    GlassChip(
                        label = lang,
                        selected = homeState.selectedLanguage.equals(lang, ignoreCase = true),
                        onClick = { onSelectLanguage(lang) }
                    )
                }
            }
        }

        // Loading Skeleton / Error States
        if (homeState.isLoading && homeState.trendingSongs.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ShimmerGlassBlock(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(172.dp),
                        cornerRadius = 26.dp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ShimmerGlassBlock(
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp),
                            cornerRadius = 16.dp
                        )
                        ShimmerGlassBlock(
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp),
                            cornerRadius = 16.dp
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        repeat(2) {
                            ShimmerGlassBlock(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(190.dp),
                                cornerRadius = 20.dp
                            )
                        }
                    }
                    Text(
                        text = "Tuning ${homeState.selectedLanguage} live streams...",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = glass.textSecondary
                    )
                }
            }
        } else if (homeState.errorMessage != null && homeState.trendingSongs.isEmpty()) {
            item {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    cornerRadius = 22.dp,
                    borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = homeState.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = glass.textPrimary
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Retry Connection")
                        }
                    }
                }
            }
        }

        // Featured Hero Banner
        homeState.featuredBanner?.let { hero ->
            item {
                FeaturedHeroBanner(
                    track = hero,
                    language = homeState.selectedLanguage,
                    onPlayNow = { onPlayTrack(hero, homeState.trendingSongs) },
                    onQueue = { onAddToQueue(hero) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        // 2-Column Quick Picks Grid tailored to selected language
        if (quickPicks.size >= 2) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val rows = quickPicks.chunked(2)
                    val queueSource = homeState.trendingSongs.ifEmpty { quickPicks }
                    rows.forEach { rowTracks ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowTracks.forEach { track ->
                                QuickPickGlassTile(
                                    track = track,
                                    isCurrent = playbackState.currentTrack?.id == track.id,
                                    isPlaying = playbackState.isPlaying,
                                    onClick = { onPlayTrack(track, queueSource) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowTracks.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Continue Listening / Recently Played
        if (recentTracks.isNotEmpty()) {
            item {
                Column {
                    SectionHeader(
                        title = "Continue Listening",
                        subtitle = "Synced across your Hari Tunes account"
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(recentTracks, key = { "recent_${it.id}" }) { track ->
                            TrackSquareCard(
                                track = track,
                                isCurrent = playbackState.currentTrack?.id == track.id,
                                isPlaying = playbackState.isPlaying,
                                onClick = { onPlayTrack(track, recentTracks) }
                            )
                        }
                    }
                }
            }
        }

        // Dynamic Language Artists Spotlight
        item {
            Column {
                SectionHeader(
                    title = langConfig.artistSectionTitle,
                    subtitle = langConfig.artistSectionSubtitle
                )
                Spacer(Modifier.height(4.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(langConfig.artists, key = { "${homeState.selectedLanguage}_${it.name}" }) { artist ->
                        ArtistSpotlightCard(artist = artist, onClick = { onOpenArtist(artist) })
                    }
                }
            }
        }

        // Trending Songs
        if (homeState.trendingSongs.isNotEmpty()) {
            item {
                Column {
                    SectionHeader(
                        title = "Trending in ${homeState.selectedLanguage}",
                        subtitle = "Top ${homeState.selectedLanguage} live streams right now"
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(homeState.trendingSongs, key = { "trend_${homeState.selectedLanguage}_${it.id}" }) { track ->
                            TrackSquareCard(
                                track = track,
                                isCurrent = playbackState.currentTrack?.id == track.id,
                                isPlaying = playbackState.isPlaying,
                                onClick = { onPlayTrack(track, homeState.trendingSongs) }
                            )
                        }
                    }
                }
            }
        }

        // Made For You
        if (homeState.madeForYou.isNotEmpty()) {
            item {
                Column {
                    SectionHeader(
                        title = "Made For You • ${homeState.selectedLanguage}",
                        subtitle = "Curated around top ${homeState.selectedLanguage} voices"
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(homeState.madeForYou, key = { "mfy_${homeState.selectedLanguage}_${it.id}" }) { track ->
                            TrackSquareCard(
                                track = track,
                                isCurrent = playbackState.currentTrack?.id == track.id,
                                isPlaying = playbackState.isPlaying,
                                onClick = { onPlayTrack(track, homeState.madeForYou) }
                            )
                        }
                    }
                }
            }
        }

        // New Releases
        if (homeState.newReleases.isNotEmpty()) {
            item {
                Column {
                    SectionHeader(
                        title = "New Releases in ${homeState.selectedLanguage}",
                        subtitle = "Fresh ${homeState.selectedLanguage} arrivals & Release Radar"
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(homeState.newReleases, key = { "new_${homeState.selectedLanguage}_${it.id}" }) { track ->
                            TrackSquareCard(
                                track = track,
                                isCurrent = playbackState.currentTrack?.id == track.id,
                                isPlaying = playbackState.isPlaying,
                                onClick = { onPlayTrack(track, homeState.newReleases) }
                            )
                        }
                    }
                }
            }
        }

        // Language Daily Mix
        if (homeState.dailyMix.isNotEmpty()) {
            item {
                Column {
                    SectionHeader(
                        title = "${homeState.selectedLanguage} Daily Mix",
                        subtitle = "Essential ${homeState.selectedLanguage} hits & melodies"
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(homeState.dailyMix, key = { "mix_${homeState.selectedLanguage}_${it.id}" }) { track ->
                            TrackSquareCard(
                                track = track,
                                isCurrent = playbackState.currentTrack?.id == track.id,
                                isPlaying = playbackState.isPlaying,
                                onClick = { onPlayTrack(track, homeState.dailyMix) }
                            )
                        }
                    }
                }
            }
        }

        // Top Charts Vertical List
        if (homeState.topCharts.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Top ${homeState.selectedLanguage} Charts",
                    subtitle = "Tap any ${homeState.selectedLanguage} song to stream immediately"
                )
            }
            items(homeState.topCharts.take(8), key = { "chart_${homeState.selectedLanguage}_${it.id}" }) { track ->
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    TrackRowItem(
                        track = track,
                        isCurrent = playbackState.currentTrack?.id == track.id,
                        isPlaying = playbackState.isPlaying,
                        isLiked = isTrackLiked(track.id),
                        onClick = { onPlayTrack(track, homeState.topCharts) },
                        onToggleLike = { onToggleLike(track) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) },
                        onOpenArtist = onOpenArtistByName
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickPickGlassTile(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalHariGlass.current
    GlassCard(
        modifier = modifier.height(62.dp),
        cornerRadius = 14.dp,
        fillColor = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = if (glass.isDark) 0.26f else 0.14f) else glass.cardFill,
        borderColor = if (isCurrent) HariGold.copy(alpha = 0.65f) else glass.border,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center) {
                TrackArtwork(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    size = 46.dp,
                    cornerRadius = 10.dp
                )
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.48f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedEqualizerBars(isPlaying = isPlaying, color = HariGold)
                    }
                }
            }
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isCurrent) HariGold else glass.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FeaturedHeroBanner(
    track: Track,
    language: String,
    onPlayNow: () -> Unit,
    onQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalHariGlass.current
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (glass.isDark) Color(0xFF0A0E1E) else Color(0xFFEAF0FA))
            .clickable(onClick = onPlayNow)
    ) {
        // Soft ultra-downsampled album art refracting smoothly behind the frosted glass pane (zero RenderEffect GPU stall)
        if (track.artworkUrl.isNotBlank()) {
            val ctx = LocalContext.current
            val blurredModel = remember(track.artworkUrl, ctx) {
                ImageRequest.Builder(ctx)
                    .data(track.artworkUrl)
                    .size(24, 24)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = blurredModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
        // Translucent frosted glass veil + diagonal reflection sheen
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.linearGradient(
                        if (glass.isDark) {
                            listOf(
                                Color(0xB8090D1C),
                                ElectricViolet.copy(alpha = 0.28f),
                                Color(0xCC090D1C)
                            )
                        } else {
                            listOf(
                                Color(0xD9FFFFFF),
                                ElectricViolet.copy(alpha = 0.14f),
                                Color(0xE0F4F8FF)
                            )
                        }
                    )
                )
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
                        start = Offset(24.dp.toPx(), 1.dp.toPx()),
                        end = Offset(size.width - 24.dp.toPx(), 1.dp.toPx()),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                .border(
                    BorderStroke(
                        1.1.dp,
                        Brush.linearGradient(
                            listOf(
                                glass.rimTop,
                                HariGold.copy(alpha = 0.52f),
                                CyberBlue.copy(alpha = 0.40f)
                            )
                        )
                    ),
                    shape
                )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArtwork(
                url = track.artworkUrl,
                contentDescription = track.title,
                size = 104.dp,
                cornerRadius = 18.dp,
                modifier = Modifier.border(
                    1.dp,
                    Brush.linearGradient(listOf(glass.rimTop, glass.rimBottom)),
                    RoundedCornerShape(18.dp)
                )
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Surface(
                    shape = CircleShape,
                    color = if (glass.isDark) Color.White.copy(alpha = 0.12f) else HariGold.copy(alpha = 0.16f),
                    border = BorderStroke(0.8.dp, if (glass.isDark) Color.White.copy(alpha = 0.34f) else HariGold.copy(alpha = 0.48f))
                ) {
                    Text(
                        text = "FEATURED • ${language.uppercase()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = if (glass.isDark) HariGold else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = glass.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onPlayNow,
                        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 6.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HariGold,
                            contentColor = Color(0xFF141004)
                        ),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Play Now",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    Surface(
                        onClick = onQueue,
                        shape = CircleShape,
                        color = if (glass.isDark) Color.White.copy(alpha = 0.14f) else glass.cardFill,
                        border = BorderStroke(1.dp, Brush.linearGradient(listOf(glass.rimTop, glass.rimBottom))),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = "Add featured song to queue",
                                tint = glass.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistSpotlightCard(
    artist: CuratedArtist,
    onClick: () -> Unit
) {
    val glass = LocalHariGlass.current
    val accent = Color(artist.accentHex)
    GlassCard(
        modifier = Modifier.width(134.dp),
        cornerRadius = 18.dp,
        borderColor = accent.copy(alpha = 0.45f),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
        onClick = onClick
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.90f), accent.copy(alpha = 0.38f))
                        )
                    )
                    .border(1.5.dp, accent.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                val initials = artist.name
                    .split(" ")
                    .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                    .take(2)
                    .joinToString("")
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = glass.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = artist.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = glass.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
