# M4 Performance-Spike: GPU-Masken, Ressourcen, UI-Auflösung

Stand 2026-12-04 · Gerät: Fire TV AFTKRT (MT8696, 1,7 GB RAM, Fire OS / API 30) · Build: release-ähnlich, AOT `speed` · Profil Rinderhack, keine Wiedergabe, keine Seerr-Anfragen.

Bewertet nach der Intervention vom 2026-12-04: aufwendige Übergänge p95 bis ≈ 33,3 ms (30 fps), 60 fps sind kein Kriterium. Die Messreihe wurde nach der Intervention abgebrochen; es gab keine weiteren Läufe.

## 1. Ergebnis in Kürze

- **M4 erfüllt das neue Ziel:** Slide-Wechsel p95 32 ms, Sidebar p95 26–27 ms. Die Ruhephase mit laufender Rotation liegt bei p95 36–38 ms. 10 schnelle Wechsel sind ein Stresstest; dort liegt p95 bei 42–53 ms.
- **Kein Speicherleck.** Grafikspeicher und PSS erreichen nach ≈ 2,5 min ein Plateau und wachsen bis 12 min nicht weiter.
  - Der Mehrverbrauch gegenüber dem Stand vor M4 hat zwei Teile: feste Render-Targets für Raum und Bühne sowie der begrenzte HWUI-Texturcache.
  - Der Texturcache ist „purgeable“, also freigebbar und kein Leck.
- **Die GPU-Masken bringen keinen Nutzen:**
  - **Feste GPU-Slots:** Das Bild ist identisch, aber es gibt weder Gewinn an Frametime noch an Speicher.
  - **Shader-Variante:** Sie ist auf dem Gerät defekt, denn der Übergang zeichnet keine Bühne. Außerdem ist sie langsamer.
  - **Empfehlung:** Nicht übernehmen; M4 bleibt unverändert.
- **Die Hauptlast liegt in der Raum-Überblendung, nicht in den Masken.**
  - Ohne Raum sinkt der Slide-Wechsel auf p95 10 ms, ohne Bühne nur auf 26 ms.
  - Für 30 fps ist keine Maßnahme nötig.
- **UI-Auflösung:** Fire OS gibt der App auf diesem Gerät bereits eine 1920 × 1080-Oberfläche, obwohl HDMI in 4K läuft. Die App rendert also schon heute in 1080p, und „Automatisch“ braucht hier keine App-Änderung.

## 2. Vergleich der Varianten (Median aus 5 Läufen je Fall)

Rohdaten: `m4-spike/raw/`, vollständige Tabellen: `m4-spike/summary.md`.

- `ref` und `ref-b` sind M4 in zwei Durchgängen; ihre Werte stimmen überein, es gibt also keine Drift.
- `slots`: feste GPU-Layer statt CPU-Vormaskierung.
- `shader`: Bild, Scrim und Maske in einem Shader, ohne Offscreen-Ebene.
- `hw`: Szenenbilder als Hardware-Bitmaps.
- `nostage`/`noroom` sind reine Ablationen, die Bühne bzw. Raum weglassen.

| Fall | M4 | slots | shader+hw | M4 ohne Bühne | M4 ohne Raum |
|---|---|---|---|---|---|
| Slide-Wechsel p95 / GPU p95 ms | **32** / 26 | 34 / 27 | 42 / 28 ¹ | 26 / 24 | **10** / 17 |
| 10 schnelle Wechsel p95 ms | 42–53 | 53 | 46 ¹ | 40 | 19 |
| Home ruhend (Rotation) p95 ms | 36–38 | 40 | 42 ¹ | 25 | 15 |
| Home scrollen p95 ms | 48 | 48 | 53 | 46 | 44 |
| Sidebar offen p95 ms | 26–27 | 27 | **73** | 25 | 25 |
| PSS / Grafik MB (Slide-Wechsel) | 230 / 110–114 | 239 / 114 | 177 / 69 | 217 / 85 | 196 / 93 |

¹ Ohne gezeichnete Bühne im Übergang (Defekt, siehe 3). Diese Werte sind deshalb zu günstig.

Home scrollen ist D-Pad-Navigation. Mit p95 48 ms ist der Wert besser als vor M4 (65 ms). Der Raum ist hier nicht der Haupttreiber, denn ohne Raum liegt p95 bei 44 ms.

## 3. GPU-Masken (Prototyp, Kurzvergleich)

