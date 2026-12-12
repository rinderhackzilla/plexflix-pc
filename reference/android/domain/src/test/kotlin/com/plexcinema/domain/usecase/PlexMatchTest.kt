package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SearchSourceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** M5 SE2b, since A8 (K2): a [PlexMatch] comes only from [PlexAvailabilityPolicy], never from title/year. */
class PlexMatchTest {

    private fun item(id: String, title: String, year: Int?, tmdbId: Long? = null, type: MediaType = MediaType.MOVIE) =
        MediaItem(id = id, title = title, year = year, type = type, overview = "", runtimeMinutes = null, externalIds = ExternalIds(tmdbId = tmdbId))

    private fun match(remote: MediaItem, vararg plex: MediaItem) =
        PlexCatalog(SearchSourceStatus.OK, movies = plex.toList()).availabilityOf(remote).match

    @Test
    fun `exact TMDB GUID wins over title and year`() {
        val m = match(item("seerr:603", "Matrix", 1999, tmdbId = 603), item("plex:1", "Anderer Titel", 1999, tmdbId = 603), item("plex:2", "Matrix", 1999))!!
        assertEquals("plex:1", m.item.id)
        assertEquals(PlexMatch.Confidence.TMDB_GUID, m.confidence)
    }

    @Test
    fun `same TMDB id matches despite a different year, without the GUID nothing matches`() {
        val remote = item("seerr:987654", "The Gallerist", 2026, tmdbId = 987654)
        assertEquals("plex:701", match(remote, item("plex:701", "The Gallerist", 2025, tmdbId = 987654))?.item?.id)
        assertNull(match(remote, item("plex:701", "The Gallerist", 2025)))
    }

    @Test
    fun `same TMDB id in two libraries - fixed by index order, never by timing`() {
        val k4 = item("plex:k1", "The Gallerist", 2026, tmdbId = 1001)
        val filme = item("plex:f1", "The Gallerist", 2026, tmdbId = 1001)
        val remote = item("seerr:1001", "The Gallerist", 2026, tmdbId = 1001)
        assertEquals("plex:f1", match(remote, k4, filme)?.item?.id)
        assertEquals("plex:f1", match(remote, k4, filme)?.item?.id)
        // Without TMDB in Plex no match, also no title/year guess.
        assertNull(match(remote, k4.copy(externalIds = ExternalIds()), filme.copy(externalIds = ExternalIds())))
    }

    @Test
    fun `A8 K2 - a unique title and year hit is no match, its availability stays unknown`() {
        val catalog = PlexCatalog(SearchSourceStatus.OK, movies = listOf(item("plex:2", "Der Herr der Ringe - Die zwei Türme", 2002)))
        val verdict = catalog.availabilityOf(item("seerr:121", "Der Herr der Ringe: Die zwei Türme", 2002, tmdbId = 121))
        assertNull(verdict.match)
        assertEquals(PlexAvailability.UNKNOWN, verdict.availability)
    }

    @Test
    fun `A8 K2 - other year or other type is no namesake, the title is not in Plex`() {
        val catalog = PlexCatalog(SearchSourceStatus.OK, movies = listOf(item("plex:3", "Dune", 2021)))
        assertEquals(PlexAvailability.NOT_IN_PLEX, catalog.availabilityOf(item("seerr:841", "Dune", 1984, tmdbId = 841)).availability)
        assertEquals(PlexAvailability.NOT_IN_PLEX, catalog.availabilityOf(item("seerr:9", "Dune", 2021, tmdbId = 9, type = MediaType.SERIES)).availability)
    }
}
