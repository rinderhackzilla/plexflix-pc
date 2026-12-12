# Stage 4 requests and trending

**Status: in progress.** Started 2026-12-11 on branch `stage1-closeout` by the owner's work order "Stage 4: Seerr-Anfragen und Trends umsetzen" (PF-14, PF-19). Nothing here is accepted until the live checks below pass on the owner's PC. Seerr/Jellyseerr is part of the scope; Trakt is not. Playback (PF-15–PF-17, ADR-007) and library pins are not touched. Migration 003 holds the saved Requests connection (owner decision 2026-12-12), so library pins move to migration 004.

## Delivered so far

- **Seerr transport (ADR-006).** `seerr.rs` talks to the configured endpoint only. HTTPS uses full certificate validation. Private HTTP needs the confirmation for exactly that normalized endpoint; it is saved with that endpoint, and any other endpoint needs a fresh confirmation. For HTTP every request resolves the host again, rejects the whole answer if any address is not private, pins the connection to the checked addresses (no proxy, no pooled connection, HTTP/1.1) and checks that the peer is one of them. Redirects are never followed, there is no HTTPS→HTTP fallback and no new exception. A base path such as `https://example.com/seerr` is kept below.
- **Connection (PF-12 part).** Settings > Connections checks the address, shows the cleartext warning and confirmation for private HTTP, then connects: `GET /api/v1/status`, `POST /api/v1/auth/plex` with the active Plex profile's credential, and `GET /api/v1/auth/me` to validate the session. The cookie never reaches the WebView. A 401 signs in again once; another profile or server signs in with its own credential; results from a previous profile are discarded. Signing out of Plex forgets the Requests connection.
- **Saved connection (PF-12, owner decision 2026-12-12).** Migration 003 keeps, per Plex account, the endpoint with its cleartext confirmation as one DPAPI blob, and per Plex profile its session cookie, also DPAPI-protected. After a restart the saved endpoint is checked by the same rules as a newly entered one; a cleartext endpoint is used only with the confirmation saved for exactly that endpoint, and nothing is sent before that check. A saved cookie is checked with `/auth/me`; when Seerr declines it, it is deleted and the profile signs in again, and the new cookie is saved. Another Plex account does not see the connection. Disconnect calls `/auth/logout` and deletes the saved endpoint and all its sessions; signing out of Plex deletes every saved Requests connection. Opening Settings > Connections reads the saved connection and resumes its session, so it shows whether the connection still works.
- **Trending (PF-19).** As the owner decided on 2026-12-12: Seerr first; Plex Discover (`discover.provider.plex.tv/hubs/promoted`) when Requests is not connected, fails or has no trending titles. Plex Discover titles are used only with a TMDB id, so they can be matched to the Plex catalog and requested; each appears once. When both sources fail, the Seerr error is shown if Requests is connected, else the Plex Discover error. The source is named when it is Plex Discover.
- **Discover (PF-13).** Trending hero (the first trending title with a backdrop), Trending, Popular films and My Requests, in the app language. Each row loads and fails on its own. Without a Requests connection Trending still comes from Plex Discover, and Popular films and My Requests say that Requests is not connected and link to the settings.
- **Home hero (PF-06, PF-19).** Trending first (same order), then the local choice (first started title with a backdrop, else the newest one) when no trending title has a backdrop or both sources fail. The hero waits for trending; the rows below load on their own.
- **Search (PF-11 part).** A Requests row joins the Plex results when Requests is connected. A Requests error shows in its own row and never hides the Plex results.
- **Request page (PF-14).** Backdrop and poster from TMDB, title, year, kind, runtime or season count, genres, tagline, overview, status, cast and similar titles. Films: request with a compact confirmation. Series: per-season checklist with episode counts and the status of each season, specials as season 0, "all open seasons", and the same confirmation listing the chosen seasons. Only seasons Seerr shows as open can be chosen; a film or season already available or with an active request cannot be requested again.
- **Feedback.** Sent requests show their status; "nothing left to request" (HTTP 202) has its own message. Duplicate (409), not allowed or quota used up (403), declined sign-in (401), unreachable, redirect, unexpected response and other HTTP errors have their own texts. A lost connection while sending is reported as unclear ("check the status before you request again"), and the page reads the title again so the user sees what Seerr knows. The request limit of the user is shown when Seerr has one; a used-up limit disables requesting.
- **Plex match.** Every Seerr title is matched to the Plex catalog by exact TMDB id and media type (complete catalog read, cached ten minutes per profile and server). A match shows as available and offers "Open in Plex"; an unknown match is never treated as absent.
- **Status meanings.** Availability: available, partly available, processing, pending; request: pending, approved, declined, failed. Removed or deleted titles can be requested again; Seerr decides finally.
- **Artwork.** TMDB images (`image.tmdb.org/t/p/…`, plain file paths only) go through the same `art` protocol and PMS photo transcoder as Plex artwork. No new CSP source.
- **Plex Discover.** `catalog::discover_promoted` reads `hubs/promoted` with `includeGuids=1` and the profile's Plex credential. A Plex Discover title opened without a Requests connection shows that Requests is not connected; one that is on the server offers "Open in Plex".

## Android parity check

