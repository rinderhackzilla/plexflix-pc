> **Verbindlicher Stand (2026-12-06):** Joe hat das gesamte Paket freigegeben (OE-01 in `docs/design/07-open-ends-closure.md`). Abweichend von diesem Bericht gilt:
> - Der Wortlaut für den unbekannten Plex-Status ist **„Verfügbarkeit unbekannt“** (OE-02; ersetzt alle Formulierungen zu H7 hier).
> - H8 ist entschieden: Discover lädt beim Wiedereintritt einmal still neu, ohne Schleife (OE-03).
> - S1 + B1 sind umgesetzt (`2db18d9`, `8fa28f2`).
> - Es gibt keine echten Seerr-Requests (OE-32 = Nein, ADR-009b bleibt Proposed).
> - Fehlerzustände nutzen die gemeinsame Zustandskomponente (OE-24).

# Architekturplan – Plex-Datenintegrität F-01 / F-04

**Stand:** 2026-12-06
**Code:** `Joe/Lead-Dev` @ `dc5f513`, read-only, aus `git archive`
**Abgrenzung:** Navigation und Fokus (V1–V3) bearbeitet der Android Lead. Dieser Plan berührt sie nicht.

**Kürzel:**
- `dom/` = `domain/src/main/kotlin/com/plexcinema/domain/usecase/`
- `api/` = `integrations/plex/.../PlexMediaApi.kt`
- `repo/` = `data/.../PlexMediaRepositoryImpl.kt`

**Ergänzung 2 (2026-12-06):** Ab Abschnitt 14 stehen der H1-Befund und der **finale** Plan mit den PO-Entscheidungen H4 und H5. Code-Stand dafür: `e6ddd39` (V1–V3 committet). **Abschnitt 17 ersetzt Abschnitt 11** als verbindliche Reihenfolge; die Abschnitte 1–13 bleiben als Herleitung.

**Ergänzung 1 (2026-12-06):** Ab Abschnitt 8 ist der QA-Audit `audit-daten-repository-schicht.md` (Basis `745277b`) eingearbeitet. Alle Befunde habe ich erneut gegen `dc5f513` geprüft; zwischen den beiden Ständen gibt es keine Änderungen in `data/`, `domain/` oder `integrations/`. Die Produktentscheidungen des PO vom 2026-12-06 ersetzen P1–P4 (Abschnitt 7).

---

## 1. Verifizierte Befunde

### F-01 – bestätigt

`dom/DiscoverFeedUseCase.kt:79–80`:

```
val plexMovies = (plexMoviesDef.await() as? AppResult.Success)?.data.orEmpty()
```

Ein Fehler beim Laden des Plex-Index führt zu einem leeren Index. Dann gilt:
- `plexMatch` findet nie einen Treffer.
- Jeder Seerr-Titel erscheint als Requests-Karte.
- Mit dem Status UNKNOWN steht dort „Anfragbar“.
- Seit P6 öffnet die Karte die Requests-Seite mit der Aktion „Film anfragen“.

### F-04 – bestätigt

`api/fetchSectionItems`, Zeilen 548–551:

```
is AppResult.Error -> { if (collected.isNotEmpty()) break; return pageRes }
```

Die Teilliste wird als `Success` zurückgegeben und dann 90 s gecacht (`repo:300–304`).

**Dasselbe Muster an zwei weiteren Stellen:**
- `fetchSectionCollections` (`api:592`)
- `fetchCollectionItems` (`api:653`)

**Zusätzliche stille Kürzung:**
- `maxPages = 40` × 250 Einträge = 10 000.
- Bei mehr Einträgen endet die Schleife ohne Signal, und das Ergebnis gilt als `Success`.

### Weiterer verwandter Befund (F-01b)

`repo:317–325 loadEligibleSections` liefert `Success(emptyList())`, wenn `authRepository.sessionState.value.libraries` leer ist.
- „Mediathekenliste noch nicht geladen“ und „keine angehefteten Mediatheken“ sind damit nicht unterscheidbar.
- `getRecentlyAddedPage` unterscheidet diese beiden Fälle bereits (`if (allLibraries.isNotEmpty() && eligibleSections.isEmpty())`).
- **Wirkung:** wie F-01, aber ohne jeden Fehler.

### Vorhandene, wiederverwendbare Muster

| Muster | Fundstelle | Bewertung |
| --- | --- | --- |
| Ein Fehler in einer Mediathek lässt den ganzen Index scheitern | `repo:322–324` (seit `2cfd604`) | Ein Teilindex wird nie als vollständig ausgegeben |
| Seiten mit Vollständigkeitskennzeichen | `api:1115–1165 executePagedRawMetadata` → `PagedMetadataResult(items, isComplete, reportedTotalSize)` | Nutzt `totalSize`; das Vorbild für F-04 |
| Zähler für Teilfehler | `api:461–515` (Recently Added, `partialFailureCount`) | Ebenfalls vorhanden |
| Nur `Success` wird gecacht | bei allen Repo-Caches | Gut; fehlt nur, dass Teilergebnisse ein `Success` sind |

---

## 2. Fundstellen-Inventar und Einstufung

**Suche:** `as? AppResult.Success)?.data.orEmpty()` in `domain`, `features`, `app` und `data` ergibt **36 Fundstellen**. Mit ähnlichen Mustern liegt man bei etwa 40.

**Entscheidendes Kriterium:** Dient die Liste dazu, zu entscheiden, **ob etwas in Plex vorhanden ist**? Nur dann führt „leer statt Fehler“ zu falschen Aussagen.

### A – Kritisch: Plex-Katalog als Grundlage für den Abgleich (6 Stellen, 5 Datenflüsse)

| Stelle | Folge eines leeren Index | Schwere |
| --- | --- | --- |
| `dom/DiscoverFeedUseCase.kt:79–80` | Alle Trending-, Beliebt- und Hero-Titel erscheinen als „Anfragbar“; Requests-Seite mit „Film anfragen“ | **hoch** (F-01) |
| `features/browse/.../BrowseScreens.kt:372, 374` (Home-Vorladen `mv`/`sr`) → `preloadedMovies`/`preloadedSeries` | Ein leerer Index wird als **gültige** Vorladung weitergegeben. Die Use Cases laden **nicht** nach, weil die Vorladung `!= null` ist. Betroffen sind Hero und Empfehlungen. | **hoch** (Multiplikator) |
| `dom/PersonalRecommendationsUseCase.kt:281, 283` | „Für dich entdecken“ zeigt Plex-Titel als Requests-Karten. Das Ergebnis wird gecacht (Schlüssel enthält `allLibrary.size = 0`). | **hoch** |
| `dom/ActorDetailUseCase.kt:46–47` | „Meine Bibliothek“ ist leer; eigene Titel stehen unter „Weitere Filme & Serien“ als Requests | mittel |
| `dom/DetailEnrichmentUseCase.kt:45` (`catalog`) | Ähnliche Titel erscheinen fälschlich als Requests. **Teilweise abgefedert** durch `searchLocal` bei Seerr-Status AVAILABLE (`:57–63`). | mittel |
| `dom/HomeHeroUseCase.kt:144, 146` | Hero nimmt nur zugeordnete Plex-Titel auf. Ein leerer Index liefert **weniger Slides**, aber **keine falsche Aussage**. | niedrig (sicher degradiert) |

### B – Plex-Anzeige ohne Fehlerzustand (kein Abgleich, aber verschleiert)

| Stelle | Folge |
| --- | --- |
| `BrowseScreens.kt:642` `loadSection` | Mediathek-Raster zeigt bei einem Fehler eine **leere Mediathek** statt einen Fehler. Nach F-04 trifft das auch Teilergebnisse. |
| `BrowseScreens.kt:363` (`cw`), `PersonalRecommendationsUseCase.kt:286` (`continueWatching`) | Weiterschauen leer oder Profil ohne Verlauf. Kein Abgleichfehler, nur ärmer. |

### C – Bewusst optional, keine Änderung (rund 25 Stellen)

- Seerr-Quellen: Trending, Beliebt, Anfragen, Personen-Credits, Cast, Similar.
  - In `DiscoverFeedUseCase` sind sie bereits mit eigenen Fehlerfeldern abgedeckt (`trendingError`, `requestsError`).
- Externe Trends: Plex Discover und Trakt (`HomeHeroUseCase.kt:186, 193`, `ExternalTrendingRepositoryImpl.kt:98–99`).
- Extras und Trailer (`DetailEnrichmentUseCase.kt:188`).
- Plex-Similar (`:44`), Einzelsuche (`:61`).
- Startinhalte der Suche (`SearchStartContent.kt:70`, laut P5 bewusst leer bei Fehler).
- Cast der Seerr-Seite (`SeerrMovieDetailViewModel.kt:108`).

**Begründung:** Diese Daten ergänzen die Anzeige. Fehlen sie, fehlt nur Inhalt, ohne dass eine falsche Aussage über die Mediathek entsteht.

---

## 3. Zielarchitektur

**Grundsatz:** Ohne vollständigen Plex-Katalog gibt es **keine Aussage „nicht in Plex“**.
- Das ist die Übertragung von **E-S-5** („Ohne Plex-Prüfung keine Request-Aktion“) von der Suche auf alle Abgleich-Flächen.
- Es braucht keine neue Fehlerarchitektur: `AppResult` reicht aus.

### 3.1 API: unvollständig heißt Fehler (F-04)

- `fetchSectionItems`, `fetchSectionCollections`, `fetchCollectionItems`: Scheitert eine **beliebige** Seite, ist das Ergebnis `AppResult.Error`.
  - Bestehender Typ `AppError.Network`, Meldung z. B. „Mediathek nur teilweise geladen“.
  - Die Teilliste wird verworfen.
- Seitenende über `totalSize`, wie in `executePagedRawMetadata`:
  - Endet die Schleife an `maxPages`, obwohl `collected < totalSize`, ist das ebenfalls `Error`.
  - Damit wird keine Mediathek still gekürzt.
- **Keine Signaturänderung.** Aufrufer bleiben unverändert. Für das Raster ist der Schritt B1 nötig.

### 3.2 Repository: Cache und Leer-Unterscheidung

- **Cache:** Es wird weiterhin nur `Success` gecacht. Nach 3.1 ist `Success` per Definition vollständig. Kein neuer Code nötig.
- **Pro-Mediathek-Cache bleibt:**
  - Scheitert eine von drei Mediatheken, bleiben die zwei erfolgreichen 90 s im Cache.
  - Der nächste Versuch lädt nur die fehlerhafte nach. Das ist kostengünstige Wiederherstellung ohne eigene Retry-Logik.
