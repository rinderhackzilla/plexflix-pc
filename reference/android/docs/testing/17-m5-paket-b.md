# M5 Paket B: AP2 + AP3 (Environment-Lebenszyklus, Film-Detailseite)

Stand 2026-12-04 · Branch `Joe/Lead-Dev` · keine Pushes · Stopp nach AP2 + AP3 (AP4–AP6 gesperrt)

## 1. Ausgangsstand

- **Basis:** `590df04` (AP0/AP1-Bericht).
- **AP-P übernommen:** `27aa9bc` feat(player) „fromStart“, per `git merge --ff-only`, ohne Rebase oder Merge-Commit.
  - Enthält `ResumePolicy.resolveStartPositionMs(fromStart)`.
  - Enthält die Player-Route `player/{ratingKey}?fromStart={fromStart}` (Standard `false`) und `Routes.player(ratingKey, fromStart)`.
  - Bestehende Aufrufe ohne `fromStart` verhalten sich unverändert.
- **Enthalten und geprüft:** AP0 `a768521` und AP1 `d26adf1`, `3f0e192`, beide Vorfahren von `27aa9bc`.
- **Unberührt:**
  - geschützte Dateien (`FEATURE_BACKLOG.md`, `ROADMAP.md`, `features/player/build.gradle.kts`, Player-Probe-Ordner, `play005-…`, `temp-evidence/`)
  - fremde untracked Dateien, andere Worktrees und `main`
- **Architekturplan nicht auffindbar:** Der im Auftrag genannte M5-Architekturplan (`activate`/`retainOnly`/`DetailSeedStore`) lag weder im Repo noch in `Documents/Plexflix Chromatic Velvet` noch in den Anhängen.
  - AP2 folgt deshalb den ausdrücklichen Vorgaben des Auftrags und `M5-DETAILSEITEN.md` (T-M5-1, 10.7–10.9).
  - Abweichungen zum Plan sind möglich und sollten bei der Abnahme gegengeprüft werden.

## 2. AP2: Lebenszyklus des EnvironmentHost

| Regel | Umsetzung |
|---|---|
| Eine Besitzer-ID je `NavBackStackEntry` | `LocalEnvironmentOwner` = `entry.id`. Gesetzt in `MainActivity` (`EnvironmentPage`) für Home, Discover und Film. `ChromaticHeroBackdrop` liest es, die festen IDs `"home"`/`"discover"` entfallen. |
| `activate(entryId)` | Wird bei jedem Wechsel des Back-Stack-Eintrags auf einer Raum-Route aufgerufen. Bricht ausstehende Ergebnisse der vorigen Seite ab. Eine gespeicherte Palette startet sofort den Raumübergang (500 ms, OKLCH-Mitte), die gespeicherte Bühne wird ohne Warten auf das Bild gezeichnet. Eine unbekannte Seite behält den aktuellen Raum, bis ihr eigenes Ergebnis kommt. |
| Nur der aktive Besitzer ändert den Raum | `EnvironmentOwnership.report()`. Ergebnisse inaktiver Besitzer werden nur für deren Rückkehr gespeichert (`keepForReturn`). `commit()` prüft den Besitzer nach dem Backen der Bitmaps erneut. |
| Späte Ergebnisse | Ergebnisse einer verlassenen Seite erreichen den sichtbaren Raum nie. Nach `retainOnly` werden Ergebnisse vergessener Einträge ganz ignoriert. |
| `retainOnly(ids)` | Behält Paletten für alle Einträge im Back-Stack, vollständige Szenen nur für die obersten zwei (sichtbare Seite und BACK-Ziel). Gibt nicht mehr benötigte vorgemaskierte Bitmaps frei. |
| Fehlendes Bild | Ohne Backdrop und Poster gilt der neutrale Raum `ArtworkPalette.NEUTRAL` ohne Bühne (10.9, Stufe 4). |
| Ladefehler | Zuerst die zuletzt bekannte Palette des Artworks, dann die gespeicherte Palette der Seite, dann der aktuelle Raum, dann neutral. |
| Poster/Backdrop getrennt | `posterOnStage = false` (Film): Das Poster färbt den Raum, kommt aber nie gestreckt auf die Bühne. |
| Routenregeln | Raum-Routen sind Home, Discover und Film (`ENVIRONMENT_ROUTES`). Der Player blendet den Raum aus (nicht gemountet), der gespeicherte Zustand bleibt. Deckende Routen (Bibliothek, Serie, Darsteller, Einstellungen) aktivieren nichts, der Raum wird wie in M4 nach 700 ms ausgeblendet. |