- **Slots:** Drei feste `GraphicsLayer` in Quellauflösung nehmen je Szene einmal Bild, Scrim und `DstIn` auf und werden mit `Plus` addiert.
  - **Bild:** Das Ruhebild ist pixelgleich zu M4. Im Übergang beträgt der Restfehler gegenüber der exakten Mischung RMS 0,7 von 255, bei M4 sind es 0,5. Es gibt keine Helligkeitsverschiebung.
  - **Frametime:** gleich bzw. minimal schlechter.
  - **Speicher:** 2–4 zusätzliche Render-Targets, Cache bis 99 MB gegenüber 86 MB bei M4.
  - **Grund:** Der Aufwand pro Frame ist derselbe wie bei M4. Die CPU-Vormaskierung war nie der Engpass.
- **Shader:**
  - **Ruhebild:** korrekt (MAE 0,2).
  - **Übergang:** Der mehrschichtige Übergangs-Shader zeichnet auf AFTKRT nichts. Das zeigt sich in beiden getesteten Formen, siehe `m4-spike/shader-transition-missing-stage.png`. Im Übergang ist dann nur der Raum sichtbar, und die Mischung ist im Mittel 10 Stufen zu dunkel.
  - **Frametime:** Ohne gecachte Bühnenebene werden Ruhebild und Sidebar-Blur langsamer (Sidebar p95 73 ms).
- Der Prototyp ist nicht im Code, sondern archiviert in `m4-spike/gpu-stage-prototype.patch`. Der Patch ist anwendbar; Umschaltung per `setprop debug.plexflix.stage slots|shader`.

## 4. Speicher: Leckprüfung und realistischer Rahmen

Messung: Kaltstart → Home mit Rotation alle 7 s → 8 Wechsel → 10 schnelle Wechsel → 3 min Leerlauf → alle Fälle (≈ 12 min).

| Zeitpunkt | PSS MB | Grafik MB | HWUI-Cache MB (davon freigebbar) | Render-Targets |
|---|---|---|---|---|
| 5 s | 221 | 78 | 63 (37) | 7 / 32,7 MB |
| 65 s | 213–216 | 96 | 82 (56) | 7 / 32,7 MB |
| nach Wechseln | 220–235 | 100 | 86 (59) | 7 / 32,7 MB |
| Leerlauf +185 s | 211–220 | 100 | 86 (59) | 7 / 32,7 MB |
| nach ≈ 12 min | 210 | 97 | 77 (50) | 8 / 40,6 MB |

- **Kein unkontrolliertes Wachstum.**
  - Grafikspeicher und Cache bleiben ab ≈ 2,5 min konstant.
  - Native schwankt mit dem GC zwischen 26 und 52 MB, ohne Trend.
  - Die Zahl der Bildtexturen bleibt stabil bei 17–32.
- **Zusammensetzung des Mehrverbrauchs:**
  - feste Render-Targets für zwei Raum-Slots und die Bühne (≈ 24 MB)
  - begrenzter HWUI-Texturcache mit Texturen bereits gewechselter Slides: 35–60 MB freigebbar, durch das Skia-Budget gedeckelt und nach Nichtnutzung freigegeben
  - Software-Bitmaps im Native Heap
- **Realistischer Rahmen für M4 auf AFTKRT** (Home im Dauerbetrieb): PSS ≤ 250 MB, Grafik ≤ 115 MB. Vor M4 lagen die Werte bei ≈ 165–170 MB PSS und 44 MB Grafik. Als Warnsignal gilt nur ein stetiges Wachstum über 10 Minuten, nicht der Absolutwert.
- **Mögliche Korrektur (nicht umgesetzt):** Hardware-Bitmaps für die Szenenbilder.
  - **Gemessen:** PSS −50 bis −70 MB, Grafik −30 bis −45 MB, Native −20 bis −35 MB. Das ist etwa der Stand vor M4.
  - **Voraussetzung:** Die CPU-Vormaskierung kann keine Hardware-Bitmaps lesen. Übergänge müssten deshalb über GPU-Slots laufen, was einer Architekturänderung entspricht. Diese Kombination wurde laut Intervention nicht mehr gemessen.
  - **Empfehlung:** Erst nach finalem Design und nur bei konkretem Speicherproblem aufgreifen.

## 5. Automatische 1080p-UI: Machbarkeit

