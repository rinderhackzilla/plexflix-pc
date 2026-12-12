# M6.2 Offene Fire-TV-Hardwaretests – Testmaterial & Ausführungsanleitung

**Stand:** 2026-11-29 | **Basis-Commit:** `a4c1d57` (`main`) | **Doku-Basis:** `46bb825`  
**Zielhardware:** Amazon Fire TV Stick 4K Max 2nd Gen (`AFTKRT`, `192.168.250.104`) + Amazon Home Theater (2 × Echo Studio)  
**Plex Media Server:** `192.168.250.69:32400`

---

## 1. Konsolidierter M6.2-Hardware-Abnahmestatus (Commit `13887cc`)

**Installierte APK auf Fire TV Stick 4K Max (`192.168.250.104:5555`):** `versionName=0.1.0-m3`, `versionCode=1`, `lastUpdateTime=2026-11-29 21:39:42` (Commit `13887cc`).

Status-Kategorien:
- **Automatisiert bestanden** – per ADB auf echtem Fire TV Stick 4K Max nachgewiesen
- **Manuell bestanden** – durch Nutzer mit physischer Fernbedienung auf Fire TV Stick 4K Max abgenommen
- **Teilweise bestanden** – automatisierter Teil bestanden, manuelle Sicht-/Timing-Prüfung noch offen
- **Mangels Testmedium nicht durchführbar** – `0` passende Medien auf dem lokalen PMS (`192.168.250.69:32400`)

| Test | Testmedium | Bibliothek | RatingKey | Codec / Format / Stream-ID | Abnahmestatus |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **HW-1 · TrueHD** | *Kein Medium gefunden (`0` Treffer)* | — | — | Gesucht: `audioCodec = truehd` | ⚪ **Mangels Testmedium nicht durchführbar** |
| **HW-2 · PGS** | **Dragon Ball Z Kai – S01E100 (Episode 100)** *(Top-Kandidat aus `240` Treffern, Score `85`)* | **Anime** | **`13371`** | HEVC 720p · AAC 2ch · PGS Deutsch (`Stream-ID 62399`) | ✅ **Manuell bestanden** *(Fire TV 4K Max, 2026-11-29)* |
| **HW-3 · VobSub** | *Kein Medium gefunden (`0` Treffer)* | — | — | Gesucht: `streamType = 3`, `codec = vobsub` | ⚪ **Mangels Testmedium nicht durchführbar** |
| **HW-4.1 · Doppelstart** | **Other Mommy** | **Filme** | **`180815`** | H.264 (`1920×870`) · E-AC-3 5.1 · MKV | ✅ **Automatisiert bestanden** *(ADB Post-Fix `d05cd59`: 1× `START`, 1× `STOP_CLEANUP`)* |
| **HW-4.2 · `BACK` beim Laden** | **Other Mommy** | **Filme** | **`180815`** | H.264 (`1920×870`) · E-AC-3 5.1 · MKV | ✅ **Manuell bestanden** *(Fire TV 4K Max, 2026-11-29)* |
| **HW-4.3 · 3× Start/Stop + Seek** | **Other Mommy** | **Filme** | **`180815`** | H.264 (`1920×870`) · E-AC-3 5.1 · MKV | ✅ **Automatisiert bestanden** *(3× `START`/`STOP_CLEANUP`, 6× `RIGHT` → 1× `SEEK`, `0` Crashes)* |
| **HW-4.4 · Fortschritt** | **Other Mommy** (`180815`) · **Dragon Ball Z Kai S01E100** (`13371`) · **Classroom of the Elite S01E01** | **Filme / Anime / Serien** | **`180815` / `13371`** | H.264 / HEVC RExt | ✅ **Automatisiert verifiziert (Post-Fix `13887cc`)** / ⏳ **Finale manuelle Sichtabnahme durch PO offen** |
| **HW-4.5 · Session-Cleanup** | **Other Mommy** | **Filme** | **`180815`** | H.264 (`1920×870`) · E-AC-3 5.1 · MKV | ✅ **Manuell bestanden** *(Fire TV 4K Max, 2026-11-29)* |

---

## 1b. Letzte manuelle Fernbedienungsprüfung (max. 60 Sekunden)

