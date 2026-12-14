<p align="center"><img src=".github/icon.png" width="128" height="128" alt="Plexflix"></p>

<h1 align="center">Plexflix PC</h1>

<p align="center">Der Plex-Client für Windows 11 – mit integriertem Player, Seerr-Anfragen und einer Oberfläche, die sich nach Kino anfühlt.</p>

<p align="center"><a href="https://github.com/rinderhackzilla/plexflix-pc/releases/latest"><b>Neueste Version herunterladen</b></a></p>

---

Plexflix PC bringt deine Plex-Mediathek auf den Desktop: große Artwork-Flächen, Logos statt Textzeilen, ein Player, der Direct Play, Direct Stream und Transcode beherrscht, und Seerr direkt eingebaut, damit du Filme und Serien anfragen kannst, die noch fehlen. Gebaut für Maus, Tastatur und große Bildschirme bis 21:9.

## Funktionen

### Mediathek
- Startseite mit Hero-Slider, Weiterschauen, Kürzlich hinzugefügt und persönlichen Empfehlungen
- Mediatheken mit Home, Alle Titel und Sammlungen, Sortierung, Genre-Filter, „Nur ungesehene“ und Alphabetleiste
- Film- und Serienseiten mit Logo, Besetzung, Staffeln und Folgen, ähnlichen Titeln und Trailern
- Stumme Trailer im Hero, abschaltbar
- Merkliste aus deinem Plex-Konto, filterbar nach ungesehenen und noch nicht verfügbaren Titeln
- Plex-Home-Profile mit Profilbild und PIN

### Suche
- Suchfeld in der Navigation mit Live-Treffern aus deiner Mediathek
- Ergebnisseite mit Filtern für Filme, Serien, Folgen und Seerr

### Player
- Integrierter Player auf Basis von libmpv mit Hardware-Decoding
- Direct Play, Direct Stream und Transcode in mehreren Qualitätsstufen
- Ton- und Untertitelwahl, Untertitel-Synchronisation, bevorzugte Sprachen
- Kapitelmarken und Kapitelsprünge, Intro und Abspann überspringen, nächste Folge mit Countdown
- Bildanpassung für 21:9-Monitore mit automatischer Erkennung schwarzer Balken
- Bildwiederholrate passend zum Film, Audio-Passthrough für AC-3, E-AC-3, DTS und TrueHD
- Bildweise vor und zurück, Wiedergabestatistik, vollständig per Tastatur bedienbar (`?` zeigt alle Tasten)

### Seerr
- Entdecken mit Trends, beliebten Filmen und deinen Anfragen
- Filme und einzelne Staffeln anfragen, Status auf jedem Cover
- Benachrichtigung, sobald eine Anfrage verfügbar ist

### Windows
- Eigene Titelleiste mit Navigation, Einstellungen als Dialog
- Mit Windows starten, in die Taskleiste schließen, immer im Vordergrund
- Updates direkt aus der App: neue Versionen werden mit Änderungsliste angezeigt und auf Wunsch installiert
- Zugangsdaten verschlüsselt mit Windows (DPAPI)

## Installation

1. [Neueste Version](https://github.com/rinderhackzilla/plexflix-pc/releases/latest) öffnen und `Plexflix_…_x64-setup.exe` herunterladen.
2. Das Setup starten. Es installiert für deinen Windows-Benutzer, Administratorrechte sind nicht nötig.
3. Plexflix starten und mit deinem Plex-Konto anmelden (QR-Code oder plex.tv/link).

Das Setup ist nicht signiert. Zeigt Windows SmartScreen eine Warnung: „Weitere Informationen“ und „Trotzdem ausführen“.

**Voraussetzungen:** Windows 11 (x64), ein Plex-Konto mit Zugriff auf einen Plex Media Server. Für Anfragen optional eine Seerr- oder Jellyseerr-Instanz.

## Roadmap

- **HDR-Ausgabe** auf HDR-fähigen Bildschirmen, Tone-Mapping auf SDR
- **Windows-Medientasten** und Medienanzeige auch ohne Fensterfokus
- **Vorschaubilder** beim Spulen in der Zeitleiste
- **Kapitelliste** mit Titeln im Player
- **Untertitel-Darstellung:** Position, Hintergrund und Farbe
- **Signiertes Setup** ohne SmartScreen-Hinweis

## Datenschutz

Plexflix spricht nur mit Plex, deinem Plex Media Server, deiner Seerr-Instanz und für Updates mit GitHub. Es gibt keine Telemetrie und keinen eigenen Server.

## Lizenzen

Plexflix PC enthält libmpv (mpv 0.42.0) unter der GNU LGPL 2.1 oder später. Lizenztext und Quellangabe liegen im Installationsordner unter `libmpv`. Plex und Seerr sind Marken ihrer jeweiligen Inhaber; Plexflix ist kein offizielles Produkt von Plex.
