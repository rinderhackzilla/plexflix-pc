# Entscheidungsregister (DECISIONS) – Plexflix

Dieses Register dokumentiert alle verbindlichen sowie offenen Architektur- und Produktentscheidungen.  
Konsolidierte Detail-ADRs: [docs/decisions/0002-consolidated-adrs.md](docs/decisions/0002-consolidated-adrs.md) (historischer Phase-1-Stand: [0001-phase1-open-decisions.md](docs/decisions/0001-phase1-open-decisions.md)).

---

## Festgelegte Entscheidungen (Accepted)

| ID | Datum | Entscheidung | Status | Quelle |
| :--- | :--- | :--- | :--- | :--- |
| **DEC-000** | 2026-11-27 | Phasenweiser Projektstart ohne ungenehmigte Homelab-/Systemeingriffe | **Accepted** | PO-Vorgabe |
| **DEC-001** | 2026-11-27 | Strikter Verzicht auf Google-Play-Service-Abhängigkeiten (kein GMS, kein Firebase) | **Accepted** | PO-Vorgabe |
| **DEC-002** | 2026-11-27 | Verbindlicher Produktname **Plexflix** (privater Arbeitstitel; keine offizielle Plex-Identität imitieren) | **Accepted** | PO Checkpoint M2/M3 |
| **DEC-003** | 2026-11-27 | Verbindliches Designkonzept **Design C – Velvet Gallery** (`#050507`, `#E11D48`, `#F59E0B`), ausgewogene 5-Zonen-Startseite & 5-Punkte-Navigation | **Accepted** | PO Checkpoint M2/M3 |
| **DEC-004** | 2026-11-27 | Primärhardware **Amazon Fire TV Stick 4K Max** (`192.168.250.104`) mit **Amazon Home Theater (2 × Echo Studio)**; 2 × Fire TV Stick 4K als spätere Erweiterung | **Accepted** | PO Checkpoint M2/M3 |
| **DESIGN-001** | 2026-11-29 | **Eigenständiges Velvet-Gallery-Design:** Keine Plex-Kopie; Weiterentwicklung mit großen Backdrops/Artworks, glowy Buttons, transparenter Sidebar auf Home & Fire-TV-Fokusoptimierung | **Accepted** | PO-Entscheidung (Backlog/Roadmap) |
| **SEARCH-001** | 2026-11-29 | **Gemeinsame Plex-/Seerr-Suche:** Vereinheitlichte Ergebnisliste mit klarer Statusunterscheidung & Deduplizierung; Seerr optional in Einstellungen aktivierbar; direkte Anfragen aus der Suche; Datenquellen technisch getrennt | **Accepted** | PO-Entscheidung (Backlog/Roadmap) |
| **THEMES-001** | 2026-11-29 | **Vorgefertigte Themes:** Mehrere vordefinierte Theme-Presets mit abgestimmten Haupt-/Akzentfarben (Velvet Gallery bleibt Standard; keine freie Farbkonfiguration als Primäransatz) | **Accepted** | PO-Entscheidung (Backlog/Roadmap) |
| **PLAY-006-ORDER** | 2026-12-01 | **Nächste Serienfolge streng chronologisch:** `PLAY-006` wählt immer die unmittelbar nächste chronologisch verfügbare Episode (`ratingKey` vorhanden, `availableInPlex`) in regulären Staffeln (`seasonNumber > 0`); der `watched`-Status wird ignoriert (kein Überspringen bereits gesehener Folgen). `Staffel 0` (Specials) bleibt von regulären Staffelübergängen getrennt. | **Accepted** | PO-Entscheidung (`PLAY-006`) |
| **ADR-001** | 2026-11-27 | Kompakter Modulschnitt mit 12 Gradle-Modulen + klaren Abhängigkeitsregeln | **Accepted** | Opus Review 01 |
| **ADR-002** | 2026-11-27 | Upstream AndroidX Media3 `1.5.1` (ohne eigene Player-Abstraktionsschicht; direkter Einsatz von `ExoPlayer` + `OkHttpDataSource` + `SurfaceView`) — **auf Fire TV Stick 4K Max für 1080p H.264 + E-AC-3 5.1 Direct Play real validiert** | **Accepted** | M6.1 Hardware-Spike |
| **ADR-003** | 2026-11-27 | Hybrider `PlaybackPlanner` (`DIRECT_PLAY` / `DIRECT_STREAM` / `TRANSCODE`) + `PlexPlaybackSession` (`:playback` nutzt `PlaybackBackend` aus `:domain`, Timeline-Reporting, ResumePolicy, Scrobble, Media3 Track-Auswahl & PMS `/status/sessions`-Verifikation) | **Accepted** (M6.2) | M6.1 / M6.2 / Opus Review 01 |
| **ADR-004** | 2026-11-27 | Natives `SurfaceView` für Videoausgabe + Velvet-Gallery-HUD, fokussierbare Timeline, Compose-Untertitel-Overlay, Audio-/Untertitel-Panel & Lifecycle-Pause (Display-Mode-/Framerate-Steuerung folgt in M6.3+) | **Accepted** (M6.2) | M6.1 / M6.2 / Opus Review 01 |
| **ADR-005** | 2026-11-27 | Transportsicherheit (`plex.direct` HTTPS-only für Tokens, TLSv1.3, OkHttp LAN-Policy ohne Trust-All) — **auf 4K Max gegen `192-168-250-69.00000000000000000000000000000000.plex.direct:32400` real validiert (HTTP-200)** | **Accepted** | Opus Review 01 / M4 / 4K Max Test |
| **ADR-006** | 2026-11-27 | Secret Storage via Android Keystore (AES-256-GCM) + DataStore (kein `security-crypto`); speichert auch Plex-Tokens & Ed25519-Geräteschlüssel (`Google Tink` ohne GMS) | **Accepted** | Opus Review 01 / M4 / 4K Max Test |
| **ADR-007** | 2026-11-27 | **Seerr-Auth:** **Plex-SSO** (`/api/v1/auth/plex`) als Standard; API-Key nur optional für administrative Sonderfälle | **Accepted** | PO Checkpoint M2/M3 |
| **ADR-008** | 2026-11-27 | Kein Room im MVP; PMS bleibt Quelle der Wahrheit; In-Memory-TTL + Coil-Disk-Cache | **Accepted** | Opus Review 01 |
| **ADR-009a** | 2026-11-27 | Medienidentität `MediaRef(serverId, ratingKey)` + `ExternalIds(tmdb, tvdb, imdb)` in `:domain` | **Accepted** | Opus Review 01 |
| **ADR-010** | 2026-11-27 | Zentraler Logger mit Header- & Query-Redaction + Ringpuffer; Diagnostics ohne Schätzwerte | **Accepted** | Opus Review 01 |
| **ADR-011** | 2026-11-27 | Compose + `androidx.tv:tv-material` + Foundation `LazyRow`/`LazyColumn` (kein `tv-foundation`) | **Accepted** | Opus Review 01 |
| **ADR-012** | 2026-11-27 | Hilt + KSP für Dependency Injection | **Accepted** | Opus Review 01 |
| **ADR-013** | 2026-11-27 | Vorläufiges `minSdk = 25` für spätere 4K-Erweiterbarkeit (Anhebung auf `28` prüfen, falls 4K Max dies erfordert – keine Qualitätskompromisse für ältere Sticks) | **Accepted** | Directive 02 / Checkpoint |

---

## Offene Entscheidungen / Opus-Gates vor Implementierung (Proposed)

| ID | Thema | Opus-Gate | Vorgeschlagene Richtung | Status |
| :--- | :--- | :--- | :--- | :--- |
| **ADR-009b** | Konkrete Plex↔Seerr Match- & Request-Strategie (`TMDB → ratingKey` & `POST /api/v1/request`) | 🔍 E2E-Abnahme offen | `Guid[]`-TMDB-Matching + Titel/Jahr-Fallback sowie echte Film-/Serien-Anfragen (`seasons: "all"`), In-Place-Statuswechsel & Duplikatschutz implementiert (`SEARCH-004`); Statuswechsel auf `Accepted` erst nach PO-Abnahme des realen Seerr-E2E-Tests | **Proposed** |

---

## Zurückgestellte Entscheidungen (Deferred)

| ID | Thema | Grund | Status |
| :--- | :--- | :--- | :--- |
| **ADR-014** | `libass`-Untertitel-Engine & Ausbau von ASS/SSA | CPU-Budget & Tunneled-Playback-Risiko; MVP nutzt Text-Extraktion / Burn-in-Option | **Deferred** |
