# Design-System-Umsetzung: Durchlauf inklusive PLAY-007 Fassung 7.1

Stand 2026-12-06 · Branch `Joe/Lead-Dev` · Basis `2572bd8`

Grundlage ist das Designsystem Chromatic Velvet mit Abschnitt 13 in Fassung 7.1 und den lokalen Exporten unter `Documents/Plexflix Chromatic Velvet/`. Es gibt keine neue Designrunde. Punkte mit Kennung **V** (nur Vorschlag, Freigabe E5 offen) wurden nicht umgesetzt.

---

## 1. Bestandsaufnahme

Kategorien:
- **1** – vollständig umgesetzt
- **2** – teilweise umgesetzt
- **3** – nicht umgesetzt
- **4** – keine Designgrundlage

Die Spalte „Nachher“ zeigt den Stand nach diesem Durchlauf.

| Bereich | Vorher | Nachher | Bemerkung |
|---|---|---|---|
| Typografie Manrope (Display) | 2 | 1 | `ManropeFontFamily` war seit `88a21ee` ein Alias auf Inter. Jetzt sind wieder echte Manrope-Schnitte (600/700/800) eingebunden. |
| Farbrollen `text-secondary` `#C4C2CC` | 3 | 1 | Neu als `CinemaColors.TextSecondary` / `palette.textSecondary` |
| Home (Hero, Reihen, Requests-Empfehlung) | 2 | 1 | Primär-Pill bleibt im Fokus Crimson (§6). Der Requests-Status kommt aus `RequestsStatusPolicy`. |
| Bibliothek | 2 | 1 | Amber-Kicker ersetzt durch `text-secondary` |
| Entdecken | 2 | 1* | Hero-Logos werden jetzt geladen. *Der Seitenrand 36 statt 44 dp ist ein V-Punkt und bleibt offen. |
| Suche | 2 | 2 | Logo im Fokuspanel ist eine offene Designfrage (REQ-001) |
| Einstellungen inkl. Plex-Home/Connect | 2 | 1* | Fokus ist Crimson mit weißer Innenkontur (E1). *Amber bleibt für Diagnose, PIN-Timer und Info (siehe §6). |
| Sidebar (Overlay) | 2 | 1* | Fokus-Pill ist Crimson mit weißer 1,5-dp-Kontur und ohne Schatten. *Panel-Tönung und Blur nach §4 sind T-Punkte und bleiben unverändert. |
| Plex-Detail Film/Serie | 2 | 1 | Der Titel-Fallback hat zwei Zeilen (96 dp) und wird nicht mehr abgeschnitten. |
| Requests-Detail Film | 2 | 1 | Logo oder Manrope-Fallback; Status allein aus der Policy |
| Requests-Detail Serie | 3 | 1 | Neu als vollständige Seite (siehe §3) |
| Dialoge (Request-Bestätigung) | 2 | 1 | Velvet-Dialog, für Serien mit Auswahlzusammenfassung |
| Alter Staffel-Dialog `SeerrRequestDialog` | 2 | 2 | Nur noch für Serien ohne TMDB-ID erreichbar (Legacy). Amber-Dekor entfernt. |
| Kontextmenüs / Popups | 1 | 1 | Unverändert (tvOS-Kontextmenü aus `8e7da4f`) |
| Lade-, Leer-, Fehler- und Offline-Zustände | 2 | 2 | Sie bleiben funktional korrekt (`8fa28f2`, `2db18d9`). Für einheitliche Leer- und Offline-Illustrationen gibt es keine Designgrundlage (Kategorie 4). |
| Übergänge / Fokus allgemein | 2 | 1 | Ein Fokus-Vokabular (E1); Primär-Pill nach §6 |
| Player-OSD (PLAY-007) | 2 | 1* | Fassung 7.1 umgesetzt. *Die Hardware-Abnahme (AC 12) ist offen. |
| Player-Ende-Overlay | 2 | 1 | Nach 13.10 / p8 |

---

## 2. Neu umgesetzt oder vervollständigt

### Typografie und Farben

