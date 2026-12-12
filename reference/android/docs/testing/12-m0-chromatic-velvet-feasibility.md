# M0 – Chromatic Velvet: Performance- und Machbarkeits-Spike

**Datum:** 2026-12-03 · **Gerät:** Fire TV Stick 4K Max 2. Gen (AFTKRT, MT8696, PowerVR GE9215), Fire OS 8.1.8.6 / API 30, UI 1920×1080, Ausgabe 2160p59,94
**Basis:** `2906d8d` · **Getestete Debug-APK:** SHA-256 `029de25a28676d8fb86d…`

Alle Zahlen sind Median [Minimum-Maximum]. Synthetische Fälle n = 3, Baseline n = 5. Rohdaten: `m0-chromatic/`.
Zwei Builds: **Debug** und **release-ähnlich** (nicht debuggable, AOT `speed`, nur lokal per Init-Skript gebaut).

## 1. Aussagekraft der Messwerte

- Durchsatz (fps) und Framezeiten stammen aus `dumpsys gfxinfo`. Dauerlast-Animationen, 10 s je Lauf, Prozess je Lauf neu.
- Das gfxinfo-GPU-Histogramm läuft bei gesättigter GPU über. `gpuMs` ist aus den `framestats` berechnet und nur bei < 60 fps oder deutlich unter 16 ms aussagekräftig. Werte um 16,5 ms bei 60 fps sind an den Vsync gekoppelt.
- GPU-Takt und GPU-Auslastung sind ohne Root nicht lesbar (NICHT GEMESSEN).
- CPU in Prozent **eines** Kerns. Bitmaps in den Szenen sind synthetisch; PSS ist zwischen Fällen vergleichbar, nicht mit der App.
- Der Text in den Messszenen ist kein Nachweis für Lesbarkeit, der Screenshot keiner für das TV-Panel.

## 2. Baseline heutige App (Profil vom Product Owner freigegeben, keine Wiedergabe)

| Fall | Build | p50 | p95 | p99 | Jank | CPU | PSS |
|---|---|---|---|---|---|---|---|
| Home-Scroll | Debug | 34 | 85 [69-150] | 133 | 96 % | 27 % | 184 MB |
| Home-Scroll | release-ähnlich | 34 | 61 [61-65] | 77 | 97 % | 16 % | 152 MB |
| Sidebar offen, Live-Blur 8 | Debug | 48 | 105 | 113 | 79 % | 21 % | 184 MB |
| Sidebar offen, Live-Blur 8 | release-ähnlich | 48 | 105 [105-109] | 113 | 76 % | 17 % | 151 MB |

Die heutige Oberfläche verfehlt die M0-Zielwerte bereits. Der Sidebar-Fall enthält Öffnen, 10 s offen (mit weiterlaufender Hero-Rotation), Schließen.

## 3. M0.2 Alphamaske (Bühne 430 dp)

Beide Builds liefern dieselben GPU-Grenzen; Werte release-ähnlich:

| Bühne / Raum | Scrollen fps · p95 · Jank | Skalieren fps · p95 · Jank | Überblenden fps · p95 · Jank |
|---|---|---|---|
| ohne Maske / Bitmap | 58 · 11 · 0 % | 60 · 32 · 94 % | 60 · 32 · 97 % |
| Farbscrim / Bitmap | 52 · 48 · 60 % | 40 · 48 · 100 % | 40 · 44 · 100 % |
| **DstIn / Bitmap** | **58 · 6 · 0 %** | **60 · 5 · 0 %** | **55 · 36 · 100 %** |
| vormaskiert / Bitmap | 58 · 6 · 0 % | 60 · 5 · 0 % | 60 · 6 · 0 % |
| DstIn / **live gezeichneter Raum** | 40 · 53 · 100 % | – | 28 · 69 · 100 % |

