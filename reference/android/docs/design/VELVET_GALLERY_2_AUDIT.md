# Velvet Gallery 2.0 – Vollständiges Design-, UX- & Navigations-Audit (D0)

**Stand:** 2026-11-29 | **D1-Code-Commit auf `main`:** `9c61d98` *(verifiziert auf Fire TV Stick 4K Max)*  
**Installierte Fire-TV-APK (`192.168.250.104:5555`):** `9c61d98` (`versionName=0.1.0-m3`, `lastUpdateTime=2026-11-29 22:57:44`)  
**Status M6.4 / Velvet Gallery 2.0:** Historischer M6.4-Erstversuch (`95f0c92`/`423df03`) vom PO abgelehnt → **D0 Audit abgeschlossen** → **D1 (P0 Sidebar, Routing & Mediatheken) umgesetzt & auf Fire TV verifiziert (`9c61d98`)** → **D2 Designkonzept & visueller Prototyp erstellt (Umsetzung D2/D3 gesperrt bis PO-Freigabe)**.

Verbindliche Grundlagen: [PROJECT_GUIDELINES.md](../../PROJECT_GUIDELINES.md) · [ARCHITECTURE.md](../../ARCHITECTURE.md) · [TERMINOLOGY.md](../../TERMINOLOGY.md) · [DECISIONS.md](../../DECISIONS.md) · [ADR-Index](../decisions/0002-consolidated-adrs.md) · [FEATURE_BACKLOG.md](../../FEATURE_BACKLOG.md) · [ROADMAP.md](../../ROADMAP.md)

---

## 1. Tatsächliche Ursachen der festgestellten Probleme (Root-Cause-Analyse)

| Priorität | Problem | Nachgewiesene technische Ursache im Code / auf dem Fire TV | Nachweisart |
| :--- | :--- | :--- | :--- |
| **P0** | **Mediatheken in Sidebar öffnen falsche Inhalte** | In `MainActivity.kt:559-567` nutzt `navigateTopLevel()` `popUpTo(...) { saveState = true }`, `launchSingleTop = true` und `restoreState = true`. Alle Mediatheken teilen sich jedoch dieselbe parametrisierte Route `library_section/{sectionId}`. Jetpack Navigation Compose schlüsselt `saveState`/`restoreState`/`launchSingleTop` nach der Destination-ID (nicht nach dem Argument `sectionId`). Sobald eine Mediathek (`4K`) geöffnet ist, bleibt jeder Klick auf `Filme`, `Anime`, `Serien` oder `Musik` auf `4K` hängen. | **Codeanalyse + Live-Fire-TV-Nachweis** |
| **P0** | **Sidebar schließt sich nach Mediathek-Auswahl nicht zuverlässig / Fokusverlust** | `LibrarySectionScreen` hängt `firstFocusRequester` erst an `PosterCard(index == 0)`, sobald die PMS-Antwort eintrifft (`items.isNotEmpty()`). `MainActivity` wartet nach Navigation pauschal nur `80 ms` (`LaunchedEffect`). Während des Ladens ist kein fokussierbares Element vorhanden → `requestFocus()` schlägt fehl, Fokus springt zurück oder geht verloren. | **Codeanalyse + Live-Fire-TV-Nachweis** |
| **P0** | **Musik-Mediathek liefert in `LibrarySectionScreen` immer leere Ansicht** | `PlexMediaApi.executeMetadataList()` (Zeile 301) filtert hart auf `it.type in setOf("movie", "show", "episode", "season")`. Musik-Sektionen (`type = "artist"`) werden dadurch komplett verworfen, ohne klaren Hinweis im UI. | **Codeanalyse** |
| **P1** | **Aggressive / unästhetische Glow-Buttons** | `CinemaPillButton` in `CinemaComponents.kt:305-315` nutzt `Modifier.shadow(elevation = 14.dp, ambientColor = glowAccent, spotColor = glowAccent)`. Auf Android 11 / Fire OS 8 rendert dies einen matschigen, harten Oval-Schlagschatten statt einer ruhigen, präzisen TV-Fokusmarkierung. **Wird verworfen.** | **Codeanalyse + PO-Abnahmeverweigerung** |
| **P1** | **Theme-Wechsel kaum sichtbar / inkonsistent** | (1) Alle 4 Presets in `PlexCinemaTheme.kt` haben fast identische Near-Black-Hintergründe (`#050507`, `#05070B`, `#040807`, `#07050A`), sodass nur kleine Akzente wechseln. (2) **10 fest codierte `Color(0x...)`-Werte** in `PlexPlayerScreen.kt` (7×) und `PlexConnectScreen.kt` (3×) umgehen `LocalCinemaPalette`. (3) Der Umschalter in `SettingsScreen` liegt unterhalb der 5 `MEDIATHEKEN VERWALTEN`-Zeilen (unterhalb des Fold) und bietet keine sofortige visuelle Vorschau der Presets. | **Codeanalyse (grep)** |
| **P1** | **Scroll- und Fokusverhalten unzuverlässig** | `HomeScreenContent` und `DetailHeroSection` rufen `animateScrollToItem(0)` nur über `onFocusChanged` am Hero-CTA auf. Ist der Hero in der `LazyColumn` aus dem Viewport gescrollt und recycelt, findet `DPAD_UP` aus der obersten sichtbaren Reihe den Hero-CTA teilweise nicht zuverlässig bzw. verliert den Fokus oder scrollt nur halb zurück. | **Codeanalyse + Live-Fire-TV-Test** |
| **P1** | **Thumbnail-Darstellung & Raster-Proportionen unbefriedigend** | (1) In `LibrarySectionScreen` hat `LazyVerticalGrid(GridCells.Adaptive(148.dp))` Zellen von ~`168 dp`, `PosterCard` erzwingt aber intern `.width(136.dp)` → ungleichmäßige Abstände. (2) `ContinueWatchingCard` nutzt `ContentScale.Crop` auch dann, wenn für einen Titel nur ein hochkantiges `2:3`-Poster vorliegt (`backdropUrl ?: posterUrl`) → extreme Ausschnittvergrößerung. (3) Fokus-Skalierung der gesamten `Column` inkl. Text wirkt unruhig. | **Codeanalyse** |
| **P2** | **Fire-TV-Launcher-Kachel nicht visuell verifiziert** | `ic_launcher_foreground.xml` (16 % Inset) und `tv_banner_plexflix.png` (`640×360`) existieren im APK, wurden aber bisher nicht visuell im Fire-OS-8-Launcher-Menü geprüft (insbesondere App-Kachel vs. Banner-Darstellung auf `AFTKRT`). | **ADB-Inventur / Visuell offen** |

