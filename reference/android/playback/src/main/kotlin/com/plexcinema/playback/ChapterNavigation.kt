package com.plexcinema.playback

import com.plexcinema.domain.model.PlexChapter

/**
 * PLAY-008: chapter jumps from Plex chapter marks. Pure; the player seeks to the returned position.
 * „Kapitel zurück“ goes to the start of the current chapter, or to the previous chapter when the current one
 * started less than [RESTART_WINDOW_MS] ago (like a CD player).
 */
object ChapterNavigation {
    const val RESTART_WINDOW_MS: Long = 3_000L

    /** Chapter buttons need at least two chapters; episodes keep their episode buttons instead. */
    fun hasChapterControls(chapters: List<PlexChapter>, isEpisode: Boolean): Boolean =
        !isEpisode && chapters.size >= 2

    fun previousTarget(chapters: List<PlexChapter>, positionMs: Long): Long? {
        if (chapters.isEmpty()) return null
        val starts = chapters.map { it.startTimeOffsetMs }.sorted()
        val currentIdx = starts.indexOfLast { it <= positionMs }
        if (currentIdx < 0) return 0L
        val currentStart = starts[currentIdx]
        return if (positionMs - currentStart < RESTART_WINDOW_MS && currentIdx > 0) starts[currentIdx - 1] else currentStart
    }

    fun nextTarget(chapters: List<PlexChapter>, positionMs: Long): Long? =
        chapters.map { it.startTimeOffsetMs }.sorted().firstOrNull { it > positionMs }
}
