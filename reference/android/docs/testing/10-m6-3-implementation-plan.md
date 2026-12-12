# M6.3 Implementierungsplan – Playback Lifecycle & Subtitle Extensions

**Status:** ✅ **Vollständig abgenommen** (AP1 `e5db963` · AP2 `990837b` · AP3 `76fc891` – manuelle PO-Abschlussprüfung für AP2 & AP3 bestanden; bekannte AP1-Hardwareeinschränkung dokumentiert)  
**Basis:** Commit `7ff277a` (`main`, M6.2 abgenommen) → Code-Stand `76fc891`  
**Verbindliche Grundlagen:** [ARCHITECTURE.md](../../ARCHITECTURE.md) · [PROJECT_GUIDELINES.md](../../PROJECT_GUIDELINES.md) · [TERMINOLOGY.md](../../TERMINOLOGY.md) · [ADR-Index](../decisions/0002-consolidated-adrs.md)

---

## 1. Scope & explizite Abgrenzung

### Bestandteile von M6.3
1. **Automatischer Fallback bei Decoder-Fehlern** (`DIRECT_PLAY → DIRECT_STREAM → TRANSCODE` unter Erhalt der aktuellen Wiedergabeposition)
2. **Unterstützung externer Sidecar-Untertitel** (`.srt`, `.vtt`, `.ass` aus Plex-`Stream`-Metadaten über `MediaItem.SubtitleConfiguration`)
3. **`ON_STOP`-Release und `ON_START`-Rebuild des Players** (saubere Speicher-/Decoder-Freigabe auf dem 1,63-GiB-Fire-TV im Hintergrund + nahtlose Fortsetzung bei Rückkehr)

### Ausdrücklich NICHT Bestandteil von M6.3 (spätere Meilensteine)
- MediaSession / Alexa-Sprachsteuerung / HDMI-CEC-Systemintegration
- Dolby-Atmos-Verifikation über `ENCODING_E_AC3_JOC`
- 24p-Framerate- / Display-Mode-Switching
- Umbau auf eine dedizierte `PlayerActivity` (bleibt bis zur PO-Entscheidung zu `ADR-004` unverändert)

---

## 2. Arbeitspaket 1 – Automatischer Fallback bei Decoder-Fehlern

### Technische Ausgangslage
- Aktuell meldet `PlexPlaybackSession.onPlayerError(PlaybackException)` jeden Decoder- oder Containerfehler sofort als Endfehler an das UI, ohne eine automatische Abstufung über den PMS zu versuchen.
- Die HLS-Session-Erstellung (`DIRECT_STREAM` und `TRANSCODE`) existiert seit M6.2 Hardening bereits in `PlexPlaybackApi.buildTranscodeOrDirectStreamSession`.

### Geplante Änderungen
- **Betroffene Module & Dateien:**
  - `:playback`: Neue kleine reine Logikklasse `PlaybackFallbackPolicy.kt` (entscheidet anhand `currentMode` + `PlaybackException.errorCode`, ob ein automatischer Fallback sinnvoll ist:
    - `DIRECT_PLAY` + `ERROR_CODE_AUDIO_TRACK_*` / Audio-Decoderfehler → `DIRECT_STREAM`
    - `DIRECT_PLAY` + `ERROR_CODE_DECODER_INIT_FAILED` / `DECODING_FAILED` / `PARSING_CONTAINER_*` → `DIRECT_STREAM`, danach maximal einmal `TRANSCODE`
    - `DIRECT_STREAM` + Video-Decoderfehler → `TRANSCODE`
    - Netzwerk-/Auth-Fehler (`ERROR_CODE_IO_*`) → **kein** Transcode-Fallback, sondern normale Fehlerkarte mit „Erneut versuchen“!
    - Maximal 1 Fallback pro Stufe (Schleifenschutz via `attemptedModes: Set<PlaybackMode>`))
  - `:playback`: `PlexPlaybackSession.kt` – Callback `onFallbackRequested(nextMode: PlaybackMode, resumePositionMs: Long, reason: String)` bei klassifiziertem Decoder-Fehler.
  - `:features:player`: `PlexPlayerScreen.kt` (`PlexPlayerViewModel`) – nutzt den bestehenden `PlaybackLoadCoordinator` (`forceReload = true`) mit `overrideMode = nextMode` und `overrideStartPositionMs = resumePositionMs`, sodass der alte Player sauber freigegeben wird, bevor der Fallback startet.
