package com.plexcinema.features.discover

import com.plexcinema.domain.model.FocusableSectionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * V3: re-entry focus target with a restored scroll position (Discover → Home → Discover).
 * Pure target choice only; whether the card then really takes focus is checked by `requestFocusSafely` (V2) and on
 * the Fire TV (no Compose UI test setup in the project).
 */
class DiscoverReentryFocusTest {

    private val sections = listOf(
        FocusableSectionSnapshot(DiscoverFocusPolicy.SECTION_TRENDING_MOVIES, listOf("t1", "t2", "t3")),
        FocusableSectionSnapshot(DiscoverFocusPolicy.SECTION_POPULAR_MOVIES, listOf("p1", "p2", "p3", "p4")),
        FocusableSectionSnapshot(DiscoverFocusPolicy.SECTION_REQUESTS, listOf("seerr-req:1"))
    )

    private fun row(sectionId: String, offset: Int, size: Int = 400) =
        DiscoverVisibleListItem(DiscoverFocusPolicy.listKeyFor(sectionId), offset, size)

    @Test
    fun `list keys keep their values and map back to the section`() {
        assertEquals("discover_trending_movies", DiscoverFocusPolicy.listKeyFor(DiscoverFocusPolicy.SECTION_TRENDING_MOVIES))
        assertEquals("discover_trending_series", DiscoverFocusPolicy.listKeyFor(DiscoverFocusPolicy.SECTION_TRENDING_SERIES))
        assertEquals("discover_popular_movies", DiscoverFocusPolicy.listKeyFor(DiscoverFocusPolicy.SECTION_POPULAR_MOVIES))
        assertEquals("discover_requests", DiscoverFocusPolicy.listKeyFor(DiscoverFocusPolicy.SECTION_REQUESTS))
        listOf(
            DiscoverFocusPolicy.SECTION_TRENDING_MOVIES, DiscoverFocusPolicy.SECTION_TRENDING_SERIES,
            DiscoverFocusPolicy.SECTION_POPULAR_MOVIES,
            DiscoverFocusPolicy.SECTION_REQUESTS
        ).forEach { assertEquals(it, DiscoverFocusPolicy.sectionIdForListKey(DiscoverFocusPolicy.listKeyFor(it))) }
        listOf("discover_hero", "discover_header", "discover_loading", null).forEach {
            assertNull(DiscoverFocusPolicy.sectionIdForListKey(it))
        }
    }

    @Test
    fun `device case - cut-off row on top, fully visible row below gets the focus`() {
        // Fire TV: „Trending“ cut off at the top, „Beliebte Filme“ fully visible → focus there, no scroll needed.
        val target = DiscoverFocusPolicy.reentryFocusTarget(
            visibleItems = listOf(row(DiscoverFocusPolicy.SECTION_TRENDING_MOVIES, -250), row(DiscoverFocusPolicy.SECTION_POPULAR_MOVIES, 200)),
            viewportStart = 0, viewportEnd = 1080, sections = sections, firstVisibleIndexInRow = { 1 }
        )
        assertEquals(DiscoverFocusTarget.MediaItemTarget(DiscoverFocusPolicy.SECTION_POPULAR_MOVIES, "p2", 1), target)
    }

    @Test
    fun `no fully visible row - first row with visible top, else first visible row`() {
        val topVisible = DiscoverFocusPolicy.reentryFocusTarget(
            visibleItems = listOf(row(DiscoverFocusPolicy.SECTION_TRENDING_MOVIES, -100), row(DiscoverFocusPolicy.SECTION_POPULAR_MOVIES, 900)),
            viewportStart = 0, viewportEnd = 1080, sections = sections, firstVisibleIndexInRow = { 0 }
        )
        assertEquals(DiscoverFocusPolicy.SECTION_POPULAR_MOVIES, topVisible?.sectionId)
        val onlyCut = DiscoverFocusPolicy.reentryFocusTarget(
            visibleItems = listOf(row(DiscoverFocusPolicy.SECTION_TRENDING_MOVIES, -100, size = 1500)),
            viewportStart = 0, viewportEnd = 1080, sections = sections, firstVisibleIndexInRow = { 0 }
        )
        assertEquals(DiscoverFocusPolicy.SECTION_TRENDING_MOVIES, onlyCut?.sectionId)
    }

    @Test
    fun `non-row items are skipped, card index is clamped, no row laid out yet gives null`() {
        val target = DiscoverFocusPolicy.reentryFocusTarget(
            visibleItems = listOf(
                DiscoverVisibleListItem("discover_header", 0, 80),
                row(DiscoverFocusPolicy.SECTION_REQUESTS, 100)
            ),
            viewportStart = 0, viewportEnd = 1080, sections = sections, firstVisibleIndexInRow = { 7 }
        )
        assertEquals(DiscoverFocusTarget.MediaItemTarget(DiscoverFocusPolicy.SECTION_REQUESTS, "seerr-req:1", 0), target)
        // Unknown row state → first card.
        assertEquals(0, DiscoverFocusPolicy.reentryFocusTarget(
            listOf(row(DiscoverFocusPolicy.SECTION_POPULAR_MOVIES, 0)), 0, 1080, sections) { null }?.indexInSection)
        // Layout not there yet, or only a row whose section is empty/unknown → wait (null), never a wrong target.
        assertNull(DiscoverFocusPolicy.reentryFocusTarget(emptyList(), 0, 1080, sections) { 0 })
        assertNull(DiscoverFocusPolicy.reentryFocusTarget(
            listOf(row("popular_series", 0)), 0, 1080, sections) { 0 })
    }
}
