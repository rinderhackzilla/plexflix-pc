# ARCHITECTURE.md – Plexflix Technische Architektur

**Stand:** 2026-11-29 | **Verifizierter Code-Stand:** Commit `76fc891` (`main`, M6.3 AP1–AP3 implementiert & automatisiert auf Fire TV verifiziert; manuelle Abnahme offen)  
**Zielplattform:** Amazon Fire TV Stick 4K Max 2nd Gen (`AFTKRT`, Fire OS 8.1.8.6 / Android 11 / API 30) mit Amazon Home Theater (2 × Echo Studio)  
**Planung & Backlog:** [ROADMAP.md](ROADMAP.md) · [FEATURE_BACKLOG.md](FEATURE_BACKLOG.md) · [DECISIONS.md](DECISIONS.md)

Status-Kennzeichnung in diesem Dokument:
- **[IMPLEMENTIERT]** – im Repository vorhanden und aktiv verdrahtet
- **[VERBINDLICH ENTSCHIEDEN]** – per ADR/PO festgelegt
- **[GEPLANT]** – für kommende Meilensteine vorgesehen
- **[NOCH OFFEN]** – Architekturentscheidung noch nicht final getroffen

---

## 1. Modulstruktur & Abhängigkeitsgrenzen (`ADR-001`, [IMPLEMENTIERT])

Plexflix nutzt eine kompakte 12-Modul-Gradle-Architektur ohne Google Play Services (`DEC-001`) und ohne Room (`ADR-008`):

```mermaid
flowchart TB
    APP[":app (MainActivity, NavHost, Hilt-Root, Splash)"]
    BROWSE[":features:browse (Home, Mediatheken, Film-/Seriendetails)"]
    DISC[":features:discover (Entdecken, Suche)"]
    PLAYUI[":features:player (PlexPlayerScreen, HUD, Track-Panel, SubtitleView)"]
    SETT[":features:settings (Einstellungen, PlexConnect, Entwicklerdiagnose)"]
    DS[":core:designsystem (Velvet Gallery Theme, PlezySidebar, TV-Komponenten)"]
    CM[":core:common (AppResult, AppError, AppLogger, SecretRedactor, Dispatchers)"]
    DOM[":domain (reines Kotlin/JVM: Modelle, MediaRef, Repository-/Backend-Ports)"]
    DATA[":data (Repositories, SecureStore, NetworkPolicy, HttpClientFactory)"]
    PLX[":integrations:plex (Auth/JWT, Discovery, MediaApi, PlaybackApi)"]
    SRR[":integrations:seerr (Scaffold / Mock)"]
    PB[":playback (CapabilityProbe, Planner, Session, Sync, Seek, LoadCoordinator)"]

    APP --> BROWSE & DISC & PLAYUI & SETT & DATA & PLX & SRR & PB
    BROWSE & DISC --> DOM & DS & CM
    SETT --> DOM & DS & CM & DATA
    PLAYUI --> DOM & DS & CM & PB
    DATA --> DOM & CM & PLX & SRR
    PLX & SRR --> DOM & CM
    PB --> DOM & CM
```

**Verbindliche Grenzen:**
- `:core:common` und `:domain` sind **reines Kotlin/JVM** ohne Android-Framework-Imports.
- `:playback` hängt **nicht** von `:integrations:plex` ab, sondern nutzt ausschließlich das `:domain`-Interface `PlaybackBackend` (`ADR-003`).
- `:features:browse`, `:features:discover` und `:features:player` greifen niemals direkt auf `:data` oder `:integrations:*` zu.
- Ausnahme (dokumentiert): `:features:settings` nutzt Diagnose-Typen aus `:data` (`NetworkDiagnosticsProbe`, `SecretPersistenceValidator`) für den separaten Entwicklerdiagnose-Screen.

---

## 2. Datenfluss & Schichten [IMPLEMENTIERT]

1. **UI (`:features:*`)**: Compose for TV (`androidx.tv:tv-material` + Foundation `LazyRow`/`LazyColumn`, `ADR-011`) beobachtet `StateFlow`-Zustände aus Hilt-`ViewModel`s (`ADR-012`).
2. **Domain (`:domain`)**: Plattformneutrale Modelle (`MediaRef`, `MediaItem`, `SeriesDetail`, `PlexPlaybackSessionInfo`, `PlaybackDiagnosticsSnapshot`) und Port-Interfaces (`PlexAuthRepository`, `MediaRepository`, `SeerrRepository`, `SettingsRepository`, `PlaybackBackend`, `SecretStorage`).
3. **Data (`:data`)**: Implementiert alle Repository-Ports, verwaltet In-Memory-TTL-Caches (`PlexMediaRepositoryImpl`), Keystore-Verschlüsselung (`SecureStore`) und die zentrale `HttpClientFactory` mit `NetworkPolicyInterceptor`.
4. **Integrationen (`:integrations:plex`, `:integrations:seerr`)**: Reine HTTP-/JSON-Clients mit `OkHttpClient` und `kotlinx.serialization`.

---

## 3. Integrationen

