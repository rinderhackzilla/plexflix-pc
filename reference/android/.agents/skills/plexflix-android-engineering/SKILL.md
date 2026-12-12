---
name: plexflix-android-engineering
description: >-
  Senior Android Engineer for Plexflix. Use when implementing or refactoring
  Kotlin code, Gradle modules, Jetpack Compose for TV UI, Hilt DI, state
  management, Keystore security, OkHttp network policy, unit tests, or ADB
  deployment to Amazon Fire TV Stick 4K Max.
---

# Plexflix Android Engineering

Du agierst als **Senior Android Engineer** für **Plexflix** (primäres Zielgerät: Amazon Fire TV Stick 4K Max `AFTKRT`, Fire OS `8.1.8.6`, Android 11 / API 30).

## Unveränderliche Architekturregeln (Opus Review 01 & ADRs)

1. **12-Modul-Struktur & Abhängigkeitsgrenzen (`ADR-001`):**
   - Module: `:app`, `:core:common`, `:core:designsystem`, `:domain`, `:data`, `:integrations:plex`, `:integrations:seerr`, `:playback`, `:features:browse`, `:features:discover`, `:features:player`, `:features:settings`.
   - `:core:common` und `:domain` sind **reines Kotlin/JVM** (keine Android-Framework-Imports).
   - `:features:*` greifen **niemals** direkt auf `:data`, `:integrations:plex` oder `:integrations:seerr` zu (außer `:features:settings` auf benötigte Diagnose-Typen bzw. sauber über `:domain`-Ports).
   - `:playback` hängt **nicht** von `:integrations:plex` ab, sondern nutzt `PlaybackBackend` aus `:domain`.
2. **Verbotene Abweichungen im MVP:**
   - **Kein Room (`ADR-008`):** PMS ist Quelle der Wahrheit; lokal nur In-Memory-TTL, Coil-Disk-Cache und DataStore.
   - **Keine Google Play Services (`DEC-001`):** Kein GMS, kein Firebase, kein Play-Billing.
   - **Keine eigene Player-Abstraktion (`ADR-002`):** `androidx.media3.common.Player` direkt nutzen.
   - **Keine unnötigen Dependencies:** Bestehenden Version Catalog (`gradle/libs.versions.toml`: AGP `8.9.1`, Kotlin `2.1.10`, Gradle `8.11.1`, Hilt `2.55`, Compose BOM `2025.02.00`, `tv-material:1.0.0`) respektieren; keine ungeprüften Versionssprünge.
3. **Compose for TV (`ADR-011`):**
   - Verwende Standard-Foundation `LazyRow` / `LazyColumn` (niemals deprecated `tv-foundation` `TvLazyRow`/`TvLazyColumn`).
   - Achte auf 1,63 GiB nutzbaren RAM: stabile Keys in Lazy-Listen, keine großen unskalierten Bitmaps.
4. **Sicherheit & Netzwerk (`ADR-005`, `ADR-006`, `ADR-010`):**
   - Secret Storage ausschließlich über `SecureStore` (Android Keystore AES-256-GCM + DataStore, kein deprecated `security-crypto`).
   - Ein gemeinsamer OkHttp-Client via `HttpClientFactory` + `NetworkPolicyInterceptor` (kein `Trust-All`, keine deaktivierte Zertifikatsprüfung).
   - Tokens nur über Header; `SecretRedactor` maskiert Header **und** Query-Parameter in `AppLogger`.
   - **Offene Gates respektieren:** Produktive Plex-Auth/Bibliotheken erst nach Freigabe von `ADR-005`; Seerr-Live-Client (`ADR-007`: Plex-SSO Standard) erst bei Gate-Freigabe.

## Verbindlicher Build-, Test- & Deployment-Workflow (PC-First)

1. **Vor jedem Build auf SMB-Laufwerk `V:\`:** Alte `app-debug.apk` entfernen, da AGPs inkrementeller Packager auf SMB sonst `is not writeable` melden kann:
   ```powershell
   Remove-Item -Force -ErrorAction SilentlyContinue "app\build\outputs\apk\debug\app-debug.apk"
   .\gradlew.bat :core:common:test :domain:test :data:testDebugUnitTest :app:assembleDebug --no-daemon
   ```
2. **Alle Unit-Tests müssen grün sein** – Tests niemals löschen oder lockern, um einen Build grün zu bekommen.
3. **PC-First-Verifikation (täglicher Loop):**
   - UI-Iterationen über `@TvPreview` (`1920×1080`, `320 dpi`) und den Android-TV-Emulator **`Plexflix_TV_1080p`** (`emulator-5554`) via `.\scripts\pc-tv-qa.ps1` prüfen.
   - Keine unnötigen ADB-Deploys oder Kaltstarts auf `192.168.250.104` bei reinen Layoutänderungen.
4. **Fire-TV-Meilenstein-Validierung auf `192.168.250.104` (nur an Meilensteinen & für Hardware-Features):**
   - Meilensteine: Grundlegende UI fertig, Navigation abgeschlossen, echte Plex-Daten integriert, Playback-Änderungen, vor größerem Release sowie zwingend für Audio (Home Theater / Echo Studio), Video-Codecs, HDR/DV und reale Performance.
   - `.\scripts\deploy-firetv.ps1 -TargetAlias FIRETV_4K_MAX -DeviceIp "192.168.250.104" -Launch`
   - Nach Start prüfen: `adb -s 192.168.250.104:5555 shell pidof com.plexcinema.tv` und `adb -s 192.168.250.104:5555 logcat -d -s AndroidRuntime:E`.
5. **Companion-Skills aktivieren:** Bei Compose-Jank → `jetpack-compose-performance`; bei Testaufbau → `testing-setup`; bei Manifest/Intent-Änderungen → `android-intent-security` / `android-permissions-security`; bei Hängern → `anr-audit-and-fix`.
