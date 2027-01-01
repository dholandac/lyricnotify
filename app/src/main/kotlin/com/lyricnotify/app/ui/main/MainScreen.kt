package com.lyricnotify.app.ui.main

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lyricnotify.app.R
import com.lyricnotify.app.data.AppLanguage
import com.lyricnotify.app.data.LiveLyricStateStore
import com.lyricnotify.app.data.LocaleHelper
import com.lyricnotify.app.data.LyricPreferences
import com.lyricnotify.app.data.TapAction
import com.lyricnotify.app.data.WidgetIdleMode
import com.lyricnotify.app.lyrics.LiveLyricState
import com.lyricnotify.app.lyrics.LrcLibRepository
import com.lyricnotify.app.lyrics.LyricsLoadState
import com.lyricnotify.app.notification.LyricNotificationManager
import com.lyricnotify.app.service.LyricNotificationListenerService
import com.lyricnotify.app.widget.LyricWidgetUpdater
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by LyricPreferences.settings.collectAsState()
    val liveState by LiveLyricStateStore.state.collectAsState()
    val loc = remember(context, settings.language) {
        LocaleHelper.localizedContext(context, settings.language)
    }

    var hasListenerAccess by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var hasPostPermission by remember { mutableStateOf(hasPostNotificationPermission(context)) }
    var hasActiveWidget by remember { mutableStateOf(LyricWidgetUpdater.hasActiveWidgets(context)) }

    val postPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPostPermission = granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasListenerAccess = isNotificationListenerEnabled(context)
                hasPostPermission = hasPostNotificationPermission(context)
                hasActiveWidget = LyricWidgetUpdater.hasActiveWidgets(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(loc.getString(R.string.app_name), fontWeight = FontWeight.Bold)
                        Text(
                            text = loc.getString(R.string.app_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    Switch(
                        checked = settings.enabled,
                        onCheckedChange = { LyricPreferences.setEnabled(context, it) },
                        modifier = Modifier.padding(end = 12.dp),
                    )
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PermissionsCard(
                loc = loc,
                hasListenerAccess = hasListenerAccess,
                hasPostPermission = hasPostPermission,
                onOpenListenerSettings = {
                    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    context.startActivity(intent)
                },
                onRequestPostPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        postPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        context.startActivity(intent)
                    }
                },
            )

            LivePreviewCard(
                loc = loc,
                liveState = liveState,
                enabled = settings.enabled,
            )

            WidgetCard(
                loc = loc,
                hasActiveWidget = hasActiveWidget,
                idleMode = settings.widgetIdleMode,
                customIdleText = settings.customIdleText,
                onPinWidget = {
                    val requested = LyricWidgetUpdater.requestPinWidget(context)
                    scope.launch {
                        val msg = if (requested) {
                            loc.getString(R.string.widget_pin_requested)
                        } else {
                            loc.getString(R.string.widget_pin_manual_hint)
                        }
                        snackbarHostState.showSnackbar(msg)
                    }
                },
                onIdleModeChange = { mode ->
                    LyricPreferences.setWidgetIdleMode(context, mode)
                    LyricWidgetUpdater.updateAll(
                        context = context,
                        state = LiveLyricStateStore.state.value,
                        settings = LyricPreferences.settings.value,
                        force = true,
                    )
                },
                onCustomIdleTextChange = { text ->
                    LyricPreferences.setCustomIdleText(context, text)
                    LyricWidgetUpdater.updateAll(
                        context = context,
                        state = LiveLyricStateStore.state.value,
                        settings = LyricPreferences.settings.value,
                        force = true,
                    )
                },
                onShuffleQuote = {
                    val shuffled = LyricWidgetUpdater.shuffleQuoteAndRefresh(context)
                    scope.launch {
                        val msg = if (shuffled) {
                            loc.getString(R.string.widget_shuffle_success)
                        } else {
                            loc.getString(R.string.widget_shuffle_empty)
                        }
                        snackbarHostState.showSnackbar(msg)
                    }
                },
            )

            SettingsCard(
                loc = loc,
                showNotification = settings.showNotification,
                showOnLockScreen = settings.showOnLockScreen,
                onlySpotify = settings.onlySpotify,
                pauseOnScreenOff = settings.pauseOnScreenOff,
                showNextLine = settings.showNextLine,
                offsetMs = settings.offsetMs,
                tapAction = settings.tapAction,
                watchMode = settings.watchMode,
                language = settings.language,
                onShowNotificationChange = { LyricPreferences.setShowNotification(context, it) },
                onShowOnLockScreenChange = { LyricPreferences.setShowOnLockScreen(context, it) },
                onOnlySpotifyChange = { LyricPreferences.setOnlySpotify(context, it) },
                onPauseOnScreenOffChange = { LyricPreferences.setPauseOnScreenOff(context, it) },
                onShowNextLineChange = { LyricPreferences.setShowNextLine(context, it) },
                onOffsetDelta = { LyricPreferences.adjustOffsetMs(context, it) },
                onOffsetReset = { LyricPreferences.resetOffsetMs(context) },
                onTapActionChange = { action ->
                    LyricPreferences.setTapAction(context, action)
                    LyricWidgetUpdater.updateAll(
                        context = context,
                        state = LiveLyricStateStore.state.value,
                        settings = LyricPreferences.settings.value,
                        force = true,
                    )
                },
                onWatchModeChange = { LyricPreferences.setWatchMode(context, it) },
                onLanguageChange = { newLang ->
                    LyricPreferences.setLanguage(context, newLang)
                    LyricNotificationManager(context).ensureChannel()
                    LyricWidgetUpdater.updateAll(
                        context = context,
                        state = LiveLyricStateStore.state.value,
                        settings = LyricPreferences.settings.value,
                        force = true,
                    )
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        if (!hasPostPermission) {
                            scope.launch {
                                snackbarHostState.showSnackbar(loc.getString(R.string.snackbar_allow_notifications_first))
                            }
                        } else {
                            LyricNotificationManager(context).showSampleNotification()
                            scope.launch {
                                snackbarHostState.showSnackbar(loc.getString(R.string.snackbar_sample_sent))
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(loc.getString(R.string.action_test_notification))
                }

                OutlinedButton(
                    onClick = {
                        LrcLibRepository(context).clearCache()
                        LyricPreferences.saveCurrentQuote(context, null)
                        LyricWidgetUpdater.updateAll(
                            context = context,
                            state = LiveLyricStateStore.state.value,
                            settings = LyricPreferences.settings.value,
                            force = true,
                        )
                        scope.launch {
                            snackbarHostState.showSnackbar(loc.getString(R.string.snackbar_cache_cleared))
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(loc.getString(R.string.action_clear_cache))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PermissionsCard(
    loc: Context,
    hasListenerAccess: Boolean,
    hasPostPermission: Boolean,
    onOpenListenerSettings: () -> Unit,
    onRequestPostPermission: () -> Unit,
) {
    val allGranted = hasListenerAccess && hasPostPermission
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (allGranted) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = loc.getString(
                    if (allGranted) R.string.permissions_ready_title else R.string.permissions_needed_title,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            if (allGranted) {
                Text(
                    text = loc.getString(R.string.permissions_ready_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                if (!hasListenerAccess) {
                    Text(
                        text = loc.getString(R.string.permission_listener_step),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onOpenListenerSettings) {
                        Text(loc.getString(R.string.permission_listener_button))
                    }
                }
                if (!hasPostPermission) {
                    Text(
                        text = loc.getString(R.string.permission_post_step),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onRequestPostPermission) {
                        Text(loc.getString(R.string.permission_post_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun LivePreviewCard(
    loc: Context,
    liveState: LiveLyricState,
    enabled: Boolean,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val statusLabel = when {
                !enabled -> loc.getString(R.string.status_disabled)
                !liveState.listenerConnected -> loc.getString(R.string.status_waiting_service)
                liveState.track == null -> loc.getString(R.string.status_no_track)
                liveState.loadState == LyricsLoadState.LOADING -> loc.getString(R.string.status_loading)
                liveState.loadState == LyricsLoadState.SYNCED && liveState.isPlaying -> loc.getString(R.string.status_syncing)
                liveState.loadState == LyricsLoadState.SYNCED -> loc.getString(R.string.status_paused)
                liveState.loadState == LyricsLoadState.INSTRUMENTAL -> loc.getString(R.string.status_instrumental)
                liveState.loadState == LyricsLoadState.PLAIN_ONLY -> loc.getString(R.string.status_plain_only)
                liveState.loadState == LyricsLoadState.NOT_FOUND -> loc.getString(R.string.status_not_found)
                liveState.loadState == LyricsLoadState.ERROR -> loc.getString(R.string.status_error)
                else -> loc.getString(R.string.status_ready)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = loc.getString(R.string.now_playing_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            val track = liveState.track
            if (track != null) {
                Text(
                    text = if (track.artist.isNotBlank()) "${track.title} — ${track.artist}" else track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                val primaryLine = when (liveState.loadState) {
                    LyricsLoadState.SYNCED -> liveState.currentLine.ifBlank { track.title }
                    LyricsLoadState.LOADING -> loc.getString(R.string.lyrics_loading_line)
                    LyricsLoadState.PLAIN_ONLY -> loc.getString(R.string.lyrics_plain_only_line)
                    LyricsLoadState.INSTRUMENTAL -> loc.getString(R.string.lyrics_instrumental_line)
                    LyricsLoadState.NOT_FOUND -> loc.getString(R.string.lyrics_not_found_line)
                    LyricsLoadState.ERROR -> loc.getString(R.string.lyrics_error_line)
                    LyricsLoadState.IDLE -> track.title
                }
                val secondaryLine = when (liveState.loadState) {
                    LyricsLoadState.SYNCED -> liveState.nextLine
                    LyricsLoadState.ERROR -> liveState.errorMessage.orEmpty()
                    else -> ""
                }
                Text(
                    text = primaryLine,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (secondaryLine.isNotBlank()) {
                    Text(
                        text = secondaryLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = loc.getString(R.string.now_playing_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WidgetCard(
    loc: Context,
    hasActiveWidget: Boolean,
    idleMode: WidgetIdleMode,
    customIdleText: String,
    onPinWidget: () -> Unit,
    onIdleModeChange: (WidgetIdleMode) -> Unit,
    onCustomIdleTextChange: (String) -> Unit,
    onShuffleQuote: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = loc.getString(R.string.widget_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = loc.getString(
                        if (hasActiveWidget) R.string.widget_status_active else R.string.widget_status_available,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = loc.getString(R.string.widget_description_card),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                onClick = onPinWidget,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    loc.getString(
                        if (hasActiveWidget) R.string.widget_add_another_button else R.string.widget_add_button,
                    ),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            Text(
                text = loc.getString(R.string.widget_idle_section_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )

            OptionRadioRow(
                title = loc.getString(R.string.widget_idle_random_title),
                subtitle = loc.getString(R.string.widget_idle_random_subtitle),
                selected = idleMode == WidgetIdleMode.RANDOM_QUOTE,
                onClick = { onIdleModeChange(WidgetIdleMode.RANDOM_QUOTE) },
            )

            if (idleMode == WidgetIdleMode.RANDOM_QUOTE) {
                OutlinedButton(
                    onClick = onShuffleQuote,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(loc.getString(R.string.widget_shuffle_button))
                }
            }

            OptionRadioRow(
                title = loc.getString(R.string.widget_idle_last_title),
                subtitle = loc.getString(R.string.widget_idle_last_subtitle),
                selected = idleMode == WidgetIdleMode.LAST_TRACK,
                onClick = { onIdleModeChange(WidgetIdleMode.LAST_TRACK) },
            )

            OptionRadioRow(
                title = loc.getString(R.string.widget_idle_custom_title),
                subtitle = loc.getString(R.string.widget_idle_custom_subtitle),
                selected = idleMode == WidgetIdleMode.CUSTOM_TEXT,
                onClick = { onIdleModeChange(WidgetIdleMode.CUSTOM_TEXT) },
            )

            if (idleMode == WidgetIdleMode.CUSTOM_TEXT) {
                OutlinedTextField(
                    value = customIdleText,
                    onValueChange = onCustomIdleTextChange,
                    label = { Text(loc.getString(R.string.widget_custom_label)) },
                    placeholder = { Text(loc.getString(R.string.widget_custom_placeholder)) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun OptionRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
        )
        Column(modifier = Modifier.padding(start = 6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCard(
    loc: Context,
    showNotification: Boolean,
    showOnLockScreen: Boolean,
    onlySpotify: Boolean,
    pauseOnScreenOff: Boolean,
    showNextLine: Boolean,
    offsetMs: Long,
    tapAction: TapAction,
    watchMode: Boolean,
    language: AppLanguage,
    onShowNotificationChange: (Boolean) -> Unit,
    onShowOnLockScreenChange: (Boolean) -> Unit,
    onOnlySpotifyChange: (Boolean) -> Unit,
    onPauseOnScreenOffChange: (Boolean) -> Unit,
    onShowNextLineChange: (Boolean) -> Unit,
    onOffsetDelta: (Long) -> Unit,
    onOffsetReset: () -> Unit,
    onTapActionChange: (TapAction) -> Unit,
    onWatchModeChange: (Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = loc.getString(R.string.settings_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            SettingSwitchRow(
                title = loc.getString(R.string.setting_show_notification_title),
                subtitle = loc.getString(R.string.setting_show_notification_subtitle),
                checked = showNotification,
                onCheckedChange = onShowNotificationChange,
            )

            HorizontalDivider()

            SettingSwitchRow(
                title = loc.getString(R.string.setting_lockscreen_title),
                subtitle = loc.getString(R.string.setting_lockscreen_subtitle),
                checked = showOnLockScreen,
                enabled = showNotification,
                onCheckedChange = onShowOnLockScreenChange,
            )

            HorizontalDivider()

            SettingSwitchRow(
                title = loc.getString(R.string.setting_only_spotify_title),
                subtitle = loc.getString(R.string.setting_only_spotify_subtitle),
                checked = onlySpotify,
                onCheckedChange = onOnlySpotifyChange,
            )

            HorizontalDivider()

            SettingSwitchRow(
                title = loc.getString(R.string.setting_battery_title),
                subtitle = loc.getString(R.string.setting_battery_subtitle),
                checked = pauseOnScreenOff,
                onCheckedChange = onPauseOnScreenOffChange,
            )

            HorizontalDivider()

            SettingSwitchRow(
                title = loc.getString(R.string.setting_next_line_title),
                subtitle = loc.getString(R.string.setting_next_line_subtitle),
                checked = showNextLine,
                onCheckedChange = onShowNextLineChange,
            )

            HorizontalDivider()

            SettingSwitchRow(
                title = loc.getString(R.string.setting_watch_mode_title),
                subtitle = loc.getString(R.string.setting_watch_mode_subtitle),
                checked = watchMode,
                onCheckedChange = onWatchModeChange,
            )

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = loc.getString(R.string.setting_tap_action_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                OptionRadioRow(
                    title = loc.getString(R.string.tap_action_genius_title),
                    subtitle = loc.getString(R.string.tap_action_genius_subtitle),
                    selected = tapAction == TapAction.OPEN_GENIUS,
                    onClick = { onTapActionChange(TapAction.OPEN_GENIUS) },
                )
                OptionRadioRow(
                    title = loc.getString(R.string.tap_action_app_title),
                    subtitle = loc.getString(R.string.tap_action_app_subtitle),
                    selected = tapAction == TapAction.OPEN_APP,
                    onClick = { onTapActionChange(TapAction.OPEN_APP) },
                )
                OptionRadioRow(
                    title = loc.getString(R.string.tap_action_spotify_title),
                    subtitle = loc.getString(R.string.tap_action_spotify_subtitle),
                    selected = tapAction == TapAction.OPEN_SPOTIFY,
                    onClick = { onTapActionChange(TapAction.OPEN_SPOTIFY) },
                )
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = loc.getString(R.string.setting_language_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = language == AppLanguage.SYSTEM,
                        onClick = { onLanguageChange(AppLanguage.SYSTEM) },
                        label = { Text(loc.getString(R.string.language_system)) },
                    )
                    FilterChip(
                        selected = language == AppLanguage.PT,
                        onClick = { onLanguageChange(AppLanguage.PT) },
                        label = { Text(loc.getString(R.string.language_portuguese)) },
                    )
                    FilterChip(
                        selected = language == AppLanguage.EN,
                        onClick = { onLanguageChange(AppLanguage.EN) },
                        label = { Text(loc.getString(R.string.language_english)) },
                    )
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val formattedOffset = if (offsetMs > 0) "+$offsetMs" else "$offsetMs"
                Text(
                    text = loc.getString(R.string.setting_offset_title, formattedOffset),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = loc.getString(R.string.setting_offset_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onOffsetDelta(-250L) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("-250ms")
                    }
                    OutlinedButton(
                        onClick = onOffsetReset,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("0ms")
                    }
                    OutlinedButton(
                        onClick = { onOffsetDelta(250L) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("+250ms")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                },
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}

private fun isNotificationListenerEnabled(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        ?: return false
    val expected = ComponentName(context, LyricNotificationListenerService::class.java).flattenToString()
    val shortExpected = ComponentName(context, LyricNotificationListenerService::class.java).flattenToShortString()
    return flat.split(':').any { it.equals(expected, ignoreCase = true) || it.equals(shortExpected, ignoreCase = true) }
}

private fun hasPostNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false
    }
    return NotificationManagerCompat.from(context).areNotificationsEnabled()
}
