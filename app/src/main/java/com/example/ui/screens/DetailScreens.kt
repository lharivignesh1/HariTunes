package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import com.example.data.firebase.PlaylistTrackDoc
import com.example.data.firebase.UserPlaylistDoc
import com.example.data.local.HariThemeMode
import com.example.data.local.PlayerSettingsState
import com.example.data.music.ApiHealthStatus
import com.example.data.music.HariCatalog
import com.example.data.music.JioSaavnApiClient
import com.example.data.music.PodcastEpisode
import com.example.data.music.ProviderStatus
import com.example.data.music.Track
import com.example.player.PlaybackUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassChip
import com.example.ui.components.HariLogoBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.TrackArtwork
import com.example.ui.components.TrackRowItem
import com.example.ui.components.formatDurationSeconds
import com.example.ui.components.shareText
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.HariGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalHariGlass
import com.example.viewmodel.ArtistDetailState
import com.example.viewmodel.ListeningInsights
import com.example.viewmodel.PodcastDetailState

@Composable
fun ArtistDetailScreen(
    state: ArtistDetailState,
    playbackState: PlaybackUiState,
    isFollowing: Boolean,
    isTrackLiked: (String) -> Boolean,
    onBack: () -> Unit,
    onToggleFollow: (String, String) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    bottomPadding: Dp
) {
    BackHandler(onBack = onBack)
    val glass = LocalHariGlass.current
    val heroArt = state.tracks.firstOrNull()?.artworkUrl.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = glass.textPrimary)
                }
                Text(state.artistName, style = MaterialTheme.typography.titleLarge, color = glass.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 22.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrackArtwork(url = heroArt, contentDescription = state.artistName, size = 84.dp, cornerRadius = 42.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(state.artistName, style = MaterialTheme.typography.headlineMedium, color = glass.textPrimary)
                        Text(state.subtitle, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (state.tracks.isNotEmpty()) onPlayTrack(state.tracks.first(), state.tracks)
                                },
                                enabled = state.tracks.isNotEmpty(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Filled.PlayArrow, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Radio")
                            }
                            OutlinedButton(
                                onClick = { onToggleFollow(state.artistName, heroArt) },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(if (isFollowing) "Following" else "Follow")
                            }
                        }
                    }
                }
            }
        }
        if (state.isLoading) {
            item {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else {
            items(state.tracks, key = { "art_${it.id}" }) { track ->
                Box(Modifier.padding(horizontal = 16.dp)) {
                    TrackRowItem(
                        track = track,
                        isCurrent = playbackState.currentTrack?.id == track.id,
                        isPlaying = playbackState.isPlaying,
                        isLiked = isTrackLiked(track.id),
                        onClick = { onPlayTrack(track, state.tracks) },
                        onToggleLike = { onToggleLike(track) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) }
                    )
                }
            }
        }
    }
}

