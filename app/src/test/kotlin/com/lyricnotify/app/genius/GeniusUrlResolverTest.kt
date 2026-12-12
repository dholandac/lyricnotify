package com.lyricnotify.app.genius

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeniusUrlResolverTest {

    @Test
    fun cleansTrackTitleAndBuildsFallbackSearchUrl() {
        assertEquals("Let It Happen", GeniusUrlResolver.cleanTitle("Let It Happen - 2015 Remaster"))
        assertEquals("Time", GeniusUrlResolver.cleanTitle("Time (Remastered 2011)"))
        assertEquals(
            "https://genius.com/search?q=Tame+Impala+Let+It+Happen",
            GeniusUrlResolver.buildSearchUrl("Let It Happen (Radio Edit)", "Tame Impala, Someone"),
        )
    }

    @Test
    fun picksMatchingArtistSongFromGeniusMultiSearchJson() {
        val sampleJson = """
            {
              "response": {
                "sections": [
                  {
                    "type": "song",
                    "hits": [
                      {
                        "type": "song",
                        "result": {
                          "title": "Yellow",
                          "primary_artist": { "name": "Other Band" },
                          "url": "https://genius.com/Other-band-yellow-lyrics"
                        }
                      },
                      {
                        "type": "song",
                        "result": {
                          "title": "Yellow",
                          "primary_artist": { "name": "Coldplay" },
                          "url": "https://genius.com/Coldplay-yellow-lyrics"
                        }
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val url = GeniusUrlResolver.parseBestSongUrlFromJson(
            rawJson = sampleJson,
            targetTitle = "Yellow",
            targetArtist = "Coldplay",
        )
        assertEquals("https://genius.com/Coldplay-yellow-lyrics", url)
    }

    @Test
    fun returnsNullWhenMatchConfidenceIsLow() {
        val sampleJson = """
            {
              "response": {
                "sections": [
                  {
                    "type": "song",
                    "hits": [
                      {
                        "type": "song",
                        "result": {
                          "title": "Completely Different Song",
                          "primary_artist": { "name": "Unrelated Artist" },
                          "url": "https://genius.com/Unrelated-artist-completely-different-song-lyrics"
                        }
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val url = GeniusUrlResolver.parseBestSongUrlFromJson(
            rawJson = sampleJson,
            targetTitle = "Bohemian Rhapsody",
            targetArtist = "Queen",
        )
        assertNull(url)
    }
}
