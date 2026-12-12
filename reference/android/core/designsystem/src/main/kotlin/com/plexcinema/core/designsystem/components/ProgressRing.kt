package com.plexcinema.core.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp

/**
 * Playback progress as a circle outline (Joe 2026-12-07): a faint full ring, filled clockwise from twelve
 * o'clock by [fraction]. Takes the place of the play icon in the resume button, in the button's content colour.
 */
@Composable
fun ProgressRing(fraction: Float, color: Color, modifier: Modifier = Modifier, size: Dp = 16.dp, stroke: Dp = 2.dp) {
    Canvas(modifier.then(Modifier.size(size))) {
        val w = stroke.toPx()
        val topLeft = Offset(w / 2f, w / 2f)
        val arcSize = Size(this.size.width - w, this.size.height - w)
        drawArc(color.copy(alpha = color.alpha * .32f), 0f, 360f, false, topLeft, arcSize, style = Stroke(w))
        drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f), false, topLeft, arcSize, style = Stroke(w, cap = StrokeCap.Round))
    }
}
