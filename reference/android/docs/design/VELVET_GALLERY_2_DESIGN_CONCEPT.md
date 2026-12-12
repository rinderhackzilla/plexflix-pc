# Velvet Gallery 2.0 – Visuelles Gesamtkonzept & Design-System (D2)

**Stand:** 2026-11-29 | **Basis:** D0-Audit ([VELVET_GALLERY_2_AUDIT.md](VELVET_GALLERY_2_AUDIT.md)) & verifizierter D1-Stand (`9c61d98`)  
**Interaktiver Prototyp:** [velvet-gallery-2-prototype.html](velvet-gallery-2-prototype.html) *(eigenständige 16:9-Browser-Vorschau aller 4 Themes, Screens, Fokuszustände & `SETTINGS-002`)*  
**Status:** 📄 **Reines Konzeptionsdokument zur PO-Freigabe** – **keine produktiven Codeänderungen** an Kotlin-, Compose-, Gradle- oder Asset-Dateien vor expliziter Freigabe durch den Product Owner.

Verbindliche Grundlagen: [GEMINI.md](../../GEMINI.md) · [DECISIONS.md](../../DECISIONS.md) · [TERMINOLOGY.md](../../TERMINOLOGY.md) · [FEATURE_BACKLOG.md](../../FEATURE_BACKLOG.md) · [ROADMAP.md](../../ROADMAP.md) · [ARCHITECTURE.md](../../ARCHITECTURE.md)

---

## 1. Design-Prinzipien (`DESIGN-001` – Velvet Gallery 2.0)

**Leitbild:** *„Ein ruhiger, dunkler Galerieraum für das eigene Heimkino – Artwork atmet, Typografie führt, Fokus ist messerscharf statt laut.“*

1. **Content-First & OLED-Ruhe:** Tiefes OLED-Schwarz als Bühne, keine dekorativen Kastenrahmen um Navigationselemente, kein visuelles Rauschen. Film- und Serien-Artwork liefert die emotionale Farbe; das UI tritt respektvoll zurück.
2. **Präzision statt Effekthascherei:** Alle matschigen `Modifier.shadow`-Farbglows des verworfenen M6.4-Erstversuchs werden vollständig gestrichen. Fokus entsteht durch **scharfe `2 dp`-Kontur + subtilen Luminanzhub + isolierte `1.03×`-Bildskalierung**.
3. **10-Foot-Klarheit (3–4 m Sitzabstand):** Jede Information ist aus dem Wohnzimmer mühelos lesbar. Mindestens `13 sp` für Fließtext, `12 sp` nur für kompakte Badges/Labels, großzügige Zeilendurchschüsse und klar getrennte Hierarchiestufen.
4. **Spürbare, dennoch edle Theme-Presets (`THEMES-001`):** Ein Theme-Wechsel muss sofort im gesamten Raum sichtbar sein – durch abgestimmte **Canvas-/Surface-Tönung**, **Hero-Vignette**, **Primary- & Secondary-Akzente** – ohne jemals die ruhige Heimkino-Ästhetik zu verlieren.
5. **Deterministische TV-Ergonomie:** Kein Text-Zittern bei Fokus, kein unkontrolliertes Springen in Listen, eindeutige Trennung zwischen **Fokus**, **Auswahl** und **Aktivierung**.
6. **Eigenständigkeit (`DESIGN-001`):** Keine Kopie der offiziellen Plex-App oder Netflix-Oberfläche. Plexflix bleibt unverkennbar *Velvet Gallery*.

---

## 2. Vier Theme-Paletten (`THEMES-001`)

Im M6.4-Erstversuch waren die 4 Presets kaum unterscheidbar, weil alle Hintergründe nahezu identisches Schwarz nutzten und 10 Farben hart codiert waren. **Velvet Gallery 2.0** differenziert jedes Preset über **Canvas-Unterton, Surface-Tiefe, Elevated-Tönung, Primary-Akzent und Secondary-Akzent**, bleibt dabei aber konsequent OLED-tauglich (`L < 12 %` auf allen großen Flächen).