---

## 2. AP0 – Vollständiges Design-Audit (16 Bereiche)

Bewertungsskala: **1 (mangelhaft)** bis **5 (sehr gut)**

| Bereich | Visuelle Qualität | Konsistenz | D-Pad-Bedienung | TV-Lesbarkeit | Performance | Wiederverwendbarkeit | Urteil |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **1. Farben & Palette** | 3 | 2 | — | 4 | 5 | 3 | **Überarbeiten** (hardcoded Farben beseitigen, Presets deutlich unterscheiden) |
| **2. Typography** | 3 | 2 | — | 3 | 5 | 2 | **Überarbeiten** (feste `sp`-Werte verstreut statt zentraler Tokens; 10–12 sp teils zu klein für 3–4 m) |
| **3. Shapes & Rundungen** | 3 | 2 | — | — | 5 | 2 | **Überarbeiten** (gemischte `8dp`/`9dp`/`10dp`/`12dp`/`CircleShape` ohne zentrale `CinemaShapes`) |
| **4. Spacing & Layout** | 3 | 2 | 3 | 3 | 5 | 2 | **Überarbeiten** (keine zentralen `CinemaSpacing`-Tokens; inkonsistente Ränder `32dp`/`36dp`/`92dp`) |
| **5. Cards & Poster** | 2 | 2 | 3 | 3 | 4 | 3 | **Vollständig neu gestalten** (Raster-Breite, 16:9-Fallback, ruhige Bild-Fokussierung ohne Text-Zittern) |
| **6. Hero-Bereiche** | 3 | 3 | 2 | 3 | 4 | 3 | **Überarbeiten** (größere cineastische Bühne, klarere Metadaten-Hierarchie, sicheres Scroll-to-Top) |
| **7. Buttons (`CinemaPillButton`)** | 1 | 3 | 3 | 3 | 3 | 3 | **Vollständig neu gestalten** (matschigen `shadow`-Glow verwerfen, klares Fokus-/Aktiv-Konzept) |
| **8. Fokuszustände** | 2 | 2 | 2 | 3 | 4 | 2 | **Vollständig neu gestalten** (einheitliches Fokus-System für Fokus vs. Auswahl vs. Aktivierung) |
| **9. Animationen** | 3 | 3 | 3 | — | 4 | 3 | **Überarbeiten** (knackige `140–180 ms`-Übergänge ohne unnötige Skalierung von Textblöcken) |
| **10. Sidebar (`PlezySidebar`)** | 3 | 3 | 1 | 3 | 4 | 3 | **Vollständig neu gestalten** (P0-Routing-Fix, deterministisches Schließen, sauberer Fokus-Handover) |
| **11. Startseite (`HomeScreen`)** | 3 | 3 | 2 | 3 | 4 | 3 | **Überarbeiten** (Hero-Präsenz, nahtlose transparente Sidebar, stabiles Scroll-to-Top) |
| **12. Bibliotheksseiten (`LibrarySectionScreen`)** | 2 | 2 | 1 | 3 | 4 | 2 | **Vollständig neu gestalten** (Routing-Fix, gleichmäßiges Raster, sauberer Lade-Fokus, Musik-Hinweis) |
| **13. Film- & Seriendetails** | 3 | 3 | 2 | 3 | 4 | 3 | **Überarbeiten** (Scroll-to-Top, Episoden-Fortschritt klarer, einheitliche `BESETZUNG`-Terminologie) |
| **14. Player-Oberfläche (`PlexPlayerScreen`)** | 4 | 3 | 4 | 4 | 5 | 3 | **Beibehalten / leicht überarbeiten** (funktional stark aus M6.2/M6.3; 7 hardcoded `Color(0x...)` auf Tokens umstellen) |
| **15. Settings (`SettingsScreen`)** | 3 | 3 | 3 | 3 | 5 | 3 | **Überarbeiten** (Theme-Preset-Auswahl sichtbarer & verständlicher; Vollumbau bleibt in M6.8) |
| **16. Theme-Presets (`PlexCinemaTheme`)** | 2 | 2 | 3 | 3 | 5 | 3 | **Überarbeiten** (spürbare, dennoch edle Preset-Differenzierung; alle Screens an Tokens anbinden) |

