/**
 * Chromatic Environment, domain part: a port of the Android reference
 * (`domain/artwork`: Oklch, ArtworkPalette, ArtworkPaletteExtractor, PilBox,
 * ArtworkPaletteCache, EnvironmentOwnership, RoomTransition, StageBlend,
 * EnvironmentFallback). Pure code without DOM access, so Node tests can run it
 * on the reference images. Colors are packed 0xRRGGBB numbers.
 */

// ---------------------------------------------------------------- OKLab / OKLCH

/** Same constants as java.lang.Math.toDegrees / toRadians. */
const RADIANS_TO_DEGREES = 57.29577951308232;
const DEGREES_TO_RADIANS = 0.017453292519943295;

/** Chroma below which a color counts as grey and borrows its partner's hue when mixing. */
export const ACHROMATIC_C = 0.02;

export type Lch = { l: number; c: number; h: number };

export const floorMod = (x: number, m: number) => ((x % m) + m) % m;

const srgbToLinear = (c: number) => (c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4);
const linearToSrgb = (c: number) => (c <= 0.0031308 ? 12.92 * c : 1.055 * c ** (1 / 2.4) - 0.055);

/** OKLab of one 8-bit sRGB pixel, written as (L, a, b) into `out`. */
export function oklab(r: number, g: number, b: number, out: Float64Array | number[]) {
  const lr = srgbToLinear(r / 255);
  const lg = srgbToLinear(g / 255);
  const lb = srgbToLinear(b / 255);
  const l = Math.cbrt(lr * 0.4122214708 + lg * 0.5363325363 + lb * 0.0514459929);
  const m = Math.cbrt(lr * 0.2119034982 + lg * 0.6806995451 + lb * 0.1073969566);
  const s = Math.cbrt(lr * 0.0883024619 + lg * 0.2817188376 + lb * 0.6299787005);
  out[0] = l * 0.2104542553 + m * 0.793617785 + s * -0.0040720468;
  out[1] = l * 1.9779984951 + m * -2.428592205 + s * 0.4505937099;
  out[2] = l * 0.0259040371 + m * 0.7827717662 + s * -0.808675766;
}

export function toLch(rgb: number): Lch {
  const lab = [0, 0, 0];
  oklab((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff, lab);
  return { l: lab[0], c: Math.hypot(lab[1], lab[2]), h: floorMod(Math.atan2(lab[2], lab[1]) * RADIANS_TO_DEGREES, 360) };
}

/** Java's Math.rint: round half to even. */
export function rint(x: number) {
  const floor = Math.floor(x);
  const diff = x - floor;
  if (diff < 0.5) return floor;
  if (diff > 0.5) return floor + 1;
  return floor % 2 === 0 ? floor : floor + 1;
}

function labToLinear(l: number, c: number, h: number): [number, number, number] {
  const a = c * Math.cos(h * DEGREES_TO_RADIANS);
  const b = c * Math.sin(h * DEGREES_TO_RADIANS);
  const l3 = (l + 0.3963377774 * a + 0.2158037573 * b) ** 3;
  const m3 = (l - 0.1055613458 * a - 0.0638541728 * b) ** 3;
  const s3 = (l - 0.0894841775 * a - 1.291485548 * b) ** 3;
  return [
    4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3,
    -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3,
    -0.0041960863 * l3 - 0.7034186147 * m3 + 1.707614701 * s3,
  ];
}

const pack = (r: number, g: number, b: number) => (r << 16) | (g << 8) | b;
const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v));

/**
 * OKLCH to sRGB. Out-of-gamut colors lose chroma in steps of 0.004 until they fit;
 * a fully desaturated miss becomes the grey of the same L.
 */
export function toRgb(l: number, c: number, h: number): number {
  let chroma = c;
  for (;;) {
    const rgb = labToLinear(l, chroma, h);
    if (rgb.every((v) => v >= -0.0005 && v <= 1.0005)) {
      const [r, g, b] = rgb.map((v) => rint(255 * clamp(linearToSrgb(v), 0, 1)));
      return pack(r, g, b);
    }
    if (chroma <= 0.004) {
      const grey = clamp(Math.trunc(l * 255), 0, 255);
      return pack(grey, grey, grey);
    }
    chroma -= 0.004;
  }
}

