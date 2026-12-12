# Changelog – Plexflix

---

## [0.5.0-m6-1-first-real-playback] – 2026-11-27
### Geändert / Hinzugefügt
- **M6.1 – Erste echte Plex-Filmwiedergabe (Direct Play auf Fire TV Stick 4K Max):**
  - **Media3-Entscheidung (`ADR-002` Accepted):** Gepinntes Upstream AndroidX Media3 `1.5.1` (`media3-exoplayer`, `media3-common`, `media3-datasource-okhttp`) ohne eigene Player-Abstraktionsschicht.
  - **`:domain` & `:integrations:plex`:** `PlaybackModels.kt`, `PlaybackBackend`-Port und `PlexPlaybackApi` (`/library/metadata/{ratingKey}`, `/video/:/transcode/universal/decision`, Direct-Play-Part-Stream via HTTPS-Header ohne Token in URL, `/:/timeline`, `/ping`, `/stop`).
  - **`:playback` & `:data`:** `PlaybackPlanner` (`DIRECT_PLAY` / `DIRECT_STREAM` / `TRANSCODE`), `PlexPlaybackSession` (ExoPlayer + `OkHttpDataSource` + `AnalyticsListener` + periodisches 10-s-Timeline-Reporting + sauberes Stop-Cleanup) und `PlexPlaybackBackendImpl`.
  - **`:features:player` & `:app`:** Vollbild-`PlexPlayerScreen` mit nativem `SurfaceView`, D-Pad-Steuerung (Play/Pause, Seek ±10 s, Auto-Hide-HUD, Back-Cleanup) sowie `PlezySidebar`-FocusRequester-Crashfix.
  - **Tests & Hardware-Nachweis ([06-m6-1-first-real-playback.md](docs/testing/06-m6-1-first-real-playback.md)):** 13 Testsuiten / 41 Unit- & MockWebServer-Tests grün; echter Hardware-Direct-Play-Nachweis auf Fire TV Stick 4K Max (`192.168.250.104`) mit `Other Mommy` (`ratingKey=180815`, H.264 `OMX.MTK.VIDEO.DECODER.AVC` + `E-AC-3` 5.1 `encoding=6`, Resume, Pause, Seek, Stop).

## [0.4.0-live-plex-ui-sidebar] – 2026-11-27
### Geändert / Hinzugefügt
- **Plezy-Sidebar & dynamische Mediatheken ([PlezySidebar.kt](core/designsystem/src/main/kotlin/com/plexcinema/core/designsystem/components/PlezySidebar.kt)):**
  - Einklapp-/erweiterbare linke TV-Navigationsleiste (`72 dp` eingeklappt, `232 dp` bei D-Pad-Fokus) mit `Home`, `Suche`, allen automatisch vom Plex Media Server geladenen Mediatheken (`4K`, `Filme`, `Anime`, `Serien`, `Musik`, …), `Entdecken` und `Einstellungen`.
  - Neue `LibrarySectionScreen`-Poster-Grid-Ansicht (`LazyVerticalGrid`) pro Mediathek in `:features:browse`.
- **Reale Plex-Inhalte & Coil-Artwork (`PlexMediaApi`, `PlexMediaRepositoryImpl`, `PlexArtworkAuthProvider`):**
  - `MockMediaRepository` durch `PlexMediaRepositoryImpl` (mit In-Memory-TTL-Cache nach `ADR-008`) ersetzt: Startseite (*Weiterschauen*, *Neu in deiner Bibliothek*, *Highlights*), Mediatheken, Film-/Serien-Details inklusive Staffeln & Episoden sowie Suche ziehen reale Daten vom PMS.
  - Coil `2.7.0` über den gemeinsamen `OkHttpClient` (`PlexCinemaApp`) mit `PlexArtworkAuthProvider` (`X-Plex-Token` ausschließlich als HTTPS-Header, nie in URLs/Cache-Keys).
