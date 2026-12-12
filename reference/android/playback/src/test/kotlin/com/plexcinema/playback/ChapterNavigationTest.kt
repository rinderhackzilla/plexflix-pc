package com.plexcinema.playback

import com.plexcinema.domain.model.PlexChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterNavigationTest {
    private val chapters = listOf(
        PlexChapter(1, 0L),
        PlexChapter(2, 60_000L),
        PlexChapter(3, 120_000L)
    )

    @Test
    fun `controls only for movies with at least two chapters`() {
        assertTrue(ChapterNavigation.hasChapterControls(chapters, isEpisode = false))
        assertFalse(ChapterNavigation.hasChapterControls(chapters, isEpisode = true))
        assertFalse(ChapterNavigation.hasChapterControls(chapters.take(1), isEpisode = false))
        assertFalse(ChapterNavigation.hasChapterControls(emptyList(), isEpisode = false))
    }

    @Test
    fun `next goes to the following chapter start, none after the last`() {
        assertEquals(60_000L, ChapterNavigation.nextTarget(chapters, 10_000L))
        assertEquals(120_000L, ChapterNavigation.nextTarget(chapters, 60_000L))
        assertNull(ChapterNavigation.nextTarget(chapters, 130_000L))
    }

    @Test
    fun `previous restarts the current chapter, or goes back one right after a chapter start`() {
        assertEquals(60_000L, ChapterNavigation.previousTarget(chapters, 90_000L))
        assertEquals(0L, ChapterNavigation.previousTarget(chapters, 61_000L))
        assertEquals(0L, ChapterNavigation.previousTarget(chapters, 1_000L))
        assertNull(ChapterNavigation.previousTarget(emptyList(), 1_000L))
    }
}
