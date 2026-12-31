# Mock GPS (Android)

Minimal but modern Android app (Kotlin + Jetpack Compose, Material 3) that simulates a GPS location
and drives **real street routes** between two points — completely free, no paid API keys required.

## Features

- **Interactive OpenStreetMap** (osmdroid) as a full-screen cockpit background
- **Point A / Point B** set by tapping the map (with an A/B mode switch) or by manual coordinate input
- **Real road routing** via the free [OSRM](https://project-osrm.org/) demo API
  (`router.project-osrm.org`), drawn as a polyline; automatic fallback to a direct line
- **Speed slider** (5–120 km/h) with a readable km/h display
- **Realistic route playback** in `MockLocationService`: interpolation between route points,
  correct bearing and speed in every simulated `Location`
- **Fixed location mode** when only point A is set
- **Reliable background operation**
  - Foreground service with `foregroundServiceType="location"` and a permanent notification
    (status + progress + Stop action)
  - Partial `PowerManager.WakeLock` while the simulation runs (released on stop)
  - Optional "ignore battery optimizations" request in the UI
- **German & English** — texts live in `res/values/strings.xml` and `res/values-de/strings.xml`,
  the app follows the system language by default and offers a quick DE/EN switch in the UI
- **Dark cockpit design** (Material 3) with floating rounded status bar and bottom panel

## Permissions used

| Permission | Purpose |
|---|---|
| `ACCESS_MOCK_LOCATION` | allows the app to appear under *Developer options → Select mock location app* |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | required for mock location providers |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_LOCATION` | keep the simulation alive |
| `POST_NOTIFICATIONS` | ongoing notification (Android 13+) |
| `INTERNET` / `ACCESS_NETWORK_STATE` | map tiles and OSRM routing |
| `WAKE_LOCK` | keep the CPU running while the display is off |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | opt-in battery exemption |

## Setup on the device

1. Install the APK (locally or from the GitHub Actions artifact `app-debug`).
2. Enable **Developer options**.
3. **Developer options → Select mock location app → Mock GPS**.
4. Open the app, grant location/notification permissions.
5. Tap the map to set **A** (and optionally **B**), pick a speed, press **Start**.
6. Press **Stop** (button or notification action) to end the simulation.

> Without selecting the app as the mock location app, Android rejects the test provider
> (`SecurityException`). The app detects this and shows a hint.

## Build

```bash
./gradlew assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## CI

`.github/workflows/build.yml` builds the debug APK on every push/PR and uploads it as the
artifact **`app-debug`**.

## Tech stack

- Kotlin 2.0, Jetpack Compose (Material 3), Compose BOM 2024.12
- [osmdroid 6.1.20](https://github.com/osmdroid/osmdroid) for OpenStreetMap
- OSRM public routing API (no API key)
- Foreground service + coroutines, no third-party networking stack