- **Manrope:** echte Schriftdateien statt Inter-Alias.
- **`text-secondary`:** neue Farbrolle.
- **Amber nur für „Angefragt“ (D):** Amber als Dekorfarbe wurde in Browse, Bibliothek, Entdecken, Dialog, Komponenten, Sidebar, Detailreihen und Plex-Connect durch `TextSecondary` ersetzt.

### Fokus (E1, §6)

- **Sidebar:** `VelvetOverlaySidebar`
- **Einstellungen:** `AppleSettingsComponents`, `SettingsScreen`, `PlexHomeUserScreens`
- **Primär-Pills:** `HeroActionButton`, `CinemaPillButton`
- **Fokuszustand:** einheitlich Crimson mit weißer Kontur, ohne Schatten. Im Theme-Preset ersetzt die gewählte Akzentfarbe Crimson, genau wie bisher.

### Logos

- **Fallback-Höhe:** `PlexTitleLogoOrText` gibt dem Text-Fallback mindestens zwei Zeilen Platz.
- **Discover-Hero:** lädt die Logos der Hero-Slides (siehe §3).

### Requests

- **Serienseite:** neu, mit Staffelliste.
- **Statusfarben:** Home-Requests-Empfehlung und Ähnliche-Titel-Overlay nutzen `requestsStatusColor`.

### Player

- **OSD:** komplette Politur nach Fassung 7.1 (siehe §4).

---

## 3. Requests-Detailseiten und Logo-Integration

### Gemeinsame Basis

- **Bildschirm:** `SeerrDetailScreen` mit `SeerrDetailViewModel`. Beide wurden von `SeerrMovie*` umbenannt.
- **Routen:**
  - `seerr/movie/{tmdbId}` für Filme
  - `seerr/tv/{tmdbId}` für Serien (neu)
- **Navigation:** Beide Routen gehören zu `ENVIRONMENT_ROUTES`, haben also Chromatic Environment und Rück-Kette.
- **Seed:** gemeinsamer Schlüssel `seerr:<tmdbId>`. Ein Seed vom anderen Medientyp wird ignoriert.
- **Routing:** `RequestsCardNavigation` öffnet Serien mit tmdbId die Seite. Ohne tmdbId bleibt der Legacy-Dialog. `SeerrDetailRouter` lässt Serien zu.
- **Kein Plex-Kontext:** Requests-Titel zeigen keinen Fortschritt, kein „Weiterschauen“ und keinen Wiedergabestatus.

### Film

- **Fakten:** Jahr · Laufzeit · Genres · FSK.
- **Aktion:** „Anfragen“ nur bei `status.isRequestable`.
- **Bestätigung:** Velvet-Dialog.

### Serie (SE3, Designsystem 11.3 / 11.6)

**Fakten:** Jahr · „Serie“ · „n Staffeln“ · Genres · FSK. Gezählt werden nur reguläre Staffeln.

**Hero-Aktion „Staffeln anfragen“:**
- erscheint nur, wenn mindestens eine Staffel wählbar ist
- scrollt zur ersten anfragbaren Staffel und fokussiert sie

**Staffelliste (`SeerrSeasonList`):**
- **Zeilen:** 58 dp hoch, 8 dp Abstand, Radius 14.
- **Fokus:** Surface 80 % mit 2-dp-Kontur.
- **Auswahl:** Kästchen 22 dp mit Radius 6.
- **Nicht wählbare Staffeln:** zeigen das Statussymbol und das Statuswort aus `RequestsStatusPolicy`.
- **Specials:** stehen am Ende, abgetrennt durch eine Haarlinie und den Hinweis „Nicht in ‚Alle Staffeln‘ enthalten“.

**Aktionszeile:**
- „Anfragen (n)“ als Primär-Pill
- „Alle Staffeln“
- „Auswahl leeren“
- Die Auswahl selbst steuert `SeerrSeasonSelectionPolicy`.

**Bestätigungsdialog:** zeigt die Auswahlzusammenfassung. Fokus nach dem Schließen:
- auf „Anfragen (n)“, wenn noch etwas ausgewählt ist
- sonst auf die erste anfragbare Staffel

