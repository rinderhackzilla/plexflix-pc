# M6.2 Hardening Abschlussbericht – Playback Reliability & Critical Fixes

**Stand:** 2026-11-29  
**Ausgangsbasis:** Unabhängiges M6.2-Review (`CONDITIONALLY RELEASE READY`)  
**Zielhardware:** Amazon Fire TV Stick 4K Max 2nd Gen (`AFTKRT`, Fire OS 8.1.8.6 / Android 11 / API 30, `192.168.250.104`) + Amazon Home Theater (2 × Echo Studio)  
**Plex Media Server:** `192.168.250.69:32400`

---

## 1. Bewertung der vier P1-Punkte

| Punkt | Ergebnis | Nachweis |
| :--- | :--- | :--- |
| **DTS/TrueHD** | **Behoben** | `PlexPlaybackBackendImpl` wertet `plan.mode` aus und startet über `PlexPlaybackApi` + Media3 HLS (`media3-exoplayer-hls 1.5.1`) einen echten PMS-`DIRECT_STREAM` (`/video/:/transcode/universal/start.m3u8` mit `directPlay=0`, `directStream=1`, `directStreamAudio=0`, `X-Plex-Client-Profile-Name`/`Extra` im Header). Schlägt die PMS-Decision fehl, wird keine stille Direct-Play-Wiedergabe gestartet, sondern eine klare Fehlermeldung angezeigt. **Live auf Fire TV 4K Max mit `#9` (`ratingKey=16862`, H.264/DTS) verifiziert:** Video bleibt unverändert (`OMX.MTK.VIDEO.DECODER.AVC`, `1920x1080`), Audio wird als 5.1 AAC (`6ch · audio/mp4a-latm`, `c2.android.aac.decoder`, `chConfig=252`) hörbar dekodiert. TrueHD nutzt denselben `DIRECT_STREAM`-Pfad (Unit-Test vorhanden; echter TrueHD-Titel auf Hardware noch gegenzuprüfen). |
| **PGS/VobSub** | **Behoben** | Text-only-Rendering ersetzt durch das offizielle Media3 **`SubtitleView`** (`androidx.media3:media3-ui:1.5.1`) deckungsgleich über der `aspectRatio(videoAspectRatio)`-Fläche. `PlexPlaybackSession.onCues` reicht die vollständige `List<Cue>` (Text-Cues **und** Bitmap-Cues inkl. Positionierung) weiter. Nicht unterstützte Spuren (`!isSupported`) sind im `TrackSelectionPanel` nicht mehr klickbar und eindeutig gekennzeichnet. **Verifiziert durch Build/Integration; Live-Test mit echter PGS- und VobSub-Datei auf Fire TV steht noch als Hardware-Abnahme aus.** |
| **Doppelte Player/Sessions** | **Behoben** | Neuer `PlaybackLoadCoordinator<S>` in `:playback` serialisiert `load`, `retry` und `stopAndRelease` mittels `loadJob` + atomarer `generation`. Doppelte Play-Eingaben während des Ladens sind idempotent; parallele Retries oder schnelles Verlassen brechen laufende Loads ab und geben ggf. noch erzeugte Sessions sofort frei. Zusätzlich schützt `key(activePlayer)` um `SurfaceView` gegen Surface-Rebind-Races bei Retry. **Durch 4 dedizierte Coroutine-Unit-Tests (`PlaybackLoadCoordinatorTest`) nachgewiesen.** |
| **Seek-/Progress-Flut** | **Behoben** | Neuer `SeekController` in `:playback` entkoppelt lokale Sofort-Vorschau (`scrubPreviewPositionMs`, 0 ms Latenz) von echten `ExoPlayer.seekTo(...)`- und Plex-`/:/timeline`-Aufrufen über `380 ms`-Debounce + sanfte Schrittweiten-Eskalation (`10 s → 30 s → 60 s`). Bei Pause, Play/Resume und Verlassen (`release()`) sorgt `flushPendingSeek()` / `currentPendingTargetMs` für 100 % Konsistenz zwischen Player und Plex. **Durch 4 Unit-Tests (`SeekControllerTest`) und live auf Fire TV 4K Max verifiziert:** 5 schnelle `DPAD_RIGHT`-Eingaben bei *Other Mommy* führten zu exakt **1** `SEEK targetMs=2750573` und **1** `AUDIO_TRACK`-Reinit. |

