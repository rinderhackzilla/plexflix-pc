# FEATURE_BACKLOG.md – Dauerhaftes Produkt- & Feature-Backlog für Plexflix

**Stand:** 2026-12-07 | **Code-Stand / Fire-TV-APK:** `b0d32b7` (lokal, `versionCode` 2; Chromatic-Velvet-Designsystem, Player-OSD 2.0, Requests, Branding, Home-Reihenfolge, automatisches Überspringen und Zweisprachigkeit DE/EN auf Fire TV Stick 4K Max installiert)  
*Historie: Stand 2026-11-30, Code-Stand `31e47c0` (M6.3 abgenommen).*  
**Backlog-Ergänzung:** 2026-12-05 – 10 Wunschfeatures des Product Owners erfasst (§4), Hygiene-Befunde (§5), Prüfvorschlag System Architect (§6); keine Freigabe  
**Backlog-Pflege:** 2026-12-07 – Hygiene-Befunde aus §5 erledigt, Status aller gebauten Einträge nachgezogen, fehlende Einträge `UX-009`, `UX-010`, `PLAY-008` nachgetragen; Abgleich nach `b0d32b7` (Kopf, §2, §4.3, §6, Status `SETTINGS-002`, neuer Eintrag `HOME-004`)  
**Verwandte Basisdokumente:** [ROADMAP.md](ROADMAP.md) · [DECISIONS.md](DECISIONS.md) · [ARCHITECTURE.md](ARCHITECTURE.md) · [PROJECT_GUIDELINES.md](PROJECT_GUIDELINES.md) · [TERMINOLOGY.md](TERMINOLOGY.md) · [ADR-Index](docs/decisions/0002-consolidated-adrs.md)

> [!IMPORTANT]
> Dieses Dokument ist ein **Planungs- und Backlog-Register**. Die Aufnahme eines Features bedeutet **keine** Freigabe zur Umsetzung. Neue Meilensteine beginnen ausschließlich nach expliziter Freigabe durch den Product Owner.

---

## 1. Verbindliche Produktentscheidungen des Product Owners

Diese Entscheidungen gelten dauerhaft für alle zukünftigen Meilensteine und dürfen nicht eigenmächtig verändert werden:

- **`DESIGN-001` – Eigenständiges Velvet-Gallery-Design:** Plexflix behält seine eigenständige Velvet-Gallery-Identität (keine Plex-Kopie). Weiterentwicklung hin zu großen, füllenden Backdrops/Artworks, cineastischer Präsentation, glowy Buttons mit hochwertigen Fokuszuständen, transparenter/transluzenter Sidebar auf der Startseite und konsequenter Optimierung für die Fire-TV-Fernbedienung.
- **`SEARCH-001` – Gemeinsame Plex-/Seerr-Suche:** Plex- und Seerr-Ergebnisse erscheinen in einer gemeinsamen Ergebnisliste mit eindeutiger Unterscheidung zwischen vorhandenen und anfragbaren Inhalten (Status: vorhanden, angefragt, nicht verfügbar). Seerr ist optional über die Einstellungen aktivierbar; Anfragen erfolgen direkt aus der Suche; doppelte Treffer werden sinnvoll zusammengeführt. Datenquellen bleiben technisch getrennt, die Präsentation wird vereinheitlicht.
- **`THEMES-001` – Vorgefertigte Themes:** Mehrere vordefinierte Theme-Presets mit abgestimmten Haupt- und Akzentfarben (keine freie Farbkonfiguration als primärer Ansatz). Das bestehende Velvet-Gallery-Theme bleibt als Standard erhalten; Theme-Wechsel wirken konsistent auf alle relevanten UI-Komponenten.

---

## 2. Technische Einordnung (Bestandsaufnahme vs. Erweiterungsbedarf)

| Kategorie | Aktueller Code-Stand (verifiziert) | Einstufung |
| :--- | :--- | :--- |
| **Velvet Gallery & Designsystem** | `CinemaColorPalette` + `LocalCinemaColors` in [PlexCinemaTheme.kt](core/designsystem/src/main/kotlin/com/plexcinema/core/designsystem/theme/PlexCinemaTheme.kt); fünf überarbeitete Presets mit einer Zeile je Theme in den Einstellungen (`e00289f`, `THEMES-001`). | **Umgesetzt** (`UX-005`) |
| **Fire-TV-App-Icon & Banner** | 1280×720-TV-Banner und Launcher-Icons aus der freigegebenen Plexflix-Grafik (`66e9553` … `a015775`), `versionCode` 2, im Fire-TV-Launcher sichtbar. | **Umgesetzt** (`UX-006`, `BRAND-001`) |
| **Suche & Seerr** | Reales Seerr 3.5.2 über konfigurierbaren Endpunkt, Plex-SSO, verschlüsselten Session-Cookie, `Guid[]`-TMDB-Deduplizierung, D-Pad-Fokusfluss und HTTPS-TMDB-Cover (`image.tmdb.org`) auf Fire TV verifiziert. | **Umgesetzt** (`SEARCH-002`–`004`, `DISC-001`–`003`, `REQ-001`–`003`); `ADR-009b` bleibt `Proposed`. |
| **Episodenkennzeichnung (`SxxExx`)** | Kennzeichnung hängt am Plex-Medientyp (`PlexMediaPartInfo.isEpisode`), nicht an Staffel-/Episodennummern. | **Umgesetzt** (`PLAY-001`, typbasiert über Plex `type=episode`) |
| **Ähnliche Titel, Cast & Actor-Seiten** | Seerr-/Plex-`/similar`, Plex-`Role[]` mit Porträts, Actor-Seiten über Seerr `/person` und `/combined_credits`. | **Umgesetzt** (`DETAIL-001`–`003`) |
| **Trailer** | Plex-Extras über `/library/metadata/{ratingKey}/extras` (`PlexTrailerSelector`). | **Umgesetzt** (`DETAIL-004`, Plex-Extras) |
| **Audiooptionen (Passthrough, Dialog Boost, Loudness)** | `DeviceCapabilityProbe` liest `AudioCapabilities`; `PlaybackPlanner` plant DD+/AC-3/AAC vs. HLS-Audio-Transcode; keine Audio-DSP/Normalisierungs-Einstellungen. | **Teilweise umgesetzt** (`PLAY-002` Phase 1: Tonspur- und Sprachwahl; Phase 2 Passthrough/Dialog Boost/Lautheit offen) |
| **Intro & Abspann überspringen** | `PlexPlaybackApi` liest `?includeMarkers=1` (`Marker[type=intro|credits]`), Überspringen-Aktion im Player; optional automatisches Überspringen über *Player → Intro und Abspann automatisch überspringen* (Standard: aus, DataStore `auto_skip_markers_enabled`, `SkipIntroStateMachine.autoSkip`). | **Umgesetzt** (`PLAY-003`, `PLAY-004`, Marker über `includeMarkers=1`) |
| **Settings-Struktur** | Hierarchische Settings-Startseite (`SettingsNavigationState`) mit 5 Kategorien (*Wiedergabe & Audio*, *Darstellung*, *Server & Konten*, *Über Plexflix*, *Diagnose & Erweitert*), eigenen Unterseiten, Fokuswiederherstellung und NAV-001-Back-Integration. | **Umgesetzt** (`SETTINGS-001`, auf Fire TV 4K Max verifiziert) |
| **Zweisprachigkeit DE/EN** | Sprachwahl unter *Einstellungen → Über → App-Sprache* (DataStore). Compose-Texte aus `values/` + `values-de/`; Texte außerhalb von Compose über `AppText.pick(de, en)` (`:core:common`), gesetzt in `MainActivity` zusammen mit der Locale. Plex-Metadaten bleiben unübersetzt. | **Umgesetzt** (`DETAIL-006`, `HOME-004`: geladene Home-Karten wechseln sofort mit) |

---

## 3. Vollständiges Feature-Backlog (38 IDs, Stand 2026-12-07; Wunschfeatures des PO siehe §4)

Prioritäten: **P1 (Hoch)** · **P2 (Mittel)** · **P3 (Niedrig / Polish)**

### A. UX und Design

#### `UX-001` – Modernes Media-Player-Design
- **Beschreibung & Nutzerverhalten:** Eigenständige Weiterentwicklung von Velvet Gallery (`DESIGN-001`) mit großen, füllenden Backdrops/Artworks, cineastischer Präsentation, glowy Buttons und hochwertigen Fokuszuständen – orientiert an modernen Streaming-Oberflächen ohne visuelle Plex-Kopie.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:core:designsystem`, `:features:browse`, `:features:player`
- **Technische Abhängigkeiten:** `DESIGN-001`, `ADR-011`; Abstimmung mit `UX-004` und `UX-005`
- **Offene Fragen & Risiken:** GPU-Budget auf Fire TV Stick 4K Max (`AFTKRT`, 60 fps) bei Schatten-/Glow-Effekten beachten (`graphicsLayer` ohne unnötige Overdraws).
- **Vorgeschlagene Abnahmekriterien:** Einheitliche, ruckelfreie Fokuszustände auf Start-, Detail- und Player-Screens; visuelle Abnahme auf 4K Max (`1920×1080`).
- **Vorgeschlagener Meilenstein:** **M6.4**
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. Umsetzung `95f0c92` (Glow-Buttons, Fokuszustände), danach Chromatic-Velvet-Designsystem und Player-OSD 2.0 (`PLAY-007`). Die Designfrage „glowy Buttons vs. Fokus ohne Glow“ bleibt in §4.4 Nr. 8 offen.

#### `UX-002` – Cinematic Startup Loading, Glass Sidebar Transitions & Integrated Settings
- **Beschreibung & Nutzerverhalten:** Die Plexflix-Startanimation dient als echte Ladephase bis zur vollständigen Bereitschaft der Home-Daten (`StartupReadinessPolicy`, parallele Repository-Abfragen, Fehler-Retry). Die `VelvetOverlaySidebar` blendet ohne horizontalen Slide-In nur über Alpha ein (Glas 180 ms, Inhalt 140 ms; Ausblenden 140/90 ms), der Hintergrund ist ein Live-Kawase-Blur (`BlurView.kawase`, Radius 14, Downsample 4, ohne Tönung; Ist-Stand im Code geprüft am 2026-12-07) und integriert die komplette `SETTINGS-001`-Hierarchie direkt innerhalb des expandierenden Glass-Overlays.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:domain` (`StartupReadinessPolicy`, `SidebarOverlayPolicy`), `:core:designsystem` (`VelvetOverlaySidebar`), `:features:browse` (`BrowseViewModel`, `HomeScreen`), `:features:settings` (`SettingsScreen`), `:app` (`MainActivity`)
- **Status:** 🟢 DONE – Umgesetzt & auf Fire TV Stick 4K Max (`192.168.250.104:5555`) verifiziert (`StartupAndSidebarStateTest`, Unit-Test-Suite, Debug-APK & physische UI-/Blur-/Fokus-Prüfung).

#### `UX-003` – Scroll- und Fokusverhalten
- **Beschreibung & Nutzerverhalten:** Wird die oberste Schaltfläche/Zone fokussiert, scrollt die Seite automatisch ganz nach oben – konsistent auf Start-, Detail- und weiteren relevanten Seiten, ohne unerwartete Scrollpositionen bei Fernbedienungsnavigation.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:features:browse` (`HomeScreen`, `MovieDetailScreen`, `SeriesDetailScreen`, `LibrarySectionScreen`), `:features:settings`, `:features:discover`
- **Technische Abhängigkeiten:** Bestehende `LazyColumn`/`LazyListState`-Struktur (`ADR-011`)
- **Offene Fragen & Risiken:** Vermeidung von Fokus-Sprungschleifen zwischen `onFocusChanged` und `animateScrollToItem(0)` bei schnellem D-Pad-Tastendruck.
- **Vorgeschlagene Abnahmekriterien:** Auf Home, Film- und Seriendetails scrollt die Ansicht beim Fokussieren des obersten Elements zuverlässig auf Offset `0`; kein Springen oder Fokusverlust bei schnellem Hoch-/Runter-Scrollen.
- **Vorgeschlagener Meilenstein:** **M6.4**
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. Fokus auf das oberste Element scrollt auf Offset 0 (`95f0c92`); Fokuswiederherstellung in Suche und Discover (`148d58a`, `e874d17`, `932453f`).

#### `UX-004` – Thumbnail-Darstellung
- **Beschreibung & Nutzerverhalten:** Übermäßige Skalierung innerhalb der Bildrahmen korrigieren; Fokusvergrößerungen dürfen keine Layoutverschiebungen oder springenden Seiten verursachen; einheitliche Seitenverhältnisse (2:3 Poster, 16:9 Landscape) und sauberes Crop-Verhalten festlegen.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:core:designsystem` (`CinemaComponents`, `ArtworkResolver`), `:features:browse`
- **Technische Abhängigkeiten:** Coil-Artwork-Pipeline + `graphicsLayer`-Skalierung
- **Offene Fragen & Risiken:** Clipping fokussierter Karten an `LazyRow`/`LazyColumn`-Rändern vermeiden (ausreichendes Content-Padding statt Layout-Größenänderung).
- **Vorgeschlagene Abnahmekriterien:** Keine verzerrten oder übermäßig gezoomten Poster/Thumbnails; Fokusskalierung verändert keine Nachbarpositionen; visuelle Prüfung in `@TvPreview` und auf 4K Max.
- **Vorgeschlagener Meilenstein:** **M6.4**
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. 2:3- und 16:9-Thumbnails ohne Überskalierung (`95f0c92`), feste Kartenbreite je Kartentyp und einheitliches 44/14-Raster (`e67def1`, `UX-014`).

#### `UX-005` – Theme-Presets
- **Beschreibung & Nutzerverhalten:** Mehrere vordefinierte Themes mit abgestimmten Haupt- und Akzentfarben (`THEMES-001`), wobei Velvet Gallery der Standard bleibt; Theme-Wechsel wirken konsistent auf alle relevanten UI-Komponenten und bleiben lokal gespeichert.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:core:designsystem` (`PlexCinemaTheme`), `:domain` (`SettingsRepository`), `:data` (`SettingsRepositoryImpl`), `:features:settings`, `:app`
- **Technische Abhängigkeiten:** `THEMES-001`; Umstellung von statischem `CinemaColors` auf `CompositionLocal`-Palette; DataStore-Persistenz (`ADR-008`)
- **Offene Fragen & Risiken:** Konkrete Auswahl der Preset-Paletten (Anzahl und Namen) vor Umsetzung mit PO abstimmen; Terminologie in `TERMINOLOGY.md` ergänzen.
- **Vorgeschlagene Abnahmekriterien:** Mindestens 3–4 abgestimmte Theme-Presets inkl. Velvet Gallery; sofortige, konsistente Umschaltung über alle Screens; Auswahl bleibt nach App-Neustart erhalten.
- **Vorgeschlagener Meilenstein:** **M6.4**
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. `CompositionLocal`-Paletten (`95f0c92`), fünf überarbeitete Presets mit Persistenz (`e00289f`, `THEMES-001`).

#### `UX-006` – Fire-TV-App-Icon
- **Beschreibung & Nutzerverhalten:** Eigenes, scharfes Plexflix-App-Icon bzw. Launcher-Banner für das Fire-TV-Hauptmenü.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:app` (`AndroidManifest.xml`, `res/drawable*`, `res/mipmap*`)
- **Technische Abhängigkeiten:** Keine
- **Offene Fragen & Risiken:** **Technisch noch nicht verifiziert:** Exakte Fire-OS-8-Asset-Anforderungen für die App-Kachel auf `AFTKRT` (16:9 Leanback-Banner 320×180 xhdpi vs. quadratisches Adaptive Icon) müssen auf dem realen Gerät geprüft werden.
- **Vorgeschlagene Abnahmekriterien:** Plexflix erscheint im Fire-TV-Launcher mit eigenem, unbeschnittenem, scharfem Icon/Banner ohne generischen Android-Fallback.
- **Vorgeschlagener Meilenstein:** **M6.4**
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. TV-Banner 1280×720 und Launcher-Icon aus der freigegebenen Grafik, `versionCode` 2; im Fire-TV-Launcher sichtbar (`66e9553`, `89fa305`, `c315cdd`, `a015775`).

