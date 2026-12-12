# ROADMAP.md – Entwicklungs-Roadmap & Meilenstein-Status – Plexflix

**Stand:** 2026-11-30 | **Code-Stand / Installierte Fire-TV-APK:** `31e47c0` (`192.168.250.104:5555`, Velvet Gallery 2.0 + Seerr Plex-SSO, `Guid[]`-Matching, Such-D-Pad-Fokus & TMDB-Cover verifiziert)  
**Verwandte Basisdokumente:** [FEATURE_BACKLOG.md](FEATURE_BACKLOG.md) · [DECISIONS.md](DECISIONS.md) · [ARCHITECTURE.md](ARCHITECTURE.md) · [PROJECT_GUIDELINES.md](PROJECT_GUIDELINES.md) · [ADR-Index](docs/decisions/0002-consolidated-adrs.md)

> [!IMPORTANT]
> Alle Meilensteine ab **M6.5** sind **Planungsvorschläge** und ausdrücklich **nicht freigegeben**. Die Umsetzung jedes Meilensteins startet erst nach expliziter Freigabe durch den Product Owner.

---

## 1. Meilenstein-Übersicht

| Meilenstein | Schwerpunkt | Enthaltene Arbeitspakete / Features | Status |
| :--- | :--- | :--- | :--- |
| **M0 – M3** | Fundament, Recherche, Velvet Gallery, 12-Modul-App | ADB-Inventur, ADRs (`0002`), Design C, Compose-TV-App, Keystore & NetworkPolicy | ✅ **Abgeschlossen** |
| **M4** | Produktive Plex-Integration | PIN-Auth (`plex.tv/link`), Server Discovery (`plex.direct` TLSv1.3), reale Mediatheken & Artwork | ✅ **Abgeschlossen** |
| **M6.1** | Erster realer Media3-Playback-Pfad | `PlaybackPlanner`, `PlexPlaybackSession`, `SurfaceView`, Direct Play auf Fire TV 4K Max | ✅ **Abgeschlossen** |
| **M6.2** | Player-Steuerung, Hardening, Serien/Anime & Mediatheken | HUD, Timeline/Scrubbing, Track-Panel, `SubtitleView` (PGS), `PlaybackLoadCoordinator`, HLS `DIRECT_STREAM`, HEVC-RExt-`TRANSCODE`, Startseiten-Aggregation & Mediatheken-Pinning | ✅ **Vollständig abgenommen** (`7ff277a`) |
| **M6.3** | Playback-Hardening (AP1–AP3) | AP1 Decoder-Fallback (`e5db963`), AP2 externe Sidecar-Untertitel (`990837b`), AP3 `ON_STOP`-Release / `ON_START`-Rebuild (`76fc891`) | ✅ **Vollständig abgenommen** *(AP1-Hardwareeinschränkung dokumentiert)* |
| **M6.4** | UX & Design Foundation (**Velvet Gallery 2.0**) | D0 Audit · D1 P0-Routing (`9c61d98`) · D2 Konzept & Prototyp (`210da16`) · **Native Design Implementation AP1–AP5 + Floating Navigation Island (`UX-007`)** · **Level-2 Library Home/Browse/Collections route foundation (`9e43be3`)** | 🟢 `UX-007` Floating Navigation Island & `LIBRARY-004` (Native Plex Collections) abgeschlossen |
| **M6.5** | Suche & Seerr | `SEARCH-002`, `SEARCH-003`, `SEARCH-004`, `DISC-001` | 🟡 **Teilweise umgesetzt:** `SEARCH-002` & `SEARCH-003` (inkl. `Guid[]` & TMDB-Cover) auf Fire TV verifiziert; echte Request-Abgabe (`SEARCH-004`), `DISC-001` & `ADR-009b`-Abschluss offen |
| **M6.6** | Detailseiten, Discovery & Mediatheken | `HOME-001`, `DISC-002`, `DETAIL-001`, `DETAIL-002`, `DETAIL-003`, `DETAIL-004`, `DETAIL-005` *(Ausbau Detailseiten)*, `LIBRARY-003`, `LIBRARY-004` | 🟡 **Teilweise umgesetzt:** `HOME-001` (Dynamic Trending Hero Slider), `DISC-002` (Personal Recommendations), `LIBRARY-003` (Library Sorting, Filtering & Alphabetical Navigation), `LIBRARY-004` (Native Plex Collections), `DETAIL-001`, `DETAIL-002`, `DETAIL-003` & `DETAIL-005` abgeschlossen; `DETAIL-004` (M6.9 Plex-native `/extras` + Media3-Pfad) implementiert, Live-Trailer-Wiedergabetest auf Fire TV verschoben bis PMS-Extras geladen sind |
| **M6.7** | Playback-Erweiterungen | `PLAY-001`, `PLAY-002`, `PLAY-003`, `PLAY-004`, `PLAY-005`, `PLAY-006` | 🟡 **Teilweise umgesetzt:** `PLAY-002` Phase 1 (Audio-Track-Metadaten, `PreferredAudioLanguage` & `TrackSelectionPanel`), `PLAY-003` (Skip Intro inkl. Auto-Fokus & `BACK`-Dismissal), `PLAY-004` (Skip Credits auf Fire TV verifiziert) und `PLAY-006` (Auto-Play Next Episode vollständig auf Fire TV verifiziert) abgeschlossen; `PLAY-005` (Videoqualität: Domain, Settings, Planner, Live-Switch & Player-UI) implementiert *(Fire-TV-Hardwaretest offen)*; Loudness Normalization (`PLAY-002` Phase 2) sowie `PLAY-001` offen |
| **M6.8** | Settings, Lokalisierung, Screensaver & Polish | `SETTINGS-001`, `DETAIL-006`, `SCREENSAVER-001`, `BRAND-001`-Abschluss, konsistente Einstellungs-Integration, Gesamt-QA & Regression | ⏳ **Geplant (gesperrt)** |
| **Post-M6.8** | Spätere System-/Flotten-Erweiterungen | 24p-Framerate-Switching (`ADR-004`), Dolby-Atmos-`E-AC-3 JOC`-Verifikation, MediaSession/CEC, 2 × Fire TV Stick 4K (`ADR-013`) | ⚪ **Zurückgestellt** |