- Scrollen läuft 58 statt 60 fps, weil die Testkurve an den Umkehrpunkten Frames ohne Änderung erzeugt.
- **Der DstIn-Layer ist in Ruhe, beim Scrollen und beim Skalieren praktisch kostenlos** (GPU ≈ 5 ms; HWUI hält ihn als Textur). Mehrbedarf gegenüber der vormaskierten Bitmap: ≈ 10 MB Grafikspeicher.
- **Beim Überblenden** wird er jedes Frame neu gerastert und verfehlt das Ziel (p95 36 ms).
- In Ruhe entstehen 0 Frames und 0 % CPU.

**Nähte** (weißes Testbild, schlechtester Fall; Abweichung in 8-Bit-Stufen vom exakten Bild):

| Variante | Rest an der Unterkante | größter Zeilensprung | Maximalfehler |
|---|---|---|---|
| Farbscrim (heutige Technik) | 38 bis 49 | 37 bis 48 | 50 |
| **DstIn** | **0** | **1,0** | **2** |
| vormaskiert | 0 | 0 | 3 |

DstIn und vormaskiert stimmen im Detailbild auf ± 2 Stufen überein, auch bei Skalierung 1,04. Nicht gemessen: Detailbühne 480 dp, Dauer der Bitmap-Vorberechnung. Die Überblendung zweier vormaskierter Bitmaps wurde hier mit „A voll, B darüber“ gezeichnet. Das misst die Kosten, aber nicht die korrekte Deckung in der Auslaufzone (Architekturbericht: bis 25 % Abweichung).

## 4. M0.2b Raumverlauf (Hauptbefund)

Nur der Raum, ohne Bühne:

| Raum | fps | p95 | GPU |
|---|---|---|---|
| zwei Verläufe live gezeichnet | **40** | 53 ms | ≈ 30 ms |
| dieselben Verläufe im Offscreen-Layer | 58 | 5 ms | ≈ 3,4 ms |
| geditherte Bitmap | 58 | 5 ms | ≈ 3,4 ms |
| Überblendung zweier Bitmaps | 60 | 5 ms | ≈ 5,3 ms |

Zwei bildschirmfüllende Verlauf-Shader sind auf dieser GPU zu teuer, sobald irgendetwas animiert. Der gecachte Layer kostet ≈ 10 MB und ist im Screenshot gegenüber live gezeichnet pixelgleich (3 Läufe, max. 1 Stufe).

**Kombination für M4** (Bühne und Raum gleichzeitig überblenden): DstIn + Raum-Überblendung 51 fps, p95 38 ms. **Vormaskiert + Raum-Überblendung 60 fps, p95 6 ms.**

## 5. M0.3 Dithering und Banding

90 von 90 Screenshots sind bytegleich mit `PixelCopy` (CRC). Der Screenshot zeigt also exakt den Fensterpuffer. Wiederholungen sind identisch.

| Variante | Farben (Discover) | großflächiger Fehler p99 (Stufen) |
|---|---|---|
| Compose `Brush` (Standard) | 185 (ohne Velvet) / 1427 (mit) | 0,07 / 0,16 |
| `Paint` mit Dither | identisch zu Compose | 0,07 / 0,16 |
| `Paint` ohne Dither | 64 / 829 | 0,45 / 0,52 |
| Bitmap gerundet | 64 / 818 | 0,45 / 0,44 |
| Bitmap mit Dreiecksrauschen | 553 / 2332 | 0,08 / 0,08 |

**Compose/Skia dithert diese Verläufe auf dem Gerät.** Ohne Dithering bleibt großflächiger Stufenfehler (Banding), mit Dithering nicht. Mediatheken und Sintel zeigen dasselbe Bild (`m0-chromatic/gradients.md`). Das betrifft den Verlauf selbst, nicht JPEG-Artworks. 4K-Skalierung, HDR-Modus und Panel können das Dithermuster verändern.

**Sichtprüfung am TV (manuell, Product Owner, 2026-12-03): BESTANDEN.**

