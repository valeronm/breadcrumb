// The place reveal, case for case against the app's PlaceRevealTest.
// Run: node site/src/viewer/test/reveal-test.mjs
import assert from "node:assert/strict";
import { revealZooms, pinRadius, dotRadius, REVEAL_ALL_ZOOM } from "../js/reveal.js";

const named = (lat, lon) => ({ lat, lon, shows: "pin" });
const unnamed = (lat, lon) => ({ lat, lon, shows: "dot" });

// A lone place shows as its pin from the widest zoom.
assert.deepEqual(revealZooms([named(0, 0)]), [{ dotZoom: 0, pinZoom: 0 }]);

// Of two places on top of each other at a wide zoom, the first ranked shows first.
{
  const [first, second] = revealZooms([named(0, 0), named(0, 0.001)]);
  assert.equal(first.pinZoom, 0);
  assert.ok(second.dotZoom > 0, "second shows later");
  assert.ok(second.pinZoom > second.dotZoom, "second's pin waits for more room than its dot");
}

// No two markers drawn at one zoom overlap, up to the zoom where every place shows.
{
  let seed = 7;
  const random = () => {
    seed = (seed * 1103515245 + 12345) % 2 ** 31;
    return seed / 2 ** 31;
  };
  const places = Array.from({ length: 400 }, () => ({
    lat: random() * 0.1 - 0.05,
    lon: random() * 0.1 - 0.05,
    shows: random() < 1 / 3 ? "pin" : "dot",
  }));
  const reveals = revealZooms(places);
  for (let zoom = 0; zoom < REVEAL_ALL_ZOOM; zoom++) {
    const drawn = [];
    places.forEach((p, i) => {
      const r = drawnRadius(p, reveals[i], zoom);
      if (r != null) drawn.push([i, r]);
    });
    for (let a = 0; a < drawn.length; a++) {
      for (let b = a + 1; b < drawn.length; b++) {
        const [i, ri] = drawn[a];
        const [j, rj] = drawn[b];
        assert.ok(distancePx(places[i], places[j], zoom) >= ri + rj, `places ${i} and ${j} overlap at zoom ${zoom}`);
      }
    }
  }
}

// A place that must keep its pin has it from the widest zoom, even over another such place.
{
  const [first, second, other] = revealZooms([
    { lat: 0, lon: 0, shows: "always-pin" },
    { lat: 0, lon: 0, shows: "always-pin" },
    named(0, 0.0001),
  ]);
  assert.deepEqual(first, { dotZoom: 0, pinZoom: 0 });
  assert.deepEqual(second, { dotZoom: 0, pinZoom: 0 });
  assert.ok(other.dotZoom > 0, "the other waits for room");
}

// Every place shows by the last zoom, named ones as pins.
{
  const crowded = Array.from({ length: 50 }, (_, i) => (i % 2 === 0 ? named(0, 0) : unnamed(0, 0)));
  revealZooms(crowded).forEach((reveal, i) => {
    assert.ok(reveal.dotZoom <= REVEAL_ALL_ZOOM);
    if (crowded[i].shows === "pin") assert.ok(reveal.pinZoom <= REVEAL_ALL_ZOOM);
    else assert.equal(reveal.pinZoom, null);
  });
}

function drawnRadius(place, reveal, zoom) {
  if (reveal.pinZoom != null && zoom >= reveal.pinZoom) return pinRadius(zoom);
  if (zoom >= reveal.dotZoom) return dotRadius(zoom, place.shows !== "dot");
  return null;
}

function distancePx(a, b, zoom) {
  const world = 512 * 2 ** zoom;
  const x = (p) => (p.lon + 180) / 360 * world;
  const y = (p) => {
    const phi = p.lat * Math.PI / 180;
    return (1 - Math.log(Math.tan(phi) + 1 / Math.cos(phi)) / Math.PI) / 2 * world;
  };
  return Math.hypot(x(a) - x(b), y(a) - y(b));
}

console.log("reveal: all passed");
