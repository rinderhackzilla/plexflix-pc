/*
 * The five Android theme presets (core/designsystem PlexCinemaTheme.kt and
 * domain/model/ThemePreset.kt in the Android reference, snapshot 512cba7).
 *
 * A preset changes only the interaction colour (focus, primary action, small
 * accents) and the neutral surfaces. The room keeps following the artwork, and
 * the status colours (amber "requested", green "available", crimson errors)
 * are the same in every preset. The ids are the Android ids, so a stored
 * choice reads the same way on both platforms.
 */

export type ThemeId = "velvet_gallery" | "midnight_sapphire" | "royal_amethyst" | "orchid_noir" | "deep_petrol";

export interface ThemePalette {
  obsidian: string;
  surfaceDark: string;
  surfaceElevated: string;
  glassPill: string;
  accent: string;
  accentBright: string;
  amber: string;
  borderSubtle: string;
  focusRing: string;
  heroTint: string;
  onAccent: string;
  glassTint: string;
}

export interface ThemePreset {
  id: ThemeId;
  /** Android shows the same English name in both languages. */
  name: string;
  description: { de: string; en: string };
  palette: ThemePalette;
}

const AMBER = "#F59E0B";

/** Android `CinemaColorPalette` values; ARGB `0xAARRGGBB` written as CSS `#RRGGBBAA`. */
export const THEMES: readonly ThemePreset[] = [
  {
    id: "velvet_gallery", name: "Default",
    description: { de: "Neutral in Schwarz und Weiß (Standard)", en: "Neutral black and white (default)" },
    palette: {
      obsidian: "#050507", surfaceDark: "#101114", surfaceElevated: "#1C1D21", glassPill: "#101114DB",
      accent: "#F4F5F7", accentBright: "#FFFFFF", amber: AMBER, borderSubtle: "#FFFFFF1A",
      focusRing: "#FFFFFFF2", heroTint: "#FFFFFF14", onAccent: "#101215", glassTint: "#27272E",
    },
  },
  {
    id: "midnight_sapphire", name: "Sapphire Night",
    description: { de: "Saphirblau auf Nachtblau", en: "Sapphire blue on night blue" },
    palette: {
      obsidian: "#05070C", surfaceDark: "#0D1220", surfaceElevated: "#18213A", glassPill: "#0D1220DB",
      accent: "#8FB4FF", accentBright: "#ADC8FF", amber: AMBER, borderSubtle: "#8FB4FF1F",
      focusRing: "#8FB4FFF2", heroTint: "#5B82D61F", onAccent: "#0A1530", glassTint: "#1F2A44",
    },
  },
  {
    id: "royal_amethyst", name: "Amethyst Dusk",
    description: { de: "Amethyst auf Violett-Schwarz", en: "Amethyst on violet black" },
    palette: {
      obsidian: "#07060D", surfaceDark: "#12101E", surfaceElevated: "#1F1A33", glassPill: "#12101EDB",
      accent: "#C4A8FF", accentBright: "#D5BFFF", amber: AMBER, borderSubtle: "#C4A8FF1F",
      focusRing: "#C4A8FFF2", heroTint: "#8B6BD61F", onAccent: "#1A0F33", glassTint: "#2A2342",
    },
  },
  {
    id: "orchid_noir", name: "Orchid Noir",
    description: { de: "Orchidee auf Pflaume-Schwarz", en: "Orchid on plum black" },
    palette: {
      obsidian: "#0A060A", surfaceDark: "#170F17", surfaceElevated: "#271A27", glassPill: "#170F17DB",
      accent: "#F2A7D8", accentBright: "#F7C1E4", amber: AMBER, borderSubtle: "#F2A7D81F",
      focusRing: "#F2A7D8F2", heroTint: "#C06AA61F", onAccent: "#2A0B22", glassTint: "#35203A",
    },
  },
  {
    id: "deep_petrol", name: "Deep Petrol",
    description: { de: "Petrol auf Tiefsee-Schwarz", en: "Petrol on deep-sea black" },
    palette: {
      obsidian: "#040A0B", surfaceDark: "#0B1719", surfaceElevated: "#142629", glassPill: "#0B1719DB",
      accent: "#7FD3D8", accentBright: "#9FE0E3", amber: AMBER, borderSubtle: "#7FD3D81F",
      focusRing: "#7FD3D8F2", heroTint: "#3E9EA51F", onAccent: "#062124", glassTint: "#183337",
    },
  },
];

/** Removed Android presets and the preset that replaces them, so nobody loses a chosen theme. */
const LEGACY: Record<string, ThemeId> = { emerald_noir: "deep_petrol" };

const STORAGE_KEY = "plexflix.themePreset";

/** Android `AppThemePreset.fromId`: case-insensitive id, then legacy ids, else Default. */
export function themeFromId(id: string | null | undefined): ThemePreset {
  const wanted = id?.trim().toLowerCase() ?? "";
  return THEMES.find((theme) => theme.id === wanted)
    ?? THEMES.find((theme) => theme.id === LEGACY[wanted])
    ?? THEMES[0];
}

/** The two swatches of a theme row: accent and elevated surface (Android `themeSwatches`). */
export function themeSwatches(theme: ThemePreset): [string, string] {
  return [theme.palette.accent, theme.palette.surfaceElevated];
}

const VARIABLES: Record<keyof ThemePalette, string> = {
  obsidian: "--obsidian", surfaceDark: "--surface", surfaceElevated: "--surface-elevated", glassPill: "--glass-pill",
  accent: "--accent", accentBright: "--accent-bright", amber: "--amber", borderSubtle: "--border-subtle",
  focusRing: "--focus-ring", heroTint: "--hero-tint", onAccent: "--on-accent", glassTint: "--glass-tint",
};

/** CSS custom properties for one theme. */
export function themeVariables(theme: ThemePreset): Record<string, string> {
  const out: Record<string, string> = {};
  for (const [key, name] of Object.entries(VARIABLES) as [keyof ThemePalette, string][]) out[name] = theme.palette[key];
  return out;
}

/** The stored theme (a device-wide app setting, like Android's DataStore key `selected_theme_preset`). */
export function storedTheme(): ThemePreset {
  try { return themeFromId(localStorage.getItem(STORAGE_KEY)); } catch { return THEMES[0]; }
}

export function applyTheme(theme: ThemePreset, remember = true) {
  const root = document.documentElement;
  for (const [name, value] of Object.entries(themeVariables(theme))) root.style.setProperty(name, value);
  root.dataset.theme = theme.id;
  if (remember) {
    try { localStorage.setItem(STORAGE_KEY, theme.id); } catch { /* the choice applies for this session */ }
  }
}
