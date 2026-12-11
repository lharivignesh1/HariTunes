package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.music.LyricsResult
import com.example.data.music.SyncedLyricLine
import com.example.data.music.SyncedLyricsService
import com.example.data.music.Track
import com.example.player.PlaybackPositionState
import com.example.player.PlaybackUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassChip
import com.example.ui.components.ShimmerGlassBlock
import com.example.ui.components.TrackArtwork
import com.example.ui.components.formatDurationMillis
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.HariGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalHariGlass
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Composable
fun SyncedLyricsScreen(
    track: Track,
    playbackState: PlaybackUiState,
    playbackPositionFlow: StateFlow<PlaybackPositionState>,
    lyricsResult: LyricsResult?,
    isLoading: Boolean,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit
) {
    BackHandler(onBack = onClose)
    val glass = LocalHariGlass.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()

    var autoScrollEnabled by remember(track.id) { mutableStateOf(true) }
    var syncOffsetMs by remember(track.id) { mutableLongStateOf(0L) }
    var showSyncTools by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val posState by playbackPositionFlow.collectAsStateWithLifecycle()
    val durationMs = posState.durationMs.takeIf { it > 0L } ?: playbackState.durationMs.coerceAtLeast(1L)
    val currentFraction = if (isScrubbing) scrubFraction else {
        (posState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    // Build effective synced lines (genuine LRC or duration-weighted auto-paced fallback)
    val syncedLines: List<SyncedLyricLine> = remember(lyricsResult, durationMs) {
        when {
            lyricsResult == null || !lyricsResult.available -> emptyList()
            lyricsResult.syncedLines.isNotEmpty() -> lyricsResult.syncedLines
            lyricsResult.lines.isNotEmpty() -> SyncedLyricsService.buildAutoPacedLines(lyricsResult.lines, durationMs)
            else -> emptyList()
        }
    }

    val activeLineIndex = remember(syncedLines, posState.positionMs, syncOffsetMs) {
        SyncedLyricsService.findActiveLineIndex(
            lines = syncedLines,
            positionMs = posState.positionMs,
            offsetMs = syncOffsetMs
        )
    }

    // Pause auto-scroll cleanly when user manually drags through lyrics
    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            autoScrollEnabled = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(glass.background)
            .testTag("synced_lyrics_screen")
    ) {
        // Dynamic soft-focus album artwork backdrop (24x24 bilinear upscale avoids RenderEffect GPU stalls)
        if (track.artworkUrl.isNotBlank()) {
            val lyricsCtx = LocalContext.current
            val backdropRequest = remember(track.artworkUrl, lyricsCtx) {
                ImageRequest.Builder(lyricsCtx)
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
        val scrimTop = if (glass.isDark) Color(0xDC070811) else Color(0xDDF4F6FC)
        val scrimMid = if (glass.isDark) Color(0xE6090B16) else Color(0xE6F4F6FC)
        val scrimBottom = if (glass.isDark) Color(0xF506070E) else Color(0xF5F4F6FC)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(scrimTop, scrimMid, scrimBottom)))
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(glass.cardFill)
                        .border(1.dp, glass.border, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_lyrics_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Close synchronized lyrics",
                            tint = glass.textPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                TrackArtwork(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    size = 42.dp,
                    cornerRadius = 11.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = glass.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (lyricsResult != null && lyricsResult.available) {
                            val isExact = lyricsResult.isTimeSynced
                            Surface(
                                shape = CircleShape,
                                color = (if (isExact) EmeraldPulse else CyberBlue).copy(alpha = 0.18f),
                                border = BorderStroke(
                                    0.8.dp,
                                    (if (isExact) EmeraldPulse else CyberBlue).copy(alpha = 0.55f)
                                )
                            ) {
                                Text(
                                    text = if (isExact) "LRC SYNC" else "AUTO-SYNC",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = if (isExact) EmeraldPulse else CyberBlue,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (showSyncTools || syncOffsetMs != 0L) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                            else glass.cardFill
                        )
                        .border(
                            1.dp,
                            if (showSyncTools || syncOffsetMs != 0L) HariGold.copy(alpha = 0.6f) else glass.border,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(
                        onClick = { showSyncTools = !showSyncTools },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("lyrics_offset_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = "Lyrics sync timing controls",
                            tint = if (showSyncTools || syncOffsetMs != 0L) HariGold else glass.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Collapsible Sync Timing & Auto-Scroll Toolbar
            AnimatedVisibility(
                visible = showSyncTools,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SYNC TIMING OFFSET",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = HariGold
                            )
                            val offsetSec = syncOffsetMs / 1000.0
                            Text(
                                text = String.format("%+.1fs", offsetSec),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = glass.textPrimary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassChip(
                                label = "-0.5s",
                                selected = false,
                                onClick = { syncOffsetMs = (syncOffsetMs - 500L).coerceAtLeast(-10_000L) }
                            )
                            GlassChip(
                                label = "Reset",
                                selected = syncOffsetMs == 0L,
                                onClick = { syncOffsetMs = 0L }
                            )
                            GlassChip(
                                label = "+0.5s",
                                selected = false,
                                onClick = { syncOffsetMs = (syncOffsetMs + 500L).coerceAtMost(10_000L) }
                            )
                            Spacer(Modifier.weight(1f))
                            GlassChip(
                                label = if (autoScrollEnabled) "Auto ON" else "Auto OFF",
                                selected = autoScrollEnabled,
                                onClick = { autoScrollEnabled = !autoScrollEnabled }
                            )
                        }
                    }
                }
            }

            // Synchronized Lyrics Viewport
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val viewportHeight = maxHeight
                val density = LocalDensity.current
                val centerScrollOffsetPx = remember(viewportHeight, density) {
                    with(density) { (viewportHeight * 0.30f).roundToPx() }
                }

                // Auto-scroll smoothly whenever activeLineIndex advances
                LaunchedEffect(activeLineIndex, autoScrollEnabled, syncedLines.size) {
                    if (autoScrollEnabled && activeLineIndex in syncedLines.indices) {
                        // Offset by +1 when prelude indicator item is at index 0
                        val targetItemIndex = activeLineIndex + 1
                        listState.animateScrollToItem(
                            index = targetItemIndex,
                            scrollOffset = -centerScrollOffsetPx
                        )
                    }
                }

                when {
                    isLoading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            listOf(0.75f, 0.92f, 0.62f, 0.88f, 0.70f, 0.84f, 0.56f).forEach { frac ->
                                ShimmerGlassBlock(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .height(28.dp),
                                    cornerRadius = 12.dp
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Syncing time-coded lyrics...",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                                color = glass.textSecondary
                            )
                        }
                    }

                    syncedLines.isNotEmpty() -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("synced_lyrics_list"),
                            contentPadding = PaddingValues(
                                start = 18.dp,
                                end = 18.dp,
                                top = viewportHeight * 0.14f,
                                bottom = viewportHeight * 0.34f
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Item 0: Prelude / Instrumental Intro Indicator
                            item(key = "prelude_header") {
                                PreludeIndicator(
                                    isIntroActive = activeLineIndex == -1,
                                    isPlaying = playbackState.isPlaying,
                                    sourceLabel = lyricsResult?.sourceLabel.orEmpty()
                                )
                            }

                            itemsIndexed(
                                items = syncedLines,
                                key = { idx, line -> "${idx}_${line.timestampMs}" }
                            ) { index, line ->
                                val isActive = index == activeLineIndex
                                val isPast = activeLineIndex >= 0 && index < activeLineIndex
                                SyncedLyricLineRow(
                                    line = line,
                                    isActive = isActive,
                                    isPast = isPast,
                                    onClick = {
                                        val targetMs = (line.timestampMs - syncOffsetMs).coerceAtLeast(0L)
                                        onSeek(targetMs)
                                        autoScrollEnabled = true
                                        coroutineScope.launch {
                                            listState.animateScrollToItem(
                                                index = index + 1,
                                                scrollOffset = -centerScrollOffsetPx
                                            )
                                        }
                                    }
                                )
                            }

                            if (!lyricsResult?.copyright.isNullOrBlank()) {
                                item(key = "lyrics_copyright") {
                                    Spacer(Modifier.height(16.dp))
                                    Text(
                                        text = lyricsResult?.copyright.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.textSecondary.copy(alpha = 0.7f),
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )
                                }
                            }
                        }

                        // Top & Bottom smooth edge fade veils
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(34.dp)
                                .background(Brush.verticalGradient(listOf(scrimTop, Color.Transparent)))
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(46.dp)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, scrimBottom)))
                        )

                        // Floating "Sync to Live Line" Pill when user manually scrolled away
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !autoScrollEnabled && activeLineIndex >= 0,
                            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 14.dp)
                        ) {
                            Surface(
                                onClick = {
                                    autoScrollEnabled = true
                                    if (activeLineIndex in syncedLines.indices) {
                                        coroutineScope.launch {
                                            listState.animateScrollToItem(
                                                index = activeLineIndex + 1,
                                                scrollOffset = -centerScrollOffsetPx
                                            )
                                        }
                                    }
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                                shadowElevation = 10.dp,
                                modifier = Modifier.testTag("resync_lyrics_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MyLocation,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Sync to Live Lyric",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 24.dp,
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
                                            .background(HariGold.copy(alpha = 0.16f))
                                            .border(1.dp, HariGold.copy(alpha = 0.45f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Lyrics,
                                            contentDescription = null,
                                            tint = HariGold,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = "Lyrics Unavailable",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = glass.textPrimary
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = lyricsResult?.message
                                            ?: "Synchronized lyrics were not found for this song yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = glass.textSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    Button(
                                        onClick = onRetry,
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Retry Lyrics")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Docked Frosted Playback Scrubber & Transport Strip
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val displayPos = if (isScrubbing) (scrubFraction * durationMs).toLong() else posState.positionMs
                        Text(
                            text = formatDurationMillis(displayPos),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = glass.textSecondary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = Icons.Filled.SkipPrevious,
                                    contentDescription = "Previous track",
                                    tint = glass.textPrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, CyberBlue)))
                                    .border(1.2.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                    .clickable(onClick = onTogglePlayPause)
                                    .testTag("lyrics_play_pause_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (playbackState.isBuffering) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.5.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = Icons.Filled.SkipNext,
                                    contentDescription = "Next track",
                                    tint = glass.textPrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Text(
                            text = formatDurationMillis(durationMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = glass.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreludeIndicator(
    isIntroActive: Boolean,
    isPlaying: Boolean,
    sourceLabel: String
) {
    val glass = LocalHariGlass.current
    val transition = rememberInfiniteTransition(label = "prelude_dots")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "prelude_pulse"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isIntroActive) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                repeat(3) { idx ->
                    val dotAlpha = if (isPlaying) {
                        ((pulse + idx * 0.2f) % 1.0f).coerceIn(0.35f, 1.0f)
                    } else 0.45f
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .alpha(dotAlpha)
                            .clip(CircleShape)
                            .background(HariGold)
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Instrumental intro • Tap any line to jump",
                    style = MaterialTheme.typography.labelSmall,
                    color = HariGold
                )
            }
        } else {
            Text(
                text = "Tap any lyric line to seek",
                style = MaterialTheme.typography.labelSmall,
                color = glass.textSecondary.copy(alpha = 0.72f)
            )
        }
        if (sourceLabel.isNotBlank()) {
            Text(
                text = sourceLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = glass.textSecondary.copy(alpha = 0.72f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SyncedLyricLineRow(
    line: SyncedLyricLine,
    isActive: Boolean,
    isPast: Boolean,
    onClick: () -> Unit
) {
    val glass = LocalHariGlass.current
    val targetAlpha = when {
        isActive -> 1.0f
        isPast -> 0.42f
        else -> 0.72f
    }
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(260),
        label = "lyric_alpha"
    )
    val animatedScale by animateFloatAsState(
        targetValue = if (isActive) 1.02f else 0.985f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "lyric_scale"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            isActive && glass.isDark -> Color.White
            isActive -> MaterialTheme.colorScheme.primary
            else -> glass.textPrimary
        },
        animationSpec = tween(240),
        label = "lyric_color"
    )

    val shape = RoundedCornerShape(18.dp)
    val activeBg = if (isActive) {
        Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.primary.copy(alpha = if (glass.isDark) 0.28f else 0.16f),
                ElectricViolet.copy(alpha = if (glass.isDark) 0.14f else 0.08f)
            )
        )
    } else null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(animatedScale)
            .alpha(animatedAlpha)
            .clip(shape)
            .let { mod ->
                if (activeBg != null) {
                    mod
                        .background(activeBg)
                        .border(1.dp, HariGold.copy(alpha = 0.55f), shape)
                } else mod
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = if (isActive) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isActive) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(HariGold, CyberBlue)))
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = line.text,
                style = if (isActive) {
                    MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium)
                },
                color = textColor
            )
            if (isActive) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = formatDurationMillis(line.timestampMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = HariGold
                )
            }
        }
    }
}
