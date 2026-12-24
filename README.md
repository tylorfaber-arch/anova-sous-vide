# Sous Vide (Anova remote)

## [⬇ Download the latest version](https://github.com/tylorfaber-arch/anova-sous-vide/releases/latest)

A small Android app for controlling an Anova Wi-Fi sous vide cooker through Anova's official
Developer API, without the app subscription.

- Live water temperature, target and status (heating, cooking with countdown, done)
- One-tap presets plus custom temperature and time
- Start and stop, °F/°C switch
- Background notifications while cooking: water ready, cook time up, low water
- Recipe library (28 original recipes) with one-tap "Cook this"
- My presets: save any cook and reuse it
- Cook history with star ratings, notes and "Cook again"
- Ask AI: a Gemini-powered sous vide assistant that can identify food from a photo and start the suggested cook

## Setup

1. Install the APK from the Releases page (allow installs from your browser when asked).
2. In the **Anova Oven** app: More → Developer → Personal Access Tokens → create one and copy it.
3. Open Sous Vide, paste the token, tap Connect.

The token is stored only on the phone and is sent only to `devices.anovaculinary.io`.

### AI assistant (optional)

Get a free API key at https://aistudio.google.com/apikey and paste it in Settings. The key is stored only
on the phone and sent only to Google's Gemini API.

## Making changes

Bump `versionCode` and `versionName` in `app/build.gradle.kts` and push to `main`. GitHub Actions builds the
APK and publishes a release, and the app offers the update next time it opens. See `CLAUDE.md` for details.

## Build locally

Needs JDK 17 and the Android SDK (platform 35).

    ./gradlew assembleDebug

The APK lands in `app/build/outputs/apk/debug/`.
