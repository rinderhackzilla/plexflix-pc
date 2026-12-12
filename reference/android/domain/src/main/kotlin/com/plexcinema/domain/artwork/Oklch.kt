package com.plexcinema.domain.artwork

import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * OKLab/OKLCH conversions for Chromatic Velvet, with the matrices of the design reference
 * (`referenz-extraktion.py`). Colors are packed ARGB ints; alpha is ignored and set to opaque.
 */
object Oklch {
    data class Lch(val l: Double, val c: Double, val h: Double)

    /** Chroma below which a color counts as grey and borrows its partner's hue when mixing. */
    const val ACHROMATIC_C = 0.02

    fun srgbToLinear(c: Double): Double = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(c: Double): Double = if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1 / 2.4) - 0.055

    /** OKLab of one 8-bit sRGB pixel, written as (L, a, b) into [out] at [offset]. */
    fun oklab(r: Int, g: Int, b: Int, out: DoubleArray, offset: Int = 0) {
        val lr = srgbToLinear(r / 255.0)
        val lg = srgbToLinear(g / 255.0)
        val lb = srgbToLinear(b / 255.0)
        val l = cbrt(lr * .4122214708 + lg * .5363325363 + lb * .0514459929)
        val m = cbrt(lr * .2119034982 + lg * .6806995451 + lb * .1073969566)
        val s = cbrt(lr * .0883024619 + lg * .2817188376 + lb * .6299787005)
        out[offset] = l * .2104542553 + m * .793617785 + s * -.0040720468
        out[offset + 1] = l * 1.9779984951 + m * -2.428592205 + s * .4505937099
        out[offset + 2] = l * .0259040371 + m * .7827717662 + s * -.808675766
    }

    fun toLch(argb: Int): Lch {
        val lab = DoubleArray(3)
        oklab((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF, lab)
        return Lch(lab[0], hypot(lab[1], lab[2]), floorMod(Math.toDegrees(atan2(lab[2], lab[1])), 360.0))
    }

    /**
     * OKLCH to opaque sRGB. Out-of-gamut colors lose chroma in steps of 0.004 until they fit,
     * exactly like the reference; a fully desaturated miss becomes the grey of the same L.
     */
    fun toArgb(l: Double, c: Double, h: Double): Int {
        var chroma = c
        while (true) {
            val rgb = labToLinear(l, chroma, h)
            if (rgb.all { it >= -.0005 && it <= 1.0005 }) {
                return pack(rgb.map { Math.rint(255 * linearToSrgb(it).coerceIn(0.0, 1.0)).toInt() })
            }
            if (chroma <= .004) {
                val grey = (l * 255).toInt().coerceIn(0, 255)
                return pack(listOf(grey, grey, grey))
            }
            chroma -= .004
        }
    }

    /**
     * Interpolates two colors in OKLCH along the shorter hue arc, so complementary pairs do not
     * pass through grey. A nearly grey side takes the hue of the other side.
     */
    fun mix(from: Int, to: Int, t: Float): Int {
        if (t <= 0f) return from or OPAQUE
        if (t >= 1f) return to or OPAQUE
        val a = toLch(from)
        val b = toLch(to)
        val ha = if (a.c < ACHROMATIC_C) b.h else a.h
        val hb = if (b.c < ACHROMATIC_C) a.h else b.h
        val dh = floorMod(hb - ha + 180.0, 360.0) - 180.0
        return toArgb(
            l = a.l + (b.l - a.l) * t,
            c = a.c + (b.c - a.c) * t,
            h = floorMod(ha + dh * t, 360.0),
        )
    }

    /** Straight per-channel blend of the encoded values, i.e. what alpha compositing of two layers shows. */
    fun blendSrgb(from: Int, to: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val x = (from shr shift) and 0xFF
            val y = (to shr shift) and 0xFF
            return Math.round(x + (y - x) * t)
        }
        return pack(listOf(ch(16), ch(8), ch(0)))
    }

    internal fun floorMod(x: Double, m: Double): Double = ((x % m) + m) % m

    private fun labToLinear(l: Double, c: Double, h: Double): List<Double> {
        val a = c * cos(Math.toRadians(h))
        val b = c * sin(Math.toRadians(h))
        val l3 = (l + .3963377774 * a + .2158037573 * b).pow(3)
        val m3 = (l - .1055613458 * a - .0638541728 * b).pow(3)
        val s3 = (l - .0894841775 * a - 1.291485548 * b).pow(3)
        return listOf(
            4.0767416621 * l3 - 3.3077115913 * m3 + .2309699292 * s3,
            -1.2684380046 * l3 + 2.6097574011 * m3 - .3413193965 * s3,
            -.0041960863 * l3 - .7034186147 * m3 + 1.707614701 * s3,
        )
    }

    private fun pack(rgb: List<Int>): Int = OPAQUE or (rgb[0] shl 16) or (rgb[1] shl 8) or rgb[2]

    private const val OPAQUE = 0xFF shl 24
}
