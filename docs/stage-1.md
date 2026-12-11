# Stage 1 foundation and validation

## Delivered

The Windows 11 x64 shell opens the React sign-in flow in Tauri. The Rust host exposes explicit IPC permissions to the packaged main WebView. The application core owns sign-in, session state and server selection. The Plex adapter uses short PIN authorization for both QR and manual code entry on Plex’s official link page. The adapter handles signed polls, token refresh, Plex Home discovery and profile switch, PMS resources and verified HTTPS library lookup.

SQLite migration 001 stores the installation identity, DPAPI-protected device signing key and account token, and selected server preferences scoped by account and profile. Migration 002 stores the remembered profile per account. Profile-derived PMS credentials stay in Rust memory. The UI shows the selected server’s libraries and lets the user switch servers or profiles.

The second revision makes the session hold up in daily use. The account credential renews on any 401 from Plex and ahead of its expiry, the app revalidates after sleep, network changes and returning to the window, PMS requests recover a lost route or a declined server credential once, and the session lock is never held across a network call. Errors carry codes that the UI shows in German or English. Details are in the [acceptance report](stage-1-acceptance.md#changes-in-the-second-revision). The Windows icon derives from the approved Android launcher artwork at `512cba7`.

The Seerr LAN policy prototype has automated coverage for rejected mixed and public DNS answers, a peer-verified connection followed by DNS change on reconnect, endpoint confirmation, and redirect rejection. The production Seerr client and its HTTPS/certificate and consent UI tests are part of Stage 4. The playback probe runs separately from the desktop app. [Playback evidence and proposal](playback-spike.md)

## Reproduce the checks

Run on Windows 11 x64 with MSVC Rust, Visual Studio C++ Build Tools, WebView2, and Node.js. The first run used Windows 11 Pro build 26300, Rust 1.97.0 and Node 25.8.0. The dependency lockfiles pin the versions used by the app.

```powershell
npm.cmd ci
cargo fmt --manifest-path src-tauri/Cargo.toml -- --check
cargo test --locked --manifest-path src-tauri/Cargo.toml
cargo clippy --locked --all-targets --manifest-path src-tauri/Cargo.toml -- -D warnings
npm.cmd run tauri build -- --debug --no-bundle
npm.cmd run smoke
```

Opt-in live checks use the actual Plex service. The QR shell smoke requires a signed-out app. The read-only account test requires an authorized `PLEX_TOKEN` provided through the environment.

```powershell
cargo test --locked --manifest-path src-tauri/Cargo.toml live_pin_creation_and_pending_poll -- --ignored --nocapture
cargo test --locked --manifest-path src-tauri/Cargo.toml live_account_home_resources_and_libraries -- --ignored --nocapture
npm.cmd run smoke -- --live-qr
npm.cmd run smoke -- --live-expiry
cargo test --locked --manifest-path src-tauri/Cargo.toml live_profile_switch_and_restart -- --ignored --nocapture
```

The primary-profile and renewal probes use an isolated copy of the signed-in test database under the same Windows user. Set `PLEXFLIX_ACCEPTANCE_COPY` to that copy’s directory and run `cargo test --locked --manifest-path src-tauri/Cargo.toml live_primary_profile -- --ignored --nocapture` or `cargo test --locked --manifest-path src-tauri/Cargo.toml live_renewal_after_restart -- --ignored --nocapture`. The renewal probe changes only the copy’s access credential. Use a fresh copy for each probe.

## Observed results

- Seven offline Rust tests and two opt-in live tests passed. The two live PIN variants reached pending authorization. The live read-only account probe loaded Plex Home profiles, discovered one accessible server and verified its identity and five library sections over HTTPS. The live probe revealed unreachable candidates preceding the viable routes. The adapter now probes bounded batches across the candidate list.
- TypeScript/Vite, the Tauri debug build and Clippy with warnings denied passed. The packaged WebView rendered through Rust IPC and successfully displayed and cancelled a live QR attempt.
- The Fire TV package version and APK hash matched the local QA release artifact. Neither device writes nor Android source changes were needed.

## Final acceptance checklist

**Status** · Stage 1 remains open until the owner's live checks L0–L5 pass. All Stage 1 code work that does not need the owner's PC is done on `stage1-closeout`. The [acceptance report](stage-1-acceptance.md) lists the remaining live checks, their protocol and the open owner decisions. Scope follows [ADR-008](decisions.md#adr-008--private-single-user-single-server-scope). The table distinguishes interactive live, automated live and fixture evidence. The test run started on 2026-12-11 in Europe/Berlin using Windows 11 Pro x64 build 26300, WebView2 158.0.4370.61, Rust 1.97.0 and Node 25.8.0. The debug test executable SHA-256 was `cf6f3f0906f6eec48f2840c36f4c7c04932eb8dcb168d9c5a724aee7e43e964c`. The available Plex account exposed three Home profiles and one authorized PMS. Evidence records counts and outcomes only.

| Acceptance case | Evidence | Steps and expected result | Observed result |
| --- | --- | --- | --- |
| QR authorization | Interactive live desktop app | Open the QR path, authorize in Plex on a second device, wait for the desktop poll. Expect the profile picker. | **Passed.** The first QR attempt completed sign-in and displayed three profiles. A later QR reconnect displayed a session warning, then authenticated revalidation returned all three profiles. A clean restart cleared the warning and restored the session. |
| Browser link-page authorization | Interactive live desktop app | Open the Plex link page from the test window and enter the short code shown in Plexflix. Expect the desktop app to reach the profile picker. | **Passed.** The first link-page attempt linked the account with a transient session warning. After adding a bounded retry for the new credential, the interactive retest reached the library view without the warning. The earlier account-authorization page had failed twice before the switch to manual linking. |
| PIN expiry | Offline application core and automated live desktop app | Insert an elapsed deadline in the fixture. Separately leave a fresh live QR attempt unclaimed. Expect expiry and an inactive attempt. | **Offline case passed; live case open.** Plex reported a 900-second short-PIN lifetime. The unattended desktop run ended with a WebView observation error before live expiry was confirmed. Cause: the smoke script aborted on a single WebView evaluation timeout during the 15-minute wait; it now tolerates single timeouts. Live retest pending (acceptance check L1). |
| PIN cancellation | Automated live desktop app | Create a live QR, cancel it and confirm the attempt closes while the app remains signed out. | **Passed.** The app rendered a live QR and returned to the sign-in controls on cancellation. |
| Restart credential restoration | Interactive live desktop app and automated live application core | Close the QR-authorized desktop app, start a new process and revalidate the session. Separately reopen isolated state with a DPAPI-protected test credential and reselect the saved server. | **Passed for restoration.** At 20:18 local time the new process opened the profile picker without a new QR sign-in and revalidated three profiles with Plex. The automated test restored the first profile’s selected server after reselection. Renewal is tracked separately below. |
| Nonce-based credential renewal after restart | Automated live application core | Take an isolated copy of the signed-in test database. Replace only the copy’s access credential with a fixture that Plex rejects, reopen and run the normal refresh path. Expect usable access for the original account and a second successful reopen. | **Failed; fix submitted, live retest pending.** Plex accepted the original credential and rejected the fixture with 401. The app’s nonce renewal path returned its generic connection error. The original signed-in database was preserved. Root cause from source review against the Plex documentation: `POST /api/v2/auth/token` received the device JWT as `deviceJWT` instead of `jwt`, the response was read as `authToken` instead of `auth_token`, and the adapter reported every unexpected HTTP status as unreachable. All three are corrected; other HTTP statuses now surface with their code. Retest with acceptance check L2. |
| Credential revalidation and renewal after sleep | Interactive Windows and live Plex | Keep the signed-in app open, put Windows to sleep, and wake it. Match sleep/wake system events and check the same app process can make an authenticated Plex request. Exercise rejected-credential renewal separately if the access credential is still valid. | **Open.** An S3 sleep/wake cycle with an active interactive session is pending. Protocol: acceptance check L3. |
| Protected profile, correct PIN | Interactive live desktop app | Choose a protected Home profile and enter the correct PIN in Plexflix. Expect profile-scoped access. | **Blocked.** The available Home account exposed zero protected profiles. **Not applicable to Stage 1 acceptance** (owner decision 2026-12-11): the account has no protected profile. The feature stays; run once one exists. |
| Protected profile, incorrect PIN | Interactive live desktop app | Enter a valid-format incorrect PIN for a protected profile. Expect rejection with the profile still locked. | **Not applicable to Stage 1 acceptance** (owner decision 2026-12-11), as above. |
| Managed profile | Interactive or automated live Plex | Switch to a restricted managed profile. Expect only its own server access and libraries. | **Blocked.** The unattended account exposed no restricted managed profiles. The managed profile fixture verifies payload parsing. **Not applicable to Stage 1 acceptance** (owner decision 2026-12-11): the account has no managed profile. The feature stays; run once one exists. |
| Profile switching and isolation | Automated live application core | Switch between two unprotected profiles with a server selected for the first. Expect no previous selection or libraries in the second profile and no change to the protected account credential. | **Passed for the two unprotected profiles.** The second profile had no inherited library view or preferred server. The account credential was unchanged. Protected and managed contexts remain open. |
| Verified primary profile | Interactive live reproduction, automated live application core and packaged desktop retest | Select the unprotected Plex Home profile whose UUID matches the authenticated account. Expect authorized PMS discovery. Then select the available server to load its libraries. | **Passed.** Plex issued a switched credential for the primary profile, then rejected it for resource discovery. Discovery accepted the verified account credential. The app now uses that credential only for the matching unprotected primary profile. The rebuilt desktop app selected the primary profile, discovered one PMS, and loaded five libraries without a warning after server selection. Repeated-restart reliability check pending (acceptance check L4). Retest executable SHA-256 `7a190fc7754147afc59ca17855a836e049c75cb8c757b5fdd840017784c1830b`. Other profiles and protected profiles continue through Plex Home switch. |
| Remembered profile behavior | Automated live application core and source inspection | Restart, check profile selection behavior and reselect the first profile. Expect its own server preference. Check Android-equivalent remembered profile sign-in separately. | **Partial.** Profile-scoped server preference restored after manual reselection. The tested build has no remembered profile sign-in. That behavior remains part of the baseline. The owner decided on 2026-12-11 to implement it in Stage 1: on start the last used unprotected profile opens by itself; choosing a protected profile, or disconnecting Plex, clears it. Implemented on `stage1-closeout` (schema migration 002); live check L5 pending. |
| Two live PMS instances | Automated live discovery and fixtures | Discover and verify the identity of two independent PMS instances. Switch A → B → A with separate libraries and check each profile’s selected-server preference. | **Not applicable** (owner's scope revision 2026-12-11, ADR-008). The owner uses one PMS. Its identity and five library sections passed. |
| Android provenance | Read-only device and artifact inspection | Match the installed package hash to a build artifact and look for a pinned source revision in build metadata. | **Binary identity verified.** Package 0.9.1, version code 4, matches the local QA release APK. Gradle output metadata records release variant and version but carries no Git commit. The dirty QA worktree and its HEAD cannot establish APK provenance. [Reference audit](android-reference.md) |

Playback acceptance and ADR-007 remain separate. The [parity matrix](parity.md) remains the release baseline.
