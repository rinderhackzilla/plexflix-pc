package com.plexcinema.core.designsystem.theme

import androidx.compose.ui.text.style.TextMotion
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import com.plexcinema.core.designsystem.R
import com.plexcinema.domain.model.AppThemePreset

/**
 * TV OS Deck: the app's only typeface, Manrope, bundled locally (no runtime dependency on Google Fonts).
 * Weights 400, 500, 600 and 700; ExtraBold and Black render as 700, so no screen gets heavier than Bold.
 * Hierarchy comes from size and grey, not from weight.
 */
val ManropeFontFamily: FontFamily = FontFamily(
    Font(R.font.manrope_400, FontWeight.Light),
    Font(R.font.manrope_400, FontWeight.Normal),
    Font(R.font.manrope_500, FontWeight.Medium),
    Font(R.font.manrope_600, FontWeight.SemiBold),
    Font(R.font.manrope_700, FontWeight.Bold),
    Font(R.font.manrope_700, FontWeight.ExtraBold),
    Font(R.font.manrope_700, FontWeight.Black)
)

/**
 * Zentrale, unveränderliche Farbpalette pro Theme-Preset (Velvet Gallery 2.0 / THEMES-001).
 * Verbindliche Basiswerte der Stitch-Vorlage:
 * Oled #050507 · Surface #100F14 · Crimson #E11D48 · CrimsonHover #F43F5E · Amber #F59E0B
 */
@Immutable
data class CinemaColorPalette(
    val obsidian: Color,
    val surfaceDark: Color,
    val surfaceElevated: Color,
    val glassPill: Color,
    val crimson: Color,
    val crimsonBright: Color,
    val amber: Color,
    val borderSubtle: Color = Color(0x1AFFFFFF),
    val focusRing: Color = crimson.copy(alpha = 0.88f),
    val heroAmbientTint: Color = crimson.copy(alpha = 0.14f),
    val textPrimary: Color = Color(0xFFFAFAFA),
    /** `text-secondary` (Designsystem §1/§13): Metazeilen, Kicker, Status ohne Farbbedeutung. */
    val textSecondary: Color = Color(0xFFC4C2CC),
    val textMuted: Color = Color(0xFFA1A1AA),
    val textSubtle: Color = Color(0xFF71717A),
    val availableGreen: Color = Color(0xFF10B981),
    val processingAmber: Color = Color(0xFFF59E0B),
    val missingCrimson: Color = Color(0xFFE11D48),
    /** Text and icon on a filled accent surface ([crimson]/[crimsonBright]). Dark in the neutral Default preset. */
    val onAccent: Color = Color.White,
    /** Hue of the sidebar/submenu glass tint (drawn at 30–40 % over the live blur). */
    val glassTint: Color = Color(0xFF27272E)
)

/**
 * „Default“ (2026-12-07, id `velvet_gallery` stays for stored settings): neutral black and white. Focus ring,
 * progress and small accents are white; text on a filled accent is dark ([CinemaColorPalette.onAccent]). Errors keep
 * the fixed red [CinemaColorPalette.missingCrimson].
 */
val VelvetGalleryPalette = CinemaColorPalette(
    obsidian = Color(0xFF050507),        // OLED-Schwarz
    surfaceDark = Color(0xFF101114),
    surfaceElevated = Color(0xFF1C1D21),
    glassPill = Color(0xDB101114),
    crimson = Color(0xFFF4F5F7),         // neutral accent (off-white)
    crimsonBright = Color(0xFFFFFFFF),
    amber = Color(0xFFF59E0B),           // Verbindliches Amber
    borderSubtle = Color(0x1AFFFFFF),
    focusRing = Color(0xF2FFFFFF),
    heroAmbientTint = Color(0x14FFFFFF),
    onAccent = Color(0xFF101215)
)

// Presets (THEMES-001, revised 2026-12-07, TV OS Deck): every preset is a light, slightly muted accent that fills the
// focus pills (menus, buttons, OSD) with its dark onAccent ink, draws the focus ring, the progress and the small
// accents, and tints the surfaces and the sidebar glass with a cast of the same hue. `amber` stays the binding status
// Amber (it means „Angefragt“), accents avoid amber and green, errors keep the fixed `missingCrimson`.
// onAccent on accent ≥ 7:1, accent against `surfaceDark` ≥ 3:1.

val MidnightSapphirePalette = CinemaColorPalette( // „Sapphire Night“: cool blue, night sky
    obsidian = Color(0xFF05070C),
    surfaceDark = Color(0xFF0D1220),
    surfaceElevated = Color(0xFF18213A),
    glassPill = Color(0xDB0D1220),
    crimson = Color(0xFF8FB4FF),
    crimsonBright = Color(0xFFADC8FF),
    amber = Color(0xFFF59E0B),
    borderSubtle = Color(0x1F8FB4FF),
    focusRing = Color(0xF28FB4FF),
    heroAmbientTint = Color(0x1F5B82D6),
    onAccent = Color(0xFF0A1530),
    glassTint = Color(0xFF1F2A44)
)

