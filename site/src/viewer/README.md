# Breadcrumb Viewer

A static, fully client-side companion viewer for [Breadcrumb](../../../README.md) backups: drop
the `breadcrumb-*.json.gz` file the app exports (Settings → Back up everything) and browse your
whole track history on a big map. Nothing is uploaded anywhere — parsing, storage (IndexedDB)
and rendering all happen in the browser; the only network use is the basemap. It is live at
<https://breadcrumb.place/viewer/>, a page of the site: `src/pages/viewer.astro` is the shell,
under the site's own header, and the site's build bundles the modules here into it.

## Running

The site's dev server serves it at `/viewer/`. The map wants a Protomaps API key, read at build
from `PUBLIC_PROTOMAPS_KEY` — put it in `site/.env` (gitignored), the same key as
`protomapsApiKey` in the Android project's `local.properties`:

```bash
echo 'PUBLIC_PROTOMAPS_KEY=…' > site/.env
cd site && npm run dev
# open http://localhost:4321/viewer/
```

## How it works

- `js/backup-parse.js` — incremental parser for the backup format (format v1): streams tracks
  one at a time so a multi-hundred-MB export never needs a whole-file `JSON.parse`.
- `js/import-worker.js` — off-thread import: gunzip (`DecompressionStream`) → parse → typed
  arrays per track (time/lonlat/ignore-reason/flags/speed/…) + a Douglas-Peucker-simplified
  overview geometry per stretch the recorder watched → IndexedDB. This is also where a segment break
  is normalized onto the good fix that resumed recording (the app's `SegmentBreaks`, at the layer
  that reads its database), so every drawing path downstream asks a plain per-point question and
  none of them carries state. Import happens once per file; reopening the page is instant.
  Bumping `DB_VERSION` in `js/db.js` drops the stores, so the backup has to be dropped in again —
  they are a cache of the file, not a second copy of the history.
- `js/stays.js` — the app's stay derivation (`StayDeriver` + `PlaceClusterer` +
  `PlaceResolver.resolveClusters`), ported: where the user was *between* tracks, derived from the
  one thing the backup already carries — every kept track's endpoints. Two
  neighboring endpoints at the same place (same endpoint cluster, or within the agreement radius, or
  sharing a nearest named-place pin) make a **stay**; endpoints that disagree mean movement the
  recorder missed and make a **gap**. Derivation is "as of" the export's own timestamp, so the last
  stay is open as of the backup rather than growing every time the page is reloaded.

  **What the place is for** (`PlaceCategory` in the app) is said by the stay row's disc alone, its
  glyph and colour, never in words. The codes are the stored vocabulary, so a code from a newer app
  than this viewer reads as untagged rather than being guessed at.
- `js/discs.js` — the app's disc vocabulary (`ui/Palette.kt`, `ui/Glyphs.kt`) ported, one table
  per kind so a category cannot have a colour and no glyph or the reverse. The glyphs are the
  app's own Material Icons, from the `@material-design-icons/svg` package (Apache 2.0, credited in
  the map's attribution strip); the page inlines the ones the table names as a sprite at build,
  and nothing else reaches the visitor.
- `js/reveal.js` — the app's place reveal (`ui/map/PlaceReveal.kt`), ported: which zoom gives each
  place room for its dot and which for its pin, decided once per place list, so a busy area shows
  specks, dots and pins the way the phone does instead of a pile. Held to the app's
  `PlaceRevealTest` by `test/reveal-test.mjs`.
- `js/cased.js` — the app's cased line (`ui/map/CasedLine.kt`), ported: the selected track's
  black border, white band and color, stroked in an order that puts a later pass over an earlier
  one where the track crosses itself, and thinned per zoom band so a small loop never draws as a
  ring. A track whose writer implied its motion, typed in or from Google Timeline, has its color
  dashed over a solid casing. Held to the app's `CasedLineTest` by `test/cased-test.mjs`.
- `js/pins.js` — the app's map pin (`ui/MarkerImages.kt`), drawn on a canvas at style load with
  its glyph read off that same sprite, so a pin and a row can never draw two shapes for one
  category. The named places' layer gains the glyph first and the name second as it zooms in,
  shrinking with the view as the app's overview does.
- `js/geo.js` — the distance seam that runs on, and its coordinate-box prefilter. WGS84 ellipsoidal
  (the same Vincenty inverse `Location.distanceBetween` runs on the phone) rather than a sphere
  approximation, so a borderline pair of endpoints can't cluster one way here and another there.
