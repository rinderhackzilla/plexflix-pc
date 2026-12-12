# M4 Test- & Verifikationsbericht – Real Plex Integration

**Stand:** 2026-11-27  
**Zielhardware:** Amazon Fire TV Stick 4K Max (`192.168.250.104`, Fire OS 8 / Android 11 / API 30)  
**Ziel-PMS:** `192.168.250.69:32400` (`192-168-250-69.00000000000000000000000000000000.plex.direct`)

---

## 1. Übersicht nach Verifikationsebene

### A. Implementiert (Code & Architektur)
- **Authentifizierung (`:integrations:plex`, `:data`, `:features:settings`):**
  - Plex v2 PIN-Flow mit Ed25519-JWK und kurzlebigen signierten `deviceJWT`-Challenges über `Google Tink` (`PlexJwtSigner`) ohne GMS/Firebase.
  - PIN-Polling in `PlexConnectViewModel` mit Live-Countdown, Exponential Backoff (`2,5 s` bis `30 s`) und sauberem Lifecycle-Cancel in `onCleared()`.
  - TV-Verbindungsscreen (`PlexConnectScreen`) mit Zuständen *Nicht verbunden*, *PIN + QR-Code (`plex.tv/link`)*, *Server-Picker* und *Verbunden inkl. echter Bibliotheken* sowie 3 `@TvPreview`s.
- **Sicherheit (`ADR-005`, `ADR-006`, `ADR-010`):**
  - Keystore AES-256-GCM + DataStore via `SecretStorage` (`SecureStore`) für Account-Token, Server-Tokens und Ed25519-Geräteschlüssel.
  - HTTPS-only für alle authentifizierten Plex- und PMS-Endpunkte (`PlexConnectionSelector` + `CleartextBlocked`-Guard in `PlexApiClient`).
  - `SecretRedactor` erweitert um `deviceJWT`, `accessToken`, `pin`, `code` sowie Roh-JWT-Muster (`***REDACTED_JWT***`).
  - Keine Tokens, PINs oder JWTs in UI-States, Navigationsargumenten oder Logs.
- **Discovery, Bibliotheken & UI-Integration:**
  - `/api/v2/resources` Discovery inkl. Erkennung der bekannten LAN-IP `192.168.250.69`, Auto-Auswahl bei genau 1 Server, Picker bei mehreren Servern, Abruf von `GET /library/sections` (`Accept: application/json`, `X-Plex-Token` im Header).
  - `MainActivity` stellt gespeicherte Sessions beim App-Start wieder her (`restoreSession()`), `SettingsScreen` verlinkt `Plex-Konto & Server` getrennt von `DeveloperDiagnosticsScreen`, und `LibraryScreenContent` zeigt reale `PlexLibrarySection`-Einträge (bzw. einen Connect-CTA ohne gemockte Plex-Bibliotheken).
  - Gefundener und behobener D-Pad-Bug: `downFocusRequester` in `CinematicTopBar` auch für `Routes.LIBRARY` und `Routes.SETTINGS` verdrahtet.

### B. Lokal getestet (Gradle Unit- & MockWebServer-Tests + Build)
Ausgeführt mit `.\gradlew.bat :core:common:test :domain:test :integrations:plex:testDebugUnitTest :data:testDebugUnitTest testDebugUnitTest :app:assembleDebug --no-daemon`:

