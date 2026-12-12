# Technische Readiness für M4 und M8 (nach M0)

**Datum:** 2026-12-03 · **Gerät:** AFTKRT (Fire OS 8.1.8.6, API 30) · **Messbuild:** release-ähnlich (nicht debuggable, AOT `speed`)
Werte sind Median [Min-Max], n = 3. Rohdaten: `m0-chromatic/readiness/`. M4 und M8 sind **nicht** begonnen.

## 1. Reproduzierbarer Build

| Befund | Maßnahme |
|---|---|
| `PlexPlayerScreen.kt` rief `DebugBackdropBlurProbe` auf. Die Funktion existiert nur im uncommitteten `features/player/src/debug` und `src/release` des Haupt-Worktrees. | Aufruf entfernt (Commit `0f5d08a`). Die Probe ist ein reines Debug-Messoverlay, die Release-Variante war bereits leer. Die uncommitteten Probe-Dateien kompilieren weiterhin, wenn sie vorhanden sind, sind dann aber nicht mehr in den Player eingehängt. |
| Submodul `experiments/blurcmp/upstream` auf dem nur lokal existierenden Commit `22a163a`. | Quellen ins Projekt übernommen (Commit `ffcc2ad`), siehe Abschnitt 2. |

Nicht übernommen: `features/player/build.gradle.kts`, `features/player/src/debug|release`, `FEATURE_BACKLOG.md`, `ROADMAP.md`, `play005-p0a-decision-audit.ps1`, `temp-evidence/`.

**Nachweis:** frischer `git clone` von `Joe/Lead-Dev` (`ffcc2ad`) ohne Submodul, ohne Init-Skript, nur mit `local.properties`.
`gradlew --no-build-cache test :app:assembleDebug :app:assembleRelease`: **BUILD SUCCESSFUL**, 112 Testsuiten, 573 Tests, 0 Fehler. Debug- und Release-APK erzeugt. Die Release-APK enthält weder Mess-Harness noch Probe (Manifest und Dex geprüft).

## 2. Blur-Bibliothek: Entscheidung

**Übernahme der Quellen (vendoring), kein Fork.** Details: `experiments/blurcmp/UPSTREAM.md`.

- Herkunft `ezoushen/blur-cmp` v0.10.3 (`f95e272`), Apache-2.0, Lizenztext beigelegt, keine NOTICE-Datei upstream.
- Umfang: genau das, was der Build schon vorher kompilierte. Das sind 29 Kotlin-Dateien aus `androidMain` ohne `cmp/` und `compose/` sowie `attrs.xml`.
- Abweichung von Upstream nur in 3 Dateien (DebugBlurMetrics-Zähler aus `22a163a`). Jede trägt einen Änderungshinweis nach Apache-2.0 §4b. Alle 29 Dateien sind bytegleich mit dem bisherigen Submodul-Stand geprüft (`diff -r`). Da `22a163a` nur diese 3 Dateien gegenüber dem Tag ändert, entsprechen die übrigen 26 dem Upstream-Tag.
- Ein Fork hätte keinen technischen Vorteil: Wir geben nichts zurück, und er bliebe eine externe Abhängigkeit.
- Nicht geändert: `submodule.blur-cmp-upstream.*` in der gemeinsamen `.git/config` und der ausgecheckte Submodul-Ordner im Haupt-Worktree. Beides wird erst beim Zusammenführen dort relevant.
- Unverändert übernommen: `BLUR_PERF_ENABLED = true` und die Debug-Zähler laufen auch im Release-Build (atomare Zähler). Ob sie im Release abgeschaltet werden sollen, entscheidet M8.

## 3. On-Demand-Blur (Produktentscheidung), Prototyp

Debug-Prototyp `ReadinessScenes.kt` (`scene=ondemand`):

1. Beim Öffnen ist die Velvet-Fläche (95 %) im ersten Frame sichtbar.
2. `BlurView.kawase`, Radius 14, `setIsLive(false)`, einmal `requestSingleUpdate()`.
3. Beim ersten Blur-Frame wird **gegen die Uhr** geprüft. Bei ≤ 180 ms blendet die Tönung in 160 ms auf 62 %. Sonst bleibt die Fläche, und die BlurView wird sofort entfernt (EGL wird freigegeben).
4. Schließen entfernt die BlurView.

| Messung | Ergebnis |
|---|---|
| erstes Öffnen nach Prozessstart | 186 bis 223 ms → **Fallback bleibt** (3 von 3) |
| weitere Öffnungen | 132 bis 149 ms → **Blur** (12 von 12) |
| simulierte Pipeline ohne Frame | Fallback 9 von 9, kein Wechsel |
| Captures je Öffnen | genau 1 (5 Öffnungen = 5 gerenderte Blur-Frames) |
| EGL-Kontexte nach 5 Zyklen | 5 erstellt, 5 freigegeben, 0 aktiv |

**Architekturbefund (M8-kritisch):** Die Bibliothek erfasst in unserer Nutzung das ganze Fenster. Ist die Fläche sofort sichtbar, wird sie mitfotografiert und weichgezeichnet: Testfläche in Grün, **99,6 % grüne Pixel** im Blur.

