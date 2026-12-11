package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.firebase.FollowedArtistDoc
import com.example.data.firebase.LikedSongDoc
import com.example.data.firebase.PlaybackHistoryDoc
import com.example.data.firebase.UserPlaylistDoc
import com.example.data.music.Track
import com.example.player.PlaybackUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassChip
import com.example.ui.components.TrackArtwork
import com.example.ui.components.TrackRowItem
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.HariGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalHariGlass

private enum class LibraryTab(val label: String) {
    LIKED("Liked Songs"),
    PLAYLISTS("Playlists"),
    HISTORY("History"),
    ARTISTS("Artists"),
    LOCAL("Local Music")
}

@Composable
fun LibraryScreen(
    likedSongs: List<LikedSongDoc>,
    playlists: List<UserPlaylistDoc>,
    history: List<PlaybackHistoryDoc>,
    followedArtists: List<FollowedArtistDoc>,
    localTracks: List<Track>,
    playbackState: PlaybackUiState,
    isTrackLiked: (String) -> Boolean,
    likedDocToTrack: (LikedSongDoc) -> Track,
    historyDocToTrack: (PlaybackHistoryDoc) -> Track,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onCreatePlaylist: (String, String, String, String) -> Unit,
    onOpenPlaylist: (UserPlaylistDoc) -> Unit,
    onOpenArtist: (String) -> Unit,
    onUnfollowArtist: (String) -> Unit,
    onImportLocalUris: (List<android.net.Uri>) -> Unit,
    onRemoveLocalTrack: (String) -> Unit,
    onOpenInsights: () -> Unit,
    bottomPadding: Dp
) {
    val glass = LocalHariGlass.current
    var activeTab by remember { mutableStateOf(LibraryTab.LIKED) }
    var filterQuery by remember { mutableStateOf("") }
    var sortByTitle by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val localAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris -> if (uris.isNotEmpty()) onImportLocalUris(uris) }
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_screen"),
        contentPadding = PaddingValues(top = 14.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CLOUD SYNCED",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = HariGold
                    )
                    Text(
                        text = "Your Library",
                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                        color = glass.textPrimary
                    )
                    Text(
                        text = "Playlists, favourites & device audio",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                    CyberBlue.copy(alpha = 0.18f)
                                )
                            )
                        )
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("create_playlist_button")
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "Create playlist",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Hari Wrapped Quick Hero Card
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                cornerRadius = 22.dp,
                fillColor = ElectricViolet.copy(alpha = if (glass.isDark) 0.20f else 0.11f),
                borderColor = HariGold.copy(alpha = 0.62f),
                contentPadding = PaddingValues(15.dp),
                onClick = onOpenInsights
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Brush.linearGradient(listOf(HariGold, ElectricViolet))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.AutoGraph,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "HARI WRAPPED",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = glass.textPrimary
                            )
                            Text(
                                text = "Listening insights, top artists & vibes",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "View Hari Wrapped",
                            tint = HariGold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LibraryStatPill(label = "PLAYS", value = "${history.size}", modifier = Modifier.weight(1f))
                        LibraryStatPill(label = "LIKED", value = "${likedSongs.size}", modifier = Modifier.weight(1f))
                        LibraryStatPill(label = "LISTS", value = "${playlists.size}", modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Tabs
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(LibraryTab.entries) { tab ->
                    GlassChip(
                        label = tab.label,
                        selected = activeTab == tab,
                        onClick = { activeTab = tab }
                    )
                }
            }
        }

        // Library Search
        item {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                placeholder = { Text("Filter ${activeTab.label.lowercase()}...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp)
            )
        }

        when (activeTab) {
            LibraryTab.LIKED -> {
                val tracks = likedSongs.map(likedDocToTrack)
                    .filter {
                        filterQuery.isBlank() ||
                            it.title.contains(filterQuery, true) ||
                            it.artist.contains(filterQuery, true)
                    }
                    .let { if (sortByTitle) it.sortedBy { t -> t.title.lowercase() } else it }

                if (tracks.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { onPlayTrack(tracks.first(), tracks) },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Play All")
                            }
                            OutlinedButton(
                                onClick = {
                                    val shuffled = tracks.shuffled()
                                    onPlayTrack(shuffled.first(), shuffled)
                                },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Shuffle, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Shuffle")
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { sortByTitle = !sortByTitle }) {
                                Text(if (sortByTitle) "A-Z" else "Recent")
                            }
                        }
                    }
                    items(tracks, key = { "lk_${it.id}" }) { track ->
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            TrackRowItem(
                                track = track,
                                isCurrent = playbackState.currentTrack?.id == track.id,
                                isPlaying = playbackState.isPlaying,
                                isLiked = isTrackLiked(track.id),
                                onClick = { onPlayTrack(track, tracks) },
                                onToggleLike = { onToggleLike(track) },
                                onPlayNext = { onPlayNext(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onAddToPlaylist = { onAddToPlaylist(track) },
                                onOpenArtist = onOpenArtist
                            )
                        }
                    }
                } else {
                    item {
                        EmptyLibraryCard(
                            icon = Icons.Filled.Favorite,
                            title = "No Liked Songs Yet",
                            subtitle = "Tap the heart on any song to save it to your cloud library."
                        )
                    }
                }
            }

            LibraryTab.PLAYLISTS -> {
                item {
                    Button(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Filled.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Create New Playlist")
                    }
                }
                val filtered = playlists.filter {
                    filterQuery.isBlank() ||
                        it.name.contains(filterQuery, true) ||
                        it.folder.contains(filterQuery, true)
                }
                if (filtered.isEmpty()) {
                    item {
                        EmptyLibraryCard(
                            icon = Icons.AutoMirrored.Filled.QueueMusic,
                            title = "No Playlists Yet",
                            subtitle = "Create custom playlists or save a mix from HARI AI DJ."
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { pl ->
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            cornerRadius = 20.dp,
                            contentPadding = PaddingValues(12.dp),
                            onClick = { onOpenPlaylist(pl) }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(15.dp))
                                        .border(1.dp, glass.border, RoundedCornerShape(15.dp))
                                ) {
                                    TrackArtwork(
                                        url = pl.artworkUrl,
                                        contentDescription = pl.name,
                                        size = 58.dp,
                                        cornerRadius = 15.dp
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.name,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = glass.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "${pl.trackCount} tracks",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                            color = glass.textSecondary
                                        )
                                        if (pl.folder.isNotBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = pl.folder,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = glass.cardElevated,
                                    border = BorderStroke(0.8.dp, glass.border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (pl.visibility == "PUBLIC") Icons.Filled.Public else Icons.Filled.Lock,
                                            contentDescription = pl.visibility,
                                            tint = if (pl.visibility == "PUBLIC") CyberBlue else glass.textSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (pl.visibility == "PUBLIC") "Public" else "Private",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = glass.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LibraryTab.HISTORY -> {
                val tracks = history.map(historyDocToTrack).distinctBy { it.id }
                    .filter {
                        filterQuery.isBlank() ||
                            it.title.contains(filterQuery, true) ||
                            it.artist.contains(filterQuery, true)
                    }
                if (tracks.isEmpty()) {
                    item {
                        EmptyLibraryCard(
                            icon = Icons.Filled.PlayArrow,
                            title = "No Listening History",
                            subtitle = "Songs you play will appear here and fuel your Hari Wrapped stats."
                        )
                    }
                } else {
                    items(tracks, key = { "hist_${it.id}" }) { track ->
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            TrackRowItem(
                                track = track,
                                isCurrent = playbackState.currentTrack?.id == track.id,
                                isPlaying = playbackState.isPlaying,
                                isLiked = isTrackLiked(track.id),
                                onClick = { onPlayTrack(track, tracks) },
                                onToggleLike = { onToggleLike(track) },
                                onPlayNext = { onPlayNext(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onAddToPlaylist = { onAddToPlaylist(track) },
                                onOpenArtist = onOpenArtist
                            )
                        }
                    }
                }
            }

            LibraryTab.ARTISTS -> {
                val filtered = followedArtists.filter {
                    filterQuery.isBlank() || it.name.contains(filterQuery, true)
                }
                if (filtered.isEmpty()) {
                    item {
                        EmptyLibraryCard(
                            icon = Icons.Filled.Person,
                            title = "No Followed Artists",
                            subtitle = "Open any artist from Home or Search and tap Follow."
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { artist ->
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            cornerRadius = 18.dp,
                            onClick = { onOpenArtist(artist.name) }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .border(1.2.dp, HariGold.copy(alpha = 0.55f), CircleShape)
                                ) {
                                    TrackArtwork(
                                        url = artist.artworkUrl,
                                        contentDescription = artist.name,
                                        size = 50.dp,
                                        cornerRadius = 25.dp
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = artist.name,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = glass.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { onUnfollowArtist(artist.name) }) {
                                    Text("Unfollow")
                                }
                            }
                        }
                    }
                }
            }

            LibraryTab.LOCAL -> {
                item {
                    Button(
                        onClick = { localAudioPicker.launch(arrayOf("audio/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("import_local_audio_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Filled.FolderOpen, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Import Local Audio Files (MP3 / M4A / FLAC)")
                    }
                }
                val filtered = localTracks.filter {
                    filterQuery.isBlank() ||
                        it.title.contains(filterQuery, true) ||
                        it.artist.contains(filterQuery, true)
                }
                if (filtered.isEmpty()) {
                    item {
                        EmptyLibraryCard(
                            icon = Icons.Filled.AudioFile,
                            title = "No Local Audio Imported",
                            subtitle = "Use Android's secure file picker to import audio files stored on your device."
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { track ->
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            cornerRadius = 18.dp,
                            onClick = { onPlayTrack(track, filtered) }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TrackArtwork(url = "", contentDescription = track.title, size = 48.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        track.title,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = glass.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${track.artist} • Local Device",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.textSecondary,
                                        maxLines = 1
                                    )
                                }
                                IconButton(
                                    onClick = { track.localUri?.let(onRemoveLocalTrack) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Remove local file",
                                        tint = glass.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, desc, visibility, folder ->
                onCreatePlaylist(name, desc, visibility, folder)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun LibraryStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val glass = LocalHariGlass.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(glass.cardFill)
            .border(1.dp, glass.border.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold
            ),
            color = HariGold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
            color = glass.textSecondary
        )
    }
}

@Composable
private fun EmptyLibraryCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    val glass = LocalHariGlass.current
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = glass.textPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = glass.textSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("") }
    var isPublic by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Playlist", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    label = { Text("Folder (e.g. Workout, Tamil)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Public Playlist", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name.trim(), description.trim(), if (isPublic) "PUBLIC" else "PRIVATE", folder.trim())
                    }
                },
                enabled = name.isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