**Vorbereitung (10 s):** Auf PC/Smartphone **Plex Web Dashboard** öffnen (`http://192.168.250.69:32400/web` → *Aktivität / Dashboard*). Auf dem Fire TV in Plexflix die Detailseite von **Other Mommy** öffnen und aktuellen Wert (`Fortsetzen (XX%)`) merken.

1. **HW-4.2 (15 s):** Auf `Fortsetzen` `CENTER` drücken → sofort während `Wiedergabe wird vorbereitet …` `BACK` drücken → 10 s still warten → **kein Hintergrundton** darf einsetzen.
2. **HW-4.4 (20 s):** Film kurz normal starten, 1× `+10 s` spulen, mit `BACK` beenden → direkt auf der Detailseite und in `Home → Weiterschauen` prüfen, dass `Fortsetzen (XX%)` sofort den neuen Stand zeigt.
3. **HW-4.5 (10 s):** 5 s nach `BACK` im Plex Web Dashboard prüfen → **`0` aktive Plexflix-Sitzungen**.

```markdown
## M6.2 Letzte manuelle Prüfung – Fire TV 4K Max (`d05cd59`)
- **HW-4.2 (`BACK` beim Laden, kein Hintergrundton):** BESTANDEN / NICHT BESTANDEN
- **HW-4.4 (Fortschritt Detailseite & Weiterschauen sofort aktuell):** BESTANDEN / NICHT BESTANDEN (Alt: ___% → Neu: ___%)
- **HW-4.5 (Plex Web Dashboard = 0 aktive Plexflix-Sitzungen):** BESTANDEN / NICHT BESTANDEN
- **Gesamturteil M6.2:** FREIGEGEBEN / NACHBESSERUNG NÖTIG
- **Notizen (optional):**
```

---

## 2. Read-Only PMS-Metadatenabfrage für HW-1, HW-2 & HW-3 (vom PC)

Das geprüfte, rein lesende Skript liegt im Repository unter [scripts/find-m62-test-media.ps1](../../scripts/find-m62-test-media.ps1).

### Sicherheitsregeln für den Plex-Token
- Den Token **ausschließlich** in der aktuellen PowerShell-Sitzung als `$env:PLEX_TOKEN` setzen — **niemals** in Dateien, Skripten, Screenshots, Logs oder Git-Commits speichern.
- Das Skript sendet den Token ausschließlich per HTTP-Header (`X-Plex-Token`), niemals als Query-Parameter, und führt ausschließlich lesende `GET`-Abfragen aus (`/library/sections`, `/library/sections/{key}/all?type=1|4`, `/library/metadata/{id1,...}`).
- Nach der Ausführung kann die Variable in der Sitzung sofort wieder geleert werden: `Remove-Item Env:PLEX_TOKEN`.

### Ausführung unter Windows (PowerShell)

```powershell
# 1. Token nur für diese PowerShell-Sitzung setzen (nicht in Dateien speichern)
$env:PLEX_TOKEN = "<DEIN_PLEX_TOKEN>"

# 2. Read-only Metadaten-Scan über alle Film- und Serien-Bibliotheken starten
.\scripts\find-m62-test-media.ps1 -ServerBaseUrl "http://192.168.250.69:32400"

# 3. Optional nach Abschluss Token aus der Sitzung entfernen
Remove-Item Env:PLEX_TOKEN
```

### Beispiel der erwarteten Ausgabe (Schema, keine echten Medientitel)