- Testbild: `ChromaticSpikeActivity`, `scene=gradient`, `mode=compose`, `veil=true`, Palette Discover (Standard der Szene). Debug-APK `029de25a…` auf AFTKRT, Ausgabe 2160p59,94.
- Befund: keine sichtbaren Streifen, kein erkennbares Banding, keine abrupten Farbsprünge.
- Den Vergleich ohne Dithering (`nativeoff`) hält der Product Owner nicht für nötig.
- Nicht festgehalten: Fernsehermodell, Bildmodus und HDR-Einstellung, Betrachtungsabstand, Raumlicht. Die Paletten Mediatheken und Sintel sowie Verläufe unter Artworks wurden nicht am TV geprüft.

## 6. M0.4 Sidebar-Blur, Radius 14

`BlurView.kawase`, `setIsLive(false)`, `requestSingleUpdate()`, Downsample 4. Arbeitsgröße laut Pipeline 141 × 275 px, Strategie `SURFACE_TEXTURE`. Daraus und aus der Formel im Code ergeben sich 3 Iterationen (abgeleitet, nicht instrumentiert).

| Messung | Debug | release-ähnlich |
|---|---|---|
| erster Blur-Frame, kalt (Mount beim Öffnen) | 252 ms [248-329] | 118 ms [115-177] |
| erster Blur-Frame, warm | 116 ms | 84 ms |
| mit Vorwärmen der GL-Pipeline, kalt | 240 ms | 115 ms |
| Pipeline (Capture + Blur), kalt | ≈ 16 ms | ≈ 15 ms |
| EGL/Shader-Initialisierung ohne Binärcache | 12,6 ms | 10,9 ms |
| EGL/Shader-Initialisierung **mit** Binärcache | 22,2 ms | 14,8 ms |
| **BlurView dauerhaft montiert, nur Update**: bis Folgeframe | 46 bis 48 ms | 46 bis 50 ms |
| heutiger Live-Blur 8, kalt | 267 ms | 150 ms |

- **EGL-Initialisierung selbst ist nicht der Engpass** (11 bis 22 ms). Der Rest ist Montage der View, SurfaceTexture und mehrere Vsyncs.
- Der Programm-Binärcache der Bibliothek ist hier **langsamer** als Neukompilieren.
- „Dauerhaft montiert“: gemessen bis zum Frame nach dem Pipeline-Ende, nicht bis zur Anzeige am Panel. Die Dauerkosten einer montierten, unsichtbaren BlurView beim Scrollen und auf der Player-Route sind nicht gemessen.
- Ohne Live-Modus: Panel 10 s offen über bewegtem Inhalt = **1 gerenderter Blur-Frame**. Heutiger Live-Blur: 116 bis 128. In Ruhe (nichts bewegt) 0 fps und 0 % CPU; der Live-Blur hält auch in Ruhe 48 fps und 23 bis 33 % CPU.
- **50 Öffnungs-/Schließzyklen (3 Läufe je Build):** 50 EGL-Kontexte erstellt, 50 freigegeben, 0 aktiv. Grafikspeicher 27,9 → 37,0 MB, schon nach dem ersten Öffnen auf diesem Niveau (36,7 MB), danach kein Wachstum pro Zyklus. PSS +17 bis +20 MB nach 50 Zyklen, 10 s danach 1 bis 2 MB weniger. Ob der Rest freigegeben wird, ist nicht gemessen.
- **Befund zur Optik:** Der heutige Live-Blur sieht deutlich dunkler aus als das Standbild mit gleicher Tönung. Vermutung: Er nimmt die eigene Panel-Tönung mit auf (nicht per Code-Debugging belegt).

## 7. M0.5 Fallback

Logik in `OverlayBlurDecision` (nur Debug). Fehler wurden **simuliert**: Pipeline liefert nie einen Frame, verspäteter Frame (+250 ms), fehlende Fähigkeit. Ein echter EGL-Fehler wurde nicht erzeugt.