- **F-01b:** `loadEligibleSections` liefert `AppResult.Error`, wenn die Mediathekenliste der Sitzung noch leer ist.
  - `Success(emptyList())` gibt es nur noch, wenn Mediatheken bekannt, aber keine dieser Art angeheftet sind.
  - Gleiche Unterscheidung wie in `getRecentlyAddedPage`.
- **Mehrere Mediatheken, eine fehlerhaft:** bleibt so wie in `2cfd604`, der ganze Index für diesen Typ scheitert.
  - Ein „Teilindex mit unbekanntem Rest“ wäre fachlich möglich: Titel aus der fehlenden Mediathek würden dann fälschlich als Requests erscheinen.
  - Das verletzt den Grundsatz. **Nicht empfohlen.**
- **Wiederholungen:** keine automatischen Retries im Repository. Ein erneuter Versuch kommt über die bestehenden Wege:
  - Discover: Aktualisieren-Button oder ein neuer Ladevorgang des Feeds
  - Home: bestehender Refresh
  - Detailseite: erneutes Öffnen
- **TTL** unverändert (90 s Mediathek, 120 s Detail).

### 3.3 Domain: Index-Ergebnis explizit machen

- **Ein kleiner gemeinsamer Helfer** in `dom/`, z. B. `PlexCatalogLoader`:
  - Lädt Filme und Serien.
  - Liefert `AppResult<PlexCatalog>` mit `movies`, `series` und `index`.
  - Er ersetzt den heute fünfmal duplizierten Block „lade Filme und Serien → `orEmpty` → `buildPlexIndex`“.
  - Das ist keine Refaktorierung auf Vorrat. Er ist die **eine** Stelle, an der F-01 gelöst wird.
- **Verhalten je Datenfluss bei `Error`:**

| Datenfluss | Zielverhalten bei Katalogfehler | Rückgabe |
| --- | --- | --- |
| **Discover** | *Durch P1 überholt, siehe 9.3:* Requests-Reihen bleiben sichtbar, aber ohne Abgleich-Aussage und ohne Anfragbarkeit. Katalogstatus als Quellenstatus (9.1) statt `plexCatalogError: String?`. Hinweis mit Aktualisieren. | bestehendes Muster wie `trendingError` |
| **Home-Vorladen** | Bei `Error` gibt `BrowseViewModel` das Katalog-**Ergebnis** weiter (statt `orEmpty`). Hero und Empfehlungen erhalten damit den Fehler, nicht eine leere Liste. | Vorlade-Parameter wird `AppResult<PlexCatalog>?` |
| **Empfehlungen** | Bei Katalogfehler `emptyList()` **und nicht cachen**. Die Reihe entfällt; „leere Reihen erscheinen nie“ gilt bereits. | Liste, Cache nur bei Erfolg |
| **Hero** | Wie heute: nur Plex-Treffer, also sicher. Fallbacks (Recently Added) greifen. | unverändert, nur Typ angepasst |
| **Darstellerseite** | Biografie zeigen; „Meine Bibliothek“ und „Weitere Filme & Serien“ **nicht klassifizieren**. Beide Abschnitte entfallen, ein Hinweis erscheint. | Flag `libraryUnavailable` |
| **Ähnliche Titel** | Ohne Katalog nur Plex-Similar und per `searchLocal` bestätigte Treffer. Keine ungeprüften Requests-Karten. | Liste |

### 3.4 Anzeige von Teilergebnissen

Unvollständige Daten erscheinen nie als vollständige Mediathek:
- Abgleich-Flächen: per 3.1 und 3.3.
- Mediathek-Raster: per B1, mit Fehlerzustand und Wiederholen statt leerer Fläche.

---

## 4. Minimaler Implementierungsumfang

| Modul | Änderung | Umfang |
| --- | --- | --- |
| `:integrations:plex` | Drei Paging-Funktionen: Fehler einer Folgeseite → `Error`; `totalSize`-Prüfung bei `maxPages` | klein |
| `:data` | `loadEligibleSections`: leere Sitzungsliste → `Error` | sehr klein |
| `:domain` | `PlexCatalogLoader`/`PlexCatalog`; Fehlerpfade in DiscoverFeed, Empfehlungen, Darsteller, DetailEnrichment, HomeHero (nur Typ) | klein bis mittel |
| `:features:discover` | Discover zeigt `plexCatalogError` (Hinweis + Aktualisieren, vorhandene Bausteine wie `discover_requests_error`) | klein |
| `:features:browse` | Home-Vorladen reicht das Ergebnis weiter; Darstellerseite blendet Abschnitte aus; **B1** Fehlerzustand im Mediathek-Raster | klein |

**Nicht enthalten:**
- alle Fundstellen der Klasse C
- neue `AppError`-Typen
- Retry-Framework
- UI-Redesign

---

## 5. Reihenfolge kleiner Schritte

Jeder Schritt ist ein eigener Commit mit Tests.

| # | Schritt | Abhängig von | Sichtbare Wirkung |
| --- | --- | --- | --- |
| **S1** | **F-04 API:** Folgeseiten-Fehler und `maxPages`-Kürzung → `Error` (3 Funktionen) | – | Raster zeigt bei Teilfehler leer statt teilweise, bis B1 kommt. Deshalb **S1 und B1 zusammen ausliefern** oder B1 direkt danach |
| **B1** | Mediathek-Raster: Fehlerzustand mit Wiederholen statt `orEmpty` (`BrowseScreens.kt:642`) | S1 | Fehler wird sichtbar |
| **S2** | **F-01b Repo:** leere Sitzungsliste → `Error` | – | Kein „leer“ beim Kaltstart |
| **S3** | **Domain-Helfer** `PlexCatalogLoader` + Umstellung **DiscoverFeedUseCase** inkl. `plexCatalogError` und Discover-Hinweis | S2 empfohlen | **F-01 behoben** (Hauptfall) |
| **S4** | **Home-Vorladen + Empfehlungen + Hero** auf `AppResult<PlexCatalog>`; Empfehlungen ohne Cache bei Fehler | S3 | Keine falschen Requests-Karten auf Home |
| **S5** | **Darstellerseite + Ähnliche Titel** auf Katalog-Ergebnis | S3 | Keine falschen Requests-Karten auf Detail- und Personenseiten |

- **S1 + B1** sowie **S2** sind unabhängig von S3 bis S5 und können zuerst kommen.
- **S3 ist der Kern.** S4 und S5 sind Wiederholungen desselben Musters.

---

## 6. Regressionstestplan (JVM)

| # | Fall | Ebene | Erwartung |
| --- | --- | --- | --- |
| T1 | **Erfolgreich leere Mediathek** (`totalSize = 0`, leere erste Seite) | API (MockWebServer) | `Success(emptyList())` |
| T2 | **Fehler auf Seite 1** | API | `Error` (wie heute) |
| T3 | **Fehler auf Seite 2** nach 250 Einträgen | API | `Error`, keine Teilliste |
| T4 | **Kürzung an `maxPages`**: `totalSize` > 40 × Seitengröße | API | `Error` |
| T5 | **Keine Speicherung unvollständiger Ergebnisse**: T3, dann zweiter Aufruf mit erfolgreicher Antwort | Repo (`PlexRecentlyAddedRepositoryTest`-Muster) | zweiter Aufruf lädt erneut (kein Cache-Treffer), liefert vollständige Liste |
| T6 | **Mehrere Mediatheken, eine fehlerhaft** | Repo | `getMovies()` → `Error`; erfolgreiche Mediatheken liegen im Cache (Folgeaufruf lädt nur die fehlerhafte) |
| T7 | **Wiederherstellung nach vorübergehendem Fehler**: Aufruf 1 `Error`, Aufruf 2 `Success` | Repo + `DiscoverFeedUseCase` | Feed 1 mit `plexCatalogError`, Feed 2 korrekt zugeordnet |
| T8 | **Sitzung ohne Mediathekenliste** | Repo | `Error`; mit Liste und ohne angeheftete Mediathek des Typs → `Success(empty)` |
| T9 | **Discover bei Katalogfehler** | `DiscoverFeedUseCaseTest` | keine Trending-, Beliebt- oder Hero-Items mit `availableInPlex = false` aus ungeprüftem Index; `plexCatalogError` gesetzt; Seerr-Fehlerfelder unverändert |
| T10 | **Discover bei erfolgreich leerem Katalog** | `DiscoverFeedUseCaseTest` | Remote-Karten normal als Requests (echter Leerfall bleibt möglich) |
| T11 | **Home: Empfehlungen bei Katalogfehler** | `PersonalRecommendationsUseCaseTest` | leere Liste, **kein Cache-Eintrag**; Folgeaufruf mit Erfolg liefert Treffer |
| T12 | **Home: Hero bei Katalogfehler** | `HomeHeroUseCaseTest` | nur Plex-Quellen (Fallback), keine Remote-Titel |
| T13 | **Darstellerseite bei Katalogfehler** | `ActorDetailUseCaseTest` | `libraryUnavailable = true`, keine externen Credits als Requests |
| T14 | **Ähnliche Titel bei Katalogfehler** | `DetailEnrichmentUseCaseTest` | nur Plex-Similar und per `searchLocal` bestätigte Treffer |

**Geräteprüfung:** Plex-Ausfall lässt sich ohne Mutation kaum herstellen. Möglich wäre z. B. ein Netzwerk-Toggle auf dem Fire TV, nur mit PO-Freigabe.
- **Empfehlung:** Geräteprüfung nur des Normalfalls. Discover, Home und Darstellerseite dürfen sich nicht verändert haben.
- Die Fehlerfälle sind über T1–T14 abgedeckt.

---

## 7. Risiken und offene Produktentscheidungen

### Risiken

| Risiko | Bewertung |
| --- | --- |
| **Strengere Fehler verstecken mehr Inhalt.** Ein wackliger Server lässt Discover-Reihen öfter verschwinden statt sie falsch zu zeigen. | gewollt (E-S-5-Analogie), aber sichtbar. Bei Bedarf eine stille Wiederholung beim nächsten Eintritt |
| **Mediathek-Raster:** S1 ohne B1 zeigt eine leere Mediathek statt einer Teilliste | durch gemeinsame Auslieferung vermieden |
| **Discover-Zustand wird gehalten (K3, `312b9e0`):** Ein Feed mit `plexCatalogError` bleibt beim Wiedereintritt erhalten | Aktualisieren muss sichtbar fokussierbar sein. Berührt die Fokusarbeit des Android Leads nur durch das vorhandene Aktualisieren-Ziel, keine Navigationsänderung |
| **Empfehlungs-Cache:** Schlüssel mit `allLibrary.size`. Nach S4 wird ein Fehlerergebnis nicht mehr gecacht | Test T11 |
| **Sehr große Mediatheken > 10 000 Einträge** werden durch T4 zum Fehler statt still gekürzt | `maxPages` ggf. anheben; heute nicht relevant laut Inventar, am PMS prüfen |

