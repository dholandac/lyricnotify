package com.lyricnotify.app.lyrics

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class LrcLibResponse(
    val id: Long? = null,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
)

@Serializable
private data class CachedLyricsEntry(
    val status: String,
    val trackName: String = "",
    val artistName: String = "",
    val lines: List<LyricLine> = emptyList(),
    val plainLyrics: String? = null,
    val cachedAtMs: Long = 0L,
)

class LrcLibRepository(context: Context) {
    private val cacheDir = File(context.cacheDir, "lyrics_cache").apply { mkdirs() }
    private val memoryCache = LinkedHashMap<String, LyricsResult>(32, 0.75f, true)
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun getLyrics(track: TrackInfo): LyricsResult = withContext(Dispatchers.IO) {
        val key = track.cacheKey

        synchronized(memoryCache) {
            memoryCache[key]?.let { return@withContext it }
        }

        readDiskCache(key, track)?.let { cached ->
            putMemoryCache(key, cached)
            return@withContext cached
        }

        val fetched = fetchFromLrcLib(track)
        if (fetched !is LyricsResult.Error) {
            putMemoryCache(key, fetched)
            writeDiskCache(key, track, fetched)
        }
        fetched
    }

    fun pickRandomQuote(excludeLine: String? = null): LyricQuote? {
        val cachedSongs = loadCachedSyncedSongs()
        return LyricQuotePicker.pickQuote(cachedSongs, excludeLine = excludeLine)
    }

    fun loadCachedSyncedSongs(): List<CachedSongLyrics> {
        val files = cacheDir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?: return emptyList()
        val songs = mutableListOf<CachedSongLyrics>()
        for (file in files) {
            try {
                val entry = json.decodeFromString<CachedLyricsEntry>(file.readText())
                if (entry.status == "synced" && entry.lines.isNotEmpty()) {
                    songs.add(
                        CachedSongLyrics(
                            trackTitle = entry.trackName,
                            artistName = entry.artistName,
                            lines = entry.lines,
                        ),
                    )
                }
            } catch (_: Exception) {
                // Ignore corrupted cache file
            }
        }
        return songs
    }

    fun clearCache() {
        synchronized(memoryCache) { memoryCache.clear() }
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    private fun fetchFromLrcLib(track: TrackInfo): LyricsResult {
        return try {
            // 1. Exact match via /api/get
            val exact = queryGetEndpoint(track)
            if (exact != null) {
                val parsed = toLyricsResult(exact)
                if (parsed is LyricsResult.Synced || parsed is LyricsResult.Instrumental) {
                    return parsed
                }
            }

            // 2. Fallback via /api/search (original title, then cleaned title)
            val searchResult = querySearchEndpoint(track.title, track.artist, track.durationMs)
                ?: run {
                    val cleanedTitle = cleanTrackTitle(track.title)
                    val cleanedArtist = cleanArtistName(track.artist)
                    if (cleanedTitle != track.title || cleanedArtist != track.artist) {
                        querySearchEndpoint(cleanedTitle, cleanedArtist, track.durationMs)
                    } else {
                        null
                    }
                }

            when {
                searchResult != null -> toLyricsResult(searchResult)
                exact != null -> toLyricsResult(exact)
                else -> LyricsResult.NotFound
            }
        } catch (e: Exception) {
            LyricsResult.Error(e.message ?: "Erro ao buscar letra")
        }
    }

    private fun queryGetEndpoint(track: TrackInfo): LrcLibResponse? {
        val params = buildList {
            add("track_name=${encode(track.title)}")
            add("artist_name=${encode(track.artist)}")
            if (track.album.isNotBlank()) add("album_name=${encode(track.album)}")
            val durationSec = track.durationMs / 1000L
            if (durationSec > 0L) add("duration=$durationSec")
        }.joinToString("&")

        val body = httpGet("https://lrclib.net/api/get?$params") ?: return null
        return json.decodeFromString<LrcLibResponse>(body)
    }

    private fun querySearchEndpoint(title: String, artist: String, durationMs: Long): LrcLibResponse? {
        val params = buildList {
            add("track_name=${encode(title)}")
            if (artist.isNotBlank()) add("artist_name=${encode(artist)}")
        }.joinToString("&")

        val body = httpGet("https://lrclib.net/api/search?$params") ?: return null
        val candidates = json.decodeFromString<List<LrcLibResponse>>(body)
        if (candidates.isEmpty()) return null

        val targetSec = durationMs / 1000.0
        val syncedCandidates = candidates.filter { !it.syncedLyrics.isNullOrBlank() }
        if (syncedCandidates.isNotEmpty()) {
            return if (targetSec > 0.0) {
                syncedCandidates.minByOrNull { abs((it.duration ?: targetSec) - targetSec) }
            } else {
                syncedCandidates.first()
            }
        }

        val instrumental = candidates.firstOrNull { it.instrumental }
        if (instrumental != null) return instrumental

        return candidates.firstOrNull { !it.plainLyrics.isNullOrBlank() }
    }

    private fun httpGet(urlString: String): String? {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "LyricNotify/1.0 (Android)")
            setRequestProperty("Accept", "application/json")
        }