---

## 3. AP1 – Sidebar & Navigation (Priorität P0) – Live-Routing-Matrix

### Vollständiger untersuchter Codepfad
`PlexAuthRepositoryImpl.sessionState.libraries (PlexLibrarySection)` → `MainActivity` (`filterPinnedLibraries`) → `PlezySidebar` (`items(key = "sidebar_lib_${it.id}")`) → `onSelectLibrary(section)` → `MainActivity.navigateTopLevel("library_section/${section.id}")` → `NavHost(route = "library_section/{sectionId}")` → `LibrarySectionScreen(sectionId, sectionTitle)` → `BrowseViewModel.loadSection(sectionId)` → `PlexMediaRepositoryImpl.getLibrarySectionItems(sectionId)`.

### Live-Routing-Matrix – Vorher (D0, `423df03`) vs. Nachher (D1, `9c61d98` auf Fire TV Stick 4K Max `192.168.250.104:5555`)

| Mediatheksname | PMS-Typ | Erwartete Route | Vorher (D0, `423df03`) | Nachher (D1, `9c61d98` – Live-ADB `2026-11-29`) | Sidebar nach Klick | Ergebnis D1 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`4K`** | `movie` | `library_section/{id_4k}` | `4K` (`12 Einträge`) | **`4K` (`12 Einträge`**: *Avengers: Infinity War*, *Harry Potter* …) | **Geschlossen** (`SIDEBAR_OPEN=False`) | ✅ **BESTANDEN** |
| **`Filme`** | `movie` | `library_section/{id_filme}` | ❌ Hängt auf `4K` | **`Filme` (`80 Einträge`**: *00 Schneider*, *2 Fast 2 Furious*, *2 Guns* …) | **Geschlossen** (`SIDEBAR_OPEN=False`) | ✅ **BESTANDEN** |
| **`Anime`** | `show` | `library_section/{id_anime}` | ❌ Hängt auf `4K` | **`Anime` (`26 Einträge`**: *Classroom of the Elite*, *Cyberpunk: Edgerunners*, *Death Note* …) | **Geschlossen** (`SIDEBAR_OPEN=False`) | ✅ **BESTANDEN** |
| **`Serien`** | `show` | `library_section/{id_serien}` | ❌ Hängt auf `4K` | **`Serien` (`80 Einträge`**: *The Acolyte*, *Adolescence*, *After Life* …) | **Geschlossen** (`SIDEBAR_OPEN=False`) | ✅ **BESTANDEN** |
| **`Musik`** | `artist` | `library_section/{id_musik}` | ❌ Hängt auf `4K` / leer | **`Musik` (`ID #9` – Infokarte:** *„Musik-Wiedergabe wird aktuell noch nicht unterstützt“*) | **Geschlossen** (`SIDEBAR_OPEN=False`) | ✅ **BESTANDEN** |
| **`Home`** | — | `home` | OK | **`WEITERSCHAUEN`** (*Other Mommy*, *Classroom of the Elite*, *DBZ Kai*, *Sweetpea*) | **Geschlossen** (`SIDEBAR_OPEN=False`) | ✅ **BESTANDEN** |
| **`4K` → `4K` (Re-Select)** | `movie` | `CloseSidebarOnly` | Reload / Fokus-Verlust | Bleibt auf `4K` (`12 Einträge`), Sidebar schließt deterministisch | **Geschlossen** (`SIDEBAR_OPEN=False`) | ✅ **BESTANDEN** |

