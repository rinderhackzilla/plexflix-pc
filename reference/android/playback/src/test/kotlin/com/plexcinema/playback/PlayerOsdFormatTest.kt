package com.plexcinema.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerOsdFormatTest {

    @Test
    fun `countdown ring shrinks with remaining seconds and is empty when inactive`() {
        assertEquals(1f, CountdownRing.fraction(remainingSeconds = 3, totalSeconds = 3, isActive = true))
        assertEquals(2f / 3f, CountdownRing.fraction(remainingSeconds = 2, totalSeconds = 3, isActive = true))
        assertEquals(0f, CountdownRing.fraction(remainingSeconds = 0, totalSeconds = 3, isActive = true))
        assertEquals(0f, CountdownRing.fraction(remainingSeconds = 3, totalSeconds = 3, isActive = false))
        assertEquals(0f, CountdownRing.fraction(remainingSeconds = 3, totalSeconds = 0, isActive = true))
        assertEquals(1f, CountdownRing.fraction(remainingSeconds = 9, totalSeconds = 3, isActive = true))
    }

    @Test
    fun `episode meta line uses unpadded code and the episode title`() {
        val line = PlayerMetaLine.episode(isEpisode = true, seasonNumber = 1, episodeNumber = 3, episodeTitle = " Der Staubsauger ")
        assertEquals("S1 · E3", line?.code)
        assertEquals("Der Staubsauger", line?.title)
        assertNull(PlayerMetaLine.episode(true, null, 3, "x"))
        assertNull(PlayerMetaLine.episode(true, 1, 0, "x"))
        assertEquals("S0 · E2", PlayerMetaLine.episode(true, 0, 2, null)?.code)
    }

    @Test
    fun `PLAY-001 a movie never gets an episode code, even with season and episode numbers`() {
        assertNull(PlayerMetaLine.episode(isEpisode = false, seasonNumber = 1, episodeNumber = 3, episodeTitle = "Film"))
    }

    @Test
    fun `movie meta line drops missing parts`() {
        assertEquals("2012 · 12 Min · Science-Fiction", PlayerMetaLine.movie(2012, 734_000L, listOf("Science-Fiction", "Action")))
        assertEquals("12 Min", PlayerMetaLine.movie(null, 734_000L, emptyList()))
        assertNull(PlayerMetaLine.movie(null, 0L, emptyList()))
    }
}
