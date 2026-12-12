# M6.2 Abschluss- & Hardwarebericht – Player Controls & Playback Experience

**Stand:** 2026-11-27  
**Zielhardware:** Amazon Fire TV Stick 4K Max 2nd Gen (`AFTKRT`, Fire OS 8.1.8.6 / Android 11 / API 30, `192.168.250.104`) + Amazon Home Theater (2 × Echo Studio)  
**Plex Media Server:** `192.168.250.69:32400` (`https://192-168-250-69.00000000000000000000000000000000.plex.direct:32400`)

---

## 1. Implementierte Funktionen

### Player-Overlay & D-Pad-Steuerung (`:features:player`)
- **Velvet-Gallery-Player-HUD:** Ruhige OLED-Oberfläche ohne technische Entwickler-Metriken im Nutzer-Overlay (Titel, optional Staffel-/Episoden-Kontext `SxxExx`, kompakte Medieninfo wie `1080p · Dolby Digital Plus`).
- **Interaktive Timeline:** Per `DPAD_UP` aus der Steuerungsleiste fokussierbar; `DPAD_LEFT`/`DPAD_RIGHT` spult kontrolliert (`-10 s` / `+10 s`), `CENTER` pausiert/fortsetzt, `DPAD_DOWN` führt direkt zurück auf Play/Pause. Anzeige von aktueller Zeit, Restzeit und Gesamtlaufzeit.
- **Auto-Hide & Direktsteuerung:** Automatisches Ausblenden nach 4,5 s Inaktivität während laufender Wiedergabe; bei ausgeblendetem Overlay funktionieren `CENTER` (Play/Pause), `LEFT`/`RIGHT` (`-10 s`/`+10 s`), `UP`/`DOWN` (Overlay zeigen) und Media-Tasten direkt.
- **Sauberes Zurück-Verhalten:** `BACK` schließt zuerst ein geöffnetes Audio-/Untertitel-Panel; ein weiteres `BACK` beendet den Player sauber und kehrt zur vorherigen Ansicht zurück.

### Fortschrittssynchronisation, Resume & Scrobble (`:playback`, `:integrations:plex`, `:data`)
- **`ResumePolicy`:** Neue Titel und Offsets `< 5 s` starten bei `0`; begonnene Titel setzen an der von Plex gelieferten `viewOffsetMs` fort; nahezu abgeschlossene Titel (`>= 90 %` oder `< 60 s` Restzeit bei Langfilmen) starten sinnvoll wieder bei `0`.
- **`PlaybackSyncController`:** Deduplizierte `/:/timeline`-Meldungen (`playing`, `paused`, `stopped`), 10-s-Heartbeat, atomarer Schutz gegen doppelte/verwaiste Session-Aufrufe nach `release()`.
- **Gesehen-Status (`GET /:/scrobble`):** Automatische einmalige Scrobble-Meldung an Plex bei `STATE_ENDED` oder beim Beenden ab `>= 90 %` Laufzeit.
- **Sicherheit:** Keine Tokens und keine Session-IDs mehr in `Log.*` oder `AppLogger`.

### Audio- & Untertitelauswahl (`:playback`, `:features:player`)
- **Echte Media3-Tracks (`PlaybackTrackMapper`):** Liest direkt `Player.Listener.onTracksChanged(Tracks)` für Audio (`C.TRACK_TYPE_AUDIO`) und Untertitel (`C.TRACK_TYPE_TEXT`) inklusive Sprache, Codec (`Dolby Digital Plus`, `Dolby Atmos (DD+)`, `AAC`, `DTS`, `SRT`, `WebVTT`, `ASS/SSA`, `PGS`), Kanalzahl (`2.0 Stereo`, `5.1`, `7.1`) und `isSupported`.
- **Live-Wechsel während der Wiedergabe:** Umschalten über `exoPlayer.trackSelectionParameters` (`TrackSelectionOverride`) sowie Deaktivieren von Untertiteln („Aus“).
- **Untertitel-Rendering:** Media3 `onCues(CueGroup)` wird als kontrastreiches Compose-Overlay direkt über dem `SurfaceView` gerendert und weicht nach oben aus, sobald das HUD sichtbar ist.

### Lifecycle, Fehlerbehandlung & PMS-Diagnose (`:domain`, `:integrations:plex`, `:playback`, `:data`, `:features:settings`)
- **Lifecycle-Schutz:** `LifecycleEventObserver` pausiert bei `ON_PAUSE`/`ON_STOP` sofort die Wiedergabe und meldet `paused` an Plex (keine Hintergrundwiedergabe, keine verwaisten Sessions).
- **Ende der Wiedergabe:** Eigenes Velvet-Gallery-Overlay „Wiedergabe beendet“ mit **Erneut abspielen** und **Zurück**.
- **Nutzerfreundliche Fehler (`PlaybackErrorMapper`):** Übersetzt Media3 `PlaybackException` und `AppError` in klare deutsche Hinweise ohne Stacktraces oder interne Codes im normalen UI.
- **Transparente PMS-Session-Verifikation (`GET /status/sessions`):** Liest die reale aktive Sitzung am PMS aus (Modus, Video-/Audio-Decision, Codecs, Transcoding ja/nein, Transcode-Grund) und stellt sie zusammen mit Media3-Decoder-Daten ausschließlich im separaten Bereich **`Entwicklerdiagnose`** (`SettingsScreen.kt`) bereit.