- **Pflicht-Anmeldebildschirm & 45°-Shine-Splash ([MainActivity.kt](app/src/main/kotlin/com/plexcinema/MainActivity.kt)):**
  - Ohne verbundenen Server startet Plexflix direkt im verbindlichen `PlexConnectScreen` (`isMandatoryOnboarding = true`) ohne Sidebar/Zurück-Ausweg.
  - Ladebalken im Splash entfernt; stattdessen diagonaler 45°-Lichtreflex (`BlendMode.SrcAtop`) über das `Plexflix`-Logo.

## [0.3.0-m4-plex-integration] – 2026-11-27
### Geändert / Hinzugefügt
- **M4 Real Plex Integration (Auth · Server Discovery · HTTPS · Echte Bibliotheken):**
  - **`:integrations:plex`:** `PlexIntegrationGate` (`IS_ACTIVE = true`), `PlexClientConfig`, `PlexJwtSigner` (`Google Tink` Ed25519 JWK + kurzlebige `deviceJWT`-Signatur ohne GMS, API-25-kompatibler `Base64UrlCodec`), `PlexConnectionSelector` (HTTPS-only + Priorisierung lokal `*.plex.direct` mit `192.168.250.69`), `PlexPollingBackoff` (2,5 s – 30 s), `PlexApiClient` (`/api/v2/pins`, `/api/v2/auth/nonce`, `/api/v2/auth/token`, `/api/v2/user`, `/api/v2/resources`, PMS `/` & `/library/sections` mit `X-Plex-Token`-Header).
  - **`:domain` & `:data`:** `PlexModels.kt`, `PlexAuthRepository` & `SecretStorage`, `SecureStore` als `SecretStorage`, `PlexAuthRepositoryImpl` + `DataStorePlexMetadataStore` (Persistenz, Session-Restore, 401-Reset, Logout-Bereinigung), `SecretRedactor`-Erweiterung für `deviceJWT`/`accessToken`/`pin`/`code`/JWT-Strings.
  - **`:core:designsystem` & UI (`:features:settings`, `:features:browse`, `:app`):** `QrCodeBox` (ZXing + Compose Canvas), `PlexConnectScreen` + `PlexConnectViewModel` (Zustände Nicht verbunden / PIN + QR + Countdown / Server-Picker / Verbunden + echte Bibliotheken + 3 `@TvPreview`s), Anbindung in `SettingsScreen` (unter Beibehaltung der strikten Trennung zur `DeveloperDiagnosticsScreen`), echte Plex-Bibliotheken bzw. Verbinden-CTA in `LibraryScreenContent`, Session-Restore in `MainActivity` sowie `downFocusRequester`-Fix für D-Pad-Navigation aus `CinematicTopBar` in `SettingsScreen` und `LibraryScreen`.
  - **Tests & Verifikation ([05-m4-plex-integration.md](docs/testing/05-m4-plex-integration.md)):** 5 erweiterte bzw. neue Testsuiten (`NetworkDiagnosticsProbeTest`, `PlexAuthApiTest`, `PlexServerDiscoveryTest`, `PlexTokenStorageTest`, `PlexLibrariesTest`), insgesamt 10 Testsuiten / 32 Unit- & MockWebServer-Tests grün; im Android-TV-Emulator (`Plexflix_TV_1080p`) und auf dem Fire TV Stick 4K Max (`192.168.250.104`) inklusive Live-PIN gegen `clients.plex.tv` und ADR-005-Probe gegen `192-168-250-69.00000000000000000000000000000000.plex.direct:32400` verifiziert.

## [0.2.2-brand-logos] – 2026-11-27
### Geändert / Hinzugefügt
- **Integration der offiziellen Plexflix-Logos:**
  - Freigestellte, optimierte PNG-Assets (`logo_plexflix_wordmark.png`, `logo_plexflix_mark.png`) in `:core:designsystem/drawable-nodpi/` sowie `ic_launcher_plexflix.png` (`512×512`) und `tv_banner_plexflix.png` (`640×360`) in `:app` inkl. `AndroidManifest.xml`.
  - Neue Designsystem-Composables `PlexflixWordmarkLogo` und `PlexflixBrandMark` verbaut in `CinematicTopBar`, `PlexflixSplashOverlay`, `CinematicHero`-Kicker, `DetailHeroSection`, `CuratedNumberedRow` (`SectionHeader`) und `SettingsScreenContent`.

