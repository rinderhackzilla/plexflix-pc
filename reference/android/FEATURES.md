# Funktionsumfang & Abgrenzung – PLEX CINEMA

**Stand:** 2026-11-27 | **Meilenstein:** M1 (Phase 1)  
**Status:** Entwurf zur Abstimmung mit dem Product Owner

---

## 1. MVP-Funktionsumfang (Version 1.0 – Phase 2 bis 5)

Der Fokus des MVP liegt auf **erstklassiger, stabiler Wiedergabe** sowie der **nahtlosen Verbindung von Plex und Seerr** auf dem Fire TV Stick 4K Max.

### A. Konfiguration & Authentifizierung
- Plex-Anmeldung über offiziellen PIN-Flow (`plex.tv/api/v2/pins`) + Server-Auswahl (`plex.tv/api/v2/resources` oder manuelle Homelab-LAN-URL).
- Seerr-Konfiguration (Server-URL + sicher hinterlegter API-Key oder Plex-SSO) inkl. „Verbindung testen“.
- Sichere lokale Speicherung aller Tokens/Keys (Android Keystore + DataStore, keine Zugangsdaten im Klartext/Log).

### B. Navigation & Discovery (10-Foot TV UX)
- Cineastische Dark UI mit sauberem D-Pad-Fokus und konsistenter Back-Button-Navigation.
- **Home Dashboard:** Continue Watching, kürzlich hinzugefügte Filme/Serien (Plex Hubs), ggf. ausgewählte Seerr-Discovery-Leiste.
- **Bibliotheken:** Durchsuchen der Plex-Film- und Serienbibliotheken (Sortierung/Basisfilter).
- **Detailansichten:** Film- und Seriendaten (inkl. Staffeln/Episoden), Video-/Audio-Badges (4K, HDR10/DV, Atmos/5.1), Abspielen / Fortsetzen / Als gesehen markieren.
- **Einheitliche Suche (Plex + Seerr):** Ein Suchfeld liefert sowohl lokale Plex-Treffer (direkt abspielbar) als auch Seerr-Discovery-Ergebnisse (mit Status *Verfügbar* / *Angefragt* / *Wird geladen* / *Anfragen*).
- **Seerr Discovery & Request-Management:** Stöbern in Trending/Beliebt/Demnächst, Detailansicht mit Verfügbarkeitsstatus, direktes Auslösen von Requests (`POST /api/v1/request`), Übersicht eigener/offener Requests.

### C. Premium Playback Engine & Diagnostics
- **Plex Playback Decision:** Dynamische Auswertung von Direct Play, Direct Stream und Plex Transcoding anhand realer Fire-TV-/HDMI-Capabilities.
- **Audio & Video:** Zuverlässige Wiedergabe von H.264, HEVC, AV1, HDR10, Dolby Vision (Profile 5/8) sowie DD/DD+/Atmos (`E-AC-3 JOC`), 5.1/7.1 (TrueHD sofern Gen 2 + Signalweg bestätigt).
- **Player-Komfort:** Audio-Track-Auswahl, Untertitelauswahl (SRT/WebVTT/PGS), Untertitel-Synchronisation (Offset), Resume Playback, Timeline-Reporting (`/:/timeline`), Kapitelnavigation, Intro- & Outro-Skip (sofern Server Marker via Plex Pass liefert), Next-Episode-Übergang (Play Queue).
- **Playback-Diagnostics-Menü:** Live-Anzeige ausschließlich real gemessener Werte (Video-/Audiocodec, Auflösung, Bitrate, Untertitelformat, Wiedergabemodus Direct Play / Direct Stream / Transcode inkl. Grund, Buffering-Status, Dropped Frames, Server-Session-Infos).

---

## 2. Post-MVP (Version 1.1+ / Nachstabilisierung)

- **Benutzerprofile / Plex Home:** Umschaltung zwischen Haushaltsprofilen inkl. PIN-Schutz und profilspezifischem Seerr-Kontext.
- **Plex Universal Watchlist (`discover.provider.plex.tv`):** Bidirektionale Synchronisation mit Plex Cloud Watchlist.
- **Erweiterte Request-Optionen:** Auswahl von Qualitätsprofilen, Root Foldern und gezielten 4K-Instanzen beim Seerr-Request.
- **ASS/SSA-Erweiterung:** Optionaler Evaluierungszweig für natives `libass`-Rendering (nur falls Bedarf in der Mediathek hoch ist und 4K-HDR-Stabilität gewahrt bleibt).
- **Audio-Passthrough-Feintuning:** Falls Hardware-Tests auf Gen 2 / AVR zusätzliche Edge-Cases bei TrueHD oder DTS zeigen.

---

## 3. Geplante Homelab-Erweiterungen (Phase 6 – explizit nach MVP)

- **Radarr & Sonarr Status-Integration:** Detailstatus zu aktiven Downloads, Import-Queues und fehlgeschlagenen Releases (über dokumentierte APIs / gesicherten Zugriff).
- **Homelab-Server- & Netzwerk-Diagnose:** Erweiterte Übersicht zu Plex-Serverlast, aktiven Transcode-Streams (`/transcode/sessions`), Speicherplatz und LAN-Durchsatztest zum Stick.

---

## 4. Explizite Nicht-Ziele (Out of Scope)

- Keine Google-Play-Services-, Cast-SDK- oder Firebase-Abhängigkeiten.
- Kein Live-TV / DVR / Musik-Player / Foto-Viewer im MVP (Fokus liegt auf Filmen und Serien).
- Keine Offline-Downloads (Fire TV Stick ist ein stationärer TV-Streaming-Client mit begrenztem Flash-Speicher).
- Keine Smartphone-/Touch-Optimierung auf Kosten der Fernbedienungs-UX.