### Umgesetzte Lösung in D1 (`9c61d98`)
1. **Routing-Fix (`LibraryNavigationPolicy` + `navigateToLibrarySection`):** Für `library_section/{sectionId}` wird `navigateToLibrarySection()` mit `popUpTo(startDestination) { saveState = false }`, `launchSingleTop = false` und `restoreState = false` verwendet. Re-Select der aktiven Mediathek liefert `CloseSidebarOnly`.
2. **Stabile Zuordnung über Plex-ID:** `section.id` wird durchgehend als stabiler Schlüssel verwendet (8 Unit-Tests in `LibraryNavigationPolicyTest.kt`, gesamt 97/97 grün).
3. **Deterministisches Schließen & Fokus-Handover:** `delay(80L)` durch `withFrameNanos { }` ersetzt; `LibrarySectionScreen` hängt `firstFocusRequester` bereits im Lade-, Leer- und Musik-Zustand an einen fokussierbaren Anker und setzt den Fokus nach dem Laden automatisch auf `PosterCard(0)`. `DPAD_RIGHT` und `BACK` funktionieren reproduzierbar.
4. **Musik-Mediatheken (`type = "artist"` / `"music"`):** `LibrarySectionScreen` erkennt `isMusicSection`, vermeidet unnötige Video-Fetches und zeigt eine ruhige deutsche Infokarte.
5. **Regressionsprüfung (Live auf Fire TV):** `Other Mommy` (`ratingKey=180815`) startet sauber als `DIRECT_PLAY` mit `sidecars=1`, App-Neustart erhält Home/Weiterschauen, `CRASH_HITS=0`, `SECRET_OR_SESSIONID_LOG_HITS=0`.

---

## 4. AP2 – Neues visuelles Gesamtkonzept: Velvet Gallery 2.0

### Verbindliche Identität (`DESIGN-001`)
- **Basis-Palette Velvet Gallery:** OLED Black `#050507` · Surface `#100F14` · Elevated `#1C1924` · Primary Accent Crimson `#E11D48` / `#F43F5E` · Secondary Accent Amber `#F59E0B` · Text `#FAFAFA` / `#A1A1AA`.
- **Verworfen:** Alle aggressiven `Modifier.shadow`-Glow-Ovale an Buttons, dekorative Effekte ohne Nutzen, Text-Skalierung bei Fokus, Layout-Verschiebungen.

### Einheitliches Fokuskonzept (Fokus vs. Auswahl vs. Aktivierung)

| Zustand | Visuelle Sprache in Velvet Gallery 2.0 |
| :--- | :--- |
| **Ruhezustand (Idle)** | Ruhige Oberfläche (`SurfaceDark` / `GlassPill`), Haarlinie `1 dp` (`White 8 %`), keine Schatten. |
| **Ausgewählt (Selected, z. B. aktive Route / aktive Staffel)** | `3 dp`-Akzentindikator (`Crimson`) + `SurfaceElevated` + `TextPrimary` (klar erkennbar, aber optisch ruhiger als Fokus). |
| **Fokussiert (Focused per D-Pad)** | **Präziser `2 dp`-Konturrahmen** (`AccentBright` / `White 92 %` auf Primär-Buttons) + **subtile Helligkeitsanhebung** der Fläche (`SurfaceElevated` / `+8 %` Luminanz) + **kontrollierte Bild-Skalierung (`1.03f`) ausschließlich auf der Bildfläche** (nicht auf Textzeilen!). Keine unscharfen Farb-Glows. |
| **Aktivierung (Press / CENTER)** | Kurzes taktiles Feedback (`0.98f` für `90 ms`) + sofortige Aktion. |

