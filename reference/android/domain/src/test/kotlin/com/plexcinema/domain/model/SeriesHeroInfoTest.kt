package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Series detail hero, season selection and episode states (M5 AP4, design 10.4). */
class SeriesHeroInfoTest {

    private val show = MediaItem(
        id = "show", title = "Serie", year = 2019, type = MediaType.SERIES, overview = "", runtimeMinutes = null,
        genres = listOf("Drama", "Krimi", "Thriller"), contentRating = "TV-14", audienceRating = 8.25,
    )

    private fun ep(n: Int, watched: Boolean = false, progress: Int = 0, viewed: Long? = null, key: String = "k$n", year: Int? = null) =
        Episode(
            number = n, title = "Folge $n", durationMinutes = 40, watched = watched, ratingKey = key,
            progressPercent = progress, lastViewedAtEpochSec = viewed, year = year,
            durationMs = 40 * 60_000L, viewOffsetMs = 40 * 60_000L * progress / 100,
        )

    private fun season(n: Int, vararg eps: Episode) = Season(seasonNumber = n, title = if (n == 0) "Specials" else "Staffel $n", episodes = eps.toList())

    private fun detail(vararg seasons: Season) = SeriesDetail(show, seasons.toList()).let { it.copy(seasons = it.seasons.withSpecialsLast()) }

    @Test
    fun `specials sort last and never count as seasons or episodes`() {
        val d = detail(season(0, ep(1, key = "s1")), season(1, ep(1, year = 2019), ep(2, year = 2019)), season(2, ep(1, key = "b1", year = 2021)))
        assertEquals(listOf(1, 2, 0), d.seasons.map { it.seasonNumber })
        assertEquals(listOf("2019–2021", "40 Min", "Drama", "Krimi"), d.seriesHeroInfo(hasTrailer = false).facts)
        assertEquals("8,3", d.seriesHeroInfo(false).rating)
    }

    @Test
    fun `started next up offers resume and from start, label names code and title`() {
        val d = detail(season(1, ep(1, watched = true, viewed = 10), ep(2, progress = 52, viewed = 20), ep(3)))
        val info = d.seriesHeroInfo(hasTrailer = true)
        assertEquals("S01E02 Folge 2", info.nextUpLabel)
        assertEquals(52, info.progressPercent)
        assertEquals("noch 20\u00A0Min", info.remaining)
        assertEquals(listOf("S01E02 Fortsetzen", "Von Anfang", "Trailer ansehen"), info.actions.map { it.label })
        assertTrue(info.actions[1].fromStart)
    }

    @Test
    fun `all watched plays the first episode without progress, only specials leave no actions`() {
        val watched = detail(season(1, ep(1, watched = true), ep(2, watched = true)))
        val info = watched.seriesHeroInfo(false)
        assertEquals("S01E01 Folge 1", info.nextUpLabel)
        assertEquals(listOf("S01E01 Abspielen"), info.actions.map { it.label })
        assertNull(info.remaining)

        val specials = detail(season(0, ep(1, key = "s1"))).seriesHeroInfo(false)
        assertNull(specials.nextUp)
        assertTrue(specials.actions.isEmpty())
        assertEquals(emptyList<DetailAction>(), detail().seriesHeroInfo(false).actions)
    }

    @Test
    fun `season selection is by number - restored before requested before next up before first`() {
        val seasons = detail(season(0, ep(1, key = "s1")), season(1, ep(1)), season(2, ep(1, key = "b1"))).seasons
        val next = NextUpEpisode(2, seasons[1].episodes[0])
        assertEquals(0, SeasonSelection.initial(seasons, restored = 0, requested = 1, nextUp = next))
        assertEquals(1, SeasonSelection.initial(seasons, restored = 7, requested = 1, nextUp = next))
        assertEquals(2, SeasonSelection.initial(seasons, restored = null, requested = null, nextUp = next))
        assertEquals(1, SeasonSelection.initial(seasons, restored = null, requested = null, nextUp = null))
        assertNull(SeasonSelection.initial(emptyList(), 1, 1, null))
        // Index follows the number, also after the Specials moved to the end.
        assertEquals(2, SeasonSelection.indexOf(seasons, 0))
        assertEquals(0, SeasonSelection.indexOf(seasons, 9))
    }

    @Test
    fun `season bar drops out for a single season, stays with specials`() {
        assertFalse(SeasonSelection.showBar(listOf(season(1, ep(1)))))
        assertTrue(SeasonSelection.showBar(listOf(season(1, ep(1)), season(0, ep(1, key = "s1")))))
    }

    @Test
    fun `season labels follow the terminology, not the Plex title`() {
        assertEquals("Staffel 3", Season(3, "Season 3", emptyList()).label())
        assertEquals("Specials", Season(0, "Season 0", emptyList()).label())
    }

    @Test
    fun `entry episode is next up within its season, else the first`() {
        val s1 = season(1, ep(1, watched = true), ep(2), ep(3))
        val next = NextUpEpisode(1, s1.episodes[1])
        assertEquals(1, SeasonSelection.entryEpisodeIndex(s1, next))
        assertEquals(0, SeasonSelection.entryEpisodeIndex(season(2, ep(1, key = "b1")), next))
        assertEquals(-1, SeasonSelection.entryEpisodeIndex(season(3), next))
    }

    @Test
    fun `episode states and code line`() {
        assertEquals(EpisodeState.WATCHED, ep(1, watched = true).detailState())
        assertEquals(EpisodeState.STARTED, ep(1, progress = 30).detailState())
        assertEquals(EpisodeState.WATCHED, ep(1, watched = true, progress = 30).detailState())
        assertEquals(EpisodeState.UNWATCHED, ep(1).detailState())
        assertEquals("S01E03 · 2020 · Noch 28 Min", ep(3, progress = 30, year = 2020).codeLine(1))
        assertEquals("S00E01", ep(1).codeLine(0))
        assertEquals("40 Min", ep(1).durationLabel())
    }
}
