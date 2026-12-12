# M5-Sammelabnahme (`019ca4a` bis `2cfd604`)

**Stand:** 2026-12-05 · **Rolle:** QA · **Gerät:** Fire TV `AFTKRT` · **Modus:** read-only, keine Codeänderung, kein Commit

**Gesamtergebnis: Die Prüfungen sind abgeschlossen, soweit sie sich mit den vorhandenen Daten herstellen ließen. Eine M5-Freigabe wird derzeit nicht empfohlen** (F1, F2, F5). Der Regressionstest des Requests-Dialogs (`0fcb066`) ist bestanden.

Der Lauf war einmal unterbrochen, weil auf dem Fire TV YouTube lief. Nach der Freigabe des Geräts wurden die offenen Punkte auf demselben Build nachgeholt.

## 0. Build und Rahmen

| Punkt | Wert |
|---|---|
| Vorher installiert | `40b8d9d` (APK-SHA-256 `c2792082…81f`) |
| Getestet | `2cfd604` (APK-SHA-256 `7b4ae9bc…1b3`) |
| Herkunft | `git archive 2cfd604` in einem temporären Verzeichnis, release-nah, debug-signiert |
| Installation | `adb install -r`, `firstInstallTime` 2026-11-27 unverändert, danach `compile -m speed` |
| Profil | Rinderhack, ohne PIN |
| Unit-Tests (eigener Lauf) | 312 (`test`) und 270 (`testDebugUnitTest`), 0 Fehler. Release-Variante: dieselben 270 |
| Sicherheit | Kein OK auf „Abspielen“, „Fortsetzen“, „Film anfragen“ oder „Ja“; „Ja“ war nie fokussiert. OK auf „Anfragen (1)“ öffnete nur die Bestätigungsstufe. Keine Wiedergabe, keine Anfrage, keine Datenänderung, „Weiterschauen“ unverändert. Kein Eintrag der App im Crash-Log |

## 1. Vorhandene Nachweise

„Lead“ bedeutet: Prüfung durch die implementierende Rolle, nicht unabhängig.

| Bereich | Nachweis | Einordnung |
|---|---|---|
| M5 AP0/AP1 | `16-m5-ap0-ap1.md` | nur automatisiert/Code (kein Geräteabschnitt gefunden) |
| Paket B, AP4, SE1, SE2a, SE2d, SE2e | `17`–`20`, `23`, `24` | physisch (Lead), mit den dort genannten Lücken |
| SE2b, SE2c | `21`, `22` | nur automatisiert |
| `019ca4a`, `38a8696` | Projektgespräch | physisch (Lead). Dabei fehlgeschlagen: Rückkehrfokus. Ein Lauf löste versehentlich eine kurze Wiedergabe aus |
| `b35ae7e`, `0868496` | Projektgespräch, QA-Abnahme | physisch, **nicht bestanden** |
| `0fcb066` Dialogfokus | Projektgespräch | physisch (Lead), Suche, 2 Serien. Offen: Discover, Specials, angefragte Staffeln |
| P1 `a1b089c` | – | nur automatisiert |
| P2 `e844792` Quellenfehler | – | nur automatisiert |
| P3 `9f49e13` Badges | – | nur automatisiert; Geräteprüfung der Lesbarkeit stand aus |
| P4 `148d58a` | Projektgespräch | physisch (Lead). Vorbehalte: Statuswort S nur per Test, 300-ms-Übergang nicht messbar |
| P5 `1c32ce1` | Projektgespräch | physisch (Lead). Vorbehalt: The Gallerist doppelt |
| P6 `e874d17` | Projektgespräch | physisch (Lead). Offen: Home-Empfehlungen, Darsteller-Credits |
| Korrektur A `40b8d9d` | QA-Abnahme | physisch, **nicht bestanden** (Zuordnung in Discover) |
| `2cfd604` | Unit-Tests | bis zu diesem Lauf nicht am Gerät geprüft |

Für P1 bis P6, `0fcb066` und `2cfd604` gibt es keine Berichtsdatei in `docs/testing/`.

## 2. und 3. Prüfungen auf `2cfd604`

Bildnummern verweisen auf `25-m5-sammelabnahme/`.

### Discover und Plex-Matching

