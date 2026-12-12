package com.plexcinema.domain.artwork

import kotlin.math.pow

/** Title logos stand on dark rooms: a logo that is dark nearly everywhere is drawn in white instead. */
object LogoContrast {
    /** Relative luminance below this is under about 2:1 against the room. */
    private const val DARK_LUMINANCE = 0.08
    /** A logo with more readable parts than this keeps its colours. */
    private const val DARK_SHARE = 0.9

    fun needsWhite(argb: IntArray): Boolean {
        var visible = 0
        var dark = 0
        for (pixel in argb) {
            if (pixel ushr 24 < 128) continue
            visible++
            if (luminance(pixel) < DARK_LUMINANCE) dark++
        }
        return visible > 0 && dark >= visible * DARK_SHARE
    }

    private fun luminance(pixel: Int): Double =
        0.2126 * linear(pixel shr 16 and 0xFF) + 0.7152 * linear(pixel shr 8 and 0xFF) + 0.0722 * linear(pixel and 0xFF)

    private fun linear(channel: Int): Double {
        val c = channel / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
}
