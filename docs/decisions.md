# Proposed architecture decisions

ADRs 001–003, 005–006 and 008 are accepted. ADR-003 is narrowed by ADR-008. ADR-005 and ADR-008 carry the owner's product scope clarification of 2026-12-11. ADR-004 records the approved evaluation gate. Selection and production integration of a playback engine remain subject to separate approval.

## ADR-001 · Windows host and layer boundaries

**Context.** Plexflix targets Windows 11 and needs separable UI, application policies, integrations, storage and playback.

**Decision.** Release initially for Windows 11 x64 exclusively. Use Tauri 2 with React/TypeScript and Rust/Tokio. Start with one Rust package with explicit internal modules and no portability layer. The Tauri host composes the modules and exposes scoped IPC. Keep the native player and Windows APIs behind their owning boundaries.

**Consequence.** The app ships with a WebView UI and a native playback path. Win32 and WebView composition become part of the playback and packaging validation.

## ADR-002 · Official Plex sign-in and protected storage

**Context.** Account, profile and PMS credentials have different scopes, and Seerr’s Plex SSO requires a Plex credential.

**Decision.** Provide QR sign-in and manual short-code entry through the official Plex link page in the system browser. Use the documented Plex JWT PIN and refresh flow as the design target. Persist installation keys and credentials with current-user DPAPI. Plex and PMS connections use validated HTTPS. The Seerr LAN transport option is covered in ADR-006.