### Anwendung je Komponentenkategorie
- **Buttons:** Klare Primär-Pill (`Crimson` → im Fokus `White`-Kontur `2 dp` + `CrimsonBright`-Füllung) und Sekundär-Pill (`GlassPill` → im Fokus `2 dp` `AccentBright`-Kontur + `SurfaceElevated`). **Kein `Modifier.shadow`-Glow.**
- **Poster-Cards (`2:3`):** Bildbox skaliert isoliert (`1.03f` innerhalb `zIndex(1f)` + ausreichendem Row/Grid-Padding), Titel & Metadaten darunter bleiben ruhig stehen (kein Text-Zittern), Text hellt sich auf `Pure White` auf.
- **Backdrop-Cards (`16:9`, Weiterschauen):** Exaktes `16:9`-Verhältnis, dezenter Bottom-Scrim, `3 dp`-Fortschrittsbalken in `AccentBright`, klare 2-Zeilen-Metadaten (Titel + `S01E100 · Noch 18 Min`).
- **Sidebar:** Schmale, auf `Home` dezent transluzente Icon-Leiste (`68 dp`), die beim Fokus weich als dunkle Glass-Ebene (`240 dp`) überlagert; schließt sich deterministisch bei `DPAD_RIGHT`, `BACK` und nach jeder Auswahl.
- **Einstellungszeilen:** Ruhige `SurfaceDark`-Zeilen mit klarer `2 dp`-Kontur und rechtsbündigem Status-Badge; für Theme-Presets zusätzlich kleine Farbpunkte (Primary + Secondary + Surface) als sofortige visuelle Vorschau!
- **Player-Steuerung:** Bestehende bewährte M6.2/M6.3-Ergonomie beibehalten; 7 hardcoded Farben auf Theme-Tokens umstellen.

---

## 5. AP3 – Screen-by-Screen Audit & Zielbild

| Screen | Aktueller Zustand | Konkrete Mängel | Zielbild (Velvet Gallery 2.0) | Betroffene Module |
| :--- | :--- | :--- | :--- | :--- |
| **HomeScreen** | Hero (`276 dp`) + `Weiterschauen` + `Neu` + `Highlights` in `LazyColumn`; transparente Overlay-Sidebar. | Hero wirkt etwas gedrungen; `DPAD_UP` nach Scrollen nach unten findet Hero-CTA teils nicht zuverlässig; Glow-Buttons unruhig. | Großzügiger cineastischer Hero (`~48 %` Viewport-Höhe), klares Fokuskonzept, deterministisches Scroll-to-Top, nahtlose transluzente Sidebar, ausgewogene 10-Foot-Typografie (`>= 13 sp` Fließtext). | `:features:browse`, `:core:designsystem`, `:app` |
| **LibrarySectionScreen** | `LazyVerticalGrid(Adaptive 148dp)` mit `PosterCard(136dp)`. | **P0:** Falsch geroutet bei Mediathek-Wechsel; ungleichmäßige Grid-Breiten; kein Fokus-Anker während Laden; Musik zeigt falsche Leermeldung. | Stabile `sectionId`-Navigation, voll ausgenutzte Raster-Spalten (`fillMaxWidth()` statt fester `136 dp`), sauberer Lade-Fokus-Anker, ruhige Musik-Infokarte, verlässliches Scroll-to-Top in Zeile 1. | `:features:browse`, `:app`, `:core:designsystem` |
| **MovieDetailScreen** | 85-%-Hero + `BESETZUNG` + `Ähnliche Filme`. | Scroll-to-Top bei Rückkehr von `Ähnliche Filme` instabil; Glow-Button. | Ruhiger 80-%-Hero mit präziser Fokus-Kontur, verlässliches Scroll-to-Top auf Hero-CTA, vorbereitet für M6.6 Cast/Empfehlungen. | `:features:browse`, `:core:designsystem` |
| **SeriesDetailScreen** | 85-%-Hero + `DARSTELLER` + Staffel-Tabs + `EpisodeRowCard` mit Fortschritt. | Inkonsistente Terminologie (`DARSTELLER` statt `BESETZUNG` aus `TERMINOLOGY.md`); Scroll-to-Top von Episodenliste zurück zum Hero nicht immer vollständig. | Einheitlich `BESETZUNG`, saubere Episodenkarten mit präzisem Fokusrahmen, verlässliches Scroll-to-Top auf Hero-CTA (Fortschritt & `Fortsetzen (XX%)` aus M6.2 bleiben 100 % erhalten). | `:features:browse`, `:core:designsystem` |
| **PlexPlayerScreen** | Media3 `SurfaceView` + `SubtitleView` + HUD + Track-Panel (M6.2/M6.3). | **7 hardcoded `Color(0x...)`** umgehen Theme-Tokens; sonst funktional & ergonomisch stabil. | Funktional unverändert (M6.2/M6.3-Baseline schützen!), nur hardcoded Farben auf `CinemaTheme.colors` migrieren. | `:features:player`, `:core:designsystem` |
| **SettingsScreen** | Flache `LazyColumn` inkl. `MEDIATHEKEN VERWALTEN` und `Darstellung · Theme-Preset`. | Theme-Preset-Zeile weit unten (unterhalb der Mediatheken), kein visueller Farbvorschau-Indikator; 3 hardcoded Farben in `PlexConnectScreen`. | Theme-Preset-Zeile mit Farbpunkten (Primary/Accent/Surface) direkt sichtbar im oberen Bereich; alle Screens reagieren sofort; volle Kategorisierung bleibt in M6.8. | `:features:settings`, `:core:designsystem` |

