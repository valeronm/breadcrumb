# Contributing

## Prerequisites

- **JDK 21:** Provisioned automatically by Gradle via `gradle/gradle-daemon-jvm.properties`. No `JAVA_HOME` override is needed.
- **Android SDK:** Set `ANDROID_HOME` (or `sdk.dir` in `local.properties`) and install platform `platforms;android-37.1` (`compileSdk = 37`, minor API level 1).
- **Protomaps API key:** Add `protomapsApiKey=…` to `local.properties` (gitignored). Without it, basemap tiles will not render.

## Build & install

```bash
./gradlew :app:installPerf     # build and install the perf APK (daily-driving WIP & performance measurements)
./gradlew :app:installDebug    # build and install the debug APK (debugging only)
./gradlew :app:assembleDebug   # build the debug APK without installing
```

Both install as `io.github.valeronm.breadcrumb.debug` (alongside a release install, with a blueprint-grid launcher icon) and share the same signing key, so switching between them keeps the recorded history intact:

- **`perf`** is identical to `debug` except `isDebuggable = false`, so ART runs without `debuggable` slowdown. Use it as the source of truth for performance measurements and for daily-driving WIP builds.
- **`debug`** is for debugging only — when you need a debugger attached, `adb run-as`, or Compose tooling. The APK lands in `app/build/outputs/apk/debug/`.

## Checks & unit tests

Run the same checks CI enforces before opening a pull request:

```bash
./gradlew :app:ktlintCheck       # style check (use :app:ktlintFormat to auto-format)
./gradlew :app:detekt            # static analysis
./gradlew :app:lintDebug         # Android Lint
./gradlew :app:testDebugUnitTest # JVM + Robolectric unit tests
```

- **Room schemas:** Compiling updates `app/schemas/` from the entities. Commit any schema changes — CI fails if `git diff --exit-code -- app/schemas` is non-empty.
- **Linux arm64:** Robolectric's native runtime ships no Linux arm64 build. Run `./gradlew :app:provisionQemuTestJdk` once (requires `qemu-user` and x86_64 cross-libs; see `app/build.gradle.kts`), then pass `-PqemuJdk` to `:app:testDebugUnitTest`.
- **Viewer tests:** When touching `site/src/viewer/`, run the Node 24 test suites listed in `.github/workflows/viewer-tests.yml` (also documented in [site/src/viewer/README.md](../site/src/viewer/README.md)).

## Testing activity switching

Activity recognition requires real movement on a physical device — playing a route in the Android emulator does not fire activity transitions. To populate trips, places, and the map without moving, import a `.gpx` file or restore a demo backup.

## Demo & screenshot build

The screenshots in `README.md` come from the `demo` build type, which installs as `io.github.valeronm.breadcrumb.demo` alongside release and debug builds, with the build badge and Debug tools turned off:

```bash
./gradlew :app:installDemo
python3 tools/generate_demo_history.py
```

`generate_demo_history.py` queries public OSRM servers for routes and writes `tools/demo-data/demo-backup.json.gz`. Push that file to the device and restore it from the Timeline's empty state. Generated data is gitignored because it is anchored to today.

## Website & companion viewer

The website (<https://breadcrumb.place>) is the Astro project in `site/` (Node 24), deployed by GitHub Actions on every push that touches it:

```bash
cd site
npm install
npm run dev
```

The backup viewer is served at `/viewer/` and reads `PUBLIC_PROTOMAPS_KEY` from `site/.env`. See [site/src/viewer/README.md](../site/src/viewer/README.md) for the viewer's architecture and test suites.

## Issues, pull requests & translations

- **Bug reports:** Include your Android version, device model, app version, and relevant entries from **Settings → Logs** (logs contain no coordinates).
- **Pull requests:** Open an issue first for behavioral or design changes. Keep PRs focused, include unit tests for domain or recorder behavior changes, and run the checks above locally.
- **Translations:** The app ships English, European Portuguese, and Russian. Read [docs/glossary/README.md](glossary/README.md) before editing strings, and run `:app:testDebugUnitTest` (`ResourceHygieneTest`) afterwards.

## Tech stack & conventions

Kotlin · Jetpack Compose (Material 3) · Room · Play Services Location (Activity Recognition; positioning uses the platform GPS provider) · MapLibre GL Native on a Protomaps vector basemap · single-module.

See [AGENTS.md](../AGENTS.md) for architecture and repo conventions, and [docs/glossary/en.md](glossary/en.md) for UI and documentation terminology.
