package com.plexcinema.debug.chromatic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Room colours copied from the Chromatic Velvet tokens.json; measurement input only. */
internal enum class SpikePalette(val base: Color, val accent: Color, val velvet: Color) {
    DISCOVER(Color(0xFF052131), Color(0xFF3F1C31), Color(0xFF0A151D)),
    MEDIATHEKEN(Color(0xFF121D28), Color(0xFF012D31), Color(0xFF0D1217)),
    SINTEL(Color(0xFF421911), Color(0xFF532801), Color(0xFF28140F)),
    EINSTELLUNGEN(Color(0xFF281423), Color(0xFF202127), Color(0xFF170E15));

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DISCOVER
    }
}

/** CSS `linear-gradient(115deg)` end points: start, then end. */
internal fun roomGradientPoints(w: Float, h: Float): Pair<Offset, Offset> {
    val rad = 115.0 * PI / 180.0
    val dx = sin(rad).toFloat()
    val dy = -cos(rad).toFloat()
    val half = (abs(w * dx) + abs(h * dy)) / 2f
    val c = Offset(w / 2f, h / 2f)
    return Offset(c.x - dx * half, c.y - dy * half) to Offset(c.x + dx * half, c.y + dy * half)
}

internal fun roomBrush(p: SpikePalette, size: Size): Brush {
    val (start, end) = roomGradientPoints(size.width, size.height)
    return Brush.linearGradient(0f to p.base, 0.30f to p.base, 1f to p.accent, start = start, end = end)
}

/** Design spec: 100 % until 46 % of the height, 72 % at 66 %, 26 % at 85 %, 0 % at 100 %. */
internal val MASK_STOPS = arrayOf(0f to 1f, 0.46f to 1f, 0.66f to 0.72f, 0.85f to 0.26f, 1f to 0f)

/** Horizontal text scrim for S = 88 % (BRIGHT_ARTWORK, worst case). */
internal val SCRIM_STOPS = arrayOf(0f to 0.88f, 0.36f to 0.827f, 0.44f to 0.651f, 0.54f to 0.334f, 0.72f to 0f)

internal fun maskBrush(height: Float): Brush = Brush.verticalGradient(
    *MASK_STOPS.map { it.first to Color.Black.copy(alpha = it.second) }.toTypedArray(),
    startY = 0f,
    endY = height,
)

internal fun textScrimBrush(p: SpikePalette, width: Float): Brush = Brush.horizontalGradient(
    *SCRIM_STOPS.map { it.first to p.base.copy(alpha = it.second) }.toTypedArray(),
    startX = 0f,
    endX = width,
)

/** Deterministic artwork substitute. "white" is the worst case for seams, "detail" for scaling. */
internal fun createArtwork(kind: String, w: Int, h: Int, seed: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    if (kind == "white") {
        c.drawColor(android.graphics.Color.WHITE)
        return bmp
    }
    val rnd = Random(seed)
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    val hue = (seed * 97f) % 360f
    fun hsv(alpha: Int, h0: Float, s: Float, v: Float) =
        android.graphics.Color.HSVToColor(alpha, floatArrayOf(h0 % 360f, s, v))
    p.shader = LinearGradient(
        0f, 0f, w.toFloat(), h.toFloat(),
        hsv(255, hue, 0.35f, 0.95f), hsv(255, hue + 50f, 0.75f, 0.45f), Shader.TileMode.CLAMP,
    )
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    p.shader = null
    repeat(260) {
        val color = hsv(170, hue + rnd.nextFloat() * 90f, rnd.nextFloat(), 0.2f + 0.8f * rnd.nextFloat())
        val x = rnd.nextFloat() * w
        val y = rnd.nextFloat() * h
        val r = 6f + rnd.nextFloat() * 90f
        p.color = color
        if (it % 3 == 0) p.shader = RadialGradient(x, y, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        if (it % 2 == 0) c.drawCircle(x, y, r, p) else c.drawRect(x, y, x + r * 1.6f, y + r * 0.6f, p)
        p.shader = null
    }
    return bmp
}

/** Plan B: image group (image + text scrim) flattened and masked once into a bitmap. */
internal fun createPremaskedStage(art: Bitmap, p: SpikePalette, w: Int, h: Int): Bitmap {
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawBitmap(art, Rect(0, 0, w, h), Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
    val paint = Paint(Paint.DITHER_FLAG)
    paint.shader = LinearGradient(
        0f, 0f, w.toFloat(), 0f,
        SCRIM_STOPS.map { p.base.copy(alpha = it.second).toArgb() }.toIntArray(),
        SCRIM_STOPS.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP,
    )
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    paint.shader = LinearGradient(
        0f, 0f, 0f, h.toFloat(),
        MASK_STOPS.map { Color.Black.copy(alpha = it.second).toArgb() }.toIntArray(),
        MASK_STOPS.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP,
    )
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    return out
}

/**
 * Float-precision room with both layers (gradient and velvet veil) flattened before quantisation.
 * [dither] adds triangular noise of +/- 1 LSB, otherwise values are rounded (banding reference).
 */
internal fun createRoomBitmap(
    p: SpikePalette,
    w: Int,
    h: Int,
    veil: Boolean,
    seamPx: Float,
    dither: Boolean,
): Bitmap {
    val (s, e) = roomGradientPoints(w.toFloat(), h.toFloat())
    val dx = e.x - s.x
    val dy = e.y - s.y
    val len2 = dx * dx + dy * dy
    val a = floatArrayOf(p.base.red * 255f, p.base.green * 255f, p.base.blue * 255f)
    val b = floatArrayOf(p.accent.red * 255f, p.accent.green * 255f, p.accent.blue * 255f)
    val v = floatArrayOf(p.velvet.red * 255f, p.velvet.green * 255f, p.velvet.blue * 255f)
    val rnd = Random(42)
    val row = IntArray(w)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    for (y in 0 until h) {
        val veilA = if (veil) 0.62f * ((y + 0.5f - seamPx) / (h - seamPx)).coerceIn(0f, 1f) else 0f
        for (x in 0 until w) {
            val t = ((x + 0.5f - s.x) * dx + (y + 0.5f - s.y) * dy) / len2
            val k = ((t - 0.30f) / 0.70f).coerceIn(0f, 1f)
            var argb = 0xFF
            for (ch in 0..2) {
                val room = a[ch] + (b[ch] - a[ch]) * k
                val value = room + (v[ch] - room) * veilA
                val noise = if (dither) rnd.nextFloat() - rnd.nextFloat() else 0f
                argb = (argb shl 8) or (value + noise + 0.5f).toInt().coerceIn(0, 255)
            }
            row[x] = argb
        }
        bmp.setPixels(row, 0, w, 0, y, w, 1)
    }
    return bmp
}
