package com.plexcinema.core.designsystem.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Geometry of the focus ring (TV OS Deck, 2026-12-07). */
object FocusRingDefaults {
    /** Air between the element and the ring. */
    val Gap: Dp = 3.dp

    /** Line width of the ring. */
    val Width: Dp = 2.dp
}

/**
 * Focus ring around buttons, covers and cards: a line [gap] outside the element's [shape], concentric with it (the
 * corner radii grow by the gap). It draws outside the element's bounds without changing its layout, so place it
 * before `clip(shape)` in the chain. The colour is the theme's `focusRing` (neutral white in Default).
 */
fun Modifier.focusRing(
    visible: Boolean,
    color: Color,
    shape: Shape,
    gap: Dp = FocusRingDefaults.Gap,
    width: Dp = FocusRingDefaults.Width,
): Modifier = drawWithContent {
    drawContent()
    if (!visible || color.alpha == 0f) return@drawWithContent
    val strokePx = width.toPx()
    val inset = gap.toPx() + strokePx / 2f
    val stroke = Stroke(width = strokePx)
    when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rounded -> {
            val r = outline.roundRect
            fun grow(c: CornerRadius) = CornerRadius(c.x + inset, c.y + inset)
            val ring = RoundRect(
                left = r.left - inset,
                top = r.top - inset,
                right = r.right + inset,
                bottom = r.bottom + inset,
                topLeftCornerRadius = grow(r.topLeftCornerRadius),
                topRightCornerRadius = grow(r.topRightCornerRadius),
                bottomRightCornerRadius = grow(r.bottomRightCornerRadius),
                bottomLeftCornerRadius = grow(r.bottomLeftCornerRadius),
            )
            drawPath(Path().apply { addRoundRect(ring) }, color, style = stroke)
        }
        is Outline.Rectangle -> drawRect(
            color = color,
            topLeft = Offset(-inset, -inset),
            size = Size(size.width + 2 * inset, size.height + 2 * inset),
            style = stroke,
        )
        is Outline.Generic -> drawPath(outline.path, color, style = stroke)
    }
}
