# PROJECT_CONTEXT – Plexflix

**Letzte Aktualisierung:** 2026-11-27 (PO Checkpoint M2/M3)  
**Aktueller Meilenstein:** M2 (Design Concept Velvet Gallery) & M3 (Native Base)

---

## 1. Produktidentität & verbindliche Entscheidungen

- **Produktname:** **Plexflix** (privater Arbeitstitel; keine offizielle Plex-Partnerschaft oder Client-Identität imitieren).
- **Primäre Zielhardware (aktueller Umfang):** **Amazon Fire TV Stick 4K Max** (`FIRETV_4K_MAX`, ADB-IP `192.168.250.104`). Zwei weitere *Amazon Fire TV Stick 4K* bleiben architektonisch vorgesehen, sind aber aktuell kein Implementierungs- oder Testumfang.
- **Audio-Setup:** **Amazon Home Theater mit zwei Echo Studio als Stereopaar** (WLAN-Audioübertragung). Fokus auf Dolby Digital Plus und Dolby Atmos über DD+ (`E-AC-3 JOC`), strikt getrennt nach Fire-TV-Fähigkeit, Home-Theater-Weitergabe und PMS-Transcoding-Bedarf.
- **Verbindliches Design:** **Design C – Velvet Gallery** (`#050507` OLED-Schwarz, `#E11D48` Crimson, `#F59E0B` Amber), ausgewogene 5-Bereiche-Startseite, 5-Punkte-Navigation (`Home`, `Meine Bibliothek`, `Entdecken`, `Suche`, `Einstellungen`), ~1,5 s Splash-Konzept.
- **Seerr-Auth (`ADR-007`):** **Plex-SSO** als Standard (API-Key nur optional für administrative Sonderfälle).

---

## 2. Konsolidierte Architektur (Opus Review 01)

- **12 Gradle-Module:** `:app`, `:core:common`, `:core:designsystem`, `:domain`, `:data`, `:integrations:plex`, `:integrations:seerr`, `:playback`, `:features:browse`, `:features:discover`, `:features:player`, `:features:settings`.
- **Leitplanken:** Kein Room im MVP (`ADR-008`), keine Player-Abstraktionsschicht über Media3 (`ADR-002`), `MediaRef` + `ExternalIds` (`ADR-009`), Keystore AES-256-GCM + DataStore (`ADR-006`), Header-/Query-Redaction (`ADR-010`), Foundation `LazyRow`/`LazyColumn` (`ADR-011`), kein GMS.

---

## 3. Verifizierte Hardware-Daten (`FIRETV_4K_MAX`) & offene Gates

- **Per ADB inventarisiert (2026-11-27):** `AFTKRT` (Fire TV Stick 4K Max 2nd Gen, `karat`, `mt8696`, `armeabi-v7a`, `Fire OS 8.1.8.6`, Android 11 / API 30, 4K@60Hz inkl. 23.976 Hz, ~1,63 GiB RAM).
- **Wichtiger Real-Befund:** Aktuell angeschlossener TV meldet `HdrCapabilities [2, 3, 4]` (HDR10, HLG, HDR10+ – **kein** Dolby Vision). Hardware-Decoder für AVC/HEVC/AV1/VP9/DV sind am Stick vorhanden; AudioFlinger zeigt `E-AC-3` (6ch) und `avls_out`.
- **Vor Plex-Integration (`ADR-005`):** `plex.direct` DNS- und Zertifikatsprüfung auf dem realen 4K Max.
- **Vor Playback Engine (`ADR-002`, `ADR-003`, `ADR-004`):** Media3-Hardware-Spike auf `FIRETV_4K_MAX` (H.264, HEVC, HDR10, DV P8, DD+, DD+ Atmos über 2 × Echo Studio).
