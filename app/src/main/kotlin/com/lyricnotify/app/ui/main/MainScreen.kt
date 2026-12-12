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
import com.lyricnotify.app.data.LiveLyricStateStore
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
                        Text("LyricNotify", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Letras sincronizadas na notificação",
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
                liveState = liveState,
                enabled = settings.enabled,
            )

            WidgetCard(
                hasActiveWidget = hasActiveWidget,
                idleMode = settings.widgetIdleMode,
                customIdleText = settings.customIdleText,
                onPinWidget = {
                    val requested = LyricWidgetUpdater.requestPinWidget(context)
                    scope.launch {
                        if (requested) {
                            snackbarHostState.showSnackbar("Confirme na tela inicial para adicionar o widget.")
                        } else {
                            snackbarHostState.showSnackbar("Adicione pelo menu de widgets da sua tela inicial.")
                        }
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
                        if (shuffled) {
                            snackbarHostState.showSnackbar("Novo verso sorteado no widget!")
                        } else {
                            snackbarHostState.showSnackbar("Ouça ao menos uma música com letra para sortear versos.")
                        }
                    }
                },
            )

            SettingsCard(
                showNotification = settings.showNotification,
                onlySpotify = settings.onlySpotify,
                pauseOnScreenOff = settings.pauseOnScreenOff,
                showNextLine = settings.showNextLine,
                offsetMs = settings.offsetMs,
                tapAction = settings.tapAction,
                onShowNotificationChange = { LyricPreferences.setShowNotification(context, it) },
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
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        if (!hasPostPermission) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Permita notificações antes de testar.")
                            }
                        } else {
                            LyricNotificationManager(context).showSampleNotification()
                            scope.launch {
                                snackbarHostState.showSnackbar("Notificação de exemplo enviada!")
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Testar notificação")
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
                            snackbarHostState.showSnackbar("Cache de letras limpo.")
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Limpar cache")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PermissionsCard(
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
                text = if (allGranted) "Permissões prontas" else "Permissões necessárias",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            if (allGranted) {
                Text(
                    text = "O LyricNotify já pode detectar músicas do Spotify e atualizar a notificação automaticamente.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                if (!hasListenerAccess) {
                    Text(
                        text = "1. Ative o Acesso a notificações para detectar a música e o tempo atual no Spotify.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onOpenListenerSettings) {
                        Text("Abrir acesso a notificações")
                    }
                }
                if (!hasPostPermission) {
                    Text(
                        text = "2. Permita que o LyricNotify exiba a notificação com o verso atual.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onRequestPostPermission) {
                        Text("Permitir notificações")
                    }
                }
            }
        }
    }
}