**Dateien:**
- `domain/…/artwork/EnvironmentOwnership.kt` (neu)
- `core/designsystem/…/environment/EnvironmentHost.kt`
- `core/designsystem/…/environment/ChromaticEnvironment.kt`
- `app/…/MainActivity.kt`
- je eine Zeile in `BrowseScreens.kt` (Home) und `DiscoverScreens.kt`

**Verhaltensänderung für Home und Discover:** Ein Hero-Titel ganz ohne Bild ergibt jetzt den neutralen Raum, statt den vorigen Raum zu behalten (Designregel 10.9). Sonst bleiben beide unverändert.

## 3. AP3: Film-Detailseite „Der Titel wird zum Raum“

| Punkt | Umsetzung |
|---|---|
| Seite | Transparent über dem Raum, ohne Hintergrund mit Obsidian. |
| Bühne | 480 dp, `ChromaticHeroBackdrop` hinter der Liste, scrollt mit dem Hero. |
| Hero und Aktionen | Hero-Inhalt in 448 dp. Unterkante der Aktionen fest bei 412 dp. Der Textblock wächst nach oben. |
| Logo/Titel | Logo bis 370 × 92 dp. Sonst Titel 44/47 (`detail-title`), ab 29 Zeichen 36/40 (`hero-title`). |
| Metazeile | Eine Zeile, höchstens 540 dp, `MovieHeroInfo`. Bis zu drei Technik-Chips ohne HDR/Dolby Vision, dann Jahr, Laufzeit, bis zu zwei Genres, Altersfreigabe (FSK nur nachgewiesen deutsch, sonst Rohwert wie `PG-13`), Stern und Bewertung (`9,2`) nur bei gültigem Wert. Leere Felder entfallen ohne Lücke. |
| Fortschritt | Aus `viewOffsetMs`/`durationMs` (AP1): Balken 96 × 3 dp und „Noch X Min“. Laufzeit aus `durationMs`, sonst `runtimeMinutes`. |
| Beschreibung | Höchstens 3 Zeilen, 350 dp, ohne Platzhalter, entfällt wenn leer. **Weicht von der neuen Synopsis-Vorgabe ab, siehe Abschnitt 7.** |
| Aktionen | „Abspielen“ oder „Fortsetzen (XX%)“, „Von Anfang“ nur bei Fortschritt (`Routes.player(id, fromStart = true)`), „Trailer ansehen“ nur mit Trailer. Der Trailer steht zuletzt, beim Laden verschiebt sich also nichts. |
| Fallbacks | Stufe 3 (nur Poster): 212 × 318 dp oben rechts bei 52 dp, Radius 12, Schatten, Raum aus dem Poster. Stufe 4: neutral. Ein Seed ohne Backdrop zeigt noch kein Poster, sondern wartet auf das Detail. |
| `DetailSeedStore` | `openMovie()` in `MainActivity` speichert die Karte (höchstens 8, LRU). Die Seite zeigt `heroFor(id, detail)`: das Detail mit derselben ID, sonst den Seed. Nichts wird erfunden. |
| Reihen | Besetzung: runde Porträts 84 dp, Karten 104 dp, Name und Rolle einzeilig. Ähnliche Filme: Poster 122 dp. Beides als optionale Parameter, Serie und Darstellerseite bleiben unverändert. |
| Titelanker | Erscheint, sobald die Aktionen den Bildschirm verlassen (180 ms Einblendung). Logo 30 dp oder Titel, dazu Jahr und Laufzeit auf einem 84-dp-Band in `env-base`. Nicht fokussierbar. |
| Scrollen | Der Hero rollt nur zurück, wenn der Fokus auf eine Aktion geht. Eine fokussierte Reihe steht 82 dp unter der Oberkante, die Reihen selbst scrollen weiter mit dem Standardverhalten. |
| Fokus | Startfokus auf der Primäraktion, nach der Rückkehr aus dem Player auf der zuletzt genutzten Aktion (`rememberSaveable`). Der Startfokus greift nie, wenn eine Reihen-Wiederherstellung aussteht oder die Seite schon Fokus hat. UP aus der ersten Reihe führt immer zur Primäraktion. |
| BACK | `detailBackStep`: (1) Overlay schließen, (2) aus den Reihen zur Primäraktion und nach oben rollen, (3) von dort zur Herkunft, Fokus auf der öffnenden Karte (`NavigationFocusStore`, unverändert). |
| Sidebar | Auf Detailseiten nicht erreichbar (Route nicht Top-Level, unverändert). |

