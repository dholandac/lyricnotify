package com.lyricnotify.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.lyricnotify.app.ActionLaunchActivity
import com.lyricnotify.app.MainActivity
import com.lyricnotify.app.R
import com.lyricnotify.app.data.AppSettings
import com.lyricnotify.app.data.LiveLyricStateStore
import com.lyricnotify.app.data.LocaleHelper
import com.lyricnotify.app.data.LyricPreferences
import com.lyricnotify.app.data.TapAction
import com.lyricnotify.app.data.WidgetIdleMode
import com.lyricnotify.app.lyrics.LiveLyricState
import com.lyricnotify.app.lyrics.LrcLibRepository
import com.lyricnotify.app.lyrics.LyricsLoadState

object LyricWidgetUpdater {

    private enum class ActionIcon {
        NONE,
        PAUSE,
        REFRESH,
    }

    @Volatile
    private var lastRenderedKey: String? = null

    fun hasActiveWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(componentName(context))
        return ids.isNotEmpty()
    }

    fun requestPinWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        return manager.requestPinAppWidget(componentName(context), null, null)
    }

    fun shuffleQuoteAndRefresh(context: Context): Boolean {
        val currentSaved = LyricPreferences.getSavedQuote(context)
        val newQuote = LrcLibRepository(context).pickRandomQuote(excludeLine = currentSaved?.line)
            ?: return false
        LyricPreferences.saveCurrentQuote(context, newQuote)
        updateAll(
            context = context,
            state = LiveLyricStateStore.state.value,
            settings = LyricPreferences.settings.value,
            force = true,
        )
        return true
    }

    fun updateAll(
        context: Context,
        state: LiveLyricState,
        settings: AppSettings,
        force: Boolean = false,
    ) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(componentName(context))
        if (ids.isEmpty()) {
            lastRenderedKey = null
            return
        }
        updateWidgets(context, manager, ids, state, settings, force)
    }

    fun updateWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
        state: LiveLyricState,
        settings: AppSettings,
        force: Boolean = false,
    ) {
        if (appWidgetIds.isEmpty()) return

        val content = buildContent(context, state, settings)
        val renderKey = listOf(
            content.header,
            content.statusBadge,
            content.actionIcon.name,
            content.currentLine,
            content.nextLine,
            content.trackTitle,
            content.trackArtist,
            content.forceOpenApp.toString(),
            settings.tapAction.name,
            settings.language.name,
        ).joinToString("|")

        if (!force && renderKey == lastRenderedKey) return
        lastRenderedKey = renderKey

        val rootTapIntent = if (content.forceOpenApp) {
            PendingIntent.getActivity(
                context,
                10,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            PendingIntent.getActivity(
                context,
                10,
                ActionLaunchActivity.createIntent(
                    context = context,
                    trackTitle = content.trackTitle,
                    trackArtist = content.trackArtist,
                    playerPackage = content.playerPackage,
                    overrideAction = if (settings.tapAction == TapAction.OPEN_GENIUS && content.trackTitle.isBlank()) {
                        TapAction.OPEN_APP
                    } else {
                        null
                    },
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val refreshQuoteIntent = PendingIntent.getBroadcast(
            context,
            11,
            Intent(context, LyricWidgetProvider::class.java).apply {
                action = LyricWidgetProvider.ACTION_REFRESH_QUOTE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val views = RemoteViews(context.packageName, R.layout.widget_lyric_notify).apply {
            setOnClickPendingIntent(R.id.widget_root, rootTapIntent)
            setTextViewText(R.id.widget_track_header, content.header)
            setTextViewText(R.id.widget_current_line, content.currentLine)

            if (content.statusBadge.isNotBlank()) {
                setTextViewText(R.id.widget_status_badge, content.statusBadge)
                setViewVisibility(R.id.widget_status_badge, View.VISIBLE)
            } else {
                setViewVisibility(R.id.widget_status_badge, View.GONE)
            }

            when (content.actionIcon) {
                ActionIcon.NONE -> {
                    setViewVisibility(R.id.widget_action_icon, View.GONE)
                }
                ActionIcon.PAUSE -> {
                    setImageViewResource(R.id.widget_action_icon, R.drawable.ic_pause)
                    setOnClickPendingIntent(R.id.widget_action_icon, rootTapIntent)
                    setViewVisibility(R.id.widget_action_icon, View.VISIBLE)
                }
                ActionIcon.REFRESH -> {
                    setImageViewResource(R.id.widget_action_icon, R.drawable.ic_refresh)
                    setOnClickPendingIntent(R.id.widget_action_icon, refreshQuoteIntent)
                    setViewVisibility(R.id.widget_action_icon, View.VISIBLE)
                }
            }

            if (content.nextLine.isNotBlank()) {
                setTextViewText(R.id.widget_next_line, content.nextLine)
                setViewVisibility(R.id.widget_next_line, View.VISIBLE)
            } else {
                setViewVisibility(R.id.widget_next_line, View.GONE)
            }
        }

        for (widgetId in appWidgetIds) {
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    private fun componentName(context: Context): ComponentName {
        return ComponentName(context.applicationContext, LyricWidgetProvider::class.java)
    }

    private data class WidgetContent(
        val header: String,
        val statusBadge: String,
        val actionIcon: ActionIcon,
        val currentLine: String,
        val nextLine: String,
        val trackTitle: String = "",
        val trackArtist: String = "",
        val playerPackage: String = "",
        val forceOpenApp: Boolean = false,
    )

    private fun buildContent(
        context: Context,
        state: LiveLyricState,
        settings: AppSettings,
    ): WidgetContent {
        val loc = LocaleHelper.localizedContext(context, settings.language)

        if (!settings.enabled) {
            return WidgetContent(
                header = loc.getString(R.string.app_name),
                statusBadge = loc.getString(R.string.widget_paused_badge),
                actionIcon = ActionIcon.NONE,
                currentLine = loc.getString(R.string.widget_paused_title),
                nextLine = loc.getString(R.string.widget_paused_subtitle),
                forceOpenApp = true,
            )
        }

        val track = state.track
        if (track != null) {
            val header = formatHeader(loc, track.title, track.artist)
            val currentLine = when (state.loadState) {
                LyricsLoadState.SYNCED -> state.currentLine.ifBlank { track.title }
                LyricsLoadState.LOADING -> loc.getString(R.string.lyrics_loading_line)
                LyricsLoadState.PLAIN_ONLY -> loc.getString(R.string.lyrics_plain_only_line)
                LyricsLoadState.INSTRUMENTAL -> loc.getString(R.string.lyrics_instrumental_line)
                LyricsLoadState.NOT_FOUND -> loc.getString(R.string.lyrics_not_found_line)
                LyricsLoadState.ERROR -> loc.getString(R.string.lyrics_error_line)
                LyricsLoadState.IDLE -> track.title
            }
            val nextLine = if (state.loadState == LyricsLoadState.SYNCED && settings.showNextLine) {
                state.nextLine
            } else {
                ""
            }
            return WidgetContent(
                header = header,
                statusBadge = "",
                actionIcon = if (state.isPlaying) ActionIcon.NONE else ActionIcon.PAUSE,
                currentLine = currentLine,
                nextLine = nextLine,
                trackTitle = track.title,
                trackArtist = track.artist,
                playerPackage = track.packageName,
            )
        }

        return buildIdleContent(context, loc, settings)
    }

    private fun buildIdleContent(
        context: Context,
        loc: Context,
        settings: AppSettings,
    ): WidgetContent {
        val appName = loc.getString(R.string.app_name)
        val idleBody = loc.getString(R.string.widget_idle_body)

        return when (settings.widgetIdleMode) {
            WidgetIdleMode.RANDOM_QUOTE -> {
                val quote = LyricPreferences.getSavedQuote(context)
                    ?: LrcLibRepository(context).pickRandomQuote()?.also {
                        LyricPreferences.saveCurrentQuote(context, it)
                    }
                if (quote != null) {
                    WidgetContent(
                        header = formatHeader(loc, quote.trackTitle, quote.artistName),
                        statusBadge = "",
                        actionIcon = ActionIcon.REFRESH,
                        currentLine = quote.line,
                        nextLine = if (settings.showNextLine) quote.nextLine else "",
                        trackTitle = quote.trackTitle,
                        trackArtist = quote.artistName,
                    )
                } else {
                    WidgetContent(
                        header = appName,
                        statusBadge = "",
                        actionIcon = ActionIcon.NONE,
                        currentLine = idleBody,
                        nextLine = loc.getString(R.string.widget_empty_random_subtitle),
                    )
                }
            }

            WidgetIdleMode.LAST_TRACK -> {
                val last = LyricPreferences.getLastPlayed(context)
                if (last.isValid) {
                    WidgetContent(
                        header = formatHeader(loc, last.trackTitle, last.artistName),
                        statusBadge = loc.getString(R.string.widget_last_badge),
                        actionIcon = ActionIcon.NONE,
                        currentLine = last.currentLine.ifBlank { last.trackTitle },
                        nextLine = if (settings.showNextLine) last.nextLine else "",
                        trackTitle = last.trackTitle,
                        trackArtist = last.artistName,
                    )
                } else {
                    WidgetContent(
                        header = appName,
                        statusBadge = "",
                        actionIcon = ActionIcon.NONE,
                        currentLine = idleBody,
                        nextLine = loc.getString(R.string.widget_empty_last_subtitle),
                    )
                }
            }

            WidgetIdleMode.CUSTOM_TEXT -> {
                val customLines = settings.customIdleText
                    .trim()
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                val first = customLines.firstOrNull() ?: idleBody
                val second = customLines.getOrNull(1).orEmpty()
                WidgetContent(
                    header = appName,
                    statusBadge = "",
                    actionIcon = ActionIcon.NONE,
                    currentLine = first,
                    nextLine = second,
                )
            }
        }
    }

    private fun formatHeader(loc: Context, title: String, artist: String): String {
        return when {
            title.isNotBlank() && artist.isNotBlank() -> "$title • $artist"
            title.isNotBlank() -> title
            else -> loc.getString(R.string.app_name)
        }
    }
}
