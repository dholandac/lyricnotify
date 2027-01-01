package com.lyricnotify.app.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lyricnotify.app.ActionLaunchActivity
import com.lyricnotify.app.R
import com.lyricnotify.app.data.LocaleHelper
import com.lyricnotify.app.data.LyricPreferences
import com.lyricnotify.app.data.TapAction
import com.lyricnotify.app.lyrics.TrackInfo

class LyricNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_ID_QUIET = "lyric_notify_live_v1"
        const val CHANNEL_ID_LOCKSCREEN = "lyric_notify_lockscreen_v1"
        const val NOTIFICATION_ID = 4042
        private const val MIN_UPDATE_INTERVAL_MS = 400L
    }

    private var lastNotifyElapsedMs = 0L
    private var lastPostedKey: String? = null
    private var lastChannelId: String? = null

    init {
        ensureChannel()
    }

    fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val loc = LocaleHelper.localizedContext(context)

        val quietChannel = NotificationChannel(
            CHANNEL_ID_QUIET,
            loc.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = loc.getString(R.string.notification_channel_description)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }

        val lockScreenChannel = NotificationChannel(
            CHANNEL_ID_LOCKSCREEN,
            loc.getString(R.string.notification_channel_lockscreen_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = loc.getString(R.string.notification_channel_lockscreen_description)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        manager.createNotificationChannel(quietChannel)
        manager.createNotificationChannel(lockScreenChannel)
    }

    fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun showLyric(
        track: TrackInfo,
        currentLine: String,
        nextLine: String,
        showNextLine: Boolean,
        isPlaying: Boolean,
        force: Boolean = false,
    ) {
        if (!canPostNotifications()) return

        val settings = LyricPreferences.settings.value
        val loc = LocaleHelper.localizedContext(context, settings.language)
        val showOnLockScreen = settings.showOnLockScreen
        val channelId = if (showOnLockScreen) CHANNEL_ID_LOCKSCREEN else CHANNEL_ID_QUIET

        val headline = currentLine.ifBlank { track.title }
        val subtitle = when {
            showNextLine && nextLine.isNotBlank() -> nextLine
            track.artist.isNotBlank() -> "${track.title} — ${track.artist}"
            else -> track.title
        }
        val baseTrackSummary = if (track.artist.isNotBlank()) {
            "${track.title} • ${track.artist}"
        } else {
            track.title
        }
        val trackSummary = if (isPlaying) {
            baseTrackSummary
        } else {
            "$baseTrackSummary • ${loc.getString(R.string.notification_paused_suffix)}"
        }

        val tapAction = settings.tapAction
        val stateKey = "$headline|$subtitle|$trackSummary|$isPlaying|$tapAction|$channelId|${settings.language}"
        if (!force && stateKey == lastPostedKey) return

        val now = SystemClock.elapsedRealtime()
        if (!force && (now - lastNotifyElapsedMs) < MIN_UPDATE_INTERVAL_MS) return

        val channelChanged = lastChannelId != null && lastChannelId != channelId
        lastNotifyElapsedMs = now
        lastPostedKey = stateKey
        lastChannelId = channelId

        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            ActionLaunchActivity.createIntent(
                context = context,
                trackTitle = track.title,
                trackArtist = track.artist,
                playerPackage = track.packageName,
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val disableIntent = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_DISABLE_LYRICS
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_lyric_note)
            .setContentTitle(headline)
            .setContentText(subtitle)
            .setSubText(trackSummary)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(headline)
                    .bigText(if (showNextLine && nextLine.isNotBlank()) nextLine else trackSummary),
            )
            .setContentIntent(contentIntent)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(
                if (showOnLockScreen) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_SECRET,
            )
            .setPriority(
                if (showOnLockScreen) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_LOW,
            )
            .addAction(0, loc.getString(R.string.notification_action_pause), disableIntent)

        if (tapAction != TapAction.OPEN_GENIUS && track.title.isNotBlank()) {
            val geniusIntent = PendingIntent.getActivity(
                context,
                2,
                ActionLaunchActivity.createIntent(
                    context = context,
                    trackTitle = track.title,
                    trackArtist = track.artist,
                    playerPackage = track.packageName,
                    overrideAction = TapAction.OPEN_GENIUS,
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, loc.getString(R.string.notification_action_genius), geniusIntent)
        }

        val notification = builder.build()

        try {
            val compatManager = NotificationManagerCompat.from(context)
            if (channelChanged) {
                compatManager.cancel(NOTIFICATION_ID)
            }
            compatManager.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked while running
        }
    }

    fun showSampleNotification() {
        val loc = LocaleHelper.localizedContext(context)
        showLyric(
            track = TrackInfo(
                title = loc.getString(R.string.sample_track_title),
                artist = loc.getString(R.string.app_name),
            ),
            currentLine = loc.getString(R.string.sample_current_line),
            nextLine = loc.getString(R.string.sample_next_line),
            showNextLine = true,
            isPlaying = false,
            force = true,
        )
    }

    fun dismiss() {
        lastPostedKey = null
        lastChannelId = null
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}
