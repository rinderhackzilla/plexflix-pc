# Android parity inventory

**Status: working inventory, 2026-12-11, reviewed 2026-12-12, updated for [Stage 4](stage-4.md) on 2026-12-12.** Trakt is not part of the scope (owner correction, 2026-12-12) and is not listed. It lists every Android screen, function, interaction and state that the repository documents and says how far Plexflix for Windows has come on each. It complements the [parity matrix](parity.md), which stays the acceptance reference: every entry below belongs to exactly one PF row, and no row is changed, removed or deferred by this list.

## Evidence and limits

- **Source.** Since 2026-12-12 the Android source is in the repository under [`reference/`](../reference/REFERENCE.md) (snapshot `512cba7`, read only), and the [Android source analysis](android-analysis.md) records what is read from it. Rows marked *(source)* are checked against that code; the others still rest on this repository's documents: the [source audit](android-reference.md), the [parity matrix](parity.md) and the [requirements](requirements-and-roadmap.md). No Android detail was guessed.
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
| Welcome and cinematic wordmark/loading (`OnboardingScreens`, `core:designsystem`) | PF-01, PF-04 | Partial *(source)* | The Android loading screen is built: gradient, the original wordmark, spinner, "Wird geladen", and after 25 s the restart offer (on Windows a window reload). The welcome steps of onboarding are part of PF-12 and not built yet. |
| Plex PIN/QR sign-in with countdown (`PlexConnectScreen`) | PF-01 | Complete | Stage 1 live checks L1–L2. |
| Server choice and connection test (`PlexConnectionSelector`) | PF-02 | Complete | Single PMS opens by itself (ADR-008). Manual PMS entry is an open scope question in the matrix. |
| Profile gate with avatars and PIN (`PlexHomeUserScreens`) | PF-03 | Complete | Protected and managed profiles need a matching profile on the owner's account. |
| Requests setup during onboarding, skippable (`OnboardingScreens`) | PF-01, PF-12 | Not started | Requests are connected in Settings > Connections ([Stage 4](stage-4.md)); the onboarding step is not built. |
| Home (`HomeScreen`) | PF-06 | Partial | Hero, Continue Watching, Recently Added (grouped per season) and the PMS's own recommendation hubs are built. Trending hero sources, personalized ranking and Discover rows on Home need Stage 4 providers. Android row order is not documented. |
| Library home with All and Collections (`LibraryDestinationScreens`) | PF-07 | Partial | Overview from the PMS section hubs, All grid, Collections and collection pages are built. Pins wait for migration 004; the muted hero trailer needs playback (ADR-007). |
| Movie details (`MovieDetailScreen`) | PF-08 | Partial | Artwork, clear logo with text fallback, expandable synopsis, metadata, quality and audio badges, cast, extras, versions and similar titles are built. Continue and restart need playback. |
| Series, season and episode details (`SeriesDetailScreen`) | PF-08 | Partial | Seasons, episode list with progress, next-up and watched states are built. Playback controls need ADR-007. |
| Actor detail (`ActorDetailScreen`, `ActorDetailUseCase`) | PF-09 | Partial | Portrait and credits from the owner's libraries are built. The biography comes from Seerr `/person/{id}` (Stage 4). Provider trailers need playback. |
| Discover (`DiscoverScreens`) | PF-13 | Partial | Trending hero, Trending, Popular films and My Requests with request status and Plex match; trending from Seerr, else Plex Discover; each row fails on its own; rows without Requests link to the settings. Open: the Android hero form, full request history. |
| Unified search (`DiscoverScreens`, unified search policies) | PF-11 | Partial | PMS search with films, series and episodes, best exact match and keyboard flow is built, with a Requests row from Seerr when connected; a Seerr error stays in its own row. Suggested start rows are not documented in detail. |
| Requests detail (`SeerrDetailScreen`) | PF-14 | Partial | Artwork, metadata, status, cast, similar titles, film request and per-season selection with specials, compact confirmation, duplicate, permission and quota feedback, unclear sends and "Open in Plex" are built ([Stage 4](stage-4.md)). Open: cast links to a Seerr person page, request entry points from Plex details (not documented). |
| Player and OSD (`PlayerOsd`, `TrackSelectionPanel`) | PF-15–PF-17 | Blocked | Needs the owner's approval of ADR-007 and the Windows playback spike. |
| Settings hierarchy Player, Audio, Connections, Theme, About (`SettingsScreen`, `SettingsHierarchy`) | PF-18 | Partial | The five sections exist with an account section. Player and audio settings follow with playback; palettes are not documented. |

