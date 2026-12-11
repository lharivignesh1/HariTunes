package com.example

import com.example.data.music.SyncedLyricLine
import com.example.data.music.SyncedLyricsService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncedLyricsServiceTest {

    @Test
    fun parseLrc_parsesStandardCentisecondsMillisecondsAndMultiTagLines() {
        val sampleLrc = """
            [ar:Test Artist]
            [ti:Sample Song]
            [00:12.50]First line here
            [00:18.125]Second line with millis
            [00:25.00][01:05.50]Chorus line repeated
            [00:30]Whole second tag
            [00:40.00]
        """.trimIndent()

        val lines = SyncedLyricsService.parseLrc(sampleLrc)

        assertEquals(5, lines.size)
        assertEquals(SyncedLyricLine(12_500L, "First line here"), lines[0])
        assertEquals(SyncedLyricLine(18_125L, "Second line with millis"), lines[1])
        assertEquals(SyncedLyricLine(25_000L, "Chorus line repeated"), lines[2])
        assertEquals(SyncedLyricLine(30_000L, "Whole second tag"), lines[3])
        assertEquals(SyncedLyricLine(65_500L, "Chorus line repeated"), lines[4])
    }

    @Test
    fun buildAutoPacedLines_generatesMonotonicTimestampsWithinTrackDuration() {
        val plainLines = listOf(
            "Opening short line",
            "A much longer middle verse line that should take slightly more time to sing",
            "Final closing line"
        )
        val durationMs = 180_000L

        val paced = SyncedLyricsService.buildAutoPacedLines(plainLines, durationMs)

        assertEquals(3, paced.size)
        assertTrue(paced[0].timestampMs in 2_000L..18_000L)
        assertTrue(paced[1].timestampMs > paced[0].timestampMs)
        assertTrue(paced[2].timestampMs > paced[1].timestampMs)
        assertTrue(paced[2].timestampMs < durationMs)

        val spanLine1 = paced[1].timestampMs - paced[0].timestampMs
        val spanLine2 = paced[2].timestampMs - paced[1].timestampMs
        assertTrue("Longer line should receive larger pacing duration", spanLine2 > spanLine1)
    }

    @Test
    fun findActiveLineIndex_tracksPlaybackPositionAndOffsetAccurately() {
        val lines = listOf(
            SyncedLyricLine(10_000L, "Line 0"),
            SyncedLyricLine(20_000L, "Line 1"),
            SyncedLyricLine(35_000L, "Line 2"),
            SyncedLyricLine(50_000L, "Line 3")
        )

        // Before first lyric line (instrumental intro)
        assertEquals(-1, SyncedLyricsService.findActiveLineIndex(lines, positionMs = 4_500L))
        // Exact match on first line
        assertEquals(0, SyncedLyricsService.findActiveLineIndex(lines, positionMs = 10_000L))
        // Mid-way between Line 1 and Line 2
        assertEquals(1, SyncedLyricsService.findActiveLineIndex(lines, positionMs = 28_000L))
        // Positive timing offset shifts ahead into Line 2
        assertEquals(2, SyncedLyricsService.findActiveLineIndex(lines, positionMs = 34_600L, offsetMs = 500L))
        // Negative timing offset holds back on Line 1
        assertEquals(1, SyncedLyricsService.findActiveLineIndex(lines, positionMs = 35_200L, offsetMs = -500L))
        // Past final line stays on last index
        assertEquals(3, SyncedLyricsService.findActiveLineIndex(lines, positionMs = 120_000L))
    }
}
