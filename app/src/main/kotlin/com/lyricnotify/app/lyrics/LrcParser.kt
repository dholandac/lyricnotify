package com.lyricnotify.app.lyrics

import kotlin.math.max

object LrcParser {
    private val timestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    /**
     * Parses standard .lrc content (including multiple timestamps on the same line)
     * into a sorted list of [LyricLine] entries.
     */
    fun parse(lrcContent: String): List<LyricLine> {
        if (lrcContent.isBlank()) return emptyList()

        val result = mutableListOf<LyricLine>()
        for (rawLine in lrcContent.lineSequence()) {
            val matches = timestampRegex.findAll(rawLine).toList()
            if (matches.isEmpty()) continue

            val text = rawLine.replace(timestampRegex, "").trim()
            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: continue
                val seconds = match.groupValues[2].toLongOrNull() ?: continue
                val fractionRaw = match.groupValues[3]
                val millis = when (fractionRaw.length) {
                    0 -> 0L
                    1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fractionRaw.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = (minutes * 60_000L) + (seconds * 1_000L) + millis
                result.add(LyricLine(timeMs = totalMs, text = text))
            }
        }
        return result.sortedBy { it.timeMs }
    }

    /**
     * Returns the index of the active lyric line for [positionMs], or -1 if before the first line.
     */
    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines.first().timeMs) return -1

        var low = 0
        var high = lines.lastIndex
        var active = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                active = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return active
    }

    /**
     * Finds the next non-blank lyric line text after [activeIndex], if any.
     */
    fun findNextLineText(lines: List<LyricLine>, activeIndex: Int): String {
        val start = max(0, activeIndex + 1)
        for (i in start until lines.size) {
            val text = lines[i].text
            if (text.isNotBlank()) return text
        }
        return ""
    }

    /**
     * Calculates the delay in milliseconds until the next lyric timestamp, adjusted for [playbackSpeed].
     * Returns null when there are no upcoming lines.
     */
    fun computeDelayUntilNextLineMs(
        lines: List<LyricLine>,
        activeIndex: Int,
        positionMs: Long,
        playbackSpeed: Float = 1f,
    ): Long? {
        val nextIndex = activeIndex + 1
        if (nextIndex !in lines.indices) return null

        val speed = if (playbackSpeed > 0.05f) playbackSpeed else 1f
        val deltaTrackMs = lines[nextIndex].timeMs - positionMs
        val wallMs = (deltaTrackMs / speed).toLong()
        return max(50L, wallMs)
    }

    /**
     * Estimates current playback position in milliseconds from the last reported MediaSession state.
     */
    fun interpolatePositionMs(
        basePositionMs: Long,
        lastUpdateElapsedMs: Long,
        nowElapsedMs: Long,
        isPlaying: Boolean,
        playbackSpeed: Float,
        offsetMs: Long,
    ): Long {
        val elapsed = if (isPlaying && lastUpdateElapsedMs > 0L) {
            val delta = max(0L, nowElapsedMs - lastUpdateElapsedMs)
            val speed = if (playbackSpeed > 0f) playbackSpeed else 1f
            (delta * speed).toLong()
        } else {
            0L
        }
        return max(0L, basePositionMs + elapsed + offsetMs)
    }
}