## [0.2.1-pc-first-workflow] – 2026-11-27
### Geändert / Hinzugefügt
- **PC-First-Entwicklungsworkflow ([04-pc-first-workflow.md](docs/testing/04-pc-first-workflow.md)):**
  - Android-TV-AVD **`Plexflix_TV_1080p`** (`system-images;android-36;android-tv;x86_64`, `1920×1080`, `320 dpi`, D-Pad + Hardware-GPU über WHPX) via SDK `cmdline-tools\latest` eingerichtet.
  - Zentrale `@TvPreview`-Annotation & `TvPreviewSampleData` in `:core:designsystem` sowie zustandslose `*ScreenContent`-Composables + `@TvPreview`s für alle Kernscreens (`Home`, `Meine Bibliothek`, `Film-Detail`, `Serien-Detail`, `Suche`, `Entdecken`, `Einstellungen`).
  - [GEMINI.md](GEMINI.md), `.agents/skills/plexflix-android-engineering/SKILL.md` und `.agents/skills/plexflix-tv-design/SKILL.md` verbindlich auf *PC-First Development – Fire-TV Validation at Milestones* umgestellt.
  - Automatisierter PC-Emulator-D-Pad- & Screenshot-Durchlauf unter [scripts/pc-tv-qa.ps1](scripts/pc-tv-qa.ps1).

## [0.2.0-cinematic-gallery] – 2026-11-27
### Geändert / Hinzugefügt
- **Natives UI-Redesign (Variante A – Cinematic Gallery + Kuratiert-Akzent):**
  - **`:core:designsystem`:** 10 auf TV-RAM-Budget (1,63 GiB) optimierte JPEG-Drawables (`drawable-nodpi/art_*.jpg`, 14–140 KB); `ArtworkResolver.kt`; neue Performance-optimierte Compose-Komponenten (`CinematicTopBar`, `CinemaPillButton`, `CinemaIconPillButton`, `CinematicHero`, `ContinueWatchingRow`/`Card`, `PosterMediaRow`/`Card`, `CuratedNumberedRow`) mit `graphicsLayer`-Fokusskalierung, `drawWithCache`-Vignetten sowie `key` + `contentType` auf allen `LazyRow`/`LazyColumn`-Elementen.
  - **`:features:browse`, `:features:discover`, `:app`:** Schwebende rahmenlose Top-Navigation über vollflächigem Hero-Backdrop, 4× 16:9 *Weiterschauen*-Karten, 6× 2:3 *Neu in deiner Bibliothek*-Poster, redaktionell nummerierte *Kuratierte Sammlungen · Top Picks* (`01`–`06`), überarbeitete *Film*- & *Serien-Detailansicht* mit Backdrop-Vignette, Poster-Stand, Besetzung und Episodenliste.
- **ADR-005 Real-Netztest auf Fire TV Stick 4K Max (`192.168.250.104`):** Gegen realen Server-TLS-SAN `192-168-250-69.00000000000000000000000000000000.plex.direct:32400` alle 4 Stufen bestanden (`DNS`, `TCP`, `TLSv1.3 / Let's Encrypt`, `HTTPS HTTP-200 /identity`); Gegenprobe auf direkte LAN-IP bestätigt aktive SAN-Prüfung ohne Trust-All. `ADR-005` in [DECISIONS.md](DECISIONS.md) auf **Accepted** gesetzt ([03-adr005-adr006-validation.md](docs/testing/03-adr005-adr006-validation.md)).

## [0.1.3-skills] – 2026-11-27 – Skill-Infrastruktur & zentrale Projektanweisung (`GEMINI.md`)