#### `UX-007` – Floating Navigation Island Redesign *(tvOS-inspirierte schwebende Sidebar)*
- **Beschreibung & Nutzerverhalten:** Redesign der globalen Overlay-Sidebar als freischwebende, von den Bildschirmrändern (`24 dp`) abgesetzte Floating Navigation Island mit großzügigen Ecken (`28 dp`), vorab erwärmtem Kawase-Glass-Blur, kompakter Velvet-Gallery-Typografie (`13 sp` / `16 dp` Icons), ruhigen Fokuszuständen und identischer Außenbreite (`380 dp`) über Hauptnavigation, Einstellungs-Übersicht und alle Einstellungs-Unterseiten hinweg.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:domain` (`SidebarOverlayPolicy`), `:core:designsystem` (`VelvetOverlaySidebar`), `:features:settings` (`SettingsScreen`), `:app` (`MainActivity`)
- **Abnahmekriterien:**
  1. Freischwebende Insel mit sichtbarem Abstand links/oben/unten (`24 dp`) und abgerundeten Ecken (`28 dp`).
  2. Exakt konstante Außenbreite (`380 dp`) über `NAV`, `SETTINGS_OVERVIEW` und alle `SETTINGS_SUBPAGE`-Zustände hinweg – kein horizontales Springen.
  3. Alle 5 Hauptnavigationsziele, alle 5 Einstellungskategorien und alle Unterseiten bleiben vollständig bedienbar (inkl. `FlowRow`-Button-Umbruch in *Server & Konten*).
  4. D-Pad-Fokuswiederherstellung (`SETTINGS_SUBPAGE → SETTINGS_OVERVIEW → NAV → CLOSED`), `ExitConfirmationDialog` und `HOME-001`-Hero-`LEFT`/`RIGHT`-Verhalten bleiben vollständig erhalten.
- **Status:** 🟢 DONE – Implementiert & auf Fire TV Stick 4K Max (`192.168.250.104:5555`) verifiziert (`StartupAndSidebarStateTest`, `testDebugUnitTest`, `:app:assembleDebug` sowie physische Fire-TV-Sicht-, Fokus-, Back-Hierarchie- und Logcat-Prüfung `CRASH_HITS=0`, `SECRET_HITS=0` bestanden).

#### `UX-009` – Kontextmenü für Medien *(nachgetragen 2026-12-07)*
- **Beschreibung & Nutzerverhalten:** Langes Drücken von `OK` (~500 ms) auf einer Medienkarte öffnet ein Velvet-Gallery-Kontextmenü mit Plex-Aktionen: `Aus Fortsetzen entfernen`, `Zur Serie`, `Zur Staffel`, `Als gesehen markieren`, `Als ungesehen markieren` (Begriffe siehe `TERMINOLOGY.md` §9). Nach mutierenden Aktionen kehrt der Fokus deterministisch auf dasselbe Element, seinen Nachfolger oder die nächste Sektion zurück, ohne Seitensprung.
- **Betroffene Module & Systeme:** `:domain` (`ContextualActionMenuPolicy`, `ContextualFocusFallbackPolicy`, `ContextualMenuReleaseGuard`, `TvLongPressStateMachine`), `:core:designsystem` (`VelvetContextualActionDialog`, `TvLongPressAction`, `ContextualActionMenuHost`), `:data` (Cache-Invalidierung), `:app`
- **Teilbereiche:** `UX-009.1` Release Guard gegen versehentliche Aktion beim Loslassen, `UX-009.2` Fokus-Fallback, `UX-009.3` kein vertikaler Sprung, `UX-009.4` Positionsnachfolger in derselben Reihe.
- **Status:** 🟢 DONE – Umgesetzt (`3cd4eab`, `ebacdf4`, `a561ea4`, `2253fcb`, `d90e9bf`, `8e7da4f`). *Eintrag nachgetragen, weil die ID in `TERMINOLOGY.md` und im Code verwendet wird (Hygiene-Befund §5).*

#### `UX-010` – Gesehen-Indikator auf Plex-Covern *(nachgetragen 2026-12-07)*
- **Beschreibung & Nutzerverhalten:** Gesehene Plex-Titel tragen oben rechts ein quadratisches Feld mit Häkchen, proportional zur Covergröße, ohne Text auf dem Artwork. Requests-Titel tragen stattdessen den runden Requests-Status (`REQ-003`); beide Formen kommen nie zusammen vor.
- **Betroffene Module & Systeme:** `:domain` (`SeenIndicatorPolicy`, `RequestsStatusPolicy`), `:core:designsystem` (`VelvetSeenIndicatorOverlay`), `:features:browse` (`EpisodeRow`), `:features:discover`
- **Status:** 🟢 DONE – Umgesetzt (`c1a5509`). *Eintrag nachgetragen (Hygiene-Befund §5).*

#### `HOME-001` – Dynamischer Trending-Hero-Slider auf der Startseite
- **Beschreibung & Nutzerverhalten:** Ersetzt den statischen „Weiterschauen #1“-Spotlight auf dem `HomeScreen` durch einen automatisch rotierenden, cineastischen Hero-Slider (~42 % Höhe, 3–5 Slides, Ziel 4, 7 s Auto-Rotation, `Crossfade`, `PlexTitleLogoOrText` mit `ContentScale.Fit`, dezenter Slide-Indikator) mit strikt Plex-verfügbaren Trending-/Popular-/Recently-Added-Titeln (`HomeHeroUseCase` + `MediaMatcher`) und korrekter D-Pad-Steuerung.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:domain` (`HomeHeroUseCase`, `HomeHeroSliderPolicy`), `:data` (`DataModule`), `:core:designsystem` (`VelvetHeroSlider`), `:features:browse` (`BrowseViewModel`, `HomeScreen`, `HomeScreenContent`)
- **Abnahmekriterien:**
  1. Hero zeigt nur nachweislich in Plex vorhandene Titel (Priority 1: Trending über `MediaMatcher`, Priority 2: Popular über `MediaMatcher`, Priority 3: Kürzlich hinzugefügt, Priority 4: Deterministischer Bibliotheks-Fallback; Continue Watching wird niemals als Hero-Fallback verwendet).
  2. `LEFT` und `RIGHT` im Hero wechseln die Slides mit Wraparound und konsumieren das Key-Event, sodass `LEFT` im Hero niemals die globale Sidebar öffnet; manueller Wechsel setzt den Auto-Rotation-Timer zurück.
  3. `OK`/`CENTER` öffnet die Plex-Detailseite des aktiven Slides (kein direkter Wiedergabestart).
  4. `DOWN` fokussiert direkt die erste Karte der ersten Inhaltsreihe; `UP` kehrt bei `Y = 0` zum Hero zurück und behält den aktuell aktiven Slide bei.
  5. Auto-Rotation pausiert bei inaktivem Lifecycle und verschiebt niemals den Fokus.
- **Status:** 🟢 DONE – Implementiert & auf Fire TV Stick 4K Max (`192.168.250.104:5555`) verifiziert (`HomeHeroUseCaseTest`, `testDebugUnitTest`, `:app:assembleDebug` sowie physischer D-Pad-, Detail-, Sidebar- und Logcat-Test `CRASH_HITS=0`, `SECRET_HITS=0`, `POST_REQ_HITS=0` bestanden).

#### `HOME-003` – „Kürzlich hinzugefügt“: Serienzugänge erkennbar machen (Erweiterung von `LIBRARY-005`)
- **Beschreibung & Nutzerverhalten:** Serien in „Kürzlich hinzugefügt“ zeigen auf einen Blick, was hinzugekommen ist: **Neue Serie**, **Neue Staffel**, **Neue Staffeln** (mehrere vollständige Staffeln) oder **Neue Episode(n)**, jeweils mit kurzem Detail (`1 Staffel`, `Staffel 2`, `Staffel 2–3`, `S3 E5–6`). Einzelne Episoden erwecken nie den Eindruck einer ganzen Staffel. Filme behalten „Jahr · Genre“.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:domain` (`RecentSeriesAdditionPolicy`, `RecentSeriesAdditionLabels`, `MediaItem.recentSeriesFacts` / `recentSeriesAddition`), `:integrations:plex` (`PlexMediaApi.withRecentSeriesFacts`), `:features:browse` (`BrowseViewModel.loadRecentlyAddedPage`), `:core:designsystem` (`VelvetRecentlyAddedCard`)
- **Datenbasis (am realen PMS geprüft, 2026-12-07):** Serienbibliotheken liefern in `/library/sections/{id}/recentlyAdded` einzelne Episoden mit `addedAt`; jede Staffel hat in `/library/metadata/{show}/children` ein eigenes `addedAt` (Anlage in der Bibliothek). Regel: Der Zugang ist der Schub der Episoden innerhalb von 24 h vor der neuesten. *Neue Serie* = alle Staffeln im Schub angelegt; *Neue Staffel(n)* = im Schub angelegte, vollständige Staffeln; sonst *Neue Episode(n)*. Plex weiß nicht, ob eine Staffel fertig ausgestrahlt ist: Vollständigkeit wird bei vorhandener Seerr-Verbindung über die TMDB-Episodenzahl geprüft (`SeerrRepository.getTvSeasons`, Timeout 2,5 s); ohne Seerr bleibt eine Staffel mit nur einer Episode eine Episode.
- **Design:** Seit `75fd992` nutzt die Reihe die 2:3-Home-Posterkarte wie die übrigen Posterreihen: Titel einzeilig, darunter eine Zeile „Zugangsart · Detail“ (z. B. „Neue Staffel · Staffel 2“) im Sekundärton; das Detail entfällt, bevor etwas abgeschnitten würde. Keine Overlays auf dem Poster (Kometa bleibt unberührt). *Die erste Fassung (72-dp-Streifenkarte, `5582211`) ist ersetzt.*
- **Status:** 🟢 DONE (2026-12-07) – `RecentSeriesAdditionPolicyTest`, `testDebugUnitTest`, `assembleDebug`; auf Fire TV Stick 4K Max sichtbar geprüft (`In 80 Tagen um die Welt`, `Stolz und Vorurteil` → Neue Serie; `Percy Jackson` → Neue Episoden; `JoJo's Bizarre Adventure`, `Elsbeth`, `12 12 12` → Neue Episode).

#### `HOME-004` – Home-Karten nach Sprachwechsel aktualisieren *(UX-Korrektur, erfasst 2026-12-07)*
- **Beschreibung & Nutzerverhalten:** Nach einem Wechsel der App-Sprache aktualisieren auch die bereits angezeigten Home-Karten ihre sprachabhängigen Texte (z. B. „Noch 62 Min“ ↔ „62 min left“, Zugangsart in „Kürzlich hinzugefügt“, Empfehlungs-Unterzeilen), ohne dass ein App-Neustart nötig ist. Plex-Metadaten (Titel, Genres, Bibliotheksnamen) bleiben unübersetzt.
- **Nutzen & Ziel:** Kein Sprachmix auf Home direkt nach dem Wechsel; schließt die bekannte Grenze von `DETAIL-006`.
- **Befund (Fire TV, 2026-12-07):** Nach DE → EN zeigten Seitenleiste und Einstellungen sofort Englisch, die Home-Karten aber weiter „Noch 62 Min“; erst nach App-Neustart „62 min left“. Ursache: Die Texte werden beim Laden außerhalb von Compose über `AppText` gebaut und im ViewModel-Zustand gehalten.
- **Priorität:** P2 *(Vorschlag)*
- **Betroffene Module & Systeme:** `:features:browse` (Home-ViewModel/-Zustand), `:domain` (Label-Erzeugung), `:app` (`MainActivity`, Sprachwahl)
- **Technische Abhängigkeiten:** `DETAIL-006`
- **Vorgeschlagene Abnahmekriterien:**
  1. Nach einem Sprachwechsel zeigen alle sichtbaren Home-Karten ihre sprachabhängigen Texte in der neuen Sprache, ohne App-Neustart.
  2. Fokus und Scrollposition auf Home bleiben beim Wechsel erhalten; kein Rücksprung zur Profilauswahl.
  3. Plex-Metadaten werden nicht übersetzt.
  4. Gilt in beide Richtungen (DE → EN und EN → DE); auf dem Fire TV geprüft.
- **Status:** 🟢 DONE (2026-12-07) – Restzeitzeile entsteht beim Anzeigen (`MediaItem.resumeLine()` über `AppText`), Empfehlungsgruppen halten Titel/Untertitel auf DE und EN (`RecommendationGroup.title`/`subtitle` wählen beim Lesen); Home-Karten, Reihentitel und „Kürzlich hinzugefügt“-Zeilen lesen neu, sobald sich die Configuration (App-Sprache) ändert. Kein Neuladen, ViewModel unverändert. Tests: `AppTextLanguageTest` (beide Richtungen, Plex-Metadaten unverändert). Fire TV: DE → EN und EN → DE sofort umgestellt, Scrollposition und Fokus auf der Karte erhalten. Nebenbefund (bestehend, nicht Teil von `HOME-004`): Nach Schließen der Seitenleiste mit BACK fehlt der Fokusrahmen bis zum nächsten Tastendruck – auch ohne Sprachwechsel.

---

### B. Suche und Seerr

#### `SEARCH-002` – Suchseite neu aufbauen
- **Beschreibung & Nutzerverhalten:** Eigenständige, fernbedienungsfreundliche Suchseite ohne störendes automatisches Tastatur-/Tippfenster beim Öffnen; Suchfeld und Ergebnisse sinnvoll integriert und vollständig per D-Pad bedienbar.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:features:discover` (`SearchScreen`), `:core:designsystem`
- **Technische Abhängigkeiten:** `ADR-011`, `UX-003`
- **Offene Fragen & Risiken:** Eingabekonzept auf Fire TV (On-Screen-Tastatur nur auf explizites `CENTER` im Suchfeld vs. eigene kompakte TV-Tastatur) vor Umsetzung festlegen.
- **Vorgeschlagene Abnahmekriterien:** Beim Öffnen der Suche erscheint kein ungefragtes Tippfenster; Eingabe, Löschen und Navigation in die Trefferliste funktionieren komplett per Fire-TV-Fernbedienung.
- **Status:** 🟢 Implementiert; Fire-TV-Eingabe, Fokusfluss über alle Plex-/Seerr-Sektionen und Zurücknavigieren physisch verifiziert (`f19dd98`).
- **Vorgeschlagener Meilenstein:** **M6.5**

#### `SEARCH-003` – Gemeinsame Plex-/Seerr-Ergebnisliste
- **Beschreibung & Nutzerverhalten:** Plex-Inhalte und Seerr-Katalogergebnisse erscheinen gemäß `SEARCH-001` in einer gemeinsamen Ergebnisliste mit klarer Unterscheidung zwischen vorhandenen und anfragbaren Inhalten sowie sinnvoller Deduplizierung; Seerr wird nur bei aktivierter Integration einbezogen.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:domain` (`UnifiedSearchUseCase`, `MediaItem`, `SettingsRepository`), `:integrations:seerr`, `:data`, `:features:discover`, `:features:settings`
- **Technische Abhängigkeiten:** `SEARCH-001`, `ADR-007` (Plex-SSO für Seerr), **`ADR-009b`** (TMDB → Plex-`ratingKey`-Matching), `SEARCH-002`
- **Offene Fragen & Risiken:** `ADR-009b` ist noch `Proposed` und muss gegen reale PMS- und Seerr-Instanz verifiziert werden; fehlende oder abweichende TMDB-IDs in Plex-Metadaten sauber als Fallback (Titel + Jahr) behandeln; Ausfall von Seerr darf lokale Plex-Suche niemals blockieren.
- **Vorgeschlagene Abnahmekriterien:** Bei deaktiviertem Seerr reine Plex-Suche; bei aktiviertem Seerr gemeinsame, deduplizierte Ergebnisliste mit klarem Status (`Verfügbar`, `Angefragt`, `Wird geladen`, `Anfragen`); bei Seerr-Fehler bleiben Plex-Treffer nutzbar.
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. Implementiert und gegen Seerr 3.5.2 + PMS (`Guid[]` TMDB-Extraktion `99ef8be`, TMDB-Cover-Fix `31e47c0`) auf Fire TV verifiziert; `ADR-009b` bleibt `Proposed`.
- **Vorgeschlagener Meilenstein:** **M6.5**

#### `SEARCH-004` – Seerr-Anfragen aus der Suche
- **Beschreibung & Nutzerverhalten:** Nicht vorhandene Titel können direkt aus der Suchergebnisliste über Seerr angefragt werden; bereits vorhandene oder angefragte Titel sind eindeutig gekennzeichnet; Statusänderungen werden nachvollziehbar dargestellt.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:integrations:seerr`, `:data`, `:domain` (`SeerrRepository`), `:features:discover`, `:features:settings`
- **Technische Abhängigkeiten:** `SEARCH-001`, `SEARCH-003`, `ADR-007` (Seerr Plex-SSO + optionale Admin-API-Key-Auth), `ADR-006` (Keystore-Ablage für Seerr-Session/Cookie)
- **Offene Fragen & Risiken:** Seerr-Benutzerberechtigungen (Auto-Approve vs. Pending, 4K-Freigabe, Serien-Staffelauswahl) gegen reale Seerr-Instanz klären.
- **Vorgeschlagene Abnahmekriterien:** Authentifizierte Anfrage über Seerr erzeugt echten Request; Status wechselt sofort nachvollziehbar auf `Angefragt`; doppelte Anfragen für bereits vorhandene/angefragte Titel werden verhindert.
- **Status:** 🟢 DONE – Vom PO am 2026-12-07 freigegeben und abgeschlossen (Bestätigung, Berechtigungs-/Fehlerpfad, anschließende Suche, Staffelwahl `SEARCH-004.1`).
- **Vorgeschlagener Meilenstein:** **M6.5**

#### `DISC-001` – Entdecken-Tab
- **Beschreibung & Nutzerverhalten:** Vollwertiger Entdecken-Bereich mit Trending-Filmen, Trending-Serien, Empfehlungen und Seerr-Integration, aus dem Titel direkt angesehen (wenn auf PMS vorhanden) oder angefragt werden können.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:features:discover` (`DiscoveryScreen`), `:integrations:seerr`, `:data`, `:domain`
- **Technische Abhängigkeiten:** Reale Seerr-Integration (`ADR-007`, `ADR-009b`), `SEARCH-003`, `SEARCH-004`
- **Offene Fragen & Risiken:** Verhalten des Entdecken-Tabs bei deaktivierter Seerr-Integration (klarer Hinweis + Link zu Einstellungen statt Mock-Daten).
- **Vorgeschlagene Abnahmekriterien:** Echte Trending-Filme/-Serien und Empfehlungen aus Seerr; lokale Verfügbarkeit korrekt markiert; direkter Sprung in Detailseite oder Anfrage möglich; keine Mock-Daten mehr im Produktivpfad.
- **Status:** 🟢 DONE – Echte Seerr-Daten (`discover/trending`, `discover/movies`, `discover/tv`, `request`), TMDB/Plex-Abgleich (`DiscoverFeedUseCase`), read-only Info-Overlay ohne Request-Abgabe sowie D-Pad-/BACK-Navigation auf Fire TV Stick 4K Max (`192.168.250.104:5555`) verifiziert (`ADR-009b` bleibt `Proposed`).
- **Vorgeschlagener Meilenstein:** **M6.5**

