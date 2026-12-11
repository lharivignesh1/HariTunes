package com.example.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.R
import com.example.data.music.PlaybackType
import com.example.data.music.Track
import com.example.data.music.providers.ProviderApiConfig
import com.example.ui.theme.CrystalCyan
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.HariGold
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalHariGlass

@Composable
fun GlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val glass = LocalHariGlass.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(glass.background)
    ) {
        GlassAtmosphericCanvas()
        content()
    }
}

/**
 * Isolated draw-phase atmospheric light field behind all glass panels so every translucent card
 * shows genuine depth and refraction with zero parent recompositions.
 */
@Composable
private fun GlassAtmosphericCanvas() {
    val glass = LocalHariGlass.current
    var animateDrift by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Defer infinite ambient drift until after the initial SurfaceSyncGroup frame commits
        withFrameNanos { }
        animateDrift = true
    }

    val driftA = if (animateDrift) {
        val drift = rememberInfiniteTransition(label = "glass_atmosphere")
        drift.animateFloat(
            initialValue = 0f,
            targetValue = 0.14f,
            animationSpec = infiniteRepeatable(tween(14000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "driftA"
        )
    } else null

    val driftB = if (animateDrift) {
        val drift = rememberInfiniteTransition(label = "glass_atmosphere_b")
        drift.animateFloat(
            initialValue = 0f,
            targetValue = 0.16f,
            animationSpec = infiniteRepeatable(tween(16000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "driftB"
        )
    } else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val primaryCenter = Offset(size.width * 0.08f, size.height * 0.09f)
                val primaryRadius = (size.width * 0.96f).coerceAtLeast(1f)
                val primaryBrush = Brush.radialGradient(
                    colors = listOf(glass.glowPrimary, Color.Transparent),
                    center = primaryCenter,
                    radius = primaryRadius
                )

                val secondaryCenter = Offset(size.width * 0.92f, size.height * 0.34f)
                val secondaryRadius = (size.width * 0.88f).coerceAtLeast(1f)
                val secondaryBrush = Brush.radialGradient(
                    colors = listOf(glass.glowSecondary, Color.Transparent),
                    center = secondaryCenter,
                    radius = secondaryRadius
                )

                val cyanCenter = Offset(size.width * 0.18f, size.height * 0.78f)
                val cyanRadius = (size.width * 0.76f).coerceAtLeast(1f)
                val cyanBrush = Brush.radialGradient(
                    colors = listOf(
                        CrystalCyan.copy(alpha = if (glass.isDark) 0.11f else 0.09f),
                        Color.Transparent
                    ),
                    center = cyanCenter,
                    radius = cyanRadius
                )

                val goldCenter = Offset(size.width * 0.82f, size.height * 0.90f)
                val goldRadius = (size.width * 0.68f).coerceAtLeast(1f)
                val goldBrush = Brush.radialGradient(
                    colors = listOf(
                        glass.goldAccent.copy(alpha = if (glass.isDark) 0.12f else 0.08f),
                        Color.Transparent
                    ),
                    center = goldCenter,
                    radius = goldRadius
                )

                onDrawBehind {
                    val dx = size.width * (driftA?.value ?: 0f)
                    val dy = size.height * (driftB?.value ?: 0f)

                    // Top-left deep sapphire/violet aurora
                    translate(left = dx) {
                        drawCircle(brush = primaryBrush, radius = primaryRadius, center = primaryCenter)
                    }
                    // Right-side crystal cyan/blue light beam
                    translate(top = dy) {
                        drawCircle(brush = secondaryBrush, radius = secondaryRadius, center = secondaryCenter)
                    }
                    // Lower-left subtle crystalline cyan-violet depth
                    drawCircle(brush = cyanBrush, radius = cyanRadius, center = cyanCenter)
                    // Bottom-right subtle warm gold glow
                    drawCircle(brush = goldBrush, radius = goldRadius, center = goldCenter)
                }
            }
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    fillColor: Color? = null,
    borderColor: Color? = null,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable () -> Unit
) {
    val glass = LocalHariGlass.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val surfaceFill = fillColor ?: glass.cardFill

    // Directional physical glass bevel: bright top-left specular rim -> soft translucent bottom-right
    val bevelBorder = remember(glass.isDark, glass.rimTop, glass.rimMid, glass.rimBottom, borderColor) {
        if (borderColor != null) {
            Brush.linearGradient(
                listOf(
                    glass.rimTop.copy(alpha = if (glass.isDark) 0.58f else 0.90f),
                    borderColor,
                    borderColor.copy(alpha = 0.34f)
                )
            )
        } else {
            Brush.linearGradient(
                listOf(
                    glass.rimTop,
                    glass.rimMid,
                    glass.rimBottom
                )
            )
        }
    }

    // Subtle frosted crystal surface sheen across the glass pane
    val frostSheen = remember(glass.sheenTop, glass.sheenBottom) {
        Brush.linearGradient(
            colors = listOf(
                glass.sheenTop,
                Color.Transparent,
                glass.sheenBottom
            )
        )
    }

    val baseMod = modifier
        .clip(shape)
        .background(surfaceFill)
        .background(frostSheen)
        .drawWithCache {
            val specularBrush = Brush.horizontalGradient(
                listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = if (glass.isDark) 0.34f else 0.88f),
                    Color.White.copy(alpha = if (glass.isDark) 0.14f else 0.45f),
                    Color.Transparent
                )
            )
            val startX = cornerRadius.toPx() * 0.8f
            val endX = (size.width - startX).coerceAtLeast(startX)
            val y = 1.dp.toPx()
            val stroke = 0.9.dp.toPx()
            onDrawBehind {
                // Razor-thin inner top specular highlight line (polished glass thickness cue)
                drawLine(
                    brush = specularBrush,
                    start = Offset(startX, y),
                    end = Offset(endX, y),
                    strokeWidth = stroke
                )
            }
        }
        .border(BorderStroke(1.dp, bevelBorder), shape)
        .let {
            if (onClick != null) it.clickable(onClick = onClick) else it
        }

    Box(modifier = baseMod.padding(contentPadding)) {
        content()
    }
}

