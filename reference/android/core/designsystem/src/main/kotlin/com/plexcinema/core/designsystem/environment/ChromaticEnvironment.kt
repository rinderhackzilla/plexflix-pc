package com.plexcinema.core.designsystem.environment

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.plexcinema.domain.artwork.ArtworkPalette
import com.plexcinema.domain.artwork.EnvironmentFallback
import com.plexcinema.domain.model.MediaItem

/**
 * The room: the only renderer of the environment colors, mounted once behind the NavHost.
 * Two fixed offscreen layers (slots) hold the keyframes; keyframe k lives in slot k % 2. A slot is only
 * re-rendered when its keyframe changes (once per half transition), never per frame, and no layer is
 * ever created or destroyed during a transition, which keeps the graphics memory flat.
 */
@Composable
fun ChromaticEnvironmentSurface(
    modifier: Modifier = Modifier,
    seam: Dp = ChromaticEnvironmentDefaults.VelvetSeam,
) {
    val host = LocalEnvironmentHost.current ?: return
    val room = host.room
    val bottom by remember(room) { derivedStateOf { room.segment(host.progress.value).first } }
    Box(modifier.fillMaxSize()) {
        for (slot in 0..1) {
            val k = if (bottom % 2 == slot) bottom else bottom + 1
            val palette = room.keyframes.getOrNull(k)
            val isBottom = k == bottom
            RoomLayer(
                palette = palette ?: room.keyframes[bottom],
                seam = seam,
                modifier = Modifier.zIndex(if (isBottom) 0f else 1f),
            ) {
                when {
                    palette == null -> 0f
                    isBottom -> 1f
                    else -> room.segment(host.progress.value).second
                }
            }
        }
    }
}

@Composable
private fun RoomLayer(palette: ArtworkPalette, seam: Dp, modifier: Modifier, alpha: () -> Float) {
    Spacer(
        modifier
            .fillMaxSize()
            .graphicsLayer {
                this.alpha = alpha()
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val (start, end) = StagePainting.roomGradientPoints(size.width, size.height)
                val base = Color(palette.base)
                val roomBrush = Brush.linearGradient(0f to base, .3f to base, 1f to Color(palette.accent), start = start, end = end)
                val seamPx = seam.toPx().coerceAtMost(size.height)
                val velvet = Color(palette.velvet)
                val velvetBrush = Brush.verticalGradient(
                    0f to velvet.copy(alpha = 0f),
                    1f to velvet.copy(alpha = .62f),
                    startY = seamPx,
                    endY = size.height,
                )
                onDrawBehind {
                    drawRect(roomBrush)
                    drawRect(velvetBrush, topLeft = Offset(0f, seamPx), size = Size(size.width, size.height - seamPx))
                }
            }
    )
}

/**
 * The stage of a page: the active artwork, masked into the room, scrolling with the hero.
 *
 * Resolves image and palette of [item] and reports them to the host. Home passes no [routeEnvironment]
 * (the room follows the artwork); Discover passes its fixed route palette (only the image changes, the
 * scrim strength still follows the artwork). [offsetY] is read in the draw phase only.
 */
@Composable
fun ChromaticHeroBackdrop(
    item: MediaItem?,
    modifier: Modifier = Modifier,
    routeEnvironment: ArtworkPalette? = null,
    preload: List<MediaItem> = emptyList(),
    stageHeight: Dp = ChromaticEnvironmentDefaults.StageHeight,
    offsetY: () -> Float = { 0f },
    posterOnStage: Boolean = true,
    owner: String = LocalEnvironmentOwner.current ?: "page",
) {
    val host = LocalEnvironmentHost.current ?: return
    val context = LocalContext.current
    val resolver = remember(context) { ArtworkEnvironmentResolver.get(context) }
    val density = LocalDensity.current
    val stageSize = with(density) {
        IntSize(LocalConfiguration.current.screenWidthDp.dp.roundToPx(), stageHeight.roundToPx())
    }
    val url = item?.stageUrl()

    LaunchedEffect(owner, url, routeEnvironment) {
        if (item == null) {
            host.present(owner, routeEnvironment ?: host.roomTarget, null, stageSize)
            return@LaunchedEffect
        }
        if (url == null) {
            // No artwork at all: neutral room, no stage (design 10.9, level 4).
            host.present(owner, routeEnvironment ?: ArtworkPalette.NEUTRAL, null, stageSize)
            return@LaunchedEffect
        }
        val scene = resolver.resolve(item)
        if (scene == null) {
            // Load error: last known palette of this artwork or of this page, else the current room.
            val lastKnown = resolver.lastKnown(item) ?: host.storedPalette(owner)
            host.present(owner, EnvironmentFallback.room(routeEnvironment, null, lastKnown, host.roomTarget), null, stageSize)
            return@LaunchedEffect
        }
        val room = routeEnvironment ?: scene.palette
        // A poster gives the room its colors but is never stretched onto the stage when [posterOnStage] is off.
        val onStage = posterOnStage || !item.backdropUrl.isNullOrBlank()
        host.present(owner, room, if (onStage) StageEntry(scene, Color(room.base)) else null, stageSize)
        // Neighbours only after the visible scene: warms image and palette caches for the next change.
        preload.forEach { resolver.resolve(it) }
    }

    val stageHeightPx = stageSize.height
    Spacer(
        modifier
            .fillMaxWidth()
            .height(stageHeight)
            .graphicsLayer {
                val y = offsetY()
                translationY = y
                alpha = if (y <= -stageHeightPx) 0f else 1f // scrolled out: no layer cost
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache { onDrawBehind { with(host) { drawStage(owner) } } }
    )
}

/**
 * Live picture on the stage (the library hero's muted trailer): drawn over [ChromaticHeroBackdrop] with the same
 * room scrim from the left and the same fade into the room at the bottom, so video and still share one edge.
 * Scrolls with the stage via [offsetY] (draw phase only). Draws nothing outside the app shell.
 */
@Composable
fun ChromaticStageLayer(
    modifier: Modifier = Modifier,
    stageHeight: Dp = ChromaticEnvironmentDefaults.StageHeight,
    offsetY: () -> Float = { 0f },
    content: @Composable () -> Unit,
) {
    val host = LocalEnvironmentHost.current ?: return
    Box(
        modifier
            .fillMaxWidth()
            .height(stageHeight)
            .graphicsLayer {
                translationY = offsetY()
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                val room = host.roomTarget
                drawRect(StagePainting.scrimBrush(Color(room.base), ArtworkPalette.stageScrimStrength(room.contrastClass), size.width))
                drawRect(StagePainting.maskBrush(size.height), blendMode = BlendMode.DstIn)
            }
    ) { content() }
}
