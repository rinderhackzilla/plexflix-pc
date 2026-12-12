// Pure helpers for media labels and artwork-driven colors. No imports with
// runtime effects, so `npm test` runs them in Node without a WebView.
import type { Availability, Item, Presence, RequestSeason, RequestState, Version } from "./api";

/** Resolution label as Plexflix shows it on badges: 4K, 1080p, 720p, SD. */
export function resolutionLabel(version: Pick<Version, "videoResolution" | "height">): string | null {
  const raw = version.videoResolution?.toLowerCase() ?? null;
  if (raw === "4k" || (version.height ?? 0) >= 1800) return "4K";
  if (raw && /^\d+$/.test(raw)) return Number(raw) >= 700 ? `${raw}p` : "SD";
  if (raw === "sd") return "SD";
  if (raw) return raw.toUpperCase();
  if (version.height) return version.height >= 1000 ? "1080p" : version.height >= 700 ? "720p" : "SD";
  return null;
}

/**
 * Labels that tell duplicates apart: one resolution per version, in the PMS
 * order, only when an item has more than one version.
 */
export function versionLabels(item: Pick<Item, "versions">): string[] {
  if (item.versions.length < 2) return [];
  const labels = item.versions.map((version) => resolutionLabel(version) ?? "?");
  return [...new Set(labels)];
}

function channels(count: number | null): string | null {
  if (!count) return null;
  if (count >= 8) return "7.1";
  if (count >= 6) return "5.1";
  if (count === 2) return "Stereo";
  if (count === 1) return "Mono";
  return `${count} ch`;
}

function dynamicRange(value: string | null): string | null {
  if (!value) return null;
  const lower = value.toLowerCase();
  if (lower.includes("dolby vision") || lower === "dv" || lower.includes("dovi")) return "Dolby Vision";
  if (lower.includes("hdr10+")) return "HDR10+";
  if (lower.includes("hdr")) return "HDR";
  return null;
}

const AUDIO: Record<string, string> = {
  truehd: "TrueHD", eac3: "Dolby Digital+", ac3: "Dolby Digital", dca: "DTS", "dca-ma": "DTS-HD MA", dts: "DTS", aac: "AAC", flac: "FLAC", opus: "Opus",
};

/** Quality and audio badges of the best version (the first the PMS lists). */
export function qualityBadges(item: Pick<Item, "versions">): string[] {
  const version = item.versions[0];
  if (!version) return [];
  return [
    resolutionLabel(version),
    dynamicRange(version.videoDynamicRange),
    version.audioCodec ? AUDIO[version.audioCodec.toLowerCase()] ?? version.audioCodec.toUpperCase() : null,
    channels(version.audioChannels),
  ].filter((label): label is string => Boolean(label));
}

/** The title logo Plex lists for an item; `null` means the title is shown as text. */
export function titleLogo(item: Pick<Item, "images">): string | null {
  return item.images?.find((image) => image.kind === "clearLogo" && image.url)?.url ?? null;
}

/** TMDB id from the external ids, for exact matching with Seerr later (PF-13). */
export function tmdbId(item: Pick<Item, "guids">): string | null {
  const guid = item.guids?.find((entry) => entry.id.startsWith("tmdb://"));
  return guid ? guid.id.slice("tmdb://".length) || null : null;
}

export type Rgb = [number, number, number];

/**
 * The ambient color of an artwork (Chromatic Environment): the average of its
 * more saturated pixels, darkened so light text keeps at least 7:1 contrast.
 * `pixels` is RGBA data as a canvas returns it.
 */
export function ambientColor(pixels: ArrayLike<number>): Rgb | null {
  let red = 0, green = 0, blue = 0, weight = 0;
  for (let index = 0; index + 3 < pixels.length; index += 4) {
    const [r, g, b, a] = [pixels[index], pixels[index + 1], pixels[index + 2], pixels[index + 3]];
    if (a < 128) continue;
    const max = Math.max(r, g, b), min = Math.min(r, g, b);
    const saturation = max === 0 ? 0 : (max - min) / max;
    // Saturated mid-tones carry the mood; near-black and near-white pixels count little.
    const w = 0.05 + saturation * (max > 24 && min < 235 ? 1 : 0.1);
    red += r * w; green += g * w; blue += b * w; weight += w;
  }
  if (weight === 0) return null;
  let color: Rgb = [red / weight, green / weight, blue / weight];
  const white: Rgb = [247, 243, 245];
  for (let step = 0; step < 40 && contrastRatio(white, color) < 7; step++) {
    color = color.map((channel) => channel * 0.9) as Rgb;
  }
  return color.map((channel) => Math.round(channel)) as Rgb;
}