| Testsuite | Tests | Fehler | Übersprungen | Schwerpunkt |
| :--- | :---: | :---: | :---: | :--- |
| `AppLoggerTest` | 1 | 0 | 0 | Ringpuffer-Logging |
| `SecretRedactorTest` | 3 | 0 | 0 | Header-, Query- (`deviceJWT`, `accessToken`, `pin`, `code`) und JWT-Redaction |
| `MediaRefTest` | 2 | 0 | 0 | Medienidentität & ExternalIds (`ADR-009a`) |
| `NetworkPolicyTest` | 2 | 0 | 0 | OkHttp LAN-Policy & Cleartext-Block |
| `SecretPersistenceRedactionTest` | 1 | 0 | 0 | Keystore-/Redaction-Basisreport |
| `NetworkDiagnosticsProbeTest` | 6 | 0 | 0 | DNS-Fail, TLSv1.3+HTTPS (`HeldCertificate`), geschlossener TCP-Port, TLS-Timeout, ungetestetes/falsches Zertifikat, ungültiger SAN-Hostname |
| `PlexAuthApiTest` | 6 | 0 | 0 | PIN-Erstellung mit Ed25519-JWK, Polling Pending/Authorized, 404 Expired, 401 Auth + Log-Prüfung, Backoff `2,5 s..30 s`, Netzwerkfehler |
| `PlexServerDiscoveryTest` | 5 | 0 | 0 | Einzelserver + `192.168.250.69`-Match, Multi-Server & Empty, `plex.direct`-Priorisierung + Remote-Fallback + HTTP-Ausschluss, Cleartext-Guard, Unreachable |
| `PlexLibrariesTest` | 3 | 0 | 0 | `GET /library/sections` mit `X-Plex-Token`-Header, leere Liste, kaputtes JSON / HTTP 401 / HTTP 500 / Netzwerkfehler |
| `PlexTokenStorageTest` | 3 | 0 | 0 | Token-Speicherung, Session-Restore nach simuliertem Neustart inkl. Bibliotheken, Logout-Bereinigung (Tokens + Ed25519-Keys), Log-Prüfung, 401-Reset, lokale PIN-Ablaufprüfung |
| **Gesamt** | **32** | **0** | **0** | **Alle 10 Testsuiten bestanden** |

### C. Im Android-TV-Emulator getestet (`Plexflix_TV_1080p`, x86_64 API 36)
- D-Pad-Navigation von `Home` -> `Einstellungen` -> `Plex-Konto & Server` verifiziert (inkl. Verifizierung des `downFocusRequester`-Fixes).
- Echter Live-PIN-Abruf gegen `https://clients.plex.tv/api/v2/pins` ausgelöst: 4-stelliger Code + QR-Code + `https://plex.tv/link` + Countdown gerendert.
- Visuelle Prüfung der Emulator-Screenshots:
  - [emu_m4_plex_disconnected.png](screenshots/emu_m4_plex_disconnected.png)
  - [emu_m4_plex_pin.png](screenshots/emu_m4_plex_pin.png)
- Logcat (`emu_m4_logcat.txt`): keine Abstürze, keine Tokens/PINs/JWTs im Log.

### D. Auf echtem Fire TV Stick 4K Max getestet (`192.168.250.104`, Fire OS 8 / API 30)
- APK erfolgreich über ADB (`192.168.250.104:5555`) installiert und gestartet.
- **ADR-005-Probe gegen realen PMS (`192-168-250-69.00000000000000000000000000000000.plex.direct:32400`):**
  - `DNS=SUCCESS (Aufgelöst: 192.168.250.69)`
  - `TCP=SUCCESS (Verbunden mit 192.168.250.69:32400)`
  - `TLS=SUCCESS (TLS TLSv1.3 OK · Kette=3 · Gültig bis=Sat Feb 06 19:22:48 GMT+01:00 2027 · Issuer=CN=YR1,O=Let's Encrypt,C=US)`
  - `HTTPS=SUCCESS (HTTPS HTTP-200)`
- **Tink Ed25519 & Live-PIN auf echter Fire-OS-8-Hardware:**
  - Aufruf von `Connect with Plex` am Fire TV erzeugte ohne `NoClassDefFoundError`/`UnsatisfiedLinkError` einen echten Live-PIN + QR-Code (`plex.tv/link`).
  - Screenshots vom echten Gerät:
    - [firetv_m4_plex_connect.png](screenshots/firetv_m4_plex_connect.png)
    - [firetv_m4_plex_pin.png](screenshots/firetv_m4_plex_pin.png)
- Logcat (`firetv_m4_logcat.txt`): sauber, keine Klartext-Tokens, PINs oder JWTs sichtbar.

### E. Noch interaktiv durch den Product Owner am Fire TV durchzuführen
- Die tatsächliche Freigabe des angezeigten PIN-Codes auf einem zweiten Gerät unter `https://plex.tv/link` mit dem persönlichen Plex-Konto des PO (inkl. anschließendem Live-Abruf von `/api/v2/resources` und `/library/sections` gegen den realen PMS `192.168.250.69:32400`) steht für die interaktive Anmeldung am TV bereit und wurde aus Datenschutz-/Accountgründen nicht automatisiert durchgeführt.
