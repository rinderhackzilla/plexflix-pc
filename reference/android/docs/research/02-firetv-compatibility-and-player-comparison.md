# Fire TV Stick 4K Max Kompatibilitätsmatrix & Player-Technologievergleich

**Stand:** 2026-11-27 | **Meilenstein:** M1 (Phase 1)  
**Quellen:** Amazon Developer Documentation (Fire TV Device Specifications), AndroidX Media3 Documentation, `github.com/amzn/media3-external-port`, `github.com/amzn/exoplayer-amazon-port`.

---

## 1. Hardwaregenerationen: Amazon Fire TV Stick 4K Max

Da **Generation 1 (2021)** und **Generation 2 (2023)** sich bei Fire OS, API-Level und **insbesondere beim Audio-Passthrough** wesentlich unterscheiden, muss per ADB zunächst eindeutig bestimmt werden, welches Gerät vorliegt (Anleitung siehe [00-dev-environment-and-firetv-adb.md](00-dev-environment-and-firetv-adb.md)).

| Eigenschaft | 1st Gen (2021) | 2nd Gen (2023) | Bedeutung für PLEX CINEMA |
| :--- | :--- | :--- | :--- |
| **Build Model (`ro.product.model`)** | `AFTKA` | `AFTKRT` | Eindeutiges Erkennungsmerkmal per ADB |
| **Fire OS / Android Base** | Fire OS 7 (Android 9, **API 28**) | Fire OS 8 (Android 11, **API 30**) | `minSdk 28` deckt beide ab; API 30 bietet besseres Display-/Audio-Handling & TLS-Stack |
| **SoC / CPU** | MediaTek MT8696 (4× bis 1,8 GHz) | MediaTek MT8696T (4× bis 2,0 GHz) | Hardware-Video-Decoding vergleichbar; begrenztes CPU-Budget für Software-Aufgaben (`libass`) |
| **GPU** | IMG GE9215 | IMG GE9215 | Compose-Animationen sparsam & GPU-freundlich halten |
| **RAM** | **2 GB DDR4** | **2 GB RAM** | **Kritische Konstante:** Strenges Speicherbudget für Artworks, Cache und Player-Puffer |
| **Interner Speicher** | 8 GB | 16 GB | App-APK und Room-/Coil-Caches schlank halten |
| **WLAN** | Wi-Fi 6 (802.11ax) | Wi-Fi 6E (Tri-Band 802.11ax) | Beide schnell genug für hohe 4K-Bitraten bei sauberem Heimnetz |

---

## 2. Kompatibilitätsmatrix (Theoretische Specs vs. Praxis-Wiedergaberealität)

> **Wichtige Unterscheidung:** Der **vollständige Signalweg** lautet immer:  
> `Plex Media Server → (WLAN/LAN) → Fire TV Stick 4K Max → HDMI → (optional AVR/Soundbar) → Fernseher`  
> Fällt ein Glied in der Kette aus (z. B. TV ohne Dolby Vision oder Soundbar ohne DTS/TrueHD, fehlendes eARC), darf der Client nicht blind Direct Play erzwingen.

### A. Video & HDR

| Format / Codec | Theoretische Hardware-Spec (Amazon) | Praktische Realität auf Fire TV Stick 4K Max | Signalweg-Anforderung | Plex-Verhalten (Ziel) |
| :--- | :--- | :--- | :--- | :--- |
| **H.264 (AVC)** | Bis 4Kp60 / 1080p60 | Sehr stabil über Hardware-`MediaCodec` | Jeder HDMI-TV | **Direct Play** (MKV/MP4) oder **Direct Stream** (HLS) |
| **H.265 (HEVC) Main 10** | Bis 4Kp60, 10-Bit | Sehr stabil über Hardware-`MediaCodec` | 4K-TV für 4K-Ausgabe | **Direct Play** / **Direct Stream** |
| **AV1 Main Profile** | Bis 4Kp60, 10-Bit | Hardware-dekodiert auf Gen 1 & Gen 2 | Standard-HDMI | **Direct Play** / **Direct Stream** |
| **HDR10 / HDR10+ / HLG** | Auf Gen 1 & Gen 2 unterstützt | HDR10 & HLG sehr stabil; bei kombinierten Hybrid-Streams (DV + HDR10+) auf MT8696 gelegentlich Profil-Quirks | HDR10-fähiger TV (und AVR-HDMI-Passthrough) | **Direct Play**, wenn Senke HDR10 meldet |
| **Dolby Vision Profil 5 & 8 (Single Layer)** | Profile 4-MEL, 5, 8, 9, 10 gelistet | Läuft über Hardware-Decoder / Media3 zuverlässig, sofern Container sauber ist (MP4 / fMP4 / kompatibles MKV-Mapping) | DV-fähiger TV (und AVR) | **Direct Play** / **Direct Stream** |
| **Dolby Vision Profil 7 (UHD Blu-ray Dual-Layer FEL/MEL)** | **Nicht als vollständiges Dual-Layer-FEL unterstützt** | Fire OS verarbeitet kein natives Dual-Layer FEL. Je nach Datei/Player Fallback auf **HDR10-Base-Layer** oder Problem bei reinem FEL; Profil-8.1-Konvertierungen laufen deutlich zuverlässiger | DV-TV | **Defensiv behandeln:** Prüfen, ob HDR10-Fallback sauber greift oder Server-Remux/Transcode nötig ist |

