# PROJECT_GUIDELINES.md – Verbindliche Projekt- & Entwicklungsregeln für Plexflix

Dieses Dokument gilt verbindlich für **alle zukünftigen Implementierungen, Reviews und Iterationen** an Plexflix.  
Verwandte verbindliche Basisdokumente: [ARCHITECTURE.md](ARCHITECTURE.md) · [TERMINOLOGY.md](TERMINOLOGY.md) · [DECISIONS.md](DECISIONS.md) · [ADR-Index](docs/decisions/0002-consolidated-adrs.md)

---

## 1. Architekturregeln

1. **Modulgrenzen strikt respektieren (`ADR-001`):**
   - Die 12 Gradle-Module bleiben unverändert bestehen.
   - `:core:common` und `:domain` bleiben reines Kotlin/JVM ohne Android-Imports.
   - `:playback` darf niemals direkt von `:integrations:plex` abhängen (Kommunikation nur über `PlaybackBackend` aus `:domain`).
   - `:features:*` greifen nicht direkt auf `:integrations:*` zu.
2. **Keine unnötigen Abstraktionsschichten (`ADR-002`):**
   - Keine eigene Player-Abstraktion über Media3/`ExoPlayer`.
   - Neue Klassen/Interfaces nur bei konkretem technischem Nutzen (z. B. isolierte Testbarkeit wie `SeekController` oder `PlaybackLoadCoordinator`).
3. **ADRs nicht stillschweigend verändern:**
   - Bestehende ADRs dürfen niemals ohne explizite PO-Entscheidung umgangen oder umgeschrieben werden.
   - Bei einem erkannten Konflikt zwischen Code und ADR wird der Konflikt dokumentiert und mit Optionen vorgelegt, nicht eigenmächtig umgebaut.
4. **Stabilität vor Eleganz:**
   - Bereits funktionierende Komponenten (insbesondere Direct Play, HLS Direct Stream, Auth, Discovery) dürfen nicht ohne konkreten Fehlerbefund neu gebaut werden.

---

## 2. Technische Regeln

- **Native Android-TV-App** in Kotlin mit Jetpack Compose for TV (`androidx.tv:tv-material` + Standard-Foundation `LazyRow`/`LazyColumn`, kein deprecated `tv-foundation`).
- **Keine WebView- oder HTML-Ersatzimplementierungen** für Player oder App-Screens.
- **Keine Google Play Services / kein Firebase (`DEC-001`)** und **kein Room im MVP (`ADR-008`)**.
- **Plex bleibt die maßgebliche Quelle (Single Source of Truth)** für Bibliotheken, Wiedergabepositionen (`viewOffset`) und Gesehen-Status.
- **Keine Mock-Daten in produktiven Funktionen** (Ausnahme: klar markiertes Seerr-Scaffold bis zur Seerr-Freigabe).
- **Sicherheit & Datenschutz (`ADR-005`, `ADR-006`, `ADR-010`):**
  - Niemals `Trust-All` oder deaktivierte TLS-Prüfung.
  - Tokens ausschließlich im HTTP-Header über HTTPS (`plex.direct`).
  - Niemals Tokens, Session-IDs oder sensible Credentials in `Log.*`, `AppLogger`, UI-Fehlermeldungen oder Git-Commits ausgeben.
  - Keine temporären Live-Screenshots mit persönlichen Medientiteln in Git committen.
- **Homelab-Schutz (`DEC-000`):** Keine Änderungen an Plex Media Server, Router oder anderen Homelab-Diensten ohne ausdrückliche Zustimmung des Product Owners.
- **Terminologie-Pflicht:** Vor Änderungen an UI-Texten, Labels oder Fachbegriffen zwingend [TERMINOLOGY.md](TERMINOLOGY.md) prüfen. Definierte Begriffe nicht eigenmächtig umformulieren; neue Begriffe zuerst dort ergänzen.

---

## 3. Entwicklungsworkflow (PC-First)