- **API-Änderungen:** Keine neuen Plex-Endpunkte nötig (nutzt bestehende `createPlaybackSession(..., mode, startPositionMs)`).
- **Risiken für bestehende Wiedergabe:**
  - Risiko einer Endlosschleife, wenn Transcoding ebenfalls scheitert → verhindert durch striktes `attemptedModes`-Set (max. `DIRECT_PLAY → DIRECT_STREAM → TRANSCODE`, danach klare Nutzer-Fehlermeldung).
  - Verlust der aktuellen Position beim Fallback → `resumePositionMs = max(exoPlayer.currentPosition, sessionInfo.startPositionMs)` wird übergeben.

---

## 3. Arbeitspaket 2 – Unterstützung externer Sidecar-Untertitel

### Technische Ausgangslage
- `PlexPlaybackApi.fetchPlayableMediaPart` parst derzeit nur `Video`-Streams (`streamType == 1`) aus `/library/metadata/{ratingKey}`.
- Externe Untertitel liefert Plex als `Part.Stream[]`-Einträge mit `streamType == 3`, `key = "/library/streams/{id}"`, `codec` (`srt`, `vtt`, `ass`, `ssa`), `languageCode`, `displayTitle`, `forced`, `selected`.
- Eingebettete Untertitel haben `key == null` (sie liegen im MKV/MP4-Container und werden bereits von Media3 erkannt).
- `Media3` unterstützt Sidecar-Untertitel nativ über `MediaItem.Builder().setSubtitleConfigurations(...)` in Kombination mit demselben `OkHttpDataSource.Factory` (inkl. `X-Plex-Token` im Header — keine Tokens in Untertitel-URLs!).

### Geplante Änderungen
- **Betroffene Module & Dateien:**
  - `:domain`: `PlaybackModels.kt` – neues Modell `PlexExternalSubtitle(id, key, codec, languageCode, displayTitle, isForced, isSelected)` + `externalSubtitles: List<PlexExternalSubtitle> = emptyList()` in `PlexMediaPartInfo`.
  - `:integrations:plex`: `PlexPlaybackApi.kt` – in `PlaybackStreamDto` die Felder `id`, `key`, `languageCode`, `forced` ergänzen; alle `streamType == 3` mit nicht-leerem `key` und textbasiertem Media3-kompatiblem Codec (`srt`, `vtt`, `ass`, `ssa`, `ttml`) in `PlexMediaPartInfo.externalSubtitles` mappen. Vollständige HTTPS-URLs (`$cleanBase$normalizedKey`) in `PlexPlaybackSessionInfo.externalSubtitleUrls` bereitstellen (Token bleibt ausschließlich im `OkHttpDataSource`-Header!).
  - `:playback`: `PlexPlaybackSession.kt` – bei `PlaybackMode.DIRECT_PLAY` die `externalSubtitles` als `Media3MediaItem.SubtitleConfiguration` an das `MediaItem` anhängen (`MimeTypes.APPLICATION_SUBRIP`, `TEXT_VTT`, `TEXT_SSA`, `APPLICATION_TTML`). Media3 integriert sie automatisch in `onTracksChanged` und rendert sie über das bestehende `SubtitleView`!
- **Besonderheit bei `DIRECT_STREAM` / `TRANSCODE` (HLS):**
  - Prüfen, ob Media3 `SubtitleConfiguration` sauber mit Plex-HLS (`start.m3u8`) synchronisiert (Zeitbasis/PTS-Offset!). Falls HLS-Sidecars bei einem PMS-Transcode zeitversetzt laufen, dokumentieren und in `PlexPlaybackSession` sauber handhaben (erst in Direct Play aktivieren oder PTS-Verhalten auf realem PMS verifizieren).
