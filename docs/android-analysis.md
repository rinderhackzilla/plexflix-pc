# Android source analysis

**Status: in progress, started 2026-12-12.** Source: the Android reference in [`reference/android`](../reference/REFERENCE.md), commit `512cba7` (2026-12-10), read only. Every value here is read from that source; file paths are relative to `reference/android`. Where the Android build would differ from its source (the build was not run), this document cannot tell.

Sections are added as each area is read. Each section ends with what Plexflix for Windows takes from it.

## 1. Design system (`core/designsystem`)

### 1.1 Theme presets (`theme/PlexCinemaTheme.kt`, `domain/model/ThemePreset.kt`)

A preset changes only the interaction colour (focus fill, focus ring, progress, small accents) and the neutral surfaces. The room keeps following the artwork; the status colours are the same in every preset. The ids are stored in the settings (`selected_theme_preset`, a device-wide DataStore key) and stay stable; the removed `emerald_noir` maps to Deep Petrol. Unknown ids fall back to Default.

| Id | Name | Obsidian | Surface | Elevated | Accent | Accent bright | Focus ring | Hero tint | On accent | Glass tint |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `velvet_gallery` | Default | `#050507` | `#101114` | `#1C1D21` | `#F4F5F7` | `#FFFFFF` | `#FFFFFF` α 0.95 | `#FFFFFF` α 0.08 | `#101215` | `#27272E` |
| `midnight_sapphire` | Sapphire Night | `#05070C` | `#0D1220` | `#18213A` | `#8FB4FF` | `#ADC8FF` | accent α 0.95 | `#5B82D6` α 0.12 | `#0A1530` | `#1F2A44` |
| `royal_amethyst` | Amethyst Dusk | `#07060D` | `#12101E` | `#1F1A33` | `#C4A8FF` | `#D5BFFF` | accent α 0.95 | `#8B6BD6` α 0.12 | `#1A0F33` | `#2A2342` |
| `orchid_noir` | Orchid Noir | `#0A060A` | `#170F17` | `#271A27` | `#F2A7D8` | `#F7C1E4` | accent α 0.95 | `#C06AA6` α 0.12 | `#2A0B22` | `#35203A` |
| `deep_petrol` | Deep Petrol | `#040A0B` | `#0B1719` | `#142629` | `#7FD3D8` | `#9FE0E3` | accent α 0.95 | `#3E9EA5` α 0.12 | `#062124` | `#183337` |

- Glass pill: the surface at α 0.86. Subtle border: white α 0.10 in Default, the accent α 0.12 elsewhere.
- Fixed in every preset: amber `#F59E0B` ("requested"), available green `#10B981`, processing amber `#F59E0B`, missing crimson `#E11D48`, completed mint `#34D399`; text primary `#FAFAFA`, secondary `#C4C2CC`, muted `#A1A1AA`, subtle `#71717A`.
- Rules written in the source: on-accent on accent at least 7:1, accent against the surface at least 3:1.
- Settings shows each preset as a row: check mark when chosen, the English name (same in both languages), and two 28 dp swatches with a 7 dp radius (accent, elevated surface). The description is in the model but not shown in the row.

### 1.2 Typography, spacing, shapes, focus (`theme/PlexCinemaTheme.kt`)

- Font: Manrope 400, 500, 600 and 700 (`res/font`); ExtraBold and Black use the 700 file.
- Type scale (size/line height in sp): hero title 34/40 SemiBold, letter spacing −0.6; screen title 22/28 SemiBold, −0.3; section title 15/20 SemiBold; card title 13/17 SemiBold; body 14/22 Normal at white 88 %; meta 12/17 Medium muted; nav item 13/17 Medium; button 13/18 SemiBold; badge 11/14 SemiBold, +0.3.
- Spacing (dp): 4, 8, 12, 16, 24, 32; screen edge 44, top bar 58, section gap 24, card gap 14.
- Shapes (dp): chip 6, card 10, panel 12, dropdown 12, pill fully round. Poster and wide cards use 8.
- Focus tokens: scale 1.02 (pressed 0.98), border 2 dp focused and 1 dp idle, 180 ms, easing `cubic-bezier(0.16, 1, 0.3, 1)`.
- Focus ring (`components/FocusRing.kt`): a 2 dp line 3 dp outside the element, concentric with its shape, in the theme focus colour. It never changes the layout.

### 1.3 Buttons, cards, sidebar

