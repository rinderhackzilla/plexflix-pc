package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlexLibraryVisibilityTest {

    private val allLibraries = listOf(
        PlexLibrarySection(id = "1", title = "Filme", type = "movie"),
        PlexLibrarySection(id = "2", title = "Serien", type = "show"),
        PlexLibrarySection(id = "3", title = "Anime", type = "show"),
        PlexLibrarySection(id = "4", title = "Dokus", type = "home_videos"),
        PlexLibrarySection(id = "5", title = "Musik", type = "artist")
    )

    @Test
    fun `pinned libraries keep all libraries except unpinned ones`() {
        val pinned = filterPinnedLibraries(allLibraries, unpinnedIds = setOf("2"))
        assertEquals(listOf("1", "3", "4", "5"), pinned.map { it.id })
    }

    @Test
    fun `continue watching includes all pinned non-music libraries including Anime and custom categories`() {
        val eligible = filterContinueWatchingLibraries(allLibraries, unpinnedIds = emptySet())
        assertEquals(listOf("1", "2", "3", "4"), eligible.map { it.id })
        assertFalse(eligible.any { it.isMusicLibrary() })
    }

    @Test
    fun `unpinned library is excluded from both sidebar and continue watching while others remain`() {
        val unpinned = setOf("3") // Anime entfernt
        val sidebar = filterPinnedLibraries(allLibraries, unpinned)
        val cw = filterContinueWatchingLibraries(allLibraries, unpinned)

        assertEquals(listOf("1", "2", "4", "5"), sidebar.map { it.id })
        assertEquals(listOf("1", "2", "4"), cw.map { it.id })
    }

    @Test
    fun `music is excluded from continue watching regardless of pin status`() {
        val musicTypeAlias = listOf(
            PlexLibrarySection(id = "5", title = "Musik", type = "artist"),
            PlexLibrarySection(id = "6", title = "Soundtracks", type = "music")
        )
        assertTrue(musicTypeAlias.all { it.isMusicLibrary() })
        assertTrue(filterContinueWatchingLibraries(musicTypeAlias, unpinnedIds = emptySet()).isEmpty())
        assertTrue(filterContinueWatchingLibraries(musicTypeAlias, unpinnedIds = setOf("5")).isEmpty())
    }
}
