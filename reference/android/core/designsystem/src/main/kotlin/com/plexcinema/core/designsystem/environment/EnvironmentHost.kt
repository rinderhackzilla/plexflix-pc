package com.plexcinema.core.designsystem.environment

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.plexcinema.core.designsystem.environment.StagePainting.drawMaskedStage
import com.plexcinema.domain.artwork.ArtworkPalette
import com.plexcinema.domain.artwork.EnvironmentOwnership
import com.plexcinema.domain.artwork.RoomTransition
import com.plexcinema.domain.artwork.StageBlend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Fixed route environments (design system, section 1). They never react to content. */
object RouteEnvironments {
    val Discover = ArtworkPalette(0xFF052131.toInt(), 0xFF3F1C31.toInt(), 0xFF0A151D.toInt())
    val Libraries = ArtworkPalette(0xFF121D28.toInt(), 0xFF012D31.toInt(), 0xFF0D1217.toInt())
    val Search = ArtworkPalette(0xFF161835.toInt(), 0xFF322132.toInt(), 0xFF0F101E.toInt())
    val Settings = ArtworkPalette(0xFF281423.toInt(), 0xFF202127.toInt(), 0xFF170E15.toInt())
}

object ChromaticEnvironmentDefaults {
    /** Room and image change together in 500 ms (design: 450 to 550 ms). */
    const val TRANSITION_MS = 500
    val StageHeight = 430.dp
    val VelvetSeam = 300.dp
}

/** Null outside the app shell (previews, tests): pages then keep their own artwork. */
val LocalEnvironmentHost = staticCompositionLocalOf<EnvironmentHost?> { null }

/** Owner id of the page being composed: its navigation back stack entry id (M5 AP2). */
val LocalEnvironmentOwner = staticCompositionLocalOf<String?> { null }

/** What one page shows on its stage: the scene and the scrim color (room base of that page). */
class StageEntry(val scene: StageScene, val scrim: Color) {
    fun sameAs(other: StageEntry?): Boolean = other != null && scene.sameArtwork(other.scene) && scrim == other.scrim
}

/**
 * The single source of the Chromatic Environment. Pages report what they show ([present]); the shell
 * draws the room ([ChromaticEnvironmentSurface]), the page draws its stage ([ChromaticHeroBackdrop]).
 *
 * - One [progress] value drives room colors and stage image weights, so both start in the same frame.
 * - A transition starts only when image, palette and the pre-masked bitmaps are ready; until then the
 *   old room and image stay fully visible.
 * - A new request during a transition starts from the visible mix (no queue, at most 3 stage layers).
 * - Each page (owner) keeps its rest scene, so returning to it shows the stored environment at once.
 */
@Stable
class EnvironmentHost internal constructor(private val scope: CoroutineScope) {
    internal val progress = Animatable(1f)

    internal var room by mutableStateOf(RoomTransition.rest(ArtworkPalette.NEUTRAL))
        private set
    internal var activeOwner by mutableStateOf<String?>(null)
        private set

    /** Non-null only while a stage transition of [activeOwner] runs. */
    internal var blend by mutableStateOf<StageBlend<StageEntry>?>(null)
        private set
    private val premasks = mutableStateMapOf<StageEntry, ImageBitmap>()
    private val rest = mutableStateMapOf<String, StageEntry>()
    private var prepJob: Job? = null
    private var animJob: Job? = null

    private val owners = EnvironmentOwnership()

    /** The room the environment is heading to (or shows at rest). */
    val roomTarget: ArtworkPalette get() = room.target

    /** Last room palette [owner] reported (its fallback on an image load error). */
    fun storedPalette(owner: String): ArtworkPalette? = owners.paletteOf(owner)

    /**
     * Makes [owner] (a back stack entry) the visible page. Its stored room returns at once, its stored
     * stage is drawn without waiting for the image; an unknown page keeps the current room until its
     * own result arrives. A pending result of the previous page can no longer reach the room.
     */
    fun activate(owner: String) {
        if (owner == activeOwner) return
        prepJob?.cancel()
        prepJob = null
        animJob?.cancel()
        val visible = room.visible(progress.value)
        settleStage(releaseBitmaps = false)
        val target = owners.activate(owner) ?: visible
        activeOwner = owner
        release(premasks.keys.filter { it !== rest[owner] })
        val next = RoomTransition.between(visible, target)
        if (next.keyframes.size == 1) {
            room = next
            return
        }
        animJob = scope.launch {
            progress.snapTo(0f)
            room = next
            progress.animateTo(1f, tween(ChromaticEnvironmentDefaults.TRANSITION_MS, easing = FastOutSlowInEasing))
            room = RoomTransition.rest(target)
        }
    }

    /**
     * Keeps the pages of [backStack] (entry ids, bottom to top): palettes for all of them, full scenes
     * only for the visible page and the one below. Pages that left the stack are forgotten.
     */
    fun retainOnly(backStack: List<String>) {
        owners.retainOnly(backStack).filter { it != activeOwner }.forEach { rest.remove(it) }
        if (blend == null) release(premasks.keys.filter { it !== rest[activeOwner] })
    }

