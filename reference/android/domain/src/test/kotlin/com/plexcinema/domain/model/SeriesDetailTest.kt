package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesDetailTest {

    private val sampleShow = MediaItem(
        id = "600",
        title = "Severance",
        year = 2022,
        type = MediaType.SERIES,
        overview = "",
        runtimeMinutes = 50
    )

    @Test
    fun `selects next unwatched episode in active season`() {
        val detail = SeriesDetail(
            item = sampleShow,
            seasons = listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "E1", durationMinutes = 50, watched = true, ratingKey = "601"),
                        Episode(number = 2, title = "E2", durationMinutes = 50, watched = false, ratingKey = "602")
                    )
                ),
                Season(
                    seasonNumber = 2,
                    title = "Staffel 2",
                    episodes = listOf(
                        Episode(number = 1, title = "S2E1", durationMinutes = 50, watched = true, ratingKey = "701"),
                        Episode(number = 2, title = "S2E2", durationMinutes = 50, watched = false, ratingKey = "702")
                    )
                )
            )
        )

        assertEquals("602", detail.resolveHeroEpisodeRatingKey(activeSeasonIndex = 0))
        assertEquals("702", detail.resolveHeroEpisodeRatingKey(activeSeasonIndex = 1))
    }

    @Test
    fun `falls back to first episode of first season when active season is fully watched`() {
        val detail = SeriesDetail(
            item = sampleShow,
            seasons = listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "E1", durationMinutes = 50, watched = true, ratingKey = "601"),
                        Episode(number = 2, title = "E2", durationMinutes = 50, watched = true, ratingKey = "602")
                    )
                ),
                Season(
                    seasonNumber = 2,
                    title = "Staffel 2",
                    episodes = listOf(
                        Episode(number = 1, title = "S2E1", durationMinutes = 50, watched = true, ratingKey = "701")
                    )
                )
            )
        )

        assertEquals("601", detail.resolveHeroEpisodeRatingKey(activeSeasonIndex = 1))
    }

    @Test
    fun `ignores episodes with blank ratingKey and returns null when no valid ratingKey exists`() {
        val detailWithBlank = SeriesDetail(
            item = sampleShow,
            seasons = listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "Missing Key", durationMinutes = 50, watched = false, ratingKey = ""),
                        Episode(number = 2, title = "Valid Key", durationMinutes = 50, watched = false, ratingKey = "602")
                    )
                )
            )
        )
        assertEquals("602", detailWithBlank.resolveHeroEpisodeRatingKey(activeSeasonIndex = 0))

        val detailNoneValid = SeriesDetail(
            item = sampleShow,
            seasons = listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "Empty", durationMinutes = 50, watched = false, ratingKey = "   ")
                    )
                )
            )
        )
        assertNull(detailNoneValid.resolveHeroEpisodeRatingKey(activeSeasonIndex = 0))
    }

    @Test
    fun `prefers in-progress episode over earlier unwatched episodes and selects its season by default`() {
        val detail = SeriesDetail(
            item = sampleShow.copy(id = "13000", title = "Dragon Ball Z Kai"),
            seasons = listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "E1", durationMinutes = 24, watched = false, ratingKey = "13272", progressPercent = 0),
                        Episode(number = 100, title = "Episode 100", durationMinutes = 24, watched = false, ratingKey = "13371", progressPercent = 13, viewOffsetMs = 188_321L, lastViewedAtEpochSec = 1_764_440_000L)
                    )
                ),
                Season(
                    seasonNumber = 2,
                    title = "Staffel 2",
                    episodes = listOf(
                        Episode(number = 1, title = "S2E1", durationMinutes = 24, watched = false, ratingKey = "13500", progressPercent = 42, viewOffsetMs = 604_800L, lastViewedAtEpochSec = 1_764_450_000L)
                    )
                )
            )
        )

        assertEquals(1, detail.resolveDefaultSeasonIndex())
        assertEquals("13371", detail.resolveHeroEpisodeRatingKey(activeSeasonIndex = 0))
        assertEquals(13, detail.resolveHeroEpisode(activeSeasonIndex = 0)?.progressPercent)
        assertEquals("13500", detail.resolveHeroEpisodeRatingKey(activeSeasonIndex = 1))
        assertEquals(42, detail.resolveHeroEpisode(activeSeasonIndex = 1)?.progressPercent)
    }

    @Test
    fun `calculateProgressPercent produces identical percentage for valid offset and duration`() {
        assertEquals(0, calculateProgressPercent(0L, 1_440_000L))
        assertEquals(0, calculateProgressPercent(100_000L, 0L))
        assertEquals(13, calculateProgressPercent(188_321L, 1_440_000L))
        assertEquals(50, calculateProgressPercent(720_000L, 1_440_000L))
        assertEquals(1, calculateProgressPercent(1_000L, 1_440_000L))
        assertEquals(99, calculateProgressPercent(1_439_000L, 1_440_000L))
    }

    @Test
    fun `formatSeasonEpisodeCode formats leading zeros and multi-digit numbers`() {
        assertEquals("S01 · E01", formatSeasonEpisodeCode(1, 1))
        assertEquals("S02 · E04", formatSeasonEpisodeCode(2, 4))
        assertEquals("S12 · E105", formatSeasonEpisodeCode(12, 105))
    }

    @Test
    fun `formatSeasonEpisodeCode rejects missing, zero, and negative values`() {
        assertNull(formatSeasonEpisodeCode(null, 4))
        assertNull(formatSeasonEpisodeCode(2, null))
        assertNull(formatSeasonEpisodeCode(null, null))
        assertNull(formatSeasonEpisodeCode(0, 1))
        assertNull(formatSeasonEpisodeCode(1, 0))
        assertNull(formatSeasonEpisodeCode(-1, 3))
        assertNull(formatSeasonEpisodeCode(2, -5))
    }

    @Test
    fun `formatContinueWatchingCta formats series with episode code, movies without, and safe fallback`() {
        assertEquals(
            "S02 · E04 – Fortsetzen (14%)",
            formatContinueWatchingCta(MediaType.SERIES, progressPercent = 14, seasonNumber = 2, episodeNumber = 4)
        )
        assertEquals(
            "S12 · E105 – Fortsetzen (88%)",
            formatContinueWatchingCta(MediaType.SERIES, progressPercent = 88, seasonNumber = 12, episodeNumber = 105)
        )
        assertEquals(
            "Fortsetzen (14%)",
            formatContinueWatchingCta(MediaType.SERIES, progressPercent = 14, seasonNumber = null, episodeNumber = 4)
        )
        assertEquals(
            "Fortsetzen (14%)",
            formatContinueWatchingCta(MediaType.SERIES, progressPercent = 14, seasonNumber = 2, episodeNumber = -1)
        )
        assertEquals(
            "Episode abspielen",
            formatContinueWatchingCta(MediaType.SERIES, progressPercent = 0, seasonNumber = 2, episodeNumber = 4)
        )

        // Movies never display season/episode labeling
        assertEquals(
            "Fortsetzen (47%)",
            formatContinueWatchingCta(MediaType.MOVIE, progressPercent = 47, seasonNumber = 2, episodeNumber = 4)
        )
        assertEquals(
            "Abspielen",
            formatContinueWatchingCta(MediaType.MOVIE, progressPercent = 0)
        )
    }

    @Test
    fun `resolveHeroSeasonNumber returns exact season even on cross-season fallback`() {
        val detail = SeriesDetail(
            item = sampleShow,
            seasons = listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "S1E1", durationMinutes = 40, watched = true, ratingKey = "101")
                    )
                ),
                Season(
                    seasonNumber = 2,
                    title = "Staffel 2",
                    episodes = listOf(
                        Episode(number = 4, title = "S2E4", durationMinutes = 40, watched = false, ratingKey = "204", progressPercent = 35)
                    )
                )
            )
        )
        // Active season 0 is fully watched, so resolveHeroEpisode falls back to season 2 episode 4
        assertEquals(2, detail.resolveHeroSeasonNumber(activeSeasonIndex = 0))
    }
}
