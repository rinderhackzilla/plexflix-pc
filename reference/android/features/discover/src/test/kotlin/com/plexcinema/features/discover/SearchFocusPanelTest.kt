package com.plexcinema.features.discover

import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.components.cardStatusLabelRes
import com.plexcinema.core.designsystem.components.requestsStatusLabelRes
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.FocusableSectionSnapshot
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.UnifiedSearchItem
import com.plexcinema.domain.model.UnifiedSearchSource
import com.plexcinema.domain.usecase.RequestsStatusKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** M5 P4: search focus panel, artwork stage, BACK chain and focus stability (12.2–12.4). */
class SearchFocusPanelTest {

    private fun item(
        id: String,
        availability: AvailabilityStatus = AvailabilityStatus.UNKNOWN,
        overview: String = "Eine Inhaltsangabe.",
        runtime: Int? = 155,
        genre: String? = "Science-Fiction",
        year: Int? = 2024,
        backdrop: String? = "https://img/backdrop.jpg",
        type: MediaType = MediaType.MOVIE,
    ) = MediaItem(
        id = id, title = "Titel $id", year = year, type = type, overview = overview, runtimeMinutes = runtime,
        genre = genre, backdropUrl = backdrop, availability = availability, externalIds = ExternalIds(tmdbId = 42L),
    )

    private fun plex(i: MediaItem) = UnifiedSearchItem(i, UnifiedSearchSource.PLEX, availableInPlex = true, canRequest = false)
    private fun requests(i: MediaItem) = UnifiedSearchItem(i, UnifiedSearchSource.SEERR, availableInPlex = false, canRequest = true)

    @Test fun `plex panel shows library info, no requests status`() {
        val data = searchFocusPanelData(plex(item("p", AvailabilityStatus.AVAILABLE)))
        assertEquals("Titel p", data.title)
        assertEquals(2024, data.year)
        assertEquals(155, data.runtimeMinutes)
        assertEquals("Science-Fiction", data.genre)
        assertNull("Plex = „In deiner Mediathek“", data.status)
        assertEquals(R.string.status_in_library, cardStatusLabelRes(data.status))
    }

    @Test fun `requests panel shows the policy status for all seven states`() {
        val expected = mapOf(
            AvailabilityStatus.UNKNOWN to RequestsStatusKind.REQUESTABLE,
            AvailabilityStatus.DELETED to RequestsStatusKind.REMOVED,
            AvailabilityStatus.PENDING to RequestsStatusKind.REQUESTED,
            AvailabilityStatus.PROCESSING to RequestsStatusKind.PROCESSING,
            AvailabilityStatus.PARTIALLY_AVAILABLE to RequestsStatusKind.PARTIAL,
            AvailabilityStatus.AVAILABLE to RequestsStatusKind.AVAILABLE,
            AvailabilityStatus.BLOCKLISTED to RequestsStatusKind.BLOCKED,
        )
        expected.forEach { (availability, kind) ->
            val data = searchFocusPanelData(requests(item("r", availability)))
            assertEquals("$availability", kind, data.status)
            assertEquals(requestsStatusLabelRes(kind), cardStatusLabelRes(data.status))
        }
    }

    @Test fun `missing metadata is left out, nothing invented`() {
        val data = searchFocusPanelData(requests(item("m", overview = "  ", runtime = 0, genre = " ", year = null)))
        assertNull(data.year)
        assertNull(data.runtimeMinutes)
        assertNull(data.genre)
        assertNull(data.overview)
    }

    @Test fun `stage keeps the fixed room opacity`() {
        assertEquals(0.62f, SEARCH_STAGE_ALPHA)
    }

    @Test fun `back chain follows 12_4`() {
        assertEquals(SearchBackStep.FOCUS_FIELD, resolveSearchBack(focusInResults = true, query = "dune"))
        assertEquals(SearchBackStep.CLEAR_TEXT, resolveSearchBack(focusInResults = false, query = "dune"))
        assertEquals(SearchBackStep.LEAVE, resolveSearchBack(focusInResults = false, query = ""))
    }

    @Test fun `new results keep focus while the hit stays in its row`() {
        val rows = listOf(FocusableSectionSnapshot("plex_movies", listOf("a", "b")), FocusableSectionSnapshot("request_movies", listOf("c")))
        assertEquals(SearchResultsFocus.Keep, resolveSearchResultsFocus("plex_movies", "b", rows))
        assertEquals(
            SearchResultsFocus.FirstOfSection("plex_movies", "a"),
            resolveSearchResultsFocus("plex_movies", "gone", rows),
        )
        assertEquals(SearchResultsFocus.Field, resolveSearchResultsFocus("pending_movies", "x", rows))
    }

    @Test fun `focused hit is found by row and stable id only`() {
        val sections = searchResultSections(listOf(plex(item("p")), requests(item("r"))))
        val reqKey = sections.first { s -> s.items.any { it.item.id == "r" } }.key
        val reqId = sections.first { it.key == reqKey }.items.first().stableFocusId()
        assertEquals("r", sections.findHit(SearchFocusedHit(reqKey, reqId))?.item?.id)
        assertNull(sections.findHit(SearchFocusedHit("plex_movies", reqId)))
        assertNull(sections.findHit(null))
    }
}