@Composable
fun GlassChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalHariGlass.current
    val shape = CircleShape

    val bgBrush = if (selected) {
        Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                CyberBlue.copy(alpha = 0.82f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                glass.cardFill.copy(alpha = (glass.cardFill.alpha + 0.08f).coerceAtMost(1f)),
                glass.cardFill
            )
        )
    }

    val rimBrush = if (selected) {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.72f),
                CyberBlue.copy(alpha = 0.65f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                glass.rimTop,
                glass.rimBottom
            )
        )
    }

    val textColor = if (selected) Color.White else glass.textPrimary

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minHeight = 38.dp)
            .clip(shape)
            .background(bgBrush)
            .border(1.dp, rimBrush, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ShimmerGlassBlock(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp
) {
    val glass = LocalHariGlass.current
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.30f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "shimmer_alpha"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(glass.cardElevated.copy(alpha = alpha))
            .border(1.dp, glass.rimMid, RoundedCornerShape(cornerRadius))
    )
}

@Composable
fun HariLogoBadge(
    size: Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Color(0xFF030415))
            .border(
                1.2.dp,
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), CyberBlue.copy(alpha = 0.72f), ElectricViolet.copy(alpha = 0.65f))),
                shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.hari_tunes_logo),
            contentDescription = "Hari Tunes Logo",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    }
}

@Composable
fun TrackArtwork(
    url: String,
    contentDescription: String,
    size: Dp = 52.dp,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val glass = LocalHariGlass.current
    val shape = RoundedCornerShape(cornerRadius)
    if (url.isBlank()) {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(size * 0.45f)
            )
        }
    } else {
        SubcomposeAsyncImage(
            model = url,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(glass.cardElevated),
            loading = {
                ShimmerGlassBlock(modifier = Modifier.fillMaxSize(), cornerRadius = cornerRadius)
            },
            error = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(size * 0.4f)
                    )
                }
            }
        )
    }
}

