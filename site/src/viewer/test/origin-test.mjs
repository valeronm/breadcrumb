// Which writers imply a track's motion, as the app's TrackOrigin.impliesMotion decides it.
// Run: node site/src/viewer/test/origin-test.mjs
import assert from "node:assert/strict";
import { impliesMotion } from "../js/origin.js";
import { convertTrack, indexFields } from "../js/convert.js";

// A track typed into the add-trip form or read from Google Timeline implies its motion.
assert.equal(impliesMotion("manual"), true);
assert.equal(impliesMotion("google_timeline"), true);

// The recorder's own fixes and a shared GPX file measure it.
assert.equal(impliesMotion("recorded"), false);
assert.equal(impliesMotion("imported"), false);

// A code this viewer doesn't know, or none, reads as measured.
assert.equal(impliesMotion("from_a_newer_app"), false);
assert.equal(impliesMotion(null), false);

// The stored row keeps the writer's code as the backup gives it, and null for a track without one.
{
  const row = (source) => convertTrack({ id: 1, source, points: [] }, indexFields(["timestamp", "lat", "lon"])).row;
  assert.equal(row("google_timeline").source, "google_timeline");
  assert.equal(row(undefined).source, null);
}

console.log("origin: all passed");
