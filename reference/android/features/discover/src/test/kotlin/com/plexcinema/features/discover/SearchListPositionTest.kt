package com.plexcinema.features.discover

import com.plexcinema.domain.model.NavigationFocusContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** K-1/K-3 (QA 25): positions of the search list and its rows across queries, „no hits“ and the start rows. */
class SearchListPositionTest {

    private val restore = NavigationFocusContext(
        originKey = "search", itemId = "plex:7", containerId = "plex_movies",
        verticalIndex = 2, horizontalIndex = 7, horizontalOffset = 12, extraState = "dune"
    )

    @Test
    fun `K-1 a new query is a new content identity, even with the same first row`() {
        val dune = searchContentEpoch("dune", showsStart = false, showsNoHits = false)
        val alien = searchContentEpoch("alien", showsStart = false, showsNoHits = false)
        assertNotEquals(dune, alien)
    }

    @Test
    fun `K-1 the same query keeps its identity across a refresh, surrounding blanks do not count`() {
        assertEquals(
            searchContentEpoch("dune", showsStart = false, showsNoHits = false),
            searchContentEpoch(" dune ", showsStart = false, showsNoHits = false)
        )
    }

    @Test
    fun `K-3 start rows, no hits and results are three identities, clearing returns to the start identity`() {
        val start = searchContentEpoch("", showsStart = true, showsNoHits = false)
        val noHits = searchContentEpoch("xyzzy", showsStart = false, showsNoHits = true)
        val results = searchContentEpoch("xyzzy", showsStart = false, showsNoHits = false)
        assertEquals(3, setOf(start, noHits, results).size)
        // Start rows while a query loads are not the start rows of the empty field: clearing starts them anew.
        assertNotEquals(start, searchContentEpoch("dune", showsStart = true, showsNoHits = false))
        assertEquals(start, searchContentEpoch("  ", showsStart = true, showsNoHits = false))
    }

    @Test
    fun `K-1 K-3 a saved row position returns only within its content identity`() {
        val loading = searchContentEpoch("xqzvwk", showsStart = true, showsNoHits = false)
        val cleared = searchContentEpoch("", showsStart = true, showsNoHits = false)
        val saved = SearchRowPosition(loading, index = 2, offset = 240)
        // Device finding: „Neu in Plex“ scrolled while the query loaded came back scrolled after clearing.
        assertNull(saved.restoreFor(cleared))
        // Scrolled out of the list and back within the same results: the position stays.
        assertEquals(saved, saved.restoreFor(loading))
    }

    @Test
    fun `K-1 the list resets only without result focus and without a pending return restore`() {
        assertTrue(resetsSearchScroll(resultsFocused = false, restorePending = false))
        assertFalse(resetsSearchScroll(resultsFocused = true, restorePending = false))
        assertFalse(resetsSearchScroll(resultsFocused = false, restorePending = true))
    }

    @Test
    fun `K-1 a saved row position applies only to its row and its query`() {
        assertEquals(7, searchRowRestore(restore, "plex_movies", "dune")?.horizontalIndex)
        assertEquals(7, searchRowRestore(restore, "plex_movies", "dune ")?.horizontalIndex)
        // Another query with the same row key starts at its first card.
        assertNull(searchRowRestore(restore, "plex_movies", "alien"))
        // Another row of the same query starts at its first card.
        assertNull(searchRowRestore(restore, "request_movies", "dune"))
        // The start rows never inherit the position of a result row.
        assertNull(searchRowRestore(restore, SEARCH_START_REQUESTS_KEY, ""))
        assertNull(searchRowRestore(null, "plex_movies", "dune"))
    }

    @Test
    fun `K-3 after a search without hits the way out is the Requests start row`() {
        val start = listOf(
            SearchResultSection(SEARCH_START_REQUESTS_KEY, "Beliebt bei Requests", emptyList()),
            SearchResultSection(SEARCH_START_PLEX_KEY, "Neu in Plex", emptyList())
        )
        assertEquals(SEARCH_START_REQUESTS_KEY, searchNoHitsSections(start).first().key)
    }

    @Test
    fun `K-1 K-3 after the keyboard hop new content goes back to its start, unchanged content keeps its place`() {
        val before = searchContentEpoch("", showsStart = true, showsNoHits = false)
        val noHits = searchContentEpoch("xqzvwk", showsStart = false, showsNoHits = true)
        // Device finding: no-hit search typed, keyboard closed: list and „Beliebt bei Requests“ were scrolled.
        assertTrue(resetsAfterImeHop(before, noHits))
        assertFalse(resetsAfterImeHop(noHits, noHits))
        assertTrue(resetsAfterImeHop(null, noHits))
    }
}
