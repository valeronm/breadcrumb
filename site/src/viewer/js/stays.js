// Stays, gaps and the endpoint clustering they index into — a port of the app's `StayDeriver`,
// `PlaceClusterer` and `PlaceResolver.resolveClusters`, running on the backup's one input: every
// kept track's endpoints. A stay is the interval between one track's end and
// the next's start when both endpoints land at "the same place" (same endpoint cluster, OR raw
// distance within the agreement radius, OR the same nearest named-place pin within that pin's own
// radius); endpoint disagreement means movement the recorder missed, reported as a gap instead.
// The rules are the app's, restated once here because a viewer that
// reads the same history a second way is worse than one that doesn't read it at all; one
// presentation rule is ported too, being a rule about the data and not about pixels: which
// clusters are worth drawing (`mapVisible`, from PlacesTab.kt). Every constant below
// names its Kotlin counterpart, so changing a threshold in the app turns up this file in a grep
// for the symbol — the only thing standing between the two copies and silent drift.
// Pure ES module — the viewer imports it, node tests drive it directly with a stubbed distance.

import { metersBetween, reachBound } from "./geo.js";

/** Fallback: endpoints at most this far apart (meters) agree even across cluster lines.
 *  StayDeriver.Params.agreementRadiusM. */
const AGREEMENT_RADIUS_M = 100;

/**
 * How far apart one spot's endpoints may sit and still be filed as that spot. It governs
 * attribution, not agreement: two endpoints within AGREEMENT_RADIUS_M make a stay whatever the
 * clustering decides, so shrinking this splits one place into two clusters — halving its visits and
 * dividing its nights — rather than turning stays into gaps. PlaceClusterer.DEFAULT_RADIUS_M.
 */
export const PLACE_RADIUS_M = 150;

/** Below this a stay's length is not worth reporting: measured between two track *bounds*, it only
 * covers the part of a stop the recorder noticed — the stationary approach usually sits untrimmed
 * inside the previous track's tail — so it is not the length of anything the user did. Such a stay
 * is still a real stop and keeps its place on the timeline, but a bounds-derived duration would be
 * fiction, and rounding one to "0m" reads as a broken value. StayDeriver.REPORTABLE_DURATION_MS. */
const REPORTABLE_DURATION_MS = 60_000;

/** Visits at which an unnamed cluster is worth surfacing as a count — the app's naming invitation.
 *  PlaceResolver.NOTABLE_VISIT_MIN. */
const NOTABLE_VISIT_MIN = 3;

/**
 * Whether a cluster has been visited often enough to be worth a user's attention: it earns its
 * visit count on a stay row, and it survives the rare-stop filter on the map. One predicate so the
 * two can't disagree about where the floor is.
 */
export function isNotable(place) {
  return (place?.visitCount ?? 0) >= NOTABLE_VISIT_MIN;
}

const DEFAULT_PARAMS = {
  agreementRadiusM: AGREEMENT_RADIUS_M,
  placeRadiusM: PLACE_RADIUS_M,
};

/** Groups endpoints into *places* by anchor-based greedy leader clustering in chronological input
 * order: a cluster's anchor is its first-ever member's location, so appending newer history never
 * re-shuffles the clusters older stays belong to, and every member sits within its anchor's
 * capture radius, so a cluster can't chain-walk across a neighborhood. The places' pins enter as
 * `seeds` ({anchor, radiusM, placeId, named}) — pre-existing anchors with their own venue-scale
 * radii, outranking chronology; a seeded cluster's identity *is* its place (`seedIndex`), killing
 * the anchor lottery (a skewed first visit cannot found a shadow cluster beside a place). A named
 * seed covering an endpoint takes it; otherwise assignment is nearest-qualifying-anchor, so an
 * endpoint closer to a distinct organic anchor still goes there. `statedPlaceAt(index)` is the
 * place a location is stated to, or null: it joins that place's seed whatever its distance, and
 * founds no anchor; a place with no seed here leaves it to the radii. A member outside its cluster's
 * circle counts toward no centroid, as `PlaceClusterer.locates` has it. */
