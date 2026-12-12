package com.plexcinema.integrations.plex

import com.plexcinema.domain.model.PlexConnectionCandidate

/**
 * Bewertet Verbindungs-Kandidaten eines Plex Media Servers gemäß ADR-005:
 * - Überträgt niemals Authentifizierungs-Tokens über unverschlüsseltes HTTP.
 * - Bevorzugt lokal aufgelöste HTTPS `*.plex.direct`-Endpunkte.
 */
object PlexConnectionSelector {

    fun selectOrderedHttpsCandidates(connections: List<PlexConnectionCandidate>): List<PlexConnectionCandidate> {
        return connections
            .filter { candidate ->
                candidate.protocol.equals("https", ignoreCase = true) ||
                    candidate.uri.startsWith("https://", ignoreCase = true)
            }
            .sortedWith(
                compareBy<PlexConnectionCandidate> { priorityRank(it) }
                    .thenBy { it.uri }
            )
    }

    private fun priorityRank(c: PlexConnectionCandidate): Int = when {
        c.local && c.isPlexDirect -> 0
        c.local && !c.relay -> 1
        !c.relay && c.isPlexDirect -> 2
        !c.relay -> 3
        else -> 4
    }
}