### Plex-Integration (`:integrations:plex`, [IMPLEMENTIERT])
- **Authentifizierung (`PlexApiClient`, `PlexJwtSigner`):** Offizieller Plex-PIN-Flow (`plex.tv/link` + QR-Code) mit Ed25519-Geräteschlüssel (`Google Tink` ohne GMS) und sicherer Token-Ablage im Android Keystore (`ADR-006`).
- **Server Discovery (`PlexConnectionSelector`):** Ermittelt reale PMS-Instanzen über `/api/v2/resources`, bevorzugt verifiziertes `plex.direct`-HTTPS im LAN (`ADR-005`).
- **Bibliotheken & Medien (`PlexMediaApi`, `PlexMediaRepositoryImpl`):** Liest reale Bibliotheken, „Weiterschauen“, „Kürzlich hinzugefügt“, Film-/Seriendetails (inkl. realer Episoden-`ratingKey`s in `Episode` + `SeriesDetail.resolveHeroEpisodeRatingKey`) und lokale Suche. Artwork-Laden nutzt Coil `2.7.0` mit `PlexArtworkAuthProvider` (Header-Token, keine Tokens in URLs/Disk-Cache-Keys).
- **Wiedergabe (`PlexPlaybackApi`, `PlexPlaybackBackendImpl`):**
  - `GET /library/metadata/{ratingKey}` – Metadaten, Codecs, `viewOffset`, Episodenkontext (`grandparentTitle`, `SxxExx`)
  - `GET /video/:/transcode/universal/decision` – Playback-Decision (HTTP für Direct Play; HLS + `X-Plex-Client-Profile-Name`/`Extra` im Header für Direct Stream / Transcode)
  - Direct Play: `GET {part.key}` (Header-Auth über `OkHttpDataSource`)
  - Direct Stream / Transcode: `GET /video/:/transcode/universal/start.m3u8` (HLS, Header-Auth)
  - `GET /:/timeline`, `GET /:/scrobble`, `GET /status/sessions` (striktes `machineIdentifier`-Matching), `GET /video/:/transcode/universal/ping` & `/stop`

### Seerr-Integration (`:integrations:seerr`, produktiv angebunden)
- `SeerrApi` ist ein schlanker OkHttp-/JSON-Client; `SeerrRepositoryImpl` verwaltet die konfigurierbare URL, den verschlüsselten `connect.sid`-Cookie und die Sitzung.
- **Verbindlich entschieden (`ADR-007`):** Produktive Authentifizierung erfolgt über **Plex-SSO** (`POST /api/v1/auth/plex`); API-Key bleibt ein künftiger Admin-Sonderfall.
- Lokale HTTP-Entwicklung ist ausschließlich für den freigegebenen Testhost in der Network-Security-Config erlaubt; benutzerdefinierte Endpunkte benötigen HTTPS.
- **Noch offen (`ADR-009b`):** Die Ergebnis-Deduplizierung nutzt TMDB-ID, mit Titel+Jahr-Fallback. Ein PMS-`ratingKey`-Matching wurde nicht als ADR angenommen.

---

## 4. Playback-Architektur (`:playback` & `:features:player`, [IMPLEMENTIERT])

