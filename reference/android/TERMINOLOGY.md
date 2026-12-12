# TERMINOLOGY.md – Verbindliches Plexflix-Wörterbuch

**Stand:** 2026-12-04 (M5: Detailseiten-Begriffe ergänzt) | **Geltungsbereich:** Gesamtes Repository (UI-Texte, Compose-Labels, Fehlermeldungen, Dokumentation, ADRs)

> [!IMPORTANT]
> **Verbindliche Regel für alle zukünftigen Iterationen:**
> Vor jeder Änderung an UI-Texten, Bezeichnungen oder technischen Begriffen muss dieses Wörterbuch konsultiert werden.  
> Bereits definierte Begriffe dürfen **nicht** eigenmächtig umformuliert oder durch vermeintlich bessere Alternativen ersetzt werden.  
> Neue Begriffe müssen **zuerst** hier ergänzt werden.

---

## 1. Navigation & Hauptbereiche

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise (DE-UI) | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Home | Startseite mit Weiterschauen & Neuheiten | Sidebar, Navigation | `Home` | Start, Übersicht, Dashboard |
| Search | Suche über lokale Plex-Bibliotheken (und Seerr) | Sidebar, Navigation | `Suche` | Suchen, Finden |
| Library | Einzelne Plex-Mediathek (z. B. Filme, Serien, 4K) | Sidebar, Browse | `Mediathek` / realer PMS-Name | Ordner, Sammlung, Archiv |
| Discover | Entdecken-Bereich (später Seerr-Anbindung) | Sidebar, Navigation | `Entdecken` | Explore, Vorschläge |
| Settings | Ruhige Nutzereinstellungen | Sidebar, Settings | `Einstellungen` | Optionen, Konfiguration |
| Developer Diagnostics | Separater technischer Diagnosebereich (ADR-010) | Settings-Unterscreen | `Entwicklerdiagnose` | Debug-Menü, Tech-Stats |
| Exit App | Einziger expliziter Weg zum Beenden der App | Sidebar unten | `Beenden` | Schließen, Quit, App verlassen |
| Sidebar | Linksseitiges Navigationsmenü (Plezy-Stil) | Root-Shell | `Sidemenü` (Doku) | Drawer, Menü-Leiste |
| Top-Level Page | Hauptseite der Sidebar mit Top-Bar (Home, Mediathek, Entdecken, Suche, Einstellungen); Code-Quelle `TopLevelRoutes` | Navigation, Back-Handling | `Hauptseite` (Doku) | Root-Screen, Tab |

---

## 2. UI-Elemente & Design

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Velvet Gallery | Verbindliche Designsprache (Design C) | Designsystem, Settings | `Velvet Gallery` | Dark Theme, Cinema Mode |
| Hero Section | Großflächige Kopfbühne (85 % auf Detailseiten) | Home, Film-/Seriendetail | `Hero` / `DetailHeroSection` | Banner, Header-Box |
| Title Logo | Originales Film-/Serien-Titellogo (`clearLogo`) | Home, Detail-Hero, Player-Overlay | `Titellogo` (Code: `logoUrl`) | Text-Titel wenn Logo vorhanden |
| Below the Fold | Inhalte unterhalb des 85-%-Detail-Heros | Film-/Seriendetail | `Below-the-Fold` (Doku) | Unterer Bereich |
| Focus Ring | Sichtbare D-Pad-Fokusmarkierung (Crimson `#F43F5E`) | Alle TV-Komponenten | `Fokusrahmen` | Glow, Highlight-Schatten |
| Back Button (Remote) | Zurück-Taste auf der Fire-TV-Fernbedienung | Navigation, Player | `Zurück` (nur auf Fehler-/End-Karten, **nie** in Filmdetails) | Abbrechen, Esc |
| Cancel Auto-Play | Abbruch des Nächste-Folge-Countdowns (verbleibt auf End-Screen) | Next-Episode-Overlay (`PLAY-006`) | `Abbrechen` *(ausschließlich für Countdown-Abbruch)* | Stopp, Verlassen |
| Play Next Now | Sofortiger Start der nächsten Serienfolge | Next-Episode-Overlay (`PLAY-006`) | `Jetzt abspielen` | Weiter, Nächste |
| Seen Indicator | Quadratische Gesehen-Markierung oben rechts auf Plex-Covern (`UX-010`) | Cover-Komponenten, Detail-Hero | `Gesehen-Indikator` (Checkmark, kein Text auf Cover) | Watched-Badge, Abgehakt-Text |
| Seerr Status Overlay | Status-Symbol oben rechts auf Seerr-externen Covern (`circle-dashed` = nicht angefragt, `clock` = angefragt/in Bearbeitung) | Suche, Entdecken, Empfehlungen | `Seerr-Status-Overlay` (Symbol ohne Cover-Text) | Request-Text-Overlay |
| Hero Genre Badge | Kompaktes Großbuchstaben-Genre-Badge aus realen Plex-Metadaten in der Hero-Metadatenzeile | Home-Hero-Slider (`HOME-001`) | `Genre-Badge` (z. B. `ACTION`, `KOMÖDIE`) | Kategorie-Tag |
| Search Split View | Dauerhaft zweigeteilte Suchansicht (links Suchfeld, rechts Ergebnisliste) | Suche (`SEARCH-002`) | `Geteilte Suchansicht` (Doku) | Such-Drawer |

