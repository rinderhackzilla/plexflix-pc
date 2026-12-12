package com.plexcinema.debug.chromatic

import android.os.SystemClock
import android.util.Log
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.ezoushen.blur.BlurConfig
import io.github.ezoushen.blur.DebugBlurMetrics
import io.github.ezoushen.blur.view.BlurView
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

private const val TAG = "M0Spike"

private fun Double.f() = String.format(Locale.US, "%.2f", this)

/**
 * Readiness prototype of the product decision "on-demand blur": the Velvet fallback is visible in the
 * first frame, one capture is taken, the blur is shown only if it is ready within [SpikeConfig.deadlineMs],
 * otherwise the fallback stays and the BlurView is released at once.
 *
 * The panel lives in its own ComposeView so the library can exclude it from the capture
 * (`addExcludedView`); with exclude=false the panel is captured too (contamination check).
 */
@Composable
internal fun OnDemandBlurScene(cfg: SpikeConfig) {
    val seam = 300f * LocalDensity.current.density
    val art = remember { createArtwork("detail", 1920, 1080, 3).asImageBitmap() }
    var cycle by remember { mutableIntStateOf(-1) }
    var open by remember { mutableStateOf(false) }
    var shift by remember { mutableFloatStateOf(0f) }
    FrameLoop(cfg.rotate) { t -> shift = kotlin.math.sin(t) * 20f }

    LaunchedEffect(Unit) {
        delay(2500)
        DebugBlurMetrics.reset()
        repeat(cfg.cycles) {
            cycle = it
            open = true
            delay(cfg.holdMs.toLong())
            if (it == cfg.cycles - 1) Log.i(TAG, "M0_OPEN_STATE " + DebugBlurMetrics.snapshotJson("open", "{}"))
            if (cfg.anim != "stayopen") {
                open = false
                delay(350)
            }
        }
        delay(600)
        Log.i(TAG, "M0_FINAL " + DebugBlurMetrics.snapshotJson(if (open) "open" else "closed", "{}"))
        Log.i(TAG, "M0_DONE")
    }

    Box(Modifier.fillMaxSize()) {
        Room(cfg.palette, seam, cfg.room)
        Column(Modifier.graphicsLayer { translationX = shift }) {
            Canvas(Modifier.fillMaxWidth().height(300.dp)) {
                drawImage(art, dstSize = IntSize(size.width.roundToInt(), (size.width * 1080 / 1920).roundToInt()))
            }
            repeat(2) { CardRow(it) }
        }
        if (open) key(cycle) { OnDemandPanel(cfg, cycle) }
    }
}

