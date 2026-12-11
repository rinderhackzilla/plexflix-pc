# Stage 1 acceptance report

**Status: not yet accepted.** Prepared 2026-12-11 on branch `stage1-closeout`. Stage 1 is accepted once the live checks L0–L5 below pass on the owner's PC. The owner decided D1–D3 on 2026-12-11. On 2026-12-11 the owner also ordered Stage 1 to be finished as far as possible without the PC and Stage 2 to be prepared on the same branch; Stage 2 is tracked in [stage-2.md](stage-2.md). Playback and [ADR-007](decisions.md#adr-007--proposed-windows-playback-architecture) stay separate; there is no production libmpv integration.

Plexflix for Windows is the Windows version of the Android app, which is the functional reference ([ADR-005](decisions.md#adr-005--android-parity-and-requests)). [ADR-008](decisions.md#adr-008--private-single-user-single-server-scope) narrows the deployment to one user, one Windows 11 x64 PC, one Plex account and one PMS with five libraries, not the feature set.

## Criteria

| Acceptance case | Status | Evidence or next step |
| --- | --- | --- |
| QR authorization | Passed | Interactive live run, see [stage-1.md](stage-1.md#final-acceptance-checklist). |
| Browser link-page authorization | Passed | Interactive live run. |
| PIN cancellation | Passed | Automated live desktop run. |
| PIN expiry | Offline passed, live pending | Smoke harness fixed in this revision. Run L1. |
| Restart credential restoration | Passed | Interactive and automated live runs. |
| Credential renewal after restart | Fix submitted, live pending | Root cause and fix below. Run L2. |
| Revalidation after sleep/wake | Implemented, live pending | Revalidation after wake, renewal on 401 and before expiry (second revision). Run L3. |
| Primary Profile and five libraries | Passed, reliability recheck pending | Run L4. |
| Profile switching and isolation (unprotected) | Passed | Automated live run. |
| Protected profile (correct and wrong PIN) | Not applicable to Stage 1 acceptance | D2: the owner's account has no protected profile. The feature stays; run once one exists. |
| Managed profile | Not applicable to Stage 1 acceptance | D2: the owner's account has no managed profile. The feature stays; fixture covers parsing. |
| Remembered profile | Implemented, live pending | D3. Run L5. |
| Two PMS instances | Not applicable | ADR-008: the owner uses one PMS. Server choice stays as implemented. |
| Android provenance | Passed | Binary identity verified. |

## Changes in this revision

- **Credential renewal.** Source review against the [Plex authentication documentation](https://developer.plex.tv/pms/) found that the refresh exchange sent the signed device JWT in the field `deviceJWT`, while `POST /api/v2/auth/token` expects `jwt`. The PIN exchange uses `deviceJWT` as a query parameter, which is why sign-in worked. The refresh response was read from `authToken`, while Plex documents `auth_token`. The adapter also mapped every unexpected HTTP status to "Could not reach Plex", which hid the real response. All three are fixed in `src-tauri/src/plex.rs`; an unexpected status now shows as "Plex rejected the request (HTTP n)". Server errors (5xx) while polling a sign-in are still retried as before. Two offline tests cover the field names and the status mapping.
- **PIN expiry smoke.** `npm run smoke -- --live-expiry` aborted if a single WebView evaluation timed out during the 15-minute wait. The wait now tolerates single timeouts.
- **Remembered profile (D3).** On start, the app revalidates the account and opens the last used unprotected profile by itself, including its saved server. If that profile is gone, protected or cannot open, the profile picker appears as before. Choosing a protected profile or disconnecting Plex clears the remembered profile; "Switch profile" lets the owner choose another, which is then remembered. Schema migration 002 adds the `remembered_profile` table; existing databases upgrade on first start. The UI calls the new `resume_session` command at startup; `refresh_session` is unchanged. Offline tests cover the migration from schema 1 and the auto-open rule.
- **Scope documents.** Requirements, roadmap, architecture, parity matrix, ADR-003 and the README now describe the private single-server deployment. After the owner's clarification they also state that the Android app is the functional reference, that Seerr/Jellyseerr is part of parity (Trakt was listed too until the owner's correction on 2026-12-12: it is not a requirement), and that no feature is optional, removed or deferred without the owner's approval. ADR-008 records the owner's scope revision. The personal-relevance classification of the 19 parity areas is in the [parity matrix](parity.md#personal-relevance-classification).

## Changes in the second revision

The owner's work order of 2026-12-11 named renewal after long runtime or sleep, 401 handling, the session lock, error messages and reconnection as known Stage 1 issues. All three earlier findings are fixed:

- **Renewal in a running app.** Every plex.tv request renews the account credential once when Plex answers 401 and repeats the request. The credential is also renewed ahead of time when its JWT expiry is less than two days away. An early renewal that Plex declines keeps the current credential; only a rejected credential whose renewal also fails ends the session.
- **Sleep, wake and network changes.** The UI calls the new `revalidate` command after a gap of more than 90 seconds in its timer (sleep), when the network comes back, and when the window regains focus (at most every 30 seconds). It renews if due, revalidates the account and Home profiles, and verifies the server route again. While the network is not back, the session stays and an offline banner offers a retry.
- **Server route and credential.** A PMS request that cannot reach the verified route probes the server's routes once more and repeats on the new route. A PMS 401 reloads the server credential of the profile once. If Plex no longer accepts a switched profile credential, the profile closes and the picker asks for it again.
- **Session lock.** Session state sits behind a short synchronous lock that is never held across a network call. Sign-in, renewal, profile and server changes are serialized by a separate lock. Snapshot, cancel and catalog reads no longer wait behind them; an offline test covers this. Results of a profile or server that changed while a request ran are discarded.
- **Error messages.** Errors carry a code, an English fallback and the HTTP status where one applies. The UI shows them in German or English (PF-04).

Verification in the cloud environment, not on Windows: `cargo clippy --all-targets -- -D warnings` for the target `x86_64-pc-windows-msvc` passed with no warnings (SQLite linked from the system instead of compiled, because the MSVC C toolchain is not available there). The 26 offline tests passed in a Linux test harness that compiles the unchanged `app`, `catalog`, `plex`, `seerr` and `storage` modules with stand-ins for Tauri's runtime helper and DPAPI. TypeScript and the Vite build passed. No Windows binary was built or run; L0 does that.

## Owner decisions

| ID | Decision | Status |
| --- | --- | --- |
| D1 | Personal relevance of the 19 parity areas | Decided 2026-12-11 and revised the same day after the owner's clarification: the Android app is the functional reference, Seerr/Jellyseerr is Core (Trakt removed by the owner's correction on 2026-12-12), and the [classification](parity.md#personal-relevance-classification) orders work only. Nothing is optional, removed or deferred. |
| D2 | Protected and managed Home profiles | Decided 2026-12-11: the three live cases are not applicable to Stage 1 acceptance while the account has no such profile. The feature stays implemented and in the baseline; code and fixture tests stay, and the cases run once such a profile exists. |
| D3 | Remembered profile (PF-03) | Decided 2026-12-11: implement within Stage 1. Implemented; live check L5. |
| D4 | Renewal on 401 and revalidation after resume | Implemented under the owner's work order of 2026-12-11; live check L3. |

## Remaining live checks

Run on the owner's Windows 11 PC from the repository root, on branch `stage1-closeout`. Close Plexflix before each check unless the step says otherwise. The app follows the Windows display language; button names below are given in English and read "Profil wechseln", "Erneut versuchen" and "Einstellungen" in German. The language can be changed in Settings. Report for each check: passed or failed, the exact message shown, and the time.

### L0 · Build and offline checks

```powershell
git fetch origin
git switch stage1-closeout
npm.cmd ci
cargo fmt --manifest-path src-tauri/Cargo.toml -- --check
cargo test --locked --manifest-path src-tauri/Cargo.toml
cargo clippy --locked --all-targets --manifest-path src-tauri/Cargo.toml -- -D warnings
npm.cmd run tauri build -- --debug --no-bundle
```

Expected: all commands succeed; `cargo test` reports 26 passed and 5 ignored (the live tests). New since the first revision, among others: `refresh_exchange_uses_documented_field_names`, `unexpected_status_is_not_reported_as_unreachable`, `remembered_profile_opens_only_while_present_and_unprotected`, `version_one_database_gains_remembered_profile`, `snapshot_does_not_wait_for_a_running_transition`, `results_of_a_replaced_profile_are_discarded`, `renewal_is_due_two_days_before_expiry` and the `catalog` tests. Then start the app once with `npm.cmd run smoke`; expected: `Packaged WebView rendered and initial Rust IPC passed.`

This build upgrades the app database to schema 2 on its first start, and the earlier build cannot open a schema-2 database. Keep a copy for going back:

```powershell
$backup = Join-Path $env:LOCALAPPDATA ("plexflix-backup-" + (Get-Date -Format yyyyMMddHHmmss))
New-Item -ItemType Directory $backup | Out-Null
Copy-Item "$env:LOCALAPPDATA\app.plexflix.desktop\plexflix.db*" $backup
```

### L1 · Live PIN expiry

The smoke test needs a signed-out app. This moves the real app data aside and back; nothing is deleted.

```powershell
$data = "$env:LOCALAPPDATA\app.plexflix.desktop"
Rename-Item $data "app.plexflix.desktop.keep"
npm.cmd run smoke -- --live-expiry
Rename-Item $data "app.plexflix.desktop.expiry-test"
Rename-Item "$data.keep" "app.plexflix.desktop"
```

Stop if the first `Rename-Item` fails. Do not scan or enter the code. Expected after about 15 minutes: `Unclaimed live Plex QR attempt expired and a fresh attempt started.` and `Live Plex QR rendered and cancellation passed.` The `.expiry-test` folder can be deleted afterwards.

### L2 · Credential renewal after restart

Uses a copy of the signed-in database; the original stays untouched.

```powershell
$copy = Join-Path $env:TEMP ("plexflix-renewal-" + (Get-Date -Format yyyyMMddHHmmss))
New-Item -ItemType Directory $copy | Out-Null
Copy-Item "$env:LOCALAPPDATA\app.plexflix.desktop\plexflix.db*" $copy
$env:PLEXFLIX_ACCEPTANCE_COPY = $copy
cargo test --locked --manifest-path src-tauri/Cargo.toml live_renewal_after_restart -- --ignored --nocapture
```

Expected: `Plex rejected the fixture, renewed via the registered key on restart, and accepted persisted access for the same account.`

If it fails, the panic text names the cause:
- `HTTP 400` or `HTTP 422`: the request shape is still not what Plex expects.
- `The Plex session expired. Sign in again.`: Plex refused the device key for renewal. The likely cause is that sign-in creates a short PIN with `strong=false`, and Plex's documentation shows key registration only with `strong=true`. Next step would be a proposal to register the key explicitly with `POST /api/v2/auth/jwk` after sign-in.

### L3 · Sleep and wake

1. Run `powercfg /a` and note whether the PC offers S3 or "Standby (S0 Low Power Idle)".
2. Start Plexflix. Expect the Primary Profile with Home and the five libraries in the sidebar.
3. Leave Plexflix open. Choose Start → Power → Sleep, wait at least 5 minutes, then wake the PC.
4. Click into the still open Plexflix window and wait about 20 seconds; the app checks the connection by itself. Then open Home and one library.
5. Expected: rows and posters load without an error and without choosing the profile again. A short offline banner right after wake is fine if it disappears by itself or with "Try again".
6. Network check: unplug the network or turn off Wi-Fi, open a library. Expected: the offline banner. Reconnect. Expected: the banner disappears and the library loads.
7. Record the sleep and wake times:

```powershell
Get-WinEvent -FilterHashtable @{LogName='System'; Id=42,107} -MaxEvents 4 | Format-Table TimeCreated, Id, ProviderName -AutoSize
```

Optional: repeat with the PC asleep overnight.

### L4 · Primary Profile reliability

1. Start Plexflix three times in a row, closing it in between. Each time, expect the Primary Profile to open by itself without a new sign-in (L5), with Home and the five libraries in the sidebar, loaded from the saved server, and no warning. If the profile picker appears, choose the Primary Profile and note it.
2. Run the automated check on a fresh copy:

```powershell
$copy = Join-Path $env:TEMP ("plexflix-primary-" + (Get-Date -Format yyyyMMddHHmmss))
New-Item -ItemType Directory $copy | Out-Null
Copy-Item "$env:LOCALAPPDATA\app.plexflix.desktop\plexflix.db*" $copy
$env:PLEXFLIX_ACCEPTANCE_COPY = $copy
cargo test --locked --manifest-path src-tauri/Cargo.toml live_primary_profile -- --ignored --nocapture
```

Expected: `Primary profile selection succeeded with authorized PMS resources.`

### L5 · Remembered profile

1. Start the new build. If the profile picker appears, choose the Primary Profile and wait for the five libraries. Close Plexflix.
2. Start Plexflix again. Expected: the Primary Profile opens by itself with Home and its five libraries, without the profile picker and without a warning.
3. Optional: in Settings click "Switch profile", choose another unprotected profile, close and start again. Expected: that profile opens by itself. Switch back to the Primary Profile, close and start once more. Expected: the Primary Profile opens by itself.

## Results

To be recorded here from the owner's runs of L0–L5, with date, revision and outcome.