---

## 3. Player-Steuerung & Overlay

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise (DE-UI) | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Play | Wiedergabe von Beginn starten | Detailseite, Player | `Abspielen` | Starten, Watch |
| Resume | Begonnene Wiedergabe fortsetzen | Detailseite, Player-HUD | `Fortsetzen` (Detail mit Fortschrittskreis statt Play-Icon, ohne Prozent: Film `Fortsetzen (noch 45 Min)`, ab 60 Min `Fortsetzen (noch 1:42 h)`; Serie `S01E02 Fortsetzen (noch 41 Min)`; Zahl und Einheit mit geschütztem Leerzeichen) | Weiter, Weiterspielen |
| Play from Start | Begonnenen Titel von vorn starten (zweite Aktion neben `Fortsetzen`, M5) | Film-/Seriendetail | `Von Anfang` | Neu starten, Von vorne, Erneut abspielen |
| Pause | Laufende Wiedergabe anhalten | Player-HUD | `Pause` | Anhalten, Stopp |
| Replay | Abgeschlossenen Titel von vorn starten | End-of-Playback-Overlay | `Erneut abspielen` | Neustart, Nochmal |
| Retry | Fehlgeschlagene Wiedergabe erneut versuchen | Fehler-Overlay | `Erneut versuchen` | Wiederholen, Reload |
| Seek Backward / Forward | Kontrolliertes Springen / Spulen | Player-HUD, Timeline | `-10 s` / `+10 s` | Zurückspulen, Skip |
| Timeline | Interaktive Fortschrittsleiste im Player-HUD | Player-HUD | `Timeline` (Doku) | Slider, Seekbar |
| Scrubbing | Lokales Vorspulen während gehaltener D-Pad-Taste | Player-HUD | `Zielposition wird übernommen …` | Buffering, Laden |
| Skip Intro | Überspringen eines erkannten Plex-Intro-Markers (`PLAY-003`) | Player-Overlay | `Intro überspringen` | Skip, Vorspann weg |
| Skip Credits | Überspringen eines erkannten Plex-Abspann-Markers (`PLAY-004`) | Player-Overlay | `Abspann überspringen` | Credits skippen, Ende |

---

## 4. Wiedergabezustände

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise (DE-UI) | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Preparing Playback | Session-Erstellung & Metadaten-Abruf | Player-Ladezustand | `Wiedergabe wird vorbereitet …` | Erstelle Session … |
| Buffering | Nachladen von Stream-Daten | Player-Ladezustand | `Wird gepuffert …` | Lädt …, Puffere Direct-Play … |
| Playback Ended | Reguläres Film-/Episodenende (`STATE_ENDED`) | End-Overlay | `WIEDERGABE BEENDET` | Fertig, Ende |
| Playback Error | Nutzerfreundliche Fehlerkarte ohne Stacktrace | Fehler-Overlay | `WIEDERGABE NICHT MÖGLICH` | Crash, PlaybackException |
| Watched / Scrobble | Als vollständig gesehen an Plex gemeldet (`>= 90 %`) | Sync, PMS | `Gesehen` / `Scrobble` (Doku) | Abgehakt, Completed |

