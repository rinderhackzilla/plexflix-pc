# Android reference audit

## Source and evidence

The complete Gradle project is locally available under `C:/Users/juess/orca/workspaces/Plexflix/Lead-Dev`. Its Git object store provides the two tracked snapshots below. The audit used source for implemented behavior and Android reports for historical runtime evidence.

| Snapshot | Role |
| --- | --- |
| `512cba70953b6f5d41b10504a739823f326ea57e` (`main`) | Primary reference. Adds separated app/player controllers, track panels, subtitle delay and size, pause/HUD behavior, live audio-output labeling and resolution badges for library duplicates. |
| `ff4bc9a9d04387a468fedb392f95cfa014a6ca00` (`Joe/Lead-Dev`) | Earlier release snapshot and ancestor of primary. Its history includes signing, dark/online title-logo fixes and retry, onboarding/loading and layout fixes, requested-card navigation, countdown chevrons, playback error copy and browse scroll. Primary is 19 commits ahead. |
| `2906d8ddf231e08a8eb22886cfe45db27ec7f2f8` (`Joe/troubleshoot`) | Earlier alternate Discover/Home experiment. Use the tracked 0.9.1 behavior for parity and keep this experiment available as product history. |

Both primary and release declare 0.9.1, version code 4. A read-only Fire TV ADB check confirmed the installed package `com.plexcinema.tv` is 0.9.1, version code 4, with last update `2026-12-10 18:49:09` as reported by Android. The installed APK SHA-256 `f5ab486e2f57cb2f0a8e255dc1dfd67bf44c77196baf3518a6d65dc10195e19f` matches the existing `QA-Engineer/app/build/outputs/apk/release/app-release.apk` artifact. The APK contains no verified source commit mapping. The Android workspace and installed application were left untouched.

`FEATURES.md`, `ROADMAP.md` and `CHANGELOG.md` describe earlier milestones. `TERMINOLOGY.md`, design documents, source and the production audit carry more specific product evidence. Relevant Android reports are `docs/testing/25-m5-sammelabnahme.md`, `26-qa-produktionsaudit.md`, and `06-m6-1-first-real-playback.md`. The QA audit reports 791 debug unit tests on an earlier revision and a device check of selected UI and player flows. Those are historical results tied to their reported revisions.

## Android architecture and dependencies

| Scope | Android design |
| --- | --- |
| `app` | `MainActivity`, `AppRoutes` and `ConnectedAppShell` wire Hilt, Compose navigation, onboarding, profile gates, startup and sidebar state. |
| `core:common`, `core:designsystem` | Kotlin common errors, text and logging. Compose TV components, artwork layouts, themes, animated artwork palettes, focus, branding and German/English resources. |
| `domain` | Kotlin/JVM models, repository interfaces and policies for availability, catalog completeness, requestability, navigation, recommendation ranking and media identity. |
| `data` | Repository implementations, TTL memory caches, networking, secure store backed by Android Keystore and local settings/metadata via DataStore. |
| `integrations:plex`, `integrations:seerr` | Provider auth and HTTP DTO mapping, OkHttp transport, Kotlin JSON parsers and TLS policy. MockWebServer fixtures test contracts. |
| `features:browse`, `:discover`, `:settings`, `:player` | Screen and view-model state for catalog/details, discovery/search/requests, onboarding/settings, player/trailer preview. |
| `playback` | Media3 ExoPlayer/HLS, Android capability probe, player session, Plex decision/fallback, track maps, seek/resume, timeline and next-episode policy. |
| `experiments:blurcmp`, `build-logic` | Vendored Compose backdrop implementation used by the app and separate debug probes. Included Gradle convention build. Prototype, QA scripts and screenshots are supporting evidence. |

The Gradle version catalog pins Kotlin 2.1.10, AGP 8.9.1, Compose BOM 2025.02, TV Material 1.0, Hilt 2.55, Navigation Compose 2.8.8, Media3 1.5.1, OkHttp 4.12, DataStore 1.1.2, coroutines 1.10.1, serialization JSON 1.8, Tink 1.15, ZXing 3.5.3 and Coil 2.7. Retrofit is declared in the catalog. The Android app targets SDK 35 with min SDK 25 and uses Compose TV and Fire TV input conventions. Windows equivalents are in the [parity matrix](parity.md).