---

### C. Detailseiten und Empfehlungen

#### `DETAIL-001` – Ähnliche Filme und Serien
- **Beschreibung & Nutzerverhalten:** Funktionierende Empfehlungen auf Film- und Seriendetailseiten; ähnliche Titel verlinken direkt auf vorhandene Plex-Inhalte, während externe, noch nicht vorhandene Inhalte eindeutig als anfragbar/nicht lokal gekennzeichnet werden.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:integrations:plex` (`PlexMediaApi`), `:integrations:seerr`, `:data`, `:domain`, `:features:browse`
- **Technische Abhängigkeiten:** `ADR-009b` (für optionales Seerr-Matching); PMS-Endpunkt `/library/metadata/{ratingKey}/similar` (read-only prüfen)
- **Offene Fragen & Risiken:** Qualität/Verfügbarkeit von Plex-`/similar` je nach PMS-Agent; Kombination mit Seerr-Recommendations bei aktivierter Seerr-Integration abstimmen.
- **Vorgeschlagene Abnahmekriterien:** Film- und Seriendetailseiten zeigen thematisch passende ähnliche Titel; vorhandene Plex-Titel öffnen direkt die jeweilige Detailseite; fehlende externe Titel sind klar gekennzeichnet.
- **Status:** 🟢 DONE – Seerr `/api/v1/{movie|tv}/{id}/similar` mit Plex-`/library/metadata/{ratingKey}/similar`-Fallback (`DetailEnrichmentUseCase`), Ausschluss des Ausgangstitels, Deduplizierung, TMDB/Plex-Matching (`ADR-009b` bleibt `Proposed`) und Fire-TV-Abnahme auf Film- & Seriendetailseiten verifiziert.
- **Vorgeschlagener Meilenstein:** **M6.6**

#### `DETAIL-002` – Schauspieler auf Detailseiten
- **Beschreibung & Nutzerverhalten:** Cast auf Film- und Seriendetailseiten mit Namen und Porträtfotos in einer fernbedienungsfreundlichen horizontalen Reihe darstellen.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:domain` (`CastMember`-Modell), `:integrations:plex` (`PlexMediaApi`), `:core:designsystem`, `:features:browse`
- **Technische Abhängigkeiten:** PMS-`Role[]`-Metadaten (`tag`, `role`, `thumb`, `id`)
- **Offene Fragen & Risiken:** Nicht alle PMS-Einträge besitzen `Role.thumb`; sauberer Initialen-/Platzhalter-Fallback nötig; Artwork-Laden ohne Token-Leaks über Coil (`ADR-005`).
- **Vorgeschlagene Abnahmekriterien:** Cast-Reihe zeigt Porträtfotos (oder sauberen Fallback), Namen und Rollen; flüssiges D-Pad-Scrolling; Klick öffnet `DETAIL-003`.
- **Status:** 🟢 DONE – Plex-`Role[]` (`tag`, `role`, `thumb`) + Seerr-Credits-Fallback (`/api/v1/{movie|tv}/{id}`), `CastPortraitRow` mit Initialen-Fallback, Top-Center-Crop, D-Pad-Navigation & Vorschau-Overlay auf Fire TV verifiziert (`DETAIL-003` bleibt separat).
- **Vorgeschlagener Meilenstein:** **M6.6**

#### `DETAIL-003` – Actor-Detailseiten
- **Beschreibung & Nutzerverhalten:** Eigene Detailseite pro Schauspieler mit Porträtfoto, Biografie und allen Filmen/Serien aus der eigenen Plex-Bibliothek inkl. direkter Verlinkung auf die jeweiligen Plex-Detailseiten.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:domain`, `:integrations:plex`, `:integrations:seerr` (optional für Biografie/TMDB-Personendaten), `:data`, `:features:browse`, `:app` (neue Route)
- **Technische Abhängigkeiten:** `DETAIL-002`, `ADR-009b` (TMDB-Personen-API über Seerr oder Plex-Discover-Metadaten)
- **Offene Fragen & Risiken:** **Technisch noch nicht verifiziert:** Liefert der lokale PMS selbst Schauspieler-Biografien oder werden diese über Seerr/TMDB bezogen? Verhalten bei deaktiviertem Seerr definieren (Bibliotheks-Filmografie lokal über PMS, Biografie optional).
- **Vorgeschlagene Abnahmekriterien:** Klick auf Schauspieler öffnet Actor-Detailseite mit Foto, (sofern verfügbar) Biografie und allen lokalen PMS-Titeln dieser Person; jeder Titel öffnet die korrekte Film-/Seriendetailseite.
- **Vorgeschlagener Meilenstein:** **M6.6**
- **Status:** 🟢 DONE – M6.7 + M6.8 (`ActorDetailUseCase`, Seerr `/api/v1/person/{id}` mit sprachabhängigem Cache & `de -> en`-Biografie-Fallback, `/combined_credits` mit 120s-Cache, `ActorDetailScreen` mit höhenbündiger, per `Mehr anzeigen`/`Weniger anzeigen` ausklappbarer Biografie, Plex-Priorisierung, optionaler externer Read-Only-Filmografie, D-Pad- & `BACK`-Navigation)

#### `DETAIL-004` – Trailer
- **Beschreibung & Nutzerverhalten:** Trailer auf Detailseiten in einem kleinen Vorschaufenster einbinden, mit optional aktivierbarem/deaktivierbarem Autoplay.
- **Priorität:** P3
- **Betroffene Module & Systeme:** `:integrations:plex`, `:integrations:seerr`, `:playback`, `:features:browse`, `:domain` (`SettingsRepository`)
- **Technische Abhängigkeiten:** `ADR-002` (Media3), `SETTINGS-001` (Autoplay-Option)
- **Offene Fragen & Risiken:** **Technisch noch nicht verifiziert:** Quelle der Trailer-Streams! Lokale/Plex-Extras (`/library/metadata/{id}?includeExtras=1`) sind direkte HTTPS-Streams für Media3; YouTube-URLs aus TMDB/Seerr sind **nicht** direkt in Media3 abspielbar und bergen API-/ToS-Risiken. RAM-/Decoder-Konflikt bei gleichzeitigem Hauptplayer auf Fire TV Stick 4K Max (`1,63 GiB`) ausschließen.
- **Vorgeschlagene Abnahmekriterien:** Technische Machbarkeit auf Fire TV vorab verifiziert; Trailer startet im Vorschaufenster nur bei aktiviertem Autoplay oder expliziter Auslösung; sauberer Release beim Verlassen der Detailseite (`0` Decoder-Leaks).
- **Vorgeschlagener Meilenstein:** **M6.6**
- **Status:** 🟢 DONE – Vom PO am 2026-12-07 als abgeschlossen markiert. Historie: Implementiert (M6.9) – Plex-native `/library/metadata/{ratingKey}/extras`-Integration (`PlexExtra`, `PlexTrailerSelector`, `PlexMediaApi.fetchExtras`, Cache in `PlexMediaRepositoryImpl`), UI-Zustände (`Trailer lädt …` / `Trailer ansehen` / `Kein Plex-Trailer verfügbar`) ohne YouTube-/WebView-Fallback sowie native Media3-Route (`Routes.PLAYER` mit Extra-`ratingKey`). Auf dem realen PMS lieferte `/extras` aktuell `0` Einträge (`Kein Plex-Trailer verfügbar`), da Extras auf dem PMS noch nicht geladen wurden; physischer Trailer-Wiedergabetest auf Fire TV auf später verschoben.

#### `DETAIL-005` – Originale Titellogos (Detail-Heros & Player-Overlay)
- **Beschreibung & Nutzerverhalten:** Authentische Film- und Serien-Titellogos (`clearLogo`) in Film- und Serien-Detail-Heros sowie im Player-Overlay (für Serienepisoden mit Parent-Serienlogo und darunter `Sxx · Eyy – Episodentitel`), mit nahtlosem Text-Fallback.
- **Betroffene Module & Systeme:** `:domain` (`LogoSelector`, `PlaybackModels`), `:integrations:plex` (`PlexMediaApi`, `PlexPlaybackApi`), `:data` (`PlexPlaybackBackendImpl`), `:core:designsystem` (`PlexTitleLogoOrText`), `:features:browse` (`DetailHeroSection`), `:features:player` (`PlexPlayerScreen`)
- **Abnahmekriterien:** Film- & Seriendetail-Heros sowie das Player-Overlay zeigen identische aufgelöste Titellogos (`ContentScale.Fit`) oder sauberen Text-Fallback; Episoden im Player nutzen das Parent-Serienlogo mit `Sxx · Eyy – Episodentitel` darunter; alle übrigen Player-Infos bleiben erhalten.
- **Status:** 🟢 DONE – M6.10 + `DETAIL-005.1` (`LogoSelector` in `PlexMediaApi`, `PlexPlaybackApi` & `SeerrApi`, Fix für `https://`/`metadata://`-`clearLogo`-URLs in `PlexMediaApi.resolveArtworkUrl`, Seerr/TMDB-Logo-Fallback via `DetailEnrichmentUseCase.loadLogo` + `SeerrRepositoryImpl` TTL-Cache, Unit-/MockWebServer-Tests & Build bestanden; physischer Fire-TV-Abgleich für `DETAIL-005.1` steht noch aus).
- *Zusammengeführt am 2026-12-07: Die frühere Dublette „Plex-Titellogos“ (§3 F, Planungsstand) ist in diesem Eintrag aufgegangen und wurde entfernt.*

#### `DISC-002` – Personal Recommendations (*Für dich entdecken*)
- **Beschreibung & Nutzerverhalten:** Personalisierte Film- und Serienempfehlungen auf der Startseite auf Basis realer Plex-Sehsignale (`viewCount > 0`, `lastViewedAt`, Genres, Cast, Regisseure) sowie strikter Verfügbarkeitstrennung zwischen Plex-Bibliothek und externen Seerr-Entdeckungen (inkl. Read-Only-Detailansicht ohne automatische Seerr-Anfragen).
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:domain` (`PersonalRecommendationsUseCase`, `PreferenceProfileBuilder`, `RecommendationScorer`, `MediaItem`), `:integrations:plex` (`PlexMediaApi`), `:data` (`DataModule`), `:features:browse` (`BrowseViewModel`, `HomeScreenContent`)
- **Abnahmekriterien:**
  1. Reale Plex-Signale (`viewCount`, `lastViewedAt`, `Genre`, `Role`, `Director`) speisen das Präferenzprofil; unangesehene Bibliothekstitel und Continue Watching werden niemals als abgeschlossen gewertet.
  2. Deterministisches Scoring, Deduplizierung gegen gesehene Titel, Continue Watching und Hero-Slides (`HOME-001`) sowie 5-Minuten-TTL-Caching ohne Blockierung des Startseiten-Starts.
  3. Plex-verfügbare Empfehlungen öffnen normale Detailseiten; externe Titel sind getrennt und öffnen ausschließlich ein Read-Only-Detail-Overlay (kein Direct Play, keine automatische Seerr-Anfrage).
  4. Fallback-Hierarchie (`VIEWING_HISTORY` → `LIBRARY_FALLBACK` → `GENERAL_DISCOVERY` → Empty State) funktioniert auch bei Offline-Seerr.
- **Status:** 🟢 DONE – Implementiert & auf Fire TV Stick 4K Max (`192.168.250.104:5555`) verifiziert (`PersonalRecommendationsUseCaseTest`, `testDebugUnitTest`, `:app:assembleDebug` sowie physischer Fire-TV-Test mit `CRASH_HITS=0`, `SECRET_HITS=0`, `POST_REQ_HITS=0` bestanden).

---

### D. Playback und Audio

#### `PLAY-001` – Episodenkennzeichnung
- **Beschreibung & Nutzerverhalten:** Im `Fortsetzen`-Button auf Serien- und Anime-Detailseiten die konkrete Folgennummer anzeigen (z. B. `Fortsetzen · S02E04 (14%)` bzw. gemäß `TERMINOLOGY.md`), konsistent über Serien, Anime und andere Serienbibliotheken.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:domain` (`SeriesDetail`), `:features:browse` (`SeriesDetailScreenContent`), `TERMINOLOGY.md`
- **Technische Abhängigkeiten:** Keine (Daten bereits vollständig in `Season.seasonNumber`, `Episode.number`, `Episode.progressPercent` vorhanden!)
- **Offene Fragen & Risiken:** Exakte Schreibweise des CTA-Labels in `TERMINOLOGY.md` abstimmen (z. B. `S02E04 fortsetzen (14%)` vs. `Fortsetzen · S02E04 (14%)`), damit der Button bei langen Zahlen nicht abgeschnitten wird.
- **Vorgeschlagene Abnahmekriterien:** Serien- und Anime-Detailseiten zeigen die korrekte Staffel-/Episodennummer (`Sxx · Eyy – Fortsetzen (XX%)`) im Fortsetzen-CTA; Unit-Tests in `SeriesDetailTest` + Fire-TV-Sichtprüfung auf *Dragon Ball Z Kai* (`S01 · E100`) und *Classroom of the Elite* (`S01 · E01`) bestanden.
- **Status:** 🟢 DONE (2026-12-07) – Die Episodenkennzeichnung hängt überall am Plex-Medientyp (`type=episode`), nicht an vorhandenen Staffel-/Episodennummern: `PlexMediaPartInfo.isEpisode` neu, Player-Untertitel (`SxxEyy`) und OSD-Metazeile (`PlayerMetaLine.episode`) nur für Episoden, Film-Metazeile nur für Nicht-Episoden. Weiterschauen-Karten (`resumeSubtitle`) und Detail-CTA waren bereits typbasiert. Gegenprobe: Unit-Tests mit Film mit `index`/`parentIndex`/`grandparentTitle` (kein Code) und Episode (Code), `PlayerOsdFormatTest`; auf Fire TV Weiterschauen sichtbar geprüft (`The Green Knight` ohne, `Elle` mit `S1 E2`). Keine Wiedergabe gestartet. Serienepisoden zuvor verifiziert (`Classroom of the Elite`, `Dragon Ball Z Kai`).
- **Vorgeschlagener Meilenstein:** **M6.7** *(vorgezogen als Quick-Win)*

