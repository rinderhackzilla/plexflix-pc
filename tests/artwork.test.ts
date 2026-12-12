// Chromatic Environment: parity of the TypeScript port with the Android reference.
// The PNGs and expected.json are the Android test resources (reference/android, read-only).
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { inflateSync } from "node:zlib";
import { test } from "node:test";
import {
  EnvironmentOwnership, NEUTRAL, PaletteCache, RoomTransition, StageBlend, extract, fallbackRoom,
  fastOutSlowIn, floorMod, hex, mixOklch, blendSrgb, palette, rint, sample, toLch, type Pixels,
} from "../src/artwork.ts";

const RESOURCES = new URL("../reference/android/domain/src/test/resources/artwork/", import.meta.url);

/** Minimal PNG decoder for 8-bit RGB/RGBA, non-interlaced (the reference images). */
function decodePng(bytes: Buffer): Pixels {
  assert.equal(bytes.subarray(1, 4).toString("latin1"), "PNG");
  let offset = 8;
  let width = 0, height = 0, channels: 3 | 4 = 3;
  const idat: Buffer[] = [];
  while (offset < bytes.length) {
    const length = bytes.readUInt32BE(offset);
    const type = bytes.subarray(offset + 4, offset + 8).toString("latin1");
    const body = bytes.subarray(offset + 8, offset + 8 + length);
    if (type === "IHDR") {
      width = body.readUInt32BE(0);
      height = body.readUInt32BE(4);
      assert.equal(body[8], 8, "bit depth");
      assert.ok(body[9] === 2 || body[9] === 6, "color type");
      assert.equal(body[12], 0, "interlace");
      channels = body[9] === 2 ? 3 : 4;
    } else if (type === "IDAT") idat.push(body);
    else if (type === "IEND") break;
    offset += 12 + length;
  }
  const raw = inflateSync(Buffer.concat(idat));
  const stride = width * channels;
  const data = new Uint8Array(height * stride);
  for (let y = 0; y < height; y++) {
    const filter = raw[y * (stride + 1)];
    const line = raw.subarray(y * (stride + 1) + 1, (y + 1) * (stride + 1));
    for (let x = 0; x < stride; x++) {
      const a = x >= channels ? data[y * stride + x - channels] : 0;
      const b = y > 0 ? data[(y - 1) * stride + x] : 0;
      const c = x >= channels && y > 0 ? data[(y - 1) * stride + x - channels] : 0;
      let value = line[x];
      if (filter === 1) value += a;
      else if (filter === 2) value += b;
      else if (filter === 3) value += (a + b) >> 1;
      else if (filter === 4) {
        const p = a + b - c;
        const pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
        value += pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
      }
      data[y * stride + x] = value & 0xff;
    }
  }
  return { width, height, data, channels };
}

const load = (name: string) => decodePng(readFileSync(new URL(`${name}.png`, RESOURCES)));
const expected = JSON.parse(readFileSync(new URL("expected.json", RESOURCES), "utf8")) as
  Record<string, { base: string; accent: string; velvet: string; cls: string; mode: string }>;

test("palettes match the Android reference for all seven scenes", () => {
  assert.equal(Object.keys(expected).length, 7);
  for (const [name, exp] of Object.entries(expected)) {
    const p = extract(sample(load(name)));
    assert.equal(hex(p.base), exp.base, `${name} base`);
    assert.equal(hex(p.accent), exp.accent, `${name} accent`);
    assert.equal(hex(p.velvet), exp.velvet, `${name} velvet`);
    assert.equal(p.contrastClass, exp.cls, `${name} class`);
    assert.equal(p.mode, exp.mode === "NEUTRAL" ? "NEUTRAL" : "CHROMATIC_VELVET", `${name} mode`);
  }
});

test("extraction is deterministic and the fingerprint separates images", () => {
  const a1 = sample(load("red"));
  const a2 = sample(load("red"));
  const b = sample(load("olive"));
  assert.equal(a1.fingerprint, a2.fingerprint);
  assert.notEqual(a1.fingerprint, b.fingerprint);
  assert.deepEqual(extract(a1), extract(a2));
});

test("RGBA input gives the same palette as RGB input", () => {
  const rgb = load("teal-orange");
  const rgba = new Uint8Array(rgb.width * rgb.height * 4);
  for (let i = 0, j = 0; i < rgb.data.length; i += 3, j += 4) {
    rgba[j] = rgb.data[i]; rgba[j + 1] = rgb.data[i + 1]; rgba[j + 2] = rgb.data[i + 2]; rgba[j + 3] = 255;
  }
  assert.deepEqual(extract(sample({ ...rgb, data: rgba, channels: 4 })), extract(sample(rgb)));
});

test("poster fallback keeps its mode, a colorless poster stays neutral", () => {
  assert.equal(extract(sample(load("red")), "POSTER_FALLBACK").mode, "POSTER_FALLBACK");
  assert.equal(extract(sample(load("grey")), "POSTER_FALLBACK").mode, "NEUTRAL");
});

test("artwork palettes stay inside the normalisation bounds", () => {
  for (const name of Object.keys(expected)) {
    const p = extract(sample(load(name)));
    if (p.mode === "NEUTRAL") continue;
    const [base, accent, velvet] = [toLch(p.base), toLch(p.accent), toLch(p.velvet)];
    assert.ok(base.l >= 0.215 && base.l <= 0.285, `${name} base L`);
    assert.ok(base.c <= 0.071 && accent.c <= 0.097 && velvet.c <= 0.039, `${name} chroma`);
    assert.ok(accent.l > base.l && velvet.l < base.l, `${name} lightness order`);
  }
});