### Produktentscheidungen (vom PO entschieden, 2026-12-06)

P1–P4 sind entschieden. Die Entscheidungen weichen teilweise von meinen Empfehlungen ab; maßgeblich ist der folgende Wortlaut.

| Nr. | Fläche | Entscheidung PO | Folge für diesen Plan |
| --- | --- | --- | --- |
| P1 | Discover | Requests-Ergebnisse dürfen sichtbar bleiben, aber ohne bestätigten Plex-Abgleich keine Anfragbarkeit vortäuschen. Fehlerhinweis mit Aktualisieren. | Meine Empfehlung (a) „Remote-Reihen ausblenden“ entfällt. Stattdessen braucht jede Karte einen dritten Zustand „Abgleich offen“ (Abschnitt 9.2). |
| P2 | Meine Anfragen | Bleiben vollständig sichtbar. Plex-Weiterleitung ausschließlich bei bestätigtem Treffer. | Kein Ausblenden. Zusätzlich wird F-05 (`take(15)`) relevant, weil „vollständig“ heute nicht erfüllt ist. |
| P3 | Darstellerseite | Biografie bleibt sichtbar, weitere Plex-Filme nur bei bestätigtem Katalogabgleich. | Wie empfohlen. Zusätzlich muss die Seite von `findMatch` auf `plexMatch` wechseln (F-10). |
| P4 | Mediathek | Unvollständige Pagination nicht als vollständige Mediathek anzeigen. Fehler mit Wiederholen. | Wie empfohlen. Kein Vollständigkeitstyp im API nötig. |
| P5 | Ähnliche Titel | Ausschließlich bestätigte Plex-Treffer. | Heute im Wesentlichen erfüllt (`plexMatch`), außer bei Katalogfehler (Abschnitt 9.2). |

---


## 8. Abgleich mit dem QA-Audit

**Quelle:** `audit-daten-repository-schicht.md` (QA, Basis `745277b`).
**Prüfstand:** `dc5f513`. Gegenüber `745277b` gibt es keine Änderungen in `data/`, `domain/` und `integrations/`, nur in der Navigation. Die Zeilennummern unten gelten für `dc5f513`.

**Kürzel zusätzlich:**
- `seerr/` = `data/.../SeerrRepositoryImpl.kt`
- `sapi/` = `integrations/seerr/.../SeerrApi.kt`

**Einstufung:**
- **Bestätigt:** Der Codepfad ist eindeutig. Er ist vollständig gelesen und braucht kein Gerät.
- **Wahrscheinlich:** Der Codepfad ist bestätigt. Die sichtbare Auswirkung hängt aber von Server- oder Datenlage ab, die ich nicht beobachtet habe.
- **Offene Hypothese:** Die Ursache oder die Auswirkung ist nicht belegt. Sie braucht eine Prüfung am Gerät oder am Server oder eine weitere Codestelle.

### 8.1 Schwerpunkt F-02, F-03, F-10

| Befund | Kern | Beleg `dc5f513` | Einstufung |
| --- | --- | --- | --- |
| **F-02a** Sitzung wird bei jedem Startfehler gelöscht | `restoreSession` ruft bei *jedem* `AppResult.Error` von `/auth/me` `disconnect()` auf, also auch bei Timeout, 5xx oder unlesbarer Antwort. `disconnect()` löscht das Cookie (`clearSecret`). Aufruf beim Start (`seerr/:107`). | `seerr/:525–532`, `:150–155` | **bestätigt** |
| **F-02b** 403 trennt die Sitzung | `errorFor` bildet 403 auf `Auth` ab. `handleAuthFailure` (`seerr/:630–633`) trennt bei jedem `Auth`. Das betrifft 15 Aufrufstellen, darunter Listen, Detail, Logo (`:558`) und Suche. | `sapi/errorFor`, `seerr/:630` | Code **bestätigt**. Ob ein normaler Benutzer auf Nebenendpunkten tatsächlich 403 bekommt (z. B. Anfragenliste ohne Rechte), ist eine **offene Hypothese**. |
| **F-02c** Uneinheitliche 403-Klassifikation | Die Anfrage per POST bildet 403 auf `Unknown` ab (`sapi/:496–503`), alle anderen Endpunkte auf `Auth`. Dieselbe Serverantwort hat also zwei Bedeutungen. | `sapi/:498` | **bestätigt** |
| **F-02d** Kein automatischer Neuaufbau | Neu verbunden wird nur manuell in den Einstellungen oder beim Profilwechsel (`onActiveUserChanged`, `seerr/:157–176`). Ein einmaliger Netzfehler beim Start trennt also bis zum manuellen Eingriff. | `seerr/:157ff` | **bestätigt** |
| **F-03** Suche ohne Sitzung meldet „keine Treffer“ | `searchDiscovery` liefert ohne Endpunkt oder Cookie `Success(emptyList())` (`seerr/:178–179`). `UnifiedSearchUseCase` sieht zweimal `Success` und setzt `requestsSource = OK`. `SearchSourceStatus` kennt nur `OK`/`UNAVAILABLE` (`MediaModels.kt:475`). | `seerr/:176–183`, `UnifiedSearchUseCase.kt:25–46` | **bestätigt** |
| **F-02 → F-03, Kette** | Netzfehler beim Start → Cookie gelöscht (F-02a) → jede Suche zeigt danach Plex-Treffer und keine Requests-Treffer, ohne Hinweis (F-03). Discover zeigt dagegen `Error(Auth)` aus den Listen (`seerr/:321–324`). Dieselbe Ursache erscheint so auf zwei Flächen unterschiedlich. | wie oben | Codepfad **bestätigt**. Häufigkeit am Gerät **wahrscheinlich** (Fire TV nach Standby mit WLAN noch nicht bereit). |
| **F-10a** Zwei Abgleichregeln | `plexMatch` (`MediaMatcher.kt:23–29`): TMDB, sonst genau ein Titel/Jahr-Treffer, Jahr Pflicht. `findMatch` (`:31–34`): TMDB, sonst `byTitleYear` aus `associateBy` (`:14`), also gewinnt der letzte Eintrag. Ohne Jahr ist der Schlüssel `typ:titel:`. | `MediaMatcher.kt` | **bestätigt** |
| **F-10b** Darstellerseite nutzt die unbestätigte Regel | `ActorDetailUseCase.kt:86` nutzt `findMatch`. Ein Titel/Jahr-Treffer mit Duplikat oder fehlendem Jahr wird als Plex-Film gezeigt. | `:86–88` | Code **bestätigt**. Falsche Zuordnung am Gerät **wahrscheinlich** nur bei Duplikaten ohne TMDB-GUID. Widerspricht P3 („nur bestätigt“). |
| **F-10c** Suche: Index nur aus 12 Treffern je Hub | `combine` (`UnifiedSearchUseCase.kt:~50`) baut den Index aus den Plex-Suchtreffern, und die sind auf `limit=12` begrenzt (`api/:976`). Ein Seerr-Titel, der in Plex liegt, aber nicht unter den 12 ist, erscheint mit `canRequest = true`. | `api/:976`, `UnifiedSearchUseCase` | Code **bestätigt**. Auswirkung **wahrscheinlich** bei allgemeinen Suchbegriffen. |
| **F-10d** Ähnliche Titel | Für die Anzeige gilt `plexMatch` (`DetailEnrichmentUseCase.kt:74`). `findMatch` dient nur als Vorfilter für Suchabrufe (`:59`), das ist unschädlich. | `:59`, `:74` | **bestätigt**, P5 im Normalfall erfüllt |
| **F-10e** Home-Hero | `HomeHeroUseCase.kt:174` nutzt `findMatch`. Bei einem Duplikat kann der Hero das falsche Plex-Exemplar zeigen. | `:174` | Code **bestätigt**, Auswirkung **offene Hypothese**. Keine PO-Entscheidung betrifft den Hero. |
| **F-10f** Mehrfach vorhandene Filme | Seit `2cfd604` lädt der Index alle angehefteten Mediatheken. Liegt ein Film ohne TMDB-GUID in zwei Mediatheken (z. B. HD und 4K), hat er zwei IDs. `plexMatch` findet dann *keinen* Treffer (`singleOrNull`), `findMatch` findet den letzten. | `MediaMatcher.kt:15`, `:27` | **offene Hypothese**. Seit `includeGuids=1` (`40b8d9d`) vermutlich selten. Am PMS zu prüfen. |

### 8.2 Weitere QA-Befunde mit Bezug zu diesem Plan

