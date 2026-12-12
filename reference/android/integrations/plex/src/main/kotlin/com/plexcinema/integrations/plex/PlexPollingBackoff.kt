package com.plexcinema.integrations.plex

/**
 * Exponential-Backoff-Strategie für Plex PIN Polling bei transienten Netzwerkfehlern.
 */
object PlexPollingBackoff {
    const val BASE_INTERVAL_MS = 4_000L
    const val MAX_INTERVAL_MS = 30_000L

    fun nextDelayMs(consecutiveFailures: Int): Long {
        if (consecutiveFailures <= 0) return BASE_INTERVAL_MS
        val shift = (consecutiveFailures - 1).coerceAtMost(4)
        val multiplied = BASE_INTERVAL_MS * (1L shl shift)
        return multiplied.coerceAtMost(MAX_INTERVAL_MS)
    }
}