## Functions

| Android function | Row | Windows state | Gap or blocker |
| --- | --- | --- | --- |
| Continue Watching from the PMS hub with On Deck fallback, with progress and remaining time | PF-06 | Complete | Live check S1. |
| Recently Added with section fallbacks, series/seasons/episodes | PF-06 | Complete | Episodes of one season collapse into the season with a count of new episodes. Live check S1. |
| Home hero from trending with fallback (`HomeHeroUseCase`) | PF-06, PF-19 | Partial | Seerr trending, then Plex Discover, then the local choice (owner decision 2026-12-12). Live checks R11–R12 pending; Android's own order is not documented. |
| Personalized recommendations (`HomeRowPolicy`, recommendation ranking) | PF-06 | Partial | The PMS's own section hubs are shown, without Android's ranking, which is not documented. Which hub identifiers count as recommendations still needs a live check. |
| Title logos with text fallback (`/clearLogos`, dark/online logo fixes) | PF-08 | Partial | Uses the item's `clearLogo` image. The `/clearLogos` endpoint and online logo candidates are not used yet. |
| Quality and audio badges, duplicate resolution labels | PF-08 | Complete | Badges on details; duplicates carry their resolutions on the poster. |
| Similar titles, extras | PF-08, PF-09 | Complete | Extras are listed; playing them needs ADR-007. |
| Next-up episode | PF-08 | Complete | Started unwatched episode first, else the first unwatched one, specials last. |
| Actor credits from the libraries | PF-09 | Complete | Movie and series libraries are searched in parallel; one failing library does not hide the others. |
| Library grids with paging, sort, genre, unwatched and alphabet | PF-07 | Complete | Repeated items are dropped while paging. Live check S2. |
| Collections and collection detail | PF-07 | Complete | Live check S2. |
| Library pins per server and profile | PF-07 | Blocked | Needs schema migration 004 (003 holds the saved Requests connection), planned after the Stage 1 live checks L0–L5 pass. |
| Context actions watched, unwatched, remove from Continue Watching, go to series or season | PF-10 | Complete | Live check S4. |
| Seerr endpoint, LAN HTTP policy, connection test, Plex SSO, session | PF-12 | Partial | Built and tested under ADR-006: endpoint classification, consent for the exact endpoint, pinned private HTTP with a fresh DNS check per request, no redirects, `/status`, Plex sign-in, `/auth/me`, logout, re-sign-in on 401, profile switching. The endpoint, its confirmation and each profile's session are kept across restarts with DPAPI (migration 003, owner decision 2026-12-12); live checks R13–R16 pending. |
| Requests, request status and exact TMDB matching | PF-13, PF-14 | Partial | Exact matching, request status per title and season, film and season requests with 201, 202, 403 and 409 handled, and unclear sends are built and tested offline. Live checks R4–R8 pending. |
| Trending sources Seerr and Plex Discover, Plex online metadata, TMDB artwork | PF-19 | Partial | Seerr first, Plex Discover as fallback (owner decision 2026-12-12) on Discover and the Home hero, and TMDB artwork through the `art` protocol are built and tested offline. The Plex Discover answer is unverified. Plex online metadata is not built. |
| Playback, tracks, subtitles, timeline, skip and autoplay | PF-15–PF-17 | Blocked | ADR-007. |
| German and English | PF-04 | Complete | Live check S7. |
| Five palettes | PF-04 | Complete *(source)* | Default, Sapphire Night, Amethyst Dusk, Orchid Noir and Deep Petrol with the Android ids and values, chosen in Settings > Theme and kept for the Windows user. Live check: switch every preset and restart. |
| Animated artwork palettes (Chromatic Environment) | PF-04 | Partial | Built after the Android source *(source)*: the extractor gives the Android reference results for all seven test images, with route rooms, stage mask and scrim, three-keyframe room transitions in 500 ms, per-page ownership and the fallback chain. Not yet seen in the Windows app; the visual check on the owner's PC is open. Search has its room but no focus panel yet (PF-11), library sections have no hero yet (PF-07). |

## Interactions

