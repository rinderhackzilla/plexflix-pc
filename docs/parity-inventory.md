# Android parity inventory

**Status: working inventory, 2026-12-11, reviewed 2026-12-12.** Trakt is not part of the scope (owner correction, 2026-12-12) and is not listed. It lists every Android screen, function, interaction and state that the repository documents and says how far Plexflix for Windows has come on each. It complements the [parity matrix](parity.md), which stays the acceptance reference: every entry below belongs to exactly one PF row, and no row is changed, removed or deferred by this list.

## Evidence and limits

- **Source.** Everything on the Android side comes from this repository's documents: the [source audit](android-reference.md), the [parity matrix](parity.md) and the [requirements](requirements-and-roadmap.md). The Android source (`C:/Users/juess/orca/workspaces/Plexflix/Lead-Dev`, snapshots `512cba70` and `ff4bc9a9`) was not reachable from the environment that wrote this list. Nothing here is taken from the Android code itself, and no Android detail was guessed.
- **Not documented.** Where the documents name a feature but not its details (for example the names and colors of the five palettes, the exact Home row order or the recommendation ranking), the entry says so. Those details must be read from the Android source on the owner's PC before the row is accepted.
- **Windows state.** "Complete" means implemented on branch `stage1-closeout` and covered by offline tests where the logic allows it. It does **not** mean accepted: no Windows build, WebView or PMS was available, so every entry still needs its live check ([Stage 1](stage-1-acceptance.md#remaining-live-checks), [Stage 2](stage-2.md#live-checks)).

| State | Meaning |
| --- | --- |
| Complete | Implemented as the documents describe it; live check pending. |
| Partial | Some of the documented behavior is implemented; the gap is named. |
| Not started | Nothing implemented yet; the stage that carries it is named. |
| Blocked | Can be built only after an approval or a precondition outside the code; the blocker is named. |
| Needs Android source | The documents name the feature but not the details needed to build it faithfully; they have to be read from the Android source. |

## Screens

| Android screen (documented evidence) | Row | Windows state | Gap or blocker |
| --- | --- | --- | --- |
| Welcome and cinematic wordmark/loading (`OnboardingScreens`, `core:designsystem`) | PF-01, PF-04 | Partial | Opening screen shows the wordmark while the session loads. The Android loading animation itself is not documented. |
| Plex PIN/QR sign-in with countdown (`PlexConnectScreen`) | PF-01 | Complete | Stage 1 live checks L1–L2. |
| Server choice and connection test (`PlexConnectionSelector`) | PF-02 | Complete | Single PMS opens by itself (ADR-008). Manual PMS entry is an open scope question in the matrix. |
| Profile gate with avatars and PIN (`PlexHomeUserScreens`) | PF-03 | Complete | Protected and managed profiles need a matching profile on the owner's account. |
| Requests setup during onboarding, skippable (`OnboardingScreens`) | PF-01, PF-12 | Not started | Stage 4. Settings already checks an endpoint against the LAN policy without storing or contacting it. |
| Home (`HomeScreen`) | PF-06 | Partial | Hero, Continue Watching, Recently Added (grouped per season) and the PMS's own recommendation hubs are built. Trending hero sources, personalized ranking and Discover rows on Home need Stage 4 providers. Android row order is not documented. |
| Library home with All and Collections (`LibraryDestinationScreens`) | PF-07 | Partial | Overview from the PMS section hubs, All grid, Collections and collection pages are built. Pins wait for migration 003; the muted hero trailer needs playback (ADR-007). |
| Movie details (`MovieDetailScreen`) | PF-08 | Partial | Artwork, clear logo with text fallback, expandable synopsis, metadata, quality and audio badges, cast, extras, versions and similar titles are built. Continue and restart need playback. |
| Series, season and episode details (`SeriesDetailScreen`) | PF-08 | Partial | Seasons, episode list with progress, next-up and watched states are built. Playback controls need ADR-007. |
| Actor detail (`ActorDetailScreen`, `ActorDetailUseCase`) | PF-09 | Partial | Portrait and credits from the owner's libraries are built. The biography comes from Seerr `/person/{id}` (Stage 4). Provider trailers need playback. |
| Discover (`DiscoverScreens`) | PF-13 | Partial | The screen exists with its three documented sections (trending, popular films, My Requests) and shows that their source is not connected. Content needs the Stage 4 Seerr client and the Plex Discover provider. |
| Unified search (`DiscoverScreens`, unified search policies) | PF-11 | Partial | PMS search with films, series and episodes, best exact match and keyboard flow is built. Suggested start rows are not documented in detail; Seerr results follow in Stage 4. |
| Requests detail (`SeerrDetailScreen`) | PF-14 | Not started | Stage 4. |
| Player and OSD (`PlayerOsd`, `TrackSelectionPanel`) | PF-15–PF-17 | Blocked | Needs the owner's approval of ADR-007 and the Windows playback spike. |
| Settings hierarchy Player, Audio, Connections, Theme, About (`SettingsScreen`, `SettingsHierarchy`) | PF-18 | Partial | The five sections exist with an account section. Player and audio settings follow with playback; palettes are not documented. |

## Functions

| Android function | Row | Windows state | Gap or blocker |
| --- | --- | --- | --- |
| Continue Watching from the PMS hub with On Deck fallback, with progress and remaining time | PF-06 | Complete | Live check S1. |
| Recently Added with section fallbacks, series/seasons/episodes | PF-06 | Complete | Episodes of one season collapse into the season with a count of new episodes. Live check S1. |
| Home hero from trending with fallback (`HomeHeroUseCase`) | PF-06, PF-19 | Partial | Local fallback only (first started title with a backdrop, then the newest one). Trending from Seerr and Plex Discover needs Stage 4. |
| Personalized recommendations (`HomeRowPolicy`, recommendation ranking) | PF-06 | Partial | The PMS's own section hubs are shown, without Android's ranking, which is not documented. Which hub identifiers count as recommendations still needs a live check. |
| Title logos with text fallback (`/clearLogos`, dark/online logo fixes) | PF-08 | Partial | Uses the item's `clearLogo` image. The `/clearLogos` endpoint and online logo candidates are not used yet. |
| Quality and audio badges, duplicate resolution labels | PF-08 | Complete | Badges on details; duplicates carry their resolutions on the poster. |
| Similar titles, extras | PF-08, PF-09 | Complete | Extras are listed; playing them needs ADR-007. |
| Next-up episode | PF-08 | Complete | Started unwatched episode first, else the first unwatched one, specials last. |
| Actor credits from the libraries | PF-09 | Complete | Movie and series libraries are searched in parallel; one failing library does not hide the others. |
| Library grids with paging, sort, genre, unwatched and alphabet | PF-07 | Complete | Repeated items are dropped while paging. Live check S2. |
| Collections and collection detail | PF-07 | Complete | Live check S2. |
| Library pins per server and profile | PF-07 | Blocked | Needs schema migration 003, planned after the Stage 1 live checks L0–L5 pass. |
| Context actions watched, unwatched, remove from Continue Watching, go to series or season | PF-10 | Complete | Live check S4. |
| Seerr endpoint, LAN HTTP policy, connection test, Plex SSO, session | PF-12 | Partial | Endpoint classification is built and tested (HTTPS, private HTTP with warning and confirmation, public HTTP rejected). Connecting, credentials and sessions are Stage 4 and keep ADR-006. |
| Requests, request status and exact TMDB matching | PF-13, PF-14 | Partial | Exact matching by TMDB id and media type is built and tested: absence is confirmed only for a complete catalog, anything else stays unknown. Request status, requesting and the Seerr client are Stage 4. |
| Trending sources Seerr and Plex Discover, Plex online metadata, TMDB artwork | PF-19 | Not started | Stage 4. |
| Playback, tracks, subtitles, timeline, skip and autoplay | PF-15–PF-17 | Blocked | ADR-007. |
| German and English | PF-04 | Complete | Live check S7. |
| Five palettes | PF-04 | Needs Android source | Names and colors are not documented; one Plexflix palette is in use. |
| Animated artwork palettes (Chromatic Environment) | PF-04 | Partial | The shell takes its light from the current hero or details artwork, darkened to keep 7:1 text contrast. Android's animation behavior is not documented. |

## Interactions

| Android interaction | Row | Windows equivalent | State |
| --- | --- | --- | --- |
| Directional focus on rows and grids | PF-05 | Arrow keys move between cards in a row, grid or episode list and to the nearest card of the next row; Home and End jump to the ends. | Complete, live check S6 |
| Back chains with remembered card and scroll | PF-05 | Alt+Left, mouse back button and Backspace; scroll, focused card, library tab, sort and filters are restored. | Complete, live check S6 |
| Long press for actions | PF-10 | Right-click, context-menu key, Shift+F10. | Complete |
| Frosted sidebar | PF-04, PF-05 | Frosted sidebar with Home, Discover, Search, libraries, Settings and the profile; an icon rail in narrow windows. | Complete |
| Home recovery and focus fixes after top-level switches | PF-05 | Top-level destinations replace the history; focus goes to the page heading. | Complete, live check S6 |
| Exit confirmation | PF-05 | Not built; open scope question in the matrix. | Not started |
| Hover and selection | PF-04 | Cards lift on hover and focus, rows show scroll buttons on hover. Desktop-only addition. | Complete |

## States

| State | Row | Windows state |
| --- | --- | --- |
| Loading per section | PF-06 | Skeletons for hero, rows, grids and details; each Home row loads and fails on its own. |
| Empty libraries and empty results | PF-06, PF-07, PF-11 | Own empty messages for rows, grids, collections, credits and search. |
| Server unreachable and reconnect | PF-02 | Offline banner with retry; views read again when the server is back. |
| Profile or server change | PF-03 | Late results are discarded by generation; views show no data of the previous profile, and navigation starts over at Home. |
| Source not connected (Seerr, trending) | PF-13, PF-19 | Discover and Settings name the missing source. |
| Reduced motion, high contrast | PF-04 | Animations off with reduced motion; artwork backgrounds hidden in Windows contrast themes. |

## Summary by state

Counted per PF row, by its weakest part that is in scope today.

| State | Rows |
| --- | --- |
| Complete (live check pending) | PF-01, PF-02, PF-03, PF-10 |
| Partial | PF-04, PF-05, PF-06, PF-07, PF-08, PF-09, PF-11, PF-12, PF-13, PF-18 |
| Not started | PF-14, PF-19 (Stage 4) |
| Blocked | PF-15, PF-16, PF-17 (approval of ADR-007); library pins in PF-07 (migration 003 after the Stage 1 live checks) |

## Details that need the Android source

The repository documents name these points but not enough to build them as the Android app has them. They are read from the Android source (`C:/Users/juess/orca/workspaces/Plexflix/Lead-Dev`) before the rows are accepted; nothing is guessed until then.

| Point | Row | What is missing |
| --- | --- | --- |
| Design tokens of Velvet Gallery | PF-04 | Colors, type scale, spacing, corner radii and card proportions of `core:designsystem`. The Windows theme uses its own values in the documented direction. |
| Five palettes | PF-04 | Names, colors and how the user picks them (`ThemePreset`). |
| Chromatic Environment | PF-04 | How the animated artwork palettes are derived and animated. |
| Wordmark and loading animation | PF-01, PF-04 | The cinematic loading sequence. |
| Home row order and recommendation ranking | PF-06 | `HomeRowPolicy` and the ranking policy in `domain`. |
| Hero source order and fallback | PF-06, PF-19 | `HomeHeroUseCase`: which source wins and what the fallback shows. |
| Library home rows and hero trailer | PF-07 | `LibraryDestinationScreens`, `LibraryBrowserPolicy`. |
| Logo selection | PF-08 | Use of `/clearLogos` and the online logo candidates. |
| Search start rows | PF-11 | The suggested rows shown before typing. |
| Seerr setup paths | PF-12 | Whether API-key, admin or local login were exposed (scope register). |
| Settings contents | PF-18 | Every option of `SettingsHierarchy` with its defaults. |
| Exit confirmation and back behavior | PF-05 | Android's exit confirmation and startup/back stack (scope register). |