---

## 2. Aktueller Detailstatus: M6.3 (abgenommen) & Velvet Gallery 2.0 (`769b962` verifiziert)

- **M6.3 AP1–AP3:** ✅ **Vom Product Owner vollständig abgenommen** (AP2 sichtbare & synchrone externe Untertitel bestanden, AP3 pausierte Rückkehr + `CENTER` & `0` aktive PMS-Sitzungen bestanden; AP1-Hardwareeinschränkung mangels realem Laufzeit-Decoderfehler-Medium bleibt dokumentiert; Details: [10-m6-3-implementation-plan.md](docs/testing/10-m6-3-implementation-plan.md)).
- **M6.4 / Velvet Gallery 2.0 (D0–D2 + AP1–AP5 + Floating Navigation Capsule, `769b962`):** 🟢 **Nativ in Jetpack Compose umgesetzt, 98/98 Unit-Tests grün und live auf Fire TV Stick 4K Max (`192.168.250.104:5555`) verifiziert** (Design-System mit lokalem Manrope/Inter, luftige Floating Glass Capsule mit originalem Plexflix-Logo, Floating Libraries Panel mit D1-Routing für alle 5 Mediatheken, neuer `HomeScreen`, `DETAIL-005`-Hero-Grundlage, DE/EN-Basis-Strings). Weitere Ausbaustufen (`SETTINGS-002` in D5 sowie M6.5–M6.8) bleiben bis zur expliziten PO-Freigabe gesperrt.

---

## 3. Abhängigkeitsgraph (M6.3 → M6.8)

```mermaid
flowchart LR
    M63["M6.3 Playback-Hardening<br/>(Abgenommen)"]
    M64["M6.4 Velvet Gallery 2.0<br/>(UX-001..006 · Floating Nav · THEMES-001)"]
    M65["M6.5 Suche & Seerr<br/>(SEARCH-002..004 · DISC-001 · ADR-007/009b)"]
    M66["M6.6 Detailseiten & Mediatheken<br/>(DETAIL-001..005 · DISC-002 · LIBRARY-003)"]
    M67["M6.7 Playback-Erweiterungen<br/>(PLAY-001..006)"]
    M68["M6.8 Settings & Polish<br/>(SETTINGS-001 · DETAIL-006 · SCREENSAVER-001)"]

    M63 --> M64
    M63 --> M67
    M64 --> M65
    M64 --> M66
    M65 --> M66
    M64 --> M68
    M65 --> M68
    M66 --> M68
    M67 --> M68
```

---

## 4. Technische Bewertung der Reihenfolge & Abhängigkeiten

Die vorgeschlagene Reihenfolge **M6.4 → M6.5 → M6.6 → M6.7 → M6.8** ist architektonisch **schlüssig und sinnvoll**:

1. **M6.4 zuerst (Design-, Fokus-, Scroll- & Theme-Basis):**
   - Die Umstellung von statischem `CinemaColors` auf eine `CompositionLocal`-Theme-Palette (`UX-005` / `THEMES-001`) sowie saubere Scroll-/Fokus- und Thumbnail-Regeln (`UX-003`, `UX-004`) bilden die Grundlage für alle neuen Screens in M6.5, M6.6 und M6.8 – so vermeiden wir doppelte UI-Nacharbeiten.
