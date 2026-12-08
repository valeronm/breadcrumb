// The place pin as the app's map draws it (ui/MarkerImages.kt): a white halo, a fill saying what
// the place is for, the category's white glyph inside it, and a soft shadow lifting it off the
// basemap. Drawn on a canvas because the fill varies per category. Browser-only — it reads the
// page's glyph sprite — so map.js calls it at style load and nothing imports it under node.

import { categoryPinColor, categoryIcon, CATEGORY_CODES, UNTAGGED_PIN_COLOR } from "./discs.js";
import { PIN_RADIUS } from "./reveal.js";

// Geometry as fractions of the pin, in the 24-unit viewport the app's drawable used. The halo is
// the thinnest ring that still separates a pin from the basemap; the glyph's box is wider than the
// fill looks to allow because a Material icon carries its own padding inside its viewport.
const PIN_SIZE = 28;
const HALO_RADIUS = 11 / 24;
const FILL_RADIUS = 9 / 24;
const GLYPH_BOX = 12 / 24;
// The shadow a map's subject carries: blur, drop and ink, scaled with the pin.
const SHADOW_BLUR = 4;
const SHADOW_DROP = 2.3;
const SHADOW_ALPHA = 90 / 255;
const PAD = Math.ceil(SHADOW_BLUR * 2 + SHADOW_DROP);

export const pinImageId = (code, glyphed) =>
  `pin-${categoryPinColor(code) ? code : "untagged"}-${glyphed ? "glyph" : "disc"}`;

export const DIAMOND_IMAGE = "place-diamond";
export const PIN_ROOM_IMAGE = "place-pin-room";
export const endpointImageId = (isStart, stated) =>
  `place-endpoint-${isStart ? "start" : "end"}${stated ? "-stated" : ""}`;

let drawn = null;

/** The whole pin set, with the place images no theme changes, drawn once: a style load takes it
 * from here, and the first call can run while the style is still in flight. */
export function pinImages() {
  if (drawn) return drawn;
  const ratio = Math.min(window.devicePixelRatio || 1, 3);
  drawn = { ratio, images: [] };
  for (const code of [null, ...CATEGORY_CODES]) {
    const fill = categoryPinColor(code) ?? UNTAGGED_PIN_COLOR;
    for (const glyphed of [false, true]) {
      drawn.images.push([pinImageId(code, glyphed), pinImage(fill, glyphed ? categoryIcon(code) : null, ratio)]);
    }
  }
  // Empty and the size of a full-size pin's halo, the room names give way to.
  const room = Math.max(1, Math.round(2 * PIN_RADIUS * ratio));
  drawn.images.push([PIN_ROOM_IMAGE, new ImageData(room, room)]);
  for (const isStart of [true, false]) {
    for (const stated of [false, true]) {
      drawn.images.push([endpointImageId(isStart, stated), endpointImage(isStart, stated, ratio)]);
    }
  }
  return drawn;
}

/** Images are not stylesheet state, so every style load starts without them. */
export function addPinImages(map) {
  const { ratio, images } = pinImages();
  for (const [id, image] of images) map.addImage(id, image, { pixelRatio: ratio });
}

/** The unnamed place's hollow diamond (the app's ic_marker_unnamed) in [fill], the theme's, so
 * drawn per style load. */
export function addDiamondImage(map, fill) {
  const { ratio } = pinImages();
  map.addImage(DIAMOND_IMAGE, diamondImage(fill, ratio), { pixelRatio: ratio });
}

function drawImage(size, ratio, draw) {
  const canvas = document.createElement("canvas");
  canvas.width = size * ratio;
  canvas.height = size * ratio;
  const ctx = canvas.getContext("2d");
  ctx.scale(ratio, ratio);
  draw(ctx);
  return ctx.getImageData(0, 0, canvas.width, canvas.height);
}

