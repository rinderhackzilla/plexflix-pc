# 08 – Navigation State Hardening: Discover & Top-Level-Navigation

Basis: `Joe/Lead-Dev` mit `312b9e0` (M5 K3). Stack: Navigation Compose 2.8.8, Compose 1.7.8, Hilt.

## 1. Ausgangsproblem

- K3 (`312b9e0`): Discover → Home → Discover landete wieder oben. Ursache war `navigateHome`, das Discover ohne
  `saveState` vom Back Stack nahm; das `restoreState` des Sidebar-Wegs fand dadurch nichts. K3 speichert seitdem den
  Discover-Eintrag beim Weg nach Home (`AppNavigationPolicy.keepsStateWhenGoingHome`).
- Offene Punkte danach: Die Route `"discover"` stand doppelt (App-`Routes` und Domain-Policy). Ob die Wiederherstellung
  auf den richtigen Eintrag begrenzt ist, war nicht dokumentiert. Die übrigen Hauptseiten verhalten sich beim Wechsel
  uneinheitlich.

## 2. Mechanik (Navigation 2.8.8, im Bytecode von `NavController` geprüft)

- `popUpTo(start) { saveState = true }` bzw. `popBackStack(route, inclusive, saveState = true)` speichern **alle**
  gepoppten Einträge als **einen** Zustand. Jede gepoppte Destination-ID verweist auf diesen Zustand (`backStackMap`).
- `restoreState = true` beim `navigate` stellt den Zustand der Ziel-Destination wieder her, inklusive der Einträge, die
  darüber lagen. Der wiederhergestellte Eintrag behält seine ID, damit seinen `ViewModelStore` und seinen
  `rememberSaveable`-Zustand (z. B. `rememberLazyListState`). Ein Restore verbraucht den Zustand.
- Ohne `saveState` wird der Eintrag zerstört: ViewModel `onCleared`, Scroll weg, beim nächsten Betreten ist alles neu.
- Beim Benutzerwechsel baut `key(activeUser, userContextEpoch)` die ganze Shell samt `NavController` neu auf.
  Gespeicherte Zustände (auch Discover) verfallen dabei; es gibt kein Durchsickern zwischen Profilen.

## 3. Bestandsaufnahme der Navigationswege

Legende Fokus: *Nonce* = `pendingContentFocusNonce++` → `focusMainContent`; für Discover und Suche ist
`activeContentFocusRequester` `null`, dort entscheidet der Screen selbst (Discover: `DiscoverFocusPolicy`, K3
`745277b`). *BACK-Restore* = `NavigationFocusStore.markBackReturn()` + screen-eigene Fokuswiederherstellung.

