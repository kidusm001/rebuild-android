# Engineering

How Rebuild is built and tested. CI and releases are in [ci.md](ci.md), and the performance work in
[performance.md](performance.md).

## Data safety

The app is used daily with real history, so every release installs over the last and keeps everything:

- The codec is strict, with versioned schemas and per-version field gating.
- Migrations only ever add.
- Snapshots are committed in SQLite transactions.
- Before each release, real database snapshots from earlier versions are re-opened and compared record by record.
- The release workflow refuses to publish an APK signed with any key but the one already on the phone.

## Pure core

State changes are one pure function, `StateChanges.apply(state, action)`, over an immutable `AppState`, so domain
behaviour is tested without Android.

| Package | What's in it |
| --- | --- |
| `domain` | Models, the week, set groups, body and progress calculations |
| `data` | The reducer, codec and validation, migrations, the repository and SQLite persistence |
| `ui` | Compose screens and components, charts and the theme |
| `platform` | Rest alarms and notifications, the stopwatch clock, and backups |

## Performance

Tab switches stuttered, so they were profiled with Perfetto and Compose composition tracing, then fixed at the cause:
keep-alive tabs, a remembered screen environment and a release build with baseline profiles. Main-thread work per
switch fell from about 193 ms to 40 ms, and the first History visit from about 190 ms to 22 ms. The method and numbers
are in [performance.md](performance.md).

## Accessibility

- Every control is at least 48 dp, and contrast is checked at WCAG AA in tests.
- Charts are sliders for TalkBack.
- Values never wrap apart at 200% text, and tabs, ranges and chart readouts always fit.
- Layouts adapt to landscape and to tablets with a navigation rail.

## Tests

- About 520 JVM tests, covering the domain, the codec, migrations and Robolectric UI.
- A Robolectric screenshot tour of every main screen in light, dark, 200% text and landscape.
- About 170 instrumented tests, on API 33 and 34 emulators in CI, with real input, the keyboard, rotation, process
  recreation and the accessibility tree; on API 34 they add AccessibilityValidator checks.

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
./gradlew :app:connectedDebugAndroidTest   # with an emulator running
REBUILD_SCREENS=build/screens ./gradlew :app:testDebugUnitTest --tests 'com.rebuild.ui.ScreenshotHarness'
```
