package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.music.Track
import com.example.player.PlaybackUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassChip
import com.example.ui.components.ShimmerGlassBlock
import com.example.ui.components.TrackRowItem
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.HariGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalHariGlass
import com.example.viewmodel.AiDjUiState

private val AI_DJ_PROMPTS = listOf(
    "Late night chill drive mix",
    "High energy Anirudh gym workout",
    "Romantic Tamil & Hindi melodies",
    "Songs similar to Aasa Kooda",
    "A.R. Rahman timeless classics",
    "Focus & calm study session",
    "90s Tamil evergreen gold"
)

@Composable
fun AiDjScreen(
    aiState: AiDjUiState,
    playbackState: PlaybackUiState,
    isTrackLiked: (String) -> Boolean,
    onAskDj: (String) -> Unit,
    onRetryDj: () -> Unit,
    onCancelDj: () -> Unit,
    onClearHistory: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onShuffleTracks: (List<Track>) -> Unit,
    onSavePlaylist: (String, String, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenArtist: (String) -> Unit,
    bottomPadding: Dp
) {
    val glass = LocalHariGlass.current
    val keyboard = LocalSoftwareKeyboardController.current
    var promptText by remember { mutableStateOf("") }

    fun submitPrompt() {
        val clean = promptText.trim()
        if (clean.isNotEmpty() && !aiState.isLoading) {
            keyboard?.hide()
            onAskDj(clean)
            promptText = ""
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai_dj_screen"),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Original OriginOS 7 Glass AI DJ Header Card
        item(key = "ai_dj_header") {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                cornerRadius = 26.dp,
                fillColor = ElectricViolet.copy(alpha = if (glass.isDark) 0.20f else 0.10f),
                borderColor = HariGold.copy(alpha = 0.55f),
                contentPadding = PaddingValues(18.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AiDjAuraOrb(isLoading = aiState.isLoading)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "HARI AI DJ",
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = glass.textPrimary
                            )
                            Text(
                                text = "Personal music curator & mood-based playlist engine",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        }
                        if (aiState.history.isNotEmpty() && !aiState.isLoading) {
                            IconButton(
                                onClick = onClearHistory,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("ai_dj_clear_history")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteSweep,
                                    contentDescription = "Clear AI DJ history",
                                    tint = glass.textSecondary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_dj_prompt_input"),
                        placeholder = {
                            Text(
                                text = "Ask for a mood, workout mix, or artist vibe...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        shape = RoundedCornerShape(18.dp),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitPrompt() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HariGold,
                            unfocusedBorderColor = glass.border,
                            focusedContainerColor = glass.cardFill,
                            unfocusedContainerColor = glass.cardFill,
                            cursorColor = HariGold
                        ),
                        trailingIcon = {
                            val canSend = promptText.isNotBlank() && !aiState.isLoading
                            IconButton(
                                onClick = { submitPrompt() },
                                enabled = canSend,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("ai_dj_send_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send to AI DJ",
                                    tint = if (canSend) HariGold else glass.textSecondary
                                )
                            }
                        }
                    )
                }
            }
        }

        // Quick Prompt Chips
        item(key = "ai_dj_prompts") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(AI_DJ_PROMPTS, key = { it }) { suggestion ->
                    GlassChip(
                        label = suggestion,
                        selected = false,
                        onClick = {
                            if (!aiState.isLoading) {
                                keyboard?.hide()
                                onAskDj(suggestion)
                            }
                        }
                    )
                }
            }
        }

        // Loading State with Cancel Action
        if (aiState.isLoading) {
            item(key = "ai_dj_loading") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp,
                        borderColor = HariGold.copy(alpha = 0.55f),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = HariGold,
                                strokeWidth = 2.5.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = aiState.statusText.ifBlank { "Curating mix..." },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = glass.textPrimary
                                )
                                Text(
                                    text = "\"${aiState.lastPrompt}\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = onCancelDj,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("ai_dj_cancel_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Cancel AI DJ request",
                                    tint = glass.textSecondary
                                )
                            }
                        }
                    }
                    repeat(3) {
                        ShimmerGlassBlock(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp),
                            cornerRadius = 18.dp
                        )
                    }
                }
            }
        }

        // Error State with One-Tap Retry
        if (aiState.errorMessage != null) {
            item(key = "ai_dj_error") {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    cornerRadius = 20.dp,
                    fillColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                    borderColor = MaterialTheme.colorScheme.error,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = aiState.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        if (aiState.lastPrompt.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onRetryDj)
                                    .testTag("ai_dj_retry_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Retry AI DJ",
                                        tint = MaterialTheme.colorScheme.onError,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Retry",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onError
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Empty Welcome Card
        if (aiState.history.isEmpty() && !aiState.isLoading) {
            item(key = "ai_dj_empty") {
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
                        Icon(
                            imageVector = Icons.Filled.Headphones,
                            contentDescription = null,
                            tint = HariGold,
                            modifier = Modifier.size(38.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Tell HARI AI DJ your mood",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = glass.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap a quick prompt or describe your ideal vibe to generate a live playable playlist.",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // AI Curated Sessions History
        items(
            items = aiState.history,
            key = { (prompt, resp) -> "${prompt}_${resp.playlistTitle}_${resp.resolvedTracks.size}" }
        ) { (prompt, response) ->
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (prompt.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = glass.cardElevated,
                        border = BorderStroke(1.dp, glass.border)
                    ) {
                        Text(
                            text = "You: \"$prompt\"",
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.textSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 24.dp,
                    fillColor = ElectricViolet.copy(alpha = if (glass.isDark) 0.16f else 0.08f),
                    borderColor = HariGold.copy(alpha = 0.45f),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = HariGold.copy(alpha = 0.2f),
                                border = BorderStroke(0.8.dp, HariGold.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = response.moodTag.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = HariGold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Text(
                                text = "${response.resolvedTracks.size} LIVE TRACKS",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = CyberBlue
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = response.playlistTitle,
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = glass.textPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = response.djIntro,
                            style = MaterialTheme.typography.bodyMedium,
                            color = glass.textSecondary
                        )
                        if (response.insight.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = response.insight,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }

                        if (response.resolvedTracks.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        onPlayTrack(response.resolvedTracks.first(), response.resolvedTracks)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = HariGold,
                                        contentColor = Color(0xFF1A1205)
                                    ),
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play Mix", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { onShuffleTracks(response.resolvedTracks) },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, HariGold.copy(alpha = 0.55f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle mix", modifier = Modifier.size(18.dp))
                                }
                                OutlinedButton(
                                    onClick = {
                                        onSavePlaylist(response.playlistTitle, response.djIntro, response.resolvedTracks)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, glass.border),
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save")
                                }
                            }
                        } else {
                            Spacer(Modifier.height(10.dp))
                            TextButton(
                                onClick = { onAskDj(prompt) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("No streams resolved — tap to re-curate")
                            }
                        }
                    }
                }

                response.resolvedTracks.forEach { track ->
                    TrackRowItem(
                        track = track,
                        isCurrent = playbackState.currentTrack?.id == track.id,
                        isPlaying = playbackState.isPlaying,
                        isLiked = isTrackLiked(track.id),
                        onClick = { onPlayTrack(track, response.resolvedTracks) },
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
}

/**
 * Draw-phase rotating aura orb with the classic HariGold + ElectricViolet + CyberBlue palette.
 */
@Composable
private fun AiDjAuraOrb(isLoading: Boolean) {
    val orbAnim = rememberInfiniteTransition(label = "ai_dj_orb")
    val ringRotation = orbAnim.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart),
        label = "ring_rot"
    )
    val orbPulse = orbAnim.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "orb_pulse"
    )

    Box(
        modifier = Modifier.size(54.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .graphicsLayer {
                    rotationZ = ringRotation.value
                    val s = if (isLoading) orbPulse.value else 1f
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .border(
                    width = 2.dp,
                    brush = Brush.sweepGradient(
                        listOf(HariGold, ElectricViolet, CyberBlue, HariGold)
                    ),
                    shape = CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(listOf(HariGold, ElectricViolet, CyberBlue))
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = "HARI AI DJ",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
