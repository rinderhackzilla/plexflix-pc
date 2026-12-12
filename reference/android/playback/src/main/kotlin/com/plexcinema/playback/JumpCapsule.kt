package com.plexcinema.playback

import com.plexcinema.core.common.AppText
import kotlin.math.abs
import kotlin.math.sign

/**
 * PLAY-007.2: Ein einzelner relativer Sprung, wie ihn der [SeekController] tatsächlich ausgeführt hat.
 *
 * [fromMs] ist der Anker des Controllers (laufendes Sprungziel oder aktuelle Position), [toMs] das neue,
 * bereits auf 0 … Dauer begrenzte Ziel. Beschleunigung und Begrenzung stecken damit in `toMs − fromMs`.
 */
data class SeekStep(
    val fromMs: Long,
    val toMs: Long,
    val requestedDeltaMs: Long,
    val durationMs: Long
) {
    val direction: Int get() = requestedDeltaMs.sign
    val appliedDeltaMs: Long get() = toMs - fromMs
    val isAccelerated: Boolean get() = abs(appliedDeltaMs) > abs(requestedDeltaMs)
}

/** Fordert beim Controller einen relativen Sprung an und liefert den tatsächlich ausgeführten Schritt. */
fun SeekController.requestStep(deltaMs: Long, currentPlayerPositionMs: Long, durationMs: Long): SeekStep {
    val fromMs = currentPendingTargetMs ?: currentPlayerPositionMs.coerceAtLeast(0L)
    val toMs = requestSeek(deltaMs, currentPlayerPositionMs, durationMs)
    return SeekStep(fromMs = fromMs, toMs = toMs, requestedDeltaMs = deltaMs, durationMs = durationMs)
}

enum class JumpBoundary { START, END }

/** Inhalt der Sprungkapsel (Designsystem 13.5 / 13.8). */
data class JumpCapsuleState(
    val direction: Int,
    val totalDeltaMs: Long,
    val targetMs: Long,
    val durationMs: Long,
    val isAccelerated: Boolean,
    val boundary: JumpBoundary?,
    val lastStepAtMs: Long
) {
    /** Fortschritt für die Mini-Leiste; `null` bei unbekannter Dauer. */
    val progress: Float?
        get() = if (durationMs > 0L) (targetMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else null
}

/**
 * Summiert aufeinanderfolgende Sprünge zu einer Kapsel.
 *
 * - Gleiche Richtung innerhalb von [timeoutMs] nach dem letzten Druck: Summe wächst (E-P-2).
 * - Richtungswechsel: neue Serie mit nur diesem Schritt.
 * - [timeoutMs] nach dem letzten Druck verschwindet die Kapsel; der nächste Druck beginnt neu.
 */
class JumpCapsuleAggregator(private val timeoutMs: Long = DEFAULT_TIMEOUT_MS) {

    var state: JumpCapsuleState? = null
        private set

    fun onStep(step: SeekStep, nowMs: Long): JumpCapsuleState {
        val previous = state?.takeIf { !isExpired(it, nowMs) && it.direction == step.direction }
        val boundary = when {
            step.direction < 0 && step.toMs <= 0L -> JumpBoundary.START
            step.direction > 0 && step.durationMs > 0L && step.toMs >= step.durationMs -> JumpBoundary.END
            else -> null
        }
        val next = JumpCapsuleState(
            direction = step.direction,
            totalDeltaMs = (previous?.totalDeltaMs ?: 0L) + step.appliedDeltaMs,
            targetMs = step.toMs,
            durationMs = step.durationMs,
            isAccelerated = step.isAccelerated,
            boundary = boundary,
            lastStepAtMs = nowMs
        )
        state = next
        return next
    }

    /** Liefert die noch sichtbare Kapsel oder `null`, wenn sie abgelaufen ist (und verwirft sie dann). */
    fun current(nowMs: Long): JumpCapsuleState? {
        val s = state ?: return null
        if (isExpired(s, nowMs)) {
            state = null
            return null
        }
        return s
    }

    fun reset() {
        state = null
    }

    private fun isExpired(s: JumpCapsuleState, nowMs: Long): Boolean = nowMs - s.lastStepAtMs >= timeoutMs

    companion object {
        const val DEFAULT_TIMEOUT_MS = 1_200L
    }
}

/** Zeitformate des Players (Designsystem 13.5): `7:42`, `1:02:03`, Sprungweite `+30 s` / `−2:00`. */
object PlayerTimeFormat {
    private const val MINUS = '−'

    fun clock(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun jumpAmount(deltaMs: Long, direction: Int): String {
        val sign = if (direction < 0) MINUS else '+'
        val absMs = abs(deltaMs)
        return if (absMs < 60_000L) "$sign${absMs / 1000L} s" else "$sign${clock(absMs)}"
    }

    fun remaining(ms: Long): String = "$MINUS${clock(ms)}"

    /** Endzeit im 24-h-Format (E-P-8), Zeitzone über [offsetMs] des Geräts. */
    fun endTime(nowEpochMs: Long, remainingMs: Long, offsetMs: Long): String {
        val endLocal = nowEpochMs + remainingMs.coerceAtLeast(0L) + offsetMs
        val minutesOfDay = Math.floorMod(endLocal / 60_000L, 24L * 60L)
        return "%02d:%02d".format(minutesOfDay / 60L, minutesOfDay % 60L)
    }
}

/** PLAY-007.4: Metazeile unter der Identität (Designsystem 13.5). */
object PlayerMetaLine {
    /** Serie: hervorgehobener Code `S1 · E3` und Rest ` – Episodentitel`. */
    data class Episode(val code: String, val title: String?)

    /** PLAY-001: only for a real Plex episode ([isEpisode]); a movie with stray index numbers gets no code. */
    fun episode(isEpisode: Boolean, seasonNumber: Int?, episodeNumber: Int?, episodeTitle: String?): Episode? {
        if (!isEpisode || seasonNumber == null || episodeNumber == null || seasonNumber < 0 || episodeNumber <= 0) return null
        return Episode(
            code = "S$seasonNumber · E$episodeNumber",
            title = episodeTitle?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    /** Film: `2012 · 12 Min · Science-Fiction`; fehlende Teile entfallen. */
    fun movie(year: Int?, durationMs: Long, genres: List<String>): String? = listOfNotNull(
        year?.takeIf { it > 0 }?.toString(),
        (durationMs / 60_000L).takeIf { it > 0L }?.let { AppText.pick("$it Min", "$it min") },
        genres.firstOrNull { it.isNotBlank() }
    ).joinToString(" · ").takeIf { it.isNotEmpty() }
}

/** PLAY-007.4: Anteil des Countdown-Rings im Endoverlay (Restsekunden / Gesamt), 0 bei inaktivem Countdown. */
object CountdownRing {
    fun fraction(remainingSeconds: Int, totalSeconds: Int, isActive: Boolean): Float {
        if (!isActive || totalSeconds <= 0) return 0f
        return (remainingSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
    }
}
