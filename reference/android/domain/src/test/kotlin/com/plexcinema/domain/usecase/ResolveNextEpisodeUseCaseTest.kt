package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.Episode
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.Season
import com.plexcinema.domain.model.SeriesDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResolveNextEpisodeUseCaseTest {

    private fun sampleSeries(seasons: List<Season>): SeriesDetail = SeriesDetail(
        item = MediaItem(
            id = "series-100",
            title = "The Mandalorian",
            year = 2019,
            type = MediaType.SERIES,
            overview = "Series overview",
            runtimeMinutes = 40,
            backdropUrl = "https://pms/backdrop.jpg",
            logoUrl = "https://pms/logo.png",
            playableRatingKey = "series-100"
        ),
        seasons = seasons
    )

    @Test
    fun `selects immediate chronological next episode in same season`() {
        val detail = sampleSeries(
            listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 2, title = "Das Kind", durationMinutes = 32, ratingKey = "ep-102", artworkUrl = "https://pms/ep102.jpg", overview = "Overview 2"),
                        Episode(number = 1, title = "Der Mandalorianer", durationMinutes = 39, ratingKey = "ep-101")
                    )
                )
            )
        )

        val next = ResolveNextEpisodeUseCase.resolve(detail, "ep-101")

        assertEquals("ep-102", next?.ratingKey)
        assertEquals(1, next?.seasonNumber)
        assertEquals(2, next?.episodeNumber)
        assertEquals("Das Kind", next?.episodeTitle)
        assertEquals("The Mandalorian", next?.seriesTitle)
        assertEquals("https://pms/ep102.jpg", next?.artworkUrl)
        assertEquals("https://pms/ep102.jpg", next?.episodeImageUrl)
        assertEquals("Overview 2", next?.overview)
    }

    @Test
    fun `already watched next episode is still selected and NOT skipped`() {
        val detail = sampleSeries(
            listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "E01", durationMinutes = 40, watched = true, ratingKey = "ep-101"),
                        Episode(number = 2, title = "E02", durationMinutes = 40, watched = true, ratingKey = "ep-102"),
                        Episode(number = 3, title = "E03", durationMinutes = 40, watched = false, ratingKey = "ep-103")
                    )
                )
            )
        )

        val fromOne = ResolveNextEpisodeUseCase.resolve(detail, "ep-101")
        assertEquals("ep-102", fromOne?.ratingKey)

        val fromTwo = ResolveNextEpisodeUseCase.resolve(detail, "ep-102")
        assertEquals("ep-103", fromTwo?.ratingKey)
    }

    @Test
    fun `last episode of season 1 transitions to first episode of season 2`() {
        val detail = sampleSeries(
            listOf(
                Season(
                    seasonNumber = 2,
                    title = "Staffel 2",
                    episodes = listOf(
                        Episode(number = 1, title = "Der Marshal", durationMinutes = 52, watched = true, ratingKey = "ep-201")
                    )
                ),
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "E01", durationMinutes = 40, ratingKey = "ep-101"),
                        Episode(number = 8, title = "Erlösung", durationMinutes = 48, ratingKey = "ep-108")
                    )
                )
            )
        )

        val next = ResolveNextEpisodeUseCase.resolve(detail, "ep-108")

        assertEquals("ep-201", next?.ratingKey)
        assertEquals(2, next?.seasonNumber)
        assertEquals(1, next?.episodeNumber)
    }

    @Test
    fun `specials season 0 remains separate from regular season progression`() {
        val detail = sampleSeries(
            listOf(
                Season(
                    seasonNumber = 0,
                    title = "Specials",
                    episodes = listOf(
                        Episode(number = 1, title = "Special 1", durationMinutes = 20, ratingKey = "sp-01"),
                        Episode(number = 2, title = "Special 2", durationMinutes = 20, ratingKey = "sp-02")
                    )
                ),
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "E01", durationMinutes = 40, ratingKey = "ep-101")
                    )
                )
            )
        )

        // Special -> next Special
        assertEquals("sp-02", ResolveNextEpisodeUseCase.resolve(detail, "sp-01")?.ratingKey)
        // Last Special -> does NOT jump into Season 1
        assertNull(ResolveNextEpisodeUseCase.resolve(detail, "sp-02"))
        // Last episode of Season 1 -> does NOT jump into Specials
        assertNull(ResolveNextEpisodeUseCase.resolve(detail, "ep-101"))
    }

    @Test
    fun `last episode of series returns null`() {
        val detail = sampleSeries(
            listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "E01", durationMinutes = 40, ratingKey = "ep-101")
                    )
                )
            )
        )

        assertNull(ResolveNextEpisodeUseCase.resolve(detail, "ep-101"))
    }

    @Test
    fun `skips unavailable or blank-ratingKey episodes and falls back to series backdrop`() {
        val detail = sampleSeries(
            listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "E01", durationMinutes = 40, ratingKey = "ep-101"),
                        Episode(number = 2, title = "E02 missing", durationMinutes = 40, availableInPlex = false, ratingKey = "ep-102"),
                        Episode(number = 3, title = "E03 blank", durationMinutes = 40, availableInPlex = true, ratingKey = ""),
                        Episode(number = 4, title = "E04 valid", durationMinutes = 40, availableInPlex = true, ratingKey = "ep-104", artworkUrl = null)
                    )
                )
            )
        )

        val next = ResolveNextEpisodeUseCase.resolve(detail, "ep-101")
        assertEquals("ep-104", next?.ratingKey)
        assertEquals("https://pms/backdrop.jpg", next?.artworkUrl)
        // OSD-Karte: kein Backdrop-Fallback, ohne eigenes Bild nur Text
        assertNull(next?.episodeImageUrl)
    }

    @Test
    fun `unknown or blank current ratingKey returns null`() {
        val detail = sampleSeries(
            listOf(
                Season(
                    seasonNumber = 1,
                    title = "Staffel 1",
                    episodes = listOf(
                        Episode(number = 1, title = "E01", durationMinutes = 40, ratingKey = "ep-101")
                    )
                )
            )
        )

        assertNull(ResolveNextEpisodeUseCase.resolve(detail, "unknown-999"))
        assertNull(ResolveNextEpisodeUseCase.resolve(detail, ""))
    }

    private fun threeSeasons(): SeriesDetail = sampleSeries(
        listOf(
            Season(
                seasonNumber = 2,
                title = "Staffel 2",
                episodes = listOf(
                    Episode(number = 2, title = "S2E2", durationMinutes = 40, ratingKey = "ep-202"),
                    Episode(number = 1, title = "S2E1", durationMinutes = 40, ratingKey = "ep-201")
                )
            ),
            Season(
                seasonNumber = 0,
                title = "Specials",
                episodes = listOf(
                    Episode(number = 1, title = "SP1", durationMinutes = 20, ratingKey = "sp-01"),
                    Episode(number = 2, title = "SP2", durationMinutes = 20, ratingKey = "sp-02")
                )
            ),
            Season(
                seasonNumber = 1,
                title = "Staffel 1",
                episodes = listOf(
                    Episode(number = 1, title = "S1E1", durationMinutes = 40, ratingKey = "ep-101"),
                    Episode(number = 2, title = "S1E2", durationMinutes = 40, ratingKey = "ep-102", artworkUrl = "https://pms/ep102.jpg"),
                    Episode(number = 3, title = "S1E3 missing", durationMinutes = 40, availableInPlex = false, ratingKey = "ep-103")
                )
            )
        )
    )

    @Test
    fun `PLAY-007 previous episode in the same season`() {
        val prev = ResolveNextEpisodeUseCase.resolvePrevious(threeSeasons(), "ep-202")
        assertEquals("ep-201", prev?.ratingKey)
        assertEquals(2, prev?.seasonNumber)
        assertEquals(1, prev?.episodeNumber)
    }

    @Test
    fun `PLAY-007 previous episode crosses back into the last playable episode of the previous season`() {
        val prev = ResolveNextEpisodeUseCase.resolvePrevious(threeSeasons(), "ep-201")
        // S1E3 ist nicht verfügbar → S1E2
        assertEquals("ep-102", prev?.ratingKey)
        assertEquals(1, prev?.seasonNumber)
        assertEquals("https://pms/ep102.jpg", prev?.episodeImageUrl)
    }

    @Test
    fun `PLAY-007 no previous episode for the first episode, specials stay separate`() {
        val detail = threeSeasons()
        assertNull(ResolveNextEpisodeUseCase.resolvePrevious(detail, "ep-101"))
        assertEquals("sp-01", ResolveNextEpisodeUseCase.resolvePrevious(detail, "sp-02")?.ratingKey)
        assertNull(ResolveNextEpisodeUseCase.resolvePrevious(detail, "sp-01"))
        assertNull(ResolveNextEpisodeUseCase.resolvePrevious(detail, "unknown"))
        assertNull(ResolveNextEpisodeUseCase.resolvePrevious(detail, ""))
    }
}