function luminance([r, g, b]: Rgb): number {
  const linear = (channel: number) => {
    const value = channel / 255;
    return value <= 0.03928 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b);
}

/** WCAG contrast ratio between two colors. */
export function contrastRatio(first: Rgb, second: Rgb): number {
  const [light, dark] = [luminance(first), luminance(second)].sort((a, b) => b - a);
  return (light + 0.05) / (dark + 0.05);
}

/** Moves keyboard focus between cards of a row or grid; returns the target index. */
export function gridStep(key: string, index: number, count: number, columns: number): number | null {
  const last = count - 1;
  switch (key) {
    case "ArrowRight": return Math.min(last, index + 1);
    case "ArrowLeft": return Math.max(0, index - 1);
    case "ArrowDown": return columns > 0 && index + columns <= last ? index + columns : null;
    case "ArrowUp": return columns > 0 && index - columns >= 0 ? index - columns : null;
    case "Home": return 0;
    case "End": return last;
    default: return null;
  }
}

/** Items in their first position; later repeats of the same key are dropped. */
export function unique<T extends { ratingKey: string | null }>(items: T[]): T[] {
  const seen = new Set<string>();
  return items.filter((item) => {
    if (!item.ratingKey) return true;
    if (seen.has(item.ratingKey)) return false;
    seen.add(item.ratingKey);
    return true;
  });
}

/** Search result order: films, then series, then episodes, then anything else the PMS adds. */
const SEARCH_ORDER = ["movie", "show", "season", "episode"];
export function searchOrder<T extends { kind: string | null }>(hubs: T[]): T[] {
  const rank = (kind: string | null) => { const index = SEARCH_ORDER.indexOf(kind ?? ""); return index < 0 ? SEARCH_ORDER.length : index; };
  return [...hubs].sort((a, b) => rank(a.kind) - rank(b.kind));
}

/** The result whose title equals the query (ignoring case, accents and punctuation), if any. */
export function exactMatch<T extends { title: string; type: string }>(items: T[], query: string): T | null {
  const fold = (text: string) => text.normalize("NFKD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/[^\p{L}\p{N}]+/gu, " ").trim();
  const wanted = fold(query);
  if (!wanted) return null;
  return items.find((item) => item.type !== "episode" && fold(item.title) === wanted) ?? null;
}

/** What a Requests title shows: available in Plex, a request in progress, or nothing (requestable). */
export type RequestBadge = "available" | "partial" | "pending" | "approved" | "processing" | "declined" | "failed" | null;

/**
 * The status of a Seerr title as one badge. Availability on the server wins,
 * then the newest request, then what Seerr tracks without a request. An exact
 * Plex match counts as available; an unknown match is never treated as absent.
 */
export function requestBadge(title: { availability: Availability; request: RequestState | null; presence: Presence }): RequestBadge {
  if (title.availability === "available") return "available";
  if (title.availability === "partial") return "partial";
  if (title.presence === "inLibrary") return "available";
  switch (title.request) {
    case "pending": return "pending";
    case "approved": return "approved";
    case "failed": return "failed";
    case "declined": return "declined";
    default: break;
  }
  if (title.availability === "processing") return "processing";
  if (title.availability === "pending") return "pending";
  return null;
}

/** Season numbers that can still be requested, in Seerr's order. */
export function requestableSeasons(seasons: RequestSeason[]): number[] {
  return seasons.filter((season) => season.requestable).map((season) => season.number);
}

/** Toggles one season in a selection, keeping only requestable seasons, sorted. */
export function toggleSeason(selected: number[], number: number, seasons: RequestSeason[]): number[] {
  const allowed = new Set(requestableSeasons(seasons));
  if (!allowed.has(number)) return selected.filter((value) => allowed.has(value));
  const next = selected.includes(number) ? selected.filter((value) => value !== number) : [...selected, number];
  return [...new Set(next)].filter((value) => allowed.has(value)).sort((a, b) => a - b);
}