| Befund | Beleg `dc5f513` | Einstufung | Bezug |
| --- | --- | --- | --- |
| **F-05** Meine Anfragen: `take(15)`, kein Benutzerfilter, Platzhalter „TMDB #id“, N+1-Abrufe | `seerr/:344`, `:354–357` | `take(15)` und Platzhalter **bestätigt**. Benutzerfilter und N+1 nicht erneut geprüft, als QA-Befund übernommen. | P2 („vollständig sichtbar“) macht F-05 von „nice to have“ zur Pflicht. |
| **F-06** Abgelehnt/fehlgeschlagen erscheint als „Angefragt“ | `seerr/:359–363`: Alles außer `requestStatusCode == 2` und `mediaStatusCode >= 2` wird `PENDING`. | **bestätigt** | P2: Wenn die Liste vollständig sichtbar bleibt, muss jeder Eintrag den richtigen Status tragen. |
| **F-07/F-08** Caches nicht thread-sicher, `detailDto` ohne `finally` | nicht erneut geprüft | als QA-Befund übernommen | Unabhängig von diesem Plan |
| **F-09** Home-Refresh ersetzt Daten durch leer, `loadSection` speichert leer | `BrowseScreens.kt:363`, `:372`, `:374`, `:642` | **bestätigt** | **Deckungsgleich** mit meinem B1 (`:642`) und S4-Preload (`:372/374`). Kein eigener Arbeitsschritt (Abschnitt 10). |
| **F-11** `searchLocal` ignoriert angeheftete Mediatheken | `repo/:359–366` ruft `/hubs/search` serverweit auf | **bestätigt** | Betrifft die Suche und die Nachschlage-Treffer bei ähnlichen Titeln (`DetailEnrichment:59–62`). Ein Treffer aus einer nicht angehefteten Mediathek kann als „bestätigt“ erscheinen. Produktfrage, offen. |
| **F-12** Plex-Fehler verwirft Seerr-Treffer | `UnifiedSearchUseCase.kt:45` | **bestätigt** | Entspricht **E-S-5** („Plex scheitert → Suche nicht verfügbar“). Kein Fehler, sondern Entscheidung. Veraltetes `_searchResult` im ViewModel nicht geprüft: **offene Hypothese**. |
| **F-14** HTTP 400 bei Suche ergibt stumm leer | `sapi/:144`, `:516` | **bestätigt** | Gleiches Muster wie F-03: „Fehler wird zu leer“. |
| **F-15** Unlesbare Antwort erscheint als „nicht erreichbar“ | `sapi/:516–518`: `parseToJsonElement` liegt im `try`, `catch (Throwable)` → `Network` | **bestätigt** | Wichtig für F-02a: Auch eine unlesbare `/auth/me`-Antwort löscht heute die Sitzung. |
| **Nicht geprüft** | F-13, F-16 bis F-23 | — | Kein Bezug zu F-01/F-04/F-02/F-03/F-10, außer F-23 (Seerr-Listen nur Seite 1), das P2 berührt. |

### 8.3 Abweichung von QA-Vorschlägen

| QA-Vorschlag | Mein Plan | Empfehlung |
| --- | --- | --- |
| **A1** Feld `plexIndexError` (Boolean) | S3 `plexCatalogError` | **Ein** Feld, ein Typ: Quellenstatus statt Boolean (Abschnitt 9.1). Der Name ist zweitrangig, darf aber nur einmal existieren. |
| **A4** `searchDiscovery` ohne Sitzung → `Error(Auth)` | — | **Nicht** `Auth` verwenden. `Auth` bedeutet im Repository „Sitzung trennen“ (F-02b). Ein fehlendes Cookie als `Auth` zu melden, verknüpft beide Bedeutungen erneut. Besser ein eigener Status `NOT_CONNECTED` (Abschnitt 9.1). |
| **A5** Teilergebnis „als Fehler oder Flag“ | S1: immer Fehler | Durch **P4** entschieden: Fehler, kein Flag. |
| **A7** Home behält letzte Daten bei Fehler | B1 + S4 | Gleicher Inhalt. „Letzte Daten behalten“ und „Fehler anzeigen“ schließen sich nicht aus. Für die Mediathek gilt P4: Fehler mit Wiederholen, ohne alte Teilliste als vollständig auszugeben. |

---

## 9. Zielverhalten mit Produktentscheidungen

### 9.1 Ein gemeinsames Prinzip: Quellenstatus statt „leer“

F-01, F-03, F-04, F-09 und F-14 sind dasselbe Muster: Ein Fehler oder eine fehlende Verbindung erscheint als erfolgreiches leeres Ergebnis. Die Lösung sollte **eine** Unterscheidung an **einer** Stelle einführen, nicht fünf Einzelflags.

| Status | Bedeutung | Quelle heute |
| --- | --- | --- |
| `OK` | Quelle hat geantwortet, Ergebnis ist vollständig, auch wenn es leer ist | vorhanden |
| `NOT_CONNECTED` | Quelle nicht eingerichtet oder Sitzung fehlt. Kein Fehler, aber kein Ergebnis. | **neu** (F-03) |
| `UNAVAILABLE` | Quelle eingerichtet, Abruf gescheitert oder unvollständig | vorhanden |

**Empfehlung:**
- Das vorhandene `SearchSourceStatus` (`MediaModels.kt:475`) um `NOT_CONNECTED` erweitern.
- Denselben Typ in `DiscoverFeedUseCase` für den Plex-Katalog verwenden (statt `plexCatalogError`/`plexIndexError`).
- Für die Requests-Listen in Discover bleibt das vorhandene `requestsError`. Eine Umstellung ist optional und kein Teil dieses Plans.
- Kein neuer Ergebnis-Wrapper und keine Änderung an `AppResult`. Die Repository-Ebene bleibt bei `AppResult`. Erst der Use Case übersetzt in einen Quellenstatus.
- **Fehlerklassen im Seerr-Client (F-02/F-15):**
  - Nur **401** ist `Auth` (Sitzung ungültig).
  - **403** wird ein eigener Fall „keine Berechtigung“, die Sitzung bleibt bestehen. Das vereinheitlicht `errorFor` mit `requestErrorFor`.
  - Netzwerk und 5xx bleiben `Network`.
  - Eine unlesbare Antwort wird `Unknown` (F-15).
  - Ob 403 einen neuen `AppError`-Fall braucht oder `Unknown` mit Text genügt, entscheidet der Android Lead. Der Plan verlangt nur, dass 403 die Sitzung nicht trennt.

### 9.2 Was „bestätigter Plex-Treffer“ heißt

Die Entscheidungen P1, P2, P3 und P5 verwenden „bestätigt“. Der Code kennt dafür schon eine Definition. Es braucht **keinen** dritten Matcher:

- `PlexMatch.Confidence.TMDB_GUID`: bestätigt.
- `PlexMatch.Confidence.TITLE_YEAR`: vorläufig. `SeerrDetailRouter.resolve` (`features/discover/.../SeerrDetailRouter.kt:35–57`) bestätigt ihn beim Öffnen mit genau einem lesenden Plex-Detailabruf (gleiche TMDB-ID → Plex).
- `findMatch`: **nie** bestätigt. Es darf nur noch als Vorfilter dienen (wie `DetailEnrichment:59`).

**Wichtige Lücke:** Bei einem Katalogfehler gibt es kein `plexMatch`. `RequestsCardNavigation.actionFor` liefert dann für Filme mit TMDB-ID `ROUTE`, und der Router führt auf die Requests-Filmseite mit „Film anfragen“. Das würde Anfragbarkeit vortäuschen, was P1 verbietet. Deshalb braucht die Karte die Information, dass der Abgleich nicht stattfand. Das ist **kein** neuer Matcher, nur der Katalogstatus aus 9.1, der an die Karte bzw. den Router weitergegeben wird.

**Offene Hypothese H1:** Ob die Requests-Filmseite (SE2) selbst noch einmal gegen Plex prüft, bevor sie „Film anfragen“ zeigt, habe ich nicht verifiziert. Wenn ja, ist die Lücke dort schon geschlossen und der Katalogstatus genügt für den Hinweis. **Prüfen, bevor S3 geschnitten wird.**

### 9.3 Verhalten je Fläche

| Fläche | Plex-Katalog OK | Plex-Katalog `UNAVAILABLE` | Seerr `NOT_CONNECTED` / `UNAVAILABLE` |
| --- | --- | --- | --- |
| **Discover (P1)** | wie heute | Requests-Reihen bleiben sichtbar. Keine Karte zeigt „anfragbar“ oder „in Plex“. Öffnen führt nicht zur Anfrage-Aktion ohne Abgleich (9.2). Ein Hinweis mit **Aktualisieren** erscheint. | wie heute über `requestsError`, aber mit Unterscheidung „nicht verbunden“ vs. „Fehler“ |
| **Meine Anfragen (P2)** | vollständige Liste (F-05/F-23), korrekter Status (F-06). Weiterleitung zu Plex nur bei `TMDB_GUID` oder durch den Router bestätigtem `TITLE_YEAR`. | vollständige Liste, **keine** Plex-Weiterleitung. Öffnen führt zur Requests-Seite, dort keine Anfrage ohne Abgleich (H1). | Liste nicht ladbar → Fehlerzustand, nicht leer |
| **Darstellerseite (P3)** | Biografie und Plex-Filme nur über `plexMatch` (F-10b) | Biografie sichtbar, Plex-Reihe ausgeblendet mit Hinweis | Biografie aus Seerr fehlt → bisheriges Verhalten |
| **Mediathek (P4)** | vollständige Liste | Fehler mit **Wiederholen**. Keine Teilliste, keine alte Liste als „vollständig“. | — |
| **Ähnliche Titel (P5)** | nur `plexMatch` (heute erfüllt) | Plex-Treffer entfallen. Seerr-Kandidaten erscheinen **nicht** als Plex-Treffer. | Plex-eigene Ähnlich-Liste wie heute |
| **Suche (E-S-5, unverändert)** | wie heute; F-10c offen (Abschnitt 11) | „Suche nicht verfügbar“ (heute schon) | **neu:** Hinweis „Requests nicht verbunden“ statt „keine Treffer“ (F-03) |

---

## 10. Abhängigkeiten und vermiedene Doppellösungen

| Nr. | Überschneidung | Entscheidung |
| --- | --- | --- |
| D1 | QA A1 `plexIndexError` und mein S3 `plexCatalogError` | **Eine** Lösung: Quellenstatus aus 9.1, in S3 umgesetzt |
| D2 | QA A4 (`Error(Auth)`) und F-03 über Quellenstatus | **Eine** Lösung: `NOT_CONNECTED`. `Auth` bleibt der Sitzungsungültigkeit vorbehalten (F-02). |
| D3 | QA A7 / F-09 und mein B1 (`loadSection`) + S4 (Preload `:372/374`) | F-09 wird **in** B1 und S4 erledigt, kein eigener Schritt. `cw` (`:363`) gehört dazu, ist aber Klasse B (nur Anzeige). |
| D4 | F-10b (Darstellerseite → `plexMatch`) und mein S5 (Darstellerseite bei Katalogfehler) | **Ein** Schritt, gleiche Datei (`ActorDetailUseCase.kt`), ein Test |
| D5 | F-02 und F-03 | Gleiche Datei (`SeerrRepositoryImpl.kt`), aber getrennte Ursachen. F-02 macht den Zustand „nicht verbunden“ seltener, F-03 macht ihn sichtbar. Es braucht beide; sie sind **unabhängig vom Plex-Track** und können parallel laufen. |
| D6 | F-03 (`NOT_CONNECTED`) und S3 (Katalogstatus) | S3 nutzt den Typ aus 9.1. Deshalb muss die **Typerweiterung zuerst** (in R2) oder gemeinsam mit S3 erfolgen, nicht zweimal. |
| D7 | F-05/F-06 und P2 | Kein Teil der Datenintegrität im engen Sinn, aber durch P2 Pflicht. Eigener Track C. |
| D8 | F-15 und F-02a | Wenn 9.1 umgesetzt ist (unlesbare Antwort ≠ Auth), behebt R1 F-02a vollständig. F-15 braucht dann nur noch die Klassifikation im Client. |

