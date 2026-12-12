package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText
import com.plexcinema.domain.usecase.LibrarySortMode
import com.plexcinema.domain.usecase.RecommendationGroup
import com.plexcinema.domain.usecase.RecommendationGroupKind
import com.plexcinema.domain.usecase.RecentSeriesAdditionLabels
import com.plexcinema.domain.usecase.RequestsStatusKind
import com.plexcinema.domain.usecase.SignalBasis
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** DETAIL-006: labels built outside of Compose follow the app language without a restart. */
class AppTextLanguageTest {

    @After
    fun resetLanguage() {
        AppText.english = false
    }

    @Test
    fun `enum labels and computed lines switch between German and English`() {
        val addition = RecentSeriesAddition(RecentSeriesAdditionKind.NEW_EPISODES, listOf(3), listOf(3 to 5, 3 to 6))

        assertEquals("Neue Episoden", RecentSeriesAdditionLabels.label(addition))
        assertEquals("Englisch", PreferredAudioLanguage.ENGLISH.displayName)
        assertEquals("Zuletzt hinzugefügt", LibrarySortMode.RECENTLY_ADDED.label)
        assertEquals("Verfügbar in Plex", RequestsStatusKind.AVAILABLE.detailLine)
        assertEquals("Fortsetzen", DetailLabels.primaryAction(40))

        AppText.english = true

        assertEquals("New episodes", RecentSeriesAdditionLabels.label(addition))
        assertEquals("English", PreferredAudioLanguage.ENGLISH.displayName)
        assertEquals("Recently added", LibrarySortMode.RECENTLY_ADDED.label)
        assertEquals("Available in Plex", RequestsStatusKind.AVAILABLE.detailLine)
        assertEquals("Resume", DetailLabels.primaryAction(40))
        assertEquals("Resume S01E03", DetailLabels.primaryAction(40, "S01E03"))
        assertEquals("1:05\u00A0h left", DetailLabels.remaining(65))
        assertEquals("Play", DetailLabels.PLAY)
    }

    @Test
    fun `HOME-004 an already loaded resume card follows both language switches`() {
        val stored = "S1 E2 · Noch 35 Min"
        val episode = MediaItem(
            id = "show", title = "Elle", year = 2024, type = MediaType.SERIES, overview = "", runtimeMinutes = 45,
            genres = listOf("Komödie"), resumeSubtitle = stored,
            episodeContext = EpisodeContext("ep", "show", seasonNumber = 1, episodeNumber = 2),
            viewOffsetMs = 10 * 60_000L, durationMs = 45 * 60_000L
        )
        val movie = episode.copy(id = "movie", title = "Die vergessene Insel", type = MediaType.MOVIE, episodeContext = null)

        assertEquals("S1 E2 · Noch 35 Min", episode.resumeLine())
        AppText.english = true
        assertEquals("S1 E2 · 35 min left", episode.resumeLine())
        assertEquals("35 min left", movie.resumeLine())
        AppText.english = false
        assertEquals("S1 E2 · Noch 35 Min", episode.resumeLine())
        assertEquals("Noch 35 Min", movie.resumeLine())
        // Same rounding as the detail button: a started minute counts (Elle: 40 vs 41).
        assertEquals("Noch 35 Min", movie.copy(viewOffsetMs = 10 * 60_000L + 30_000L).resumeLine())

        // Same loaded objects throughout: no reload, Plex metadata untouched.
        assertEquals("Die vergessene Insel", movie.title)
        assertEquals(listOf("Komödie"), episode.genres)
        assertEquals(stored, episode.resumeSubtitle)
    }

    @Test
    fun `HOME-004 a loaded recommendation row title follows both language switches`() {
        val group = RecommendationGroup(
            id = "rec_primary", titleDe = "Für dich empfohlen", titleEn = "Recommended for you",
            subtitleDe = "Aus deinen meistgesehenen Genres", subtitleEn = "From your most watched genres",
            kind = RecommendationGroupKind.PERSONALIZED_FOR_YOU, signalBasis = SignalBasis.VIEWING_HISTORY, items = emptyList()
        )
        assertEquals("Für dich empfohlen", group.title)
        AppText.english = true
        assertEquals("Recommended for you", group.title)
        assertEquals("From your most watched genres", group.subtitle)
        AppText.english = false
        assertEquals("Für dich empfohlen", group.title)
        assertEquals("Aus deinen meistgesehenen Genres", group.subtitle)
    }

    @Test
    fun `HOME-004 a line without running position stays as loaded`() {
        val item = MediaItem(
            id = "1", title = "Percy Jackson", year = 2023, type = MediaType.SERIES, overview = "", runtimeMinutes = null,
            resumeSubtitle = "S1 E3 · Das Orakel"
        )
        AppText.english = true
        assertEquals("S1 E3 · Das Orakel", item.resumeLine())
    }

    @Test
    fun `titles and metadata are never translated`() {
        AppText.english = true
        val item = MediaItem(
            id = "1", title = "Das Boot", year = 1981, type = MediaType.MOVIE, overview = "", runtimeMinutes = 149,
            genres = listOf("Drama")
        )
        assertEquals("Das Boot", item.title)
        assertEquals("Movie · Drama · 149 minutes", recommendationSubline(item))
    }
}
