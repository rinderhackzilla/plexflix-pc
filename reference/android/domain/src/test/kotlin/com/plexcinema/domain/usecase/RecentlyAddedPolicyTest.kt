package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexLibrarySection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentlyAddedPolicyTest {

    @Test
    fun `filterEligibleVideoLibraries keeps only pinned movie and show sections`() {
        val libs = listOf(
            PlexLibrarySection("1", "Filme", "movie"),
            PlexLibrarySection("2", "Serien", "show"),
            PlexLibrarySection("3", "Anime", "SHOW"),
            PlexLibrarySection("4", "Musik", "artist"),
            PlexLibrarySection("5", "Fotos", "photo"),
            PlexLibrarySection("6", "4K Filme", "movie")
        )

        val eligible = RecentlyAddedPolicy.filterEligibleVideoLibraries(
            libraries = libs,
            unpinnedIds = setOf("6")
        )

        assertEquals(listOf("1", "2", "3"), eligible.map { it.id })
    }

    @Test
    fun `mergeAndSort sorts by addedAt DESC then updatedAt DESC then id ASC with nulls last`() {
        val candidates = listOf(
            sample("b", addedAt = 100L, updatedAt = 500L),
            sample("a", addedAt = 100L, updatedAt = 500L),
            sample("c", addedAt = 100L, updatedAt = 600L),
            sample("newest", addedAt = 200L, updatedAt = 100L),
            sample("null_added", addedAt = null, updatedAt = 999L)
        )

        val sorted = RecentlyAddedPolicy.mergeAndSort(candidates)
        assertEquals(listOf("newest", "c", "a", "b", "null_added"), sorted.map { it.id })
    }

    @Test
    fun `mergeAndSort deduplicates series and keeps entry with highest addedAtEpochSec`() {
        val epOld = sample(
            id = "show-42",
            type = MediaType.SERIES,
            title = "Breaking Bad",
            addedAt = 1_000L,
            updatedAt = 1_100L,
            sectionId = "2",
            resumeSubtitle = "S1 E1"
        )
        val epNewest = sample(
            id = "show-42",
            type = MediaType.SERIES,
            title = "Breaking Bad",
            addedAt = 5_000L,
            updatedAt = 5_000L,
            sectionId = "2",
            resumeSubtitle = "S5 E16"
        )
        val movieMiddle = sample(
            id = "movie-7",
            type = MediaType.MOVIE,
            title = "Dune",
            addedAt = 3_000L,
            updatedAt = 3_000L,
            sectionId = "1"
        )

        val result = RecentlyAddedPolicy.mergeAndSort(
            candidates = listOf(epOld, movieMiddle, epNewest),
            eligibleSectionIds = setOf("1", "2")
        )

        assertEquals(listOf("show-42", "movie-7"), result.map { it.id })
        assertEquals(5_000L, result.first().addedAtEpochSec)
        assertEquals("S5 E16", result.first().resumeSubtitle)
    }

    @Test
    fun `mergeAndSort excludes items outside eligibleSectionIds and enforces maxItems cap`() {
        val candidates = (1..70).map { idx ->
            sample(
                id = "m-$idx",
                addedAt = idx.toLong(),
                sectionId = if (idx % 2 == 0) "1" else "99"
            )
        }

        val result = RecentlyAddedPolicy.mergeAndSort(
            candidates = candidates,
            eligibleSectionIds = setOf("1"),
            maxItems = RecentlyAddedPolicy.INITIAL_PAGE_SIZE
        )

        assertEquals(24, result.size)
        assertTrue(result.all { it.librarySectionId == "1" })
        assertEquals("m-70", result.first().id)
    }

    @Test
    fun `pagination window increments in 24 steps capped at 60 and computes hasMore accurately`() {
        assertEquals(48, RecentlyAddedPolicy.nextWindowSize(24))
        assertEquals(60, RecentlyAddedPolicy.nextWindowSize(48))
        assertEquals(60, RecentlyAddedPolicy.nextWindowSize(60))

        // Exactly 24 items total, no section has more -> hasMore = false
        assertFalse(RecentlyAddedPolicy.computeHasMore(24, requestedLimit = 24, anySectionHasMore = false))
        // 40 merged candidates from two sections, requested 24 -> hasMore = true
        assertTrue(RecentlyAddedPolicy.computeHasMore(40, requestedLimit = 24, anySectionHasMore = false))
        // Section reports more items available -> hasMore = true
        assertTrue(RecentlyAddedPolicy.computeHasMore(24, requestedLimit = 24, anySectionHasMore = true))
        // Reached hard cap of 60 -> hasMore = false even if server has more
        assertFalse(RecentlyAddedPolicy.computeHasMore(60, requestedLimit = 60, anySectionHasMore = true))
    }

    private fun sample(
        id: String,
        type: MediaType = MediaType.MOVIE,
        title: String = "Title $id",
        addedAt: Long? = null,
        updatedAt: Long? = null,
        sectionId: String? = "1",
        resumeSubtitle: String? = null
    ) = MediaItem(
        id = id,
        title = title,
        year = 2024,
        type = type,
        overview = "",
        runtimeMinutes = null,
        librarySectionId = sectionId,
        addedAtEpochSec = addedAt,
        updatedAtEpochSec = updatedAt,
        resumeSubtitle = resumeSubtitle
    )
}
