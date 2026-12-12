package com.plexcinema.core.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer

/**
 * Hides a glass panel's foreground (tint, items, focus pill) while its backdrop blur captures the screen. The live
 * capture draws the whole window, the panel included; without this the white focus pill came back blurred inside
 * the glass as a glow. Used by the sidebar and the context menu. Main thread only; the backdrop calls [onCaptureStart] and [onCaptureEnd] around each capture.
 */
class BackdropCaptureGuard(private val layer: GraphicsLayer) {
    private var savedAlpha = 1f
    private var hidden = false

    fun onCaptureStart() {
        if (hidden) return
        savedAlpha = layer.alpha
        layer.alpha = 0f
        hidden = true
    }

    fun onCaptureEnd() {
        if (!hidden) return
        layer.alpha = savedAlpha
        hidden = false
    }
}

/** A guard plus the modifier that draws the guarded foreground into its layer. */
@Composable
fun rememberBackdropCaptureGuard(): Pair<BackdropCaptureGuard, Modifier> {
    val layer = rememberGraphicsLayer()
    val guard = remember(layer) { BackdropCaptureGuard(layer) }
    val modifier = remember(layer) {
        Modifier.drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
    }
    return guard to modifier
}
