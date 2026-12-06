# Sous Vide (Anova remote)

Android app (Kotlin + Jetpack Compose) that controls an Anova Precision Cooker Mini through Anova's
official Developer API, so no Anova subscription is needed.

## Layout

- `app/src/main/java/dev/anovaremote/`
  - `Anova.kt`: WebSocket to `wss://devices.anovaculinary.io`, cooker state parsing, start/stop commands
  - `CookService.kt`: foreground service during cooks (live notification, alerts, history logging)
  - `MainActivity.kt`: app shell, tabs, start-cook dialog
  - `Screens.kt`: Cook, Recipes, History, Ask AI tabs and Settings
  - `Recipes.kt`: built-in recipe library (original recipes, not copied from Anova)
  - `Gemini.kt`: Ask AI tab, Gemini API via the user's free AI Studio key
  - `Store.kt`: saved presets, cook history, settings (SharedPreferences JSON)
  - `Updater.kt`, `UpdatePrompt.kt`: checks GitHub releases on launch and installs updates
- No secrets live in the repo. The Anova token and Gemini key are entered in the app and stay on the phone.

## Shipping a change

1. Make the change.
2. In `app/build.gradle.kts`, bump `versionCode` by 1 and `versionName` (e.g. 1.1.1 → 1.1.2).
3. Commit with a short, user-facing message. It becomes the release notes the app shows.
4. Push to `main`. GitHub Actions (`.github/workflows/release.yml`) builds the APK and publishes release
   `v<versionName>`. The app on the phone offers the update next time it opens.

Pushing without bumping the version only checks that the app builds. It doesn't publish anything.

The APK must be signed with the same key as the installed app or Android refuses the update. CI restores
it from the `DEBUG_KEYSTORE_B64` repo secret; don't change the signing setup.

## Cooker API notes (confirmed on the real device)

- State arrives as `EVENT_APC_STATE`. `state.state.mode` is `idle` or `cook`. Temps are Celsius in
  `nodes.waterTemperatureSensor.current/setpoint.celsius`.
- The timer starts on its own once the water reaches the setpoint: `nodes.timer.mode` goes `idle` → `running`
  with `startedAtTimestamp`, and `initial` is the length in seconds.
- Commands: `CMD_APC_START` (targetTemperature, unit, timer seconds), `CMD_APC_STOP`,
  `CMD_APC_SET_TEMPERATURE_UNIT`. Each gets a `RESPONSE` with the same `requestId`.