#### `PLAY-002` – Audiooptionen
- **Beschreibung & Nutzerverhalten:** Strukturierte Audiooptionen (Ausgabeformate, Passthrough-Möglichkeiten, Dialog Boost, Lautheitsnormalisierung anhand vorhandener Plex-Metadaten) unter ehrlicher Berücksichtigung der technischen Grenzen von Media3, Fire OS 8, Fire TV Stick 4K Max und Amazon Home Theater (2 × Echo Studio).
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:playback` (`DeviceCapabilityProbe`, `PlaybackPlanner`, `PlexPlaybackSession`), `:integrations:plex` (`PlexPlaybackApi`), `:domain`, `:data`, `:features:settings`
- **Technische Abhängigkeiten:** Hardware-Fähigkeiten `AFTKRT` + 2 × Echo Studio (`ADR-002`, `ADR-003`)
- **Offene Fragen & Risiken:** **Technisch noch nicht verifiziert:**
  - Passthrough-Verhalten von Fire OS 8 über WLAN-Home-Theater (DD+ / Atmos vs. PCM-Decode).
  - Dialog Boost (Media3 `AudioProcessor` vs. Android `LoudnessEnhancer` wirkt nur bei PCM-Decode, **nicht** bei Bitstream-Passthrough!).
  - Vorhandensein von Plex-Lautheitsmetadaten (`loudness`, `gain`, `peak`) auf dem realen PMS.
- **Vorgeschlagene Abnahmekriterien:** Vorab-Spike dokumentiert reale Hardwaregrenzen ehrlich; nur nachweislich wirksame Audiooptionen werden angeboten (keine wirkungslosen Placebo-Schalter); keine Regression bei DD+ / 5.1-Ausgabe auf den Echo Studios.
- **Vorgeschlagener Meilenstein:** **M6.7**
- **Aktueller Stand (PLAY-002 Phase 1 – abgeschlossen, Phase 2/Loudness offen):** `PlexAudioStreamInfo`, `PreferredAudioLanguage` (`Plex-Standard`, `Deutsch`, `Englisch`, `Original`), `PlaybackStreamDto`-Audio-Mapping, DataStore-Persistenz (`SettingsRepositoryImpl`), `AudioTrackSelectionPolicy`, `PlaybackTrackMapper`-Bitrate/Layout/Standard-Details, `Einstellungen → Wiedergabe & Audio`, `PlexPlayerViewModel`-Integration sowie `TrackSelectionPanel` (`Standard`-Badge, Codec, Kanal-Layout, Bitrate) implementiert & per Unit-Tests sowie physischem Fire-TV-Test (`Whalefall` `DIRECT_PLAY` `h264/eac3` 5.1 DD+) verifiziert. Loudness Normalization / PCM-DSP bleibt außerhalb von Phase 1 offen.
- **Status:** 🟡 Phase 1 DONE (Tonspur- und Sprachwahl, `d63d497`); Phase 2 (Passthrough, Dialog Boost, Lautheit) offen.

#### `PLAY-003` – Intro überspringen
- **Beschreibung & Nutzerverhalten:** Erkannte Plex-Intro-Marker während der Wiedergabe als ruhigen, fernbedienungsfreundlichen Skip-Button im Player anbieten. Automatisches Überspringen ist nicht Teil dieses Milestones.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:domain` (`PlaybackModels`), `:integrations:plex` (`PlexPlaybackApi`), `:playback` (`PlexPlaybackSession`), `:features:player`, `:features:settings`
- **Technische Abhängigkeiten:** PMS-Marker-Metadaten (`GET /library/metadata/{ratingKey}?includeMarkers=1` → `Marker[type="intro"]`), `ADR-003`
- **Aktueller Stand (implementiert, Fire-TV-verifiziert):** `GET /library/metadata/{ratingKey}?includeMarkers=1` wird robust als fehlendes, einzelnes oder Array-Markerfeld gemappt. Gültige Intro-Intervalle werden gegen die Mediendauer geprüft; `PlaybackSkipStateMachine` verhindert Wiedererscheinen nach Skip/Dismiss innerhalb desselben Wiedergabedurchlaufs. Beim Erscheinen erhält `Intro überspringen` automatisch D-Pad-Fokus (übergangsbezogen, ohne Fokus-Loops), blendet konkurrierende untere Player-Steuerelemente aus und lässt sich per `CENTER` sofort überspringen oder per `BACK` ohne Verlassen des Players ausblenden. Auf AFTKRT mit Episode `181892` (`990–23364 ms`) inkl. Auto-Fokus, `CENTER`-Seek auf `23364 ms`, `BACK`-Dismissal und sauberer Fokus-Wiederherstellung verifiziert.
- **Offene Fragen & Risiken:** Fehlende oder ungültige Marker werden ignoriert. Breitere Regressionen für weitere Episode-Übergänge bleiben Teil der Gesamt-QA.
- **Abnahmekriterien:** Bei vorhandenem Intro-Marker erscheint der Skip-Button exakt im Zeitfenster; `CENTER` springt sauber an `endTimeOffset`; bei fehlenden Markern keine UI-Störung.
- **Vorgeschlagener Meilenstein:** **M6.7**
- **Status:** 🟢 DONE (2026-12-07) – Skip-Button umgesetzt und Fire-TV-verifiziert (`8c61027`, `e5b5c00`). Neu: Einstellung *Player → Intro und Abspann automatisch überspringen* (Standard: aus, DataStore `auto_skip_markers_enabled`). Ist sie an, springt der Player bei laufender Wiedergabe einmal ans Marker-Ende wie beim Tastendruck; pausiert, beim Spulen oder nach einem Sprung zurück in den Marker passiert nichts (`PlaybackSkipStateMachine.autoSkip`, `PlaybackSkipStateMachineTest`, `SettingsRepositoryImplTest`).

#### `PLAY-004` – Abspann überspringen
- **Beschreibung & Nutzerverhalten:** Erkannte Plex-Credits-Marker am Film-/Episodenende als Skip-Funktion (bzw. Übergang zum Ende/nächster Episode) anbieten; optional automatisch aktivierbar.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:domain` (`PlaybackModels`), `:integrations:plex` (`PlexPlaybackApi`), `:playback` (`PlexPlaybackSession`, `PlaybackSyncController`), `:features:player`, `:features:settings`
- **Technische Abhängigkeiten:** `PLAY-003` (gemeinsame Marker-Infrastruktur `includeMarkers=1` → `Marker[type="credits"]`)
- **Aktueller Stand (implementiert, Fire-TV-verifiziert):** Nutzt die gemeinsame `includeMarkers=1`-Infrastruktur (`Marker[type="credits"]`) und `PlaybackSkipStateMachine` (typbasiertes Tracking unabhängig von identischen PMS-Marker-IDs). Im Credits-Intervall erscheint `Abspann überspringen` mit automatischem D-Pad-Fokus, ausgeblendeten unteren Player-Steuerelementen, `BACK`-Dismissal und deterministischem Seek ans Ende (`durationMs` → `STATE_ENDED` / `WIEDERGABE BEENDET` ohne doppelten Episodenwechsel). Auf AFTKRT mit Episode `181892` (`3488012–3577792 ms` → Seek auf `3577792 ms` / `STATE_ENDED`) verifiziert.
- **Offene Fragen & Risiken:** Automatisches Überspringen per Einstellung sowie breitere Scrobble-/Episodenwechsel-Regressionen bleiben optionaler Feinschliff für `M6.8` / Gesamt-QA.
- **Abnahmekriterien:** Bei vorhandenem Credits-Marker erscheint `Abspann überspringen` im Zeitfenster mit Auto-Fokus, `CENTER` springt sauber an `endTimeOffset`/`durationMs` bis `STATE_ENDED`.
- **Vorgeschlagener Meilenstein:** **M6.7**
- **Status:** 🟢 DONE (2026-12-07) – Skip-Button umgesetzt und Fire-TV-verifiziert (`e5b5c00`); automatisches Überspringen über dieselbe Einstellung wie `PLAY-003` (Standard: aus). Beim finalen Abspann-Marker folgt danach das Ende-Overlay bzw. die nächste Folge (`PLAY-006`).

#### `PLAY-005` – Videoqualität (Standardqualität & Wechsel während der Wiedergabe)
- **Beschreibung & Nutzerverhalten:** Festlegung einer Standard-Videoqualität in den Einstellungen (z. B. Original / Direct Play, 1080p, 720p bzw. Bitraten-Stufen) sowie Möglichkeit zur gezielten Qualitätsänderung direkt während der laufenden Wiedergabe im Player-Menü.
- **Nutzen & Ziel:** Volle Kontrolle über Direct Play vs. Transcoding bei begrenzter Bandbreite oder problematischen Streams, ohne den Player verlassen zu müssen.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:domain` (`PlaybackModels`, `SettingsRepository`), `:data` (`SettingsRepositoryImpl`), `:playback` (`PlaybackPlanner`, `PlexPlaybackSession`), `:integrations:plex` (`PlexPlaybackApi`), `:features:player`, `:features:settings`
- **Technische Abhängigkeiten:** `ADR-002` (Media3), `ADR-003` (Direct Play / HLS Transcode), `SETTINGS-001`
- **Aktueller Stand (implementiert, Unit-/MockWebServer-Tests & Debug-Build bestanden; Live-PMS-/Fire-TV-Laufzeitprüfung ausstehend):**
  - `VideoQualityPreference` (`:domain`: `Original`, `1080p (12 Mbit/s)`, `720p (8 Mbit/s)`, `720p (4 Mbit/s)`, `480p (2 Mbit/s)`) mit DataStore-Persistenz (`SettingsRepositoryImpl`, Standard `Original`) und Einstellungszeile unter *Wiedergabe & Audio* (`STANDARD-VIDEOQUALITÄT`).
  - `PlaybackPlanner.plan` erzwingt bei `Original` unverändertes Verhalten; begrenzte Profile bleiben im `DIRECT_PLAY`/`DIRECT_STREAM`, sofern reale Quellmetadaten (`videoHeight`, `videoBitrateKbps`) sicher innerhalb des Limits liegen, und planen andernfalls `TRANSCODE` mit Plex-Parametern (`maxVideoBitrate`, `videoBitrate`, `videoResolution`, `videoQuality=100`).
  - `PlexPlayerViewModel.switchVideoQuality` führt einen transaktionalen Session-Wechsel unter Erhalt von Position, Play/Pause-Status sowie Audio-/Untertitelwahl durch (mit Suppression von `STATE_ENDED`/Auto-Play während des Wechsels und sauberer Session-Freigabe).
  - Player-HUD & Seitenpanel (`TrackPanelType.QUALITY`) zeigen *Angefordert* und *Effektiv* getrennt im Velvet-Gallery-Design.
- **Offene Fragen & Risiken:** Echte PMS-Entscheidungsantwort und Bitraten-/Auflösungs-Einhaltung durch den Universal Transcoder sowie Live-Umschaltung auf dem Fire TV Stick 4K Max (`192.168.250.104:5555`) müssen noch auf Hardware verifiziert werden.
- **Status:** 🟢 DONE – Vom PO am 2026-12-07 als abgeschlossen markiert *(Unit-Tests & Build bestanden)*