### B. Audio (inkl. expliziter Unterscheidung Atmos über DD+ vs. TrueHD)

| Audioformat | Gen 1 (`AFTKA`) | Gen 2 (`AFTKRT`) | Signalweg-Anforderung | Praxis-Realität & Plex-Verhalten |
| :--- | :--- | :--- | :--- | :--- |
| **AAC / MP3 / FLAC / Opus / PCM** | Unterstützt | Unterstützt | Standard-TV / AVR | **Direct Play** (bei Mehrkanal-AAC oft Dekodierung zu LPCM oder AC3-Transcode je nach AVR/TV-EDID) |
| **Dolby Digital (AC-3) 5.1** | Unterstützt (Passthrough) | Unterstützt (Passthrough) | TV / Soundbar / AVR (auch über ARC/Optisch) | **Direct Play** über `AudioTrack` Passthrough |
| **Dolby Digital Plus (E-AC-3) 5.1 / 7.1** | Unterstützt (Passthrough) | Unterstützt (Passthrough) | HDMI-ARC/eARC oder direkt am AVR/Soundbar | **Direct Play**; sehr zuverlässig |
| **Dolby Atmos über DD+ (`E-AC-3 JOC`) / AC-4** | **Unterstützt** | **Unterstützt** | Atmos-fähige Soundbar/AVR (über eARC/ARC oder direkt in AVR) | **Streaming-Atmos-Standard.** Verlässlichster Atmos-Pfad in Media3 + Amazon-Erweiterung (`ENCODING_E_AC3_JOC`). **Direct Play** |
| **Dolby TrueHD (Lossless) & Atmos über TrueHD** | **Kein offizielles Passthrough** | **Offizielles Passthrough hinzugekommen** | Zwingend **eARC** (falls Stick am TV steckt) oder **Stick direkt am AVR/Soundbar** | **Wichtigste Gen-1/Gen-2-Differenz!** Auf Gen 1 oder ohne eARC muss PMS nach E-AC-3/AAC transkodieren; selbst auf Gen 2 ist die `AudioTrack`-Konfiguration in Media3 sorgfältig auf realer Hardware zu testen (Direct Play vs. LPCM-Downmix-Gefahr) |
| **DTS (5.1 Lossy Core)** | Passthrough (eingeschränkt) | Passthrough (Basic Profile) | DTS-fähige Senke (viele TVs leiten DTS **nicht** per ARC/eARC durch!) | Oft nur stabil, wenn Stick direkt im AVR steckt; sonst Server-Transcode auf AC3/E-AC-3 |
| **DTS-HD MA / DTS:X (Lossless)** | Nicht voll passthrough-fähig | **Eingeschränkt** (in Standard-Android/Media3-Apps i. d. R. Drop auf DTS Core oder Transcode) | DTS-HD/X-AVR direkt via HDMI | Standard-Media3 liefert hier meist kein volles DTS-HD MA Passthrough (im Gegensatz zu spezialisierten Kodi-IEC-Wrappers). **Realistisch:** DTS Core oder Server-Audio-Transcode |

### C. Untertitel

| Format | Typ | Native Media3-Fähigkeit | Auswirkungen auf Plex & Fire TV |
| :--- | :--- | :--- | :--- |
| **SRT / WebVTT** | Textbasiert | Voll nativ unterstützt | **Direct Play** (kein Server-Transcoding nötig) |
| **PGS (Blu-ray) / VobSub (DVD)** | Bitmap-basiert | Basis-Rendering möglich, jedoch Synchronisations-/Overlay-Verhalten testen | In Plex je nach Client-Capability Direct Play (als Overlay) oder Burn-in-Transcode bei Problemen |
| **ASS / SSA** | Gestylter Text (Anime/Fansubs) | Media3 `SsaDecoder` **strippt komplexes Styling, Positionierung, Animationen & Schriften** | **Zielkonflikt:** Entweder plain-text-Darstellung / Server-Video-Transcoding (Burn-in, hohe PMS-CPU-Last) **oder** spätere `libass`-JNI-Integration (CPU-Last auf MT8696 + Risiko mit Tunneled Playback bei 4K DV/HDR) |

