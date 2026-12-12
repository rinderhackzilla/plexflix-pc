package com.plexcinema

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.width
import com.plexcinema.core.designsystem.components.PlexflixWordmarkLogo
import kotlinx.coroutines.delay

/**
 * 45-Grad-angewinkelter Lichtverlauf von links nach rechts über das Plexflix-Logo (ohne Ladebalken).
 */
@Composable
internal fun PlexflixSplashOverlay(
    isLoading: Boolean,
    onMinAnimationFinished: () -> Unit
) {
    val logoAlpha = remember { Animatable(0f) }
    val shineProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        logoAlpha.animateTo(1f, animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing))
        shineProgress.animateTo(1f, animationSpec = tween(durationMillis = 1050, easing = LinearEasing))
        onMinAnimationFinished()
        while (isLoading) {
            delay(260)
            if (!isLoading) break
            shineProgress.snapTo(0f)
            shineProgress.animateTo(1f, animationSpec = tween(durationMillis = 1050, easing = LinearEasing))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.plexcinema.core.designsystem.components.PlexflixLoadingBackground.brush),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .alpha(logoAlpha.value)
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    val w = size.width
                    val h = size.height
                    // Wandert sauber von links (-0.35w) nach rechts (+1.35w);
                    // Gradient-Normale (dx = dy) erzeugt eine exakt 45° geneigte Lichtkante.
                    val centerX = -w * 0.35f + shineProgress.value * (w * 1.70f)
                    val halfSpan = h * 0.42f
                    val start = Offset(centerX - halfSpan, h * 0.5f - halfSpan)
                    val end = Offset(centerX + halfSpan, h * 0.5f + halfSpan)
                    val shineBrush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.32f to Color.White.copy(alpha = 0.0f),
                            0.50f to Color.White.copy(alpha = 0.92f),
                            0.68f to Color.White.copy(alpha = 0.0f),
                            1.0f to Color.Transparent
                        ),
                        start = start,
                        end = end
                    )
                    drawRect(brush = shineBrush, blendMode = BlendMode.SrcAtop)
                }
        ) {
            PlexflixWordmarkLogo(
                modifier = Modifier.height(com.plexcinema.core.designsystem.components.PlexflixLoadingBackground.LogoHeight)
            )
        }
    }
}