        return try {
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> connection.inputStream.bufferedReader().use { it.readText() }
                HttpURLConnection.HTTP_NOT_FOUND -> null
                else -> throw IllegalStateException("LRCLIB HTTP ${connection.responseCode}")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun toLyricsResult(response: LrcLibResponse): LyricsResult {
        if (response.instrumental) return LyricsResult.Instrumental
        val syncedRaw = response.syncedLyrics
        if (!syncedRaw.isNullOrBlank()) {
            val parsed = LrcParser.parse(syncedRaw)
            if (parsed.isNotEmpty()) return LyricsResult.Synced(parsed)
        }
        val plain = response.plainLyrics
        if (!plain.isNullOrBlank()) return LyricsResult.PlainOnly(plain)
        return LyricsResult.NotFound
    }

    private fun cleanTrackTitle(title: String): String {
        return title
            .replace(Regex("""\s*\((?:feat\.?|ft\.?|with|remaster(?:ed)?|live|deluxe|radio edit|bonus track)[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\[(?:feat\.?|ft\.?|remaster(?:ed)?|live|explicit)[^]]*]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*-\s*(?:\d{4}\s+)?(?:remaster(?:ed)?|live|single version|radio edit|mono|stereo).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun cleanArtistName(artist: String): String {
        return artist.split(",", "&", " feat.", " ft.", ignoreCase = true)
            .firstOrNull()
            ?.trim()
            .orEmpty()
    }

    private fun encode(value: String): String = URLEncoder.encode(value.trim(), "UTF-8")

    private fun putMemoryCache(key: String, value: LyricsResult) {
        synchronized(memoryCache) {
            memoryCache[key] = value
            while (memoryCache.size > 40) {
                val eldestKey = memoryCache.entries.firstOrNull()?.key ?: break
                memoryCache.remove(eldestKey)
            }
        }
    }

    private fun cacheFileFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        return File(cacheDir, "$hex.json")
    }

    private fun readDiskCache(key: String, track: TrackInfo): LyricsResult? {
        val file = cacheFileFor(key)
        if (!file.exists()) return null
        return try {
            val entry = json.decodeFromString<CachedLyricsEntry>(file.readText())
            val ageMs = System.currentTimeMillis() - entry.cachedAtMs
            // Re-try not_found entries after 24h in case LRCLIB got new community lyrics
            if (entry.status == "not_found" && ageMs > 24L * 60L * 60L * 1000L) {
                file.delete()
                return null
            }
            // Backfill track metadata for cache files written before trackName/artistName existed
            if (entry.status == "synced" && entry.trackName.isBlank() && track.title.isNotBlank()) {
                try {
                    val upgraded = entry.copy(trackName = track.title, artistName = track.artist)
                    file.writeText(json.encodeToString(upgraded))
                } catch (_: Exception) {
                    // Ignore
                }
            }
            when (entry.status) {
                "synced" -> LyricsResult.Synced(entry.lines)
                "plain" -> LyricsResult.PlainOnly(entry.plainLyrics.orEmpty())
                "instrumental" -> LyricsResult.Instrumental
                "not_found" -> LyricsResult.NotFound
                else -> null
            }
        } catch (_: Exception) {
            file.delete()
            null
        }
    }

    private fun writeDiskCache(key: String, track: TrackInfo, result: LyricsResult) {
        val entry = when (result) {
            is LyricsResult.Synced -> CachedLyricsEntry(
                status = "synced",
                trackName = track.title,
                artistName = track.artist,
                lines = result.lines,
                cachedAtMs = System.currentTimeMillis(),
            )
            is LyricsResult.PlainOnly -> CachedLyricsEntry(
                status = "plain",
                trackName = track.title,
                artistName = track.artist,
                plainLyrics = result.plainLyrics,
                cachedAtMs = System.currentTimeMillis(),
            )
            LyricsResult.Instrumental -> CachedLyricsEntry(
                status = "instrumental",
                trackName = track.title,
                artistName = track.artist,
                cachedAtMs = System.currentTimeMillis(),
            )
            LyricsResult.NotFound -> CachedLyricsEntry(
                status = "not_found",
                trackName = track.title,
                artistName = track.artist,
                cachedAtMs = System.currentTimeMillis(),
            )
            is LyricsResult.Error -> return
        }
        try {
            cacheFileFor(key).writeText(json.encodeToString(entry))
        } catch (_: Exception) {
            // Ignore disk write failure
        }
    }
}