export function clusterEndpoints(locations, radiusM, distance, seeds, statedPlaceAt = () => null) {
  const anchors = [];
  const radii = [];
  const members = [];
  // The seeds never change once given, so they are searched through an index and only the anchors
  // founded since are scanned.
  const nearestSeed = seedIndex(seeds);
  for (const seed of seeds) {
    anchors.push(seed.anchor);
    radii.push(seed.radiusM);
    members.push([]);
  }
  // Built on the first stated location: a history the recorder wrote has none.
  let seedOfPlace = null;
  const stated = new Set();
  locations.forEach((location, index) => {
    const placeId = statedPlaceAt(index);
    if (placeId != null) {
      seedOfPlace ??= new Map(seeds.flatMap((seed, i) => (seed.placeId == null ? [] : [[seed.placeId, i]])));
      const statedSeed = seedOfPlace.get(placeId);
      if (statedSeed != null) {
        members[statedSeed].push(index);
        stated.add(index);
        return;
      }
    }
    // Nearest qualifying anchor, scanned inline: this runs per endpoint over the whole history, so
    // all but the handful of anchors in reach are rejected on their coordinates rather than on a
    // distance call.
    const outOfReach = reachBound(location.lat, location.lon, distance);
    let nearest = nearestSeed(location.lat, location.lon, distance, outOfReach) ?? -1;
    if (nearest >= 0 && seeds[nearest].named) {
      members[nearest].push(index);
      return;
    }
    let nearestD = nearest < 0 ? Infinity
      : distance(anchors[nearest].lat, anchors[nearest].lon, location.lat, location.lon);
    // Strictly nearer only: every seed precedes these, and a tie goes to the lower index.
    for (let ci = seeds.length; ci < anchors.length; ci++) {
      const anchor = anchors[ci];
      if (outOfReach(anchor.lat, anchor.lon, radii[ci])) continue;
      const d = distance(anchor.lat, anchor.lon, location.lat, location.lon);
      if (d <= radii[ci] && d < nearestD) {
        nearest = ci;
        nearestD = d;
      }
    }
    if (nearest >= 0) {
      members[nearest].push(index);
    } else {
      anchors.push(location);
      radii.push(radiusM);
      members.push([index]);
    }
  });
  return anchors.map((anchor, ci) => {
    const locs = members[ci].map((i) => locations[i]);
    const placing = locs.filter((l) => distance(anchor.lat, anchor.lon, l.lat, l.lon) <= radii[ci]);
    return {
      anchor,
      // A seed with no member inside its circle keeps its pin as the centroid.
      centroid: placing.length === 0 ? anchor : {
        lat: placing.reduce((sum, l) => sum + l.lat, 0) / placing.length,
        lon: placing.reduce((sum, l) => sum + l.lon, 0) / placing.length,
      },
      memberIndices: members[ci],
      members: locs,
      // Parallel to members: whether each joined by being stated to this cluster's place.
      memberStated: members[ci].map((i) => stated.has(i)),
      radiusM: radii[ci],
      seedIndex: ci < seeds.length ? ci : null,
    };
  });
}

/** The seed claiming a point: among those whose own radius covers it, the nearest named one, else
 * the nearest unnamed one — the app's PlaceClusterer.SeedIndex, with
 * the same answer as a plain scan in index order, ties included. Seeds sorted by latitude, so a
 * point reads only the band its widest radius can reach; pins out of reach inside it cost
 * coordinate arithmetic, not a distance call.
 * @returns {(lat: number, lon: number, distance: Function) => number|null} */
export function seedIndex(seeds) {
  const order = seeds.map((_, i) => i).sort((a, b) => seeds[a].anchor.lat - seeds[b].anchor.lat);
  const lats = order.map((i) => seeds[i].anchor.lat);
  const widest = seeds.reduce((max, s) => Math.max(max, s.radiusM), 0);
  const firstAtOrAbove = (lat) => {
    let low = 0;
    let high = lats.length;
    while (low < high) {
      const mid = (low + high) >>> 1;
      if (lats[mid] < lat) low = mid + 1;
      else high = mid;
    }
    return low;
  };
  return (lat, lon, distance, outOfReach = reachBound(lat, lon, distance)) => {
    if (seeds.length === 0) return null;
    const span = outOfReach.latitudeSpan(widest);
    let best = -1;
    let bestD = Infinity;
    let bestNamed = false;
    for (let k = firstAtOrAbove(lat - span); k < lats.length && lats[k] <= lat + span; k++) {
      const i = order[k];
      const seed = seeds[i];
      if (outOfReach(seed.anchor.lat, seed.anchor.lon, seed.radiusM)) continue;
      const d = distance(seed.anchor.lat, seed.anchor.lon, lat, lon);
      if (d > seed.radiusM) continue;
      const named = Boolean(seed.named);
      if (named !== bestNamed ? named : d < bestD || (d === bestD && i < best)) {
        best = i;
        bestD = d;
        bestNamed = named;
      }
    }
    return best >= 0 ? best : null;
  };
}

