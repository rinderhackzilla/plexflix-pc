# Stage 1 acceptance report

**Status: not yet accepted.** Prepared 2026-12-11 on branch `stage1-closeout`. Stage 1 is accepted once the live checks L0–L5 below pass on the owner's PC. The owner decided D1–D3 on 2026-12-11. No new development stage starts before that. Playback and [ADR-007](decisions.md#adr-007--proposed-windows-playback-architecture) stay separate; there is no production libmpv integration.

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
| Revalidation after sleep/wake | Open | Run L3. |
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
- **Scope documents.** Requirements, roadmap, architecture, parity matrix, ADR-003 and the README now describe the private single-server deployment. After the owner's clarification they also state that the Android app is the functional reference, that Seerr/Jellyseerr and Trakt are part of parity, and that no feature is optional, removed or deferred without the owner's approval. ADR-008 records the owner's scope revision. The personal-relevance classification of the 19 parity areas is in the [parity matrix](parity.md#personal-relevance-classification).

The Rust changes were reviewed and formatted with rustfmt but not compiled: the crate builds only on Windows x64. L0 compiles and tests them.

## Findings outside the current criteria

These are recorded, not changed. Each needs the owner's decision before work starts.

- Credential renewal runs only when the app starts (`refresh_session`). A request made later in a running app, for example after sleep or after the 7-day Plex token lifetime, does not renew on a 401. L3 shows whether this matters in practice.
- `App` holds its session lock across network calls (sign-in poll, profile switch and server load, up to 25 seconds), so status and cancel wait behind them.
- The UI is English only; the requirements name German and English (PF-04, Stage 2 and 5).

## Owner decisions

| ID | Decision | Status |
| --- | --- | --- |
| D1 | Personal relevance of the 19 parity areas | Decided 2026-12-11 and revised the same day after the owner's clarification: the Android app is the functional reference, Seerr/Jellyseerr and Trakt are Core, and the [classification](parity.md#personal-relevance-classification) orders work only. Nothing is optional, removed or deferred. |
| D2 | Protected and managed Home profiles | Decided 2026-12-11: the three live cases are not applicable to Stage 1 acceptance while the account has no such profile. The feature stays implemented and in the baseline; code and fixture tests stay, and the cases run once such a profile exists. |
| D3 | Remembered profile (PF-03) | Decided 2026-12-11: implement within Stage 1. Implemented; live check L5. |
| D4 | Only if L3 fails | Proposal: renew on a 401 in every authenticated request and revalidate after Windows resume. |

## Remaining live checks

Run on the owner's Windows 11 PC from the repository root, on branch `stage1-closeout`. Close Plexflix before each check unless the step says otherwise. Report for each check: passed or failed, the exact message shown, and the time.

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

Expected: all commands succeed; `cargo test` reports the previous offline tests plus `refresh_exchange_uses_documented_field_names`, `unexpected_status_is_not_reported_as_unreachable`, `remembered_profile_opens_only_while_present_and_unprotected` and `version_one_database_gains_remembered_profile` as passed.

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
2. Start Plexflix, choose the Primary Profile and wait for the five libraries.
3. Leave Plexflix open. Choose Start → Power → Sleep, wait at least 5 minutes, then wake the PC.
4. In the same, still open window, click "Switch profile", then the Primary Profile. This makes a fresh authenticated Plex and PMS request.
5. Expected: the five libraries appear again without an error.
6. Record the sleep and wake times:

```powershell
Get-WinEvent -FilterHashtable @{LogName='System'; Id=42,107} -MaxEvents 4 | Format-Table TimeCreated, Id, ProviderName -AutoSize
```

Optional: repeat with the PC asleep overnight.

### L4 · Primary Profile reliability

1. Start Plexflix three times in a row, closing it in between. Each time, expect the Primary Profile to open by itself without a new sign-in (L5), with the five libraries loaded from the saved server and no warning. If the profile picker appears, choose the Primary Profile and note it.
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
2. Start Plexflix again. Expected: the Primary Profile opens by itself with its five libraries, without the profile picker and without a warning.
3. Optional: click "Switch profile", choose another unprotected profile, close and start again. Expected: that profile opens by itself. Switch back to the Primary Profile, close and start once more. Expected: the Primary Profile opens by itself.

## Results

To be recorded here from the owner's runs of L0–L5, with date, revision and outcome.
