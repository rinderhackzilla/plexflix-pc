package com.plexcinema.debug.chromatic

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.ezoushen.blur.BlurConfig
import io.github.ezoushen.blur.BlurPerfMonitor
import io.github.ezoushen.blur.DebugBlurMetrics
import io.github.ezoushen.blur.algorithm.OpenGLBlur
import io.github.ezoushen.blur.view.BlurView
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TAG = "M0Spike"

/**
 * M0 feasibility harness for Chromatic Velvet. It renders synthetic content only: no Plex or Seerr
 * access, no player, no persistent state. Driven by scripts/m0-chromatic-firetv.py via adb extras.
 */
class ChromaticSpikeActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        render(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render(intent)
    }

    private fun render(intent: Intent) {
        val cfg = SpikeConfig(intent)
        Log.i(TAG, "M0_CONFIG $cfg")
        if (cfg.scene == "egl") measureEgl(cfg)
        setContent {
            key(cfg) {
                when (cfg.scene) {
                    "gradient" -> GradientScene(cfg)
                    "blur" -> BlurScene(cfg)
                    "ondemand" -> OnDemandBlurScene(cfg)
                    "premaskx" -> PremaskCrossfadeScene(cfg)
                    "egl" -> Box(Modifier.fillMaxSize().background(cfg.palette.base))
                    else -> StageScene(cfg)
                }
            }
        }
        if (cfg.pixelCopy) handler.postDelayed({ logWindowCrc() }, 2500)
    }

    /** Same buffer the compositor receives; compared with adb screencap to rule out colour changes. */
    @android.annotation.SuppressLint("NewApi") // debug-only spike, run on API 30
    private fun logWindowCrc() {
        val view = window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(window, bmp, { result ->
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            val bytes = ByteArray(px.size * 3)
            var i = 0
            for (v in px) {
                bytes[i++] = (v shr 16).toByte()
                bytes[i++] = (v shr 8).toByte()
                bytes[i++] = v.toByte()
            }
            val crc = CRC32().apply { update(bytes) }.value
            Log.i(TAG, "M0_PIXELCOPY {\"result\":$result,\"w\":${bmp.width},\"h\":${bmp.height},\"crc\":$crc}")
            bmp.recycle()
        }, handler)
    }

    /** Raw pipeline initialisation (EGL context, shaders, framebuffers), isolated from view timing. */
    private fun measureEgl(cfg: SpikeConfig) {
        val work = Runnable {
            repeat(cfg.cycles) { i ->
                val algo = OpenGLBlur(if (cfg.binaryCache) applicationContext else null)
                val t0 = SystemClock.elapsedRealtimeNanos()
                val ok = algo.prepare(applicationContext, 141, 287, 14f)
                val t1 = SystemClock.elapsedRealtimeNanos()
                algo.release()
                val t2 = SystemClock.elapsedRealtimeNanos()
                Log.i(
                    TAG,
                    "M0_EGL {\"i\":$i,\"ok\":$ok,\"cache\":${cfg.binaryCache}," +
                        "\"prepareMs\":${((t1 - t0) / 1e6).f()},\"releaseMs\":${((t2 - t1) / 1e6).f()}}"
                )
            }
            Log.i(TAG, "M0_DONE")
        }
        handler.postDelayed({ if (cfg.background) Thread(work, "m0-egl").start() else work.run() }, 1500)
    }
}

private fun Double.f() = String.format(Locale.US, "%.2f", this)