---

## 2. Zwei gezielte sekundäre Review-Befunde

1. **Diagnose zeigt möglicherweise fremde Session (`P2-2` / `P2-3`) – Behoben:**
   - `PlexPlaybackApi.fetchActiveServerSession` matcht jetzt **strikt** auf `item.ratingKey == ratingKey && item.player?.machineIdentifier.equals(clientIdentifier, ignoreCase = true)` (kein Fallback mehr auf andere Geräte oder nur `product`).
   - Fehlen `Part.decision` und `TranscodeSession`, wird ehrlich `verifiedMode = null` (`UNBEKANNT` / `nicht ermittelt`, ADR-010) gemeldet — live im Fire-TV-Log bestätigt.
2. **Detailseite zeigt veralteten Fortschritt (`P2-7`) – Behoben:**
   - `PlexMediaRepositoryImpl.invalidateProgressCaches(ratingKey)` invalidiert gezielt nur `itemCache` für diesen `ratingKey`, `seriesCache` und `cw:*` („Weiterschauen“), ohne andere Bibliotheks-Caches anzutasten.
   - `PlexPlaybackBackendImpl` ruft dies automatisch bei erfolgreichem `reportTimeline(..., state = "stopped", ...)` und `scrobble(...)` auf.

---

## 3. Architekturentscheidung ADR-004 (Analyse ohne eigenmächtigen Umbau)

**Aktueller Stand:** `PlexPlayerScreen` ist eine Compose-Route (`Routes.PLAYER`) innerhalb von `MainActivity`. ADR-004 beschreibt ursprünglich eine dedizierte `PlayerActivity`.

| Kriterium | Variante A: Compose-Route in `MainActivity` *(aktuell)* | Variante B: Dedizierte `PlayerActivity` *(ADR-004)* |
| :--- | :--- | :--- |
| **Display-Mode / 24p-Switching** | Möglich über `activity.window.attributes.preferredDisplayModeId` + `Surface.setFrameRate` (API 30+), erfordert aber manuelles Zurücksetzen beim Verlassen der Route. | Sauber isoliert auf Activity-Fensterlebenszyklus; Android setzt den Display-Mode beim Schließen der Activity zuverlässig zurück. |
| **HDMI-Mode-Switch & Compose-Recomposition** | Ein Display-Mode-Wechsel löst ggf. `Configuration`-Änderungen auf der gesamten App-Activity aus. | Konfigurationsänderungen bleiben strikt auf die `PlayerActivity` begrenzt; Browse-Backstack bleibt unberührt. |
| **Audio-/Video-Fokus & PIP/System-Events** | Teilt `onPause`/`onStop`/`WindowInsets`/`keepScreenOn` mit der Haupt-Activity. | Klare Systemgrenze (`launchMode="singleTop"`, eigenes Manifest-Config-Handling). |
| **Aufwand jetzt** | 0 (funktioniert für M6.2 stabil) | Mittel (Intent-Übergabe, eigenes Hilt-EntryPoint, Backstack-Übergang) |

**Empfehlung für PO-Entscheidung vor M6.3+ (Framerate-Switching):**
- Für **M6.2 / M6.3 (Direct Stream & Audio)** Variante A beibehalten (kein unnötiges Risiko).
- Sobald **24p / automatisches Framerate-Switching** umgesetzt wird, entweder **ADR-004 auf Variante A aktualisieren** (mit `Surface.setFrameRate` auf `SurfaceView`, da Fire OS 8 / Android 11 API 30 dies unterstützt) **oder** bewusst eine dedizierte `PlayerActivity` einführen.

