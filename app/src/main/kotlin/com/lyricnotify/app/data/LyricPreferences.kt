package com.lyricnotify.app.data

import android.content.Context
import android.content.SharedPreferences
import com.lyricnotify.app.lyrics.LyricQuote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WidgetIdleMode {
    RANDOM_QUOTE,
    LAST_TRACK,
    CUSTOM_TEXT,
}

enum class TapAction {
    OPEN_GENIUS,
    OPEN_APP,
    OPEN_SPOTIFY,
}

enum class AppLanguage {
    SYSTEM,
    PT,
    EN,
}

data class LastPlayedSnapshot(
    val trackTitle: String = "",
    val artistName: String = "",
    val currentLine: String = "",
    val nextLine: String = "",
) {
    val isValid: Boolean
        get() = trackTitle.isNotBlank()
}

data class AppSettings(
    val enabled: Boolean = true,
    val showNotification: Boolean = true,
    val showOnLockScreen: Boolean = true,
    val onlySpotify: Boolean = true,
    val pauseOnScreenOff: Boolean = true,
    val showNextLine: Boolean = true,
    val offsetMs: Long = 0L,
    val widgetIdleMode: WidgetIdleMode = WidgetIdleMode.RANDOM_QUOTE,
    val customIdleText: String = "",
    val tapAction: TapAction = TapAction.OPEN_GENIUS,
    val watchMode: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
)

object LyricPreferences {
    private const val PREFS_NAME = "lyric_notify_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_SHOW_NOTIFICATION = "show_notification"
    private const val KEY_SHOW_ON_LOCK_SCREEN = "show_on_lock_screen"
    private const val KEY_ONLY_SPOTIFY = "only_spotify"
    private const val KEY_PAUSE_ON_SCREEN_OFF = "pause_on_screen_off"
    private const val KEY_SHOW_NEXT_LINE = "show_next_line"
    private const val KEY_OFFSET_MS = "offset_ms"
    private const val KEY_WIDGET_IDLE_MODE = "widget_idle_mode"
    private const val KEY_CUSTOM_IDLE_TEXT = "custom_idle_text"
    private const val KEY_TAP_ACTION = "tap_action"
    private const val KEY_WATCH_MODE = "watch_mode"
    private const val KEY_LANGUAGE = "app_language"

    private const val KEY_LAST_TRACK_TITLE = "last_track_title"
    private const val KEY_LAST_TRACK_ARTIST = "last_track_artist"
    private const val KEY_LAST_TRACK_LINE = "last_track_line"
    private const val KEY_LAST_TRACK_NEXT_LINE = "last_track_next_line"

    private const val KEY_QUOTE_TRACK_TITLE = "quote_track_title"
    private const val KEY_QUOTE_ARTIST = "quote_artist"
    private const val KEY_QUOTE_LINE = "quote_line"
    private const val KEY_QUOTE_NEXT_LINE = "quote_next_line"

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

