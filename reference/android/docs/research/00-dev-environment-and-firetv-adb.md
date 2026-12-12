# Bestandsaufnahme: Windows-Entwicklungsumgebung & Fire-TV-ADB-Anbindung

**Stand:** 2026-11-27 | **Meilenstein:** M0 / M1 | **Status:** Verifizierte Bestandsaufnahme (keine Installationen oder Systemänderungen durchgeführt)

---

## 1. Verifizierte Fakten zur Windows-Entwicklungsumgebung

Die folgenden Daten wurden direkt am lokalen System ohne Schreibvorgänge ermittelt:

| Komponente | Verifizierter Ist-Zustand | Bewertung für PLEX CINEMA |
| :--- | :--- | :--- |
| **Betriebssystem** | Microsoft Windows 11 Pro `10.0.26200` (Build `26200`) | Vollständig geeignet |
| **CPU** | AMD Ryzen 7 7800X3D (8 Kerne / 16 Threads) | Sehr schnell für Gradle-/Kotlin-Builds und Emulator |
| **RAM** | 63,2 GB | Hervorragend für parallele IDE-, Build- und Emulator-Last |
| **Lokales Laufwerk `C:`** | NTFS, 676,8 GB frei | Ausreichend Platz für Android SDK, Gradle Cache und lokale Builds |
| **Projektverzeichnis `X:\workspace\Plexflix`** | **SMB-Netzlaufwerk** (`DriveType=4`, `ProviderName=\\example-host\example-share`, NTFS, ~9,1 TB frei) | **Achtung (Risiko):** Gradle-/Kotlin-Builds, File-Watching und `node_modules` auf SMB können deutlich langsamer sein oder File-Locking-Probleme auslösen (siehe Abschnitt 4 & [01-feasibility-and-risks.md](01-feasibility-and-risks.md)) |
| **Git** | `git version 2.56.0.windows.4` (`C:\Program Files\Git\cmd\git.exe`), global konfiguriert (`Joe` / `developer@example.invalid`) | Einsatzbereit |
| **Android Studio** | Installiert: `AndroidStudio2025.3.1` (`AI-253.29346.138.2531.14876573`) unter `C:\Program Files\Android\Android Studio` | Einsatzbereit |
| **JDK / `JAVA_HOME`** | OpenJDK `21.0.9` (JetBrains Runtime) unter `C:\Program Files\Android\Android Studio\jbr` (`java`, `javac` im `PATH`) | Optimal für moderne AGP-/Gradle- und Kotlin-Builds |
| **Android SDK Pfad** | Vorhanden unter `C:\Users\example-user\AppData\Local\Android\Sdk` | Vorhanden, aber Umgebungsvariablen fehlen |
| **SDK Platforms** | `android-35`, `android-36.1` | Ausreichend als `compileSdk`; API 28/30 für Fire-OS-nahe Tests noch nicht installiert |
| **SDK Build-Tools** | `34.0.0`, `36.1.0` | Einsatzbereit |
| **ADB (`platform-tools`)** | `adb.exe` Version `1.0.41` (`36.0.2-14143358`) unter `C:\Users\example-user\AppData\Local\Android\Sdk\platform-tools\adb.exe` | **Vorhanden**, aber **nicht im `PATH`**; aktuell kein Gerät verbunden (`adb devices -l` leer) |
| **Android Emulator** | Installiert; vorhandenes AVD: `Medium_Phone_API_36.1` (`google_apis_playstore/x86_64`) | Nur Phone-Image vorhanden – **kein Android TV System-Image / TV-AVD installiert** |
| **SDK `cmdline-tools`** | **Nicht vorhanden** (`cmdline-tools` fehlt im SDK-Ordner) | `sdkmanager` / `avdmanager` aktuell nicht per CLI verfügbar (nur über Android Studio SDK Manager) |
| **Umgebungsvariablen** | `ANDROID_HOME`, `ANDROID_SDK_ROOT`, `GRADLE_HOME`, `KOTLIN_HOME` sind **nicht gesetzt** | Für CLI-Gradle-Builds und ADB aus PowerShell erforderlich |
| **Node.js / Python / Shell** | `node v25.8.0`, `npm 11.18.0`, `pnpm`, `python 3.11.9`, `pwsh`, `curl.exe` | Einsatzbereit (relevant z. B. für Desktop-Prototyp oder Hilfsskripte) |
| **Gradle / Kotlin CLI** | Nicht global installiert | Kein Problem: Android-Projekte nutzen ab Phase 3 den projekteigenen **Gradle Wrapper** (`gradlew.bat`) |
| **Paketmanager / Docker / VS Code** | `winget`, `choco`, `scoop`, `docker`, `code` nicht gefunden | Nicht zwingend nötig für native Android-Entwicklung über Android Studio + Gradle Wrapper |

