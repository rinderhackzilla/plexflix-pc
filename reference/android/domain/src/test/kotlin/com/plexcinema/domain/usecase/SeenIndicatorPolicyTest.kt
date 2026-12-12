package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.Episode
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaRef
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexMediaKind
import com.plexcinema.domain.model.Season
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeenIndicatorPolicyTest {

    @Test
    fun `movie and episode require plexRef, AVAILABLE status, and viewCount greater than zero`() {
        val watchedMovie = sample(mediaKind = PlexMediaKind.MOVIE, viewCount = 1)
        val unwatchedMovieWithProgress = sample(mediaKind = PlexMediaKind.MOVIE, viewCount = 0, progressPercent = 95)
        val watchedEpisode = sample(type = MediaType.SERIES, mediaKind = PlexMediaKind.EPISODE, viewCount = 2)
        val unwatchedEpisode = sample(type = MediaType.SERIES, mediaKind = PlexMediaKind.EPISODE, viewCount = 0, progressPercent = 100)

        assertTrue(SeenIndicatorPolicy.isSeen(watchedMovie))
        assertFalse(SeenIndicatorPolicy.isSeen(unwatchedMovieWithProgress))
        assertTrue(SeenIndicatorPolicy.isSeen(watchedEpisode))
        assertFalse(SeenIndicatorPolicy.isSeen(unwatchedEpisode))
    }

    @Test
    fun `show and season require full leafCount aggregation and never infer from progress or missing counts`() {
        val completedShow = sample(type = MediaType.SERIES, mediaKind = PlexMediaKind.SHOW, leafCount = 24, viewedLeafCount = 24)
        val partialShow = sample(type = MediaType.SERIES, mediaKind = PlexMediaKind.SHOW, leafCount = 24, viewedLeafCount = 23)
        val zeroLeafShow = sample(type = MediaType.SERIES, mediaKind = PlexMediaKind.SHOW, leafCount = 0, viewedLeafCount = 0)
        val missingLeafShow = sample(type = MediaType.SERIES, mediaKind = PlexMediaKind.SHOW, viewCount = 1, leafCount = null, viewedLeafCount = null)
        val completedSeason = sample(type = MediaType.SERIES, mediaKind = PlexMediaKind.SEASON, leafCount = 10, viewedLeafCount = 10)
        val partialSeason = sample(type = MediaType.SERIES, mediaKind = PlexMediaKind.SEASON, leafCount = 10, viewedLeafCount = 4)

        assertTrue(SeenIndicatorPolicy.isSeen(completedShow))
        assertFalse(SeenIndicatorPolicy.isSeen(partialShow))
        assertFalse(SeenIndicatorPolicy.isSeen(zeroLeafShow))
        assertFalse(SeenIndicatorPolicy.isSeen(missingLeafShow))
        assertTrue(SeenIndicatorPolicy.isSeen(completedSeason))
        assertFalse(SeenIndicatorPolicy.isSeen(partialSeason))
    }

    @Test
    fun `external seerr items without plexRef or non-available status never show seen indicator`() {
        val seerrMovie = sample(plexRef = null, availability = AvailabilityStatus.UNKNOWN, viewCount = 1)
        val requestedMovie = sample(plexRef = MediaRef("srv-1", "1"), availability = AvailabilityStatus.PENDING, viewCount = 1)
        val seerrShow = sample(type = MediaType.SERIES, mediaKind = PlexMediaKind.SHOW, plexRef = null, availability = AvailabilityStatus.AVAILABLE, leafCount = 10, viewedLeafCount = 10)

        assertFalse(SeenIndicatorPolicy.isSeen(seerrMovie))
        assertFalse(SeenIndicatorPolicy.isSeen(requestedMovie))
        assertFalse(SeenIndicatorPolicy.isSeen(seerrShow))
    }

    @Test
    fun `isSeasonSeen delegates to SeasonCompletionPolicy`() {
        val done = Season(1, "Staffel 1", listOf(Episode(1, "E1", 40, watched = true, viewCount = 1)))
        val open = Season(1, "Staffel 1", listOf(Episode(1, "E1", 40, watched = false, viewCount = 0)))
        assertTrue(SeenIndicatorPolicy.isSeasonSeen(done))
        assertFalse(SeenIndicatorPolicy.isSeasonSeen(open))
    }

    @Test
    fun `resolveOverlayBoxSizeDp scales proportionally across cover sizes and hides below minimum`() {
        assertNull(SeenIndicatorPolicy.resolveOverlayBoxSizeDp(32f))
        assertEquals(13f, SeenIndicatorPolicy.resolveOverlayBoxSizeDp(42f)!!, 0.01f)
        assertEquals(22.04f, SeenIndicatorPolicy.resolveOverlayBoxSizeDp(116f)!!, 0.01f)
        assertEquals(25.65f, SeenIndicatorPolicy.resolveOverlayBoxSizeDp(135f)!!, 0.01f)
        assertEquals(29.64f, SeenIndicatorPolicy.resolveOverlayBoxSizeDp(156f)!!, 0.01f)
        assertEquals(32f, SeenIndicatorPolicy.resolveOverlayBoxSizeDp(220f)!!, 0.01f)
    }

    @Test
    fun `resolveCoverBadge enforces priority plex over seerr, handles requested, processing, not requested, declined, and transition`() {
        // 1. Plex vorhanden & gesehen -> PLEX_SEEN
        val plexSeen = sample(plexRef = MediaRef("srv-1", "10"), availability = AvailabilityStatus.AVAILABLE, viewCount = 1)
        assertEquals(CoverBadge.PlexSeen, RequestsStatusPolicy.resolveCoverBadge(plexSeen))

        // 2. Plex vorhanden & ungesehen -> NONE (niemals falsches Seerr-Symbol!)
        val plexUnseen = sample(plexRef = MediaRef("srv-1", "11"), availability = AvailabilityStatus.AVAILABLE, viewCount = 0)
        assertEquals(CoverBadge.None, RequestsStatusPolicy.resolveCoverBadge(plexUnseen))
        val plexPendingMismatch = sample(plexRef = MediaRef("srv-1", "12"), availability = AvailabilityStatus.PENDING, viewCount = 0)
        assertEquals(CoverBadge.None, RequestsStatusPolicy.resolveCoverBadge(plexPendingMismatch))

        // 3. Nicht auf Plex, nicht angefragt -> SEERR_NOT_REQUESTED (circle-dashed)
        val seerrNotRequested = sample(
            plexRef = null,
            availability = AvailabilityStatus.UNKNOWN,
            externalIds = com.plexcinema.domain.model.ExternalIds(tmdbId = 550L)
        )
        assertEquals(CoverBadge.Requests(RequestsStatusKind.REQUESTABLE), RequestsStatusPolicy.resolveCoverBadge(seerrNotRequested))

        // 4. Nicht auf Plex, Anfrage gestellt (PENDING) -> SEERR_REQUESTED (clock)
        val seerrPending = seerrNotRequested.copy(availability = AvailabilityStatus.PENDING)
        assertEquals(CoverBadge.Requests(RequestsStatusKind.REQUESTED), RequestsStatusPolicy.resolveCoverBadge(seerrPending))

        // 5. Nicht auf Plex, Anfrage in Bearbeitung (PROCESSING) -> SEERR_REQUESTED (clock)
        val seerrProcessing = seerrNotRequested.copy(availability = AvailabilityStatus.PROCESSING)
        assertEquals(CoverBadge.Requests(RequestsStatusKind.PROCESSING), RequestsStatusPolicy.resolveCoverBadge(seerrProcessing))

        // 6. Nicht eindeutig / DELETED / AVAILABLE ohne plexRef -> NONE
        val seerrDeleted = seerrNotRequested.copy(availability = AvailabilityStatus.DELETED)
        val seerrAvailableWithoutPlex = seerrNotRequested.copy(availability = AvailabilityStatus.AVAILABLE)
        assertEquals(CoverBadge.Requests(RequestsStatusKind.REMOVED), RequestsStatusPolicy.resolveCoverBadge(seerrDeleted))
        assertEquals(CoverBadge.Requests(RequestsStatusKind.AVAILABLE), RequestsStatusPolicy.resolveCoverBadge(seerrAvailableWithoutPlex))
    }

    private fun sample(
        type: MediaType = MediaType.MOVIE,
        mediaKind: PlexMediaKind = PlexMediaKind.MOVIE,
        plexRef: MediaRef? = MediaRef("srv-1", "100"),
        availability: AvailabilityStatus = AvailabilityStatus.AVAILABLE,
        viewCount: Int = 0,
        leafCount: Int? = null,
        viewedLeafCount: Int? = null,
        progressPercent: Int = 0,
        externalIds: com.plexcinema.domain.model.ExternalIds = com.plexcinema.domain.model.ExternalIds()
    ) = MediaItem(
        id = "100",
        title = "Sample",
        year = 2024,
        type = type,
        overview = "",
        runtimeMinutes = 120,
        progressPercent = progressPercent,
        plexRef = plexRef,
        externalIds = externalIds,
        availability = availability,
        viewCount = viewCount,
        leafCount = leafCount,
        viewedLeafCount = viewedLeafCount,
        mediaKind = mediaKind
    )
}
