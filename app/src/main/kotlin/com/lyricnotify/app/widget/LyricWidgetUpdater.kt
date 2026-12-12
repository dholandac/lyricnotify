package com.lyricnotify.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.lyricnotify.app.MainActivity
import com.lyricnotify.app.R
import com.lyricnotify.app.data.AppSettings
import com.lyricnotify.app.data.LiveLyricStateStore
import com.lyricnotify.app.data.LyricPreferences
import com.lyricnotify.app.data.WidgetIdleMode
import com.lyricnotify.app.lyrics.LiveLyricState
import com.lyricnotify.app.lyrics.LrcLibRepository

object LyricWidgetUpdater {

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
        val renderKey = "${content.header}|${content.statusBadge}|${content.badgeTriggersRefresh}|${content.currentLine}|${content.nextLine}"
        if (!force && renderKey == lastRenderedKey) return
        lastRenderedKey = renderKey

        val openAppIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val refreshQuoteIntent = PendingIntent.getBroadcast(
            context,
            11,
            Intent(context, LyricWidgetProvider::class.java).apply {
                action = LyricWidgetProvider.ACTION_REFRESH_QUOTE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val views = RemoteViews(context.packageName, R.layout.widget_lyric_notify).apply {
            setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            setTextViewText(R.id.widget_track_header, content.header)
            setTextViewText(R.id.widget_current_line, content.currentLine)

            if (content.statusBadge.isNotBlank()) {
                setTextViewText(R.id.widget_status_badge, content.statusBadge)
                setViewVisibility(R.id.widget_status_badge, View.VISIBLE)
                setOnClickPendingIntent(
                    R.id.widget_status_badge,
                    if (content.badgeTriggersRefresh) refreshQuoteIntent else openAppIntent,
                )
            } else {
                setViewVisibility(R.id.widget_status_badge, View.GONE)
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
        val badgeTriggersRefresh: Boolean,
        val currentLine: String,
        val nextLine: String,
    )

    private fun buildContent(
        context: Context,
        state: LiveLyricState,
        settings: AppSettings,
    ): WidgetContent {
        if (!settings.enabled) {
            return WidgetContent(
                header = "LyricNotify",
                statusBadge = "Pausado",
                badgeTriggersRefresh = false,
                currentLine = "Letras pausadas",
                nextLine = "Toque para reativar no app",
            )
        }

        val track = state.track
        if (track != null) {
            val header = formatHeader(track.title, track.artist)
            val currentLine = state.currentLine.ifBlank { "♪ ${track.title}" }
            val nextLine = if (settings.showNextLine && state.nextLine.isNotBlank()) {
                "↳ ${state.nextLine}"
            } else {
                ""
            }
            return WidgetContent(
                header = header,
                statusBadge = if (state.isPlaying) "" else "⏸",
                badgeTriggersRefresh = false,
                currentLine = currentLine,
                nextLine = nextLine,
            )
        }

        return buildIdleContent(context, settings)
    }

    private fun buildIdleContent(context: Context, settings: AppSettings): WidgetContent {
        return when (settings.widgetIdleMode) {
            WidgetIdleMode.RANDOM_QUOTE -> {
                val quote = LyricPreferences.getSavedQuote(context)
                    ?: LrcLibRepository(context).pickRandomQuote()?.also {
                        LyricPreferences.saveCurrentQuote(context, it)
                    }
                if (quote != null) {
                    WidgetContent(
                        header = formatHeader(quote.trackTitle, quote.artistName),
                        statusBadge = "↻",
                        badgeTriggersRefresh = true,
                        currentLine = quote.line,
                        nextLine = if (settings.showNextLine && quote.nextLine.isNotBlank()) {
                            "↳ ${quote.nextLine}"
                        } else {
                            ""
                        },
                    )
                } else {
                    WidgetContent(
                        header = "LyricNotify",
                        statusBadge = "",
                        badgeTriggersRefresh = false,
                        currentLine = "Pronto para ouvir ♪",
                        nextLine = "Ouça músicas para exibir versos salvos aqui",
                    )
                }
            }

            WidgetIdleMode.LAST_TRACK -> {
                val last = LyricPreferences.getLastPlayed(context)
                if (last.isValid) {
                    WidgetContent(
                        header = formatHeader(last.trackTitle, last.artistName),
                        statusBadge = "Última",
                        badgeTriggersRefresh = false,
                        currentLine = last.currentLine.ifBlank { "♪ ${last.trackTitle}" },
                        nextLine = if (settings.showNextLine && last.nextLine.isNotBlank()) {
                            "↳ ${last.nextLine}"
                        } else {
                            ""
                        },
                    )
                } else {
                    WidgetContent(
                        header = "LyricNotify",
                        statusBadge = "",
                        badgeTriggersRefresh = false,
                        currentLine = "Pronto para ouvir ♪",
                        nextLine = "A última música tocada aparecerá aqui",
                    )
                }
            }

            WidgetIdleMode.CUSTOM_TEXT -> {
                val customLines = settings.customIdleText
                    .trim()
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                val first = customLines.firstOrNull() ?: "Pronto para ouvir ♪"
                val second = customLines.getOrNull(1).orEmpty()
                WidgetContent(
                    header = "LyricNotify",
                    statusBadge = "",
                    badgeTriggersRefresh = false,
                    currentLine = first,
                    nextLine = second,
                )
            }
        }
    }

    private fun formatHeader(title: String, artist: String): String {
        return when {
            title.isNotBlank() && artist.isNotBlank() -> "$title • $artist"
            title.isNotBlank() -> title
            else -> "LyricNotify"
        }
    }
}
