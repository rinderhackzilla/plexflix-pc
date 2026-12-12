package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import org.junit.Assert.assertEquals
import org.junit.Test

/** M5 P6 (E-S-1, 12.5): what OK on a card does. */
class RequestsCardNavigationTest {

    private fun item(type: MediaType = MediaType.MOVIE, tmdb: Long? = 42L, status: AvailabilityStatus = AvailabilityStatus.UNKNOWN) =
        MediaItem(id = "seerr:${tmdb ?: 0}", title = "T", year = 2024, type = type, overview = "", runtimeMinutes = null,
            availability = status, externalIds = ExternalIds(tmdbId = tmdb))

    @Test fun `requests movie without plex match routes to the Requests page in every status, never a dialog`() {
        AvailabilityStatus.entries.forEach { status ->
            assertEquals("$status", RequestsCardAction.ROUTE, RequestsCardNavigation.actionFor(item(status = status), false, null))
        }
    }

    @Test fun `an exact TMDB match goes through the router`() {
        val plex = item(tmdb = null).copy(id = "plex-1")
        assertEquals(RequestsCardAction.ROUTE, RequestsCardNavigation.actionFor(plex, true, PlexMatch(plex, PlexMatch.Confidence.TMDB_GUID, item())))
    }

    @Test fun `real plex item without remote match opens plex directly`() {
        assertEquals(RequestsCardAction.OPEN_PLEX, RequestsCardNavigation.actionFor(item(tmdb = null).copy(id = "plex-9"), true, null))
    }

    @Test fun `requests series with tmdb id open the Requests series page (SE3), never a dialog`() {
        assertEquals(RequestsCardAction.ROUTE, RequestsCardNavigation.actionFor(item(type = MediaType.SERIES), false, null))
    }

    @Test fun `requests series without tmdb id keep the season dialog`() {
        assertEquals(RequestsCardAction.SERIES_LEGACY, RequestsCardNavigation.actionFor(item(type = MediaType.SERIES, tmdb = null), false, null))
    }

    @Test fun `A6 H4 - requests series without tmdb id open no season dialog while Plex availability is unknown`() {
        val series = item(type = MediaType.SERIES, tmdb = null).copy(plexAvailability = PlexAvailability.UNKNOWN)
        assertEquals(RequestsCardAction.NONE, RequestsCardNavigation.actionFor(series, false, null))
    }

    @Test fun `movie without tmdb id has nothing to open`() {
        assertEquals(RequestsCardAction.NONE, RequestsCardNavigation.actionFor(item(tmdb = null), false, null))
        assertEquals(RequestsCardAction.NONE, RequestsCardNavigation.actionFor(item(tmdb = 0L), false, null))
    }
}
