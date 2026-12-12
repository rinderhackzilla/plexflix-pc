# Plexflix – PC-First Development Workflow

**Verbindliches Entwicklungsmodell:** *PC-First Development – Fire-TV Validation at Milestones*

---

## 1. Grundprinzip

Die tägliche UI-, Feature- und Testentwicklung für **Plexflix** findet vollständig auf dem **Entwicklungs-PC** statt. Der echte **Amazon Fire TV Stick 4K Max (`192.168.250.104`)** wird nicht nach kleinen Layoutänderungen bespielt, sondern gezielt an Meilensteinen sowie für hardwareabhängige Prüfungen eingesetzt.

---

## 2. PC-Werkzeuge & Emulator-Profil

| Komponente | Einrichtung auf dem PC | Zweck |
| :--- | :--- | :--- |
| **Android SDK & CLI Tools** | `C:\Users\example-user\AppData\Local\Android\Sdk\cmdline-tools\latest` | `sdkmanager` & `avdmanager` |
| **System-Image** | `system-images;android-36;android-tv;x86_64` | Natives 64-Bit-Android-TV auf `WHPX (10.0.26200)` |
| **AVD-Profil** | **`Plexflix_TV_1080p`** (`tv_1080p`, `1920×1080`, `320 dpi` = `960dp × 540dp`, `hw.dPad=yes`, `hw.keyboard=yes`, 2 GB RAM) | Identischer logischer Viewport wie der 4K Max |
| **Compose Previews** | Annotation `@TvPreview` & `TvPreviewSampleData` in `core/designsystem/.../preview/TvPreview.kt` | Sofortige Layout-Iteration für alle 5 Kernscreens in Android Studio |
| **PC-QA-Skript** | `scripts/pc-tv-qa.ps1` | Installation, D-Pad-Fokuslauf & 1920×1080-Screenshots auf `emulator-5554` |

### Tägliche Arbeitsschritte am PC
1. **Zustandslose UI + `@TvPreview`:** Screens in `*ScreenContent` (ohne Hilt/ViewModel) strukturieren und im Android Studio Preview auf `1920×1080` (`dpi = 320`) prüfen.
2. **Unit-Tests & Build:**
   ```powershell
   Remove-Item -Force -ErrorAction SilentlyContinue "app\build\outputs\apk\debug\app-debug.apk"
   .\gradlew.bat :core:common:test :domain:test :data:testDebugUnitTest :app:assembleDebug --no-daemon
   ```
3. **Android-TV-Emulator starten & Screenshot-Check:**
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -avd Plexflix_TV_1080p -no-audio -no-boot-anim -gpu host
   .\scripts\pc-tv-qa.ps1
   ```
   Screenshots landen unter `docs/testing/screenshots/emulator/`.
4. **Visuelle Abnahme (`plexflix-tv-design`):** Prüfe Typografie, Abstände, Bildkomposition, Kontrast, Fokus-Zustände, Hierarchie und Screen-Konsistenz.

---

## 3. Meilenstein- & Hardware-Matrix (PC vs. Fire TV Stick 4K Max)

| Bereich / Aufgabe | PC (Preview + Emulator) | Fire TV Stick 4K Max (`192.168.250.104`) |
| :--- | :---: | :---: |
| UI-Layouts, Velvet Gallery, Abstände, Typografie | ✅ **Primär** | ⏸ Nur Meilenstein-Abnahme |
| D-Pad-Navigation & Fokus-Ketten | ✅ **Primär** | ⏸ Nur Meilenstein-Abnahme |
| State-Management, Suche, Seerr-Mocks, Unit-Tests | ✅ **Primär** | ❌ Nicht nötig |
| Grundlegende UI / Navigation abgeschlossen | ✅ Vorab | ✅ **Meilenstein-Validierung** |
| Echte Plex- & Seerr-Integration | ✅ Tests + Emulator | ✅ **Meilenstein-Validierung** |
| Audio (Amazon Home Theater / 2 × Echo Studio, DD+ / Atmos) | ❌ Nicht maßgeblich | ✅ **Zwingend echte Hardware** |
| Video-Codecs, HDR10 / Dolby Vision, Refresh-Rate | ❌ Nicht maßgeblich | ✅ **Zwingend echte Hardware** |
| Reale 4K-Max-Performance (`gfxinfo` / `meminfo` / RAM) | ❌ Richtwert nur am PC | ✅ **Zwingend echte Hardware** |
| Größeres Release | ✅ Volltest vorab | ✅ **Pflicht-Endabnahme** |
