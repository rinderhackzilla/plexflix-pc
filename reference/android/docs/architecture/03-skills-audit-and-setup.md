# Skills-Audit & Skill-Infrastruktur – Plexflix

**Stand:** 2026-11-27  
**Ziel:** Gezielte Erweiterung der Agent-Fähigkeiten ohne Redundanz, ohne Namenskollisionen und ohne Widerspruch zu den bestehenden Plexflix-ADRs.

---

## 1. Geprüfte externe Skill-Quellen

| Repository | Autor / Herkunft | Lizenz | Letzter Push (GitHub API) | Skills gesamt | Entscheidung | Begründung |
| :--- | :--- | :--- | :--- | :---: | :--- | :--- |
| `https://github.com/android/skills` | Google LLC (offiziell) | **Apache-2.0** | `2026-11-23` | 42 | **7 gezielt installiert** | Direkt auf `developer.android.com` und `SKILL.md`-Standard abgestimmt; hohe Relevanz für Testing, Compose Performance, Profiling, ANR, Security & CLI |
| `https://github.com/emilkowalski/skills` | Emil Kowalski | **MIT** | `2026-11-15` | 20 | **1 gezielt installiert (`emil-design-eng`)** | Starke Prinzipien für Animationen < 300 ms, UI-Polish & Before/After-Reviews; `apple-design` übersprungen (bereits global installiert) |
| `https://github.com/podo/design-agent-skills` | podo (Aggregator) | **MIT** | `2026-11-17` | 171 | **1 gezielt installiert (`building-components`)** | Saubere Composable-Component-API & Design-Token-Struktur; übrige Skills redundant zu globalen `frontend-design` / `impeccable` / `ui-ux-pro-max` |
| `https://github.com/PracticalSwan/agent-skills` | PracticalSwan (Aggregator) | **MIT** | `2026-11-16` | 251 | **Nicht installiert** | Allgemeiner Web-/Office-Aggregator; kein Mehrwert gegenüber globalem `frontend-design` und `android/skills` |

---

## 2. Installierte externe Skills (Speicherort: `.agents/skills/`)

| Skill-Name | Quelle | Lizenz | Nutzen für Plexflix | Speicherort |
| :--- | :--- | :--- | :--- | :--- |
| `android-cli` | `android/skills` (`devtools/android-cli`) | Apache-2.0 | APK-/SDK-/Emulator-CLI-Workflows (Hinweis: `android` Binary optional nachinstallierbar) | `.agents/skills/android-cli/SKILL.md` |
| `testing-setup` | `android/skills` (`testing/testing-setup`) | Apache-2.0 | Strukturierter Ausbau von Unit-, Compose-UI- & Integrationstests | `.agents/skills/testing-setup/SKILL.md` |
| `jetpack-compose-performance` | `android/skills` (`jetpack-compose/jetpack-compose-performance`) | Apache-2.0 | Recomposition-Minimierung & Frame-Drop-Diagnose auf 2-GB-RAM-Hardware | `.agents/skills/jetpack-compose-performance/SKILL.md` |
| `android-profiler` | `android/skills` (`profilers/android-profiler`) | Apache-2.0 | Perfetto-Traces, CPU/Heap/LMK-Analyse für Fire TV Stick 4K Max | `.agents/skills/android-profiler/SKILL.md` |
| `anr-audit-and-fix` | `android/skills` (`performance/anr-audit-and-fix`) | Apache-2.0 | Main-Thread-Blocking- & ANR-Audit (z. B. Netzwerk/Keystore/Media3) | `.agents/skills/anr-audit-and-fix/SKILL.md` |
| `android-intent-security` | `android/skills` (`security/android-intent-security`) | Apache-2.0 | Absicherung von `MainActivity` / Deep-Links / Debug-Intents | `.agents/skills/android-intent-security/SKILL.md` |
| `android-permissions-security` | `android/skills` (`security/android-permissions-security`) | Apache-2.0 | Manifest-, Exported- & Berechtigungs-Härtung | `.agents/skills/android-permissions-security/SKILL.md` |
| `emil-design-eng` | `emilkowalski/skills` (`skills/emil-design-eng`) | MIT | Hochwertige Interaktionsdetails, Timing & UI-Reviews | `.agents/skills/emil-design-eng/SKILL.md` |
| `building-components` | `podo/design-agent-skills` (`skills/building-components`) | MIT | Kompositionsfähige UI-Komponenten-APIs & Token-Disziplin | `.agents/skills/building-components/SKILL.md` |