```text
Prüfe Bibliotheken auf http://192.168.250.69:32400 (nur lesend) ...
  Scanne Bibliothek 'Filme' (Typ: movie) ...
  Scanne Bibliothek '4K' (Typ: movie) ...
  Scanne Bibliothek 'Serien' (Typ: show) ...

=== HW-1 · TrueHD-Audio (Treffer gesamt: 2) ===
Score Titel            Jahr Bibliothek RatingKey Video        Audio                                 Untertitel StreamId Sprache Herkunft
----- -----            ---- ---------- --------- -----        -----                                 ---------- -------- ------- -----------
  115 Beispiel-Film A  2021 4K         123456    hevc (4k)    truehd (8ch) | Alle: truehd/8/eng...  -          987654   English Eingebettet

=== HW-2 · Eingebettete PGS-Untertitel (Treffer gesamt: 5) ===
Score Titel            Jahr Bibliothek RatingKey Video        Audio        Untertitel StreamId Sprache Herkunft
----- -----            ---- ---------- --------- -----        -----        ---------- -------- ------- -----------
  115 Beispiel-Film B  2020 Filme      234567    h264 (1080)  eac3 (6ch)   pgs        876543   Deutsch Eingebettet

=== HW-3 · Eingebettete VobSub-Untertitel (Treffer gesamt: 0) ===
Kein passendes Medium in den durchsuchten Plex-Bibliotheken gefunden.
```

> [!TIP]
> **Bewertungskriterien (`Score`):** Filme werden vor Episoden priorisiert, H.264/HEVC (1080p/4K) vor exotischen Codecs, eingebettete Spuren vor externen, Deutsch/Englisch vor anderen Sprachen, und bei PGS/VobSub zusätzlich nativ spielbares Audio (AAC/AC-3/E-AC-3), damit die Untertitel-Darstellung isoliert ohne Audio-Störfaktoren getestet wird.

Alternativ in **Plex Web** → Film öffnen → `...` → **Informationen abrufen** → *XML anzeigen*: dort stehen `ratingKey`, `audioCodec="truehd"` sowie `Stream streamType="3" id="..." codec="pgs"` bzw. `codec="vobsub"` (eingebettet = ohne `key`-Attribut).

---

## 3. Schritt-für-Schritt Fire-TV-Testanleitung (Build `a4c1d57`)

Der aktuelle Build (`a4c1d57`) ist bereits auf dem Fire TV Stick 4K Max (`192.168.250.104`) installiert.

### HW-1 · TrueHD (`DIRECT_STREAM` Audio-Transcode)
1. Identifizierten TrueHD-Film in Plexflix öffnen.
2. Wiedergabe starten (`Abspielen` / `Fortsetzen`).
3. Im Player-HUD prüfen, dass oben **Audio angepasst (PMS)** erscheint; 15–20 s über die beiden Echo Studios anhören.
4. Player mit `Zurück` (`BACK`) verlassen und **Einstellungen → Entwicklerdiagnose** öffnen: prüfen, dass `Geplanter Modus: DIRECT STREAM`, Video unverändert (`OMX.MTK.VIDEO.DECODER.*`) und hörbarer 5.1-Ton ausgegeben wurde.
5. Ergebnis (Ton hörbar / lippensynchron / evtl. Fehler) notieren.

### HW-2 · PGS-Bitmap-Untertitel (`Media3 SubtitleView`) – ✅ Abgenommen (Fire TV 4K Max)

- **Getestetes Medium:** **Dragon Ball Z Kai – S01E100 (Episode 100)** (Bibliothek: `Anime`, `ratingKey = 13371`, Score `85` aus `240` PGS-Treffern)
- **Verifizierte Metadaten:** Video `HEVC (720p)` · Audio `AAC (2ch)` · Untertitel `PGS` (`Stream-ID = 62399`, Sprache `Deutsch`, eingebettet)
- **Testgerät:** Fire TV Stick 4K Max (`192.168.250.104`, Build `a4c1d57`)
- **Ergebnis (2026-11-29, vom Nutzer verifiziert):** ✅ **BESTANDEN** – Die PGS-Wiedergabe läuft auf dem Fire TV Stick 4K Max erfolgreich.

### HW-3 · VobSub-Untertitel (`Media3 SubtitleView`)
1. Identifizierten Film mit eingebetteter VobSub-Spur in Plexflix öffnen.
2. Wiedergabe starten und zu einer Dialogszene spulen.
3. Im Player-HUD **Untertitel** öffnen, VobSub-Spur auswählen (`CENTER`), Panel mit `BACK` schließen.
4. Prüfen: Entweder sichtbar gerenderte VobSub-Bitmaps ohne Bild-Ruckeln — **oder** ehrliche Sperrung als `Format nicht direkt unterstützt`. Danach wieder auf **Aus** stellen.
5. Ergebnis notieren.