internal class SpikeConfig(i: Intent) {
    val scene: String = i.getStringExtra("scene") ?: "stage"
    val mode: String = i.getStringExtra("mode") ?: "dstin"
    val anim: String = i.getStringExtra("anim") ?: "idle"
    val art: String = i.getStringExtra("art") ?: "detail"
    val palette = SpikePalette.of(i.getStringExtra("palette"))
    val room: String = i.getStringExtra("room") ?: "live"
    val stageDp = i.getIntExtra("stageDp", 430)
    val offset = i.getIntExtra("offset", 0)
    val scale = i.getStringExtra("scale")?.toFloatOrNull() ?: 1f
    val veil = i.getBooleanExtra("veil", false)
    val radius = i.getStringExtra("radius")?.toFloatOrNull() ?: 14f
    val live = i.getBooleanExtra("live", false)
    val cycles = i.getIntExtra("cycles", 1)
    val holdMs = i.getIntExtra("holdMs", 1000)
    val fault: String = i.getStringExtra("fault") ?: "none"
    val deadlineMs = i.getIntExtra("deadlineMs", 50)
    val hiddenAlpha = i.getStringExtra("hiddenAlpha")?.toFloatOrNull() ?: 0.01f
    val rotate = i.getBooleanExtra("rotate", false)
    val gate = i.getBooleanExtra("gate", true)
    val prewarm = i.getBooleanExtra("prewarm", false)
    val premount = i.getBooleanExtra("premount", false)
    val binaryCache = i.getBooleanExtra("binaryCache", true)
    val background = i.getBooleanExtra("background", false)
    val pixelCopy = i.getBooleanExtra("pixelCopy", false)
    val exclude = i.getBooleanExtra("exclude", true)
    val contamination = i.getBooleanExtra("contamination", false)
    val tint = i.getStringExtra("tint")?.toFloatOrNull() ?: 0.62f
    val mix = i.getStringExtra("mix")?.toFloatOrNull() ?: 0.5f

    override fun toString() =
        "scene=$scene mode=$mode anim=$anim art=$art room=$room palette=${palette.name} radius=$radius live=$live fault=$fault"
}

/** Calls [onFrame] with the elapsed seconds on every vsync. */
@Composable
internal fun FrameLoop(active: Boolean, onFrame: suspend (Float) -> Unit) {
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) onFrame((withFrameNanos { it } - start) / 1e9f)
    }
}

// region Stage (M0.2)

/**
 * Modes: env (room only), plain (image group without mask), scrim (base-coloured vertical scrim),
 * dstin (offscreen layer with one DstIn mask), premask (flattened bitmap).
 */
@Composable
private fun StageScene(cfg: SpikeConfig) {
    val density = LocalDensity.current.density
    val stageH = (cfg.stageDp * density).roundToInt()
    val images = remember {
        val arts = List(if (cfg.anim == "xfade") 2 else 1) { createArtwork(cfg.art, 1920, 1080, 3 + it) }
        when (cfg.mode) {
            "premask" -> arts.map { art ->
                createPremaskedStage(art, cfg.palette, 1920, stageH).also { art.recycle() }.asImageBitmap()
            }
            else -> arts.map { it.asImageBitmap() }
        }
    }
    val scroll = remember { ScrollState(cfg.offset) }
    var scale by remember { mutableFloatStateOf(cfg.scale) }
    var mix by remember { mutableFloatStateOf(0f) }
    val showContent = cfg.art != "white" && cfg.mode != "env"

    FrameLoop(cfg.anim != "idle") { t ->
        val wave = ((1 - cos(t * 2 * PI / 3.0)) / 2).toFloat()
        when (cfg.anim) {
            "scroll" -> scroll.scrollTo((wave * 700).roundToInt())
            "scale" -> scale = 1f + 0.06f * wave
            "xfade" -> mix = wave
        }
    }

    Box(Modifier.fillMaxSize()) {
        Room(cfg.palette, 300f * density, cfg.room)
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(cfg.stageDp.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        if (cfg.mode == "dstin") compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithCache {
                        val mask = maskBrush(size.height)
                        val textScrim = textScrimBrush(cfg.palette, size.width)
                        // Today's technique: the image fades into one flat colour (rejected in T1).
                        val colourScrim = Brush.verticalGradient(
                            *MASK_STOPS.map { it.first to cfg.palette.base.copy(alpha = 1f - it.second) }
                                .toTypedArray()
                        )
                        onDrawBehind {
                            if (cfg.mode == "env") return@onDrawBehind
                            drawStageImage(images[0], 1f)
                            if (images.size > 1) drawStageImage(images[1], mix)
                            if (cfg.mode == "premask") return@onDrawBehind
                            drawRect(textScrim)
                            if (cfg.mode == "dstin") drawRect(mask, blendMode = BlendMode.DstIn)
                            if (cfg.mode == "scrim") drawRect(colourScrim)
                        }
                    }
            ) {
                if (showContent) {
                    Text(
                        "M0 Teststufe ${cfg.mode}",
                        color = Color(0xFFFAFAFA),
                        fontSize = 36.sp,
                        modifier = Modifier.padding(start = 44.dp, top = 200.dp),
                    )
                }
            }
            if (showContent) repeat(4) { CardRow(it) } else Spacer(Modifier.height(900.dp))
        }
    }
}

