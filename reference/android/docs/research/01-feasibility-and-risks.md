# Technische Machbarkeitsanalyse & Risikomatrix – PLEX CINEMA

**Stand:** 2026-11-27 | **Meilenstein:** M1 (Phase 1)

---

## 1. Technische Machbarkeitsanalyse

### Gesamtbewertung: **Hochgradig machbar** (mit klar definierten Plattformgrenzen beim Fire TV Stick)

Ein nativer Kotlin-/Jetpack-Compose-for-TV-Client für Amazon Fire TV Stick 4K Max, der Plex Media Server und Seerr nahtlos vereint, ist technisch solide realisierbar. Alle notwendigen APIs auf Plex- und Seerr-Seite existieren, die Android-Build-Toolchain ist auf dem Entwicklungs-PC bereits weitgehend installiert, und das Zielgerät basiert auf Standard-Android (API 28 bei Gen 1 bzw. API 30 bei Gen 2) ohne Zwang zu Google Play Services.

### Bewertung nach Teilbereichen

| Teilbereich | Machbarkeit | Begründung & Randbedingungen |
| :--- | :--- | :--- |
| **Native UI (Compose for TV auf Fire OS)** | **Gut machbar** | `androidx.tv:tv-material` (`1.1.0+`) unterstützt `minSdk 28` (Fire OS 7 & 8) ohne GMS-Abhängigkeiten. D-Pad-Fokus, Carousels und 10-Foot-Layouts sind gut abbildbar; jedoch erfordert das **2-GB-RAM-Budget** des Sticks konsequentes Speichermanagement bei großen Backdrops/Postern. |
| **Plex-Integration (Bibliothek, Suche, Playback-Steuerung)** | **Gut machbar** | Authentifizierung (PIN-Flow), Server Discovery, Bibliotheken, Metadaten, Hubs/Continue Watching, Play Queues, Timeline-Reporting und Transcode-Decision-Endpunkte sind über `developer.plex.tv` bzw. etablierte PMS-Schnittstellen nutzbar. Einzelne Client-Profile-Details (`X-Plex-Client-Profile-Extra`) sind nur teilweise offiziell dokumentiert und müssen gegen den realen PMS verifiziert werden. |
| **Seerr-Integration (Discovery, Verfügbarkeit, Requests)** | **Sehr gut machbar** | Offizielle REST-API (`/api/v1/...`, `docs.seerr.dev`) bietet saubere Endpunkte für Suche, TMDB-Details, `mediaInfo.status` (inkl. `4k`), Request-Erstellung, Berechtigungen und Radarr/Sonarr-Status. |
| **Wiedergabe (HDR10, Dolby Vision, DD+ Atmos)** | **Gut machbar (mit Einschränkungen)** | Mit **AndroidX Media3** (ggf. ergänzt durch `amzn/media3-external-port`) lassen sich H.264, HEVC, AV1, HDR10, Dolby Vision (Profile 5 & 8) sowie Dolby Digital Plus inkl. Atmos (`E-AC-3 JOC`) zuverlässig abspielen. |
| **Wiedergabe (Blu-ray Remux: DV Profile 7, TrueHD, DTS-HD MA, ASS)** | **Eingeschränkt / Zielhardware-abhängig** | Auf Fire TV Stick 4K Max bestehen Plattformgrenzen: DV Profile 7 (Dual-Layer FEL) fällt unter Fire OS auf Base-Layer/HDR10 zurück; TrueHD-Passthrough ist erst ab **Gen 2 (`AFTKRT`)** offiziell unterstützt; DTS-HD MA/DTS:X fällt in Standard-Media3-Pipelines i. d. R. auf DTS Core oder Transcoding zurück; komplexe ASS/SSA-Untertitel verlieren im Media3-Standard-Decoder ihr Styling (Server-Burn-in oder später `libass` nötig). |
| **Sicherheit ohne Play Services** | **Gut machbar** | Token/API-Keys lassen sich lokal über Android Keystore + verschlüsselte DataStore-/Preferences-Speicherung schützen. LAN-HTTP erfordert gezielte `network_security_config.xml` (nur lokale/konfigurierte Hosts, kein globales `usesCleartextTraffic=true` für beliebige Domains). |

---

## 2. Risikomatrix

