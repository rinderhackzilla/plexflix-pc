package com.plexcinema.playback

/**
 * Kapselt Resume- und Gesehen-Schwellenwerte (M6.2).
 * Plex bleibt die maßgebliche Quelle für `viewOffsetMs` und `durationMs`.
 */
object ResumePolicy {

    /** Fortschritte unterhalb von 5 Sekunden gelten als noch nicht wirklich begonnen. */
    const val MIN_RESUME_OFFSET_MS = 5_000L

    /** Ab 90 % Laufzeit gilt ein Titel als nahezu abgeschlossen / gesehen. */
    const val WATCHED_COMPLETION_RATIO = 0.90

    /** Bei langen Inhalten gelten auch die letzten 60 Sekunden als nahezu abgeschlossen. */
    const val NEAR_END_REMAINING_MS = 60_000L

    /**
     * Berechnet die Startposition in Millisekunden:
     * - `fromStart = true` („Von Anfang“) -> 0 ms; der Plex-Offset wird nur für diesen Start ignoriert, nicht verändert
     * - Neue Inhalte oder Offset < 5 s -> 0 ms
     * - Nahezu abgeschlossene Inhalte (>= 90 % oder < 60 s Restzeit bei > 5 min Laufzeit) -> 0 ms (Neustart)
     * - Sonst Fortsetzung an der von Plex gelieferten `viewOffsetMs`
     */
    fun resolveStartPositionMs(durationMs: Long, viewOffsetMs: Long, fromStart: Boolean = false): Long {
        if (fromStart) return 0L
        if (viewOffsetMs < MIN_RESUME_OFFSET_MS) return 0L
        if (durationMs <= 0L) return viewOffsetMs.coerceAtLeast(0L)

        val ratio = viewOffsetMs.toDouble() / durationMs.toDouble()
        val remainingMs = (durationMs - viewOffsetMs).coerceAtLeast(0L)
        val isNearEnd = ratio >= WATCHED_COMPLETION_RATIO ||
            (durationMs >= 300_000L && remainingMs <= NEAR_END_REMAINING_MS)

        if (isNearEnd) return 0L
        return viewOffsetMs.coerceIn(0L, (durationMs - 5_000L).coerceAtLeast(0L))
    }

    /**
     * Prüft, ob ein Titel beim Beenden oder Abspielen als vollständig gesehen (Scrobble) gilt.
     */
    fun shouldMarkWatched(positionMs: Long, durationMs: Long, playbackEnded: Boolean): Boolean {
        if (playbackEnded) return true
        if (durationMs <= 0L || positionMs <= 0L) return false
        return (positionMs.toDouble() / durationMs.toDouble()) >= WATCHED_COMPLETION_RATIO
    }
}