private fun DrawScope.drawStageImage(image: ImageBitmap, alpha: Float) {
    val srcH = (image.width * size.height / size.width).roundToInt().coerceAtMost(image.height)
    drawImage(
        image,
        srcSize = IntSize(image.width, srcH),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}

/**
 * Room kinds: live (two gradient shaders), layer (the same, cached in an offscreen layer), baked (one
 * dithered bitmap), bakedx (continuous crossfade of two baked rooms), flat (solid colour).
 */
@Composable
internal fun Room(p: SpikePalette, seamPx: Float, kind: String) {
    val baked = remember {
        if (kind.startsWith("baked")) createRoomBitmap(p, 1920, 1080, true, seamPx, true).asImageBitmap() else null
    }
    val next = remember {
        if (kind == "bakedx") {
            createRoomBitmap(SpikePalette.SINTEL, 1920, 1080, true, seamPx, true).asImageBitmap()
        } else {
            null
        }
    }
    var mix by remember { mutableFloatStateOf(0f) }
    FrameLoop(next != null) { t -> mix = ((1 - cos(t * 2 * PI / 3.0)) / 2).toFloat() }
    Spacer(
        Modifier.fillMaxSize().graphicsLayer {
            if (kind == "layer") compositingStrategy = CompositingStrategy.Offscreen
        }.drawWithCache {
            val room = roomBrush(p, size)
            val veil = Brush.verticalGradient(
                0f to p.velvet.copy(alpha = 0f),
                1f to p.velvet.copy(alpha = 0.62f),
                startY = seamPx,
                endY = size.height,
            )
            onDrawBehind {
                when {
                    baked != null -> {
                        drawImage(baked)
                        if (next != null) drawImage(next, alpha = mix)
                    }
                    kind == "flat" -> drawRect(p.base)
                    else -> {
                        drawRect(room)
                        drawRect(veil)
                    }
                }
            }
        }
    )
}

@Composable
internal fun CardRow(index: Int) {
    val cards = remember { List(6) { createArtwork("detail", 244, 366, 20 + index * 6 + it).asImageBitmap() } }
    Text(
        "Testreihe ${index + 1}",
        color = Color(0xFFFAFAFA),
        fontSize = 18.sp,
        modifier = Modifier.padding(start = 44.dp, bottom = 11.dp),
    )
    Row(Modifier.padding(start = 44.dp, bottom = 28.dp)) {
        cards.forEach { image ->
            Canvas(Modifier.padding(end = 14.dp).size(122.dp, 183.dp).clip(RoundedCornerShape(10.dp))) {
                drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            }
        }
    }
}

// endregion

// region Gradients (M0.3)

/** Modes: compose, native (dither on), nativeoff (dither off), bakeddither, bakedflat. */
@Composable
private fun GradientScene(cfg: SpikeConfig) {
    val seam = 300f * LocalDensity.current.density
    val baked = remember {
        if (cfg.mode.startsWith("baked")) {
            createRoomBitmap(cfg.palette, 1920, 1080, cfg.veil, seam, cfg.mode == "bakeddither").asImageBitmap()
        } else {
            null
        }
    }
    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val p = cfg.palette
            val room = roomBrush(p, size)
            val clearVelvet = p.velvet.copy(alpha = 0f)
            val softVelvet = p.velvet.copy(alpha = 0.62f)
            val veil = Brush.verticalGradient(0f to clearVelvet, 1f to softVelvet, startY = seam, endY = size.height)
            val (s, e) = roomGradientPoints(size.width, size.height)
            fun nativePaint(shader: Shader) = Paint().apply {
                isDither = cfg.mode == "native"
                this.shader = shader
            }
            val roomPaint = nativePaint(
                LinearGradient(
                    s.x, s.y, e.x, e.y,
                    intArrayOf(p.base.toArgb(), p.base.toArgb(), p.accent.toArgb()),
                    floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP,
                )
            )
            val veilPaint = nativePaint(
                LinearGradient(
                    0f, seam, 0f, size.height, clearVelvet.toArgb(), softVelvet.toArgb(), Shader.TileMode.CLAMP,
                )
            )
            onDrawBehind {
                when {
                    baked != null -> drawImage(baked)
                    cfg.mode == "compose" -> {
                        drawRect(room)
                        if (cfg.veil) drawRect(veil)
                    }
                    else -> drawIntoCanvas {
                        it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, roomPaint)
                        if (cfg.veil) it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, veilPaint)
                    }
                }
            }
        }
    )
}

