package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M5 SE2b: Seerr hero mapping, status table and start focus (synthetic values). */
class SeerrHeroInfoTest {

    private fun detail(
        status: AvailabilityStatus = AvailabilityStatus.UNKNOWN,
        title: String = "2001: Odyssee im Weltraum",
        overview: String? = "Ein Monolith.",
        posterPath: String? = "/p.jpg",
        backdropPath: String? = "/b.jpg",
        year: Int? = 1968,
    ) = SeerrMediaDetail(
        tmdbId = 62, type = MediaType.MOVIE, title = title, posterPath = posterPath,
        genres = listOf("Science Fiction", "Mystery", "Abenteuer"), runtimeMinutes = 160, rating = 8.043,
        certification = "FSK 12", status = status, seasons = emptyList(),
        overview = overview, backdropPath = backdropPath, year = year,
    )

    private val seed = MediaItem(
        id = "seerr:62", title = "2001", year = 1967, type = MediaType.MOVIE, overview = "Seed-Text", runtimeMinutes = null,
        posterUrl = "https://seed/p.jpg", backdropUrl = "https://seed/b.jpg",
    )

    @Test
    fun `year from ISO date, empty and implausible values are null`() {
        assertEquals(1968, SeerrDetailRules.year("1968-04-02"))
        assertEquals(2026, SeerrDetailRules.year(" 2026-11-24"))
        assertNull(SeerrDetailRules.year(""))
        assertNull(SeerrDetailRules.year(null))
        assertNull(SeerrDetailRules.year("68-04"))
        assertNull(SeerrDetailRules.year("0000-01-01"))
    }

