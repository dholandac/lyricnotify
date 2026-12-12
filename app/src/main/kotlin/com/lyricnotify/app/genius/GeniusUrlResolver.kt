package com.lyricnotify.app.genius

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class GeniusMultiSearchResponse(
    val response: GeniusSectionsContainer? = null,
)

@Serializable
private data class GeniusSectionsContainer(
    val sections: List<GeniusSection> = emptyList(),
)

@Serializable
private data class GeniusSection(
    val type: String = "",
    val hits: List<GeniusHit> = emptyList(),
)

@Serializable
private data class GeniusHit(
    val type: String = "",
    val result: GeniusSongResult? = null,
)

@Serializable
private data class GeniusSongResult(
    val title: String = "",
    @SerialName("artist_names")
    val artistNames: String = "",
    @SerialName("primary_artist")
    val primaryArtist: GeniusArtist? = null,
    val url: String = "",
)

@Serializable
private data class GeniusArtist(
    val name: String = "",
)

object GeniusUrlResolver {

    private val json = Json { ignoreUnknownKeys = true }
    private val urlCache = LinkedHashMap<String, String>(32, 0.75f, true)
    private val nonWordRegex = Regex("""[^\p{L}\p{N}\s]""")
    private val whitespaceRegex = Regex("""\s+""")

    fun buildSearchUrl(title: String, artist: String): String {
        val query = buildQuery(title, artist)
        val encoded = URLEncoder.encode(query, "UTF-8")
        return "https://genius.com/search?q=$encoded"
    }

    suspend fun resolveBestUrl(
        title: String,
        artist: String,
        timeoutMs: Long = 2_200L,
    ): String {
        val cleanedTitle = cleanTitle(title)
        val cleanedArtist = cleanArtist(artist)
        val cacheKey = "${cleanedArtist.lowercase()}|${cleanedTitle.lowercase()}"

        synchronized(urlCache) {
            urlCache[cacheKey]?.let { return it }
        }

        val resolved = withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.IO) {
                fetchDirectSongUrl(cleanedTitle, cleanedArtist)
            }
        }

        if (!resolved.isNullOrBlank()) {
            synchronized(urlCache) {
                urlCache[cacheKey] = resolved
                while (urlCache.size > 50) {
                    val eldest = urlCache.entries.firstOrNull()?.key ?: break
                    urlCache.remove(eldest)
                }
            }
            return resolved
        }

        return buildSearchUrl(cleanedTitle, cleanedArtist)
    }

    internal fun parseBestSongUrlFromJson(
        rawJson: String,
        targetTitle: String,
        targetArtist: String,
    ): String? {
        val parsed = try {
            json.decodeFromString<GeniusMultiSearchResponse>(rawJson)
        } catch (_: Exception) {
            return null
        }

        val sections = parsed.response?.sections.orEmpty()
        val candidates = sections
            .flatMap { it.hits }
            .filter { it.type == "song" }
            .mapNotNull { it.result }
            .filter { it.url.startsWith("https://genius.com/") }

        if (candidates.isEmpty()) return null

        val normTitle = normalize(cleanTitle(targetTitle))
        val normArtist = normalize(cleanArtist(targetArtist))
        val titleTokens = normTitle.split(' ').filter { it.isNotEmpty() }.toSet()
        val artistTokens = normArtist.split(' ').filter { it.isNotEmpty() }.toSet()

        var bestUrl: String? = null
        var bestScore = 0

        for (candidate in candidates) {
            val candTitle = normalize(cleanTitle(candidate.title))
            val candArtist = normalize(
                candidate.primaryArtist?.name?.ifBlank { candidate.artistNames }
                    ?: candidate.artistNames,
            )

            var score = 0
            if (normTitle.isNotEmpty()) {
                when {
                    candTitle == normTitle -> score += 60
                    candTitle.contains(normTitle) || normTitle.contains(candTitle) -> score += 40
                    else -> {
                        val candTokens = candTitle.split(' ').filter { it.isNotEmpty() }.toSet()
                        val overlap = titleTokens.intersect(candTokens).size
                        if (titleTokens.isNotEmpty()) {
                            score += (overlap * 35) / titleTokens.size
                        }
                    }
                }
            }

            if (normArtist.isNotEmpty()) {
                when {
                    candArtist == normArtist -> score += 45
                    candArtist.contains(normArtist) || normArtist.contains(candArtist) -> score += 35
                    else -> {
                        val candArtistTokens = candArtist.split(' ').filter { it.isNotEmpty() }.toSet()
                        val overlap = artistTokens.intersect(candArtistTokens).size
                        if (artistTokens.isNotEmpty()) {
                            score += (overlap * 30) / artistTokens.size
                        }
                    }
                }
            } else {
                // No artist metadata provided; rely on title match alone
                if (score >= 40) score += 25
            }

            if (score > bestScore) {
                bestScore = score
                bestUrl = candidate.url
            }
        }

        // Only jump directly to a Genius song page when confidence is high
        return if (bestScore >= 65) bestUrl else null
    }

    internal fun cleanTitle(title: String): String {
        return title
            .replace(Regex("""\s*\((?:feat\.?|ft\.?|with|remaster(?:ed)?|live|deluxe|radio edit|bonus track)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\[(?:feat\.?|ft\.?|remaster(?:ed)?|live|explicit)[^]]*]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*-\s*(?:\d{4}\s+)?(?:remaster(?:ed)?|live|single version|radio edit|mono|stereo).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    internal fun cleanArtist(artist: String): String {
        return artist.split(",", "&", " feat.", " ft.", ignoreCase = true)
            .firstOrNull()
            ?.trim()
            .orEmpty()
    }

    private fun fetchDirectSongUrl(cleanedTitle: String, cleanedArtist: String): String? {
        val query = buildQuery(cleanedTitle, cleanedArtist)
        if (query.isBlank()) return null

        val encoded = URLEncoder.encode(query, "UTF-8")
        val connection = (URL("https://genius.com/api/search/multi?q=$encoded").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 1_800
            readTimeout = 1_800
            setRequestProperty("User-Agent", "LyricNotify/1.0 (Android)")
            setRequestProperty("Accept", "application/json")
        }

        return try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parseBestSongUrlFromJson(body, cleanedTitle, cleanedArtist)
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun buildQuery(title: String, artist: String): String {
        val t = cleanTitle(title)
        val a = cleanArtist(artist)
        return when {
            a.isNotBlank() && t.isNotBlank() -> "$a $t"
            t.isNotBlank() -> t
            else -> a
        }
    }

    private fun normalize(text: String): String {
        return nonWordRegex.replace(text.lowercase(), " ")
            .trim()
            .replace(whitespaceRegex, " ")
    }
}
