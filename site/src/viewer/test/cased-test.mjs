// The cased line's strokes and zoom bands, case for case against the app's CasedLineTest.
// Run: node site/src/viewer/test/cased-test.mjs
import assert from "node:assert/strict";
import { casedLine, casedStrokes, bandLine, PENS } from "../js/cased.js";

const [BORDER, BAND, COLOR] = PENS;
/** Close enough that a meter-long leg is wider on screen than the casing. */
const CLOSE = 20;
const STEP = 0.0001;
const RED = "#ff0000";
const GREEN = "#00ff00";
const BLUE = "#0000ff";

const has = (fixes, fix) => fix >= fixes[0] && fix <= fixes[1];
const oneColor = () => [RED];
const colorStrokes = (lines) => casedStrokes(lines, CLOSE).filter((s) => s.pen === COLOR);

/** Fixes from a neutral origin as [lon, lat], one leg per [heading, steps], the heading in degrees
 * counterclockwise from east. */
function walkLegs(legs) {
  let lat = 0;
  let lon = 0;
  const fixes = [[lon, lat]];
  for (const [heading, steps] of legs) {
    lat += steps * STEP * Math.sin(heading * Math.PI / 180);
    lon += steps * STEP * Math.cos(heading * Math.PI / 180);
    fixes.push([lon, lat]);
  }
  return fixes;
}

const walk = (...headings) => walkLegs(headings.map((h) => [h, 1]));
const repeat = (n, leg) => Array.from({ length: n }, () => leg);

/** Leg 24→25 crosses leg 1→2. */
const triangle = () => walk(...Array(10).fill(0), ...Array(6).fill(110), ...Array(10).fill(220));

function assertCasedBeforeColored(strokes, of, drawn) {
  const at = (pen) => strokes.flatMap((s, i) => (s.pen === pen && of(s) ? [i] : []));
  assert.ok(Math.max(...at(BORDER)) < Math.min(...at(BAND)), `${drawn}: borders under bands`);
  assert.ok(Math.max(...at(BAND)) < Math.min(...at(COLOR)), `${drawn}: bands under colors`);
}

function assertEachMeetingCased(strokes) {
  const colors = strokes.filter((s) => s.pen === COLOR);
  for (let k = 1; k < colors.length; k++) {
    const pair = [colors[k - 1], colors[k]];
    const of = (s) => pair.some((p) => p.line === s.line && p.fixes[0] === s.fixes[0] && p.fixes[1] === s.fixes[1]);
    assertCasedBeforeColored(strokes, of, `${pair[0].fixes} and ${pair[1].fixes}`);
  }
}

// A run turning less than a quarter circle is one stretch.
{
  const line = casedLine(walk(0, 10, 20, 30, 40, 50, 60, 70, 80), oneColor());
  assert.deepEqual(colorStrokes([line]).map((s) => s.fixes), [[0, 9]]);
}

// A run is cut where it has turned a quarter circle, both stretches keeping that fix.
{
  const line = casedLine(walk(0, 40, 80, 120, 160), oneColor());
  assert.deepEqual(colorStrokes([line]).map((s) => s.fixes), [[0, 3], [3, 5]]);
}

// Where the line folds back on itself, the return is drawn over the way out, casing and all.
{
  const line = casedLine(walkLegs([...repeat(5, [0, 0.1]), ...repeat(5, [175, 0.1])]), oneColor());
  const strokes = casedStrokes([line], CLOSE);
  const out = strokes.findIndex((s) => s.pen === COLOR && has(s.fixes, 0));
  const back = strokes.findIndex((s) => s.pen === BORDER && has(s.fixes, 10));
  assert.ok(back > out);
}

// A fold narrower than the casing at the next band's zoom is no fold.
{
  const line = casedLine(walkLegs([...repeat(5, [0, 0.1]), ...repeat(5, [175, 0.1])]), oneColor());
  assert.deepEqual(casedStrokes([line], 14).filter((s) => s.pen === COLOR).map((s) => s.fixes), [[0, 10]]);
}

// A leg shorter than the band's casing but wider than the next band's turns two corners, not a fold.
{
  const line = casedLine(walkLegs([...repeat(3, [90, 1]), [0, 0.3], ...repeat(3, [270, 1])]), oneColor());
  assertEachMeetingCased(casedStrokes([line], 16));
}