- **Befund AFTKRT** (`dumpsys display`):
  - Die HDMI-Ausgabe ist auf 3840 × 2160 bei 59,94 Hz eingestellt (Modus 3).
  - Das logische Display und das App-Fenster haben 1920 × 1080 bei 320 dpi.
  - Fire OS rendert die UI also in 1080p und skaliert sie im Compositor hoch. Die Videoausgabe bleibt davon unberührt.
- **Geeignete Strategie** für Geräte, deren App-Fenster größer als 1080p ist: Das Fenster wird mit `WindowManager.LayoutParams.FLAG_SCALED` und fester Größe 1920 × 1080 betrieben.
  - **Wirkung:** Die Oberfläche wird in 1080p gerendert und vom Compositor skaliert. Das kostet keinen zusätzlichen GPU-Durchgang.
  - **Abgrenzung:** Es gibt keine Änderung am Display-Modus, an HDMI oder an der Videoauflösung. Die Lösung ist lokal und reversibel.
  - **Prüfbedarf:** Verhalten auf einem echten 4K-UI-Gerät, Insets, Overlays wie Toasts und Dialoge sowie die Textschärfe.
- **Ungeeignet:**
  - `preferredDisplayModeId` und `wm size` ändern HDMI-Ausgabe oder das ganze System.
  - Eine skalierte Root-Ebene kostet einen zusätzlichen Vollbild-Durchgang und Speicher.
  - Das Downscaling über `GameManager` funktioniert erst ab API 33 und nur für Spiele.
- **Kriterien für „Automatisch“** (keine Modellliste):
  - Das App-Fenster ist größer als 1920 × 1080 Pixel **und** mindestens eines davon trifft zu:
    - `ActivityManager.isLowRamDevice`
    - Gesamt-RAM ≤ 2 GB
    - gemessene Übergangs-Frametimes p95 > 33 ms (FrameMetrics)
  - Bei einem Fenster ≤ 1080p ist nichts zu tun, und die Einstellung „Automatisch / 1080p“ wird ausgeblendet, weil sie dort wirkungslos ist.
- **Empfehlung:** Jetzt nicht implementieren. Für AFTKRT ist das Ziel bereits erfüllt. Umsetzen erst, wenn ein Zielgerät mit einer UI-Fläche über 1080p unterstützt werden soll.

## 6. Weitere Befunde und Risiken

- **Hero-Rotation:**
  - LINKS/RECHTS auf dem Hero setzt den 7-s-Timer zurück.
  - Beim Navigieren in die Reihen läuft die Rotation weiter, eine Pause erfolgt nur bei inaktivem Lifecycle.
  - Ich habe nichts geändert. Das betrifft eine Produktentscheidung bzw. M8.
- **Hauptlast Raum:** Falls flüssigere Übergänge später gefordert werden, ist die Raum-Überblendung mit zwei Vollbild-Offscreen-Ebenen der Hebel, nicht die Masken. Das ist erst nach finalem Design sinnvoll.
- **Messmethodik:**
  - GPU-Zeit aus `framestats` ist eine Untergrenze.
  - Die Übergangsaufnahmen sind Einzelbilder bei zufälliger Phase.
  - Die erste Aufnahme nach dem Kaltstart ist in allen Varianten ein Ausreißer (nicht variantenspezifisch).
- **Unvollständig:** Der Lauf „ohne Raum“ wurde durch den Abbruch nach 4 von 5 Wiederholungen beendet; die Ergebnisse sind trotzdem eindeutig.

## 7. Dateien, Build, Tests

- **Neu:**
  - `docs/testing/15-m4-performance-spike.md`
  - `docs/testing/m4-spike/` (Zusammenfassung, Rohdaten, Prototyp-Patch, Screenshot)
  - `scripts/m4-spike-analyze.py`
- **Geändert:** `scripts/m0-chromatic-firetv.py` mit dem Befehl `spike` (Speicherverlauf, Übergangsaufnahmen, GPU-Cache-Auswertung).
- **App-Code:** unverändert (M4-Stand `df877e7`).
- **Build und Tests:**
  - `:app:assembleDebug`, `:domain:test`, `:core:designsystem:testDebugUnitTest` sind grün.
  - Der Prototyp war vorher mit denselben Tests grün.
- **Gerät:**
  - M4-Debug-Build als Update installiert, kein Data-Clear, `firstInstallTime` 2026-11-27 erhalten.
  - Spike-Properties sind zurückgesetzt, `log.tag.ChromaticEnv` steht auf INFO.
