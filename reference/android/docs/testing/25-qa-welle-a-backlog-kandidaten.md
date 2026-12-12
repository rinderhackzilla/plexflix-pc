# 25 – Backlog-Kandidaten aus der QA-Prüfung parallel zu Welle A

**Stand:** 2026-12-06
**Quelle:** QA-Bericht zu OE-06, OE-20, OE-21 und OE-37. Geprüft wurde nur lesend auf dem Fire TV (Profil Rinderhack, installierter Build auf PLAY-007-Stand) und im Code von `Joe/Lead-Dev` @ `3a88103`. Die Ergebnisse stehen in `docs/design/07-open-ends-closure.md` §12.2 (System-Architect-Worktree).
**Status aller Punkte:** Kandidat, **nicht freigegeben, keine Umsetzung**. Die Punkte gehören zu keinem Schritt von Welle A und werden dort nicht eigenmächtig aufgenommen (Festlegung Joe, 2026-12-06). Die Übernahme in `FEATURE_BACKLOG.md` erfolgt mit D5.

Belege (Screenshots der QA): `C:\Users\example-user\AppData\Local\Temp\claude\bb1627561fe1d686\acd55860-67ad-497c-8e84-2fff43c4fd9c\scratchpad\w\`. Das Verzeichnis ist temporär; die Dateien sind bei Bedarf vor einer Bereinigung zu sichern.

Nicht in dieser Liste: **H6** (altes Suchergebnis bleibt nach einem Fehler stehen, F-12). Der Punkt ist **A9 (R3)** zugeordnet und wird dort mit Regressionstest behoben.

---

## K-1 – SEARCH-005, Kriterium 4: Neue Suchanfrage beginnt nicht oben

- **Bezug:** `SEARCH-005` (FEATURE_BACKLOG), Akzeptanzkriterium 4: „Eine neue Suchanfrage setzt den Scroll auf den Anfang; die BACK-Kette nach §12.4 bleibt unverändert.“
- **Befund QA:** Nach einer neuen Suchanfrage steht die Trefferliste nicht am Anfang. Mindestens dreimal reproduziert.
- **Reproduktion:**
  1. Suche öffnen und einen Begriff mit vielen Treffern eingeben.
  2. In der Trefferliste nach unten oder in einer Gruppe nach rechts navigieren.
  3. Ins Suchfeld zurück und einen neuen Begriff eingeben.
  4. Erwartet: Die Liste beginnt oben, die erste Gruppe steht am Anfang. Beobachtet: Die Liste beginnt nicht oben.
- **Belege:** `x01–x04.jpg`, `y01–y05.jpg`
- **Betroffene Bereiche:** `:features:discover`, Suchanzeige in `DiscoverScreens.kt` (Scrollzustand der Trefferliste und der Gruppen beim Wechsel der Anfrage), Such-ViewModel `updateQuery`.
- **Hinweis:** Gemeint ist eine neue **Such**anfrage, keine Seerr-Anfrage.
- **Abhängigkeiten:** `SEARCH-002`, `UX-003`, `DISC-003`. Die Kriterien 1, 2 und 5 von SEARCH-005 sind ohne die Mockups `m5-q1` bis `m5-q8` nicht prüfbar.

## K-2 – UX-003: Fokusverlust bei erneuter Auswahl des aktiven Sidebar-Ziels

- **Bezug:** `UX-003` (Scroll- und Fokusverhalten). Auf Discover, Home und beim Wiedereintritt über ein anderes Sidebar-Ziel ist das Kriterium bestanden.
- **Befund QA:** Wird in der Sidebar das Ziel erneut gewählt, auf dem man sich bereits befindet, hat danach kein Element den Fokus. Reproduzierbar.
- **Reproduktion:**
  1. Eine Hauptseite öffnen, z. B. Discover.
  2. Sidebar öffnen und dasselbe Ziel (Discover) erneut mit OK wählen.
  3. Erwartet: Die Sidebar schließt sich, der Fokus liegt auf einem definierten Element der Seite. Beobachtet: Es ist kein Element fokussiert.
- **Belege:** `u01–u02.jpg`, `z01–z05.jpg`
- **Betroffene Bereiche:** Sidebar `core/designsystem/.../components/VelvetOverlaySidebar.kt`, Navigationsauswahl in `app/.../MainActivity.kt`, Fokuswiederherstellung (`NavigationFocusStore`). Navigation und Fokuspolitik liegen beim Android Lead (Bericht 10 §12).

## K-3 – Suche: Startzeilen nach leerer Suche oder Suche ohne Treffer nicht erreichbar

- **Befund QA:** Nach einer Suche ohne Treffer oder nach dem Leeren des Suchfelds erreicht man die Startzeilen der Suche („Beliebt bei Requests“, „Neu in Plex“) nicht mehr. RECHTS und UNTEN bleiben ohne Wirkung, bis die Suche neu betreten wird.
- **Reproduktion:**
  1. Suche öffnen und die Startzeilen sichtbar lassen.
  2. Einen Begriff ohne Treffer eingeben, oder einen Begriff eingeben und das Feld wieder leeren.
  3. Vom Suchfeld aus RECHTS oder UNTEN drücken.
  4. Erwartet: Der Fokus wechselt in die Startzeilen. Beobachtet: Keine Reaktion.
- **Vermutete Ursache (nicht am Gerät bestätigt):** In `DiscoverScreens.kt` hängt `firstItemFocusRequester` nur an Abschnitt 0 (`firstResultFocus`, ca. Z. 943), und das Suchfeld verweist mit `right = firstResultFocus` (ca. Z. 752) darauf. Ist das Ziel nicht komponiert, etwa weil die erste Zeile horizontal gescrollt ist oder der Zustand gewechselt hat, läuft der Fokus ins Leere.
- **Betroffene Bereiche:** `:features:discover`, Suchanzeige und Startinhalte (`SearchStartContent.kt`), Fokusverkettung Suchfeld → Ergebnisse.

## K-4 – OE-37 F4: Synopsis bricht nach Ordinalzahlen ab

- **Befund QA:** Die gekürzte Synopsis endet fälschlich nach einer Ordinalzahl, weil diese als Satzende gilt.
- **Reproduktion:**
  - Plex-Filmseite „Stolz & Vorurteil“: Der Text endet nach „19.“.
  - Requests-Seite „Die Tribute von Panem – Sunrise on the Reaping“: Der Text endet nach „50.“.
- **Ursache (Code):** `domain/src/main/kotlin/com/plexcinema/domain/model/Synopsis.kt`, Z. 33–39, `endsSentence()`: Ein Punkt beendet den Satz, wenn das nächste Wort mit einem Großbuchstaben oder einer Ziffer beginnt. `ABBREVIATIONS` (Z. 9–11) kennt keine Ordinalzahlen. `SynopsisTest.kt` hat keinen Fall dafür.
- **Betroffene Bereiche:** `:domain` (`Synopsis`), damit alle Detailseiten mit gekürzter Synopsis (Plex und Requests).
- **Hinweis:** OE-37 F3 (Titelhöhe) wurde nicht reproduziert und bleibt offen; kein Kandidat.

---

## Voraussetzung vor B2

Die Mockups `m5-q1` bis `m5-q8` lagen der QA nicht vor. OE-20 und die SEARCH-005-Kriterien 1, 2 und 5 sind deshalb ungeprüft. Die Mockups müssen **vor B2** verfügbar sein. Bis dahin werden keine Annahmen über diese Designvorgaben getroffen.
