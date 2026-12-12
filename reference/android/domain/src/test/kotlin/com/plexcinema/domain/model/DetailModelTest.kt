package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailModelTest {

    private val show = MediaItem(id = "show", title = "Serie", year = 2024, type = MediaType.SERIES, overview = "", runtimeMinutes = null)

    private fun ep(n: Int, watched: Boolean = false, progress: Int = 0, viewed: Long? = null, key: String = "k$n") =
        Episode(number = n, title = "Folge $n", durationMinutes = 40, watched = watched, ratingKey = key, progressPercent = progress, lastViewedAtEpochSec = viewed)

    private fun season(n: Int, vararg eps: Episode) = Season(seasonNumber = n, title = if (n == 0) "Specials" else "Staffel $n", episodes = eps.toList())

    private fun detail(vararg seasons: Season) = SeriesDetail(show, seasons.toList())

    @Test
    fun `nextUp prefers the most recently started regular episode in any season`() {
        val d = detail(
            season(1, ep(1, watched = true, viewed = 10), ep(2, progress = 40, viewed = 20)),
            season(2, ep(1, progress = 10, viewed = 30), ep(2)),
        )
        assertEquals(NextUpEpisode(2, d.seasons[1].episodes[0]), d.nextUp())
    }

    @Test
    fun `nextUp is the first unwatched episode after the last watched one, across seasons`() {
        val d = detail(
            season(1, ep(1, watched = true, viewed = 10), ep(2, watched = true, viewed = 20)),
            season(2, ep(1), ep(2)),
        )
        assertEquals(2, d.nextUp()?.seasonNumber)
        assertEquals(1, d.nextUp()?.episode?.number)
    }

    @Test
    fun `nextUp does not depend on season order in the list or on specials`() {
        val specials = season(0, ep(1, progress = 50, viewed = 99, key = "sp1"))
        val d = detail(specials, season(2, ep(1)), season(1, ep(1, watched = true, viewed = 5), ep(2)))
        val next = d.nextUp()
        assertEquals(1, next?.seasonNumber)
        assertEquals(2, next?.episode?.number)
    }

    @Test
    fun `nextUp falls back to the first regular episode when everything is watched`() {
        val d = detail(season(0, ep(1, key = "sp")), season(1, ep(1, watched = true, viewed = 1), ep(2, watched = true, viewed = 2)))
        assertEquals(NextUpEpisode(1, d.seasons[1].episodes[0]), d.nextUp())
    }

    @Test
    fun `nextUp is empty for an empty series and for specials only`() {
        assertNull(detail().nextUp())
        assertNull(detail(season(1)).nextUp())
        assertNull(detail(season(0, ep(1), ep(2))).nextUp())
    }

    @Test
    fun `nextUp skips episodes without ratingKey`() {
        val d = detail(season(1, ep(1, key = ""), ep(2)))
        assertEquals(2, d.nextUp()?.episode?.number)
    }

    @Test
    fun `specials move to the end and keep the other order`() {
        val ordered = listOf(season(0), season(1), season(2)).withSpecialsLast()
        assertEquals(listOf(1, 2, 0), ordered.map { it.seasonNumber })
        assertEquals(listOf(1, 2), listOf(season(1), season(2)).withSpecialsLast().map { it.seasonNumber })
    }

    @Test
    fun `episode code follows the terminology`() {
        assertEquals("S01E03", formatEpisodeCode(1, 3))
        assertEquals("S12E104", formatEpisodeCode(12, 104))
        assertEquals("S00E01", formatEpisodeCode(0, 1))
        assertNull(formatEpisodeCode(null, 3))
        assertNull(formatEpisodeCode(1, 0))
        // The player keeps its own format.
        assertEquals("S01 · E03", formatSeasonEpisodeCode(1, 3))
    }

    @Test
    fun `detail action labels follow the terminology`() {
        assertEquals("Abspielen", DetailLabels.primaryAction(0))
        assertEquals("Fortsetzen", DetailLabels.primaryAction(24))
        assertEquals("S01E03 Fortsetzen", DetailLabels.primaryAction(24, "S01E03"))
        assertEquals("S01E04 Abspielen", DetailLabels.primaryAction(0, "S01E04"))
        assertEquals("noch 59\u00A0Min", DetailLabels.remaining(59))
        assertEquals("noch 1:00\u00A0h", DetailLabels.remaining(60))
        assertEquals("noch 2:07\u00A0h", DetailLabels.remaining(127))
        assertEquals("Abspielen", DetailLabels.primaryAction(100))
        assertEquals("Von Anfang", DetailLabels.FROM_START)
        assertEquals("Trailer ansehen", DetailLabels.TRAILER)
        assertEquals("Als Nächstes", DetailLabels.NEXT_UP)
        assertTrue(DetailLabels.offersFromStart(52))
        assertFalse(DetailLabels.offersFromStart(0))
    }

    @Test
    fun `progress follows viewOffset and duration`() {
        assertEquals(25, calculateProgressPercent(viewOffsetMs = 1_500_000L, durationMs = 6_000_000L))
        assertEquals(0, calculateProgressPercent(viewOffsetMs = 0L, durationMs = 6_000_000L))
        assertEquals(0, calculateProgressPercent(viewOffsetMs = 1_000L, durationMs = null))
    }

    @Test
    fun `FSK only for proven German ratings`() {
        assertEquals("FSK 12", fskLabel("de/12"))
        assertEquals("FSK 16", fskLabel("FSK 16"))
        assertEquals("FSK 0", fskLabel("fsk0"))
        assertNull(fskLabel("PG-13"))
        assertNull(fskLabel("TV-14"))
        assertNull(fskLabel("de/13"))
        assertNull(fskLabel(null))
    }
}
