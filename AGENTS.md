# AGENTS.md

Breadcrumb is a single-module Android app (Kotlin, Jetpack Compose) that keeps a day-by-day timeline
of trips, stays, named places, and journeys. `README.md` is the user overview; `docs/CONTRIBUTING.md`
holds build, test, and lint commands.

This file holds what no single source file carries: cross-file invariants, environment gotchas, and
the decisions behind them. Where one file's KDoc carries the reasoning, the rule is stated once here
with that file named. Codex reads only the first 32 KiB across `AGENTS.md` files combined, so this
file and `site/AGENTS.md` stay under that limit.

## Workflow & device rules

- **Toolchain & builds:** Gradle and AGP are pinned as a compatible pair — move both or neither.
  Gradle's daemon JDK is pinned (`gradle/gradle-daemon-jvm.properties`), so setting `JAVA_HOME`
  never fixes a build. Put `installPerf` on phones; use `installDebug` only for `run-as` DB pulls
  and Compose tooling (see `docs/CONTRIBUTING.md` and `app/build.gradle.kts` for all build types).
- **Lint:** ktlint and detekt run in CI (`.editorconfig`, `config/detekt/detekt.yml`). **Re-enabling
  a disabled rule is a style decision to raise with the user**, not a cleanup. Moving code held in
  `app/detekt-baseline.xml` can resurface its entry as new, which is intended.
- **Device hand-off:** Hands-on testing is the user's job. For changes needing a device:
  1. Build and run unit tests first.
  2. Before installing a `TrackSettle.RULE_VERSION` bump, run `:app:previewSettle -Pbackup=<file>`
     over a fresh backup from the installed build and show what it rewrites.
  3. Install `installPerf` on the connected phone.
  4. Hand off a short test plan citing concrete tracks/places found via read-only adb (logcat or a
     pulled DB), what the change looks like, and what would show a regression.
- **Pulling the database:** Room runs in WAL mode, so pull all three files (requires `installDebug`):
  ```bash
  for f in tracks.db tracks.db-wal tracks.db-shm; do
    adb exec-out run-as io.github.valeronm.breadcrumb.debug cat databases/$f > $f
  done
  ```
  Opened together, `tracks.db` replays the WAL; a track still missing `endedAt` after replay is
  genuinely dangling (process death mid-recording, which an install causes).
- **Never drive a physical phone:** Don't run `am start`, `input tap`, or swipes on a physical phone
  (injected input lands on whatever the user is doing). Take a `screencap` only when asked. Drive an
  emulator only when asked.

## Testing

Unit tests are host-only (no instrumented tests); `assembleDebug` does not compile them, so run
`:app:testDebugUnitTest`. Room runs via Robolectric (`TestDb`). Live screens, maps, and recording
are verified on a device or emulator, except activity recognition, which requires real movement on a
physical device (emulator routes do not fire transitions).

- **Shipped params:** Test domain rules through production params (e.g., `EdgeStayDetector.BRIEF_STOP`),
  never unused `Params()` defaults.
- **Recorder cores:** `FixIngestTest` (`Ingested`) and `ActivityIngestTest` (`Effect` list) test the
  recorder loops on a plain JVM.
- **Derivation consistency:** Every suite writing stored derivation rows asserts through
  `DerivedConsistency` (KDoc defines both strengths; rebuild must always restore the exact one).
- **Backup rounding:** Place test values on the export grid to assert round-trip equality
  (`BackupRestoreTest`), or off it to test rounding (`BackupImporterTest`).
- **Robolectric CLDR ≠ device ICU:** Never lift formatted locale strings (day periods, month names,
  separators, decimal marks) from a Robolectric run. Assert shape (has letters/digits) in tests, and
  verify actual locale rendering from a device screenshot, naming the source.
- **Timeline rows:** `TimelineRowTest` checks composed rows via the semantics tree (KDoc holds rules);
  prefer total rules in `ResourceHygieneTest`. Extract decisions to pure values (`ui/timeline/StayBounds.kt`)
  tested on a plain JVM. Widening a row from `private` to `internal` requires test coverage.

