package com.lyricnotify.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val enabled: Boolean = true,
    val showNotification: Boolean = true,
    val onlySpotify: Boolean = true,
    val pauseOnScreenOff: Boolean = true,
    val showNextLine: Boolean = true,
    val offsetMs: Long = 0L,
)

object LyricPreferences {
    private const val PREFS_NAME = "lyric_notify_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_SHOW_NOTIFICATION = "show_notification"
    private const val KEY_ONLY_SPOTIFY = "only_spotify"
    private const val KEY_PAUSE_ON_SCREEN_OFF = "pause_on_screen_off"
    private const val KEY_SHOW_NEXT_LINE = "show_next_line"
    private const val KEY_OFFSET_MS = "offset_ms"

    private const val MIN_OFFSET_MS = -3_000L
    private const val MAX_OFFSET_MS = 3_000L

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            _settings.value = readFrom(sp)
        }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        update(context) { copy(enabled = enabled) }
    }

    fun setShowNotification(context: Context, show: Boolean) {
        update(context) { copy(showNotification = show) }
    }

    fun setOnlySpotify(context: Context, onlySpotify: Boolean) {
        update(context) { copy(onlySpotify = onlySpotify) }
    }

    fun setPauseOnScreenOff(context: Context, pause: Boolean) {
        update(context) { copy(pauseOnScreenOff = pause) }
    }

    fun setShowNextLine(context: Context, show: Boolean) {
        update(context) { copy(showNextLine = show) }
    }

    fun adjustOffsetMs(context: Context, deltaMs: Long) {
        update(context) {
            val next = (offsetMs + deltaMs).coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS)
            copy(offsetMs = next)
        }
    }

    fun resetOffsetMs(context: Context) {
        update(context) { copy(offsetMs = 0L) }
    }

    private fun update(context: Context, transform: AppSettings.() -> AppSettings) {
        init(context)
        val updated = _settings.value.transform()
        _settings.value = updated
        prefs?.edit()
            ?.putBoolean(KEY_ENABLED, updated.enabled)
            ?.putBoolean(KEY_SHOW_NOTIFICATION, updated.showNotification)
            ?.putBoolean(KEY_ONLY_SPOTIFY, updated.onlySpotify)
            ?.putBoolean(KEY_PAUSE_ON_SCREEN_OFF, updated.pauseOnScreenOff)
            ?.putBoolean(KEY_SHOW_NEXT_LINE, updated.showNextLine)
            ?.putLong(KEY_OFFSET_MS, updated.offsetMs)
            ?.apply()
    }

    private fun readFrom(sp: SharedPreferences): AppSettings {
        return AppSettings(
            enabled = sp.getBoolean(KEY_ENABLED, true),
            showNotification = sp.getBoolean(KEY_SHOW_NOTIFICATION, true),
            onlySpotify = sp.getBoolean(KEY_ONLY_SPOTIFY, true),
            pauseOnScreenOff = sp.getBoolean(KEY_PAUSE_ON_SCREEN_OFF, true),
            showNextLine = sp.getBoolean(KEY_SHOW_NEXT_LINE, true),
            offsetMs = sp.getLong(KEY_OFFSET_MS, 0L).coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS),
        )
    }
}