val AmethystDuskPalette = CinemaColorPalette( // „Amethyst Dusk“: soft lilac after sunset
    obsidian = Color(0xFF07060D),
    surfaceDark = Color(0xFF12101E),
    surfaceElevated = Color(0xFF1F1A33),
    glassPill = Color(0xDB12101E),
    crimson = Color(0xFFC4A8FF),
    crimsonBright = Color(0xFFD5BFFF),
    amber = Color(0xFFF59E0B),
    borderSubtle = Color(0x1FC4A8FF),
    focusRing = Color(0xF2C4A8FF),
    heroAmbientTint = Color(0x1F8B6BD6),
    onAccent = Color(0xFF1A0F33),
    glassTint = Color(0xFF2A2342)
)

val OrchidNoirPalette = CinemaColorPalette( // „Orchid Noir“: dusty orchid pink on near-black
    obsidian = Color(0xFF0A060A),
    surfaceDark = Color(0xFF170F17),
    surfaceElevated = Color(0xFF271A27),
    glassPill = Color(0xDB170F17),
    crimson = Color(0xFFF2A7D8),
    crimsonBright = Color(0xFFF7C1E4),
    amber = Color(0xFFF59E0B),
    borderSubtle = Color(0x1FF2A7D8),
    focusRing = Color(0xF2F2A7D8),
    heroAmbientTint = Color(0x1FC06AA6),
    onAccent = Color(0xFF2A0B22),
    glassTint = Color(0xFF35203A)
)

val DeepPetrolPalette = CinemaColorPalette( // „Deep Petrol“: calm sea-glass teal
    obsidian = Color(0xFF040A0B),
    surfaceDark = Color(0xFF0B1719),
    surfaceElevated = Color(0xFF142629),
    glassPill = Color(0xDB0B1719),
    crimson = Color(0xFF7FD3D8),
    crimsonBright = Color(0xFF9FE0E3),
    amber = Color(0xFFF59E0B),
    borderSubtle = Color(0x1F7FD3D8),
    focusRing = Color(0xF27FD3D8),
    heroAmbientTint = Color(0x1F3E9EA5),
    onAccent = Color(0xFF062124),
    glassTint = Color(0xFF183337)
)

fun cinemaPaletteFor(preset: AppThemePreset): CinemaColorPalette = when (preset) {
    AppThemePreset.VELVET_GALLERY -> VelvetGalleryPalette
    AppThemePreset.MIDNIGHT_SAPPHIRE -> MidnightSapphirePalette
    AppThemePreset.ROYAL_AMETHYST -> AmethystDuskPalette
    AppThemePreset.ORCHID_NOIR -> OrchidNoirPalette
    AppThemePreset.DEEP_PETROL -> DeepPetrolPalette
}

/** The two colours shown for a preset in the theme list: interaction colour and base tone. */
fun themeSwatches(preset: AppThemePreset): Pair<Color, Color> =
    cinemaPaletteFor(preset).let { it.crimson to it.surfaceElevated }

@Immutable
data class CinemaSpacingTokens(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val screenHorizontal: Dp = 44.dp,
    val topBarHeight: Dp = 58.dp,
    val sectionGap: Dp = 24.dp,
    val cardGap: Dp = 14.dp
)

@Immutable
data class CinemaShapeTokens(
    val chip: Shape = RoundedCornerShape(6.dp),
    val card: Shape = RoundedCornerShape(10.dp),
    val panel: Shape = RoundedCornerShape(12.dp),
    val dropdown: Shape = RoundedCornerShape(12.dp),
    val pill: Shape = CircleShape
)

@Immutable
data class CinemaFocusTokens(
    val scaleFocused: Float = 1.02f,
    val scalePressed: Float = 0.98f,
    val borderFocused: Dp = 2.dp,
    val borderIdle: Dp = 1.dp,
    val animDurationMs: Int = 180,
    val easing: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
)

@Immutable
data class CinemaTypographyTokens(
    val heroTitle: TextStyle,
    val screenTitle: TextStyle,
    val sectionTitle: TextStyle,
    val cardTitle: TextStyle,
    val body: TextStyle,
    val meta: TextStyle,
    val navItem: TextStyle,
    val button: TextStyle,
    val badge: TextStyle
)