**Nach einer erfolgreichen Anfrage:**
- `applyRequestedStatus`, sofortige Rückmeldung
- Auswahl leeren
- Daten neu laden

**Requests:** In diesem Durchlauf wurden keine echten Requests ausgelöst. Auf dem Gerät wurde nur die Auswahl umgeschaltet. Der Anfrage-Ablauf ist durch Unit-Tests mit einem Fake-Seerr abgedeckt.

### Logo-Quellen (nur echte Logos)

| Fläche | Quelle | Fallback |
|---|---|---|
| Plex-Detail Film/Serie | Plex Clear-Logo | Manrope `detail-title`, max. 2 Zeilen |
| Requests-Detail Film/Serie | `RequestsTitleLogoResolver`: 1. Seerr `images.logos` (TMDB), 2. Plex Clear Logo aus dem Plex-Metadatendienst (`metadata.provider.plex.tv`, exakter TMDB-Abgleich, mit Konto-Token auf Deutsch, sonst öffentlich auf Englisch); beide Quellen parallel, Timeout 4 s | Manrope `detail-title`, max. 2 Zeilen |
| Home-Hero | Plex Clear-Logo (bestehend) | Manrope |
| Discover-Hero | 1. eigenes `logoUrl` des Items, 2. Plex Clear-Logo über `plexRef.ratingKey`, 3. `RequestsTitleLogoResolver`; nach 4 s Titel als Text, ein später eintreffendes Logo ersetzt ihn noch; nur für Hero-Slides | Manrope |
| Such-Fokuspanel | keine | Typografie. Ob ein Logo hinein soll, ist eine offene Designfrage (REQ-001). |

Seerr liefert in der Praxis kein Logo, weil die Seerr-Detail-API keine TMDB-Bilder mitschickt. Deshalb fragen die Requests-Seiten seit dem Nachtrag vom 2026-12-06 dieselbe Quelle wie die Startseite: das Plex Clear Logo, hier über Plex' Online-Metadaten. Der Abruf ist rein lesend und ändert keinen Plex Media Server. Auf dem Gerät geprüft: „Dexter: Wiedererwachen“ (deutsches Logo), „Trinity“, „Hope“, Discover-Hero mit „Clayface“, „Avengers: Doomsday“, „Dune: Part Three“ und „Das heilige Juwel“. Hat auch Plex kein Logo, bleibt der Manrope-Titel; das ist das richtige Ergebnis und kein Fehler. Dunkle Logos auf dunklem Bild (zum Beispiel „Die Odyssee“) sind als T9 offen. Eine Aufhellung oder Kontur ist nicht spezifiziert und wurde deshalb nicht erfunden.

---

## 4. PLAY-007 gegen Fassung 7.1 (13.14)

Umgesetzt in `PlayerOsd.kt`, `PlexPlayerScreen.kt` und `PlayerPreviewScreen.kt`. Die Tastenlogik stammt aus `8bfba90`–`2572bd8` und blieb unverändert.

| AC | Inhalt | Stand |
|---|---|---|
| 1 | Maße und Positionen 13.4/13.5, Unterkante 510 dp | im Code umgesetzt |
| 2 | nur Play/Pause weiß gefüllt; Transportabstand 16 dp, zentriert | im Code umgesetzt |
| 3 | Einstellungen, ⏮ und ⏭ 40 dp mit 20-dp-Icons; Sprünge 44; Play/Pause 56 | im Code umgesetzt |
| 4 | Meta und Restzeit `#C4C2CC`; Scrims oben 196 dp (0,80 → 0,72 → 0), unten 212 dp (0 → 0,72 → 0,90) | im Code umgesetzt. Prüfung mit hellem Testbild auf dem Gerät offen. |
| 5 | Kein Positions- oder Breitensprung beim Fokuswechsel; Wert-Label nur über Opacity, max. 168 dp | umgesetzt: feste 40-dp-Kreise, Label bei x = 208, `animateContentSize` entfernt |
| 6 | Tastenziele nach 13.9 | aus PLAY-007.1, unverändert |
| 7 | Überspring-Aktion bei `top = 320 dp` | umgesetzt |
| 8 | Puffer-Bogen nur über `rotationZ`, unterscheidbar von der Fokuskontur | umgesetzt (74 dp, 3 dp, 90°, 1000 ms linear, Fade 150 ms) |
| 9 | Vorherige/nächste Folge, leere Slots, Ende-Overlay 13.7/13.10 | umgesetzt (Overlay mit Spalte 460, Bild 184×104) |
| 10 | Springen ohne OSD, Kapsel | aus PLAY-007.2, unverändert |
| 11 | Endzeit 24 h, entfällt bei unbekannter Dauer | bestehend, unverändert |
| 12 | Physische Abnahme Fire TV, 3 m, Frame-Drops | **offen**, nicht durchgeführt |

