# M6.1 Abschluss- & Hardwarebericht – First Real Plex Playback

**Stand:** 2026-11-27  
**Zielhardware:** Amazon Fire TV Stick 4K Max 2nd Gen (`AFTKRT`, Fire OS 8.1.8.6 / Android 11 / API 30, `192.168.250.104`) + Amazon Home Theater (2 × Echo Studio)  
**Plex Media Server:** `192.168.250.69:32400` (`https://192-168-250-69.00000000000000000000000000000000.plex.direct:32400`)

---

## 1. Media3-Entscheidung (`ADR-002`)
- **Verwendete Version:** Upstream AndroidX Media3 **`1.5.1`** (`media3-exoplayer`, `media3-common`, `media3-datasource-okhttp`).
- **Bewertung gegen `amzn/media3-external-port`:** Upstream Media3 `1.5.1` spielt H.264 1080p hardwarebeschleunigt über `OMX.MTK.VIDEO.DECODER.AVC` auf `SurfaceView` sowie Dolby Digital Plus (`E-AC-3` 5.1, `ENCODING_E_AC3`) über Amazon Home Theater fehlerfrei ab. Es gibt aktuell keinen technischen Grund für den Amazon-Fork.
- **Bekannte Einschränkungen (bewusst für M6.2+ vorgemerkt):** DTS (`dca`) und TrueHD besitzen keinen nativen Decoder auf Fire TV / Echo Studio und müssen in M6.2 über den `DIRECT_STREAM`-Pfad vom PMS nach `E-AC-3`/AAC angepasst werden.

## 2. Implementierte Plex-Playback-Endpunkte (HTTPS-only, `X-Plex-Token` im Header)
- `GET /library/metadata/{ratingKey}` – Ermittlung von `Media`/`Part`-Metadaten, Codec-Profilen, Laufzeit und `viewOffset`
- `GET /video/:/transcode/universal/decision?directPlay=1&directStream=1&directStreamAudio=1&session=...` – offizielle Plex-Playback-Decision
- `GET {part.key}` (z. B. `/library/parts/.../file.mkv`) – Direct-Play-Stream über `OkHttpDataSource` (Token ausschließlich im HTTP-Header, nie in der URL)
- `GET /:/timeline?ratingKey=...&state={playing|paused|stopped}&time=...&duration=...` – Start, Pause, Resume, Seek, 10-s-Heartbeat und Stop-Fortschritt
- `GET /video/:/transcode/universal/ping` & `/stop` – Session-Lifecycle-Cleanup

## 3. Unit- & Integrationstests (Lokal, 13 Testsuiten / 41 Tests / 0 Fehler)
- `PlaybackPlannerTest` (4 Tests): Direct Play (H.264/AAC/SDR), Direct Stream (TrueHD/DTS), Transcode (VC-1), Dolby-Vision-Hinweis bei HDR10-TV.
- `PlexPlaybackApiTest` (2 Tests): MockWebServer HTTPS `HeldCertificate` für `/library/metadata/{id}`, `/video/:/transcode/universal/decision`, Header-Auth ohne Token in Stream-URL, `/:/timeline` sowie Klartext-HTTP-Block (`CleartextBlocked`).
- Alle 11 bestehenden Testsuiten (35 Tests) bleiben unverändert grün.

## 4. Echter Hardware-Nachweis auf Fire TV Stick 4K Max (`192.168.250.104`)

### Testlauf A – `Other Mommy` (`ratingKey=180815`, H.264 + E-AC-3 5.1, MKV)
- **Session:** `plexflix-sess-c0d5a13b-c93` (`mode=DIRECT_PLAY`, `decision=Direct Play`)
- **Resume aus Plex `viewOffset`:** `startMs=2350598` (~39:10)
- **Video-Decoder:** `OMX.MTK.VIDEO.DECODER.AVC` (`1920x870 · video/avc`, Hardware Direct Play auf `SurfaceView`)
- **Audioausgabe:** `AUDIO_FORMAT=6ch · audio/eac3`, `AUDIO_TRACK encoding=6 (ENCODING_E_AC3), sampleRate=48000, chConfig=252 (5.1)`
- **Steuerung:** Pause, Seek (`SEEK targetMs=2366302`), Resume und sauberer Stop ohne Abstürze nachgewiesen.

### Testlauf B – `#9` (`ratingKey=16862`, H.264 + DTS/`dca`, MKV)
- **Session:** `plexflix-sess-c84cf6c5-94a` (`mode=DIRECT_PLAY`, `codec=h264/dca/mkv`)
- **Video-Decoder:** `OMX.MTK.VIDEO.DECODER.AVC` (`1920x1080 · video/avc`), Pause, Seek (`15871 ms`), Stop-Cleanup (`finalPosMs=20128`) nachgewiesen.
- **Audio-Befund:** Bestätigt real die erwartete Hardware-Grenze (kein nativer DTS-Decoder → M6.2 Direct Stream Audio-Transcode).
