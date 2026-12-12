package com.plexcinema.domain.artwork

enum class ArtworkContrastClass {
    HIGH_DARK,
    BALANCED,
    BRIGHT_ARTWORK
}

enum class ArtworkFallbackMode {
    /** Palette extracted from a backdrop. */
    CHROMATIC_VELVET,

    /** Palette extracted from a poster because no backdrop exists. */
    POSTER_FALLBACK,

    /** The artwork carries too little color; a neutral velvet room is used. */
    NEUTRAL
}

/**
 * Room colors of one artwork or route: Environment Base, Environment Accent and the derived Velvet,
 * as opaque ARGB ints. [contrastClass] sets the text scrim strength on the stage.
 */
data class ArtworkPalette(
    val base: Int,
    val accent: Int,
    val velvet: Int,
    val contrastClass: ArtworkContrastClass = ArtworkContrastClass.BALANCED,
    val fallbackMode: ArtworkFallbackMode = ArtworkFallbackMode.CHROMATIC_VELVET,
) {
    /** Same room colors, ignoring contrast class and mode. */
    fun sameRoomAs(other: ArtworkPalette): Boolean =
        base == other.base && accent == other.accent && velvet == other.velvet

    /** OKLCH interpolation of the three room colors; class and mode switch at the halfway point. */
    fun mixOklch(to: ArtworkPalette, t: Float): ArtworkPalette = mixWith(to, t, Oklch::mix)

    /** Per-channel blend, i.e. what a crossfade of two cached room layers shows on screen. */
    fun blendSrgb(to: ArtworkPalette, t: Float): ArtworkPalette = mixWith(to, t, Oklch::blendSrgb)

    private fun mixWith(to: ArtworkPalette, t: Float, f: (Int, Int, Float) -> Int) = ArtworkPalette(
        base = f(base, to.base, t),
        accent = f(accent, to.accent, t),
        velvet = f(velvet, to.velvet, t),
        contrastClass = if (t < .5f) contrastClass else to.contrastClass,
        fallbackMode = if (t < .5f) fallbackMode else to.fallbackMode,
    )

    companion object {
        /** Neutral velvet room (hue 300, low chroma) from the reference; used before any artwork is known. */
        val NEUTRAL: ArtworkPalette = ArtworkPalette(
            base = Oklch.toArgb(.20, .010, 300.0),
            accent = Oklch.toArgb(.27, .014, 300.0),
            velvet = Oklch.toArgb(.160, .008, 300.0),
            fallbackMode = ArtworkFallbackMode.NEUTRAL,
        )

        /** Text scrim strength S on the stage per contrast class (design system, section 1). */
        fun stageScrimStrength(contrastClass: ArtworkContrastClass): Float = when (contrastClass) {
            ArtworkContrastClass.HIGH_DARK -> .62f
            ArtworkContrastClass.BALANCED -> .76f
            ArtworkContrastClass.BRIGHT_ARTWORK -> .88f
        }
    }
}
