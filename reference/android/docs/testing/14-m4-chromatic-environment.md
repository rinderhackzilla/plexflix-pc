# M4 – Chromatic Environment: Umsetzung und Messung

**Datum:** 2026-12-03 · **Gerät:** AFTKRT (Fire OS 8.1.8.6, API 30), Profil Rinderhack, keine Wiedergabe, keine Seerr-Anfragen
**Grundlage:** Architekturbericht Chromatic Velvet (Abschnitte 5–7), Designsystem Abschnitt 1, 3, 6, M0- und Readiness-Messungen
Werte: Median [Min–Max], n = 5. Rohdaten: `m4-chromatic/`. M8 ist **nicht** begonnen.

## 1. Komponenten und Datenfluss

```text
Home / Discover (Seite)
  ChromaticHeroBackdrop(owner, aktives Item, Routen-Palette?)
     │ ArtworkEnvironmentResolver: Coil (Auth-Header, Disk-Cache) → 1 Decode, Software-Bitmap
     │   → Hintergrund-Thread (limitedParallelism 1): Abtastung 96×54 + Fingerprint → Palette (Cache)
     │ StageScene = Bild + Palette + Identität (atomar)
     ▼
EnvironmentHost (Shell, ein Fortschrittswert)
     ├── Raum: RoomTransition (Keyframes von → OKLCH-Mitte → nach)  → ChromaticEnvironmentSurface (hinter NavHost)
     └── Bühne: StageBlend (≤ 3 Ebenen, Gewichte Σ = 1)             → ChromaticHeroBackdrop (scrollt mit dem Hero)
```

| Ort | Komponente | Aufgabe |
|---|---|---|
| `:domain` `artwork/` | `Oklch` | OKLab/OKLCH mit den Matrizen der Referenz, Gamut per Chroma-Reduktion, Mischen auf kürzerem Farbtonbogen |
| ″ | `ArtworkPalette`, `ArtworkContrastClass`, `ArtworkFallbackMode` | Modell; die beiden Enums sind aus `VelvetFeatureCard.kt` hierher verschoben (Typalias erhält alte Aufrufer), Modus `NEUTRAL` ergänzt |
| ″ | `ArtworkPaletteExtractor` | Port von `referenz-extraktion.py`, inkl. Pillow-BOX-Resampling in 8 Bit |
| ″ | `ArtworkIdentity` | `sourceKey` ohne Host, Größe, Token (Plex: Server + innerer Pfad, TMDB: Datei ohne Größensegment) |
| ″ | `ArtworkPaletteCache` | LRU 256: Fingerprint → Palette, Identität → Fingerprint |
| ″ | `StageBlend`, `RoomTransition`, `EnvironmentFallback` | Übergangsgewichte, Unterbrechung, Raum-Keyframes, Fallback-Reihenfolge |
| `designsystem/environment/` | `ArtworkEnvironmentResolver`, `StageScene` | Laden, Abtasten im Hintergrund, atomares Ergebnis |
| ″ | `EnvironmentHost`, `LocalEnvironmentHost`, `RouteEnvironments` | Zustand, ein `Animatable`, je Seite gespeicherte Szene, Bitmap-Freigabe, `onTrimMemory` |
| ″ | `ChromaticEnvironmentSurface` | einziger Raum-Renderer: zwei feste Offscreen-Layer (Slots) |
| ″ | `ChromaticHeroBackdrop` | Bühne 430 dp; Ruhe: Bild + Scrim + `DstIn`; Übergang: vormaskierte Bitmaps mit `BlendMode.Plus` |
| ″ | `StagePainting` | Maske, Textzonen-Scrim, 115°-Raumverlauf, Vormaskierung (nur Hintergrund) |

### Verbindliche Entscheidungen – Umsetzung

| # | Entscheidung | Umsetzung |
|---|---|---|
| 1 | Raum als gecachter Layer | Je Keyframe ein Offscreen-Layer. Übergang = Alpha zweier Layer; jeder Layer wird je Übergangshälfte **einmal** gerastert, nie pro Frame. Die OKLCH-Mitte als Keyframe verhindert graue Zwischentöne |
| 2 | `DstIn` in Ruhe, beim Scrollen | Ruhezustand zeichnet Bild + Scrim + `DstIn`-Maske im Offscreen-Layer; Scrollen ändert nur `translationY` |
| 3 | Überblendung nur vormaskiert + `Plus` | Während des Übergangs werden nur vormaskierte Bitmaps mit Gewicht und `BlendMode.Plus` addiert |
| 4 | Vormaskierung im Hintergrund | `StagePainting.premask` läuft auf dem Resolver-Thread; der Übergang startet erst, wenn alle Ebenen fertig sind |
| 5 | Compose-Dithering | Raum und Ruhe-Bühne mit Compose-Brushes; CPU-Vormaskierung mit `Paint.isDither` |
| 6 | Bild und Palette atomar | `StageScene` entsteht nur komplett; der Host startet Raum und Bühne im selben Frame |
| 7 | Keine Live-Captures, kein Player | Kein Capture; der Raum ist auf der Player-Route nicht gemountet; keine Player-Datei geändert |
| 8 | Vorhandene Modelle | Enums verschoben statt dupliziert, `VelvetHeroSlider` weiterverwendet (Parameter `artworkOnStage`) |