---

## 6. AP4 – Theme-System & Design-Token-Architektur

### Kritische Prüfung des Ist-Stands
- **Funktional vorhanden:** `AppThemePreset` (`:domain`), `SettingsRepository.selectedThemePreset` (DataStore), `LocalCinemaPalette` (`staticCompositionLocalOf`) und `PlexCinemaTheme(preset)` in `MainActivity`.
- **Konkrete Schwächen:**
  1. **10 hardcoded Farben** umgehen `LocalCinemaPalette`:
     - `PlexPlayerScreen.kt`: Zeilen `704`, `774`, `930`, `968`, `1123`, `1336`, `1373`
     - `PlexConnectScreen.kt`: Zeilen `529`, `672`, `972`
  2. **Preset-Kontrast zu gering:** Die 4 Presets (`Velvet Gallery`, `Midnight Sapphire`, `Emerald Noir`, `Royal Amethyst`) unterscheiden sich bei Hintergrund- & Surface-Tönen kaum sichtbar auf einem TV-Panel. Für Velvet Gallery 2.0 bleiben alle 4 Presets edle OLED-Dark-Themes, erhalten aber **deutlich wahrnehmbare Surface-Tönungen, Hero-Vignetten-Nuancen und klare Primär-/Sekundär-Akzente** (Velvet Gallery bleibt exakt `#050507` / `#100F14` / `#E11D48` / `#F59E0B`).
  3. **Fehlende zentrale Design-Tokens:** Shapes (`CinemaShapes`), Spacing (`CinemaSpacing`), Typography (`CinemaTypography`) und Focus-Parameter (`CinemaFocusTokens`) sind derzeit als Magic Numbers in den Screens verteilt.

### Ziel-Token-Architektur (`:core:designsystem`)
- `CinemaTheme.colors` (`CinemaColorPalette` via `LocalCinemaPalette`, alle 4 Presets beibehalten)
- `CinemaTheme.shapes` (`card = 8.dp`, `panel = 12.dp`, `pill = CircleShape`)
- `CinemaTheme.spacing` (`screenHorizontal = 36.dp`, `sidebarRailWidth = 68.dp`, `rowSpacing = 16.dp`, `cardPaddingVertical = 12.dp`)
- `CinemaTheme.focus` (`borderWidth = 2.dp`, `cardImageScale = 1.03f`, `animDurationMs = 150`)
- Bestehendes `CinemaColors`-Fassadenobjekt bleibt rückwärtskompatibel über `LocalCinemaPalette.current`.

---

## 7. AP5 – Produktweite Regeln für Scroll-, Fokus- & Bildverhalten

1. **Verbindliche Scroll-to-Top-Regel:**
   - Auf `HomeScreen`, `MovieDetailScreen` und `SeriesDetailScreen` wird beim Fokus auf ein beliebiges Element im Hero (`item 0`) oder auf die erste Navigationszeile darunter bei `DPAD_UP` deterministisch `listState.animateScrollToItem(0)` ausgeführt.
   - Zusätzlich: `DPAD_UP` auf der obersten Datenreihe (`Weiterschauen` auf Home; Staffel-Tabs auf SeriesDetail) leitet den Fokus explizit per `focusProperties { up = heroCtaFocusRequester }` an den Hero-CTA zurück (löst das Recycling-Problem der `LazyColumn`!).
   - Horizontale `LazyRow`-Carousels behalten ihre Scrollposition bei und werden niemals pauschal zurückgesetzt.
2. **Verbindliche Thumbnail- & Bildregeln:**
   - **Poster:** Exakt `2:3` (`aspectRatio(2f / 3f)`), `ContentScale.Crop` + `Alignment.TopCenter`. In Grids füllt `PosterCard` die Spaltenbreite (`fillMaxWidth()`), in `LazyRow` gilt einheitlich `width = 140.dp`.
   - **Weiterschauen / Backdrops:** Exakt `16:9` (`aspectRatio(16f / 9f)`), `width = 220.dp`. Falls ein Medium nur ein vertikales Poster besitzt (kein `backdropUrl`), wird ein sauberer blurred/gradient Hintergrund mit zentriertem Poster (`ContentScale.Fit`) oder sauberem Crop ohne Kopf-Abschnitt genutzt.
   - **Fokus-Skalierung:** Ausschließlich die **Bild-Box** skaliert um `1.03f` (`graphicsLayer`), `zIndex(1f)` hebt sie über Nachbarn, und `LazyRow`/`LazyVerticalGrid` reservieren mindestens `12 dp` vertikales Padding → **null Clipping, null Layoutverschiebung, null springende Seiten**.