| # | Weg | Mechanik | Instanz wiederhergestellt | ViewModel erhalten | Scroll erhalten | Lokaler UI-Zustand | Neuer Screen | Fokus | Bewertung |
|---|---|---|---|---|---|---|---|---|---|
| 1 | Home → Discover (Sidebar), erstes Betreten | `navigateTopLevel`: `popUpTo(start){saveState}`, `restoreState`, `launchSingleTop` | nein (nichts gespeichert) | neu, `init` lädt Feed | oben | neu | ja | Nonce → Discover-Policy (Hero bei Index 0) | beabsichtigt |
| 2 | Discover → Home → Discover | Home: `navigateHome` mit `saveState=true` (K3); zurück: `navigateTopLevel` | ja, gleicher Eintrag | ja, kein Reload | ja (inkl. Reihen-`LazyListState`) | `rememberSaveable` ja, `remember` neu | Komposition neu, Zustand restauriert | Nonce → Liste, wenn Index > 0 (K3) | beabsichtigt (K3) |
| 3 | Discover → Suche → Discover | beide Wechsel `navigateTopLevel` (speichert die verlassene Seite) | ja | ja | ja | wie 2 | wie 2 | Nonce → Discover-Policy | beabsichtigt (vor K3 schon so) |
| 4 | Discover → Detail → BACK | `navigate(movie/series/seerr)` legt auf; BACK `popBackWithRestore` | Eintrag bleibt im Stack | ja | ja | `rememberSaveable` ja | Komposition neu | BACK-Restore (`pendingDiscoverRestore`) | beabsichtigt |
| 5 | Discover → Dialog → BACK | keine Navigation; Dialog ist Screen-Zustand, BACK = `DISMISS_SECONDARY_STATE` | – (bleibt komponiert) | ja | ja | ja | nein | `pendingDialogRestore` | beabsichtigt |
| 6a | Discover → Sidebar → Suche → Discover | wie 3 | ja | ja | ja | wie 2 | wie 2 | wie 3 | beabsichtigt |
| 6b | Discover → Sidebar → Mediathek → Discover | Mediathek: `navigateToLibrarySection` mit `saveState=false` | **nein** | **nein**, Feed lädt neu | **nein**, oben | neu | ja | wie 1 | **unklar**: uneinheitlich zu 6a, siehe 6 |
| 6c | Discover → Sidebar → Einstellungen → Discover | Einstellungen sind ein Sidebar-Modus, keine Route (`Routes.SETTINGS` wird nie angesteuert) | Discover bleibt darunter komponiert | ja | ja | ja | nein | Sidebar schließen → Inhalt | beabsichtigt |
| 7 | Suche → Home → Suche | `navigateHome` mit `saveState=false` | in der Regel nein | nein | nein | neu | ja | Nonce → Suche | beabsichtigt (heutiges Verhalten). Ausnahme siehe 6 |
| 8 | Mediathek → Home → Mediathek | `navigateHome` ohne Save; Wiedereintritt `navigateToLibrarySection` (`restoreState=false`, D1) | nein | nein | nein | neu; Unterziel (Browse/Sammlungen) über `LibraryDestinationMemory` | ja | Nonce → `libraryFocusRequester` | beabsichtigt (D1) |
| 9 | Einstellungen → Home → Einstellungen | keine Route; `openSidebar()` setzt Einstellungsmodus und Kategorie zurück | – | – | – | Startansicht der Einstellungen | Sidebar-Inhalt neu | Sidebar | beabsichtigt |

Begrenzung der K3-Wiederherstellung: Unterhalb von Home liegt bei Top-Level-Seiten immer genau ein Eintrag, weil jeder
Top-Level-Wechsel zuerst bis Home poppt. Gespeichert wird also nur `[Discover]` unter der Discover-ID. Wiederherstellen
kann ihn nur ein `navigate` auf Discover mit `restoreState`. Detailseiten über Discover sind beim Weg nach Home nicht
oben auf dem Stapel: Die Entscheidung fällt anhand der **aktuellen** Route, und die ist dann die Detailseite (kein Save).
Wiederholtes Pendeln Discover ↔ Home speichert und verbraucht jedes Mal genau einen Zustand.

## 4. Architekturprüfung

