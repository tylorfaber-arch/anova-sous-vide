# Sous Vide (Anova remote)

A small Android app for controlling an Anova Wi-Fi sous vide cooker through Anova's official
Developer API, without the app subscription.

- Live water temperature, target and status (heating, cooking with countdown, done)
- One-tap presets plus custom temperature and time
- Start and stop, °F/°C switch
- Background notifications while cooking: water ready, cook time up, low water

## Setup

1. Install the APK from the Releases page (allow installs from your browser when asked).
2. In the **Anova Oven** app: More → Developer → Personal Access Tokens → create one and copy it.
3. Open Sous Vide, paste the token, tap Connect.

The token is stored only on the phone and is sent only to `devices.anovaculinary.io`.

## Build

Needs JDK 17 and the Android SDK (platform 35).

    ./gradlew assembleDebug

The APK lands in `app/build/outputs/apk/debug/`.
