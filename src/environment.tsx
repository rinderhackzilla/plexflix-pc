/**
 * Chromatic Environment, WebView part: the Android EnvironmentHost, ChromaticEnvironmentSurface
 * (room), ChromaticHeroBackdrop (stage) and ArtworkEnvironmentResolver for Windows.
 *
 * - The room is fixed behind the whole shell: a 115 degree gradient from Environment Base to
 *   Accent, with the velvet seam from 300 dp down. It changes over three keyframes in 500 ms.
 * - The stage is the active page's artwork at the top of the content (430 dp), filling the width,
 *   aligned right with its vertical focus at 40 %, under the text scrim and the fade into the room.
 * - Each history entry owns its room; only the visible entry may change it, and returning to an
 *   entry shows its stored room and stage at once.
 * Painting during a transition writes opacities straight to the DOM; React renders only when the
 * set of layers changes.
 */
import { createContext, useContext, useEffect, useRef, useSyncExternalStore } from "react";
import { artwork, artworkExact } from "./api";
import {
  EnvironmentOwnership, NEUTRAL, PaletteCache, RoomTransition, StageBlend, TRANSITION_MS, fallbackRoom,
  fastOutSlowIn, hex, sameRoom, sample, scrimStrength, type FallbackMode, type Palette,
} from "./artwork";

/** What a page shows on its stage: artwork sources as the art protocol takes them. */
export type StageItem = { backdrop?: string | null; poster?: string | null };

type Scene = { identity: string; fingerprint: string; palette: Palette; image: HTMLImageElement };
type StageEntry = { scene: Scene; scrim: number; key: string };

const sameEntry = (a: StageEntry | null | undefined, b: StageEntry | null | undefined) =>
  !!a && !!b && a.scene.identity === b.scene.identity && a.scene.fingerprint === b.scene.fingerprint && a.scrim === b.scrim;

const stageSource = (item: StageItem) => item.backdrop || item.poster || null;

// ---------------------------------------------------------------- Resolver

const ANALYSIS_W = 1280;
const ANALYSIS_H = 720;

function loadImage(url: string): Promise<HTMLImageElement> {
  const image = new Image();
  image.crossOrigin = "anonymous";
  image.decoding = "async";
  image.src = url;
  return image.decode().then(() => image);
}

/** Loads an artwork once, samples it and returns image and palette together. */
class Resolver {
  readonly cache = new PaletteCache();
  /** The visible scene and the preloaded next one, as on Android. */
  private recent = new Map<string, Scene>();
  private pending = new Map<string, Promise<Scene | null>>();

  lastKnown(item: StageItem): Palette | undefined {
    const source = stageSource(item);
    return source ? this.cache.lastKnown(source) : undefined;
  }

  resolve(item: StageItem): Promise<Scene | null> {
    const source = stageSource(item);
    if (!source) return Promise.resolve(null);
    const known = this.recent.get(source);
    if (known) {
      this.recent.delete(source);
      this.recent.set(source, known);
      return Promise.resolve(known);
    }
    const running = this.pending.get(source);
    if (running) return running;
    const mode: FallbackMode = item.backdrop ? "CHROMATIC_VELVET" : "POSTER_FALLBACK";
    const task = this.load(source, mode).finally(() => this.pending.delete(source));
    this.pending.set(source, task);
    return task;
  }

