package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SearchSourceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bericht 10 §20, Zeile „Policy (R0)“, mit der Matching-Regel K2 (A6). */
class PlexAvailabilityPolicyTest {

    private fun item(id: String, title: String, year: Int?, tmdbId: Long? = null, type: MediaType = MediaType.MOVIE) =
        MediaItem(id = id, title = title, year = year, type = type, overview = "", runtimeMinutes = null, externalIds = ExternalIds(tmdbId = tmdbId))

    private val catalog = PlexCatalog(
        SearchSourceStatus.OK,
        movies = listOf(
            item("p1", "Inception", 2010, tmdbId = 27205),
            item("p2", "Dune", 2021),               // ohne TMDB-ID
            item("p3", "Heat", 1995, tmdbId = 949),
            item("p5", "Alien", 1979, tmdbId = 348)
        ),
        series = listOf(item("p4", "Dark", 2017, tmdbId = 70523, type = MediaType.SERIES))
    )

    private fun of(remote: MediaItem, c: PlexCatalog = catalog) = PlexAvailabilityPolicy.of(remote, c)

    @Test
    fun `exact TMDB id is IN_PLEX with a TMDB match`() {
        val v = of(item("s1", "Inception (Neu)", 2011, tmdbId = 27205))
        assertEquals(PlexAvailability.IN_PLEX, v.availability)
        assertEquals("p1", v.match?.item?.id)
        assertEquals(PlexMatch.Confidence.TMDB_GUID, v.match?.confidence)
    }

    @Test
    fun `movie and series with the same TMDB id stay apart`() {
        val v = of(item("s1", "Dark", 2017, tmdbId = 70523, type = MediaType.MOVIE))
        assertEquals(PlexAvailability.NOT_IN_PLEX, v.availability)
        assertNull(v.match)
        assertEquals(PlexAvailability.IN_PLEX, of(item("s2", "Dark", 2017, tmdbId = 70523, type = MediaType.SERIES)).availability)
    }

    @Test
    fun `missing TMDB id is UNKNOWN and never a match`() {
        listOf(null, 0L, -1L).forEach { id ->
            val v = of(item("s1", "Inception", 2010, tmdbId = id))
            assertEquals(PlexAvailability.UNKNOWN, v.availability)
            assertNull(v.match)
        }
    }

    @Test
    fun `different TMDB id with equal title and year is NOT_IN_PLEX, no match`() {
        val v = of(item("s1", "Heat", 1995, tmdbId = 1_000_001))
        assertEquals(PlexAvailability.NOT_IN_PLEX, v.availability)
        assertNull(v.match)
    }

    @Test
    fun `title year collision with a Plex item without TMDB id is UNKNOWN, no match`() {
        val v = of(item("s1", "Dune", 2021, tmdbId = 438631))
        assertEquals(PlexAvailability.UNKNOWN, v.availability)
        assertNull(v.match)
    }

    @Test
    fun `no candidate in a complete catalog is NOT_IN_PLEX`() {
        assertEquals(PlexAvailability.NOT_IN_PLEX, of(item("s2", "Sinners", 2025, tmdbId = 1)).availability)
    }

    @Test
    fun `successfully empty catalog is NOT_IN_PLEX (T10)`() {
        val empty = PlexCatalog(SearchSourceStatus.OK)
        assertEquals(PlexAvailability.NOT_IN_PLEX, of(item("s2", "Sinners", 2025, tmdbId = 1), empty).availability)
    }

    @Test
    fun `incomplete or failed catalog is UNKNOWN even for a known TMDB id (T9)`() {
        val remote = item("s1", "Inception", 2010, tmdbId = 27205)
        listOf(SearchSourceStatus.UNAVAILABLE, SearchSourceStatus.NOT_CONNECTED).forEach { status ->
            val v = of(remote, catalog.copy(status = status))
            assertEquals(PlexAvailability.UNKNOWN, v.availability)
            assertNull(v.match)
        }
        assertEquals(PlexAvailability.UNKNOWN, of(remote, PlexCatalog.Unavailable).availability)
        assertEquals(PlexAvailability.UNKNOWN, of(item("s2", "Sinners", 2025, tmdbId = 1), PlexCatalog.Unavailable).availability)
    }

    @Test
    fun `requestable only when NOT_IN_PLEX and Seerr allows it`() {
        assertTrue(PlexAvailabilityPolicy.isRequestable(PlexAvailability.NOT_IN_PLEX, AvailabilityStatus.UNKNOWN))
        assertTrue(PlexAvailabilityPolicy.isRequestable(PlexAvailability.NOT_IN_PLEX, AvailabilityStatus.DELETED))
        assertFalse(PlexAvailabilityPolicy.isRequestable(PlexAvailability.NOT_IN_PLEX, AvailabilityStatus.PENDING))
        assertFalse(PlexAvailabilityPolicy.isRequestable(PlexAvailability.UNKNOWN, AvailabilityStatus.UNKNOWN))
        assertFalse(PlexAvailabilityPolicy.isRequestable(PlexAvailability.IN_PLEX, AvailabilityStatus.UNKNOWN))
        assertFalse(PlexAvailabilityPolicy.isRequestable(null, AvailabilityStatus.UNKNOWN))
    }
    @Test
    fun `A7 Home preload - catalog from the preloaded results is OK only when both lists loaded`() {
        val ok = com.plexcinema.core.common.AppResult.Success(listOf(item("p1", "Inception", 2010, tmdbId = 27205)))
        val err = com.plexcinema.core.common.AppResult.Error(com.plexcinema.core.common.AppError.Network("PMS"))
        assertEquals(SearchSourceStatus.OK, PlexCatalog.from(ok, com.plexcinema.core.common.AppResult.Success(emptyList())).status)
        assertEquals(PlexCatalog.Unavailable, PlexCatalog.from(ok, err))
        assertEquals(PlexCatalog.Unavailable, PlexCatalog.from(err, ok))
    }
}