### Regeln

- **Home:** Raum folgt dem aktiven Slide, Bühne zeigt ihn.
- **Discover:** Raum fest Mineralblau → Pflaume, auch beim Slide-Wechsel. Die Bühne wechselt das Bild, die Scrimstärke folgt der Kontrastklasse des Artworks.
- **Andere Seiten:** unverändert deckend. Der Raum wird 700 ms nach dem Verlassen von Home/Discover entfernt (Ende des NavHost-Fades), auf der Player-Route sofort.
- **Fallback:** Bis eine Szene fertig ist, bleibt der alte Raum stehen. Schlägt das Bild fehl, bleibt der Raum (oder die zuletzt bekannte Palette dieses Artworks), und die Bühne blendet aus. Vor dem ersten Artwork gilt der neutrale Velvet-Raum der Referenz, nie Schwarz.
- **Unterbrechung:** Ein neuer Wechsel startet vom sichtbaren Mischzustand. Es gibt keine Warteschlange und höchstens 3 Bühnenebenen.
- **Zurück zu einer Seite:** Ihre gespeicherte Szene ist sofort da.
- **Reduzierte Bewegung:** Die Animation folgt der System-Animationsskala von Compose. Am Gerät **nicht geprüft**.

## 2. Geänderte Dateien

- **Neu:** `domain/…/artwork/` (6 Dateien), `domain/src/test/…/artwork/` (2 Testklassen), `domain/src/test/resources/artwork/` (7 Testbilder + Sollwerte der Referenz), `core/designsystem/…/environment/` (4 Dateien), dieser Bericht, `m4-chromatic/`.
- **Geändert:**
  - `MainActivity.kt`: Host, Raum hinter dem NavHost, Player-Ausschluss.
  - `BrowseScreens.kt` (nur `HomeScreenContent`): Bühne, transparente Liste.
  - `DiscoverScreens.kt`: Bühne, Routenraum, transparente Fläche.
  - `VelvetHomeComponents.kt`: Bild und Vignetten im Hero abschaltbar.
  - `VelvetFeatureCard.kt`: Enums als Typalias.
  - `scripts/m0-chromatic-firetv.py`: Befehl `m4`.
- **Nicht geändert:** Detailseiten (M5), Sidebar und Blur (M8), Player, Mapper (`art ?: thumb`, M3), ADRs, `TERMINOLOGY.md`, ROADMAP, Backlog.

## 3. Automatisierte Tests und Build

`gradlew --no-build-cache test :app:assembleDebug :app:assembleRelease`: **BUILD SUCCESSFUL**, 114 Testsuiten, 594 Tests, 0 Fehler (vorher 573; +21 neu).

| Bereich | Tests |
|---|---|
| Palette | Referenzparität: Für 7 synthetische Bilder (alle 3 Kontrastklassen, Neutralfall, Oliv-Zweig, Rauschen) liefert der Kotlin-Port **exakt dieselben Hex-Werte** wie `referenz-extraktion.py`. Dazu Determinismus, Normalisierungsgrenzen, Poster-Modus |
| Identität | Host/Größe/Token ignoriert; neuer Plex-Pfad = neue Identität; Server getrennt; TMDB ohne Größensegment |
| Cache | gleiche Pixel unter neuer URL = Treffer; neue Pixel unter alter URL = neue Palette; LRU-Grenze; letzte bekannte Palette ohne Bild; Poster/Backdrop getrennt |
| Übergang | OKLCH-Mitte gegenüberliegender Töne behält Chroma (Blend verliert sie); kürzester Bogen; Endpunkte exakt; Raum-Keyframes stetig (≤ 2 Stufen je 1 % Fortschritt); Gewichte Σ = 1; Unterbrechung stetig, ≤ 3 Ebenen; Ausblenden zur Raumfarbe |
| Fallback | Route → Szene → letzte bekannte → aktuelle → neutral; nie Schwarz |

