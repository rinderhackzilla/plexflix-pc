// Pure helpers for media labels and artwork-driven colors. No imports with
// runtime effects, so `npm test` runs them in Node without a WebView.
import type { Item, Version } from "./api";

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