| Prüfung | Ergebnis | Beleg |
|---|---|---|
| Geklaute Weihnachten, Die Odyssee, Spider-Man, Whalefall verschwinden aus den Requests-Reihen | **bestanden** | 02, 03 |
| Stolz und Vorurteil (Serie) verschwindet aus „Trending Serien“ | **bestanden**; belegt, dass „Serien“ hinter „Anime“ jetzt indiziert wird | 02 |
| The NeverEnding Story verschwindet aus „Beliebte Filme“ | **bestanden** | 02 |
| The Gallerist 2026 (Plex) und 2021 (Requests) getrennt | **bestanden** | 10 |
| The Gallerist nicht mehr doppelt auf der Such-Startseite | **bestanden** | 08 |
| Stolz und Vorurteil 2005 (Film) und 2026 (Serie) getrennt | **bestanden** | 11, 12, 13 |
| Angeheftete Mediatheken berücksichtigt | **bestanden** für Filme und Serien | 02 |
| Ausgeblendete 4K-Mediathek ausgeschlossen | **nicht geprüft** am Gerät: kein Titel bekannt, der nur dort liegt. Durch Code und Unit-Test abgedeckt | – |
| „Meine Anfragen“: in Plex vorhandener Film führt zu Plex | **fehlgeschlagen** (F1) | 05, 06, 07 |

Die Trending-Reihen sind jetzt kurz (4 Filme, 3 Serien). Die ersten drei nicht zugeordneten Titel je Typ stehen im Hero; dort erscheinen Clayface, Avengers: Doomsday und Dune: Part Three. Nicht geklärt: „My Crazy Feminist Girlfriend“, früher in „Trending Filme“, ist nicht mehr zu sehen (geänderte Trendliste oder Zuordnung, nicht geprüft).

### Requests-Badges

| Status | Ergebnis | Wo gesehen |
|---|---|---|
| UNKNOWN, PENDING, PROCESSING, PARTIALLY_AVAILABLE, AVAILABLE | **bestanden** | 02, 04 |
| DELETED | **bestanden**, Designhinweis D2 | 08 |
| BLOCKLISTED | **nicht geprüft**, kein Titel gefunden | – |

- **Größen:** M auf den Postern in Discover und Suche. L auf den breiten Karten der Home-Reihe „Entdecken“ (nach Augenmaß und Kartenbreite). S wurde auf keiner besuchten Oberfläche angeboten.
- **Lesbarkeit:** Auf hellem (weißes Cover „ted“) und dunklem Artwork erkennbar.
- **Doppelanzeigen:** Je Cover genau ein Badge. Statuswort unter dem Poster und Badge sind so vorgesehen.

### Suche

| Prüfung | Ergebnis | Beleg |
|---|---|---|
| „Beliebt bei Requests“ und „Neu in Plex“ | **bestanden** | 08 |
| Plex- und Requests-Treffer, Fokuspanel, Artwork-Bühne | **bestanden** | 08, 11 |
| Quellenfehler: Darstellung von Statuszeile und Hinweiskarte | **bestanden** | 09 |
| Suche mit mehreren Wörtern liefert Requests-Treffer | **fehlgeschlagen** (F2) | 09 |
| Feld ↔ Ergebnisse, BACK von Ergebnissen ins Feld, Fokus nach Detailseite | **bestanden** | – |
| Vollständige BACK-Kette: Ergebnisse → Feld → Feld leeren (Startinhalte) → Home | **bestanden** | 20 |

### Navigation

| Prüfung | Ergebnis | Beleg |
|---|---|---|
| Requests-Film öffnet Requests-Seite (Suche) | **bestanden** | 14 |
| Plex-Film und Plex-Serie öffnen Plex-Seiten | **bestanden** | 12, 13 |
| BACK zu Suchergebnissen | **bestanden** | – |
| BACK zu Discover („Meine Anfragen“), Fokus und Scrollposition | **bestanden** | 05 |
| Requests-Serie öffnet den Saison-Dialog (Suche und Discover) | **bestanden** | 15, 18, 19 |
| Darsteller-Credits über eine Requests-Filmseite (Die Tribute von Panem → Ralph Fiennes): Biografie, „Meine Bibliothek“, „Weitere Filme & Serien“ | **bestanden** | 21 |
| Von dort „The Choral“ öffnen (Requests-Seite), BACK stellt den Fokus wieder her | **bestanden** | – |
| BACK-Kette Darsteller → Besetzung → „Film anfragen“ → Discover-Karte → Seitenleiste | **bestanden** | – |
| Darsteller-Credits über eine Plex-Filmseite (2001 → Keir Dullea) | **mit Vorbehalt:** nur „Meine Bibliothek“, keine Biografie und keine externen Credits | 22 |
| Discover erneut über die Seitenleiste betreten, nachdem heruntergescrollt war | **fehlgeschlagen** (F5) | 23 |

Zum Vorbehalt: Laut `ActorDetailUseCase` werden externe Credits nur mit vorhandener `tmdbPersonId` geladen. Dass diese auf dem Plex-Weg fehlt, ist wahrscheinlich, aber nicht belegt. Ob das so gewollt ist, ist hier nicht entschieden.