Nicht automatisiert: Compose-Darstellung, Host-Zustandsmaschine mit Animation (keine UI-Testinfrastruktur, P13).

## 4. Fire-TV-Prüfungen (manuell gesteuert, getrennt von den Tests)

Installiert ausschließlich per Update (`install -r`), App-Daten erhalten (`firstInstallTime` 2026-11-27 unverändert). Navigation nur per D-Pad; CENTER nur für Profilwahl Rinderhack und den Sidebar-Eintrag „Entdecken“/„Startseite“ nach Fokusprüfung per Screenshot.

| Prüfung | Ergebnis | Beleg |
|---|---|---|
| Home: Raum aus aktivem Slide, Bühne ohne Kante, kein Schwarz | **BESTANDEN** | `home-contact.png` |
| Scrollen ans Listenende: Raumfarbe bleibt | **BESTANDEN** | `home-contact.png` (Mitte) |
| 10 schnelle Wechsel: Palette passt zum letzten Bild | **BESTANDEN** (5 von 5) | `fast10-contact.png` |
| Discover: Routenraum schon im Ladezustand, konstant bei Slide-Wechsel, am Listenende sichtbar | **BESTANDEN** | `discover-contact.png` |
| Zurück zu Home: gespeichertes Environment nach 0,2 s da | **BESTANDEN** | `back-home-contact.png` |
| D-Pad: Hero LINKS/RECHTS wechselt Slides, Sidebar per LINKS aus Reihen, Fokus unverändert | **BESTANDEN** (keine Abweichung beobachtet) | Messläufe |
| PO-Sichtprüfung am TV | Rückmeldung PO: „die farbigere Fassung war sehr viel besser“ (Vergleich mit dem Stand vor M4) | – |
| Banding im Raum (Sichtprüfung 3 m) | **NICHT GEMESSEN** in M4 (M0.3 bestätigte Compose-Dithering) | – |
| Player-Start und -Rückkehr | **NICHT GEMESSEN** (keine Wiedergabe erlaubt); Code: Raum auf Player-Route nicht gemountet | – |
| Reduzierte Bewegung | **NICHT GEMESSEN** | – |

## 5. Performance und Speicher (release-ähnlich, AOT `speed`)

Gleiche Abläufe auf dem Stand **vor M4** (`0183d09`) und mit M4, je 5 Läufe hintereinander:

| Fall | Build | p95 ms | p99 ms | Jank % | GPU p95 ms | PSS MB | Grafik MB | Native MB |
|---|---|---|---|---|---|---|---|---|
| Home ruhend (Rotation läuft) | vor M4 | 93 [77–101] | 97 | 100 | 41 | 165 | 44 | 22 |
| | M4 | **40** [38–61] | 44 | 92 | 27 | 242 [233–259] | 91 | 42 |
| Home scrollen | vor M4 | 65 [61–150] | 81 | 98 | 32 | 169 | 44 | 24 |
| | M4 | **57** [44–133] | 77 | 82 | 29 | 243 [231–260] | 91 | 41 |
| Slide-Wechsel (5 ×, je 2 s) | vor M4 | 69 [65–69] | 85 | 100 | 42 | 166 | 44 | 22 |
| | M4 | **34** [30–36] | 40 | 90 | 26 | 252 [242–258] | 111 | 35 |
| 10 schnelle Wechsel | vor M4 | 69 [61–105] | 89 | 100 | 34 | 167 | 44 | 22 |
| | M4 | **38** [32–53] | 46 | 94 | 27 | 264 [249–281] | 111 | 49 |
| Sidebar offen (Live-Blur 8, unverändert) | vor M4 | 105 [105–109] | 113 | 79 | 47 | 168 | 44 | 22 |
| | M4 | **27** [26–32] | 40 | 53 | 20 | 271 [265–278] | 111 | 49 |

Vollständige Tabelle mit fps, p50, CPU: `m4-chromatic/summary.md`.