    /** Reports what [owner] shows now. Room and stage change together; [stage] null fades the stage out. */
    fun present(owner: String, roomPalette: ArtworkPalette, stage: StageEntry?, stageSize: IntSize) {
        if (owners.active == null) activate(owner)
        if (!owners.report(owner, roomPalette)) {
            keepForReturn(owner, stage)
            return
        }
        prepJob?.cancel()
        prepJob = scope.launch {
            // Bake the pre-masked bitmaps of every layer the transition will draw, then start in one frame.
            repeat(2) {
                val missing = plannedLayers(owner, stage).filter { it !in premasks }
                if (missing.isEmpty()) return@repeat
                val baked = withContext(ArtworkEnvironmentResolver.worker) {
                    missing.associateWith { StagePainting.premask(it.scene, it.scrim, stageSize).asImageBitmap() }
                }
                premasks.putAll(baked)
            }
            withContext(NonCancellable) { commit(owner, roomPalette, stage) }
        }
    }

    private fun stageChanges(owner: String, stage: StageEntry?): Boolean {
        val shown = if (owner == activeOwner && blend != null) blend!!.to else rest[owner]
        return if (stage == null) shown != null else !stage.sameAs(shown)
    }

    /** Layers the next transition of [owner] will draw (only those need a pre-masked bitmap). */
    private fun plannedLayers(owner: String, stage: StageEntry?): List<StageEntry> {
        val running = blend.takeIf { owner == activeOwner }
        if (!stageChanges(owner, stage) && running == null) return emptyList()
        val start = if (running != null) running.from.map { it.first } + listOfNotNull(running.to) else listOfNotNull(rest[owner])
        return (start + listOfNotNull(stage)).distinct()
    }

    /** A page that is not visible keeps its scene for its return; the visible room stays untouched. */
    private fun keepForReturn(owner: String, stage: StageEntry?) {
        if (owner == activeOwner || owners.paletteOf(owner) == null) return
        if (stage == null) rest.remove(owner) else rest[owner] = stage
    }

    private suspend fun commit(owner: String, roomPalette: ArtworkPalette, stage: StageEntry?) {
        // Late result: the page was left while its bitmaps were baked.
        if (owner != activeOwner) return keepForReturn(owner, stage)
        if (!stageChanges(owner, stage) && roomPalette.sameRoomAs(room.target)) return
        animJob?.cancel()
        val p = progress.value
        val stageChanged = stageChanges(owner, stage)
        val running = blend
        val nextBlend = when {
            running != null -> running.interrupt(p, if (stageChanged) stage else running.to)
            stageChanged -> StageBlend.start(rest[owner], stage)
            else -> null
        }
        val nextRoom = RoomTransition.between(room.visible(p), roomPalette)
        if (nextBlend == null && nextRoom.keyframes.size == 1) {
            room = nextRoom
            return
        }
        // Progress, layers and room change before the next frame, so the transition starts from the visible state.
        progress.snapTo(0f)
        blend = nextBlend
        room = nextRoom
        val drawn = nextBlend?.weights(0f)?.map { it.first }.orEmpty().toSet()
        release(premasks.keys.filter { it !in drawn && it !== rest[owner] })
        animJob = scope.launch {
            progress.animateTo(1f, tween(ChromaticEnvironmentDefaults.TRANSITION_MS, easing = FastOutSlowInEasing))
            settleStage()
            room = RoomTransition.rest(room.target)
        }
    }

    /** Ends a stage transition in its target state and releases the transition bitmaps. */
    private fun settleStage(releaseBitmaps: Boolean = true) {
        val running = blend ?: return
        val owner = activeOwner ?: return
        val target = running.to
        if (target == null) rest.remove(owner) else rest[owner] = target
        blend = null
        // The target's bitmap is kept: it is the start layer of the next transition (one bake per change).
        if (releaseBitmaps) release(premasks.keys.filter { it !== target })
    }

    /**
     * Drops transition bitmaps and frees their pixels two frames later, once no recorded frame can still
     * draw them. Waiting for the GC instead let native and texture memory grow with every slide change.
     */
    private fun release(entries: List<StageEntry>) {
        if (entries.isEmpty()) return
        val bitmaps = entries.mapNotNull { premasks.remove(it) }
        scope.launch(NonCancellable) {
            repeat(2) { withFrameNanos { } }
            bitmaps.forEach { it.asAndroidBitmap().recycle() }
        }
    }

    /** Memory pressure: keep palettes and what is on screen, drop the rest scenes of hidden pages. */
    internal fun trimMemory() {
        rest.keys.filter { it != activeOwner }.forEach { rest.remove(it) }
        if (blend == null) release(premasks.keys.toList())
    }

    /** Stage of [owner]: pre-masked layers added with [BlendMode.Plus] during a transition, else image plus DstIn mask. */
    internal fun DrawScope.drawStage(owner: String) {
        val running = blend
        if (owner == activeOwner && running != null) {
            val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
            for ((entry, w) in running.weights(progress.value)) {
                val image = premasks[entry] ?: continue
                if (w > 0f) drawImage(image, dstSize = dst, alpha = w, blendMode = BlendMode.Plus)
            }
        } else {
            rest[owner]?.let { drawMaskedStage(it.scene, it.scrim) }
        }
    }
}

/** Creates the host for the app shell; releases hidden scenes on memory pressure. */
@Composable
fun rememberEnvironmentHost(): EnvironmentHost {
    val scope = rememberCoroutineScope()
    val host = remember { EnvironmentHost(scope) }
    val context = LocalContext.current
    DisposableEffect(host, context) {
        val callbacks = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) host.trimMemory()
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = host.trimMemory()
        }
        context.registerComponentCallbacks(callbacks)
        onDispose { context.unregisterComponentCallbacks(callbacks) }
    }
    return host
}