**Abhängigkeiten zu F-01/F-04:**
- F-03 und F-01 brauchen denselben Statustyp (D6).
- F-02 verändert nicht den Plex-Katalog, wohl aber, ob Discover-Requests-Reihen überhaupt geladen werden. Ein Test zu P1 muss beide Achsen kombinieren (Matrix in 9.3).
- F-10 hängt an F-01: Ohne verlässlichen Katalog ist auch ein „bestätigter“ Titel/Jahr-Treffer nicht aussagekräftig. Deshalb kommt F-10b nach S3.
- F-04 (S1) ist Voraussetzung dafür, dass `UNAVAILABLE` beim Katalog auch Kürzungen erfasst. Sonst bleibt eine gekürzte Mediathek „OK“.

---

## 11. Gemeinsamer priorisierter Plan (überholt durch Abschnitt 17)

Drei Tracks. Track A und B sind voneinander unabhängig und können parallel laufen. Jeder Schritt ist für sich auslieferbar.

| Prio | Schritt | Inhalt | Befunde | Dateien (Kern) | Tests |
| --- | --- | --- | --- | --- | --- |
| 1 | **A-S1+B1** | API: Seitenfehler und `maxPages`-Kürzung → `Error`. Mediathek-Raster zeigt Fehler mit Wiederholen (P4). `loadSection` speichert keinen Fehler als leer. | F-04, F-09 (Teil) | `PlexMediaApi.kt`, `PlexMediaRepositoryImpl.kt`, `BrowseScreens.kt` (nur `loadSection`/Rasterzustand) | T1–T7, QA T-5, T-9 (Teil) |
| 1 | **B-R1** | Seerr: Nur 401 trennt. `restoreSession` trennt nur bei `Auth`, sonst Status „getrennt (vorübergehend)“ mit erhaltenem Cookie. 403 einheitlich ohne Trennung. | F-02a–c, F-15 (Teil) | `SeerrRepositoryImpl.kt`, `SeerrApi.kt` | QA T-3, neu: 403 auf Liste trennt nicht; unlesbare `/auth/me`-Antwort trennt nicht |
| 2 | **B-R2** | `SearchSourceStatus.NOT_CONNECTED`. `searchDiscovery` meldet „nicht verbunden“ statt leer. Die Suche zeigt einen Hinweis. Optional 400 → `UNAVAILABLE` mit Log (F-14). | F-03, F-14 | `MediaModels.kt`, `SeerrRepositoryImpl.kt`, `UnifiedSearchUseCase.kt`, Suchanzeige | QA T-4, T-11 |
| 2 | **A-S2** | Leere Mediathekenliste der Sitzung → `Error`, einheitlich mit `getRecentlyAddedPage` geklärt | F-01b | `PlexMediaRepositoryImpl.kt` | T8, QA T-2 |
| 3 | **A-S3** | `PlexCatalogLoader` und Discover mit Katalogstatus (Typ aus R2). P1: Karten ohne Abgleich ohne Anfragbarkeit, Hinweis mit Aktualisieren. **Vorher H1 klären.** | F-01 | `DiscoverFeedUseCase.kt`, neuer Helfer, Kartenzustand Discover | T9, T10, QA T-1 |
| 4 | **A-S4** | Home: Preload übergibt `AppResult`, Empfehlungen ohne Fehler-Cache, Hero sicher degradiert, Meine Anfragen ohne Plex-Weiterleitung bei Katalogfehler (P2) | F-01, F-09 (Rest) | `BrowseScreens.kt` (Ladepfad), `PersonalRecommendationsUseCase.kt`, `HomeHeroUseCase.kt` | T11, T12, QA T-9 |
| 5 | **A-S5** | Darstellerseite: `findMatch` → `plexMatch`, Plex-Reihe nur bei Katalog OK (P3). Ähnliche Titel bei Katalogfehler ohne Plex-Treffer (P5). | F-01, F-10b | `ActorDetailUseCase.kt`, `DetailEnrichmentUseCase.kt` | T13, T14, QA T-10 (Teil) |
| 6 | **C-1** | Anfragestatus 3/4/5 korrekt | F-06 | `SeerrRepositoryImpl.kt` | QA T-6 (Status) |
| 6 | **C-2** | Meine Anfragen vollständig: Paging statt `take(15)`, Titelauflösung ohne N+1-Spitzen | F-05, F-23 (Teil) | `SeerrRepositoryImpl.kt`, `SeerrApi.kt` | QA T-6 (>15) |
| 7 | **Entscheidungen** | F-10c (Suche: Index aus 12 Treffern), F-10e (Hero mit `findMatch`), F-11 (`searchLocal` ohne Pin-Filter) | F-10c/e, F-11 | — | QA T-10 (Rest) |
| 8 | **Robustheit** | Caches thread-sicher, `finally` in `detailDto` | F-07, F-08 | `SeerrRepositoryImpl.kt` | QA T-7, T-8 |

**Warum diese Reihenfolge:**
- R1 steht mit S1 auf Prio 1. Heute löscht ein einziger Netzfehler beim Start die Sitzung dauerhaft, und davon hängen Suche, Discover-Reihen und Meine Anfragen ab. Der Eingriff ist klein und isoliert.
- R2 kommt vor S3, weil S3 den Statustyp braucht (D6).
- S5 folgt S3, weil die Bedeutung „bestätigt“ einen verlässlichen Katalog voraussetzt.
- Track C ist durch P2 Pflicht, aber unabhängig von der Datenintegrität. Er darf auch früher laufen, wenn ein Entwickler frei ist.

**Abweichung von der QA-Priorität:** QA reiht F-01+F-03 vor F-02. Ich ziehe F-02 (R1) nach vorn auf Prio 1. Begründung: F-02 erzeugt den Zustand, den F-03 verschleiert, und F-02 zerstört Benutzerdaten (Cookie), F-03 nicht. F-01 (S3) braucht vorher R2 und klärt H1. Inhaltlich sind beide Reihenfolgen vertretbar.

### 11.1 Offene Punkte zur Klärung

| Nr. | Frage | Wer | Blockiert |
| --- | --- | --- | --- |
| H1 | Prüft die Requests-Filmseite selbst gegen Plex, bevor sie „Film anfragen“ zeigt? | Android Lead (Codeprüfung) | S3, S4 (P1/P2) |
| H2 | Liefert Seerr für einen normalen Benutzer 403 auf Nebenendpunkten? | QA am Server, lesend | Gewichtung R1 |
| H3 | Gibt es im PMS Filme in mehreren angehefteten Mediatheken ohne TMDB-GUID (F-10f)? | QA am PMS, lesend | Gewichtung F-10 |
| H4 | Gilt das P1-Prinzip „keine Anfragbarkeit ohne bestätigten Abgleich“ auch für die Suche (F-10c)? | PO | Prio-7-Entscheidung |
| H5 | Darf „Ähnliche Titel“ Treffer aus nicht angehefteten Mediatheken zeigen (F-11)? | PO | Prio-7-Entscheidung |
| H6 | Bleibt die Suche nach einem Fehler mit altem Ergebnis stehen (F-12, ViewModel)? | QA am Gerät | — |

---

## 12. Grenze zum Android Lead (V1–V3)

- Kein Schritt dieses Plans ändert Navigation, Routen, `NavigationFocusStore`, `TopLevelRoutes`, BACK-Ketten oder Fokusanforderungen.
- **Berührungspunkte nur in gemeinsamen Dateien:**
  - `BrowseScreens.kt`: B1 (`loadSection`, `:639–646`) und S4 (Ladepfad `:360–380`) ändern ausschließlich Ladezustände.
  - `DiscoverScreens.kt`: Hinweis mit Aktualisieren (S3) nutzt ein vorhandenes Aktualisieren-Ziel. Wird ein neues fokussierbares Element nötig, gehört die Fokusführung in V1–V3 und wird **nicht** in diesem Plan entworfen.
- **Empfehlung:** Die UI-Teile von B1, S3 und S4 nach Abschluss von V1–V3 schneiden, damit sich Änderungen in `BrowseScreens.kt` und `DiscoverScreens.kt` nicht überlagern. Domain- und Repository-Teile (S1, S2, R1, R2, Helfer aus S3, S5, C-1) sind davon unabhängig und können sofort beginnen.

---

## 13. Testzuordnung (gesamt)

| Test | Inhalt | Schritt |
| --- | --- | --- |
| T1–T7 | API-Paging, Cache, Wiederherstellung | S1 |
| T8 / QA T-2 | Sitzung ohne Mediathekenliste | S2 |
| T9, T10 / QA T-1 | Discover bei Katalogfehler bzw. leerem Katalog; keine Karte anfragbar ohne Abgleich | S3 |
| T11, T12 / QA T-9 | Home-Empfehlungen, Hero, Refresh behält Daten ohne Teilliste als vollständig | S4 |
| T13, T14 / QA T-10 (Teil) | Darstellerseite nur `plexMatch`, Duplikat ohne TMDB → kein Treffer; ähnliche Titel bei Katalogfehler | S5 |
| QA T-3 + neu T15, T16 | Netzfehler/5xx/unlesbar bei `/auth/me` behält Cookie (T15); 403 auf Liste trennt nicht, 401 trennt (T16) | R1 |
| QA T-4, T-11 + neu T17 | Suche ohne Sitzung → `NOT_CONNECTED` (T17); 400 und Nicht-JSON getrennt klassifiziert | R2 |
| QA T-6 | Status 3/4/5; mehr als 15 Anfragen | C-1, C-2 |
| QA T-7, T-8 | Parallelzugriff, Abbruch | Prio 8 |
| QA T-12 | Plex-Fehler bei Seerr-Erfolg → „Suche nicht verfügbar“ (E-S-5, Regressionsschutz) | bestehend, unverändert |

---

# Teil II – H1-Befund und finaler Plan (Stand `e6ddd39`)

**Kürzel zusätzlich:** `disc/` = `features/discover/src/main/kotlin/com/plexcinema/features/discover/`

## 14. H1 – Requests-Filmseite und Plex-Abgleich

### 14.1 Datenfluss (gelesen, nicht vermutet)

