# Architekturvorschlag – PLEX CINEMA

**Stand:** 2026-11-27 | **Meilenstein:** M1 (Phase 1)  
**Status:** Vorschlag zur Freigabe durch den Product Owner (noch keine Implementierung)

---

## 1. Architekturgrundsätze

1. **Keine Google-Play-Abhängigkeiten:** Keinerlei GMS-Bibliotheken (`com.google.android.gms.*`), kein Firebase, keine Play-Billing- oder Play-Services-Auth-Abhängigkeiten — volle Lauffähigkeit auf Fire OS 7 & 8.
2. **Strikte Schichtentrennung & Modul-Grenzen:** UI weiß nichts über Plex-XML/JSON-Eigenheiten oder Seerr-REST-Details; Player-Engine ist hinter stabilen Domain-Schnittstellen gekapselt.
3. **Ressourcensparsamkeit (2 GB RAM):** Alle Caches, Bildlade-Pipelines und Media3-Buffer sind auf den Fire TV Stick 4K Max ausgelegt.
4. **Single-Source-of-Truth für Playback Diagnostics:** Jede Anzeige im Diagnostics-Menü stammt direkt aus realen Messwerten (`Media3 AnalyticsListener`, `DecoderCounters`, `AudioCapabilities`, Plex-Session/Decision-Antworten) — keine geschätzten oder erfundenen Werte.

---

## 2. Modulare Zielstruktur

```mermaid
flowchart TB
    subgraph Presentation["Presentation Layer (:app, :features:*)"]
        UI["Compose for TV (androidx.tv:tv-material)\nHome, Library, Detail, Search, Seerr Discovery,\nRequests, Player UI, Settings, Profiles"]
    end

    subgraph Domain["Domain Layer (:domain)"]
        UC["Use Cases & Unified Media Models\n(UnifiedSearchUseCase, ResolvePlaybackUseCase,\nRequestMediaUseCase, SyncTimelineUseCase)"]
    end

    subgraph Data["Data & Config Layer (:data, :core:*)"]
        REPO["Repositories + Room Cache\n(MediaCache, ContinueWatching, Profiles)"]
        CFG["Configuration & Security (:core:config, :core:security)\nDataStore + Android Keystore (Tokens/API-Keys)"]
        DIAG["Diagnostics (:core:diagnostics)\nPlayback-Telemetrie, Netzwerk-Health, Logs (ohne Secrets!)"]
    end

    subgraph Integrations["Integration Layer (:integrations:*)"]
        PLEX["Plex Integration (:integrations:plex)\nPIN Auth, Discovery, Libraries, Hubs,\nTranscode Decision, Timeline, Markers"]
        SEERR["Seerr Integration (:integrations:seerr)\nSearch, Discover, Movie/TV Status,\nRequests, Permissions, Radarr/Sonarr Status"]
    end

    subgraph Playback["Playback Engine (:playback)"]
        M3["Media3 ExoPlayer (+ optional amzn/media3-external-port)\nAudioCapabilities Probe, HDR/DV Check,\nTrack Selection, Subtitle Sync, Analytics"]
    end

    UI --> UC
    UC --> REPO
    UC --> PLEX
    UC --> SEERR
    UC --> M3
    UI --> M3
    UI --> DIAG
    PLEX --> CFG
    SEERR --> CFG
    M3 --> DIAG
    REPO --> CFG
```

### Vorgesehene Ordner- / Gradle-Modulstruktur (gemäß Vorgabe Abschnitt 12)
- `/app` — Android Application Entry Point, DI-Root (`HiltAndroidApp`), Navigation-Host, TV-Launcher-Intent
- `/core` — Querschnitt: `:core:model`, `:core:network` (OkHttp, Auth-Interceptoren, LAN-SSL-Handling), `:core:security` (Android Keystore Verschlüsselung), `:core:config` (DataStore), `:core:ui` (TV-Theme, Fokus-Komponenten), `:core:diagnostics`
- `/domain` — Plattformunabhängige Kotlin-Domain-Modelle & Use Cases (Plex + Seerr Vereinheitlichung)
- `/data` — Repositories, Room-Datenbank (Metadaten-/Artwork-Index-Cache, Watch-Status-Puffer)
- `/features` — Feature-Module: `home`, `library`, `detail`, `search`, `discovery`, `requests`, `player`, `settings`, `profiles`
- `/playback` — Gekapselte Media3-Engine, Capability-Probing, Plex-Decision-Adapter, Timeline-Reporter, Diagnostics-Collector
- `/integrations` — `:integrations:plex` und `:integrations:seerr` (jeweils eigene DTOs, Retrofit-APIs, Mapper)

---

## 3. Bewertung des vorgeschlagenen Technologie-Stacks für Fire TV