| Thema | Befund | Entscheidung |
|---|---|---|
| `navigate`/`popUpTo`/`saveState`/`restoreState` | Drei Helfer mit bewusst unterschiedlicher Semantik: `navigateHome` (Save nur für Discover), `navigateTopLevel` (Save + Restore), `navigateToLibrarySection` (frisch, D1). In sich konsistent und alle an einer Stelle. | unverändert |
| Gleicher Weg, unterschiedlich gebaut | Mediathekswahl: Sidebar-Untermenü und PlexConnect über `navigateToLibrarySection`; Ziel innerhalb der Mediathek per `launchSingleTop` bzw. `popUpTo(LIBRARY_SECTION){inclusive}`. Beides ersetzt nur innerhalb der Mediathek. Ein Stapeln auf Discover ist nicht möglich, weil `activeLibraryId` nur auf `LIBRARY_SECTION` gesetzt ist. | unverändert |
| String-Routen mehrfach | `"discover"` in Domain und App; `"movie/…"`, `"series/…"`, `"player/…"` (4×), `"library/…/…"` (4×) als Literale neben vorhandenen Buildern; Top-Level-Liste für die Top-Bar inline in der UI. | **behoben**: `TopLevelRoutes` (Domain) als einzige Quelle; App-`Routes` verweist darauf; alle Literale über Builder (`Routes.movieRoute`, `Routes.seriesRoute`, `Routes.player`, `TopLevelRoutes.librarySection`). Gleiche Strings, kein Verhaltenswechsel. |
| Entscheidungen in UI statt Policy | `showTopBar`/`isTopLevelRoute` als Inline-Set in `MainActivity` | **behoben**: `TopLevelRoutes.isTopLevel`. `opensSidebarOnBack` (Discover, Mediathek) bleibt in `MainActivity`: einzelne Zeile, kein Duplikat. |
| Scroll-Verlust trotz gewünschter Erhaltung | Nur 6b (Discover über Mediathek). Ob Discover dort erhalten bleiben soll, ist eine Produktentscheidung. | dokumentiert, nicht geändert |
| Unnötige Rebuilds/Reloads | Discover lädt nur in `init` bzw. per Aktualisieren; kein `LaunchedEffect`-Reload beim Wiedereintritt. Die Suche nutzt ebenfalls `DiscoverViewModel` und lädt bei **jedem frischen** Betreten den kompletten Discover-Feed mit (`init`), obwohl die Suche ihn nicht anzeigt. | als technische Schuld dokumentiert (Suche, außerhalb des Auftrags) |
| ViewModel-Lebenszyklus | An den Back-Stack-Eintrag gebunden (`hiltViewModel()`); bleibt über Save/Restore erhalten und endet beim Pop ohne Save. | unverändert |
| Doppelte Navigation / schnelle Eingaben | Top-Level: `launchSingleTop`, zweimal Discover speichert und stellt denselben Zustand wieder her (idempotent). Detail: `openMovie`/`openSeries` ohne `launchSingleTop`; ein doppeltes OK in sehr kurzem Abstand kann zwei Detail-Einträge stapeln (nicht reproduziert, nur aus dem Code abgeleitet). | dokumentiert; Detailseiten laut Auftrag unverändert |

Empfehlung: keine neue Navigationsschicht. Die vorhandenen drei Helfer plus `AppNavigationPolicy` reichen. Der
wirksame Hebel war die gemeinsame Routenquelle; sie entfernt die Drift-Gefahr zwischen Policy und NavHost.

## 5. Geänderte Komponenten und neue Policies

- **Neu** `domain/.../model/TopLevelRoutes.kt`: Routen der Top-Level-Seiten, `ALL`, `isTopLevel(route)`,
  `librarySection(sectionId, destination)`.
- `AppNavigationPolicy.keepsStateWhenGoingHome` nutzt `TopLevelRoutes.DISCOVER` statt eines Literals.
- `MainActivity`:
  - `Routes.HOME/LIBRARY/LIBRARY_SECTION/DISCOVER/SEARCH/SETTINGS` verweisen auf `TopLevelRoutes`.
  - Neu ist `Routes.movieRoute`.
  - Alle Routen-Literale sind durch Builder ersetzt.
  - `showTopBar` verwendet `TopLevelRoutes.isTopLevel`.
- Zur Wiederherstellung selbst (Commit 2) war **keine** Codeänderung nötig: Die K3-Logik ist korrekt begrenzt
  (Abschnitt 3). Ein Commit „nur für die Wiederherstellung“ entfällt deshalb.

## 6. Tests

