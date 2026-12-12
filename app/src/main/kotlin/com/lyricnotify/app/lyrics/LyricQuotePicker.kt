package com.lyricnotify.app.lyrics

import kotlin.random.Random

data class CachedSongLyrics(
    val trackTitle: String,
    val artistName: String,
    val lines: List<LyricLine>,
)

data class LyricQuote(
    val trackTitle: String,
    val artistName: String,
    val line: String,
    val nextLine: String,
)

object LyricQuotePicker {

    private const val MIN_LENGTH = 18
    private const val MAX_LENGTH = 72
    private const val MIN_WORDS = 4
    private const val MIN_DISTINCT_WORDS = 3

    private val vocalizationWords = setOf(
        "oh", "ooh", "oooh", "ah", "aah", "aaah", "yeah", "yea", "yah", "ya",
        "uh", "uhh", "na", "la", "da", "do", "woah", "whoa", "hey", "ay", "ayy",
        "hmm", "hm", "mm", "mmm", "ha", "hah", "haha", "eh", "ey", "oi", "ai",
    )

    private val bracketOnlyRegex = Regex("""^[\[\(].*[\]\)]$""")
    private val nonWordRegex = Regex("""[^\p{L}\p{N}\s']""")
    private val whitespaceRegex = Regex("""\s+""")

    fun pickQuote(
        songs: List<CachedSongLyrics>,
        excludeLine: String? = null,
        random: Random = Random.Default,
    ): LyricQuote? {
        if (songs.isEmpty()) return null

        val chorusCandidates = mutableListOf<LyricQuote>()
        val generalCandidates = mutableListOf<LyricQuote>()
        val fallbackCandidates = mutableListOf<LyricQuote>()

        for (song in songs) {
            if (song.lines.isEmpty()) continue

            val normalizedCounts = HashMap<String, Int>()
            for (line in song.lines) {
                val norm = normalize(line.text)
                if (norm.isNotEmpty()) {
                    normalizedCounts[norm] = (normalizedCounts[norm] ?: 0) + 1
                }
            }

            val seenInSong = HashSet<String>()
            for (i in song.lines.indices) {
                val text = cleanDisplayLine(song.lines[i].text)
                val norm = normalize(text)
                if (norm.isEmpty() || !seenInSong.add(norm)) continue

                val nextText = findNextCleanLine(song.lines, i)
                val quote = LyricQuote(
                    trackTitle = song.trackTitle,
                    artistName = song.artistName,
                    line = text,
                    nextLine = nextText,
                )

                if (isHighQualityLine(text)) {
                    val count = normalizedCounts[norm] ?: 1
                    if (count >= 2) {
                        chorusCandidates.add(quote)
                    } else {
                        generalCandidates.add(quote)
                    }
                } else if (isFallbackLine(text)) {
                    fallbackCandidates.add(quote)
                }
            }
        }

        val pool = when {
            chorusCandidates.isNotEmpty() -> chorusCandidates
            generalCandidates.isNotEmpty() -> generalCandidates
            fallbackCandidates.isNotEmpty() -> fallbackCandidates
            else -> return null
        }

        val filtered = if (!excludeLine.isNullOrBlank()) {
            pool.filterNot { it.line.equals(excludeLine, ignoreCase = true) }
        } else {
            pool
        }

        val finalPool = if (filtered.isNotEmpty()) filtered else pool
        return finalPool[random.nextInt(finalPool.size)]
    }

    internal fun isHighQualityLine(text: String): Boolean {
        if (text.length !in MIN_LENGTH..MAX_LENGTH) return false
        if (bracketOnlyRegex.matches(text)) return false

        val words = extractWords(text)
        if (words.size < MIN_WORDS) return false

        val distinct = words.toSet()
        if (distinct.size < MIN_DISTINCT_WORDS) return false

        val meaningfulCount = words.count { it !in vocalizationWords }
        if (meaningfulCount < 3) return false

        return true
    }

    private fun isFallbackLine(text: String): Boolean {
        if (text.length !in 10..80) return false
        if (bracketOnlyRegex.matches(text)) return false
        val words = extractWords(text)
        return words.size >= 2 && words.any { it !in vocalizationWords }
    }

    private fun findNextCleanLine(lines: List<LyricLine>, currentIndex: Int): String {
        for (j in (currentIndex + 1) until lines.size) {
            val candidate = cleanDisplayLine(lines[j].text)
            if (candidate.isBlank() || bracketOnlyRegex.matches(candidate)) continue
            if (candidate.length <= 76) return candidate
            break
        }
        return ""
    }

    private fun cleanDisplayLine(raw: String): String {
        return raw.trim().replace(whitespaceRegex, " ")
    }

    private fun normalize(text: String): String {
        return nonWordRegex.replace(text.lowercase(), " ")
            .trim()
            .replace(whitespaceRegex, " ")
    }

    private fun extractWords(text: String): List<String> {
        val norm = normalize(text)
        if (norm.isEmpty()) return emptyList()
        return norm.split(' ').filter { it.isNotEmpty() }
    }
}
