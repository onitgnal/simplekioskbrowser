# Grafana Kiosk 1.x

This project is a legacy-friendly Android kiosk browser intended for very old devices.

## Build

```bash
./gradlew :app:assembleDebug
```

Debug APK output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## What It Does

- Full-screen `WebView` launcher activity
- Small on-screen `SET` and `RLD` controls for touch-only devices
- Persistent settings screen for dashboard URL, auto reload, wake lock, boot launch, and back-button behavior
- Boot receiver that can relaunch the app after startup
- Reload loop for unattended kiosk usage

## SDK Targeting

- `compileSdk 35`
- `targetSdk 35`
- `minSdk 3` (Android 1.5 Cupcake)

There was no official public Android `1.4` release. `minSdk 3` is the closest practical 1.x floor for this toolchain and codebase.

## Important Limitation

This app can host a dashboard URL on an old tablet, but it cannot make the Android 1.x WebView behave like a modern Chromium browser.

Modern Grafana dashboards may still require one of these:

- a simplified dashboard/theme
- a local HTTP reverse proxy
- a server-rendered image/screenshot endpoint
- an older/self-hosted Grafana setup tuned for old browsers