---

## 5. Bibliothek & Medien

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise (DE-UI) | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Continue Watching | Begonnene Filme/Episoden aus Plex On Deck | Home | `Weiterschauen` | Fortsetzen-Liste, On Deck |
| Recently Added | Kürzlich zum PMS hinzugefügte Medien | Home | `Kürzlich hinzugefügt` | Neuheiten, Frisch |
| Cast | Darstellerliste auf Detailseiten | Film-/Seriendetail | `Besetzung` (M5; bisher `BESETZUNG`) | Schauspieler, Actors |
| Similar Movies | Verwandte Titel auf Detailseiten | Filmdetail | `Ähnliche Filme` | Empfehlungen, Mehr davon |
| Similar Series | Verwandte Serien auf der Seriendetailseite (gleiche Quelle wie `Ähnliche Filme`, M5) | Seriendetail | `Ähnliche Serien` | Empfehlungen, Mehr davon |
| Next Up | Entfallen: Das Seriendetail hat keine Zeile `Als Nächstes` mehr; der Folgencode der Zielfolge steht im Button (`S01E04 Abspielen`, `S01E02 Fortsetzen (noch 41 Min)`) | Seriendetail | – (entfallen) | Nächste Folge, Weiter mit |
| Trailer | Offizieller Film-/Serien-Trailer auf Detailseiten (bei Nichtverfügbarkeit ausgeblendet) | Film-/Seriendetail | `Trailer ansehen` | Vorschau, Clip, Video, Hinweistext bei fehlendem Trailer |
| Season / Episode | Staffel- und Episodenangabe | Seriendetail, Player | `Staffel X` / `S01E03` | Folge X (im Code immer `SxxExx`) |
| Specials | Staffel 0 einer Serie, als letzte Staffel geführt (M5) | Seriendetail | `Specials` | Extras, Staffel 0, Sonderfolgen |
| Age Rating | Altersfreigabe aus Plex (`contentRating`), als Text in der Metazeile (M5) | Film-/Seriendetail | `FSK` (z. B. `FSK 12`) | Altersfreigabe-Chip, USK |
| Available | Titel ist auf dem lokalen PMS abspielbar | Badges, Detailseite | `Verfügbar` | Lokal, Vorhanden |

---

## 6. Audio & Untertitel

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise (DE-UI) | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Audio Track | Auswählbare Tonspur im Player | Player-HUD, Panel | `Audio` / `TONSPUR` / `Audio auswählen` | Sprache, Sound |
| Subtitles | Auswählbare Untertitelspur im Player | Player-HUD, Panel | `Untertitel` / `UNTERTITEL` / `Untertitel auswählen` | Captions, CC |
| Video Quality | Auswählbare Videoqualität / Bitratenlimit im Player & Settings | Player-HUD, Panel, Settings | `Qualität` / `VIDEOQUALITÄT` / `Qualität auswählen` | Auflösung, Bitrate |
| Subtitles Off | Untertitel deaktiviert | Untertitel-Panel | `Aus` | Keine, Deaktiviert |
| Forced Subtitles | Erzwungene Untertitel (Fremdsprachen-Parts) | Untertitel-Panel | `Forced` | Zwangsuntertitel |
| Dolby Digital Plus | E-AC-3 Mehrkanalton | Medien-Badge, Panel | `Dolby Digital Plus` (Kompakt: `DD+`) | EAC3 (nur in Diagnose) |
| Dolby Digital | AC-3 Mehrkanalton | Medien-Badge, Panel | `Dolby Digital` | AC3 (nur in Diagnose) |
| Audio Adapted (PMS) | Serverseitige Audio-Anpassung (`DIRECT_STREAM`) | Player-Medien-Badge | `Audio angepasst (PMS)` | Transcoded (nur in Diagnose) |
| Unsupported Format | Spur auf Zielgerät nicht direkt dekodierbar | Track-Panel | `Format nicht direkt unterstützt` | Defekt, Fehlerhaft |

---