// endregion

// region Sidebar blur (M0.4 / M0.5)

@Composable
private fun BlurScene(cfg: SpikeConfig) {
    val appContext = LocalContext.current.applicationContext
    val seam = 300f * LocalDensity.current.density
    val art = remember { createArtwork("detail", 1920, 1080, 3).asImageBitmap() }
    var cycle by remember { mutableIntStateOf(-1) }
    var open by remember { mutableStateOf(false) }
    var shift by remember { mutableFloatStateOf(0f) }
    FrameLoop(cfg.rotate) { t -> shift = sin(t) * 20f }

    LaunchedEffect(Unit) {
        delay(2500)
        if (cfg.prewarm) {
            Thread({
                OpenGLBlur(appContext).apply {
                    prepare(appContext, 1, 1, 1f)
                    release()
                }
            }, "m0-prewarm").start()
            delay(1000)
        }
        DebugBlurMetrics.reset()
        if (cfg.premount) return@LaunchedEffect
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
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            ) {
                drawStageImage(art, 1f)
                drawRect(maskBrush(size.height), blendMode = BlendMode.DstIn)
            }
            repeat(2) { CardRow(it) }
        }
        if (open) key(cycle) { BlurPanel(cfg, cycle) }
        if (cfg.premount) PremountedBlur(cfg)
    }
}

/**
 * Alternative to mounting on open: the BlurView stays attached at alpha 0 and is refreshed by
 * requestSingleUpdate(). Measures request -> pipeline finished -> next frame callback.
 */
@Composable
private fun PremountedBlur(cfg: SpikeConfig) {
    var view by remember { mutableStateOf<BlurView?>(null) }
    var alpha by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        delay(4000)
        Log.i(TAG, "M0_OPEN_STATE " + DebugBlurMetrics.snapshotJson("premounted", "{}"))
        repeat(cfg.cycles) { cycle ->
            val before = BlurPerfMonitor.frameCount
            val t0 = SystemClock.elapsedRealtimeNanos()
            view?.requestSingleUpdate()
            while (BlurPerfMonitor.frameCount == before && SystemClock.elapsedRealtimeNanos() - t0 < 2e9) {
                withFrameNanos { }
            }
            val rendered = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
            withFrameNanos { }
            val ready = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
            Log.i(
                TAG,
                "M0_FIRSTFRAME {\"cycle\":$cycle,\"ms\":${ready.f()},\"renderedMs\":${rendered.f()}," +
                    "\"pipelineMs\":${(BlurPerfMonitor.lastTotalUs / 1000.0).f()}}"
            )
            alpha = 1f
            delay(cfg.holdMs.toLong())
            alpha = 0f
            delay(350)
        }
        Log.i(TAG, "M0_FINAL " + DebugBlurMetrics.snapshotJson("premounted", "{}"))
        Log.i(TAG, "M0_DONE")
    }
    Box(Modifier.padding(20.dp).fillMaxHeight().width(256.dp).graphicsLayer { this.alpha = alpha }) {
        AndroidView(
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)),
            factory = { context ->
                BlurView.kawase(context).apply {
                    setBlurConfig(BlurConfig(radius = cfg.radius, tintColor = null, downsampleFactor = 4f))
                    setIsLive(false)
                    requestSingleUpdate()
                    view = this
                }
            },
        )
    }
}

