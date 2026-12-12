package com.plexcinema.domain.artwork

/**
 * Stage image weights of one transition, driven by a single progress value p in [0, 1].
 * Layer i fades from its start weight to 0 while [to] fades in; the weights always sum to 1
 * (or 1 - p when [to] is null, i.e. the stage fades out to the room).
 */
data class StageBlend<T>(val from: List<Pair<T, Float>>, val to: T?) {

    fun weights(p: Float): List<Pair<T, Float>> {
        val q = p.coerceIn(0f, 1f)
        val out = from.map { (scene, w) -> scene to w * (1 - q) }
        return if (to == null) out else out + (to to q)
    }

    /**
     * Interruption: the visible mix at [p] becomes the new start, [next] fades in from there.
     * At most [MAX_LAYERS] layers are drawn; the weakest start layers are dropped and the rest renormalised.
     */
    fun interrupt(p: Float, next: T?): StageBlend<T> {
        val visible = weights(p).filter { it.second > MIN_WEIGHT }
        val kept = visible.sortedByDescending { it.second }.take(MAX_LAYERS - 1)
        val keptSum = kept.sumOf { it.second.toDouble() }
        val scale = if (keptSum <= 0.0) 0.0 else visible.sumOf { it.second.toDouble() } / keptSum
        val start = visible.filter { it in kept }.map { it.first to (it.second * scale).toFloat() }
        return StageBlend(start, next)
    }

    companion object {
        const val MAX_LAYERS = 3
        private const val MIN_WEIGHT = .004f

        fun <T> start(current: T?, next: T?): StageBlend<T> =
            StageBlend(listOfNotNull(current?.let { it to 1f }), next)
    }
}

/**
 * Room transition: the room is never re-drawn per frame. Instead three cached keyframes are crossfaded:
 * from, the OKLCH midpoint (so no grey middle) and to. Crossfading two keyframes is exactly the
 * per-channel blend of their colors, which [visible] uses for interruptions.
 */
data class RoomTransition(val keyframes: List<ArtworkPalette>) {

    init {
        require(keyframes.isNotEmpty())
    }

    val target: ArtworkPalette get() = keyframes.last()

    /** Index of the bottom keyframe and the alpha of the next one at progress [p]. */
    fun segment(p: Float): Pair<Int, Float> {
        if (keyframes.size == 1) return 0 to 0f
        val n = keyframes.size - 1
        val x = p.coerceIn(0f, 1f) * n
        val i = minOf(x.toInt(), n - 1)
        return i to (x - i)
    }

    /** The colors actually on screen at [p]. */
    fun visible(p: Float): ArtworkPalette {
        val (i, t) = segment(p)
        return if (keyframes.size == 1) keyframes[0] else keyframes[i].blendSrgb(keyframes[i + 1], t)
    }

    companion object {
        fun rest(palette: ArtworkPalette) = RoomTransition(listOf(palette))

        fun between(from: ArtworkPalette, to: ArtworkPalette): RoomTransition =
            if (from.sameRoomAs(to)) rest(to) else RoomTransition(listOf(from, from.mixOklch(to, .5f), to))
    }
}

/**
 * Which room to show. Never black: route pages always have their route palette, artwork pages keep the
 * last valid room until a new scene (image and palette) is ready.
 */
object EnvironmentFallback {
    fun room(
        route: ArtworkPalette?,
        scene: ArtworkPalette?,
        lastKnownForArtwork: ArtworkPalette?,
        current: ArtworkPalette?,
    ): ArtworkPalette = route ?: scene ?: lastKnownForArtwork ?: current ?: ArtworkPalette.NEUTRAL
}
