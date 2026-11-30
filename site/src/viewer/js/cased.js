// The app's cased line (ui/map/CasedLine.kt), ported line for line and held to its CasedLineTest by
// test/cased-test.mjs. Widths are CSS px, which on a 512-unit tile are the app's dp.

import { worldX, worldY } from "./geo.js";

/** Widest first: each pen covers the one before it but for a rim on either side. */
export const PENS = [
  { width: 6.5, color: "#000000" },
  { width: 5, color: "#ffffff" },
  { width: 3, color: null },
];
const COLOR_PEN = PENS[2];

/** Each band runs up to the next: a line cut for a closer view draws its small folds and loops as
 * rings at a farther one. */
export const CASED_ZOOMS = [0, 2, 4, 6, 8, 10, 12, 14, 16, 18, 20];

/** A turn past which two stretches meeting at a fix lie over each other for more than their caps. */
const FOLD_TURN = 2 * Math.PI / 3;

/** A share of the casing's width at the band's lowest zoom. */
const BAND_TOLERANCE = 0.0625;

/**
 * A line drawn with a casing: its `[lon, lat]` fixes; for the leg arriving at each, its color, or
 * one color for the whole line; and whether its writer implied the motion. It is drawn in `runs`,
 * inclusive `[first, last]` ranges of its fixes cut where the color changes, the boundary fix
 * shared so the line stays unbroken.
 */
export function casedLine(coordinates, colors, unmeasured = false) {
  const x = coordinates.map(([lon]) => worldX(lon));
  const y = coordinates.map(([, lat]) => worldY(lat));
  return projectedLine(coordinates, colors, unmeasured, x, y);
}

function projectedLine(coordinates, colors, unmeasured, x, y) {
  const color = (fix) => colors[colors.length === 1 ? 0 : fix];
  const line = { coordinates, colors, unmeasured, x, y, color };
  line.runs = lineRuns(line);
  return line;
}

function lineRuns(line) {
  const count = line.coordinates.length;
  const runs = [];
  const add = (first, untilExclusive) => {
    if (untilExclusive - first >= 2) runs.push([first, untilExclusive - 1]);
  };
  let from = 0;
  // A fix's color is its arriving leg's, so a run's color is the one at its last index.
  for (let arrival = 2; arrival < count; arrival++) {
    if (line.color(arrival) !== line.color(arrival - 1)) {
      add(from, arrival);
      from = arrival - 1;
    }
  }
  add(from, count);
  return runs;
}

/**
 * Every stroke [lines] are drawn with, in drawing order, as `{line, fixes, pen, color, dashed}`:
 * line by line and stretch by stretch, so where a track crosses itself, or a later part crosses an
 * earlier one, the later pass covers the earlier one casing and all.
 *
 * Stretches are ordered in pieces, each reaching at least the casing's width at [zoom] from where it
 * starts: anything narrower draws as a ring across the line rather than as one pass over another. A
 * stop's flicker of colors is one piece. [zoom] is the lowest the strokes are drawn at. A turn is
 * read only between fixes the casing's width apart at the next band's zoom, the closest the strokes
 * are drawn at.
 *
 * A piece's band is drawn after the next piece's border, and its color after the next piece's band,
 * so where two pieces meet a color change shows no ring of casing across the line. No order also
 * lets a piece fully cover the one two before it: its border is drawn under that piece's color.
 * Where the line turns back on itself ([FOLD_TURN]), two stretches overlap beyond their meeting fix,
 * and the later one starts a piece drawn after every stroke before it.
 *
 * A dashed line's casing is drawn solid and in order, and only its color is dashed.
 */
export function casedStrokes(lines, zoom) {
  const casing = casingAt(zoom);
  const shortestLeg = casingAt(CASED_ZOOMS.find((z) => z > zoom) ?? zoom);
  const stretches = lines.flatMap((line, index) => line.runs.flatMap((run) => stretchesOf(index, line, run, shortestLeg)));
  const strokes = [];
  const order = [];
  let step = 0;
  // Where the open piece starts on the map's plane; NaN while none is open.
  let pieceX = NaN;
  let pieceY = NaN;
  stretches.forEach((stretch, k) => {
    const line = lines[stretch.line];
    const [first, last] = stretch.fixes;
    const folds = k > 0 && turn(stretches[k - 1].exit, stretch.entry) >= FOLD_TURN;
    if (folds) {
      step += PENS.length;
    } else if (k > 0 && Number.isNaN(pieceX)) {
      step++;
    }
    if (folds || Number.isNaN(pieceX)) {
      pieceX = line.x[first];
      pieceY = line.y[first];
    }
    if (reaches(line, stretch.fixes, pieceX, pieceY, casing)) {
      pieceX = NaN;
      pieceY = NaN;
    }
    PENS.forEach((pen, ordinal) => {
      order.push([PENS.length * (step + ordinal) + ordinal, strokes.length]);
      strokes.push({
        line: stretch.line,
        fixes: stretch.fixes,
        pen,
        color: pen.color ?? line.color(last),
        dashed: pen === COLOR_PEN && line.unmeasured,
      });
    });
  });
  order.sort((a, b) => a[0] - b[0] || a[1] - b[1]);
  return order.map(([, index]) => strokes[index]);
}