**Verbindliche Abweichungen** aus 7.1 wurden übernommen. Der Lade-Spinner beim Sitzungsaufbau (`isLoadingSession`) bleibt, denn er zeigt keinen Puffer-Zustand.

**Overscan-Prüfpunkt:** Die Unterkante des Puffer-Bogens liegt bei etwa 519 dp. Der Playback Specialist prüft das auf dem Gerät.

---

## 5. Tests, Builds und Hardware

### Unit-Tests

`./gradlew testDebugUnitTest :domain:test`: 968 Tests, 0 Fehler.

Neue oder angepasste Tests:
- `RequestsCardNavigationTest`
- `SeerrHeroInfoTest` (3 neue Serienfälle)
- `SeerrMovieDetailTest` (Router, 3 Serien-ViewModel-Fälle)
- `TopLevelRoutesTest`

### Builds

- `assembleDebug`: erfolgreich.
- `assembleRelease`: erfolgreich, aber unsigniert, weil kein Keystore konfiguriert ist und keiner gelesen wurde.

### Installation

`adb install -r` auf dem Fire TV Stick 4K Max (`192.168.250.104`), ohne Deinstallation.

### Geräteprüfung per ADB-Tastenevents (nicht mit der physischen Fernbedienung)

Geprüft:
- Profilauswahl
- Home mit Manrope-Hero-Titel
- Sidebar-Fokus mit weißer Kontur (aktives Preset Emerald, darum grün)
- Discover-Hero
- Requests-Filmseite
- Requests-Serienseite „Dexter: Wiedererwachen“:
  - Meta und Status
  - „Staffeln anfragen“
  - Staffel-Auswahl umschalten
  - BACK-Kette Liste → Aktion → Ursprungskarte
  - zweizeiliger Titel

Zwei Befunde auf dem Gerät wurden behoben und erneut geprüft:
- BACK ohne Environment auf der Serienseite
- abgeschnittener Fallback-Titel

### Nicht auf dem Gerät geprüft

- **Player:** Wiedergabe meldet Fortschritt an den Plex Media Server, und Änderungen dort schließen die Vorgaben aus. Damit sind AC 4 (Gerät), AC 12 und der Overscan-Prüfpunkt offen.

---

## 6. Offene Punkte

| Punkt | Art |
|---|---|
| PLAY-007 AC 12 und Overscan 519 dp | Abnahme durch Playback Specialist / PO |
| Logo im Such-Fokuspanel | Designfrage (REQ-001) |
| Dunkle Logos auf dunklem Bild | T9, nicht spezifiziert |
| Amber in Plex-Connect (Info, PIN-Timer), in Diagnose-Zeilen der Einstellungen, im aktiven Zustand der IconPill und im Rang-Label | Keine Designfestlegung, ob das Status oder Dekor ist. Bewusst unverändert. |
| Sidebar-Panel Tönung/Blur §4 | T-Punkt |
| `sectionTitle` 18/24, Eyebrow → Reihentitel, Discover-Rand 44 dp | V-Punkte, Freigabe E5 offen |
| Legacy-Staffeldialog für Serien ohne TMDB-ID | bleibt, bis die Datenlage geklärt ist |
| Leer- und Offline-Illustrationen | keine Designgrundlage (Kategorie 4) |
| Signierter Release-Build | Keystore-Konfiguration beim PO |
| UX-011, UX-014, HOME-002 und weitere Wunsch-Einträge | PO- und Designentscheidung |