**Dateien:**
- `MovieDetailScreen.kt`, `MovieDetailHero.kt` (neu)
- `domain/…/model/MovieHeroInfo.kt` (neu), `DetailSeedStore.kt` (neu)
- `BrowseScreens.kt` (`RoundCastRow`, Parameter für `SimilarContentRow`)
- `CinemaComponents.kt` (`cardWidth`/`startPadding` an `PosterCard`/`PosterMediaRow`/`CinemaMediaRow`)
- `MainActivity.kt`

**Unverändert:** `DetailHero.kt` (Seriendetail, AP4), Sidebar, Blur, Player.

## 4. Tests (JVM)

- **`EnvironmentOwnershipTest`** (7):
  - inaktive Besitzer ändern den Raum nicht
  - `activate` stellt die gespeicherte Palette sofort wieder her
  - späte Ergebnisse bleiben unsichtbar
  - `retainOnly` vergisst Einträge und gibt Szenen frei (nur die obersten zwei behalten)
  - der Player oben behält die Szene der Seite darunter
  - neutral ohne Bild, bei Fehler die letzte bekannte Palette
- **`MovieDetailTest`** (9):
  - Aktionen und `fromStart`, Fortschritt und Restzeit
  - Metazeile (Chips ohne HDR, Genres, Freigabe, Bewertung), FSK und ungültige Werte
  - Laufzeit-/Fortschritts-Fallback
  - Seed (gleiche ID, kein erfundener Backdrop)
  - BACK-Stufen samt Shell-Entscheidung, Sidebar geschlossen
- **Gesamt:** 445 JVM-Tests (`:domain:test` 243, `testDebugUnitTest` 202), 0 Fehler. `:app:assembleDebug` und ein release-ähnlicher Build sind erfolgreich.
- **Nicht als JVM-Test abgedeckt:** Compose-Fokus und BACK im echten Baum. Das Projekt hat keine UI-Testumgebung. Geprüft wurde es auf dem Gerät (Abschnitt 5).

## 5. Fire TV (AFTKRT, `192.168.250.104:5555`)

- **Build und Installation:** Release-ähnlicher Build (`m4-relike.init.gradle`), installiert als Update (`firstInstallTime` 2026-11-27 erhalten), AOT `speed`.
- **Ablauf:** Profil Rinderhack ohne PIN. Ein Lauf von etwa 25 Minuten, zwei Kontrollwiederholungen.
- **Belege:** `docs/testing/m5-paket-b/` (Screenshots verkleinert, `gfxinfo`-Rohdaten).

**Physisch geprüft (Screenshots):**

| Fall | Ergebnis |
|---|---|
| Home → „Avengers: Infinity War“ (Für dich empfohlen), ohne gecachte Palette | Kein schwarzer oder grauer Zwischenzustand. Nach etwa 250 ms stehen Raum, Bühne und Text, das Logo lädt nach, ohne dass die Aktionen verrutschen (`03`, `04`). |
| Layout | Logo, Metazeile `4K · DD+ · 2018 · 150 Min · Action · Adventure · PG-13 · ★ 9,2`, Beschreibung 3 Zeilen, „Abspielen“ unten bei etwa 411 dp, „Besetzung“ angeschnitten (`04`). |
| Gecachte Palette | Zweites Öffnen: Raum, Bühne, Logo und Text stehen nach etwa 200 ms (`11`, `12`). |
| D-Pad-Scrollen | Besetzung (84-dp-Porträts), „Ähnliche Filme“ (122 dp) und Titelanker mit Logo und „2018 · 150 Min“ (`05`, `06`). |
| UP aus der ersten Reihe | Fokus auf „Abspielen“, der Hero rollt zurück (`07`). |
| BACK, Stufe 1 | Aus „Besetzung“ auf „Abspielen“, die Seite bleibt (`08`). |
| BACK, Stufe 2 | Nach Home, Fokus auf der Avengers-Karte, Raum von Home ohne Schwarz (`09`, `10`, `13`). |
| BACK aus dem Overlay | Schließt das Info-Overlay (`14` → `15`). **Fehler:** Danach hat die Seite keinen Fokus, das D-Pad reagiert nicht, nur BACK führt heraus. Siehe Abschnitt 9. |
| Abstürze | `logcat -b crash`: 0 |

