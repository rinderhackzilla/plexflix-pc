# Plexflix for Windows

Plexflix for Windows is the Windows version of the Android app Plexflix: a Windows 11 desktop client for Plex Media Server with Seerr/Jellyseerr discovery and requests. The Android app is the functional reference. Plexflix for Windows carries its features and Velvet Gallery identity over to a resizable desktop interface with mouse and keyboard, without reducing the feature set.

It is used privately by one user on one Windows 11 PC with one Plex account and one PMS. See the [scope decision](docs/decisions.md#adr-008--private-single-user-single-server-scope).

The approved initial target is Windows 11 x64. Stage 1 uses Tauri 2, React and TypeScript, Rust and Tokio, and SQLite. The architecture retains Plex QR and browser sign-in, supports confirmed private LAN HTTP for Seerr, and connects to one Plex Media Server. libmpv remains a candidate for the Windows playback spike.

## Review package

- [Product requirements and roadmap](docs/requirements-and-roadmap.md)
- [Android reference audit and integration contracts](docs/android-reference.md)
- [Functional parity matrix](docs/parity.md)
- [Windows architecture](docs/architecture.md)
- [Architecture decisions](docs/decisions.md)
- [Stage 1 build, tests and open acceptance](docs/stage-1.md)
- [Stage 1 acceptance report and remaining live checks](docs/stage-1-acceptance.md)
- [Stage 2 catalog and desktop UI](docs/stage-2.md)
- [Stage 4 requests and trending](docs/stage-4.md)
- [Windows playback spike and decision proposal](docs/playback-spike.md)

Stage 1 is in validation. The playback architecture requires a separate decision after reviewing the Windows spike. The Android reference uses `main` at `512cba7` and tracks the earlier `Joe/Lead-Dev` release snapshot at `ff4bc9a` for comparison. The installed 0.9.1 APK matches the local QA release binary by hash.