test("rint rounds half to even like java.lang.Math.rint", () => {
  assert.deepEqual([0.5, 1.5, 2.5, 2.4, 2.6, 3.5].map(rint), [0, 2, 2, 2, 3, 4]);
});

test("same pixels under a new source are a cache hit, the cache is bounded", () => {
  const cache = new PaletteCache(3);
  const red = sample(load("red"));
  const p1 = cache.resolve("a", red, "CHROMATIC_VELVET");
  assert.equal(cache.resolve("b", red, "CHROMATIC_VELVET"), p1);
  assert.equal(cache.hits, 1);
  // Poster palettes are not served for backdrops of the same pixels.
  assert.equal(cache.resolve("c", red, "POSTER_FALLBACK").mode, "POSTER_FALLBACK");
  assert.equal(cache.lastKnown("a"), cache.lastKnown("c"));
  assert.equal(cache.lastKnown("none"), undefined);
  for (const name of ["olive", "teal-orange", "dark"]) cache.resolve(name, sample(load(name)), "CHROMATIC_VELVET");
  assert.equal(cache.size, 3);
  assert.equal(cache.lastKnown("a"), undefined);
});

test("OKLCH mixing keeps chroma, takes the shorter arc and has exact ends", () => {
  const teal = 0x0c2b20, red = 0x3e170b;
  assert.equal(mixOklch(teal, red, 0), teal);
  assert.equal(mixOklch(teal, red, 1), red);
  const a = 0x6a1d3a, b = 0x1d5a6a; // opposite hues
  const mid = toLch(mixOklch(a, b, 0.5));
  const plain = toLch(blendSrgb(a, b, 0.5));
  assert.ok(mid.c > Math.min(toLch(a).c, toLch(b).c) * 0.9 && plain.c < mid.c);
  const h = toLch(mixOklch(0x502030, 0x503020, 0.5)).h;
  assert.ok(Math.abs(floorMod(h - toLch(0x502030).h + 180, 360) - 180) < 40);
});

test("room transitions crossfade three keyframes and are continuous", () => {
  const teal = palette(0x0c2b20, 0x113936, 0x0b1b14);
  const red = palette(0x3e170b, 0x571d02, 0x24110b);
  const t = RoomTransition.between(teal, red);
  assert.equal(t.keyframes.length, 3);
  assert.deepEqual(t.segment(0), [0, 0]);
  assert.deepEqual(t.visible(0), teal);
  assert.equal(hex(t.visible(1).base), hex(red.base));
  assert.equal(t.visible(0.5).base, t.keyframes[1].base);
  for (let i = 0; i < 100; i++) {
    const x = t.visible(i / 100).base, y = t.visible((i + 1) / 100).base;
    for (const s of [16, 8, 0]) assert.ok(Math.abs(((x >> s) & 0xff) - ((y >> s) & 0xff)) <= 2);
  }
  assert.equal(RoomTransition.between(teal, teal).keyframes.length, 1);
});

test("stage weights sum to one, interruptions start from the visible mix and cap the layers", () => {
  const b = StageBlend.start<string>("A", "B");
  for (let i = 0; i <= 10; i++) assert.ok(Math.abs(b.weights(i / 10).reduce((s, [, w]) => s + w, 0) - 1) < 1e-9);
  assert.deepEqual(b.weights(1), [["A", 0], ["B", 1]]);
  const c = b.interrupt(0.4, "C");
  const before = new Map(b.weights(0.4));
  const after = new Map(c.weights(0));
  assert.ok(Math.abs(before.get("A")! - after.get("A")!) < 1e-9 && Math.abs(before.get("B")! - after.get("B")!) < 1e-9);
  const d = c.interrupt(0.5, "D");
  assert.ok(d.weights(0).length <= StageBlend.MAX_LAYERS);
  assert.ok(Math.abs(d.weights(0.3).reduce((s, [, w]) => s + w, 0) - 1) < 1e-9);
});

test("ownership: only the active page changes the room, late results are kept, popped pages retire", () => {
  const home = palette(0x101010, 0x202020, 0x050505), movie = palette(0x301010, 0x502020, 0x150505), other = palette(0x103010, 0x205020, 0x051505);
  const owners = new EnvironmentOwnership();
  owners.activate("home");
  assert.equal(owners.report("home", home), true);
  assert.equal(owners.activate("movie"), undefined);
  owners.report("movie", movie);
  assert.equal(owners.report("home", other), false);
  assert.equal(owners.activate("home"), other);
  assert.deepEqual(owners.retainOnly(["home"]), new Set(["movie"]));
  assert.equal(owners.report("movie", other), false);
  assert.equal(owners.paletteOf("movie"), undefined);
  for (const id of ["a", "b", "c"]) { owners.activate(id); owners.report(id, movie); }
  assert.deepEqual(owners.retainOnly(["home", "a", "b", "c"]), new Set(["home", "a"]));
});

test("fallback chain is never black and the easing matches FastOutSlowIn", () => {
  const room = palette(0x301010, 0x502020, 0x150505);
  assert.equal(fallbackRoom(null, null, null, null), NEUTRAL);
  assert.equal(fallbackRoom(null, null, room, NEUTRAL), room);
  assert.equal(hex(NEUTRAL.base), "#17151A");
  assert.equal(fastOutSlowIn(0), 0);
  assert.equal(fastOutSlowIn(1), 1);
  assert.ok(Math.abs(fastOutSlowIn(0.5) - 0.7756) < 0.001); // cubic-bezier(.4, 0, .2, 1) at x = .5
});