### HW-4 · Testprotokoll & Automatisierte Fire-TV-Ergebnisse (`192.168.250.104`)

- **Autorisierte Testumgebung:** Direkte ADB-Installation & automatisierte Hardwaretests auf Fire TV Stick 4K Max (`192.168.250.104:5555`, PMS `192.168.250.69:32400`) gemäß [PROJECT_GUIDELINES.md](../../PROJECT_GUIDELINES.md).
- **Testmedium:** **Other Mommy** (`ratingKey = 180815`, H.264 / E-AC-3 5.1 / MKV)
- **Gefundener & behobener M6.2-Befund im ersten ADB-Lauf (Build `a4c1d57`):**
  - *Ursache:* `navController.navigate("player/...")` in `MainActivity.kt` hatte kein `launchSingleTop = true`. Doppeltes Starten legte zwei `player/180815`-Routen auf den Backstack, sodass beim ersten `BACK` sofort eine zweite Wiedergabe darunter startete.
  - *Korrektur:* `launchSingleTop = true` auf allen Player-Navigationen in `MainActivity.kt` ergänzt, neu gebaut, auf `192.168.250.104:5555` installiert (`versionName=0.1.0-m3`, `versionCode=1`, `lastUpdateTime=2026-11-29 18:10:01`) und vollständig erneut getestet.

| Teiltest | Automatisierbarkeit | Ergebnis (2026-11-29, Post-Fix) | Nachweis / Offener Rest |
| :--- | :--- | :--- | :--- |
| **HW-4.1 · Doppeltes Starten** | Automatisierbar (ADB) | ✅ **BESTANDEN (automatisiert)** | 2× `am start` im 250-ms-Abstand → exakt **1** `START` (`3007907 ms`), **1** `STATE_READY`, nach `BACK` exakt **1** `STOP_CLEANUP` (`3008838 ms`), kein Neustart darunter |
| **HW-4.2 · `BACK` während `Wiedergabe wird vorbereitet …`** | **Nicht zuverlässig automatisierbar** (exaktes UI-Timing) | ⏳ **NICHT AUTOMATISIERBAR / Manuell offen** | ADB-`BACK` nach 300 ms traf vor Compose-Route-Wechsel; Unit-Test in `PlaybackLoadCoordinatorTest` grün, physische Fernbedienungs-Stichprobe bleibt manuell |
| **HW-4.3 · 3 schnelle Start-/Stop-Zyklen** | Automatisierbar (ADB) | ✅ **BESTANDEN (automatisiert)** | 3× sauber `START` → `OMX.MTK.VIDEO.DECODER.AVC` (`1920×870`, `aspect=2,207`) → `STATE_READY` → `STOP_CLEANUP`; `0` Abstürze, `0` Playback-Fehler |
| **HW-4.4 · Fortschrittsaktualisierung** | Teilweise automatisierbar | ✅ **PMS-Persistenz BESTANDEN** / ⏳ Detail-UI manuell | Lückenlose PMS-Fortsetzung über alle Zyklen (`3007907 → 3008838 → 3013140 → 3016712 → 3018112 → 3018505 ms`); visueller Blick auf `Fortsetzen (XX%)` auf Detailseite optional manuell |
| **HW-4.5 · Verwaiste Sessions & Logcat** | Teilweise automatisierbar | ✅ **Client-Cleanup & Logcat BESTANDEN** / ⏳ PMS-Dashboard manuell | Finales `STOP_CLEANUP` (`3018505 ms`), `AndroidRuntime:E` leer, `PLEX_PLAYBACK:E` leer; direkter PC-Check von `/status/sessions` ohne Token blockiert (`HTTP 401`) → kurzer Blick ins Plex Web Dashboard optional manuell |

**Verbleibende manuelle Fernbedienungs-Stichprobe (ca. 20 Sekunden):**
- [ ] **HW-4.2:** Auf Detailseite von **Other Mommy** `CENTER` drücken → sofort während `Wiedergabe wird vorbereitet …` `BACK` drücken → 10 s warten → prüfen, dass kein Hintergrundton startet.
- [ ] **HW-4.4 / HW-4.5 (visuell):** Direkt danach prüfen, dass `Fortsetzen (XX%)` aktuell ist und das Plex Web Dashboard (`http://192.168.250.69:32400/web` → Aktivität) `0` aktive Plexflix-Sitzungen zeigt.