#### `PLAY-006` – Automatische nächste Serienfolge
- **Beschreibung & Nutzerverhalten:** Nach dem Ende einer Serienfolge wird automatisch die chronologisch nächste Episode über einen sichtbaren, jederzeit abbrechbaren Countdown gestartet. Die Funktion gilt ausschließlich für Serien (niemals für Filme) und ist in den Einstellungen konfigurierbar sowie vollständig deaktivierbar.
- **Nutzen & Ziel:** Komfortables Binge-Watching von Serien und Anime auf dem Fire TV ohne manuelle Rückkehr zur Detailseite zwischen zwei Episoden.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:domain` (`SeriesDetail`, `SettingsRepository`), `:data` (`SettingsRepositoryImpl`), `:integrations:plex` (`PlexMediaApi`), `:playback` (`PlexPlaybackSession`, `PlaybackSyncController`), `:features:player`, `:features:settings`
- **Technische Abhängigkeiten:** `ADR-003` (sauberes Session-Cleanup & `/:/scrobble` der beendeten Episode), `PLAY-004` (Zusammenspiel mit Credits-Skip), `SETTINGS-001`
- **Aktueller Stand (vollständig implementiert & auf Fire TV verifiziert):**
  - `ResolveNextEpisodeUseCase` (`:domain`) ermittelt streng chronologisch die unmittelbar nächste verfügbare Episode (ignoriert `watched`-Status, trennt `Staffel 0` Specials sauber von regulären Staffeln, unterstützt >12 Staffeln via begrenzter Parallelität in `PlexMediaApi`, schützt Filme/Extras via `parentSeriesRatingKey == null`).
  - `NextEpisodeCountdownStateMachine` (`:playback`) steuert den Countdown (Standard `3 s`, konfigurierbar `1–10 s`, komplett deaktivierbar in `SettingsRepositoryImpl`), mit Idempotenz gegen doppelte `STATE_ENDED`-Events, Stale-Key-Schutz und Lifecycle-Abbruch.
  - `PlexPlayerScreen` zeigt bei vorhandener Folge den Velvet-Gallery-Next-Episode-Screen mit Episoden-Artwork, Serientitel/`clearLogo`, `Sxx · Eyy`, Episodentitel, Kurzbeschreibung, Countdown-Fortschritt, `Jetzt abspielen` (initial fokussiert), `Abbrechen` (bzw. `Erneut abspielen` / `Zurück`) sowie `BACK`-Abbruch.
  - Auf AFTKRT (`192.168.250.104:5555`) verifiziert:
    - *12 12 12*: `181892` (`S01E01`) → 3-s-Countdown → Auto-Play `181893` (`S01E02`), `BACK`-Abbruch auf `181893`, Sofortstart `182626` (`S01E03`).
    - *Test A (Settings & Persistenz)*: `Wiedergabe & Audio` (`Ein`/`3 Sekunden` Default) → Deaktivieren (`Aus`/`Deaktiviert`) über Navigation & Force-Stop-Restart → Reaktivieren & Wertänderung (`4 Sekunden`) über Force-Stop-Restart.
    - *Test B (Staffelübergang)*: *After Life* `3702` (`S01E06`) → Next-Episode-Screen `S02 · E01` → Auto-Play `3690` (`S02E01`, `DIRECT_PLAY`, ohne Specials).
    - *Test C (Serienende)*: *After Life* `3688` (`S03E06`) → `WIEDERGABE BEENDET` ohne erfundenen Folge-Eintrag, `Erneut abspielen` & `Zurück` verifiziert.
    - *Test D (Backgrounding)*: `KEYCODE_HOME` während aktivem Countdown auf `3691` (`S02E02`) → `BACKGROUND_PAUSE` + `STOP_CLEANUP`, kein Hintergrund-Start nach >6 s, sauberer Resume.
- **Status:** 🟢 DONE – Abgeschlossen *(vollständig auf Fire TV verifiziert)*

#### `PLAY-007` – Player-OSD 2.0 & Playback-UX *(übergeordnetes Feature, erfasst 2026-12-05)*
- **Beschreibung & Nutzerverhalten:** Das On-Screen Display während der Wiedergabe wird als zusammenhängende, hochwertige und fernbedienungsgerechte Oberfläche überarbeitet, nicht durch einzelne zusätzliche Schaltflächen. Neu sind die Aktion „Nächste Folge“ während der Serienwiedergabe und direktes 10-Sekunden-Springen per D-Pad bei geschlossenem OSD. Bestehende Steuerung (Play/Pause, ±10 s, Timeline, Scrubbing, Untertitel, Audio, Qualität, Intro/Abspann überspringen, Ende-Overlay) wird im Gesamtkonzept gestalterisch aufeinander abgestimmt (Chromatic Velvet).
- **Ist-Stand (Code-Befund `745277b`, `PlexPlayerScreen.kt`):**
  - Sechs gleich gestaltete Pillen in einer Reihe (`-10 s`, `Pause`, `+10 s`, `Qualität · …`, `Audio · …`, `Untertitel · …`).
  - Amber-Versalienzeile oben.
  - Fokussierte Timeline als gerahmter Kasten mit Hinweis „← / →“.
  - Bei geschlossenem OSD springt `LEFT` / `RIGHT` bereits ±10 s, **öffnet dabei aber das OSD** (`showHud = true`).
  - Nächste Folge gibt es nur im Ende-Overlay (`PLAY-006`).
  - Bei Intro- oder Abspann-Markern wird die untere Leiste ausgeblendet (`hideLowerControls`).
- **Priorität (Vorschlag):** P2 gesamt; `PLAY-007.2` (nächste Folge) und `PLAY-007.3` (direktes Springen) als P1-Kandidaten, weil sie häufig genutzt werden und klar abgegrenzt sind. Festlegung und Freigabe durch den PO.
- **Teilbereiche:**
  - **`PLAY-007.1` – OSD-Redesign:** Hierarchie, Gruppierung, Typografie, Fokusdarstellung, Zustände (Designauftrag: Designsystem Chromatic Velvet, Abschnitt 13).
  - **`PLAY-007.2` – Nächste Folge im OSD:** nur bei episodischen Inhalten.
  - **`PLAY-007.3` – Direktes ±10-s-Springen ohne OSD:** Änderung an bestehendem Verhalten, separate Freigabe erforderlich.
  - **`PLAY-007.4` – Abstimmung der bestehenden Steuerung:** Track-Panels, Überspring-Aktionen, Ende-Overlay und Medientasten an dieselben Tokens und dieselbe Fokussprache anpassen, ohne Logikänderung.
- **Vorgeschlagene Abnahmekriterien:**
  - **A – Nächste Folge (`PLAY-007.2`):**
    1. Die Aktion erscheint ausschließlich bei Serien bzw. episodischen Inhalten, nie bei Filmen oder Extras.
    2. Der nächste Titel ist eindeutig erkennbar: Episodennummer (bei Staffelwechsel inkl. Staffel) und Episodentitel, sofern vorhanden.
    3. `OK` auf der Aktion startet die nächste Folge.
    4. Bei der letzten Folge einer Staffel wird die erste Folge der nächsten regulären Staffel angeboten (Specials / Staffel 0 ausgenommen).
    5. Bei der letzten Folge der Serie oder wenn keine nächste Folge ermittelbar ist, entfällt die Aktion ohne Platzhalter und ohne Fehlermeldung.
    6. Die Ermittlung folgt derselben Chronologie wie `PLAY-006` (`ResolveNextEpisodeUseCase`). Das Ende-Overlay aus `PLAY-006` bleibt unverändert.
    7. Fortschritt und Wiedergabestatus der verlassenen Folge werden wie beim regulären Verlassen des Players gemeldet (Nachweis durch den Playback Specialist).
  - **B – Direktes Springen (`PLAY-007.3`):**
    1. Bei laufender Wiedergabe und geschlossenem OSD springt `LEFT` 10 s zurück und `RIGHT` 10 s vor.
    2. Das OSD bleibt dabei geschlossen. Eine kurze, nicht fokussierbare Sprung-Rückmeldung ist erlaubt (Gestaltung siehe Designauftrag).
    3. Die Wiedergabe läuft nach dem Sprung ohne Unterbrechung weiter (kein Wechsel in Pause, kein erneutes Laden sichtbar).
    4. Der Sprung löst keine andere Navigation aus (kein Verlassen des Players, keine Sidebar, kein Fokuswechsel).
    5. Gehaltene Tasten nutzen die bestehende Beschleunigung (`SeekController`), unverändert.
    6. Bei geöffnetem OSD gelten unverändert dessen Fokus- und Steuerlogik (`LEFT` / `RIGHT` bewegen den Fokus bzw. spulen auf der Timeline).
    7. Bei geöffnetem Panel, im Fehlerzustand und im Ende-Overlay springt `LEFT` / `RIGHT` nicht (wie heute).
  - **C – Gesamt-OSD (`PLAY-007.1` / `.4`):**
    1. Alle bestehenden Player-Funktionen bleiben erreichbar; keine Funktion entfällt ohne PO-Entscheidung.
    2. Die visuelle Hierarchie ist eindeutig: Play/Pause ist die stärkste Aktion, Einstellungen sind nachgeordnet.
    3. Die Steuerleiste behält ihre Position in allen Zuständen (Film, Serie, letzte Folge, Intro / Abspann, Puffern).
    4. Fokus, Farben und Typografie folgen Chromatic Velvet; kein Amber oder Grün im Player.
    5. Lesbarkeit aus typischer Sitzentfernung (ca. 3 m) auf hellem und dunklem Bild ist auf dem Fire TV Stick 4K Max abgenommen.
    6. Jede Taste hat in jedem Zustand ein dokumentiertes Ziel; keine Fokus-Sackgassen.
- **Betroffene Module & Systeme (zu prüfen):** `:features:player` (`PlexPlayerScreen`, `PlexPlayerHudOverlay`, `TrackSelectionPanel`, `NextEpisodeEndOverlay`), `:core:designsystem` (`CinemaPillButton`, Fokus-Tokens), `:playback` (`SeekController`, `NextEpisodeCountdownStateMachine`, nur lesend bzw. unverändert), `:domain` (`ResolveNextEpisodeUseCase`)
- **Abhängigkeiten:**
  - **Bestehende Einträge:**
    - `UX-001` (Player-Design, allgemein)
    - `PLAY-001` (Episodenkennzeichnung)
    - `PLAY-003` / `PLAY-004` (Überspring-Aktionen)
    - `PLAY-005` (Qualität im Player)
    - `PLAY-006` (Ende-Overlay, Next-Episode-Logik)
    - `PLAY-002` (Audio-Panel)
    - `DETAIL-005` (Titellogo im Player)
    - `NAV-001` (BACK-Kette)
  - **ADRs:**
    - `ADR-002` (Media3)
    - `ADR-003` (`PlexPlaybackSession`)
    - `ADR-004` (`SurfaceView`, Player-Struktur)
    - `ADR-011` (Compose for TV)
    - `ADR-013` (Gerätevielfalt, Safe Area)
  - **Rollen:**
    - **Playback Specialist:** Sprungverhalten, Scrobble / Fortschritt beim vorzeitigen Folgenwechsel, Decoder- und Speicherwirkung des Vorschaubilds.
    - **System Architect:** Abgrenzung UI-Schicht vs. `:playback`.
    - **Creative Director:** Designauftrag.
  - **Begriffe:** `TERMINOLOGY.md` §3 – Begriff für die OSD-Aktion („Nächste Folge“) ist festzulegen (Konflikt mit der Vermeidungsliste zu „Als Nächstes“).
- **Offene Fragen & Risiken:**
  - `PLAY-007.3` ändert bestehendes Verhalten (OSD öffnet heute beim Springen).
  - Gleiche Behandlung der Medientasten ⏪ ⏩ ist eine PO-Entscheidung.
  - Steuerleiste bei Überspring-Aktionen sichtbar lassen (heute ausgeblendet).
  - Entscheidungen E-P-1 bis E-P-8 im Designauftrag.
- **Designkonzept:** Designsystem Chromatic Velvet, Abschnitt 13 „Player-OSD und Playback-UX – Stille Bühne“, **Fassung 7.1 vom 2026-12-06** (ersetzt Fassung 7; Unslop-Politur H1, M1–M4, L1) mit Mockups `p1` bis `p9`. Enthält:
  - E-P-1 bis E-P-8 (bestätigt)
  - Tastenmatrix (13.9), Kontrastnachweis (13.12)
  - 12 Akzeptanzkriterien für die Implementierung (13.14)
  - Übergabe an Android Lead und Playback Specialist (13.15)
- **Umsetzungsstand (2026-12-06, Design-Durchlauf):** `PLAY-007.1`–`.4` umgesetzt (`8bfba90` … `2572bd8`); Fassung-7.1-Politur in `PlayerOsd.kt` umgesetzt (Scrims, `text-secondary`, feste 40-dp-Einstellungen mit Wert-Label, Transportabstand 16 dp, ⏮/⏭ 40 dp, Puffer-Bogen, Überspring-Aktion bei 320 dp, Ende-Overlay). Abgleich je Kriterium: `docs/design/06-design-system-implementation-pass.md` §4. **Offen:** physische Abnahme AC 12 auf Fire TV und Overscan-Prüfpunkt Puffer-Bogen (≈ 519 dp) durch den Playback Specialist.
- **Vorgeschlagener Meilenstein:** keiner *(nicht zugeordnet; fachlich Fortsetzung von M6.7)*
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. `PLAY-007.1`–`.4` umgesetzt (`8bfba90`, `e88ea04`, `76f4ab0`, `2572bd8`), Politur nach Fassung 7.1 (`b21fe78`), Überspring-Fokus (`9882767`, `259b1fc`).

#### `PLAY-008` – Kapitelsprünge im Player *(nachgetragen 2026-12-07)*
- **Beschreibung & Nutzerverhalten:** Hat ein Titel Plex-Kapitel, springen die Transporttasten im OSD zum vorigen/nächsten Kapitel; Kapitelgrenzen sind in der Timeline als Lücken sichtbar. Ohne Kapitel bleibt es bei Folgen- bzw. ±10-s-Schritten.
- **Betroffene Module & Systeme:** `:integrations:plex` (`PlexPlaybackApi`, `includeChapters=1`), `:domain` (`PlaybackModels`), `:features:player` (`PlayerOsd`, `PlexPlayerScreen`)
- **Status:** 🟢 DONE – Umgesetzt (`98e0fef`, `eeb33ce`, Test-Mocks `a9608ea`).

---

### E. Settings

#### `SETTINGS-001` – Settings neu strukturieren
- **Beschreibung & Nutzerverhalten:** Umbau der bisher flachen Einstellungsliste in eine übersichtliche, fernbedienungsfreundliche Struktur mit Kategorien und Untermenüs (Wiedergabe · Audio & Untertitel · Darstellung & Themes · Suche & Seerr · Mediatheken · Trailer & Empfehlungen · Allgemein & System) bei Beibehaltung der strikten Trennung zur `Entwicklerdiagnose` (`ADR-010`).
- **Priorität:** P2 *(abschließend nach Umsetzung der wesentlichen neuen Features)*
- **Betroffene Module & Systeme:** `:features:settings` (`SettingsScreen`, neue Unter-Screens/Pane-Navigation), `:app`, `:core:designsystem`
- **Technische Abhängigkeiten:** Einstellungen aus **M6.4** (Themes), **M6.5** (Seerr-Aktivierung & Auth), **M6.6** (Trailer-Autoplay), **M6.7** (Audiooptionen, Auto-Skip Intro/Abspann)
- **Offene Fragen & Risiken:** Zwei-Spalten-Master/Detail-Layout vs. Unter-Routen auf Fire TV ergonomisch bewerten; bestehende Mediathekenverwaltung und `Entwicklerdiagnose` nahtlos migrieren.
- **Vorgeschlagene Abnahmekriterien:** Alle 7 Kategorien übersichtlich per D-Pad erreichbar; keine lange unstrukturierte Liste mehr; `Entwicklerdiagnose` bleibt sauber separiert; alle gespeicherten Einstellungen überleben App-Neustart.
- **Vorgeschlagener Meilenstein:** **M6.8**
- **Status:** 🟢 DONE – Umgesetzt & auf Fire TV Stick 4K Max (`192.168.250.104:5555`) verifiziert (`SettingsHierarchyTest`, `AppNavigationPolicyTest`, Unit-Test-Suite, Debug-APK & physische UI-/Fokus-/Theme-Prüfung). Umgesetzte Fassung: zweistufige Settings-Hierarchie mit 5 Kategorien (`Wiedergabe & Audio`, `Darstellung`, `Server & Konten`, `Über Plexflix`, `Diagnose & Erweitert`) und eigenen Unterseiten (`SettingsCategory`, `SettingsNavigationState`); Einstieg über die Sidebar beginnt auf der Startseite, `BACK` kehrt mit Fokuswiederherstellung zurück (`NAV-001`). *Zusammengeführt am 2026-12-07 mit der früheren Dublette „Settings Information Architecture & Navigation“.*

#### `SETTINGS-002` – Individuelle Mediatheken-Icons
- **Beschreibung & Nutzerverhalten:** Der Nutzer kann in den Einstellungen jeder Plex-Mediathek ein eigenes Symbol aus einer kuratierten, vorgegebenen Icon-Auswahl zuweisen (kein freier Icon-Upload, kein Icon-Editor). Nicht angepasste Mediatheken behalten ein sinnvolles Standard-Icon anhand ihres Bibliothekstyps. Das zugewiesene Icon wird konsistent in der Sidebar und an weiteren geeigneten Stellen angezeigt; die Auswahl ist vollständig per Fire-TV-Fernbedienung bedienbar.
- **Priorität:** P2 *(Settings / Personalisierung)*
- **Betroffene Module & Systeme:** `:domain` (`SettingsRepository`, kuratiertes Icon-Enum/Mapping), `:data` (`SettingsRepositoryImpl` – DataStore-Persistenz per `librarySectionId`), `:core:designsystem` (`PlezySidebar`), `:features:settings` (`SettingsScreen`)
- **Technische Abhängigkeiten:** **D1** (stabile Mediathekenidentität über Plex-`librarySectionId` und korrektes Sidebar-Routing); beim späteren Settings-Konzept (`SETTINGS-001` / M6.8) visuell mitdenken.
- **Offene Fragen & Risiken:** Kuratierte Auswahl geeigneter Material-/TV-Symbole vor Umsetzung festlegen; verwaiste Zuordnungen für entfernte PMS-Mediatheken müssen fehlertolerant ignoriert werden; Umbenennen oder Umsortieren einer Mediathek darf die Zuordnung nicht verlieren.
- **Vorgeschlagene Abnahmekriterien:**
  1. Jede Mediathek kann unabhängig über die stabile Plex-`librarySectionId` angepasst werden (nicht über Name oder Listenposition).
  2. Kuratierte Symbolauswahl ohne freien Upload; dauerhafte lokale Speicherung.
  3. Konsistente Darstellung in der Sidebar und weiteren geeigneten Stellen; sinnvolles Typ-Standard-Icon für nicht angepasste Mediatheken.
  4. Umbenennen/Umsortieren erhält die Zuordnung; entfernte Mediatheken verursachen keine Fehler durch verwaiste Einträge.
  5. Vollständig per Fire-TV-Fernbedienung bedienbar.
- **Vorgeschlagener Meilenstein / Arbeitspaket:** **Velvet Gallery 2.0 · D5 (Screen-Refinement)** *(Implementierung erst nach Freigabe von D5)*
- **Status:** Geplant *(nicht freigegeben)*

#### `DETAIL-006` – Bilinguale Plexflix-Oberfläche *(konsolidiert ehem. `SETTINGS-003`)*
- **Beschreibung & Nutzerverhalten:** Vollständige Unterstützung von Deutsch und Englisch für die gesamte Plexflix-Oberfläche mit expliziter Sprachauswahl in den Einstellungen (ohne automatisches Umschalten ohne Nutzeraktion). Alle UI-Texte werden ausschließlich über zentrale Android-String-Ressourcen (`values/` und `values-de/`) bezogen; Plex-Metadaten und Originaltitel werden nicht ungewollt übersetzt.
- **Nutzen & Ziel:** Saubere, konsistente Mehrsprachigkeit (DE/EN) ohne Sprachmix im UI und dauerhafte Nutzerwahl auf dem Fire TV.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:core:designsystem` (`values/strings.xml`, `values-de/strings.xml`), `:features:browse`, `:features:discover`, `:features:player`, `:features:settings`, `:data` (DataStore-Persistenz), `:app`
- **Technische Abhängigkeiten:** `SETTINGS-001` (Sprachwahl in Einstellungen), `TERMINOLOGY.md` (einheitliche DE/EN-Fachbegriffe)
- **Offene Fragen & Risiken:** Migration noch verbliebener älterer fest codierter UI-Texte in Detail-, Player-, Discover- und Settings-Screens auf String-Ressourcen; App-Locale-Wechsel unter Android 11 / API 30 (`AppCompatDelegate.setApplicationLocales` vs. Configuration-Wrapper) sauber testen.
- **Vorgeschlagene Abnahmekriterien:**
  1. Vollständige Unterstützung von Deutsch und Englisch auf allen Screens.
  2. Sprache ist über die Einstellungen explizit auswählbar und wird dauerhaft gespeichert.
  3. Alle UI-Texte stammen aus zentralen String-Ressourcen; keine fest codierten sichtbaren UI-Texte in Screens oder Komponenten.
  4. Keine ungewollte Übersetzung von Plex-Metadaten, Film-/Serientiteln oder Originalnamen.
- **Vorgeschlagener Meilenstein:** **M6.8**
- **Status:** 🟢 DONE (2026-12-07) – Compose-Texte kommen aus `values/` + `values-de/` (`stringResource`); Texte außerhalb von Compose (Domain, Data, Integrationen, Playback, ViewModels) folgen der App-Sprache über `AppText.pick(de, en)` in `:core:common`, gesetzt in `MainActivity` zusammen mit der Locale. Sprachwahl unter *Einstellungen → Über → App-Sprache* (DataStore). Auf dem Fire TV geprüft: Wechsel DE → EN → DE wirkt sofort auf Navigation und Einstellungen. Grenzen: bereits geladene Inhalte (z. B. „Noch 62 Min“ auf Home-Karten) wechseln erst beim nächsten Laden bzw. App-Neustart; Plex-Metadaten (Titel, Genres, Bibliotheksnamen) werden bewusst nicht übersetzt; technische Begriffe der Entwicklerdiagnose bleiben unverändert. Test: `AppTextLanguageTest`.

---

### F. Weitere vorgemerkte Velvet-Gallery-2.0- & Plattform-Features

#### `SCREENSAVER-001` – Cinematischer Screensaver *(konsolidiert ehem. `UX-007`)*
- **Beschreibung & Nutzerverhalten:** Optionaler, ruhiger Fullscreen-Bildschirmschoner mit großflächigen Empfehlungen (Film- und Serien-Artworks) aus der eigenen Plex-Bibliothek. Über dem vollflächigen Artwork wird ausschließlich der Titel eingeblendet (keine Buttons, keine Metadaten, keine Badges), begleitet von ruhigen, hochwertigen Übergängen. Aktivierung nach konfigurierbarer Inaktivitätszeit.
- **Nutzen & Ziel:** Hochwertige Wohnzimmer-Ästhetik bei Inaktivität und dezente Entdeckung eigener Bibliothekstitel im Stil von Velvet Gallery.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:features:browse`, `:core:designsystem`, `:domain` (`SettingsRepository`), `:data` (`SettingsRepositoryImpl`), `:app`
- **Technische Abhängigkeiten:** `DESIGN-001`, `SETTINGS-001` (Konfiguration der Inaktivitätszeit), Coil-Artwork-Caching (RAM-Budget auf `AFTKRT`)
- **Offene Fragen & Risiken:** Zusammenspiel mit dem Fire-OS-System-Screensaver (WakeLock vs. App-Inaktivitäts-Timer), Verhalten während pausierter Wiedergabe (darf Playback-Session/AP3 nicht stören).
- **Vorgeschlagene Abnahmekriterien:**
  1. Optionaler Screensaver in den Einstellungen aktivierbar/deaktivierbar inkl. konfigurierbarer Inaktivitätszeit.
  2. Vollflächige Film- und Serien-Artworks aus der eigenen Plex-Bibliothek.
  3. Ausschließlich der Titel wird über dem Artwork eingeblendet.
  4. Ruhige, ruckelfreie Übergänge ohne Overdraw-Probleme auf Fire TV 4K Max.
  5. Sauberes D-Pad- und `BACK`-Verhalten (sofortiges Beenden bzw. optionales Öffnen der Detailseite).
- **Vorgeschlagener Meilenstein:** **M6.8**
- **Status:** Geplant *(nicht freigegeben)*

#### `LIBRARY-003` – Sortierung und Filter für Mediatheken *(konsolidiert ehem. `LIBRARY-001`)*
- **Beschreibung & Nutzerverhalten:** Strukturierte Sortierung (z. B. A–Z, Zuletzt hinzugefügt, Erscheinungsjahr, Bewertung), Filtermöglichkeiten für relevante Medientypen/Eigenschaften (z. B. Alle, Ungesehen, 4K/HDR, Genre) sowie eine alphabetische Schnellnavigation bzw. Alphabet-Leiste (`# A–Z`) innerhalb jeder Mediathek.
- **Nutzen & Ziel:** Schnelles Auffinden von Titeln in großen Plex-Mediatheken (80+ Filme/Serien) ausschließlich per Fire-TV-Fernbedienung.
- **Priorität:** P2
- **Betroffene Module & Systeme:** `:domain` (Sortier-/Filtermodelle), `:integrations:plex` (`PlexMediaApi`), `:features:browse` (`LibrarySectionScreen`, `BrowseViewModel`), `:core:designsystem`
- **Technische Abhängigkeiten:** **D1** (stabile Mediatheken-Navigation per `librarySectionId`), hohe Cover-Dichte (`VELVET_GALLERY_2_DESIGN_CONCEPT.md`)
- **Offene Fragen & Risiken:** Clientseitige vs. PMS-seitige Sortierung/Filterung bei sehr großen Bibliotheken; Fokus-Übergang zwischen Raster, Filterleiste und Alphabet-Leiste ohne Fokusverlust.
- **Vorgeschlagene Abnahmekriterien:**
  1. Sortierung der Inhalte innerhalb einer Mediathek per Fire-TV-Fernbedienung.
  2. Filtermöglichkeiten für relevante Medientypen und Eigenschaften.
  3. Alphabetische Navigation bzw. Alphabet-Leiste vollständig per D-Pad bedienbar.
  4. Gewählte Sortierung und Filter bleiben beim Zurückkehren aus einer Detailseite sinnvoll erhalten.
