package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeRowPolicyTest {

    private fun group(id: String, kind: RecommendationGroupKind, empty: Boolean = false) = RecommendationGroup(
        id = id,
        titleDe = id,
        subtitleDe = "",
        kind = kind,
        signalBasis = SignalBasis.values().first(),
        items = if (empty) emptyList() else listOf(
            RecommendationItem(
                item = MediaItem(id = "$id-1", title = "T", year = null, type = MediaType.MOVIE, overview = "", runtimeMinutes = null),
                availableInPlex = true,
                availabilityStatus = AvailabilityStatus.AVAILABLE,
                score = 1.0,
                reason = "",
                signalBasis = SignalBasis.values().first()
            )
        )
    )

    @Test
    fun `rows follow Joe's order with the rest after recently added`() {
        val groups = listOf(
            group("similar", RecommendationGroupKind.SIMILAR_TO_RECENT),
            group("discover", RecommendationGroupKind.EXTERNAL_DISCOVERY),
            group("genres", RecommendationGroupKind.FAVORITE_GENRES),
            group("foryou", RecommendationGroupKind.PERSONALIZED_FOR_YOU),
            group("empty", RecommendationGroupKind.GENERAL_TRENDING, empty = true)
        )
        assertEquals(
            listOf("continue_watching", "foryou", "discover", "recently_added", "similar", "genres"),
            HomeRowPolicy.rowOrder(hasContinueWatching = true, groups = groups, hasDiscoverFallback = true, hasRecentlyAdded = true)
        )
    }

    @Test
    fun `discover fallback row only without any group`() {
        assertEquals(
            listOf("discover_for_you", "recently_added"),
            HomeRowPolicy.rowOrder(hasContinueWatching = false, groups = emptyList(), hasDiscoverFallback = true, hasRecentlyAdded = true)
        )
    }

    @Test
    fun `card buttons by row and request state`() {
        val foryou = RecommendationGroupKind.PERSONALIZED_FOR_YOU
        val discover = RecommendationGroupKind.EXTERNAL_DISCOVERY
        assertEquals(HomeCardAction.DETAILS, HomeRowPolicy.actionFor(foryou, true, AvailabilityStatus.AVAILABLE))
        assertEquals(HomeCardAction.DETAILS, HomeRowPolicy.actionFor(discover, true, AvailabilityStatus.UNKNOWN))
        assertEquals(HomeCardAction.REQUEST, HomeRowPolicy.actionFor(discover, false, AvailabilityStatus.UNKNOWN))
        assertEquals(HomeCardAction.REQUESTED, HomeRowPolicy.actionFor(discover, false, AvailabilityStatus.PENDING))
        assertNull(HomeRowPolicy.actionFor(RecommendationGroupKind.SIMILAR_TO_RECENT, true, AvailabilityStatus.AVAILABLE))
    }

    @Test
    fun `a row is entered at the card focused last`() {
        val visible = listOf("a" to 0, "b" to 300, "c" to 600)
        assertEquals("c", HomeRowPolicy.entryCard(lastCard = "c", visible = visible))
    }

    @Test
    fun `first visit enters at the first card on the raster edge`() {
        // "a" is scrolled into the left margin, so "b" is the first card of the row on screen.
        assertEquals("b", HomeRowPolicy.entryCard(lastCard = null, visible = listOf("a" to -88, "b" to 0, "c" to 300)))
    }

    @Test
    fun `a remembered card that left the row falls back to the first card`() {
        assertEquals("a", HomeRowPolicy.entryCard(lastCard = "gone", visible = listOf("a" to 0, "b" to 300)))
        assertNull(HomeRowPolicy.entryCard(lastCard = "gone", visible = emptyList()))
    }
}