---

#### HW-4.1 · Doppeltes `CENTER` auf `Fortsetzen` bzw. `Abspielen`
- **Durchführung:**
  1. Fokussiere auf der Detailseite von **Other Mommy** den roten Button `Fortsetzen` bzw. `Abspielen`.
  2. Drücke zweimal sehr schnell hintereinander `CENTER` (OK-Taste auf der Fire-TV-Fernbedienung, Abstand < 0,5 s).
  3. Lasse den Film ca. 10 Sekunden laufen.
  4. Drücke `BACK`, um den Player zu verlassen.
- **Erwartetes Verhalten:** Genau eine Wiedergabe startet (kein doppelter/hallender Ton, kein zweiter Player). Nach `BACK` kehrt Plexflix ruhig auf die Filmdetailseite zurück, Ton stoppt sofort.
- **BESTANDEN:** Genau eine saubere Wiedergabe ohne doppelten Ton; nach `BACK` sofortige Stille und Rückkehr auf die Detailseite.
- **NICHT BESTANDEN:** Doppelter/versetzter Ton, Flackern/Neustart einer zweiten Session, App-Absturz oder weiterlaufender Ton nach `BACK`.
- **Bei Fehler dokumentieren:** Zeitpunkt, ob Bild oder nur Ton doppelt lief, ob `BACK` noch reagierte, sowie optional den `logcat`-Auszug (Abschnitt 4).

#### HW-4.2 · `BACK` während `Wiedergabe wird vorbereitet …`
- **Durchführung:**
  1. Starte **Other Mommy** von der Detailseite mit `CENTER`.
  2. Sobald der Ladehinweis `Wiedergabe wird vorbereitet …` erscheint, drücke sofort `BACK`.
  3. Bleibe mindestens 10 Sekunden still auf der Detailseite und achte auf die Echo Studios.
- **Erwartetes Verhalten:** Der Ladevorgang wird abgebrochen, Plexflix kehrt sofort auf die Detailseite zurück, und es startet nachträglich **kein** Ton und **kein** unsichtbarer Hintergrund-Player.
- **BESTANDEN:** Sofortige Rückkehr zur Detailseite; innerhalb von 10 Sekunden weder Ton noch Fehlerdialog noch App-Absturz.
- **NICHT BESTANDEN:** Ton beginnt nach 1–5 Sekunden im Hintergrund zu spielen, App friert ein oder stürzt ab.
- **Bei Fehler dokumentieren:** Nach wie vielen Sekunden Ton einsetzte bzw. ob der Player noch steuerbar war, plus `logcat`-Auszug.

#### HW-4.3 · Drei schnelle Start-/Abbruchzyklen
- **Durchführung:**
  1. Starte **Other Mommy** mit `CENTER`, warte bis Bild und Ton ca. 3–5 Sekunden stabil laufen, verlasse den Player mit `BACK`.
  2. Starte innerhalb von 2 Sekunden erneut, lasse wieder 3–5 Sekunden laufen (spule im 3. Durchlauf zusätzlich einmal `+10 s` mit `DPAD_RIGHT`), verlasse mit `BACK`.
  3. Wiederhole einen dritten Durchlauf (3–5 Sekunden laufen lassen, dann `BACK`).
- **Erwartetes Verhalten:** Jeder der 3 Zyklen startet sauber mit Bild und Ton im korrekten Letterbox-Seitenverhältnis und beendet sich sofort ohne Verzögerung, Stottern oder Absturz.
- **BESTANDEN:** Alle 3 Durchläufe starten und beenden fehlerfrei; kein schwarzes Bild mit Ton, kein Hänger, kein Absturz.
- **NICHT BESTANDEN:** Schwarzes Bild bei laufendem Ton (Surface-Rebind-Fehler), Absturz, Hänger oder weiterlaufender Ton nach `BACK`.
- **Bei Fehler dokumentieren:** In welchem Durchlauf (1, 2 oder 3) der Fehler auftrat, sichtbarer Zustand auf dem TV, plus `logcat`-Auszug.