---

## 2. Was noch eingerichtet bzw. installiert werden muss (nur nach PO-Freigabe!)

Es wurden bewusst **keine** Änderungen am System vorgenommen. Vor Beginn von Phase 3 (Native Android-App & Emulator) empfehlen sich folgende Schritte:

1. **Umgebungsvariablen setzen (Windows Benutzer-Umgebung):**
   - `ANDROID_HOME = C:\Users\example-user\AppData\Local\Android\Sdk`
   - `%LOCALAPPDATA%\Android\Sdk\platform-tools` in den Benutzer-`PATH` aufnehmen (damit `adb` direkt in jedem Terminal funktioniert).
2. **Android TV System-Image & TV-AVD anlegen (via Android Studio SDK/Device Manager):**
   - Ein **Android TV (1080p / 4K)** Emulator-Image (z. B. API 30 / Android 11 ohne Google Play Store als AOSP/Google-TV-Basis zur Layout-/Fokus-Simulation, da der echte Fire TV Stick 4K Max ohne Play Services läuft).
   - Hinweis: Ein Android-TV-Emulator ersetzt **nicht** die Hardware-Tests für Dolby Vision / Atmos / MediaTek-Decoder auf dem echten Fire TV Stick, eignet sich aber sehr gut für Navigation, D-Pad-Fokus und UI-Tests.
3. **Optional im Android SDK nachinstallieren:**
   - `Android SDK Command-line Tools (latest)` (für automatisierte `sdkmanager`-Checks).
   - `Android 9 (API 28)` und/oder `Android 11 (API 30)` SDK Platform (zur Verifikation von API-Level-Verhalten entsprechend Fire OS 7 bzw. Fire OS 8).

---

## 3. Anleitung: Fire TV Stick 4K Max per ADB anbinden & identifizieren

Quellen: Amazon Developer Documentation (*Connect to Fire TV Through ADB*)

### Schritt A: Am Fire TV Stick 4K Max vorbereiten
1. Vom Startbildschirm zu **Einstellungen** (Zahnrad-Symbol) navigieren.
2. **Mein Fire TV** (bzw. *Gerät & Software*) öffnen.
3. **Info** auswählen.
4. Den obersten Eintrag mit dem Gerätenamen (z. B. *Fire TV Stick 4K Max*) markieren und **7-mal hintereinander** die **Auswahl-/Mittel-Taste** der Fernbedienung drücken, bis die Meldung *„Sie sind jetzt Entwickler“* erscheint.
5. **1× Zurück** drücken → im Menü erscheint nun **Entwickleroptionen**.
6. **Entwickleroptionen** öffnen und **ADB-Debugging** auf **EIN** stellen. *(Für spätere APK-Tests in Phase 3 außerdem „Apps unbekannter Herkunft“ für die Installation per ADB bzw. erlaubte Quellen aktivieren.)*
7. Unter **Einstellungen → Mein Fire TV → Info → Netzwerk** die aktuelle **IPv4-Adresse** des Sticks ablesen (z. B. `192.168.178.xx`).

