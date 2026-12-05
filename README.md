# Breadcrumb

[![Tests](https://github.com/valeronm/breadcrumb/actions/workflows/tests.yml/badge.svg)](https://github.com/valeronm/breadcrumb/actions/workflows/tests.yml)
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)

An on-device Android timeline of trips, stays, named places, and journeys. It records movement in
the background using activity recognition and satellite positioning, derives stays and places
locally, and stores everything on the device with no account or server.

## Install

<a href="https://play.google.com/store/apps/details?id=io.github.valeronm.breadcrumb"><img src="docs/google-play-badge.png" alt="Get it on Google Play" width="180"></a>

Requires **Android 8.0+**. Available in English, Portuguese, and Russian. You can also build an APK from source (see [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md); GitHub Releases publish Play `.aab` bundles).

## Screenshots

<p align="center">
  <img src="docs/screenshots/record.png" alt="Record tab with this month's totals" width="30%">
  <img src="docs/screenshots/timeline.png" alt="Timeline of trips and stays, grouped by day" width="30%">
  <img src="docs/screenshots/track-detail.png" alt="Trip detail with its track colored by elevation" width="30%">
</p>
<p align="center">
  <img src="docs/screenshots/places.png" alt="Places tab, named places sorted by visits" width="30%">
  <img src="docs/screenshots/journeys.png" alt="Insights: journeys away from home" width="30%">
  <img src="docs/screenshots/statistics.png" alt="Insights: a month read against the year behind it" width="30%">
</p>

## Features

- **Timeline** — Trips and stays grouped by day. While you are away from home, times read on the local clock where they happened rather than the phone's current time zone.
- **Places** — Recurring stays cluster into places you name (home, work, the gym), each with an adjustable capture radius, a category (with suggestions learned from places you have already tagged), a map view, and its own visit history.
- **Insights** — Journeys (runs of nights spent away from a place tagged Home, with per-year totals of journeys, nights, cities, and countries), monthly statistics compared against the twelve months behind, and a world list of countries and cities.
- **Automatic recording** — Enable automatic recording once and it runs with the screen off or the app closed, surviving reboots. Recognizes walking, running, cycling, driving, and stationary (plus unclassified *Moving*), stitches short stops back into the same trip, and lets you reclassify trips afterwards (including taxi, boat, public transit, and flight).
- **Track map** — View a trip's recorded points colored by speed, elevation, accuracy, satellite count, or signal strength, alongside stops along the way and the named places claiming each end.
- **Editing & trips entered by hand** — Enter a missed trip from two points and two times (or straight from a missing recording) and edit it afterwards. Merge trips split by a short stop or split one trip into two, both undoable.
- **Import, export & backup** — Import `.gpx` files or a Google Timeline export (keeping Google's place groupings without duplicating existing trips). Export a single track, a day, or everything to `.gpx`, or back up your whole history as one file — restore is offered on an empty timeline, and deleted recordings wait in Recently deleted until they age out.
- **App lock** — Optional biometric or device PIN unlock on opening, plus a switch that blocks screenshots and hides the app in recents. Recording is never locked.

## How it works

- **Activity detection with a ground-speed check:** Google Play Services Activity Recognition detects when you start or stop moving. Because body-motion sensors can call you stationary aboard a moving train or bus, the app cross-checks against measured ground speed before ending a trip.
- **Satellite positioning only:** Positioning uses the phone's GPS provider while you are moving, with no fused or network guesses. A guard switches the receiver off if a moving detection produces no position.

### Starting a trip

Activity recognition starts most trips, but a trip you sit still through — a train, taxi, or bus — can produce no report. Optional departure triggers in Settings cover those cases. All of them share one rule (you have left once a position sits further from where you stopped than stated positioning error can explain) and trade how soon a trip is noticed against battery use:

| Trigger | Trade-off |
|---|---|
| Geofence around the last stop | No battery; can take several minutes |
| Significant-motion sensor (short burst of coarse checks) | Costs nothing until the phone moves |
| Wi-Fi disconnect (short burst; network name is never read) | Costs nothing until disconnect |
| Periodic coarse checks while idle | Notices soonest; uses battery while idle (off by default) |

A trip started this way has no "stationary" report coming to end it, so it closes when measured ground speed proves you have stopped.

## Privacy & setup

**Privacy:** Your history stays local — no account, no analytics, no upload. Network traffic is limited to Protomaps map tiles, glyphs, and sprites, plus two optional features you can turn off:

- **Online place search** sends what you typed to Photon on the add-trip form (along with the trip's other point, if set) and for name suggestions when naming or editing a place (along with the place's pin).
- **Road routing** sends a trip's two points to FOSSGIS's OSRM servers when you ask for a path between them.

Place names for journeys come from a city atlas bundled in the app and need no network. See the [privacy policy](https://breadcrumb.place/privacy/) for full details.

**Setup:** Nothing is requested at launch. Enabling automatic recording walks through setup one step at a time:

1. **Location (*Allow all the time*)** — required to record trips with the app closed (asked in two steps, as Android requires).
2. **Physical activity** — required to detect when you start and stop moving.
3. **Unrestricted battery use** — required so Android does not stop background recording.
4. **Notifications (Android 13+)** — optional; shows the active recording status and any recorder alerts. Recording still runs without it.

## Limitations

- **Google Play Services:** Activity recognition relies on Play Services, so there is no fully FOSS / F-Droid build.
- **Single device:** No multi-device sync. You can export a backup file and open it in the browser with the [companion viewer](https://breadcrumb.place/viewer/) (`site/src/viewer/`).

## Development

Prerequisites, build and test commands, demo history generation, and the website/viewer setup live in [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md).

## Third-party data

| Source | Used for | License |
|---|---|---|
| [GeoNames](https://www.geonames.org/) (`cities1000`) | Bundled city atlas (`cities.bin`) | CC BY 4.0 |
| [geo-maps](https://github.com/simonepri/geo-maps) (OpenStreetMap) | Bundled country outlines (`borders.bin`) | © OpenStreetMap contributors, ODbL |
| [Protomaps](https://protomaps.com/) (OpenStreetMap) | Hosted vector basemap tiles | © OpenStreetMap contributors, ODbL |
| [Photon](https://photon.komoot.io/) (OpenStreetMap) | Optional online place search | © OpenStreetMap contributors, ODbL |
| [FOSSGIS OSRM](https://routing.openstreetmap.de/) (OpenStreetMap) | Optional road routing | © OpenStreetMap contributors, ODbL |

Required credits are repeated in-app (Settings and beside search results) and in [NOTICE](NOTICE).

## License

Licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) for third-party data attributions and the ODbL exception covering `app/src/main/assets/borders.bin`.
