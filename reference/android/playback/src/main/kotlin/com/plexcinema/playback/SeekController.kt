package com.plexcinema.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sign

/**
 * Entkoppelt schnelle/wiederholte Seek-Eingaben (gedrückte Fire-TV-Fernbedienung)
 * von echten ExoPlayer-Seeks und Plex-Timeline-Aufrufen (P1-4).
 *
 * - Lokale Vorschau (`onPreviewChanged`) aktualisiert sich sofort (0 ms Latenz).
 * - Mehrere Eingaben innerhalb von `debounceMs` werden zu genau einem `onCommitSeek` gebündelt.
 * - Bei Pause oder Beenden erzwingt `flushPendingSeek()` den sofortigen konsistenten Abschluss.
 */
class SeekController(
    private val scope: CoroutineScope,
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val onPreviewChanged: (previewPositionMs: Long?) -> Unit,
    private val onCommitSeek: (targetPositionMs: Long) -> Unit
) {
    private var debounceJob: Job? = null
    private var pendingTargetMs: Long? = null
    private var repeatCount: Int = 0
    private var lastDirection: Int = 0

    val currentPendingTargetMs: Long?
        get() = pendingTargetMs

    fun requestSeek(
        baseDeltaMs: Long,
        currentPlayerPositionMs: Long,
        durationMs: Long
    ): Long {
        if (baseDeltaMs == 0L) return pendingTargetMs ?: currentPlayerPositionMs

        val direction = baseDeltaMs.sign
        if (pendingTargetMs != null && direction == lastDirection) {
            repeatCount++
        } else {
            repeatCount = 1
            lastDirection = direction
        }

        val effectiveStepMs = escalatedStepMs(baseDeltaMs, repeatCount)
        val anchorMs = pendingTargetMs ?: currentPlayerPositionMs.coerceAtLeast(0L)
        val maxDur = durationMs.coerceAtLeast(0L)
        val newTarget = if (maxDur > 0L) {
            (anchorMs + effectiveStepMs).coerceIn(0L, maxDur)
        } else {
            (anchorMs + effectiveStepMs).coerceAtLeast(0L)
        }

        pendingTargetMs = newTarget
        onPreviewChanged(newTarget)

        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(debounceMs)
            commitPendingInternal()
        }
        return newTarget
    }

    fun requestDirectSeek(targetMs: Long, durationMs: Long): Long {
        val maxDur = durationMs.coerceAtLeast(0L)
        val clamped = if (maxDur > 0L) targetMs.coerceIn(0L, maxDur) else targetMs.coerceAtLeast(0L)
        debounceJob?.cancel()
        debounceJob = null
        pendingTargetMs = null
        repeatCount = 0
        lastDirection = 0
        onPreviewChanged(null)
        onCommitSeek(clamped)
        return clamped
    }

    /**
     * Schließt eine laufende Seek-Serie sofort synchron ab (z. B. vor Pause oder Player-Exit),
     * damit Player-Position und Plex-Timeline konsistent bleiben.
     */
    fun flushPendingSeek(): Long? {
        debounceJob?.cancel()
        debounceJob = null
        return commitPendingInternal()
    }

    fun cancel() {
        debounceJob?.cancel()
        debounceJob = null
        pendingTargetMs = null
        repeatCount = 0
        lastDirection = 0
        onPreviewChanged(null)
    }

    private fun commitPendingInternal(): Long? {
        val target = pendingTargetMs ?: return null
        pendingTargetMs = null
        repeatCount = 0
        lastDirection = 0
        onPreviewChanged(null)
        onCommitSeek(target)
        return target
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 380L

        internal fun escalatedStepMs(baseDeltaMs: Long, repeatCount: Int): Long {
            val sign = baseDeltaMs.sign.toLong()
            val absBase = kotlin.math.abs(baseDeltaMs)
            // Bei gehaltenem D-Pad schrittweise beschleunigen, ohne Einzeldruck (10s) zu verändern
            return when {
                repeatCount <= 4 -> sign * absBase
                repeatCount <= 11 -> sign * maxOf(absBase, 30_000L)
                else -> sign * maxOf(absBase, 60_000L)
            }
        }
    }
}