### Schritt B: Verbindung vom Windows-PC herstellen
Solange `adb` noch nicht im `PATH` liegt, direkt über den SDK-Pfad ausführen:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb connect <FIRE_TV_IP>:5555
```

Auf dem Fernseher erscheint beim ersten Verbindungsaufbau ein **RSA-Fingerabdruck-Dialog** (*„USB-Debugging zulassen?“* / Netzwerk-ADB). Diesen dauerhaft für diesen PC bestätigen und ggf. `& $adb devices -l` erneut ausführen, bis `device` (nicht `unauthorized`) angezeigt wird.

### Schritt C: Read-Only-Identifikation (Generation, Fire OS, Display & Audio-Senke)

Mit den folgenden rein lesenden Befehlen bestimmen wir eindeutig Generation, Fire-OS-Version sowie die vom angeschlossenen TV/AVR/Soundbar gemeldeten Video-/Audio-Fähigkeiten:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"

# 1. Hardware-Generation & Fire OS ermitteln
& $adb shell getprop ro.product.model        # Erwartet: AFTKA (Gen 1) oder AFTKRT (Gen 2)
& $adb shell getprop ro.product.device
& $adb shell getprop ro.build.version.name   # Fire OS Build-Name
& $adb shell getprop ro.build.version.release
& $adb shell getprop ro.build.version.sdk    # 28 = Fire OS 7 (Gen 1), 30 = Fire OS 8 (Gen 2)
& $adb shell getprop ro.build.fingerprint

# 2. Angeschlossener Signalweg: Display (HDR10 / Dolby Vision) & Audio-Sink (DD+ / Atmos / TrueHD / DTS)
& $adb shell dumpsys display | Select-String -Pattern "hdr|dolby|dv|supportedModes|activeMode"
& $adb shell dumpsys media.audio_flinger | Select-String -Pattern "encoding|AC3|E_AC3|JOC|TRUEHD|DTS|channel"
```

---

## 4. Einordnung: Fakten, Annahmen, Fragen, Empfehlungen

- **Verifizierte Fakten:** Windows 11 Pro, Ryzen 7 7800X3D, 63,2 GB RAM, Android Studio `2025.3.1`, OpenJDK `21.0.9`, Android SDK mit `android-35`/`36.1` und `adb 1.0.41` sind vorhanden. `X:\workspace\Plexflix` liegt auf dem SMB-Share `\\example-host\example-share`. `ANDROID_HOME`, `adb` im `PATH`, `cmdline-tools` und ein Android-TV-AVD fehlen.
- **Technische Annahmen:** Der Fire TV Stick 4K Max befindet sich im selben LAN/VLAN wie der Windows-PC und Port `5555` (TCP) ist lokal erreichbar (keine Client-Isolation im WLAN).
- **Noch ungeklärte Fragen:**
  1. Handelt es sich um Gen 1 (`AFTKA`, Fire OS 7) oder Gen 2 (`AFTKRT`, Fire OS 8)?
  2. Sollen `ANDROID_HOME` / `PATH` und ein Android-TV-AVD lokal eingerichtet werden?
  3. Soll der native Android-Quellcode ab Phase 3 direkt auf `V:\` liegen oder wegen Gradle-Build-Performance auf einem lokalen Laufwerk (`C:`/`D:`/`F:`) mit Sync/Git-Remote auf `V:` entwickelt werden?
- **Empfohlene Entscheidungen:**
  1. Vor jeder Code-Implementierung Fire TV per ADB verbinden und obige Read-Only-Ausgaben erfassen.
  2. `ANDROID_HOME` + `platform-tools` im Benutzer-`PATH` freigeben und ein Android-TV-AVD einrichten.
  3. Für Phase 3 erwägen, das aktive Android-Build-Arbeitsverzeichnis lokal (z. B. unter `C:\Dev\PlexCinema` o. ä.) zu führen und gegen ein Bare-Repo/Remote oder Spiegel auf dem NAS zu arbeiten – alternativ zunächst Build-Zeiten auf `V:\` testen und sauber dokumentieren.