@Composable
private fun OnDemandPanel(cfg: SpikeConfig, cycle: Int) {
    val t0 = remember { SystemClock.elapsedRealtimeNanos() }
    fun ms() = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
    // PENDING -> BLUR (ready in time) or TINTED (late or never); never back.
    var state by remember { mutableStateOf("PENDING") }
    val tint by animateFloatAsState(if (state == "BLUR") cfg.tint else 0.95f, tween(160), label = "tint")
    val shape = RoundedCornerShape(26.dp)
    val p = cfg.palette
    val panel = remember { mutableStateOf<ComposeView?>(null) }

    LaunchedEffect(Unit) {
        delay(cfg.deadlineMs.toLong())
        if (state == "PENDING") {
            state = "TINTED"
            Log.i(TAG, "M0_DECISION {\"cycle\":$cycle,\"mode\":\"TINTED\",\"reason\":\"deadline\",\"ms\":${ms().f()}}")
        }
        delay((cfg.holdMs - cfg.deadlineMs - 300L).coerceAtLeast(50L))
        Log.i(TAG, "M0_HELD {\"cycle\":$cycle,\"mode\":\"$state\",\"ignoredLate\":0}")
    }

    Box(Modifier.padding(20.dp).fillMaxHeight().width(256.dp).clip(shape)) {
        // The blur exists only while a decision is pending or after it was won.
        if (state != "TINTED" && panel.value != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    BlurView.kawase(context).apply {
                        setBlurConfig(BlurConfig(radius = cfg.radius, tintColor = null, downsampleFactor = 4f))
                        setIsLive(false)
                        if (cfg.exclude) addExcludedView(panel.value!!)
                        if (cfg.fault == "glerror") setBlurEnabled(false)
                        setOnFirstFrameListener {
                            val at = ms()
                            // Deadline is checked against the clock, not a timer that a busy main thread delays.
                            val inTime = at <= cfg.deadlineMs && state == "PENDING"
                            if (inTime) state = "BLUR"
                            Log.i(
                                TAG,
                                "M0_FIRSTFRAME {\"cycle\":$cycle,\"ms\":${at.f()},\"used\":$inTime}"
                            )
                            if (inTime) {
                                Log.i(TAG, "M0_DECISION {\"cycle\":$cycle,\"mode\":\"BLUR\",\"reason\":\"first-frame\",\"ms\":${at.f()}}")
                            }
                        }
                        requestSingleUpdate()
                    }
                },
            )
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                ComposeView(context).also { view ->
                    view.setContent {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    if (cfg.contamination) {
                                        // Pure green while pending, transparent once the blur is shown: any
                                        // green inside the blur means the panel itself was captured.
                                        Brush.verticalGradient(listOf(Color.Green, Color.Green).map { it.copy(alpha = tintState(view)) })
                                    } else {
                                        Brush.verticalGradient(
                                            0f to p.velvet.copy(alpha = maxOf(0.92f, tintState(view))),
                                            0.22f to p.base.copy(alpha = tintState(view)),
                                            1f to p.velvet.copy(alpha = (tintState(view) + 0.12f).coerceAtMost(0.96f)),
                                        )
                                    }
                                )
                                .border(0.75.dp, Color.White.copy(alpha = 0.18f), shape)
                        ) {
                            Text("M0 Sidebar", color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(20.dp))
                        }
                    }
                    panel.value = view
                }
            },
            update = { it.tag = tint },
        )
    }
}

/** The tint is handed to the nested composition through the view tag (debug shortcut). */
@Composable
private fun tintState(view: View): Float {
    var value by remember { mutableFloatStateOf(0.95f) }
    LaunchedEffect(view) {
        while (true) {
            value = (view.tag as? Float) ?: 0.95f
            androidx.compose.runtime.withFrameNanos { }
        }
    }
    return value
}

/**
 * Plan B over a crossfade. "over": B drawn with alpha t over A (coverage too high in the fade zone);
 * "plus": both weighted and added in an offscreen layer (exact coverage). Also logs the bake time.
 */
@Composable
internal fun PremaskCrossfadeScene(cfg: SpikeConfig) {
    val density = LocalDensity.current.density
    val stageH = (cfg.stageDp * density).roundToInt()
    val images = remember {
        List(2) { i ->
            val art = createArtwork(cfg.art, 1920, 1080, 3 + i)
            val t = SystemClock.elapsedRealtimeNanos()
            val out = createPremaskedStage(art, cfg.palette, 1920, stageH)
            Log.i(TAG, "M0_BAKE {\"h\":$stageH,\"ms\":${((SystemClock.elapsedRealtimeNanos() - t) / 1e6).f()}}")
            art.recycle()
            out.asImageBitmap()
        }
    }
    var mix by remember { mutableFloatStateOf(cfg.mix) }
    FrameLoop(cfg.anim == "xfade") { t -> mix = ((1 - cos(t * 2 * PI / 3.0)) / 2).toFloat() }
    Box(Modifier.fillMaxSize()) {
        Room(cfg.palette, 300f * density, cfg.room)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(cfg.stageDp.dp)
                .graphicsLayer { if (cfg.mode == "plus") compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
            when (cfg.mode) {
                "plus" -> {
                    drawImage(images[0], dstSize = dst, alpha = 1f - mix)
                    drawImage(images[1], dstSize = dst, alpha = mix, blendMode = BlendMode.Plus)
                }
                "single" -> drawImage(images[0], dstSize = dst)
                else -> {
                    drawImage(images[0], dstSize = dst)
                    drawImage(images[1], dstSize = dst, alpha = mix)
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        delay(1500)
        Log.i(TAG, "M0_DONE")
    }
}
