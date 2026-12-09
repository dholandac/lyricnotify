package com.lyricnotify.app.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lyricnotify.app.data.LyricPreferences

class NotificationActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_DISABLE_LYRICS = "com.lyricnotify.app.ACTION_DISABLE_LYRICS"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_DISABLE_LYRICS) {
            LyricPreferences.setEnabled(context, false)
            LyricNotificationManager(context).dismiss()
        }
    }
}
