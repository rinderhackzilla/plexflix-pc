# Stage 1 acceptance report

**Status: not yet accepted.** Prepared 2026-12-11 on branch `stage1-closeout`. Stage 1 is accepted once the live checks L0–L4 below pass on the owner's PC and the owner has decided D1–D3. No new development stage starts before that. Playback and [ADR-007](decisions.md#adr-007--proposed-windows-playback-architecture) stay separate; there is no production libmpv integration.

Scope follows [ADR-008](decisions.md#adr-008--private-single-user-single-server-scope): one user, one Windows 11 x64 PC, one Plex account, one PMS with five libraries.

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
| Protected profile (correct and wrong PIN) | Decision D2 | The owner's account has no protected profile. |
| Managed profile | Decision D2 | The owner's account has no managed profile. Fixture covers parsing. |
| Remembered profile | Decision D3 | Not implemented; part of the PF-03 baseline. |
| Two PMS instances | Not applicable | ADR-008. |
| Android provenance | Passed | Binary identity verified. |

## Changes in this revision

- **Credential renewal.** Source review against the [Plex authentication documentation](https://developer.plex.tv/pms/) found that the refresh exchange sent the signed device JWT in the field `deviceJWT`, while `POST /api/v2/auth/token` expects `jwt`. The PIN exchange uses `deviceJWT` as a query parameter, which is why sign-in worked. The refresh response was read from `authToken`, while Plex documents `auth_token`. The adapter also mapped every unexpected HTTP status to "Could not reach Plex", which hid the real response. All three are fixed in `src-tauri/src/plex.rs`; an unexpected status now shows as "Plex rejected the request (HTTP n)". Server errors (5xx) while polling a sign-in are still retried as before. Two offline tests cover the field names and the status mapping.
- **PIN expiry smoke.** `npm run smoke -- --live-expiry` aborted if a single WebView evaluation timed out during the 15-minute wait. The wait now tolerates single timeouts.
- **Scope documents.** Requirements, roadmap, architecture, parity matrix, ADR-003 and the README now describe the private single-server case. ADR-008 records the owner's scope revision. The proposed personal-relevance classification of the 19 parity areas is in the [parity matrix](parity.md#proposed-personal-relevance-classification), marked as a proposal.

The Rust changes were reviewed and formatted with rustfmt but not compiled: the crate builds only on Windows x64. L0 compiles and tests them.

## Findings outside the current criteria

These are recorded, not changed. Each needs the owner's decision before work starts.

- Credential renewal runs only when the app starts (`refresh_session`). A request made later in a running app, for example after sleep or after the 7-day Plex token lifetime, does not renew on a 401. L3 shows whether this matters in practice.
- `App` holds its session lock across network calls (sign-in poll, profile switch and server load, up to 25 seconds), so status and cancel wait behind them.
- The UI is English only; the requirements name German and English (PF-04, Stage 2 and 5).

## Owner decisions

| ID | Decision | Proposal |
| --- | --- | --- |
| D1 | Personal relevance of the 19 parity areas | Accept the [proposed classification](parity.md#proposed-personal-relevance-classification). Confirm whether Seerr and Trakt are in use. Nothing is removed or deferred. |
| D2 | Protected and managed Home profiles | Mark the three live cases not applicable for Stage 1 while the account has no such profile. Keep the code and fixture tests, and run the cases once such a profile exists. |
| D3 | Remembered profile (PF-03) | Implement within Stage 1: on start, open the last used unprotected profile automatically, with "Switch profile" to change it; protected profiles always ask for the PIN. |
| D4 | Only if L3 fails | Renew on a 401 in every authenticated request and revalidate after Windows resume. |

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

Expected: all commands succeed; `cargo test` reports the previous offline tests plus `refresh_exchange_uses_documented_field_names` and `unexpected_status_is_not_reported_as_unreachable` as passed.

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

1. Start Plexflix three times in a row, closing it in between. Each time, expect the profile picker without a new sign-in; choose the Primary Profile and expect the five libraries to load on their own (saved server) without a warning.
2. Run the automated check on a fresh copy:

```powershell
$copy = Join-Path $env:TEMP ("plexflix-primary-" + (Get-Date -Format yyyyMMddHHmmss))
New-Item -ItemType Directory $copy | Out-Null
Copy-Item "$env:LOCALAPPDATA\app.plexflix.desktop\plexflix.db*" $copy
$env:PLEXFLIX_ACCEPTANCE_COPY = $copy
cargo test --locked --manifest-path src-tauri/Cargo.toml live_primary_profile -- --ignored --nocapture
```

Expected: `Primary profile selection succeeded with authorized PMS resources.`

## Results

To be recorded here from the owner's runs of L0–L4, with date, revision and outcome.
