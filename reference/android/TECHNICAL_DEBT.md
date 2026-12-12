# Technical Debt & Beobachtungspunkte – PLEX CINEMA

**Stand:** 2026-11-27

| ID | Thema | Beschreibung & Auswirkung | Geplanter Auflösungszeitpunkt |
| :--- | :--- | :--- | :--- |
| **TD-001** | **Workspace auf SMB-Netzlaufwerk (`V:\`)** | Gradle-Builds und Datei-Watching über SMB (`\\example-host\example-share`) können spürbar langsamer sein oder File-Locks verursachen. | Beobachtung während M3-Builds |
| **TD-002** | **Fehlende lokale SDK-Umgebungskonfiguration** | `ANDROID_HOME` fehlt, `adb` nicht im `PATH`, kein Android-TV-AVD installiert (Build nutzt `local.properties`). | Nach PO-Freigabe zur Systemeinrichtung |
| **TD-003** | **Unverifizierte Plex-/Seerr-Details** | `X-Plex-Client-Profile-Extra`, `/video/:/transcode/universal/ping` & `stop`, DASH (`start.mpd`), `/library/metadata/{ratingKey}/markers`, `X-Api-User` & `mediaInfo.ratingKey` müssen gegen echte Instanzen & `developer.plex.tv` / `docs.seerr.dev` geprüft werden. | Phase 4 / 5 vor Implementierung |
| **TD-004** | **ASS/SSA-Untertitel (`libass`)** | Zurückgestellt (`ADR-014`); MVP nutzt Text-Extraktion oder serverseitiges Burn-in. | Post-MVP |
| **TD-005** | **Dolby Vision P7 & TrueHD/DTS auf Echo Studio** | Fire OS unterstützt kein Dual-Layer-DV-P7-FEL; Echo Studio im Home Theater dekodiert kein natives TrueHD/DTS. | Durch `PlaybackPlanner` & Diagnostics sauber abfangen (Phase 5) |
| **TD-006** | **`minSdk = 25` vorsorglich gesetzt** | Wegen 2 × Fire TV Stick 4K vorsorglich auf API 25 gesetzt; schließt einige API-28+/API-30+-Features (z. B. `Surface.setFrameRate`) ohne Versionsweiche aus. | Nach ADB-Inventur aller 3 Sticks prüfen (`ADR-013`) |
| **TD-007** | **M2 Web-Prototyp als Wegwerf-Artefakt** | `prototype/` dient ausschließlich der UX-Abstimmung und darf nicht parallel als zweites Produkt gepflegt werden. | Nach Designfreigabe M2 archivieren/einfrieren |
