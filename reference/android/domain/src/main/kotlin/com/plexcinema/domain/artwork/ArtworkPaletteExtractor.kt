package com.plexcinema.domain.artwork

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sqrt

/** Row access to an 8-bit RGB image, so callers need not copy the whole image into one array. */
interface ArgbRows {
    val width: Int
    val height: Int

    /** Writes the ARGB pixels of row [y] into [dst] (length >= [width]). */
    fun readRow(y: Int, dst: IntArray)
}

/**
 * The downsampled analysis pixels of one artwork: color zone 96 x 54, contrast zone 64 x 36 (RGB bytes),
 * plus a 64-bit fingerprint over the color zone. Computing it reads the image once.
 */
class ArtworkSample internal constructor(
    internal val colorZone: IntArray,
    internal val contrastZone: IntArray,
    val fingerprint: Long,
)

/**
 * Port of the design reference `referenz-extraktion.py` (pure Kotlin, no Android).
 * Resampling reproduces Pillow's BOX filter in 8 bit, so results match the reference for the same pixels.
 */
object ArtworkPaletteExtractor {
    const val COLOR_W = 96
    const val COLOR_H = 54
    private const val CONTRAST_W = 64
    private const val CONTRAST_H = 36

    fun sample(image: ArgbRows): ArtworkSample {
        val w = image.width
        val h = image.height
        require(w > 0 && h > 0) { "empty image" }
        val color = PilBox.resize(image, (w * .35).toInt(), 0, w, (h * .85).toInt(), COLOR_W, COLOR_H)
        val contrast = PilBox.resize(image, 0, (h * .35).toInt(), (w * .40).toInt(), (h * .85).toInt(), CONTRAST_W, CONTRAST_H)
        return ArtworkSample(color, contrast, fingerprint(color))
    }

    fun extract(image: ArgbRows, mode: ArtworkFallbackMode = ArtworkFallbackMode.CHROMATIC_VELVET): ArtworkPalette =
        extract(sample(image), mode)