- **Engine (`ADR-002`, [IMPLEMENTIERT]):** Upstream AndroidX Media3 **`1.5.1`** (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-common`, `media3-datasource-okhttp`, `media3-ui`) **ohne eigene Player-Abstraktionsschicht**. `ExoPlayer` wird direkt an ein natives `SurfaceView` (mit dynamischer `aspectRatio` aus `onVideoSizeChanged` für exaktes Letterbox/Pillarbox) und ein deckungsgleiches Media3 `SubtitleView` (Text- und Bitmap-Untertitel PGS/VobSub) gebunden.
- **Planung (`PlaybackPlanner` + `DeviceCapabilityProbe`, [IMPLEMENTIERT]):** Prüft reale Display-HDR- und Audio-Sink-Fähigkeiten (auf `Dispatchers.Default`) und plant `DIRECT_PLAY`, `DIRECT_STREAM` (z. B. DTS/TrueHD → HLS-Audio-Transcode bei unverändertem Video) oder `TRANSCODE`.
- **Session & Steuerung (`PlexPlaybackSession`, [IMPLEMENTIERT]):**
  - **`PlaybackLoadCoordinator`:** Serialisiert Laden, Retry und `stopAndRelease` über `loadJob` + atomare Generation (verhindert doppelte ExoPlayer-Instanzen und verwaiste Sessions).
  - **`SeekController`:** Entkoppelt lokale Sofort-Vorschau (`scrubPreviewPositionMs`) von echten `ExoPlayer.seekTo`- und Plex-Timeline-Aufrufen (`380 ms`-Debounce, Schrittweiten-Eskalation `10 s → 30 s → 60 s`, synchrones `flushPendingSeek()` bei Pause/Exit).
  - **`PlaybackSyncController` & `ResumePolicy`:** Deduplizierte `/:/timeline`-Meldungen, 10-s-Heartbeat, Resume ab `viewOffsetMs` (Neustart bei `< 5 s`, `>= 90 %` oder `< 60 s` Restzeit), einmaliges `/:/scrobble` ab `>= 90 %` bzw. `STATE_ENDED`, gezielte Cache-Invalidierung (`invalidateProgressCaches`).
  - **`PlaybackTrackMapper` & `PlaybackErrorMapper`:** Echte Media3-Audio-/Untertitelspuren mit Sperrung nicht unterstützter Formate; nutzerfreundliche deutsche Fehlermeldungen ohne Stacktraces.
  - **`PlaybackFallbackPolicy` & `SidecarSubtitleMapper` (M6.3, [IMPLEMENTIERT]):** Automatischer, schleifengeschützter Fallback bei Media3-Decoder-/Container-Fehlern (`DIRECT_PLAY → DIRECT_STREAM → TRANSCODE` unter Erhalt der Position; Netzwerk-/IO-/DRM-Fehler lösen keinen Fallback aus) sowie externe Plex-Sidecar-Untertitel (`.srt`/`.vtt`/`.ass`/`.ssa`/`.ttml`) im `DIRECT_PLAY` über `MediaItem.SubtitleConfiguration` mit Header-Auth (`X-Plex-Token` niemals in URLs).

---

## 5. Navigation, Activity-Struktur & Player-Lifecycle (`ADR-004`)

- **Aktuelle Implementierung [IMPLEMENTIERT]:** Single-Activity-Struktur (`MainActivity`) mit Jetpack Compose `NavHost` (`Routes.HOME`, `LIBRARY`, `LIBRARY_SECTION`, `DISCOVER`, `SEARCH`, `SETTINGS`, `PLEX_CONNECT`, `DEV_DIAGNOSTICS`, `MOVIE`, `SERIES`, `PLAYER`) und linksseitiger `PlezySidebar`. Alle Navigationen zu `Routes.PLAYER` nutzen `launchSingleTop = true`, um doppelte Player-Instanzen auf dem Backstack bei schnellem Doppel-Play auszuschließen.
- **Autorisierte Testumgebung [VERBINDLICH ENTSCHIEDEN]:** Direkte ADB-Installation und automatisierte Hardwaretests sind ausschließlich für den autorisierten Fire TV Stick 4K Max (`192.168.250.104:5555`) gegen den lokalen PMS (`192.168.250.69:32400`, read-only) freigegeben (Details in [PROJECT_GUIDELINES.md](PROJECT_GUIDELINES.md)).
- **Player-Lifecycle [IMPLEMENTIERT (M6.3 AP3)]:** `LifecycleEventObserver` pausiert bei `ON_PAUSE` sofort (`pauseForBackground()`); gibt bei `ON_STOP` `ExoPlayer`, Hardware-Decoder und PMS-Session sauber frei (`onBackgroundStop()` → `STOP_CLEANUP`) unter Sicherung von Position & Track-Präferenz; baut bei `ON_START` automatisch pausiert (`autoPlay = false`) an der exakten Position mit wiederhergestellten Tracks wieder auf (`onForegroundStart()`). `DisposableEffect.onDispose` / `BackHandler` / `ViewModel.onCleared` führen `stopAndRelease()` idempotent aus.
- **Offener Architekturpunkt `ADR-004` [NOCH OFFEN]:** Der Player bleibt vorerst eine Compose-Route (`Routes.PLAYER`) innerhalb der `MainActivity`. Vor der Einführung von **24p-Framerate-/Display-Mode-Switching** (nach M6.3) muss explizit zwischen *Compose-Route mit `Surface.setFrameRate`* und einer *dedizierten `PlayerActivity`* entschieden werden.

---

## 6. Persistenz, Sicherheit & Netzwerk (`ADR-005`, `ADR-006`, `ADR-008`, `ADR-010`, [IMPLEMENTIERT])

- **Kein Room (`ADR-008`):** PMS ist Single Source of Truth. Lokal nur In-Memory-TTL-Caches (`PlexMediaRepositoryImpl`), Coil-Disk-Cache und Jetpack DataStore (`SettingsRepositoryImpl`, `DataStorePlexMetadataStore`).
- **Secret Storage (`ADR-006`):** `SecureStore` nutzt Android Keystore (AES-256-GCM) + DataStore (kein deprecated `security-crypto`).
- **Transportsicherheit (`ADR-005`):** Ein gemeinsamer `OkHttpClient` (`HttpClientFactory` + `NetworkPolicyInterceptor`) für API, Media3 und Coil; kein `Trust-All`; HTTPS-only für alle authentifizierten Plex-Aufrufe; `X-Plex-Token` ausschließlich im HTTP-Header.
- **Logging & Diagnose (`ADR-010`):** `SecretRedactor` maskiert Header und Query-Parameter in `AppLogger`. Keine Tokens oder Session-IDs in `Log.*`. Technische Telemetrie und PMS-`/status/sessions`-Verifikation erscheinen ausschließlich im separaten Bereich **`Entwicklerdiagnose`** (streng getrennt vom normalen Player-HUD und den Einstellungen).
