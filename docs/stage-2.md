# Stage 2 catalog and desktop UI

**Status: in progress.** Started 2026-12-11 on branch `stage1-closeout` by the owner's work order, while the Stage 1 live checks are pending. Nothing here is accepted until the live checks below pass on the owner's PC. Playback stays disabled until [ADR-007](decisions.md#adr-007--proposed-windows-playback-architecture) is approved; there is no production libmpv integration.

## Delivered so far

- **Shell.** Sidebar with Home, Search, the server's libraries and Settings. Settings shows the profile (switch), the server with a connection check, the language (German or English; default follows Windows) and Disconnect Plex. The single server opens by itself when a profile has exactly one.
- **Home.** Continue Watching (PMS hub, falling back to On Deck on older servers) and Recently Added. Each row loads and fails on its own.
- **Libraries.** Film and series libraries with paged grids that load as you scroll, sort (title, added, release, rating, last watched), genre filter, unwatched filter, alphabet jumps for title order, and the Collections tab with collection pages. Music and photo libraries are listed but not mixed into film and series browsing (PF-07).
- **Details.** Films, series, seasons and episodes with artwork, metadata, summary, genres, director, cast, versions (resolution, HDR, codecs, channels, bitrate), seasons, episode list, watched state, resume time and similar titles. Episodes link to their season and series.
- **Search.** Debounced search on the selected PMS with film, series and episode results.
- **Context actions (PF-10).** Right-click, the context-menu key or Shift+F10 on a card or episode: mark watched or unwatched, remove from Continue Watching, go to series or season. The same actions are on the details page.
- **Navigation.** Alt+Left, the mouse back button and Backspace go back with scroll position and focus restored; Ctrl+F opens search.
- **Artwork.** Posters and backdrops come through the `art` protocol: Rust asks the PMS photo transcoder for the needed size, the PMS credential never reaches the WebView, and the in-memory cache (96 MB) is scoped to the profile and server. Only PMS paths and Plex's own image hosts are accepted.
- **Isolation.** Every catalog request carries the session generation; results that arrive after a profile or server change are discarded.

## Parity progress

| Row | Stage 2 state |
| --- | --- |
| PF-04 | German and English done. Palettes, motion and artwork colors open. |
| PF-05 | Sidebar, back, scroll and focus restoration, context menu done. Exit confirmation and remembered row position open (see the [scope register](parity.md#unresolved-product-scope-decisions)). |
| PF-06 | Continue Watching and Recently Added done. Hero, recommendations, Discover rows and title logos open; Discover and hero need Stage 4 sources. |
| PF-07 | Grids, paging, sort, genre, unwatched, alphabet, collections done. Library pins and hero trailer open. |
| PF-08 | Details, seasons, episodes, cast, versions, similar, watched state done. Clear logos, expandable synopsis and next-up open; continue/restart follow playback. |
| PF-09 | Open: actor page with biography and credits. Cast is shown without a link for now. |
| PF-10 | Done; live check S4. |
| PF-11 | Plex part done. Suggested start rows and Seerr results open (Stage 4). |
| PF-12–PF-14, PF-19 | Stage 4. The Seerr LAN policy prototype exists; the production Seerr client and Trakt are not started. |
| PF-15–PF-17 | Stage 3, after ADR-007. |
| PF-18 | Language and connection check done. Further settings follow with playback and Stage 4. |

## Open technical points

- **Actor page (PF-09).** The PMS person endpoints differ between server versions. To be checked against the owner's PMS before building the page.
- **Library pins (PF-07).** Android keeps pins per server and profile. Storing them needs a schema migration 003; planned once the Stage 1 database (schema 2) has passed L0–L5 on the owner's PC.
- **Large libraries.** Grids load 60 items per page and keep loaded items in the DOM. Virtualization follows if the owner's largest library scrolls slowly.

## Verification

In the cloud environment on 2026-12-11, not on Windows: Clippy with warnings denied for `x86_64-pc-windows-msvc`, 26 offline Rust tests in a Linux harness (see the [acceptance report](stage-1-acceptance.md#changes-in-the-second-revision)), TypeScript and Vite build. The UI was not run: no Windows build, no WebView and no PMS were available.

## Live checks

Run after L0 from the [Stage 1 acceptance report](stage-1-acceptance.md#remaining-live-checks), with the Primary Profile open. Report passed or failed, the exact message shown, and the time.

1. **S1 · Home.** Expect Continue Watching and Recently Added with posters. Compare one title in each row with Plex Web.
2. **S2 · Library.** Open the largest library. Scroll to the end; expect no gaps or repeats and the same count as Plex Web. Change sort, pick a genre, tick "Unwatched only", jump to a letter. Open the Collections tab and one collection.
3. **S3 · Details.** Open a film with several versions, a series, one season and one episode. Expect metadata, cast pictures, versions and similar titles. Use "Go to series" from the episode.
4. **S4 · Watched state.** Right-click an unwatched episode, choose "Mark as watched", check Plex Web, then mark it unwatched again. On Home, remove one title from Continue Watching and check Plex Web.
5. **S5 · Search.** Search a film title, a series title and a two-word title.
6. **S6 · Keyboard.** Tab to a poster, press the context-menu key or Shift+F10, move with the arrow keys, close with Escape. Open details, go back with Alt+Left; expect the same poster focused and the same scroll position.
7. **S7 · Language.** Switch to English in Settings and back to German. Expect all labels and an error message (e.g. the offline banner) in the chosen language.