## Plex identity and connection contracts

1. Android creates an installation client identifier, registers an Ed25519 public JWK using `POST https://clients.plex.tv/api/v2/pins` with `strong=false`, displays a four-character code and QR for `plex.tv/link`, and polls `GET /api/v2/pins/{id}` with a signed `deviceJWT`. Pending, expired, failed, and successful attempts have distinct outcomes. Plex also documents a strong-PIN browser flow and a nonce-based refresh using `GET /api/v2/auth/nonce` and `POST /api/v2/auth/token`. Windows retains QR and opens the official link page in the system browser for manual entry, with bounded polling and protected device keys. [Plex authentication documentation](https://developer.plex.tv/pms/)
2. Android verifies the account via `GET /api/v2/user` and retrieves server resources with `GET /api/v2/resources?includeHttps=1&includeRelay=1&includeIPv6=1`. Resources carry `machineIdentifier`, access credentials and candidate URIs with local/relay/protocol attributes. Prefer verified local HTTPS (`plex.direct` where available), then remote direct HTTPS, then relay. Probe server root identity and `/library/sections`. A TLS/DNS or permissions failure needs a separate UX state. Android stores discovered resources and uses one active server.
3. Android lists Plex Home profiles with `GET /api/v2/home/users` and switches via `POST /api/v2/home/users/{uuid}/switch` with an optional profile PIN. It resolves profile-specific server access from resources after a switch, has a remembered/auto-login profile policy, and separates profile sign-out from account disconnect. Verify managed and restricted profiles against current Plex. In particular test refresh after sleep, wrong or required PIN, missing server access and revocation without elevating across profiles.

## Catalog and playback contracts

These are Android-observed paths, parameters and behaviors. Confirm response shapes and support against the published API and real supported versions before shipping.

| Surface | Android wire contract and behavior |
| --- | --- |
| Home and libraries | `GET /library/sections`, `/hubs/continueWatching/items` with On Deck fallbacks, `/library/recentlyAdded` with section fallbacks, `/library/sections/{id}/all`. Paged containers use start/size and request GUIDs. Missing library list or incomplete pages surface errors. Pins scope browsing, matching and recommendations. |
| Details and search | `GET /library/metadata/{ratingKey}`, `/children`, `/similar`, `/extras`, `/clearLogos`, and `/hubs/search`. Collections use section collections and collection children (metadata children fallback). Logo selection covers local and external candidates, with text fallback. Local trailer previews and provider-hosted extras need entitlement and origin checks. |
| User actions | Android uses `PUT /:/scrobble`, `PUT /:/unscrobble` and `PUT /actions/removeFromContinueWatching` for context actions. Playback has a separate scrobble call. Bind writes to the original PMS, media and profile. |
| Playback | Fetch metadata with `includeMarkers=1&includeChapters=1`. Read media variants, selected part and stream IDs. Fetch direct part data or use `/video/:/transcode/universal/decision` and HLS `start.m3u8` for managed stream modes. The planner uses actual client capabilities, chosen quality and server decision, with bounded fallbacks. |
| Session sync | Android uses `GET /:/timeline` with state, media key, position and duration, plus scrobble for completion, transcode ping/stop and `GET /status/sessions` for diagnostics. Position is in milliseconds. Android reports about every 10 seconds during playback and on state transitions. Resume starts at zero below a 5-second offset, at 90% completion, or within the last 60 seconds of a title at least five minutes long. Natural end or playback of at least 90% qualifies for watched reporting. Next/previous episodes use app-level adjacency. Verify any server play queue contract independently. |

## Seerr and enrichment contracts

- Seerr is configured by URL, probed via `GET /api/v1/status`, signed in via `POST /api/v1/auth/plex` with the active Plex `authToken`, and queried using the resulting session cookie. `/auth/me` and `/auth/logout` validate/end the session. A 401 expires the cookie. A 403, malformed response or upstream outage has its own recovery state. Android allows some local HTTP endpoints. Windows carries private LAN HTTP forward with an endpoint-specific warning and confirmation because the active Plex credential is sent to the configured endpoint. [Seerr API](https://docs.seerr.dev/api/seerr-api/)
- Search uses `GET /api/v1/search` with URL-encoded query. Discover uses `/discover/trending`, `/discover/movies` and an available `/discover/tv` adapter. Current Discover rows follow the primary UI and its tests. Requests detail uses `/movie/{tmdbId}` and `/tv/{tmdbId}`, similar endpoints and `/person/{id}` plus combined credits. Several calls hard-code German content in Android independently of UI language.
- My Requests pages `GET /api/v1/request?take=…&skip=…&sort=added`; bounded title lookups fill missing display metadata. `POST /api/v1/request` sends `mediaType`, `mediaId` (TMDB), `is4k` and, for series, a season array or the adapter’s explicit all-seasons fallback. Season zero represents specials when offered. Separate media availability from request approval/failure, respect quota and permissions, and refresh after submission.
- Match Seerr and Plex by exact TMDB ID and media type. A successful complete catalog supports confirmed absence. An incomplete catalog, missing ID, or same-title/year candidate without a usable ID stays unknown. The same predicate gates requests and routing across Discover, Search, Home and details.
- Home trending supports Seerr, Plex Discover (`discover.provider.plex.tv/hubs/promoted`) and a conditional Trakt source (`movies/trending`, `shows/trending`, configured client ID). Trakt is not carried over to Windows: the owner confirmed on 2026-12-12 that it is not a requirement. Plex online metadata uses `metadata.provider.plex.tv/library/metadata/matches` for TMDB-based enrichment. Artwork also uses external images, including TMDB. Validate provider access and allowed usage before relying on these for parity.

## Core models to reimplement

| Android model families | Fields and invariants to carry across |
| --- | --- |
| `PlexSessionSnapshot`, `PlexHomeSessionSnapshot`, `PlexServerInfo`, `PlexLibrarySection` | Account/profile identity, scoped server access, machine ID, connection candidates, section type and pin state, active-context revision. Separate secrets from display snapshots. |
| `MediaRef`, `MediaItem`, `SeriesDetail`, `Season`, `Episode`, `PlexCollection` | Server-scoped IDs, GUIDs and type, related keys, localized titles/text, artwork/logos, runtime/specs, watched count and offset. Distinguish movie, show, season, episode, specials and versions. |
| `SeerrMediaDetail`, `SeerrTvSeason`, `SeerrRequest`, `UnifiedSearchResult` | TMDB IDs, source health, per-title/per-season status, permission/request state and exact match with an optional Plex reference. Keep unknown separate from confirmed absence. |
| `PlexMediaPartInfo`, `PlaybackPlan`, `PlexPlaybackSessionInfo`, `PlaybackDiagnosticsSnapshot` | Parts, streams, language/flags, codecs and technical capabilities, markers/chapters, negotiated mode, reason and scoped sessions. Local player observations and PMS observations have distinct provenance. |

## Defects and carry-forward work

- Android QA found focus loss and incorrect restoration when switching top-level routes or returning to Home, cut-off title/synopsis text, request detail focus problems, and duplicates without resolution labeling. Later commits fix specific cases. Desktop acceptance should reproduce history, base-route switching, stale results and duplicate media IDs using keyboard and pointer.
- Fixed home-network assumptions, a dead TLS preference and a hard-coded audio label appear in Android history. Resolve Windows connections dynamically, expose connection state and actual audio output, and qualify unavailable device data.
- Earlier Android plans list some unshipped capabilities. The later primary snapshot implements subtitle delay and size, so the older report’s offset finding is superseded. Screensaver, library icons, advanced audio enhancements, automatic display refresh switching and MediaSession require scope review. The matrix records them separately.
