package com.plexcinema.playback

import com.plexcinema.domain.model.AdjacentEpisodes
import com.plexcinema.domain.model.NextEpisodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class EpisodeStep { PREVIOUS, NEXT }

/**
 * PLAY-007: Hält die vorgeladenen Nachbarfolgen der laufenden Episode für die OSD-Buttons ⏮ / ⏭.
 *
 * - Nur ein Ergebnis für die aktuell laufende Episode wird übernommen (veraltete Prefetches verfallen).
 * - [claim] gibt die Zielfolge genau einmal heraus und leert danach beide Buttons. Ein zweites OK
 *   während des Ladens löst damit keinen zweiten Wechsel aus.
 * - Während eine Sitzung lädt oder das Endoverlay aktiv ist, startet nichts – das Endoverlay
 *   behält seinen eigenen Ablauf (PLAY-006).
 */
class EpisodeNavigationSlot {
    private val _adjacent = MutableStateFlow(AdjacentEpisodes())
    val adjacent: StateFlow<AdjacentEpisodes> = _adjacent.asStateFlow()

    private var episodeKey: String? = null
    private var resolvedKey: String? = null

    /** Neue Episode läuft an: Buttons leeren, bis deren Prefetch eintrifft. */
    fun resetForEpisode(currentEpisodeKey: String?) {
        episodeKey = currentEpisodeKey
        resolvedKey = null
        _adjacent.value = AdjacentEpisodes()
    }

    /** Übernimmt ein Prefetch-Ergebnis nur, wenn es zur aktuell laufenden Episode gehört. */
    fun onPrefetched(forEpisodeKey: String, adjacent: AdjacentEpisodes): Boolean {
        if (forEpisodeKey != episodeKey) return false
        resolvedKey = forEpisodeKey
        _adjacent.value = adjacent
        return true
    }

    /** Vorgeladene nächste Folge für [forEpisodeKey] (für das Endoverlay), ohne sie zu verbrauchen. */
    fun peekNext(forEpisodeKey: String): NextEpisodeInfo? =
        if (forEpisodeKey == episodeKey) _adjacent.value.next else null

    /** Prefetch für [forEpisodeKey] bereits abgeschlossen (auch „keine Nachbarfolge“)? */
    fun hasResultFor(forEpisodeKey: String): Boolean = forEpisodeKey == episodeKey && resolvedKey == forEpisodeKey

    fun claim(step: EpisodeStep, isSessionLoading: Boolean, isEndOverlayActive: Boolean): NextEpisodeInfo? {
        if (isSessionLoading || isEndOverlayActive) return null
        val current = _adjacent.value
        val target = when (step) {
            EpisodeStep.PREVIOUS -> current.previous
            EpisodeStep.NEXT -> current.next
        } ?: return null
        _adjacent.value = AdjacentEpisodes()
        return target
    }

    fun clear() {
        episodeKey = null
        resolvedKey = null
        _adjacent.value = AdjacentEpisodes()
    }
}

/** Beschriftungen der Nachbarfolge im Player (E-P-7: „Nächste Folge“). */
object NextEpisodeLabels {
    /** Endoverlay: `S1 · E4 – Die Leine`; ohne gültige Nummern nur der Titel. */
    fun endOverlayTitle(next: NextEpisodeInfo): String {
        if (next.seasonNumber <= 0 || next.episodeNumber <= 0) return next.episodeTitle
        return "S${next.seasonNumber} · E${next.episodeNumber} – ${next.episodeTitle}"
    }
}
