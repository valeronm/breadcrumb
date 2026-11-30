// The app's place reveal (ui/map/PlaceReveal.kt), ported line for line and held to its
// PlaceRevealTest by test/reveal-test.mjs. Sizes are CSS px, which on a 512-unit tile are the app's dp.

export const REVEAL_ALL_ZOOM = 18;

/** The whole zoom a pin gains its glyph at, and the pin ramp's middle stop. */
export const GLYPH_ZOOM = 9;

function ramp(stops) {
  return {
    stops,
    at(zoom) {
      const upper = stops.findIndex(([z]) => z >= zoom);
      if (upper === -1) return stops.at(-1)[1];
      if (upper === 0) return stops[0][1];
      const [z0, s0] = stops[upper - 1];
      const [z1, s1] = stops[upper];
      return s0 + (s1 - s0) * (zoom - z0) / (z1 - z0);
    },
  };
}

/** The pin's smallest scale, and the scale of the disc a named place shows as before its pin has room. */
const PIN_MIN_SCALE = 0.4;

// The pin shrinks harder than the dot: a wide view asks where places are, not which is which, and
// the dots stay visible as a density without catching the pin up.
export const PIN_SCALE = ramp([[8, PIN_MIN_SCALE], [GLYPH_ZOOM, 0.76], [12, 1]]);
export const DOT_SCALE = ramp([[8, 0.65], [GLYPH_ZOOM, 0.8], [12, 1]]);

/** A full-size pin's halo: the app's 18 dp base at its 1.55 maximum, to 11/24 of the drawable. */
export const PIN_RADIUS = 18 * 1.55 * 11 / 24;

/** How far the unnamed diamond's white halo reaches, in its 12 px image. */
const DOT_RADIUS = 12 * 11 / 24;

/** How far a speck reaches: small enough that a cluster of them reads as a density, not as markers to tap. */
const SPECK_RADIUS = 2.5;

const MARKER_GAP = 2;

export const pinRadius = (zoom) => PIN_RADIUS * PIN_SCALE.at(zoom);

/** A pin place's dot is its pin's disc at the pin's smallest scale. */
export const dotScaleAt = (zoom, pin) => (pin ? PIN_MIN_SCALE : DOT_SCALE.at(zoom));

export const dotRadius = (zoom, pin) => (pin ? PIN_RADIUS : DOT_RADIUS) * dotScaleAt(zoom, pin);

/** The scale that draws a place's dot image as a speck, the same size whichever image that is. */
export const speckScale = (pin) => SPECK_RADIUS / (pin ? PIN_RADIUS : DOT_RADIUS);

const NOT_YET = -1;

/**
 * When each of [ranked] (`{lat, lon, shows}`, shows being "dot", "pin" or "always-pin") shows: from
 * the widest zoom inward, a place takes its pin, or failing that its dot, at the first zoom where it
 * clears every marker already shown there. Nothing shown is ever taken back, so zooming in only
 * promotes specks to dots and dots to pins. Zooms are whole, as the map samples a layout property
 * only at whole zooms. Returns `{dotZoom, pinZoom}` per place, pinZoom null for one that never pins.
 */
export function revealZooms(ranked) {
  const n = ranked.length;
  const planeX = ranked.map((p) => worldX(p.lon));
  const planeY = ranked.map((p) => worldY(p.lat));
  const always = ranked.map((p) => p.shows === "always-pin");
  const pin = ranked.map((p) => p.shows !== "dot");
  const dotZoom = always.map((a) => (a ? 0 : NOT_YET));
  const pinZoom = always.map((a) => (a ? 0 : NOT_YET));

  const shownRadius = (i, zoom) => {
    if (pinZoom[i] !== NOT_YET) return pinRadius(zoom);
    if (dotZoom[i] !== NOT_YET) return dotRadius(zoom, pin[i]);
    return null;
  };

  for (let zoom = 0; zoom <= REVEAL_ALL_ZOOM; zoom++) {
    const scale = 2 ** zoom;
    const pinR = pinRadius(zoom);
    const largest = Math.max(pinR, dotRadius(zoom, false));
    const shown = shownMarkers(n, 2 * largest + MARKER_GAP);
    for (let i = 0; i < n; i++) {
      const r = shownRadius(i, zoom);
      if (r != null) shown.add(i, planeX[i] * scale, planeY[i] * scale, r);
    }
    const everyone = zoom === REVEAL_ALL_ZOOM;
    for (let i = 0; i < n; i++) {
      if (pinZoom[i] !== NOT_YET) continue;
      const x = planeX[i] * scale;
      const y = planeY[i] * scale;
      const dotR = dotRadius(zoom, pin[i]);
      if (pin[i] && (everyone || shown.clears(i, x, y, pinR))) {
        pinZoom[i] = zoom;
        if (dotZoom[i] === NOT_YET) dotZoom[i] = zoom;
        shown.add(i, x, y, pinR);
      } else if (dotZoom[i] === NOT_YET && (everyone || shown.clears(i, x, y, dotR))) {
        dotZoom[i] = zoom;
        shown.add(i, x, y, dotR);
      }
    }
  }
  return ranked.map((_, i) => ({ dotZoom: dotZoom[i], pinZoom: pinZoom[i] === NOT_YET ? null : pinZoom[i] }));
}

/**
 * The markers shown at one zoom, bucketed in square cells no narrower than two of the largest
 * markers and a gap, so whatever a marker could touch lies in its own cell or the eight around it. A
 * place added again, as when its dot becomes its pin, replaces what it had.
 */
function shownMarkers(n, cell) {
  const cells = new Map();
  const xs = new Float64Array(n);
  const ys = new Float64Array(n);
  const radii = new Float64Array(n).fill(NaN);
  const key = (column, row) => `${column},${row}`;
  return {
    add(i, x, y, radius) {
      if (Number.isNaN(radii[i])) {
        const k = key(Math.floor(x / cell), Math.floor(y / cell));
        if (!cells.has(k)) cells.set(k, []);
        cells.get(k).push(i);
      }
      xs[i] = x;
      ys[i] = y;
      radii[i] = radius;
    },
    clears(i, x, y, radius) {
      const column = Math.floor(x / cell);
      const row = Math.floor(y / cell);
      for (let dc = -1; dc <= 1; dc++) {
        for (let dr = -1; dr <= 1; dr++) {
          for (const j of cells.get(key(column + dc, row + dr)) ?? []) {
            if (j !== i && Math.hypot(x - xs[j], y - ys[j]) < radius + radii[j] + MARKER_GAP) return false;
          }
        }
      }
      return true;
    },
  };
}

const WORLD = 512;
const worldX = (lon) => (lon + 180) / 360 * WORLD;
/** Grows northward, unlike a screen's y. */
const worldY = (lat) => Math.log(Math.tan(Math.PI / 4 + lat * Math.PI / 360)) / (2 * Math.PI) * WORLD;