- **Risiken für bestehende Wiedergabe:**
  - Defekte/404-Sidecar-Datei darf niemals die Hauptwiedergabe abbrechen → Media3 lädt Sidecar-Tracks erst bei Auswahl bzw. toleriert Text-Track-Fehler; trotzdem mit defekter/fehlender Sidecar-URL per Test absichern.

---

## 4. Arbeitspaket 3 – `ON_STOP`-Release & `ON_START`-Rebuild des Players

### Technische Ausgangslage
- Aktuell pausiert `PlexPlayerScreen` bei `ON_PAUSE`/`ON_STOP` nur via `pauseForBackground()`, hält `ExoPlayer`, Hardware-Decoder (`OMX.MTK.*`) und OkHttp-Stream aber im Speicher.
- Auf dem Fire TV Stick 4K Max (`1,63 GiB` nutzbarer RAM) birgt das bei App-Wechsel (Home-Button → andere App) das Risiko eines LMK-Kills, bei dem keine `stopped`-Meldung mehr an den PMS gelangt.

### Geplante Änderungen
- **Betroffene Module & Dateien:**
  - `:features:player`: `PlexPlayerScreen.kt` (`PlexPlayerViewModel` + `LifecycleEventObserver`):
    - Bei `ON_PAUSE`: sofort pausieren (`pauseForBackground()`), sodass bei kurzen System-Overlays (z. B. Lautstärke/Fire-TV-Dialog) kein kompletter Rebuild nötig ist.
    - Bei `ON_STOP`: aktuelle Position (`lastKnownPositionMs`), aktive Audio-/Untertitel-Präferenz (Sprache/Index) und `wasPlayingBeforeStop` im ViewModel sichern, dann `loadCoordinator.stopAndRelease()` aufrufen (gibt `ExoPlayer`, `SurfaceView`-Bindung, Hardware-Decoder und PMS-Session sauber frei; sendet `stopped` an Plex!).
    - Bei `ON_START` (nach vorherigem `ON_STOP`-Release, sofern nicht `isEnded` und kein aktiver Fehler): automatischer Rebuild über `loadCoordinator.load(ratingKey, forceReload = true, overrideStartPositionMs = savedPositionMs)` im pausierten Zustand (`startPaused = true`) mit sichtbarem HUD, sodass der Nutzer bei Rückkehr in die App sofort an der exakten Position mit `CENTER` fortsetzen kann — ohne unerwartetes Losspielen!
  - `:playback`: `PlexPlaybackSession.kt` – optionaler Parameter `autoPlay: Boolean = true` in `start(autoPlay: Boolean = true)` (`exoPlayer.playWhenReady = autoPlay`).
- **Zusammenspiel mit `PlaybackLoadCoordinator`:**
  - `PlaybackLoadCoordinator` serialisiert bereits `stopAndRelease()` und `load(forceReload = true)`. Ein schneller `ON_STOP → ON_START`-Wechsel bricht damit garantiert jeden halbfertigen Zustand ab und verhindert doppelte Sessions.
- **Risiken für bestehende Wiedergabe:**
  - Doppeltes `stopAndRelease()` bei `ON_STOP` gefolgt von `onDispose` → bereits durch `AtomicBoolean` in `PlexPlaybackSession.release()` und `PlaybackLoadCoordinator.stopAndRelease()` idempotent abgesichert.
  - Verlorene Track-Auswahl nach `ON_START`-Rebuild → gewählte Audio-/Untertitel-Sprache im ViewModel merken und beim ersten `onTracksChanged` wiederherstellen.

---

## 5. Teststrategie für M6.3 (PC-First + Fire TV)

### Unit-Tests (JVM, `:playback` & `:integrations:plex`)
- `PlaybackFallbackPolicyTest`: Audio-Decoder-Fehler (`DIRECT_PLAY → DIRECT_STREAM`), Video-Decoder-Fehler (`DIRECT_PLAY → DIRECT_STREAM → TRANSCODE`), Netzwerkfehler (kein Fallback), Schleifenschutz (`attemptedModes`).
- `PlexPlaybackApiTest`: Parsing von `streamType == 3` mit `key` (`srt`/`vtt`/`ass`) vs. eingebetteten Untertiteln ohne `key`; Header-Auth ohne Token in Sidecar-URLs.
- `PlaybackLoadCoordinatorTest`: `ON_STOP`-Release während laufendem Load + sofortiges `ON_START`-Rebuild mit gespeicherter Position (0 Leaks, genau 1 Session).