### Home

| Prüfung | Ergebnis | Beleg |
|---|---|---|
| Hero, Weiterschauen, Kürzlich hinzugefügt, Empfehlungsreihen, „Entdecken“ | **bestanden**, keine leere oder fehlerhafte Reihe | 01 |
| Ladeverhalten | Nach der Profilwahl erst „Wird geladen“, Home vollständig nach grob 7–8 s. Kein Vergleichswert vom Vorgänger-Build, daher keine Leistungsbewertung | – |

### Requests-Dialog

Geprüft auf `2cfd604` mit drei Serien: *Tracey Ullman Shorts* (3 Staffeln, Suche), *Dai-Shogun* (1 Staffel, Suche; früher unter `0868496` fehlgeschlagen) und *The Gift* (Discover, „Trending Serien“).

| Prüfung | Ergebnis | Beleg |
|---|---|---|
| Startfokus auf der ersten Staffelzeile, nichts vorausgewählt | **bestanden** | 15 |
| DOWN durch die Staffeln bis „Auswahl anfragen“; weiteres DOWN bleibt dort | **bestanden** (Ullman, Dai-Shogun) | 15, 18 |
| UP zurück zur letzten Staffel | **bestanden** | – |
| LEFT, RIGHT und UP über den Anfang hinaus bleiben im Dialog, keine Seitenleiste | **bestanden** (Ullman) | – |
| OK auf einer Staffel wählt nur diese, Button zeigt „Anfragen (1)“ | **bestanden** | 16, 19 |
| Bestätigung „Serie anfragen?“ mit Fokus auf „Abbrechen“ | **bestanden** (Ullman, The Gift) | 16 |
| BACK in der Bestätigung: Fokus auf „Anfragen (1)“, Auswahl bleibt | **bestanden** | – |
| „Abbrechen“ mit OK: gleiches Ergebnis wie BACK (pixelgleich) | **bestanden** (Ullman) | – |
| BACK schließt den Dialog, Fokus auf der Ausgangskarte | **bestanden** | 17 |
| Discover: Fokus und Scrollposition nach dem Schließen unverändert | **bestanden** | 19 |
| Specials, bereits angefragte oder verfügbare Staffeln, „Alle Staffeln“ | **nicht geprüft** | – |

Die früher beobachtete, unten abgeschnittene Karte nach dem Schließen trat bei *The Gift* (dritte Karte der Reihe) nicht auf.

## 4. Belege

Verzeichnis `docs/testing/25-m5-sammelabnahme/`, Bilder `01` bis `24`. `01` bis `04` und `08` sind Sammelbilder aus mehreren Screenshots. Nachweise ohne Bildangabe wurden nur während des Laufs gesichtet.

## 5. Fehler

### F1 – „Meine Anfragen“ führt bei Plex-Filmen nicht zu Plex (hoch)
1. Entdecken öffnen, bis „Meine Anfragen“ nach unten.
2. „2001: Odyssee im Weltraum“ (Status „Verfügbar“) mit OK öffnen.

- **Ist:** Requests-Seite „Verfügbar in Plex“ ohne Wiedergabeaktion (06). Die Suche zeigt denselben Film als Plex-Treffer (07).
- **Erwartet:** Plex-Detailseite.
- **Ursache (Code):** Die Karten dieser Reihe werden in `DiscoverScreens.kt` mit `availableInPlex = false` und ohne `plexMatch` gebaut. `SeerrDetailRouter` öffnet ohne Treffer die Requests-Seite.
- **Weitere Folge (nur Code):** Serien dieser Reihe dürften auch dann den Saison-Dialog öffnen, wenn sie in Plex liegen. Nicht am Gerät geprüft.
- **Offen:** Ob „Meine Anfragen“ in Plex vorhandene Titel überhaupt zeigen soll, ist hier nicht entschieden. Sie stehen dort weiterhin (u. a. Stolz und Vorurteil).

### F2 – Suche mit Leerzeichen verliert alle Requests-Treffer (hoch)
1. Suche öffnen, `Brand New Day` eingeben.

- **Ist:** „Requests derzeit nicht erreichbar.“, nur der Plex-Treffer (09). Unmittelbar danach liefert `Gallerist` Requests-Treffer (10).
- **Erwartet:** Requests-Treffer ohne Fehlermeldung.
- **Umfang:** Mit derselben Eingabe schon in der Abnahme von `40b8d9d` beobachtet. Andere Mehrwort-Eingaben wurden nicht geprüft.
- **Vermutung, nicht belegt:** `SeerrApi.kt:139` kodiert mit `URLEncoder`, das Leerzeichen als `+` schreibt; Seerr könnte das ablehnen. Die Zeile ist älter als `019ca4a`.

