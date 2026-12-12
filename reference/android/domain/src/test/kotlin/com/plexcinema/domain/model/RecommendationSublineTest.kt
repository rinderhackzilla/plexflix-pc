package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Home „Für dich empfohlen“: compact meta line under the title. */
class RecommendationSublineTest {

    private fun item(type: MediaType, kind: PlexMediaKind? = null, genres: List<String> = emptyList(), genre: String? = null,
                     durationMs: Long? = null, runtime: Int? = null) =
        MediaItem(id = "x", title = "T", year = 2020, type = type, overview = "", runtimeMinutes = runtime,
            genres = genres, genre = genre, durationMs = durationMs,
            mediaKind = kind ?: if (type == MediaType.SERIES) PlexMediaKind.SHOW else PlexMediaKind.MOVIE)

    @Test
    fun `movie shows type, first genre and runtime in minutes`() {
        assertEquals("Film · Science-Fiction · 148 Minuten",
            recommendationSubline(item(MediaType.MOVIE, genres = listOf("Science-Fiction", "Action"), durationMs = 8_880_000L)))
        assertEquals("Film · Drama · 95 Minuten", recommendationSubline(item(MediaType.MOVIE, genre = "Drama", runtime = 95)))
    }

    @Test
    fun `missing movie fields drop out without placeholders`() {
        assertEquals("Film · 120 Minuten", recommendationSubline(item(MediaType.MOVIE, durationMs = 7_200_000L)))
        assertEquals("Film · Krimi", recommendationSubline(item(MediaType.MOVIE, genres = listOf(" ", "Krimi"))))
        assertEquals("Film", recommendationSubline(item(MediaType.MOVIE)))
    }

    @Test
    fun `series shows only the type - no season count from childCount including specials`() {
        assertEquals("Serie", recommendationSubline(item(MediaType.SERIES, genres = listOf("Drama"))))
    }

    @Test
    fun `episodes and seasons get no line`() {
        assertNull(recommendationSubline(item(MediaType.MOVIE, kind = PlexMediaKind.EPISODE)))
        assertNull(recommendationSubline(item(MediaType.SERIES, kind = PlexMediaKind.SEASON)))
    }
}
