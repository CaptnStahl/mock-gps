# Mock GPS (Android)

Minimal Android app (Kotlin + Jetpack Compose) that sets a simulated GPS location using `LocationManager` test providers.

## Features
- Latitude/Longitude input fields
- Start/Stop buttons
- Foreground service (`FOREGROUND_SERVICE_LOCATION`) to keep the mock provider active
- Uses `LocationManager.addTestProvider` / `setTestProviderLocation` (GPS provider)
- Declares `ACCESS_MOCK_LOCATION` so the app can be selected in Developer Options as the mock location app

## Requirements
- Android 8.0+ (minSdk 26), built against/targeting Android 14/15-era SDK (API 35)
- Developer Options enabled on the device

## Setup (on device)
1. Install the APK.
2. Enable **Developer options**.
3. Go to **Developer options → Select mock location app** and choose **Mock GPS**.
4. Open the app, grant location/notification permissions, enter coordinates, and tap **Start**.
5. Tap **Stop** (or the notification action) to stop mocking.

## Build locally
```bash
./gradlew assembleDebug
```

The APK will be at:
`app/build/outputs/apk/debug/app-debug.apk`

## GitHub Actions
A workflow is included at `.github/workflows/build.yml` that builds the debug APK on push/PR and uploads it as an artifact named `app-debug`.
