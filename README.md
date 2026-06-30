# Water Reminder (native Android)

A native Android app that reminds you to drink water on a schedule and makes you
**prove it with a photo**. When a reminder fires you have a short window to snap a
photo of your drink; an on-device ML model checks it actually shows a drink. If
you confirm, the timer resets. If you miss the window, it keeps nagging you every
few minutes until you do.

## Features

- **Scheduled reminders** within a daily active window (e.g. 08:00–22:00).
- **Optional randomization** — each reminder is shifted by a random ± window so
  it isn't perfectly predictable.
- **Photo proof** — tap the alert, take a photo of your drink.
- **On-device verification** via Google **ML Kit Image Labeling** — free, offline,
  no API key, no network. Recognizes cups, bottles, glasses, coffee, etc.
- **Escalating re-alerts** — miss the window and it re-alerts every few minutes
  until you photograph a drink.
- **Survives reboots** (re-arms alarms on `BOOT_COMPLETED`).

## Tech stack

- Kotlin + Jetpack Compose (Material 3)
- `AlarmManager` exact alarms for precise reminder timing
- `BroadcastReceiver` watchdog for the response-window / re-alert loop
- CameraX for in-app capture
- ML Kit `image-labeling` (bundled model) for drink detection
- SharedPreferences for settings + runtime state
- **minSdk 33 (Android 13)**, targetSdk 34

## How to build

This project has **no Gradle wrapper jar checked in** and your machine currently
has no JDK / Android SDK installed, so use **Android Studio**:

1. Install **Android Studio** (Hedgehog or newer). It bundles a JDK and can
   install the Android SDK for you.
2. **File → Open** and select this `water` folder.
3. Android Studio reads `gradle/wrapper/gradle-wrapper.properties`, downloads
   Gradle 8.7, and creates `local.properties` pointing at your SDK automatically.
4. Let it sync. Accept any SDK / build-tools install prompts (compileSdk 34).
5. Plug in an Android 13+ phone (USB debugging on) or start an emulator, then
   press **Run ▶**.

> Command-line builds (`./gradlew assembleDebug`) will work *after* the wrapper jar
> exists — Android Studio generates it on first sync, or run `gradle wrapper` if you
> install Gradle separately.

## Permissions the app requests at runtime

- **Notifications** — to show the drink alerts (asked on first launch).
- **Camera** — to photograph your drink (asked when you open the camera).
- **Alarms & reminders / exact alarms** — if disabled, the app shows a card with a
  button that opens the system setting.

## How it works (flow)

1. You set the active window, interval, randomization, and the photo response
   window on the main screen, then **Save & apply**.
2. At each reminder time an alarm fires → a high-priority notification:
   *"Time to drink water"*.
3. Tapping it opens the camera. You snap your drink → ML Kit labels the image →
   if a drink is detected, the drink is logged and the **next reminder is
   scheduled** (timer reset).
4. If you don't confirm within the response window, a watchdog re-fires the alert
   every *Re-alert every* minutes until you do.

## Project layout

```
app/src/main/java/com/nai/water/
  WaterApp.kt                 Application; creates the notification channel
  MainActivity.kt             Compose settings screen
  data/
    Settings.kt               Schedule model
    SettingsRepository.kt     SharedPreferences-backed persistence + runtime state
  reminder/
    ReminderScheduler.kt      Alarm scheduling + next-time math
    ReminderReceiver.kt       Handles reminder + watchdog alarms
    BootReceiver.kt           Re-arms after reboot
    Notifications.kt          Channel + alert builder
  capture/
    CaptureActivity.kt        CameraX capture UI
    DrinkClassifier.kt        ML Kit on-device drink detection
  ui/theme/Theme.kt           Material 3 theme
```

## Tuning the drink detector

ML Kit's generic model is a *plausibility* check, not proof. To make it stricter
or looser, edit `DrinkClassifier.kt`:

- `CONFIDENCE` — minimum label confidence (default `0.55`).
- `DRINK_KEYWORDS` — the label words that count as "a drink".

## Notes / caveats

- `USE_EXACT_ALARM` is declared so exact alarms work without user action. Google
  Play restricts that permission to alarm/clock-style apps — fine for personal use
  / sideloading, but if you publish this you may need to switch to requesting
  `SCHEDULE_EXACT_ALARM` from the user instead (the app already handles that path).
- Aggressive battery optimizers on some phones (Xiaomi, Samsung, etc.) can delay
  alarms; exclude the app from battery optimization for best reliability.
