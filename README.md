# Rebuild (the best workout tracker)

[![CI](https://github.com/kidusm001/rebuild-android/actions/workflows/ci.yml/badge.svg)](https://github.com/kidusm001/rebuild-android/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/kidusm001/rebuild-android)](https://github.com/kidusm001/rebuild-android/releases/latest)

An offline strength-training logbook for Android, built with Kotlin and Jetpack Compose (Material 3). No account, no
backend, no analytics and no Internet permission; every workout lives in one transactional SQLite snapshot on the phone.

https://github.com/user-attachments/assets/c4e3c18b-7043-4054-92fb-cf1e647524bf

## What it does

- **Logging.** Every set sits beside the same set last time, in the same unit. Drops are part of their set, and
  rest-pause sets are one set. Loads can be kg, lb or plates per stack, and are never converted.
- **Weekly plan.** A short guided setup builds a plan from your experience, days and equipment, with splits from full
  body to Bro and Arnold. Phases and routines sit on a Monday-to-Sunday checklist, with your own routine library,
  flexible extra workouts, and timed, distance and cardio exercises with a stopwatch that survives process death.
- **Rest timer.** The countdown survives leaving the app, as a countdown notification and a picture-in-picture timer.
  Skip can be undone for a few seconds.
- **Widget.** "Today" shows the day's workout, live progress, the rest countdown and what's next.
- **Progress.** Each exercise charts its heaviest set every workout, with the reps on each point. Records are sets
  actually lifted at each rep count, never an estimated max. Bodyweight shows weekly averages that break over missed
  weeks. Weekly circumference checks are kept per site. Every chart can be touched to read any point.
- **Backups.** Versioned JSON files through Android's file picker, validated and previewed before any restore.
- **Tips.** First-time tips explain each part of the app in place, and can be turned back on in More.

## Install

Android 8.0 (API 26) or later. Download the APK from the
[latest release](https://github.com/kidusm001/rebuild-android/releases/latest) and open it with Android Files, or run
`adb install -r rebuild-<version>.apk`. **Never uninstall to work around an install error: that deletes the app's
data.** Export a backup first.

## Build

You need JDK 21, the Android SDK (platform 35, build-tools 35.0.0) and the Gradle 8.13 wrapper in the repository.

```sh
./gradlew :app:assembleDebug
```

## Docs

- [User guide](docs/user-guide.md): the full manual.
- [Engineering](docs/engineering.md): data safety, architecture, performance, accessibility and tests.
- [DESIGN.md](DESIGN.md): why each screen looks the way it does.
- [CI and releases](docs/ci.md), and the [changelog](CHANGELOG.md).