// A stop's flicker of colors is drawn as one piece, no casing across it.
{
  const stop = Array.from({ length: 6 }, (_, i) => [i % 2 === 0 ? 90 : 270, 0.01]);
  const path = walkLegs([...repeat(3, [0, 1]), ...stop, ...repeat(3, [0, 1])]);
  const colors = Array.from({ length: 13 }, (_, i) => (i < 4 || i > 9 ? RED : i % 2 === 0 ? GREEN : BLUE));
  const strokes = casedStrokes([casedLine(path, colors)], 16);
  const inStop = strokes.filter((s) => s.fixes[0] >= 3 && s.fixes[1] <= 9).map((s) => s.fixes.join());
  assert.ok(inStop.length > 0);
  assertCasedBeforeColored(strokes, (s) => inStop.includes(s.fixes.join()), "the stop");
}

// A band draws a straight run as its two ends.
{
  const path = walkLegs(repeat(10, [0, 0.1]));
  assert.deepEqual(bandLine(casedLine(path, oneColor()), 16).coordinates, [0, 10].map((i) => path[i]));
}

// A band keeps the fix a straight line changes color at.
{
  const path = walkLegs(repeat(10, [0, 0.1]));
  const colors = Array.from({ length: 11 }, (_, i) => (i <= 5 ? RED : BLUE));
  const drawn = bandLine(casedLine(path, colors), 16);
  assert.deepEqual(drawn.coordinates, [0, 5, 10].map((i) => path[i]));
  assert.deepEqual([0, 1, 2].map((i) => drawn.color(i)), [RED, RED, BLUE]);
}

// A band keeps a sharp corner's fix, dropping the near fix before it instead.
{
  const path = walkLegs([...repeat(3, [0, 1]), [0, 0.3], ...repeat(3, [170, 1])]);
  assert.deepEqual(bandLine(casedLine(path, oneColor()), 16).coordinates, [0, 4, 7].map((i) => path[i]));
}

// A band keeps a jog whose legs are shorter than half the casing.
{
  const path = walkLegs([...repeat(3, [0, 1]), [135, 0.33], ...repeat(3, [180, 1])]);
  assert.deepEqual(bandLine(casedLine(path, oneColor()), 16).coordinates, [0, 3, 4, 7].map((i) => path[i]));
}

// A band draws a stop within its tolerance from its first fix to its last.
{
  const path = walkLegs(Array.from({ length: 6 }, (_, i) => [i % 2 === 0 ? 90 : 270, 0.01]));
  assert.deepEqual(bandLine(casedLine(path, oneColor()), 16).coordinates, [0, 6].map((i) => path[i]));
}

// Where the track crosses itself, the later pass is drawn over the earlier one.
{
  const strokes = casedStrokes([casedLine(triangle(), oneColor())], CLOSE);
  const earlier = strokes.findIndex((s) => s.pen === COLOR && has(s.fixes, 1));
  const later = strokes.findIndex((s) => s.pen === BAND && has(s.fixes, 25));
  assert.ok(earlier >= 0 && later > earlier);
}

// Where two stretches meet, both casings are down before either color.
{
  const colors = Array.from({ length: 11 }, (_, i) => (i <= 3 ? RED : i <= 6 ? GREEN : BLUE));
  assertEachMeetingCased(casedStrokes([casedLine(walk(...Array(10).fill(0)), colors)], CLOSE));
}

// A trip's parts are one sequence, the later part over the earlier where they cross.
{
  const path = triangle();
  const parts = [casedLine(path.slice(0, 17), oneColor()), casedLine(path.slice(16, 27), oneColor())];
  const strokes = casedStrokes(parts, CLOSE);
  const earlier = strokes.findIndex((s) => s.line === 0 && s.pen === COLOR && has(s.fixes, 1));
  const later = strokes.findIndex((s) => s.line === 1 && s.pen === BAND && has(s.fixes, 25 - 16));
  assert.ok(earlier >= 0 && later > earlier);
  assertEachMeetingCased(strokes);
}

// A dashed line keeps a solid casing, only its color dashed.
{
  const strokes = casedStrokes([casedLine(walk(0, 0), oneColor(), true)], CLOSE);
  assert.deepEqual(strokes.filter((s) => s.dashed).map((s) => s.pen), [COLOR]);
}

console.log("cased: all passed");
