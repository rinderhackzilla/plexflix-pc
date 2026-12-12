# Validierungsprotokoll: ADR-005 (plex.direct) & ADR-006 (Keystore-Persistenz)

**Stand:** 2026-11-27 | **Zielgerät:** Amazon Fire TV Stick 4K Max (`AFTKRT`, `192.168.250.104`, Fire OS 8.1.8.6 / API 30)

---

## 1. Teil B – ADR-005: `plex.direct` Verbindungsprüfung (Real-Nachweis auf 4K Max)

### Ausgelesener Ist-Zustand (unverändert belassen)
- Datei auf dem 4K Max: `files/datastore/plex_cinema_settings.preferences_pb` (29 Bytes)
- Key `plex_direct_preferred`: **`true`** (Protobuf-Byte `08 01`). Diese Einstellung wurde **nicht** verändert.

### Verifizierte Server- & Zertifikatsdaten (PMS `192.168.250.69:32400`)
- Unauthentifizierte `/identity`-Abfrage: `machineIdentifier = b146d72f1f927ef9cf9bf5ed3a0d0bd0e8267fc0`, PMS Version `1.43.5.11079-b3b13e506`.
- Öffentliches TLS-Zertifikat auf Port `32400`: Subject `CN=*.00000000000000000000000000000000.plex.direct`, Issuer `CN=YR1, O=Let's Encrypt, C=US`, gültig bis `02/06/2027 19:22:48`, SAN `*.00000000000000000000000000000000.plex.direct`.

### Real-Ergebnis 1: `192-168-250-69.00000000000000000000000000000000.plex.direct:32400`
Implementiert in [NetworkDiagnosticsProbe.kt](../../data/src/main/kotlin/com/plexcinema/data/network/NetworkDiagnosticsProbe.kt), ausgeführt direkt auf `192.168.250.104` (ohne Trust-All, volle SAN- und Kettenprüfung):

| Stufe | Status auf `192.168.250.104` | Beobachtetes Ergebnis |
| :--- | :--- | :--- |
| **DNS** | **ERFOLGREICH** | `Aufgelöst: 192.168.250.69` (kein DNS-Rebinding-Block) |
| **TCP** | **ERFOLGREICH** | `Verbunden mit 192.168.250.69:32400` |
| **TLS** | **ERFOLGREICH** | `TLSv1.3 OK · Kette=3 · Gültig bis=Sat Feb 06 19:22:48 GMT+01:00 2027 · Issuer=CN=YR1,O=Let's Encrypt,C=US` |
| **HTTPS** | **ERFOLGREICH** | `HTTPS HTTP-200 (http/1.1)` auf `/identity` |

### Gegenprobe: Direkte LAN-IP `192.168.250.69:32400` über HTTPS
| Stufe | Status auf `192.168.250.104` | Beobachtetes Ergebnis |
| :--- | :--- | :--- |
| **DNS / TCP** | **ERFOLGREICH** | `192.168.250.69:32400` erreichbar |
| **TLS** | **FEHLGESCHLAGEN** | `SSLHandshakeException - No subjectAltNames on the certificate match` (beweist aktive SAN-Prüfung ohne Trust-All) |
| **HTTPS** | **AUSSTEHEND** | `Übersprungen (TLS fehlgeschlagen)` |

Damit ist das Opus-Gate **ADR-005** für den produktiven `plex.direct`-TLS-Pfad auf dem **Fire TV Stick 4K Max (`192.168.250.104`)** vollständig bestanden.

---

## 2. Teil C – ADR-006: Secret-Storage-Persistenz & Redaction

Durchgeführt auf dem echten **Fire TV Stick 4K Max (`192.168.250.104`)** mit harmlosem Test-Sentinel (`adr006_persistence_sentinel`), ohne echte Zugangsdaten:

| Teilprüfung | Ergebnis (4K Max) | Verifizierter Nachweis |
| :--- | :--- | :--- |
| **AES-GCM Roundtrip** | **ERFOLGREICH** | `WRITE aesGcmRoundtrip=true` & `VERIFY aesGcmRoundtrip=true` |
| **Verschlüsselung in DataStore** | **ERFOLGREICH** | `plex_cinema_secrets.preferences_pb` (116 Bytes) enthält Base64 `IV:Ciphertext`; `PLAINTEXT_IN_SECRETS_FILE=False` |
| **Persistenz nach Prozessneustart** | **ERFOLGREICH** | Nach `am force-stop com.plexcinema.tv` (`PROCESS_CONFIRMED_STOPPED`) und Kaltstart (`LaunchState: COLD`, `4081 ms`): `VERIFY ... persistenceAfterRestart=true` |
| **Redaction Header** | **ERFOLGREICH** | `headerRedaction=true` (`X-Plex-Token`, `X-Api-Key`, `Cookie`, `Set-Cookie`, `Authorization`) + `SecretRedactorTest` |
| **Redaction Query-Parameter** | **ERFOLGREICH** | `queryRedaction=true` (`?X-Plex-Token=...&apiKey=...`) + `SecretPersistenceRedactionTest`; `PLAINTEXT_IN_LOGCAT=False` |
| **Einstellung unverändert** | **ERFOLGREICH** | `plex_cinema_settings.preferences_pb` weiterhin `plex_direct_preferred = true` (`08 01`) |