| Technologie | Eignung für Fire TV (API 28 & 30, ohne GMS) | Begründung & Besonderheiten |
| :--- | :--- | :--- |
| **Kotlin (2.x)** | **Optimal** | Typsicher, Coroutines-nativ, Standard für Android & Compose |
| **Jetpack Compose + Compose for TV (`androidx.tv:tv-material:1.1.0+`)** | **Gut geeignet (mit Disziplin)** | Unterstützt `minSdk 28` (Fire OS 7) und `30` (Fire OS 8) nativ. **Hinweis API 28:** Erweiterte Glow-/Schatten-Indikatoren und schnelle LazyRow-Scrolls müssen auf realem Fire TV getestet werden; Fokus-Ketten (`FocusRequester`) und Back-Handling (`OnBackPressedDispatcher`) sauber testen. |
| **AndroidX Media3 (`+ ggf. amzn/media3-external-port`)** | **Optimal** | Einzige Engine mit zuverlässigem HDR10/Dolby-Vision- und DD+-Atmos-Pfad auf Fire TV; keine GMS-Pflicht. |
| **Retrofit + OkHttp + `kotlinx.serialization`** | **Optimal** | Schlank, deterministisch, kein Reflection-Overhead auf 2-GB-Stick (im Vergleich zu schwereren JSON-Mappers). OkHttp liefert sauberen Interceptor-Hook für `X-Plex-Token` / `X-Api-Key` und `CookieJar` (falls Seerr-Plex-SSO genutzt wird). |
| **Kotlin Coroutines & Flow** | **Optimal** | Parallele Plex-+Seerr-Abfragen (`async`), sauberes Cancellation-Handling bei schneller D-Pad-Navigation. |
| **Room** | **Gut geeignet** | Verlässlicher lokaler Cache (z. B. Serverliste, Bibliotheken, zuletzt gesehene Metadaten) für schnelle App-Starts. Cache-Größe wegen 8/16 GB Stick-Speicher begrenzen. |
| **Jetpack DataStore + Android Keystore** | **Optimal** | DataStore (Proto/Preferences) für Einstellungen; Plex-Token und Seerr-API-Key verschlüsselt über Android Keystore (AEAD / AES-GCM, da `androidx.security:security-crypto` als deprecated eingestuft wurde, besser direkt Android Keystore + Tink oder eigene Keystore-AEAD-Kapsel in `:core:security`). |
| **Hilt (Dagger)** | **Gut geeignet** | Standardisierte DI für Multi-Modul-App ohne Google-Play-Abhängigkeit (`dagger.hilt` ist rein Compile-Time/Jetpack). |
| **Coil (Image Loading)** | **Gut geeignet (mit Tuning)** | Compose-nativ; erfordert für 2 GB RAM strikte Konfiguration (begrenzter Memory-Cache-Anteil, serverseitige `/photo/:/transcode`-Zielgrößen statt 4K-Original-Postern). |

---

## 4. Sicherheits- & Netzwerkkonzept (Abschnitt 11)

- **Geheimnisse:** Weder Plex-Token noch Seerr-API-Key oder Passwörter landen jemals im Git-Repository, in `BuildConfig`, in Shared-Preferences-Klartext oder in Logcat/Diagnostics-Exporten (HttpLoggingInterceptor muss Header `X-Plex-Token`, `X-Api-Key`, `Cookie`, `Set-Cookie` zwingend redigieren!).
- **Lokales HTTP vs. HTTPS:**
  - Für den reinen Homelab-Betrieb über lokale IPs (z. B. `http://192.168.x.x:32400` / `:5055`) blockiert Android ab API 28 (Fire OS 7!) standardmäßig unverschlüsselten HTTP-Verkehr (`cleartextTrafficPermitted="false"`).
  - **Lösung:** Gezielte `res/xml/network_security_config.xml`, die Klartext-HTTP **nicht global**, sondern (oder per Nutzer-Konfiguration dokumentiert) nur für lokale LAN-Hostnamen/IPs erlaubt, verbunden mit einer sichtbaren UI-Warnung bei HTTP-Nutzung und nativer Unterstützung für HTTPS (`plex.direct`, lokaler Reverse Proxy mit gültigem Zertifikat).
  - **Hinweis:** Selbstsignierte Zertifikate sollten im Homelab nicht pauschal per „Trust-All“-`TrustManager` akzeptiert werden; besser ist ein sauberer Zertifikat-Trust-Mechanismus (z. B. über System-CA oder explizite Zertifikat-Bestätigung) bzw. gültige LAN-Zertifikate (Let's Encrypt DNS-01 / `plex.direct`).

---

## 5. Vorläufige Entscheidungsvorlage: Desktop-Prototyp (Phase 3A)

In Phase 3 soll ein lokal auf Windows startbarer Desktop-Prototyp (Maus, Tastatur, Fernbedienungssimulation, Mock-Daten) entstehen, parallel zum nativen Android-Grundgerüst:

| Option | Vorteile | Nachteile |
| :--- | :--- | :--- |
| **Option A: Web-Prototyp (React + Vite + TypeScript)** | Nutzt bereits installiertes `node v25.8.0`/`pnpm`; extrem schnelle UI-/Animations-Iteration, TV-Frame-Simulation + Fernbedienungs-Overlay im Browser in wenigen Stunden baubar; kein Gradle-Overhead | UI-Code nicht 1:1 nach Jetpack Compose übernehmbar (dient rein der Design-/UX-Abstimmung) |
| **Option B: Compose Multiplatform (Desktop JVM)** | Nutzt Kotlin + Compose; Design-Tokens/Teile von Layouts später mit Compose for TV wiederverwendbar | `androidx.tv:tv-material` selbst ist Android-spezifisch (nicht 1:1 Desktop-kompatibel), daher Fokus-Verhalten abweichend; benötigt zusätzliches Gradle-Desktop-Setup |

**Empfehlung:** **Option A (Web-Prototyp)** für Phase 2/3A zur maximal schnellen UX-/Design-Abstimmung ohne Reibung mit `tv-material`, während die native TV-Umsetzung sauber in Kotlin + `androidx.tv:tv-material` in Phase 3B erfolgt. (Abstimmung mit PO erforderlich.)
