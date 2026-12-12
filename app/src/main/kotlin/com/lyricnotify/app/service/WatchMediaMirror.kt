package com.lyricnotify.app.service

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import com.lyricnotify.app.lyrics.TrackInfo

/**
 * Mirrors the currently playing lyric line into a dedicated Android [MediaSession]
 * so wearable companion apps (like Mi Fitness / Redmi Watch) display the active lyric
 * on the watch's native Music control screen, while forwarding transport controls back
 * to the real media player (e.g., Spotify).
 */
class WatchMediaMirror(private val context: Context) {

    companion object {
        private const val MIN_WATCH_UPDATE_MS = 500L
        private const val SUPPORTED_ACTIONS =
            PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SEEK_TO
    }

    private var mediaSession: MediaSession? = null
    private var targetControllerProvider: (() -> MediaController?)? = null
    private var lastTrackKey: String? = null
    private var lastLineSent: String? = null
    private var lastStateSent: Int? = null
    private var lastUpdateElapsedMs: Long = 0L

    fun attachControllerProvider(provider: () -> MediaController?) {
        targetControllerProvider = provider
    }

    fun update(
        track: TrackInfo,
        currentLine: String,
        playbackState: PlaybackState?,
        force: Boolean = false,
    ) {
        val session = ensureSession()
        val displayLine = currentLine.ifBlank { track.title }
        val trackChanged = track.cacheKey != lastTrackKey
        val stateCode = playbackState?.state ?: PlaybackState.STATE_PAUSED
        val stateChanged = stateCode != lastStateSent
        val lineChanged = displayLine != lastLineSent

        if (!force && !trackChanged && !stateChanged && !lineChanged) return

        val now = SystemClock.elapsedRealtime()
        if (!force && !trackChanged && !stateChanged && (now - lastUpdateElapsedMs) < MIN_WATCH_UPDATE_MS) {
            return
        }

        // Re-assert session priority when a new track starts so Mi Fitness picks our mirror
        if (trackChanged || !session.isActive) {
            session.isActive = false
            session.isActive = true
        }

        val subtitle = if (track.artist.isNotBlank()) {
            "${track.title} • ${track.artist}"
        } else {
            track.title
        }

        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, displayLine)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album.ifBlank { track.artist })
            .putLong(MediaMetadata.METADATA_KEY_DURATION, track.durationMs)
            .build()

        val mirrorPlaybackState = PlaybackState.Builder()
            .setActions(SUPPORTED_ACTIONS)
            .setState(
                stateCode,
                playbackState?.position ?: 0L,
                playbackState?.playbackSpeed ?: 1f,
                playbackState?.lastPositionUpdateTime ?: now,
            )
            .build()

        session.setMetadata(metadata)
        session.setPlaybackState(mirrorPlaybackState)

        lastTrackKey = track.cacheKey
        lastLineSent = displayLine
        lastStateSent = stateCode
        lastUpdateElapsedMs = now
    }

    fun deactivate() {
        val session = mediaSession ?: return
        try {
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_STOPPED, 0L, 0f)
                    .build(),
            )
            session.isActive = false
        } catch (_: Exception) {
            // Ignore
        }
        lastTrackKey = null
        lastLineSent = null
        lastStateSent = null
    }

    fun release() {
        deactivate()
        try {
            mediaSession?.release()
        } catch (_: Exception) {
            // Ignore
        }
        mediaSession = null
    }

    private fun ensureSession(): MediaSession {
        mediaSession?.let { return it }
        return MediaSession(context, "LyricNotifyWatchMirror").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() {
                        targetControllerProvider?.invoke()?.transportControls?.play()
                    }

                    override fun onPause() {
                        targetControllerProvider?.invoke()?.transportControls?.pause()
                    }

                    override fun onSkipToNext() {
                        targetControllerProvider?.invoke()?.transportControls?.skipToNext()
                    }

                    override fun onSkipToPrevious() {
                        targetControllerProvider?.invoke()?.transportControls?.skipToPrevious()
                    }

                    override fun onSeekTo(pos: Long) {
                        targetControllerProvider?.invoke()?.transportControls?.seekTo(pos)
                    }
                },
            )
            mediaSession = this
        }
    }
}