@Composable
private fun BlurPanel(cfg: SpikeConfig, cycle: Int) {
    val t0 = remember { SystemClock.elapsedRealtimeNanos() }
    fun ms() = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
    val handler = remember { Handler(Looper.getMainLooper()) }
    var mode by remember { mutableStateOf(OverlayBlurDecision.Mode.PENDING) }
    var alpha by remember { mutableFloatStateOf(0f) }
    val decision = remember {
        OverlayBlurDecision { next, reason ->
            Log.i(
                TAG,
                "M0_DECISION {\"cycle\":$cycle,\"mode\":\"$next\",\"reason\":\"$reason\"," +
                    "\"ms\":${ms().f()},\"panelAlpha\":$alpha}"
            )
            mode = next
        }
    }
    val mountBlur = mode != OverlayBlurDecision.Mode.TINTED && cfg.fault != "unavailable"

    LaunchedEffect(Unit) {
        if (cfg.fault == "unavailable") decision.unavailable("capability")
        if (cfg.gate) {
            handler.postDelayed({ decision.deadlineExpired() }, cfg.deadlineMs.toLong())
            while (decision.mode == OverlayBlurDecision.Mode.PENDING) withFrameNanos { }
        }
        val start = withFrameNanos { it }
        val visibleAt = ms()
        while (alpha < 1f) alpha = ((withFrameNanos { it } - start) / 180e6f).coerceIn(0f, 1f)
        Log.i(
            TAG,
            "M0_VISIBLE {\"cycle\":$cycle,\"startMs\":${visibleAt.f()},\"doneMs\":${ms().f()},\"mode\":\"${decision.mode}\"}"
        )
        delay((cfg.holdMs - 450L).coerceAtLeast(100L))
        Log.i(
            TAG,
            "M0_HELD {\"cycle\":$cycle,\"mode\":\"${decision.mode}\",\"ignoredLate\":${decision.ignoredLateEvents}}"
        )
    }

    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier
            .padding(20.dp)
            .fillMaxHeight()
            .width(256.dp)
            // An alpha of exactly 0 may suppress the TextureView; hiddenAlpha makes that testable.
            .graphicsLayer { this.alpha = maxOf(alpha, cfg.hiddenAlpha) }
            .clip(shape)
    ) {
        if (mountBlur) {
            AndroidView(
                modifier = Modifier.fillMaxSize().clip(shape),
                factory = { context ->
                    val factoryStart = ms()
                    BlurView.kawase(context).apply {
                        setBlurConfig(BlurConfig(radius = cfg.radius, tintColor = null, downsampleFactor = 4f))
                        setIsLive(cfg.live)
                        // "glerror": the pipeline never yields a frame, as after a failed prepare().
                        if (cfg.fault == "glerror" || cfg.fault == "slow") setBlurEnabled(false)
                        if (cfg.fault == "slow") {
                            handler.postDelayed({
                                setBlurEnabled(true)
                                requestSingleUpdate()
                            }, 250)
                        }
                        setOnFirstFrameListener {
                            Log.i(
                                TAG,
                                "M0_FIRSTFRAME {\"cycle\":$cycle,\"ms\":${ms().f()},\"factoryMs\":${factoryStart.f()}," +
                                    "\"pipelineMs\":${(BlurPerfMonitor.lastTotalUs / 1000.0).f()}," +
                                    "\"strategy\":\"${BlurPerfMonitor.lastStrategy}\"," +
                                    "\"dim\":\"${BlurPerfMonitor.lastDimension}\",\"algo\":\"${getAlgorithmName()}\"}"
                            )
                            decision.firstBlurFrame()
                        }
                        if (!cfg.live) requestSingleUpdate()
                    }
                },
            )
        }
        val strength = if (mode == OverlayBlurDecision.Mode.TINTED) 0.95f else 0.62f
        val p = cfg.palette
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to p.velvet.copy(alpha = maxOf(0.92f, strength)),
                        0.22f to p.base.copy(alpha = strength),
                        1f to p.velvet.copy(alpha = (strength + 0.12f).coerceAtMost(0.96f)),
                    )
                )
                .border(0.75.dp, Color.White.copy(alpha = 0.18f), shape)
        )
        Text("M0 Sidebar", color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(20.dp))
    }
}

// endregion
