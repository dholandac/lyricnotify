# LyricNotify

Lightweight open-source Android app (Kotlin + Jetpack Compose) that displays real-time synchronized lyrics for Spotify (and other media players) in your notification shade, on a resizable home screen widget, and optionally on smartwatches.

---

## Features / Recursos

- **Live synced notifications (no Spotify API, no root):** reads active playback via `NotificationListenerService` + `MediaSessionManager` and fetches `.lrc` synced lyrics from the open [LRCLIB](https://lrclib.net) API with local disk caching, including an optional silent **Show on lock screen** switch (enabled by default).
- **Resizable Material You home screen widget:** compact 4×1 default with 3 selectable idle modes when nothing is playing:
  - **Random lyric quote** (prioritizes choruses from cached songs, with one-tap refresh)
  - **Last played song**
  - **Custom phrase**
- **Configurable tap action:** choose what happens when tapping the notification or widget — **Open song on Genius** (resolves the direct song page on demand with search fallback), **Open LyricNotify**, or **Open Spotify**.
- **Battery friendly:** schedules updates strictly for the next lyric timestamp, pauses automatically when the screen turns off (`ACTION_SCREEN_OFF`), and stays completely idle when no music is playing.
- **Watch mode (experimental, off by default):** mirrors the current lyric into a companion `MediaSession` so smartwatches (such as Redmi Watch / Mi Fitness) display the active line on the watch's native Music screen.
- **Bilingual UI:** Português (Brasil) & English, selectable directly inside the app (or following system language).

## Installation

1. Download the latest `LyricNotify-v*.apk` from [Releases](https://github.com/dholandac/lyricnotify/releases) and install it on Android 8.0+ (API 26+).
2. Open **LyricNotify** and grant **Notification Access** and **Post Notifications**.
   - *Android 13+ note:* if you install the APK outside ADB/Play Store and Android blocks Notification Access as a *"Restricted setting"*, open **Settings → Apps → LyricNotify → ⋮ menu → Allow restricted settings**, then enable Notification Access.

## Build from source

Requirements: JDK 17+ and Android SDK (API 36).

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

The minified release APK is generated at `app/build/outputs/apk/release/app-release.apk`.