/** Derives the timeline's intervals from the tracks.
 * @param tracks ascending by time: {trackId, startedAt, endedAt, start, end, startPlaceId,
 *   endPlaceId, hidesStayBefore, hidesStayAfter} — start/end the first/last *good* point's
 *   {lat, lon}, or null (an unknown endpoint can only produce gaps, as in the app); the place ids
 *   those ends are stated to, or null; whether the user hid the stay on either side.
 * @param nowMs the instant the derivation is "as of" — the viewer passes the backup's export time,
 *   so an open tail stay is open as of the export rather than growing on every page load.
 * @param placePins places as clustering seeds: {anchor: {lat, lon}, radiusM, placeId, named}, in
 *   places-list order, so a cluster's seedIndex identifies its place exactly.
 * @returns {{intervals: object[], clusters: object[], head: object|null}} intervals ascending; a
 *   stay carries `clusterId`, a gap the cluster id of each known side; `head` is where the first
 *   track left from, {beforeTrackId, end, clusterId}, or null where it had no first fix. */
export function deriveStays({
  tracks,
  nowMs,
  params = {},
  distance = metersBetween,
  placePins = [],
}) {
  const p = { ...DEFAULT_PARAMS, ...params };
  // Keyed by which end of which track, never by coordinate: two endpoints at one spot can land in
  // different clusters, each joining the nearest anchor that reaches it.
  const endpoints = [];
  tracks.forEach((track, i) => {
    if (track.start && !(i > 0 && noStopBetween(tracks[i - 1], track))) {
      endpoints.push({ key: endpointKey(track.trackId, true), at: track.start, isStart: true, placeId: track.startPlaceId });
    }
    if (track.end && !(i + 1 < tracks.length && noStopBetween(track, tracks[i + 1]))) {
      endpoints.push({ key: endpointKey(track.trackId, false), at: track.end, isStart: false, placeId: track.endPlaceId });
    }
  });
  const clusters = clusterEndpoints(
    endpoints.map((e) => e.at),
    p.placeRadiusM,
    distance,
    placePins,
    (index) => endpoints[index].placeId,
  );
  const clusterOf = new Map();
  clusters.forEach((cluster, ci) => {
    for (const index of cluster.memberIndices) clusterOf.set(endpoints[index].key, ci);
    // Parallel to members: whether each is a track's start, which the place maps color by.
    cluster.memberStarts = cluster.memberIndices.map((index) => endpoints[index].isStart);
  });

  // Built on the first pair nothing cheaper settles.
  let pinIndex = null;
  const nearestPin = (e) => {
    pinIndex ??= seedIndex(placePins);
    return pinIndex(e.lat, e.lon, distance);
  };

  // Two stated ends are the same place exactly when they are stated to the same one; distance does
  // not enter.
  const samePlace = (a, b, aCluster, bCluster, aPlace, bPlace) => {
    if (aPlace != null && bPlace != null) return aPlace === bPlace;
    if (aCluster != null && aCluster === bCluster) return true;
    if (distance(a.lat, a.lon, b.lat, b.lon) <= p.agreementRadiusM) return true;
    const pinA = nearestPin(a);
    return pinA != null && pinA === nearestPin(b);
  };

  const out = [];
  for (let i = 0; i < tracks.length - 1; i++) {
    const prev = tracks[i];
    const next = tracks[i + 1];
    const gapStart = prev.endedAt;
    const gapEnd = next.startedAt;
    // A clock that stepped backwards between tracks leaves nothing too.
    if (gapEnd < gapStart || noStopBetween(prev, next)) continue;
    const a = prev.end;
    const b = next.start;
    const aCluster = a ? clusterOf.get(endpointKey(prev.trackId, false)) : null;
    const bCluster = b ? clusterOf.get(endpointKey(next.trackId, true)) : null;
    if (!a || !b || !samePlace(a, b, aCluster, bCluster, prev.endPlaceId, next.startPlaceId)) {
      out.push({
        kind: "gap",
        start: gapStart,
        end: gapEnd,
        reason: !a || !b ? "UNKNOWN_ENDPOINT" : "MOVED_UNRECORDED",
        afterTrackId: prev.trackId,
        fromClusterId: aCluster,
        toClusterId: bCluster,
      });
      continue;
    }
    out.push({
      kind: "stay",
      start: gapStart,
      end: gapEnd,
      afterTrackId: prev.trackId,
      clusterId: aCluster,
    });
  }

  const tail = tailStay(tracks[tracks.length - 1], nowMs, clusterOf);
  if (tail) out.push(tail);
  return { intervals: out, clusters, head: headStay(tracks[0], clusterOf) };
}

