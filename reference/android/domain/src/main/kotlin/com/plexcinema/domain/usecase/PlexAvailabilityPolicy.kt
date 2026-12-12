package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SearchSourceStatus

/** Result of [PlexAvailabilityPolicy.of]: the availability and, for [PlexAvailability.IN_PLEX], the Plex item. */
data class PlexAvailabilityVerdict(
    val availability: PlexAvailability,
    /** Only an exact TMDB match ([PlexMatch.Confidence.TMDB_GUID]); never a title/year guess (K2). */
    val match: PlexMatch? = null
)

/**
 * H4 (OE-01) with the matching rule K2: the one place that decides the Plex availability of a Requests title
 * (Bericht 10 §15.1).
 *
 * - Identity only through an exact TMDB id of the same type (movie and series apart). Title and year never
 *   identify a title, there is no title/year fallback and no router confirmation.
 * - [PlexAvailability.NOT_IN_PLEX] only from a complete, successful catalog ([SearchSourceStatus.OK]).
 * - [PlexAvailability.UNKNOWN] for an incomplete or failed catalog, a title without TMDB id, and when a Plex item
 *   of the same type, title and year has no TMDB id: its identity is open, so absence is not confirmed. This is
 *   no match: the title stays a Requests title and never opens Plex.
 */
object PlexAvailabilityPolicy {

    fun of(remote: MediaItem, catalog: PlexCatalog): PlexAvailabilityVerdict =
        of(remote, catalog.status, catalog.index)

    internal fun of(remote: MediaItem, catalogStatus: SearchSourceStatus, index: MediaMatcher.PlexIndex?): PlexAvailabilityVerdict {
        if (catalogStatus != SearchSourceStatus.OK || index == null) return PlexAvailabilityVerdict(PlexAvailability.UNKNOWN)
        val tmdbId = remote.externalIds.tmdbId?.takeIf { it > 0L } ?: return PlexAvailabilityVerdict(PlexAvailability.UNKNOWN)
        index.byTmdb[remote.type to tmdbId]?.let { plexItem ->
            return PlexAvailabilityVerdict(PlexAvailability.IN_PLEX, PlexMatch(plexItem, PlexMatch.Confidence.TMDB_GUID, remote))
        }
        val unidentifiedNamesake = index.titleYearHits[MediaMatcher.titleYearKey(remote)].orEmpty()
            .any { (it.externalIds.tmdbId ?: 0L) <= 0L }
        return PlexAvailabilityVerdict(if (unidentifiedNamesake) PlexAvailability.UNKNOWN else PlexAvailability.NOT_IN_PLEX)
    }

    /** Requestable everywhere: confirmed not in Plex **and** requestable by Seerr status (§15.1). */
    fun isRequestable(plex: PlexAvailability?, seerrStatus: AvailabilityStatus): Boolean =
        plex == PlexAvailability.NOT_IN_PLEX && seerrStatus.isRequestable
}
