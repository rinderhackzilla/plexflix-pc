package com.plexcinema.playback

import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.repository.PlaybackBackend
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Kapselt Fortschritts-Synchronisation (`/:/timeline`), Gesehen-Markierung (`/:/scrobble`)
 * und Transcode-Cleanup für eine einzelne Wiedergabesitzung.
 * Verhindert doppelte/verwaiste Session-Aufrufe und bleibt vollständig per JUnit testbar.
 */
class PlaybackSyncController(
    private val serverId: String,
    private val ratingKey: String,
    private val sessionId: String,
    private val mode: PlaybackMode,
    private val playbackBackend: PlaybackBackend
) {
    private val stopped = AtomicBoolean(false)
    private val scrobbled = AtomicBoolean(false)
    private val mutex = Mutex()

    private var lastState: String? = null
    private var lastReportedPosMs: Long = -1L

    var lastSyncLabel: String = "ausstehend"
        private set

    suspend fun reportProgress(
        state: String,
        positionMs: Long,
        durationMs: Long,
        force: Boolean = false
    ): Boolean {
        if (stopped.get()) return false
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)

        return mutex.withLock {
            if (stopped.get()) return@withLock false
            val isDuplicate = !force &&
                state == lastState &&
                lastReportedPosMs >= 0L &&
                kotlin.math.abs(safePos - lastReportedPosMs) < 1_500L
            if (isDuplicate) return@withLock false

            val res = playbackBackend.reportTimeline(
                serverId = serverId,
                ratingKey = ratingKey,
                sessionId = sessionId,
                state = state,
                positionMs = safePos,
                durationMs = safeDur
            )
            if (res is AppResult.Success) {
                lastState = state
                lastReportedPosMs = safePos
                lastSyncLabel = "$state @ ${safePos / 1000L}s"
                true
            } else {
                lastSyncLabel = "$state fehlgeschlagen"
                false
            }
        }
    }

    suspend fun onPlaybackEnded(durationMs: Long) {
        val safeDur = durationMs.coerceAtLeast(0L)
        if (scrobbled.compareAndSet(false, true)) {
            playbackBackend.scrobble(serverId, ratingKey)
        }
        reportProgress(state = "stopped", positionMs = safeDur, durationMs = safeDur, force = true)
    }

    suspend fun finishSession(finalPositionMs: Long, finalDurationMs: Long, playbackEnded: Boolean = false) {
        if (!stopped.compareAndSet(false, true)) return
        val safePos = finalPositionMs.coerceAtLeast(0L)
        val safeDur = finalDurationMs.coerceAtLeast(0L)

        mutex.withLock {
            if (ResumePolicy.shouldMarkWatched(safePos, safeDur, playbackEnded) && scrobbled.compareAndSet(false, true)) {
                playbackBackend.scrobble(serverId, ratingKey)
            }
            val reportPos = if (playbackEnded && safeDur > 0L) safeDur else safePos
            playbackBackend.reportTimeline(
                serverId = serverId,
                ratingKey = ratingKey,
                sessionId = sessionId,
                state = "stopped",
                positionMs = reportPos,
                durationMs = safeDur
            )
            if (mode != PlaybackMode.DIRECT_PLAY) {
                playbackBackend.stopTranscodeSession(serverId, sessionId)
            }
            lastState = "stopped"
            lastReportedPosMs = reportPos
            lastSyncLabel = "stopped @ ${reportPos / 1000L}s"
        }
    }

    suspend fun pingIfTranscoding() {
        if (stopped.get() || mode == PlaybackMode.DIRECT_PLAY) return
        playbackBackend.pingTranscodeSession(serverId, sessionId)
    }

    fun isStopped(): Boolean = stopped.get()
}
