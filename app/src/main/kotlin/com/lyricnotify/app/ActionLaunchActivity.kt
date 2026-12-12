package com.lyricnotify.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.lyricnotify.app.data.LiveLyricStateStore
import com.lyricnotify.app.data.LocaleHelper
import com.lyricnotify.app.data.LyricPreferences
import com.lyricnotify.app.data.TapAction
import com.lyricnotify.app.genius.GeniusUrlResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ActionLaunchActivity : Activity() {

    companion object {
        const val EXTRA_TRACK_TITLE = "extra_track_title"
        const val EXTRA_TRACK_ARTIST = "extra_track_artist"
        const val EXTRA_PLAYER_PACKAGE = "extra_player_package"
        const val EXTRA_OVERRIDE_ACTION = "extra_override_action"

        fun createIntent(
            context: Context,
            trackTitle: String = "",
            trackArtist: String = "",
            playerPackage: String = "",
            overrideAction: TapAction? = null,
        ): Intent {
            return Intent(context, ActionLaunchActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_TRACK_TITLE, trackTitle)
                putExtra(EXTRA_TRACK_ARTIST, trackArtist)
                putExtra(EXTRA_PLAYER_PACKAGE, playerPackage)
                if (overrideAction != null) {
                    putExtra(EXTRA_OVERRIDE_ACTION, overrideAction.name)
                }
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LyricPreferences.init(this)

        val overrideName = intent.getStringExtra(EXTRA_OVERRIDE_ACTION)
        val action = overrideName?.let {
            try {
                TapAction.valueOf(it)
            } catch (_: IllegalArgumentException) {
                null
            }
        } ?: LyricPreferences.settings.value.tapAction

        val explicitTitle = intent.getStringExtra(EXTRA_TRACK_TITLE).orEmpty()
        val explicitArtist = intent.getStringExtra(EXTRA_TRACK_ARTIST).orEmpty()
        val explicitPkg = intent.getStringExtra(EXTRA_PLAYER_PACKAGE).orEmpty()

        when (action) {
            TapAction.OPEN_APP -> {
                openMainApp()
                finish()
            }

            TapAction.OPEN_SPOTIFY -> {
                if (!openSpotifyOrPlayer(explicitPkg)) {
                    val loc = LocaleHelper.localizedContext(this)
                    Toast.makeText(this, loc.getString(R.string.toast_spotify_not_found), Toast.LENGTH_SHORT).show()
                    openMainApp()
                }
                finish()
            }

            TapAction.OPEN_GENIUS -> {
                val (title, artist) = resolveTrackInfo(explicitTitle, explicitArtist)
                if (title.isBlank()) {
                    openMainApp()
                    finish()
                    return
                }

                scope.launch {
                    val url = GeniusUrlResolver.resolveBestUrl(title, artist)
                    openBrowserUrl(url)
                    finish()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private fun resolveTrackInfo(explicitTitle: String, explicitArtist: String): Pair<String, String> {
        if (explicitTitle.isNotBlank()) return explicitTitle to explicitArtist
        val liveTrack = LiveLyricStateStore.state.value.track
        if (liveTrack != null && liveTrack.title.isNotBlank()) {
            return liveTrack.title to liveTrack.artist
        }
        return "" to ""
    }

    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(intent)
    }

    private fun openSpotifyOrPlayer(preferredPkg: String): Boolean {
        val candidates = buildList {
            add("com.spotify.music")
            add("com.spotify.lite")
            if (preferredPkg.isNotBlank() && preferredPkg != packageName) {
                add(preferredPkg)
            }
        }
        for (pkg in candidates) {
            val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launchIntent)
                return true
            }
        }
        return false
    }

    private fun openBrowserUrl(url: String) {
        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(viewIntent)
        } catch (_: Exception) {
            val loc = LocaleHelper.localizedContext(this)
            Toast.makeText(this, loc.getString(R.string.toast_browser_not_found), Toast.LENGTH_SHORT).show()
        }
    }
}