2. **M6.5 vor M6.6 (Seerr-Client & `ADR-009b` vor Detail-Discovery):**
   - `M6.5` löst das offene Architektur-Gate **`ADR-009b`** (TMDB ↔ Plex-`ratingKey`-Matching) und bringt die produktive Seerr-Anbindung (`ADR-007` Plex-SSO).
   - Genau diese Infrastruktur wird in `M6.6` für `DETAIL-001` (externe ähnliche Titel), `DETAIL-003` (Schauspieler-Biografien/TMDB-Personen) und `DISC-002` (Trending auf Home) wiederverwendet.
3. **M6.7 isoliert auf Playback (`:playback` / `:integrations:plex` / `:features:player`):**
   - `PLAY-002`, `PLAY-003` und `PLAY-004` erfordern gezielte Hardware-/PMS-Vorabprüfungen (Audio-DSP/Passthrough-Grenzen auf Fire OS 8 + Echo Studio; reale Verfügbarkeit von `includeMarkers=1` auf dem PMS). Eine Trennung von UI-/Seerr-Änderungen hält die Playback-Regression klein und sauber testbar.
4. **M6.8 am Ende (`SETTINGS-001`):**
   - Erst wenn alle neuen Konfigurationspunkte (Themes aus M6.4, Seerr-Toggle/Auth aus M6.5, Trailer-Autoplay aus M6.6, Audio & Auto-Skip aus M6.7) feststehen, lohnt sich der endgültige Umbau in die 7 Zielkategorien ohne wiederholte Umstrukturierung.

### Begründete Optimierungshinweise (ohne Änderung der Produktentscheidungen)
- **`PLAY-001` (Episodenkennzeichnung `SxxExx` im Fortsetzen-Button):** Technisch bereits heute mit minimalem Aufwand aus bestehenden Domain-Daten umsetzbar (`Season.seasonNumber` + `Episode.number`); könnte bei Wunsch des PO auch schon als Quick-Win vorgezogen werden, ohne M6.7 zu destabilisieren.
- **Technische Spikes vor M6.6 (`DETAIL-004` Trailer) und M6.7 (`PLAY-002..004`):** Vor Beginn von M6.6 bzw. M6.7 jeweils eine kurze, rein lesende Machbarkeitsprüfung auf dem realen PMS und Fire TV 4K Max einplanen (PMS-Extras vs. YouTube für Trailer; PMS-`includeMarkers=1` für Intro/Credits; Fire-OS-8-Audio-DSP-Grenzen), damit keine nicht verifizierten Versprechen ins UI gelangen.

---

## 5. Erfasste Wunschfeatures ohne Meilensteinzuordnung (2026-12-05)

Diese zehn Wunschfeatures des Product Owners sind in [FEATURE_BACKLOG.md §4](FEATURE_BACKLOG.md) erfasst. Sie sind **keinem Meilenstein zugeordnet** und **nicht freigegeben**; die Prioritäten sind Vorschläge.

| Bündel | Einträge | Vorgeschlagene Priorität | Vorbedingung |
| :--- | :--- | :--- | :--- |
| A – Requests-Präsentation | `REQ-003`, `UX-011`, `REQ-002`, `REQ-001` | P1 / P2 | Abdeckungsmatrix `REQ-003` |
| B – Sidebar-Material & Bewegung | `UX-013`, `UX-012` | P2 / P3 | PO-Entscheidung zu `UX-002` („ohne Slide-In“), Messung auf AFTKRT |
| C – Navigationskontinuität | `SEARCH-005`, `DISC-003` | P1 | Gemeinsames Restore-Muster |
| D – Home-IA | `HOME-002` | P2 | Designkonzept vor Umsetzung |
| E – Geräteleistung | `PERF-001` | P3 | Architektur-Spike (Machbarkeit unbelegt; Bezug `ADR-004` / `ADR-013`) |
| F – Layout-Konsistenz *(Nachtrag, UX-Bugfix)* | `UX-014` | P1 | Ursachenanalyse je Fläche; Rasterentscheidung durch Design/PO |
| G – Player-OSD & Playback-UX *(Nachtrag)* | `PLAY-007` (`.1`–`.4`, Eintrag in FEATURE_BACKLOG §3 D) | P2 gesamt, `.2` / `.3` P1-Kandidaten | PO-Entscheidungen E-P-1 bis E-P-8; Prüfung durch Playback Specialist und System Architect; fachlich Fortsetzung von M6.7 |

**Design-Durchlauf 2026-12-06** (Bericht `docs/design/06-design-system-implementation-pass.md`): Bündel G (`PLAY-007` Fassung 7.1) und Teile von Bündel A (`REQ-001` Requests-Logos, `REQ-002`/SE3 Requests-Serienseite, `REQ-003` Statusfarben) sind implementiert; Status und Meilensteinzuordnung bleiben beim Product Owner.

Vor der Zuordnung zu Meilensteinen ist die technische Prüfung durch den System Architect vorgesehen (FEATURE_BACKLOG §6). Hinweis: Die Designsystem-Bezeichnung „M5 Search Experience“ ist **nicht** Teil der Roadmap-Zählung M0–M6.8. Die Benennung klärt der Product Owner.