/** Where the first track left from, until it began: not an interval, since one is known by the
 * track it follows and this follows none. */
function headStay(first, clusterOf) {
  if (!first?.start) return null;
  return {
    beforeTrackId: first.trackId,
    end: first.startedAt,
    clusterId: clusterOf.get(endpointKey(first.trackId, true)),
  };
}

/** The stay after the last finished track: open-ended — where the user was left as of the export
 * instant. The app's two closing cases can't arise from a backup: a track still recording when the
 * file was written isn't in it, and the disarm bound lives on the device (Settings), not in the
 * file — a snapshot attests nothing past its own stamp either way. */
function tailStay(last, nowMs, clusterOf) {
  if (!last) return null;
  const lastEnd = last.end;
  if (!lastEnd) return null;
  const start = last.endedAt;
  if (start > nowMs) return null;
  return {
    kind: "stay",
    start,
    end: null,
    afterTrackId: last.trackId,
    clusterId: clusterOf.get(endpointKey(last.trackId, false)),
  };
}

/** Two tracks with no stop between them: nothing is recorded between the two, and their facing
 * ends are not clustered. Tracks share an instant where a trip entered by hand sits on the edge of
 * the recording it fills. A hidden stay takes the user's statement on both facing ends. */
function noStopBetween(before, after) {
  return before.endedAt === after.startedAt || (before.hidesStayAfter && after.hidesStayBefore);
}

/** The identity an endpoint's cluster is held under — see the map in [deriveStays]. */
function endpointKey(trackId, isStart) {
  return `${trackId}:${isStart ? "start" : "end"}`;
}

/** This stay's length when its own bounds are worth reporting as one, else null. */
export function reportableDurationMs(stay, nowMs) {
  const length = (stay.end ?? nowMs) - stay.start;
  return length >= REPORTABLE_DURATION_MS ? length : null;
}

// --- display helpers -----------------------------------------------------------------------------

/** Midnight opening the local day that contains [ms] — where the timeline's days begin, and the one
 *  place the zone convention lives. */
function startOfLocalDay(ms) {
  const d = new Date(ms);
  d.setHours(0, 0, 0, 0);
  return d.getTime();
}

/** The instant the local day containing [ms] ends — the JS stand-in for the app's ZoneId seam. */
function localNextMidnight(ms) {
  const d = new Date(startOfLocalDay(ms));
  d.setDate(d.getDate() + 1);
  return d.getTime();
}

/**
 * Splits **stays** at midnights so each piece falls inside one calendar day (a 20:00–09:00 stay
 * renders in both days with clamped bounds). An open-ended stay keeps its null end on the final
 * slice. [nextMidnight] is the zone: the default reads the viewer's local one.
 *
 * A **gap** is cut once instead, at the midnight opening the day it ended, matching the app. A stay
 * says something true about each day it covers; a gap says nothing about the days in the middle of
 * it, so those are folded into the departure half and get no row. Its two ends are real though, and
 * each belongs to its own day — so the departure day says when recording stopped and the arrival day
 * says when it resumed.
 *
 * Every piece carries `holdsStart`/`holdsEnd` saying which of its bounds are the interval's own,
 * stamped here because this is the only place that knows. A reader deciding it instead by testing a
 * bound against midnight cannot tell an interval that genuinely begins at 00:00 from one cut there.
 *
 * [clock] is the day boundary read from either side, as one object: the two halves must answer to
 * the same zone or the cut and the day headings disagree, and passing them separately made that a
 * rule a caller had to remember rather than one it cannot break. The app has no equivalent because
 * both of its readings derive from the one `ZoneId` it is handed.
 */
export const LOCAL_CLOCK = { startOfDay: startOfLocalDay, nextMidnight: localNextMidnight };

/** An absence as the two halves the day boundary makes of it — one piece where the whole of it
 *  already sits inside the day it ended on, which is the ordinary short outage. Mirrors the app's
 *  `halvesAtArrivalDay`, stamps included. */
function gapHalves(gap, startOfDay) {
  const arrivalDayStart = startOfDay(gap.end);
  if (arrivalDayStart <= gap.start) return [{ ...gap, holdsStart: true, holdsEnd: true }];
  return [
    { ...gap, end: arrivalDayStart, holdsStart: true, holdsEnd: false },
    { ...gap, start: arrivalDayStart, holdsStart: false, holdsEnd: true },
  ];
}

