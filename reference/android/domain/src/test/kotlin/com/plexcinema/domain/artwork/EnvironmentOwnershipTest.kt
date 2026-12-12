package com.plexcinema.domain.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** M5 AP2: lifecycle of the environment owners (one per back stack entry). */
class EnvironmentOwnershipTest {

    private val homeRoom = ArtworkPalette(0xFF101010.toInt(), 0xFF202020.toInt(), 0xFF050505.toInt())
    private val movieRoom = ArtworkPalette(0xFF301010.toInt(), 0xFF502020.toInt(), 0xFF150505.toInt())
    private val otherRoom = ArtworkPalette(0xFF103010.toInt(), 0xFF205020.toInt(), 0xFF051505.toInt())

    @Test
    fun `only the active owner may change the visible room`() {
        val owners = EnvironmentOwnership()
        owners.activate("home")
        assertTrue(owners.report("home", homeRoom))
        assertFalse(owners.report("movie", movieRoom))
        assertEquals("home", owners.active)
    }

    @Test
    fun `activate restores the stored palette at once, an unknown page gets none`() {
        val owners = EnvironmentOwnership()
        owners.activate("home")
        owners.report("home", homeRoom)
        assertNull(owners.activate("movie"))
        owners.report("movie", movieRoom)
        assertEquals(homeRoom, owners.activate("home"))
        assertEquals(movieRoom, owners.activate("movie"))
    }

    @Test
    fun `a late result of the previous page is stored but never shown`() {
        val owners = EnvironmentOwnership()
        owners.activate("home")
        owners.activate("movie")
        owners.report("movie", movieRoom)
        // Home's slide change resolves after the movie page opened.
        assertFalse(owners.report("home", otherRoom))
        assertEquals("movie", owners.active)
        assertEquals(otherRoom, owners.activate("home"))
    }

    @Test
    fun `retainOnly forgets popped pages and ignores their late results`() {
        val owners = EnvironmentOwnership()
        owners.activate("home"); owners.report("home", homeRoom)
        owners.activate("movie"); owners.report("movie", movieRoom)
        owners.activate("home")
        val released = owners.retainOnly(listOf("home"))
        assertEquals(setOf("movie"), released)
        assertNull(owners.paletteOf("movie"))
        assertFalse(owners.report("movie", otherRoom))
        assertNull(owners.paletteOf("movie"))
    }

    @Test
    fun `retainOnly keeps palettes for the back stack but full scenes only for the top two`() {
        val owners = EnvironmentOwnership()
        listOf("home" to homeRoom, "a" to movieRoom, "b" to otherRoom, "c" to movieRoom).forEach { (id, room) ->
            owners.activate(id)
            owners.report(id, room)
        }
        val released = owners.retainOnly(listOf("home", "a", "b", "c"))
        assertEquals(setOf("home", "a"), released)
        assertEquals(homeRoom, owners.paletteOf("home"))
        assertEquals(movieRoom, owners.paletteOf("a"))
    }

    @Test
    fun `the player on top keeps the scene of the page below it`() {
        val owners = EnvironmentOwnership()
        owners.activate("home"); owners.report("home", homeRoom)
        owners.activate("movie"); owners.report("movie", movieRoom)
        // The player route does not activate; it is in the stack but owns no room.
        val released = owners.retainOnly(listOf("home", "movie", "player"))
        assertTrue(released.isEmpty())
        assertEquals("movie", owners.active)
        assertEquals(movieRoom, owners.paletteOf("movie"))
    }

    @Test
    fun `missing image is neutral, a load error takes the last known palette of the page`() {
        val owners = EnvironmentOwnership()
        owners.activate("movie")
        owners.report("movie", movieRoom)
        // No image at all (ChromaticHeroBackdrop): the neutral room, never black.
        assertEquals(ArtworkPalette.NEUTRAL, EnvironmentFallback.room(null, null, null, null))
        // Load error: last known palette of the artwork, else of this page, before the current room.
        assertEquals(movieRoom, EnvironmentFallback.room(null, null, owners.paletteOf("movie"), homeRoom))
        assertEquals(homeRoom, EnvironmentFallback.room(null, null, owners.paletteOf("unknown"), homeRoom))
    }
}