## 7. Plex- & Seerr-Funktionen

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Plex Media Server (PMS) | Lokaler Medienserver (`192.168.250.69:32400`) | Doku, Settings, Fehler | `Plex Media Server` (Kurz: `PMS`) | Backend, NAS-Server |
| Plex SSO / PIN Login | Anmeldung über `plex.tv/link` + QR-Code | PlexConnectScreen | `Mit Plex verbinden` | Login, Einloggen |
| Server Discovery | Automatische Server-Erkennung (`/api/v2/resources`) | PlexConnect, Doku | `Server Discovery` | Server-Scan |
| Seerr | Medien-Wunsch- & Entdecken-Dienst (Plex-SSO) | Doku, Discover | `Seerr` | Overseerr, Jellyseerr (sofern nicht spezifisch gemeint) |
| Requests | Nutzerseitiger Name der Seerr-Funktion in Texten (Quick Action Requests). „Seerr“ bleibt nur dort, wo der Server gemeint ist (Einstellungen › Verbindung, Diagnose, Verbindungshinweis, Fehlermeldungen der API-Schicht) und in technischen Bezeichnern | Suche, Entdecken, Seerr-Filmseite, Dialoge | `Requests` (alle Sprachen gleich) | `Seerr` in Funktionstexten, Anfragen-Bereich |

---

## 8. Technische Begriffe (Diagnose, Code & Doku)

| Kanonisch (EN) | Deutsche Bedeutung | Verwendungsbereich | Verbindliche Schreibweise | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Direct Play | Originaldatei ohne Server-Umbau direkt abgespielt | Diagnose, ADRs | `Direct Play` (`DIRECT_PLAY`) | Roh-Stream, Passthrough-Video |
| Direct Stream | Container-/Audio-Anpassung am PMS, Video unverändert (`copy`) | Diagnose, ADRs | `Direct Stream` (`DIRECT_STREAM`) | Remux, Teil-Transcode |
| Transcoding | Video- (und ggf. Audio-) Neukodierung am PMS | Diagnose, ADRs | `Transcoding` (`TRANSCODE`) | Konvertierung |
| Not Determined | Wert konnte nicht real gemessen werden (ADR-010) | Entwicklerdiagnose | `nicht ermittelt` | Unbekannt (wenn gar kein Abruf stattfand), Schätzwert |
| Sidecar Subtitles | Externe Untertiteldateien (`.srt`, `.vtt`) neben der Videodatei | M6.3-Plan, Doku | `Externe Sidecar-Untertitel` | Separate Textdateien |
| Bitmap Subtitles | Bildbasierte Untertitel (PGS, VobSub, DVB) | Doku, Player | `Bild-Untertitel (PGS/VobSub)` | Grafik-Text |
| Single Source of Truth | PMS als allein maßgebliche Quelle für Status/Fortschritt | Architektur, ADRs | `Quelle der Wahrheit (PMS)` | Master-DB |

---