1. **Einstieg:** `openSeerrMovie` (`MainActivity.kt:495–501`) legt nur einen Seed (`DetailSeedStore`) ab und navigiert mit der **TMDB-ID als einzigem Routenparameter**. Kein Plex-Status, kein `PlexMatch`.
2. **Wer öffnet die Seite:**

   | Einstieg | Weg | Plex-Prüfung vorher |
   | --- | --- | --- |
   | Discover-Reihen, Discover-Hero, Home-Empfehlungen, Meine Anfragen, Darsteller-Credits | `RequestsCardNavigation.actionFor` → `ROUTE` → `SeerrDetailRouter.resolve` (`MainActivity.kt:503–520`) | nur über `card.plexMatch`. Fehlt er (z. B. bei Katalogfehler), führt der Router direkt zur Seerr-Seite (`disc/SeerrDetailRouter.kt:36–39`). |
   | Ähnliche Titel auf der Plex-Detailseite („außerhalb Plex“) | `onOpenSeerrItem = openSeerrMovie` (`MainActivity.kt:1137`, `MovieDetailScreen.kt:425`) | **keine**: am Router vorbei |
   | Ähnliche Titel auf der Seerr-Seite | `openSimilar` → Router (`SeerrMovieDetailViewModel`) | nur über `plexMatch` |
   | TITLE_YEAR-Treffer, Plex-Detailabruf scheitert | Router: „different, missing, **error** → Seerr page“ (`disc/SeerrDetailRouter.kt:27–28`, `:43–52`) | Prüfung gescheitert, trotzdem Seerr-Seite |

3. **ViewModel:** `SeerrMovieDetailViewModel` hängt nur von `SeerrRepository`, `DetailEnrichmentUseCase`, `SeerrRequestCoordinator` und `SeerrDetailRouter` ab. Es gibt **keinen** Plex-Repository-Zugriff für den angezeigten Titel. `load()` ruft nur `seerrRepository.getMediaDetail` auf.
4. **Anfrage-Aktion:** `hasRequestAction = heroInfo?.requestLabel != null`. `seerrHeroInfo` (`domain/.../SeerrHeroInfo.kt:53–80`) setzt `requestLabel` ausschließlich aus `detail.status.isRequestable`, also aus dem **Seerr-Status**.
5. **Seerr-Status „anfragbar“:** `AvailabilityStatus.isRequestable` ist `UNKNOWN || DELETED` (`MediaModels.kt:77–78`). „Seerr kennt den Titel nicht“ gilt also als anfragbar.
6. **Absenden:** `onDialogConfirmed` → `requestCoordinator.requestItem(item)` **ohne** `availableInPlex` (Standardwert `false`, `disc/SeerrRequestCoordinator.kt:58`). `validateSeerrRequest` (`:132–148`) prüft Plex nur über `availableInPlex`/`item.plexRef`, beide auf diesem Weg leer.
7. **Serien:** Es gibt keine Seerr-Serienseite (`SeerrDetailRouter.seerr`: Serie → `None`). Karten mit `SERIES_LEGACY` öffnen direkt den Staffel-Anfragedialog, wenn `opensRequestDialog(item, availableInPlex)` gilt (`disc/DiscoverScreens.kt:1511`, `SeerrRequestConfirmDialog.kt:56–57`): Serie und `!availableInPlex && plexRef == null`. Bei Katalogfehler ist `availableInPlex = false`.

### 14.2 Antworten

| Frage | Antwort | Einstufung |
| --- | --- | --- |
| 1. Prüft die Requests-Filmseite selbst gegen Plex? | **Nein.** Sie verlässt sich auf die Plex-Prüfung des Aufrufers und auf den Seerr-Status. | **bestätigt** (14.1 Punkte 3–6) |
| 2. Kann sie eine Anfrage anbieten, obwohl der Plex-Abgleich nicht erfolgreich war? | **Ja**, wann immer Seerr den Titel als `UNKNOWN`/`DELETED` meldet. Das gilt für alle vier Einstiege in 14.1, auch bei gescheitertem Katalog und bei gescheitertem TITLE_YEAR-Abruf. | Codepfad **bestätigt**, verstößt gegen H4. |
| 2a. Führt das in der Praxis zu einer falschen Anfrage? | Nur wenn Seerr den Titel nicht als verfügbar kennt, obwohl er in Plex liegt (Seerr-Synchronisation veraltet oder andere Mediatheken als in der App). Sonst meldet Seerr `AVAILABLE`, und `isRequestable` ist falsch. | **wahrscheinlich selten**, nicht beobachtet. Der Seerr-Status ist eine zweite Schutzschicht, aber nicht die H4-Regel. |
| 2b. Serien | Bei Katalogfehler öffnet eine Serienkarte den Staffel-Anfragedialog, ohne dass die App Plex abgeglichen hat. Ob einzelne Staffeln anfragbar sind, entscheidet der Seerr-Staffelstatus. | Codepfad **bestätigt**, verstößt gegen H4. |
| 3. Welche Information braucht die Seite? | Ein **Plex-Verfügbarkeitsstatus** des Titels: `IN_PLEX` / `NOT_IN_PLEX` / `UNKNOWN` (Abschnitt 15.1). Die Anfrage-Aktion braucht `NOT_IN_PLEX` **und** einen anfragbaren Seerr-Status. | Entwurf |
| 4. Genügt die Fehlerweitergabe aus S3? | **Nein.** S3 kennt nur Discover. Mindestens ein Einstieg (ähnliche Titel auf der Plex-Detailseite) geht am Router vorbei, und die Route trägt nur die TMDB-ID. Auch Prozess-Neustart und BACK-Wiederherstellung kommen ohne Seed an (`DetailSeedStore.peek` kann `null` sein). **Die Seite muss den Status selbst ermitteln.** | Ableitung aus bestätigtem Code |

**Empfehlung zu 4:** Die Seite ermittelt den Status im ViewModel über dieselbe Domain-Policy wie alle anderen Flächen (15.1), auf Basis des Katalogs aus `PlexCatalogLoader`. Ein Status, der über Seed oder Route mitgegeben wird, wäre umgehbar und nach einem Neustart weg. Normalerweise kostet das keinen zusätzlichen Netzaufruf, weil der Katalog pro Mediathek 90 s gecacht ist. Nach Ablauf lädt er neu; das ist gewollt.

---

## 15. Gemeinsame Domain-Policies (klein, keine neue Schicht)

### 15.1 `PlexAvailability`: eine zweite Achse neben dem Seerr-Status

Wichtig: `AvailabilityStatus` ist der **Seerr**-Status, und dort bedeutet `UNKNOWN` „anfragbar“ (`MediaModels.kt:77–78`). Ein unbekannter **Plex**-Status darf deshalb **nicht** als `AvailabilityStatus.UNKNOWN` kodiert werden. Er braucht einen eigenen kleinen Typ.

| Wert | Bedingung | Folge |
| --- | --- | --- |
| `IN_PLEX` | Katalog `OK` und `plexMatch` mit `TMDB_GUID`, oder `TITLE_YEAR` beim Öffnen bestätigt (Router) | Plex-Detailseite |
| `NOT_IN_PLEX` | Katalog `OK` und vollständig, **kein** `plexMatch` und **kein** Titel/Jahr-Kandidat | Anfragbarkeit gemäß Seerr-Status |
| `UNKNOWN` | Katalog `UNAVAILABLE`/`NOT_CONNECTED`, oder `TITLE_YEAR` nicht bestätigbar (anderer TMDB-Wert ausgenommen, s. u.), oder mehrdeutige Titel/Jahr-Kandidaten | Requests-Inhalt sichtbar, **keine** Anfrage-Aktion, Hinweis „Plex-Verfügbarkeit unbekannt“ |

**Sonderfälle:**
- `TITLE_YEAR` mit **abweichender** TMDB-ID im Plex-Detail: Das ist ein bestätigter Nicht-Treffer → `NOT_IN_PLEX`. Scheitert der Abruf dagegen (Fehler oder TMDB-ID fehlt), ist das `UNKNOWN`. Heute behandelt der Router beides gleich (`disc/SeerrDetailRouter.kt:27–28`).
- Mehrere Titel/Jahr-Kandidaten ohne TMDB (F-10f): `UNKNOWN`, nicht `NOT_IN_PLEX`.

**Eine Funktion, eine Stelle:** `PlexAvailabilityPolicy.of(remote, catalog)` in `domain/usecase`, neben `MediaMatcher`. Sie nutzt ausschließlich `MediaMatcher.plexMatch` und `titleYearHits`. Damit ist F-10 für alle Bestätigungsflächen gelöst (15.3).

**Anfragbarkeit überall:** `requestable = plexAvailability == NOT_IN_PLEX && seerrStatus.isRequestable`. Das ersetzt die verstreuten Prüfungen `availableInPlex`/`plexRef` als Entscheidungsgrundlage; die Felder bleiben als Daten erhalten.

### 15.2 Quellenstatus (aus 9.1, unverändert)

`SearchSourceStatus` erhält `NOT_CONNECTED`. Derselbe Typ beschreibt den Katalog im `PlexCatalog`-Ergebnis von S3. `UNAVAILABLE` umfasst Fehler **und** Unvollständigkeit (S1/S2), denn eine gekürzte Mediathek ist nicht „ausreichend vollständig“ im Sinne von H4.

### 15.3 Matching-Konsistenz (F-10)

| Stelle | heute | Ziel |
| --- | --- | --- |
| `DiscoverFeedUseCase` | `plexMatch` | über `PlexAvailabilityPolicy` |
| `PersonalRecommendationsUseCase` | `plexMatch` | über `PlexAvailabilityPolicy` |
| `DetailEnrichmentUseCase:74` | `plexMatch` | über Policy; `:59` bleibt Vorfilter |
| `ActorDetailUseCase:86` | `findMatch` | `plexMatch` (nur `IN_PLEX`-Kandidaten) |
| `UnifiedSearchUseCase.combine` | `findMatch` auf 12 Hub-Treffern | Policy auf dem **vollständigen Katalog** (H4) |
| `HomeHeroUseCase:174` | `findMatch` | `plexMatch`; der Hero zeigt Plex-Einträge, ein mehrdeutiger Treffer entfällt |
| Seerr-Filmseite | keiner | Policy (H1) |

Danach hat `findMatch` nur noch eine Nutzung, den Vorfilter in `DetailEnrichment:59`. Er kann dort durch `plexMatch == null` ersetzt und `findMatch` gelöscht werden. Dabei ändert sich nichts am Ergebnis, weil der Vorfilter nur über Zusatzabrufe entscheidet. QA T-10 wird damit zum Test „es gibt nur noch eine Regel“.