---

## 3. Player-Technologievergleich

| Kriterium | **AndroidX Media3 (`androidx.media3`)** | **Amazon Media3 Port (`amzn/media3-external-port`)** | **Legacy Amazon ExoPlayer (`amzn/exoplayer-amazon-port`)** | **Android `MediaPlayer`** | **libVLC (VLC Android)** | **mpv-android** |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Status / Wartung** | Aktiv (Google Standard) | Aktiv auf Hauptbranch (Fire-TV-Patches auf Media3-Basis) | **Veraltet (v2.18.7, ExoPlayer v2 deprecated)** | Plattform-API (sehr statisch) | Aktiv | Aktiv (Desktop-Port) |
| **Hardware-Decoding (`MediaCodec`)** | Exzellent | Exzellent (inkl. Fire-OS-Quirk-Fixes) | Gut, aber veraltet | Basis | Gut, aber Wrapper | Teilweise (`mediacodec-copy` / Surface-Limits) |
| **HDR10 & Dolby Vision (P5/P8)** | **Sehr gut** (natives Profile-Handling) | **Sehr gut** (inkl. Fire-TV-VSYNC-/Surface-Fixes) | Gut (veralteter Stand) | Eingeschränkt / unkontrollierbar | **Mittel** (containerabhängig, fällt oft auf HDR10 zurück) | **Schlecht** (kein natives DV-Metadata-Handoff, Tone-Mapping) |
| **DD+ & Atmos (`E-AC-3 JOC`)** | Gut (viele Amazon-Fixes bereits in Upstream) | **Sehr gut** (spezielle Fire-OS-AudioSink-/Latenz-Patches) | Gut | Begrenzt | **Inkonsistent** (oft PCM statt Atmos-Flag) | **Schlecht** auf Fire OS (oft 2.0/Multi-PCM) |
| **TrueHD / DTS-HD** | Abhängig von `AudioCapabilities` / Fire OS Gen 2 | Wie Media3 + Fire-TV-Audio-Workarounds | Eingeschränkt | Nein | Teils IEC-Wrapper, aber instabil bei DV | Eingeschränkt auf Fire OS |
| **ASS / SSA** | Nur Plain-Text (`SsaDecoder`) | Wie Media3 | Nur Plain-Text | Nein | **Gut (`libass` eingebaut)** | **Exzellent (`libass` eingebaut)** |
| **Netzwerkstreaming & Buffering** | Exzellent (OkHttp/Cronet-DataSource, feine BufferControl) | Exzellent | Gut | Grob / kaum Diagnose | Gut | Gut |
| **Speicherverbrauch (2 GB RAM)** | **Niedrig–Mittel** (gut steuerbar) | **Niedrig–Mittel** | Mittel | Niedrig | Höher (C/C++-Native-Libs) | Höher (Desktop-Engine) |
| **Diagnostics-Tiefe (Codec, Bitrate, Dropped Frames, Audio-Sink)** | **Exzellent** (`AnalyticsListener`, `DecoderCounters`, `Format`) | **Exzellent** | Gut | Sehr gering | Mittel | Mittel |
| **Bewertung für PLEX CINEMA** | **Empfohlene Basis** | **Empfohlen zur Evaluierung/Integration auf echter Hardware** | **Ablehnen** (deprecated) | **Ablehnen** | **Nicht empfohlen als Primärplayer** | **Nicht empfohlen als Primärplayer** |

---

## 4. Empfehlung für die Playback-Strategie

1. **Primär-Engine:** **AndroidX Media3** hinter einer klaren `:playback`-Interface-Schicht.
2. **Amazon-Port-Evaluierung (`amzn/media3-external-port`):** Sobald das konkrete Fire-TV-Modell (`AFTKA` vs. `AFTKRT`) per ADB feststeht, prüfen wir gezielt, ob aktuelle Upstream-Media3-Versionen bereits alle benötigten Fire-OS-Workarounds enthalten oder ob `amzn/media3-external-port` (oder gezielte AudioSink-/Renderer-Patches daraus) eingebunden wird.
3. **Warum nicht libVLC / mpv-android?** Auf dem Fire TV Stick 4K Max sind **Dolby Vision** und **Dolby Atmos (DD+)** verbindliche Projektziele. Genau dort verlieren `mpv-android` und `libvlc` gegenüber Media3 massiv an Zuverlässigkeit.
4. **ASS/SSA pragmatisch lösen:** Im MVP über saubere Text-Extraktion oder gezieltes PMS-Transcoding (`subtitles=burn` als Option); in einer späteren Ausbaustufe kann bei Bedarf ein optionaler `libass`-Renderer evaluiert werden.