- `TopLevelRoutesTest` (neu, 4 Tests):
  - Die Top-Level-Menge entspricht genau den Sidebar-Seiten; Kind-Routen sind nicht Top-Level.
  - `librarySection` erzeugt das Muster und liefert das Unterziel per Round-Trip zurück.
  - Die K3-Entscheidung hängt nur an der gemeinsamen Discover-Konstante; Detailrouten speichern nicht.
  - Die BACK-Ketten pro Route sind unverändert: Home, Discover und Mediathek öffnen die Sidebar; Suche und
    Einstellungen gehen nach Home; ein Dialog wird zuerst geschlossen; Detail und Player gehen zurück.
- Bestehende Regressionen laufen weiter: `AppNavigationPolicyTest` (BACK-Priorität, Discover-BACK, K3),
  `DiscoverFocusHardeningTest` (`745277b`, Fokus nach Scroll-Index) und die Player-/Navigations-Tests der Module.

**Grenze:** Das tatsächliche Save/Restore des `NavController` ist im Projekt nicht automatisiert testbar.
- `app` hat kein Unit-Test-Setup.
- `TestNavHostController` bräuchte `navigation-testing` plus Robolectric oder einen Instrumentation-Test, also neue
  Abhängigkeiten ohne zwingenden Bedarf.

Die Tests oben prüfen nur Policies und Routen. Sie behaupten nicht, dass eine Wiederherstellung stattfindet. Das
Restore-Verhalten ist aus dem `NavController`-Bytecode abgeleitet (Abschnitt 2) und wird auf dem Fire TV geprüft
(Abschnitt 8).

## 7. Bewusst nicht geändert / technische Schuld

1. **6b Discover über Mediathek:** Discover geht verloren, weil `navigateToLibrarySection` ohne Save poppt (D1).
   Wenn Discover hier erhalten bleiben soll, braucht es eine Produktfreigabe. Technisch ginge das über
   `saveState = keepsStateWhenGoingHome(current)` im `popUpTo` von `navigateToLibrarySection`.
2. **Suche uneinheitlich:**
   - Über Home (7) startet sie frisch.
   - Über einen Sidebar-Wechsel zu Discover speichert `navigateTopLevel` sie. Ein späteres Suche-Betreten über die
     Sidebar stellt sie dann wieder her, auch nach einem Umweg über Home.
   - Eine Vereinheitlichung ist eine Produktentscheidung.
3. **Suche lädt den Discover-Feed mit** (geteiltes `DiscoverViewModel`, `init { refreshDiscovery() }`): unnötige
   Requests pro frischem Suche-Betreten.
4. **Verwaister Mediathek-Zustand:** `navigateTopLevel` speichert eine verlassene Mediathek; `navigateToLibrarySection`
   stellt sie nie wieder her (D1). Der gespeicherte Zustand bleibt liegen, bis er überschrieben wird oder die Shell
   neu aufgebaut wird. Folge: geringer Speicherbedarf, kein sichtbares Fehlverhalten.
5. `Routes.LIBRARY` (`"library"`) und `Routes.SETTINGS` werden nirgends angesteuert. Es sind Altlasten im Graphen;
   sie bleiben im Top-Level-Set, damit sich nichts ändert.
6. Detail-Doppelnavigation bei sehr schnellem Doppel-OK (siehe Abschnitt 4), nicht reproduziert.

## 8. Erforderliche Fire-TV-Prüfung (gebündelt, einmalig)

1. `adb install -r` des Debug-Builds (App-Daten bleiben).
2. Discover öffnen, nach unten scrollen.
3. Sidebar → Home.
4. Sidebar → Entdecken.
5. Erwartung: gleiche Scrollposition, Fokus sichtbar in der Liste, kein Lade-Spinner.
6. Discover → Suche → Discover einmal: Position erhalten.
7. App neu starten (Force-Stop, Start): Discover beginnt beim ersten Betreten oben.

### Ergebnis (Fire TV, 192.168.250.104, Debug-Build `7df485b`, Profil Rinderhack, 2026-12-06)