  private async load(source: string, mode: FallbackMode): Promise<Scene | null> {
    try {
      // Android samples the 1280 x 720 backdrop it shows. The stage shows a sharper copy on HiDPI screens.
      const analysisUrl = artworkExact(source, ANALYSIS_W, ANALYSIS_H);
      const displayUrl = artwork(source, ANALYSIS_W, ANALYSIS_H) ?? analysisUrl;
      const [analysis, image] = await Promise.all([
        loadImage(analysisUrl),
        displayUrl === analysisUrl ? null : loadImage(displayUrl),
      ]);
      const canvas = document.createElement("canvas");
      canvas.width = analysis.naturalWidth;
      canvas.height = analysis.naturalHeight;
      const context = canvas.getContext("2d", { willReadFrequently: true });
      if (!context || canvas.width === 0 || canvas.height === 0) return null;
      context.drawImage(analysis, 0, 0);
      const pixels = context.getImageData(0, 0, canvas.width, canvas.height);
      const s = sample({ width: pixels.width, height: pixels.height, data: pixels.data, channels: 4 });
      const scene: Scene = { identity: source, fingerprint: s.fingerprint, palette: this.cache.resolve(source, s, mode), image: image ?? analysis };
      this.recent.set(source, scene);
      while (this.recent.size > 2) this.recent.delete(this.recent.keys().next().value as string);
      return scene;
    } catch {
      // A load or decode error: the caller falls back to the last known room.
      return null;
    }
  }
}

// ---------------------------------------------------------------- Host

const reducedMotion = () => typeof matchMedia === "function" && matchMedia("(prefers-reduced-motion: reduce)").matches;

class EnvironmentHost {
  readonly resolver = new Resolver();
  private owners = new EnvironmentOwnership();
  private room = RoomTransition.rest(NEUTRAL);
  private progress = 1;
  private started = 0;
  private frame = 0;
  private activeOwner: string | null = null;
  private blend: StageBlend<StageEntry> | null = null;
  private rest = new Map<string, StageEntry>();
  private entryCount = 0;
  private version = 0;
  private listeners = new Set<() => void>();
  private onDone: (() => void) | null = null;
  roomSlots: (HTMLElement | null)[] = [null, null];
  stageElement: HTMLElement | null = null;
  private slotKeyframe: (Palette | null)[] = [null, null];

  get roomTarget(): Palette { return this.room.target; }
  storedPalette(owner: string) { return this.owners.paletteOf(owner); }
  getVersion = () => this.version;
  subscribe = (listener: () => void) => { this.listeners.add(listener); return () => this.listeners.delete(listener); };
  private changed() { this.version++; for (const listener of this.listeners) listener(); }

  entry(scene: Scene, scrim: number): StageEntry {
    return { scene, scrim, key: `stage-${++this.entryCount}` };
  }

  /** The layers the stage draws now, with their weights. */
  layers(): [StageEntry, number][] {
    if (this.blend) return this.blend.weights(this.progress);
    const shown = this.activeOwner ? this.rest.get(this.activeOwner) : undefined;
    return shown ? [[shown, 1]] : [];
  }

  /** Makes `owner` (a history entry) the visible page; its stored room and stage return at once. */
  activate(owner: string) {
    if (owner === this.activeOwner) return;
    const visible = this.room.visible(this.progress);
    this.settleStage();
    const target = this.owners.activate(owner) ?? visible;
    this.activeOwner = owner;
    this.animate(RoomTransition.between(visible, target), null);
    this.changed();
  }

  /** Keeps the pages in `history` (bottom to top): palettes for all, scenes for the top two. */
  retainOnly(history: string[]) {
    for (const owner of this.owners.retainOnly(history)) if (owner !== this.activeOwner) this.rest.delete(owner);
  }

  /** Reports what `owner` shows now. Room and stage change together; `stage` null fades the stage out. */
  present(owner: string, roomPalette: Palette, stage: StageEntry | null) {
    if (this.owners.active === null) this.activate(owner);
    if (!this.owners.report(owner, roomPalette) || owner !== this.activeOwner) {
      this.keepForReturn(owner, stage);
      return;
    }
    const stageChanged = this.stageChanges(owner, stage);
    if (!stageChanged && sameRoom(roomPalette, this.room.target)) return;
    const p = this.progress;
    const running = this.blend;
    const nextBlend = running ? running.interrupt(p, stageChanged ? stage : running.to)
      : stageChanged ? StageBlend.start(this.rest.get(owner) ?? null, stage) : null;
    const nextRoom = RoomTransition.between(this.room.visible(p), roomPalette);
    this.blend = nextBlend;
    this.animate(nextRoom, nextBlend);
    this.changed();
  }