**Nicht geprüft:**

- **Film starten und zurück:** Ausgelassen, wie mit dir abgestimmt. Der Player meldet Fortschritt an Plex (`reportTimeline`), das wäre eine Änderung produktiver Daten. Fokus und Raum nach dem Player sind nur über den Code abgesichert (`rememberSaveable`, `activate`).
- **Nur Poster / kein Bild:** Ohne gezielte Suche im Bestand war kein passender Titel bekannt. Ein lesender Abruf aus der Shell ist ohne Token nicht möglich, und der Token wurde nicht ausgelesen.
- **Detail zu Detail:** Die ähnlichen Titel von Avengers öffnen das bestehende Info-Overlay (externe Empfehlungen), keine Plex-Detailseite. Ein Raumwechsel zwischen zwei Film-Detailseiten wurde daher nicht auf dem Gerät gesehen.
- **Discover:** Keine eigene Sichtprüfung in diesem Lauf. Abgesichert über Code und Tests, nur die feste Owner-ID wurde ersetzt.

**Beobachtung, unklar:** Nach einer mehrminütigen Pause (Rückfrage) lag der Fokus in Home nicht mehr auf der Avengers-Karte, sondern auf der ersten Karte von „Weiterschauen“. Vermutlich lief der Bildschirmschoner und Home hat beim Fortsetzen neu geladen. Home-Code wurde nicht geändert. Nicht weiter untersucht.

## 6. Performance (Fire TV, `dumpsys gfxinfo`, ein Lauf und Kontrollwiederholungen)

| Fall | Frames | p50 | p95 | Ziel/Basis | Bewertung |
|---|---|---|---|---|---|
| Öffnen Home → Film, ohne Cache | 45 | 18 ms | 125 ms | Übergang p95 ≤ 33,3 ms (Ziel) | verfehlt |
| Öffnen, gecachte Palette, ohne Screenshot | 30 | 27 ms | 105 ms | ≤ 33,3 ms | verfehlt |
| BACK Film → Home | 47 | 28 ms | 65 ms | ≤ 33,3 ms | verfehlt |
| BACK Film → Home, ohne Screenshot | 35 | 25 ms | 69 ms | ≤ 33,3 ms | verfehlt |
| Scrollen in Reihen, erstes Laden der Bilder | 44 | 11 ms | 57 ms | M4-Basis 48 ms | schlechter (Bildladen) |
| Scrollen, Kontrollwiederholung mit warmem Cache | 89 | 10 ms | 20 ms | M4-Basis 48 ms | erfüllt |

- **Seitenwechsel:** Beide Seitenwechsel verfehlen das 33,3-ms-Ziel deutlich.
  - `gfxinfo` meldet vor allem „Slow UI thread“ (6–12 Frames). Gemeint ist der Aufbau der neuen Seite während der NavHost-Überblendung (700 ms), zusätzlich zum Raumübergang (500 ms).
  - Für die frühere Detailseite gibt es keine Vergleichsmessung. Die M4-Werte (Slide-Wechsel p95 32 ms) messen einen anderen Fall.
- **Messfehler im ersten Wert:** Der Screenshot mitten im Übergang belastet das Gerät. Deshalb gibt es die Werte „ohne Screenshot“.
- **Keine Optimierung:** Laut Auftrag gab es keine weiteren Optimierungen oder Messschleifen. Ansatzpunkte für einen späteren gezielten Schritt: weniger Kompositionsarbeit beim ersten Frame (Reihen verzögert einsetzen) und das Verhältnis von NavHost-Überblendung und Raumübergang.