// A place's track ends as the app draws them (ic_marker_start, ic_marker_end and their
// ic_marker_assigned_ rings): a 12 px image of a 24-unit viewport, a dot in a white halo, green where
// a track started and red where one ended, and an end stated to the place as a ring of that color.
// The shadow is the lighter one the app gives evidence, under the subject's.
const ENDPOINT_SIZE = 12;
const START_GREEN = "#2E7D32";
const END_RED = "#C62828";
const EVIDENCE_BLUR = 1.5;
const EVIDENCE_DROP = 1;
const EVIDENCE_ALPHA = 60 / 255;
const ENDPOINT_PAD = Math.ceil(EVIDENCE_BLUR * 2 + EVIDENCE_DROP);

function endpointImage(isStart, stated, ratio) {
  const size = ENDPOINT_SIZE + ENDPOINT_PAD * 2;
  return drawImage(size, ratio, (ctx) => {
    const center = size / 2;
    const unit = ENDPOINT_SIZE / 24;
    ctx.shadowColor = `rgba(0, 0, 0, ${EVIDENCE_ALPHA})`;
    ctx.shadowBlur = EVIDENCE_BLUR;
    ctx.shadowOffsetY = EVIDENCE_DROP;
    ctx.fillStyle = "white";
    circle(ctx, center, 11 * unit);
    ctx.shadowColor = "transparent";
    ctx.fillStyle = isStart ? START_GREEN : END_RED;
    ctx.beginPath();
    ctx.arc(center, center, 8 * unit, 0, Math.PI * 2);
    if (stated) ctx.arc(center, center, 4 * unit, 0, Math.PI * 2);
    ctx.fill("evenodd");
  });
}

// The diamond's 12 px image draws a 24-unit viewport: a white halo stroked round the outline, and
// the outline less its middle in the fill.
const DIAMOND_SIZE = 12;
const DIAMOND = "M12,3.5 L20.5,12 L12,20.5 L3.5,12 Z";
const DIAMOND_HOLE = "M12,8 L16,12 L12,16 L8,12 Z";

function diamondImage(fill, ratio) {
  return drawImage(DIAMOND_SIZE, ratio, (ctx) => {
    ctx.scale(DIAMOND_SIZE / 24, DIAMOND_SIZE / 24);
    const outline = new Path2D(DIAMOND);
    ctx.fillStyle = "white";
    ctx.strokeStyle = "white";
    ctx.lineWidth = 5;
    ctx.lineJoin = "round";
    ctx.fill(outline);
    ctx.stroke(outline);
    const hollow = new Path2D(DIAMOND);
    hollow.addPath(new Path2D(DIAMOND_HOLE));
    ctx.fillStyle = fill;
    ctx.fill(hollow, "evenodd");
  });
}

function pinImage(fill, iconName, ratio) {
  const size = PIN_SIZE + PAD * 2;
  return drawImage(size, ratio, (ctx) => {
    const center = size / 2;
    ctx.shadowColor = `rgba(0, 0, 0, ${SHADOW_ALPHA})`;
    ctx.shadowBlur = SHADOW_BLUR;
    ctx.shadowOffsetY = SHADOW_DROP;
    ctx.fillStyle = "white";
    circle(ctx, center, PIN_SIZE * HALO_RADIUS);
    ctx.shadowColor = "transparent";
    ctx.fillStyle = fill;
    circle(ctx, center, PIN_SIZE * FILL_RADIUS);
    if (iconName) {
      const box = PIN_SIZE * GLYPH_BOX;
      ctx.save();
      ctx.translate(center - box / 2, center - box / 2);
      ctx.scale(box / 24, box / 24);
      ctx.fillStyle = "white";
      for (const path of glyphPaths(iconName)) ctx.fill(path);
      ctx.restore();
    }
  });
}

function circle(ctx, center, radius) {
  ctx.beginPath();
  ctx.arc(center, center, radius, 0, Math.PI * 2);
  ctx.fill();
}

/** The glyph's outlines, read from the sprite the page inlined so the pin and the row draw one
 * shape for a category. */
function glyphPaths(iconName) {
  const symbol = document.getElementById(`icon-${iconName}`);
  return [...symbol.querySelectorAll("path")].map((p) => new Path2D(p.getAttribute("d")));
}
