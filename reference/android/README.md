# Plexflix

**Nativer Plex- & Seerr-Client für Amazon Fire TV Stick 4K Max (privates Homelab-Projekt)**

Plexflix verbindet die Medienwiedergabe des **Plex Media Server** mit Discovery und Medienwünschen über **Seerr** – im cineastischen **Velvet Gallery**-Design (`#050507`, `#E11D48`, `#F59E0B`), ohne Google-Play-Service-Abhängigkeiten.

> **Aktueller Stand:**
> - **Design (M2):** **Design C – Velvet Gallery** verbindlich gewählt & im interaktiven Prototyp (`prototype/`) sowie nativen Designsystem umgesetzt.
> - **Zielhardware (M3):** Fokussiert auf **Amazon Fire TV Stick 4K Max** (`192.168.250.104`) mit **Amazon Home Theater (2 × Echo Studio)**.
> - **Architektur:** 12-Modul-Gradle-Projekt nach **OPUS REVIEW 01** (kein Room im MVP, keine Player-Abstraktionsschicht über Media3, Seerr-Standard = Plex-SSO).

---

## Dokumentations-Index

- [PROJECT_CONTEXT.md](PROJECT_CONTEXT.md) · [ROADMAP.md](ROADMAP.md) · [FEATURES.md](FEATURES.md) · [GEMINI.md](GEMINI.md)
- [DECISIONS.md](DECISIONS.md) · [docs/decisions/0002-consolidated-adrs.md](docs/decisions/0002-consolidated-adrs.md)
- [docs/architecture/02-consolidated-architecture.md](docs/architecture/02-consolidated-architecture.md) · [03-skills-audit-and-setup.md](docs/architecture/03-skills-audit-and-setup.md)
- [docs/design/02-velvet-gallery-spec.md](docs/design/02-velvet-gallery-spec.md)
- [docs/research/03-hardware-device-matrix.md](docs/research/03-hardware-device-matrix.md)
- [docs/testing/01-adb-inventory-plan.md](docs/testing/01-adb-inventory-plan.md) · [docs/testing/02-media3-hardware-spike-plan.md](docs/testing/02-media3-hardware-spike-plan.md)
- Interaktiver Prototyp: `.\prototype\start-prototype.ps1`
- Native APK bauen / installieren: `.\scripts\build-debug.ps1` · `.\scripts\deploy-firetv.ps1`
- Release-APK: `./gradlew :app:assembleRelease`. Signiert wird mit `~/.plexflix/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`); Schlüsseldatei und Passwörter liegen nie im Repository und müssen separat gesichert werden. Ohne die Datei bleibt die APK unsigniert.
