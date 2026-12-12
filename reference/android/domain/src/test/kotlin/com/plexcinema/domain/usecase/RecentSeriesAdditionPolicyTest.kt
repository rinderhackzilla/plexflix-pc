package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.RecentEpisodeFact
import com.plexcinema.domain.model.RecentSeasonFact
import com.plexcinema.domain.model.RecentSeriesAddition
import com.plexcinema.domain.model.RecentSeriesAdditionKind
import com.plexcinema.domain.model.RecentSeriesFacts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cases modelled on the PMS data read on 2026-12-07 (times in hours for readability). */
class RecentSeriesAdditionPolicyTest {

    private fun h(hours: Long) = 1_700_000_000L + hours * 3600L
    private fun ep(season: Int, episode: Int, at: Long) = RecentEpisodeFact(season, episode, at)
    private fun season(number: Int, at: Long?, count: Int?) = RecentSeasonFact(number, at, count)

    @Test
    fun `whole show in one drop is a new series`() {
        // „In 80 Tagen um die Welt“: one season, 8 episodes, all at the same time.
        val facts = RecentSeriesFacts(
            seasons = listOf(season(1, h(100), 8)),
            recentEpisodes = (1..8).map { ep(1, it, h(100)) }
        )
        val result = RecentSeriesAdditionPolicy.classify(facts)
        assertEquals(RecentSeriesAdditionKind.NEW_SERIES, result?.kind)
        assertEquals("Neue Serie", RecentSeriesAdditionLabels.label(result!!))
        assertEquals("1 Staffel", RecentSeriesAdditionLabels.detail(result))
    }

    @Test
    fun `a complete new season of a known show is a new season`() {
        // „Cyberpunk: Edgerunners“ S2: season created with E1, E2–E10 two hours later; S1 is old.
        val facts = RecentSeriesFacts(
            seasons = listOf(season(1, h(0), 10), season(2, h(500), 10)),
            recentEpisodes = listOf(ep(2, 1, h(500))) + (2..10).map { ep(2, it, h(502)) }
        )
        val result = RecentSeriesAdditionPolicy.classify(facts)
        assertEquals(RecentSeriesAddition(RecentSeriesAdditionKind.NEW_SEASON, listOf(2)), result)
        assertEquals("Staffel 2", RecentSeriesAdditionLabels.detail(result!!))
    }

    @Test
    fun `two complete new seasons are several seasons`() {
        val facts = RecentSeriesFacts(
            seasons = listOf(season(1, h(0), 6), season(2, h(300), 8), season(3, h(300), 8)),
            recentEpisodes = (1..8).map { ep(2, it, h(300)) } + (1..8).map { ep(3, it, h(301)) }
        )
        val result = RecentSeriesAdditionPolicy.classify(facts)!!
        assertEquals(RecentSeriesAdditionKind.NEW_SEASONS, result.kind)
        assertEquals("Neue Staffeln", RecentSeriesAdditionLabels.label(result))
        assertEquals("Staffel 2–3", RecentSeriesAdditionLabels.detail(result))
    }

    @Test
    fun `episodes in an existing season are new episodes, never a season`() {
        // „Percy Jackson“ S3: season existed since an earlier drop, E5 and E6 arrive now.
        val facts = RecentSeriesFacts(
            seasons = listOf(season(2, h(0), 8), season(3, h(200), 6)),
            recentEpisodes = listOf(ep(3, 3, h(368)), ep(3, 4, h(368)), ep(3, 5, h(536)), ep(3, 6, h(536)))
        )
        val result = RecentSeriesAdditionPolicy.classify(facts)!!
        assertEquals(RecentSeriesAdditionKind.NEW_EPISODES, result.kind)
        assertEquals(listOf(3 to 5, 3 to 6), result.episodes)
        assertEquals("Neue Episoden", RecentSeriesAdditionLabels.label(result))
        assertEquals("S3 E5–6", RecentSeriesAdditionLabels.detail(result))
    }

    @Test
    fun `a single weekly episode reads as one new episode`() {
        val facts = RecentSeriesFacts(
            seasons = listOf(season(6, h(0), 12)),
            recentEpisodes = listOf(ep(6, 11, h(400)), ep(6, 12, h(568)))
        )
        val result = RecentSeriesAdditionPolicy.classify(facts)!!
        assertEquals("Neue Episode", RecentSeriesAdditionLabels.label(result))
        assertEquals("S6 E12", RecentSeriesAdditionLabels.detail(result))
    }

