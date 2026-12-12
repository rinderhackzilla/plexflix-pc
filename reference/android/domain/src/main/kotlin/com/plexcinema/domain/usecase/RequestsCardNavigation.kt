package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability

/** What OK on a card does (M5 P6, E-S-1 / 12.5). */
enum class RequestsCardAction {
    /** A real Plex item (Plex source, no remote match): Plex detail page as before. */
    OPEN_PLEX,

    /**
     * Through the SE2 router ([PlexMatch]): exact TMDB match → Plex; otherwise the Requests movie or series page.
     * Never the request dialog.
     */
    ROUTE,

    /** Requests series without a TMDB id (no detail page possible): season selection as before. */
    SERIES_LEGACY,

    /** Nothing to open (no TMDB id). */
    NONE,
}

/**
 * Card navigation for Requests titles app-wide (M5 P6). The cover never requests and never opens the request dialog
 * for movies; the dialog stays reachable only via „Film anfragen“ on the Requests movie page.
 * The decision needs no network; the router opens Plex only for an exact TMDB match (A8).
 */
object RequestsCardNavigation {
    fun actionFor(item: MediaItem, availableInPlex: Boolean, plexMatch: PlexMatch?): RequestsCardAction = when {
        plexMatch != null -> RequestsCardAction.ROUTE
        availableInPlex -> RequestsCardAction.OPEN_PLEX
        // M5 SE3/SE4: series with a TMDB id open the Requests series page like movies.
        (item.externalIds.tmdbId ?: 0L) > 0L -> RequestsCardAction.ROUTE
        // Without a TMDB id there is no detail page; series keep the season dialog as before, but never while
        // the Plex availability is unknown (A6, H4): no request path without a confirmed absence.
        item.type == MediaType.SERIES && item.plexAvailability != PlexAvailability.UNKNOWN -> RequestsCardAction.SERIES_LEGACY
        else -> RequestsCardAction.NONE
    }
}