### Fire-TV-Hardwaretests (Pflicht vor M6.3-Abnahme auf `192.168.250.104`)
1. **App-Wechsel (`HOME`-Taste) & Rückkehr:** Film abspielen → `KEYCODE_HOME` drücken → 10 s warten → prüfen, dass PMS **0 aktive Sessions** zeigt und RAM/Decoder freigegeben sind → Plexflix wieder öffnen → Player baut sich an exakter Position pausiert wieder auf → `CENTER` setzt Bild & Ton sauber fort.
2. **Externe Sidecar-`.srt`-Untertitel:** Film mit externer `.srt`-Datei neben der Videodatei abspielen → Untertitel-Panel zeigt externe Spur → Auswahl rendert Text scharf über `SubtitleView` → Deaktivieren blendet sofort aus.
3. **Automatischer Decoder-Fallback:** Fehler-Injection oder inkompatible Datei → prüft automatischen Wechsel ohne Absturz und unter Erhalt der Position + ehrliche Anzeige in der Entwicklerdiagnose.

---

## 6. M6.3 Verifikationsprotokoll (2026-11-29, Code-Stand `76fc891`)

### Automatisierte Unit- & Integrationstests (JVM / MockWebServer)
- **Befehl:** `.\gradlew.bat :core:common:test :domain:test :integrations:plex:testDebugUnitTest :playback:testDebugUnitTest :data:testDebugUnitTest :app:assembleDebug --no-daemon`
- **Ergebnis:** **`BUILD SUCCESSFUL`**, **`22` Testsuiten / `86` Tests bestanden / `0` fehlgeschlagen / `0` übersprungen**
  - `PlaybackFallbackPolicyTest` (5 Tests): Audio-Fallback, Video-/Decoder-Fallback (`DIRECT_PLAY → DIRECT_STREAM → TRANSCODE`), Container-Fallback, kein Fallback bei IO/Timeout/DRM, Schleifenschutz (`attemptedModes`).
  - `PlexPlaybackApiTest` + `SidecarSubtitleMapperTest` (3 neue Tests): Parsing externer `streamType == 3`-Spuren mit `key` (`srt`/`vtt`/`ass`/`ssa`/`ttml`), Ignorieren eingebetteter Spuren ohne `key`, HTTPS-Sidecar-URLs ohne Token im Query-String, Media3-MIME-Type-Mapping.
  - `PlaybackLoadCoordinatorTest` (+1 neuer Test): `ON_STOP`-Release während laufendem Load gefolgt von sofortigem `ON_START`-Rebuild (`0` Leaks, exakt `1` aktive Session an gespeicherter Position).

### Automatisierte Fire-TV-Hardwaretests (`192.168.250.104:5555`, APK `76fc891`, `lastUpdateTime=2026-11-29 22:04:13`)
1. **AP2 (Wechsel externe/aus/eingebettete Untertitel) mit *Other Mommy* (`ratingKey=180815`, `sidecars=1`):**
   - ✅ Im Untertitel-Panel sichtbar als **`Deutsch · Deutsch (Extern)`** neben 3 eingebetteten Spuren (`TRACKS audio=1 subtitles=4`).
   - ✅ Kompletter Wechselzyklus fehlerfrei automatisiert verifiziert: `SUBTITLE_SELECT Deutsch · Deutsch (Extern)` (`subsDisabled=false`) → `SUBTITLE_SELECT OFF` (`subsDisabled=true`) → `SUBTITLE_SELECT Englisch · English (CC)` (`subsDisabled=false`) → `SUBTITLE_SELECT Deutsch · Deutsch (Extern)` (`subsDisabled=false`); `0` Decoderfehler, `0` Player-Neustarts.
