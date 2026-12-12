package com.plexcinema.features.discover

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.UnifiedSearchSource
import com.plexcinema.domain.usecase.DiscoverFeedResult
import com.plexcinema.domain.usecase.DiscoverItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** M5 P5 (S1, API-S1): start content of the search from existing Discover and Home data. */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchStartContentTest {

    private fun item(id: String, type: MediaType = MediaType.MOVIE, tmdb: Long? = id.hashCode().toLong()) = MediaItem(
        id = id, title = "T $id", year = 2024, type = type, overview = "", runtimeMinutes = null,
        availability = AvailabilityStatus.UNKNOWN, externalIds = ExternalIds(tmdbId = tmdb),
    )

    private val feed = DiscoverFeedResult(
        trendingMovies = listOf(DiscoverItem(item("m1"), availableInPlex = false), DiscoverItem(item("inPlex"), availableInPlex = true)),
        trendingSeries = listOf(DiscoverItem(item("s1", MediaType.SERIES), availableInPlex = false)),
    )
    private val recent = listOf(item("p1"), item("p2", MediaType.SERIES))

    @Test fun `both start groups from existing data, trending without plex titles`() {
        val rows = searchStartSections(feed, recent)
        assertEquals(listOf(SEARCH_START_REQUESTS_KEY, SEARCH_START_PLEX_KEY), rows.map { it.key })
        val requests = rows[0].items
        assertEquals(listOf("m1", "s1"), requests.map { it.item.id })
        assertTrue(requests.all { it.source == UnifiedSearchSource.SEERR && !it.availableInPlex && it.canRequest })
        val plex = rows[1].items
        assertEquals(listOf("p1", "p2"), plex.map { it.item.id })
        assertTrue(plex.all { it.source == UnifiedSearchSource.PLEX && it.availableInPlex && !it.canRequest })
    }

    @Test fun `an empty group is left out`() {
        assertEquals(listOf(SEARCH_START_PLEX_KEY), searchStartSections(DiscoverFeedResult(), recent).map { it.key })
        assertEquals(listOf(SEARCH_START_REQUESTS_KEY), searchStartSections(feed, emptyList()).map { it.key })
        val onlyPlexTrending = DiscoverFeedResult(trendingMovies = listOf(DiscoverItem(item("x"), availableInPlex = true)))
        assertEquals(listOf(SEARCH_START_PLEX_KEY), searchStartSections(onlyPlexTrending, recent).map { it.key })
    }

    @Test fun `both groups empty gives no rows`() {
        assertTrue(searchStartSections(DiscoverFeedResult(), emptyList()).isEmpty())
    }

    @Test fun `start content until the first results, then the results, back after clearing`() {
        assertTrue(showsSearchStartContent(query = "", loading = false, hasSearchResults = false))
        assertTrue(showsSearchStartContent(query = "d", loading = false, hasSearchResults = false))
        // Search started: start rows stay while it loads (no empty flash).
        assertTrue(showsSearchStartContent(query = "du", loading = true, hasSearchResults = false))
        // Results are there: they replace the start rows, also while a refinement loads (P4).
        assertFalse(showsSearchStartContent(query = "dun", loading = false, hasSearchResults = true))
        assertFalse(showsSearchStartContent(query = "dune", loading = true, hasSearchResults = true))
        // Settled without hits: no start view, „Keine Treffer“ instead.
        assertFalse(showsSearchStartContent(query = "xyz", loading = false, hasSearchResults = false))
        // Cleared input: start content again.
        assertTrue(showsSearchStartContent(query = "  ", loading = false, hasSearchResults = true))
    }

    @Test fun `no hits keeps only popular on requests as way out`() {
        val rows = searchStartSections(feed, recent)
        assertEquals(listOf(SEARCH_START_REQUESTS_KEY), searchNoHitsSections(rows).map { it.key })
        assertTrue(searchNoHitsSections(searchStartSections(DiscoverFeedResult(), recent)).isEmpty())
    }

    @Test fun `debounce window counts as loading, never as no hits`() {
        // VM sets loading with the input; the pane state is LOADING, not EMPTY.
        assertEquals(SearchSplitPaneState.LOADING, resolveSearchSplitPaneState("du", loading = true, error = null, resultSectionCount = 0))
    }

    @Test fun `a refresh of the same query does not flip loading, new input does`() {
        assertFalse(searchLoadingStartsAtOnce("dune", "dune", hasResults = true))
        assertTrue(searchLoadingStartsAtOnce("dune", "dune", hasResults = false))
        assertTrue(searchLoadingStartsAtOnce("dun", "dune", hasResults = true))
        assertTrue(searchLoadingStartsAtOnce("", "du", hasResults = false))
    }

    @Test fun `recently added loads once and is reused`() = runTest {
        var calls = 0
        val source = SearchRecentInPlexSource { calls++; AppResult.Success(recent) }
        assertNull(source.items.value)
        source.start(this)
        source.start(this)
        advanceUntilIdle()
        source.start(this)
        advanceUntilIdle()
        assertEquals(1, calls)
        assertEquals(recent, source.items.value)
    }

    @Test fun `recently added error leaves the row out, no search error`() = runTest {
        val source = SearchRecentInPlexSource { AppResult.Error(AppError.Network("offline")) }
        source.start(this)
        advanceUntilIdle()
        assertEquals(emptyList<MediaItem>(), source.items.value)
        assertTrue(searchStartSections(DiscoverFeedResult(), source.items.value.orEmpty()).isEmpty())
    }
}
