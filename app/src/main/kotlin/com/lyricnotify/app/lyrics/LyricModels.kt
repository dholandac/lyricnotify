package com.lyricnotify.app.lyrics

import kotlinx.serialization.Serializable

@Serializable
data class LyricLine(
    val timeMs: Long,
    val text: String,
)

data class TrackInfo(
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val packageName: String = "",
) {
    val cacheKey: String
        get() = "${artist.trim().lowercase()}|${title.trim().lowercase()}|${durationMs / 1000L}"
}

sealed interface LyricsResult {
    data class Synced(val lines: List<LyricLine>) : LyricsResult
    data class PlainOnly(val plainLyrics: String) : LyricsResult
    data object Instrumental : LyricsResult
    data object NotFound : LyricsResult
    data class Error(val message: String) : LyricsResult
}

enum class LyricsLoadState {
    IDLE,
    LOADING,
    SYNCED,
    PLAIN_ONLY,
    INSTRUMENTAL,
    NOT_FOUND,
    ERROR,
}

data class LiveLyricState(
    val listenerConnected: Boolean = false,
    val track: TrackInfo? = null,
    val isPlaying: Boolean = false,
    val loadState: LyricsLoadState = LyricsLoadState.IDLE,
    val currentLine: String = "",
    val nextLine: String = "",
    val errorMessage: String? = null,
)