    /** [mode] is CHROMATIC_VELVET or POSTER_FALLBACK; colorless artworks always become NEUTRAL. */
    fun extract(sample: ArtworkSample, mode: ArtworkFallbackMode = ArtworkFallbackMode.CHROMATIC_VELVET): ArtworkPalette {
        val n = COLOR_W * COLOR_H
        val lab = DoubleArray(3)
        val lArr = DoubleArray(n)
        val cArr = DoubleArray(n)
        val hArr = DoubleArray(n)
        for (i in 0 until n) {
            val p = sample.colorZone[i]
            Oklch.oklab((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF, lab)
            lArr[i] = lab[0]
            cArr[i] = hypot(lab[1], lab[2])
            hArr[i] = Oklch.floorMod(Math.toDegrees(kotlin.math.atan2(lab[2], lab[1])), 360.0)
        }
        val meanL = lArr.average()
        val textL = percentile(
            DoubleArray(CONTRAST_W * CONTRAST_H) { i ->
                val p = sample.contrastZone[i]
                Oklch.oklab((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF, lab)
                lab[0]
            },
            95.0,
        )
        val cls = when {
            meanL > .55 || textL > .56 -> ArtworkContrastClass.BRIGHT_ARTWORK
            meanL < .24 && textL < .35 -> ArtworkContrastClass.HIGH_DARK
            else -> ArtworkContrastClass.BALANCED
        }
        val ok = BooleanArray(n) { cArr[it] > .025 && lArr[it] > .08 && lArr[it] < .96 }
        if (ok.count { it }.toDouble() / n < .06) {
            return ArtworkPalette.NEUTRAL.copy(contrastClass = cls)
        }
        val w1 = DoubleArray(n) { if (ok[it]) sqrt(cArr[it]) else 0.0 }
        val w2 = DoubleArray(n) { if (ok[it]) cArr[it].pow(1.5) * sqrt(lArr[it]) else 0.0 }
        val basePeak = peak(w1, hArr, cArr, null)
        var hb = basePeak.hue
        val cb = basePeak.chroma
        val accentPeak = peak(w2, hArr, cArr, hb)
        var ha = accentPeak.hue
        var ca = accentPeak.chroma
        if (accentPeak.share < .10) {
            ha = hb
            ca = cb
        }
        hb = unmud(hb)
        ha = unmud(ha)
        if (abs(Oklch.floorMod(ha - hb + 180, 360.0) - 180) > 85) ha = hb
        val lb = when (cls) {
            ArtworkContrastClass.HIGH_DARK -> .225
            ArtworkContrastClass.BALANCED -> .262
            ArtworkContrastClass.BRIGHT_ARTWORK -> .275
        }
        return ArtworkPalette(
            base = Oklch.toArgb(lb, (cb * .62).coerceIn(.030, .066), hb),
            accent = Oklch.toArgb(lb + .055, (ca * .75).coerceIn(.045, .092), ha),
            velvet = Oklch.toArgb(lb - .058, (cb * .36).coerceIn(.016, .034), hb),
            contrastClass = cls,
            fallbackMode = mode,
        )
    }

    private class Peak(val hue: Double, val chroma: Double, val share: Double)

    private fun peak(wt: DoubleArray, hue: DoubleArray, chroma: DoubleArray, ex: Double?): Peak {
        val hist = DoubleArray(36)
        for (i in wt.indices) hist[Math.floorMod(floor(hue[i] / 10).toInt(), 36)] += wt[i]
        val smooth = DoubleArray(36)
        val kernel = listOf(-2 to .4, -1 to .8, 0 to 1.0, 1 to .8, 2 to .4)
        for (i in 0 until 36) {
            var s = 0.0
            for ((k, g) in kernel) s += hist[Math.floorMod(i - k, 36)] * g
            smooth[i] = s
        }
        if (ex != null) {
            for (i in 0 until 36) {
                val d = abs(Oklch.floorMod(i * 10 + 5 - ex + 180, 360.0) - 180)
                if (d < 25 || d > 70) smooth[i] = 0.0 // second hue only from the neighbourhood, never opposite
            }
        }
        var best = 0
        for (i in 1 until 36) if (smooth[i] > smooth[best]) best = i
        if (smooth[best] <= 0) return Peak(ex ?: 0.0, 0.0, 0.0)
        val center = best * 10 + 5.0
        var sumT = 0.0
        var sumDT = 0.0
        var sumCT = 0.0
        var sumW = 0.0
        for (i in wt.indices) {
            sumW += wt[i]
            val d = Oklch.floorMod(hue[i] - center + 180, 360.0) - 180
            if (abs(d) < 25) {
                val t = wt[i]
                sumT += t
                sumDT += d * t
                sumCT += chroma[i] * t
            }
        }
        return Peak(
            hue = Oklch.floorMod(center + sumDT / maxOf(sumT, 1e-6), 360.0),
            chroma = sumCT / maxOf(sumT, 1e-6),
            share = sumT / sumW,
        )
    }

    /** 75..125 degrees turn olive when dark: move towards amber brown (58) or moss (142). */
    private fun unmud(h: Double): Double = when {
        h >= 75 && h < 90 -> 58 + (h - 75) * .4
        h >= 90 && h <= 125 -> 142 - (125 - h) * .35
        else -> h
    }

    /** numpy's default ("linear") percentile. */
    private fun percentile(values: DoubleArray, q: Double): Double {
        val a = values.sortedArray()
        val pos = (a.size - 1) * q / 100.0
        val lo = floor(pos).toInt()
        val hi = ceil(pos).toInt()
        val t = pos - lo
        return if (t >= .5) a[hi] - (a[hi] - a[lo]) * (1 - t) else a[lo] + (a[hi] - a[lo]) * t
    }

    /** FNV-1a 64 over the RGB bytes of the color zone. */
    private fun fingerprint(rgb: IntArray): Long {
        var hash = -0x340d631b7bdddcdbL
        for (p in rgb) {
            for (shift in intArrayOf(16, 8, 0)) {
                hash = hash xor ((p shr shift) and 0xFF).toLong()
                hash *= 0x100000001b3L
            }
        }
        return hash
    }
}

/** Pillow `Image.resize(size, Image.BOX)` on an RGB crop, 8 bit, horizontal pass first. */
internal object PilBox {
    private const val PRECISION_BITS = 32 - 8 - 2

    private class Coeffs(val bounds: IntArray, val k: Array<IntArray>)

    private fun coeffs(inSize: Int, outSize: Int): Coeffs {
        val scale = inSize.toDouble() / outSize
        val filterScale = maxOf(scale, 1.0)
        val support = .5 * filterScale
        val bounds = IntArray(outSize * 2)
        val k = Array(outSize) { xx ->
            val center = (xx + .5) * scale
            val ss = 1.0 / filterScale
            val xmin = maxOf((center - support + .5).toInt(), 0)
            val xmax = minOf((center + support + .5).toInt(), inSize) - xmin
            val w = DoubleArray(xmax) { x ->
                val v = (x + xmin - center + .5) * ss
                if (v > -.5 && v <= .5) 1.0 else 0.0
            }
            val sum = w.sum()
            bounds[xx * 2] = xmin
            bounds[xx * 2 + 1] = xmax
            IntArray(xmax) { x ->
                val pre = if (sum != 0.0) w[x] / sum else w[x]
                if (pre < 0) (-.5 + pre * (1 shl PRECISION_BITS)).toInt() else (.5 + pre * (1 shl PRECISION_BITS)).toInt()
            }
        }
        return Coeffs(bounds, k)
    }

    private fun clip8(v: Int): Int = (v shr PRECISION_BITS).coerceIn(0, 255)

    /** Crop [x0, x1) x [y0, y1), resize to outW x outH; returns packed 0xRRGGBB values. */
    fun resize(img: ArgbRows, x0: Int, y0: Int, x1: Int, y1: Int, outW: Int, outH: Int): IntArray {
        val cw = x1 - x0
        val ch = y1 - y0
        val row = IntArray(img.width)
        // Horizontal pass (or plain copy when the width already matches).
        val hc = if (cw != outW) coeffs(cw, outW) else null
        val mid = IntArray(ch * outW)
        for (y in 0 until ch) {
            img.readRow(y0 + y, row)
            for (xx in 0 until outW) {
                if (hc == null) {
                    mid[y * outW + xx] = row[x0 + xx] and 0xFFFFFF
                    continue
                }
                val xmin = hc.bounds[xx * 2]
                val kk = hc.k[xx]
                var r = 1 shl (PRECISION_BITS - 1)
                var g = r
                var b = r
                for (x in kk.indices) {
                    val p = row[x0 + xmin + x]
                    r += ((p shr 16) and 0xFF) * kk[x]
                    g += ((p shr 8) and 0xFF) * kk[x]
                    b += (p and 0xFF) * kk[x]
                }
                mid[y * outW + xx] = (clip8(r) shl 16) or (clip8(g) shl 8) or clip8(b)
            }
        }
        if (ch == outH) return mid
        val vc = coeffs(ch, outH)
        val out = IntArray(outW * outH)
        for (yy in 0 until outH) {
            val ymin = vc.bounds[yy * 2]
            val kk = vc.k[yy]
            for (xx in 0 until outW) {
                var r = 1 shl (PRECISION_BITS - 1)
                var g = r
                var b = r
                for (y in kk.indices) {
                    val p = mid[(ymin + y) * outW + xx]
                    r += ((p shr 16) and 0xFF) * kk[y]
                    g += ((p shr 8) and 0xFF) * kk[y]
                    b += (p and 0xFF) * kk[y]
                }
                out[yy * outW + xx] = (clip8(r) shl 16) or (clip8(g) shl 8) or clip8(b)
            }
        }
        return out
    }
}