function reaches(line, [first, last], fromX, fromY, distance) {
  for (let i = first; i <= last; i++) {
    if (squaredLength(line.x[i] - fromX, line.y[i] - fromY) >= distance * distance) return true;
  }
  return false;
}

/**
 * [line] as a zoom band draws it at [zoom] and closer: each run kept to both its ends and the fixes
 * it needs to stay within [BAND_TOLERANCE] casing widths of its path.
 */
export function bandLine(line, zoom) {
  const tolerance = casingAt(zoom) * BAND_TOLERANCE;
  const cut = new Array(line.coordinates.length).fill(true);
  for (const run of line.runs) keepSimplified(line, run, tolerance, cut);
  const kept = [];
  cut.forEach((c, fix) => c || kept.push(fix));
  if (kept.length === cut.length) return line;
  const colors = line.colors.length === 1 ? line.colors : kept.map((fix) => line.colors[fix]);
  return projectedLine(kept.map((fix) => line.coordinates[fix]), colors, line.unmeasured, kept.map((fix) => line.x[fix]), kept.map((fix) => line.y[fix]));
}

/** Douglas–Peucker over one run, clearing in [cut] the fixes it keeps. */
function keepSimplified(line, [first, last], tolerance, cut) {
  cut[first] = false;
  cut[last] = false;
  // A stack rather than recursion: a run can hold tens of thousands of fixes.
  const pending = [first, last];
  while (pending.length > 0) {
    const b = pending.pop();
    const a = pending.pop();
    const ax = line.x[a];
    const ay = line.y[a];
    const dx = line.x[b] - ax;
    const dy = line.y[b] - ay;
    const length = squaredLength(dx, dy);
    const inverse = length === 0 ? 0 : 1 / length;
    let farthest = -1;
    let farthestSquared = tolerance * tolerance;
    for (let i = a + 1; i < b; i++) {
      const px = line.x[i] - ax;
      const py = line.y[i] - ay;
      const along = Math.min(1, Math.max(0, (px * dx + py * dy) * inverse));
      const squared = squaredLength(along * dx - px, along * dy - py);
      if (squared > farthestSquared) {
        farthest = i;
        farthestSquared = squared;
      }
    }
    if (farthest < 0) continue;
    cut[farthest] = false;
    pending.push(a, farthest, farthest, b);
  }
}

/**
 * [run] cut wherever it has turned a quarter circle, the stretches either side sharing the fix, as
 * `{line, fixes, entry, exit}` with the headings of the first and last legs: NaN where every leg has
 * no length. A stretch turning less than a half circle cannot cross itself, and one held under a
 * quarter cannot cross its neighbor but across a sharp corner. A heading is read between fixes at
 * least [shortestLeg] apart.
 */
function stretchesOf(index, line, [first, last], shortestLeg) {
  const stretches = [];
  let start = first;
  let anchor = first;
  let entry = NaN;
  let heading = NaN;
  let turned = 0;
  for (let i = first + 1; i <= last; i++) {
    if (squaredLength(line.x[i] - line.x[anchor], line.y[i] - line.y[anchor]) < shortestLeg * shortestLeg) continue;
    const next = Math.atan2(line.y[i] - line.y[anchor], line.x[i] - line.x[anchor]);
    if (Number.isNaN(heading)) {
      entry = next;
    } else {
      turned += turn(heading, next);
      if (turned >= Math.PI / 2) {
        stretches.push({ line: index, fixes: [start, anchor], entry, exit: heading });
        start = anchor;
        entry = next;
        turned = 0;
      }
    }
    heading = next;
    anchor = i;
  }
  stretches.push({ line: index, fixes: [start, last], entry, exit: heading });
  return stretches;
}

/** The angle between two headings, from 0 to a half circle. */
function turn(from, to) {
  const full = 2 * Math.PI;
  const d = to - from;
  return Math.abs(d - full * Math.round(d / full));
}

const squaredLength = (dx, dy) => dx * dx + dy * dy;

const casingAt = (zoom) => PENS[0].width / 2 ** zoom;