/** OKLCH interpolation along the shorter hue arc; a nearly grey side takes the other side's hue. */
export function mixOklch(from: number, to: number, t: number): number {
  if (t <= 0) return from;
  if (t >= 1) return to;
  const a = toLch(from);
  const b = toLch(to);
  const ha = a.c < ACHROMATIC_C ? b.h : a.h;
  const hb = b.c < ACHROMATIC_C ? a.h : b.h;
  const dh = floorMod(hb - ha + 180, 360) - 180;
  return toRgb(a.l + (b.l - a.l) * t, a.c + (b.c - a.c) * t, floorMod(ha + dh * t, 360));
}

/** Straight per-channel blend, i.e. what a crossfade of two layers shows. */
export function blendSrgb(from: number, to: number, t: number): number {
  const ch = (shift: number) => {
    const x = (from >> shift) & 0xff;
    const y = (to >> shift) & 0xff;
    return Math.round(x + (y - x) * t);
  };
  return pack(ch(16), ch(8), ch(0));
}

export const hex = (rgb: number) => `#${rgb.toString(16).padStart(6, "0").toUpperCase()}`;

// ---------------------------------------------------------------- Palette

export type ContrastClass = "HIGH_DARK" | "BALANCED" | "BRIGHT_ARTWORK";
/** CHROMATIC_VELVET: from a backdrop; POSTER_FALLBACK: from a poster; NEUTRAL: too little color. */
export type FallbackMode = "CHROMATIC_VELVET" | "POSTER_FALLBACK" | "NEUTRAL";

/** Room colors of one artwork or route: Environment Base, Accent and the derived Velvet. */
export type Palette = { base: number; accent: number; velvet: number; contrastClass: ContrastClass; mode: FallbackMode };

export const palette = (base: number, accent: number, velvet: number, contrastClass: ContrastClass = "BALANCED",
  mode: FallbackMode = "CHROMATIC_VELVET"): Palette => ({ base, accent, velvet, contrastClass, mode });

/** Neutral velvet room (hue 300, low chroma); used before any artwork is known. */
export const NEUTRAL: Palette = palette(toRgb(0.2, 0.01, 300), toRgb(0.27, 0.014, 300), toRgb(0.16, 0.008, 300), "BALANCED", "NEUTRAL");

/** Fixed route environments; they never react to content. */
export const ROUTE_ENVIRONMENTS = {
  discover: palette(0x052131, 0x3f1c31, 0x0a151d),
  libraries: palette(0x121d28, 0x012d31, 0x0d1217),
  search: palette(0x161835, 0x322132, 0x0f101e),
  settings: palette(0x281423, 0x202127, 0x170e15),
} as const;

/** Text scrim strength on the stage per contrast class. */
export function scrimStrength(contrastClass: ContrastClass) {
  return contrastClass === "HIGH_DARK" ? 0.62 : contrastClass === "BALANCED" ? 0.76 : 0.88;
}

export const sameRoom = (a: Palette, b: Palette) => a.base === b.base && a.accent === b.accent && a.velvet === b.velvet;

function mixWith(a: Palette, b: Palette, t: number, f: (x: number, y: number, t: number) => number): Palette {
  return {
    base: f(a.base, b.base, t),
    accent: f(a.accent, b.accent, t),
    velvet: f(a.velvet, b.velvet, t),
    contrastClass: t < 0.5 ? a.contrastClass : b.contrastClass,
    mode: t < 0.5 ? a.mode : b.mode,
  };
}
export const mixPalette = (a: Palette, b: Palette, t: number) => mixWith(a, b, t, mixOklch);
export const blendPalette = (a: Palette, b: Palette, t: number) => mixWith(a, b, t, blendSrgb);

// ---------------------------------------------------------------- Extraction

/** An 8-bit image: RGB (3 channels) or RGBA (4 channels, as a canvas returns it), rows packed. */
export type Pixels = { width: number; height: number; data: ArrayLike<number>; channels: 3 | 4 };

/** Downsampled analysis pixels: color zone 96 x 54, contrast zone 64 x 36, and a fingerprint over the color zone. */
export type Sample = { colorZone: Int32Array; contrastZone: Int32Array; fingerprint: string };

export const COLOR_W = 96;
export const COLOR_H = 54;
const CONTRAST_W = 64;
const CONTRAST_H = 36;
const PRECISION_BITS = 32 - 8 - 2;

type Coeffs = { bounds: Int32Array; k: Int32Array[] };

