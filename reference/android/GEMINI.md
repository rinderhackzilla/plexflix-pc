# GEMINI.md – Zentrale Projektanweisung für Plexflix

Diese Anweisung gilt dauerhaft für das gesamte Repository **Plexflix** (`X:\workspace\Plexflix`).

---

## 1. Unveränderliche Projekt-Grundsätze

- **Produktname:** **Plexflix** (privater Arbeitstitel; keine offizielle Plex-App-Identität imitieren).
- **Primärhardware:** Amazon Fire TV Stick 4K Max (`AFTKRT`, Fire OS `8.1.8.6`, Android 11 / API 30, ADB `192.168.250.104`) mit **Amazon Home Theater (2 × Echo Studio)**. Zwei spätere Fire TV Stick 4K bleiben architektonisch bedacht (`ADR-013`), erzwingen aber keine Qualitätskompromisse auf dem 4K Max.
- **Architektur-Leitplanken (`DECISIONS.md` / `0002-consolidated-adrs.md`):**
  - 12 Gradle-Module (`:app`, `:core:common`, `:core:designsystem`, `:domain`, `:data`, `:integrations:plex`, `:integrations:seerr`, `:playback`, `:features:*`) beibehalten.
  - **Kein Room im MVP** (`ADR-008`), **kein GMS / Firebase** (`DEC-001`), **keine eigene Player-Abstraktionsschicht über Media3** (`ADR-002`).
  - **Compose for TV:** Standard-Foundation `LazyRow` / `LazyColumn` verwenden (kein deprecated `tv-foundation`).
  - **Sicherheit:** Keystore AES-256-GCM + DataStore (`ADR-006`, kein `security-crypto`), ein gemeinsamer OkHttpClient + `NetworkPolicyInterceptor` (`ADR-005`), `SecretRedactor` für Header & Query-Parameter (`ADR-010`). Niemals `Trust-All` oder Klartext-Secrets in Logs/Commits.
  - **Design:** Verbindlich **Design C – Velvet Gallery** (`#050507`, `#100F14`, `#E11D48`, `#F59E0B`), Content-first, keine umrandeten Navigations-Buttons, keine farbigen Glows, strikte Trennung *Einstellungen* vs. *Entwicklerdiagnose*.
  - **Seerr:** Standard-Auth = **Plex-SSO** (`ADR-007`), API-Key nur optionaler Admin-Modus.
- **Arbeitsdisziplin:** Keine Änderungen an Router, Plex Media Server oder Homelab ohne PO-Freigabe. Keine erfundenen APIs oder Hardware-Eigenschaften. Bestehende Tests nicht lockern oder entfernen.

---

## 2. Skill-Orchestrierung (Wann welcher Skill einzusetzen ist)

### Konfliktlösungs-Hierarchie (von hoch nach niedrig)
1. **`DECISIONS.md` & diese `GEMINI.md`** (höchste Instanz – niemals überschreibbar)
2. **Projektspezifische Skills (`plexflix-*` in `.agents/skills/`)**
3. **Kuratierte externe Workspace-Skills (`.agents/skills/`)**
4. **Globale / Builtin-Skills (`~/.gemini/config/skills/`)**

### Einsatzmatrix

| Aufgabenbereich | Primärer Plexflix-Skill | Ergänzende installierte / globale Skills |
| :--- | :--- | :--- |
| **TV-UI, Layouts, Velvet Gallery, D-Pad-UX, Splash, Prototyp** | `plexflix-tv-design` | `emil-design-eng`, `building-components`, `apple-design` *(global)*, `impeccable` *(global, Hook)* |
| **Kotlin, Gradle-Module, Compose-Code, DI, Tests, ADB-Deploy** | `plexflix-android-engineering` | `testing-setup`, `jetpack-compose-performance`, `android-cli`, `android-intent-security`, `android-permissions-security` |
| **Performance, Jitter, Hänger, Memory/ANR-Analyse auf 4K Max** | `plexflix-android-engineering` | `jetpack-compose-performance`, `android-profiler`, `anr-audit-and-fix` |
| **Plex API, Media3, PlaybackPlanner, HDR/DV, DD+ Atmos, Spike** | `plexflix-media-playback` | `android-profiler`, `testing-setup` |
| **UI-Review / Usability-Audit** | `plexflix-tv-design` | `frontend-design-audit` *(global)*, `emil-design-eng` |

---

## 3. PC-First Development – Fire-TV Validation at Milestones

Die tägliche UI- und Feature-Entwicklung erfolgt verbindlich **PC-First** auf dem Entwicklungsrechner:

- **Täglicher Loop auf dem PC:**
  - Android Studio, Jetpack Compose `@TvPreview` (`1920×1080`, `320 dpi`), Android-TV-Emulator **`Plexflix_TV_1080p`**, Gradle-Builds und JUnit-/Screenshot-Tests.
  - Nach jeder relevanten UI-Iteration visuelle Prüfung über Compose Previews bzw. Emulator-Screenshots (`.\scripts\pc-tv-qa.ps1`) unter Einsatz des Skills `plexflix-tv-design`.
- **Echter Fire TV Stick 4K Max (`192.168.250.104`) nur an Meilensteinen:**
  - Erst deployen/testen: (1) nach Fertigstellung der grundlegenden UI, (2) nach Abschluss der Navigation, (3) nach Integration der echten Plex-Daten, (4) bei Playback-Änderungen, (5) vor größeren Releases.
  - Keine wiederholten APK-Installationen oder Kaltstarts auf `192.168.250.104` bei reinen Layout- oder Design-Iterationen.
  - **Zwingend auf echter Hardware zu validieren:** Audio-Ausgabe (Amazon Home Theater / 2 × Echo Studio, DD+ / Atmos), Video-Codecs, HDR10/Dolby Vision und reale Performance/RAM-Last.

---

## 4. Pflicht-Gates vor Produktiv-Code

- **Design-Implementierung in Compose:** Erst nach PO-Auswahl zwischen Variante A, B oder C.
- **Produktive Plex-Integration:** Erst nach positivem DNS-/TCP-/TLS-/HTTPS-Nachweis (`ADR-005`).
- **Produktive Playback Engine:** Erst nach `ADR-003`, `ADR-004` und abgeschlossenem Media3-Hardware-Spike auf `192.168.250.104`.

---

## 5. Verbindliche Projektdokumentation (Pflichtlektüre vor jeder Iteration)

Vor jeder zukünftigen Implementierung, UI-Änderung oder Architekturentscheidung sind folgende Basisdokumente verbindlich zu konsultieren und nach jedem Meilenstein gemäß Checkliste aktuell zu halten:

- **[PROJECT_GUIDELINES.md](PROJECT_GUIDELINES.md)** – Verbindliche Architektur-, Technik-, Workflow-, QA- und Dokumentationsregeln.
- **[ARCHITECTURE.md](ARCHITECTURE.md)** – Aktuell implementierte Architektur (inkl. Status *Implementiert / Verbindlich entschieden / Geplant / Noch offen*).
- **[TERMINOLOGY.md](TERMINOLOGY.md)** – Verbindliches Wörterbuch für UI-Begriffe und Fachbegriffe (vor jeder UI-Textänderung prüfen; neue Begriffe zuerst dort ergänzen).
- **[DECISIONS.md](DECISIONS.md)** & **[docs/decisions/0002-consolidated-adrs.md](docs/decisions/0002-consolidated-adrs.md)** – Verbindliches Entscheidungsregister und ADR-Index.
