# Medienanalyse & Fix – Dragon Ball Z Kai (12-Bit HEVC `rext` / Profile 4)

**Stand:** 2026-11-29 | **Testgerät:** Fire TV Stick 4K Max (`AFTKRT`, `192.168.250.104:5555`) | **PMS:** `192.168.250.69:32400`

---

## 1. Exakte Ursache bei S01E100 (`ratingKey=13371`) und geprüften DBZ-Kai-Episoden

Aus dem realen Fire-TV-Logcat (`MediaCodec` / `ACodec` / `MtkOmxVdecExV4L2`) sowie den aus Plex `/library/metadata/{ratingKey}` ausgelesenen Stream-Metadaten wurde die Ursache eindeutig identifiziert:

- **Reale PMS-Stream-Metadaten (`13272` S01E01, `13370` S01E99, `13371` S01E100):**
  - Container: `mkv`
  - Video: **`hevc`**, **`profile = rext`** (HEVC Profile 4 – Format Range Extensions), **`bitDepth = 12`**, **`chromaSubsampling = 4:2:0`**, `1280×720`
  - Audio: `aac` (2ch, 48 kHz)
  - Untertitel: 2 Spuren inkl. `PGS` Deutsch
- **Technischer Ablauf vor dem Fix:**
  1. `PlexPlaybackApi.fetchPlayableMediaPart` las `bitDepth` und `chromaSubsampling` nicht aus `Part.Stream`, und `PlaybackPlanner.plan` prüfte nur `videoCodec in {hevc}`, nicht das Video-Profil.
  2. Dadurch wählte `PlaybackPlanner` fälschlich **`DIRECT_PLAY`**.
  3. Media3 meldete `W CodecSpecificDataUtil: Unknown HEVC profile string: 4` und fütterte den 12-Bit-HEVC-`rext`-Stream an den MediaTek-Hardware-Decoder **`OMX.MTK.VIDEO.DECODER.HEVC`**.
  4. Der MT8696-Hardware-Decoder unterstützt für HEVC ausschließlich **Main (8-Bit 4:2:0)** und **Main 10 (10-Bit 4:2:0)** — **kein 12-Bit / Profile 4 (`rext`)**. Beim ersten Frame brach `MtkOmxVdecExV4L2` fatal ab (`set mFATALError`, `OMX_ErrorBadParameter 0x80001005`, `DecoderErrorFatal = 1` → `PlaybackException(ERROR_CODE_DECODING_FAILED)`).
- **Rolle von PGS:** **PGS ist nicht beteiligt.** Audio (`c2.android.aac.decoder`) lieferte seinen ersten Frame fehlerfrei; der Absturz trat im Video-Hardware-Decoder beim ersten 12-Bit-HEVC-Frame auf.
- **Kategorisierung:** Kombination aus **B (nicht unterstütztes Codec-Profil `hevc/rext/12-bit` auf MT8696)** und **F (`PlaybackPlanner` + `PlexPlaybackApi` berücksichtigten Profil/Bit-Tiefe/Chroma noch nicht)**. Kein Fehler der Quelldatei, kein PGS-Problem, kein allgemeines Anime-Problem.

---

## 2. Umgesetzter gezielter Fix (ohne pauschales Anime-Transcoding)

- **`domain/model/PlaybackModels.kt`:** `PlexMediaPartInfo` um `videoBitDepth: Int?` und `videoChromaSubsampling: String?` erweitert.
- **`integrations/plex/PlexPlaybackApi.kt`:** `PlaybackStreamDto` liest `profile`, `bitDepth` und `chromaSubsampling` aus dem Video-Stream (`streamType == 1`) in `PlexMediaPartInfo` ein.
- **`playback/PlaybackPlanner.kt`:** `checkUnsupportedVideoProfile(...)` prüft reale MT8696-Hardware-Grenzen:
  - HEVC: `rext` / Profile `4` / `4:2:2` / `4:4:4` / `> 10-Bit` → **`PlaybackMode.TRANSCODE`** (reguläres HEVC `Main` und `Main 10` 4:2:0 bleibt **`DIRECT_PLAY`**!).
  - H.264: `High 10` / `Hi10P` / `4:2:2` / `4:4:4` / `> 8-Bit` → **`PlaybackMode.TRANSCODE`** (reguläres H.264 8-Bit 4:2:0 bleibt **`DIRECT_PLAY`**!).
