package com.plexcinema.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Serialisiert Laden, Retry und Freigabe einer Playback-Session (P1-3).
 * Verhindert doppelte ExoPlayer-Instanzen und verwaiste PMS-Sessions bei schnellen
 * oder parallelen Eingaben sowie beim Verlassen während des Ladens.
 */
class PlaybackLoadCoordinator<S : Any>(
    private val scope: CoroutineScope,
    private val releaseSession: (S) -> Unit
) {
    private val generation = AtomicLong(0L)
    private var loadJob: Job? = null
    private var activeRatingKey: String? = null
    private var activeSession: S? = null

    val currentSession: S?
        get() = activeSession

    val isLoading: Boolean
        get() = loadJob?.isActive == true

    /**
     * Startet einen neuen Ladevorgang oder ignoriert einen doppelten Aufruf für denselben
     * `ratingKey`, solange dieser bereits lädt oder aktiv abgespielt wird.
     */
    fun load(
        ratingKey: String,
        forceReload: Boolean = false,
        onLoadStart: () -> Unit = {},
        createSession: suspend () -> S?,
        onSessionReady: (S) -> Unit
    ) {
        if (!forceReload && activeRatingKey == ratingKey && (activeSession != null || loadJob?.isActive == true)) {
            return
        }

        val myGen = generation.incrementAndGet()
        loadJob?.cancel()
        loadJob = null
        releaseActiveOnly()
        activeRatingKey = ratingKey
        onLoadStart()

        loadJob = scope.launch {
            var created: S? = null
            try {
                created = createSession()
                ensureActive()
                if (generation.get() != myGen) {
                    created?.let(releaseSession)
                    return@launch
                }
                if (created != null) {
                    activeSession = created
                    onSessionReady(created)
                }
            } catch (ce: CancellationException) {
                created?.let(releaseSession)
                throw ce
            } catch (t: Throwable) {
                created?.let(releaseSession)
                throw t
            }
        }
    }

    /**
     * Bricht jeden laufenden Ladevorgang ab und gibt eine ggf. aktive Session sofort frei.
     */
    fun stopAndRelease() {
        generation.incrementAndGet()
        loadJob?.cancel()
        loadJob = null
        releaseActiveOnly()
        activeRatingKey = null
    }

    private fun releaseActiveOnly() {
        val prev = activeSession
        activeSession = null
        if (prev != null) {
            releaseSession(prev)
        }
    }
}
