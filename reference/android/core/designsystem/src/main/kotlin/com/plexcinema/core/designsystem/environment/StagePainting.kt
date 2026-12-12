package com.plexcinema.core.designsystem.environment

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.plexcinema.domain.artwork.ArtworkPalette
import kotlin.math.roundToInt

/**
 * Stage geometry and gradients from the design system (section 1):
 * - mask: opacity 100 % down to 46 % of the height, 72 % at 66 %, 26 % at 85 %, 0 % at the bottom;
 * - text scrim: Environment Base, horizontal, strength S by contrast class;
 * - image: fills the width, aligned right, vertical focus at 40 %.
 */
internal object StagePainting {
    private val MASK_STOPS = floatArrayOf(0f, .46f, .66f, .85f, 1f)
    private val MASK_ALPHA = floatArrayOf(1f, 1f, .72f, .26f, 0f)
    private val SCRIM_STOPS = floatArrayOf(0f, .36f, .44f, .54f, .72f)
    private val SCRIM_FACTOR = floatArrayOf(1f, .94f, .74f, .38f, 0f)

    /** Source rectangle of [bitmap] shown on a stage of [stage] pixels. */
    fun sourceRect(bitmap: Bitmap, stage: IntSize): Rect {
        val s = maxOf(stage.width / bitmap.width.toFloat(), stage.height / bitmap.height.toFloat())
        val w = (stage.width / s).roundToInt().coerceIn(1, bitmap.width)
        val h = (stage.height / s).roundToInt().coerceIn(1, bitmap.height)
        val x = bitmap.width - w
        val y = ((bitmap.height - h) * .4f).roundToInt()
        return Rect(x, y, x + w, y + h)
    }

    fun maskBrush(height: Float): Brush = Brush.verticalGradient(
        *Array(MASK_STOPS.size) { MASK_STOPS[it] to Color.Black.copy(alpha = MASK_ALPHA[it]) },
        endY = height,
    )

    fun scrimBrush(scrim: Color, strength: Float, width: Float): Brush = Brush.horizontalGradient(
        *Array(SCRIM_STOPS.size) { SCRIM_STOPS[it] to scrim.copy(alpha = strength * SCRIM_FACTOR[it]) },
        endX = width,
    )

    /** Rest state: image, scrim, then the alpha mask with DstIn. Must run inside an offscreen layer. */
    fun DrawScope.drawMaskedStage(scene: StageScene, scrim: Color) {
        val stage = IntSize(size.width.roundToInt(), size.height.roundToInt())
        if (stage.width <= 0 || stage.height <= 0) return
        val src = sourceRect(scene.bitmap, stage)
        drawImage(
            scene.image,
            srcOffset = IntOffset(src.left, src.top),
            srcSize = IntSize(src.width(), src.height()),
            dstSize = stage,
        )
        drawRect(scrimBrush(scrim, ArtworkPalette.stageScrimStrength(scene.palette.contrastClass), size.width))
        drawRect(maskBrush(size.height), blendMode = BlendMode.DstIn)
    }

    /**
     * Same picture as [drawMaskedStage], baked into a bitmap at source resolution (background thread only).
     * Transitions add these with [BlendMode.Plus] so the coverage in the fade zone stays exact.
     */
    fun premask(scene: StageScene, scrim: Color, stage: IntSize): Bitmap {
        val src = sourceRect(scene.bitmap, stage)
        val out = Bitmap.createBitmap(src.width(), src.height(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        canvas.drawBitmap(scene.bitmap, src, Rect(0, 0, out.width, out.height), null)
        val strength = ArtworkPalette.stageScrimStrength(scene.palette.contrastClass)
        val argb = scrim.toArgbInt()
        canvas.drawRect(0f, 0f, w, h, Paint().apply {
            isDither = true
            shader = LinearGradient(
                0f, 0f, w, 0f,
                IntArray(SCRIM_STOPS.size) { withAlpha(argb, strength * SCRIM_FACTOR[it]) },
                SCRIM_STOPS,
                Shader.TileMode.CLAMP,
            )
        })
        canvas.drawRect(0f, 0f, w, h, Paint().apply {
            isDither = true
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            shader = LinearGradient(
                0f, 0f, 0f, h,
                IntArray(MASK_STOPS.size) { withAlpha(0xFF000000.toInt(), MASK_ALPHA[it]) },
                MASK_STOPS,
                Shader.TileMode.CLAMP,
            )
        })
        return out
    }

    private fun Color.toArgbInt(): Int =
        ((alpha * 255).roundToInt() shl 24) or ((red * 255).roundToInt() shl 16) or ((green * 255).roundToInt() shl 8) or (blue * 255).roundToInt()

    private fun withAlpha(argb: Int, a: Float): Int = ((a * 255).roundToInt().coerceIn(0, 255) shl 24) or (argb and 0xFFFFFF)

    /** Room gradient endpoints for a CSS `linear-gradient(115deg, ...)` over [w] x [h]. */
    fun roomGradientPoints(w: Float, h: Float): Pair<Offset, Offset> {
        val rad = Math.toRadians(115.0)
        val dx = kotlin.math.sin(rad).toFloat()
        val dy = -kotlin.math.cos(rad).toFloat()
        val half = (kotlin.math.abs(w * dx) + kotlin.math.abs(h * dy)) / 2f
        val c = Offset(w / 2f, h / 2f)
        return Offset(c.x - dx * half, c.y - dy * half) to Offset(c.x + dx * half, c.y + dy * half)
    }
}