/** Pillow's BOX filter coefficients in fixed point. */
function coeffs(inSize: number, outSize: number): Coeffs {
  const scale = inSize / outSize;
  const filterScale = Math.max(scale, 1);
  const support = 0.5 * filterScale;
  const bounds = new Int32Array(outSize * 2);
  const k: Int32Array[] = [];
  for (let xx = 0; xx < outSize; xx++) {
    const center = (xx + 0.5) * scale;
    const ss = 1 / filterScale;
    const xmin = Math.max(Math.trunc(center - support + 0.5), 0);
    const xmax = Math.min(Math.trunc(center + support + 0.5), inSize) - xmin;
    const w = new Float64Array(xmax);
    let sum = 0;
    for (let x = 0; x < xmax; x++) {
      const v = (x + xmin - center + 0.5) * ss;
      w[x] = v > -0.5 && v <= 0.5 ? 1 : 0;
      sum += w[x];
    }
    bounds[xx * 2] = xmin;
    bounds[xx * 2 + 1] = xmax;
    const row = new Int32Array(xmax);
    for (let x = 0; x < xmax; x++) {
      const pre = sum !== 0 ? w[x] / sum : w[x];
      row[x] = Math.trunc(pre < 0 ? -0.5 + pre * (1 << PRECISION_BITS) : 0.5 + pre * (1 << PRECISION_BITS));
    }
    k.push(row);
  }
  return { bounds, k };
}

const clip8 = (v: number) => clamp(v >> PRECISION_BITS, 0, 255);

/** Pillow `Image.resize(size, Image.BOX)` on the crop [x0, x1) x [y0, y1), horizontal pass first. */
export function boxResize(img: Pixels, x0: number, y0: number, x1: number, y1: number, outW: number, outH: number): Int32Array {
  const cw = x1 - x0;
  const ch = y1 - y0;
  const { data, channels, width } = img;
  const at = (x: number, y: number) => (y * width + x) * channels;
  const hc = cw !== outW ? coeffs(cw, outW) : null;
  const mid = new Int32Array(ch * outW);
  for (let y = 0; y < ch; y++) {
    for (let xx = 0; xx < outW; xx++) {
      if (!hc) {
        const i = at(x0 + xx, y0 + y);
        mid[y * outW + xx] = pack(data[i], data[i + 1], data[i + 2]);
        continue;
      }
      const xmin = hc.bounds[xx * 2];
      const kk = hc.k[xx];
      let r = 1 << (PRECISION_BITS - 1);
      let g = r;
      let b = r;
      for (let x = 0; x < kk.length; x++) {
        const i = at(x0 + xmin + x, y0 + y);
        r += data[i] * kk[x];
        g += data[i + 1] * kk[x];
        b += data[i + 2] * kk[x];
      }
      mid[y * outW + xx] = pack(clip8(r), clip8(g), clip8(b));
    }
  }
  if (ch === outH) return mid;
  const vc = coeffs(ch, outH);
  const out = new Int32Array(outW * outH);
  for (let yy = 0; yy < outH; yy++) {
    const ymin = vc.bounds[yy * 2];
    const kk = vc.k[yy];
    for (let xx = 0; xx < outW; xx++) {
      let r = 1 << (PRECISION_BITS - 1);
      let g = r;
      let b = r;
      for (let y = 0; y < kk.length; y++) {
        const p = mid[(ymin + y) * outW + xx];
        r += ((p >> 16) & 0xff) * kk[y];
        g += ((p >> 8) & 0xff) * kk[y];
        b += (p & 0xff) * kk[y];
      }
      out[yy * outW + xx] = pack(clip8(r), clip8(g), clip8(b));
    }
  }
  return out;
}

/** FNV-1a 64 over the RGB bytes of the color zone, as 16 hex digits. */
function fingerprint(rgb: Int32Array): string {
  const mask = (1n << 64n) - 1n;
  const prime = 0x100000001b3n;
  let hash = 0xcbf29ce484222325n;
  for (const p of rgb) {
    for (const shift of [16, 8, 0]) {
      hash ^= BigInt((p >> shift) & 0xff);
      hash = (hash * prime) & mask;
    }
  }
  return hash.toString(16).padStart(16, "0");
}

