package com.plexcinema.playback

import com.plexcinema.domain.model.AdjacentEpisodes
import com.plexcinema.domain.model.NextEpisodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NextEpisodeOsdTest {

    private fun ep(season: Int = 1, episode: Int = 4, title: String = "Die Leine") = NextEpisodeInfo(
        ratingKey = "ep-$season$episode",
        seriesRatingKey = "series",
        seriesTitle = "The Daily Dweebs",
        seasonNumber = season,
        episodeNumber = episode,
        episodeTitle = title
    )

    private val both = AdjacentEpisodes(previous = ep(episode = 2), next = ep(episode = 4))

    @Test
    fun `prefetch result is shown only for the running episode`() {
        val slot = EpisodeNavigationSlot()
        slot.resetForEpisode("ep-13")
        assertFalse(slot.onPrefetched("ep-12", both))
        assertNull(slot.adjacent.value.next)
        assertTrue(slot.onPrefetched("ep-13", both))
        assertEquals("ep-14", slot.adjacent.value.next?.ratingKey)
        assertEquals("ep-12", slot.adjacent.value.previous?.ratingKey)
    }

    @Test
    fun `movie, first or last episode - only the existing direction is offered`() {
        val slot = EpisodeNavigationSlot()
        slot.resetForEpisode("movie-1")
        // Film: kein Prefetch
        assertNull(slot.claim(EpisodeStep.NEXT, isSessionLoading = false, isEndOverlayActive = false))
        assertNull(slot.claim(EpisodeStep.PREVIOUS, isSessionLoading = false, isEndOverlayActive = false))

        slot.resetForEpisode("ep-11")
        slot.onPrefetched("ep-11", AdjacentEpisodes(previous = null, next = ep(episode = 2)))
        assertTrue(slot.hasResultFor("ep-11"))
        assertNull(slot.claim(EpisodeStep.PREVIOUS, isSessionLoading = false, isEndOverlayActive = false))
        assertEquals("ep-12", slot.adjacent.value.next?.ratingKey)
    }

    @Test
    fun `double ok switches exactly once, in either direction`() {
        val slot = EpisodeNavigationSlot()
        slot.resetForEpisode("ep-13")
        slot.onPrefetched("ep-13", both)
        assertSame(both.next, slot.claim(EpisodeStep.NEXT, isSessionLoading = false, isEndOverlayActive = false))
        assertNull(slot.adjacent.value.next)
        assertNull(slot.adjacent.value.previous)
        assertNull(slot.claim(EpisodeStep.NEXT, isSessionLoading = false, isEndOverlayActive = false))
        assertNull(slot.claim(EpisodeStep.PREVIOUS, isSessionLoading = false, isEndOverlayActive = false))
    }

    @Test
    fun `previous episode is handed out`() {
        val slot = EpisodeNavigationSlot()
        slot.resetForEpisode("ep-13")
        slot.onPrefetched("ep-13", both)
        assertSame(both.previous, slot.claim(EpisodeStep.PREVIOUS, isSessionLoading = false, isEndOverlayActive = false))
    }

    @Test
    fun `no switch while a session loads or the end overlay is active`() {
        val slot = EpisodeNavigationSlot()
        slot.resetForEpisode("ep-13")
        slot.onPrefetched("ep-13", both)
        assertNull(slot.claim(EpisodeStep.NEXT, isSessionLoading = true, isEndOverlayActive = false))
        assertNull(slot.claim(EpisodeStep.PREVIOUS, isSessionLoading = false, isEndOverlayActive = true))
        // Buttons bleiben, das Endoverlay nutzt dieselbe nächste Folge
        assertEquals("ep-14", slot.peekNext("ep-13")?.ratingKey)
        assertNull(slot.peekNext("ep-12"))
    }

    @Test
    fun `new episode clears the buttons until its prefetch arrives`() {
        val slot = EpisodeNavigationSlot()
        slot.resetForEpisode("ep-13")
        slot.onPrefetched("ep-13", both)
        slot.resetForEpisode("ep-14")
        assertEquals(AdjacentEpisodes(), slot.adjacent.value)
        assertFalse(slot.hasResultFor("ep-13"))
    }

    @Test
    fun `end overlay label`() {
        assertEquals("S1 · E4 – Die Leine", NextEpisodeLabels.endOverlayTitle(ep()))
        assertEquals("Special", NextEpisodeLabels.endOverlayTitle(ep(season = 0, episode = 2, title = "Special")))
    }
}
