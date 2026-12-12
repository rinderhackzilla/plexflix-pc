# QA-Audit vor Produktivbetrieb – Plexflix

**Datum:** 2026-12-08 · **Stand:** Lead-Dev `13a261c` (auf dem Fire TV installiert, Debug-Build) · **Gerät:** Fire TV Stick 4K Max · **Profil:** Rinderhack · **Sprache:** Deutsch

## Urteil

Für den eigenen Haushalt fast fertig. Vor „production-ready“ sollten die Punkte 1–4 erledigt werden. Für eine Weitergabe an andere Haushalte ist die App nicht gebaut (feste Heimnetz-Adressen).

## Nachtrag: Behebung (Branch `Joe/qa-release-fixes`, Basis `13a261c`)

| # | Ergebnis | Commit | Am Gerät geprüft |
|---|---|---|---|
| 1 | Behoben. Ursache: Fokus wurde angefordert, bevor die Startseite nach oben gescrollt war. | `61be7cf` | ja |
| 2 | Übernommen, Konflikt gelöst. | `5e621c3` | Reihenwechsel stichprobenartig |
| 3 | Signierter Release `0.9.0` (versionCode 3). Schlüssel: `~/.plexflix/`. | `faa2c68` | **nein** – Installation erfordert Deinstallation |
| 4 | Player auf Debug-Build mit „#9“ geprüft: Start, Pause, +10, Untertitel-/Audio-/Qualitätsmenü, Wechsel 1080p ↔ Original (Position und Pause bleiben), Ausblenden, BACK. Offen: Intro/Abspann überspringen, nächste Folge, externe Untertitel, mehrere Tonspuren. | – | ja |
| 5, 6 | Behoben. Englische Biografien bleiben möglich, wenn es keine deutsche gibt. | `ba7d9c7` | ja |
| 8 | `http://` für private Adressen, localhost, `.local`; keine voreingestellte Seerr-Adresse mehr. | `12418a7` | bestehende Seerr-Verbindung ja, Plex-Anmeldebildschirm und Neueinrichtung nein |
| 10, 11 | Behoben; `lintDebug` und alle Unit-Tests grün. | `8d90671` | „Entwicklerdiagnose“ fehlt erst im Release – dort nicht geprüft |

Befund 7 (dunkles Titellogo): behoben in `1238428`, auf dem Gerät mit „Die Odyssee“ geprüft.

Release `0.9.0` aus `1238428` am 2026-12-08 frisch installiert (nicht debuggable, Kaltstart 1,8 s bis zum Willkommensbildschirm). Abnahme durch den Product Owner steht aus.

Neu im Player: Beschreibungstexte im Qualitätsmenü sind abgeschnitten (Kleinigkeit).

## Vor Freigabe beheben

| # | Befund | Beleg |
|---|---|---|
| 1 | **Fokus verschwindet.** Entdecken → Sidebar → Suche → BACK landet auf der Startseite ohne Fokus; DOWN reagiert nicht, OK löst trotzdem unsichtbar „Details“ aus. 2 von 2 reproduziert. Home → Suche → BACK ist in Ordnung. | Gerät |
| 2 | **Home-Reihenfokus-Fix fehlt** in Lead-Dev (`8412d74`, Branch `Joe/qa-home-reihenfokus`). Der Sprung auf die Nachbarkarte tritt dort weiter auf. Inzwischen Merge-Konflikt in `BrowseScreens.kt`. | Gerät, `git merge-tree` |
| 3 | **Kein Release-Build zum Ausliefern.** `assembleRelease` baut, ist aber unsigniert; kein `signingConfig`, Minify aus, Version `0.1.0-m3` (versionCode 2). Installiert ist ein Debug-Build. | `app/build.gradle.kts`, Build |
| 4 | **Player nicht abgenommen** auf diesem Stand (siehe „Nicht geprüft“). | – |

## Sollte vor Freigabe behoben werden

