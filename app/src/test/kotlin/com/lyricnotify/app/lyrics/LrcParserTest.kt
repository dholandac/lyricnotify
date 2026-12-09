package com.lyricnotify.app.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LrcParserTest {

    @Test
    fun parseStandardAndMultiTimestampLines() {
        val lrc = """
            [ti:Sample Song]
            [00:10.50] First line
            [00:15.250][01:00.00] Chorus line
            [00:12.00] Earlier line
        """.trimIndent()

        val parsed = LrcParser.parse(lrc)
        assertEquals(4, parsed.size)
        assertEquals(LyricLine(10_500L, "First line"), parsed[0])
        assertEquals(LyricLine(12_000L, "Earlier line"), parsed[1])
        assertEquals(LyricLine(15_250L, "Chorus line"), parsed[2])
        assertEquals(LyricLine(60_000L, "Chorus line"), parsed[3])
    }

    @Test
    fun findActiveLineAndNextLine() {
        val lines = listOf(
            LyricLine(5_000L, "Line 1"),
            LyricLine(10_000L, ""),
            LyricLine(15_000L, "Line 2"),
        )

        assertEquals(-1, LrcParser.findActiveLineIndex(lines, 2_000L))
        assertEquals(0, LrcParser.findActiveLineIndex(lines, 5_000L))
        assertEquals(0, LrcParser.findActiveLineIndex(lines, 9_999L))
        assertEquals(1, LrcParser.findActiveLineIndex(lines, 10_000L))
        assertEquals(2, LrcParser.findActiveLineIndex(lines, 20_000L))

        assertEquals("Line 2", LrcParser.findNextLineText(lines, 0))
        assertEquals("", LrcParser.findNextLineText(lines, 2))
    }

    @Test
    fun computeDelayAndInterpolatePosition() {
        val lines = listOf(
            LyricLine(5_000L, "Line 1"),
            LyricLine(9_000L, "Line 2"),
        )

        assertEquals(3_000L, LrcParser.computeDelayUntilNextLineMs(lines, 0, 6_000L, 1f))
        assertEquals(1_500L, LrcParser.computeDelayUntilNextLineMs(lines, 0, 6_000L, 2f))
        assertNull(LrcParser.computeDelayUntilNextLineMs(lines, 1, 9_500L, 1f))

        val interpolated = LrcParser.interpolatePositionMs(
            basePositionMs = 10_000L,
            lastUpdateElapsedMs = 100_000L,
            nowElapsedMs = 102_500L,
            isPlaying = true,
            playbackSpeed = 1f,
            offsetMs = 250L,
        )
        assertEquals(12_750L, interpolated)
    }
}