The Android source was **not available** for this stage; the owner's Android project is only on the owner's PC. Everything below comes from this repository's documents ([android-reference.md](android-reference.md), [parity.md](parity.md)) and the public Seerr API. No Android behavior was guessed; where the documents are silent, the point is listed as open.

| Point | Documented Android behavior | Windows | Open |
| --- | --- | --- | --- |
| Seerr sign-in | URL, `/status`, `/auth/plex` with the active Plex token, cookie session, `/auth/me`, `/auth/logout`; 401 expires the session | Same; the endpoint and each profile's session are kept across restarts (DPAPI) | Whether Android checks a saved session again in the same way |
| Discover rows | Trending hero, popular films, My Requests (`DiscoverScreens`) | Same three, plus the trending titles as a row under the hero | Whether Android's hero is one title or a carousel, and whether trending also has a row |
| Content language | Several calls hard-code German | The app language (German for the owner) | — |
| Request detail | Artwork, cast, similar, per-season selection, compact confirmation (`SeerrDetailScreen`) | Same | Cast links to a Seerr person page (`/person/{id}`) are not built |
| My Requests | `/request` list | `/request?sort=added`, newest 20; Seerr itself limits users without request management to their own | Whether Android filters by user or pages the full history |
| Entry points | "All applicable entry points" | Discover, Search, similar titles | Whether Plex details offer a request for missing seasons |
| 4K requests | Not documented | Standard requests only | — |
| Trending sources | Seerr and Plex Discover with a fallback (`ExternalTrendingRepositoryImpl`, `HomeHeroUseCase`) | Seerr first, then Plex Discover, then the local hero (owner decision 2026-12-12) | Whether Android's order matches; the owner decided without the Android code |

**Windows adaptation.** Mouse: cards and buttons, hover lift, row scroll buttons. Keyboard: arrow keys move between cards in every new row, Tab reaches the season checkboxes and buttons, Enter and Space toggle and confirm, the confirmation moves focus to "Send request", Alt+Left and Backspace go back with focus restored. Windows: the request page uses the existing details layout and narrows to one column below 760 px.

## Open technical points

- **Not verified against a live server:** the response shape of Plex Discover `hubs/promoted` (read as the usual MediaContainer of hubs; the offline tests feed parsed items, not an invented server answer), whether it returns TMDB ids with `includeGuids=1` and absolute artwork (relative artwork paths are left out, so a title may have no backdrop), whether the PMS photo transcoder fetches TMDB URLs, whether every Seerr/Jellyseerr version accepts the profile credential at `/auth/plex`, and Jellyseerr compatibility in general.
- **Status value 6** means "blocklisted" in Seerr's source and "deleted" in its published API description. Plexflix treats it as "removed", which can be requested again; Seerr decides finally.
- **Plex online metadata** (`metadata.provider.plex.tv/library/metadata/matches`) is not built.

## Owner decisions

- **2026-12-12, trending order:** "Seerr zuerst". Plex Discover steps in when Seerr is missing, fails or has nothing; the local hero is the last fallback.
- **2026-12-12, saved connection:** "Ja, speichern". The endpoint, the HTTP confirmation and the session are kept with DPAPI. The owner approved this as migration 004; it is numbered 003 because a migration cannot be applied after a later one, and library pins, which have no migration yet, take 004.

## Decisions needed from the owner

None open for this stage.

## Verification

Run on Linux in the cloud on 2026-12-12; no Windows build, WebView, PMS, Seerr or Plex Discover was available.

- Rust: 54 offline tests pass (13 Seerr transport and parsing, 8 request and trending flows including every fallback step, a restart with a saved and a declined session, and the checks of a saved endpoint; a migration test from schema 2), DPAPI replaced by a test stand-in on Linux, `cargo fmt --check` clean, Clippy for `x86_64-pc-windows-msvc` with `-D warnings` clean (type and lint check only, not a Windows build).
- Frontend: 12 Node tests pass (including request status badges and season selection), `tsc --noEmit` clean, `vite build` succeeds.

## Live checks

On the owner's PC with a running Seerr or Jellyseerr. None of these has been run.

This build upgrades the app database to schema 3 on its first start, and earlier builds cannot open a schema-3 database. Keep a copy first, as for Stage 1:

```powershell
$backup = Join-Path $env:LOCALAPPDATA ("plexflix-backup-" + (Get-Date -Format yyyyMMddHHmmss))
New-Item -ItemType Directory $backup | Out-Null
Copy-Item "$env:LOCALAPPDATA\app.plexflix.desktop\plexflix.db*" $backup
```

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
| R11 | Disconnect Requests, open Home and Discover. | Trending from Plex Discover (named on Discover); Popular films and My Requests say Requests is not connected. |
| R12 | Connect Requests, open Home. | The Home hero is a Seerr trending title; with Seerr stopped it comes from Plex Discover, and with no network from the local choice. |
| R13 | Connect Requests, close Plexflix, start it again, open Discover and Settings > Connections. | Discover loads without connecting again; Settings shows connected as the profile's user. The earlier Stage 1 data (profile, server) is still there. |
| R14 | Log out the session in Seerr's own web interface (or restart Seerr), then open Discover in Plexflix. | Plexflix signs in again by itself; no error. |
| R15 | Disconnect in Settings, restart Plexflix. | Requests is not connected; Popular films and My Requests ask to connect. |
| R16 | Connect, sign out of Plex, sign in again. | Requests is not connected. |