@Composable
fun AnimatedEqualizerBars(
    isPlaying: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "eq_bars")
    val bar1 = transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "b1"
    )
    val bar2 = transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(340, easing = LinearEasing), RepeatMode.Reverse),
        label = "b2"
    )
    val bar3 = transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(510, easing = LinearEasing), RepeatMode.Reverse),
        label = "b3"
    )

    Canvas(
        modifier = modifier
            .width(13.dp)
            .height(16.dp)
    ) {
        val barWidth = 3.dp.toPx()
        val gap = 2.dp.toPx()
        val corner = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        val idleHeight = 4.dp.toPx()
        val fractions = floatArrayOf(bar1.value, bar2.value, bar3.value)
        for (i in 0..2) {
            val h = if (isPlaying) size.height * fractions[i] else idleHeight
            val x = i * (barWidth + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - h),
                size = Size(barWidth, h),
                cornerRadius = corner
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val glass = LocalHariGlass.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = glass.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actionLabel != null && onActionClick != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
fun TrackRowItem(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenArtist: ((String) -> Unit)? = null,
    showProviderBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val glass = LocalHariGlass.current
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        fillColor = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = if (glass.isDark) 0.24f else 0.14f) else null,
        borderColor = if (isCurrent) HariGold.copy(alpha = 0.72f) else null,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center) {
                TrackArtwork(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    size = 50.dp,
                    cornerRadius = 12.dp,
                    modifier = Modifier.border(0.8.dp, glass.rimTop.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                )
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.48f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedEqualizerBars(isPlaying = isPlaying, color = HariGold)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    color = if (isCurrent) HariGold else glass.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (track.durationSec > 0) {
                        Text(
                            text = " • ${formatDurationSeconds(track.durationSec)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = glass.textSecondary.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                    }
                }
                if (showProviderBadge || track.sourceProvider != "JioSaavn") {
                    Spacer(Modifier.height(4.dp))
                    TrackProviderMetaRow(track = track)
                }
            }
            IconButton(onClick = onToggleLike, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (isLiked) "Unlike song" else "Like song",
                    tint = if (isLiked) Color(0xFFEC4899) else glass.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Track options",
                        tint = glass.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Play Next") },
                        leadingIcon = { Icon(Icons.Filled.QueuePlayNext, null) },
                        onClick = { menuExpanded = false; onPlayNext() }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Queue") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                        onClick = { menuExpanded = false; onAddToQueue() }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Playlist") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
                        onClick = { menuExpanded = false; onAddToPlaylist() }
                    )
                    if (onOpenArtist != null && !track.isLocal) {
                        val primaryArtist = track.artist.split(",").firstOrNull()?.trim().orEmpty()
                        if (primaryArtist.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("Go to Artist") },
                                leadingIcon = { Icon(Icons.Filled.Person, null) },
                                onClick = { menuExpanded = false; onOpenArtist(primaryArtist) }
                            )
                        }
                    }
                    if (ProviderApiConfig.isSafeExternalUrl(track.externalUrl)) {
                        DropdownMenuItem(
                            text = { Text("Open in ${track.sourceProvider}") },
                            leadingIcon = { Icon(Icons.Filled.Share, null) },
                            onClick = {
                                menuExpanded = false
                                ProviderApiConfig.openSafeExternalUrl(context, track.externalUrl)
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Share Song") },
                        leadingIcon = { Icon(Icons.Filled.Share, null) },
                        onClick = {
                            menuExpanded = false
                            shareText(
                                context,
                                "Share Song",
                                "Listening to \"${track.title}\" by ${track.artist} on Hari Tunes"
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun TrackProviderMetaRow(track: Track, modifier: Modifier = Modifier) {
    val providerAccent = when (track.sourceProvider.lowercase()) {
        "audius" -> Color(0xFFCC0FE0)
        "jamendo" -> Color(0xFF10B981)
        "spotify" -> Color(0xFF1DB954)
        "youtube" -> Color(0xFFFF3B30)
        "internet archive" -> Color(0xFFF59E0B)
        else -> CyberBlue
    }
    val availabilityLabel = when (track.playbackType) {
        PlaybackType.DIRECT_STREAM -> "Stream"
        PlaybackType.EMBEDDED_PLAYER -> "YT Embed"
        PlaybackType.EXTERNAL_PLAYBACK -> if (track.sourceProvider.equals("Spotify", true)) "Open Spotify" else "External"
        PlaybackType.UNAVAILABLE -> "Unavailable"
    }
    val availabilityColor = when (track.playbackType) {
        PlaybackType.DIRECT_STREAM -> Color(0xFF10B981)
        PlaybackType.EMBEDDED_PLAYER -> Color(0xFFFF5252)
        PlaybackType.EXTERNAL_PLAYBACK -> HariGold
        PlaybackType.UNAVAILABLE -> MaterialTheme.colorScheme.error
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = providerAccent.copy(alpha = 0.16f),
            border = BorderStroke(0.7.dp, providerAccent.copy(alpha = 0.45f))
        ) {
            Text(
                text = track.sourceProvider,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = providerAccent,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
        Surface(
            shape = CircleShape,
            color = availabilityColor.copy(alpha = 0.14f),
            border = BorderStroke(0.7.dp, availabilityColor.copy(alpha = 0.40f))
        ) {
            Text(
                text = availabilityLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = availabilityColor,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
        track.license?.name?.takeIf { it.isNotBlank() && track.sourceProvider != "Audius" }?.let { lic ->
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.08f),
                border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.22f))
            ) {
                Text(
                    text = lic,
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalHariGlass.current.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun TrackSquareCard(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalHariGlass.current
    GlassCard(
        modifier = modifier.width(154.dp),
        cornerRadius = 20.dp,
        fillColor = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = if (glass.isDark) 0.24f else 0.14f) else null,
        borderColor = if (isCurrent) HariGold.copy(alpha = 0.72f) else null,
        contentPadding = PaddingValues(10.dp),
        onClick = onClick
    ) {
        Column {
            Box {
                TrackArtwork(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    size = 134.dp,
                    cornerRadius = 15.dp,
                    modifier = Modifier.border(0.8.dp, glass.rimTop.copy(alpha = 0.45f), RoundedCornerShape(15.dp))
                )
                // Frosted glass play lens button
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (isCurrent) Brush.linearGradient(listOf(HariGold, ElectricViolet))
                            else Brush.linearGradient(listOf(Color(0xB3101528), MaterialTheme.colorScheme.primary.copy(alpha = 0.86f)))
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCurrent) {
                        AnimatedEqualizerBars(isPlaying = isPlaying, color = Color.White)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play ${track.title}",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (isCurrent) HariGold else glass.textPrimary,
                maxLines = 1,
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
        }
    }
}

fun formatDurationMillis(ms: Long): String = formatDurationSeconds((ms / 1000L).toInt())

fun formatDurationSeconds(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hrs = safe / 3600
    val mins = (safe % 3600) / 60
    val secs = safe % 60
    return if (hrs > 0) {
        String.format("%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format("%d:%02d", mins, secs)
    }
}

fun shareText(context: Context, chooserTitle: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, chooserTitle))
}
