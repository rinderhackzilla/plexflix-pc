package com.plexcinema.playback

/** Subtitle timing in steps; positive shows the text later, negative earlier. */
object SubtitleDelay {
    const val STEP_MS = 250L
    const val MAX_MS = 10_000L

    fun step(currentMs: Long, direction: Int): Long =
        (currentMs + direction * STEP_MS).coerceIn(-MAX_MS, MAX_MS)
}