## 7. Abweichung: Synopsis (Spezifikation Fassung 3, Abschnitt 11)

Die aktualisierte Vorgabe kam nach Abschluss des AP3-Heros (`8102b18`). Mit deiner Freigabe setze ich sie als eigenen Nachtrag-Commit um. Heutiger Stand im Vergleich:

| | Stand `8102b18` | Vorgabe |
|---|---|---|
| Stil | Inter 14/21 | Inter 15/23 |
| Breite | 350 dp | höchstens 380 dp |
| Zeilen | 3 | 3, bei zweizeiligem Texttitel 2, beim Logo 3 |
| Kürzung | „…“ mitten im Wort | an einer Satzgrenze, keine Wortabbrüche |
| Lage | unter dem Fortschritt, über den Aktionen | unverändert (Fortschritt bleibt, Synopsis direkt über den Aktionen) |
| Fehlt | entfällt | entfällt |

## 8. Commits (Branch `Joe/Lead-Dev`, nicht gepusht)

- `da8d930` feat(environment): M5 AP2, ein Raumbesitzer je Back-Stack-Eintrag
- `8102b18` feat(browse): M5 AP3, Film-Detailseite „Der Titel wird zum Raum“
- `d02c8be` docs(m5): dieser Bericht
- `6a184bd` feat(browse): Synopsis über den Aktionen (Nachtrag, Abschnitt 11)
- `3b16186` fix(browse): Fokus nach dem Info-Overlay, Fassung 1 (auf dem Gerät wirkungslos, Abschnitt 11)
- `3cbd074` feat(home): kompakte Metazeile für „Für dich empfohlen“ (Abschnitt 11)
- `21030d5` fix(browse): Fokus nach dem Info-Overlay, Fassung 2 (auf dem Gerät bestätigt)
- Nachtrag dieses Berichts mit den Wiederholungsbildern `r01`–`r08`

## 9. Risiken und offene Punkte

- **Fokusverlust nach dem Info-Overlay:** behoben mit `21030d5` (Abschnitt 11.2). Wenn das auslösende Element nicht mehr existiert, rollt die Seite nach oben und fokussiert die Primäraktion. Dieser Ersatzweg wurde auf dem Gerät nicht ausgelöst.
- **Seitenwechsel-Performance:** p95 105–125 ms beim Öffnen und 65–69 ms bei BACK, über dem 33,3-ms-Ziel (Abschnitt 6).
- **Architekturplan nicht vorhanden:** Die AP2-Schnittstelle (`activate`, `retainOnly`, `LocalEnvironmentOwner`) ist aus dem Auftrag abgeleitet.
- **`navController.currentBackStack`:** Wird für `retainOnly` genutzt (Navigation 2.8.8). Lint wurde nicht ausgeführt.
- **Neutraler Raum auf Home und Discover** bei Titeln ganz ohne Bild (Abschnitt 2).
- **Titelanker:** Das Band ist zu 94 % deckend. Die oberste Reihe wird beim Scrollen bis ans Listenende darunter angeschnitten, weil die letzte Reihe nur bis zur vollständigen Sichtbarkeit rollt.
- **Ähnliche Filme:** Beim Wechsel aus „Besetzung“ scrollt die Reihe mit dem Standardverhalten so, dass das erste Poster am Rand angeschnitten ist (`06`).

## 10. Nicht erledigt

- AP4 (Seriendetail, Staffelleiste, Episoden), AP5 und AP6 sind gesperrt.
- Feinablauf des Übergangs nach 10.8: Ausblenden 0–150 ms, Textblock ab 320 ms mit 8 dp Versatz. Es gilt die NavHost-Standardüberblendung.
- Beim ersten Betreten einer Reihe wird nicht gezielt das erste Element fokussiert, später nicht das zuletzt fokussierte. Es gilt die geometrische Standardsuche.
- Sekundärpille in `env-velvet` 66 %: Es wird die bestehende `CinemaPillButton` genutzt.
- Gerätefälle aus Abschnitt 5 „Nicht geprüft“.

