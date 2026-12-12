# Stage 4 requests and trending

**Status: in progress.** Started 2026-12-11 on branch `stage1-closeout` by the owner's work order "Stage 4: Seerr-Anfragen und Trends umsetzen" (PF-14, PF-19). Nothing here is accepted until the live checks below pass on the owner's PC. Seerr/Jellyseerr is part of the scope; Trakt is not. Playback (PF-15–PF-17, ADR-007) and library pins (migration 003) are not touched.

## Delivered so far

- **Seerr transport (ADR-006).** `seerr.rs` talks to the configured endpoint only. HTTPS uses full certificate validation. Private HTTP needs the confirmation for exactly that normalized endpoint, every time it is connected. For HTTP every request resolves the host again, rejects the whole answer if any address is not private, pins the connection to the checked addresses (no proxy, no pooled connection, HTTP/1.1) and checks that the peer is one of them. Redirects are never followed, there is no HTTPS→HTTP fallback and no new exception. A base path such as `https://example.com/seerr` is kept below.
- **Connection (PF-12 part).** Settings > Connections checks the address, shows the cleartext warning and confirmation for private HTTP, then connects: `GET /api/v1/status`, `POST /api/v1/auth/plex` with the active Plex profile's credential, and `GET /api/v1/auth/me` to validate the session. Disconnect calls `/auth/logout` and forgets everything. The session cookie stays in Rust memory (zeroized), never reaches the WebView and is not written to disk. A 401 signs in again once; another profile or server signs in with its own credential; results from a previous profile are discarded. Signing out of Plex forgets the Requests connection.
- **Discover (PF-13, PF-19 part).** Trending hero (the first trending title with a backdrop), Trending, Popular films and My Requests, in the app language. Each row loads and fails on its own. Without a connection the sections say so and link to the settings.
- **Search (PF-11 part).** A Requests row joins the Plex results when Requests is connected. A Requests error shows in its own row and never hides the Plex results.
- **Request page (PF-14).** Backdrop and poster from TMDB, title, year, kind, runtime or season count, genres, tagline, overview, status, cast and similar titles. Films: request with a compact confirmation. Series: per-season checklist with episode counts and the status of each season, specials as season 0, "all open seasons", and the same confirmation listing the chosen seasons. Only seasons Seerr shows as open can be chosen; a film or season already available or with an active request cannot be requested again.
- **Feedback.** Sent requests show their status; "nothing left to request" (HTTP 202) has its own message. Duplicate (409), not allowed or quota used up (403), declined sign-in (401), unreachable, redirect, unexpected response and other HTTP errors have their own texts. A lost connection while sending is reported as unclear ("check the status before you request again"), and the page reads the title again so the user sees what Seerr knows. The request limit of the user is shown when Seerr has one; a used-up limit disables requesting.
- **Plex match.** Every Seerr title is matched to the Plex catalog by exact TMDB id and media type (complete catalog read, cached ten minutes per profile and server). A match shows as available and offers "Open in Plex"; an unknown match is never treated as absent.
- **Status meanings.** Availability: available, partly available, processing, pending; request: pending, approved, declined, failed. Removed or deleted titles can be requested again; Seerr decides finally.
- **Artwork.** TMDB images (`image.tmdb.org/t/p/…`, plain file paths only) go through the same `art` protocol and PMS photo transcoder as Plex artwork. No new CSP source.
- **Plex Discover (PF-19 part).** `catalog::discover_promoted` reads `discover.provider.plex.tv/hubs/promoted` with the profile's Plex credential and the command `plex_trending` exposes it. It is not shown in the UI yet, because the source order and fallback are an open owner decision (below).

## Android parity check

The Android source was **not available** for this stage; the owner's Android project is only on the owner's PC. Everything below comes from this repository's documents ([android-reference.md](android-reference.md), [parity.md](parity.md)) and the public Seerr API. No Android behavior was guessed; where the documents are silent, the point is listed as open.