- `site/public/viewer/vendor/` — MapLibre GL JS and its stylesheet, copied in rather than loaded
  from a CDN so the page talks to no host but Protomaps, which is what the privacy page says of
  it. They stay files served as they are rather than a package the build bundles: `map.js` reads
  the library as a global, so the draw suite can import it under node, where MapLibre has no
  window to load into. Bumping the version is replacing the two files.
- `js/map.js` — MapLibre GL JS on the Protomaps basemap (same provider as the app, and the same
  dark or light flavour as the reader's theme, switched live with the overlay carried across): all tracks
  as simplified lines colored by activity, click or pick from the timeline for the full-resolution
  track. Selecting a track mutes the rest of the history to gray, along with every place the trip
  didn't start or end at. Selecting a stay instead frames its place — the capture circle and the
  endpoints the cluster captured — and a gap frames both of its sides at once, which is the picture
  that explains it: most gaps are one place clustered as two. Clicking a place marker frames it the
  same way.

  **The places drawn are the derived clusters**, the app's places map rather than the export's list
  of named pins: labeled markers for named places, small dots for the unnamed clusters the history
  keeps returning to. Two sidebar toggles, both remembered across visits and both the app's own
  rules: "Places" drops the layer entirely, and "Rare stops" — off by default — adds the
  clusters below the notable-visit floor (fewer than 3 visits). A name doesn't exempt a place from
  being rare: one named on the strength of a single visit is exactly the clutter the toggle clears.
  A cluster nothing ever stayed at is never drawn either way — it exists only so a gap's side has
  something to point at.

  **Off-path fixes follow the app's conventions**, because the same fix reading two ways in two
  places is worse than either reading. An ignored point is off the path for unrelated reasons, and
  they are drawn differently: fixes the recorder *rejected* (accuracy, speed jump, no satellite fix)
  are markers in the app's own legend colors, the recorder's *overrun* — good fixes of a phone that
  had already arrived — is a grayed leg hanging off the path, anchored to the fix either side so it
  meets the line, and the inside of a *stop*, whose first and last fixes stay on the path, is drawn
  nowhere. A corner legend names whichever of those a selected track
  actually has. The path is cut wherever a segment break records that the recorder stopped watching:
  the ground across one was covered — distance counts it, here as in the app — but nobody traced it,
  and a line drawn through it claims a route that was never observed. Both maps are cut the same way:
  the segmentation is decided once at import, so the overview's simplified geometries come as one line
  per watched stretch rather than one per track.

  The sidebar is the app's **timeline**, not a track list: tracks interleaved with the derived
  stays and gaps, newest first. A **stay** is sliced at every midnight it crosses, so each row falls
  inside one day; a **gap** is cut once, at the midnight opening the day it ended — its two ends each
  belong to a day, while the days in between hold neither and would render a row saying nothing.

## Testing

```bash
node site/src/viewer/test/draw-test.mjs                                  # hand-built cases, no file needed
node site/src/viewer/test/stays-test.mjs                                 # ditto — the derivation's decision table
node site/src/viewer/test/segments-test.mjs                              # ditto — what import does with a break
node site/src/viewer/test/discs-test.mjs                                 # ditto — the disc vocabulary's contract
node site/src/viewer/test/reveal-test.mjs                                # ditto — the place reveal, against PlaceRevealTest
node site/src/viewer/test/cased-test.mjs                                 # ditto — the outlined line, against CasedLineTest
node site/src/viewer/test/origin-test.mjs                                # ditto — which writers imply a track's motion, against TrackOrigin
node site/src/viewer/test/parse-test.mjs <breadcrumb-export.json.gz>     # holds the export whole, as its oracle
node site/src/viewer/test/convert-test.mjs <breadcrumb-export.json.gz>   # streamed, so any size runs
```

`stays-test.mjs` mirrors the app's own `StayDeriverTest` case for case, on the same flat-earth
distance stub — the two suites are how the viewer and the app are held to one answer about what
counts as the same place.

`parse-test.mjs` checks the incremental parser against a whole-file `JSON.parse` of the same export,
at several chunk sizes plus a one-character feed. Its oracle is what caps it: `JSON.parse` needs the
text as one string, so an export whose decompressed text passes V8's ~512 MB limit can't be used
here. That costs nothing — chunk size is what varies the parser's states, not file length.