1. **PC-First entwickeln:** Tägliche Arbeit erfolgt über Android Studio, `@TvPreview` (`1920×1080`, `320 dpi`), Android-TV-Emulator (`Plexflix_TV_1080p`), Gradle-Builds und Unit-/Integrationstests.
2. **SMB-Build-Hinweis (`V:\`):** Vor `:app:assembleDebug` stets `app\build\outputs\apk\debug\app-debug.apk` entfernen, damit AGP auf dem Netzlaufwerk nicht blockiert.
3. **Autorisiertes Fire-TV-Testgerät & direkte Hardwaretests (Freigabe ab 2026-11-29):**
   - **Autorisiertes Zielgerät (ausschließlich dieses Gerät):** Amazon Fire TV Stick 4K Max (2nd Gen), IP `192.168.250.104`, ADB Port `5555`, PMS `192.168.250.69:32400`.
   - **Ohne Rückfrage erlaubt:** Debug-Builds erstellen, APKs per ADB installieren/aktualisieren, Plexflix starten/beenden, ADB-/Logcat-Diagnosen, automatisierbare Wiedergabetests, read-only Prüfung von Plex-Sessions/Fortschritt, Fehlerbehebung im Scope inkl. erneutem Build & Retest, Dokumentation der Ergebnisse & Commits.
   - **Weiterhin strikt verboten ohne separate Freigabe:** Änderungen am PMS, an anderen Fire-TV-Geräten, an Radarr/Sonarr/Homelab-Diensten, Löschen/Ändern von Mediendateien, Extraktion oder Offenlegung von Zugangsdaten/Android-Keystore-Secrets.
   - **Verbindliche Testregeln:**
     - Jeder Build muss eindeutig einem Git-Commit zugeordnet sein.
     - Vor jedem Hardwaretest die real installierte APK-Version (`dumpsys package com.plexcinema.tv`) prüfen.
     - Streng unterscheiden zwischen **automatisierten ADB-Tests** und **manuellen Fernbedienungstests** (z. B. visuelles PGS/Letterbox-Urteil, hörbare Home-Theater-Ausgabe, physisches Fernbedienungs-Timing).
     - Ein erfolgreicher Build ist niemals ein bestandener Hardwaretest; nach jeder Fehlerkorrektur muss der betroffene Test erneut ausgeführt werden.
4. **Ehrliche Nachweise:** Niemals einen Hardwaretest als bestanden melden, wenn nur Unit-Tests oder der Emulator gelaufen sind. Immer klar unterscheiden zwischen: *Unit-Test · Integrationstest · Emulator-Test · Echter PMS-Test · Automatisierter Fire-TV-ADB-Test · Manueller Fire-TV-Fernbedienungstest*.

---

## 4. Qualitätssicherung

- **Tests niemals lockern oder löschen**, um einen Build grün zu bekommen.
- Jede kritische Logikänderung (Playback, Sync, Seek, Lifecycle, API, Security) braucht entsprechende Unit-/MockWebServer-Tests.
- Nach jeder Implementierung relevante Gradle-Tests und `:app:assembleDebug` ausführen.
- Bekannte Einschränkungen, Risiken und offene Entscheidungen explizit benennen statt verdecken.

---

## 5. Pflicht-Checkliste für Dokumentation nach jedem Meilenstein

Nach jedem abgeschlossenen Meilenstein müssen folgende 8 Punkte geprüft und – sofern relevant – aktualisiert werden:

1. **Implementierungsstatus** ([ARCHITECTURE.md](ARCHITECTURE.md), `ROADMAP.md` / Meilensteinbericht)
2. **Architekturänderungen** ([ARCHITECTURE.md](ARCHITECTURE.md))
3. **Neue oder geänderte ADRs** ([DECISIONS.md](DECISIONS.md) & [0002-consolidated-adrs.md](docs/decisions/0002-consolidated-adrs.md))
4. **Terminologieänderungen** ([TERMINOLOGY.md](TERMINOLOGY.md))
5. **Testergebnisse** (Anzahl Suiten/Tests, Build-Status)
6. **Hardware-Verifikation** (getrennt nach Unit / Emulator / PMS / Fire TV)
7. **Bekannte Einschränkungen**
8. **Offene technische Entscheidungen**

**Konfliktregel:** Weicht die Dokumentation vom tatsächlichen Code ab, muss der Konflikt offen benannt und geklärt werden – niemals eine Seite stillschweigend überschreiben.

**Prompt-Regel für zukünftige Iterationen:** Jeder neue Implementierungsprompt soll ausdrücklich auf `PROJECT_GUIDELINES.md`, `ARCHITECTURE.md`, `TERMINOLOGY.md` und die relevanten ADRs verweisen.