@Composable
fun PlaylistDetailScreen(
    playlist: UserPlaylistDoc,
    tracks: List<PlaylistTrackDoc>,
    playbackState: PlaybackUiState,
    toTrack: (PlaylistTrackDoc) -> Track,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onRenameUpdate: (String, String, String, String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRemoveTrack: (UserPlaylistDoc, String) -> Unit,
    onMoveTrack: (String, List<PlaylistTrackDoc>, Int, Int) -> Unit,
    bottomPadding: Dp
) {
    BackHandler(onBack = onBack)
    val glass = LocalHariGlass.current
    val context = LocalContext.current
    var searchInPlaylist by remember { mutableStateOf("") }
    var showEditDialog by remember { mutableStateOf(false) }

    val filteredDocs = tracks.filter {
        searchInPlaylist.isBlank() ||
            it.title.contains(searchInPlaylist, true) ||
            it.artist.contains(searchInPlaylist, true)
    }
    val playableList = filteredDocs.map(toTrack)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = glass.textPrimary)
                }
                Text(playlist.name, style = MaterialTheme.typography.titleLarge, color = glass.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = {
                    shareText(context, "Share Playlist", "Check out my Hari Tunes playlist: \"${playlist.name}\" (${tracks.size} songs)")
                }) {
                    Icon(Icons.Filled.Share, contentDescription = "Share playlist", tint = glass.textPrimary)
                }
                IconButton(onClick = { showEditDialog = true }) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit playlist", tint = glass.textPrimary)
                }
                IconButton(onClick = {
                    onDeletePlaylist(playlist.id)
                    onBack()
                }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete playlist", tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 20.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(playlist.description.ifBlank { "Custom Hari Tunes Playlist" }, style = MaterialTheme.typography.bodyMedium, color = glass.textSecondary)
                    Text("${tracks.size} songs • ${playlist.visibility}", style = MaterialTheme.typography.labelSmall, color = HariGold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { if (playableList.isNotEmpty()) onPlayTrack(playableList.first(), playableList) },
                            enabled = playableList.isNotEmpty()
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play All")
                        }
                        OutlinedButton(
                            onClick = {
                                if (playableList.isNotEmpty()) {
                                    val shuf = playableList.shuffled()
                                    onPlayTrack(shuf.first(), shuf)
                                }
                            },
                            enabled = playableList.isNotEmpty()
                        ) {
                            Icon(Icons.Filled.Shuffle, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Shuffle")
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchInPlaylist,
                onValueChange = { searchInPlaylist = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Search within playlist...") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp)
            )
        }

        itemsIndexed(filteredDocs, key = { _, doc -> doc.id }) { idx, doc ->
            val track = toTrack(doc)
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                cornerRadius = 14.dp,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                onClick = { onPlayTrack(track, playableList) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrackArtwork(url = track.artworkUrl, contentDescription = track.title, size = 46.dp, cornerRadius = 10.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleSmall, color = if (playbackState.currentTrack?.id == track.id) MaterialTheme.colorScheme.primary else glass.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (searchInPlaylist.isBlank() && idx > 0) {
                        IconButton(onClick = { onMoveTrack(playlist.id, tracks, idx, idx - 1) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.KeyboardArrowUp, "Move up", modifier = Modifier.size(18.dp))
                        }
                    }
                    if (searchInPlaylist.isBlank() && idx < tracks.lastIndex) {
                        IconButton(onClick = { onMoveTrack(playlist.id, tracks, idx, idx + 1) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.KeyboardArrowDown, "Move down", modifier = Modifier.size(18.dp))
                        }
                    }
                    IconButton(onClick = { onRemoveTrack(playlist, doc.id) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Delete, "Remove from playlist", modifier = Modifier.size(18.dp), tint = glass.textSecondary)
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        var name by remember { mutableStateOf(playlist.name) }
        var desc by remember { mutableStateOf(playlist.description) }
        var folder by remember { mutableStateOf(playlist.folder) }
        var isPublic by remember { mutableStateOf(playlist.visibility == "PUBLIC") }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                    OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text("Folder") }, singleLine = true)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Public Playlist")
                        Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onRenameUpdate(playlist.id, name, desc, if (isPublic) "PUBLIC" else "PRIVATE", folder)
                    showEditDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEditDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun PodcastDetailScreen(
    state: PodcastDetailState,
    onBack: () -> Unit,
    onPlayEpisode: (PodcastEpisode, List<PodcastEpisode>) -> Unit,
    bottomPadding: Dp
) {
    BackHandler(onBack = onBack)
    val glass = LocalHariGlass.current
    val show = state.show ?: return

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = glass.textPrimary)
                }
                Text("Podcast Show", style = MaterialTheme.typography.titleLarge, color = glass.textPrimary)
            }
        }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 20.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrackArtwork(url = show.artworkUrl, contentDescription = show.title, size = 84.dp, cornerRadius = 16.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(show.title, style = MaterialTheme.typography.titleLarge, color = glass.textPrimary)
                        Text(show.author, style = MaterialTheme.typography.bodyMedium, color = glass.textSecondary)
                        Text("${show.genre} • Live RSS Feed", style = MaterialTheme.typography.labelSmall, color = CyberBlue)
                    }
                }
            }
        }
        if (state.isLoading) {
            item {
                Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (state.episodes.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(state.errorMessage ?: "No playable audio episodes found in RSS feed.", color = glass.textSecondary)
                }
            }
        } else {
            items(state.episodes, key = { it.id }) { ep ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    cornerRadius = 16.dp,
                    onClick = { onPlayEpisode(ep, state.episodes) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ep.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = glass.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (ep.description.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(ep.description, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${ep.pubDate} ${if (ep.durationSec > 0) "• ${formatDurationSeconds(ep.durationSec)}" else ""}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = HariGold
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Play episode", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
fun MusicInsightsScreen(
    insights: ListeningInsights,
    onBack: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    bottomPadding: Dp
) {
    BackHandler(onBack = onBack)
    val glass = LocalHariGlass.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("insights_screen"),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = glass.textPrimary)
                }
                Text("HARI WRAPPED & Insights", style = MaterialTheme.typography.titleLarge, color = glass.textPrimary)
            }
        }

        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                cornerRadius = 24.dp,
                borderColor = HariGold.copy(alpha = 0.6f)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("YOUR SOUND PERSONA", style = MaterialTheme.typography.labelSmall, color = HariGold)
                    Text(insights.topVibeLabel, style = MaterialTheme.typography.headlineLarge, color = glass.textPrimary)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatMetric("${insights.totalListeningMinutes}", "Minutes")
                        StatMetric("${insights.totalPlays}", "Tracks Played")
                        StatMetric("${insights.streakDays}d", "Streak")
                    }
                }
            }
        }

        if (insights.languageDistribution.isNotEmpty()) {
            item {
                SectionHeader(title = "Language Distribution")
                GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        insights.languageDistribution.forEach { (lang, fraction) ->
                            Column {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(lang, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                                    Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = CyberBlue)
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        if (insights.topArtists.isNotEmpty()) {
            item {
                SectionHeader(title = "Top Artists")
                GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        insights.topArtists.forEachIndexed { i, (artist, plays) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("#${i + 1}  $artist", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                                Text("$plays plays", style = MaterialTheme.typography.labelSmall, color = HariGold)
                            }
                        }
                    }
                }
            }
        }

        if (insights.topTracks.isNotEmpty()) {
            item { SectionHeader(title = "Most Played Tracks") }
            items(insights.topTracks) { (track, count) ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    cornerRadius = 14.dp,
                    onClick = { onPlayTrack(track) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TrackArtwork(url = track.artworkUrl, contentDescription = track.title, size = 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleSmall, color = glass.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary, maxLines = 1)
                        }
                        Text("$count×", style = MaterialTheme.typography.labelLarge, color = HariGold)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMetric(value: String, label: String) {
    val glass = LocalHariGlass.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMonoFamily), color = glass.textPrimary)
        Text(label, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
    }
}

@Composable
fun SettingsScreen(
    displayName: String,
    email: String,
    settings: PlayerSettingsState,
    apiHealth: ApiHealthStatus,
    cacheSummary: String,
    providerStatuses: List<ProviderStatus> = emptyList(),
    spotifyAuthenticated: Boolean = false,
    onConnectSpotify: () -> Unit = {},
    onDisconnectSpotify: () -> Unit = {},
    onBack: () -> Unit,
    onSetThemeMode: (HariThemeMode) -> Unit,
    onSetQuality: (String) -> Unit,
    onSetLanguage: (String) -> Unit,
    onSetAutoplay: (Boolean) -> Unit,
    onSetCrossfade: (Int) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onClearCache: () -> Unit,
    onClearSearchHistory: () -> Unit,
    onClearPlaybackHistory: () -> Unit,
    onSignOut: () -> Unit,
    bottomPadding: Dp
) {
    BackHandler(onBack = onBack)
    val glass = LocalHariGlass.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("settings_screen"),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = glass.textPrimary)
                }
                Text("Settings & Profile", style = MaterialTheme.typography.titleLarge, color = glass.textPrimary)
            }
        }

        // Account & Cloud Sync
        item {
            GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 20.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HariLogoBadge(size = 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(displayName, style = MaterialTheme.typography.titleMedium, color = glass.textPrimary)
                        Text(email, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                        Text("Cloud Sync Active (Firestore)", style = MaterialTheme.typography.labelSmall, color = Color(0xFF10B981))
                    }
                    IconButton(onClick = onSignOut, modifier = Modifier.testTag("sign_out_button")) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // Appearance: Three Theme Modes
        item {
            SectionHeader(title = "Appearance", subtitle = "Instant glassmorphism theme switching")
            GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 18.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        HariThemeMode.DARK_GLASS to "Dark Glass",
                        HariThemeMode.LIGHT_GLASS to "Light Glass",
                        HariThemeMode.SYSTEM to "System"
                    ).forEach { (mode, label) ->
                        GlassChip(
                            label = label,
                            selected = settings.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            modifier = Modifier.weight(1f).testTag("theme_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Playback Preferences
        item {
            SectionHeader(title = "Playback & Streaming")
            GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Preferred Stream Quality", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(JioSaavnApiClient.QUALITY_PRIORITY) { q ->
                            GlassChip(label = q, selected = settings.preferredQuality == q, onClick = { onSetQuality(q) })
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Smart Autoplay", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                            Text("Queue similar songs automatically when playlist ends", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                        }
                        Switch(checked = settings.autoplayEnabled, onCheckedChange = onSetAutoplay)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Crossfade (${settings.crossfadeSeconds}s)", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary, modifier = Modifier.width(120.dp))
                        Slider(
                            value = settings.crossfadeSeconds.toFloat(),
                            onValueChange = { onSetCrossfade(it.toInt()) },
                            valueRange = 0f..12f,
                            steps = 11,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text("Playback Speed (${String.format("%.2fx", settings.playbackSpeed)})", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)) { spd ->
                            GlassChip(
                                label = "${spd}x",
                                selected = kotlin.math.abs(settings.playbackSpeed - spd) < 0.05f,
                                onClick = { onSetSpeed(spd) }
                            )
                        }
                    }
                }
            }
        }

        // Primary Regional Language
        item {
            SectionHeader(title = "Personalisation")
            GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Primary Music Language", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(HariCatalog.regionalLanguages) { lang ->
                            GlassChip(label = lang, selected = settings.preferredLanguage == lang, onClick = { onSetLanguage(lang) })
                        }
                    }
                }
            }
        }

        // API Health & Storage
        item {
            SectionHeader(title = "API Health & Storage")
            GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Active Endpoint: ${apiHealth.activeEndpoint}", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
                    Text(
                        text = "Network: ${if (apiHealth.networkConnected) "Online" else "Offline"} • Latency: ${apiHealth.lastLatencyMs}ms",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = if (apiHealth.networkConnected) Color(0xFF10B981) else MaterialTheme.colorScheme.error
                    )
                    Text(cacheSummary, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onClearCache) { Text("Clear Cache") }
                        OutlinedButton(onClick = onClearSearchHistory) { Text("Clear Search") }
                    }
                    TextButton(
                        onClick = onClearPlaybackHistory,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text("Clear Listening History") }
                }
            }
        }

        // Multi-Source Music Providers & Spotify OAuth Status
        if (providerStatuses.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Music Providers & APIs",
                    subtitle = "Multi-source discovery, metadata & lyrics integrations"
                )
                GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        providerStatuses.forEach { status ->
                            val badgeColor = when {
                                !status.enabled -> glass.textSecondary
                                status.requiresUserAuth && status.authenticated -> Color(0xFF10B981)
                                !status.requiresCredentials -> Color(0xFF10B981)
                                status.configured -> HariGold
                                else -> glass.textSecondary
                            }
                            val badgeText = when {
                                !status.enabled -> "Disabled"
                                status.requiresUserAuth && status.authenticated -> "Connected"
                                !status.requiresCredentials -> "Active"
                                status.configured && status.requiresUserAuth -> "Sign-In Needed"
                                status.configured -> "Configured"
                                else -> "Needs Secret"
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${status.name} • ${status.category}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = glass.textPrimary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = badgeColor.copy(alpha = 0.16f),
                                        border = BorderStroke(0.7.dp, badgeColor.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                            color = badgeColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = status.statusDetail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.textSecondary
                                )
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (spotifyAuthenticated) {
                                OutlinedButton(
                                    onClick = onDisconnectSpotify,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("spotify_disconnect_button")
                                ) {
                                    Text("Disconnect Spotify OAuth")
                                }
                            } else {
                                Button(
                                    onClick = onConnectSpotify,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF1DB954),
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("spotify_connect_button")
                                ) {
                                    Text("Connect Spotify (OAuth PKCE)", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // About Hari Tunes
        item {
            SectionHeader(title = "About Hari Tunes")
            GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), cornerRadius = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Hari Tunes v1.0", style = MaterialTheme.typography.titleMedium, color = HariGold)
                    Text(
                        text = "Multi-source glassmorphism music platform integrating JioSaavn, Audius, Jamendo, Spotify metadata, YouTube official embed, Internet Archive, MusicBrainz, and LRCLIB synced lyrics.",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary
                    )
                }
            }
        }
    }
}