export function sample(image: Pixels): Sample {
  const w = image.width;
  const h = image.height;
  if (w <= 0 || h <= 0) throw new Error("empty image");
  const color = boxResize(image, Math.trunc(w * 0.35), 0, w, Math.trunc(h * 0.85), COLOR_W, COLOR_H);
  const contrast = boxResize(image, 0, Math.trunc(h * 0.35), Math.trunc(w * 0.4), Math.trunc(h * 0.85), CONTRAST_W, CONTRAST_H);
  return { colorZone: color, contrastZone: contrast, fingerprint: fingerprint(color) };
}

type Peak = { hue: number; chroma: number; share: number };

function peak(wt: Float64Array, hue: Float64Array, chroma: Float64Array, ex: number | null): Peak {
  const hist = new Float64Array(36);
  for (let i = 0; i < wt.length; i++) hist[floorMod(Math.floor(hue[i] / 10), 36)] += wt[i];
  const kernel: [number, number][] = [[-2, 0.4], [-1, 0.8], [0, 1], [1, 0.8], [2, 0.4]];
  const smooth = new Float64Array(36);
  for (let i = 0; i < 36; i++) {
    let s = 0;
    for (const [k, g] of kernel) s += hist[floorMod(i - k, 36)] * g;
    smooth[i] = s;
  }
  if (ex !== null) {
    for (let i = 0; i < 36; i++) {
      const d = Math.abs(floorMod(i * 10 + 5 - ex + 180, 360) - 180);
      if (d < 25 || d > 70) smooth[i] = 0; // second hue only from the neighbourhood, never opposite
    }
  }
  let best = 0;
  for (let i = 1; i < 36; i++) if (smooth[i] > smooth[best]) best = i;
  if (smooth[best] <= 0) return { hue: ex ?? 0, chroma: 0, share: 0 };
  const center = best * 10 + 5;
  let sumT = 0, sumDT = 0, sumCT = 0, sumW = 0;
  for (let i = 0; i < wt.length; i++) {
    sumW += wt[i];
    const d = floorMod(hue[i] - center + 180, 360) - 180;
    if (Math.abs(d) < 25) {
      const t = wt[i];
      sumT += t;
      sumDT += d * t;
      sumCT += chroma[i] * t;
    }
  }
  return { hue: floorMod(center + sumDT / Math.max(sumT, 1e-6), 360), chroma: sumCT / Math.max(sumT, 1e-6), share: sumT / sumW };
}

/** 75..125 degrees turn olive when dark: move towards amber brown (58) or moss (142). */
function unmud(h: number) {
  if (h >= 75 && h < 90) return 58 + (h - 75) * 0.4;
  if (h >= 90 && h <= 125) return 142 - (125 - h) * 0.35;
  return h;
}

/** numpy's default ("linear") percentile. */
function percentile(values: Float64Array, q: number) {
  const a = Float64Array.from(values).sort();
  const pos = ((a.length - 1) * q) / 100;
  const lo = Math.floor(pos);
  const hi = Math.ceil(pos);
  const t = pos - lo;
  return t >= 0.5 ? a[hi] - (a[hi] - a[lo]) * (1 - t) : a[lo] + (a[hi] - a[lo]) * t;
}