#### HW-4.4 · Kontrolle des Wiedergabefortschritts auf der Detailseite
- **Durchführung:**
  1. Direkt nach Abschluss von HW-4.3 bleibe auf der Filmdetailseite von **Other Mommy** (oder öffne sie erneut aus `Home` / `Weiterschauen`, ohne 2 Minuten zu warten).
  2. Vergleiche die Prozentanzeige am Button `Fortsetzen (XX%)` mit dem vor Testbeginn notierten Wert bzw. mit der im 3. Zyklus erreichten Position.
- **Erwartetes Verhalten:** Durch die gezielte Cache-Invalidierung nach `stopped` zeigt die Detailseite **unmittelbar** den aktualisierten Fortschritt an (kein veralteter Stand aus dem 120-s-Cache).
- **BESTANDEN:** Fortschritt auf der Detailseite (und in `Weiterschauen`) spiegelt den zuletzt erreichten Stand unmittelbar wider.
- **NICHT BESTANDEN:** Button zeigt weiterhin den alten Stand von vor den Tests (oder erst nach > 2 Minuten den neuen Stand).
- **Bei Fehler dokumentieren:** Wert vor Testbeginn, im Player zuletzt angezeigte Zeit, Wert auf der Detailseite direkt nach `BACK`.

#### HW-4.5 · Kontrolle auf verwaiste Plex-Sitzungen (read-only, ohne Token-Offenlegung)
- **Durchführung (sicheres Read-Only-Verfahren):**
  1. Prüfe ca. 5 Sekunden nach dem letzten `BACK` im bereits geöffneten **Plex Web Dashboard** (`http://192.168.250.69:32400/web` → *Aktivität / Dashboard* → *Wird gerade abgespielt*).
  2. Prüfe zusätzlich optional in Plexflix unter **Einstellungen → Entwicklerdiagnose** den Abschnitt `M6.2 · Playback-Modus & PMS-Session-Verifikation` (`Letzter Sync: stopped @ ...s`).
  3. Optional vom PC (rein lesend, ohne Token-/Keystore-Zugriff): `logcat`-Prüfung aus Abschnitt 4 auf `STOP_CLEANUP` und leeres `AndroidRuntime:E`.
