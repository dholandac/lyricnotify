package com.lyricnotify.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import com.lyricnotify.app.data.LiveLyricStateStore
import com.lyricnotify.app.data.LyricPreferences

class LyricWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_REFRESH_QUOTE = "com.lyricnotify.app.ACTION_REFRESH_QUOTE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_QUOTE) {
            LyricPreferences.init(context)
            LyricWidgetUpdater.shuffleQuoteAndRefresh(context)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        LyricPreferences.init(context)
        LyricWidgetUpdater.updateWidgets(
            context = context,
            appWidgetManager = appWidgetManager,
            appWidgetIds = appWidgetIds,
            state = LiveLyricStateStore.state.value,
            settings = LyricPreferences.settings.value,
            force = true,
        )
    }

    override fun onEnabled(context: Context) {
        LyricPreferences.init(context)
        LyricWidgetUpdater.updateAll(
            context = context,
            state = LiveLyricStateStore.state.value,
            settings = LyricPreferences.settings.value,
            force = true,
        )
    }
}