- Pills (`components/CinemaComponents.kt` `CinemaPillButton`, `components/DeckButtonColors.kt`, "TV OS Deck"): height 40 dp, padding 18 dp, gap 7 dp, fully round. At rest graphite `#26292E` α 0.92 (secondary) or `#3A3E45` α 0.95 (primary) with a white α 0.10 hairline and `#EEF0F2` text; in focus the theme accent with on-accent text, no hairline, the focus ring and scale 1.02, 180 ms. Disabled at α 0.5, still focusable.
- Poster card (`PosterCard`): 122 dp wide, 2:3, radius 8 dp, white α 0.08 hairline, focus ring in the focus colour, white α 0.05 over the artwork in focus, **no scaling** (`CinemaPosterGeometry` keeps focused and unfocused cards the same size). Title 12 sp SemiBold, subline 10.5 sp muted.
- Wide card (`ContinueWatchingCard`, also "Recently added" on Home): 207 dp, 16:9, same frame; a bottom fade to obsidian α 0.72 from 55 % height; a 3 dp progress bar (track white α 0.20, fill accent bright, at least 5 %). Title 12.5 sp.
- Library grid: six columns (`LIBRARY_GRID_COLUMNS`).
- Navigation island (`components/VelvetOverlaySidebar.kt`, `domain/model/StartupAndSidebarState.kt`): 256 dp wide, 20 dp from the edge, radius 26 dp, a 0.6 dp white α 0.12 border, frosted glass: a vertical gradient of the theme glass tint at α 0.30, then 35 % towards black at α 0.35, then 50 % towards black at α 0.40, over a live blur. Items 40 dp high, radius 12 dp, a 26 dp icon circle (white α 0.09, selected α 0.16), label 13.5 sp Medium at white α 0.80 (selected white). Focus is the accent pill with on-accent ink. Group labels 11.5 sp Medium at white α 0.45. On Android the island slides over the page.

### 1.4 Brand and loading (`components/PlexflixLoadingScreen.kt`, `components/VelvetFocusAndBrand.kt`)

- Wordmark: `res/drawable-nodpi/logo_plexflix_wordmark.png` (640 × 159, red). Navigation brand 22 dp high (15 dp inside the island). Monogram `logo_plexflix_mark.png` (139 × 256).
- Loading screen, one picture from sign-in until Home: a diagonal gradient `#16161E` → `#050507` (the window background uses the same colours), the wordmark 66 dp high in the centre, below it (120 dp below the centre) a 28 dp spinner with a 2.5 dp stroke at white α 0.85 and the text "Wird geladen" / "Loading" at 14 sp, white α 0.65. After 25 s the text turns into "Plexflix braucht ungewöhnlich lange zum Laden. Neu starten und noch einmal versuchen?" (15/22 sp, white α 0.85) and a primary "Neu starten" pill that restarts the app; the sign-in stays stored.
- Title logos (`PlexTitleLogoOrText`): a clear logo up to 360 × 66 dp, minimum 32 dp; while it loads the space stays reserved; a failed load is retried once before the title text (hero title style, two lines at most) appears. A logo that is dark nearly everywhere (90 % of the visible pixels below relative luminance 0.08, `domain/artwork/LogoContrast.kt`) is drawn white.

### 1.5 Chromatic Environment (`environment/*`, `domain/artwork/*`)