| Token | **Velvet Gallery** *(Standard)* | **Midnight Sapphire** | **Emerald Noir** | **Royal Amethyst** |
| :--- | :--- | :--- | :--- | :--- |
| **Charakter** | Warmes Samtschwarz, Karmesinrot & Kinogold | Kühles Nachtblau, Saphir & Eis-Cyan | Tiefes Waldschwarz, Smaragd & Champagner | Tiefes Nachtviolett, Amethyst & Roségold |
| `background` (OLED Canvas) | `#050507` | `#050914` | `#040B08` | `#090612` |
| `surface` (Karten/Panels) | `#100F14` | `#0E1629` | `#0D1915` | `#161026` |
| `surfaceElevated` (Fokus/Hover) | `#1C1924` | `#192642` | `#162B23` | `#251C3D` |
| `surfaceGlass` (Sidebar/Pills) | `#D9100F14` *(85 %)* | `#D90E1629` *(85 %)* | `#D90D1915` *(85 %)* | `#D9161026` *(85 %)* |
| `primary` (CTA / Aktiv) | `#E11D48` *(Crimson)* | `#2563EB` *(Sapphire)* | `#10B981` *(Emerald)* | `#9333EA` *(Amethyst)* |
| `primaryBright` (Fokus-Kontur / Progress) | `#FB7185` | `#60A5FA` | `#34D399` | `#C084FC` |
| `secondary` (Badges / Meta-Akzent) | `#F59E0B` *(Amber)* | `#38BDF8` *(Ice Cyan)* | `#D4AF37` *(Champagne)* | `#F472B6` *(Rose Gold)* |
| `onPrimary` | `#FFFFFF` | `#FFFFFF` | `#031A12` | `#FFFFFF` |
| `textPrimary` | `#FAFAFA` | `#F8FAFC` | `#F4FAF7` | `#FAF7FF` |
| `textSecondary` | `#A1A1AA` | `#94A3B8` | `#94B3A6` | `#B4A9CC` |
| `textMuted` | `#71717A` | `#64748B` | `#5F7D70` | `#7E7299` |
| `borderSubtle` (Idle `1 dp`) | `rgba(255,255,255,0.08)` | `rgba(148,163,184,0.14)` | `rgba(110,231,183,0.12)` | `rgba(192,132,252,0.14)` |
| `focusRing` (`2 dp` Kontur) | `#FB7185` / `#FFFFFF`*(auf CTA)* | `#60A5FA` / `#FFFFFF` | `#34D399` / `#FFFFFF` | `#C084FC` / `#FFFFFF` |
| `heroAmbientTint` (Radial-Vignette) | `rgba(225,29,72,0.12)` | `rgba(37,99,235,0.16)` | `rgba(16,185,129,0.14)` | `rgba(147,51,234,0.16)` |

> **Kontrastgarantie:** Alle Text-zu-Fläche-Paare (`textPrimary` auf `background`/`surface`/`surfaceElevated`) erreichen **WCAG AAA (> 11:1)**, `textSecondary` erreicht **WCAG AA (> 6.5:1)**. Kein einziger Screen darf `Color(0x...)` hart codieren – inkl. `PlexPlayerScreen` und `PlexConnectScreen`.

---

## 3. Typografie-Skala (10-Foot TV)

Zentrale Definition in `CinemaTypography` (`:core:designsystem`), abgestimmt auf `1920×1080` bei `320 dpi` (`960×540 dp` effektive TV-Auflösung auf Fire TV Stick 4K Max).

| Token | Größe / Zeilenhöhe | Gewicht | Letter-Spacing | Verwendung |
| :--- | :--- | :--- | :--- | :--- |
| `heroTitle` | `38 sp` / `42 sp` | Bold (`700`) | `-0.8 sp` | Haupttitel auf Home-Hero & Detail-Hero (max. 2 Zeilen) |
| `screenTitle` | `26 sp` / `32 sp` | SemiBold (`600`) | `-0.3 sp` | Mediathek-Titel (`4K`, `Anime`), Einstellungen-Header |
| `sectionTitle` | `18 sp` / `24 sp` | SemiBold (`600`) | `0 sp` | Reihen-Überschriften (`Weiterschauen`, `Neu hinzugefügt`, `Besetzung`) |
| `cardTitle` | `14 sp` / `18 sp` | Medium (`500`) | `0 sp` | Titel unter Poster- & 16:9-Karten (max. 1–2 Zeilen, Ellipsis) |
| `body` | `14 sp` / `20 sp` | Normal (`400`) | `0.1 sp` | Inhaltsbeschreibung auf Hero/Detail (max. 3 Zeilen) & Infokarten |
| `meta` | `13 sp` / `18 sp` | Medium (`500`) | `0.1 sp` | Jahr, Laufzeit, Genre, `S1 E100 · Noch 18 Min`, Codec-Zeile |
| `button` | `14 sp` / `18 sp` | SemiBold (`600`) | `0.2 sp` | Primär- und Sekundär-Buttons (`Fortsetzen`, `Details`, `Abspielen`) |
| `eyebrow` | `12 sp` / `16 sp` | Bold (`700`) | `1.4 sp` | Großbuchstaben-Rubriken (`WEITERSCHAUEN`, `PLEX MEDIATHEK`, `BESETZUNG`) |
| `badge` | `11 sp` / `14 sp` | SemiBold (`600`) | `0.4 sp` | Kompakte Technik-Chips (`4K`, `HDR10`, `DD+`, `EDITION`, `12 Einträge`) |

