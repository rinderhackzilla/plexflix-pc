# Seerr API-Analyse – PLEX CINEMA

**Stand:** 2026-11-27 | **Meilenstein:** M1 (Phase 1)  
**Offizielle Referenz:** [https://docs.seerr.dev/api/seerr-api/](https://docs.seerr.dev/api/seerr-api/)  
**Standard-Basis-URL (Homelab):** `http(s)://<seerr-host>:5055/api/v1`

> **Kontext:** Seerr ist der vereinheitlichte Open-Source-Nachfolger von Overseerr und Jellyseerr zur Medienentdeckung (*Discovery*) und Verwaltung von Anfragen (*Requests*) mit direkter Anbindung an Plex sowie Radarr (Filme) und Sonarr (Serien).

---

## 1. Authentifizierung & Berechtigungsmodell

Seerr unterstützt zwei offizielle Authentifizierungswege:

| Methode | Mechanismus | Vorteile | Nachteile / Hinweise |
| :--- | :--- | :--- | :--- |
| **API-Key (`X-Api-Key`)** | HTTP-Header `X-Api-Key: <api_key>` | Sehr einfach, kein Session-Ablauf, ideal für Single-Household-/Admin-Nutzung im eigenen Heimnetz | **Globaler Admin-Kontext:** Requests laufen ggf. unter dem Admin-Konto (oder mit explizitem `userId`), granulare User-Rechte greifen nicht automatisch pro TV-Profil |
| **Session-Cookie (`connect.sid`)** | `POST /api/v1/auth/plex` (mit Plex-Token) oder `POST /api/v1/auth/local` | Echter Benutzerkontext: Seerr-Permissions, Quoten, Auto-Approve und *„Meine Requests“* stimmen exakt pro Plex-Nutzer | Cookie-Verwaltung (`CookieJar` in OkHttp) nötig; Ablauf/Re-Auth behandeln |

### Benutzerrechte (`permissions` Bitmask)
Seerr verwendet unter `/api/v1/user/...` eine bitweise bzw. granulare Rechteprüfung. Relevante Berechtigungen u. a.:
- `ADMIN`
- `REQUEST` (darf Medien anfragen)
- `AUTO_APPROVE` (Requests werden automatisch genehmigt)
- `MANAGE_REQUESTS` (darf fremde Requests via `approve` / `decline` verwalten)

---

## 2. Verfügbarkeits- & Request-Statusmodell

In den Detail- und Suchantworten von Seerr beschreibt das Objekt **`mediaInfo`** den bekannten Zustand in Plex/Radarr/Sonarr:

| `mediaInfo.status` (Zahl) | Status-Name | Bedeutung für PLEX CINEMA UX |
| :---: | :--- | :--- |
| **`1`** | `UNKNOWN` | Nicht in Plex/Seerr vorhanden → **„Anfragen“ (Request)** anbieten |
| **`2`** | `PENDING` | Request gestellt, wartet auf Freigabe → Badge **„Angefragt (Ausstehend)“** |
| **`3`** | `PROCESSING` | Genehmigt / an Radarr oder Sonarr übergeben → Badge **„Wird verarbeitet / Lädt“** |
| **`4`** | `PARTIALLY_AVAILABLE` | Z. B. einzelne Episoden/Staffeln einer Serie bereits in Plex → **„Teilweise verfügbar“** + fehlende Staffeln anfragbar |
| **`5`** | `AVAILABLE` | In Plex verfügbar → **„In Plex abspielen“** (Direktübergabe an Plex per `ratingKey`/TMDB-Match) |
| **`6`** | `DELETED` | Zuvor vorhanden, nun entfernt / blocklisted → Ggf. erneut anfragbar |

- **4K-Trennung:** Seerr führt parallele Felder für Standard vs. 4K (`status` vs. `status4k`, bzw. `is4k: true/false` bei Requests).
- **Download- & Importstatus:** Sofern Seerr mit Radarr/Sonarr synchronisiert ist, liefert `mediaInfo` Eigenschaften wie `downloadStatus` (Fortschritt/Status laufender Downloads). Direkte Queue-/Detailsteuerung von Radarr/Sonarr selbst bleibt für Phase 6 vorbehalten.

---

## 3. Integrierter Plex + Seerr Workflow (Beispiel aus Vorgabe)

```mermaid
sequenceDiagram
    participant User as Nutzer (Fire TV)
    participant App as PLEX CINEMA
    participant Seerr as Seerr API (/api/v1)
    participant Plex as Plex Media Server

    User->>App: Sucht nach Film / Serie
    par Parallele Abfrage
        App->>Plex: GET /search?query=...
        App->>Seerr: GET /api/v1/search?query=...
    end
    Plex-->>App: Lokale Treffer (ratingKey, Guid tmdb://...)
    Seerr-->>App: TMDB-Treffer + mediaInfo.status

    alt Status == 5 (AVAILABLE) oder lokaler Plex-Treffer
        App-->>User: Zeige "Abspielen" (Direct Play / Resume)
    else Status == 2 (PENDING) oder 3 (PROCESSING)
        App-->>User: Zeige Request- & ggf. downloadStatus
    else Status == 1 (UNKNOWN) / fehlende Staffel
        App-->>User: Zeige "Anfragen" (Button)
        User->>App: Klickt "Anfragen" (ggf. 4K / Staffeln wählen)
        App->>Seerr: POST /api/v1/request { mediaType, mediaId, ... }
        Seerr-->>App: Request erstellt (PENDING / APPROVED)
    end
```

---

## 4. Seerr API-Matrix

| Bereich | Endpunkt | Methode | Zweck | Authentifizierung | Dokumentationsstatus | Risiken & Hinweise |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Systemstatus** | `/api/v1/status` | `GET` | Version, Konfigurations-/Verbindungsprüfung | API-Key / Cookie (teilw. offen) | Offiziell (`docs.seerr.dev`) | Ideal für „Verbindung testen“ in den Einstellungen |
| **Auth (Plex)** | `/api/v1/auth/plex` | `POST` | Login via Plex-Token → Session-Cookie `connect.sid` | Plex `authToken` im Body | Offiziell (`docs.seerr.dev`) | Ermöglicht Single-Sign-On über bestehenden Plex-Login |
| **Auth (Lokal)** | `/api/v1/auth/local` | `POST` | Login mit lokalem Seerr-Account | E-Mail/Passwort im Body | Offiziell (`docs.seerr.dev`) | Für TV-UX weniger komfortabel als Plex-Auth oder API-Key |
| **Suche** | `/api/v1/search` | `GET` | Suche nach Filmen, Serien, Personen | API-Key / Cookie | Offiziell (`docs.seerr.dev`) | Liefert TMDB-IDs (`id`) und `mediaInfo` |
| **Discovery** | `/api/v1/discover/...` | `GET` | Trending, Beliebt, Demnächst, Genres | API-Key / Cookie | Offiziell (`docs.seerr.dev`) | Basis für die eigene Seerr-Discovery-Seite |
| **Filmdetails** | `/api/v1/movie/{movieId}` | `GET` | Metadaten, Empfehlungen, `mediaInfo`, `downloadStatus` | API-Key / Cookie | Offiziell (`docs.seerr.dev`) | `movieId` = TMDB-ID |
| **Seriendetails** | `/api/v1/tv/{tvId}` | `GET` | Metadaten, Staffeln, `mediaInfo`, `downloadStatus` | API-Key / Cookie | Offiziell (`docs.seerr.dev`) | Wichtig für Staffelauswahl bei `PARTIALLY_AVAILABLE` |
| **Request erstellen** | `/api/v1/request` | `POST` | Film/Serie (oder Staffeln, `is4k`, `serverId`, `profileId`, `rootFolder`) anfragen | API-Key / Cookie (`REQUEST`) | Offiziell (`docs.seerr.dev`) | `ADMIN`/`AUTO_APPROVE` genehmigt automatisch |
| **Requests auflisten** | `/api/v1/request` | `GET` | Liste aller/eigener Requests (Pending, Approved, Declined) | API-Key / Cookie | Offiziell (`docs.seerr.dev`) | Basis für Screen „Request-Management“ |
| **Request freigeben/ablehnen** | `/api/v1/request/{requestId}/{status}` | `POST` | `status` = `approve` oder `decline` | API-Key / Cookie (`MANAGE_REQUESTS`) | Offiziell (`docs.seerr.dev`) | Im UI nur anzeigen, wenn Berechtigung vorliegt |
| **Media-Status setzen** | `/api/v1/media/{mediaId}/{status}` | `POST` | Status manuell aktualisieren (inkl. `is4k`) | API-Key / Cookie (`ADMIN`) | Offiziell (`docs.seerr.dev`) | Für Client-Normalbetrieb i. d. R. nicht nötig |
| **Benutzer & Rechte** | `/api/v1/user/...` | `GET` | Aktueller Benutzer, `permissions`-Bitmask, Quoten | API-Key / Cookie | Offiziell (`docs.seerr.dev`) | Steuert Sichtbarkeit von Request-/Approve-Aktionen |
| **Radarr-Konfig** | `/api/v1/service/radarr` | `GET` | Verfügbare Radarr-Server, Quality Profiles, Root Folders | API-Key / Cookie | Offiziell (`docs.seerr.dev`) | Nur nötig, falls App 4K-/Profilwahl beim Request erlaubt |
| **Sonarr-Konfig** | `/api/v1/service/sonarr` | `GET` | Verfügbare Sonarr-Server, Quality Profiles, Root Folders | API-Key / Cookie | Offiziell (`docs.seerr.dev`) | Analog zu Radarr für Serien |

---

## 5. Einordnung: Fakten, Annahmen, Fragen, Empfehlungen

- **Verifizierte Fakten:** Seerr API v1 unterstützt sowohl `X-Api-Key` als auch Cookie-Sessions (`/api/v1/auth/plex`), bildet Verfügbarkeiten über `mediaInfo.status` (1–6) plus `status4k` ab und stellt `/api/v1/service/radarr` sowie `/api/v1/service/sonarr` für Profile/Server-IDs bereit.
- **Technische Annahmen:** Seerr ist mit demselben Plex Media Server synchronisiert, den PLEX CINEMA abfragt, sodass `mediaInfo` in Seerr mit den lokalen Plex-Bibliotheken weitgehend konsistent ist (dennoch ist ein Abgleich über TMDB-ID / Plex-`Guid` nötig, um `ratingKey` für die Wiedergabe aufzulösen!).
- **Noch ungeklärte Fragen:**
  1. Soll PLEX CINEMA gegenüber Seerr primär mit einem **fest hinterlegten `X-Api-Key`** (Haushalts-Admin-Modus) oder **per Plex-SSO (`POST /api/v1/auth/plex`)** pro Benutzer arbeiten?
  2. Sollen beim Request direkt Qualitätsprofile / 4K-Instanzen wählbar sein oder reichen Seerr-Defaults?
- **Empfohlene Entscheidungen:** Im Konfigurations-Setup zunächst `X-Api-Key` + optionalen Plex-SSO-Toggle vorsehen; für den „Abspielen“-Sprung von Seerr nach Plex ein zuverlässiges TMDB-ID-Matching gegen die lokale Plex-Sektion implementieren (da Seerr-TMDB-IDs nicht automatisch Plex-`ratingKey`s sind).