## Data & schema

- **Package boundaries:** `db` depends on nothing else in the app (no `domain` imports, no domain
  defaults on entities). `domain/` depends only on Kotlin/Java stdlib and Room rows, taking entities
  directly to avoid per-row allocation over millions of points. New behavior goes into `domain/` with
  a test before wiring into service or UI. `PackageBoundariesTest` enforces `domain`, `db`, and
  `history` boundaries. Persisted codes (activity, ignore reason, place category, writer) are closed
  sets of permanent raw codes mapped in `domain/`.
- **Schema floor (v18):** Older databases fail to open rather than migrating (`AppDatabase.MIGRATIONS`
  KDoc states why, and why no destructive fallback belongs). The floor is a fact about real installs,
  not a preference: before raising it, check each install's commit (`adb shell dumpsys package <id>
  | grep versionName` → tag `v<name>`, or the recorder's arming line in logcat / Settings → Logs for
  unreleased builds).
- **Schema exports & migrations:** Never prune `app/schemas/` JSONs. Migration tests owe two checks:
  **shape** (asserted on the last migration's test, moving as the chain grows) and **carriage** (every
  rebuild-and-copy migration owes a test). Frozen *before* schemas use hand-written SQL with no entity
  or DAO imports (`MigrationDb` covers pre-v19; `MigrationTestHelper` with `androidx.room:room-testing`
  is the direction for exported versions).
- **Backfills vs. sweeps:** When a Room migration cannot reprocess existing rows, add an idempotent
  repository pass in `App.onCreate`'s IO coroutine behind a `Settings` done-flag, and delete the pass,
  flag, and exclusive DAO queries once installed builds have run it (`git log --grep=backfill`). **No
  backfill is live now.** `HistorySweeps` are versioned sweeps (not backfills) that re-run whenever
  rule versions bump; `App.onCreate` states why their order before derivation is load-bearing.

## Recorder & movement witness

- **Single owner:** `LocationRecordingService` (foreground, type `location`) owns recording. Broadcasts
  hand work to the live instance and never start the service, except `BootReceiver` (boot/update
  re-arm) and `WatchdogReceiver` (self-heal). Platform wrappers (`RecorderNotifications`,
  `WatchdogAlarm`, …) exist for readability, not testability.
- **Pure decision cores:** `FixIngest` (fixes → rows + `Ingested`) and `ActivityIngest` (readings →
  `Effect` list) contain no Android imports (`PackageBoundariesTest`). Put new recorder behavior in a
  core with tests; `Effect` documents dispatcher invariants (ordered execution, `EnsureGps` requesting
  state).
- **Receivers & live state:** Receivers hold broadcasts open (`goAsync`) until the service applies
  them (each receiver's KDoc states what breaks otherwise). Live state reaches Compose via
  `TrackingStatus` (`StateFlow`), never service binding.
- **No paused state:** A stop closes the track. Returning movement asks stored history whether to
  continue (`StitchRule` via `TrackRepository.openOrStitch`), never in-memory recorder state.
- **Silent AR deafness:** A transition registration can go silently deaf and re-registering does not
  cure it (`ActivityRecognitionManager.restart`; reboot cures it). Keep the watchdog's periodic
  re-request anyway: `StaleReadingOracle` detects deafness by reading its replay.
- **Movement witness (`MovementConfirmer`):** Always on; cross-checks body-motion AR against ground
  speed so a STILL on a moving carrier never drops a trip.
  - Every consultation takes `Motion` defaulted to `Motion.Unknown`, whose `Unknown` branch preserves
    pre-witness behavior. Deliberate exception: `ActivityGate`'s corroboration hold (holds
    uncorroborated STILL while GPS runs, and walk STILL until past the stitch window via
    `ActivityIngest.stopPolicy`). Consulting suites keep pre-witness cases unedited above a divider.
  - Departure-trigger-opened tracks have no AR stop reporter, so witness standstill (`ArrivalWatch`)
    or no-fix give-up closes them; reading-opened tracks are closed by neither.
  - When a reading-opened track gives up on GPS (`NoFixGuard`), departure triggers take over so
    leaving a roof resumes GPS on that track.
  - The witness proves movement (`UNKNOWN`, shown as "Moving"), never carrier type; no carrier
    classifier is planned.

## Timeline, places, tracks & journeys

- **Stored derivation (`DerivationStore`):** Stays are stored on track changes, not derived on read.
  `rebuild` and `StayLedger.reknit` share one rule (`StayDeriver.verdictBetween`, `Agreement`;
  `StayLedger` states allowed divergence). Every track-mutating path must call `reknit` (in its own
  transaction, for a known stretch), `reconcile(stale = true)` (historical/out-of-order: import,
  restore), or `reconcile` (seed changes). Always read via `DerivationStore.read` (appends trailing
  stay). `TrackListViewModel` dresses readings with `withPlace` so screens don't wait for derivation.
  `history.HistoryReader` takes all inputs including the clock for virtual-time JVM tests.
- **No epistemic UI state:** The derivation records nothing about app attention, and **no surface
  renders epistemic state the user cannot act on** (no "estimated", no confidence tint). Reintroducing
  an app-facts surface is a design decision to raise.
- **Places:** A `Place` row holds only what was said about a spot (`db/Entities.kt`); everything else
  is derived on read. Category feeds nothing into stays, and name only by existing
  (`PlaceClusterer.seedOf`). Stated ends (`startPlaceId`, `endPlaceId`) join that place's cluster
  regardless of radius — set only by writers holding evidence (Google import, user). `PlaceCategory`
  is closed: every entry owes a glyph (`ui/Glyphs.kt`) and color group (`ui/Palette.kt`).
  `PlaceEditScreen` owns name, radius, and pin writes as one row; detail screen only reads (bar
  category chips).
- **Tracks & trips:** Ignored points aren't part of the path (`IgnoreReason`); every point writer
  enters via `TrackSettle.settle` (`HistorySweeps` re-settles on version bumps). Track clock is first
  and last good fix (`TrackBounds`), never transition times. Track rows hold point aggregates and
  recorded fixes never write `tracks` (`TimelineInvalidationTest` pins both; UI collects with
  `collectAsStateWithLifecycle`). `TrackOrigin` is declared on insert (no "mixed" writer; cross-writer
  merges refused). `updateManualTrack` is deliberately not undoable. A `Trip` (`TripChains`) groups
  end-to-start same-type tracks across writers into one row, page, and swipe-to-delete. Split-at-stop
  is designed but unbuilt; user cut ships.
- **Journeys:** Runs of nights away from home (`TravelDeriver` places nights; `TravelNaming` names
  them separately; each KDoc holds its rules).
- **History operations & viewer parity:** Backups store kept tracks and places on a grid
  (`BackupExporter`; adding a column to `track_points` lowers `BackupExporter.FIXES_PER_READ`, which
  `Entities.kt` does not mention). Whole-history operations (restore, imports, clear, exports, Recently
  deleted restore) exclude each other via `ImportExportController`. Google Timeline import preserves
  visit→place grouping via stated ends, creates its own places, matches prior imports by Google ID,
  and otherwise only matches Home/Work (`GoogleTimelinePlaces`). The web viewer
  (`site/src/viewer/js/stays.js`) ports `StayDeriver` and `PlaceClusterer` and is tested case-for-case
  against `StayDeriverTest`: rules moving here move there.

## UI, maps & localization

- **Setup & permissions:** Asked only at the intention that needs it (recording setup ladder or map My
  location), sharing `Settings.askedPermissions`. `ui/record/Setup.kt` owns the flow; unmet required
  steps show only on the Record tab card (`complete` gates arming); non-required steps (notifications)
  ask once and never block. All-the-time location is *requested*, never navigated to
  (`util/Permissions.kt` states why).
- **Compose & navigation:** No top-level `val` in `ui/` may touch the Android framework eagerly
  (breaks plain-JVM tests; use `by lazy`, e.g., `untaggedPinColor`). One file per screen named for its
  composable; cross-file symbols are `internal`. Full-screen pages live on one `BackStack`
  (`StackPages`); linking to an open place returns to it (`subjectOf` in `MainActivity`); cross-page
  writes target entry ID, never kind. Writes run in `TrackListViewModel`'s `scope` (not
  `viewModelScope`, which crashes on uncaught exceptions); undoable writes use `launchUndoable`, not
  `async`.
- **Maps:** `MapLibreStyledMap` owns map frame, fit, and corner slots (`MapLibreTrackMap` follows
  live recording). Never resize a `MapView`; give each screen its own (`PlaceEditScreen` KDoc). Tracks
  draw as one cased line feature per same-colored stretch, never `line-gradient` (`casedLineJson`,
  `casedStrokes`). Stops, overrun, and end connectors are deliberately unlabeled (labeling is a design
  decision). Bundled basemap styles (`assets/protomaps-{dark,light}.json`) are official v5 flavors
  with `{PROTOMAPS_KEY}` substituted for the API key (refresh from
  `https://api.protomaps.com/styles/v5/{dark,light}/en.json?key=…` and re-apply the placeholder).