### Hinzugefügt
- Zentrale Projektanweisung [GEMINI.md](GEMINI.md) mit Skill-Orchestrierungsmatrix und Konfliktlösungs-Hierarchie.
- Drei projektspezifische Skills unter `.agents/skills/`: `plexflix-tv-design`, `plexflix-android-engineering`, `plexflix-media-playback`.
- Neun geprüfte externe Skills unter `.agents/skills/`: 7 aus `android/skills` (Apache-2.0), `emil-design-eng` aus `emilkowalski/skills` (MIT), `building-components` aus `podo/design-agent-skills` (MIT).
- Audit-Dokumentation [03-skills-audit-and-setup.md](docs/architecture/03-skills-audit-and-setup.md).

## [0.1.2-design-rework] – 2026-11-27
### Geändert / Hinzugefügt
- **Referenzanalyse & 3 Velvet-Gallery-Prototypen (`prototype/`):** Analyse von Plex Apple TV, Infuse, Netflix TV & Android TV 10-Foot Guidelines in [03-reference-analysis-and-variants.md](docs/design/03-reference-analysis-and-variants.md); 6 generierte dunkle Film-/Serien-Artworks; drei strukturell eigenständige Varianten (*A: Cinematic Gallery*, *B: Premium Streaming*, *C: Editorial Cinema*) inkl. 1920×1080-Screenshots unter `docs/design/screenshots/`.
- **Strikte Trennung Einstellungen vs. Entwicklerdiagnose:** `SettingsScreen` als ruhige Nutzeransicht und separater `DeveloperDiagnosticsScreen` in `:features:settings`.
- **ADR-005 Prüf-Pipeline:** `NetworkDiagnosticsProbe` (getrennte Stufen DNS / TCP / TLS inkl. SAN & Kette / HTTPS ohne Trust-All) + ausgelesene Bestätigung `plex_direct_preferred = true` auf `192.168.250.104`.
- **ADR-006 Hardware-Persistenztest:** `SecretPersistenceValidator` + erfolgreicher 7-Stufen-Test nach `am force-stop` auf dem Fire TV Stick 4K Max (siehe [03-adr005-adr006-validation.md](docs/testing/03-adr005-adr006-validation.md)).

## [0.1.1-m3-checkpoint] – 2026-11-27

### Geändert / Hinzugefügt
- Verbindlicher Produktname **Plexflix** in Dokumentation, App-Metadaten (`strings.xml`), Banner, Splash-Konzept und Prototyp übernommen.
- **M2 finalisiert auf Design C – Velvet Gallery** ([02-velvet-gallery-spec.md](docs/design/02-velvet-gallery-spec.md)): `#050507`, `#E11D48`, `#F59E0B`, 5-Punkte-Navigation (`Home`, `Meine Bibliothek`, `Entdecken`, `Suche`, `Einstellungen`), ausgewogene 5-Bereiche-Startseite (kompakter Split-Hero statt Fullscreen-Banner), Detailansichten mit Besetzung & Ähnlichen Inhalten, ~1,5 s Splash-Konzept.
- Interaktiver Prototyp (`prototype/`) auf **Plexflix / Velvet Gallery** und 5-Punkte-Navigation aktualisiert.
- **Seerr-Auth (`ADR-007`)** verbindlich auf **Plex-SSO** als Standard (API-Key nur optionaler Admin-Modus) festgelegt.
- **Hardwareprofil & Spike-Plan** auf **Amazon Fire TV Stick 4K Max** (`192.168.250.104`) mit **Amazon Home Theater (2 × Echo Studio)** fokussiert inkl. strikter Audio-Dreiteilung.
- **M3 Native Base** auf Velvet-Gallery-Theme, 5-Punkte-Navigation (`Home`, `Meine Bibliothek`, `Entdecken`, `Suche`, `Einstellungen`), `LibraryScreen`, erweiterte Detailansichten und ~1,5 s Splash-Konzept aktualisiert.

## [0.1.0-m3-init] – 2026-11-27
- Opus Review 01 Konsolidierung, 3 Designrichtungen und 12-Modul-Android-Grundgerüst (`9dd3b21`, `4678ab6`, `8b0073e`).