    @Test
    fun `a season premiere with one episode is an episode without Seerr`() {
        // „Ranma ½“ S3E1: the season is new in Plex but holds one episode.
        val facts = RecentSeriesFacts(
            seasons = listOf(season(1, h(0), 12), season(3, h(900), 1)),
            recentEpisodes = listOf(ep(3, 1, h(900)))
        )
        assertEquals(RecentSeriesAdditionKind.NEW_EPISODES, RecentSeriesAdditionPolicy.classify(facts)?.kind)
    }

    @Test
    fun `a premiere double episode is not a season when TMDB knows more episodes`() {
        val facts = RecentSeriesFacts(
            seasons = listOf(season(2, h(0), 8), season(3, h(900), 2)),
            recentEpisodes = listOf(ep(3, 1, h(900)), ep(3, 2, h(900))),
            showTmdbId = 42L
        )
        assertTrue(RecentSeriesAdditionPolicy.needsEpisodeCountCheck(facts))
        assertEquals(RecentSeriesAdditionKind.NEW_SEASON, RecentSeriesAdditionPolicy.classify(facts)?.kind)
        val verified = RecentSeriesAdditionPolicy.classify(facts, expectedEpisodeCounts = mapOf(2 to 8, 3 to 8))!!
        assertEquals(RecentSeriesAdditionKind.NEW_EPISODES, verified.kind)
        assertEquals("S3 E1–2", RecentSeriesAdditionLabels.detail(verified))
        val complete = RecentSeriesAdditionPolicy.classify(facts, expectedEpisodeCounts = mapOf(3 to 2))
        assertEquals(RecentSeriesAdditionKind.NEW_SEASON, complete?.kind)
    }

    @Test
    fun `verifyNewSeasons downgrades with Seerr and keeps Plex result without it`() = runBlocking {
        val facts = RecentSeriesFacts(
            seasons = listOf(season(1, h(0), 8), season(2, h(900), 3)),
            recentEpisodes = (1..3).map { ep(2, it, h(900)) },
            showTmdbId = 7L
        )
        val item = MediaItem(
            id = "1", title = "Serie", year = null, type = MediaType.SERIES, overview = "", runtimeMinutes = null,
            recentSeriesFacts = facts, recentSeriesAddition = RecentSeriesAdditionPolicy.classify(facts)
        )
        val movie = MediaItem(id = "2", title = "Film", year = 2020, type = MediaType.MOVIE, overview = "", runtimeMinutes = null)

        val withSeerr = RecentSeriesAdditionPolicy.verifyNewSeasons(listOf(item, movie)) { mapOf(1 to 8, 2 to 10) }
        assertEquals(RecentSeriesAdditionKind.NEW_EPISODES, withSeerr[0].recentSeriesAddition?.kind)
        assertNull(withSeerr[1].recentSeriesAddition)

        val withoutSeerr = RecentSeriesAdditionPolicy.verifyNewSeasons(listOf(item)) { null }
        assertEquals(RecentSeriesAdditionKind.NEW_SEASON, withoutSeerr[0].recentSeriesAddition?.kind)
    }

    @Test
    fun `no season data or no episodes gives no label`() {
        assertNull(RecentSeriesAdditionPolicy.classify(RecentSeriesFacts(emptyList(), listOf(ep(1, 1, h(1))))))
        assertNull(RecentSeriesAdditionPolicy.classify(RecentSeriesFacts(listOf(season(1, h(1), 3)), emptyList())))
        assertFalse(RecentSeriesAdditionPolicy.needsEpisodeCountCheck(null))
    }

    @Test
    fun `episodes from several seasons are counted`() {
        val result = RecentSeriesAddition(RecentSeriesAdditionKind.NEW_EPISODES, listOf(1, 2), listOf(1 to 9, 2 to 1))
        assertEquals("2 Episoden", RecentSeriesAdditionLabels.detail(result))
        val gap = RecentSeriesAddition(RecentSeriesAdditionKind.NEW_EPISODES, listOf(4), listOf(4 to 2, 4 to 5, 4 to 6))
        assertEquals("S4 · 3 Episoden", RecentSeriesAdditionLabels.detail(gap))
    }
}
