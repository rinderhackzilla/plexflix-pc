# blur-cmp: Herkunft und Lizenz

`vendor/` enthält einen Teil des Quellcodes von **blur-cmp v0.10.3**
(https://github.com/ezoushen/blur-cmp, Tag `v0.10.3`, Commit
`f95e272ac3a33f3c0f4ccdd76060fc848898f64d`), Copyright 2026 ezoushen,
lizenziert unter der **Apache License 2.0** (`vendor/LICENSE`, unverändert).
Das Upstream-Repository enthält keine NOTICE-Datei.

## Übernommener Umfang

- `blur-cmp/src/androidMain/kotlin` ohne die Pakete `io.github.ezoushen.blur.cmp`
  und `io.github.ezoushen.blur.compose` (KMP- und Compose-Overlay-APIs; sie wurden
  schon vorher vom Build ausgeschlossen): 29 Kotlin-Dateien.
- `blur-cmp/src/androidMain/res/values/attrs.xml`.

Eigene Ergänzungen außerhalb von `vendor/`: `src/main/kotlin/.../cmp/CompatibilityTypes.kt`
(drei KMP-Modelltypen für Kotlin 2.1) und `DebugBlurMetrics.kt`.

## Änderungen gegenüber Upstream

Nur in drei Dateien, jeweils mit Hinweis in der ersten Zeile (Apache-2.0, Abschnitt 4b):
`algorithm/OpenGLBlur.kt`, `capture/SurfaceCapture.kt`, `view/BlurView.kt`. Sie zählen
Lebenszyklus- und Capture-Ereignisse in `DebugBlurMetrics` (+24 Zeilen, keine
Verhaltensänderung). Das entspricht dem früheren lokalen Submodul-Commit `22a163a`,
der nie veröffentlicht wurde.

Seit 2026-12-07 zusätzlich Capture-Listener (Verhaltensänderung nur, wenn ein Listener gesetzt ist):
`view/BlurView.kt` (`CaptureListener`, `setCaptureListener`), `BlurController.kt` (`setCaptureListeners`),
`capture/DecorViewCapture.kt` und `capture/SurfaceTextureCapture.kt` (Aufruf direkt vor und nach dem
Zeichnen in den Capture-Puffer). Damit blendet die Sidebar ihre Compose-Vordergrundebene während der
Aufnahme aus, so wie `addExcludedView` es für Views tut; sonst erschien die weiße Fokus-Pille
verschwommen im Glas. Der RenderNode-Pfad (ab API 31) ruft die Listener nicht auf.

Prüfen: Tag `v0.10.3` auschecken und mit `vendor/kotlin` vergleichen. Abweichen
dürfen nur die fünf genannten Dateien.

## Warum kein Submodul mehr

Der gepinnte Commit `22a163a` lag nur lokal. Ein frischer Clone konnte ihn nicht
holen (`upload-pack: not our ref`), der Build war nicht reproduzierbar. Zudem hing
er am Fortbestand eines fremden Repositories. Ein eigener Fork bringt keinen
technischen Vorteil, solange nichts an Upstream zurückgegeben wird.

## Updates

Neue Upstream-Version: Tag auschecken, dieselben Pfade nach `vendor/` kopieren,
die Instrumentierungsstellen und Capture-Listener erneut anwenden, Commit und Lizenz hier nachtragen.
