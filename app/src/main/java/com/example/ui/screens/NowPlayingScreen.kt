package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.music.JioSaavnApiClient
import com.example.data.music.LyricsResult
import com.example.data.music.MusicBrainzMetadata
import com.example.data.music.PlaybackType
import com.example.data.music.Track
import com.example.data.music.providers.ProviderApiConfig
import com.example.player.HariEqualizerManager
import com.example.player.PlaybackPositionState
import com.example.player.PlaybackUiState
import com.example.player.RepeatMode
import com.example.player.SleepTimerAction
import kotlinx.coroutines.flow.StateFlow
import com.example.ui.components.AnimatedEqualizerBars
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassChip
import com.example.ui.components.TrackArtwork
import com.example.ui.components.formatDurationMillis
import com.example.ui.components.formatDurationSeconds
import com.example.ui.components.shareText
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.HariGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalHariGlass

@Composable
fun FloatingGlassMiniPlayer(
    playbackState: PlaybackUiState,
    playbackPositionFlow: StateFlow<PlaybackPositionState>,
    isLiked: Boolean,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack ?: return
    val glass = LocalHariGlass.current

    val miniRim = Brush.linearGradient(
        listOf(glass.rimTop, glass.rimMid, glass.rimBottom)
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onExpand)
            .testTag("mini_player"),
        shape = RoundedCornerShape(20.dp),
        color = glass.navFill,
        border = BorderStroke(1.dp, miniRim),
        shadowElevation = 14.dp
    ) {
        Column(
            modifier = Modifier
                .background(Brush.linearGradient(listOf(glass.sheenTop, Color.Transparent, glass.sheenBottom)))
                .drawBehind {
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = if (glass.isDark) 0.42f else 0.90f),
                                Color.Transparent
                            )
                        ),
                        start = Offset(20.dp.toPx(), 1.dp.toPx()),
                        end = Offset(size.width - 20.dp.toPx(), 1.dp.toPx()),
                        strokeWidth = 0.9.dp.toPx()
                    )
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtwork(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    size = 45.dp,
                    cornerRadius = 11.dp,
                    modifier = Modifier.border(
                        0.9.dp,
                        Brush.linearGradient(listOf(glass.rimTop, glass.rimBottom)),
                        RoundedCornerShape(11.dp)
                    )
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = glass.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(1.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AnimatedEqualizerBars(isPlaying = playbackState.isPlaying, color = HariGold)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onToggleLike, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Like track",
                        tint = if (isLiked) Color(0xFFEC4899) else glass.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("mini_player_play_pause")
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(MaterialTheme.colorScheme.primary, CyberBlue)
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Next track",
                        tint = glass.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            // Integrated glowing progress hairline (isolated collector so mini-player body never recomposes)
            MiniPlayerProgressBar(
                playbackPositionFlow = playbackPositionFlow,
                fallbackDurationMs = playbackState.durationMs,
                trackColor = glass.border.copy(alpha = 0.55f),
                primaryColor = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun MiniPlayerProgressBar(
    playbackPositionFlow: StateFlow<PlaybackPositionState>,
    fallbackDurationMs: Long,
    trackColor: Color,
    primaryColor: Color
) {
    val posState by playbackPositionFlow.collectAsStateWithLifecycle()
    val dur = posState.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
    val progress = if (dur > 0L) (posState.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
    ) {
        drawRect(color = trackColor, size = size)
        if (progress > 0f) {
            drawRect(
                brush = Brush.horizontalGradient(listOf(HariGold, primaryColor, CyberBlue)),
                size = Size(size.width * progress, size.height)
            )
        }
    }
}

private enum class NowPlayingModal { NONE, QUEUE, EQUALIZER, SLEEP_TIMER, QUALITY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    playbackState: PlaybackUiState,
    playbackPositionFlow: StateFlow<PlaybackPositionState>,
    isLiked: Boolean,
    lyricsResult: LyricsResult?,
    isLoadingLyrics: Boolean,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onSkipForward15s: () -> Unit,
    onSkipBackward15s: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onPlayFromQueue: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onClearUpcoming: () -> Unit,
    onRequestLyrics: () -> Unit,
    onRetryLyrics: () -> Unit = onRequestLyrics,
    onApplyEqPreset: (String) -> Unit,
    onSetEqBand: (Int, Int) -> Unit,
    onSetBassBoost: (Int) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetCrossfade: (Int) -> Unit,
    onSetSleepTimer: (Int, SleepTimerAction) -> Unit,
    onSelectQuality: (String) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenArtist: (String) -> Unit,
    enrichedMetadata: MusicBrainzMetadata? = null,
    isEnrichingMetadata: Boolean = false,
    onEnrichMetadata: () -> Unit = {},
    onOpenEmbeddedPlayer: (Track) -> Unit = {}
) {
    val track = playbackState.currentTrack ?: return
    val glass = LocalHariGlass.current
    val context = LocalContext.current

    var activeModal by remember { mutableStateOf(NowPlayingModal.NONE) }
    var showSyncedLyrics by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    BackHandler(enabled = !showSyncedLyrics, onBack = onCollapse)

    val posState by playbackPositionFlow.collectAsStateWithLifecycle()
    val durationMs = posState.durationMs.takeIf { it > 0L } ?: playbackState.durationMs.coerceAtLeast(1L)
    val currentFraction = if (isScrubbing) scrubFraction else {
        (posState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    LaunchedEffect(showSyncedLyrics, track.id) {
        if (showSyncedLyrics) {
            onRequestLyrics()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(glass.background)
            .pointerInput(showSyncedLyrics) {
                if (!showSyncedLyrics) {
                    detectVerticalDragGestures { _, dragAmount ->
                        if (dragAmount > 36f) onCollapse()
                    }
                }
            }
            .testTag("now_playing_screen")
    ) {
        // Dynamic Soft-Focus Artwork Backdrop (24x24 bilinear upscale keeps RenderThread commits instantaneous)
        if (track.artworkUrl.isNotBlank()) {
            val backdropRequest = remember(track.artworkUrl, context) {
                ImageRequest.Builder(context)
                    .data(track.artworkUrl)
                    .size(24, 24)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = backdropRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        if (glass.isDark) {
                            listOf(
                                Color(0xCC07070D),
                                Color(0xD90A0B14),
                                Color(0xF507070D)
                            )
                        } else {
                            listOf(
                                Color(0xCCF4F6FC),
                                Color(0xDDF4F6FC),
                                Color(0xF5F4F6FC)
                            )
                        }
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onCollapse, modifier = Modifier.testTag("collapse_now_playing")) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Minimize player", tint = glass.textPrimary, modifier = Modifier.size(30.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "NOW PLAYING",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = HariGold
                    )
                    Text(
                        text = track.sourceProvider,
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary
                    )
                }
                Surface(
                    onClick = { activeModal = NowPlayingModal.QUALITY },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = playbackState.activeQuality,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = glass.textPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Apple Music-inspired Spring Scaling Glowing Album Artwork (draw-phase animations)
            val artScale = animateFloatAsState(
                targetValue = if (playbackState.isPlaying) 1.0f else 0.92f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow),
                label = "artwork_play_scale"
            )
            val haloTransition = rememberInfiniteTransition(label = "artwork_halo")
            val haloPulse = haloTransition.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), AnimRepeatMode.Reverse),
                label = "halo_pulse"
            )

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.graphicsLayer {
                    val s = artScale.value
                    scaleX = s
                    scaleY = s
                }
            ) {
                Box(
                    modifier = Modifier
                        .size(292.dp)
                        .graphicsLayer {
                            val s = if (playbackState.isPlaying) haloPulse.value else 0.94f
                            scaleX = s
                            scaleY = s
                        }
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    ElectricViolet.copy(alpha = if (glass.isDark) 0.34f else 0.20f),
                                    CyberBlue.copy(alpha = if (glass.isDark) 0.16f else 0.10f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                TrackArtwork(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    size = 274.dp,
                    cornerRadius = 24.dp,
                    modifier = Modifier.border(
                        width = 1.2.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                glass.rimTop,
                                glass.rimMid,
                                CyberBlue.copy(alpha = 0.42f)
                            )
                        ),
                        shape = RoundedCornerShape(24.dp)
                    )
                )
            }

            Spacer(Modifier.height(22.dp))

            // Track Info & Favourite
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = glass.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable {
                            val primaryArtist = track.artist.split(",").firstOrNull()?.trim().orEmpty()
                            if (primaryArtist.isNotBlank() && !track.isLocal) {
                                onCollapse()
                                onOpenArtist(primaryArtist)
                            }
                        }
                    )
                    if (track.album.isNotBlank()) {
                        Text(
                            text = track.album,
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onToggleLike, modifier = Modifier.testTag("now_playing_like_button")) {
                    Icon(
                        imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (isLiked) "Unlike" else "Like",
                        tint = if (isLiked) Color(0xFFEC4899) else glass.textPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
                IconButton(onClick = { onAddToPlaylist(track) }) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add to playlist", tint = glass.textPrimary, modifier = Modifier.size(26.dp))
                }
            }

            if (playbackState.errorMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = playbackState.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }

            // Multi-Provider Playback Notice / Official Embed / External App Action
            if (!track.isLocal && track.playbackType != PlaybackType.DIRECT_STREAM) {
                Spacer(Modifier.height(10.dp))
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("external_playback_card"),
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = when (track.playbackType) {
                                PlaybackType.EMBEDDED_PLAYER -> "Official YouTube Embedded Player"
                                PlaybackType.EXTERNAL_PLAYBACK -> "${track.sourceProvider} External Playback"
                                else -> "Playback Unavailable"
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = HariGold
                        )
                        if (track.playbackNote.isNotBlank()) {
                            Text(
                                text = track.playbackNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (track.playbackType == PlaybackType.EMBEDDED_PLAYER &&
                                ProviderApiConfig.isValidYouTubeVideoId(track.embedVideoId)
                            ) {
                                Button(
                                    onClick = { onOpenEmbeddedPlayer(track) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFFCC0000),
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("watch_youtube_embed_button")
                                ) {
                                    Icon(Icons.Filled.SmartDisplay, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Play in YouTube Embed")
                                }
                            }
                            if (ProviderApiConfig.isSafeExternalUrl(track.externalUrl)) {
                                val isSpotify = track.sourceProvider.equals("Spotify", ignoreCase = true)
                                Button(
                                    onClick = { ProviderApiConfig.openSafeExternalUrl(context, track.externalUrl) },
                                    colors = if (isSpotify) {
                                        ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF1DB954),
                                            contentColor = Color.Black
                                        )
                                    } else {
                                        ButtonDefaults.buttonColors()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("open_external_provider_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open in ${track.sourceProvider}")
                                }
                            }
                        }
                    }
                }
            }

            // Creative Commons / Usage Rights Info + MusicBrainz Metadata Enrichment
            if (track.license != null || enrichedMetadata != null || !track.isLocal) {
                Spacer(Modifier.height(10.dp))
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        track.license?.let { lic ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "License • ${lic.name}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = glass.textPrimary
                                    )
                                    if (lic.summary.isNotBlank()) {
                                        Text(
                                            text = lic.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = glass.textSecondary
                                        )
                                    }
                                }
                                if (ProviderApiConfig.isSafeExternalUrl(lic.url)) {
                                    TextButton(onClick = { ProviderApiConfig.openSafeExternalUrl(context, lic.url) }) {
                                        Text("Terms")
                                    }
                                }
                            }
                        }

                        if (enrichedMetadata != null) {
                            val details = listOfNotNull(
                                enrichedMetadata.releaseDate.takeIf { it.isNotBlank() }?.let { "Released $it" },
                                enrichedMetadata.country.takeIf { it.isNotBlank() },
                                enrichedMetadata.genres.takeIf { it.isNotEmpty() }?.joinToString(", ")
                            ).joinToString(" • ")
                            Text(
                                text = "MusicBrainz: ${details.ifBlank { enrichedMetadata.title }}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = CyberBlue
                            )
                        } else if (!track.isLocal) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.Info,
                                        contentDescription = null,
                                        tint = glass.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Source: ${track.sourceProvider}${if (track.releaseDate.isNotBlank()) " • ${track.releaseDate}" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.textSecondary
                                    )
                                }
                                TextButton(
                                    onClick = onEnrichMetadata,
                                    enabled = !isEnrichingMetadata,
                                    modifier = Modifier.testTag("musicbrainz_enrich_button")
                                ) {
                                    Text(if (isEnrichingMetadata) "Looking up..." else "MusicBrainz")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // 24-Bar Animated Frosted Waveform Visualizer
            NowPlayingWaveformVisualizer(
                isPlaying = playbackState.isPlaying,
                progressFraction = currentFraction,
                activePrimary = MaterialTheme.colorScheme.primary,
                activeGold = HariGold,
                inactiveColor = glass.border,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .padding(horizontal = 4.dp)
            )

            Spacer(Modifier.height(4.dp))

            // Progress Slider + Mono Timestamps
            Slider(
                value = currentFraction,
                onValueChange = {
                    isScrubbing = true
                    scrubFraction = it
                },
                onValueChangeFinished = {
                    onSeek((scrubFraction * durationMs).toLong())
                    isScrubbing = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = HariGold,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = glass.border
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val displayPos = if (isScrubbing) (scrubFraction * durationMs).toLong() else posState.positionMs
                val remaining = (durationMs - displayPos).coerceAtLeast(0L)
                Text(
                    text = formatDurationMillis(displayPos),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = glass.textSecondary
                )
                if (playbackState.sleepTimerRemainingSec > 0) {
                    Text(
                        text = "SLEEP ${formatDurationSeconds(playbackState.sleepTimerRemainingSec)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = HariGold
                    )
                } else if (playbackState.stopAfterCurrentTrack) {
                    Text(
                        text = "STOP AFTER TRACK",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = HariGold
                    )
                }
                Text(
                    text = "-${formatDurationMillis(remaining)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = glass.textSecondary
                )
            }

            Spacer(Modifier.height(14.dp))

            // Main Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = onToggleShuffle) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (playbackState.shuffleEnabled) HariGold else glass.textSecondary
                        )
                    }
                    if (playbackState.shuffleEnabled) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(HariGold)
                        )
                    }
                }
                IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", tint = glass.textPrimary, modifier = Modifier.size(34.dp))
                }
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, CyberBlue))
                        )
                        .border(
                            width = 1.5.dp,
                            brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.65f), HariGold.copy(alpha = 0.65f))),
                            shape = CircleShape
                        )
                        .clickable(onClick = onTogglePlayPause)
                        .testTag("now_playing_play_pause"),
                    contentAlignment = Alignment.Center
                ) {
                    if (playbackState.isBuffering) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                    } else {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = glass.textPrimary, modifier = Modifier.size(34.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = onCycleRepeat) {
                        Icon(
                            imageVector = if (playbackState.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                            contentDescription = "Repeat mode",
                            tint = if (playbackState.repeatMode != RepeatMode.OFF) HariGold else glass.textSecondary
                        )
                    }
                    if (playbackState.repeatMode != RepeatMode.OFF) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(HariGold)
                        )
                    }
                }
            }

            // Podcast / Fine Skip & Volume Strip
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onToggleMute) {
                    Icon(
                        imageVector = if (playbackState.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Mute toggle",
                        tint = glass.textSecondary
                    )
                }
                Slider(
                    value = if (playbackState.isMuted) 0f else playbackState.volume,
                    onValueChange = onVolumeChange,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onSkipBackward15s) {
                    Icon(Icons.Filled.Replay10, contentDescription = "Skip back 15s", tint = glass.textSecondary)
                }
                IconButton(onClick = onSkipForward15s) {
                    Icon(Icons.Filled.Forward10, contentDescription = "Skip forward 15s", tint = glass.textSecondary)
                }
            }

            Spacer(Modifier.height(14.dp))

            // Glass Action Utility Row
            val hasActiveEq = playbackState.equalizerState.presetName != "Normal" ||
                playbackState.equalizerState.bassBoostStrength > 0 ||
                playbackState.crossfadeSeconds > 0
            val hasActiveSleep = playbackState.sleepTimerRemainingSec > 0 || playbackState.stopAfterCurrentTrack

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    ActionPill(
                        icon = Icons.Filled.Lyrics,
                        label = "Lyrics",
                        isActive = showSyncedLyrics || (lyricsResult?.songId == track.id && lyricsResult.isTimeSynced),
                        modifier = Modifier.testTag("open_synced_lyrics_button")
                    ) { showSyncedLyrics = true }
                    ActionPill(Icons.AutoMirrored.Filled.QueueMusic, "Queue") { activeModal = NowPlayingModal.QUEUE }
                    ActionPill(Icons.Filled.Equalizer, "EQ & FX", isActive = hasActiveEq) { activeModal = NowPlayingModal.EQUALIZER }
                    ActionPill(Icons.Filled.Bedtime, "Sleep", isActive = hasActiveSleep) { activeModal = NowPlayingModal.SLEEP_TIMER }
                    ActionPill(Icons.Filled.Share, "Share") {
                        shareText(context, "Share Song", "Streaming \"${track.title}\" by ${track.artist} on Hari Tunes")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

        // Full-Screen Synchronized Scrolling Lyrics Overlay
        AnimatedVisibility(
            visible = showSyncedLyrics,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(tween(220)),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(180))
        ) {
            SyncedLyricsScreen(
                track = track,
                playbackState = playbackState,
                playbackPositionFlow = playbackPositionFlow,
                lyricsResult = lyricsResult,
                isLoading = isLoadingLyrics,
                onClose = { showSyncedLyrics = false },
                onRetry = onRetryLyrics,
                onSeek = onSeek,
                onTogglePlayPause = onTogglePlayPause,
                onNext = onNext,
                onPrevious = onPrevious
            )
        }
    }

    // Sub-Modals (Queue, Equalizer, Sleep Timer, Quality)
    if (activeModal != NowPlayingModal.NONE) {
        ModalBottomSheet(
            onDismissRequest = { activeModal = NowPlayingModal.NONE },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            when (activeModal) {
                NowPlayingModal.QUEUE -> QueueModalContent(
                    playbackState = playbackState,
                    onPlayFromQueue = onPlayFromQueue,
                    onRemoveFromQueue = onRemoveFromQueue,
                    onMoveQueueItem = onMoveQueueItem,
                    onClearUpcoming = onClearUpcoming
                )
                NowPlayingModal.EQUALIZER -> EqualizerModalContent(
                    playbackState = playbackState,
                    onApplyPreset = onApplyEqPreset,
                    onSetBand = onSetEqBand,
                    onSetBassBoost = onSetBassBoost,
                    onSetSpeed = onSetSpeed,
                    onSetCrossfade = onSetCrossfade
                )
                NowPlayingModal.SLEEP_TIMER -> SleepTimerModalContent(
                    playbackState = playbackState,
                    onSelectTimer = { mins, action ->
                        onSetSleepTimer(mins, action)
                        activeModal = NowPlayingModal.NONE
                    }
                )
                NowPlayingModal.QUALITY -> QualityModalContent(
                    track = track,
                    selectedQuality = playbackState.preferredQuality,
                    onSelect = {
                        onSelectQuality(it)
                        activeModal = NowPlayingModal.NONE
                    }
                )
                NowPlayingModal.NONE -> Unit
            }
        }
    }
}

