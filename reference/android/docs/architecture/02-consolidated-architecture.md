# Konsolidierte Zielarchitektur – PLEX CINEMA (Post Opus Review 01)

**Stand:** 2026-11-27 | **Basis:** Phase-1-Recherche (Commit `403f596`) + `OPUS REVIEW 01` + Aktualisiertes 3-Geräte-Hardwareprofil  
**Status:** Konsolidiert – Fundament freigegeben; Playback, Plex-Transport & Seerr-Auth an explizite ADR-Gates gekoppelt.

---

## 1. Übernommene Empfehlungen aus Opus Review 01

Die folgenden zentralen Korrekturen und Vorgaben aus dem unabhängigen Architektur-Review werden **verbindlich übernommen**:

1. **Kompakter Modulschnitt (12 Gradle-Module statt 15+):**
   Reduktion auf `:app`, `:core:common`, `:core:designsystem`, `:domain`, `:data`, `:integrations:plex`, `:integrations:seerr`, `:playback`, `:features:browse`, `:features:discover`, `:features:player`, `:features:settings`. Die vom Product Owner geforderte Ordnerstruktur bleibt vollständig erhalten.
2. **Kein Room im MVP (`ADR-008`):**
   Der Plex Media Server (PMS) ist die Single Source of Truth für Fortschritt (`viewOffset`), Continue Watching und Watch-Status. Lokal gibt es im MVP ausschließlich In-Memory-Caches mit TTL, Coil-Disk-Cache für Artworks und DataStore für Einstellungen.
3. **Keine eigene Player-Abstraktionsschicht über Media3 (`ADR-002`):**
   `androidx.media3.common.Player` wird im `:features:player` direkt genutzt. Abstrahiert wird ausschließlich die **Plex-Wiedergabesitzung** (`PlaybackBackend`-Port in `:domain`, `PlexPlaybackSession` in `:playback`), sodass `:playback` nicht direkt von `:integrations:plex` abhängt.
4. **Hybride Playback-Decision-Strategie & Session-Lebenszyklus (`ADR-003`):**
   - `DeviceCapabilityProbe` prüft die realen Fähigkeiten von Gerät und HDMI-/Home-Theater-Senke.
   - `PlaybackPlanner` (reine, tabellengetrieben testbare Funktion) entscheidet für **Direct Play** lokal; nur bei Inkompatibilität geht es über die PMS-Universal-Decision in **Direct Stream / Transcoding**.
   - `PlexPlaybackSession` kapselt Zustandsmaschine, automatische **Fallback-Kette** (*Direct Play → Direct Stream → Transcode*), Transcode-Heartbeat (`ping`) und Abbau (`stop`) sowie `TimelineReporter`.
5. **Eigene `PlayerActivity` mit `SurfaceView` (`ADR-004`):**
   Notwendig für HDR10/Dolby Vision, Tunneling, Window-Display-Mode-/Framerate-Steuerung und saubere Speicherfreigabe (2 GB RAM) getrennt vom Compose-Navigationsbaum.
6. **Transportsicherheit & Header-Token (`ADR-005`):**
   - Bevorzugt `plex.direct`-HTTPS aus `/api/v2/resources` (sofern im LAN auflösbar).
   - Da `network_security_config.xml` keine CIDR-Bereiche unterstützt, wird die HTTP-LAN-Policy (`RFC 1918` / Link-Local / manuell bestätigte Hosts) über einen **OkHttp-`NetworkPolicyInterceptor`** durchgesetzt.
   - **Ein gemeinsamer OkHttp-Client** für Retrofit, Media3 (`OkHttpDataSource`) und Coil; Token ausschließlich über Header, plus **Query-Parameter-Redaction** in `SecretRedactor` (für ggf. servergenerierte Manifest-/Segment-URLs).
7. **Secret Storage ohne deprecated `security-crypto` (`ADR-006`):**
   Android Keystore AES-256-GCM + Jetpack DataStore in `:data` (bei Keystore-Invalidierung automatisches Bereinigen und Re-Login-Signal).
8. **Medienidentität `MediaRef` + `ExternalIds` (`ADR-009`):**
   Saubere Trennung von `MediaRef(serverId, ratingKey)` und `ExternalIds(tmdbId, tvdbId, imdbId)` in `:domain`, sowie Cache-Trennung nach `serverId` und `userId`.
9. **Compose for TV Bereinigung (`ADR-011`):**
   Keine deprecated `tv-foundation` Lazy-Layouts (`TvLazyRow`/`TvLazyColumn`), sondern Standard-Compose-Foundation `LazyRow`/`LazyColumn` in Kombination mit `androidx.tv:tv-material`.