- **Vorgeschlagener Meilenstein:** **M6.6**
- **Status:** 🟢 **DONE** *(Abgeschlossen & auf Fire TV Stick 4K Max `192.168.250.104:5555` verifiziert: vollständige Mediatheken-Paginierung in `PlexMediaApi.fetchSectionItems` statt 80er-Limit (`1414 Titel` in `Filme`), `LibraryBrowserPolicy` mit 6 Sortiermodi (`Titel A–Z`, `Titel Z–A`, `Zuletzt hinzugefügt`, `Zuletzt aktualisiert`, `Jahr (neu → alt)`, `Jahr (alt → neu)`), `Alle`/`Filme`/`Serien`- & `Ungesehen`-Filter, `sortTitle`/Artikel-Behandlung (`"The "` zählt nicht als `"T"`), vertikaler rahmenloser Alphabet-Leiste rechts mit farblicher Aktiv-Markierung, Sofort-Sprung beim Scrollen und Verbleib des Fokus in der Leiste bis `LEFT`, sowie Mediatheken-Direktöffnung in `BROWSE` via `LibraryDestinationMemory(defaultDestination = LibraryDestination.BROWSE)` & `UP`-Fix in `LibraryContextNavigation`)*

#### `LIBRARY-004` – Echte Plex-Sammlungen
- **Beschreibung & Nutzerverhalten:** Der eigenständige Level-2-Bereich `Sammlungen` liest die realen Plex-Collections einer Mediathek und öffnet anschließend deren Inhaltsraster. Er bleibt strikt von `Durchsuchen` getrennt.
- **Status:** 🟢 **DONE** *(Abgeschlossen & auf Fire TV Stick 4K Max `192.168.250.104:5555` verifiziert: `PlexCollection`-Domainmodell, paginierte Endpunkte `/library/sections/{sectionId}/collections` & `/library/collections/{collectionId}/children` mit `/library/metadata/{collectionId}/children`-404-Fallback in `PlexMediaApi`, In-Memory-TTL-Cache & Progress-Invalidierung in `PlexMediaRepositoryImpl`, 16:9-Velvet-Gallery-Sammlungskarten in `LibraryCollectionsDestination`, sowie `LibraryCollectionDetailScreen` über `Routes.COLLECTION_DETAIL` mit `LIBRARY-003`-Sortierung/Filter/Alphabet-Leiste und Fokus-Wiederherstellung bei `BACK`)*
- **Abhängigkeiten:** `PlexMediaApi`, `MediaRepository`, Fokus-Rückkehr zum ursprünglichen Collection-Card.

#### `BRAND-001` – Finales Plexflix-Branding (App-Icon, Launcher, Splashscreen, Navigation)
- **Beschreibung & Nutzerverhalten:** Einheitliche Finalisierung der Plexflix-Markenassets für App-Icon, Fire-TV-Launcher-Icon (`UX-006`), 1,5s-Splashscreen und Floating Navigation über die zentrale Branding-Komponente (`PlexflixWordmarkLogo` / `PlexflixBrandPlaceholder`).
- **Nutzen & Ziel:** Durchgängiger, professioneller Markenauftritt vom Fire-TV-Launcher bis in die App.
- **Priorität:** P1 *(abhängig von finalen Design-Assets)*
- **Betroffene Module & Systeme:** `:app` (`res/mipmap*`, `res/drawable*`), `:core:designsystem` (`VelvetFocusAndBrand`, `res/drawable-nodpi`)
- **Technische Abhängigkeiten:** `UX-006` (Fire-OS-8-Launcher-Verifikation)
- **Vorgeschlagener Meilenstein:** **M6.4 / M6.8 (Branding-Abschluss)**
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. Wortmarke in Splash und Navigation; Launcher-Icon (graues P, 70 %) und TV-Banner aus der freigegebenen Grafik (`66e9553`, `89fa305`, `c315cdd`, `a015775`).

---

#### `NAV-001` – D-Pad Navigation, Back-Handling und Exit-Bestätigung
- **Beschreibung & Nutzerverhalten:** Kontextabhängige D-Pad-`LEFT`-Navigation (`focusManager.moveFocus(FocusDirection.Left)` vor dem Öffnen der Sidebar am linken Rand von Top-Level-Inhalten), einheitliche zentrale Back-Prioritätskette (`AppNavigationPolicy`: Exit-Dialog → offene Sidebar → sekundärer UI-Zustand → Detail/Player zurück → Top-Level-Unterseite → Home → Exit-Bestätigungsdialog) sowie neue untere Sidebar-Aktionsleiste mit `Einstellungen` (Zahnrad) und `Verlassen` (Power-Icon). Die App schließt sich ausschließlich über die explizite Bestätigung im Exit-Dialog.
- **Priorität:** P1
- **Betroffene Module & Systeme:** `:domain` (`AppNavigationPolicy`), `:core:designsystem` (`VelvetOverlaySidebar`, `ExitConfirmationDialog`), `:features:discover` (`SearchScreen`), `:app` (`MainActivity`)
- **Status:** 🟢 DONE – Umgesetzt & auf Fire TV Stick 4K Max (`192.168.250.104:5555`) verifiziert (`AppNavigationPolicyTest`, Unit-Test-Suite, Debug-APK & physische D-Pad-/Back-/Exit-Prüfung).

---


## 4. Wunschfeatures des Product Owners (erfasst 2026-12-05)

> [!IMPORTANT]
> Erfasst durch den Creative Director als **Produkt- und Backlog-Arbeit**. Das ist **keine Umsetzungsfreigabe**. Alle Prioritäten sind **Vorschläge**; festgelegt werden sie vom Product Owner. Technische Aussagen sind nur dann als Befund formuliert, wenn sie im Code oder in den Dokumenten belegt sind. Alles andere steht unter **„Technische Fragen (zu prüfen)“** und geht an die Prüfung durch den System Architect (§6). Bestehende Entscheidungen (`DESIGN-001`, `SEARCH-001`, `THEMES-001`, `UX-002`, M5 E-S-1 bis E-S-9, Leitplanken 12.11) bleiben unverändert. Wo ein Wunsch eine Entscheidung berührt, ist das ausdrücklich als PO-Frage markiert.
>
> Ist ein Verhalten heute **fehlerhaft** (statt nur unvollständig), gehört es als Bug in den Bug-Tracker und nicht in diese Einträge. Die Einträge beschreiben nur das Zielbild.

### 4.1 Zuordnung Wunsch → Backlog-Eintrag

| # | Wunsch | Eintrag | Art | Bezug zu Bestehendem |
| :--- | :--- | :--- | :--- | :--- |
| 1 | Titel-Logos für Requests-Medien mit typografischem Fallback | `REQ-001` | Neu (Erweiterung) | Baut auf `DETAIL-005` (DONE, inkl. Seerr/TMDB-Logo-Fallback) auf; die Requests-Filmseite nutzt `PlexTitleLogoOrText` bereits |
| 2 | Genre und Requests-Status auf Posterkarten getrennt | `UX-011` | Neu | Requests-Karten zeigen heute „Jahr · Statuswort“ statt „Jahr · Genre“ (`148d58a`) |
| 3 | Requests-Anfragedialog im Chromatic-Velvet-Stil | `REQ-002` | Neu | `SEARCH-004` / `SEARCH-004.1`, kompakter Dialog (`019ca4a`), Spezifikation M5 §11 |
| 4 | Subtile Sidebar-Slide-Animation mit Bezier-Kurve | `UX-012` | Neu, **berührt Entscheidung** | `UX-002` („ohne horizontalen Slide-In“), `docs/design/05-production-overlay-sidebar.md` |
| 5 | Sidebar-Blur & Transluzenz neu bewerten | `UX-013` | Neu (Bewertung) | `UX-002`, `docs/design/05-…`, `experiments/blurcmp`, Debug-Modell `OverlayBlurDecision` |
| 6 | Home-Informationsarchitektur überarbeiten | `HOME-002` | Neu | `HOME-001`, `DISC-002`, M5 P5 (`1c32ce1`) |
| 7 | Such-Loading und Scrollposition | `SEARCH-005` | Neu | `SEARCH-002`, `UX-003`; Teilkorrekturen in `148d58a` / `e874d17` |
| 8 | Discover-Detailseiten: Scroll & Fokuswiederherstellung | `DISC-003` | Neu | `UX-003`, `NAV-001`, Muster aus `LIBRARY-004` |
| 9 | Automatische 1080p-Oberflächenauflösung für schwächere Geräte | `PERF-001` | Neu (nur Architekturprüfung) | `ADR-013` (2 × Fire TV Stick 4K), `ADR-004` (Display-Mode-/24p-Switching), `PLAY-005` |
| 10 | Einheitliche Requests-Statusdarstellung | `REQ-003` | Neu, **bündelt Rest-Scope** | M5 Leitplanke 2; großteils umgesetzt (`9f49e13`, `148d58a`, `e874d17`) |

Kein Wunsch ersetzt einen bestehenden Eintrag. Es wurde nichts stillschweigend zusammengeführt. `REQ-003` erfasst nur den **noch offenen Rest** der verbindlichen Leitplanke 2 und dient als Abnahmeklammer.

### 4.2 Einträge

#### `REQ-001` – Titel-Logos für Requests-Medien mit typografischem Fallback
- **Ziel:** Requests-Titel (nicht in Plex) wirken genauso cineastisch wie Plex-Titel. Wo ein Originallogo existiert, erscheint es. Sonst greift ein gestalteter Manrope-Titel und kein beliebiger Text.
- **Nutzerproblem:** Ohne Logo wirken Requests-Titel wie „Titel zweiter Klasse“. Der Bruch zwischen Plex-Hero (Logo) und Requests-Hero (Text) macht den Wechsel der Quelle unnötig sichtbar.
- **Gewünschtes Verhalten:** Auf allen großen Requests-Flächen wird das Titellogo gezeigt. Fehlt es oder lädt es nicht, wird ohne Flackern auf den typografischen Fallback gewechselt (Manrope, Größen- und Zeilenregeln wie im Designsystem §10). Logo und Fallback belegen dieselbe Fläche, damit Aktionen und Metazeile nicht springen.
- **Akzeptanzkriterien:**
  1. Jede in der Designfrage festgelegte Requests-Fläche zeigt ein vorhandenes Logo mit korrektem Seitenverhältnis (`ContentScale.Fit`) in derselben Maximalbox wie Plex-Logos.
  2. Ist kein Logo vorhanden oder ladbar, erscheint der typografische Fallback ohne sichtbaren Zwischenzustand (kein Text-Logo-Text-Wechsel).
  3. Lange Titel umbrechen höchstens zweizeilig; Metazeile und Aktionen bleiben an ihrer Position.
  4. Dunkle Logos bleiben auf dunklen Backdrops lesbar (Regel aus §10, keine Ad-hoc-Effekte).
  5. Keine neuen Bilddienste oder Dependencies (`ADR-005`).
- **Designfragen:** Welche Flächen gehören dazu (Requests-Filmseite ✓, Requests-Serienseite nach SE3, Discover-Hero, Such-Fokuspanel)? Ist der Fallback im Such-Fokuspanel kleiner als im Hero? Wie wird bei sehr hellen Logos der Kontrast gesichert?
- **Technische Fragen (zu prüfen):** Ist-Abdeckung je Fläche (die Requests-Filmseite nutzt `PlexTitleLogoOrText` und `TitleLogoState` bereits); Reuse von `DetailEnrichmentUseCase.loadLogo` und dem TTL-Cache für Listen- und Hero-Kontexte ohne zusätzliche Requests pro Karte.
- **Abhängigkeiten:** `DETAIL-005`, SE3 (Serien), `REQ-003` (gemeinsame Requests-Hero-Fläche).
- **Priorisierungsvorschlag:** P2
- **Umsetzungsstand (2026-12-06):** Requests-Film- und Requests-Serienseite zeigen das Seerr/TMDB-Logo (`getMediaLogo`, gleiche Box wie Plex, `ContentScale.Fit`), sonst den Manrope-Titel (`detail-title`, zwei Zeilen). Discover-Hero lädt Logos nur für die Hero-Slides (Plex-Clear-Logo bzw. Seerr/TMDB, Zuordnung über ID und Typ). Such-Fokuspanel bleibt typografisch (Designfrage offen). Details: `docs/design/06-design-system-implementation-pass.md` §3.
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. Titellogos auf Requests-Detailseiten und im Discover-Hero über Plex-Online-Metadaten, typografischer Fallback zweizeilig (`77d5dd9`, `f99bd93`).

#### `UX-011` – Genre und Requests-Status auf Posterkarten getrennt darstellen
- **Ziel:** Auf Requests-Posterkarten sind Genre (Inhalt) und Requests-Status (Verfügbarkeit) gleichzeitig erkennbar, ohne dass das eine das andere verdrängt.
- **Nutzerproblem:** Heute ersetzt bei Requests-Karten das Statuswort das Genre („Jahr · Statuswort“; Plex-Karten zeigen „Jahr · Genre“). Wer stöbert, verliert die inhaltliche Orientierung. Außerdem steht der Status doppelt (Badge und Wort), das Genre gar nicht.
- **Gewünschtes Verhalten:** Der Status lebt in einer eigenen, festen Statuszone (runder Badge oben rechts nach M5 §12.6, optional das Statuswort). Das Genre bleibt Teil der Inhalts-Caption. Plex- und Requests-Karten haben dieselbe Caption-Grammatik; nur die Statuszone unterscheidet sie.
- **Akzeptanzkriterien:**
  1. Genre und Status erscheinen nie im selben Textslot und ersetzen sich nicht gegenseitig.
  2. Plex- und Requests-Karten gleicher Größe haben identische Caption-Höhe (kein Zeilensprung in gemischten Reihen).
  3. Größe S bleibt ungefüllt (Leitplanke 4): höchstens Badge plus einzeilige Caption; Zusatzinfo erst im Fokus.
  4. Rund (Requests) und quadratisch (Plex „Gesehen“) bleiben ohne Farbe unterscheidbar (Leitplanke 3).
  5. Statusfarben und Icons kommen ausschließlich aus `RequestsStatusPolicy`.
- **Designfragen:** Wohin kommt das Statuswort (zweite Caption-Zeile vs. nur im Fokus vs. entfällt zugunsten des Badges)? Erstes Genre oder bis zu zwei? Verhalten bei fehlendem Genre? *(Achtung: Das Statuswort unter Postern ab Größe M ist Teil der Fassung 5. Eine Änderung ist eine PO-Entscheidung.)*
- **Technische Fragen (zu prüfen):** Liefern Requests-Listen (Discover, Suche, Home-Reihen) Genres ohne Zusatzabfrage pro Karte (Genre-ID → Name)?
- **Abhängigkeiten:** `REQ-003`, M5 §12.6, `HOME-002` (gemischte Reihen).
- **Priorisierungsvorschlag:** P2 *(P1, falls der PO den Genre-Verlust als Informationsfehler wertet)*
- **Status:** Erfasst *(nicht freigegeben)*