// TV OS Deck (2026-12-07): one family, lighter weights, smaller titles. Sizes in sp = dp on the TV.
internal fun buildCinemaTypography(palette: CinemaColorPalette) = CinemaTypographyTokens(
    heroTitle = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.6).sp,
        color = palette.textPrimary
    ),
    screenTitle = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
        color = palette.textPrimary
    ),
    sectionTitle = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = palette.textPrimary
    ),
    cardTitle = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        color = palette.textPrimary
    ),
    body = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        // E5 (OE-07): body text at 88 % white.
        color = palette.textPrimary.copy(alpha = 0.88f)
    ),
    meta = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = palette.textMuted
    ),
    navItem = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        color = palette.textMuted
    ),
    button = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = palette.textPrimary,
        // Buttons scale on focus: without this, hinting snaps every glyph to the pixel grid on its own and single
        // letters (the „a“ in „Details“) jump by a pixel while the scale animates.
        textMotion = TextMotion.Animated
    ),
    badge = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = (0.3).sp,
        color = palette.textPrimary
    )
)

val LocalCinemaPalette = staticCompositionLocalOf { VelvetGalleryPalette }
val LocalCinemaSpacing = staticCompositionLocalOf { CinemaSpacingTokens() }
val LocalCinemaShapes = staticCompositionLocalOf { CinemaShapeTokens() }
val LocalCinemaFocus = staticCompositionLocalOf { CinemaFocusTokens() }
val LocalCinemaTypography = staticCompositionLocalOf { buildCinemaTypography(VelvetGalleryPalette) }

/**
 * Zentraler Einstiegspunkt für alle Velvet-Gallery-2.0-Design-Tokens.
 */
object CinemaTheme {
    val colors: CinemaColorPalette
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current
    val spacing: CinemaSpacingTokens
        @Composable @ReadOnlyComposable get() = LocalCinemaSpacing.current
    val shapes: CinemaShapeTokens
        @Composable @ReadOnlyComposable get() = LocalCinemaShapes.current
    val focus: CinemaFocusTokens
        @Composable @ReadOnlyComposable get() = LocalCinemaFocus.current
    val typography: CinemaTypographyTokens
        @Composable @ReadOnlyComposable get() = LocalCinemaTypography.current
}

/**
 * Reaktiver Theme-Accessor über `LocalCinemaPalette` (rückwärtskompatibel für alle Module).
 */
object CinemaColors {
    val Obsidian: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.obsidian
    val SurfaceDark: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.surfaceDark
    val SurfaceElevated: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.surfaceElevated
    val GlassPill: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.glassPill
    val Crimson: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.crimson
    val CrimsonBright: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.crimsonBright
    val Amber: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.amber
    val BorderSubtle: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.borderSubtle
    val FocusRing: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.focusRing
    val TextPrimary: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.textPrimary
    val TextSecondary: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.textSecondary
    val TextMuted: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.textMuted
    val TextSubtle: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.textSubtle
    val AvailableGreen: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.availableGreen
    val CompletedMint: Color = Color(0xFF34D399)
    val ProcessingAmber: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.processingAmber
    val MissingCrimson: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.missingCrimson
    /** Text/icon on a filled accent surface: white in coloured presets, dark in Default. */
    val OnAccent: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.onAccent

    // Rückwärtskompatible Aliase innerhalb des Designsystems
    val ChampagneGold: Color
        @Composable @ReadOnlyComposable get() = LocalCinemaPalette.current.amber
    val GoldContrast: Color = Color(0xFFFFFFFF)
}

private fun materialTypographyFor(palette: CinemaColorPalette) = Typography(
    displaySmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textPrimary
    ),
    headlineMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
        color = palette.textMuted
    ),
    labelMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textPrimary
    )
)

@Composable
fun PlexCinemaTheme(
    preset: AppThemePreset = AppThemePreset.VELVET_GALLERY,
    content: @Composable () -> Unit
) {
    val palette = cinemaPaletteFor(preset)
    val cinemaTypography = buildCinemaTypography(palette)
    val colorScheme = darkColorScheme(
        primary = palette.crimson,
        onPrimary = palette.onAccent,
        secondary = palette.amber,
        onSecondary = Color(0xFF1A1002),
        background = palette.obsidian,
        onBackground = palette.textPrimary,
        surface = palette.surfaceDark,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceElevated,
        onSurfaceVariant = palette.textMuted
    )
    CompositionLocalProvider(
        LocalCinemaPalette provides palette,
        LocalCinemaTypography provides cinemaTypography,
        LocalCinemaSpacing provides CinemaSpacingTokens(),
        LocalCinemaShapes provides CinemaShapeTokens(),
        LocalCinemaFocus provides CinemaFocusTokens(),
        androidx.compose.material3.LocalTextStyle provides TextStyle(
            fontFamily = ManropeFontFamily,
            color = palette.textPrimary
        )
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = materialTypographyFor(palette),
            content = content
        )
    }
}