    fun setShowOnLockScreen(context: Context, show: Boolean) {
        update(context) { copy(showOnLockScreen = show) }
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

    fun setWidgetIdleMode(context: Context, mode: WidgetIdleMode) {
        update(context) { copy(widgetIdleMode = mode) }
    }

    fun setCustomIdleText(context: Context, text: String) {
        update(context) { copy(customIdleText = text.take(120)) }
    }

    fun setTapAction(context: Context, action: TapAction) {
        update(context) { copy(tapAction = action) }
    }

    fun setWatchMode(context: Context, enabled: Boolean) {
        update(context) { copy(watchMode = enabled) }
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        update(context) { copy(language = language) }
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

    fun saveLastPlayed(context: Context, snapshot: LastPlayedSnapshot) {
        init(context)
        if (!snapshot.isValid) return
        prefs?.edit()
            ?.putString(KEY_LAST_TRACK_TITLE, snapshot.trackTitle)
            ?.putString(KEY_LAST_TRACK_ARTIST, snapshot.artistName)
            ?.putString(KEY_LAST_TRACK_LINE, snapshot.currentLine)
            ?.putString(KEY_LAST_TRACK_NEXT_LINE, snapshot.nextLine)
            ?.apply()
    }

    fun getLastPlayed(context: Context): LastPlayedSnapshot {
        init(context)
        val sp = prefs ?: return LastPlayedSnapshot()
        return LastPlayedSnapshot(
            trackTitle = sp.getString(KEY_LAST_TRACK_TITLE, "").orEmpty(),
            artistName = sp.getString(KEY_LAST_TRACK_ARTIST, "").orEmpty(),
            currentLine = sp.getString(KEY_LAST_TRACK_LINE, "").orEmpty(),
            nextLine = sp.getString(KEY_LAST_TRACK_NEXT_LINE, "").orEmpty(),
        )
    }

    fun saveCurrentQuote(context: Context, quote: LyricQuote?) {
        init(context)
        prefs?.edit()?.apply {
            if (quote == null) {
                remove(KEY_QUOTE_TRACK_TITLE)
                remove(KEY_QUOTE_ARTIST)
                remove(KEY_QUOTE_LINE)
                remove(KEY_QUOTE_NEXT_LINE)
            } else {
                putString(KEY_QUOTE_TRACK_TITLE, quote.trackTitle)
                putString(KEY_QUOTE_ARTIST, quote.artistName)
                putString(KEY_QUOTE_LINE, quote.line)
                putString(KEY_QUOTE_NEXT_LINE, quote.nextLine)
            }
        }?.apply()
    }

    fun getSavedQuote(context: Context): LyricQuote? {
        init(context)
        val sp = prefs ?: return null
        val line = sp.getString(KEY_QUOTE_LINE, "").orEmpty()
        if (line.isBlank()) return null
        return LyricQuote(
            trackTitle = sp.getString(KEY_QUOTE_TRACK_TITLE, "").orEmpty(),
            artistName = sp.getString(KEY_QUOTE_ARTIST, "").orEmpty(),
            line = line,
            nextLine = sp.getString(KEY_QUOTE_NEXT_LINE, "").orEmpty(),
        )
    }

    private fun update(context: Context, transform: AppSettings.() -> AppSettings) {
        init(context)
        val updated = _settings.value.transform()
        _settings.value = updated
        prefs?.edit()
            ?.putBoolean(KEY_ENABLED, updated.enabled)
            ?.putBoolean(KEY_SHOW_NOTIFICATION, updated.showNotification)
            ?.putBoolean(KEY_SHOW_ON_LOCK_SCREEN, updated.showOnLockScreen)
            ?.putBoolean(KEY_ONLY_SPOTIFY, updated.onlySpotify)
            ?.putBoolean(KEY_PAUSE_ON_SCREEN_OFF, updated.pauseOnScreenOff)
            ?.putBoolean(KEY_SHOW_NEXT_LINE, updated.showNextLine)
            ?.putLong(KEY_OFFSET_MS, updated.offsetMs)
            ?.putString(KEY_WIDGET_IDLE_MODE, updated.widgetIdleMode.name)
            ?.putString(KEY_CUSTOM_IDLE_TEXT, updated.customIdleText)
            ?.putString(KEY_TAP_ACTION, updated.tapAction.name)
            ?.putBoolean(KEY_WATCH_MODE, updated.watchMode)
            ?.putString(KEY_LANGUAGE, updated.language.name)
            ?.apply()
    }

    private fun readFrom(sp: SharedPreferences): AppSettings {
        val modeName = sp.getString(KEY_WIDGET_IDLE_MODE, WidgetIdleMode.RANDOM_QUOTE.name)
        val mode = try {
            WidgetIdleMode.valueOf(modeName ?: WidgetIdleMode.RANDOM_QUOTE.name)
        } catch (_: IllegalArgumentException) {
            WidgetIdleMode.RANDOM_QUOTE
        }
        val tapActionName = sp.getString(KEY_TAP_ACTION, TapAction.OPEN_GENIUS.name)
        val tapAction = try {
            TapAction.valueOf(tapActionName ?: TapAction.OPEN_GENIUS.name)
        } catch (_: IllegalArgumentException) {
            TapAction.OPEN_GENIUS
        }
        val languageName = sp.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.name)
        val language = try {
            AppLanguage.valueOf(languageName ?: AppLanguage.SYSTEM.name)
        } catch (_: IllegalArgumentException) {
            AppLanguage.SYSTEM
        }
        return AppSettings(
            enabled = sp.getBoolean(KEY_ENABLED, true),
            showNotification = sp.getBoolean(KEY_SHOW_NOTIFICATION, true),
            showOnLockScreen = sp.getBoolean(KEY_SHOW_ON_LOCK_SCREEN, true),
            onlySpotify = sp.getBoolean(KEY_ONLY_SPOTIFY, true),
            pauseOnScreenOff = sp.getBoolean(KEY_PAUSE_ON_SCREEN_OFF, true),
            showNextLine = sp.getBoolean(KEY_SHOW_NEXT_LINE, true),
            offsetMs = sp.getLong(KEY_OFFSET_MS, 0L).coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS),
            widgetIdleMode = mode,
            customIdleText = sp.getString(KEY_CUSTOM_IDLE_TEXT, "").orEmpty(),
            tapAction = tapAction,
            watchMode = sp.getBoolean(KEY_WATCH_MODE, false),
            language = language,
        )
    }
}