@Composable
private fun NowPlayingWaveformVisualizer(
    isPlaying: Boolean,
    progressFraction: Float,
    activePrimary: Color,
    activeGold: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier
) {
    val barCount = 24
    val baseProfile = remember {
        listOf(
            0.35f, 0.58f, 0.82f, 0.48f, 0.94f, 0.66f, 0.42f, 0.88f,
            0.74f, 0.50f, 0.96f, 0.78f, 0.55f, 0.90f, 0.64f, 0.44f,
            0.84f, 0.70f, 0.52f, 0.92f, 0.60f, 0.46f, 0.72f, 0.38f
        )
    }
    val waveTransition = rememberInfiniteTransition(label = "waveform_anim")
    val phase = waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), AnimRepeatMode.Restart),
        label = "wave_phase"
    )
    val playAmp = animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.32f,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "wave_amp"
    )

    Canvas(modifier = modifier) {
        val currentPhase = phase.value
        val currentAmp = playAmp.value
        val gap = size.width / (barCount * 2f)
        val barWidth = (size.width - gap * (barCount - 1)) / barCount
        val activeBrush = Brush.verticalGradient(listOf(activeGold, activePrimary))

        for (i in 0 until barCount) {
            val base = baseProfile[i % baseProfile.size]
            val pulse = if (isPlaying) {
                0.70f + 0.30f * sin(currentPhase + i * 0.62f).toFloat()
            } else {
                0.75f
            }
            val normalizedHeight = (base * pulse * currentAmp).coerceIn(0.18f, 1.0f)
            val barH = size.height * normalizedHeight
            val x = i * (barWidth + gap)
            val y = (size.height - barH) / 2f
            val isPlayed = (i.toFloat() / barCount.toFloat()) <= progressFraction

            if (isPlayed) {
                drawRoundRect(
                    brush = activeBrush,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barH),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            } else {
                drawRoundRect(
                    color = inactiveColor.copy(alpha = 0.65f),
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barH),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }
    }
}

