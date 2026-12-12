# Stage 2 catalog and desktop UI

**Status: in progress.** Started 2026-12-11 on branch `stage1-closeout` by the owner's work order, while the Stage 1 live checks are pending. Nothing here is accepted until the live checks below pass on the owner's PC. Playback stays disabled until [ADR-007](decisions.md#adr-007--proposed-windows-playback-architecture) is approved; there is no production libmpv integration.

## Delivered so far

- **Shell.** Frosted sidebar with icons: Home, Discover, Search, the server's libraries, Settings and the active profile; an icon rail below 1080 px and a top bar below 760 px. The single server opens by itself when a profile has exactly one. The opening screen shows the wordmark.
- **Chromatic environment.** The Android Chromatic Environment (see [android-analysis.md](android-analysis.md#15-chromatic-environment-environment-domainartwork)): a room in Environment Base, Accent and Velvet extracted from the artwork in OKLCH, fixed route rooms for Discover, Search, libraries and collections, the artwork stage with text scrim and fade, and 500 ms transitions. The artwork protocol allows the WebView to read the pixels; no credential is involved.
- **Home.** Hero (first started title with a backdrop, else the newest one; trending sources follow in Stage 4), Continue Watching with progress and remaining time (PMS hub, falling back to On Deck), Recently Added with the episodes of one season grouped into the season and a count of new episodes, and up to eight recommendation hubs from the movie and series libraries' own PMS hubs. Each section loads and fails on its own; failing hubs are left out.
- **Libraries.** Library overview from the PMS section hubs, the All grid with paging, sort, genre, unwatched and alphabet jumps, and Collections with collection pages. The tab, sort and filters are remembered per library. Repeated items are dropped while paging. Cards outside the viewport are skipped by layout and paint (`content-visibility`). Music and photo libraries are listed but not mixed into film and series browsing (PF-07).
- **Details.** Backdrop, clear logo with text fallback, metadata, quality and audio badges, expandable synopsis, facts (genres, director, writer, studio, country, release date, rating), seasons, episode list with progress and the next-up episode highlighted, next-up button, cast linking to person pages, extras (listed; playing them needs ADR-007), versions and similar titles.
- **Person pages (PF-09).** Portrait and the person's films and series in every movie and series library, newest first. The biography needs Seerr (Stage 4).
- **Discover.** The three documented sections (trending, popular films, My Requests) with their source state and a link to the connection settings.
- **Search.** Debounced PMS search; films, series, then episodes with translated headings and counts; the best exact title match as a larger card; Enter opens it, Arrow Down moves to the results, Escape clears.
- **Settings.** Sections Account, Connections, Player and audio, Design, About. Connections holds the server with its connection check, the Requests endpoint check (classifies an address against the LAN HTTP policy of ADR-006, shows the warning and confirmation for private HTTP and rejects public HTTP; it stores and contacts nothing).
- **Context actions (PF-10).** Right-click, the context-menu key or Shift+F10 on a card or episode: mark watched or unwatched, remove from Continue Watching, go to series or season.
- **Keyboard.** Arrow keys move between cards within a row, grid or episode list and to the nearest card of the next row; Alt+Left, the mouse back button and Backspace go back with scroll position and focus restored; Ctrl+F opens search.
- **Artwork.** Posters and backdrops come through the `art` protocol: Rust asks the PMS photo transcoder for the needed size (PNG for title logos), the PMS credential never reaches the WebView, and the in-memory cache (96 MB) is scoped to the profile and server.
- **Isolation.** Every catalog request carries the session generation; results that arrive after a profile or server change are discarded. Views drop data of the previous profile, and navigation and remembered view state start over at Home.

## Parity progress

The [parity inventory](parity-inventory.md) has the detail per screen, function, interaction and state.

| Row | Stage 2 state |
| --- | --- |
| PF-04 | German and English, wordmark, frosted navigation and artwork colors done. The five palettes and the Chromatic Environment followed on 2026-12-12 from the Android source ([analysis](android-analysis.md)); the visual check on the owner's PC is open. |
| PF-05 | Sidebar, back, scroll and focus restoration, directional keys, context menu done. Exit confirmation open (see the [scope register](parity.md#unresolved-product-scope-decisions)). |
| PF-06 | Hero with local fallback, Continue Watching, Recently Added and PMS recommendation hubs done. Trending hero, Android ranking and Discover rows need Stage 4 sources. |
| PF-07 | Library overview, grids, paging, sort, genre, unwatched, alphabet, collections done. Library pins (migration 004) and hero trailer (playback) open. |
| PF-08 | Details, clear logos, expandable synopsis, badges, seasons, episodes, next-up, cast, extras, versions, similar, watched state done. Continue/restart follow playback. |
| PF-09 | Person page with credits from the libraries done. Biography (Seerr) and trailers open. |
| PF-10 | Done; live check S4. |
| PF-11 | Plex part with best match and keyboard flow done. Suggested start rows and Seerr results open (Stage 4). |
| PF-12–PF-14, PF-19 | Continued in [Stage 4](stage-4.md): Seerr connection under ADR-006, Discover, Requests search row, request page and TMDB artwork. |
| PF-15–PF-17 | Stage 3, after ADR-007. |
| PF-18 | Settings sections, language and connection check done. Further settings follow with playback and Stage 4. |

## Open technical points

- **Person credits (PF-09).** Credits use the section listing filtered by `actor={id}`, which current PMS versions support. To be checked against the owner's PMS (S8).
- **Recommendation hubs.** Hubs whose identifier names continue watching, on deck or recently added are left out to avoid repeating Home rows. The identifiers on the owner's PMS still need a look (S1).
- **Library pins (PF-07).** Android keeps pins per server and profile. Storing them needs a schema migration 004 (003 holds the saved Requests connection since 2026-12-12); planned once the Stage 1 database has passed L0–L5 on the owner's PC.
- **Large libraries.** Grids load 60 items per page and keep loaded items in the DOM; cards outside the viewport skip layout and paint. Scrolling speed could not be measured here. Full virtualization follows if the owner's largest library still scrolls slowly in S2, because it would also change how scroll restoration and the alphabet jumps work.

## Verification

In the cloud environment on 2026-12-11, not on Windows: Clippy with warnings denied for `x86_64-pc-windows-msvc`, `cargo fmt --check`, 36 offline Rust tests in a Linux harness (5 live tests ignored), 10 Node tests for the pure frontend helpers and translations (`npm test`), TypeScript and Vite build. The UI was not run: no Windows build, no WebView and no PMS were available.

## Live checks

Run after L0 from the [Stage 1 acceptance report](stage-1-acceptance.md#remaining-live-checks), with the Primary Profile open. Report passed or failed, the exact message shown, and the time.

1. **S1 · Home.** Expect Continue Watching and Recently Added with posters. Compare one title in each row with Plex Web.
2. **S2 · Library.** Open the largest library. Scroll to the end; expect no gaps or repeats and the same count as Plex Web. Change sort, pick a genre, tick "Unwatched only", jump to a letter. Open the Collections tab and one collection.
3. **S3 · Details.** Open a film with several versions, a series, one season and one episode. Expect metadata, cast pictures, versions and similar titles. Use "Go to series" from the episode.
4. **S4 · Watched state.** Right-click an unwatched episode, choose "Mark as watched", check Plex Web, then mark it unwatched again. On Home, remove one title from Continue Watching and check Plex Web.
5. **S5 · Search.** Search a film title, a series title and a two-word title.
6. **S6 · Keyboard.** Tab to a poster, press the context-menu key or Shift+F10, move with the arrow keys, close with Escape. Open details, go back with Alt+Left; expect the same poster focused and the same scroll position.
7. **S7 · Language.** Switch to English in Settings and back to German. Expect all labels and an error message (e.g. the offline banner) in the chosen language.
8. **S8 · Person page.** Open a film, click a cast member. Expect their portrait and their films and series from your libraries; compare with Plex Web.
9. **S9 · Look and motion.** Check Home, a details page and Settings at full size, half the screen width and at 150 % display scaling. Expect the background to take the artwork's color, readable text and no cut-off titles. Turn "Animation effects" off in Windows settings and expect no motion.
10. **S10 · Search keys.** Type an exact film title and press Enter; expect its details. Search again, press Arrow Down, move with the arrow keys and open a result.