---

## 2. Geänderte Module & Dateien

- **`:domain`**: `PlaybackModels.kt`, `Repositories.kt`
- **`:integrations:plex`**: `PlexPlaybackApi.kt`, `PlexPlaybackApiTest.kt`
- **`:data`**: `PlexPlaybackBackendImpl.kt`
- **`:playback`**: `ResumePolicy.kt`, `PlaybackErrorMapper.kt`, `PlaybackTracks.kt`, `PlaybackSyncController.kt`, `PlexPlaybackSession.kt`, `ResumePolicyTest.kt`, `PlaybackSyncControllerTest.kt`, `PlaybackTrackMapperTest.kt`
- **`:features:player`**: `PlexPlayerScreen.kt`
- **`:features:settings`**: `SettingsScreen.kt`
- **Doku**: `DECISIONS.md`, `docs/testing/07-m6-2-player-controls-and-experience.md`

---

## 3. Tests & Build-Status

- **Gradle Unit-Tests:** `16` Testsuiten, **`54` Tests**, `0` Fehler, `0` übersprungen (`:core:common:test :domain:test :integrations:plex:testDebugUnitTest :playback:testDebugUnitTest :data:testDebugUnitTest`).
- **Build-Status:** `:app:assembleDebug --no-daemon` → **`BUILD SUCCESSFUL`** (Upstream Media3 `1.5.1` unverändert).

---

## 4. Tatsächlich verifizierter Playback-Modus (Fire TV Stick 4K Max + PMS)

Verifiziert live am realen PMS (`192.168.250.69:32400`) und Fire TV Stick 4K Max (`192.168.250.104`) mit *Other Mommy* (`ratingKey=180815`, MKV):

- **PMS `/status/sessions`-Befund:** `DIRECT_PLAY` · **Kein Transcoding** (`Video: directplay/h264`, `Audio: directplay/eac3`)
- **Media3 Video:** `OMX.MTK.VIDEO.DECODER.AVC` (`1920x870 · video/avc`) auf `SurfaceView`
- **Media3 Audio:** `6ch · audio/eac3`, `AUDIO_TRACK encoding=6 (ENCODING_E_AC3), sampleRate=48000, chConfig=252 (5.1)` über Amazon Home Theater
- **Tracks erkannt & live getestet:** `audio=1` (`Englisch · Dolby Digital Plus · 5.1`), `subtitles=3` (`Englisch · English (CC)` live aktiviert und als Compose-Untertitel über dem laufenden Video verifiziert)
- **Steuerung & Cleanup:** Resume aus Plex `viewOffset` (`2470367 ms`), D-Pad-Navigation auf Timeline + Seek (`2483795 ms`, `2542663 ms`), Audio-/Untertitel-Panel öffnen & per `BACK` schließen, sauberes Beenden per `BACK` (`STOP_CLEANUP ratingKey=180815 finalPosMs=2573645 ended=false`), `0` Abstürze, keine Tokens/Session-IDs im Log.

---

## 5. Testabdeckung (Fire TV vs. PC/Unit-Tests)

- **Auf echtem Fire TV Stick 4K Max getestet:** Echte Direct-Play-Wiedergabe, PMS `/status/sessions`-Verifikation, Resume aus Plex `viewOffset`, D-Pad-Navigation (HUD, Timeline-Seek, Audio-/Untertitel-Panel), Live-Audio- & Untertitel-Auswahl inkl. sichtbarem Untertitel-Rendering, `BACK`-Exit inkl. `STOP_CLEANUP`.
- **Per Unit-Tests & Compose-Previews am PC verifiziert:** `ResumePolicy` (Start bei 0, Resume, Neustart ab 90 % / < 60 s Restzeit), `PlaybackSyncController` (Deduplizierung, Scrobble bei Ende / >= 90 %, Transcode-Ping/Stop, Schutz gegen verwaiste Aufrufe), `PlaybackTrackMapper`, `PlaybackErrorMapper`, `PlexPlaybackApi` (HTTPS-Header-Auth, `/:/scrobble`, `/status/sessions` Direct Play & Direct Stream/Transcode).

---

## 6. Bekannte Einschränkungen & empfohlener nächster Schritt (M6.3)

- **Audio-Transcode / Direct Stream (`DTS` / `TrueHD`):** `PlaybackPlanner` und PMS-Diagnose erkennen `DIRECT_STREAM` bereits, der konkrete HLS/DASH-Transcode-Stream-Aufbau (`/video/:/transcode/universal/start.m3u8`) für nicht nativ dekodierbare Tonspuren (DTS/TrueHD auf Echo Studio) ist noch nicht aktiviert und ist der empfohlene nächste Schritt (**M6.3: Direct Stream & Fallback-Kette**).
- **Framerate-/Display-Mode-Switching (`ADR-004`):** Noch für M6.3+ vorgemerkt.
- **Serien-Komfort:** Automatische nächste Episode („Next Up“) sowie Skip-Intro-Marker können im Anschluss an M6.3 ergänzt werden.
