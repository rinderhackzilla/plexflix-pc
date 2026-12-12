package com.plexcinema.features.discover

import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.usecase.DiscoverItem
import javax.inject.Inject

/** Where a card on a Seerr page leads (M5 SE2d, architecture 04 §7/§8). */
sealed interface SeerrRoute {
    /** Plex detail page; only for a certain match. */
    data class Plex(val item: MediaItem) : SeerrRoute

    /** Seerr movie page `seerr/movie/{tmdbId}` or series page `seerr/tv/{tmdbId}` (by [item] type); [item] is its seed. */
    data class Seerr(val item: MediaItem, val tmdbId: Long) : SeerrRoute

    /** Nothing to open (no TMDB id). */
    data object None : SeerrRoute
}

/**
 * Used on Seerr pages and, since SE2e, for Plex-matched similar cards on Plex detail pages.
 * Plex wins only for a certain match (A8, K2): a [PlexMatch] exists only for an exact TMDB id of the same type,
 * so it opens Plex directly. No match → Seerr page (movies and, since SE3, series). There is no title/year check
 * any more. `mediaInfo.ratingKey` from Seerr is never used.
 */
class SeerrDetailRouter @Inject constructor() {
    fun resolve(card: DiscoverItem): SeerrRoute {
        val match = card.plexMatch
        if (match != null) return SeerrRoute.Plex(match.item)
        // Cards built elsewhere without a match record keep their old meaning.
        return if (card.availableInPlex) SeerrRoute.Plex(card.item) else seerr(card.item)
    }

    private fun seerr(item: MediaItem): SeerrRoute {
        val tmdbId = item.externalIds.tmdbId?.takeIf { it > 0 } ?: return SeerrRoute.None
        return SeerrRoute.Seerr(item, tmdbId)
    }
}
