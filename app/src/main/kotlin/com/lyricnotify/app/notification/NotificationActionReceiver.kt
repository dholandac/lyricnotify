package com.lyricnotify.app.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lyricnotify.app.data.LiveLyricStateStore
import com.lyricnotify.app.data.LyricPreferences
import com.lyricnotify.app.widget.LyricWidgetUpdater

class NotificationActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_DISABLE_LYRICS = "com.lyricnotify.app.ACTION_DISABLE_LYRICS"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_DISABLE_LYRICS) {
            LyricPreferences.setEnabled(context, false)
            LyricNotificationManager(context).dismiss()
            LyricWidgetUpdater.updateAll(
                context = context,
                state = LiveLyricStateStore.state.value,
                settings = LyricPreferences.settings.value,
                force = true,
            )
        }
    }
}