#### `REQ-002` – Requests-Anfragedialog im Chromatic-Velvet-Stil
- **Ziel:** Der Anfragedialog (Film-Bestätigung, Staffelwahl, Bestätigung) fühlt sich wie Teil von Chromatic Velvet an und nicht wie ein System-Dialog.
- **Nutzerproblem:** Der Dialog ist funktional (`SEARCH-004`, kompaktiert in `019ca4a`), weicht aber visuell vom Designsystem ab. Das bricht die Atmosphäre an genau der Stelle, an der eine bewusste Entscheidung fällt.
- **Gewünschtes Verhalten:** Velvet-Oberfläche über dem abgedunkelten Routen-Raum; Crimson nur für die primäre Aktion und den Fokus; Staffelzeilen mit den Status-Icons aus §12.6; ruhige Typohierarchie (Manrope-Titel, Inter-Text). Inhaltlich und logisch bleibt alles gleich: `isRequestable`, `SeerrSeasonSelectionPolicy`, Bestätigungsschritt und Fehlerpfade.
- **Akzeptanzkriterien:**
  1. Der Dialog nutzt ausschließlich Designsystem-Tokens (Raum, Velvet-Fläche, Crimson-Aktion, `#F43F5E`-Fokuskontur, Statusfarben ohne Blau).
  2. Nicht wählbare Staffeln (verfügbar / angefragt) sind ohne Farbe erkennbar (Icon plus Wort).
  3. `BACK` schließt den Dialog ohne Anfrage; Fokus kehrt zum auslösenden Element zurück.
  4. Fehler- und Berechtigungszustände haben gestaltete Varianten (kein Toast-only).
  5. Keine Änderung an Anfrage-Logik, Endpunkten oder Bestätigungspflicht.
- **Designfragen:** Startfokus in der Bestätigung (heutige M5-Spezifikation: primäre Aktion) – beibehalten oder „Abbrechen“ als sichere Vorgabe? Panel-Breite bei vielen Staffeln (Scrollen im Dialog vs. eigene Staffelwahl-Seite wie M5 §11)? Wird 4K angeboten? *(`is4k` ist heute ungenutzt; das ist eine Produktfrage und kein Teil dieses Eintrags.)*
- **Technische Fragen (zu prüfen):** Welche Dialogteile sind geteilte Komponenten (Suche, Discover, Requests-Detailseite), damit die Gestaltung nur an einer Stelle greift?
- **Abhängigkeiten:** `SEARCH-004` (reale Request-Abnahme weiterhin offen), SE3 (Serienseite), `REQ-003`.
- **Priorisierungsvorschlag:** P2
- **Umsetzungsstand (2026-12-06):** Auf der Requests-Serienseite ersetzt die Staffelliste nach Designsystem 11.3 den Staffel-Dialog; die Bestätigung nutzt den kompakten Velvet-Dialog (`SeerrRequestConfirmDialog`) mit Auswahlzusammenfassung. Der alte Staffel-Dialog bleibt nur für Serien ohne TMDB-ID erreichbar und ist gestalterisch unverändert.
- **Status:** 🟢 DONE – Vom PO am 2026-12-07 freigegeben und abgeschlossen (Staffelliste nach Designsystem 11.3 auf der Requests-Serienseite `e4c4fea`, kompakter Velvet-Bestätigungsdialog).

#### `UX-012` – Subtile Sidebar-Slide-Animation mit Bezier-Kurve
- **Ziel:** Das Öffnen und Schließen der Sidebar fühlt sich physisch und hochwertig an (kurzer, weich auslaufender Weg) statt eines reinen Einblendens.
- **Nutzerproblem:** Reines Alpha-Einblenden wirkt flach. Ein großer Slide würde dagegen unruhig wirken und die Blur-Fläche sichtbar „mitziehen“.
- **Gewünschtes Verhalten:** Kleiner horizontaler Versatz (Größenordnung 16–24 dp, nicht die volle Breite), kombiniert mit Alpha, auf einer Ease-out-Kurve beim Öffnen und einer kürzeren Ease-in-Kurve beim Schließen. Der Inhalt darunter bewegt sich nicht.
- **Akzeptanzkriterien:**
  1. Öffnen und Schließen nutzen eine definierte kubische Bezier-Kurve und definierte Dauern (Werte legt die Designentscheidung fest).
  2. Der Versatz ist auf den festgelegten dp-Wert begrenzt; kein Slide über die volle Breite.
  3. Die Blur- bzw. Transluzenzfläche bleibt während der Bewegung synchron zur Sidebar (kein Nachziehen, keine Kante).
  4. Kein sichtbarer Frame-Drop auf Fire TV Stick 4K Max (Messmethode legt der System Architect fest).
  5. Schnelles `LEFT` / `RIGHT` / `BACK` während der Animation führt nicht zu Fokusverlust (`NAV-001`).
- **PO-Entscheidung erforderlich:** `UX-002` hält fest: „blendet **ohne horizontalen Slide-In** … ein“. Dieser Wunsch ändert das. Zusätzlich widersprechen sich die Dokumente: `docs/design/05-production-overlay-sidebar.md` beschreibt „offset and alpha (360 ms enter, 240 ms exit)“. Welcher Stand gilt, ist vor jeder Gestaltung zu klären.
- **Designfragen:** Kurven-Vorschlag zur Bewertung: Öffnen `cubic-bezier(0.2, 0, 0, 1)` ca. 300 ms, Schließen `cubic-bezier(0.4, 0, 1, 1)` ca. 200 ms. Wandert der Dim-Layer mit oder blendet er nur?
- **Technische Fragen (zu prüfen):** Kosten einer bewegten Blur-Region im Live-Capture-Pfad (PixelCopy). Alternativ: Blur fest, nur Inhalt bewegt.
- **Abhängigkeiten:** `UX-013` (gemeinsam entscheiden), `UX-002`, `NAV-001`, `PERF-001`.
- **Priorisierungsvorschlag:** P3 *(Polish; erst nach `UX-013`)*
- **Status:** Erfasst *(nicht freigegeben)*

#### `UX-013` – Sidebar-Blur und transluzente Oberfläche neu bewerten
- **Ziel:** Eine erneute gestalterische **und** technische Bewertung, wie die Sidebar-Oberfläche aussehen soll, mit einer begründeten Empfehlung an den PO. Das ist keine Implementierung.
- **Nutzerproblem:** Die heutige Lösung ist ein Live-Blur (8 px, ohne Tönung, 10 % Dim; „material UI/thermal cost“ laut `docs/design/05`). Sie trägt ein bekanntes Leistungsrisiko und erzeugt je nach Untergrund unterschiedliche Lesbarkeit. Außerdem ist die Dokumentation widersprüchlich („vorab berechneter Kawase-Blur“ in `UX-002` vs. Live-Capture in `docs/design/05`).
- **Gewünschtes Verhalten (Ergebnis der Bewertung):** Varianten im Vergleich, jeweils als Mockup über identischen Untergründen (hell, dunkel, unruhig):
  - **A:** Live-Blur wie heute.
  - **B:** Einmaliger Snapshot-Blur beim Öffnen.
  - **C:** Getönte transluzente Velvet-Fläche ohne Blur, abgeleitet aus dem Routen-Raum.
  - **D:** Hybrid mit festem Fallback (siehe `OverlayBlurDecision`: Blur oder Tönung, einmal pro Öffnen entschieden).
- **Akzeptanzkriterien (für die Bewertung):**
  1. Die Lesbarkeit der Labels ist für alle Varianten auf allen Testuntergründen nachgewiesen (Kontrastziel festlegen, z. B. ≥ 4,5 : 1).
  2. Die Leistungskennzahlen je Variante sind auf realer Hardware gemessen (Frame-Zeit, Wärme / Drosselung) und nicht geschätzt.
  3. Es gibt eine klare Empfehlung inklusive Fallback-Regel für schwächere Geräte.
  4. Der Bezug zur Chromatic-Velvet-Raumlogik (Tönung aus der Route) ist dargestellt.
- **Designfragen:** Darf die Sidebar die Routenfarbe übernehmen (Raum-Tönung) oder bleibt sie neutral? Gilt `DESIGN-001` („transparente/transluzente Sidebar“) auch für eine Variante ohne Blur?
- **Technische Fragen (zu prüfen):** Ist-Pfad im Code verifizieren (Kawase vorab vs. PixelCopy live), Kosten je Variante, Verhalten bei Theme-Wechsel und auf `ADR-013`-Geräten.
- **Abhängigkeiten:** `UX-002`, `UX-012`, `PERF-001`, `DESIGN-001`.
- **Priorisierungsvorschlag:** P2 *(wegen des bekannten Wärme- und Leistungsrisikos)*
- **Status:** Erfasst *(nicht freigegeben)*

#### `HOME-002` – Home-Informationsarchitektur überarbeiten
- **Ziel:** Die Startseite beantwortet in fester Reihenfolge „Weiterschauen? → Was ist neu für mich? → Was könnte ich noch entdecken?“ mit klarer Trennung zwischen eigener Bibliothek und Requests.
- **Nutzerproblem:** Home ist durch mehrere Ausbaustufen gewachsen (Hero-Slider, Weiterschauen, „Für dich entdecken“, „Beliebt bei Requests“, „Neu in Plex“, Mediathekenreihen). Reihenfolge, Gewichtung und Quellen sind für Nutzer nicht mehr eindeutig. Requests-Inhalte konkurrieren mit eigener Bibliothek.
- **Gewünschtes Verhalten:** Zuerst Inventur der Ist-Reihen. Danach ein Zielkonzept mit fester Reihenhierarchie, einer Höchstzahl an Reihen, eindeutigen Reihentiteln (Quelle erkennbar) und einer Regel, wo Requests-Inhalte auf Home erscheinen dürfen.
- **Akzeptanzkriterien:**
  1. Es gibt eine dokumentierte Ist-Inventur (Reihe, Quelle, Sortierung, Bedingung für Leerzustand).
  2. Das Zielkonzept legt Reihenfolge, Höchstzahl und Leerzustände fest. Leere Reihen erscheinen nie.
  3. Jede Reihe ist eindeutig einer Quelle zugeordnet (Plex oder Requests); gemischte Reihen nur mit `REQ-003`-Statusdarstellung.
  4. Der erste Fokus beim Start ist definiert und stabil (`UX-003`).
  5. Hero-Slider (`HOME-001`) bleibt Plex-only, sofern der PO nichts anderes entscheidet.
- **Designfragen:** Gehören Requests-Reihen überhaupt auf Home oder nur in Discover? Position von „Weiterschauen“ relativ zum Hero? Pro Mediathek eine Reihe oder eine kuratierte Auswahl?
- **Technische Fragen (zu prüfen):** Ladezeit und Startup-Readiness (`StartupReadinessPolicy`) bei geänderter Reihenzahl, Caching je Reihe.
- **Abhängigkeiten:** `HOME-001`, `DISC-002`, `UX-011`, `REQ-003`, `UX-003`.
- **Priorisierungsvorschlag:** P2 *(Designkonzept zuerst, Umsetzung erst danach)*
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. Feste Reihenfolge Hero → Weiterschauen → Für dich empfohlen → Entdecken → Kürzlich hinzugefügt → übrige Gruppen (`HomeRowPolicy`, auch für Fokuswiederherstellung und erste Reihe), Kartenbuttons und Kachel „Mehr entdecken“ (`6fdab85`).

#### `SEARCH-005` – Such-Loading und Scrollposition verbessern
- **Ziel:** Suchen fühlt sich ruhig und verlässlich an. Laden ist sichtbar, aber nie störend, und die Position bleibt beim Zurückkehren erhalten.
- **Nutzerproblem:** Bei neuen Eingaben und beim Zurückkehren aus Detailseiten kann es zu leeren Zwischenständen, flackernden Treffern oder einer verlorenen Position kommen. Teilkorrekturen gibt es in `148d58a` und `e874d17`; das Gesamtbild ist noch nicht festgelegt.
- **Gewünschtes Verhalten:**
  - Vorhandene Treffer bleiben stehen, bis neue da sind; ein dezenter Ladeindikator erscheint in der Statuszeile.
  - Bei einer leeren Erstsuche gibt es gestaltete Platzhalter statt einer leeren Fläche.
  - Bei Rückkehr aus einer Detailseite sind der fokussierte Treffer, der Gruppen-Scroll und der vertikale Scroll wiederhergestellt.
  - Bei einer neuen Suchanfrage beginnt die Liste oben.
- **Akzeptanzkriterien:**
  1. Kein Leerflash zwischen zwei Treffermengen derselben Sitzung.
  2. Ein Ladezustand ist erst nach einer Schwelle sichtbar (Wert festlegen) und verschwindet ohne Layoutsprung.
  3. `BACK` aus einer Detailseite stellt den zuletzt fokussierten Treffer sichtbar und fokussiert wieder her.
  4. Eine neue Suchanfrage setzt den Scroll auf den Anfang; die BACK-Kette nach §12.4 bleibt unverändert.
  5. Bei einem Quellenausfall bleibt die Statuszeile die einzige Fehlerfläche (Leitplanke 5).
- **Designfragen:** Platzhalterform (Skeleton-Poster vs. ruhiger Statustext)? Indikator in der Statuszeile oder im Suchfeld?
- **Technische Fragen (zu prüfen):** Welche Restfälle bestehen nach `e874d17` noch? *(Ist ein Restfall ein Fehlverhalten, wird er als Bug erfasst.)* Welche Zustände überleben Prozess- oder Konfigurationswechsel?
- **Abhängigkeiten:** `SEARCH-002`, `UX-003`, `DISC-003` (gemeinsames Wiederherstellungsmuster).
- **Priorisierungsvorschlag:** P1
- **Status:** 🟢 DONE – Vom PO am 2026-12-07 als abgeschlossen markiert.

#### `DISC-003` – Discover-Detailseiten: Scrollposition und Fokuswiederherstellung
- **Ziel:** Wer aus Discover in eine Detailseite und weiter (Besetzung → Personenseite → Titel) navigiert, kommt mit `BACK` exakt dort an, wo er war.
- **Nutzerproblem:** Ketten wie „Discover-Reihe → Requests-Filmseite → Darsteller → anderer Titel → zurück“ verlieren Position oder Fokus. Wer stöbert, muss sich neu orientieren.
- **Gewünschtes Verhalten:** Jede Ebene merkt sich den fokussierten Inhalt, den Reihen-Scroll und den vertikalen Scroll. `BACK` stellt alle drei wieder her. Detailseiten öffnen immer oben (Hero) mit definiertem Startfokus, außer bei der Rückkehr.
- **Akzeptanzkriterien:**
  1. Discover-Reihe: Rückkehr stellt die Karte, den horizontalen und den vertikalen Scroll wieder her.
  2. Detailseite (Plex und Requests): Rückkehr aus Personenseite oder Ähnlichen Titeln stellt die Sektion und die Karte wieder her.
  3. Neues Öffnen einer Detailseite beginnt bei Offset 0 mit Fokus auf der primären Aktion (`UX-003`).
  4. Auch über drei oder mehr Ebenen kein Fokusverlust auf ein unsichtbares Element.
  5. Das Verhalten ist auf Fire TV Stick 4K Max physisch verifiziert.
- **Designfragen:** Kurze Fokus-Hervorhebung nach Rückkehr (Orientierungshilfe) oder kommentarlose Wiederherstellung?
- **Technische Fragen (zu prüfen):** Wiederverwendung des Musters aus `LIBRARY-004` / `LibraryDestinationMemory`, Zustandsspeicherung pro Back-Stack-Eintrag. Lieferung der Reihen bei der Rückkehr stabil (keine Neusortierung)?
- **Abhängigkeiten:** `UX-003`, `NAV-001`, `SEARCH-005`, `DETAIL-001` bis `DETAIL-003`.
- **Umsetzungsstand 2026-12-07:** Discover-Ebene umgesetzt. Rückkehr aus der Detailseite (NAV-002) sowie aus der Sidebar (`BACK` oder erneut „Entdecken“) stellt Karte, Reihen- und Seiten-Scroll wieder her; Ersatzfokus über den Dialog-Restore-Pfad (Nachbar, nächste Sektion, sonst Hero). Auf Fire TV Stick 4K Max geprüft: Cover → `BACK` → `OK`, Cover → `BACK` → `BACK`, weit gescrollte zweite Reihe, Detailseite → `BACK`. Offen: Kriterien 2 und 4 (Detailseiten-Ketten über Personenseite / Ähnliche Titel).
- **Priorisierungsvorschlag:** P1
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. Fokussierte Karte bleibt erhalten, wenn die Sidebar über Discover schließt (`932453f`).

#### `PERF-001` – Automatische 1080p-Oberflächenauflösung für schwächere Geräte
- **Ziel:** Auf leistungsschwächeren Geräten läuft die Oberfläche flüssig, indem sie (falls machbar) mit 1080p statt nativer Auflösung gerendert wird, ohne die Videowiedergabe zu beeinträchtigen.
- **Nutzerproblem:** Großflächige Artworks, Blur und Animationen kosten auf schwächeren Fire-TV-Geräten Leistung. Ruckeln untergräbt den cineastischen Anspruch.
- **Gewünschtes Verhalten:** Das Gerät wird klassifiziert und die UI-Auflösung automatisch gewählt; optional mit einem Override in den Einstellungen. Die Videoebene bleibt davon unberührt (4K / HDR weiterhin nativ).
- **Akzeptanzkriterien (vorläufig, gültig erst nach Machbarkeitsprüfung):**
  1. Die Videowiedergabe (Auflösung, HDR, Framerate-Switching) ist nachweislich unverändert.
  2. Die UI-Layoutgeometrie bleibt identisch (Referenz 960 × 540 dp); nur die Renderauflösung ändert sich.
  3. Die Geräteklassifizierung ist dokumentiert und testbar.
  4. Ein messbarer Gewinn (Frame-Zeit / Wärme) auf mindestens einem Zielgerät ist belegt.
