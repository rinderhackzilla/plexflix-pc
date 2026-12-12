# Plex API-Analyse – PLEX CINEMA

**Stand:** 2026-11-27 | **Meilenstein:** M1 (Phase 1)  
**Primärquelle:** [developer.plex.tv](https://developer.plex.tv/) (OpenAPI 3.1/3.2 Spezifikation) sowie verifizierte Protokoll-Dokumentation von `plex.tv` / Plex Media Server (PMS).

> **Wichtiger Grundsatz:** Es werden ausschließlich Endpunkte aufgeführt, die über `developer.plex.tv` oder verifizierte technische Quellen belegt sind. Versions- oder Plex-Pass-Abhängigkeiten sowie undokumentierte/community-dokumentierte Details sind explizit markiert und müssen in Phase 4 gegen die lokale Homelab-PMS-Instanz verifiziert werden.

---

## 1. Allgemeine Protokoll- & Header-Anforderungen

- **Standardformat PMS:** Plex Media Server liefert standardmäßig **XML**. Für JSON muss explizit `Accept: application/json` gesendet werden.
- **Standard-Header für Client-Identifikation & Authentifizierung:**
  - `X-Plex-Token`: Authentifizierungs-Token des Benutzers (Pflicht für fast alle Endpunkte außer initialem PIN-Request).
  - `X-Plex-Client-Identifier`: Eindeutige, persistente UUID der App-Installation.
  - Empfohlene Client-Metadaten-Header (bei Plex-Clients Standard für Server-Sessions & Transcode-Profile): `X-Plex-Product`, `X-Plex-Version`, `X-Plex-Platform`, `X-Plex-Device`, `X-Plex-Device-Name`.

---

## 2. Ablaufdiagramme (Authentifizierung & Playback-Lebenszyklus)

### A. PIN-Authentifizierung (`plex.tv/api/v2/pins`)

```mermaid
sequenceDiagram
    participant App as PLEX CINEMA (Fire TV)
    participant Cloud as plex.tv API v2
    participant User as Nutzer (Browser/Handy)

    App->>Cloud: POST /api/v2/pins (X-Plex-Client-Identifier)
    Cloud-->>App: { id, code }
    App-->>User: Zeige Code + Link (https://plex.tv/link)
    loop Polling bis Ablauf oder Erfolg
        App->>Cloud: GET /api/v2/pins/{pinId}
        Cloud-->>App: authToken = null (wartet)
    end
    User->>Cloud: Login & Code-Eingabe auf plex.tv/link
    App->>Cloud: GET /api/v2/pins/{pinId}
    Cloud-->>App: { authToken: "<X-Plex-Token>" }
    App->>Cloud: GET /api/v2/resources (Server Discovery)
```

### B. Playback Decision → Streaming → Timeline

```mermaid
flowchart LR
    A["Item-Auswahl (ratingKey)"] --> B["GET /library/metadata/{ratingKey}\n(+ includeMarkers/Chapters)"]
    B --> C["GET /video/:/transcode/universal/decision\n(Client-Capabilities / Profil)"]
    C --> D{"Decision?"}
    D -- "Direct Play" --> E["Stream via /library/parts/{partId}/..."]
    D -- "Direct Stream / Transcode" --> F["Stream via /video/:/transcode/universal/start.m3u8"]
    E --> G["POST/GET /:/timeline\n(playing / paused / stopped, time, duration)"]
    F --> G
    G --> H["Optional: PUT /:/scrobble"]
```

---

## 3. Detailanalyse aller 21 Themenbereiche (Abschnitt 4.1)

1. **Authentifizierung und Token:** Offiziell über den PIN-Flow auf `https://plex.tv/api/v2/pins` (`POST` zum Erzeugen von `id` & `code`, `GET /api/v2/pins/{pinId}` zum Polling bis `authToken` vorliegt). Nutzer authentifiziert sich extern über `https://plex.tv/link` oder `https://app.plex.tv/auth/#!?clientID=...&code=...` – perfekt für TV-Geräte ohne komfortable Tastatur. Für lokale Homelab-Nutzung ohne Cloud-Login kann alternativ ein manuell hinterlegter/geprüfter Token für Tests genutzt werden, empfohlen ist jedoch der PIN-Flow.
2. **Server Discovery:** Über `GET https://plex.tv/api/v2/resources` (mit `X-Plex-Token`) liefert `plex.tv` alle zugänglichen Server inkl. `clientIdentifier` (`machineIdentifier`) und `connections` (lokale IPs, Ports, `plex.direct`-HTTPS-URIs, `local`/`relay`-Flags). Für rein lokale Discovery im LAN ohne `plex.tv`-Abhängigkeit existiert das Plex GDM-Protokoll (UDP-Broadcast, undokumentiert/legacy) oder direkte manuelle Server-URL-Eingabe (empfohlen als Fallback im Homelab).
3. **Bibliotheken:** `GET /library/sections` liefert alle Bibliothekssektionen (Filme, Serien, Musik etc.) mit numerischem `key` (`sectionKey`), Typ und Titel. Inhalte werden über `GET /library/sections/{sectionKey}/all` (mit Paging/Filterung über `X-Plex-Container-Start` / `X-Plex-Container-Size`) abgerufen.
4. **Filme und Serien:** Ebenfalls über `/library/sections/{sectionKey}/all` und Detailhierarchien via `/library/metadata/{ratingKey}` sowie Unterelemente (`/library/metadata/{ratingKey}/children` für Staffeln/Episoden — gegen PMS-Version zu prüfen).
5. **Metadaten und Artwork:** `GET /library/metadata/{ratingKey}` liefert vollständige Metadaten inkl. `Media`-, `Part`- und `Stream`-Objekten, Darstellern, Genres, externen IDs (`Guid` wie `tmdb://...`, `imdb://...`, wichtig für den Seerr-Abgleich!) sowie relativen Pfaden für `thumb` (Poster) und `art` (Backdrop). Skalierte Auslieferung über `/photo/:/transcode?url=...&width=...&height=...` (wichtig für das 2-GB-RAM-Budget des Fire TV).
6. **Suche:** Dokumentierte globale/hub-basierte Suche über `/hubs/search` bzw. `/search?query=...` (inkl. `queryParser`-Fähigkeiten laut OpenAPI). Liefert `MediaContainer` mit Ergebnissen je Medientyp.
7. **Watchlist:** Die **Universal Watchlist** läuft über den Plex-Cloud-Dienst `discover.provider.plex.tv` (separater Host, erfordert `plex.tv`-Token, nicht auf dem lokalen PMS gehostet). Im lokalen Homelab muss geklärt werden, ob zusätzlich Plex-Playlists/Collections oder ausschließlich `discover.provider.plex.tv` genutzt werden.
8. **Continue Watching:** Offiziell in der OpenAPI über `GET /hubs/continueWatching` (sowie globale `GET /hubs`) dokumentiert; inklusive der Action `removeFromContinueWatching` zum Entfernen einzelner Einträge aus der Startseiten-Leiste.
9. **Wiedergabeverlauf:** Status (`viewOffset`, `viewCount`, `lastViewedAt`) kommt über Metadaten-Endpunkte; manuelles Setzen/Zurücksetzen läuft über `PUT /:/scrobble` und `PUT /:/unscrobble` (`identifier=com.plexapp.plugins.library`, `key=<ratingKey>`). Detaillierte Server-Verlaufshistorie (`/status/sessions/history/all`) ist server-/admin-abhängig und als nicht stabil dokumentiert einzuordnen.
10. **Play Queue:** `POST /playQueues` erzeugt eine serverseitige Wiedergabeliste (`type`, `uri` im Format `server://<machineIdentifier>/com.plexapp.plugins.library/library/metadata/<ratingKey>`, optional `shuffle`, `repeat`) und gibt `playQueueID` sowie das aktuelle Fenster zurück — essenziell für Serien-Autoplay (*Next Episode*) und Timeline-Verknüpfung.
11. **Playback Decision:** `GET /video/:/transcode/universal/decision` prüft anhand von Client-Parametern (Auflösung, Bitrate, Direct-Play-/Direct-Stream-Flags, `X-Plex-Client-Profile-Extra`), ob Direct Play, Direct Stream (Container-Remux) oder Transcoding nötig ist und liefert eine `MediaContainer`-Entscheidung inklusive Gründen (`transcodeVideoReason`, `transcodeAudioReason` o. ä. — exakte Felder gegen lokalen PMS verifizieren).
12. **Direct Play:** Direkter HTTP-Stream der Originaldatei über `/library/parts/{partId}/{changestamp}/{filename}` (mit `X-Plex-Token`), ohne Server-Remuxing oder Transcoding. Höchste Qualität, minimale Serverlast.
13. **Direct Stream:** Video- und/oder Audio-Elementary-Streams werden unverändert übernommen, aber in einen kompatiblen Streaming-Container (typisch HLS/MPEG-TS oder fMP4 über `/video/:/transcode/universal/start.m3u8`) umgepackt (Remuxing) — typisch, wenn MKV oder ein Audiostream umverpackt oder ein Untertitel eingebrannt werden muss.
14. **Transcoding:** Serverseitige Neucodierung über denselben Universal-Transcoder (`/video/:/transcode/universal/decision` → `/video/:/transcode/universal/start.m3u8` inkl. `session`-UUID), gesteuert über `maxVideoBitrate`, `videoResolution`, `directPlay`, `directStream`, `subtitles` (`auto`, `burn`, `none`).
15. **Streaming-URLs:** Entweder direkte Part-URL (`/library/parts/...`) bei Direct Play oder HLS-Manifest-URL (`/video/:/transcode/universal/start.m3u8?...`) bei Direct Stream / Transcoding.
16. **Audio- und Untertitelinformationen:** Enthalten in den `Stream`-Objekten unter `Media[].Part[].Stream[]` in `/library/metadata/{ratingKey}` (`streamType`: 1 = Video, 2 = Audio, 3 = Subtitle; Codec, Sprache, Kanäle, Titel, `selected`, `default`, `forced`, sowie externe Sidecar-Untertitel-URLs auf `Part`). Auswahlpersistenz serverseitig typischerweise über `PUT /library/parts/{partId}?audioStreamID=...&subtitleStreamID=...` (undokumentiert/verifizieren!).
17. **Timeline Reporting:** `GET` oder `POST /:/timeline` während der Wiedergabe (alle ~10 Sekunden sowie bei State-Wechsel `playing`, `paused`, `stopped`) mit `ratingKey`, `key`, `state`, `time` (ms), `duration` (ms), `playQueueID`.
18. **Wiedergabefortschritt:** Wird durch `/:/timeline` auf dem PMS aktualisiert (`viewOffset`) und beim erneuten Laden via `/library/metadata/{ratingKey}` oder `/hubs/continueWatching` ausgelesen (*Resume Playback*).
19. **Kapitel:** Werden in Metadaten (`Chapter`-Array) ausgeliefert, sofern über Metadaten-Abruf (`includeChapters=1`) angefordert.
20. **Intro- und Credits-Erkennung:** Über Marker (`/library/metadata/{ratingKey}/markers` bzw. `includeMarkers=1` bei Metadaten; enthält Typ z. B. `intro` / `credits` und `startTimeOffset`/`endTimeOffset` in ms). **Voraussetzung:** Serverseitig aktiver **Plex Pass** und konfigurierte Medienanalyse.
21. **Sessions und Serverstatus:** `GET /` (Root: Server-Capabilities, `machineIdentifier`, `transcoderActiveVideoSessions`), `GET /status/sessions` (aktive Client-Wiedergaben / „Now Playing“), `GET /transcode/sessions` (aktive Transcodes inkl. `videoDecision`, `audioDecision`, `progress`, `speed`, `transcodeHwFullPipeline`).

---

## 4. Plex API-Matrix

| Bereich | Endpunkt / Ziel | Methode | Zweck | Authentifizierung | Dokumentationsstatus | Risiken & Hinweise |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Auth (PIN Create)** | `https://plex.tv/api/v2/pins` | `POST` | PIN-Code & ID für TV-Login anfordern | `X-Plex-Client-Identifier` | Dokumentiert (`plex.tv` v2) | Benötigt Internetzugang zu `plex.tv`; Code hat Ablaufzeit |
| **Auth (PIN Poll)** | `https://plex.tv/api/v2/pins/{pinId}` | `GET` | Polling auf erhaltenes `authToken` | `X-Plex-Client-Identifier` | Dokumentiert (`plex.tv` v2) | Polling-Intervall respektieren (Rate-Limits) |
| **Server Discovery** | `https://plex.tv/api/v2/resources` | `GET` | Serverliste inkl. lokaler/externer Verbindungen | `X-Plex-Token` | Dokumentiert (`plex.tv` v2) | Cloud-abhängig; lokaler IP-Fallback im LAN vorsehen |
| **Local Discovery (GDM)** | UDP Broadcast Port `32414` | UDP | Cloud-freie Server-Suche im LAN | Keine (LAN) | Undokumentiert / Legacy | In segmentierten VLANs/Docker-Host-Modi oft blockiert |
| **Server Root / Status** | `/` | `GET` | Server-Name, Version, `machineIdentifier`, Features | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Basis-Check für Verbindungstest |
| **Bibliotheken** | `/library/sections` | `GET` | Alle Bibliotheken auflisten | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | `Accept: application/json` nötig |
| **Bibliotheksinhalte** | `/library/sections/{sectionKey}/all` | `GET` | Filme/Serien einer Bibliothek (Paging/Filter) | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Große Bibliotheken zwingend paginieren |
| **Item-Metadaten** | `/library/metadata/{ratingKey}` | `GET` | Details, Media/Part/Stream, Guids, Marker, Kapitel | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | `includeMarkers=1` / `includeChapters=1` gegen PMS prüfen |
| **Artwork-Skalierung** | `/photo/:/transcode` | `GET` | Serverseitig skalierte Poster/Backdrops laden | `X-Plex-Token` | Teilweise / Community-dok. | Essentiell für 2-GB-RAM-Budget auf Fire TV |
| **Hubs & Home** | `/hubs` | `GET` | Startseiten-Hubs („Recently Added“ etc.) | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Struktur variiert je nach Server-Konfiguration |
| **Continue Watching** | `/hubs/continueWatching` | `GET` | Fortsetzen-Leiste laden | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Entfernung über `removeFromContinueWatching` (OpenAPI) |
| **Suche** | `/search` bzw. `/hubs/search` | `GET` | Volltextsuche über Bibliotheken | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Query-Parameter & Filterung gegen PMS prüfen |
| **Watchlist (Cloud)** | `https://discover.provider.plex.tv/...` | `GET`/`PUT` | Plex Universal Watchlist & Discover | `X-Plex-Token` | Cloud-Microservice (teilw. undok.) | Benötigt Cloud-Zugriff; ggf. Abgleich mit Seerr |
| **Play Queue** | `/playQueues` | `POST` | Warteschlange (z. B. Serien-Episoden) anlegen | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Wichtig für Next-Up & Timeline-Kontext |
| **Playback Decision** | `/{transcodeType}/:/transcode/universal/decision` | `GET` | Entscheidung Direct Play / Direct Stream / Transcode | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | `X-Plex-Client-Profile-Extra` BNF-Syntax ist fehleranfällig & wenig offiziell dokumentiert |
| **Direct Play Stream** | `/library/parts/{partId}/{changestamp}/{filename}` | `GET` | Direkter Download/Stream der Mediendatei | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Erfordert Range-Requests (HTTP 206) im Player |
| **Transcode Stream** | `/video/:/transcode/universal/start.m3u8` | `GET` | HLS-Stream für Direct Stream / Transcode | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | `session`-UUID sauber verwalten & bei Stop beenden |
| **Stream-Auswahl (Part)** | `/library/parts/{partId}` | `PUT` | Standard-Audio/Untertitel-Stream auf Server merken | `X-Plex-Token` | Undokumentiert / Community | Muss gegen lokale PMS-Version verifiziert werden |
| **Timeline** | `/:/timeline` | `GET`/`POST` | Fortschritt (`time`, `state`, `duration`) melden | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Regelmäßiges Intervall nötig, sonst kein Resume |
| **Scrobble / Unscrobble** | `/:/scrobble`, `/:/unscrobble` | `PUT` | Als gesehen / ungesehen markieren | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Parameter `identifier=com.plexapp.plugins.library` |
| **Marker (Intro/Credits)** | `/library/metadata/{ratingKey}/markers` | `GET` | Intro-/Credits-Zeitstempel laden | `X-Plex-Token` | Dokumentiert / **Plex Pass** | Ohne Plex Pass oder Server-Analyse leer |
| **Sessions (Now Playing)** | `/status/sessions` | `GET` | Aktive Wiedergaben auf dem Server | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Admin-/Owner-Rechte erforderlich |
| **Transcode-Sessions** | `/transcode/sessions` | `GET` | Aktive Transcode-Jobs, HW-Status, Speed | `X-Plex-Token` | Dokumentiert (`developer.plex.tv`) | Sehr wertvoll für unser Diagnostics-Menü! |

---

## 5. Einordnung: Fakten, Annahmen, Fragen, Empfehlungen

- **Verifizierte Fakten:** `developer.plex.tv` dokumentiert den OpenAPI-Kern (PIN-Auth, Resources, Libraries, Metadata, Hubs/Continue Watching, Play Queues, Universal Transcode Decision, Timeline/Scrobble, Sessions/Transcode-Sessions, Marker). PMS antwortet ohne `Accept: application/json` in XML.
- **Technische Annahmen:** Die genaue Feldstruktur von `X-Plex-Client-Profile-Extra` (BNF) und `PUT /library/parts/{partId}` verhält sich auf dem aktuellen PMS des PO wie in der Plex-Client-Praxis üblich.
- **Noch ungeklärte Fragen:** Hat der PO **Plex Pass** (relevant für Intro-/Credits-Skip und Hardware-Transcoding)? Soll im MVP auch **Plex Home / Managed Users** unterstützt werden?
- **Empfohlene Entscheidungen:**
  1. PIN-Auth (`plex.tv/api/v2/pins`) + lokale manuelle Server-URL als robuster Homelab-Fallback.
  2. Alle PMS-Modelle und `X-Plex-Client-Profile-Extra`-Profile in Phase 4 früh gegen den realen PMS des PO validieren.
