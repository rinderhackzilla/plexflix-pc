# Aktualisiertes Hardwareprofil & Geräte-Matrix – Plexflix

**Stand:** 2026-11-27 | **Primäres Entwicklungs- & Testgerät:** Amazon Fire TV Stick 4K Max (`FIRETV_4K_MAX`, ADB-IP `192.168.250.104`)  
**Server-Umgebung:** Plex Media Server und offizielle Plex-Clients werden vom Nutzer stets aktuell gehalten.

> **Product-Owner-Entscheidung (Checkpoint M2/M3):**
> Wir starten bewusst **ausschließlich** mit dem **Amazon Fire TV Stick 4K Max** als aktuellem Entwicklungs- und Testgerät. Die beiden weiteren *Amazon Fire TV Stick 4K* bleiben architektonisch als spätere Erweiterung vorgesehen (`ADR-013`), sind aber aktuell **kein Implementierungs- oder Testumfang**.
>
> **Verifikationsstatus:** Die nachfolgenden Daten für `FIRETV_4K_MAX` wurden am **2026-11-27** direkt per nicht-invasivem ADB-Lauf ([FIRETV_4K_MAX.md](../testing/inventory/FIRETV_4K_MAX.md)) ermittelt.

---

## 1. Primäre Zielhardware (aktueller Testumfang)

| Alias | Gerät | ADB-Endpunkt | Audio-Setup | Status |
| :--- | :--- | :--- | :--- | :--- |
| **`FIRETV_4K_MAX`** | Amazon Fire TV Stick 4K Max (**2nd Gen, 2023**) | `192.168.250.104:5555` | **Amazon Home Theater (2 × Echo Studio als Stereopaar)** | **Per ADB inventarisiert & App gestartet** |
| *`FIRETV_4K_01`* *(später)* | *Amazon Fire TV Stick 4K* | *—* | *TV-Lautsprecher* | *Spätere Erweiterung (außerhalb aktuellem Scope)* |
| *`FIRETV_4K_02`* *(später)* | *Amazon Fire TV Stick 4K* | *—* | *TV-Lautsprecher* | *Spätere Erweiterung (außerhalb aktuellem Scope)* |

---

## 2. Geräte-Matrix (`FIRETV_4K_MAX` – verifizierte ADB-Messwerte)

| Merkmal | `FIRETV_4K_MAX` (verifiziert via ADB am 2026-11-27) |
| :--- | :--- |
| **Modell (`ro.product.model`)** | **`AFTKRT`** (`karat`, `mt8696`, ABI `armeabi-v7a`) |
| **Hardwaregeneration** | **Fire TV Stick 4K Max (2nd Gen, 2023)** |
| **Fire-OS-Version (`ro.build.version.name`)** | **`Fire OS 8.1.8.6 (RS8186/3977)`** (Build `RS8186.3977N`) |
| **Android-Basis (`release` / `sdk`)** | **Android `11` (API-Level `30`)** |
| **Arbeitsspeicher (`MemTotal`)** | `1.710.032 kB` (~1,63 GiB nutzbarer RAM) |
| **Bildschirmauflösung & Bildraten (`wm size` / `dumpsys display`)** | Physisch `3840×2160` (UI-Override `1920×1080` @ `320 dpi`); unterstützte 4K-Modi: `23.976`, `24`, `25`, `29.97`, `30`, `50`, `59.94`, `60` Hz |
| **Verifizierte Hardware-Video-Decoder (`dumpsys media.player`)** | `OMX.MTK.VIDEO.DECODER.AVC` (H.264), `HEVC` (H.265), `AV1`, `VP9`, `VP8`, `MPEG2`, `MPEG4`, `H263` sowie Dolby-Vision-Decoder (`DVHE.STN`, `DVHE.STH`, `DVHE.DTR`, `DVAV.SER`, `DVAV1`) |
| **HDR-Fähigkeiten der aktuellen HDMI-Senke (`dumpsys display`)** | **`mSupportedHdrTypes=[2, 3, 4]` → HDR10 (`2`), HLG (`3`), HDR10+ (`4`).** **Wichtiger Befund:** Dolby Vision (`1`) wird vom aktuell angeschlossenen Display **nicht** gemeldet! |
| **Audio-Decoder & AudioFlinger-Befund (`dumpsys`)** | Dolby-Codec-2-Decoder vorhanden (`c2.dolby.ac3.decoder`, `c2.dolby.ac4.decoder`, `c2.dolby.eac3.decoder`), `AUDIO_FORMAT_E_AC3` (6-Kanal) und `avls_dolby_decode=multichannel` aktiv; Audio-Devices: `avls_out`, `remote_submix`, `hdmi_arc`, `hdmi`. Exakte Passthrough-Realität im Home-Theater-Betrieb durch **Media3-Hardware-Spike** zu prüfen |
| **Tatsächliche Audioausgabe** | **Amazon Home Theater mit 2 × Echo Studio (Stereopaar via WLAN)** |

---

## 3. Strikte Audio-Unterscheidung: Fire TV vs. Amazon Home Theater (2 × Echo Studio) vs. Plex Transcoding

| Ebene | Verifizierte / dokumentierte Einordnung | Bedeutung für `PlaybackPlanner` |
| :--- | :--- | :--- |
| **1. Vom Fire TV Stick 4K Max (`AFTKRT`) unterstützte Formate** | Hardware-/Codec2-Support für AC-3, **E-AC-3 (DD+)**, AC-4, AAC, FLAC, Opus, Vorbis, PCM (sowie laut Amazon-Spec HDMI-TrueHD-Passthrough auf `AFTKRT`). | Stick selbst hat starke Dekodier-Basis. |
| **2. Vom Amazon-Home-Theater-System (2 × Echo Studio) tatsächlich weitergegebene/wiedergegebene Formate** | Audio läuft per WLAN (`avls_out` / Home-Theater-Pipeline) an zwei Echo Studio. Offiziell unterstützt: **Dolby Digital Plus (`E-AC-3`)** und **Dolby Atmos über DD+ (`E-AC-3 JOC`)**. **Echo Studio dekodiert kein natives Dolby TrueHD oder DTS/DTS-HD.** | **Atmos-Zielpfad ist ausschließlich DD+ (`E-AC-3 JOC`).** Exaktes Verhalten von `AudioCapabilities` im Media3-Spike messen. |
| **3. Formate, die Plex ggf. transcodieren muss** | **Dolby TrueHD**, **DTS / DTS-HD MA / DTS:X** sowie **Dolby Vision Streams**, falls das aktuell angeschlossene Display wie gemessen nur `HDR10`/`HLG`/`HDR10+` (`[2, 3, 4]`) ohne Dolby Vision meldet (sofern kein sauberer HDR10-Base-Layer wie bei DV Profil 8.1 vorliegt). | `PlaybackPlanner` muss sowohl Display-`HdrCapabilities` (Senke!) als auch Echo-Studio-Audio-Senke auswerten, um Audio-Transcoding / Direct Stream sauber anzufordern. |