    @Test
    fun `hero item maps title, year, synopsis and TMDB images, no Plex fields`() {
        val item = detail().toHeroItem(seed)
        assertEquals("seerr:62", item.id)
        assertEquals("2001: Odyssee im Weltraum", item.title)
        assertEquals(1968, item.year)
        assertEquals("Ein Monolith.", item.overview)
        assertEquals("https://image.tmdb.org/t/p/w500/p.jpg", item.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w1280/b.jpg", item.backdropUrl)
        assertEquals(62L, item.externalIds.tmdbId)
        assertNull(item.plexRef)
        assertNull(item.playableRatingKey)
    }

    @Test
    fun `hero item falls back to the seed for empty or missing values`() {
        val item = detail(title = "", overview = null, posterPath = null, backdropPath = "http://insecure/b.jpg", year = null).toHeroItem(seed)
        assertEquals("2001", item.title)
        assertEquals(1967, item.year)
        assertEquals("Seed-Text", item.overview)
        assertEquals("https://seed/p.jpg", item.posterUrl)
        assertEquals("https://seed/b.jpg", item.backdropUrl)
        val noSeed = detail(overview = null, posterPath = null, backdropPath = null, year = null).toHeroItem(null)
        assertEquals("", noSeed.overview)
        assertNull(noSeed.year)
        assertNull(noSeed.posterUrl)
        assertNull(noSeed.backdropUrl)
    }

    @Test
    fun `meta facts are year, runtime and two genres only - no type, age rating or rating`() {
        val info = seerrHeroInfo(detail(), seed, PlexAvailability.NOT_IN_PLEX)
        assertEquals(listOf("1968", "160 Min", "Science Fiction", "Mystery"), info.facts)
        assertNull(info.rating)
    }

    @Test
    fun `status line and request action follow the SE2 status table`() {
        fun row(s: AvailabilityStatus) = seerrHeroInfo(detail(status = s), seed, PlexAvailability.NOT_IN_PLEX).let { it.statusLine to it.requestLabel }
        assertEquals("Nicht in Plex · über Requests anfragbar" to "Film anfragen", row(AvailabilityStatus.UNKNOWN))
        assertEquals("Entfernt · erneut anfragbar" to "Film anfragen", row(AvailabilityStatus.DELETED))
        // Joe 2026-12-07: a running request keeps the action as greyed-out „Angefragt“.
        assertEquals("Angefragt · wartet auf Freigabe in Requests" to "Angefragt", row(AvailabilityStatus.PENDING))
        assertEquals("In Bearbeitung" to "Angefragt", row(AvailabilityStatus.PROCESSING))
        assertEquals("Verfügbar in Plex" to null, row(AvailabilityStatus.AVAILABLE))
        assertEquals("Teilweise verfügbar" to null, row(AvailabilityStatus.PARTIALLY_AVAILABLE)) // M5 12.6
        assertEquals("Gesperrt" to null, row(AvailabilityStatus.BLOCKLISTED))
    }

    @Test
    fun `without detail the hero shows the seed, Seerr derzeit nicht erreichbar and no action`() {
        val info = seerrHeroInfo(null, seed, PlexAvailability.NOT_IN_PLEX)
        assertEquals(seed, info.item)
        assertEquals("Requests derzeit nicht erreichbar", info.statusLine)
        assertNull(info.requestLabel)
        assertNull(info.rating)
        assertEquals(listOf("1967"), info.facts.take(1))
        assertTrue(info.facts.none { it == "Film" || it == "Serie" })
    }

    @Test
    fun `start focus - request action wins over cast and similar`() {
        assertEquals(DetailStartFocus.ACTION, detailStartFocus(hasAction = true, castCount = 5, similarCount = 4))
        assertEquals(DetailStartFocus.ACTION, detailStartFocus(hasAction = true, castCount = 0, similarCount = 0))
    }

    @Test
    fun `start focus - without action the first cast entry wins over similar`() {
        assertEquals(DetailStartFocus.FIRST_CAST, detailStartFocus(hasAction = false, castCount = 3, similarCount = 4))
        assertEquals(DetailStartFocus.FIRST_CAST, detailStartFocus(hasAction = false, castCount = 1, similarCount = 0))
    }

    @Test
    fun `start focus - without action and cast the first similar title`() {
        assertEquals(DetailStartFocus.FIRST_SIMILAR, detailStartFocus(hasAction = false, castCount = 0, similarCount = 1))
    }

    @Test
    fun `start focus - nothing focusable below falls back to the hero`() {
        assertEquals(DetailStartFocus.HERO_FALLBACK, detailStartFocus(hasAction = false, castCount = 0, similarCount = 0))
    }

    private fun seriesDetail(seasons: List<SeerrTvSeason>, status: AvailabilityStatus = AvailabilityStatus.PARTIALLY_AVAILABLE) =
        detail(status = status, title = "Dark").copy(type = MediaType.SERIES, runtimeMinutes = null, certification = null, seasons = seasons)

    @Test
    fun `series meta is year and genres, runtime when known, no type or season count`() {
        val seasons = listOf(
            SeerrTvSeason(0, "Specials"),
            SeerrTvSeason(1, "Staffel 1", status = AvailabilityStatus.AVAILABLE),
            SeerrTvSeason(2, "Staffel 2"),
            SeerrTvSeason(3, "Staffel 3"),
        )
        val info = seerrHeroInfo(seriesDetail(seasons), seed.copy(type = MediaType.SERIES), PlexAvailability.NOT_IN_PLEX)
        assertEquals(listOf("1968", "Science Fiction", "Mystery"), info.facts)
        assertEquals(SeerrHeroLabels.REQUEST_SEASONS, info.requestLabel)
    }

    @Test
    fun `series action only while a season is requestable, independent of the overall status`() {
        val none = listOf(
            SeerrTvSeason(1, "Staffel 1", status = AvailabilityStatus.AVAILABLE),
            SeerrTvSeason(2, "Staffel 2", status = AvailabilityStatus.PENDING),
        )
        // Nothing left to request, one season pending: greyed-out „Angefragt“ (Joe 2026-12-07).
        seerrHeroInfo(seriesDetail(none), seed, PlexAvailability.NOT_IN_PLEX).let {
            assertEquals(SeerrHeroLabels.REQUESTED, it.requestLabel)
            assertTrue(it.requestDone)
        }
        val allAvailable = listOf(SeerrTvSeason(1, "Staffel 1", status = AvailabilityStatus.AVAILABLE))
        assertNull(seerrHeroInfo(seriesDetail(allAvailable), seed, PlexAvailability.NOT_IN_PLEX).requestLabel)
        val deleted = none + SeerrTvSeason(3, "Staffel 3", status = AvailabilityStatus.DELETED)
        assertEquals(SeerrHeroLabels.REQUEST_SEASONS, seerrHeroInfo(seriesDetail(deleted), seed, PlexAvailability.NOT_IN_PLEX).requestLabel)
        assertEquals(listOf("1968", "Science Fiction", "Mystery"),
            seerrHeroInfo(seriesDetail(listOf(SeerrTvSeason(1, "S1"))), seed, PlexAvailability.NOT_IN_PLEX).facts)
    }

    @Test
    fun `series without detail names the type Serie and has no action`() {
        val info = seerrHeroInfo(null, seed.copy(type = MediaType.SERIES), PlexAvailability.NOT_IN_PLEX)
        assertTrue(info.facts.none { it == "Film" || it == "Serie" })
        assertNull(info.requestLabel)
    }
    @Test
    fun `A6 S6 - unknown or unevaluated Plex availability, line Verfuegbarkeit unbekannt and no action`() {
        listOf(PlexAvailability.UNKNOWN, null).forEach { plex ->
            listOf(AvailabilityStatus.UNKNOWN, AvailabilityStatus.DELETED, AvailabilityStatus.PENDING).forEach { s ->
                val info = seerrHeroInfo(detail(status = s), seed, plex)
                assertEquals("$plex/$s", "Verfügbarkeit unbekannt", info.statusLine)
                assertNull("$plex/$s", info.requestLabel)
                assertTrue(info.plexUnknown)
            }
            val seasons = listOf(SeerrTvSeason(1, "Staffel 1"), SeerrTvSeason(2, "Staffel 2", status = AvailabilityStatus.DELETED))
            assertNull(seerrHeroInfo(seriesDetail(seasons), seed.copy(type = MediaType.SERIES), plex).requestLabel)
        }
    }

    @Test
    fun `A6 S6 - in Plex the page says Verfuegbar in Plex and offers no request, even if Seerr would allow it`() {
        val info = seerrHeroInfo(detail(status = AvailabilityStatus.UNKNOWN), seed, PlexAvailability.IN_PLEX)
        assertEquals("Verfügbar in Plex", info.statusLine)
        assertEquals(AvailabilityStatus.AVAILABLE, info.lineStatus)
        assertNull(info.requestLabel)
        assertFalse(info.plexUnknown)
        val seasons = listOf(SeerrTvSeason(1, "Staffel 1", status = AvailabilityStatus.AVAILABLE), SeerrTvSeason(2, "Staffel 2"))
        val series = seerrHeroInfo(seriesDetail(seasons), seed.copy(type = MediaType.SERIES), PlexAvailability.IN_PLEX)
        assertEquals("Teilweise verfügbar", series.statusLine)
        assertNull(series.requestLabel)
    }
}