export function slicePerDay(intervals, nowMs, clock = LOCAL_CLOCK) {
  const out = [];
  for (const interval of intervals) {
    if (interval.kind === "gap") {
      out.push(...gapHalves(interval, clock.startOfDay));
      continue;
    }
    const { nextMidnight } = clock;
    const end = interval.end ?? nowMs;
    let sliceStart = interval.start;
    for (;;) {
      const holdsStart = sliceStart === interval.start;
      const boundary = nextMidnight(sliceStart);
      if (end <= boundary) {
        out.push({ ...interval, start: sliceStart, end: interval.end, holdsStart, holdsEnd: true });
        break;
      }
      out.push({ ...interval, start: sliceStart, end: boundary, holdsStart, holdsEnd: false });
      sliceStart = boundary;
    }
  }
  return out;
}

/** Merges the DESC track list with derived intervals (ASC) into one DESC timeline of
 * {kind: "track"|"stay"|"gap"} items. On a start-time tie the interval sorts newer only when it is
 * open-ended: a closed one ended the instant the track began, so the departing track is newer and
 * the interval sorts between the pair. */
export function interleave(tracks, intervals) {
  const descIntervals = intervals.slice().reverse();
  const out = [];
  let t = 0;
  let v = 0;
  while (t < tracks.length || v < descIntervals.length) {
    const track = tracks[t];
    const interval = descIntervals[v];
    const takeInterval = !!interval && (!track
      || interval.start > track.startedAt
      || (interval.start === track.startedAt && interval.end == null));
    if (takeInterval) {
      out.push(interval);
      v++;
    } else {
      out.push({ kind: "track", track });
      t++;
    }
  }
  return out;
}

/** Which resolved clusters a map should draw, mirroring the app's Places map exactly. Two rules,
 * and they are different rules: a cluster nothing ever stayed at is a *pass-through* — a stray
 * endpoint that only ever produced disagreements — never drawn, existing so a gap's side has
 * something to point at; a cluster below the notable-visit floor is a *rare stop*, drawn only when
 * [showRareStops] asks. A name doesn't exempt one — a place named on the strength of a single
 * visit is exactly the clutter the toggle is asked to clear, and a named cluster with no visits at
 * all (a dropped pin, or one whose stays were deleted) is rarer still. */
export function mapVisiblePlaces(resolved, showRareStops) {
  return resolved.filter((p) => (p.label != null || p.visitCount > 0)
    && (showRareStops || isNotable(p)));
}

/** Resolution of *every* endpoint cluster, indexed by cluster id: stays look up by `clusterId`,
 * gaps by their side cluster ids (whose clusters may have no stays at all — those resolve with a
 * zero visit count). The clustering was seeded by the place pins, so a cluster's seedIndex
 * identifies its place exactly and labels can't silently detach; organic clusters are unnamed.
 * Must run over the UNSLICED stays — after slicePerDay a 3-day stay would count as 3 visits. */
export function resolveClusters(stays, clusters, places) {
  const visits = new Map();
  for (const stay of stays) {
    visits.set(stay.clusterId, (visits.get(stay.clusterId) ?? 0) + 1);
  }
  return clusters.map((cluster, clusterId) => {
    const place = cluster.seedIndex == null ? null : places[cluster.seedIndex] ?? null;
    return {
      // Carried on the row, not just implied by its position: a marker clicked on the map has to
      // find its way back to the cluster after the display filter has dropped most of them.
      clusterId,
      // Flattened from the matched place because that is what every consumer reads (the app's
      // PlaceResolver.ResolvedStay keeps the row and derives these; here there is no row to keep).
      label: place?.label ?? null,
      placeId: place?.id ?? null,
      category: place?.category ?? null,
      visitCount: visits.get(clusterId) ?? 0,
      anchor: cluster.anchor,
      radiusM: cluster.radiusM,
      endpoints: cluster.members.map((at, k) => ({
        lat: at.lat, lon: at.lon, isStart: cluster.memberStarts[k], stated: cluster.memberStated[k],
      })),
    };
  });
}

/** The instant a derivation is "as of". A backup is a snapshot, so that is when it was exported —
 * not today, or an open tail stay would grow on every reload. A file without an export stamp
 * (nothing in the format guarantees one) falls back to the newest track's end: the tail stay is
 * then open at the instant the history stops and measures nothing — the honest reading, since a
 * file that doesn't say when it was written attests nothing past its last fix. */
export function derivationInstant(exportedAt, tracks) {
  if (exportedAt != null) return exportedAt;
  return tracks.reduce((newest, t) => Math.max(newest, t.endedAt ?? 0), 0);
}
