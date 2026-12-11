# Approved Windows architecture

The initial release targets Windows 11 x64 exclusively. Keep Windows-specific code at its owning module boundary. Playback engine selection and integration require separate approval based on the spike.

## Module boundaries

Start with one Rust package with internal modules and one React frontend. Introduce separate crates when there is a concrete build, reuse, or ownership reason.

| Boundary | Ownership and dependencies |
| --- | --- |
| React + TypeScript frontend | App shell, navigation, focus and scroll, desktop layouts, keyboard and pointer handling, accessibility, localization, and player controls. Uses typed IPC contracts. |
| Tauri host | App/window lifecycle, command validation, event routing, and composition of the Rust modules. Windows-specific window and installer integration lives at this boundary. |
| Application core | Account and profile sessions, server registry, library policy, catalog/search/availability, request orchestration, playback state and synchronization. Owns provider-independent application models and the contracts it needs from adapters. |
| Plex integration | Plex-hosted identity and resource discovery, PMS transport and DTO mapping, artwork, metadata, playback decision, progress and watched state. Provider-specific routing and authentication stay here. |
| Seerr integration | User-configured Seerr/Jellyseerr endpoint, Plex SSO, cookies, discovery and request APIs. Separate authority and transport from PMS. Plex metadata/Discover and Trakt enrichment stay in their respective provider clients. All are part of the product; Plex features keep working while a provider is not connected or unavailable. |
| Storage | SQLite migrations, settings, server registry persistence, scoped cache and artwork index. A Windows DPAPI adapter owns secret protection. |
| Playback | Native engine lifecycle, rendering, audio and track controls, player telemetry. The core asks the Plex adapter for a plan and drives the playback adapter. Plex progress and transcode lifecycle remain application concerns. |

Dependency direction is frontend → Tauri host → application core. The host wires integrations, storage and playback into the core. Transport DTOs, database records, and native player handles remain inside their adapters. Start with interfaces at the external boundaries exercised by test fixtures.

## IPC and trust

| Operation | Contract |
| --- | --- |
| Sign-in and connection | Start/cancel Plex authorization by sign-in method, list/switch profiles, list/select servers, and test/configure Seerr. Return state, sanitized errors and opaque attempt IDs. Rust opens the provider URL for browser sign-in and supplies the short code and approved Plex link for the QR screen. Require endpoint-specific confirmation before activating Seerr LAN HTTP. |
| Catalog | Page Home, libraries, collections, details and search using scoped IDs. Return per-source readiness, stale/partial status and stable cursors. Keep a request generation so obsolete results cannot replace current results. |
| Mutations | Typed actions for watched state, remove from Continue Watching and Seerr requests. Validate current profile, server and item before dispatch. Confirm writes against the source, then invalidate affected queries. Refresh status after an ambiguous Seerr response before allowing another submission. |
| Playback | Start with scoped media ID and resume intent. Control by playback session ID. Ordered updates carry state, position, duration, available tracks and sanitized diagnostics. Use bounded/coalesced progress updates and discard events for old sessions. |
| Artwork | Local application URL backed by a Rust-owned resolver and opaque cache keys. Validate source and session scope. Keep token-bearing URLs and upstream request headers out of renderer state. |