---

## 16. Pflicht- und Optionaldaten (Prüfauftrag 4)

### 16.1 Vollständiger Plex-Katalog zwingend

| Datenfluss | Grund |
| --- | --- |
| Discover: Requests-Karten, Hero-Slider | Anfragbarkeit und Plex-Weiterleitung (H4) |
| Home: Empfehlungen, Meine Anfragen | Plex-Weiterleitung nur bestätigt (P2), Anfragbarkeit (H4) |
| Suche: Requests-Treffer | H4 ausdrücklich |
| Seerr-Filmseite: Anfrage-Aktion | H1 |
| Serienkarten: Staffel-Anfragedialog | H4, 14.2 Zeile 2b |
| Darstellerseite: Plex-Filme | P3 |
| Ähnliche Titel: Plex-Treffer | P5, H5 |
| Mediathek-Raster | P4, eigener Anzeigefall ohne Abgleich |

### 16.2 Leere Liste bleibt zulässig (optionale Daten)

Gilt nur, wenn das Leere **nicht** als Aussage „nicht in Plex“ oder „anfragbar“ weiterverwendet wird:

- Logos, Cast, Extras, Trailer, Bewertungen (Klasse C aus Abschnitt 2)
- Seerr-Ähnliche als Kandidatenquelle und Plex-eigene Ähnliche (`plexSimilarDef`). Fehlen sie, gibt es keine Reihe, aber keine falsche Aussage.
- Fortsetzen (`cw`, `BrowseScreens.kt:363`): Anzeige ohne Abgleich. F-09 verlangt nur, dass ein Fehler die letzten Daten nicht überschreibt.
- Home-Hero: darf bei Katalogfehler leer oder nur mit Plex-Einträgen degradieren.
- Seerr-Discover-Listen: haben eigene Fehlerfelder (`trendingError`, `requestsError`). Leer bei Erfolg ist korrekt.

### 16.3 Wo „unbekannt“ statt `UNKNOWN`/anfragbar stehen muss

- Überall, wo heute `availableInPlex = false` **ohne** erfolgreichen Katalog entsteht: `DiscoverItem`, `UnifiedSearchItem` (`canRequest`), Empfehlungs-Karten, Darsteller-Credits, ähnliche Titel.
- In `seerrHeroInfo`: `requestLabel` nur bei `NOT_IN_PLEX`; bei `UNKNOWN` eine eigene Statuszeile statt der Seerr-Zeile „Nicht angefragt“.
- In `opensRequestDialog`/`canConfirmRequest`/`validateSeerrRequest`: zusätzlich `PlexAvailability` beachten. **Letzte Verteidigungslinie:** `SeerrRequestCoordinator.requestItem`/`requestSeasons` lehnen ab, wenn der Status nicht `NOT_IN_PLEX` ist. Damit kann keine Fläche die Regel umgehen, auch künftige nicht.

### 16.4 Wie Requests-Detailseiten H4 nicht umgehen

1. Die Seite ermittelt den Status selbst (14.2, Frage 4). Sie verlässt sich nicht auf Seed oder Route.
2. Die Anfrage-Aktion entsteht nur aus der zentralen Regel in 15.1.
3. Der Coordinator prüft dieselbe Regel noch einmal (16.3), unabhängig von der UI.
4. Der Router unterscheidet „Abruf gescheitert“ (`UNKNOWN`) von „anderer Titel“ (`NOT_IN_PLEX`).

---

## 17. Finaler Implementierungsplan

Die Paketstruktur bleibt. Neu sind nur **R0** (Policy-Typen) und **S6** (Requests-Seite und Coordinator). F-10 wird über die Policy in den bestehenden Paketen umgesetzt und ist kein eigener Großschritt.

| Paket | Inhalt | Befunde | Voraussetzung | Kerndateien |
| --- | --- | --- | --- | --- |
| **S1 + B1** *(läuft beim Android Lead)* | Seitenfehler/Kürzung → `Error`; Mediathek zeigt Fehler mit Wiederholen; `loadSection` speichert keinen Fehler als leer | F-04, F-09 (Teil) | — | `PlexMediaApi.kt`, `PlexMediaRepositoryImpl.kt`, `BrowseScreens.kt` (Mediathek) |
| **R1** | Nur 401 trennt die Sitzung. `restoreSession` behält das Cookie bei Netz-, 5xx- und Parsefehlern (Status `ERROR`, nicht `DISCONNECTED`). 403 trennt nicht. Unlesbare Antwort → `Unknown`. | F-02, F-15 | — | `SeerrRepositoryImpl.kt`, `SeerrApi.kt` |
| **S2** | Leere Mediathekenliste der Sitzung → `Error`; Kaltstart liefert keinen leeren Katalog als `OK` | F-01b | S1 empfohlen | `PlexMediaRepositoryImpl.kt` |
| **R0** *(neu, klein)* | `SearchSourceStatus.NOT_CONNECTED`; Typ `PlexAvailability`; `PlexAvailabilityPolicy.of` auf `plexMatch` | Basis für F-01/F-03/F-10/H4 | — | `domain/model`, `domain/usecase` |
| **R2** | Suche: fehlende Seerr-Sitzung → `NOT_CONNECTED` mit Hinweis; 400 → `UNAVAILABLE` mit Log | F-03, F-14 | R0 | `SeerrRepositoryImpl.kt`, `UnifiedSearchUseCase.kt`, Suchanzeige |
| **S3** | `PlexCatalogLoader` liefert `PlexCatalog(status, movies, series, index)`; Discover nutzt die Policy. Requests-Karten bleiben sichtbar; bei `UNKNOWN` keine Anfrage, kein „in Plex“, Hinweis mit Aktualisieren. Serienkarten öffnen bei `UNKNOWN` keinen Staffeldialog. | F-01, H4 | S1, S2, R0 | `DiscoverFeedUseCase.kt`, Helfer, `DiscoverScreens.kt` (Kartenzustand) |
| **S6** *(neu)* | Seerr-Filmseite ermittelt `PlexAvailability` selbst; Anfrage-Aktion nur bei `NOT_IN_PLEX`; Coordinator lehnt sonst ab; Router trennt „gescheitert“ von „anders“ | H1, H4 | S3 (Loader) | `SeerrMovieDetailViewModel.kt`, `SeerrHeroInfo.kt`, `SeerrRequestCoordinator.kt`, `SeerrDetailRouter.kt` |
| **S4** | Home: Preload gibt `AppResult` weiter; Empfehlungen und Meine Anfragen über die Policy; kein Cache bei Katalogfehler; Hero auf `plexMatch` | F-01, F-09 (Rest), F-10e, P2 | S3 | `BrowseScreens.kt` (Ladepfad), `PersonalRecommendationsUseCase.kt`, `HomeHeroUseCase.kt` |
| **S5** | Darstellerseite auf Policy (`findMatch` entfällt); ähnliche Titel auf Policy; `searchLocal`-Nachschlagen nur angeheftete Mediatheken (H5); danach `findMatch` löschen | F-01, F-10b/d, F-11, P3, P5, H5 | S3 | `ActorDetailUseCase.kt`, `DetailEnrichmentUseCase.kt`, `MediaMatcher.kt` |
| **R3** *(Suche nach H4)* | `UnifiedSearchUseCase` gleicht Seerr-Treffer gegen den vollständigen Katalog ab, nicht gegen 12 Hub-Treffer. Katalog `UNAVAILABLE` → Requests-Treffer sichtbar, `canRequest = false`, Hinweis. E-S-5 bleibt: Scheitert die Plex-Suche, ist die Suche nicht verfügbar. | F-10c, H4 | S3, R2 | `UnifiedSearchUseCase.kt`, Suchanzeige |
| **C-1 / C-2** | Anfragestatus 3/4/5; Meine Anfragen vollständig (Paging statt `take(15)`) | F-06, F-05, F-23 | — | `SeerrRepositoryImpl.kt`, `SeerrApi.kt` |
| **Robustheit** | Caches thread-sicher, `finally` in `detailDto` | F-07, F-08 | — | `SeerrRepositoryImpl.kt` |

**Zu H5:** `MediaItem.librarySectionId` existiert (`MediaModels.kt:192`) und wird im API gesetzt (`PlexMediaApi.kt:1075`, `:1502`). Ob er auch bei `/hubs/search`-Treffern immer gefüllt ist, habe ich nicht geprüft (**offen**, Prüfung im Rahmen von S5). Fehlt er, wird der Treffer verworfen. Das ist sicher, weil ein fehlender Treffer nur eine Karte weniger bedeutet.

---

## 18. Abhängigkeiten, Reihenfolge, Grenze zu V1–V3

### 18.1 Reihenfolge

```
Welle 1 (sofort, parallel):  S1+B1 (Lead, läuft) | R1 | R0 | C-1
Welle 2:                     S2 | R2 (braucht R0)
Welle 3:                     S3 (braucht S1, S2, R0)
Welle 4 (parallel):          S6 | S4 | S5   (brauchen den Loader aus S3)
Welle 5:                     R3 (braucht S3, R2) | C-2
Welle 6:                     Robustheit F-07/F-08
```

**Warum:**
- R1 und R0 haben keine Abhängigkeiten und keinen Überlappungsbereich mit S1+B1. Sie berühren `SeerrRepositoryImpl`, `SeerrApi` und das Domain-Modell, nicht die Plex-API und nicht `BrowseScreens.kt`.
- S6 gehört direkt hinter S3. Erst mit S3 + S6 ist H4 für Discover **lückenlos**, weil Discover-Karten sonst über den Router zur Seerr-Seite mit Anfrage-Aktion führen. **S3 sollte deshalb nicht ohne S6 ausgeliefert werden**, oder S3 sperrt bis dahin `ROUTE` bei `UNKNOWN`.
- R3 kommt spät, weil die Suche heute schon E-S-5 einhält und der Fehlerfall (Titel außerhalb der 12 Treffer) selten ist. Der Katalogabruf pro Suche braucht den Loader und seine Cache-Regeln.

### 18.2 Grenze zum Android Lead