- **Erwartetes Verhalten:** Im Plex Web Dashboard ist **keine aktive Sitzung** von Plexflix / Fire TV mehr sichtbar (`0` aktive Plexflix-Sessions); in der `Entwicklerdiagnose` steht als letzter Sync `stopped @ ...s`.
- **BESTANDEN:** Plex Web Dashboard zeigt `0` aktive Plexflix-Sitzungen; kein `AndroidRuntime:E`-Crash im Log.
- **NICHT BESTANDEN:** Eine oder mehrere Plexflix-Sitzungen bleiben nach > 10 Sekunden im Dashboard als *playing* oder *paused* hängen.
- **Bei Fehler dokumentieren:** Anzahl und Status (*playing*/*paused*) der verbliebenen Sitzungen im Dashboard sowie `Letzter Sync` aus der `Entwicklerdiagnose`.

---

### Ausfüllbare Ergebnismaske für HW-4 (zum Kopieren & Zurückmelden)

```markdown
## HW-4 Testergebnis – Fire TV Stick 4K Max (`192.168.250.104`)
- **Datum / Uhrzeit:**
- **Build:** `a4c1d57`
- **Testmedium:** Other Mommy (`ratingKey=180815`)
- **Ausgangswert Detailseite vor Test:** `Fortsetzen (___%)` / `Abspielen`

| Teiltest | Ergebnis | Beobachtung / Messwert |
| :--- | :--- | :--- |
| **HW-4.1 · Doppeltes CENTER** | BESTANDEN / NICHT BESTANDEN | |
| **HW-4.2 · BACK beim Laden** | BESTANDEN / NICHT BESTANDEN | |
| **HW-4.3 · 3× Start/Abbruch** | BESTANDEN / NICHT BESTANDEN | |
| **HW-4.4 · Fortschritt Detailseite** | BESTANDEN / NICHT BESTANDEN | Neuer Wert: `Fortsetzen (___%)` |
| **HW-4.5 · Keine verwaiste PMS-Session** | BESTANDEN / NICHT BESTANDEN | Aktive Sessions im Dashboard: `___` |

- **Gesamturteil HW-4:** BESTANDEN / NICHT BESTANDEN
- **Auffälligkeiten / Fehlerdetails (falls vorhanden):**
```

---

## 4. Optional: Diagnose-Log vom PC sichern

Nach den Tests kannst du optional vom PC aus die redigierten `PLEX_PLAYBACK`-Logs (ohne Tokens/Session-IDs) auslesen:
---

## 5. P0-Fixes, Finale Regression & 3-Minuten-Stabilitätstest (HEAD `d3e9aee`)

- **P0-Fix 1 (`65673d8`):** `SeriesDetailScreen` über `Episode.ratingKey` + `SeriesDetail.resolveHeroEpisodeRatingKey` an den produktiven `Routes.PLAYER` (`launchSingleTop = true`) angebunden (alter M3-Platzhalter `Routes.PLAYER_PREVIEW` entfernt).
- **P0-Fix 2 (`d3e9aee`):** `PlexPlaybackApi` liest `videoProfile`, `bitDepth`, `chromaSubsampling`; `PlaybackPlanner` erkennt auf MT8696 nicht hardware-dekodierbare Profile (`HEVC rext / 12-Bit / non-4:2:0` und `H.264 Hi10P`) und lenkt nur diese gezielt auf `TRANSCODE`, während kompatible Medien im `DIRECT_PLAY` bleiben.
- **Unit- & Integrationstests:** **`19` Testsuiten / `69` Tests bestanden / `0` fehlgeschlagen / `0` übersprungen**; `:app:assembleDebug` → **`BUILD SUCCESSFUL`**; `SECRET_OR_SESSIONID_LOG_HITS = 0`.
- **Fire-TV-Verifikation (`192.168.250.104:5555`, installierte APK `lastUpdateTime=2026-11-29 21:13:52` = `d3e9aee`):**
  - **Anime-Mediathek (vollständiger UI-Pfad `Sidebar → Anime → SeriesDetailScreen → Episode abspielen`):** ✅ *Attack on Titan – S01E01* (`ratingKey=12795`, `h264/high/8-bit/4:2:0 + ac3`) → **`DIRECT_PLAY`** (`OMX.MTK.VIDEO.DECODER.AVC` `1920×1080`, `AUDIO_TRACK encoding=5`, `STATE_READY`, `PMS_SESSION_CHECK: DIRECT_PLAY · Kein Transcoding`, `STOP_CLEANUP finalPosMs=7785`). Bestätigt: kein pauschales Anime-Transcoding.
  - **Normale Serien (direkt aus `SeriesDetailScreen`):** ✅ *Sweetpea* (`ratingKey=5843`, `h264/8-bit + eac3`) und *12 12 12 – S01E01* (`ratingKey=181892`) → **`DIRECT_PLAY · Kein Transcoding`**, `0` Fehler.
  - **Film-Kontrollfall:** ✅ *Other Mommy* (`ratingKey=180815`, `h264/8-bit + eac3`) → **`DIRECT_PLAY · Kein Transcoding`**, `0` Fehler.
  - **Dragon Ball Z Kai S01E100 (`ratingKey=13371`) – 3-Minuten-Langzeittest (`TRANSCODE`):** ✅ **`188.321 ms` (3 min 08 s) kontinuierliche, fehlerfreie Wiedergabe** (`hevc(rext,12-bit,4:2:0)` → `OMX.MTK.VIDEO.DECODER.AVC` `1280×720` + `c2.android.aac.decoder`, `PMS_SESSION_CHECK: TRANSCODE · Transcoding aktiv (Video: transcode/h264, Audio: transcode/aac)`, `0` Decoderfehler, `0` Abstürze, sauberes `STOP_CLEANUP`).
  - **Weitere DBZ-Kai-Stichproben (`13370` S01E99, `13272` S01E01):** ✅ Beide `TRANSCODE`, `STATE_READY`, `PMS_SESSION_CHECK: TRANSCODE`, sauberes `STOP_CLEANUP`.

---

## 6. M6.2 Nachbesserung: Startseiten-Aggregation, Mediathekenverwaltung & Anime-Fortschritt (Commit `13887cc`)

- **Umgesetzte Korrekturen (`13887cc`):**
  1. **Startseiten-Aggregation („Weiterschauen“):** `PlexMediaApi.fetchContinueWatching` aggregiert nun `/hubs/continueWatching/items` (gefiltert auf angepinnte Nicht-Musik-Sektionen) plus sektionsspezifische `/library/sections/{id}/onDeck`-Abrufe für jede angepinnte Nicht-Musik-Mediathek (inkl. `Anime` und beliebiger Nicht-Musik-Kategorien; Musik `artist`/`music` ist immer ausgeschlossen), dedupliziert nach `MediaItem.id` und sortiert nach `lastViewedAt` absteigend. `BrowseViewModel` reagiert direkt auf `sessionState`, `unpinnedLibraryIds` und `mediaRepository.progressVersion`.
  2. **Mediatheken verwalten (Einstellungen & Seitenleiste):** Lokale Persistenz von `unpinned_library_ids` in Jetpack DataStore (`SettingsRepositoryImpl`, ohne PMS-Änderung), Verwaltung direkt in `SettingsScreen` (`MEDIATHEKEN VERWALTEN`, Anpinnen/Entfernen pro Mediathek), sofortige Filterung in `PlezySidebar` (`MainActivity`) und in `PlexMediaRepositoryImpl.getContinueWatching()`.
  3. **Anime-/Serien-Detailseiten-Fortschritt:** Einheitliche Prozentberechnung `calculateProgressPercent(viewOffsetMs, durationMs)` in `:domain`; `PlexMediaApi.fetchSeriesDetail` übernimmt `viewOffset`, `duration` und `lastViewedAt` für jede Episode; `SeriesDetail.resolveHeroEpisode` priorisiert begonnene Episoden; `SeriesDetailScreenContent` zeigt `Fortsetzen (XX%)` im Hero-Button sowie `Fortsetzen (XX%)` + Fortschrittsbalken in `EpisodeRowCard`.
- **Unit- & Integrationstests:** **`20` Testsuiten / `77` Tests bestanden / `0` fehlgeschlagen / `0` übersprungen**; `:app:assembleDebug` → **`BUILD SUCCESSFUL`**.
- **Fire-TV-Verifikation (`192.168.250.104:5555`, installierte APK `lastUpdateTime=2026-11-29 21:39:42` = `13887cc`):**
  - **Startseite („Weiterschauen“ mit allen angepinnten Mediatheken):** ✅ Zeigt *Classroom of the Elite* (`S1 E1 · Noch 20 Min`, Anime), *Dragon Ball Z Kai* (`S1 E100 · Noch 18 Min`, Anime, `ratingKey=13371`), *Other Mommy* (`Noch 40 Min`, Film, `ratingKey=180815`) und *Sweetpea* (`S2 E1`, Serie) in korrekter Reihenfolge ohne Duplikate; `Musik` ist angepinnt, erscheint aber nicht unter „Weiterschauen“.
  - **Anime-Detailseiten-Fortschritt:** ✅ *Classroom of the Elite* zeigt Hero `Fortsetzen (13%)` und an `E01` `24 Min · 13% gesehen` / `Fortsetzen (13%)`; *Dragon Ball Z Kai* zeigt Hero `Fortsetzen (14%)` (Episode 100, `ratingKey=13371`).
  - **Mediathekenverwaltung (Entfernen & Wieder-Anpinnen von `Anime`):** ✅ Nach Entfernen in `Einstellungen` verschwindet `Anime` sofort aus der Seitenleiste (`4K`, `Filme`, `Serien`, `Musik` bleiben) und alle Anime-Einträge verschwinden sofort aus „Weiterschauen“ (*Other Mommy*, *Sweetpea*, *Liebe im Spektrum*, *Elle* bleiben); nach Wieder-Anpinnen erscheinen `Anime` und beide Anime-Titel sofort wieder.
  - **Stabilität & Sicherheit:** `CRASH_HITS=0`, `SECRET_OR_SESSIONID_LOG_HITS=0`.