| ID | Risiko | Kategorie | Wahrscheinlichkeit | Auswirkung | Konkrete Gegenmaßnahmen |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **R-01** | **Unbekannte Fire-TV-Generation (`AFTKA` Gen 1 vs. `AFTKRT` Gen 2)** führt zu falschen Annahmen über API-Level (28 vs. 30) und TrueHD-Passthrough. | Hardware | Hoch (aktuell ungeklärt) | Hoch | Sofortige ADB-Abfrage (`ro.product.model`, `ro.build.version.sdk`, `dumpsys audio_flinger`) vor Phase 2/3; `minSdk 28` beibehalten. |
| **R-02** | **Audio-/Video-Signalweg begrenzt Wiedergabe** (z. B. TV ohne eARC, Soundbar ohne TrueHD/DTS, AV-Receiver ohne DV-Passthrough). | Hardware / Signalweg | Mittel | Hoch | Echte Sink-Capabilities per `AudioManager` / `ACTION_HDMI_AUDIO_PLUG` / `Display.HdrCapabilities` auslesen und sauber an Plex Universal Transcoder melden; vollständiges Diagnostics-Overlay bauen. |
| **R-03** | **Dolby Vision Profile 7 (FEL) & DTS-HD MA / TrueHD Remux-Probleme** führen zu Schwarzbild, Farbverfälschung oder Audio-Aussetzern. | Playback | Hoch (bei UHD-Remuxes) | Hoch | Profile-Erkennung vor Playback; saubere Fallback-Strategie (Transcode/Remux über PMS statt blindem Direct Play); auf Gen 1 kein TrueHD erzwingen. |
| **R-04** | **ASS/SSA-Untertitel** verlieren Styling/Positionierung im Standard-Media3-`SsaDecoder` oder erzwingen CPU-Transcoding (Burn-in) auf dem PMS. | Playback / Untertitel | Mittel | Mittel | Im MVP klaren Schalter vorsehen (Text-Extraktion vs. Server-Burn-in); optionale `libass`-Evaluation erst nach stabilem MVP (wegen CPU-Last auf MT8696 & Tunneled-Playback-Konflikten). |
| **R-05** | **2 GB RAM auf Fire TV Stick 4K Max** führen bei großen Backdrops, Postern und Compose-Listen zu Frame-Drops oder OutOfMemoryErrors. | Performance / Speicher | Mittel–Hoch | Hoch | Strikte Bildgrößen-Limits in Coil (`Size` passend zur TV-Kachel, Hardware-Bitmaps, begrenzter Memory-Cache), keine unskalierten 4K-Artworks in Listen, Lazy-Loading und Profilierung auf realer Hardware. |
| **R-06** | **Undokumentierte/instabile Plex-Schnittstellen** (z. B. `X-Plex-Client-Profile-Extra` BNF-Grammatik, abweichende PMS-Antworten zwischen Server-Versionen). | API / Integration | Mittel | Mittel | Plex-Client-Logik in `:integrations:plex` kapseln; API-Antworten direkt gegen die lokale PMS-Instanz des PO testen und defensiv parsen; alle genutzten Endpunkte im Repo dokumentieren. |
| **R-07** | **Workspace auf SMB-Netzlaufwerk (`V:\` = `\\example-host\example-share`)** verlangsamt Gradle-Builds stark, stört Kotlin-Daemon/File-Watching oder blockiert Symlinks/Locks. | Dev-Umgebung | Hoch | Mittel | Vor Phase 3 testen; falls Build-Zeiten/Locks stören, aktives Gradle-Arbeitsverzeichnis lokal auf `C:`/`D:`/`F:` halten und per Git sauber mit NAS/Remote synchronisieren. |
| **R-08** | **Unverschlüsseltes lokales HTTP** für Plex/Seerr ermöglicht Mitlesen von `X-Plex-Token` / `X-Api-Key` im LAN und erfordert Android-Ausnahmen. | Sicherheit | Mittel | Mittel | `network_security_config.xml` ausschließlich für private RFC-1918-Netze / spezifische Homelab-Hosts konfigurieren; HTTPS (`plex.direct` / Reverse Proxy) priorisieren, sobald verfügbar; Secrets niemals loggen oder committen. |
| **R-09** | **Fehlendes Android-TV-AVD & fehlende `PATH`/`ANDROID_HOME`-Konfiguration** verzögern lokale Tests vor Hardware-Deployment. | Dev-Umgebung | Sicher (Ist-Zustand) | Niedrig | Nach PO-Freigabe `ANDROID_HOME`, `platform-tools` im `PATH` und ein Android-TV-AVD (API 30) einrichten. |
| **R-10** | **Desktop-Prototyp vs. native TV-Implementierung** erzeugt doppelten Pflegeaufwand. | Projektmanagement | Mittel | Mittel | Desktop-Prototyp in Phase 3 strikt als UI-/UX-Testvehikel mit Mock-Daten abgrenzen (keine Business-Logik duplizieren) oder Compose Multiplatform wählen. |

---

## 3. Einordnung: Fakten, Annahmen, Fragen, Empfehlungen

- **Verifizierte Fakten:** Fire TV Stick 4K Max verfügt in beiden Generationen nur über 2 GB RAM; Gen 1 nutzt API 28 (ohne offizielles TrueHD-Passthrough), Gen 2 API 30 (mit offiziellem TrueHD-Passthrough); DV Profile 7 FEL wird unter Fire OS nicht nativ dual-layer-verarbeitet; Media3 `SsaDecoder` strippt komplexes ASS/SSA-Styling; `V:\` ist ein SMB-Netzlaufwerk.
- **Technische Annahmen:** Der lokale Plex Media Server verfügt über ausreichende Leistung für gelegentliches Audio-Transcoding oder Container-Remuxing (Direct Stream), falls TrueHD/DTS-HD oder DV Profile 7 angepasst werden müssen.
- **Noch ungeklärte Fragen:** Welche Rolle spielen UHD-Blu-ray-Remuxes (Profile 7, TrueHD, DTS-HD MA) und Anime/ASS-Untertitel in der realen Mediathek?
- **Empfohlene Entscheidungen:** Stabilität und fehlerfreie Wiedergabe vor Format-Experimenten priorisieren; Playback-Diagnostics von Anfang an mitbauen, um Direct Play / Direct Stream / Transcode objektiv nachzuweisen.