*Regel:* Keine Fließtexte oder Metadaten unter `13 sp`. Alle verstreuten `fontSize = 10.sp` / `11.sp`-Sonderwerte im bestehenden Code werden in D3 auf diese 9 Tokens konsolidiert.

---

## 4. Spacing-, Grid- & Shape-System

### Spacing-Tokens (`CinemaSpacing`)
Basierend auf einem strikten `4 dp`-Raster:
- `xxs = 4 dp` · `xs = 8 dp` · `sm = 12 dp` · `md = 16 dp` · `lg = 24 dp` · `xl = 32 dp` · `xxl = 48 dp`
- **TV Overscan Safe Margin:** Horizontal `48 dp` (rechts), links `88 dp` (inkl. eingeklappter `68 dp`-Sidebar + `20 dp` Luft), oben `28 dp`, unten `36 dp`.
- **Reihen-Abstand (`rowGap`):** `28 dp` vertikal zwischen Home-Reihen, `16 dp` horizontal zwischen Karten.

### Shape-Tokens (`CinemaShapes`)
- `chip = RoundedCornerShape(6.dp)` – Metadaten-Badges (`4K`, `DD+`)
- `card = RoundedCornerShape(10.dp)` – `2:3`-Poster-Cards & `16:9`-Weiterschauen-Cards
- `panel = RoundedCornerShape(14.dp)` – Infokarten, Track-Panel, Icon-Picker-Modal, Einstellungs-Container
- `pill = CircleShape` – Action-Buttons (`Fortsetzen`, `Details`) & Staffel-Tabs

### Raster-Proportionen & neue Cover-Dichte (1080p & 4K)

**Ausgangslage (bisheriges M6.4/D1-Layout):** `GridCells.Adaptive(148.dp)` ergab bei `~824 dp` nutzbarer Breite nur **5 Poster pro Zeile** (mit ungleichmäßigen Lücken wegen fester `136 dp`-Breite in `PosterCard`).

**Neue verbindliche Zielvorgabe:** Mindestens **+1 Cover pro Zeile** (6 Spalten), idealerweise **+2 Cover pro Zeile** (7 Spalten auf 1080p, bis zu 8 Spalten auf 4K) bei strikt korrektem `2:3`-Seitenverhältnis, einheitlichen Rasterabständen, lesbarer 10-Foot-Typografie und **isolierter Fokus-Vergrößerung ohne Nachbar-Verschiebung** (`graphicsLayer { scaleX; scaleY }` + `zIndex(1f)` ausschließlich auf die Bildbox).