| # | Befund |
|---|---|
| 5 | **Schauspielerseite im alten Design:** schwarzer Hintergrund statt Environment, Button „Zurück“, Versalien „SCHAUSPIELER“, Geburtsdatum `1995-05-04`, englische Biografie, DOWN landet auf der zweiten Karte. |
| 6 | **Sammlungs-Detailseite** weicht ab: flach schwarz, kleinere Überschrift mit Breadcrumb, anders als die übrigen Mediathekseiten. |
| 7 | **Titellogo unlesbar:** „Die Odyssee“ ist im Home-Hero dunkelblau auf dunklem Grund. |
| 8 | **Feste Adressen:** HTTP für Seerr nur für `192.168.250.163` (`SeerrRepositoryImpl`, `network_security_config.xml`, Onboarding-Text). `192.168.250.69` steht fest im Plex-Verbindungsbildschirm. Ändert sich eine IP, bricht Seerr bzw. zeigt der Bildschirm Falsches. |
| 9 | **„Audioausgabe“** ist ein fester Text („… 2 × Echo Studio“), keine Erkennung (`MockAndSettingsRepositories.kt:460`). |
| 10 | **Entwicklerreste:** „Entwicklerdiagnose“ unter *Über*; ungenutzte Route `PLAYER_PREVIEW` mit M3-Platzhalter. |
| 11 | **Lint schlägt fehl** (`:app`, `:playback`, `:experiments:blurcmp`; 6 Fehler). 3 × `NewApi` in blurcmp sind durch `SDK_INT`-Prüfungen abgesichert (vermutlich Fehlalarm); dazu 2 × fehlendes Media3-Opt-in, 1 × `RestrictedApi` (`MainActivity.kt:746`). |

## Kleinigkeiten

- Requests-Serienseite: beim ersten Öffnen kein sichtbarer Fokus (1 von 2).
- Gleicher Film doppelt in Suche und Schauspielerseite (zwei Bibliotheksversionen, ohne Unterscheidungsmerkmal).
- Entdecken zeigt Titel in koreanischer/chinesischer Schrift.
- Einstellung „Intro und Abspann automatisch überspringen“: Erklärtext abgeschnitten.
- Bekannt aus dem Search-QA (nicht neu geprüft): K-1 bis K-4.

## Geplant, aber nicht gebaut

| Eintrag | Stand |
|---|---|
| `PLAY-002` Phase 2 (Passthrough, Dialog Boost, Lautheit) | offen |
| `SCREENSAVER-001`, `SETTINGS-002` (Mediathek-Icons) | geplant, nicht freigegeben |
| `UX-011`, `UX-012`, `UX-013`, `PERF-001` | erfasst, nicht freigegeben |
| Untertitel-Offset (`FEATURES.md`, MVP) | kein Code gefunden |
| 24p-Umschaltung, MediaSession | zurückgestellt; kein Code |

Alle übrigen Backlog-Einträge stehen auf DONE (Angabe des Backlogs, nicht einzeln nachgetestet).

## Geprüft und in Ordnung

- 791 Unit-Tests (Debug) ohne Fehler; Debug- und Release-Variante bauen.
- Kein Absturz/ANR im Log des Durchlaufs, keine Plex-Tokens im Log, HTTP-Logging mit Redaction, `allowBackup=false`, Klartext-Verkehr standardmäßig gesperrt.
- Deutsch/Englisch vollständig (518/518 Texte); nur 2 fest verdrahtete Überschriften („BESETZUNG“, „MEDIATHEKEN“).
- Im Chromatic-Velvet-Stil und bedienbar: Profilauswahl, Startseite, Sidebar und Untermenüs, Entdecken, Suche inkl. Treffer, Mediathek-Home, „Alle Filme“, Sammlungsübersicht, Film-, Serien- und Requests-Seriendetail, Einstellungen.

## Doku und Repository

- `ROADMAP.md` (Stand 30.11.), `CHANGELOG.md`, `TECHNICAL_DEBT.md`, `FEATURES.md` (27.11.) sind veraltet.
- `main` liegt 159 Commits hinter `Joe/Lead-Dev`.
- Im Lead-Dev-Wurzelverzeichnis liegen viele fremde, unversionierte Dateien (`.claude-plugin`, `Need`, `Ok`, `npm`, `skills` …). Vor dem nächsten `git add -A` aufräumen.

## Nicht geprüft

- **Player/OSD, Tonspur-/Untertitelwahl, Skip, nächste Folge:** bewusst keine Wiedergabe.
- Onboarding und Plex/Seerr-Anmeldung (hätte Abmelden erfordert), echte Anfragen, Kontextmenü (langes OK per ADB nicht auslösbar), Power-Menü, andere Profile, Englisch am Gerät, Fehlerfälle (Server aus), Dauerbetrieb.
- Leistung: nur Debug-Build gemessen (Kaltstart 6,1 s, 316 MB PSS, viele ruckelige Frames) – nicht aussagekräftig; auf dem Release-Build messen.

## Versehen im Durchlauf

Ein OK auf einer Episodenzeile hat „The Resort“ S01E03 für wenige Sekunden gestartet. Danach stand weder auf der Seriendetailseite noch in „Weiterschauen“ ein Fortschritt; den Plex-Verlauf habe ich nicht geprüft.