---

## 8. Fire-TV-Prüfung (Strikte Trennung der Nachweisarten)

| Prüfpunkt | Codeanalyse | Automatisierter Test | ADB / Live-Fire-TV (`192.168.250.104:5555`, `423df03`) | Visuelle Prüfung (TV) |
| :--- | :--- | :--- | :--- | :--- |
| **Sidebar-Mediatheken-Routing** | Ursache lokalisiert (`MainActivity.kt:559-567`) | Noch kein Nav-Test | **Fehler reproduziert:** `Filme`, `Anime`, `Serien`, `Musik` bleiben nach `4K` alle auf `4K` hängen | Vom PO bestätigt |
| **Sidebar-Schließen & Fokus** | Ursache lokalisiert (`LibrarySectionScreen` Ladezustand + `80 ms`-Delay) | — | Bei `Einstellungen`/`Home` geschlossen; bei Lade-Mediatheken instabil | Vom PO bemängelt |
| **Theme-Presets & Persistenz** | 10 hardcoded Farben lokalisiert; geringe Surface-Differenzierung | `ThemePresetTest` (3 Tests grün) | DataStore-Persistenz aktiv | Vom PO als nicht sichtbar/unzuverlässig bemängelt |
| **Glow-Buttons & Thumbnails** | `Modifier.shadow(14.dp)` & `PosterCard(136.dp)` im Grid lokalisiert | — | — | Vom PO abgelehnt |
| **Fire-TV-Launcher-Kachel** | `ic_launcher_foreground.xml` (16 % Inset) + `tv_banner_plexflix.png` (`640×360`) vorhanden | — | `LEANBACK_LAUNCHER` aktiv | **Noch offen** (tatsächliche Kachel im Fire-OS-8-Launcher visuell prüfen) |
| **M6.2/M6.3 Playback-Baseline** | Unverändert intakt | `23` Suiten / `89` Tests grün | *Other Mommy* (`180815`) `DIRECT_PLAY`, `sidecars=1`, `0` Crashes, `0` Secret-Leaks | Abgenommen |

---

## 9. Konkreter Neuaufbauplan: Arbeitspakete D1 – D6 (Velvet Gallery 2.0)

> [!IMPORTANT]
> **Keines der Arbeitspakete D1–D6 ist zur Umsetzung freigegeben.** Die Umsetzung startet erst nach ausdrücklicher Freigabe durch den Product Owner (einzeln oder gesamt).

| AP | Titel | Umfang & Ziel | Betroffene Module / Dateien | Abhängigkeiten |
| :--- | :--- | :--- | :--- | :--- |
| **D1** | **P0: Sidebar-Routing, Auto-Close & Fokus-Handover** | `navigateToLibrarySection()` ohne `restoreState`/`launchSingleTop`-Falle; deterministisches Sidebar-Schließen bei Auswahl/`DPAD_RIGHT`/`BACK`; Fokus-Anker für Ladezustand in `LibrarySectionScreen`; Musik-Hinweis-Card; Unit-Tests für Routing-Entscheidung. | `:app` (`MainActivity.kt`), `:core:designsystem` (`PlezySidebar.kt`), `:features:browse` (`BrowseScreens.kt`) | Keine (**höchste Priorität**) |
| **D2** | **Design-Tokens & Theme-System 2.0** | Zentrale `CinemaTheme`-Tokens (`colors`, `shapes`, `spacing`, `focus`, `typography`); alle 10 hardcoded `Color(0x...)` aus `PlexPlayerScreen` & `PlexConnectScreen` entfernen; 4 klar unterscheidbare, edle OLED-Theme-Presets; visuelle Farbpunkt-Vorschau an der Theme-Zeile in `SettingsScreen`. | `:core:designsystem` (`PlexCinemaTheme.kt`), `:features:player`, `:features:settings`, `:domain` | D1 |
| **D3** | **Velvet Gallery 2.0 Komponenten & Fokus-Sprache** | Verwerfen der `shadow`-Glow-Buttons; neue präzise Velvet-Gallery-2.0-Fokus-Sprache (`2 dp` Kontur + Luminanz-Anhebung + isolierte `1.03f` Bild-Skalierung); `PosterCard` responsive (`fillMaxWidth()` im Grid, `140 dp` in Rows), exakte `2:3`-/`16:9`-Proportionen & `16:9`-Fallback ohne Extrem-Crop. | `:core:designsystem` (`CinemaComponents.kt`, `ArtworkResolver.kt`), `:features:browse` | D2 |
| **D4** | **Scroll- & Fokus-Architektur (Home, Detail, Library)** | Explizite `focusProperties { up = heroCtaFocusRequester }` von der ersten Datenreihe zum Hero; deterministisches Scroll-to-Top ohne Recycling-Lücken; Terminologie-Abgleich (`BESETZUNG` statt `DARSTELLER`); horizontale Carousels unberührt. | `:features:browse` (`BrowseScreens.kt`), `:core:designsystem` (`CinemaComponents.kt`) | D1, D3 |
| **D5** | **Screen-Refinement (Home, Library, Detail, Settings)** | Großzügigerer Home-Hero mit nahtloser transluzenter Sidebar; gleichmäßiges Library-Raster; ruhige Detailseiten-Hierarchie; Theme-Zeile prominent im oberen Settings-Bereich; **`SETTINGS-002` – Individuelle Mediatheken-Icons** (kuratierte Icon-Auswahl je stabiler `librarySectionId`, lokal persistiert, konsistent in Sidebar; ohne M6.8 vorwegzunehmen). | `:features:browse`, `:features:settings`, `:core:designsystem`, `:domain`, `:data`, `:app` | D1, D2, D3, D4 |
| **D6** | **Fire-TV-Launcher-Icon & Vollständige Hardware-Abnahme** | Verifikation der tatsächlichen Launcher-Kachel/Banner-Darstellung auf `AFTKRT` (Fire OS 8) inkl. ggf. Asset-Feinschliff; vollständige automatisierte + manuelle Fire-TV-Abnahme inkl. M6.2/M6.3-Regression. | `:app` (`res/drawable*`, `res/mipmap*`), `docs/testing/` | D1–D5 |