| Raster-Variante | Ziel-Viewport | Spalten (Δ vs. Alt) | Nutzbare Breite *(inkl. Sidebar + A–Z-Leiste)* | Poster-Größe (`2:3`) | Raster-Gap (H / V) | Titel / Meta | Empfehlung |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| **1080p Komfort** | `1920×1080` (`960×540 dp`) | **6** (`+1`) | `796 dp` | `119 × 178 dp` *(~15 cm auf 55")* | `16 dp / 22 dp` | `13 sp / 11.5 sp` | Sehr entspannt für > 4 m Sitzabstand |
| **1080p Kino-Dichte** | `1920×1080` (`960×540 dp`) | **7** (`+2`) | `796 dp` | `102 × 153 dp` *(~13 cm auf 55")* | `14 dp / 20 dp` | `12.5 sp / 11 sp` | ⭐ **Standard-Empfehlung für Fire TV 4K Max** |
| **4K Standard** | `3840×2160` (`960 dp` TV-Scale / `65"+`) | **7** (`+2`) | `796 dp` | `102 × 153 dp` *(~15,5 cm auf 65")* | `14 dp / 20 dp` | `12.5 sp / 11 sp` | Einheitlich über alle 4K-Sticks |
| **4K Hochdicht (Optional)** | `3840×2160` (`1280×720 dp` oder Kompakt-Modus) | **8** (`+3`) | `796 dp` / `1080 dp` | `89 × 133 dp` *(960 dp)* / `124 × 186 dp` *(1280 dp)* | `12 dp / 18 dp` | `12 sp / 11 sp` | Für große Bibliotheken (80+ Titel) |

- **Regel gegen Layout-Shift & abgeschnittene Titel:** `PosterCard` nutzt `Modifier.fillMaxWidth().aspectRatio(2f / 3f)` in einem `LazyVerticalGrid(columns = GridCells.Fixed(columns))`. Der Titel darunter hat eine fest reservierte 2-Zeilen-Höhe (`maxLines = 1` + `TextOverflow.Ellipsis` für Titel, `maxLines = 1` für Jahr/Genre), sodass alle Reihen exakt auf gleicher Grundlinie stehen und der Fokus-Zoom (`1.04×` auf `zIndex(1f)`) kein Nachbarposter verschiebt.
- **16:9-Weiterschauen-Karten:** Exakt `264 dp × 148 dp` (`16:9`). Falls ein Titel nur ein hochkantiges `2:3`-Poster ohne `backdropUrl` besitzt, wird ein weicher Hintergrund + zentriertes `2:3`-Poster-Inset gerendert (statt extremem `ContentScale.Crop`-Anschnitt).

---

## 5. Einheitliches Fokus- & Interaktionssystem (Ohne Glow!)

| Zustand | Kontur | Fläche / Luminanz | Skalierung | Text / Icon |
| :--- | :--- | :--- | :--- | :--- |
| **Idle (Ruhezustand)** | `1 dp` `borderSubtle` | `surface` bzw. `surfaceGlass` | `1.00×` | `textSecondary` (Titel `textPrimary` bei 90 %) |
| **Selected (Aktiv, ohne Fokus)** | `1 dp` `primary` (35 %) + `3 dp`-Akzentbalken links/unten | `surfaceElevated` (70 %) | `1.00×` | `textPrimary` + `primaryBright`-Icon |
| **Focused (D-Pad-Fokus)** | **Scharfer `2 dp`-Rahmen** (`focusRing`; auf Primär-CTA `#FFFFFF`) | `surfaceElevated` (`+8 %` Luminanz) | **Nur Bildbox `1.03×`** (`150 ms` `FastOutSlowIn`); **Text bleibt `1.00×`!** | `textPrimary` (`#FFFFFF`), ruhige Kontrastanhebung |
| **Pressed (`CENTER`-Druck)** | `2 dp` `focusRing` | `primary` abgedunkelt (`-8 %`) | `0.98×` (`80 ms`) | Sofortige Aktion |

**Verbindliche Verbote:**
- ❌ **Kein** `Modifier.shadow(elevation = ..., ambientColor = ..., spotColor = ...)` als Farb-Glow.
- ❌ **Keine** Skalierung von Textblöcken unterhalb von Postern (verhindert das unruhige Text-Zittern).
- ❌ **Kein** Layout-Shift bei Fokuswechsel (Kontur wird über `drawWithContent` oder reserviertes `2 dp`-Padding gezeichnet).

---

## 6. Komponenten-Bibliothek (`:core:designsystem`)

1. **`CinemaActionButton` (ersetzt altes `CinemaPillButton`):**
   - `Primary`: Gefüllt in `primary`, im Fokus `primaryBright`-Aufhellung + knackige `2 dp` weiße Außenkontur (`2 dp` Abstand / Offset-Ring) – **null Glow**.
   - `Secondary`: `surfaceGlass` + `1 dp` `borderSubtle`, im Fokus `surfaceElevated` + `2 dp` `focusRing`.
   - `Tonal` / `Destructive`: Für Einstellungsaktionen & Trennen.
2. **`CinemaPosterCard` (`2:3`):**
   - Isolierter Bildcontainer (`aspectRatio(2f/3f)`, `clip(CinemaShapes.card)`), der allein auf `1.03×` skaliert und die `2 dp` `focusRing`-Kontur trägt.
   - Darunter fixer Textbereich (`8 dp` Abstand): Titel (`cardTitle`, 1 Zeile) + Jahr/Genre (`meta`, 1 Zeile) ohne Skalierung.
   - Optionaler `3 dp`-Fortschrittsbalken unten im Bild (bei angefangenen Filmen/Serien) + dezenter `EDITION`-/`4K`-Chip oben rechts.
3. **`CinemaContinueCard` (`16:9`):**
   - `264 dp × 148 dp`, weicher Bottom-Scrim (`transparent → 82 % background`), `3 dp`-Fortschrittsbalken in `primaryBright` auf `rgba(255,255,255,0.22)`-Track.
   - Klar strukturierte Metadaten unter dem Bild: Titel + `S1 E100 · Noch 18 Min` (bzw. `Noch 38 Min` bei Filmen).
4. **`CinemaHeroStage`:**
   - Cineastische Bühne (`~48 %` Viewport-Höhe auf `Home`, `~76 %` auf Detailseiten) mit Full-Bleed-Backdrop, weichem Links- und Unten-Scrim + dezenter `heroAmbientTint`-Vignette des aktiven Themes.
   - Links gebündelte Typografie-Spalte (`maxWidth = 540 dp`): Eyebrow → `heroTitle` → Metadaten-Zeile mit Trennpunkten & Technik-Chips → 3-zeilige Synopsis → maximal 2 klare Action-Buttons.
5. **`CinemaSettingsRow` & `ThemePresetCard`:**
   - Ruhige `surface`-Zeile (`58 dp` Höhe, `CinemaShapes.panel`), links Icon + Titel/Untertitel, rechts Status-Badge oder Umschalter.
   - **`ThemePresetCard`:** 4 nebeneinanderliegende Vorschau-Karten im oberen Bereich der Einstellungen – jede Karte zeigt live eine Mini-Vorschau aus `background`, `surface`, `primary` und `secondary` plus aktivem Haken, sodass der Unterschied sofort sichtbar ist!
6. **`CinemaLibraryIconPicker` (`SETTINGS-002`):**
   - Kompaktes, D-Pad-optimiertes Overlay-Panel (`4×4`-Raster mit 16 kuratierten Vektor-Icons) inkl. Option *„Automatisch (Standard nach Plex-Typ)“*.

---

## 7. Screen-by-Screen Layout-Konzepte

### 7.1 Startseite (`HomeScreen`)
- **Oben (`~48 %` Höhe):** `CinemaHeroStage` des obersten „Weiterschauen“-Titels (oder ersten Highlights) mit `Fortsetzen` (Primary) & `Details` (Secondary).
- **Darunter (`LazyColumn` mit deterministischem Scroll-to-Top):**
  1. `Weiterschauen` (`CinemaContinueCard`, `16:9`, alle angepinnten Nicht-Musik-Mediatheken inkl. Anime).
  2. `Highlights aus deiner Mediathek` (`CinemaPosterCard`, `2:3`).
  3. `Neu hinzugefügt` (`CinemaPosterCard`, `2:3`).
- **Scroll-to-Top-Regel:** `HomeScreen` nutzt einen stabilen Fokus-Callback auf Reihe 1 (`Weiterschauen`) – bei `DPAD_UP` aus Reihe 1 wird zuerst `listState.animateScrollToItem(0)` ausgeführt und anschließend deterministisch der Hero-CTA fokussiert (löst den D0-Scroll-Bug endgültig).

### 7.2 Sidebar (`PlezySidebar` → Velvet Gallery 2.0 Rail)
- **Eingeklappt (`68 dp` breit):** Auf `Home` schwebend-transluzent (kein harter Balken, nur dezenter linker Gradient-Scrim), auf Mediathek-/Detailseiten schmale `surfaceGlass`-Leiste. Zeigt kompakte Icons mit kleinem `3 dp`-Akzentstrich am aktiven Eintrag.
- **Ausgeklappt (`248 dp` breit, Overlay):** Weiche `surfaceGlass`-Fläche mit feiner `1 dp`-Trennlinie rechts, oben dezentes `PLEXFLIX`-Wortmarken-Badge, darunter:
  - Primärnavigation: `Home`, `Suche`
  - Trennlabel `MEDIATHEKEN`: Alle angepinnten Plex-Mediatheken (`4K`, `Filme`, `Anime`, `Serien`, `Musik`) – **jede mit ihrem individuellen Icon aus `SETTINGS-002`** (oder Typ-Standard)!
  - Unten angeheftet: `Entdecken`, `Einstellungen`
- **Interaktion (in D1 bereits verifiziert):** `DPAD_RIGHT`, `BACK` und jede Auswahl schließen die Sidebar sofort und übergeben den Fokus deterministisch an den Hauptinhalt.

### 7.3 Mediatheken (`LibrarySectionScreen`) – inkl. hoher Cover-Dichte & `LIBRARY-001`-Vorbereitung
- **Header (`68 dp`):** Eyebrow `PLEX MEDIATHEK` + Icon der Mediathek (aus `SETTINGS-002`) + `screenTitle` (z. B. `Filme`) + rechts Zähler-Chip (`80 Einträge`) und vorgesehene **`LIBRARY-001`-Steuerleiste** (kompakte Pill-Chips für **Sortierung** `A–Z / Neu / Bewertung` und **Filter** `Alle / Ungesehen / 4K / Genre` – noch nicht in D3 implementiert, aber räumlich fest reserviert).
- **Raster:** **7-spaltiges** (1080p Kino-Dichte, `+2` Cover/Zeile) bzw. **6-/8-spaltiges** `LazyVerticalGrid` mit `fillMaxWidth().aspectRatio(2f / 3f)` und isoliertem Fokus-Zoom (`1.04×`, `zIndex(1f)`).
- **Rechte Alphabet-Sprungleiste (`LIBRARY-001`, vorgemerkt):** Schmale `28 dp`-Spalte am rechten Rand (`#`, `A`–`Z`), per `DPAD_RIGHT` aus der letzten Spalte erreichbar, zeigt aktiven Buchstaben im Fokus-Badge und springt direkt zum Abschnitt.
- **Musik-Mediathek:** Ruhige, zentrierte `CinemaPanel`-Infokarte (wie in D1 eingeführt, gestylt mit `CinemaTheme`-Tokens).

### 7.4 Filmdetailseite (`MovieDetailScreen`)
- **Hero (`~76 %` Viewport-Höhe):** Full-Bleed-Backdrop, klare Metadaten-Zeile (`2026 · 93 Min · Horror`) + Technik-Badges (`1080p`, `DD+`, `Direct Play`), Synopsis, 2 Buttons (`Fortsetzen` / `Abspielen` + `Von vorne` bei Fortschritt).
- **Darunter:** `BESETZUNG` (runde/abgerundete Schauspieler-Karten, vorbereitet für M6.6 `DETAIL-003`) + `Ähnliche Filme` (`2:3`-Posterreihe). Deterministisches Scroll-to-Top bei `DPAD_UP` aus `BESETZUNG`.

### 7.5 Seriendetailseite (`SeriesDetailScreen`)
- **Hero (`~76 %` Viewport-Höhe):** Serien-Backdrop, Titel, Jahr/Staffelzahl/Genre, Synopsis, Primary-CTA (`Fortsetzen · S1 E100` vorbereitet für `PLAY-001` / aktuell `Fortsetzen (XX%)`).
- **Darunter:** Einheitlich benannte `BESETZUNG`-Reihe (behebt D0-Inkonsistenz `DARSTELLER` vs. `BESETZUNG`), horizontale **Staffel-Tabs** (`Staffel 1`, `Staffel 2` … mit `Selected`- vs. `Focused`-Zustand) und kompakte **Episodenkarten** (`16:9`-Thumbnail + Episodennummer + Titel + Laufzeit + `3 dp`-Fortschrittsbalken).

### 7.6 Player-Oberfläche (`PlexPlayerScreen`)
- **Funktionale M6.2/M6.3-Baseline bleibt 100 % unberührt** (HUD, Scrubbing, Track-Panel, Sidecar-Untertitel, `ON_STOP`/`ON_START`).
- **Einzige D2/D3-Änderung:** Alle 7 hart codierten `Color(0x...)`-Werte werden auf `CinemaTheme.colors` umgestellt, damit Progress-Bar, Fokus-Konturen und Track-Panel nahtlos dem aktiven Theme-Preset folgen.

### 7.7 Einstellungen (`SettingsScreen`) – inkl. `SETTINGS-001` & `SETTINGS-002`

Die Einstellungen folgen einer ruhigen Zwei-Zonen-Logik (bereits für M6.8 `SETTINGS-001` mit den 7 Zielkategorien ausgelegt, in D3–D5 pragmatisch und klar gegliedert):

1. **Oben direkt sichtbar (über dem Fold) – Darstellung & Theme-Presets (`THEMES-001`):**
   - 4 nebeneinanderliegende **`ThemePresetCard`s** (`Velvet Gallery`, `Midnight Sapphire`, `Emerald Noir`, `Royal Amethyst`) mit Mini-Farbvorschau (Canvas + Surface + Primary + Secondary). Fokus zeigt Vorschau/Auswahl sofort spürbar im gesamten Screen!
2. **Mediatheken verwalten (`Pinning` + `SETTINGS-002` Individuelle Mediatheken-Icons):**
   - Jede Plex-Mediathek erscheint als klare `CinemaSettingsRow` mit zwei fokussierbaren Aktionen:
     - **Aktuelles Icon-Badge + `Icon wählen`** → öffnet `CinemaLibraryIconPicker` (`4×4`-Raster mit 16 kuratierten Symbolen + *„Standard“*).
     - **Pin-Toggle (`Angepinnt` / `Ausgeblendet`)** → bestehende M6.2-Funktion unverändert.
   - **Speicher- & Stabilitätsmodell (`SETTINGS-002`):**
     - Key = stabile Plex-`librarySectionId` (`Map<String, LibraryIconKey>` in `DataStore`).
     - Überlebt App-Neustart, Umbenennungen und Reihenfolgeänderungen auf dem PMS.
     - Sofortige Reflexion in **Sidebar** und **Mediathek-Header**.
   - **Kuratierte Icon-Auswahl (16 Vektor-Icons, 100 % Compose/Material Icons Extended – keine externen Abhängigkeiten):**
     `AUTO (Standard)` · `FILM` (Filmklappe) · `TV` (Fernseher) · `UHD_4K` (4K-Badge) · `ANIME` (Stern/Sparkle) · `MUSIC` (Musiknote) · `KIDS` (Familie/Kind) · `DOCUMENTARY` (Globus/Kamera) · `COMEDY` (Maske/Lächeln) · `HORROR` (Geist/Mond) · `SCIFI` (Rakete) · `SPORTS` (Pokal) · `CONCERT` (Mikrofon) · `ARCHIVE` (Ordner/Sammlung) · `FAVORITES` (Herz) · `HOME_VIDEO` (Camcorder)
3. **Weitere Kategorien (Ausblick `SETTINGS-001` für M6.8):**
   - `Konto & Plex-Server` · `Darstellung & Themes` · `Mediatheken & Icons` · `Wiedergabe` · `Audio & Untertitel` · `Seerr / Entdecken` · `Entwicklerdiagnose` *(strikt getrennt gemäß `GEMINI.md`)*

---

## 8. Responsive Fire-TV-Regeln (`AFTKRT` & 4K-Flotte)

- **Referenz-Viewport:** `1920×1080 px` @ `320 dpi` = `960×540 dp` (exakt Fire TV Stick 4K Max). Alle Abmessungen und Typografie-Größen sind auf `960×540 dp` kalibriert und skalieren auf 4K-Ausgabe über Android-Density sauber mit.
- **Overscan-Sicherheit:** Keine interaktiven Elemente näher als `28 dp` vertikal oder `48 dp` rechts am Bildschirmrand.
- **Performance-Budget (60 fps auf `AFTKRT`):**
  - Keine teuren `Modifier.blur()`-Realtime-Filter auf scrollenden Listen (auf Android 11 / API 30 ohnehin nicht hardware-beschleunigt). Glass-Effekt wird durch abgestimmte Alpha-Flächen (`surfaceGlass`) + feine `1 dp`-Haarlinie realisiert.
  - Keine `Modifier.shadow`-Glows auf fokussierten Elementen → weniger Overdraw und stabilere Frame-Zeiten.
  - Bilder über Coil mit exakter Zielgröße (`SizeResolver`) laden, um RAM-Druck bei 80+ Postern gering zu halten.

---

## 9. Compose-Architektur (`:core:designsystem` & `:domain`)

```
:domain
 ├── model/AppThemePreset.kt          (4 Presets: VELVET_GALLERY, MIDNIGHT_SAPPHIRE, EMERALD_NOIR, ROYAL_AMETHYST)
 └── model/LibraryIconKey.kt          (Neu in D5 für SETTINGS-002: kuratiertes Enum + safe fallback)

:core:designsystem
 ├── theme/CinemaColorPalette.kt      (14 semantische Tokens, 0 hardcoded Farben in Features)
 ├── theme/CinemaTypography.kt        (9 verbindliche 10-Foot-TextStyles)
 ├── theme/CinemaSpacing.kt           (4dp-Raster + Overscan-Konstanten)
 ├── theme/CinemaShapes.kt            (chip, card, panel, pill)
 ├── theme/CinemaTheme.kt             (object CinemaTheme { colors, typography, spacing, shapes } via CompositionLocal)
 ├── components/CinemaActionButton.kt (kein Glow, 2dp-Kontur + Luminanzhub)
 ├── components/CinemaCards.kt        (CinemaPosterCard 2:3 + CinemaContinueCard 16:9, isolierte Bildskalierung)
 ├── components/CinemaHeroStage.kt    (wiederverwendbare Hero-Bühne für Home & Detail)
 └── components/CinemaLibraryIcons.kt (Mapping LibraryIconKey -> ImageVector in D5)
```

---

### 7.8 Fullscreen-Recommendation-Screensaver (`UX-007`, vorgemerkt)
- **Konzept:** Nach konfigurierbarer Inaktivität (Einstellung in `SETTINGS-001` → *Darstellung*) blendet Plexflix weich in einen ruhigen Fullscreen-Bildschirmschoner über.
- **Visuelle Strenge (`UX-007`):**
  - **100 % Full-Bleed-Artwork** (hochwertige Backdrops aus der eigenen Plex-Mediathek, langsamer Ken-Burns-Drift `1.00× → 1.04×` über `18 s`, sanfter Crossfade zwischen Empfehlungen).
  - **Ausschließlich der Titel** unten links über einem weichen Bottom-Scrim (`heroTitle`, reinweiß, keine Buttons, keine Metadaten, keine Uhr, keine Badges).
  - **Bedienung:** `CENTER` öffnet direkt die Detailseite des gezeigten Titels; jede andere Fernbedienungstaste blendet den Screensaver sofort wieder aus.

---

## 10. Offene Designentscheidungen zur PO-Freigabe

Bevor **D3** technisch gestartet wird, bitten wir um kurze Rückmeldung bzw. Bestätigung zu folgenden 4 Punkten:

| Nr. | Offene Designentscheidung | Option A *(Empfohlen)* | Option B *(Alternative)* |
| :--- | :--- | :--- | :--- |
| **OD-1** | **Standard-Cover-Dichte auf 1080p** | **7 Spalten** (`+2` Cover/Zeile, `102×153 dp`) – maximale Übersicht bei klarer 10-Foot-Lesbarkeit | **6 Spalten** (`+1` Cover/Zeile, `119×178 dp`) – etwas größere Poster |
| **OD-2** | **Cover-Dichte-Umschalter in Settings** | Optionaler Umschalter *Standard (7) / Kompakt (8) / Komfort (6)* in `SETTINGS-001` vorsehen | Feste Dichte pro Auflösung (7 auf 1080p, 8 auf 4K) |
| **OD-3** | **`LIBRARY-001` Alphabet-Leiste (`A–Z`)** | Dezent sichtbar am rechten Rand (`28 dp`), per `DPAD_RIGHT` fokussierbar | Erst einblenden, wenn Nutzer am rechten Rasterrand `DPAD_RIGHT` drückt |
| **OD-4** | **`SETTINGS-001` Zwei-Spalten-Kategorien** | Bereits strukturell in D5 anlegen (links 7 Kategorien, rechts Inhalte inkl. Themes & `SETTINGS-002`) | In D5 nur kompakte Theme-Karten + `SETTINGS-002`, volle 7-Kategorien-Struktur erst in M6.8 |

---

## 11. Empfehlung für die Umsetzung (D3 → D6 nach PO-Freigabe)

1. **D3 – Design-System & Theme-Engine:** Neues `CinemaTheme` (`colors`, `typography`, `spacing`, `shapes`), alle 4 spürbar unterscheidbaren Paletten, `CinemaActionButton` ohne Glow, Migration aller 10 hardcoded `Color(0x...)` in `PlexPlayerScreen` & `PlexConnectScreen`, PC-First Compose-Previews (`1920×1080`).
2. **D4 – Kern-Screens, Cards & Scroll/Fokus:** `HomeScreen`, `LibrarySectionScreen` (6-Spalten-Raster mit `fillMaxWidth()`), `MovieDetailScreen`, `SeriesDetailScreen` (`BESETZUNG`-Korrektur + deterministisches Scroll-to-Top), `CinemaPosterCard` & `CinemaContinueCard`.
3. **D5 – Settings-Theme-Vorschau & `SETTINGS-002` (Mediatheken-Icons):** `ThemePresetCard`-Auswahl oben in den Einstellungen + `LibraryIconKey`-Persistenz über `librarySectionId` + `CinemaLibraryIconPicker` + Anzeige in Sidebar & Mediathek-Header.
4. **D6 – Gesamt-QA & Fire-TV-Abnahme (inkl. Launcher-Kachel):** Vollständige Hardware-Abnahme auf `192.168.250.104:5555` inkl. visueller Prüfung der Fire-OS-8-Launcher-Kachel (`tv_banner_plexflix.png` & Adaptive Icon), Theme-Wechsel-Nachweis, `SETTINGS-002`-Persistenz nach Neustart und M6.2/M6.3-Vollregression.