| Android interaction | Row | Windows equivalent | State |
| --- | --- | --- | --- |
| Directional focus on rows and grids | PF-05 | Arrow keys move between cards in a row, grid or episode list and to the nearest card of the next row; Home and End jump to the ends. | Complete, live check S6 |
| Back chains with remembered card and scroll | PF-05 | Alt+Left, mouse back button and Backspace; scroll, focused card, library tab, sort and filters are restored. | Complete, live check S6 |
| Long press for actions | PF-10 | Right-click, context-menu key, Shift+F10. | Complete |
| Frosted sidebar | PF-04, PF-05 | The Android navigation island in look *(source)*: 256 dp frosted glass in the theme tint, 20 dp from the edge, radius 26 dp, 40 dp items with icon circles, accent pill in focus. On Windows it stays open beside the content; an icon rail in narrow windows. Android's slide-over behavior and entries are checked with PF-05. | Partial |
| Home recovery and focus fixes after top-level switches | PF-05 | Top-level destinations replace the history; focus goes to the page heading. | Complete, live check S6 |
| Exit confirmation | PF-05 | Not built; open scope question in the matrix. | Not started |
| Hover and selection | PF-04 | Android focus *(source)*: the 2 dp ring 3 dp outside, white α 0.05 over the artwork, no scaling of cards; pills fill with the theme accent and scale 1.02. Mouse hover (Windows only) shows the same light overlay without the ring; rows show scroll buttons on hover. | Complete |

## States

| State | Row | Windows state |
| --- | --- | --- |
| Loading per section | PF-06 | Skeletons for hero, rows, grids and details; each Home row loads and fails on its own. |
| Empty libraries and empty results | PF-06, PF-07, PF-11 | Own empty messages for rows, grids, collections, credits and search. |
| Server unreachable and reconnect | PF-02 | Offline banner with retry; views read again when the server is back. |
| Profile or server change | PF-03 | Late results are discarded by generation; views show no data of the previous profile, and navigation starts over at Home. |
| Source not connected (Seerr, trending) | PF-13, PF-19 | Discover and Settings name the missing source; Search leaves the Requests row out. |
| Requests loading, empty and error | PF-13, PF-14 | Skeletons on Discover and the request page; own empty texts per row; Seerr errors per row with retry; request results and errors on the request page. |
| Reduced motion, high contrast | PF-04 | Animations off with reduced motion; artwork backgrounds hidden in Windows contrast themes. |

## Summary by state

Counted per PF row, by its weakest part that is in scope today.

| State | Rows |
| --- | --- |
| Complete (live check pending) | PF-01, PF-02, PF-03, PF-10 |
| Partial | PF-04, PF-05, PF-06, PF-07, PF-08, PF-09, PF-11, PF-12, PF-13, PF-14, PF-18, PF-19 |
| Blocked | PF-15, PF-16, PF-17 (approval of ADR-007); library pins in PF-07 (migration 004 after the Stage 1 live checks) |

## Details that need the Android source

The repository documents name these points but not enough to build them as the Android app has them. They are read from the Android source (`C:/Users/juess/orca/workspaces/Plexflix/Lead-Dev`) before the rows are accepted; nothing is guessed until then.

| Point | Row | What is missing |
| --- | --- | --- |
| Design tokens of Velvet Gallery | PF-04 | Colors, type scale, spacing, corner radii and card proportions of `core:designsystem`. The Windows theme uses its own values in the documented direction. |
| Five palettes | PF-04 | Names, colors and how the user picks them (`ThemePreset`). |
| Wordmark and loading animation | PF-01, PF-04 | The cinematic loading sequence. |
| Home row order and recommendation ranking | PF-06 | `HomeRowPolicy` and the ranking policy in `domain`. |
| Hero source order and fallback | PF-06, PF-19 | `HomeHeroUseCase`: the owner decided Seerr first on 2026-12-12; whether Android shows anything else in the fallback. |
| Library home rows and hero trailer | PF-07 | `LibraryDestinationScreens`, `LibraryBrowserPolicy`. |
| Logo selection | PF-08 | Use of `/clearLogos` and the online logo candidates. |
| Search start rows | PF-11 | The suggested rows shown before typing. |
| Seerr setup paths | PF-12 | Whether API-key, admin or local login were exposed (scope register). |
| Discover hero and My Requests | PF-13 | Whether the trending hero is one title or a carousel, whether trending also has a row, and whether My Requests is filtered or paged. |
| Request entry points | PF-14 | Whether Plex details offer requests for missing seasons; the Seerr person page from the cast. |
| Settings contents | PF-18 | Every option of `SettingsHierarchy` with its defaults. |
| Exit confirmation and back behavior | PF-05 | Android's exit confirmation and startup/back stack (scope register). |