---

## 4. Geänderte Module & Dateien

- **`gradle/libs.versions.toml`**: `androidx-media3-exoplayer-hls` (`1.5.1`), `androidx-media3-ui` (`1.5.1`)
- **`:integrations:plex`**: `PlexPlaybackApi.kt`, `PlexPlaybackApiTest.kt`
- **`:data`**: `PlexMediaRepositoryImpl.kt`, `PlexPlaybackBackendImpl.kt`
- **`:playback`**: `build.gradle.kts`, `SeekController.kt`, `PlaybackLoadCoordinator.kt`, `PlexPlaybackSession.kt`, `SeekControllerTest.kt`, `PlaybackLoadCoordinatorTest.kt`
- **`:features:player`**: `build.gradle.kts`, `PlexPlayerScreen.kt`
- **Dokumentation**: `docs/testing/08-m6-2-hardening-report.md`

---

## 5. Tests, Build & Verifikationsmatrix

- **Unit-Tests:** **`18` Testsuiten, `63` Tests, `0` Fehler, `0` übersprungen** (`:core:common:test :domain:test :integrations:plex:testDebugUnitTest :playback:testDebugUnitTest :data:testDebugUnitTest`).
- **Build-Status:** `:app:assembleDebug --no-daemon` → **`BUILD SUCCESSFUL`**.

| Prüfbereich | Unit-Tests (JVM) | Emulator | Echter PMS | Echter Fire TV 4K Max |
| :--- | :---: | :---: | :---: | :---: |
| `PlaybackPlanner` + HLS `DIRECT_STREAM`-Parameter | ✅ | — | ✅ (`#9` DTS) | ✅ (`#9`: H.264 + AAC 5.1) |
| TrueHD `DIRECT_STREAM` | ✅ | — | ⏳ (Testtitel nötig) | ⏳ |
| `SubtitleView` (Text + Bitmap PGS/VobSub) | — | — | ✅ (Text-Subs) | ⏳ (PGS/VobSub-Titel nötig) |
| `PlaybackLoadCoordinator` (Double-Play/Retry/Cancel) | ✅ (4 Tests) | — | — | ⏳ (manuell auf Remote) |
| `SeekController` (Debounce/Eskalation/Flush) | ✅ (4 Tests) | — | ✅ | ✅ (5× RIGHT → 1× SEEK) |
| Striktes Diagnose-Matching & ADR-010 `UNBEKANNT` | ✅ | — | ✅ | ✅ |
| Fortschritts-Cache-Invalidierung nach `stopped`/`scrobble` | — | — | ✅ | ⏳ (Detail-Reload prüfen) |

---

## 6. Bekannte Einschränkungen & empfohlener nächster Schritt

- **Offene Hardware-Stichproben:** TrueHD-Titel sowie echte PGS- und VobSub-Untertitel-Dateien auf dem Fire TV 4K Max gegenprüfen; schnelle manuelle Doppel-Play-/Abbruch-Eingaben mit der physischen Fernbedienung testen.
- **Verbleibende P2/P3-Punkte aus `review_m6_2.md` (bewusst außerhalb dieses Hardening-Scopes):** `ON_STOP`-Player-Release mit Wiederaufbau bei `ON_START` (`P2-1`), externe Sidecar-`.srt`-Untertitel (`P2-11`), MediaSession/Alexa (`P2-15`), Atmos-Label-Verifikation über `ENCODING_E_AC3_JOC` (`P2-10`), `stopped`→`scrobble`-Reihenfolge (`P2-6`).
- **Empfohlener nächster Schritt:** Unabhängiges Zweitreview (Opus) auf diesen gehärteten M6.2-Stand, anschließend gezielte Abnahme der offenen Hardware-Stichproben (TrueHD, PGS/VobSub) und Start von **M6.3** (automatischer Fallback bei Decoder-Fehlern + externe Untertitel + `ON_STOP`-Release).
