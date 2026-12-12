package com.plexcinema.features.discover

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.UnifiedSearchItem
import com.plexcinema.domain.model.UnifiedSearchSource
import com.plexcinema.domain.usecase.RequestsStatusKind
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchResultSectionsTest {

    @Test
    fun `searchResultSections separates plex, requestable, and pending or processing items by media type`() {
        val items = listOf(
            UnifiedSearchItem(
                item = sampleItem("plex-m", "Der Wüstenplanet", MediaType.MOVIE, AvailabilityStatus.AVAILABLE),
                source = UnifiedSearchSource.PLEX,
                availableInPlex = true,
                canRequest = false
            ),
            UnifiedSearchItem(
                item = sampleItem("plex-s", "Dune: Prophecy", MediaType.SERIES, AvailabilityStatus.AVAILABLE),
                source = UnifiedSearchSource.PLEX,
                availableInPlex = true,
                canRequest = false
            ),
            UnifiedSearchItem(
                item = sampleItem("req-m", "Planet Dune", MediaType.MOVIE, AvailabilityStatus.UNKNOWN),
                source = UnifiedSearchSource.SEERR,
                availableInPlex = false,
                canRequest = true
            ),
            UnifiedSearchItem(
                item = sampleItem("req-s", "Children of Dune", MediaType.SERIES, AvailabilityStatus.UNKNOWN),
                source = UnifiedSearchSource.SEERR,
                availableInPlex = false,
                canRequest = true
            ),
            UnifiedSearchItem(
                item = sampleItem("pend-m", "Dune: Part Three", MediaType.MOVIE, AvailabilityStatus.PENDING),
                source = UnifiedSearchSource.SEERR,
                availableInPlex = false,
                canRequest = false
            ),
            UnifiedSearchItem(
                item = sampleItem("proc-s", "Dune Series Processing", MediaType.SERIES, AvailabilityStatus.PROCESSING),
                source = UnifiedSearchSource.SEERR,
                availableInPlex = false,
                canRequest = false
            )
        )

        val sections = searchResultSections(items)

        assertEquals(
            listOf(
                "plex_movies",
                "plex_series",
                "request_movies",
                "request_series",
                "pending_movies",
                "pending_series"
            ),
            sections.map { it.key }
        )
        assertEquals(listOf("plex-m"), sections[0].items.map { it.item.id })
        assertEquals(listOf("plex-s"), sections[1].items.map { it.item.id })
        assertEquals(listOf("req-m"), sections[2].items.map { it.item.id })
        assertEquals(listOf("req-s"), sections[3].items.map { it.item.id })
        assertEquals(listOf("pend-m"), sections[4].items.map { it.item.id })
        assertEquals(listOf("proc-s"), sections[5].items.map { it.item.id })
    }

    @Test
    fun `resolveSearchSplitPaneState distinguishes idle, loading, error, empty, and results`() {
        assertEquals(SearchSplitPaneState.IDLE, resolveSearchSplitPaneState("", false, null, 0))
        assertEquals(SearchSplitPaneState.IDLE, resolveSearchSplitPaneState("a", false, null, 0))
        assertEquals(SearchSplitPaneState.LOADING, resolveSearchSplitPaneState("du", true, null, 0))
        assertEquals(SearchSplitPaneState.ERROR, resolveSearchSplitPaneState("du", false, "Netzwerkfehler", 0))
        assertEquals(SearchSplitPaneState.EMPTY, resolveSearchSplitPaneState("zzzz", false, null, 0))
        assertEquals(SearchSplitPaneState.RESULTS, resolveSearchSplitPaneState("dune", false, null, 2))
    }

    @Test
    fun `validateSeerrRequest blocks plex items, duplicates, active requests, and invalid tmdbId`() {
        val validSeerr = sampleItem("seerr:550", "Fight Club", MediaType.MOVIE, AvailabilityStatus.UNKNOWN)
        assertEquals(null, validateSeerrRequest(validSeerr, availableInPlex = false, inFlightKeys = emptySet()))

        // Duplicate in-flight request blocked
        val dup = validateSeerrRequest(validSeerr, availableInPlex = false, inFlightKeys = setOf("MOVIE:123"))
        assertEquals(true, dup?.isInFlightDuplicate)

        // Already available on Plex blocked
        val plexItem = validSeerr.copy(plexRef = com.plexcinema.domain.model.MediaRef("srv-1", "10"), availability = AvailabilityStatus.AVAILABLE)
        assertEquals(false, validateSeerrRequest(plexItem, availableInPlex = true, inFlightKeys = emptySet()) == null)

        // Already pending / processing blocked
        assertEquals(false, validateSeerrRequest(validSeerr.copy(availability = AvailabilityStatus.PENDING), false, emptySet()) == null)
        assertEquals(false, validateSeerrRequest(validSeerr.copy(availability = AvailabilityStatus.PROCESSING), false, emptySet()) == null)

        // Missing TMDB ID blocked
        val noTmdb = validSeerr.copy(externalIds = ExternalIds(tmdbId = null))
        assertEquals(false, validateSeerrRequest(noTmdb, false, emptySet()) == null)
    }

    @Test
    fun `in-place availability updates switch seerr overlay from circle-dashed to clock without touching plex items`() {
        val plexItem = sampleItem("plex-1", "Dune", MediaType.MOVIE, AvailabilityStatus.AVAILABLE)
            .copy(plexRef = com.plexcinema.domain.model.MediaRef("srv-1", "1"))
        val seerrMovie = sampleItem("seerr:550", "Dune: Part Three", MediaType.MOVIE, AvailabilityStatus.UNKNOWN)
            .copy(externalIds = ExternalIds(tmdbId = 550L))
        val seerrSeries = sampleItem("seerr:900", "Dune: Messiah Series", MediaType.SERIES, AvailabilityStatus.UNKNOWN)
            .copy(externalIds = ExternalIds(tmdbId = 900L))

        val initialSearch = com.plexcinema.domain.model.UnifiedSearchResult(
            plexMatches = listOf(plexItem),
            seerrMatches = listOf(seerrMovie, seerrSeries),
            combinedMatches = listOf(
                UnifiedSearchItem(plexItem, UnifiedSearchSource.PLEX, availableInPlex = true, canRequest = false),
                UnifiedSearchItem(seerrMovie, UnifiedSearchSource.SEERR, availableInPlex = false, canRequest = true),
                UnifiedSearchItem(seerrSeries, UnifiedSearchSource.SEERR, availableInPlex = false, canRequest = true)
            )
        )

        val updatedSearch = applyAvailabilityToSearchResult(initialSearch, 550L, MediaType.MOVIE, AvailabilityStatus.PENDING)
        val updatedMovieEntry = updatedSearch.combinedMatches.first { it.item.id == "seerr:550" }
        assertEquals(AvailabilityStatus.PENDING, updatedMovieEntry.item.availability)
        assertEquals(false, updatedMovieEntry.canRequest)
        assertEquals(
            com.plexcinema.domain.usecase.CoverBadge.Requests(com.plexcinema.domain.usecase.RequestsStatusKind.REQUESTED),
            com.plexcinema.domain.usecase.RequestsStatusPolicy.resolveCoverBadge(updatedMovieEntry.item)
        )
        // Plex item unchanged
        assertEquals(AvailabilityStatus.AVAILABLE, updatedSearch.combinedMatches.first { it.item.id == "plex-1" }.item.availability)

        // Discover feed in-place update for TV series
        val initialFeed = com.plexcinema.domain.usecase.DiscoverFeedResult(
            trendingSeries = listOf(
                com.plexcinema.domain.usecase.DiscoverItem(
                    item = seerrSeries,
                    availableInPlex = false
                )
            )
        )
        val updatedFeed = applyAvailabilityToDiscoverFeed(initialFeed, 900L, MediaType.SERIES, AvailabilityStatus.PROCESSING)
        val updatedSeries = updatedFeed.trendingSeries.first()
        assertEquals(AvailabilityStatus.PROCESSING, updatedSeries.item.availability)
        assertEquals(RequestsStatusKind.PROCESSING, updatedSeries.requestsStatus)
        assertEquals(
            com.plexcinema.domain.usecase.CoverBadge.Requests(com.plexcinema.domain.usecase.RequestsStatusKind.PROCESSING),
            com.plexcinema.domain.usecase.RequestsStatusPolicy.resolveCoverBadge(updatedSeries.item)
        )
    }

    @Test
    fun `M5 P1 DELETED titles are grouped as requestable and the dialog rule agrees`() {
        val deletedMovie = sampleItem("del-m", "Removed Film", MediaType.MOVIE, AvailabilityStatus.DELETED)
        val deletedSeries = sampleItem("del-s", "Removed Series", MediaType.SERIES, AvailabilityStatus.DELETED)
        val items = listOf(deletedMovie, deletedSeries).map {
            UnifiedSearchItem(it, UnifiedSearchSource.SEERR, availableInPlex = false, canRequest = it.availability.isRequestable)
        }
        val sections = searchResultSections(items)
        assertEquals(listOf("request_movies", "request_series"), sections.map { it.key })

        // Grouping, dialog/coordinator validation and the movie confirmation agree for every status.
        AvailabilityStatus.entries.forEach { status ->
            val movie = sampleItem("m-$status", "Film", MediaType.MOVIE, status)
            assertEquals("$status", status.isRequestable, validateSeerrRequest(movie, false, emptySet()) == null)
            assertEquals("$status", status.isRequestable, canConfirmRequest(movie, availableInPlex = false))
        }
    }

    @Test
    fun `M5 P1 in-place status update to DELETED makes a search entry requestable again`() {
        val item = sampleItem("seerr:550", "Film", MediaType.MOVIE, AvailabilityStatus.AVAILABLE)
            .copy(externalIds = ExternalIds(tmdbId = 550L))
        val search = com.plexcinema.domain.model.UnifiedSearchResult(
            plexMatches = emptyList(),
            seerrMatches = listOf(item),
            combinedMatches = listOf(UnifiedSearchItem(item, UnifiedSearchSource.SEERR, availableInPlex = false, canRequest = false))
        )
        val deleted = applyAvailabilityToSearchResult(search, 550L, MediaType.MOVIE, AvailabilityStatus.DELETED)
        assertEquals(true, deleted.combinedMatches.single().canRequest)
        val blocked = applyAvailabilityToSearchResult(search, 550L, MediaType.MOVIE, AvailabilityStatus.BLOCKLISTED)
        assertEquals(false, blocked.combinedMatches.single().canRequest)
    }

    @Test
    fun `M5 P2 Requests notice only with results or instead of no hits, and only when unavailable`() {
        val unavailable = com.plexcinema.domain.model.SearchSourceStatus.UNAVAILABLE
        val ok = com.plexcinema.domain.model.SearchSourceStatus.OK
        val notConnected = com.plexcinema.domain.model.SearchSourceStatus.NOT_CONNECTED
        assertEquals(unavailable, requestsSourceNotice(SearchSplitPaneState.RESULTS, unavailable))
        assertEquals(unavailable, requestsSourceNotice(SearchSplitPaneState.EMPTY, unavailable))
        assertEquals(null, requestsSourceNotice(SearchSplitPaneState.LOADING, unavailable))
        assertEquals(null, requestsSourceNotice(SearchSplitPaneState.ERROR, unavailable))
        assertEquals(null, requestsSourceNotice(SearchSplitPaneState.IDLE, unavailable))
        SearchSplitPaneState.entries.forEach { assertEquals("$it", null, requestsSourceNotice(it, ok)) }
        // R2/AK4: not connected is its own notice, also instead of „no hits“
        assertEquals(notConnected, requestsSourceNotice(SearchSplitPaneState.EMPTY, notConnected))
        assertEquals(notConnected, requestsSourceNotice(SearchSplitPaneState.RESULTS, notConnected))
        assertEquals(null, requestsSourceNotice(SearchSplitPaneState.LOADING, notConnected))
        // Default for existing callers: OK.
        assertEquals(ok, com.plexcinema.domain.model.UnifiedSearchResult(emptyList(), emptyList()).requestsSource)
    }

    @Test
    fun `M5 P2 in-place status updates keep the Requests source status`() {
        val item = sampleItem("seerr:550", "Film", MediaType.MOVIE, AvailabilityStatus.UNKNOWN)
            .copy(externalIds = ExternalIds(tmdbId = 550L))
        val search = com.plexcinema.domain.model.UnifiedSearchResult(
            plexMatches = emptyList(),
            seerrMatches = listOf(item),
            combinedMatches = listOf(UnifiedSearchItem(item, UnifiedSearchSource.SEERR, availableInPlex = false, canRequest = true)),
            requestsSource = com.plexcinema.domain.model.SearchSourceStatus.OK
        )
        val updated = applyAvailabilityToSearchResult(search, 550L, MediaType.MOVIE, AvailabilityStatus.PENDING)
        assertEquals(com.plexcinema.domain.model.SearchSourceStatus.OK, updated.requestsSource)
    }

    private fun sampleItem(
        id: String,
        title: String,
        type: MediaType,
        availability: AvailabilityStatus
    ) = MediaItem(
        id = id,
        title = title,
        year = 2024,
        type = type,
        overview = "",
        runtimeMinutes = null,
        externalIds = ExternalIds(tmdbId = 123L),
        availability = availability
    )
}
