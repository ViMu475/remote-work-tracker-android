# Remote Work Tracker — Android

Android app (Jetpack Compose, Material 3) for tracking remote work hours and quota compliance, built for German companies with ArbZG (Working Hours Act) rules, the Bavarian holiday calendar and SAP time statement ("Zeitnachweis") PDF import.

The business logic lives in the Kotlin Multiplatform module `shared/`, the user interface in `androidApp/`. This repository contains the **Android part only**; the iOS app (SwiftUI) lives in the main project `remote-quota-iOSApp` (formerly `remote-quota-guard`) and uses the same `shared/` module.

## Screenshots

Fictional demo data (November 2030), made with `SHOT_LANG=en tools/screenshots/android_feature_screenshots.sh`.

| Remote quota | Flextime monitor | Logging with a preview | Flextime trend | Decimal hours |
|---|---|---|---|---|
| ![Month overview](screenshots/01-overview.png) | ![Flextime red above 40 hours, plan for the rest of the month](screenshots/02-flextime-monitor.png) | ![New entry with a live preview](screenshots/03-new-entry-with-preview.png) | ![Flextime trend with limits](screenshots/04-flextime-trend.png) | ![Entry list with times to the second, decimal hours per day, the exact duration and the remote and office split of a mixed day](screenshots/05-entries-industrial-time.png) |

## Build the app

| Needs | Version |
|---|---|
| JDK | 17 (Temurin or similar) |
| Android SDK | platform 36 (compile and target), build-tools 36 |
| Gradle | wrapper included (`gradlew`, Gradle 8.11.1) — do not install Gradle separately |

Tell Gradle where the Android SDK is: set `ANDROID_HOME`, or create `local.properties` in the project root (git-ignored):

```properties
sdk.dir=/path/to/Android/Sdk
```

```bash
# debug APK (debug-signed, for testing)
./gradlew :androidApp:assembleDebug
#   -> androidApp/build/outputs/apk/debug/androidApp-debug.apk

# install on a connected device or running emulator
./gradlew :androidApp:installDebug

# release build (signed when a git-ignored keystore.properties with storeFile, storePassword, keyAlias and keyPassword exists in the project root; unsigned otherwise)
./gradlew :androidApp:assembleRelease
./gradlew :androidApp:bundleRelease        # Android App Bundle for Google Play
```

On Windows use `gradlew.bat` instead of `./gradlew`. Linux, macOS and Windows all work.

**Cloud build without any local setup:** the GitHub Actions workflow `Android Build` runs the privacy check, the unit tests and `assembleDebug` on every push and offers the APK as artifact `android-debug-apk` (*Actions → Android Build → latest run*).

## Tests

```bash
./gradlew :shared:testDebugUnitTest :androidApp:testDebugUnitTest      # JVM, no emulator needed
./gradlew :androidApp:connectedDebugAndroidTest                        # needs an emulator or device
```

The instrumented test `RealStatementsInstrumentedTest` needs real statements that are *not* part of the repository and skips itself when they are missing.

## Features

- Daily work hours (date, start/end, break, remote hours), edit/delete, overlap detection
- Times to the second (`HH:MM:SS`, break `MM:SS`, remote share `H:MM:SS`); every entry shows its decimal hours (industrial time), the exact duration and, on mixed days, the remote and office split; one tap copies a value
- Dashboard: month and quarter quota, color-coded progress bar, multi-month selector
- History of closed months, sorted, **red background** when the remote limit is exceeded, **final report** grouped by quarter with a rating
- ArbZG break rules for manual entries, weekend blocking, Bavarian holidays 2025–2030
- Company special days in the target hours: 24 Dec is off, 31 Dec counts half (as in the statement's `Sollz`)
- SAP time statement PDF import (imported entries carry no break warning); the flextime balance (GLZ-Saldo) of the statement is shown on the dashboard
- Flextime (GLZ) per month from every statement: trend chart with the yellow (above ±40 h) and red (above ±60 h) zones, detailed month analysis (days, weeks, signs of overtime), proposals to reduce overtime and the flextime lines of the final report
- CSV export, PDF monthly report, JSON backup and restore; dark mode; German/English

## Project structure

```
shared/      Kotlin Multiplatform module: models, calculations, repository, final report (+ tests)
androidApp/  Android app: MainActivity, PDF parser, report generator, export (+ unit and instrumented tests)
docs/        user manual and technical documentation (DE/EN), test protocol, reviewed test screenshots
tools/       check_privacy.py (GDPR guard)
```

## Privacy (GDPR)

**Privacy policy of the app** (also linked from the store listing): [PRIVACY.md](PRIVACY.md) – all data stays on the device; the app has no internet permission.

The app handles working times of a real person. This repository must never contain time statements (PDF), screenshots with real data, backups or personal addresses. `python tools/check_privacy.py` checks every file Git would publish; run it before every push. Images are only allowed in `docs/test-screenshots/` (reviewed, fictional values only), in the app icon folders and as README screenshots in `screenshots/` (fictional demo data, `NN-name.png`, at most 1 MB).

## License

MIT, see [LICENSE](LICENSE).
