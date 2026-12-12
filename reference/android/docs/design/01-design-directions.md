# M2 Designkonzeption: Drei eigenständige Designrichtungen – PLEX CINEMA

**Stand:** 2026-11-27 | **Status:** Entwurf zur Auswahl & Freigabe durch den Product Owner  
**Interaktiver Prototyp:** `prototype/index.html` (Start über `.\prototype\start-prototype.ps1`)

---

## 1. Gemeinsame 10-Foot-UX-Grundregeln (für alle 3 Richtungen)

- **Dunkelheits- & Lesbarkeitsprinzip:** Keine grellen Weißflächen (`#FFFFFF` nur punktuell, Fließtext `#E5E7EB` bis `#CBD5E1`, Mindestgröße Body 16–18 sp, Titel 26–44 sp für 3–4 m Sitzabstand).
- **Eindeutige Fokuszustände:** Jeder fokussierbare Tile/Button zeigt gleichzeitig **Scale (1.04–1.07)** + **klaren 2–3 dp Akzentrahmen** + **subtilen Glow**, niemals nur Farbänderung.
- **Konsequente Back-Button-Logik:**
  - In Overlay/Dialog/Player-Settings → schließt zuerst das Overlay.
  - Auf Detail-/Sub-Screens → zurück zur vorherigen Ansicht mit Fokus-Wiederherstellung (`FocusRequester` auf zuletzt fokussiertem Element).
  - Auf Home (Row > 0) → springt zurück zum Hero/Top-Nav; nochmaliges Back öffnet Beenden-Bestätigung.
- **Performance auf Fire TV Stick (2 GB RAM):** GPU-freundliche Alpha-/Scale-Animationen (`180–240 ms`), kein schweres Echtzeit-Backdrop-Blur über animierten Videolayern.

---

## 2. Die drei Designrichtungen im Überblick

| Merkmal | **Richtung A: „NOIR CINEMA“** | **Richtung B: „ATMOS GLASS“** | **Richtung C: „VELVET GALLERY“** |
| :--- | :--- | :--- | :--- |
| **Charakter** | Klassisches IMAX-/Festival-Kino, ruhig, luxuriös, editorial | Modernes Hi-Tech-Heimkino, schwebende Ebenen, räumliche Tiefe | Kuratierte Film-Galerie, maximaler OLED-Kontrast, posterstark |
| **Hintergrund / Surface** | `#08080A` Obsidian / `#121318` | `#090D16` Mitternachtsschiefer / `#111827` | `#050507` Reines Schwarz / `#100F14` |
| **Fokus- & Markenakzent** | `#E5B85B` Warmes Champagner-Gold | `#38BDF8` Eis-Cyan + `#818CF8` Indigo | `#E11D48` Karmesin-Rot + `#F59E0B` Amber |
| **Navigation** | **Schwebende Top-Nav-Pille** oben links/mitte (lässt volle Breite für Cinema-Hero) | **Dauerhafte schmale Icon-Rail links** (faltet bei Fokus mit Textlabels aus) | **Kompakte Editorial-Top-Bar** mit klaren Tabs & Profil-/Server-Badge rechts |
| **Hero-Inszenierung** | Full-Bleed Kino-Backdrop mit weicher Vignette, links-unten Titel & „Fortsetzen / Abspielen“ | Großes Backdrop mit halbdurchsichtiger Glass-Card für Metadaten, Audio/HDR-Badges & Actions | **Split-Gallery-Hero:** links scharfes Artwork/Metadaten-Panel, rechts unbeschnittenes Kino-Key-Art |
| **Kartenformat** | 16:9-Landscape für *Continue Watching*, 2:3-Poster mit goldenem Fokus-Rahmen | Abgerundete Glass-Karten (`14 dp`), cyanfarbener Fokus-Halo, klare Badges | Scharfe `8 dp` Kanten, hohe Dichte in der Galerie, Karmesin-Rahmen + Amber-Verfügbarkeits-Pille |
| **Animationen** | Langsames Parallax-Fade (`240 ms`), sanftes Einblenden der Metadaten | Federndes Card-Lift (`190 ms`) und Rail-Expand | Präzises Crossfade (`180 ms`), sofortiger Fokus-Snap ohne Nachfedern |

---

## 3. Screen-für-Screen-Spezifikation (alle 8 geforderten Ansichten)