- **Designfragen:** Ist der Override sichtbar (Darstellung → „Oberflächenauflösung: Automatisch / 1080p / Nativ“) oder ein reiner Automatismus? Akzeptable Schärfeeinbußen bei Typografie und Logos?
- **Technische Fragen (zu prüfen, Machbarkeit offen):**
  - Erlaubt Fire OS einer App, die UI-Renderauflösung unabhängig vom Display-Mode zu setzen?
  - Wechselwirkung mit `ADR-004` (Display-Mode- / 24p-Switching) und der Media3-`SurfaceView`.
  - Wie rendert die App heute auf 4K-Panels?
  - Welche Geräte gelten als „schwächer“ (`ADR-013`)?
- **Abhängigkeiten:** `ADR-004`, `ADR-013`, `PLAY-005`, `UX-013`.
- **Priorisierungsvorschlag:** P3 *(vorab nur Spike durch den System Architect)*
- **Status:** Erfasst *(nicht freigegeben, Machbarkeit unbelegt)*

#### `REQ-003` – Einheitliche Requests-Statusdarstellung in allen Medienbereichen
- **Ziel:** Ein Requests-Titel zeigt überall denselben Status mit demselben Badge, Wort und Farbcode (M5 Fassung 5, Leitplanke 2), aus genau einer Quelle (`RequestsStatusPolicy`).
- **Nutzerproblem:** Der Status wurde historisch an mehreren Stellen eigenständig gemappt. Seit `9f49e13` ist das zentralisiert. Ob alle Flächen (inkl. Home, Ähnliche Titel, Personenseiten, Staffelzeilen) die Policy tatsächlich nutzen, ist noch nicht vollständig abgenommen.
- **Gewünschtes Verhalten:** Eine Abdeckungsmatrix (Fläche × Kartengröße × Status) wird erstellt und vollständig erfüllt. Statusänderungen nach einer Anfrage werden auf allen sichtbaren Flächen konsistent nachgezogen.
- **Akzeptanzkriterien:**
  1. Die Abdeckungsmatrix ist dokumentiert: Suche, Discover (Reihen und Hero), Home-Reihen, Ähnliche Titel, Personen-Credits, Requests-Detailseiten, Staffelzeilen, Anfragedialog.
  2. Jede Fläche nutzt `RequestsStatusPolicy` und `RequestsStatusBadge`; es gibt keine lokalen Mappings.
  3. Die Badgegrößen S / M / L und die Wortregel sind je Kartengröße eingehalten; kein Blau, kein Crimson für Status.
  4. „Nicht erreichbar“ erscheint als Quellenfehler und nicht als Kartenstatus (Leitplanke 5).
  5. Nach einer erfolgreichen Anfrage zeigen alle Flächen der laufenden Sitzung „Angefragt“, ohne Neustart.
- **Designfragen:** Darstellung „Teilweise verfügbar“ bei Serien vor SE3? Status im Hero (Statuszeile) vs. auf der Karte – identisches Wort?
- **Technische Fragen (zu prüfen):** Restabdeckung (welche Flächen fehlen noch), Cache-Invalidierung nach einer Anfrage über Repositories hinweg.
- **Abhängigkeiten:** M5 §12.6 / 12.11, SE3, `UX-011`, `REQ-002`.
- **Priorisierungsvorschlag:** P1 *(schließt eine bereits verbindliche Leitplanke ab)*
- **Umsetzungsstand (2026-12-06):** Staffelzeilen der Requests-Serienseite, Home-Requests-Empfehlung und Ähnliche-Titel-Overlay nutzen Wort und Farbe aus `RequestsStatusPolicy`; Amber als Dekorfarbe für Versalien-Kicker entfernt (`text-secondary`). Die vollständige Abdeckungsmatrix bleibt offen.
- **Status:** 🟢 DONE – Vom PO am 2026-12-07 als abgeschlossen markiert (Umsetzung `9f49e13`, `148d58a`, `e874d17` und Stand 2026-12-06).

#### `UX-014` – Einheitliches horizontales Cover-Raster auf Home und Discover *(UX-Bugfix · Layout-Konsistenz)*
- **Art:** Bugfix (bestehendes Fehlverhalten, kein neues Feature) · Kategorie UX / Layout-Konsistenz
- **Beschreibung & Nutzerverhalten:** Auf der Startseite und in Discover springen Cover beim vertikalen Navigieren zwischen horizontalen Reihen teilweise in ihrer horizontalen Position. Die Cover stehen nicht sauber untereinander; Abstände und Positionen unterscheiden sich zwischen den Reihen. Dadurch wirkt das Gesamtbild unruhig und inkonsistent.
- **Gewünschtes Verhalten:** Alle horizontalen Cover-Reihen auf Home und Discover folgen einem konsistenten horizontalen Raster. Cover stehen reihenübergreifend in denselben Spalten, die Abstände innerhalb des jeweiligen Rasters sind einheitlich, und beim vertikalen Wechsel bleiben die Coverpositionen stabil. Unterschiedliche Reiheninhalte oder Reihenlängen verschieben das Raster nicht.
- **Priorität (Vorschlag):** P1 *(sichtbar auf den beiden Haupteinstiegsflächen; Festlegung durch den PO)*
- **Betroffene Module & Systeme (zu prüfen):** `:features:browse` (Home-Reihen in `BrowseScreens.kt`), `:features:discover` (`DiscoverScreens.kt`), `:core:designsystem` (Karten- und Reihenkomponenten, Spacing-Tokens)
- **Vorgeschlagene Abnahmekriterien:**
  1. Auf Home und Discover beginnen alle horizontalen Reihen mit gleichem Karten-Typ an derselben linken Rasterkante; ihre Cover stehen in Ruhelage spaltengleich untereinander.
  2. Innerhalb eines Rasters ist der horizontale Abstand zwischen Covern in allen Reihen identisch.
  3. Beim vertikalen Wechsel (`UP` / `DOWN`) zwischen Reihen ändert sich die horizontale Position keines sichtbaren Covers, es sei denn, der Nutzer hat diese Reihe zuvor selbst horizontal gescrollt.
  4. Kurze Reihen (weniger Cover als Bildschirmbreite), lange Reihen, gemischte Plex-/Requests-Reihen und Reihen mit Badges oder unterschiedlich langen Captions verschieben das Raster nicht.
  5. Fokusskalierung, Fokuskontur und Badges verändern weder Rasterkante noch Nachbarpositionen (Bezug `UX-004`).
  6. Das Verhalten ist per Fernbedienung auf Fire TV Stick 4K Max physisch verifiziert (Screenshot-Vergleich der Reihen vor und nach vertikalem Wechsel), inklusive Rückkehr aus Detailseiten und nach Öffnen und Schließen der Sidebar.
- **Designfragen (offen, nicht vorweggenommen):** Ein gemeinsames Raster für alle Karten-Typen oder je ein Raster pro Typ (2:3 Poster, 16:9 Landscape, Sammlungen)? Konkrete Werte für Rasterkante, Spaltenbreite und Abstand? Wie verhält sich eine horizontal gescrollte Reihe beim Verlassen: Bleibt sie stehen oder springt sie an die Rasterkante zurück?
- **Technische Fragen (zu prüfen):** Ursache je Fläche feststellen. Beobachtung ohne Ursachenbeleg: Die Home-Reihen in `BrowseScreens.kt` verwenden unterschiedliche horizontale Abstände (`spacedBy` 12, 14 und 16 dp). Home und Discover haben jeweils eigene `BringIntoViewSpec`-Implementierungen, deren Einfluss auf die horizontale Position zu prüfen ist. Weitere Kandidaten sind Fokus-Restore beim Reihenwechsel und unterschiedliche `contentPadding`-Werte.
- **Abhängigkeiten:**
  - `UX-004`: Fokusskalierung ohne Layoutverschiebung. Verwandt, aber nicht deckungsgleich; keine Zusammenführung.
  - `UX-003`: Scroll- und Fokusverhalten.
  - `HOME-002`: Neue Reihenstruktur muss das Raster übernehmen.
  - `DISC-003` / `SEARCH-005`: Wiederherstellung des horizontalen Reihen-Scrolls.
  - `UX-011` / `REQ-003`: Captions und Badges dürfen das Raster nicht beeinflussen.
  - `NAV-001`: Sidebar-Öffnen per `LEFT` am Reihenanfang.
- **Vorgeschlagener Meilenstein:** keiner *(nicht zugeordnet)*
- **Status:** 🟢 DONE – vom PO am 2026-12-07 abgehakt. Eine feste Breite je Kartentyp, 44/14-Raster auf allen Flächen (`e67def1`).

### 4.3 Bündelung & Abhängigkeiten

| Bündel | Einträge | Begründung |
| :--- | :--- | :--- |
| **A – Requests-Präsentation** ✅ *abgeschlossen* | `REQ-003` → `UX-011` → `REQ-002`, `REQ-001` | `REQ-001`–`REQ-003` DONE (2026-12-07). `UX-011` bleibt offen und hängt an PO-Entscheidung §4.4 Nr. 2. |
| **B – Sidebar-Material & Bewegung** | `UX-013` → `UX-012` | Die Bewegung hängt am Material (bewegte Blur-Region). Nur gemeinsam entscheiden. |
| **C – Navigationskontinuität** ✅ *abgeschlossen* | `SEARCH-005`, `DISC-003`, `UX-003` | Alle drei DONE (2026-12-07). |
| **D – Home-IA** ✅ *abgeschlossen* | `HOME-002` | DONE (`6fdab85`). |
| **E – Geräteleistung** | `PERF-001` | Beeinflusst die Empfehlung aus `UX-013`; reiner Architektur-Spike vorab. |
| **F – Layout-Konsistenz** ✅ *abgeschlossen* *(Nachtrag 2026-12-05, Bugfix)* | `UX-014` | DONE (`e67def1`). |

```mermaid
flowchart LR
    PERF1[PERF-001 1080p-Spike] --> UX13[UX-013 Blur-Bewertung]
    UX13 --> UX12[UX-012 Sidebar-Slide]
```

**Vorschlag zur Reihenfolge (nicht festgelegt):** Bündel A, C, D und F sind abgeschlossen (Stand `b0d32b7`). Offen sind Bündel E und B: zuerst Spike `PERF-001` nur als Prüfung, danach Bündel B. Beides hängt an den offenen PO-Entscheidungen in §4.4.

### 4.4 Offene Design- und PO-Entscheidungen

1. **`UX-012` vs. `UX-002`:** Soll der festgehaltene Grundsatz „ohne horizontalen Slide-In“ für einen kleinen Versatz geöffnet werden?
2. **`UX-011`:** Bleibt das Statuswort unter Postern (Fassung 5), oder trägt der Badge den Status allein, damit das Genre Platz hat?
3. ~~**`HOME-002`:** Gehören Requests-Reihen auf Home oder nur in Discover?~~ *Entschieden durch Umsetzung `6fdab85`: Die Reihe „Entdecken“ steht auf Home, mit Kachel „Mehr entdecken“ zur Discover-Seite.*
4. ~~**`REQ-002`:** Startfokus im Bestätigungsdialog (primäre Aktion vs. „Abbrechen“)?~~ *Mit der Freigabe von `REQ-002` am 2026-12-07 gilt der umgesetzte Stand.*
5. **`UX-013`:** Sidebar neutral oder in Routen-Raumtönung? Erfüllt eine blurfreie, transluzente Fläche `DESIGN-001`?
6. **`PERF-001`:** Sichtbarer Override in den Einstellungen oder reiner Automatismus?
7. ~~**`REQ-001`:** Abschließende Liste der Requests-Flächen mit Logo.~~ *Umgesetzt für Requests-Detailseiten und Discover-Hero (`77d5dd9`).*
8. *(Weiterhin offen aus dem Designsystem, unverändert)* `DESIGN-001` „glowy Buttons“ vs. Chromatic-Velvet-Fokus ohne Glow (E7).

---

## 5. Backlog-Hygiene: Befunde vom 2026-12-05 *(erledigt am 2026-12-07, Freigabe PO)*

| Befund | Fundstelle | Vorschlag | Erledigt (2026-12-07) |
| :--- | :--- | :--- | :--- |
| **Dublette `DETAIL-005`** | §3 C „Originale Titellogos“ (🟢 DONE, inkl. `DETAIL-005.1`) und §3 F „Plex-Titellogos“ („Teilweise umgesetzt“) | Eintrag in F ist überholt. Nach PO-OK in C zusammenführen und F entfernen. | ✅ Eintrag in F entfernt, Hinweis in §3 C. |
| **Dublette `SETTINGS-001`** | §3 E „Settings neu strukturieren“ (Planung) und Ende §3 „Settings Information Architecture & Navigation“ (umgesetzt) | Zu einem Eintrag mit Status „Umgesetzt“ zusammenführen; Planungstext als Historie. | ✅ Zu einem Eintrag in §3 E zusammengeführt (Status „DONE“), zweiter Eintrag entfernt. |
| **IDs ohne Backlog-Eintrag** | `UX-009` (Kontextmenü) und `UX-010` (Gesehen-Indikator) werden in `TERMINOLOGY.md` referenziert | Einträge nachtragen oder Referenzen klären. Die neuen IDs beginnen deshalb bei `UX-011`. | ✅ `UX-009` und `UX-010` als DONE-Einträge in §3 A nachgetragen; ebenso `PLAY-008` in §3 D. |
| **`UX-003` ohne Status** | §3 A | Status klären. Teilarbeiten in der Suche sind vorhanden (`148d58a`, `e874d17`). | ✅ Status DONE gesetzt; ebenso `UX-001`, `UX-004`–`UX-006`. |
| **Widerspruch Sidebar-Doku** | `UX-002` („ohne horizontalen Slide-In“, „vorab berechneter Kawase-Blur“) vs. `docs/design/05-production-overlay-sidebar.md` („offset and alpha“, Live-PixelCopy 8 px) | Ist-Stand im Code verifizieren (System Architect) und eine Doku angleichen. | ✅ Code geprüft: Alpha-Einblendung ohne Slide, Live-Kawase-Blur Radius 14. `UX-002` und `docs/design/05-production-overlay-sidebar.md` angeglichen. |
| **Veralteter Kopf** | „Stand 2026-11-30“, Code-Stand `31e47c0` | M5-Commits (`a1b089c` bis `40b8d9d`) nicht reflektiert. Aktualisierung durch Lead Dev mit verifiziertem APK-Stand. | ✅ Kopf auf Stand 2026-12-07 / `6fdab85`. |
| **§2 „Suche & Seerr“ ggf. überholt** | „Discovery/Trending … offen“ | `DISC-001` und `DISC-002` sind DONE. Zeile nach Verifikation aktualisieren. | ✅ §2 komplett nachgezogen. |
| **M5 / Chromatic Velvet nicht in der Roadmap** | `ROADMAP.md` kennt M0–M6.8 | Die Nummerierung „M5 Search Experience“ des Designsystems kollidiert begrifflich mit der Roadmap-Zählung. PO klärt die Benennung. | ⏸ Offen: Benennung entscheidet der PO; `ROADMAP.md` bleibt geschützt und unverändert. |
| **Featurezahl** | Überschrift §3 | Von „28 Features“ korrigiert auf 32 bestehende IDs; neue Einträge in §4 separat. | ✅ Überschrift §3 neu gezählt. |

---

## 6. Vorschlag: Technische Prüfung durch den System Architect

Eine rein lesende Prüfung (keine Implementierung), vor einer Freigabe von Bündel B und E. *Stand `b0d32b7`: Die früheren Punkte zu `SEARCH-005`/`DISC-003` und `REQ-003`/`UX-011`/`REQ-001` sind entfallen, weil diese Einträge umgesetzt sind.*

1. **`PERF-001`:** Machbarkeit einer UI-Renderauflösung unabhängig von Display-Mode und Video (Fire OS 8, Media3-`SurfaceView`, `ADR-004`), heutiger Renderpfad auf 4K-Panels, Geräteklassifizierung (`ADR-013`).
2. **`UX-013` / `UX-012`:** Ist-Blur-Pfad im Code (Kawase vorab vs. PixelCopy live), Messung von Frame-Zeit und Wärme je Variante A–D auf AFTKRT, Kosten einer bewegten Blur-Region.
3. **Offene API-Vorschläge API-S1 bis API-S5 (M5):** im selben Review prüfen, ob sie nach Abschluss von `REQ-002` und `REQ-003` noch gebraucht werden.

Ergebnis: ein Prüfbericht mit Machbarkeit (belegt / nicht belegt), Risiken und einer Aufwandsgröße je Eintrag als Grundlage für die PO-Priorisierung.