  private stageChanges(owner: string, stage: StageEntry | null) {
    const shown = owner === this.activeOwner && this.blend ? this.blend.to : this.rest.get(owner) ?? null;
    return stage === null ? shown !== null : !sameEntry(stage, shown);
  }

  private keepForReturn(owner: string, stage: StageEntry | null) {
    if (owner === this.activeOwner || this.owners.paletteOf(owner) === undefined) return;
    if (stage === null) this.rest.delete(owner); else this.rest.set(owner, stage);
  }

  private settleStage() {
    const running = this.blend;
    const owner = this.activeOwner;
    if (!running || !owner) return;
    if (running.to === null) this.rest.delete(owner); else this.rest.set(owner, running.to);
    this.blend = null;
  }

  private animate(room: RoomTransition, blend: StageBlend<StageEntry> | null) {
    cancelAnimationFrame(this.frame);
    this.room = room;
    const still = room.keyframes.length === 1 && blend === null;
    this.onDone = () => {
      this.settleStage();
      this.room = RoomTransition.rest(this.room.target);
      this.changed();
    };
    if (still || reducedMotion()) {
      this.progress = 1;
      const done = this.onDone;
      this.onDone = null;
      done();
      this.paint();
      return;
    }
    this.progress = 0;
    this.started = performance.now();
    const step = (now: number) => {
      const x = Math.min(1, (now - this.started) / TRANSITION_MS);
      this.progress = fastOutSlowIn(x);
      this.paint();
      if (x < 1) { this.frame = requestAnimationFrame(step); return; }
      const done = this.onDone;
      this.onDone = null;
      done?.();
    };
    this.paint();
    this.frame = requestAnimationFrame(step);
  }

  /** Writes the current frame: room keyframes into their two slots, stage layer opacities. */
  paint() {
    const [bottom, alpha] = this.room.segment(this.progress);
    for (let slot = 0; slot < 2; slot++) {
      const element = this.roomSlots[slot];
      if (!element) continue;
      const k = bottom % 2 === slot ? bottom : bottom + 1;
      const keyframe = this.room.keyframes[k] ?? null;
      if (keyframe && keyframe !== this.slotKeyframe[slot]) {
        this.slotKeyframe[slot] = keyframe;
        element.style.setProperty("--room-base", hex(keyframe.base));
        element.style.setProperty("--room-accent", hex(keyframe.accent));
        element.style.setProperty("--room-velvet", hex(keyframe.velvet));
      }
      element.style.zIndex = k === bottom ? "0" : "1";
      element.style.opacity = !keyframe ? "0" : k === bottom ? "1" : String(alpha);
    }
    const stage = this.stageElement;
    if (!stage) return;
    const weights = new Map(this.layers().map(([entry, w]) => [entry.key, w]));
    for (const layer of stage.querySelectorAll<HTMLElement>("[data-layer]")) {
      layer.style.opacity = String(weights.get(layer.dataset.layer ?? "") ?? 0);
    }
  }
}

export const environment = new EnvironmentHost();

/** The history entry a page belongs to; set by the shell. */
export const EnvironmentOwner = createContext<string | null>(null);

// ---------------------------------------------------------------- Page hook

/**
 * Reports a page's environment (Android ChromaticHeroBackdrop). `item` null: the page has no
 * artwork of its own and keeps the room it stands in. `item` undefined: the page is still loading;
 * a page seen before keeps its stored room and stage, a new one stands in the current room.
 * (On Android a returning page still holds its item; on Windows its data loads again.) `route`: a fixed route room;
 * only the stage image and its scrim strength follow the artwork. `posterOnStage` false: a poster
 * gives the room its colors but is not stretched onto the stage.
 */