## 11. Nachträge nach der Freigabe

### 11.1 Synopsis (`6a184bd`)

- Inter 15/23, Normal, 78 % Weiß, höchstens 380 dp breit.
- Zeilenzahl:
  - 3 Zeilen
  - 2 Zeilen, wenn der Texttitel bei 370 dp auf zwei Zeilen umbricht
  - beim Logo-Titel immer 3 Zeilen
- `Synopsis.fit` nimmt die längste Folge ganzer Sätze, die bei der gemessenen Breite und Zeilenzahl passt (`rememberTextMeasurer`).
  - Passt nicht einmal der erste Satz, endet der Text nach dem letzten ganzen Wort mit „…“.
  - Abkürzungen wie „Dr.“ oder „z. B.“ beenden keinen Satz.
- Fehlt die Synopsis, entfällt sie vollständig. Sie ist nicht fokussierbar.
- Bei begonnenen Filmen folgt sie dem Fortschritt, direkt über den Aktionen. Die Aktionen bleiben bei 412 dp.
- Neu: `SynopsisTest` (7 Tests).
- Fire TV (`r03`): Bei Avengers steht der erste Satz vollständig in 2 Zeilen. Die Aktionen liegen unverändert. Fokus, Scrollen, Raum und BACK verhalten sich wie in Abschnitt 5.

### 11.2 Fokus nach dem Info-Overlay (`3b16186` → `21030d5`)

- **Fassung 1 (`3b16186`):** `saveFocusedChild` / `restoreFocusedChild` mit `focusGroup`. Auf dem Fire TV war danach weiter kein Fokus sichtbar (`r04`), deshalb wird diese Fassung durch Fassung 2 ersetzt.
- **Fassung 2 (`21030d5`):**
  - Beim Öffnen merkt sich die Seite Reihe und Index des auslösenden Elements.
  - Beim Schließen (BACK oder „Schließen“) fordert sie den Fokus für genau dieses Element über den bestehenden Wiederherstellungs-Requester an.
  - Ersatzweg: nach oben rollen und die Primäraktion fokussieren.
- Fire TV, Avengers → „Ähnliche Filme“ → „Die zwei Türme“ → CENTER → BACK:
  - Das Overlay öffnet sich (`r05`).
  - Nach BACK liegt der Fokus wieder auf „Die zwei Türme“ (`r06`).
  - RIGHT wechselt auf „Die Rückkehr des Königs“ (`r07`).
- Besetzung → Darstellerseite → BACK: Der Fokus liegt wieder auf Chris Hemsworth (`r08`). Dieser Weg ist eine Route und kein Overlay; er war schon vorher korrekt.

### 11.3 Home: Metazeile „Für dich empfohlen“ (`3cbd074`)

- Eine Zeile direkt unter dem Titel: Meta 13/18 Medium, 78 % Weiß, Trenner „·“, keine Badges. Fehlende Felder entfallen ohne Platzhalter.
- Filme: `Film · Genre · N Minuten` (erstes Genre, Laufzeit gerundet).
- Serien: nur `Serie`, nach deiner Entscheidung.
  - Die vorhandene `childCount` zählt Specials mit.
  - Eine bereinigte Staffelzahl bräuchte zusätzliche Abrufe.
- Folgen und Staffeln erhalten keine Zeile.
- Es gibt keine zusätzlichen API-Abrufe; der Hero und die anderen Home-Reihen sind unverändert.
- Neu: `RecommendationSublineTest` (4 Tests).
- Fire TV (`r02`): „Serie“, „Film · Action · 150 Minuten“, „Film · Action · 139 Minuten“.

### 11.4 Tests und Gerät

- JVM nach `21030d5`: `test` 254 und `testDebugUnitTest` 202, zusammen 456 Tests, 0 Fehler.
- Release-nahes APK, installiert per `adb install -r` als Update:
  - `firstInstallTime` 2026-11-27 ist erhalten, es gab kein Data-Clear.
  - Danach AOT `speed`.
  - Profil Rinderhack ohne PIN.
- Keine Wiedergabe, keine Seerr-Anfrage, keine neuen Performance-Messungen.
