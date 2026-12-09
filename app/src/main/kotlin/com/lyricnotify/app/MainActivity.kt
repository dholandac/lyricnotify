package com.lyricnotify.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.lyricnotify.app.data.LyricPreferences
import com.lyricnotify.app.notification.LyricNotificationManager
import com.lyricnotify.app.ui.main.MainScreen
import com.lyricnotify.app.ui.theme.LyricNotifyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LyricPreferences.init(this)
        LyricNotificationManager(this).ensureChannel()

        enableEdgeToEdge()
        setContent {
            LyricNotifyTheme(dynamicColor = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    MainScreen()
                }
            }
        }
    }
}