### F3 – Titel auf Detailseiten und Hero abgeschnitten (mittel)
- „2001: Odyssee im Weltraum“ öffnen: Titel endet als „2001: Odyssee …“ (06).
- Discover-Hero: „Dexter: Wiedererw…“, „Avengers: Doomsd…“ (03).

### F4 – Inhaltsangabe endet mitten im Satz (niedrig)
Suche `Vorurteil`, Film von 2005 öffnen: Die Beschreibung lautet nur „Im ländlichen England des frühen 19.“ (12). Vermutlich wird der Punkt nach „19“ als Satzende gelesen. Herkunft nicht geprüft.

### F5 – Discover ohne Fokus nach erneutem Eintritt (hoch)
1. Entdecken öffnen und nach unten scrollen.
2. Einen Titel öffnen und mit BACK zurückkehren.
3. BACK (Fokus in der Seitenleiste auf „Entdecken“), dann OK.

- **Ist:** Kein Element ist fokussiert, UP und DOWN bewirken nichts (23). Nur BACK öffnet wieder die Seitenleiste.
- **Erwartet:** Ein sichtbarer Fokus im Discover-Inhalt.
- **Gegenprobe:** Beim frischen Eintritt von Home aus lag der Fokus auf „Details“.
- **Umfang:** Auf `2cfd604` einmal reproduziert, in einem früheren Lauf einmal beobachtet. Ursache nicht untersucht.

### Weitere Beobachtungen (nicht als Fehler bewertet)
- Nachdem die App im Hintergrund war, erschien wieder die Profilwahl. Die 2001-Detailseite wurde wiederhergestellt, die Suche dahinter war leer.
- Danach zeigte „Ähnliche Filme“ auf derselben Seite eine völlig andere Liste (aktuelle Horrortitel statt u. a. „Zoe“, „Shrek“, „Lautlos im Weltraum“), siehe 24. Ursache nicht untersucht.
- „Ich sehe was, was du nicht siehst“ erschien in der Bibliothek (2023) und als Requests-Karte (2024). Möglicherweise zwei verschiedene Einträge; nicht geprüft.
- F3 trat auch bei „Die Tribute von Panem: Sunrise on …“ auf.

### Aus früheren Läufen, auf `2cfd604` nicht erneut geprüft
- Requests-Filmseite „Die Odyssee“ öffnete zweimal heruntergescrollt, Titel unsichtbar. Die Karte ist jetzt zugeordnet und nicht mehr auf diesem Weg erreichbar; „2001“ öffnete korrekt.

## 6. Bekannte Designabweichungen

| # | Abweichung | Hinweis |
|---|---|---|
| D1 | Requests-Poster zeigen „Jahr · Status“ statt Genre | So in P4 umgesetzt. Widerspricht der QA-Vorgabe aus der Discover-Abnahme, wonach der Status das Genre nie ersetzt. Entscheidung offen |
| D2 | „Entfernt“ und „Anfragbar“ haben dasselbe Badge-Symbol | So in `RequestsStatusPolicy`; Unterschied nur im Wort |
| D3 | Requests-Filmseiten ohne Titel-Logo, Text-Fallback ohne größere Laufweite | Anforderung aus der Discover-Abnahme (dort 8 von 8 Seiten ohne Logo). Hier nur stichprobenartig gesehen (06, 14) |
| D4 | Plex-Serie in „Neu in Plex“ zeigt im Panel „38 Min“, kein Genre und eine englische Folgenbeschreibung (Percy Jackson) | Beobachtung, Sollverhalten nicht geklärt |
| D5 | „OK · Details öffnen“ bleibt sichtbar, wenn der Fokus schon wieder im Suchfeld liegt | OK öffnet dort die Tastatur |

## 7. Empfehlung

**M5 noch nicht abnehmen.**

Bestanden sind der Bibliotheksindex `2cfd604` in den geprüften Fällen (Discover-Zuordnung und Gallerist-Doppelanzeige behoben), der Requests-Dialog einschließlich Regression `0fcb066`, die BACK-Ketten und die Home-Reihen.

Vor einer Freigabe:
1. **Klärung F1, F2 und F5.**
2. **Entscheidung, ob diese Lücken akzeptiert oder mit Testdaten nachgeholt werden:** BLOCKLISTED, Badge-Größe S, Ausschluss der 4K-Mediathek, Specials, bereits angefragte Staffeln, „Alle Staffeln“.

F3, F4 und D1 bis D5 sowie der Vorbehalt zu den Darsteller-Credits über Plex sind zur Einordnung offen.