@Composable
private fun ActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isActive: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val glass = LocalHariGlass.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Box {
            Icon(
                icon,
                contentDescription = label,
                tint = if (isActive) HariGold else glass.textPrimary,
                modifier = Modifier.size(22.dp)
            )
            if (isActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(HariGold)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isActive) HariGold else glass.textSecondary
        )
    }
}

@Composable
private fun QueueModalContent(
    playbackState: PlaybackUiState,
    onPlayFromQueue: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onClearUpcoming: () -> Unit
) {
    val glass = LocalHariGlass.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Up Next (${playbackState.queue.size})", style = MaterialTheme.typography.titleLarge, color = glass.textPrimary)
                if (playbackState.recommendationSource.isNotBlank()) {
                    Text("Autoplay: ${playbackState.recommendationSource}", style = MaterialTheme.typography.bodySmall, color = HariGold)
                }
            }
            TextButton(onClick = onClearUpcoming) {
                Icon(Icons.Filled.DeleteSweep, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Clear Upcoming")
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            modifier = Modifier.height(380.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(playbackState.queue) { index, item ->
                val isCurrent = index == playbackState.currentIndex
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
                    fillColor = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else glass.cardFill,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    onClick = { onPlayFromQueue(index) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TrackArtwork(url = item.artworkUrl, contentDescription = item.title, size = 42.dp, cornerRadius = 10.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, color = if (isCurrent) MaterialTheme.colorScheme.primary else glass.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.artist, style = MaterialTheme.typography.bodySmall, color = glass.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (!isCurrent) {
                            if (index > 0) {
                                IconButton(onClick = { onMoveQueueItem(index, index - 1) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Filled.KeyboardArrowUp, "Move up", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (index < playbackState.queue.lastIndex) {
                                IconButton(onClick = { onMoveQueueItem(index, index + 1) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Filled.KeyboardArrowDown, "Move down", modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(onClick = { onRemoveFromQueue(index) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Close, "Remove", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EqualizerModalContent(
    playbackState: PlaybackUiState,
    onApplyPreset: (String) -> Unit,
    onSetBand: (Int, Int) -> Unit,
    onSetBassBoost: (Int) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetCrossfade: (Int) -> Unit
) {
    val glass = LocalHariGlass.current
    val eq = playbackState.equalizerState
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Audio Equalizer & Enhancements", style = MaterialTheme.typography.titleLarge, color = glass.textPrimary)
        Text(
            text = eq.capabilityNotice,
            style = MaterialTheme.typography.bodySmall,
            color = if (eq.hardwareAttached) Color(0xFF10B981) else HariGold
        )

        // 11 Equalizer Presets
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(HariEqualizerManager.PRESETS.keys.toList()) { preset ->
                GlassChip(
                    label = preset,
                    selected = eq.presetName == preset,
                    onClick = { onApplyPreset(preset) }
                )
            }
        }

        // 5 Frequency Band Sliders
        HariEqualizerManager.BAND_LABELS.forEachIndexed { idx, freq ->
            val db = eq.bandLevelsDb.getOrElse(idx) { 0 }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = freq,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = glass.textSecondary,
                    modifier = Modifier.width(52.dp)
                )
                Slider(
                    value = db.toFloat(),
                    onValueChange = { onSetBand(idx, it.toInt()) },
                    valueRange = -12f..12f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${if (db > 0) "+" else ""}${db}dB",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = glass.textPrimary,
                    modifier = Modifier.width(44.dp),
                    textAlign = TextAlign.End
                )
            }
        }

        // Bass Boost
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bass Boost", style = MaterialTheme.typography.labelLarge, color = glass.textPrimary, modifier = Modifier.width(86.dp))
            Slider(
                value = eq.bassBoostStrength.toFloat(),
                onValueChange = { onSetBassBoost(it.toInt()) },
                valueRange = 0f..1000f,
                modifier = Modifier.weight(1f)
            )
            Text("${eq.bassBoostStrength / 10}%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(40.dp))
        }

        // Playback Speed
        Text("Playback Speed (${String.format("%.2fx", playbackState.playbackSpeed)})", style = MaterialTheme.typography.titleSmall, color = glass.textPrimary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)) { spd ->
                GlassChip(
                    label = "${spd}x",
                    selected = kotlin.math.abs(playbackState.playbackSpeed - spd) < 0.05f,
                    onClick = { onSetSpeed(spd) }
                )
            }
        }

        // Crossfade
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Crossfade", style = MaterialTheme.typography.labelLarge, color = glass.textPrimary, modifier = Modifier.width(86.dp))
            Slider(
                value = playbackState.crossfadeSeconds.toFloat(),
                onValueChange = { onSetCrossfade(it.toInt()) },
                valueRange = 0f..12f,
                steps = 11,
                modifier = Modifier.weight(1f)
            )
            Text("${playbackState.crossfadeSeconds}s", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(34.dp))
        }
    }
}

@Composable
private fun SleepTimerModalContent(
    playbackState: PlaybackUiState,
    onSelectTimer: (Int, SleepTimerAction) -> Unit
) {
    val glass = LocalHariGlass.current
    var selectedAction by remember { mutableStateOf(playbackState.sleepTimerAction) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Sleep Timer", style = MaterialTheme.typography.titleLarge, color = glass.textPrimary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SleepTimerAction.entries) { act ->
                GlassChip(
                    label = act.label,
                    selected = selectedAction == act,
                    onClick = { selectedAction = act }
                )
            }
        }
        val durations = listOf(5, 10, 15, 30, 45, 60)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(durations) { mins ->
                Button(onClick = { onSelectTimer(mins, selectedAction) }) {
                    Text("${mins}m")
                }
            }
        }
        if (selectedAction == SleepTimerAction.STOP_AFTER_TRACK) {
            Button(
                onClick = { onSelectTimer(0, SleepTimerAction.STOP_AFTER_TRACK) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Enable: Stop After Current Track") }
        }
        if (playbackState.sleepTimerRemainingSec > 0 || playbackState.stopAfterCurrentTrack) {
            TextButton(
                onClick = { onSelectTimer(0, SleepTimerAction.PAUSE) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Turn Off Sleep Timer") }
        }
    }
}

@Composable
private fun QualityModalContent(
    track: Track,
    selectedQuality: String,
    onSelect: (String) -> Unit
) {
    val glass = LocalHariGlass.current
    val available = track.availableQualities.ifEmpty { JioSaavnApiClient.QUALITY_PRIORITY }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Stream Audio Quality", style = MaterialTheme.typography.titleLarge, color = glass.textPrimary)
        Text("Only qualities actually supplied by the stream provider are advertised.", style = MaterialTheme.typography.bodySmall, color = glass.textSecondary)
        available.forEach { quality ->
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                fillColor = if (selectedQuality == quality) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else glass.cardFill,
                onClick = { onSelect(quality) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(quality, style = MaterialTheme.typography.titleMedium, color = glass.textPrimary)
                    if (selectedQuality == quality) {
                        Text("Selected", style = MaterialTheme.typography.labelLarge, color = HariGold)
                    }
                }
            }
        }
    }
}