- Je Build 27 von 27 simulierten Fehlerfällen (3 Arten × 3 Zyklen × 3 Läufe) endeten in `TINTED`. Alle Entscheidungen fielen bei `panelAlpha = 0`.
- Kein Moduswechsel bei geöffnetem Panel. Wählt die Logik `TINTED`, wird die BlurView entfernt; der um 250 ms verspätete Frame erreicht sie daher nicht mehr. Eine nach `BLUR` ablaufende Frist wurde gezählt und verworfen.
- **Mit 50 ms Frist** wird beim Mount-beim-Öffnen meist die Tönung gewählt (Debug 14 von 15, release-ähnlich 10 von 15). Die Entscheidung fiel kalt erst nach 114 bis 213 ms, warm nach 50 bis 116 ms: ein `postDelayed` läuft nicht, solange der Main Thread blockiert ist. **In M8 muss gegen `SystemClock` geprüft werden, nicht gegen einen Timer.**
- Bei 95 % Tönung bleibt eine helle Überschrift dahinter schwach erkennbar.

## 8. M0.6 Submodul `experiments/blurcmp/upstream`

| Punkt | Ergebnis |
|---|---|
| Herkunft | `https://github.com/ezoushen/blur-cmp`, Tag `v0.10.3` = `f95e272` |
| Lizenz | Apache-2.0, `Copyright [2026] [ezoushen]`; keine NOTICE-Datei |
| Historie | 180 Commits seit März 2026, fast vollständig ein Autor |
| Gepinnt | `22a163a`: ein lokaler Commit (Instrumentierung, 3 Dateien, +24 Zeilen) auf `f95e272` |
| **Reproduzierbarkeit** | **NICHT GEGEBEN.** Frischer Clone + Fetch: `upload-pack: not our ref 22a163a…`. Der Commit existiert nur im lokalen Modulspeicher des Haupt-Worktrees |
| Externe Abhängigkeit | GitHub-Erreichbarkeit und Fortbestand des Fremd-Repositories |

Kein Fork erstellt, keine Remote- oder Submodul-Konfiguration geändert.

Zusätzlich gefunden: **Der committete Stand `2906d8d` baut ohne die uncommitteten Player-Dateien nicht.** `PlexPlayerScreen.kt:995` verweist auf `DebugBackdropBlurProbe`, das nur untracked im Haupt-Worktree liegt. Für M0 wurden Kopien dieser Dateien per Gradle-Init-Skript außerhalb des Repositories eingebunden. Nichts davon ist im M0-Commit.

## 9. Einordnung gegen die Abnahmekriterien

| Bereich | Ergebnis |
|---|---|
| Alphamaske ohne Nähte | **BESTANDEN** (DstIn und vormaskiert, messtechnisch); Farbscrim **NICHT BESTANDEN** |
| Framezeiten Bühne statisch, Scrollen, Skalieren | **BESTANDEN** mit gecachtem Raum |
| Framezeiten Überblenden | DstIn **NICHT BESTANDEN**, vormaskiert **BESTANDEN** (Kosten; Deckung nicht geprüft) |
| Live gezeichneter Raum | **NICHT BESTANDEN** |
| Blur ≤ 50 ms | Mount beim Öffnen **NICHT BESTANDEN**; dauerhaft montiert grenzwertig **BESTANDEN** (46 bis 50 ms, release-ähnlich) |
| Ruhemodus ohne Blur-Captures | **BESTANDEN** |
| Speicher | 50 Zyklen ohne EGL-Leck **BESTANDEN**; Gesamtbudget der neuen Oberfläche **NICHT GEMESSEN** |
| Banding | Dithering im Puffer **BESTANDEN**; Sichtprüfung am TV (Discover, Compose mit Velvet-Schicht) **BESTANDEN** |

## 10. Reproduktion

```text
python scripts/m0-chromatic-firetv.py baseline|perf|shots|gradients|blur|blur50|blurperf|egl --out DIR --reps 3
python scripts/m0-chromatic-firetv.py report --out DIR
python scripts/m0-chromatic-analyze.py stage|gradients DIR
```

Der Messtreiber verweigert andere Geräte als AFTKRT. Er sendet nie OK/CENTER, löscht keine App-Daten und startet keine Wiedergabe.
