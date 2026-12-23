#!/usr/bin/env node
// Generates the Roku channel images (apps/roku/images/*.png) from the ANALO logo mark.
// Source of truth: apps/android/src/main/res/drawable/analo_logo_mark.xml (vector, Ivory #F5F1E7). The path
// data below is that file's geometry (rounded rectangles and circles only), rasterized here with a signed
// distance function and 4x4 supersampling. Colors come from DESIGN.md: Midnight #0B111B, Ivory #F5F1E7.
//
//   node tools/roku-assets.mjs           write the PNGs
//   node tools/roku-assets.mjs --check   fail (exit 1) if a committed PNG differs from what would be generated
//
// Node 22, no dependencies (zlib is built in). Output is deterministic. No text is drawn: the wordmark and
// tagline need fonts that the repository does not bundle (docs/ROKU.md open question 4), so only the mark is used.
import { deflateSync } from 'node:zlib';
import { readFileSync, writeFileSync, mkdirSync, existsSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const OUT = join(root, 'apps/roku/images');
const BG = [0x0b, 0x11, 0x1b];
const FG = [0xf5, 0xf1, 0xe7];

// Mark geometry in the vector's 300x260 viewport (analo_logo_mark.xml). Bounds: x 8..298, y 5..249.
const rr = (x0, y0, x1, y1, r) => ({ x0, y0, x1, y1, r });
const BODY = rr(8, 5, 298, 212, 50);
const HOLES = [rr(35, 35, 211, 180, 40), rr(236, 130, 276, 150, 10)];
const KNOB = { cx: 255, cy: 71, r: 17 };
const STAND = rr(84, 225, 223, 249, 12);
const BOUNDS = { x0: 8, y0: 5, x1: 298, y1: 249 };

const inRR = (s, x, y) => {
  const { x0, y0, x1, y1, r } = s;
  if (x < x0 || x > x1 || y < y0 || y > y1) return false;
  const cx = Math.min(Math.max(x, x0 + r), x1 - r);
  const cy = Math.min(Math.max(y, y0 + r), y1 - r);
  return (x - cx) ** 2 + (y - cy) ** 2 <= r * r;
};
const inMark = (x, y) =>
  (inRR(BODY, x, y) && !HOLES.some((h) => inRR(h, x, y)) && (x - KNOB.cx) ** 2 + (y - KNOB.cy) ** 2 > KNOB.r ** 2) ||
  inRR(STAND, x, y);

/** Renders a w*h image: Midnight background, mark centered with the given height as a fraction of h. */
function render(w, h, fraction) {
  const mh = BOUNDS.y1 - BOUNDS.y0;
  const mw = BOUNDS.x1 - BOUNDS.x0;
  const scale = (h * fraction) / mh;
  const ox = (w - mw * scale) / 2 - BOUNDS.x0 * scale;
  const oy = (h - mh * scale) / 2 - BOUNDS.y0 * scale;
  const SS = 4;
  const raw = Buffer.alloc((w * 3 + 1) * h);
  for (let py = 0; py < h; py++) {
    const row = py * (w * 3 + 1);
    raw[row] = 0;
    for (let px = 0; px < w; px++) {
      let hit = 0;
      for (let sy = 0; sy < SS; sy++)
        for (let sx = 0; sx < SS; sx++) {
          const x = (px + (sx + 0.5) / SS - ox) / scale;
          const y = (py + (sy + 0.5) / SS - oy) / scale;
          if (inMark(x, y)) hit++;
        }
      const a = hit / (SS * SS);
      for (let c = 0; c < 3; c++) raw[row + 1 + px * 3 + c] = Math.round(BG[c] + (FG[c] - BG[c]) * a);
    }
  }
  return png(w, h, raw);
}

const crcTable = Array.from({ length: 256 }, (_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});
const crc32 = (buf) => {
  let c = 0xffffffff;
  for (const b of buf) c = crcTable[(c ^ b) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
};
const chunk = (type, data) => {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(body));
  return Buffer.concat([len, body, crc]);
};
function png(w, h, raw) {
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(w, 0);
  ihdr.writeUInt32BE(h, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 2; // RGB
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

// Sizes: docs "Manifest file" and "App publishing" on developer.roku.com (see docs/ROKU_RELEASE.md section 1).
const FILES = {
  'channel-icon_HD.png': [290, 218, 0.62],
  'channel-icon_FHD.png': [540, 405, 0.62],
  'splash-screen_HD.png': [1280, 720, 0.34],
  'splash-screen_FHD.png': [1920, 1080, 0.34],
  'store-poster_540x405.png': [540, 405, 0.62],
};

const check = process.argv.includes('--check');
let bad = false;
mkdirSync(OUT, { recursive: true });
for (const [name, [w, h, f]] of Object.entries(FILES)) {
  const data = render(w, h, f);
  const path = join(OUT, name);
  if (check) {
    if (!existsSync(path) || !readFileSync(path).equals(data)) {
      console.error(`DRIFT ${name}`);
      bad = true;
    }
  } else {
    writeFileSync(path, data);
    console.log(`${name} ${w}x${h} ${data.length} bytes`);
  }
}
process.exit(bad ? 1 : 0);
