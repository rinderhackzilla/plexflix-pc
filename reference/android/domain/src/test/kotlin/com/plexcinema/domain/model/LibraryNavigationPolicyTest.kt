package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryNavigationPolicyTest {

    private val section4k = PlexLibrarySection(id = "7", title = "4K", type = "movie")
    private val sectionFilme = PlexLibrarySection(id = "1", title = "Filme", type = "movie")
    private val sectionAnime = PlexLibrarySection(id = "5", title = "Anime", type = "show")
    private val sectionSerien = PlexLibrarySection(id = "2", title = "Serien", type = "show")
    private val sectionMusik = PlexLibrarySection(id = "3", title = "Musik", type = "artist")

    private val allSections = listOf(section4k, sectionFilme, sectionAnime, sectionSerien, sectionMusik)

    @Test
    fun `resolveSectionNavigation uses stable librarySectionId instead of title or index`() {
        val action = LibraryNavigationPolicy.resolveSectionNavigation(
            target = section4k,
            currentRoute = "home",
            activeLibraryId = null
        )
        assertEquals(
            LibrarySectionNavigationAction.NavigateFresh(
                route = "library/7/home",
                sectionId = "7"
            ),
            action
        )
    }

    @Test
    fun `two libraries of identical type produce distinct NavigateFresh routes`() {
        val action4k = LibraryNavigationPolicy.resolveSectionNavigation(
            target = section4k,
            currentRoute = "home",
            activeLibraryId = null
        ) as LibrarySectionNavigationAction.NavigateFresh
        val actionFilme = LibraryNavigationPolicy.resolveSectionNavigation(
            target = sectionFilme,
            currentRoute = LibraryNavigationPolicy.LIBRARY_SECTION_ROUTE_PATTERN,
            activeLibraryId = section4k.id
        ) as LibrarySectionNavigationAction.NavigateFresh

        assertEquals("library/7/home", action4k.route)
        assertEquals("library/1/home", actionFilme.route)
        assertFalse(action4k.route == actionFilme.route)

        val actionAnime = LibraryNavigationPolicy.resolveSectionNavigation(
            target = sectionAnime,
            currentRoute = LibraryNavigationPolicy.LIBRARY_SECTION_ROUTE_PATTERN,
            activeLibraryId = sectionSerien.id
        ) as LibrarySectionNavigationAction.NavigateFresh
        val actionSerien = LibraryNavigationPolicy.resolveSectionNavigation(
            target = sectionSerien,
            currentRoute = LibraryNavigationPolicy.LIBRARY_SECTION_ROUTE_PATTERN,
            activeLibraryId = sectionAnime.id
        ) as LibrarySectionNavigationAction.NavigateFresh

        assertEquals("library/5/home", actionAnime.route)
        assertEquals("library/2/home", actionSerien.route)
    }

    @Test
    fun `switching from active library to different library returns NavigateFresh`() {
        val action = LibraryNavigationPolicy.resolveSectionNavigation(
            target = sectionFilme,
            currentRoute = LibraryNavigationPolicy.LIBRARY_SECTION_ROUTE_PATTERN,
            activeLibraryId = section4k.id
        )
        assertEquals(
            LibrarySectionNavigationAction.NavigateFresh(
                route = "library/1/home",
                sectionId = "1"
            ),
            action
        )
    }

    @Test
    fun `reselecting already active library returns CloseSidebarOnly`() {
        val action = LibraryNavigationPolicy.resolveSectionNavigation(
            target = section4k,
            currentRoute = LibraryNavigationPolicy.LIBRARY_SECTION_ROUTE_PATTERN,
            activeLibraryId = "7"
        )
        assertEquals(LibrarySectionNavigationAction.CloseSidebarOnly, action)
    }

    @Test
    fun `findSectionById resolves by stable ID even after rename or reorder`() {
        val reorderedAndRenamed = listOf(
            sectionMusik,
            sectionAnime.copy(title = "Japanische Serien"),
            section4k.copy(title = "Ultra HD Filme")
        )
        val found = LibraryNavigationPolicy.findSectionById(reorderedAndRenamed, "5")
        assertEquals("5", found?.id)
        assertEquals("Japanische Serien", found?.title)
        assertNull(LibraryNavigationPolicy.findSectionById(reorderedAndRenamed, "999"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `blank librarySectionId throws IllegalArgumentException`() {
        LibraryNavigationPolicy.resolveSectionNavigation(
            target = PlexLibrarySection(id = "   ", title = "Defekt", type = "movie"),
            currentRoute = "home",
            activeLibraryId = null
        )
    }

    @Test
    fun `pinned libraries preserve navigation policy and exclude music only from continue watching`() {
        val unpinned = setOf(sectionSerien.id)
        val pinned = filterPinnedLibraries(allSections, unpinned)
        assertEquals(listOf("7", "1", "5", "3"), pinned.map { it.id })

        val cwLibraries = filterContinueWatchingLibraries(allSections, unpinned)
        assertEquals(listOf("7", "1", "5"), cwLibraries.map { it.id })

        val animeAction = LibraryNavigationPolicy.resolveSectionNavigation(
            target = pinned.first { it.id == "5" },
            currentRoute = "home",
            activeLibraryId = null
        ) as LibrarySectionNavigationAction.NavigateFresh
        assertEquals("library/5/home", animeAction.route)
    }
}
