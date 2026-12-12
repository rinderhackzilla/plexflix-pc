# Requirements and roadmap

## Requirements

**Product scope clarification (owner, 2026-12-11).** Plexflix for Windows is the Windows version of the owner's existing Android app Plexflix, not a new or reduced Plex client. The Android app is the authoritative functional reference: its existing features are carried over to Windows as completely as is sensible. Interaction may and should be adapted to mouse, keyboard and desktop conventions; the feature set is not reduced. Seerr/Jellyseerr is part of the existing Plexflix experience and stays. Trakt is not a requirement (owner correction, 2026-12-12). An integration is not ranked lower because it sits outside the Plex core. No feature is removed, deferred or classified as not relevant without the owner's explicit approval.

**Deployment scope (2026-12-11).** Plexflix for Windows is for the owner's private use: one Windows 11 x64 PC, one installation, one Plex account and one PMS with five libraries. It is not a commercial or multi-user product. This narrows the deployment, not the feature set. Multi-PMS development and acceptance are not applicable. The Primary Profile must work reliably; other Plex Home profiles stay implemented and are accepted live once the owner has such a profile. Security and reliable credential handling remain mandatory. All 19 parity areas remain the baseline. [ADR-008](decisions.md#adr-008--private-single-user-single-server-scope)

- Ship exclusively on Windows 11 x64 for the initial release. Use Tauri 2 and its Windows WebView2 host, React and TypeScript for UI, Rust and Tokio for core logic, and SQLite for local persistence. ARM64 and cross-platform portability are outside the initial scope. [Tauri prerequisites](https://v2.tauri.app/start/prerequisites/)
- Retain Plex QR sign-in and show a short code for manual entry on the official Plex link page in the system browser. Use official Plex authorization and keep PMS authoritative for catalog, access, watch state and progress.
- Connect directly to a user’s PMS. Seerr/Jellyseerr discovery and requests are part of the product, as in the Android app. As on Android, the user connects the Seerr endpoint in setup or settings, and the Plex features keep working while it is not connected or unavailable. Plexflix has no Plexflix server or Docker dependency. Default to HTTPS for Seerr. Allow explicitly configured private LAN HTTP only after a security warning and explicit, endpoint-specific confirmation. Reject mixed or public DNS results, pin and verify the peer, and repeat validation on reconnect. Keep normal certificate validation and reject HTTPS-to-HTTP downgrade.
- Connect to the owner's single PMS. Scope PMS content on Home and in search to that server and the active Plex Home profile. The implemented server-scoped identifiers and server list stay as they are, but no further multi-PMS work, switching UX or acceptance is planned (ADR-008).
- Reimplement the [Android parity matrix](parity.md) using desktop interaction and Plexflix’s Velvet Gallery identity. Preserve existing behavior unless a change or removal receives explicit product approval. Deliver mouse, keyboard and screen-reader access, meaningful focus restoration, resizable and DPI-aware layouts, and German/English UI.
- Store tokens, cookies and private keys encrypted with Windows user protection. Handle expiry, retry, reconnection, partial results and wrong permissions explicitly. Avoid disclosing identifiers from private media or credentials in diagnostic exports.
- Keep startup, scrolling, search and playback responsive. Use asynchronous I/O, bounded caches and workloads, incremental page loads and cancellation. Measure packaged builds with representative local and remote PMS, small and large libraries, and discrete and integrated GPUs.
- Evaluate libmpv as a Windows playback candidate. Base the final playback architecture on spike results for Direct Play, hardware decoding, subtitles, audio passthrough and format compatibility.

## Implementation roadmap

| Stage | Deliverable and exit evidence |
| --- | --- |
| 0. Final architecture review | Complete. Architecture approved for Windows 11 x64, with the playback decision held for separate approval. |
| 1. Foundation and validation | Initial shell and connection implementation delivered. See the [Stage 1 status and test evidence](stage-1.md), the [acceptance report](stage-1-acceptance.md) for remaining live checks and the [playback proposal](playback-spike.md) for the separate approval gate. |
| 2. Catalog and desktop UI | Branded shell, startup, Home, library pages, collections, search, media/person details, context actions and artwork pipeline. Test catalog integrity, stale data and keyboard/pointer interactions. Verify view state and mutations against the owner's PMS. In progress, see [Stage 2 status](stage-2.md). |
| 3. Playback | Implement the approved engine, stream planning, transport and track/quality controls, resume, timeline, chapters, marker skips, next episode and cleanup. Pass real Direct Play, Direct Stream and transcode cases with representative files on Windows. |
| 4. Discovery and Requests | Connect Seerr/Jellyseerr, add Requests results to selected-server Plex search, and ship Discover, recommendation enrichment, requests and status reconciliation. Verify HTTPS and confirmed private LAN HTTP, connection and request permissions, and recovery for ambiguous submissions. In progress, see [Stage 4 status](stage-4.md). |
| 5. Release validation | Verify all parity rows or recorded approvals. Profile packaged builds, test accessibility, validate packaged runtime and native dependencies, review sensitive telemetry, and exercise signed install/update/uninstall on clean Windows 11. |

Stages 1 and 2 are authorized; the owner started Stage 2 on 2026-12-11 while the Stage 1 live checks are pending. The [product scope register](parity.md#unresolved-product-scope-decisions) tracks unresolved decisions. Obtain explicit approval before implementing an affected feature with a proposed removal or deferral. Keep the 19 feature areas as the baseline and verify the installed Android snapshot when it becomes available. Within each stage, verify changes through their normal entry points and record the revision, environment, case and result.

## Risks to resolve

| Risk | Evidence needed |
| --- | --- |
| Official account JWT, Plex Home and Seerr compatibility | Test QR and browser link-page authorization, expiry/cancel, nonce renewal, clock skew and sleep/wake, revoked device, profile PIN, managed/shared access and SSO compatibility. Confirm supported token audience and scope at each endpoint, including whether Seerr accepts the documented short-lived credential. |
| Plex connections and capability contracts | Exercise discovery, offline Plex cloud with LAN PMS, remote and relay, certificate/DNS validation, token refresh, PMS version differences, pagination churn, marker entitlements and authenticated HLS segments. |
| libmpv and Windows packaging | Prove reproducible DLL/build provenance and redistribution obligations. Capture real Direct Play, decoder selection, subtitle and format coverage, audio passthrough and native window behavior using the [Windows playback spike plan](architecture.md#windows-playback-spike). Submit the engine and composition proposal for review. |
| Catalog integrity and requests | Fixture overlapping server/item IDs, partial page sequences, unknown TMDB identities and duplicate versions. Clarify Seerr’s scope when it indexes a different PMS or subset. Verify safe request reconciliation and status updates across Home, Search and Discover. |
| Enrichment providers and product scope | Confirm provider permissions, exact endpoint availability, content locales, Seerr/Jellyseerr deployment and version, and whether legacy/local setup paths are in use. These checks determine how to implement the integrations, not whether to keep them. |
| Seerr LAN HTTP consent | Verify that warning and confirmation precede any credentialed call, private destinations are checked at connection time, and endpoint changes require renewed consent. Test DNS changes on reconnect, mixed DNS answers, rejected redirects and invalid certificates. |
| Android deployment baseline | Confirm which 0.9.1 APK users run, which behavior to preserve where the snapshots differ, and access to the owner's Plex account, PMS and Seerr/Jellyseerr configuration. |

## Verification standard

- Use Rust and TypeScript checks and focused unit tests for policies and state transitions. Use fixture-backed integration tests for wire contracts, pagination integrity, retry, expiry, concurrency and write reconciliation. Test SQLite migrations and the Windows credential store on Windows.
- Use a Windows desktop test harness for setup, route restoration, focus, profile switching and accessibility. Run native playback and packaging checks against real devices and media. Capture Windows version, GPU/driver, PMS/Seerr version and stream mode with results. [Tauri WebDriver](https://v2.tauri.app/develop/tests/webdriver/)
- Measure time to initial usable Home, search latency, scrolling frame time, memory, artwork cache hit rate, playback startup, dropped frames and A/V drift. Set budgets from the first representative packaged benchmarks. Verify behavior during sleep/resume, network changes, PMS loss, profile switches and close.
- Use dedicated test libraries and accounts for writes, requests and watched-state acceptance. Keep fixture, UI, live server and hardware results distinct.
