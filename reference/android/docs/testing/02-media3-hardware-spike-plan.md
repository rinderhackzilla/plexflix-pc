# Media3 Hardware-Spike-Plan – Plexflix (Fokus: Fire TV Stick 4K Max)

**Stand:** 2026-11-27 | **Zugehörige ADRs:** `ADR-002`, `ADR-003`, `ADR-004`  
**Primärgerät:** `FIRETV_4K_MAX` (`192.168.250.104`) mit **Amazon Home Theater (2 × Echo Studio Stereopaar)**

---

## 1. Ziel des Spikes

Vor der vollständigen Playback-Engine-Implementierung prüft ein minimaler, isolierter Media3-Test auf dem echten **Fire TV Stick 4K Max**:
1. **Upstream AndroidX Media3 vs. `amzn/media3-external-port`:** Reicht gepinntes Upstream Media3 oder gibt es auf dem 4K Max reproduzierbare Probleme bei `SurfaceView`, HDR/Dolby Vision, A/V-Sync oder Amazon Home Theater, die der Amazon-Port löst?
2. **Format- & Audioausgabe-Realität:** Welche Kombinationen laufen stabil in Hardware-Decoding und wie verhält sich die Audioausgabe über **Amazon Home Theater (2 × Echo Studio)**?

---

## 2. Mindest-Testmatrix (`FIRETV_4K_MAX`)

| Testfall | Clip / Merkmal | Upstream Media3 | `amzn/media3-external-port` | Audioausgabe (2 × Echo Studio) | Messwerte (Decoder / HDR / Dropped Frames) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **S-01** | **H.264** 1080p + **E-AC-3 5.1** (`Other Mommy`, `ratingKey=180815`, MKV Direct Play) | ✅ **Bestanden** (Media3 `1.5.1`) | Nicht nötig | ✅ `AUDIO_TRACK encoding=6 (E-AC-3), 48 kHz, 5.1` | `OMX.MTK.VIDEO.DECODER.AVC`, `1920×870`, Resume `2350598 ms`, Seek `2366302 ms` |
| **S-01b** | **H.264** 1080p + **DTS (`dca`)** (`#9`, `ratingKey=16862`, MKV Direct Play) | ✅ Video OK / ⚠️ kein DTS-Audio | — | ⚠️ Kein nativer DTS-Decoder (erwartet; Direct-Stream-Audio-Transcode in M6.2) | `OMX.MTK.VIDEO.DECODER.AVC`, `1920×1080`, Seek `15871 ms` |
| **S-02** | **HEVC / H.265** 4K SDR + DD (AC-3) | `⏳` | `⏳` | `⏳` | `⏳` |
| **S-03** | **HDR10** (HEVC Main 10) + **Dolby Digital Plus (`E-AC-3`)** | `⏳` | `⏳` | `⏳` | `⏳` |
| **S-04** | **Dolby Vision Profile 8** + DD+ | `⏳` | `⏳` | `⏳` | `⏳` |
| **S-05** | HEVC 4K HDR10/DV + **Dolby Digital Plus mit Atmos (`E-AC-3 JOC`)** | `⏳` | `⏳` | `⏳` | `⏳` |
| **S-06** | **TrueHD / DTS-Testclip** (Verifikation: Client-Verhalten vs. PMS-Audio-Transcode) | `⏳` | `⏳` | `⏳` | `⏳` |
| **S-07** | **HDR-/Framerate-Verhalten** (`SurfaceView`, 23.976 fps vs. 60 Hz, Moduswechsel) | `⏳` | `⏳` | `⏳` | `⏳` |

---

## 3. Abzubildende Architekturfälle (nach Spike / Gate-Freigabe in Phase 5)

Die spätere Implementierung von `PlaybackPlanner` + `PlexPlaybackSession` + `PlayerActivity` (`SurfaceView`) muss alle folgenden Fälle abdecken:

1. **Direct Play** (Original-Stream via `/library/parts/...`, unverändert)
2. **Direct Stream** (Video unangetastet, Container-Remux oder Audio-Transcode via PMS, z. B. TrueHD/DTS → E-AC-3/AAC bei Amazon Home Theater)
3. **Plex Transcoding** (vollständiges Video-/Audio-Transcoding bei inkompatiblen Profilen oder Bandbreitenlimit)
4. **Wechsel der Audio- und Untertitelspur** zur Laufzeit (inkl. Entscheidung, ob Untertitel nativ oder als Burn-in laufen)
5. **Abbruch und Wiederaufnahme einer Wiedergabesitzung** (sauberes Resume über `viewOffset`)
6. **Sauberes Beenden von Transcoding-Sessions** (`ping` während aktiver Session, `stop` bei Abbruch/Beenden, nach Verifikation gegen `developer.plex.tv`)
7. **Fallback zwischen den Wiedergabemodi** (automatischer Rückfall *Direct Play → Direct Stream → Transcode* bei Decoder-/Sink-Fehlern mit Übernahme der Position)
8. **Playback-Fortschritt** (`TimelineReporter` mit `playing`/`paused`/`stopped`, unabhängig vom Compose-UI-Lebenszyklus)
9. **HDR-/Framerate-Verhalten**, soweit vom Gerät und angeschlossenen TV im Spike bestätigt
