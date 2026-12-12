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
import com.lyricnotify.app.lyrics.LiveLyricState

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

        val content = buildContent(state, settings)
        val renderKey = "${content.header}|${content.statusBadge}|${content.currentLine}|${content.nextLine}"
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

        val views = RemoteViews(context.packageName, R.layout.widget_lyric_notify).apply {
            setOnClickPendingIntent(R.id.widget_root, openAppIntent)
            setTextViewText(R.id.widget_track_header, content.header)
            setTextViewText(R.id.widget_current_line, content.currentLine)

            if (content.statusBadge.isNotBlank()) {
                setTextViewText(R.id.widget_status_badge, content.statusBadge)
                setViewVisibility(R.id.widget_status_badge, View.VISIBLE)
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
        val currentLine: String,
        val nextLine: String,
    )

    private fun buildContent(state: LiveLyricState, settings: AppSettings): WidgetContent {
        if (!settings.enabled) {
            return WidgetContent(
                header = "LyricNotify",
                statusBadge = "Pausado",
                currentLine = "Letras pausadas",
                nextLine = "Toque para reativar no app",
            )
        }

        val track = state.track
        if (track == null) {
            return WidgetContent(
                header = "LyricNotify",
                statusBadge = "",
                currentLine = "Nenhuma música tocando",
                nextLine = "Dê play no Spotify para ver a letra",
            )
        }

        val header = if (track.artist.isNotBlank()) {
            "${track.title} • ${track.artist}"
        } else {
            track.title
        }

        val currentLine = state.currentLine.ifBlank { "♪ ${track.title}" }
        val nextLine = if (settings.showNextLine && state.nextLine.isNotBlank()) {
            "↳ ${state.nextLine}"
        } else {
            ""
        }

        return WidgetContent(
            header = header,
            statusBadge = if (state.isPlaying) "" else "⏸",
            currentLine = currentLine,
            nextLine = nextLine,
        )
    }
}
