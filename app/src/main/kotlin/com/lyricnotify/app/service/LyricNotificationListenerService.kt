package com.lyricnotify.app.service

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.PowerManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import com.lyricnotify.app.data.AppSettings
import com.lyricnotify.app.data.LastPlayedSnapshot
import com.lyricnotify.app.data.LiveLyricStateStore
import com.lyricnotify.app.data.LyricPreferences
import com.lyricnotify.app.data.WidgetIdleMode
import com.lyricnotify.app.lyrics.LiveLyricState
import com.lyricnotify.app.lyrics.LrcLibRepository
import com.lyricnotify.app.lyrics.LrcParser
import com.lyricnotify.app.lyrics.LyricLine
import com.lyricnotify.app.lyrics.LyricsLoadState
import com.lyricnotify.app.lyrics.LyricsResult
import com.lyricnotify.app.lyrics.TrackInfo
import com.lyricnotify.app.notification.LyricNotificationManager
import com.lyricnotify.app.widget.LyricWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class LyricNotificationListenerService : NotificationListenerService() {

    companion object {
        private val SPOTIFY_PACKAGES = setOf(
            "com.spotify.music",
            "com.spotify.lite",
        )
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var mediaSessionManager: MediaSessionManager
    private lateinit var repository: LrcLibRepository
    private lateinit var notificationManager: LyricNotificationManager
    private lateinit var watchMediaMirror: WatchMediaMirror
    private lateinit var powerManager: PowerManager

    private var activeController: MediaController? = null
    private var currentTrack: TrackInfo? = null
    private var currentLyrics: List<LyricLine> = emptyList()
    private var currentLoadState: LyricsLoadState = LyricsLoadState.IDLE
    private var currentError: String? = null
    private var currentPlaybackState: PlaybackState? = null
    private var settings: AppSettings = AppSettings()
    private var isScreenInteractive: Boolean = true
    private var lastSavedSnapshotKey: String? = null

    private var fetchJob: Job? = null
    private var syncJob: Job? = null

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            selectController(controllers.orEmpty())
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            handleMetadataChanged(metadata, activeController?.packageName.orEmpty())
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            currentPlaybackState = state
            resyncNow(forceNotification = false)
        }

        override fun onSessionDestroyed() {
            detachController()
            refreshActiveSessions()
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    if (shouldPauseForScreenOff()) {
                        syncJob?.cancel()
                    }
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    isScreenInteractive = true
                    resyncNow(forceNotification = true)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        LyricPreferences.init(this)
        settings = LyricPreferences.settings.value
        mediaSessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        isScreenInteractive = powerManager.isInteractive
        repository = LrcLibRepository(this)
        notificationManager = LyricNotificationManager(this)
        watchMediaMirror = WatchMediaMirror(this).apply {
            attachControllerProvider { activeController }
        }

        registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
        )

        serviceScope.launch {
            LyricPreferences.settings.collectLatest { updated ->
                val filterChanged = updated.onlySpotify != settings.onlySpotify
                val languageChanged = updated.language != settings.language
                settings = updated
                if (languageChanged) {
                    notificationManager.ensureChannel()
                }
                if (!updated.enabled) {
                    syncJob?.cancel()
                    notificationManager.dismiss()
                    watchMediaMirror.deactivate()
                    LyricWidgetUpdater.updateAll(
                        context = this@LyricNotificationListenerService,
                        state = LiveLyricStateStore.state.value,
                        settings = updated,
                        force = true,
                    )
                } else {
                    if (!updated.showNotification) {
                        notificationManager.dismiss()
                    }
                    if (!updated.watchMode) {
                        watchMediaMirror.deactivate()
                    }
                    if (filterChanged) {
                        refreshActiveSessions()
                    } else if (currentTrack == null) {
                        LyricWidgetUpdater.updateAll(
                            context = this@LyricNotificationListenerService,
                            state = LiveLyricStateStore.state.value,
                            settings = updated,
                            force = true,
                        )
                    } else {
                        resyncNow(forceNotification = true)
                    }
                }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isScreenInteractive = powerManager.isInteractive
        LiveLyricStateStore.update { it.copy(listenerConnected = true) }
        val component = ComponentName(this, LyricNotificationListenerService::class.java)
        try {
            mediaSessionManager.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
            refreshActiveSessions()
        } catch (_: SecurityException) {
            LiveLyricStateStore.update { it.copy(listenerConnected = false) }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        try {
            mediaSessionManager.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
            // Ignore
        }
        detachController()
        notificationManager.dismiss()
        watchMediaMirror.deactivate()
        LiveLyricStateStore.update { LiveLyricState(listenerConnected = false) }
        LyricWidgetUpdater.updateAll(
            context = this,
            state = LiveLyricStateStore.state.value,
            settings = settings,
            force = true,
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
            // Ignore
        }
        try {
            mediaSessionManager.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
            // Ignore
        }
        detachController()
        notificationManager.dismiss()
        watchMediaMirror.release()
        LiveLyricStateStore.update { LiveLyricState(listenerConnected = false) }
        LyricWidgetUpdater.updateAll(
            context = this,
            state = LiveLyricStateStore.state.value,
            settings = settings,
            force = true,
        )
        serviceScope.cancel()
    }

    private fun refreshActiveSessions() {
        val component = ComponentName(this, LyricNotificationListenerService::class.java)
        val controllers = try {
            mediaSessionManager.getActiveSessions(component)
        } catch (_: SecurityException) {
            emptyList()
        }
        selectController(controllers)
    }

    private fun selectController(controllers: List<MediaController>) {
        val filtered = controllers.filter { controller ->
            val pkg = controller.packageName
            if (pkg == packageName) return@filter false
            if (settings.onlySpotify) pkg in SPOTIFY_PACKAGES else true
        }

        val preferred = filtered.firstOrNull { isPlayingState(it.playbackState) }
            ?: filtered.firstOrNull { it.metadata != null }
            ?: filtered.firstOrNull()

        if (preferred?.sessionToken == activeController?.sessionToken) {
            if (preferred != null) {
                currentPlaybackState = preferred.playbackState
                handleMetadataChanged(preferred.metadata, preferred.packageName)
            }
            return
        }

        detachController()

        if (preferred == null) {
            val hadTrack = currentTrack != null
            currentTrack = null
            currentLyrics = emptyList()
            currentLoadState = LyricsLoadState.IDLE
            currentError = null
            currentPlaybackState = null
            notificationManager.dismiss()
            watchMediaMirror.deactivate()
            if (hadTrack && settings.widgetIdleMode == WidgetIdleMode.RANDOM_QUOTE) {
                refreshIdleQuoteFromCache()
            }
            publishUiState(currentLine = "", nextLine = "", forceWidget = true)
            return
        }

        activeController = preferred
        preferred.registerCallback(controllerCallback)
        currentPlaybackState = preferred.playbackState
        handleMetadataChanged(preferred.metadata, preferred.packageName)
    }

    private fun detachController() {
        syncJob?.cancel()
        fetchJob?.cancel()
        activeController?.let {
            try {
                it.unregisterCallback(controllerCallback)
            } catch (_: Exception) {
                // Ignore
            }
        }
        activeController = null
    }

    private fun handleMetadataChanged(metadata: MediaMetadata?, pkg: String) {
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim()
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.trim()
            ?: ""
        val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty()
        val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L

        if (title.isBlank()) {
            currentTrack = null
            currentLyrics = emptyList()
            currentLoadState = LyricsLoadState.IDLE
            syncJob?.cancel()
            notificationManager.dismiss()
            publishUiState(currentLine = "", nextLine = "")
            return
        }

        val newTrack = TrackInfo(
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            packageName = pkg,
        )

        if (newTrack.cacheKey == currentTrack?.cacheKey) {
            resyncNow(forceNotification = false)
            return
        }

        currentTrack = newTrack
        currentLyrics = emptyList()
        currentError = null
        currentLoadState = LyricsLoadState.LOADING
        syncJob?.cancel()
        publishUiState(currentLine = "", nextLine = "", forceWidget = true)

        fetchJob?.cancel()
        fetchJob = serviceScope.launch {
            when (val result = repository.getLyrics(newTrack)) {
                is LyricsResult.Synced -> {
                    currentLyrics = result.lines
                    currentLoadState = LyricsLoadState.SYNCED
                    resyncNow(forceNotification = true)
                }
                is LyricsResult.PlainOnly -> {
                    currentLyrics = emptyList()
                    currentLoadState = LyricsLoadState.PLAIN_ONLY
                    notificationManager.dismiss()
                    watchMediaMirror.deactivate()
                    publishUiState(currentLine = "", nextLine = "", forceWidget = true)
                }
                LyricsResult.Instrumental -> {
                    currentLyrics = emptyList()
                    currentLoadState = LyricsLoadState.INSTRUMENTAL
                    notificationManager.dismiss()
                    watchMediaMirror.deactivate()
                    publishUiState(currentLine = "", nextLine = "", forceWidget = true)
                }
                LyricsResult.NotFound -> {
                    currentLyrics = emptyList()
                    currentLoadState = LyricsLoadState.NOT_FOUND
                    notificationManager.dismiss()
                    watchMediaMirror.deactivate()
                    publishUiState(currentLine = "", nextLine = "", forceWidget = true)
                }
                is LyricsResult.Error -> {
                    currentLyrics = emptyList()
                    currentLoadState = LyricsLoadState.ERROR
                    currentError = result.message
                    notificationManager.dismiss()
                    watchMediaMirror.deactivate()
                    publishUiState(currentLine = "", nextLine = "", forceWidget = true)
                }
            }
        }
    }

    private fun resyncNow(forceNotification: Boolean) {
        syncJob?.cancel()

        val track = currentTrack
        if (track == null || currentLoadState != LyricsLoadState.SYNCED || currentLyrics.isEmpty()) {
            publishUiState(
                currentLine = LiveLyricStateStore.state.value.currentLine,
                nextLine = LiveLyricStateStore.state.value.nextLine,
            )
            return
        }

        val playback = currentPlaybackState
        val playing = isPlayingState(playback)
        val stopped = playback == null ||
            playback.state == PlaybackState.STATE_STOPPED ||
            playback.state == PlaybackState.STATE_NONE

        if (stopped) {
            notificationManager.dismiss()
            watchMediaMirror.deactivate()
            if (settings.widgetIdleMode == WidgetIdleMode.RANDOM_QUOTE) {
                refreshIdleQuoteFromCache()
            }
            currentTrack = null
            publishUiState(currentLine = "", nextLine = "", forceWidget = true)
            return
        }

        val speed = playback.playbackSpeed.takeIf { it > 0f } ?: 1f
        val nowElapsed = SystemClock.elapsedRealtime()
        val positionMs = LrcParser.interpolatePositionMs(
            basePositionMs = playback.position,
            lastUpdateElapsedMs = playback.lastPositionUpdateTime,
            nowElapsedMs = nowElapsed,
            isPlaying = playing,
            playbackSpeed = speed,
            offsetMs = settings.offsetMs,
        )

        val activeIndex = LrcParser.findActiveLineIndex(currentLyrics, positionMs)
        val currentText = if (activeIndex in currentLyrics.indices) {
            currentLyrics[activeIndex].text.ifBlank { "..." }
        } else {
            track.title
        }
        val nextText = LrcParser.findNextLineText(currentLyrics, activeIndex)

        publishUiState(currentLine = currentText, nextLine = nextText, forceWidget = forceNotification)
        persistLastPlayedIfChanged(track, currentText, nextText)

        if (settings.enabled && settings.showNotification && (isScreenInteractive || !settings.pauseOnScreenOff)) {
            notificationManager.showLyric(
                track = track,
                currentLine = currentText,
                nextLine = nextText,
                showNextLine = settings.showNextLine,
                isPlaying = playing,
                force = forceNotification,
            )
        } else if (!settings.enabled || !settings.showNotification) {
            notificationManager.dismiss()
        }

        if (settings.enabled && settings.watchMode) {
            watchMediaMirror.update(
                track = track,
                currentLine = currentText,
                playbackState = playback,
                force = forceNotification,
            )
        } else {
            watchMediaMirror.deactivate()
        }

        if (!playing || shouldPauseForScreenOff()) {
            return
        }

        val delayMs = LrcParser.computeDelayUntilNextLineMs(
            lines = currentLyrics,
            activeIndex = activeIndex,
            positionMs = positionMs,
            playbackSpeed = speed,
        ) ?: return

        syncJob = serviceScope.launch {
            delay(delayMs)
            resyncNow(forceNotification = false)
        }
    }

    private fun persistLastPlayedIfChanged(track: TrackInfo, currentLine: String, nextLine: String) {
        val key = "${track.title}|${track.artist}|$currentLine|$nextLine"
        if (key == lastSavedSnapshotKey) return
        lastSavedSnapshotKey = key
        LyricPreferences.saveLastPlayed(
            this,
            LastPlayedSnapshot(
                trackTitle = track.title,
                artistName = track.artist,
                currentLine = currentLine,
                nextLine = nextLine,
            ),
        )
    }

    private fun refreshIdleQuoteFromCache() {
        val previous = LyricPreferences.getSavedQuote(this)
        val picked = repository.pickRandomQuote(excludeLine = previous?.line)
        if (picked != null) {
            LyricPreferences.saveCurrentQuote(this, picked)
        }
    }

    private fun shouldPauseForScreenOff(): Boolean {
        return settings.pauseOnScreenOff && !settings.watchMode && !isScreenInteractive
    }

    private fun isPlayingState(state: PlaybackState?): Boolean {
        return state?.state == PlaybackState.STATE_PLAYING
    }

    private fun publishUiState(
        currentLine: String,
        nextLine: String,
        forceWidget: Boolean = false,
    ) {
        LiveLyricStateStore.update {
            it.copy(
                listenerConnected = true,
                track = currentTrack,
                isPlaying = isPlayingState(currentPlaybackState),
                loadState = currentLoadState,
                currentLine = currentLine,
                nextLine = nextLine,
                errorMessage = currentError,
            )
        }
        if (isScreenInteractive || !settings.pauseOnScreenOff || !settings.enabled || currentTrack == null) {
            LyricWidgetUpdater.updateAll(
                context = this,
                state = LiveLyricStateStore.state.value,
                settings = settings,
                force = forceWidget,
            )
        }
    }
}
