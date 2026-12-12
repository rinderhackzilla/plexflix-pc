// Unit tests for the pure frontend helpers. Run with `npm test` (Node's own
// test runner with type stripping; no extra dependencies).
import assert from "node:assert/strict";
import { test } from "node:test";
import { ambientColor, contrastRatio, exactMatch, gridStep, qualityBadges, requestBadge, requestableSeasons, resolutionLabel, searchOrder, titleLogo, tmdbId, toggleSeason, unique, versionLabels } from "../src/media.ts";
import type { RequestSeason, Version } from "../src/api.ts";

const version = (overrides: Partial<Version>): Version => ({
  id: null, videoResolution: null, videoCodec: null, audioCodec: null, audioChannels: null,
  container: null, bitrate: null, width: null, height: null, videoDynamicRange: null, ...overrides,
});

test("resolution labels follow the PMS value, then the height", () => {
  assert.equal(resolutionLabel(version({ videoResolution: "4k" })), "4K");
  assert.equal(resolutionLabel(version({ videoResolution: "1080" })), "1080p");
  assert.equal(resolutionLabel(version({ videoResolution: "480" })), "SD");
  assert.equal(resolutionLabel(version({ videoResolution: "sd" })), "SD");
  assert.equal(resolutionLabel(version({ height: 2160 })), "4K");
  assert.equal(resolutionLabel(version({ height: 1080 })), "1080p");
  assert.equal(resolutionLabel(version({})), null);
});

test("duplicates get one label per distinct resolution, single versions none", () => {
  assert.deepEqual(versionLabels({ versions: [version({ videoResolution: "1080" })] }), []);
  assert.deepEqual(versionLabels({ versions: [version({ videoResolution: "4k" }), version({ videoResolution: "1080" })] }), ["4K", "1080p"]);
  assert.deepEqual(versionLabels({ versions: [version({ videoResolution: "1080" }), version({ videoResolution: "1080" })] }), ["1080p"]);
});

test("quality badges describe the first version", () => {
  const best = version({ videoResolution: "4k", videoDynamicRange: "Dolby Vision", audioCodec: "truehd", audioChannels: 8 });
  assert.deepEqual(qualityBadges({ versions: [best] }), ["4K", "Dolby Vision", "TrueHD", "7.1"]);
  assert.deepEqual(qualityBadges({ versions: [] }), []);
});

test("title logos and TMDB ids come from the item's own lists", () => {
  assert.equal(titleLogo({ images: [{ kind: "coverPoster", url: "/a" }, { kind: "clearLogo", url: "/logo" }] }), "/logo");
  assert.equal(titleLogo({ images: [] }), null);
  assert.equal(tmdbId({ guids: [{ id: "imdb://tt1" }, { id: "tmdb://603" }] }), "603");
  assert.equal(tmdbId({ guids: [{ id: "tmdb://" }] }), null);
});

test("ambient colors keep light text readable", () => {
  const white: [number, number, number] = [247, 243, 245];
  const bright = new Uint8ClampedArray([240, 200, 40, 255, 250, 210, 60, 255]);
  const color = ambientColor(bright);
  assert.ok(color);
  assert.ok(contrastRatio(white, color) >= 7);
  assert.equal(ambientColor(new Uint8ClampedArray([10, 10, 10, 0])), null);
});

test("grid steps stay inside the grid", () => {
  assert.equal(gridStep("ArrowRight", 4, 5, 3), 4);
  assert.equal(gridStep("ArrowLeft", 0, 5, 3), 0);
  assert.equal(gridStep("ArrowDown", 1, 5, 3), 4);
  assert.equal(gridStep("ArrowDown", 2, 5, 3), null);
  assert.equal(gridStep("ArrowUp", 4, 5, 3), 1);
  assert.equal(gridStep("ArrowDown", 0, 5, 0), null);
  assert.equal(gridStep("End", 0, 5, 3), 4);
  assert.equal(gridStep("Enter", 0, 5, 3), null);
});

test("paged items keep their first position only", () => {
  const items = [{ ratingKey: "1" }, { ratingKey: "2" }, { ratingKey: "1" }, { ratingKey: null }, { ratingKey: null }];
  assert.deepEqual(unique(items).map((item) => item.ratingKey), ["1", "2", null, null]);
});

test("search shows films, series and episodes in that order", () => {
  const hubs = [{ kind: "episode" }, { kind: "collection" }, { kind: "show" }, { kind: "movie" }];
  assert.deepEqual(searchOrder(hubs).map((hub) => hub.kind), ["movie", "show", "episode", "collection"]);
});

test("the best match needs the exact title, not an episode", () => {
  const items = [
    { title: "Amélie", type: "episode" },
    { title: "Die fabelhafte Welt der Amélie", type: "movie" },
    { title: "Amelie!", type: "movie" },
  ];
  assert.equal(exactMatch(items, "amelie")?.title, "Amelie!");
  assert.equal(exactMatch(items, "Welt"), null);
  assert.equal(exactMatch(items, "  "), null);
});

test("request badges put availability first, then the newest request", () => {
  const title = (availability: Parameters<typeof requestBadge>[0]["availability"], request: Parameters<typeof requestBadge>[0]["request"] = null, presence: Parameters<typeof requestBadge>[0]["presence"] = "unknown") =>
    requestBadge({ availability, request, presence });
  assert.equal(title("available", "pending"), "available");
  assert.equal(title("partial", "approved"), "partial");
  assert.equal(title("untracked", null, "inLibrary"), "available");
  assert.equal(title("pending", "pending"), "pending");
  assert.equal(title("processing", "approved"), "approved");
  assert.equal(title("processing"), "processing");
  assert.equal(title("unknown", "declined"), "declined");
  assert.equal(title("unknown", "failed"), "failed");
  // Nothing on the server and no request: requestable, no badge. Unknown presence is not absence.
  assert.equal(title("untracked"), null);
  assert.equal(title("deleted", "completed"), null);
  assert.equal(title("untracked", null, "absent"), null);
});

test("season selection keeps only requestable seasons in order", () => {
  const season = (number: number, requestable: boolean): RequestSeason =>
    ({ number, name: `Season ${number}`, episodes: 10, availability: requestable ? "untracked" : "available", request: null, requestable });
  const seasons = [season(0, true), season(1, false), season(2, true), season(3, true)];
  assert.deepEqual(requestableSeasons(seasons), [0, 2, 3]);
  assert.deepEqual(toggleSeason([], 3, seasons), [3]);
  assert.deepEqual(toggleSeason([3], 0, seasons), [0, 3]);
  assert.deepEqual(toggleSeason([0, 3], 3, seasons), [0]);
  // An available season cannot be selected, and drops out of an old selection.
  assert.deepEqual(toggleSeason([1, 2], 1, seasons), [2]);
});
