package com.example.data.music

import com.example.data.music.providers.LrclibProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap

/**
 * Fetches time-synchronized LRC lyrics from [LrclibProvider] and falls back seamlessly to
 * JioSaavn lyrics (for JioSaavn tracks) with smart duration-weighted timestamp estimation so
 * songs with lyrics support synchronized scrolling and tap-to-seek. Never fabricates lyrics.
 */
class SyncedLyricsService(
    private val musicApi: JioSaavnApiClient,
    private val lrclibProvider: LrclibProvider = LrclibProvider()
) {

    private data class CacheEntry(val result: LyricsResult, val expiresAt: Long)

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    companion object {
        private const val CACHE_TTL_MS = 15 * 60 * 1000L
        private val LRC_TAG_REGEX = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")

        /**
         * Parses standard LRC text (supporting multiple timestamps per line and
         * 2- or 3-digit fractional seconds) into chronologically sorted lines.
         */
        fun parseLrc(rawLrc: String): List<SyncedLyricLine> {
            if (rawLrc.isBlank()) return emptyList()
            val parsed = mutableListOf<SyncedLyricLine>()
            rawLrc.lineSequence().forEach { rawLine ->
                val matches = LRC_TAG_REGEX.findAll(rawLine).toList()
                if (matches.isEmpty()) return@forEach
                val text = rawLine.replace(LRC_TAG_REGEX, "").trim()
                if (text.isEmpty()) return@forEach

                for (m in matches) {
                    val mins = m.groupValues[1].toLongOrNull() ?: continue
                    val secs = m.groupValues[2].toLongOrNull() ?: continue
                    val fracStr = m.groupValues.getOrNull(3).orEmpty()
                    val millis = when (fracStr.length) {
                        0 -> 0L
                        1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                        else -> fracStr.take(3).toLongOrNull() ?: 0L
                    }
                    val totalMs = (mins * 60_000L) + (secs * 1_000L) + millis
                    parsed.add(SyncedLyricLine(timestampMs = totalMs, text = text))
                }
            }
            return parsed.sortedBy { it.timestampMs }
        }

        /**
         * Generates evenly weighted estimated timestamps across the track duration
         * when only plain text lyrics are available, leaving a realistic intro/outro margin.
         */
        fun buildAutoPacedLines(plainLines: List<String>, durationMs: Long): List<SyncedLyricLine> {
            val cleanLines = plainLines.map { it.trim() }.filter { it.isNotEmpty() }
            if (cleanLines.isEmpty()) return emptyList()

            val effectiveDuration = if (durationMs >= 20_000L) durationMs else (cleanLines.size * 3_500L)
            val introMs = (effectiveDuration * 0.07).toLong().coerceIn(2_000L, 18_000L)
            val outroMs = (effectiveDuration * 0.05).toLong().coerceIn(2_000L, 12_000L)
            val activeSpanMs = (effectiveDuration - introMs - outroMs).coerceAtLeast(cleanLines.size * 1_500L)

            val weights = cleanLines.map { line -> 12.0 + line.length.coerceIn(6, 90).toDouble() }
            val totalWeight = weights.sum().coerceAtLeast(1.0)

            var cumulativeMs = introMs.toDouble()
            return cleanLines.mapIndexed { idx, line ->
                val ts = cumulativeMs.toLong().coerceAtLeast(0L)
                cumulativeMs += (weights[idx] / totalWeight) * activeSpanMs
                SyncedLyricLine(timestampMs = ts, text = line)
            }
        }

        /**
         * Binary search for the active lyric index given ExoPlayer's current playback position.
         * Returns -1 if playback is currently before the first lyric line (instrumental intro).
         */
        fun findActiveLineIndex(
            lines: List<SyncedLyricLine>,
            positionMs: Long,
            offsetMs: Long = 0L
        ): Int {
            if (lines.isEmpty()) return -1
            val adjustedPos = positionMs + offsetMs
            if (adjustedPos < lines.first().timestampMs) return -1

            var low = 0
            var high = lines.lastIndex
            var result = 0
            while (low <= high) {
                val mid = (low + high) ushr 1
                if (lines[mid].timestampMs <= adjustedPos) {
                    result = mid
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            return result
        }
    }

    fun clearCache() {
        cache.clear()
    }

    suspend fun fetchSyncedLyrics(track: Track, durationMs: Long): LyricsResult {
        if (track.id.isBlank() || track.id.startsWith("pod_")) {
            return LyricsResult(
                songId = track.id,
                lyrics = "",
                available = false,
                message = "Synchronized lyrics are unavailable for podcast episodes."
            )
        }

        val now = System.currentTimeMillis()
        cache[track.id]?.takeIf { it.expiresAt > now }?.let { return it.result }

        val effectiveDurationMs = durationMs.takeIf { it > 0L } ?: (track.durationSec * 1000L)
        val isJioSaavnTrack = !track.isLocal && track.sourceProvider.equals("JioSaavn", ignoreCase = true)
        val result = coroutineScope {
            val lrcDeferred = async { lrclibProvider.fetchLyrics(track, effectiveDurationMs) }
            val saavnDeferred = async {
                if (isJioSaavnTrack) musicApi.fetchLyrics(track.id).getOrNull() else null
            }

            val lrcCandidate = lrcDeferred.await()
            val saavnLyrics = saavnDeferred.await()

            when {
                // 1. Best case: genuine time-coded LRC from LRCLIB
                lrcCandidate != null && lrcCandidate.syncedLines.isNotEmpty() -> {
                    lrcCandidate.copy(
                        copyright = saavnLyrics?.copyright.orEmpty().ifBlank { lrcCandidate.copyright }
                    )
                }
                // 2. Fallback: JioSaavn plain lyrics with smart auto-paced timestamps
                saavnLyrics != null && saavnLyrics.available && saavnLyrics.lines.isNotEmpty() -> {
                    val autoLines = buildAutoPacedLines(saavnLyrics.lines, effectiveDurationMs)
                    saavnLyrics.copy(
                        syncedLines = autoLines,
                        isTimeSynced = false,
                        sourceLabel = "JioSaavn • Auto-Synced"
                    )
                }
                // 3. Fallback: LRCLIB plain lyrics with smart auto-paced timestamps
                lrcCandidate != null && lrcCandidate.lines.isNotEmpty() -> {
                    val autoLines = buildAutoPacedLines(lrcCandidate.lines, effectiveDurationMs)
                    lrcCandidate.copy(
                        syncedLines = autoLines,
                        isTimeSynced = false,
                        sourceLabel = "LRCLIB • Auto-Synced"
                    )
                }
                else -> {
                    LyricsResult(
                        songId = track.id,
                        lyrics = "",
                        available = false,
                        message = saavnLyrics?.message ?: "Lyrics are not available for \"${track.title}\" yet."
                    )
                }
            }
        }

        if (result.available) {
            cache[track.id] = CacheEntry(result, now + CACHE_TTL_MS)
        }
        return result
    }
}
