# Android-Referenz für Duet

**Diese Referenz darf nicht verändert werden.** Korrekturen gehören ins Android-Projekt. Für eine Aktualisierung wird die Referenz als Ganzes durch einen neuen, dokumentierten Snapshot ersetzt.

## Herkunft

- Plexflix Android, ein Kotlin-/Gradle-Mehrmodulprojekt mit dem Paketpräfix `com.plexcinema`
- Android-Commit `512cba70953b6f5d41b10504a739823f326ea57e` vom 10. Dezember 2026
- Import am 12. Dezember 2026 auf `stage1-closeout`
- 641 Dateien und 11.748.940 Bytes unter `reference/android/`
- Quelle sind die versionierten Git-Blobs des angegebenen Commits. Von den übernommenen Dateien sind 591 bytegleich und 50 enthalten Platzhalter für bereinigte Angaben. `.gitattributes` deaktiviert die automatische Zeilenendekonvertierung.

## Verzeichnisstruktur

| Pfad unter `reference/android/` | Inhalt |
|---|---|
| `app/`, `core/`, `domain/`, `data/` | App, gemeinsame Komponenten, Domänenlogik und Datenzugriff |
| `features/`, `integrations/`, `playback/` | Features, Plex/Seerr-Integrationen und Wiedergabe |
| `build-logic/`, `gradle/` | Build-Konventionen und versionierter Gradle Wrapper einschließlich JAR |
| `docs/` | Architektur, Design, Testberichte und Projektdokumentation |
| `prototype/`, `experiments/` | Prototyp, Experimente und zugehörige Assets |
| `scripts/`, `.agents/` | Hilfsskripte und Skill-Dokumentation |
| Projektwurzel | Gradle-Konfiguration, README, Architektur- und Roadmap-Übersicht |

## Ausgeschlossene Dateien

- Lokale oder unversionierte Arbeitsdateien wie `local.properties`, IDE- und Agentenkonfigurationen, Build-Ausgaben und Caches
- Keystores, Signaturdaten und lokale Credential-Dateien, die im ausgewählten Commit nicht versioniert waren
- 133 dokumentarische Screenshots aus `docs/design/` und `docs/testing/`, um Mitschnitte privater Testumgebungen auszuschließen. App-, Test- und Prototyp-Assets bleiben enthalten.
- Zwei Rohinventare des Fire TV in `docs/testing/inventory/` und 17 Rohdiagnosedateien unter `docs/testing/`

## Prüfung und Einschränkungen

- Dateinamen und Inhalte des ausgewählten Stands sowie Dateinamen und typische Credential-Muster in dessen 333 erreichbaren Commits wurden geprüft. Die untersuchten Treffer waren Testwerte beziehungsweise ein Verweis auf externe Signaturkonfiguration. Das Ergebnis gilt für die geprüften Muster. Die Android-Git-Historie und ihre Autorendaten wurden nicht kopiert.
- Mailadresse, lokale Kontonamen und Pfade, konkrete Heimnetzwerte sowie ein Plex-Hostbezeichner wurden in der PC-Kopie durch Platzhalter ersetzt. Synthetische Zugangsdaten in Tests bleiben erhalten.
- Die acht versionierten Lizenzdateien wurden bytegleich übernommen. Im Android-Commit gibt es keine übergeordnete Lizenzdatei.
- Verweise in der Dokumentation können auf ausgeschlossene Bilder oder Rohdaten zeigen. Android-Build und Tests wurden für den Referenzimport nicht ausgeführt.
- Der Referenz-Commit ist kein Vorfahre der zum Importzeitpunkt ausgecheckten Spitze von `Joe/Lead-Dev`.