/** `mode` is CHROMATIC_VELVET or POSTER_FALLBACK; colorless artworks always become NEUTRAL. */
export function extract(s: Sample, mode: FallbackMode = "CHROMATIC_VELVET"): Palette {
  const n = COLOR_W * COLOR_H;
  const lab = [0, 0, 0];
  const lArr = new Float64Array(n);
  const cArr = new Float64Array(n);
  const hArr = new Float64Array(n);
  let sumL = 0;
  for (let i = 0; i < n; i++) {
    const p = s.colorZone[i];
    oklab((p >> 16) & 0xff, (p >> 8) & 0xff, p & 0xff, lab);
    lArr[i] = lab[0];
    cArr[i] = Math.hypot(lab[1], lab[2]);
    hArr[i] = floorMod(Math.atan2(lab[2], lab[1]) * RADIANS_TO_DEGREES, 360);
    sumL += lab[0];
  }
  const meanL = sumL / n;
  const contrastL = new Float64Array(CONTRAST_W * CONTRAST_H);
  for (let i = 0; i < contrastL.length; i++) {
    const p = s.contrastZone[i];
    oklab((p >> 16) & 0xff, (p >> 8) & 0xff, p & 0xff, lab);
    contrastL[i] = lab[0];
  }
  const textL = percentile(contrastL, 95);
  const cls: ContrastClass = meanL > 0.55 || textL > 0.56 ? "BRIGHT_ARTWORK" : meanL < 0.24 && textL < 0.35 ? "HIGH_DARK" : "BALANCED";
  const ok = new Uint8Array(n);
  let okCount = 0;
  for (let i = 0; i < n; i++) {
    if (cArr[i] > 0.025 && lArr[i] > 0.08 && lArr[i] < 0.96) { ok[i] = 1; okCount++; }
  }
  if (okCount / n < 0.06) return { ...NEUTRAL, contrastClass: cls };
  const w1 = new Float64Array(n);
  const w2 = new Float64Array(n);
  for (let i = 0; i < n; i++) {
    if (!ok[i]) continue;
    w1[i] = Math.sqrt(cArr[i]);
    w2[i] = cArr[i] ** 1.5 * Math.sqrt(lArr[i]);
  }
  const basePeak = peak(w1, hArr, cArr, null);
  let hb = basePeak.hue;
  const cb = basePeak.chroma;
  const accentPeak = peak(w2, hArr, cArr, hb);
  let ha = accentPeak.hue;
  let ca = accentPeak.chroma;
  if (accentPeak.share < 0.1) { ha = hb; ca = cb; }
  hb = unmud(hb);
  ha = unmud(ha);
  if (Math.abs(floorMod(ha - hb + 180, 360) - 180) > 85) ha = hb;
  const lb = cls === "HIGH_DARK" ? 0.225 : cls === "BALANCED" ? 0.262 : 0.275;
  return {
    base: toRgb(lb, clamp(cb * 0.62, 0.03, 0.066), hb),
    accent: toRgb(lb + 0.055, clamp(ca * 0.75, 0.045, 0.092), ha),
    velvet: toRgb(lb - 0.058, clamp(cb * 0.36, 0.016, 0.034), hb),
    contrastClass: cls,
    mode,
  };
}

// ---------------------------------------------------------------- Cache

/**
 * Two-level LRU cache: fingerprint -> palette (the same pixels are never extracted twice) and
 * identity -> fingerprint (the last known palette of a source without loading its image).
 */
export class PaletteCache {
  private byFingerprint = new Map<string, Palette>();
  private byIdentity = new Map<string, string>();
  hits = 0;
  misses = 0;
  private maxEntries: number;
  constructor(maxEntries = 256) { this.maxEntries = maxEntries; }

  private touch<K, V>(map: Map<K, V>, key: K, value?: V): V | undefined {
    const current = value ?? map.get(key);
    if (current === undefined) return undefined;
    map.delete(key);
    map.set(key, current);
    while (map.size > this.maxEntries) map.delete(map.keys().next().value as K);
    return current;
  }

  resolve(identity: string, s: Sample, mode: FallbackMode): Palette {
    this.touch(this.byIdentity, identity, s.fingerprint);
    const cached = this.touch(this.byFingerprint, s.fingerprint);
    if (cached && (cached.mode === mode || cached.mode === "NEUTRAL")) {
      this.hits++;
      return cached;
    }
    this.misses++;
    const result = extract(s, mode);
    this.touch(this.byFingerprint, s.fingerprint, result);
    return result;
  }

  lastKnown(identity: string): Palette | undefined {
    const fp = this.touch(this.byIdentity, identity);
    return fp === undefined ? undefined : this.touch(this.byFingerprint, fp);
  }

  get size() { return this.byFingerprint.size; }
}

// ---------------------------------------------------------------- Ownership, transitions, fallback

/**
 * Who may change the visible room: one owner per history entry. Only the active owner changes the
 * visible room, every owner keeps its last palette, and owners that left the history are retired.
 */
export class EnvironmentOwnership {
  static readonly SCENE_DEPTH = 2;
  active: string | null = null;
  private palettes = new Map<string, Palette>();
  private retired = new Set<string>();

  paletteOf(owner: string) { return this.palettes.get(owner); }

  /** Records the room of `owner`. Returns true when it may change the visible room now. */
  report(owner: string, p: Palette): boolean {
    if (this.retired.has(owner)) return false;
    this.palettes.set(owner, p);
    return owner === this.active;
  }

  activate(owner: string): Palette | undefined {
    this.retired.delete(owner);
    this.active = owner;
    return this.palettes.get(owner);
  }

