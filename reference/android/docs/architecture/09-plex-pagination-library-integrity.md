# 09 – S1 + B1: Plex-Pagination und Mediathek-Datenintegrität

Basis: `Joe/Lead-Dev` mit `e6ddd39`. Freigabe: S1 + B1 laut Architekturbericht 10. Der Bericht liegt in keinem Worktree
auf der Platte; die Befunde wurden deshalb direkt am Code verifiziert.

## 1. Bestandsaufnahme (verifiziert)

**F-04 bestätigt.** `PlexMediaApi.fetchSectionItems`, `fetchSectionCollections` und `fetchCollectionItems` hatten
dieselbe Schleife mit drei Fehlern:

| # | Fehler | Folge |
|---|---|---|
| 1 | Fehler ab Seite 2: `if (collected.isNotEmpty()) break`, danach `Success(collected)` | Teilliste als vollständiger Erfolg |
| 2 | Schleife endet nach 40 Seiten × 250 = 10.000 Einträgen mit `Success` | Abschneiden ohne jeden Hinweis |
| 3 | Das Seitenende wird an der **gefilterten/deduplizierten** Seite gemessen (`pageItems.size < remaining`) | Eine volle Rohseite mit übersprungenen Einträgen beendet die Liste zu früh |

**Cache:** `PlexMediaRepositoryImpl` speichert nur `AppResult.Success`, mit einer TTL von 90 s für Mediathek,
Sammlungen und Sammlungsinhalte. Teilergebnisse landeten also nur deshalb im Cache, weil die API sie als `Success`
meldete. Negativ-Caching gibt es nicht.

**`executePagedRawMetadata`** wird nur für Staffeln und Episoden genutzt. Es kennt `isComplete`, liefert Teilergebnisse
aber ebenfalls als `Success`. Das liegt außerhalb von S1 und ist unverändert geblieben.

**B1 bestätigt:** `BrowseViewModel.loadSection` machte aus `AppResult.Error` eine leere Liste. Das Raster zeigte dann
„Keine Inhalte gefunden“. Sammlungen hatten einen Fehlerzustand, ließen aber eine früher geladene Liste stehen, die
weiter angezeigt wurde.

## 2. S1 – Lösung

Ein gemeinsamer Pager `PlexMediaApi.executeAllPages` ersetzt die drei Schleifen.

- **Seitenfehler:** Ein Fehler auf irgendeiner Seite macht das Gesamtergebnis zu einem Fehler.
- **Vollständigkeit:** Vollständig ist eine Liste, wenn `totalSize` erreicht ist. Fehlt `totalSize`, gilt eine kurze
  Seite als Ende.
- **Inkonsistenz:** Eine kurze oder leere Seite vor dem gemeldeten `totalSize` gilt als unvollständig.
- **Seitenende an der Rohseite:** Entschieden wird an der rohen Seite, nicht an der gefilterten Liste.
- **Leere Mediathek:** Bleibt ein gültiger Erfolg, mit und ohne `totalSize`.
- **10.000er-Grenze:** Mehr als `MAX_LIST_PAGES` × `LIST_PAGE_SIZE` (40 × 250) Einträge gelten als unvollständig.
  Genau 10.000 bei passendem `totalSize` ist vollständig. Ohne `totalSize` lassen sich 40 volle Seiten nicht als
  vollständig belegen; auch das gilt als unvollständig.
- **Reihenfolge und Deduplizierung:** unverändert. Serverreihenfolge, das erste Vorkommen einer ID gewinnt, gleiche
  Filterung der Typen. Die Abbildung steckt in `mapMetadataList`.
- **404-Fallback** der Sammlungsinhalte: unverändert. Er greift nur auf Seite 1, danach gilt der Ersatzpfad für alle
  Folgeseiten.
- **Mit `limit`:** Die ersten `limit` Einträge sind das gewünschte Ergebnis. In der Produktion wird `limit` nicht
  verwendet.

**Unvollständig** wird ohne neuen `AppError`-Typ gemeldet:
- Form: `AppError.Unknown` mit der Ursache `IncompleteListException(loaded, reportedTotal)` (in `core/common`).
- Abfrage: `AppError.isIncompleteList`.
- Grund: Ein neuer Untertyp hätte das erschöpfende `when` im `PlaybackErrorMapper`, also den Player, verändert.