The renderer loads packaged content. Scope Tauri permissions to the intended window, explicitly restrict application commands, and use a strict content security policy. Treat external metadata as untrusted text. Secrets stay in Rust and only reach the service or engine that requires them. Use header authentication for PMS over validated HTTPS. The Plex PIN exchange and Home switch may require sensitive query parameters, so redact entire sensitive URLs from telemetry. Handle redirects explicitly to prevent credentials crossing origins. Evaluate authenticated HLS manifests and segment redirects in the playback spike. [Tauri capabilities](https://v2.tauri.app/security/capabilities/) · [Plex API](https://developer.plex.tv/pms/)

## Plex sign-in

- Offer **Scan QR code** and **Open Plex link page** on the desktop sign-in screen. Both use the documented short PIN. QR opens the link on another device. The browser option opens `https://plex.tv/link/` and shows the code in Plexflix for manual entry. Plex handles any account sign-in needed on its own page.
- Rust creates and polls the PIN attempt using the documented Plex flow. Both methods share expiry, cancel, retry and completion behavior. Switching methods supersedes the earlier attempt. Browser and QR URLs contain only the values required for authorization. Plex handles primary credentials and MFA in its own interface. Keep PIN attempts and signed exchange data out of logs.
- Use the documented JWT PIN and refresh flow as the design target. Verify both PIN variants, device key lifecycle, Home profile access and Seerr compatibility in the authentication spike. Keep account, profile and PMS credentials distinct. [Plex authentication documentation](https://developer.plex.tv/pms/)

## Seerr transport

- Default to HTTPS with normal certificate and hostname validation. A TLS failure is a connection error. HTTP is available only when the user explicitly configures a private LAN endpoint, sees the exact destination and confirms the warning before sign-in or credentialed testing.
- The warning should explain that a Plex credential and the Seerr session may travel unencrypted and can be intercepted on the network. Bind consent to the normalized endpoint, including scheme, host, port and base path. Reconfirm after an endpoint change. Keep the consent record separate from protected credentials.
- Enforce LAN scope in Rust at connection time. Reject an empty DNS response or any response containing a disallowed destination, even when it also contains private addresses. Pin an eligible address from the validated set, dial that address directly and verify the actual peer before sending credentials. Apply the same checks to literal addresses. Repeat resolution and validation on reconnect. Reject redirects for credentialed Seerr requests and keep certificate validation enabled for every HTTPS connection.
- Verify consent is required before credentials leave the app, that Seerr HTTP and HTTPS sessions work, and that redirects, certificate errors and changed DNS cannot bypass the configured policy. Keep Plex and Seerr connection and recovery states independent. [Seerr API](https://docs.seerr.dev/api/seerr-api/)

## Identity, concurrency and persistence

- A Plex account owns the sign-in and discovered server registry. The active Plex Home profile owns user-scoped access, watched/progress views and request context. A PMS is identified by its machine identifier. A media item uses `(server_id, rating_key)`, and a library uses `(server_id, section_id)`. External IDs support matching across services and versions.
- Plexflix connects to the owner's single PMS (ADR-008). Home, libraries and Plex search use that server. Unified search can still include Seerr results alongside its Plex results. Keep library pins, snapshots and navigation state scoped to server/profile, and keep carrying the server ID that is already part of every identifier. No multi-server switching, aggregation or global search is planned.
- Bind each playback session and write to its selected server and profile at creation. Use a generation per active session context and cancel obsolete work on account, profile, or server change. Finish playback against its original context before retiring its credentials. Preserve Seerr’s independent availability and request status when the selected server differs from the set of libraries tracked by Seerr.
- Store schema-tracked settings, identities and derived metadata in SQLite. Protect account, profile and per-server tokens, device signing keys, and Seerr session cookies with current-user DPAPI before persistence. Keep protected values out of renderer storage and plaintext out of SQLite journals, caches and logs. Verify sign-out, restart, transaction recovery and credential isolation. [Microsoft DPAPI](https://learn.microsoft.com/en-us/windows/win32/api/dpapi/nf-dpapi-cryptprotectdata)
- Isolate blocking SQLite and native engine work from Tokio’s async tasks. Reuse HTTP connections by provider and use bounded requests, deadlines and cancellation. Coalesce identical in-flight reads. Paginate, deduplicate by scoped identity and publish a complete snapshot only after validating all pages.
- Persist bounded metadata and size-limited artwork keyed by account/profile, server or provider, resource ID, rendition and revision. Refresh stale content in the background where it is safe to show it. Require current and complete evidence for availability-dependent writes. Stale playback progress is display-only until refreshed against the original PMS. Invalidate related reads after server-confirmed changes; evict inaccessible profile data on sign-out or access loss.

## Windows playback spike

Evaluate libmpv with a Win32 child window via `wid` and with the native render API, including upstream’s D3D11 candidate path. Record each result by Windows build, GPU and driver, display, audio endpoint and receiver, PMS version, media sample, selected tracks and observed stream mode. Use the same evidence for an alternate candidate if the first engine leaves gaps. [mpv client API](https://github.com/mpv-player/mpv/blob/master/include/mpv/client.h) · [mpv render API](https://github.com/mpv-player/mpv/blob/master/include/mpv/render.h) · [mpv releases](https://github.com/mpv-player/mpv/releases) · [mpv licensing](https://github.com/mpv-player/mpv/blob/master/Copyright)

| Spike area | Evidence to capture |
| --- | --- |
| Plex Direct Play | Open an authenticated original media part. Verify Direct Play on the PMS and in the player, then check seek, resume, stop and cleanup. Exercise Direct Stream and transcode as compatibility paths, including authenticated HLS manifests, segments and redirects. |
| Hardware decoding and formats | Test a representative set of MP4 and MKV samples using H.264, HEVC and AV1, with SDR/HDR sources and relevant Dolby Vision profiles. Record decode path, frame drops, CPU/GPU usage, A/V sync and behavior when hardware decode or the requested output mode is unavailable. |
| Subtitles | Test embedded and sidecar text, SRT/WebVTT, PGS and representative styled subtitles. Check selection, timing and delay, size, fullscreen readability, and fallback when a subtitle format requires server burn-in. |
| Audio passthrough | Exercise stereo output and a passthrough-capable Windows HDMI/receiver chain. Test applicable AC-3, E-AC-3/Atmos, TrueHD and DTS samples, and record receiver-confirmed bitstream versus decoded PCM, channel layout, A/V sync and device-change behavior. |
| Windowing and distribution | Compare focus, mixed DPI, resize, fullscreen, controls over video, display changes and teardown. Verify the origin and reproducibility of the DLL build, dependency licensing and packaging constraints. |

Use the results to propose an engine and video composition design for review, with a compatibility matrix and explicit approvals for any parity gaps. The app already needs Rust-owned session orchestration, bounded retry, position/pause continuity, PMS reporting and deterministic teardown. Engine, rendering path and audio configuration remain open until the spike is reviewed.