### Risiken & Abhängigkeiten
- **Playback-Schutz:** `:playback` und `:integrations:plex` bleiben in D1–D6 unangetastet (Ausnahme: optionales Musik-Typ-Handling auf UI-Ebene) → minimales Regressionsrisiko für M6.2/M6.3.
- **Compose-TV-Performance (`1,63 GiB` RAM / `AFTKRT`):** Keine Echtzeit-Blurs, keine `Modifier.shadow`-Glow-Layer, nur GPU-freundliche `graphicsLayer` + `BorderStroke` + `animateColorAsState` (`150 ms`).
- **Automatisierte Teststrategie:**
  - Unit-Tests für Library-Routing-Helper (verschiedene `sectionId`s, gleicher `sectionId`, Musik-Typ).
  - Unit-Tests für `AppThemePreset` & `cinemaPaletteFor()` (alle 4 Presets eindeutig, Velvet Gallery = exakt `#050507`/`#100F14`/`#E11D48`/`#F59E0B`).
  - Bestehende `89` Tests als unveränderliche Regression-Baseline.
  - Automatisierte Fire-TV-ADB-Routing-Matrix über alle 5 Mediatheken (`4K`, `Filme`, `Anime`, `Serien`, `Musik`, `Home`) + `DPAD_RIGHT`/`BACK`/Auto-Close + Scroll-to-Top-Koordinatenmessung + Playback-Regression (`180815`, `13371`).

### Konkrete manuelle Fire-TV-Abnahmekriterien für Velvet Gallery 2.0
1. **Sidebar-Routing:** Jede Mediathek (`4K`, `Filme`, `Anime`, `Serien`, `Musik`) öffnet exakt ihre eigenen Inhalte (keine „hängengebliebene“ vorherige Mediathek); Sidebar schließt sich nach jeder Auswahl sofort und Fokus liegt im Hauptfenster.
2. **Sidebar-Steuerung:** `DPAD_RIGHT` und `BACK` schließen die Sidebar zuverlässig auf jedem Screen.
3. **Visuelle Qualität:** Keine matschigen Glow-Buttons; ruhige, edle Velvet-Gallery-2.0-Fokusrahmen; saubere Thumbnails ohne übermäßiges Cropping oder Layoutsprünge.
4. **Themes:** Wechsel zwischen allen 4 Presets ist sofort auf allen Screens (inkl. Player & Settings) deutlich sichtbar und bleibt nach App-Neustart erhalten.
5. **Scroll & Fokus:** Nach Scrollen nach unten und Hoch-Navigieren auf die oberste Schaltfläche scrollen Home, Film- und Seriendetailseiten vollständig nach oben; horizontale Reihen bleiben unberührt.
6. **Fire-TV-Launcher:** Plexflix-Kachel im Fire-OS-8-Startmenü visuell sauber ohne Beschnitt.
7. **Regression:** M6.2/M6.3-Playback (Direct Play, Sidecar-Untertitel, `TRANSCODE` DBZ Kai, `HOME`-Lifecycle) vollständig intakt.
