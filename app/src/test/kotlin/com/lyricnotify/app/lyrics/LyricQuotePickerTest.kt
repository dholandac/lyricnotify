package com.lyricnotify.app.lyrics

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricQuotePickerTest {

    @Test
    fun rejectsShortWordsVocalizationsAndTags() {
        assertFalse(LyricQuotePicker.isHighQualityLine("Yeah"))
        assertFalse(LyricQuotePicker.isHighQualityLine("Oh oh oh yeah"))
        assertFalse(LyricQuotePicker.isHighQualityLine("La la la la la la"))
        assertFalse(LyricQuotePicker.isHighQualityLine("[Chorus]"))
        assertFalse(LyricQuotePicker.isHighQualityLine("(Ooh yeah baby)"))
        assertTrue(LyricQuotePicker.isHighQualityLine("Even when the night changes it will never change me"))
    }

    @Test
    fun prioritizesRepeatedChorusLinesAndPairsNextLine() {
        val song = CachedSongLyrics(
            trackTitle = "Sample Track",
            artistName = "Sample Artist",
            lines = listOf(
                LyricLine(1_000L, "Oh yeah"),
                LyricLine(5_000L, "This is a one time verse line from the intro"),
                LyricLine(10_000L, "We are running through the city lights tonight"),
                LyricLine(14_000L, "Never looking back until the morning comes"),
                LyricLine(30_000L, "We are running through the city lights tonight"),
                LyricLine(34_000L, "Never looking back until the morning comes"),
            ),
        )

        val picked = LyricQuotePicker.pickQuote(listOf(song), random = Random(42))
        assertNotNull(picked)
        assertEquals("Sample Track", picked!!.trackTitle)
        assertEquals("Sample Artist", picked.artistName)
        assertTrue(
            picked.line == "We are running through the city lights tonight" ||
                picked.line == "Never looking back until the morning comes",
        )
        if (picked.line == "We are running through the city lights tonight") {
            assertEquals("Never looking back until the morning comes", picked.nextLine)
        }
    }

    @Test
    fun excludesCurrentLineWhenAlternativeExists() {
        val song = CachedSongLyrics(
            trackTitle = "Track",
            artistName = "Artist",
            lines = listOf(
                LyricLine(1_000L, "First memorable chorus line right here"),
                LyricLine(5_000L, "Second memorable chorus line right here"),
                LyricLine(20_000L, "First memorable chorus line right here"),
                LyricLine(24_000L, "Second memorable chorus line right here"),
            ),
        )

        val picked = LyricQuotePicker.pickQuote(
            songs = listOf(song),
            excludeLine = "First memorable chorus line right here",
            random = Random(0),
        )
        assertNotNull(picked)
        assertNotEquals("First memorable chorus line right here", picked!!.line)
        assertEquals("Second memorable chorus line right here", picked.line)
    }
}
