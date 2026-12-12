# Design-Referenzanalyse & Drei Velvet-Gallery-Varianten – Plexflix

**Stand:** 2026-11-27 | **Designkonzept:** Velvet Gallery (`#050507` OLED Black, `#100F14` Dark Surface, `#E11D48` Crimson, `#F59E0B` Amber)

---

## 1. Analyse der Designreferenzen

| Referenz | Zentrale Erkenntnisse für Plexflix | Was wir übernehmen | Was wir bewusst vermeiden |
| :--- | :--- | :--- | :--- |
| **Plex Apple TV Redesign (2025)** | Klare Trennung zwischen persönlichen Bibliotheken und globalem Entdecken; große Full-Bleed-Backdrops; starke Titel-Typografie auf Detailseiten; Cast-/Crew-Fokus. | Klare Trennung *Meine Bibliothek* vs. *Entdecken*; ruhige, bildschirmfüllende Detailseiten mit starkem Titel-Staging. | Unruhige Vermischung mit fremden werbefinanzierten Free-Streaming-Tabs. |
| **Infuse Apple TV** | Maximale Ruhe, tiefes OLED-Schwarz, „Content-first“-Philosophie ohne UI-Lärm; perfekt proportionierte 2:3-Poster im Bibliotheks-Grid; Fokus nur durch sanftes Anheben/Licht. | Visuelle Ruhe in *Meine Bibliothek*; zurückhaltende Metadaten; keine dicken Rahmen um jedes Poster im Ruhezustand. | Zu statische, altbackene Textlisten ohne cineastisches Hero-Erlebnis. |
| **Netflix TV Redesign (2025)** | Abkehr von überladenen Seitenleisten hin zu einer schlanken, rahmenlosen oberen Navigation (oder kompakten Navigation); Metadaten vorne für schnelle Entscheidung; ausgewogener Hero mit direkt sichtbarer Folgereihe. | Rahmenlose, luftige Top-Navigation (in Varianten A/C) bzw. extrem schmale Rail (Variante B); knackige Metadaten-Linie (*Jahr · Laufzeit · Format*). | Dauerhaft hektisches Auto-Play-Trailer-Flimmern auf jeder Kachel. |
| **Android TV 10-Foot Guidelines** | 3–4 m Sitzabstand: klare Fokusführung (genau 1 fokussiertes Element), große Schrift, max. 1–2 Klicks zur Wiedergabe, vorhersehbare D-Pad-Achsen. | Klare vertikale/horizontale Fokusachsen, lesbare 10-Foot-Typografie, sofortige Play-Aktion. | Klobige, stark umrandete Android-Standard-Buttons in der Navigationsleiste. |
| **PO-Referenzbilder (*Jackal* / *Cinevo*)** | *Jackal:* Starkes Full-Bleed-Key-Art mit nahtlosem Schwarz-Verlauf, kompakter Play-Pille links unten und *Starring* rechts unten. *Cinevo:* Großzügige Editorial-Typografie (*TOP 10*), rote/goldene Akzente auf reinem Schwarz. | Nahtlose Backdrop-Vignetten ohne Box-Rahmen; kompakte Play-Pille + dezentes Cast-Layout; klare typografische Akzente in Velvet Gallery. | Überladene bunte Neon-Schatten oder gedrängte Mehrfach-Spalten. |

---

## 2. Bewertung: Top-Navigation vs. Seitliche Rail auf 16:9-TVs

- **Schlanke rahmenlose Top-Navigation (ohne Button-Boxen):** Lässt die volle `1920 px` Bildschirmbreite für breite Film-Backdrops und 6–7 Poster nebeneinander frei. Funktioniert ideal für **Content-first**-Galerien (*Variante A* & *Variante C*), wenn Fokus lediglich über helle Typografie + feine Crimson-Unterstreichung angezeigt wird.
- **Schmale einklappbare Seiten-Rail (`68 px`):** Bietet maximale vertikale Höhe (`1080 px` unbeschnitten oben) und ermöglicht direktes Springen zwischen Bereichen per `DPAD_LEFT`, kostet aber im ausgeklappten Zustand ca. `210 px` horizontale Bühne (*Variante B*).

---

## 3. Drei eigenständige Velvet-Gallery-Varianten

### Variante A – Cinematic Gallery (Apple TV / Infuse-Ruhe)
- **Layout-Architektur:** Schwebende, rahmenlose Text-Navigation oben über einem **Full-Bleed-Hero** mit tiefem Verlauf ins OLED-Schwarz (`#050507`). Wenige, dafür große und luftige Reihen (16:9 *Weiterschauen* + hohe 2:3 *Poster*).
- **Detailansicht:** Vollflächiges Backdrop-Kino wie im *Jackal*-Referenzbild, Titel + knappe Metadaten links unten, dezente Besetzung rechts unten, nahtlose Play-Pille.
- **Stärke:** Höchste cineastische Ruhe und maximaler Fokus auf Film- und Serien-Artwork.

### Variante B – Premium Streaming (Effizientes Heimkino-Portal)
- **Layout-Architektur:** **Schmale linke Icon-Rail** (`68 px`, klappt bei D-Pad-Fokus auf `210 px` aus). Dadurch beginnt die Bühne ganz oben mit einem mittelhohen Backdrop-Showcase und zeigt **Weiterschauen sofort komplett „above the fold“**.
- **Bibliothek & Detail:** Strukturiertes 5-Spalten-Poster-Grid mit ruhigen Category-Pills; Detailansicht mit klarer zweispaltiger Struktur (Backdrop oben, Aktionen & Episoden/Staffeln klar gegliedert darunter).
- **Stärke:** Schnellste Orientierung und höchster Nutzwert bei großen Mediatheken.

### Variante C – Editorial Cinema (Kuratierte Magazin-Bühne)
- **Layout-Architektur:** Minimalistische Editorial-Top-Bar (`PLEXFLIX` links, reine Text-Tabs mittig, Such-Trigger rechts). Asymmetrische **Split-Editorial-Bühne** oben (großes Editorial-Titelstatement links, unbeschnittenes Key-Art rechts mit Verlauf) plus ein **„Kuratiert · Top Picks“**-Spotlight mit großen Editorial-Nummern (1–4, inspiriert vom *Cinevo*-Ansatz, reduziert auf Velvet Gallery).
- **Detailansicht:** Magazinartiges Groß-Backdrop kombiniert mit vertikalem Poster, prägnanter Besetzungsleiste und direkt erreichbaren Wiedergabe- bzw. Seerr-Request-Aktionen.
- **Stärke:** Stärkste eigenständige Markenidentität für Plexflix; wirkt wie ein kuratiertes Privatkino.

---

## 4. Strikte Trennung: Normale Einstellungen vs. Entwicklerdiagnose

In **allen drei Varianten** sind Einstellungen in zwei sauber getrennte Bereiche unterteilt:
1. **Einstellungen (Nutzer):** *Wiedergabe & Audio (Amazon Home Theater – 2 × Echo Studio)*, *Erscheinungsbild (Velvet Gallery)*, *Server & Konto (Plex / Seerr)*, *Über Plexflix*.
2. **Entwicklerdiagnose (separater Bereich):** `plex_direct_preferred`-Status, getrennte `ADR-005`-Prüfungen (`DNS`, `TCP`, `TLS`, `HTTPS`), `ADR-006`-Keystore-Persistenz/Redaction-Checks und strukturierter Log-Ringpuffer.