- **Extraction** (`ArtworkPaletteExtractor.kt`, a port of the design reference `referenz-extraktion.py`): the artwork is read once into a colour zone (x 35–100 %, y 0–85 %, resized to 96 × 54 with Pillow's BOX filter) and a contrast zone (x 0–40 %, y 35–85 %, 64 × 36). Contrast class from the mean OKLab L of the colour zone and the 95th percentile L of the contrast zone: bright artwork if mean > 0.55 or text L > 0.56, high dark if mean < 0.24 and text L < 0.35, else balanced. Pixels count when chroma > 0.025 and 0.08 < L < 0.96; under 6 % such pixels gives the neutral room. Base hue: peak of a 36-bin hue histogram weighted by √C, smoothed with (0.4, 0.8, 1, 0.8, 0.4); accent hue: the same with weight C^1.5·√L, only 25–70° from the base hue, else (share under 10 %) the base hue. Hues 75–125° are moved away from olive. Base L 0.225 / 0.262 / 0.275 by class; base C = 0.62·C clamped to 0.030–0.066; accent L + 0.055, C = 0.75·C clamped to 0.045–0.092; velvet L − 0.058, C = 0.36·C clamped to 0.016–0.034. Out-of-gamut colours lose chroma in steps of 0.004. The test resources hold seven images and the reference's expected results.
- **Neutral room**: OKLCH (0.20, 0.010, 300), accent (0.27, 0.014, 300), velvet (0.16, 0.008, 300).
- **Route rooms** (`EnvironmentHost.kt`, fixed, never react to content): Discover `#052131` / `#3F1C31` / `#0A151D`, Libraries `#121D28` / `#012D31` / `#0D1217`, Search `#161835` / `#322132` / `#0F101E`, Settings `#281423` / `#202127` / `#170E15` (base, accent, velvet).
- **Room** (`ChromaticEnvironment.kt`): a 115° linear gradient with the base at 0 % and 30 % and the accent at 100 %, plus a vertical velvet gradient from the seam (300 dp) to the bottom, velvet α 0 to α 0.62. Two offscreen slots hold the keyframes; only the visible keyframes are drawn.
- **Stage** (`StagePainting.kt`): the artwork fills the width, aligned right, vertical focus at 40 %, 430 dp high. A horizontal text scrim in the room base (stops 0 / 0.36 / 0.44 / 0.54 / 0.72 at factors 1 / 0.94 / 0.74 / 0.38 / 0) with strength 0.62, 0.76 or 0.88 by contrast class, then an alpha mask (opacity 1 down to 46 %, 0.72 at 66 %, 0.26 at 85 %, 0 at the bottom).
- **Transitions**: room and image change together in 500 ms (`FastOutSlowInEasing`). A room change crossfades three keyframes: from, the OKLCH midpoint (so no grey middle), to. A change starts only when the new image and palette are ready; until then the old room stays. A new request during a transition starts from the visible mix (at most three stage layers). Each page keeps its last room, so going back shows it at once; late results of pages that left the back stack are ignored (`EnvironmentOwnership.kt`). The room is never black: route palette, then the scene, then the last known palette of that artwork, then the current room, then neutral.
- **Caches**: palettes by pixel fingerprint (FNV-1a over the colour zone, 256 entries) and by artwork identity (Plex transcoder inner path, TMDB path without size, else path without size and token parameters).
- Mode: the backdrop is used; a poster only when there is no backdrop (poster fallback). Plex backdrops are requested at 1280 × 720 (`PlexMediaApi.transcodeUrl`), TMDB ones at `w1280`; the extractor samples the image at that size.
- **Where the environment shows** (`AppRoutes.ENVIRONMENT_ROUTES`): Home, Discover, Search, library section, movie, series, Seerr movie and series, collection and actor pages. Everything else (Settings, the library overview, the player) is opaque on the obsidian background; the Settings route palette is defined but no page uses it.
- **Per page** (`ChromaticHeroBackdrop` calls):
  - Home: the active hero slide; the room follows its artwork, the next slide is preloaded.
  - Discover: the hero with the fixed Discover room; only the image and its scrim strength follow the artwork.
  - Search (`SearchFocusPanel`): the fixed Search room, `posterOnStage = false`.
  - Library section: the library hero (artwork room); without a hero, and on collection pages, the fixed Libraries room without a stage.
  - Movie, series, Seerr detail: the title's backdrop, `posterOnStage = false` (a poster only colours the room).
  - Actor page: no artwork of its own; it stands in the room it was opened from.
  - No artwork at all: the neutral room without a stage. Load error: last known palette of the artwork, else of the page, else the current room.

### What Windows takes from section 1

| Area | Windows | Package |
| --- | --- | --- |
| Five presets, ids, legacy id, contrast rules, settings rows | `src/theme.ts`, Settings > Theme, stored as `plexflix.themePreset` in the WebView's local storage (device-wide like Android) | 1 |
| Manrope, type scale, spacing, shapes, focus ring, pills, cards, island | `src/style.css`, `src/assets/fonts` | 1 |
| Wordmark, loading screen with the 25 s restart offer | `src/brand.tsx` (restart reloads the window) | 1 |
| Chromatic extraction, route rooms, stage mask and scrim, 500 ms transitions, page ownership | `src/artwork.ts` (extractor, OKLCH, cache, ownership, transitions; parity test against the seven Android reference images), `src/environment.tsx` (room, stage, host), `src/style.css` | 2 |
| Title logo retry and white tint for dark logos | — | with PF-08 |

### Windows adaptations of the Chromatic Environment (package 2)

- The room is fixed behind the whole window, so the frosted island shows it like the Android overlay sidebar. The stage sits at the top of the scrolling content column (the island stays open beside the content on Windows) and scrolls with the page.
- The palette is always sampled from the artwork at exactly 1280 × 720 like on Android. On a scaled display (125 % and more) the stage shows a second, sharper copy at the screen scale.
- Stage layers are added with `mix-blend-mode: plus-lighter` during a transition, the WebView form of Android's `BlendMode.Plus` with premasked bitmaps; the mask covers all layers at once.
- A returning page loads its data again on Windows. Until it has, it keeps its stored room and stage instead of falling back to the current room.
- With "reduce motion" set in Windows, the room and stage change at once instead of over 500 ms. In high-contrast mode the room and stage are not drawn.
- The palette cache holds 256 entries like Android; the last two scenes stay decoded.

