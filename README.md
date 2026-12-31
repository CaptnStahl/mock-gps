# Route Sim (Android)

Modern Android app (Kotlin + Jetpack Compose, Material 3) that simulates a GPS location or drives
**real street routes** between two points — completely free, no API keys or paid services.

## Features

- **Free vector map** via [MapLibre Native Android](https://maplibre.org/) and
  [OpenFreeMap](https://openfreemap.org/) styles (`dark`, `liberty`), with a loading screen until ready,
  proportional stable markers, smooth zoom and a **My real location** crosshair button
- **Tap a marker or map point** to copy coordinates to the clipboard with short haptic feedback
- **Two modes** with first-open/switch info popups ("Verstanden" + "Nicht mehr anzeigen",
  saved per mode and resettable in settings):
  - **Single point** — one stable mock location
  - **Route A → B** — real road routing via the free [OSRM](https://project-osrm.org/) demo API,
    automatic direct-line fallback if OSRM is unreachable
- **Search, favorites & recents**
  - Compact top search bar using [Nominatim](https://nominatim.openstreetmap.org/) with a descriptive
    `User-Agent` and debounced requests
  - Named favorites and automatic history of recent points/routes
- **Live drive controls**
  - Quick speed chips **Gehen 5**, **Rad 18**, **Auto 50** plus a 5–120 km/h slider — changeable
    live while driving
  - **Pause / Resume / Stop**, optional **Repeat** or **Round trip**
  - Compact progress (percent, remaining distance, rough ETA)
  - Pause/Resume/Stop actions directly in the foreground notification
- **Draggable bottom sheet** — drag down to expose nearly the full-screen map, pull back up for controls
- **Guards & helpful errors** — checks location permission and mock-location app selection on
  start/activation, with direct buttons to system settings; clear messages for routing/search failures
- **Reliable background operation**
  - Foreground service with `foregroundServiceType="location"` and permanent localized notification
  - Partial `PowerManager.WakeLock` while the simulation runs (released on stop/pause)
  - Optional "ignore battery optimizations" request in settings
- **German & English** — all texts in `res/values/strings.xml` and `res/values-de/strings.xml`,
  system language by default with a quick DE/EN switch; notifications follow the selected language
- **Dark cockpit design** (Material 3) with thumb-friendly large targets and custom "Route Sim" icon

## Permissions used

| Permission | Purpose |
|---|---|
| `ACCESS_MOCK_LOCATION` (`tools:ignore="MockLocation"`) | allows the app to appear under *Developer options → Select mock location app* |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | required for mock location providers and "My real location" |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_LOCATION` | keep the simulation alive |
| `POST_NOTIFICATIONS` | ongoing notification (Android 13+) |
| `INTERNET` / `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE` | vector styles, tiles, OSRM routing, Nominatim search |
| `VIBRATE` | short haptic feedback on coordinate copy |
| `WAKE_LOCK` | keep the CPU running while the display is off |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | opt-in battery exemption |

## Setup on the device

1. Install the APK (locally or from the GitHub Actions artifact `app-debug`).
2. Enable **Developer options**.
3. **Developer options → Select mock location app → Route Sim**.
4. Open the app, grant location/notification permissions and dismiss the mode info popup.
5. Search for a place or tap the map to set **A** (and **B** in Route mode), choose a speed, press **Start**.
6. Use **Pause / Resume / Stop** in the app or the notification to control the simulation.

> Without selecting the app as the mock location app, Android rejects the test provider
> (`SecurityException`). The app detects this and shows a hint with a direct settings button.

## Build

```bash
./gradlew assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## CI

`.github/workflows/build.yml` builds the debug APK on every push/PR with JDK 17 + Android SDK
and uploads it as the artifact **`app-debug`**.

## Tech stack

- Kotlin 2.0, Jetpack Compose (Material 3), Compose BOM 2024.12
- `org.maplibre.gl:android-sdk` 11.13.5 (no API key) + OpenFreeMap vector styles
- OSRM public routing API and OpenStreetMap Nominatim (no API keys, descriptive `User-Agent`)
- Foreground service + coroutines, no third-party networking stack

## Map fallback

MapLibre 11.13.5 is compatible with `compileSdk 35`, `minSdk 26`, AGP 8.7.3 and Kotlin 2.0.21,
and requires no API key. If the MapLibre dependency or native `.so` cannot be used in a custom
build environment, a clean raster fallback is available without changing the app logic:

1. In `gradle/libs.versions.toml`, replace `maplibre-android` with
   `osmdroid-android = { group = "org.osmdroid", name = "osmdroid-android", version = "6.1.20" }`
   and update `app/build.gradle.kts` accordingly.
2. In `ui/CockpitScreen.kt`, replace `RouteMap(...)` with an osmdroid `MapView` composable that
   calls `Configuration.getInstance().load(context, prefs)` **before** constructing `MapView`,
   sets `userAgentValue`, `tileDownloadThreads = 2.toShort()` and `tileFileSystemCacheMaxBytes`
   **after** `load`, and uses the free OSM Humanitarian HOT tile source
   (`https://a.tile.openstreetmap.fr/hot/`). The previous implementation is available in git history
   (`app/src/main/java/com/example/mockgps/ui/OsmMap.kt` at commit `0963beb`).
3. Keep `bottomInsetPx` on the map so markers stay visible above the bottom sheet.

At runtime, if a vector style fails to load, `RouteMap` shows a localized error overlay with a
**Retry** button that recreates the map view (and a style switch between Dark and Liberty is
available in settings).