10. **Nachgeschärfte Transparenz bei Phase-1-Aussagen (Befund K13):**
    Unbelegte Detailbehauptungen (exakte DV-Profilliste, `tv-material:1.1.0`-Kompatibilität, `/library/metadata/{ratingKey}/markers`-Details, HLS vs. DASH bei Direct Stream, konkrete Patches in `amzn/media3-external-port`) gelten bis zum Hardware-/PMS-Nachweis als *„zu verifizieren“*.

---

## 2. Abweichungen & projektspezifische Anpassungen

| Punkt | Opus-Vorschlag | Konsolidierte Entscheidung | Begründung |
| :--- | :--- | :--- | :--- |
| **`minSdk` (Multi-Device-Flotte)** | `minSdk 28` aus Gemini-Entwurf übernommen | **`minSdk = 25` (vorläufig)** (`ADR-013`) | Das aktualisierte Hardwareprofil umfasst **2 × Fire TV Stick 4K**. Sollte eines dieser Geräte eine 1. Generation (`AFTMM`, Fire OS 6 / Android 7.1 / **API 25**) sein, würde `minSdk 28` die Installation blockieren. Nach abgeschlossener ADB-Inventur aller 3 Geräte wird `minSdk` ggf. wieder auf `28` angehoben. |
| **`androidx.tv:tv-material` Version im M3-Start** | Aktuelle stabile Version prüfen (1.1.0 als unbelegt markiert) | Start mit **`1.0.0`**, Upgrade auf **`1.1.0`** nach Prüfung | Online-Release-Notes zeigen `1.1.0` (Mai 2026); `1.0.0` ist breit stabil mit Compose BOM `2025.02.00` und `minSdk 25` kompatibel. Upgrade erfolgt gezielt beim UI-Ausbau. |
| **Seerr-Auth (`ADR-007`)** | Plex-SSO als Standard, API-Key als Admin-Modus | **Beibehalten als `Proposed` (PO-Gate)** | Seerr-Integration wird strikt bis zur PO-Entscheidung zurückgestellt; im M3-Gerüst nur Mock-Repository. |

---

## 3. Zielarchitektur & Modulabhängigkeiten

```mermaid
flowchart TB
    APP[":app (MainActivity, NavHost, Hilt-Root)"]
    PA["PlayerActivity (später nach ADR-004: SurfaceView, Display-Mode)"]
    BROWSE[":features:browse"]
    DISC[":features:discover"]
    PLAYUI[":features:player"]
    SETT[":features:settings"]
    DS[":core:designsystem"]
    CM[":core:common"]
    DOM[":domain (reines Kotlin/JVM: MediaRef, Ports, Use Cases)"]
    DATA[":data (Repositories, SecureStore, NetworkPolicy, HttpClientFactory)"]
    PLX[":integrations:plex"]
    SRR[":integrations:seerr"]
    PB[":playback (CapabilityProbe, später Planner/Session/Media3)"]

    APP --> BROWSE & DISC & PLAYUI & SETT & DATA & PLX & SRR & PB
    APP -.-> PA
    BROWSE & DISC & SETT --> DOM & DS & CM
    PLAYUI --> DOM & DS & CM & PB
    DATA --> DOM & CM
    PLX & SRR --> DOM & CM
    PB --> DOM & CM
```

**Verbindliche Abhängigkeitsregeln:**
- `:domain` und `:core:common` sind **reines Kotlin/JVM** (keine Android-Framework-Imports).
- `:features:*` kennen **weder** `:data` noch `:integrations:plex` noch `:integrations:seerr`.
- `:playback` kennt **nicht** `:integrations:plex`, sondern kommuniziert nur über das `:domain`-Interface `PlaybackBackend`.
- Nur `:app` verdrahtet alle Schichten per Hilt.

---

## 4. Freigabestatus (Stand Start M2/M3)

| Bereich | Status | Bedingungen / Blocker |
| :--- | :--- | :--- |
| **M2 – 3 Designrichtungen & interaktiver Prototyp** | ✅ **Freigegeben** | Umsetzung auf PO-Designfreigabe warten |
| **M3 – Native Grundlagen** (12 Gradle-Module, Designsystem, Navigation, Fokus, Mocks, SecureStore, Redaction/Logger, Build/Deploy-Skripte) | ✅ **Freigegeben** | Strikte Einhaltung ohne Room & ohne Player-Abstraktion |
| **Plex-Integration (Read-Pfad & Auth)** | 🟡 **Gesperrt bis `ADR-005`** | Klärung `plex.direct`-Auflösung im Homelab-LAN |
| **Seerr-Integration** | ⛔ **Gesperrt bis `ADR-007`** | PO-Entscheidung: Plex-SSO vs. API-Key |
| **Playback Engine (Planner, Session, PlayerActivity)** | ⛔ **Gesperrt bis `ADR-003`, `ADR-004`, ADB-Inventur & Spike** | ADB-Inventur aller 3 Geräte + Hardware-Spike Media3 vs. Amazon-Port |
