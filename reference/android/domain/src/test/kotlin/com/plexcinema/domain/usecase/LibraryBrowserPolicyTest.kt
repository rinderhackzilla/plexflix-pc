package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryBrowserPolicyTest {

    @Test
    fun `sorts by title ascending and descending with german umlauts and stable tie-breaking`() {
        val items = listOf(
            sample("2", "Über den Wolken", 2020, MediaType.MOVIE),
            sample("1", "Avatar", 2009, MediaType.MOVIE),
            sample("3", "Ägypten", 2018, MediaType.MOVIE),
            sample("4", "Österreich", 2021, MediaType.MOVIE),
            sample("5", "Avatar", 2022, MediaType.MOVIE)
        )
        val originalOrder = items.map { it.id }

        val asc = LibraryBrowserPolicy.sortItems(items, LibrarySortMode.TITLE_ASC)
        assertEquals(listOf("3", "1", "5", "4", "2"), asc.map { it.id })
        // Input list must remain unmutated
        assertEquals(originalOrder, items.map { it.id })

        val desc = LibraryBrowserPolicy.sortItems(items, LibrarySortMode.TITLE_DESC)
        assertEquals(listOf("2", "4", "5", "1", "3"), desc.map { it.id })
    }

    @Test
    fun `sorts by recently added and recently updated placing missing timestamps last`() {
        val items = listOf(
            sample("old", "Old", 2000, MediaType.MOVIE, addedAt = 100L, updatedAt = 500L),
            sample("missing", "Missing", 2024, MediaType.MOVIE, addedAt = null, updatedAt = null),
            sample("new", "New", 2023, MediaType.MOVIE, addedAt = 300L, updatedAt = 200L)
        )

        val byAdded = LibraryBrowserPolicy.sortItems(items, LibrarySortMode.RECENTLY_ADDED)
        assertEquals(listOf("new", "old", "missing"), byAdded.map { it.id })

        val byUpdated = LibraryBrowserPolicy.sortItems(items, LibrarySortMode.RECENTLY_UPDATED)
        assertEquals(listOf("old", "new", "missing"), byUpdated.map { it.id })
    }

    @Test
    fun `sorts by year descending and ascending placing missing years last`() {
        val items = listOf(
            sample("a", "Beta", null, MediaType.MOVIE),
            sample("b", "Alpha", 2024, MediaType.MOVIE),
            sample("c", "Gamma", 1995, MediaType.MOVIE),
            sample("d", "Delta", 2024, MediaType.MOVIE)
        )

        val desc = LibraryBrowserPolicy.sortItems(items, LibrarySortMode.YEAR_DESC)
        assertEquals(listOf("b", "d", "c", "a"), desc.map { it.id })

        val asc = LibraryBrowserPolicy.sortItems(items, LibrarySortMode.YEAR_ASC)
        assertEquals(listOf("c", "b", "d", "a"), asc.map { it.id })
    }

    @Test
    fun `filters by media type and unwatched state cleanly`() {
        val items = listOf(
            sample("m1", "Watched Movie", 2020, MediaType.MOVIE, viewCount = 1),
            sample("m2", "In Progress Movie", 2021, MediaType.MOVIE, viewCount = 0, progressPercent = 40),
            sample("m3", "Unwatched Movie", 2022, MediaType.MOVIE, viewCount = 0, progressPercent = 0),
            sample("s1", "Unwatched Series", 2023, MediaType.SERIES, viewCount = 0, progressPercent = 0)
        )

        val allUnwatched = LibraryBrowserPolicy.filterItems(items, LibraryTypeFilter.ALL, unwatchedOnly = true)
        assertEquals(listOf("m3", "s1"), allUnwatched.map { it.id })

        val moviesUnwatched = LibraryBrowserPolicy.filterItems(items, LibraryTypeFilter.MOVIES, unwatchedOnly = true)
        assertEquals(listOf("m3"), moviesUnwatched.map { it.id })

        val seriesAll = LibraryBrowserPolicy.filterItems(items, LibraryTypeFilter.SERIES, unwatchedOnly = false)
        assertEquals(listOf("s1"), seriesAll.map { it.id })
    }

    @Test
    fun `genre filter keeps titles of that genre and lists genres by frequency`() {
        val items = listOf(
            sample("a", "A", 2020, MediaType.MOVIE).copy(genres = listOf("Action", "Drama")),
            sample("b", "B", 2020, MediaType.MOVIE).copy(genre = "Drama"),
            sample("c", "C", 2020, MediaType.MOVIE).copy(genres = listOf("Komödie"))
        )
        assertEquals(listOf("Drama", "Action", "Komödie"), LibraryBrowserPolicy.genresOf(items))
        assertEquals(listOf("a", "b"), LibraryBrowserPolicy.filterItems(items, LibraryTypeFilter.ALL, genre = "Drama").map { it.id })
        assertEquals(3, LibraryBrowserPolicy.filterItems(items, LibraryTypeFilter.ALL, genre = null).size)
    }

    @Test
    fun `builds alphabetical index with only populated letters, numbers, special chars, and umlauts`() {
        val items = listOf(
            sample("1", "2001: Odyssee im Weltraum", 1968, MediaType.MOVIE),
            sample("2", "[Oshi No Ko]", 2023, MediaType.SERIES),
            sample("3", "Ägypten", 2018, MediaType.MOVIE),
            sample("4", "Attack on Titan", 2013, MediaType.SERIES),
            sample("5", "   ", null, MediaType.MOVIE),
            sample("6", "Über den Wolken", 2020, MediaType.MOVIE)
        )

        val result = LibraryBrowserPolicy.apply(items, sortMode = LibrarySortMode.TITLE_ASC)
        assertEquals(listOf("#", "A", "U"), result.alphabetBuckets.map { it.letter })
        assertEquals(0, result.alphabetBuckets[0].firstItemIndex)
        assertEquals(3, result.alphabetBuckets[0].count) // blank, 2001, [Oshi No Ko]
        assertEquals(3, result.alphabetBuckets[1].firstItemIndex) // Ägypten
        assertEquals(2, result.alphabetBuckets[1].count) // Ägypten, Attack on Titan
        assertEquals(5, result.alphabetBuckets[2].firstItemIndex) // Über den Wolken
        assertEquals(1, result.alphabetBuckets[2].count)
    }

    @Test
    fun `handles empty and single-item libraries safely`() {
        val empty = LibraryBrowserPolicy.apply(emptyList())
        assertTrue(empty.items.isEmpty())
        assertTrue(empty.alphabetBuckets.isEmpty())

        val single = LibraryBrowserPolicy.apply(listOf(sample("1", "Dune", 2021, MediaType.MOVIE)))
        assertEquals(1, single.items.size)
        assertEquals(listOf(AlphabetBucket("D", 0, 1)), single.alphabetBuckets)
    }

    @Test
    fun `ignores leading The article and honors Plex sortTitle in sorting and alphabet buckets`() {
        val items = listOf(
            sample("1", "The Matrix", 1999, MediaType.MOVIE),
            sample("2", "The 6th Day", 2000, MediaType.MOVIE),
            sample("3", "Das A-Team - Der Film", 2010, MediaType.MOVIE, sortTitle = "A-Team - Der Film"),
            sample("4", "Terminator 2", 1991, MediaType.MOVIE)
        )

        val result = LibraryBrowserPolicy.apply(items, sortMode = LibrarySortMode.TITLE_ASC)

        assertEquals(listOf("The 6th Day", "Das A-Team - Der Film", "The Matrix", "Terminator 2"), result.items.map { it.title })
        assertEquals(listOf("#", "A", "M", "T"), result.alphabetBuckets.map { it.letter })
    }

    private fun sample(
        id: String,
        title: String,
        year: Int?,
        type: MediaType,
        addedAt: Long? = null,
        updatedAt: Long? = null,
        viewCount: Int = 0,
        progressPercent: Int = 0,
        sortTitle: String? = null
    ) = MediaItem(
        id = id,
        title = title,
        sortTitle = sortTitle,
        year = year,
        type = type,
        overview = "",
        runtimeMinutes = null,
        progressPercent = progressPercent,
        viewCount = viewCount,
        addedAtEpochSec = addedAt,
        updatedAtEpochSec = updatedAt
    )
}
