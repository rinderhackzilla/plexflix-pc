package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationFocusStoreTest {

    @Test
    fun `saves and restores context only on explicit back return and consumes once`() {
        val store = NavigationFocusStore()
        val ctx = NavigationFocusContext(
            originKey = NavigationFocusStore.homeKey(),
            itemId = "14079",
            containerId = "continue_watching",
            verticalIndex = 1,
            verticalOffset = 42,
            horizontalIndex = 3,
            horizontalOffset = 120
        )

        store.save(ctx)
        // Forward navigation must not trigger a back restore
        assertNull(store.peekPendingRestore(NavigationFocusStore.homeKey()))
        assertFalse(store.hasPendingRestore(NavigationFocusStore.homeKey()))

        // Back transition exposes the saved context
        store.markBackReturn()
        assertTrue(store.hasPendingRestore(NavigationFocusStore.homeKey()))
        assertEquals(ctx, store.peekPendingRestore(NavigationFocusStore.homeKey()))

        // Consuming pops it once and prevents duplicate restores in the same generation
        assertEquals(ctx, store.consumeRestore(NavigationFocusStore.homeKey()))
        assertNull(store.peekPendingRestore(NavigationFocusStore.homeKey()))
        assertNull(store.consumeRestore(NavigationFocusStore.homeKey()))
    }

    @Test
    fun `supports multi-level nested navigation and repeated back steps`() {
        val store = NavigationFocusStore()
        val homeCtx = NavigationFocusContext(NavigationFocusStore.homeKey(), itemId = "100", containerId = "movies")
        val movieACtx = NavigationFocusContext(NavigationFocusStore.movieDetailKey("100"), itemId = "actor:500", containerId = "cast", verticalIndex = 1)
        val actorCtx = NavigationFocusContext(NavigationFocusStore.actorDetailKey("Tom Cruise", 500L), itemId = "200", containerId = "filmography", horizontalIndex = 2)

        store.save(homeCtx)
        store.save(movieACtx)
        store.save(actorCtx)

        // Back 1: Movie B -> Actor Detail
        store.markBackReturn()
        assertEquals(actorCtx, store.consumeRestore(NavigationFocusStore.actorDetailKey("Tom Cruise", 500L)))

        // Back 2: Actor Detail -> Movie A
        store.markBackReturn()
        assertEquals(movieACtx, store.consumeRestore(NavigationFocusStore.movieDetailKey("100")))

        // Back 3: Movie A -> Home
        store.markBackReturn()
        assertEquals(homeCtx, store.consumeRestore(NavigationFocusStore.homeKey()))
    }

    @Test
    fun `supports LIFO stack for recursive same-route navigation and rapid multiple backs`() {
        val store = NavigationFocusStore()
        val key = NavigationFocusStore.movieDetailKey("100")
        val first = NavigationFocusContext(key, itemId = "sim-1", containerId = "similar")
        val second = NavigationFocusContext(key, itemId = "sim-2", containerId = "similar")

        store.save(first)
        store.save(second)

        store.markBackReturn()
        assertEquals(second, store.consumeRestore(key))

        store.markBackReturn()
        assertEquals(first, store.consumeRestore(key))

        store.markBackReturn()
        assertNull(store.consumeRestore(key))
    }

    @Test
    fun `preserves scroll, sort and filter state across delayed data arrival`() {
        val store = NavigationFocusStore()
        val key = NavigationFocusStore.libraryBrowseKey("1")
        val saved = NavigationFocusContext(
            originKey = key,
            itemId = "16996",
            containerId = "grid",
            verticalIndex = 24,
            verticalOffset = 18,
            sortKey = "YEAR_DESC",
            filterKey = "ALL|true"
        )
        store.save(saved)
        store.markBackReturn()

        // While async data is still empty, peek keeps the context available
        val peekedWhileLoading = store.peekPendingRestore(key)
        assertEquals(saved, peekedWhileLoading)
        assertEquals("YEAR_DESC", peekedWhileLoading?.sortKey)
        assertEquals("ALL|true", peekedWhileLoading?.filterKey)

        // Once items arrive, resolve and consume
        val targetIndex = NavigationFocusStore.resolveTargetIndex(
            savedItemId = peekedWhileLoading!!.itemId,
            currentItemIds = listOf("100", "200", "16996", "300"),
            fallbackIndex = peekedWhileLoading.verticalIndex
        )
        assertEquals(2, targetIndex)
        assertEquals(saved, store.consumeRestore(key))
        assertNull(store.peekPendingRestore(key))
    }

    @Test
    fun `resolveTargetIndex matches stable ID, falls back to nearest neighbor, or null when empty`() {
        // Exact stable ID even if list order changed due to sort/refresh
        assertEquals(
            3,
            NavigationFocusStore.resolveTargetIndex("target", listOf("a", "b", "c", "target", "d"), fallbackIndex = 1)
        )
        // Missing item (removed/filtered) falls back to nearest valid index
        assertEquals(
            2,
            NavigationFocusStore.resolveTargetIndex("removed", listOf("a", "b", "c"), fallbackIndex = 5)
        )
        assertEquals(
            0,
            NavigationFocusStore.resolveTargetIndex("removed", listOf("a", "b", "c"), fallbackIndex = -2)
        )
        // Empty list triggers screen fallback
        assertNull(
            NavigationFocusStore.resolveTargetIndex("removed", emptyList(), fallbackIndex = 0)
        )
    }

    @Test
    fun `NAV-002_1 SearchScreen saves and restores exact result, horizontal scroll, query, filter, delayed results and nested LIFO`() {
        val store = NavigationFocusStore()
        val searchKey = NavigationFocusStore.searchKey()
        val searchCtx = NavigationFocusContext(
            originKey = searchKey,
            itemId = "14079",
            containerId = "plex_movies",
            verticalIndex = 1,
            verticalOffset = 20,
            horizontalIndex = 3,
            horizontalOffset = 84,
            filterKey = "movies",
            extraState = "Avengers"
        )
        val detailCtx = NavigationFocusContext(
            originKey = NavigationFocusStore.movieDetailKey("14079"),
            itemId = "person:16828",
            containerId = "cast",
            verticalIndex = 1,
            horizontalIndex = 1
        )

        // Nested: Search -> Movie Detail -> Actor Detail
        store.save(searchCtx)
        store.save(detailCtx)

        // Back 1: Actor -> Movie Detail
        store.markBackReturn()
        assertEquals(detailCtx, store.consumeRestore(NavigationFocusStore.movieDetailKey("14079")))

        // Back 2: Movie Detail -> SearchScreen (delayed results: peek while loading, then resolve & consume)
        store.markBackReturn()
        val peeked = store.peekPendingRestore(searchKey)
        assertEquals(searchCtx, peeked)
        assertEquals("Avengers", peeked?.extraState)
        assertEquals("movies", peeked?.filterKey)
        assertEquals(3, peeked?.horizontalIndex)
        assertEquals(84, peeked?.horizontalOffset)

        // Delayed results arrive -> exact stable ID match
        val resolvedIdx = NavigationFocusStore.resolveTargetIndex(
            savedItemId = peeked!!.itemId,
            currentItemIds = listOf("100", "200", "300", "14079", "400"),
            fallbackIndex = peeked.horizontalIndex
        )
        assertEquals(3, resolvedIdx)
        assertEquals(searchCtx, store.consumeRestore(searchKey))
        assertNull(store.peekPendingRestore(searchKey))

        // Missing result fallback -> nearest neighbor; empty results -> null (screen fallback)
        assertEquals(
            1,
            NavigationFocusStore.resolveTargetIndex("14079", listOf("100", "200"), fallbackIndex = 3)
        )
        assertNull(
            NavigationFocusStore.resolveTargetIndex("14079", emptyList(), fallbackIndex = 0)
        )
    }

    @Test
    fun `NAV-002_1 LibraryHomeDestination isolates multiple libraries, handles delayed data and missing item fallback`() {
        val store = NavigationFocusStore()
        val moviesHomeKey = NavigationFocusStore.libraryHomeKey("1")
        val seriesHomeKey = NavigationFocusStore.libraryHomeKey("2")

        val moviesCtx = NavigationFocusContext(
            originKey = moviesHomeKey,
            itemId = "16996",
            containerId = "recent",
            verticalIndex = 2,
            verticalOffset = 16,
            horizontalIndex = 4,
            horizontalOffset = 60
        )
        val seriesCtx = NavigationFocusContext(
            originKey = seriesHomeKey,
            itemId = "2000",
            containerId = "continue",
            verticalIndex = 1,
            horizontalIndex = 2
        )

        store.save(moviesCtx)
        store.save(seriesCtx)
        store.markBackReturn()

        // Multiple libraries are strictly isolated by sectionId
        assertEquals(moviesCtx, store.peekPendingRestore(moviesHomeKey))
        assertEquals(seriesCtx, store.peekPendingRestore(seriesHomeKey))

        // Delayed data arrival on Library 1 -> exact match & single consume
        val moviesIdx = NavigationFocusStore.resolveTargetIndex(
            savedItemId = moviesCtx.itemId,
            currentItemIds = listOf("10", "20", "16996", "30"),
            fallbackIndex = moviesCtx.horizontalIndex
        )
        assertEquals(2, moviesIdx)
        assertEquals(moviesCtx, store.consumeRestore(moviesHomeKey))
        assertNull(store.peekPendingRestore(moviesHomeKey))

        // Library 2 remains intact until consumed
        assertEquals(seriesCtx, store.consumeRestore(seriesHomeKey))

        // Missing item / empty library fallback
        assertEquals(0, NavigationFocusStore.resolveTargetIndex("missing", listOf("only-one"), fallbackIndex = 4))
        assertNull(NavigationFocusStore.resolveTargetIndex("missing", emptyList(), fallbackIndex = 0))
    }
}