**Cache-Verhalten:**
- Unvollständige oder fehlerhafte Listen sind `Error` und werden nie gecacht.
- Der nächste Versuch lädt frisch vom Server.
- Erst ein vollständiger Erfolg wird für 90 s gecacht.
- `getMovies`/`getSeries` (bibliotheksübergreifender Index) erben das: Eine unvollständige Mediathek lässt den Index
  scheitern.

## 3. B1 – Lösung

- `LibraryLoadPolicy` und `LibraryListState` in `domain`, plattformneutral und testbar. Pro Schlüssel (Mediathek oder
  Sammlung) gibt es entweder Einträge (vollständiger Erfolg, auch leer) oder einen Fehler (`FAILED` oder
  `INCOMPLETE`), nie beides.
  - Ein fehlgeschlagenes Neuladen entfernt den früheren Stand; veraltete Inhalte erscheinen nicht als aktuell.
  - Ein Neuladen ersetzt den Eintrag, Wiederholen erzeugt keine Duplikate.
- `BrowseViewModel`:
  - Neu ist `sectionErrors`.
  - `loadSection` wendet die Policy an. Nur der jüngste Ladevorgang einer Mediathek schreibt sein Ergebnis
    (Generationszähler), damit eine ältere Antwort keine neuere überschreibt.
  - Sammlungen und Sammlungsinhalte nutzen dieselbe Policy (veralteter Stand weg); ihre bestehenden Fehleranzeigen
    bleiben.
- UI (`LibraryDestinationScreens`): Mediathek-Startseite und „Durchsuchen“ zeigen bei Fehler `LibraryLoadErrorState`
  statt „keine Inhalte“.
  - Aufbau: Symbol, „„Titel“ konnte nicht geladen werden“, ein Hinweis je nach Fehlerart und die Pille
    „Erneut versuchen“ (`CinemaPillButton`, Primärstil).
  - Der Aufbau entspricht dem bestehenden leeren Sammlungszustand.
  - Während des erneuten Ladens bleibt der Zustand mit dem fokussierten Button stehen; nur der Hinweis wechselt zu
    „Lädt…“.
- Neue Strings (DE/EN): `library_load_failed_title`, `library_load_failed_body`, `library_load_incomplete_body`.

## 4. Tests

| Test | Abdeckung |
|---|---|
| `PlexListPaginationTest` (11, neu) | vollständige Pagination mit Reihenfolge und Deduplizierung; Fehler auf der ersten und auf einer späteren Seite; leere Mediathek mit und ohne `totalSize`; kurze Seite ohne `totalSize`; kurze Seite vor `totalSize`; gefilterte Einträge; 10.000er-Grenze (10.001 / genau 10.000 / ohne `totalSize`); Sammlungen; Sammlungsinhalte mit 404-Fallback über mehrere Seiten; `limit` |
| `PlexRecentlyAddedRepositoryTest` (+1) | Teilfehler → kein Cache für Mediathek, Sammlungen, Sammlungsinhalte und Index; erneuter Versuch lädt frisch; Erfolg wird gecacht, ohne Duplikate |
| `LibraryLoadPolicyTest` (5, neu) | Fehler ≠ leere Mediathek; leere Mediathek gilt als geladen; Fehlerart „unvollständig“; veralteter Stand weg, andere Schlüssel unberührt; Retry nach Fehler; kein Duplikat bei Wiederholung |

**Grenze:** Die Compose-Darstellung des Fehlerzustands ist nicht automatisiert getestet. Es gibt kein Compose-UI-
Test-Setup, und `features/browse` hat gar kein Test-Setup; dafür wären neue Abhängigkeiten nötig. Der Zustand
dahinter ist über die Policy abgedeckt. Die Darstellung wird auf dem Fire TV geprüft.

## 5. Bewusst nicht geändert

- **Staffeln/Episoden:** `executePagedRawMetadata` liefert Teilergebnisse weiter als `Success` (nicht Teil von S1).
- **Legacy-Screen:** `LibrarySectionScreen` ist nicht mehr im NavHost eingebunden und unverändert geblieben.
- **Sammlungs-Fehlerzustände:** keine Retry-Pille, Fehlertext weiterhin technisch (`error.message`).
- **Kein automatischer Retry,** kein Backoff.
- **Seitengröße und Grenze unverändert** (250 / 40). Bibliotheken über 10.000 Titel melden jetzt ehrlich
  „unvollständig“, statt still abgeschnitten zu werden.
