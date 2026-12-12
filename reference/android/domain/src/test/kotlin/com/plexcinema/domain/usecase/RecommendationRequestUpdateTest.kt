package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class RecommendationRequestUpdateTest {

    private fun rec(tmdbId: Long, type: MediaType, status: AvailabilityStatus) = RecommendationItem(
        item = MediaItem(id = "seerr:$tmdbId", title = "T$tmdbId", type = type, year = null, overview = "", runtimeMinutes = null, externalIds = ExternalIds(tmdbId = tmdbId), availability = status),
        availableInPlex = false,
        availabilityStatus = status,
        score = 0.0,
        reason = "",
        signalBasis = SignalBasis.GENERAL_DISCOVERY
    )

    @Test
    fun `a requested title changes its card, nothing else does`() {
        val result = PersonalRecommendationsResult(
            groups = listOf(
                RecommendationGroup(
                    id = "g", titleDe = "", subtitleDe = "", kind = RecommendationGroupKind.EXTERNAL_DISCOVERY,
                    signalBasis = SignalBasis.GENERAL_DISCOVERY,
                    items = listOf(
                        rec(1, MediaType.MOVIE, AvailabilityStatus.UNKNOWN),
                        rec(1, MediaType.SERIES, AvailabilityStatus.UNKNOWN), // TMDB ids overlap between types
                        rec(2, MediaType.MOVIE, AvailabilityStatus.AVAILABLE),
                    )
                )
            )
        )
        val sent = mapOf(
            (MediaType.MOVIE to 1L) to AvailabilityStatus.PENDING,
            (MediaType.MOVIE to 2L) to AvailabilityStatus.PENDING,
        )

        val items = result.withRequests(sent).groups.single().items

        assertEquals(
            listOf(AvailabilityStatus.PENDING, AvailabilityStatus.UNKNOWN, AvailabilityStatus.AVAILABLE),
            items.map { it.availabilityStatus }
        )
        assertEquals(AvailabilityStatus.PENDING, items.first().item.availability)
    }
}