| Point | Documented Android behavior | Windows | Open |
| --- | --- | --- | --- |
| Seerr sign-in | URL, `/status`, `/auth/plex` with the active Plex token, cookie session, `/auth/me`, `/auth/logout`; 401 expires the session | Same | Session restore after a restart (needs storage, see decisions) |
| Discover rows | Trending hero, popular films, My Requests (`DiscoverScreens`) | Same three, plus the trending titles as a row under the hero | Whether Android's hero is one title or a carousel, and whether trending also has a row |
| Content language | Several calls hard-code German | The app language (German for the owner) | — |
| Request detail | Artwork, cast, similar, per-season selection, compact confirmation (`SeerrDetailScreen`) | Same | Cast links to a Seerr person page (`/person/{id}`) are not built |
| My Requests | `/request` list | `/request?sort=added`, newest 20; Seerr itself limits users without request management to their own | Whether Android filters by user or pages the full history |
| Entry points | "All applicable entry points" | Discover, Search, similar titles | Whether Plex details offer a request for missing seasons |
| 4K requests | Not documented | Standard requests only | — |
| Trending sources | Seerr and Plex Discover with a fallback (`ExternalTrendingRepositoryImpl`, `HomeHeroUseCase`) | Seerr on Discover; Plex Discover client ready | Source order and fallback; the Home hero still uses the local fallback |

**Windows adaptation.** Mouse: cards and buttons, hover lift, row scroll buttons. Keyboard: arrow keys move between cards in every new row, Tab reaches the season checkboxes and buttons, Enter and Space toggle and confirm, the confirmation moves focus to "Send request", Alt+Left and Backspace go back with focus restored. Windows: the request page uses the existing details layout and narrows to one column below 760 px.

## Open technical points

- **Not verified against a live server:** the response shape of Plex Discover `hubs/promoted` (read as the usual MediaContainer of hubs; no fixture was invented), whether the PMS photo transcoder fetches TMDB URLs, whether every Seerr/Jellyseerr version accepts the profile credential at `/auth/plex`, and Jellyseerr compatibility in general.
- **Status value 6** means "blocklisted" in Seerr's source and "deleted" in its published API description. Plexflix treats it as "removed", which can be requested again; Seerr decides finally.
- **Plex online metadata** (`metadata.provider.plex.tv/library/metadata/matches`) is not built.

## Decisions needed from the owner

1. **Keep the Requests connection after a restart.** Android stores the session. Storing the endpoint, the HTTP consent and the session cookie (DPAPI) needs a schema migration, and 003 is reserved for library pins. Until decided, the connection lasts until Plexflix closes.
2. **Trending source order and fallback** for the Discover hero and the Home hero between Seerr and Plex Discover, as `HomeHeroUseCase` does it.

## Verification

Run on Linux in the cloud on 2026-12-11; no Windows build, WebView, PMS, Seerr or Plex Discover was available.

- Rust: 49 offline tests pass (13 Seerr transport and parsing, 4 request flows), `cargo fmt --check` clean, Clippy for `x86_64-pc-windows-msvc` with `-D warnings` clean (type and lint check only, not a Windows build).
- Frontend: 12 Node tests pass (including request status badges and season selection), `tsc --noEmit` clean, `vite build` succeeds.

## Live checks

On the owner's PC with a running Seerr or Jellyseerr. None of these has been run.

| Check | Steps | Expected |
| --- | --- | --- |
| R1 | Connect an HTTPS Seerr in Settings > Connections. | Connected as the Plex profile's user, with version. |
| R2 | Connect a private HTTP Seerr (for example `http://192.168.x.x:5055`). | Warning; Connect only after the confirmation. |
| R3 | Enter a public `http://` address. | Rejected; nothing is sent. |
| R4 | Open Discover. | Trending hero and rows with artwork; titles on the Plex server show as available. |
| R5 | Request a film not on the server. | Confirmation, then "Request sent" with status; Seerr lists the request. |
| R6 | Request two seasons of a series, including specials if offered. | Only those seasons are requested; their status shows after reload. |
| R7 | Request the same film again from another window or Seerr. | Already requested; no duplicate. |
| R8 | Use a Seerr user without request permission or with a used-up limit. | Not allowed or limit message; nothing requested. |
| R9 | Stop Seerr and open Discover and Search. | Discover shows the error with retry; Plex search still works. |
| R10 | Switch the Plex profile and open Discover. | Signs in again as the new profile; no data of the previous one. |
