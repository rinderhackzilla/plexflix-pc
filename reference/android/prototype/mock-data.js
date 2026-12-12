window.PLEXFLIX_DATA = {
  variants: {
    a: {
      name: "Variante A · Cinematic Gallery",
      description: "Inspiriert von Apple TV / Infuse: schwebende rahmenlose Text-Top-Navigation, vollflächiger Kino-Hero und ruhige Full-Bleed-Detailansicht ohne UI-Ballast."
    },
    b: {
      name: "Variante B · Premium Streaming",
      description: "Schmale linke Navigations-Rail für schnelle D-Pad-Wege, kompaktere Hero-Bühne mit direkt sichtbarem Weiterschauen und strukturiertem 5-Spalten-Bibliotheksgrid."
    },
    c: {
      name: "Variante C · Editorial Cinema",
      description: "Magazinartige Präsentation mit asymmetrischem Split-Hero, nummerierten Kuratiert-Highlights und ausdrucksstarker Editorial-Detailansicht."
    }
  },
  items: [
    {
      id: "m1",
      type: "movie",
      title: "Dune: Part Two",
      year: 2024,
      runtime: "166 Min",
      metaLine: "2024 · 166 Min · Sci-Fi · 4K HDR10 · DD+ Atmos",
      progress: 64,
      backdrop: "assets/hero_dune.jpg",
      poster: "assets/poster_space.jpg",
      overview: "Paul Atreides verbündet sich mit Chani und den Fremen auf einem Rachefeldzug durch die endlose Wüste von Arrakis.",
      cast: ["Timothée Chalamet", "Zendaya", "Rebecca Ferguson", "Javier Bardem"],
      status: "AVAILABLE"
    },
    {
      id: "s1",
      type: "series",
      title: "Der Schakal",
      year: 2024,
      runtime: "S01E03 · 54 Min",
      metaLine: "2024 · 1 Staffel · 10 Episoden · Drama · Thriller",
      progress: 42,
      backdrop: "assets/hero_jackal.jpg",
      poster: "assets/poster_noir.jpg",
      overview: "Ein unberechenbarer Auftragskiller gerät nach einem letzten riskanten Coup ins Visier des britischen Geheimdienstes.",
      cast: ["Eddie Redmayne", "Lashana Lynch", "Úrsula Corberó"],
      status: "AVAILABLE"
    },
    {
      id: "m2",
      type: "movie",
      title: "Blade Runner 2049",
      year: 2017,
      runtime: "164 Min",
      metaLine: "2017 · 164 Min · Neo-Noir · 4K HDR10 · DD+ Atmos",
      progress: 81,
      backdrop: "assets/poster_noir.jpg",
      poster: "assets/poster_noir.jpg",
      overview: "Ein junger Blade Runner stößt auf ein verborgenes Geheimnis, das die Überreste der Gesellschaft erschüttern könnte.",
      cast: ["Ryan Gosling", "Harrison Ford", "Ana de Armas"],
      status: "AVAILABLE"
    },
    {
      id: "s2",
      type: "series",
      title: "Severance",
      year: 2022,
      runtime: "S01E03 · 53 Min",
      metaLine: "2022 · 2 Staffeln · Mystery · 4K HDR10 · DD+ 5.1",
      progress: 0,
      backdrop: "assets/poster_thriller.jpg",
      poster: "assets/poster_thriller.jpg",
      overview: "Bei Lumon Industries werden Arbeits- und Privaterinnerungen der Angestellten chirurgisch voneinander getrennt.",
      cast: ["Adam Scott", "Britt Lower", "Zach Cherry", "John Turturro"],
      status: "PARTIALLY_AVAILABLE"
    },
    {
      id: "m3",
      type: "movie",
      title: "Interstellar",
      year: 2014,
      runtime: "169 Min",
      metaLine: "2014 · 169 Min · Sci-Fi · 4K HDR10 · 5.1",
      progress: 0,
      backdrop: "assets/poster_space.jpg",
      poster: "assets/poster_space.jpg",
      overview: "Eine Forschungsmission wagt den Sprung durch ein Wurmloch jenseits des Saturn, um eine neue Heimat für die Menschheit zu finden.",
      cast: ["Matthew McConaughey", "Anne Hathaway", "Jessica Chastain"],
      status: "AVAILABLE"
    },
    {
      id: "d1",
      type: "movie",
      title: "Nosferatu",
      year: 2024,
      runtime: "132 Min",
      metaLine: "2024 · 132 Min · Gothic Drama · Seerr Discovery",
      progress: 0,
      backdrop: "assets/poster_gothic.jpg",
      poster: "assets/poster_gothic.jpg",
      overview: "Eine düstere Erzählung über Besessenheit zwischen einer jungen Frau und einem uralten Vampir.",
      cast: ["Bill Skarsgård", "Lily-Rose Depp", "Willem Dafoe"],
      status: "PROCESSING"
    },
    {
      id: "d2",
      type: "movie",
      title: "Mickey 17",
      year: 2025,
      runtime: "137 Min",
      metaLine: "2025 · 137 Min · Sci-Fi · Über Seerr anfragbar",
      progress: 0,
      backdrop: "assets/poster_space.jpg",
      poster: "assets/poster_noir.jpg",
      overview: "Ein sogenannter Expendable auf einer Eisexpedition weigert sich, von seinem eigenen Klon ersetzt zu werden.",
      cast: ["Robert Pattinson", "Naomi Ackie", "Mark Ruffalo"],
      status: "UNKNOWN"
    }
  ],
  seriesSeasons: [
    {
      title: "Staffel 1 (In Plex)",
      episodes: [
        { code: "S01E01", title: "Die Stunde der Schatten", duration: "56 Min", watched: true },
        { code: "S01E02", title: "Spuren im Nebel", duration: "52 Min", watched: true },
        { code: "S01E03", title: "Kaltes Licht", duration: "54 Min", watched: false }
      ]
    },
    {
      title: "Staffel 2 (Seerr-Abgleich)",
      episodes: [
        { code: "S02E01", title: "Neue Kontrakte", duration: "51 Min", missing: true }
      ]
    }
  ]
};