- **V1–V3 ist committet** (`e6ddd39`; berührt `DiscoverScreens.kt`, `DiscoverFocusPolicy.kt`, Navigationsdateien). Die frühere Sperre „UI erst nach V1–V3“ entfällt damit. Bestehen bleibt: keine Änderungen an Navigation und Fokuspolitik.
- **Konfliktvermeidung mit S1+B1 (läuft):** `BrowseScreens.kt` erst nach dem Merge von S1+B1 anfassen. Das betrifft **S4**.
- `DiscoverScreens.kt` (S3) und `SeerrMovieDetailScreen`/ViewModel (S6): Sie verändern Kartenzustand und Hinweistext. Wird ein **neues fokussierbares** Element nötig (Aktualisieren auf Discover, Hinweis auf der Seerr-Seite), legt der Android Lead als Code-Owner der Fokuspolitik das Startziel fest. `startFocus` der Seerr-Seite fällt ohne Aktion schon heute auf Cast oder Ähnliche zurück; das passt.

### 18.3 Cache-Invalidierung

| Cache | Regel |
| --- | --- |
| Plex pro Mediathek (90 s, `getLibrarySectionItems`) | nur `Success` und nur **vollständige** Ergebnisse speichern (S1). Kein eigener Cache im `PlexCatalogLoader`. |
| Empfehlungen (Schlüssel mit `allLibrary.size`) | Kein Eintrag bei Katalog `≠ OK` (S4). Den Status in den Schlüssel aufnehmen, damit nach Erholung neu berechnet wird. |
| Discover-Feed (durch K3 im Zustand gehalten) | Ein Feed mit Katalog `UNAVAILABLE` darf beim Wiedereintritt erhalten bleiben, aber **Aktualisieren** muss neu laden. Optional: Beim Wiedereintritt einmal still neu laden, wenn der Status nicht `OK` war (keine Schleife). |
| Seerr-Discover-Cache | wird heute bei `disconnect()` geleert. Nach R1 seltener, das ist korrekt. Bei `ERROR` (Cookie behalten) nicht leeren. |
| Seerr-Detail/Logo/Cast | unverändert (F-07/F-08 separat) |
| Suche `_searchResult` | Bei neuer Suche oder Fehler ersetzen statt behalten (F-12, offene Hypothese H6) |
| Plex-Verfügbarkeit der Seerr-Seite | kein eigener Cache; bei jedem `load()` aus dem Loader neu bestimmen |

---

## 19. Akzeptanzkriterien

| Nr. | Kriterium | Paket |
| --- | --- | --- |
| AK1 | Seite 2 scheitert oder die Mediathek ist größer als `maxPages` → Mediathek zeigt Fehler mit Wiederholen, nie eine Teilliste als vollständig | S1+B1 |
| AK2 | Kaltstart ohne Mediathekenliste → Katalog `UNAVAILABLE`, nicht leer-`OK` | S2 |
| AK3 | Timeout, 5xx oder unlesbare Antwort bei `/auth/me` → Cookie bleibt, nächster Seerr-Aufruf funktioniert ohne manuelles Verbinden; nur 401 trennt; 403 trennt nie | R1 |
| AK4 | Suche ohne Seerr-Sitzung zeigt „Requests nicht verbunden“, nicht „keine Treffer“ | R2 |
| AK5 | Discover bei Katalogfehler: Requests-Karten sichtbar, keine zeigt „anfragbar“ oder „in Plex“, Hinweis mit Aktualisieren, Serienkarten öffnen keinen Anfragedialog | S3 |
| AK6 | Seerr-Filmseite bei Katalogfehler (jeder Einstieg, auch nach Prozess-Neustart): Inhalt sichtbar, **keine** Aktion „Film anfragen“, Statuszeile „Plex-Verfügbarkeit unbekannt“ | S6 |
| AK7 | Der Coordinator lehnt jede Anfrage ab, deren Plex-Verfügbarkeit nicht `NOT_IN_PLEX` ist | S6 |
| AK8 | TITLE_YEAR-Abruf scheitert → Seerr-Seite ohne Anfrage-Aktion; abweichende TMDB-ID → Seerr-Seite mit Aktion gemäß Seerr-Status | S6 |
| AK9 | Meine Anfragen bei Katalogfehler: vollständige Liste, keine Plex-Weiterleitung, keine Anfrage-Aktion | S4, C-2 |
| AK10 | Darstellerseite bei Katalogfehler: Biografie sichtbar, keine Plex-Reihe, Hinweis; bei Katalog `OK` nur TMDB- oder eindeutige Titel/Jahr-Treffer | S5 |
| AK11 | Ähnliche Titel: nur bestätigte Treffer aus angehefteten Mediatheken; 4K-Mediathek erscheint nie | S5 |
| AK12 | Suche: Seerr-Treffer, der in Plex liegt, aber nicht unter den 12 Hub-Treffern ist → nicht anfragbar; Katalog `UNAVAILABLE` → keine Anfragbarkeit, Hinweis | R3 |
| AK13 | `findMatch` existiert nicht mehr oder hat keine bestätigende Nutzung | S5 |
| AK14 | Abgelehnte/fehlgeschlagene Anfragen erscheinen nicht als „Angefragt“; mehr als 15 Anfragen sind vollständig sichtbar | C-1, C-2 |

---

## 20. Regressionstestmatrix

Zwei Achsen: Plex-Katalog (`OK` / `UNAVAILABLE` / leer-`OK`) × Seerr (`OK` / `NOT_CONNECTED` / `UNAVAILABLE`). JVM-Tests, keine Gerätetests nötig, außer wo vermerkt.

| Fläche | Katalog OK, Seerr OK | Katalog UNAVAILABLE, Seerr OK | Katalog OK, Seerr NOT_CONNECTED | Katalog OK, Seerr UNAVAILABLE | Zusatz |
| --- | --- | --- | --- | --- | --- |
| **Policy (R0)** | TMDB → `IN_PLEX`; kein Kandidat → `NOT_IN_PLEX`; zwei Kandidaten → `UNKNOWN` | immer `UNKNOWN` | — | — | leer-`OK` → `NOT_IN_PLEX` (T10) |
| **Discover (S3)** | wie heute (T10) | AK5 (T9, QA T-1) | Reihen mit „nicht verbunden“ | `requestsError` | Wiedereintritt + Aktualisieren |
| **Seerr-Seite (S6)** | Aktion nur bei `NOT_IN_PLEX` | AK6 | Seite „nicht erreichbar“ wie heute | wie heute | AK8; Einstieg ohne Seed |
| **Coordinator (S6)** | Annahme bei `NOT_IN_PLEX` | Ablehnung (AK7) | — | — | Serien analog |
| **Home/Meine Anfragen (S4)** | Weiterleitung nur bestätigt | AK9, T11, T12 | Liste leer mit Hinweis | Fehlerzustand | Cache-Schlüssel mit Status |
| **Darsteller (S5)** | nur `plexMatch` (QA T-10) | AK10 (T13) | Biografie fehlt (wie heute) | wie heute | Duplikat ohne TMDB |
| **Ähnliche (S5)** | AK11 | T14 | Plex-Ähnliche | Plex-Ähnliche | Treffer aus nicht angehefteter Mediathek verworfen |
| **Suche (R2/R3)** | AK12 | AK12 | AK4 (QA T-4) | `UNAVAILABLE` (QA T-11) | Plex-Suche scheitert → E-S-5 (QA T-12) |
| **Mediathek (S1+B1)** | T1 | AK1 (T2–T7, QA T-5) | — | — | Wiederholen nach Erholung |
| **Seerr-Sitzung (R1)** | — | — | — | — | AK3: Timeout, 500, Nicht-JSON, 401, 403 auf Liste, 403 auf POST (QA T-3) |
| **Anfragen-Liste (C)** | AK14 (QA T-6) | — | — | — | — |

**Gerät (Fire TV, nur lesend, QA):**
- Standby → Wecken → Suche mit Requests-Treffern (R1).
- Discover mit getrenntem PMS (S3/S6 sichtbar).

Keine Anfrage absenden.

---

## 21. Risiken und offene Fragen

### Risiken

| Risiko | Bewertung / Gegenmaßnahme |
| --- | --- |
| **Mehr „unbekannt“ als bisher „anfragbar“.** Bei instabilem PMS verlieren Nutzer die Anfragemöglichkeit. | gewollt (H4). Aktualisieren sichtbar, Hinweis eindeutig formulieren |
| **Suche mit vollständigem Katalog (R3):** Der erste Suchaufruf nach Cache-Ablauf lädt alle angehefteten Mediatheken | Den Loader parallel zur Hub-Suche starten; die Requests-Anfragbarkeit kommt mit dem Katalog. Bis dahin die Treffer als „wird geprüft“ zeigen statt zu blockieren. |
| **S3 ohne S6 ausgeliefert** | H4-Lücke über `ROUTE`. Gemeinsam ausliefern oder `ROUTE` bei `UNKNOWN` vorläufig sperren. |
| **Zweite Schutzschicht Seerr-Status entfällt nicht** | gut; die Policy ergänzt sie nur. Kein Test darf sich allein auf den Seerr-Status verlassen. |
| **H5-Filter verwirft Treffer ohne `librarySectionId`** | sicher, aber weniger Treffer. In S5 prüfen, ob `/hubs/search` die Sektion liefert. |
| **R1: Status `ERROR` mit gehaltenem Cookie** | Einstellungen müssen das als „vorübergehend nicht erreichbar“ zeigen, nicht als „getrennt“. Kleine Textänderung, keine neue Logik. |

### Offene Fragen

| Nr. | Frage | Wer | Blockiert |
| --- | --- | --- | --- |
| H1 | **geklärt** (Abschnitt 14) | — | — |
| H2 | Liefert Seerr einem normalen Benutzer 403 auf Nebenendpunkten? | QA, lesend | nur Gewichtung von R1 |
| H3 | Filme in mehreren angehefteten Mediatheken ohne TMDB-GUID? | QA am PMS | Häufigkeit von `UNKNOWN` |
| H4 | **entschieden:** app-weit, auch Suche | — | — |
| H5 | **entschieden:** nur angeheftete Mediatheken | — | — |
| H6 | Bleibt in der Suche nach einem Fehler das alte Ergebnis stehen (F-12)? | QA am Gerät | — |
| H7 | **neu:** Wortlaut für „Plex-Verfügbarkeit unbekannt“ auf Karte, Seerr-Seite und in der Suche | PO / UX | S3, S6, R3 (nur Text) |
| H8 | **neu:** Soll Discover beim Wiedereintritt nach Katalogfehler einmal still neu laden? | PO | nein (optional in S3) |
| H9 | **neu:** Haben `/hubs/search`-Treffer immer `librarySectionId`? | Android Lead in S5 | nein |
