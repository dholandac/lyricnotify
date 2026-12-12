# LyricNotify

App Android leve (Kotlin + Jetpack Compose) que exibe a letra sincronizada da música que está tocando no Spotify diretamente na notificação do dispositivo, atualizando automaticamente a cada verso.

## Como funciona

- **Detecção de mídia sem API do Spotify e sem root:** usa `NotificationListenerService` + `MediaSessionManager` para ler metadados (título, artista, álbum, duração) e posição de reprodução da sessão ativa.
- **Letras sincronizadas (`.lrc`):** busca letras gratuitamente na API aberta [LRCLIB](https://lrclib.net) com cache local em disco.
- **Baixo consumo de bateria:**
  - Agenda cada atualização exatamente para o timestamp do próximo verso (sem loop constante).
  - Pausa o agendador automaticamente quando a tela desliga (`ACTION_SCREEN_OFF`) e ressincroniza imediatamente ao acender (`ACTION_SCREEN_ON`).
  - Notificação silenciosa (`IMPORTANCE_LOW`, sem som/vibração) com proteção contra excesso de atualizações.

## Recursos

- **Widget redimensionável para a tela inicial** (com suporte a cores dinâmicas Material You no Android 12+ e botão para adicionar direto pelo app).
- Opção **Mostrar na notificação** independente (use notificação, widget ou ambos juntos).
- Filtro opcional **Apenas Spotify** (desative para funcionar também com YouTube Music, Deezer etc.).
- Exibição do verso atual + próximo verso na notificação (inclusive na tela de bloqueio).
- Ajuste de sincronia (`offset`) em passos de `±250 ms` (útil para fones Bluetooth).
- Botão **Pausar letras** direto na notificação.
- Prévia ao vivo dentro do app e botão para testar a notificação.

## Como compilar

Requisitos: JDK 17+ e Android SDK (API 36).

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

O APK de debug é gerado em `app/build/outputs/apk/debug/app-debug.apk`.