*(Nicht installierte `android/skills`-Module wie `media3-cast-integration`, `leanback-to-compose-tv-migration`, `play-*`, `wear-*`, `cars-*` wurden bewusst ausgelassen, da Plexflix kein Cast, kein Leanback-Legacy und keine Google Play Services nutzt.)*

---

## 3. Projektspezifische Plexflix-Skills (Speicherort: `.agents/skills/`)

| Skill-Name | Rolle | Kerninhalt | Speicherort |
| :--- | :--- | :--- | :--- |
| **`plexflix-tv-design`** | Senior TV Product Designer & Art Director | Velvet Gallery, 10-Foot-UI, D-Pad-Fokus, 5 Hauptbereiche, Trennung Einstellungen/Diagnose, 1920×1080-Screenshot-Prüfung | `.agents/skills/plexflix-tv-design/SKILL.md` |
| **`plexflix-android-engineering`** | Senior Android Engineer | 12-Modul-Grenzen, kein Room, kein GMS, Keystore+DataStore, NetworkPolicy, SMB-Build-Workflow & ADB-Deploy | `.agents/skills/plexflix-android-engineering/SKILL.md` |
| **`plexflix-media-playback`** | Senior Android Media Engineer | `AFTKRT`-Spezifikation, Echo-Studio-Audio-Dreiteilung, keine Player-Abstraktion über Media3, Hybrid-Planner, Opus-Gates | `.agents/skills/plexflix-media-playback/SKILL.md` |

---

## 4. Kompatibilitätsprüfung mit Antigravity & bestehendem Projekt

- **Discovery & Format:** Alle 12 Skills unter `.agents/skills/<name>/SKILL.md` folgen exakt dem Antigravity-Standard (`agy-customizations/docs/skills.md`) mit gültigem YAML-Frontmatter (`name`, `description`).
- **Keine Namenskollisionen:** Bereits global unter `C:\Users\example-user\.gemini\config\skills\` vorhandene Skills (`apple-design`, `design-taste-frontend`, `frontend-design`, `frontend-design-audit`, `impeccable`, `ui-ux-pro-max`) wurden bewusst nicht dupliziert.
- **Zentrale Projektanweisung (`GEMINI.md`):** Liegt im Repo-Root unter `24 KB` und definiert die verbindliche Konfliktlösungs-Hierarchie (`DECISIONS.md` / `GEMINI.md` > `plexflix-*` > externe Skills > globale Skills).
- **Widerspruchsfreiheit:** Alle ADRs (`DEC-000`–`DEC-004`, `ADR-001`–`ADR-014`) bleiben unangetastet; kein App-Code wurde verändert.

---

## 5. Offene Punkte

1. **Android CLI Binary (`android`):** Der Skill `android-cli` ist installiert; das CLI-Tool selbst (bzw. das optionale Antigravity-Marketplace-Plugin `Android CLI`) ist noch nicht auf Windows installiert und wird erst bei Bedarf nach PO-Freigabe eingerichtet.
2. **Design- & Netzwerk-Entscheidungen:** Die vorherigen offenen Punkte (Auswahl zwischen Designvariante A / B / C und Angabe der lokalen PMS-Adresse + Port für den finalen `ADR-005`-Test) bleiben unverändert bestehen.
