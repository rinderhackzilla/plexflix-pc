# Plexflix for Windows

Plexflix is a Windows 11 desktop client for Plex Media Server, with optional Seerr discovery and requests. It brings the Android app’s Velvet Gallery identity and media workflows to a resizable desktop interface.

The approved initial target is Windows 11 x64. Stage 1 uses Tauri 2, React and TypeScript, Rust and Tokio, and SQLite. The architecture retains Plex QR and browser sign-in, supports confirmed private LAN HTTP for Seerr, and provides separate libraries with a PMS switcher. libmpv remains a candidate for the Windows playback spike.

## Review package

- [Product requirements and roadmap](docs/requirements-and-roadmap.md)
- [Android reference audit and integration contracts](docs/android-reference.md)
- [Functional parity matrix](docs/parity.md)
- [Windows architecture](docs/architecture.md)
- [Architecture decisions](docs/decisions.md)
- [Stage 1 build, tests and open acceptance](docs/stage-1.md)
- [Windows playback spike and decision proposal](docs/playback-spike.md)

Stage 1 is in validation. The playback architecture requires a separate decision after reviewing the Windows spike. The Android reference uses `main` at `512cba7` and tracks the earlier `Joe/Lead-Dev` release snapshot at `ff4bc9a` for comparison. The installed 0.9.1 APK matches the local QA release binary by hash.