- **`playback/PlexPlaybackSession.kt`:** Loggt `profile`, `bit`, `chroma` in der redigierten `START`-Zeile (ohne Secrets).

---

## 3. Tests & Fire-TV-Verifikation (`192.168.250.104:5555`)

- **Unit- & Integrationstests:** **`19` Testsuiten / `69` Tests / `0` Fehler / `0` übersprungen** (inkl. 2 neuer Tests in `PlaybackPlannerTest`: HEVC `rext`/12-Bit vs. HEVC `main 10` 4:2:0, H.264 `high 10` Hi10P).
- **Build:** `:app:assembleDebug --no-daemon` → **`BUILD SUCCESSFUL`**.
- **Live auf Fire TV Stick 4K Max verifiziert:**

| RatingKey | Titel | PMS-Stream-Profil | Gewählter Modus | PMS-Verifikation (`/status/sessions`) | Ergebnis |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`13371`** | Dragon Ball Z Kai – Episode 100 (S01E100) | `hevc (rext, 12-bit, 4:2:0) / aac / mkv` | **`TRANSCODE`** | `TRANSCODE (Video: transcode/h264, Audio: transcode/aac)` | ✅ Stabil (8,2 s gelaufen, `OMX.MTK.VIDEO.DECODER.AVC`, `0` Fehler, `STOP_CLEANUP`) |
| **`13370`** | Dragon Ball Z Kai – Episode 99 (S01E99) | `hevc (rext, 12-bit, 4:2:0) / aac / mkv` | **`TRANSCODE`** | `TRANSCODE (Video: transcode/h264, Audio: transcode/aac)` | ✅ Stabil (6,1 s gelaufen, `0` Fehler, `STOP_CLEANUP`) |
| **`13272`** | Dragon Ball Z Kai – S01E01 | `hevc (rext, 12-bit, 4:2:0) / aac / mkv` | **`TRANSCODE`** | `TRANSCODE (Video: transcode/h264, Audio: transcode/aac)` | ✅ Stabil (6,2 s gelaufen, `0` Fehler, `STOP_CLEANUP`) |
| **`5843`** | Sweetpea (Kontrollfall Serie) | `h264 (high, 8-bit, 4:2:0) / eac3 / mkv` | **`DIRECT_PLAY`** | `DIRECT_PLAY · Kein Transcoding` | ✅ Keine Regression |
| **`180815`** | Other Mommy (Kontrollfall Film) | `h264 (high, 8-bit, 4:2:0) / eac3 / mkv` | **`DIRECT_PLAY`** | `DIRECT_PLAY · Kein Transcoding` | ✅ Keine Regression |

---

## 4. Offene Einschränkungen & M6.3-Hinweis
- **Vollständiger Episoden-Scan aller DBZ-Kai-Staffeln vom PC:** Vom PC aus war ohne `$env:PLEX_TOKEN` kein Direkt-Scan aller Episoden möglich; auf dem Fire TV wurden 4 Stichproben über die Serie (`S01E01` `13272`, `S01E99` `13370`, `S01E100` `13371`, `S01E101` `13372`) real geprüft — alle vier waren identisch `hevc/rext/12-bit/4:2:0`. Alle gleichartigen Episoden werden durch die Profilprüfung automatisch sauber per Transcode abgespielt; etwaige Standard-8/10-Bit-Episoden bleiben im Direct Play.
- **M6.3-Relevanz:** Für unerwartete, in Metadaten nicht vorab erkennbare Decoder-Fehler bleibt der geplante automatische Decoder-Fallback in **M6.3** (`10-m6-3-implementation-plan.md`) sinnvoll (weiterhin gesperrt bis zur PO-Freigabe).