  /** Keeps the owners in `history` (bottom to top); returns the owners whose full scene may be released. */
  retainOnly(history: string[]): Set<string> {
    const keep = new Set(history);
    const forgotten = [...this.palettes.keys()].filter((owner) => !keep.has(owner));
    for (const owner of forgotten) { this.palettes.delete(owner); this.retired.add(owner); }
    const withScene = new Set(history.filter((owner) => this.palettes.has(owner) || owner === this.active).slice(-EnvironmentOwnership.SCENE_DEPTH));
    return new Set([...forgotten, ...history.filter((owner) => this.palettes.has(owner) && !withScene.has(owner))]);
  }
}

/** Room transition over three keyframes: from, the OKLCH midpoint (no grey middle) and to. */
export class RoomTransition {
  readonly keyframes: Palette[];
  constructor(keyframes: Palette[]) {
    if (keyframes.length === 0) throw new Error("no keyframes");
    this.keyframes = keyframes;
  }
  get target() { return this.keyframes[this.keyframes.length - 1]; }

  /** Index of the bottom keyframe and the alpha of the next one at progress `p`. */
  segment(p: number): [number, number] {
    if (this.keyframes.length === 1) return [0, 0];
    const n = this.keyframes.length - 1;
    const x = clamp(p, 0, 1) * n;
    const i = Math.min(Math.trunc(x), n - 1);
    return [i, x - i];
  }

  visible(p: number): Palette {
    const [i, t] = this.segment(p);
    return this.keyframes.length === 1 ? this.keyframes[0] : blendPalette(this.keyframes[i], this.keyframes[i + 1], t);
  }

  static rest(p: Palette) { return new RoomTransition([p]); }
  static between(from: Palette, to: Palette) {
    return sameRoom(from, to) ? RoomTransition.rest(to) : new RoomTransition([from, mixPalette(from, to, 0.5), to]);
  }
}

/** Stage image weights of one transition; at most three layers are drawn. */
export class StageBlend<T> {
  static readonly MAX_LAYERS = 3;
  private static readonly MIN_WEIGHT = 0.004;
  readonly from: [T, number][];
  readonly to: T | null;
  constructor(from: [T, number][], to: T | null) { this.from = from; this.to = to; }

  weights(p: number): [T, number][] {
    const q = clamp(p, 0, 1);
    const out: [T, number][] = this.from.map(([scene, w]) => [scene, w * (1 - q)]);
    return this.to === null ? out : [...out, [this.to, q]];
  }

  /** The visible mix at `p` becomes the new start, `next` fades in from there. */
  interrupt(p: number, next: T | null): StageBlend<T> {
    const visible = this.weights(p).filter(([, w]) => w > StageBlend.MIN_WEIGHT);
    const kept = [...visible].sort((a, b) => b[1] - a[1]).slice(0, StageBlend.MAX_LAYERS - 1);
    const keptSum = kept.reduce((sum, [, w]) => sum + w, 0);
    const scale = keptSum <= 0 ? 0 : visible.reduce((sum, [, w]) => sum + w, 0) / keptSum;
    return new StageBlend(visible.filter((entry) => kept.includes(entry)).map(([scene, w]) => [scene, w * scale] as [T, number]), next);
  }

  static start<T>(current: T | null, next: T | null) {
    return new StageBlend<T>(current === null ? [] : [[current, 1]], next);
  }
}

/** Which room to show: never black. */
export function fallbackRoom(route: Palette | null, scene: Palette | null, lastKnown: Palette | null, current: Palette | null): Palette {
  return route ?? scene ?? lastKnown ?? current ?? NEUTRAL;
}

// ---------------------------------------------------------------- Motion

/** Android's FastOutSlowInEasing, cubic-bezier(0.4, 0, 0.2, 1). */
export function fastOutSlowIn(x: number): number {
  if (x <= 0) return 0;
  if (x >= 1) return 1;
  const [x1, y1, x2, y2] = [0.4, 0, 0.2, 1];
  const bez = (t: number, a: number, b: number) => 3 * (1 - t) * (1 - t) * t * a + 3 * (1 - t) * t * t * b + t * t * t;
  let lo = 0, hi = 1, t = x;
  for (let i = 0; i < 30; i++) {
    const v = bez(t, x1, x2);
    if (Math.abs(v - x) < 1e-6) break;
    if (v < x) lo = t; else hi = t;
    t = (lo + hi) / 2;
  }
  return bez(t, y1, y2);
}

export const TRANSITION_MS = 500;
