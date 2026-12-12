package com.lyricnotify.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import com.lyricnotify.app.data.LiveLyricStateStore
import com.lyricnotify.app.data.LyricPreferences

class LyricWidgetProvider : AppWidgetProvider() {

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