| Schritt | Ergebnis |
|---|---|
| Install `-r` | erfolgreich, App-Daten erhalten (Profilauswahl unverändert vorhanden) |
| Erstes Betreten Discover | oben, Fokus auf Hero „Details“ ✔ |
| Scroll → Home → Sidebar „Entdecken“ | Scrollposition exakt erhalten (Reihe „Beliebte Filme“), kein Ladezustand ✔ |
| Fokus nach der Wiederherstellung | **kein sichtbarer Fokusrahmen**; ein DOWN veränderte nichts Sichtbares ✘ (siehe unten) |
| Discover → Suche → Discover | Der direkte Sidebar-Weg aus der Suche war nicht erreichbar: LEFT im Suchfeld öffnet die Sidebar nicht. Geprüft wurde stattdessen Discover → Suche → (BACK) Home → Discover: Position erhalten ✔ |
| App-Neustart | Discover beginnt oben, Hero-Fokus ✔ |

**Befund 1 – kein sichtbarer Fokus nach dem Restore (offen):**
- Die K3-Startfokus-Logik (`745277b`) fordert bei `firstVisibleItemIndex > 0` den Fokus über `discoverListFocus` am
  `LazyColumn` an.
- Auf dem Gerät ist danach kein Element sichtbar fokussiert, und DOWN bewegt nichts Sichtbares.
- Die Ursache ist **nicht bestätigt**. Möglich ist, dass der Fokus auf einem Kind landet, das nicht im sichtbaren
  Bereich liegt, oder dass `requestFocus` auf dem Container ins Leere geht.
- Vor `312b9e0` war dieser Pfad nie aktiv, weil Discover beim Wiedereintritt immer oben stand.
- Die Änderungen dieses Pakets (nur Routenquellen) berühren die Fokuslogik nicht.
- Empfehlung: eigenes Folgepaket. Den Fokus gezielt auf ein sichtbares Element setzen, z. B. die erste vollständig
  sichtbare Karte über `layoutInfo.visibleItemsInfo` und einen Reihen-Fokus-Requester, und das danach einmal auf dem
  Gerät abnehmen.

**Nachtrag V1–V3 (Befund 1 behoben, Fire TV bestätigt):**
- **R2:** In Compose UI 1.7.8 gibt `FocusRequester.requestFocus()` `void` zurück (im Bytecode geprüft).
  `requestFocusSafely` meldete deshalb jeden Aufruf ohne Exception als Erfolg, auch wenn nichts fokussiert wurde.
  Der Container-Request am `LazyColumn` setzte so `initialDiscoverFocusApplied`, und die Fallbacks liefen nie.
- **R1:** Beim Sidebar-Wechsel lief parallel zum Screen-Request die Fokusführung der Shell (`moveFocus(Down)` bzw.
  `clearFocus(force = true)` plus Container-Fokus).
- **R3:** Nach einem wirkungslosen Versuch fand kein weiterer Versuch statt.

Die Lösung:
- **V1:** `AppNavigationPolicy.screenOwnsEntryFocus`. Für Discover und Suche setzt die Shell keinen Eintrittsfokus mehr.
- **V2:** `requestFocusSafely` bestätigt den Erfolg über `captureFocus()`/`freeFocus()`.
- **V3:** Discover wartet begrenzt (1 s) auf das Layout der wiederhergestellten Liste und fokussiert dann eine echte,
  sichtbare Karte (`DiscoverFocusPolicy.reentryFocusTarget`). Erst wenn das nicht gelingt, springt die Liste nach oben
  zum Hero.

Fire TV: Position erhalten, Fokus sichtbar auf der ersten vollständig sichtbaren Karte, DOWN wechselt in die nächste
Reihe. Die Rückkehr aus Detailseite und Dialog funktioniert, und die Suche fokussiert ihr Eingabefeld.

**Befund 2 – Suche → Sidebar per LEFT:** Aus dem Suchfeld öffnet LEFT die Sidebar nicht; BACK führt nach Home.
Das ist bestehendes Verhalten der Suche, hier nicht geändert und als Produktfrage notiert.
