# M2 Verbindliche Design-Spezifikation: Plexflix – Design C (Velvet Gallery)

**Stand:** 2026-11-27 | **Produktname:** **Plexflix** (privater Arbeitstitel) | **Status:** **Verbindlich freigegeben (Design C)**  
**Interaktiver Prototyp:** `prototype/index.html` (Start über `.\prototype\start-prototype.ps1`)

---

## 1. Gestalterische Leitlinie & Farbpalette

**Plexflix** verfolgt einen luxuriösen, cineastischen Galerie-Stil mit hohem Kontrast auf OLED- und 4K-HDR-Fernsehern:

| Token | Hex-Wert | Einsatzbereich |
| :--- | :--- | :--- |
| **OLED-Schwarz (Background)** | `#050507` | Primärer Bildschirmhintergrund, Splash Screen |
| **Surface Dark** | `#100F14` | Medienkarten, Detail-Boxen, Episodenlisten |
| **Surface Elevated** | `#1C1924` | Sekundäre Aktionen, aktive Filter-Container, Dialoge |
| **Crimson (Primärakzent & Fokus)** | `#E11D48` / `#F43F5E` | Fokusrahmen (`2.5 dp`), Primärbuttons, aktive Navigationslinie |
| **Amber (Sekundärakzent)** | `#F59E0B` | Eyebrows, Fortschrittsbalken, Status-Highlights, Lichtakzent |
| **Text Primär / Sekundär** | `#FAFAFA` / `#A1A1AA` | 10-Foot-Lesbarkeit aus 3–4 m Entfernung |
| **Verfügbarkeit (Seerr/Plex)** | `#10B981` (Verfügbar) / `#F59E0B` (Lädt/Angefragt) / `#E11D48` (Anfragen) | Klare, dezente Status-Pillen ohne visuelle Überladung |

### Typografie & Geometrie
- **Geometrie:** Präzise `8 dp` Eckenradius bei Karten und Panels (`10 dp` bei Hero-Containern), großzügige Abstände (`24–32 dp` Außenabstand, `16 dp` Reihenabstand).
- **Animationen:** Präzise, GPU-schonende Übergänge (`160–200 ms`, ohne übertriebenes Nachfedern), abgestimmt auf das 2-GB-RAM-Budget des Fire TV Stick 4K Max.

---

## 2. Informationsarchitektur & Navigation (5 Hauptbereiche)

Die obere Navigationsleiste bildet den Ausgangspunkt für M2/M3 und ist vollständig per D-Pad bedienbar:

1. **`Home`** – Kuratierte Übersicht (kein bildschirmfüllender Fullscreen-Hero)
2. **`Meine Bibliothek`** – Filme, Serien, Sammlungen & Filter
3. **`Entdecken`** – Seerr Discovery & offene Medienwünsche
4. **`Suche`** – Vereinheitlichte Suche über Plex & Seerr
5. **`Einstellungen`** – Server, Audio/HDR-Diagnose, Transport & Datenschutz

### D-Pad- & Fokus-Regeln
- **Top-Bar → Inhalt:** `DPAD_DOWN` fokussiert den primären Action-Button des Split-Hero (oder die erste Kartenreihe auf anderen Screens); `DPAD_UP` aus der obersten Inhaltsreihe kehrt zur aktiven Navigations-Registerkarte zurück.
- **Horizontale Reihen (`LazyRow`):** `DPAD_LEFT` / `DPAD_RIGHT` navigiert flüssig innerhalb der Reihe ohne Fokusverlust; Fokus wird durch `2.5 dp` Crimson-Rahmen + `Scale 1.05` + dezenten Glow eindeutig hervorgehoben.
- **Back-Button-Verhalten:**
  - In Detailansichten / Player-Vorschau / Einstellungen-Subpanels → zurück zur vorherigen Ansicht mit Wiederherstellung der Navigationsposition.
  - Auf `Entdecken`, `Suche`, `Meine Bibliothek`, `Einstellungen` → zurück zu `Home`.
  - Auf `Home` (in unteren Reihen) → Sprung nach oben in den Hero / die Navigation.

---

## 3. Startseite (`Home`) – Ausgewogene Übersicht

Die Startseite verzichtet ausdrücklich auf ein überdimensionales Vollbild-Banner und gliedert sich in **fünf klar strukturierte Bereiche**:

1. **Kompakter Split-Hero:** Links Titel, knappe Metadaten (Jahr, Laufzeit, Format-Badges), Kurzbeschreibung und primäre Aktionen (*Fortsetzen/Abspielen*, *Details*); rechts das großformatige Kino-Artwork.
2. **Weiterschauen:** 16:9-Karten mit dezentem Amber-/Crimson-Fortschrittsbalken und Episoden-/Restzeit-Hinweis.
3. **Neu in deiner Bibliothek:** Hochformatige 2:3-Poster der zuletzt hinzugefügten Plex-Filme und -Serien.
4. **Für dich entdecken:** Empfehlungen / Seerr-Discovery-Titel mit direktem Verfügbarkeits-Status (*Verfügbar*, *Angefragt*, *Anfragen*).
5. **Kuratierte Kategorien, Genres & Sammlungen:** Ausgewählte Reihen (z. B. *Heimkino-Highlights*, *Sci-Fi & Neo-Noir*), begrenzt und übersichtlich gehalten.

---

## 4. Detailansichten (Film & Serie)

- **Filmdetail:** Großes Artwork/Key-Art, Titel & Metadaten (Jahr, Laufzeit, Genre), Video-/Audio-Badges, Beschreibung, **Besetzung** (kompakte Rollen-/Darstellerleiste), sofort erreichbare **Wiedergabeaktionen** (*Abspielen/Fortsetzen*, *Audio/Untertitel* bzw. *Über Seerr anfragen*), sowie **Ähnliche Inhalte** darunter.
- **Seriendetail:** Analog zum Film-Header + Gesamtstatus (inkl. *Teilweise verfügbar*), direkt per D-Pad wählbare **Staffel-Tabs**, **Episodenliste** (Laufzeit, Gesehen-Status, direkter Start oder Request fehlender Staffeln) sowie **Besetzung** und **Ähnliche Serien**.

---

## 5. Startanimation / Splash Screen (Konzept)

- **Visuelle Gestaltung:** OLED-schwarzer Hintergrund (`#050507`), zentrales **Plexflix**-Logo (Crimson `#E11D48` / `#FAFAFA`), begleitet von einem dezenten horizontalen **Crimson-/Amber-Lichtschimmer** (`#E11D48` → `#F59E0B`).
- **Zeitverhalten (~1,5 Sekunden Orientierung, keine künstliche Wartezeit):**
  - Die Einstiegsanimation dauert ca. `1,5 s` (sanftes Einblenden + dezenter Lichtsweep).
  - Sind die initialen Startdaten früher bereit, erfolgt nach dem ~1,5 s-Markenauftritt der nahtlose Crossfade-Übergang zu `Home`.
  - Dauert das Laden länger (z. B. langsamer Server-Wakeup), bleibt unter dem Logo ein dezenter Amber-/Crimson-Ladeindikator sichtbar, bis `Home` bereit ist.
- **Hinweis zur Umsetzung:** In M3 wird dieses Verhalten konzeptionell im Prototyp sowie als schlanker, nicht-blockierender Startup-Overlay im nativen Gerüst vorbereitet; aufwendige Shader-/Lottie-Animationen werden erst nach finaler Startup-Architektur ergänzt.