@Composable
private fun LivePreviewCard(
    liveState: LiveLyricState,
    enabled: Boolean,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val statusLabel = when {
                !enabled -> "Desativado"
                !liveState.listenerConnected -> "Aguardando serviço conectar..."
                liveState.track == null -> "Nenhuma música detectada"
                liveState.loadState == LyricsLoadState.LOADING -> "Buscando letra no LRCLIB..."
                liveState.loadState == LyricsLoadState.SYNCED && liveState.isPlaying -> "Sincronizando ao vivo"
                liveState.loadState == LyricsLoadState.SYNCED -> "Pausado"
                liveState.loadState == LyricsLoadState.INSTRUMENTAL -> "Instrumental"
                liveState.loadState == LyricsLoadState.PLAIN_ONLY -> "Somente letra sem tempo"
                liveState.loadState == LyricsLoadState.NOT_FOUND -> "Letra não encontrada"
                liveState.loadState == LyricsLoadState.ERROR -> "Erro ao buscar letra"
                else -> "Pronto"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Tocando agora",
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
                Text(
                    text = liveState.currentLine.ifBlank { track.title },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (liveState.nextLine.isNotBlank()) {
                    Text(
                        text = liveState.nextLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = "Dê play em uma música no Spotify para ver a letra sincronizar aqui e na barra de notificações.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WidgetCard(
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
                    text = "Widget na tela inicial",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (hasActiveWidget) "Ativo" else "Disponível",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = "Adicione um widget redimensionável na sua tela principal para acompanhar a letra sincronizada em tempo real.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                onClick = onPinWidget,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (hasActiveWidget) "Adicionar outro widget" else "Adicionar à tela inicial")
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            Text(
                text = "Quando não estiver tocando",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )

            IdleModeOptionRow(
                title = "Verso aleatório",
                subtitle = "Trecho marcante (prioriza refrões) das músicas já ouvidas. Toque no ícone de atualizar no widget para trocar.",
                selected = idleMode == WidgetIdleMode.RANDOM_QUOTE,
                onClick = { onIdleModeChange(WidgetIdleMode.RANDOM_QUOTE) },
            )

            if (idleMode == WidgetIdleMode.RANDOM_QUOTE) {
                OutlinedButton(
                    onClick = onShuffleQuote,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Sortear novo verso agora")
                }
            }

            IdleModeOptionRow(
                title = "Última música tocada",
                subtitle = "Mantém a última faixa e o último trecho exibidos.",
                selected = idleMode == WidgetIdleMode.LAST_TRACK,
                onClick = { onIdleModeChange(WidgetIdleMode.LAST_TRACK) },
            )

            IdleModeOptionRow(
                title = "Frase personalizada",
                subtitle = "Exibe o texto que você escolher (quebra de linha vira subtítulo).",
                selected = idleMode == WidgetIdleMode.CUSTOM_TEXT,
                onClick = { onIdleModeChange(WidgetIdleMode.CUSTOM_TEXT) },
            )

            if (idleMode == WidgetIdleMode.CUSTOM_TEXT) {
                OutlinedTextField(
                    value = customIdleText,
                    onValueChange = onCustomIdleTextChange,
                    label = { Text("Sua frase no widget") },
                    placeholder = { Text("Ex.: Pronto para ouvir") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun IdleModeOptionRow(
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
    showNotification: Boolean,
    onlySpotify: Boolean,
    pauseOnScreenOff: Boolean,
    showNextLine: Boolean,
    offsetMs: Long,
    tapAction: TapAction,
    onShowNotificationChange: (Boolean) -> Unit,
    onOnlySpotifyChange: (Boolean) -> Unit,
    onPauseOnScreenOffChange: (Boolean) -> Unit,
    onShowNextLineChange: (Boolean) -> Unit,
    onOffsetDelta: (Long) -> Unit,
    onOffsetReset: () -> Unit,
    onTapActionChange: (TapAction) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Configurações",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            SettingSwitchRow(
                title = "Mostrar na notificação",
                subtitle = "Desative se quiser exibir a letra apenas no widget da tela inicial.",
                checked = showNotification,
                onCheckedChange = onShowNotificationChange,
            )

            HorizontalDivider()

            SettingSwitchRow(
                title = "Apenas Spotify",
                subtitle = "Desative para funcionar também com YouTube Music, Deezer etc.",
                checked = onlySpotify,
                onCheckedChange = onOnlySpotifyChange,
            )

            HorizontalDivider()

            SettingSwitchRow(
                title = "Economizar bateria com tela desligada",
                subtitle = "Pausa as atualizações com a tela apagada e sincroniza na hora ao acender.",
                checked = pauseOnScreenOff,
                onCheckedChange = onPauseOnScreenOffChange,
            )

            HorizontalDivider()

            SettingSwitchRow(
                title = "Mostrar próximo verso",
                subtitle = "Exibe a linha seguinte logo abaixo do verso atual.",
                checked = showNextLine,
                onCheckedChange = onShowNextLineChange,
            )

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Ao tocar na notificação ou widget",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                IdleModeOptionRow(
                    title = "Abrir música no Genius",
                    subtitle = "Abre a página da faixa no Genius (ou a busca se não houver correspondência direta).",
                    selected = tapAction == TapAction.OPEN_GENIUS,
                    onClick = { onTapActionChange(TapAction.OPEN_GENIUS) },
                )
                IdleModeOptionRow(
                    title = "Abrir LyricNotify",
                    subtitle = "Abre esta tela de prévia e configurações.",
                    selected = tapAction == TapAction.OPEN_APP,
                    onClick = { onTapActionChange(TapAction.OPEN_APP) },
                )
                IdleModeOptionRow(
                    title = "Abrir Spotify",
                    subtitle = "Abre o Spotify diretamente.",
                    selected = tapAction == TapAction.OPEN_SPOTIFY,
                    onClick = { onTapActionChange(TapAction.OPEN_SPOTIFY) },
                )
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val sign = if (offsetMs > 0) "+" else ""
                Text(
                    text = "Ajuste de sincronia: $sign$offsetMs ms",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "Use valores positivos se a letra estiver atrasada (comum em fones Bluetooth).",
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
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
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