export function useEnvironment(item: StageItem | null | undefined, options: { route?: Palette; posterOnStage?: boolean; preload?: StageItem[] } = {}) {
  const owner = useContext(EnvironmentOwner);
  const { route, posterOnStage = true, preload } = options;
  const known = item !== undefined;
  const source = item ? stageSource(item) : undefined;
  const hasBackdrop = !!item?.backdrop;
  const preloadKey = (preload ?? []).map(stageSource).join("|");
  const latest = useRef({ item, preload });
  latest.current = { item, preload };
  useEffect(() => {
    if (!owner) return;
    const host = environment;
    let active = true;
    const current = latest.current.item;
    if (current === undefined) {
      if (host.storedPalette(owner) === undefined) host.present(owner, route ?? host.roomTarget, null);
      return;
    }
    if (current === null) {
      host.present(owner, route ?? host.roomTarget, null);
      return;
    }
    if (!source) {
      // No artwork at all: neutral room, no stage.
      host.present(owner, route ?? NEUTRAL, null);
      return;
    }
    void host.resolver.resolve(current).then((scene) => {
      if (!active) return;
      if (!scene) {
        const lastKnown = host.resolver.lastKnown(current) ?? host.storedPalette(owner) ?? null;
        host.present(owner, fallbackRoom(route ?? null, null, lastKnown, host.roomTarget), null);
        return;
      }
      const room = route ?? scene.palette;
      const onStage = posterOnStage || hasBackdrop;
      host.present(owner, room, onStage ? host.entry(scene, room.base) : null);
      // Neighbours only after the visible scene: warms the caches for the next change.
      for (const next of latest.current.preload ?? []) void host.resolver.resolve(next);
    });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [owner, known, source, hasBackdrop, route, posterOnStage, preloadKey]);
}

// ---------------------------------------------------------------- Surfaces

const SCRIM_STOPS = [0, 36, 44, 54, 72];
const SCRIM_FACTOR = [1, 0.94, 0.74, 0.38, 0];

/** Text scrim: Environment Base from the left, strength by contrast class (Android StagePainting). */
export function scrimGradient(rgb: number, strength: number) {
  const [r, g, b] = [(rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff];
  const stops = SCRIM_STOPS.map((stop, i) => `rgb(${r} ${g} ${b} / ${+(strength * SCRIM_FACTOR[i]).toFixed(4)}) ${stop}%`);
  return `linear-gradient(to right, ${stops.join(", ")})`;
}

/** The room behind the shell: two keyframe slots that crossfade. */
export function RoomSurface({ visible }: { visible: boolean }) {
  const host = environment;
  useEffect(() => { host.paint(); }, [host]);
  return <div className={visible ? "room" : "room hidden"} aria-hidden="true">
    <div className="room-slot" ref={(element) => { host.roomSlots[0] = element; }} />
    <div className="room-slot" ref={(element) => { host.roomSlots[1] = element; }} />
  </div>;
}

/** The stage of the visible page, at the top of the scrolling content. */
export function StageSurface() {
  const host = environment;
  useSyncExternalStore(host.subscribe, host.getVersion);
  const layers = host.layers();
  useEffect(() => { host.paint(); });
  return <div className="stage" aria-hidden="true" ref={(element) => { host.stageElement = element; }}>
    {layers.map(([entry]) => <StageLayer key={entry.key} entry={entry} />)}
  </div>;
}

function StageLayer({ entry }: { entry: StageEntry }) {
  const holder = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const element = holder.current;
    if (!element) return;
    // A clone of the decoded image: the same URL comes from the document's image list, not the network.
    const image = entry.scene.image.cloneNode() as HTMLImageElement;
    image.alt = "";
    image.className = "stage-image";
    element.prepend(image);
    return () => image.remove();
  }, [entry]);
  return <div className="stage-layer" data-layer={entry.key} ref={holder}>
    <div className="stage-scrim" style={{ background: scrimGradient(entry.scrim, scrimStrength(entry.scene.palette.contrastClass)) }} />
  </div>;
}