- **Strings, glossary & logs:** All user-facing text lives in `res/values/strings_<screen>.xml`
  (globally unique names). `domain/` and `util/` hold no language — pass vocabulary interfaces
  (`RecorderVocabulary`, `UnitSymbols`, `DurationSymbols`) for plain-JVM tests. Follow `docs/glossary/`
  (`en.md` canonical). Never assemble sentences from parts — author whole phrases per case, use
  `<plurals>`, `annotatedStringResource`, and separate standalone/inline forms (`labelRes`,
  `inlineLabelRes`), pinned by `ResourceHygieneTest`. Dates and measures follow locale (no
  `android.text.format.DateFormat` in plain-JVM code; `ui/format/LocaleWords.kt`), units follow
  country, and hour cycle is a device setting (`ReaderClock`). **`DebugLog` text, tags, and operation
  names are never localized** (always English); adjacent notifications and UI text are translated.

## Product, privacy & releases

- **Product framing:** Recorded history (timeline, stays, places) is primary and GPS recording is
  secondary. Copy (store listing, release notes, posts) leads with the history, not automatic
  recording — follow `README.md`.
- **No recorded history in the repo:** Comments, KDoc, commit messages, and `docs/` state what data
  *showed*, never which trip showed it (no dates/times, place names, real coordinates, per-trip
  figures, references to "the author" / "my phone", or meta-notes explaining what a choice does or
  doesn't reveal about anyone). History-wide aggregates without dates/places and synthetic fixtures
  at a neutral origin are fine.
- **Don't count growing sets** in comments, KDoc, `docs/`, or this file: describe without counting, or
  name every member.
- **Network & privacy:** Local-only except map data and opt-out exceptions in Settings → Privacy:
  online place search (sends only a user-placed point or the edited place's pin, never the map center;
  local list sorting may use the map center) and road routing (sends a trip's two points on request).
  ODbL, GeoNames, and routing credits are license requirements; the map credit sits visibly in every
  map corner (`MapCredit`, OSM guideline).
- **Site & releases:** Read `site/AGENTS.md` before editing `site/`. Play releases follow
  `docs/release-notes-guide.md`. Build identity keeps its three facts apart (`util/BuildIdentity.kt`: no
  variant suffix on `versionName`, no sha in UI). **The privacy page describes the released build, not
  `main`** — update it in the release's version-bump commit. `applicationId` is permanent once
  published (`FileProvider` authority derives from it; read `packageName` rather than a literal).
