import { convertFileSrc, invoke } from "@tauri-apps/api/core";

export type Profile = { uuid: string; title: string; protected: boolean };
export type Server = { id: string; name: string };
export type Library = { id: string; title: string; kind: string };
export type Snapshot = {
  signedIn: boolean;
  profiles: Profile[];
  activeProfile: string | null;
  servers: Server[];
  activeServer: string | null;
  serverReachable: boolean;
  libraries: Library[];
};
export type Attempt = { id: string; shortCode: string | null; qrUrl: string | null; expiresIn: number };

export type Tag = { tag: string };
export type Person = { id: string | null; tag: string; role: string | null; thumb: string | null };
export type Version = {
  id: string | null;
  videoResolution: string | null;
  videoCodec: string | null;
  audioCodec: string | null;
  audioChannels: number | null;
  container: string | null;
  bitrate: number | null;
  width: number | null;
  height: number | null;
  videoDynamicRange: string | null;
};
export type Item = {
  ratingKey: string | null;
  type: string;
  title: string;
  originalTitle: string | null;
  year: number | null;
  thumb: string | null;
  art: string | null;
  parentThumb: string | null;
  grandparentThumb: string | null;
  summary: string | null;
  tagline: string | null;
  contentRating: string | null;
  studio: string | null;
  rating: number | null;
  audienceRating: number | null;
  originallyAvailableAt: string | null;
  duration: number | null;
  viewOffset: number | null;
  viewCount: number | null;
  leafCount: number | null;
  viewedLeafCount: number | null;
  childCount: number | null;
  index: number | null;
  parentIndex: number | null;
  parentTitle: string | null;
  parentRatingKey: string | null;
  grandparentTitle: string | null;
  grandparentRatingKey: string | null;
  librarySectionID: string | null;
  addedAt: number | null;
  genres: Tag[];
  directors: Tag[];
  cast: Person[];
  versions: Version[];
  writers: Tag[];
  countries: Tag[];
  images: { kind: string; url: string }[];
  guids: { id: string }[];
  subtype: string | null;
  /** Episodes of one season added together, when Recently Added groups them. */
  newEpisodes?: number;
};
export type Page = { items: Item[]; offset: number; total: number | null };
export type Choice = { key: string | null; title: string; size: number | null };
export type Hub = { title: string; kind: string; identifier: string; items: Item[] };
export type Row = { items: Item[]; error?: Failure };
export type Home = { hero: Item | null; continueWatching: Row; recentlyAdded: Row; recommendations: Hub[] };
export type Filters = { genres: Choice[]; letters: Choice[] };
export type Details = { item: Item; children: Item[]; similar: Item[]; extras: Item[]; nextUp: Item | null };
export type Credits = { library: string; title: string; items: Item[] };
export type Assessment =
  | { kind: "secure"; endpoint: string }
  | { kind: "privateHttp"; endpoint: string; resolves: boolean }
  | { kind: "rejected"; reason: "invalid" | "publicHttp" | "scheme" };
export type Browse = { sort: string; genre: string | null; unwatched: boolean };

/** Requests (Seerr/Jellyseerr). */
export type MediaType = "movie" | "tv";
export type Availability = "untracked" | "unknown" | "pending" | "processing" | "partial" | "available" | "removed" | "deleted";
export type RequestState = "pending" | "approved" | "declined" | "failed" | "completed" | "unknown";
/** Exact TMDB match in the Plex catalog; `unknown` is never treated as absent. */
export type Presence = "inLibrary" | "absent" | "unknown";
export type RequestTitle = {
  mediaType: MediaType;
  id: number;
  title: string;
  year: string | null;
  overview: string | null;
  poster: string | null;
  backdrop: string | null;
  availability: Availability;
  request: RequestState | null;
  presence: Presence;
  libraryKey: string | null;
};
export type TitleRow = { items: RequestTitle[]; error?: Failure };
/** Trending comes from Seerr first, then Plex Discover (owner decision, 2026-12-12). */
export type TrendingSource = "seerr" | "plexDiscover";
export type Discover = { trending: TitleRow; trendingSource: TrendingSource | null; popular: TitleRow; requests: TitleRow };
export type Trending = TitleRow & { source: TrendingSource | null };
export type RequestSeason = {
  number: number;
  name: string;
  episodes: number | null;
  availability: Availability;
  request: RequestState | null;
  requestable: boolean;
};
export type CastMember = { name: string; character: string | null; photo: string | null };
export type RequestDetail = RequestTitle & {
  tagline: string | null;
  genres: string[];
  runtime: number | null;
  cast: CastMember[];
  seasons: RequestSeason[];
  requestable: boolean;
};
export type Quota = { days: number | null; limit: number | null; used: number | null; remaining: number | null; restricted: boolean };
export type TitlePage = { detail: RequestDetail; similar: RequestTitle[]; quota: Quota | null };
export type SeerrSnapshot = { endpoint: string | null; secure: boolean; connected: boolean; user: string | null; version: string | null };
export type Outcome = { kind: "created"; state: RequestState } | { kind: "nothingToRequest" };

/** Error from the Rust side: `code` selects the translation, `message` is the English fallback. */
export type Failure = { code: string; message: string; status?: number };

export function asFailure(error: unknown): Failure {
  if (typeof error === "object" && error !== null && "code" in error && "message" in error) {
    return error as Failure;
  }
  return { code: "unknown", message: String(error) };
}

export async function call<T>(command: string, args?: Record<string, unknown>): Promise<T> {
  try {
    return await invoke<T>(command, args);
  } catch (error) {
    throw asFailure(error);
  }
}

export const SORTS = ["titleSort", "titleSort:desc", "addedAt:desc", "originallyAvailableAt:desc", "rating:desc", "lastViewedAt:desc"] as const;

/** Artwork through the Rust artwork protocol; the PMS credential never reaches the WebView. */
export function artwork(source: string | null | undefined, width: number, height: number): string | undefined {
  if (!source) return undefined;
  const scale = Math.min(2, Math.max(1, Math.round(window.devicePixelRatio || 1)));
  return convertFileSrc(`${width * scale}x${height * scale}${source}`, "art");
}

/** Artwork at exactly this size, independent of the screen scale (the Chromatic Environment samples it). */
export function artworkExact(source: string, width: number, height: number): string {
  return convertFileSrc(`${width}x${height}${source}`, "art");
}

export const playable = (item: Item) => item.type === "movie" || item.type === "episode";
export const watched = (item: Item) =>
  item.leafCount ? (item.viewedLeafCount ?? 0) >= item.leafCount : (item.viewCount ?? 0) > 0;
