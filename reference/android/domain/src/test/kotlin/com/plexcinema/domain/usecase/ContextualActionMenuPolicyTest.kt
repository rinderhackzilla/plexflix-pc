package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.Episode
import com.plexcinema.domain.model.EpisodeContext
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaRef
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexMediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextualActionMenuPolicyTest {

    private fun movieTarget(ratingKey: String = "101", watched: Boolean = false, inPlex: Boolean = true) =
        ContextualMediaTarget(
            title = "Whalefall",
            kind = PlexMediaKind.MOVIE,
            actionRatingKey = ratingKey,
            isWatched = watched,
            availableInPlex = inPlex
        )

    private fun episodeTarget(
        epKey: String = "5001",
        seriesKey: String = "500",
        seasonNumber: Int? = 2,
        watched: Boolean = false
    ) = ContextualMediaTarget(
        title = "Pilot",
        kind = PlexMediaKind.EPISODE,
        actionRatingKey = epKey,
        seriesRatingKey = seriesKey,
        seasonNumber = seasonNumber,
        isWatched = watched,
        availableInPlex = true
    )

    @Test
    fun `movie in continue watching unwatched shows remove and mark watched`() {
        val actions = ContextualActionMenuPolicy.resolveActions(
            target = movieTarget(ratingKey = "101", watched = false),
            continueWatchingKeys = setOf("101")
        )
        assertEquals(
            listOf(
                ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING,
                ContextualMediaAction.MARK_WATCHED
            ),
            actions
        )
    }

    @Test
    fun `movie in continue watching watched shows remove and mark unwatched`() {
        val actions = ContextualActionMenuPolicy.resolveActions(
            target = movieTarget(ratingKey = "101", watched = true),
            continueWatchingKeys = setOf("101")
        )
        assertEquals(
            listOf(
                ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING,
                ContextualMediaAction.MARK_UNWATCHED
            ),
            actions
        )
    }

    @Test
    fun `movie outside continue watching unwatched shows only mark watched`() {
        val actions = ContextualActionMenuPolicy.resolveActions(
            target = movieTarget(ratingKey = "101", watched = false),
            continueWatchingKeys = setOf("999")
        )
        assertEquals(listOf(ContextualMediaAction.MARK_WATCHED), actions)
    }

    @Test
    fun `movie outside continue watching watched shows only mark unwatched`() {
        val actions = ContextualActionMenuPolicy.resolveActions(
            target = movieTarget(ratingKey = "101", watched = true),
            continueWatchingKeys = emptySet()
        )
        assertEquals(listOf(ContextualMediaAction.MARK_UNWATCHED), actions)
    }

    @Test
    fun `episode in continue watching unwatched shows all four relevant actions`() {
        val actions = ContextualActionMenuPolicy.resolveActions(
            target = episodeTarget(epKey = "5001", seriesKey = "500", seasonNumber = 2, watched = false),
            continueWatchingKeys = setOf("5001")
        )
        assertEquals(
            listOf(
                ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING,
                ContextualMediaAction.GO_TO_SERIES,
                ContextualMediaAction.GO_TO_SEASON,
                ContextualMediaAction.MARK_WATCHED
            ),
            actions
        )
    }

    @Test
    fun `episode in continue watching watched shows remove series season and mark unwatched`() {
        val actions = ContextualActionMenuPolicy.resolveActions(
            target = episodeTarget(epKey = "5001", seriesKey = "500", seasonNumber = 2, watched = true),
            continueWatchingKeys = setOf("5001")
        )
        assertEquals(
            listOf(
                ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING,
                ContextualMediaAction.GO_TO_SERIES,
                ContextualMediaAction.GO_TO_SEASON,
                ContextualMediaAction.MARK_UNWATCHED
            ),
            actions
        )
    }

    @Test
    fun `episode outside continue watching unwatched shows series season and mark watched`() {
        val actions = ContextualActionMenuPolicy.resolveActions(
            target = episodeTarget(epKey = "5001", seriesKey = "500", seasonNumber = 2, watched = false),
            continueWatchingKeys = emptySet()
        )
        assertEquals(
            listOf(
                ContextualMediaAction.GO_TO_SERIES,
                ContextualMediaAction.GO_TO_SEASON,
                ContextualMediaAction.MARK_WATCHED
            ),
            actions
        )
    }

    @Test
    fun `episode outside continue watching watched shows series season and mark unwatched`() {
        val actions = ContextualActionMenuPolicy.resolveActions(
            target = episodeTarget(epKey = "5001", seriesKey = "500", seasonNumber = 2, watched = true),
            continueWatchingKeys = emptySet()
        )
        assertEquals(
            listOf(
                ContextualMediaAction.GO_TO_SERIES,
                ContextualMediaAction.GO_TO_SEASON,
                ContextualMediaAction.MARK_UNWATCHED
            ),
            actions
        )
    }

    @Test
    fun `whole show and season never open contextual menu`() {
        val showActions = ContextualActionMenuPolicy.resolveActions(
            target = ContextualMediaTarget(
                title = "After Life",
                kind = PlexMediaKind.SHOW,
                actionRatingKey = "500",
                isWatched = false
            ),
            continueWatchingKeys = setOf("500")
        )
        val seasonActions = ContextualActionMenuPolicy.resolveActions(
            target = ContextualMediaTarget(
                title = "Staffel 1",
                kind = PlexMediaKind.SEASON,
                actionRatingKey = "501",
                isWatched = false
            ),
            continueWatchingKeys = setOf("501")
        )
        assertTrue(showActions.isEmpty())
        assertTrue(seasonActions.isEmpty())
    }

    @Test
    fun `series detail screen hides go to series and go to season when already in same season`() {
        val inCwActions = ContextualActionMenuPolicy.resolveActions(
            target = episodeTarget(epKey = "5001", seriesKey = "500", seasonNumber = 2, watched = false),
            continueWatchingKeys = setOf("5001"),
            screenContext = ContextualMenuScreenContext(currentSeriesId = "500", currentSeasonNumber = 2)
        )
        assertEquals(
            listOf(
                ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING,
                ContextualMediaAction.MARK_WATCHED
            ),
            inCwActions
        )

        val notInCwActions = ContextualActionMenuPolicy.resolveActions(
            target = episodeTarget(epKey = "5001", seriesKey = "500", seasonNumber = 2, watched = true),
            continueWatchingKeys = emptySet(),
            screenContext = ContextualMenuScreenContext(currentSeriesId = "500", currentSeasonNumber = 2)
        )
        assertEquals(listOf(ContextualMediaAction.MARK_UNWATCHED), notInCwActions)
    }

    @Test
    fun `series detail screen keeps go to season if episode belongs to different season`() {
        val actions = ContextualActionMenuPolicy.resolveActions(
            target = episodeTarget(epKey = "5001", seriesKey = "500", seasonNumber = 3, watched = false),
            continueWatchingKeys = emptySet(),
            screenContext = ContextualMenuScreenContext(currentSeriesId = "500", currentSeasonNumber = 2)
        )
        assertEquals(
            listOf(
                ContextualMediaAction.GO_TO_SEASON,
                ContextualMediaAction.MARK_WATCHED
            ),
            actions
        )
    }

    @Test
    fun `external seerr item never opens contextual menu`() {
        val actions = ContextualActionMenuPolicy.resolveActions(
            target = movieTarget(ratingKey = "tmdb-123", watched = false, inPlex = false),
            continueWatchingKeys = setOf("tmdb-123")
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun `targetFromMediaItem preserves episode ratingKey and series navigation context`() {
        val cwEpisode = MediaItem(
            id = "500",
            title = "After Life",
            year = 2019,
            type = MediaType.SERIES,
            overview = "",
            runtimeMinutes = 30,
            progressPercent = 45,
            plexRef = MediaRef("srv", "500"),
            availability = AvailabilityStatus.AVAILABLE,
            playableRatingKey = "5001",
            viewCount = 0,
            mediaKind = PlexMediaKind.EPISODE,
            episodeContext = EpisodeContext(
                episodeRatingKey = "5001",
                seriesRatingKey = "500",
                seasonRatingKey = "501",
                seasonNumber = 2,
                episodeNumber = 4
            )
        )
        val target = ContextualActionMenuPolicy.targetFromMediaItem(cwEpisode)
        assertEquals(PlexMediaKind.EPISODE, target.kind)
        assertEquals("5001", target.actionRatingKey)
        assertEquals("500", target.seriesRatingKey)
        assertEquals(2, target.seasonNumber)
        assertEquals(false, target.isWatched)
        assertEquals(true, target.availableInPlex)
    }

    @Test
    fun `targetFromEpisode uses provably watched status`() {
        val ep = Episode(
            number = 3,
            title = "Folge 3",
            durationMinutes = 42,
            watched = true,
            viewCount = 2,
            availableInPlex = true,
            ratingKey = "8803"
        )
        val target = ContextualActionMenuPolicy.targetFromEpisode(
            episode = ep,
            seriesId = "8800",
            seriesTitle = "Dark",
            seasonNumber = 1
        )
        assertEquals(PlexMediaKind.EPISODE, target.kind)
        assertEquals("8803", target.actionRatingKey)
        assertEquals("8800", target.seriesRatingKey)
        assertEquals(1, target.seasonNumber)
        assertEquals(true, target.isWatched)
    }
}