## 9. Dialoge, Kontextmenü (`UX-009`) & Seerr-Anfragen (`SEARCH-004` / `004.1`)

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise (DE-UI) | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Remove from Continue Watching | Element aus `Weiterschauen` entfernen (`UX-009`) | Kontextmenü | `Aus Fortsetzen entfernen` | Löschen, Aus Liste entfernen |
| Go to Series | Zur übergeordneten Serie einer Episode springen (`UX-009`) | Kontextmenü | `Zur Serie` | Serie öffnen, Show |
| Go to Season | Zur Staffel einer Episode springen (`UX-009`) | Kontextmenü | `Zur Staffel` | Staffel anzeigen |
| Mark as Watched | Film oder Episode auf PMS als gesehen markieren (`UX-009`) | Kontextmenü | `Als gesehen markieren` | Abhaken, Gesehen setzen |
| Mark as Unwatched | Film oder Episode auf PMS als ungesehen markieren (`UX-009`) | Kontextmenü | `Als ungesehen markieren` | Zurücksetzen, Nicht gesehen |
| Request Media | Seerr-Anfrage für nicht lokal vorhandenen Titel (`SEARCH-004`) | Suche, Entdecken, Dialog | `Anfragen` / `Film anfragen` | Bestellen, Downloaden |
| Confirm Request | Kompakte Bestätigung vor `POST /api/v1/request`, gleiche Komponente wie der Beenden-Dialog: Titel = Film- bzw. Serientitel, Frage, zwei Aktionen; BACK = `Abbrechen`. Filme: öffnet nur, wenn anfragbar. Serien: erst Staffelauswahl, dann diese Bestätigung; angefragt werden nur die bestätigten Staffeln | Suche, Entdecken, Seerr-Filmseite | `Film anfragen?` / `Serie anfragen?` · `Ja` / `Abbrechen` (EN `Request movie?` / `Request series?` · `Yes` / `Cancel`) | `Jetzt anfragen`, OK, Abschicken, Zusatzinfos im Dialog |
| Select Seasons | Staffelauswahl für Seerr-Serienanfragen (`SEARCH-004.1`); „Alle Staffeln“ ohne Specials, danach kompakte Bestätigung `Serie anfragen?` | Request-Dialog (Serie) | `Staffeln auswählen (OK zum Umschalten):` | Seasons wählen |
| All Seasons | Alle anfragbaren regulären Staffeln auswählen (ohne Specials) | Request-Dialog (Serie) | `Alle Staffeln` / `Auswahl leeren` | Alles markieren |
| Requested / Processing | Status einer aktiven Seerr-Anfrage | Suche, Entdecken, Dialog | `Angefragt` / `In Bearbeitung` | Wartend, Pending, `Wird geladen` (ist der Ladezustand, kein Seerr-Status) |
| Partially Available | Serie teilweise auf PMS vorhanden | Entdecken, Dialog | `Teilweise verfügbar` | Unvollständig |
| Blocklisted / Deleted | Seerr-Medienstatus 6 (gesperrt, nicht anfragbar) / 7 (entfernt, erneut anfragbar), Seerr 3.5.2 | Entdecken, Dialog | `Gesperrt` / `Entfernt` | Blockiert, Gelöscht |
| Seerr Status Line | Statuszeile der Seerr-Filmseite, Symbol + Text (M5 SE2e). Symbole nach Lucide-Namen: `circle-dashed` = `Nicht in Plex · über Requests anfragbar` / `Entfernt · erneut anfragbar`; `clock` = `Angefragt · wartet auf Freigabe in Requests` / `In Bearbeitung`; `check` = `Verfügbar in Plex`; `ban` = `Gesperrt`; `cloud-off` = `Requests derzeit nicht erreichbar` | Seerr-Filmseite | wie angegeben | Blockiert, Offline, Fehler |
| Request Movie Action | Aktion der Seerr-Filmseite, nur bei `circle-dashed`-Status; öffnet nur den Bestätigungsdialog | Seerr-Filmseite | `Film anfragen` mit Symbol `plus` | Anfordern, Bestellen |
| Seerr Movie Meta Line | Metazeile der Seerr-Filmseite: Jahr · `Film` · Laufzeit · bis zu zwei Genres · FSK; fehlende Werte entfallen | Seerr-Filmseite | z. B. `1968 · Film · 160 Min · Science Fiction · Mystery · FSK 12` | Movie, Spielfilm |
| Close Dialog | Modal-Dialog ohne Aktion schließen | Request-Dialog | `Schließen` | Beenden, Weg |

---

## 10. Mediatheken-Browser (`LIBRARY-003`/`004`), Schauspieler (`DETAIL-003`) & Einstellungen (`SETTINGS-001`)

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise (DE-UI) | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Browse Library | Vollständige Rasteransicht einer Mediathek (`LIBRARY-003`) | Mediatheken-Navigation | `Durchsuchen` | Alle Titel, Katalog |
| Collections | Echte Plex-Sammlungen einer Mediathek (`LIBRARY-004`) | Mediatheken-Navigation | `Sammlungen` | Ordner, Gruppen |
| Unwatched Filter | Filter für ungesehene Titel (`LIBRARY-003`) | Mediatheken-Filterleiste | `Ungesehen` | Neu, Offen |
| Sort Order | Sortierkriterien im Mediatheken-Browser (`LIBRARY-003`) | Mediatheken-Sortiermenü | `Titel A–Z`, `Titel Z–A`, `Zuletzt hinzugefügt`, `Zuletzt aktualisiert`, `Jahr (neu → alt)`, `Jahr (alt → neu)` | Alphabetisch, Neueste |
| Actor Profile | Detailseite einer Person (`DETAIL-003`) | ActorDetailScreen | `SCHAUSPIELER` / `Meine Bibliothek` / `Mehr anzeigen` / `Weniger anzeigen` | Darsteller-Info, Filmografie |
| Settings Categories | Die 5 verbindlichen Hauptkategorien (Settings Redesign 2.0) | Settings-Startseite | `Player`, `Audio`, `Verbindungen`, `Theme`, `Über` | Optionen, System, Allgemein |
| Default Video Quality | Voreingestellte Videoqualität (`PLAY-005`) | Settings → Player → Videoqualität | `Videoqualität` (`Original`, `1080p`, `720p`) | Stream-Qualität, Auflösung |
| Auto-Play Next Episode | Automatischer Start der nächsten Serienfolge (`PLAY-006`) | Settings → Player | `Nächste Folge automatisch abspielen` (Checkbox ohne Ein/Aus-Text) | Binge-Modus, Auto-Next |