- **Frametimes:** In allen Fällen besser als vorher. Der Grund ist der Wegfall von zwei gleichzeitig dekodierten Hero-Bildern im `Crossfade` mit je drei Vignetten-Verläufen.
- **Ziele verfehlt:** Das Architekturziel (Slide-Wechsel p95 ≤ 16,7 ms, Jank < 5 %) wird **nicht** erreicht. Die GPU braucht während eines Übergangs ≈ 26 ms je Frame, also etwa 38 fps.
- **Palette:** Abtastung und Palette im Hintergrund dauern p50 24 ms, p95 32 ms, max 39 ms (n = 76). Das Ziel p95 ≤ 40 ms ist erreicht, der Main Thread wird nicht belastet. Palettencache: 75 Treffer, 4 Extraktionen (eine je Hero-Slide) im ganzen Lauf.
- **Speicher: Ziel verfehlt.** PSS liegt bei **+77 bis +103 MB** gegenüber dem Stand vor M4. Das Budget waren +25 bis 30 MB.
  - **Feste Grundlast (+24 MB GPU, schon vor dem ersten Übergang gemessen):** drei Offscreen-Flächen, nämlich zwei Raum-Slots (je 8,3 MB) und die `DstIn`-Bühne (6,6 MB). Sie folgen direkt aus den Entscheidungen 1 und 2.
  - **Texturwechsel (≈ 35–45 MB GPU):** Jeder Wechsel lädt eine neue Bild- und eine neue Masken-Textur hoch. HWUI gibt freigegebene Texturen erst nach ≈ 30 s Nichtnutzung frei („purgeable“, laut `gfxinfo` 35–50 MB). Bei 7 s Rotation liegen dauerhaft mehrere Wechsel im Cache. Ein Memory-Trim gibt den Treiberspeicher nicht zurück.
  - **Native (+13 bis 27 MB):** Software-Bitmaps (1280 × 720 = 3,7 MB) und vormaskierte Bitmaps; schwankt mit dem GC.
  - **Bereits umgesetzte Gegenmaßnahmen:** feste Raum-Slots, explizite Freigabe der Übergangs-Bitmaps, Wiederverwendung der Ziel-Maske als nächster Startlayer, Software-Kopien nicht im Coil-Speicher-Cache, nur ein vorgeladener Slide. Sie halbierten die Bake-Arbeit, senkten den Speicher aber kaum messbar.

## 6. Bekannte Einschränkungen

1. **Speicher über Budget** (siehe 5). Ohne Architekturänderung nicht wesentlich zu senken. Optionen zur Entscheidung (Architekt/PO):
   - Bühne auch in Ruhe aus der vormaskierten Bitmap zeichnen (spart 6,6 MB, weicht von Entscheidung 2 ab).
   - Vormaskierung auf der GPU in festen Layer-Slots statt als CPU-Bitmaps. Das vermeidet den Texturwechsel und weicht von Entscheidung 3 im Wortlaut ab.
   - Rotation langsamer oder bei Inaktivität pausieren.
2. **Slide-Wechsel ≈ 38 fps** während 500 ms (GPU-gebunden). Besser als heute, aber unter dem Ziel.
3. Der Hero-Text (`Crossfade` 550 ms) wechselt sofort, die Bühne erst, wenn die Szene bereit ist. Mit vorgeladenem Folgeslide sind das wenige Frames, ohne Vorladen bis ≈ 250 ms (Decode).
4. Die Bühne ist auf Home 430 dp hoch. Die Layouthöhe des Heros (300–340 dp) und die Reihenpositionen sind **unverändert**, damit es keine Layoutverschiebung gibt. Das Layout auf 430 dp nach Mockup gehört zu M6.
5. Nicht umgesetzt (gehört in andere Meilensteine):
   - Persistenz des Palettencaches (SOLL)
   - Löschen bei Abmeldung (M3)
   - Mapper-Fix `art ?: thumb` (M3): Poster-als-Backdrop werden weiterhin als Backdrop behandelt
   - explizite NavHost-Übergänge (Standard-Fade bleibt)
   - Pause bei offener Sidebar (M8)
   - Detail-, Mediatheken-, Such- und Einstellungsseiten (M5, M9)
6. Überblendung bei **480 dp** ist nur im Readiness-Spike gemessen (60 fps, exakte Deckung). Produktiv nutzt M4 ausschließlich 430 dp; 480 dp kommt mit M5.
7. HIGH_DARK und NEUTRAL sind nur mit synthetischen Bildern geprüft; die Originalartworks der Referenz fehlen (AC 8 nicht reproduzierbar).
8. Dokumentation laut Architektur noch offen: ADR-015/016 sowie Terminologie für Environment, Raum und Bühne.

## 7. Empfehlung

- M4 ist funktional vollständig und visuell vom PO positiv bewertet. Die Performance ist besser als der bisherige Stand, Speicher und Übergangs-Framerate verfehlen aber die Architekturziele.
- **Vor M5/M6 entscheiden:** Speicheroption 1 oder 2 aus Abschnitt 6. Option 2 hat den größten Hebel und sollte als kurzer Spike gemessen werden. Danach das Speicherbudget neu festlegen.
- **M5 (Detailseiten)** kann auf dem Host aufbauen. Dafür sind `RoomTransition`/`StageBlend` bereits größenunabhängig, die 480-dp-Bühne braucht nur einen Parameter.
- **M8** bleibt gesperrt.