**Consequence.** Run an authentication spike for both authorization paths, expiry and cancellation, refresh, Plex Home profile access and Seerr compatibility. Test role and endpoint isolation and account recovery. [Plex API](https://developer.plex.tv/pms/) · [Microsoft DPAPI](https://learn.microsoft.com/en-us/windows/win32/api/dpapi/nf-dpapi-cryptprotectdata)

## ADR-003 · Server-scoped IDs and local cache

**Context.** Multiple servers can reuse library and item identifiers. Profile changes affect access. Partial downloads can make request eligibility ambiguous.

**Decision.** Scope identities to PMS and views and credentials to account and profile. Scope Plex search to the connected server. *Revised by ADR-008:* one PMS is the supported configuration; the server-scoped identifiers stay, multi-server switching is not developed further or accepted. Treat SQLite as local settings and a derived cache. Trust complete, current catalog evidence for absence and use PMS for watch mutations.

**Consequence.** Cache keys, task cancellation, reads and writes carry context. Keep explicit server identities in catalog interfaces so future aggregation and global search can compose per-server results.

## ADR-004 · Native playback selection gate

**Context.** Parity depends on codec, subtitle, rendering, audio-device and PMS transport behavior across supported Windows configurations.

**Decision.** Evaluate libmpv as a candidate behind an app-owned playback boundary. Test Win32 embedding and the render API. Record Direct Play against a real PMS, hardware decoding, embedded and external subtitles, audio passthrough and format compatibility. Include authenticated streaming, mixed DPI, fullscreen, cleanup and redistribution in the [spike plan](architecture.md#windows-playback-spike).

**Consequence.** Submit a playback architecture decision after reviewing the Windows spike results, including the engine, rendering path and any parity gaps. Playback telemetry and PMS session synchronization have independent responsibilities. [mpv client API](https://github.com/mpv-player/mpv/blob/master/include/mpv/client.h) · [mpv licensing](https://github.com/mpv-player/mpv/blob/master/Copyright)

## ADR-005 · Android parity and Requests

**Context.** Android is the behavioral reference. Two snapshots share the 0.9.1 version, and Seerr provides distinct product workflows.

**Decision.** Use `main` as the primary reference and the earlier `Lead-Dev` release snapshot for comparison. Preserve Plexflix product workflows through desktop controls. Seerr/Jellyseerr Requests are part of the product; as on Android, the user connects the endpoint and may skip that step, and Plex features keep working without it. Track deviations through the [parity matrix](parity.md) and obtain explicit product approval before adopting them.

**Consequence.** The 19 parity feature areas remain the functional baseline. Maintain the unresolved scope register, approve each proposed removal or deferral before implementing the affected feature, and verify the installed reference baseline when available. The Android reference remains read-only.

**Clarification (owner, 2026-12-11).** Plexflix for Windows is the Windows version of the Android app, not a new or reduced Plex client. The Android app is the authoritative functional reference, and its features are carried over as completely as is sensible. Interaction is adapted to mouse, keyboard and desktop; the feature set is not reduced. Seerr/Jellyseerr stays. *Corrected by the owner on 2026-12-12:* Trakt is not a requirement. No integration is ranked lower because it sits outside the Plex core, and no feature is removed, deferred or classified as not relevant without the owner's explicit approval.

## ADR-006 · Opt-in Seerr HTTP on a private LAN

**Context.** Existing Android deployments can connect to private Seerr endpoints over HTTP. Seerr Plex SSO and session cookies may be exposed on the network when HTTP is used.

**Decision.** Use HTTPS by default with full certificate and hostname validation. Permit HTTP only for an explicitly configured private LAN endpoint after the user sees the cleartext warning and confirms the destination. Scope confirmation and credentials to that endpoint. Reject the entire DNS result if it includes any disallowed destination. Pin the selected address, dial it directly, verify the peer before credential transmission, and repeat resolution and validation on reconnect. Reject HTTPS-to-HTTP fallback and credentialed redirects.

**Consequence.** An endpoint change requires fresh confirmation. *Owner decision 2026-12-12:* the confirmed endpoint, its confirmation and each profile's session cookie are kept across restarts with current-user DPAPI; a saved endpoint is assessed again before any request. Verification covers consent before credential transmission, endpoint isolation, reconnect with changed DNS, mixed public/private responses, redirects, public HTTP rejection and invalid TLS. This option applies only to Seerr. [Seerr API](https://docs.seerr.dev/api/seerr-api/)

## ADR-007 · Proposed Windows playback architecture

**Status.** Submitted for separate approval. [Windows spike results](playback-spike.md)

**Context.** The spike played and sought an original PMS part over authenticated HTTPS. libmpv decoded the tested H.264, HEVC and AV1 streams through D3D11VA, selected text subtitles and rendered into an application-owned D3D11 texture. The available Windows outputs did not establish usable AC-3 passthrough. A compatible HDMI receiver and representative bitstream samples are needed to verify that path.

**Decision proposed.** Use the tested libmpv x64 LGPL build as the engine candidate for production approval. Use the D3D11 render API with an application-owned device, render target and swap chain. Let the Windows host coordinate the native video surface and WebView controls. Run libmpv and render work outside the WebView and keep immediate-context ownership serialized. Validate mixed-DPI/fullscreen composition in the next isolated validation run. The child HWND probe provides a comparison path if the proposed composition fails.

Rust’s playback coordinator owns the profile/server-scoped session and playback plan. Keep PMS credentials in a Rust-owned transport and expose only a session-scoped, bounded loopback stream to the engine. Bind the transport to loopback, use an unguessable short-lived handle, allow only session-authorized resources, forward Range requests, enforce upstream HTTPS and origin policy, and shut it down on session end. Before HLS integration, verify how playlists and redirects are scoped so each segment stays under the same transport policy. Rust owns timeline reporting, transcode ping and stop, and preserves pause/position during quality changes.

Use WASAPI decoded PCM by default with actual device and channel telemetry. Allow passthrough after codec and receiver validation. Require clear fallback to PCM for unsupported sinks and preserve user-visible device and track selection. Resolve per-format gaps with parity review before shipping.

**Consequence.** Production engine integration, licensing sign-off and installer packaging remain gated. Complete receiver-confirmed bitstream tests, PGS and styled subtitles, HDR/display checks, WebView composition and Plex Direct Stream/transcode acceptance. Any parity change needs explicit approval. [Windows libmpv release](https://github.com/mpv-player/mpv/releases/tag/v0.42.0) · [mpv audio options](https://mpv.io/manual/stable/)

## ADR-008 · Private single-user, single-server scope

**Status.** Accepted by the owner in the project handover on 2026-12-11.

**Context.** Plexflix for Windows is used privately by its owner on one Windows 11 x64 PC with one Plex account, one PMS and five libraries. Requirements written for several servers and users add work and acceptance cases with no value for that use. This decision narrows the deployment, not the Android feature set (see the clarification in ADR-005).

**Decision.** Support one PMS. Do not develop or accept multi-PMS switching, aggregation or global search, and do not add multi-user or enterprise infrastructure or speculative abstractions. Keep the implemented server-scoped identifiers, server list and per-profile server preference as they are, since removing them is not requested. The Primary Profile must work reliably. Protected and managed Plex Home profiles stay implemented as on Android; their live acceptance runs once the owner has such a profile. Security and reliable credential handling remain mandatory. All 19 Android parity areas remain the baseline. Their classification orders the work only and never marks a feature optional, removable or not relevant; no feature is removed, deferred or classified as not relevant without the owner's explicit approval.

**Consequence.** The two-PMS acceptance case is not applicable. Requirements, roadmap, architecture and parity text refer to one PMS. Any further scope change, including the parity classification, needs the owner's approval before it is recorded as decided.