---

## 11. Lade-, Leer- und Fehlerzustände

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise (DE-UI) | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Loading State | Ruhiger Ladehinweis ohne technische Stacktraces | Home, Suche, Entdecken, Dialog | `Lädt …` / `Verfügbare Staffeln werden von Requests geladen…` | Bitte warten, Fetching |
| Start Loading | Ladezustand nach Profilwahl/Anmeldung, bis Home vom Server geladen ist (Spinner und Text, Hintergrund sichtbar) | Start, Home | `Wird geladen` | `Lade Daten…`, Seerr-Status |
| Empty State | Klarer Hinweis bei fehlenden Treffern oder leeren Bereichen | Suche, Entdecken, Mediathek | `Keine Treffer in Plex oder Requests.` / `Keine Discover-Inhalte verfügbar` | Leer, Nichts gefunden (0) |
| Request Feedback | Eindeutige Rückmeldung nach Seerr-Anfrage (`SEARCH-004.1`) | Request-Dialog, Suche | `Anfrage wird an Requests gesendet…` / `Anfrage erfolgreich an Requests gesendet.` | Gespeichert, Erfolgreich |
| Seerr Unreachable | Hinweis, wenn Seerr-Details nicht geladen werden können (Fehler, 401); Seerr-Detailseite zeigt dann keine Anfrage-Aktion (M5 SE2b) | Seerr-Detailseite | `Requests derzeit nicht erreichbar` | `Seerr nicht erreichbar`, Server-Fehler, Stacktrace |
| Reload Action | Manuelles Neuladen bei Fehler oder veralteter Liste | Entdecken, Dialog | `Aktualisieren` / `Erneut laden` | Refresh, Sync |

---

## 12. Plex Home & Benutzerverwaltung

| Kanonisch (EN) | Deutsche Bedeutung / UI-Bezeichnung | Verwendungsbereich | Verbindliche Schreibweise (DE-UI) | Unerwünschte Alternativen |
| :--- | :--- | :--- | :--- | :--- |
| Who's watching? | Titel des Plex-Home-Benutzerauswahlbildschirms | Profilauswahl (Start / Wechsel) | `Wer schaut?` | Account wählen, Login-Liste |
| Profile Menu | Benutzer-Untermenü über den Sidebar-Avatar | Sidebar → Avatar | `Benutzer` | Konto-Optionen, Profil-Dialog |
| Switch User | Wechsel zu einem anderen Plex-Home-Benutzer | Benutzer-Untermenü | `Benutzer wechseln` | Account switchen, Profil ändern |
| Auto-Sign In | Bevorzugten Plex-Home-Benutzer beim Start automatisch anmelden | Benutzer-Untermenü (Checkbox) | `Automatisch anmelden` | Auto-Login Ein/Aus, Merken |
| Sign Out (Home User) | Abmeldung des aktiven Home-Benutzers bei Erhalt der Serververbindung | Benutzer-Untermenü | `Abmelden` | Trennen, Server löschen |
| Disconnect Plex Account | Vollständiges Trennen des übergeordneten Plex-Kontos & Servers | Einstellungen → Verbindungen → Plex | `Trennen` | Abmelden (Verwechslungsgefahr mit Home-User!) |
