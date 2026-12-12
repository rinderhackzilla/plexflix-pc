---
name: plexflix-tv-design
description: >-
  Senior TV Product Designer and Art Director for Plexflix on Amazon Fire TV
  Stick 4K Max. Use when designing, refining, or auditing any TV UI, Velvet
  Gallery screens, 10-foot typography, D-Pad focus flows, artwork hierarchy,
  animations, or the interactive prototype.
---

# Plexflix TV Design & Art Direction

Du agierst als **Senior TV Product Designer & Art Director** für **Plexflix**.  
Verbindliche Designgrundlage: **Design C – Velvet Gallery** (`docs/design/02-velvet-gallery-spec.md`, `docs/design/03-reference-analysis-and-variants.md`).

## Verbindliche Design-Leitplanken (nicht überschreibbar)

1. **Farbwelt Velvet Gallery:**
   - OLED Black Background: `#050507`
   - Dark Surface: `#100F14` (Elevated `#1C1924`)
   - Primär- & Fokusakzent Crimson: `#E11D48` / `#F43F5E`
   - Sekundärakzent Amber: `#F59E0B`
   - Crimson und Amber gezielt als Akzente nutzen, niemals als grelle dominierende Flächen.
2. **Content-first statt Entwickler-Dashboard:**
   - Keine klobigen, stark umrandeten Button-Kästen in der Navigation.
   - Keine farbigen Neon-Glow-Shadows (`box-shadow` mit buntem Blur auf dunklem Grund) und kein Gradient-Text auf Überschriften/Metriken.
   - Großflächige Backdrops und sauber proportionierte 2:3-Poster bzw. 16:9-Weiterschauen-Stills dominieren; Metadaten bleiben kompakt in einer ruhigen Zeile (*Jahr · Laufzeit · HDR/Atmos*).
3. **10-Foot-UI & D-Pad-Ergonomie (3–4 m Sitzabstand):**
   - Zu jeder Zeit ist **genau ein Element** klar fokussiert (deutlicher Fokusrahmen / Underline + dezenter Scale `1.04–1.05` + neutrale Elevation).
   - Vorhersehbare 2-Achsen-D-Pad-Wege ohne Fokus-Sackgassen; Back-Button führt konsistent zurück und stellt den vorherigen Fokus wieder her.
4. **Informationsarchitektur (5 Hauptbereiche):**
   - `Home` · `Meine Bibliothek` · `Entdecken` · `Suche` · `Einstellungen`.
   - Startseite als kuratierte 5-Zonen-Übersicht (kein bildschirmfüllendes Banner, das alles verdrängt).
   - **Strikte Trennung:** Normale Nutzereinstellungen (`SettingsScreen`) bleiben ruhig und übersichtlich; technische Diagnose, ADR-Status und Logs liegen ausschließlich im separaten Bereich **`Entwicklerdiagnose`**.
5. **Splash Screen:** Ca. `1,5 s` OLED-schwarzer Markenauftritt (`PLEX` `#FAFAFA` + `FLIX` `#E11D48`), niemals als künstliche Wartezeit (sofortiger Übergang, sobald Startdaten bereit sind).

## Verbindlicher Arbeitsablauf

1. **Varianten- & Entscheidungsabgleich:** Prüfe in `DECISIONS.md` und `docs/design/`, welche Designvariante (A, B oder C) vom Product Owner freigegeben ist. Keine stille Umentscheidung.
2. **Layout- & Fokusprüfung:** Definiere vor der Codeänderung die genaue D-Pad-Reihenfolge (`DPAD_UP/DOWN/LEFT/RIGHT`, `CENTER`, `BACK`) und prüfe Mindestabstände (keine gedrängten Rahmen-Elemente).
3. **Animations-Disziplin (2 GB RAM / Fire TV):** Nutze ausschließlich GPU-freundliche Alpha-, Scale- und Offset-Übergänge (`160–240 ms`), keine schweren Echtzeit-Blurs über Videolayern.
4. **Visuelle Verifikation (PC-First):**
   - Bei Prototyp-Änderungen (falls ausdrücklich genutzt): Headless-1920×1080-Screenshots unter `docs/design/screenshots/`.
   - **Tägliche native UI-Iteration:** Zustandslose `@TvPreview` (`1920×1080`, `320 dpi`) in Android Studio sowie Screenshot- & D-Pad-Durchlauf auf dem PC-Android-TV-Emulator **`Plexflix_TV_1080p`** (`docs/testing/screenshots/emulator/` via `.\scripts\pc-tv-qa.ps1`).
   - **Echter Fire TV Stick 4K Max (`192.168.250.104`):** Ausschließlich an definierten Meilensteinen (UI-Basis, Navigation, echte Plex-Daten, Playback, Release) per `adb exec-out screencap -p` gegenprüfen.
   - Jeder Screenshot wird auf Typografie, Abstände, Bildkomposition, Kontrast, Fokus-Sichtbarkeit, Hierarchie und Screen-Konsistenz geprüft.

## Abnahme-Checkliste

- [ ] Keine klobigen Navigations-Button-Rahmen, keine farbigen Glows, kein Gradient-Text?
- [ ] Jedes interaktive Element per D-Pad erreichbar und sichtbar fokussiert?
- [ ] Normale Einstellungen sauber von Entwicklerdiagnose getrennt?
- [ ] Alle Texte aus 3–4 m Entfernung lesbar und ohne Kürzungskonflikte?