2. **AP3 (Vollständiger Lifecycle + Track-Wiederherstellung) mit *Other Mommy* (`ratingKey=180815`):**
   - ✅ Bei `KEYCODE_HOME`: `BACKGROUND_PAUSE posMs=3256439` → `ON_STOP_RELEASE ratingKey=180815 savedPosMs=3256451` → `STOP_CLEANUP ratingKey=180815 finalPosMs=3256451 ended=false`.
   - ✅ Bei Rückkehr (`ON_START`): `ON_START_REBUILD ratingKey=180815 resumePosMs=3256451 autoPlay=false` → `START ... startMs=3256451 autoPlay=false sidecars=1` → automatische Wiederherstellung **`SUBTITLE_SELECT Deutsch · Deutsch (Extern)`** (`subsDisabled=false`) → `STATE_READY pos=3256451ms` (exakt pausiert an gespeicherter Position).
   - ✅ Reguläres Beenden: sauberes `STOP_CLEANUP`, `0` doppelte Sessions.
3. **M6.2-Regression mit *Dragon Ball Z Kai S01E100* (`ratingKey=13371`):**
   - ✅ `TRANSCODE`, `OMX.MTK.VIDEO.DECODER.AVC`, `c2.android.aac.decoder`, `STATE_READY`, `PMS_SESSION_CHECK: TRANSCODE`, sauberes `STOP_CLEANUP`.
4. **Stabilität & Sicherheit:** `CRASH_HITS=0`, `SECRET_OR_SESSIONID_LOG_HITS=0`.

### Verbleibende manuelle Fernbedienungs-Abnahme (offen – nicht aus Logcat ableitbar)

1. **AP2 – Visuelle Sichtprüfung & Synchronität (*Other Mommy*, `ratingKey=180815`):**
   - Film starten → Untertitel-Panel öffnen → **`Deutsch · Deutsch (Extern)`** auswählen → Panel schließen.
   - Prüfen: Untertiteltext lesbar/scharf im Bild? Synchron zur gesprochenen Sprache?
   - Kurz auf **`Aus`** stellen (Text verschwindet sofort), dann auf **`Englisch · English (CC)`** und zurück auf **`Deutsch · Deutsch (Extern)`** wechseln → kein Flackern, kein Neustart.
2. **AP3 – Visuelle Lifecycle- & Dashboard-Prüfung (*Other Mommy*, `ratingKey=180815`):**
   - Bei aktiver Wiedergabe mit ausgewählter Untertitelspur **`HOME`** auf der Fire-TV-Fernbedienung drücken.
   - 5–10 s warten und im Plex Web Dashboard (`http://192.168.250.69:32400/web` → Aktivität) prüfen: **`0` aktive Plexflix-Sitzungen**.
   - Plexflix erneut öffnen → Player erscheint **pausiert** an derselben Stelle mit sichtbarem HUD und beibehaltener Untertitelspur; erst nach **`CENTER`** läuft die Wiedergabe weiter → danach mit **`BACK`** beenden und `0` aktive Sitzungen prüfen.
3. **AP1 – Hardware-Fallback:** Bleibt ausdrücklich als **Hardware-Einschränkung offen**, da auf dem lokalen PMS kein Testmedium vorliegt, das erst nach `PlaybackPlanner`-Freigabe zur Laufzeit im `DIRECT_PLAY` einen Decoderfehler auslöst (Unit-Tests decken alle 6 Policy-Eigenschaften vollständig ab).

```markdown
## M6.3 Manuelle Abschlussprüfung – Fire TV Stick 4K Max (APK `76fc891`)
- **AP2 Sichtprüfung & Synchronität (`Deutsch · Deutsch (Extern)` auf Other Mommy):** BESTANDEN / NICHT BESTANDEN
- **AP2 Wechsel Extern / Aus / Eingebettet:** BESTANDEN / NICHT BESTANDEN
- **AP3 `HOME` → 0 aktive Sessions im Plex Web Dashboard:** BESTANDEN / NICHT BESTANDEN
- **AP3 Rückkehr pausiert an exakter Position + Spur erhalten + Start erst nach `CENTER`:** BESTANDEN / NICHT BESTANDEN
- **Gesamturteil M6.3:** FREIGEGEBEN / NACHBESSERUNG NÖTIG
- **Notizen (optional):**
```