Abhilfe ist der vorhandene Mechanismus `BlurView.addExcludedView(View)`. Das Panel (Fläche und Inhalt) muss dafür in einer eigenen `ComposeView` liegen. Mit Ausschluss enthält der Blur 0 % grüne Pixel (`m0-chromatic/readiness/capture-exclusion.png`).

**Offen für M8:** Der D-Pad-Fokus über die Grenze der eingebetteten `ComposeView` ist **nicht geprüft**.

## 4. Offene Messungen aus M0

| Thema | Ergebnis |
|---|---|
| Vormaskierung, Rechenzeit | 1920 × 860 (430 dp): 24 ms je Bild; 1920 × 1080-Quelle auf 960 (480 dp): 27 ms. Gemessen auf dem Main Thread; in M4 im Hintergrund ausführen. |
| Vormaskierung, Deckung bei t = 0,5 | „B über A“: bis 31 Stufen zu hell in der Auslaufzone. **`BlendMode.Plus` im Offscreen-Layer**: max. 2 Stufen, also exakt. |
| Überblendung vormaskiert, `Plus`, 430 / 480 dp | 60 fps, p95 7 ms, Jank 0 % in beiden Größen |
| `DstIn` beim Überblenden 430 / 480 dp | 55 / 51 fps, p95 36 / 38 ms, Jank 100 %. Bestätigt M0. |
| `DstIn` beim Scrollen, 480 dp | 58 fps, p95 7 ms, Jank 0 %. Wie 430 dp. |
| montierte, unsichtbare BlurView | kein Frame-, GPU- oder CPU-Mehraufwand (60 fps, p95 8 ms); **+5,3 MB** Grafikspeicher dauerhaft |
| Player-Route | Code: Sidebar nur bei `showTopBar` (Player nicht enthalten), Kontextmenü nur bei `!isPlayerRoute`. Nach `0f5d08a` gibt es keine BlurView im Player-Modul. Live **NICHT GEMESSEN**, weil keine Wiedergabe erlaubt ist. |

### Gesamtspeicher (abgeleitet, nicht als Ganzes gemessen)

Die Summe stammt aus einzeln gemessenen Grafikspeicher-Differenzen.

| Baustein | Dauerhaft | Nur während Übergang oder offen |
|---|---|---|
| Raum als gecachter Layer | +10 MB | |
| Bühne mit `DstIn`-Layer | +8 MB | |
| Übergang (gemessen mit `DstIn`; die vormaskierte `Plus`-Variante lag niedriger) | | ≈ +8 MB |
| Sidebar-Blur offen | | +9 MB (in M0 auch nach dem Schließen noch belegt, vermutlich HWUI-Cache) |
| **Summe** | **≈ +18 MB** | **Spitze ≈ +35 MB** |

Basis heute: Home-PSS ≈ 150 MB (release-ähnlich). Das Ziel aus dem Architekturbericht (≤ 25 bis 30 MB) hält der Dauerzustand ein, die Spitze nicht. Eine End-to-End-Messung ist erst mit der echten Oberfläche möglich.

## 5. Risiken und Entscheidungen

1. **Erstes Öffnen nach App-Start zeigt immer den Fallback** (Kaltstart 186 bis 223 ms). Option: die BlurView beim App-Start unsichtbar vormontieren (+5,3 MB, ≈ 50 ms). Das weicht vom reinen On-Demand ab und braucht eine PO-Entscheidung.
2. Der Übergang Fläche → Blur ist sichtbar (160 ms Tönungswechsel). Das ist durch „Fallback sofort“ bedingt; das Design muss bestätigen, dass es so gewollt ist.
3. Eingebettete `ComposeView` für das Panel: Fokus und BACK-Verhalten früh in M8 prüfen.
4. Grafikspeicher nach dem Schließen (+9 MB) nicht freigegeben. In M8 mit `onTrimMemory` und längerem Ruhefenster prüfen.
5. Messwerte stammen vom release-ähnlichen Build; der Debug-Build ist beim Blur-Start etwa doppelt so langsam (M0).
6. Haupt-Worktree: Nach dem Zusammenführen bleiben der Submodul-Ordner `experiments/blurcmp/upstream` und der Eintrag in `.git/config` dort stehen, bis sie bewusst entfernt werden (`git submodule deinit`).

## 6. Empfehlung

**M4: technisch bereit.** Bedingungen:
- Raum als gecachter Layer.
- Bühne im Ruhezustand mit `DstIn`.
- Übergänge mit vormaskierten Bitmaps und `BlendMode.Plus`, berechnet im Hintergrund.

**M8: technisch bereit mit einer Auflage.** Der erste Schritt von M8 muss den Panel-Aufbau mit eingebetteter `ComposeView` auf Fokus und BACK prüfen. Zusätzlich braucht es eine PO-Entscheidung zu Risiko 1.

Beide Meilensteine bleiben bis zur Produktfreigabe gesperrt.