### 1. Home Dashboard
- **Noir Cinema:** Full-Bleed-Hero (65 % Viewport-Höhe) mit Fortschritts- oder Neuheiten-Spotlight, darunter *Continue Watching* (16:9 mit Restlaufzeit-Balken), *Kürzlich hinzugefügt*, *Seerr Trending* (direkt markiert mit Verfügbar/Anfragen).
- **Atmos Glass:** Links schmale Rail, rechts sofort einsetzende Glass-Bühne mit *Continue Watching* prominent direkt unter einem kompakteren Hero (52 %), sodass mehr Reihen „above the fold“ sichtbar sind.
- **Velvet Gallery:** Split-Hero mit direktem Schnellzugriff (Abspielen / Details / Trailer-Info), darunter kuratierte Reihen *Heimkino-Highlights (4K DV/Atmos)*, *Weiter ansehen*, *Neu im Homelab*.

### 2. Navigation
- **Noir Cinema:** Top-Nav (*Start, Filme, Serien, Suche, Discovery, Einstellungen*) blendet sich bei Scroll nach unten dezent aus, erscheint bei *Hoch* oder *Back* sofort wieder.
- **Atmos Glass:** Linke Rail bleibt stets mit Icons sichtbar (`64 dp`), erweitert sich beim Links-Fokus auf `220 dp` mit klaren Textlabels – ideal für schnelle Sprünge zwischen Discovery und Bibliothek.
- **Velvet Gallery:** Permanente schlanke Kopfzeile mit aktiver Akzentlinie unter dem Tab und Geräte-/Server-Status rechts.

### 3. Film-Detailseite
- **Alle 3 Richtungen (unterschiedlich gestylt):** Großes Backdrop, klare Codec-/Audio-/HDR-Badges (`4K`, `HDR10`/`Dolby Vision`, `DD+ Atmos`), eindeutiger Primärbutton:
  - Wenn in Plex vorhanden: **„Fortsetzen“** oder **„Abspielen“** (plus Audio-/Untertitel-Vorschau).
  - Wenn über Seerr entdeckt & fehlend: **„In Seerr anfragen“** (Status `UNKNOWN`), bzw. **„Angefragt / Lädt“** (`PENDING` / `PROCESSING`).
  - Besetzung & Ähnliche Titel als horizontale D-Pad-Row darunter.

### 4. Serien-Detailseite
- Serien-Header mit Gesamtstatus (inkl. Seerr `PARTIALLY_AVAILABLE` Hinweis, falls Staffeln fehlen), **Staffel-Tabs** direkt per D-Pad wählbar, **Episodenliste** (16:9-Thumbnails mit Titel, Laufzeit, gesehen-Haken/Fortschrittsbalken und direktem „Nächste Episode“-Sprung).

### 5. Suchansicht
- TV-optimierte Suchleiste + Bildschirmtastatur-kompatibles Eingabefeld / Quick-Chips, darunter **vereinheitlichte Ergebnisse**:
  - Sektion *In deiner Mediathek (Plex)* → direkt abspielbar.
  - Sektion *Entdecken & Anfragen (Seerr)* → zeigt Live-Status (`Verfügbar`, `Wird geladen`, `Anfragen`).

### 6. Seerr-Discovery
- Kategorien (*Trending*, *Beliebte Filme*, *Beliebte Serien*, *Demnächst*) sowie *Offene Requests* mit klaren Status-Pillen und Fortschrittsanzeige (`downloadStatus`, falls gemeldet). Ein Klick öffnet direkt die vereinheitlichte Detailseite.

### 7. Player-Oberfläche
- Minimalistisches Dark-Overlay (blendet nach 4 s Inaktivität aus): Titel/Episode, Kapitel-Marker auf der Timeline, **Skip-Intro / Skip-Credits**-Button unten rechts, Schnellmenü für **Audio-Spur** (z. B. *Deutsch DD+ 5.1*, *Englisch DD+ Atmos*), **Untertitel + Sync-Offset**, sowie **Playback-Diagnostics-Panel** (zeigt reale Werte: Codec, Auflösung, Bitrate, Audio-Sink, Modus *Direct Play / Direct Stream / Transcode*, Dropped Frames).

### 8. Einstellungen
- Links/Oben Kategorien (*Server & Konten*, *Wiedergabe & Audio/HDR*, *Hardware & Signalweg*, *Diagnose & Logs*). Zeigt aktiv genutztes Gerät (z. B. *Amazon Home Theater – 2× Echo Studio* vs. *TV-Lautsprecher*), Transport-Status (`plex.direct` HTTPS / LAN HTTP) und Log-Export ohne Secrets.

---

## 4. Entscheidungsvorlage für den Product Owner

Bitte prüfe die 3 Richtungen im interaktiven Prototyp (`prototype/index.html`, Umschaltung oben oder via Tasten `1`, `2`, `3`) und gib frei, **welche Richtung (A, B oder C — oder gezielte Kombination daraus)** wir für die finale native Compose-for-TV-Umsetzung festlegen sollen.
