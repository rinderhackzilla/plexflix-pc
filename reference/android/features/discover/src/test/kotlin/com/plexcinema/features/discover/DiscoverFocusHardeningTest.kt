package com.plexcinema.features.discover

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import com.plexcinema.core.designsystem.components.CinemaPosterGeometry
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.domain.usecase.CoverBadge
import com.plexcinema.domain.usecase.RequestsStatusKind
import com.plexcinema.domain.usecase.RequestsStatusPolicy
import com.plexcinema.domain.usecase.DiscoverFeedResult
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.domain.usecase.SeenIndicatorPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automatisierte Regressionstests für Discover UX Hardening (Phase 4, Tests 1–10).
 */
class DiscoverFocusHardeningTest {

    @Test
    fun `1 initial focus on opened discover targets first focusable media item`() {
        val feed = sampleDiscoverFeed()
        val sections = DiscoverFocusPolicy.buildSectionSnapshots(feed)

        val target = DiscoverFocusPolicy.resolveInitialFocusTarget(sections, loading = false)

        assertEquals(
            DiscoverFocusTarget.MediaItemTarget(
                sectionId = DiscoverFocusPolicy.SECTION_TRENDING_MOVIES,
                itemId = "seerr:101",
                indexInSection = 0
            ),
            target
        )
    }

    @Test
    fun `2 initial focus waits during async loading and resolves once content arrives or falls back when empty`() {
        val emptySections = DiscoverFocusPolicy.buildSectionSnapshots(DiscoverFeedResult())

        // Während des Ladens darf kein Fokus auf ein nicht-existentes Element gesetzt werden
        assertEquals(
            DiscoverFocusTarget.WaitForContent,
            DiscoverFocusPolicy.resolveInitialFocusTarget(emptySections, loading = true)
        )

        // Sobald Inhalte eintreffen, erhält das erste Medienelement den Fokus
        val loadedSections = DiscoverFocusPolicy.buildSectionSnapshots(sampleDiscoverFeed())
        assertEquals(
            DiscoverFocusTarget.MediaItemTarget(
                sectionId = DiscoverFocusPolicy.SECTION_TRENDING_MOVIES,
                itemId = "seerr:101",
                indexInSection = 0
            ),
            DiscoverFocusPolicy.resolveInitialFocusTarget(loadedSections, loading = false)
        )

        // Leerer Zustand nach Abschluss des Ladens fällt sicher auf Header-Fallback zurück
        assertEquals(
            DiscoverFocusTarget.EmptyFallback,
            DiscoverFocusPolicy.resolveInitialFocusTarget(emptySections, loading = false)
        )
    }

    @Test
    fun `3 dpad down from first media item advances to first item of immediately following section`() {
        val sections = DiscoverFocusPolicy.buildSectionSnapshots(sampleDiscoverFeed())
        val initial = DiscoverFocusPolicy.resolveInitialFocusTarget(sections, loading = false)
            as DiscoverFocusTarget.MediaItemTarget

        val nextTarget = DiscoverFocusPolicy.resolveDpadDownTarget(
            currentSectionId = initial.sectionId,
            currentIndexInSection = initial.indexInSection,
            sections = sections
        )

        assertEquals(
            DiscoverFocusTarget.MediaItemTarget(
                sectionId = DiscoverFocusPolicy.SECTION_TRENDING_SERIES,
                itemId = "seerr:201",
                indexInSection = 0
            ),
            nextTarget
        )
    }

    @Test
    fun `4 dialog open captures origin and deterministically focuses first dialog action for movie and series`() {
        val sections = DiscoverFocusPolicy.buildSectionSnapshots(sampleDiscoverFeed())
        val origin = DiscoverFocusPolicy.captureDialogOrigin(
            originKey = NavigationFocusStore.discoverKey(),
            sectionId = DiscoverFocusPolicy.SECTION_TRENDING_MOVIES,
            itemId = "seerr:103",
            verticalIndex = 0,
            verticalOffset = 0,
            horizontalIndex = 1,
            horizontalOffset = 0,
            sections = sections
        )
        assertEquals(2, origin.indexInSection)
        assertEquals("seerr:103", origin.itemId)

        // Film anfragbar -> PRIMARY_ACTION („Film anfragen“)
        assertEquals(
            SeerrDialogFocusTarget.PRIMARY_ACTION,
            DiscoverFocusPolicy.resolveDialogActionFocus(
                isSeries = false,
                canRequestMovie = true,
                hasAnySelectableSeason = false,
                isSeasonsError = false,
                awaitingConfirmation = false,
                isSubmitting = false,
                isSuccess = false,
                isError = false
            )
        )

        // Serie mit anfragbaren Staffeln -> FIRST_SELECTABLE_SEASON
        assertEquals(
            SeerrDialogFocusTarget.FIRST_SELECTABLE_SEASON,
            DiscoverFocusPolicy.resolveDialogActionFocus(
                isSeries = true,
                canRequestMovie = false,
                hasAnySelectableSeason = true,
                isSeasonsError = false,
                awaitingConfirmation = false,
                isSubmitting = false,
                isSuccess = false,
                isError = false
            )
        )

        // Bestätigungsschritt -> CONFIRM_ACTION („Jetzt anfragen“)
        assertEquals(
            SeerrDialogFocusTarget.CONFIRM_ACTION,
            DiscoverFocusPolicy.resolveDialogActionFocus(
                isSeries = true,
                canRequestMovie = false,
                hasAnySelectableSeason = true,
                isSeasonsError = false,
                awaitingConfirmation = true,
                isSubmitting = false,
                isSuccess = false,
                isError = false
            )
        )
    }

    @Test
    fun `5 focus restoration after dialog cancel returns to exact original media item`() {
        val sections = DiscoverFocusPolicy.buildSectionSnapshots(sampleDiscoverFeed())
        val origin = DiscoverFocusPolicy.captureDialogOrigin(
            originKey = NavigationFocusStore.discoverKey(),
            sectionId = DiscoverFocusPolicy.SECTION_TRENDING_SERIES,
            itemId = "seerr:202",
            verticalIndex = 1,
            verticalOffset = 0,
            horizontalIndex = 0,
            horizontalOffset = 0,
            sections = sections
        )

        val restored = DiscoverFocusPolicy.resolveDialogRestoreTarget(origin, sections)

        assertEquals(
            DiscoverFocusTarget.MediaItemTarget(
                sectionId = DiscoverFocusPolicy.SECTION_TRENDING_SERIES,
                itemId = "seerr:202",
                indexInSection = 1
            ),
            restored
        )
    }

    @Test
    fun `6 focus restoration after successful request keeps exact item and dialog moves focus to close action`() {
        val initialFeed = sampleDiscoverFeed()
        val initialSections = DiscoverFocusPolicy.buildSectionSnapshots(initialFeed)
        val origin = DiscoverFocusPolicy.captureDialogOrigin(
            originKey = NavigationFocusStore.discoverKey(),
            sectionId = DiscoverFocusPolicy.SECTION_TRENDING_MOVIES,
            itemId = "seerr:102",
            verticalIndex = 0,
            verticalOffset = 0,
            horizontalIndex = 0,
            horizontalOffset = 0,
            sections = initialSections
        )

        // Nach erfolgreichem Request fokussiert der Dialog deterministisch „Schließen“
        assertEquals(
            SeerrDialogFocusTarget.CLOSE_ACTION,
            DiscoverFocusPolicy.resolveDialogActionFocus(
                isSeries = false,
                canRequestMovie = false,
                hasAnySelectableSeason = false,
                isSeasonsError = false,
                awaitingConfirmation = false,
                isSubmitting = false,
                isSuccess = true,
                isError = false
            )
        )

        // In-place Statusupdate ohne Discover-Reload
        val updatedFeed = applyAvailabilityToDiscoverFeed(
            feed = initialFeed,
            tmdbId = 102L,
            mediaType = MediaType.MOVIE,
            newStatus = AvailabilityStatus.PENDING
        )
        val updatedSections = DiscoverFocusPolicy.buildSectionSnapshots(updatedFeed)

        val restored = DiscoverFocusPolicy.resolveDialogRestoreTarget(origin, updatedSections)
        assertEquals(
            DiscoverFocusTarget.MediaItemTarget(
                sectionId = DiscoverFocusPolicy.SECTION_TRENDING_MOVIES,
                itemId = "seerr:102",
                indexInSection = 1
            ),
            restored
        )
    }

    @Test
    fun `7 failed request keeps focus inside dialog for immediate retry`() {
        // Film-Fehler -> Fokus bleibt auf PRIMARY_ACTION („Film anfragen“)
        assertEquals(
            SeerrDialogFocusTarget.PRIMARY_ACTION,
            DiscoverFocusPolicy.resolveDialogActionFocus(
                isSeries = false,
                canRequestMovie = true,
                hasAnySelectableSeason = false,
                isSeasonsError = false,
                awaitingConfirmation = false,
                isSubmitting = false,
                isSuccess = false,
                isError = true
            )
        )

        // Serien-Request-Fehler -> Fokus bleibt auf PRIMARY_ACTION („Anfragen (N)“)
        assertEquals(
            SeerrDialogFocusTarget.PRIMARY_ACTION,
            DiscoverFocusPolicy.resolveDialogActionFocus(
                isSeries = true,
                canRequestMovie = false,
                hasAnySelectableSeason = true,
                isSeasonsError = false,
                awaitingConfirmation = false,
                isSubmitting = false,
                isSuccess = false,
                isError = true
            )
        )

        // Serien-Staffel-Ladefehler -> Fokus auf RETRY_SEASONS („Erneut laden“)
        assertEquals(
            SeerrDialogFocusTarget.RETRY_SEASONS,
            DiscoverFocusPolicy.resolveDialogActionFocus(
                isSeries = true,
                canRequestMovie = false,
                hasAnySelectableSeason = false,
                isSeasonsError = true,
                awaitingConfirmation = false,
                isSubmitting = false,
                isSuccess = false,
                isError = false
            )
        )
    }

    @Test
    fun `8 status transition circle-dashed to clock preserves section structure without focus loss`() {
        val initialFeed = sampleDiscoverFeed()
        val beforeItem = initialFeed.trendingMovies[1].item
        assertEquals(CoverBadge.Requests(RequestsStatusKind.REQUESTABLE), RequestsStatusPolicy.resolveCoverBadge(beforeItem))

        val updatedFeed = applyAvailabilityToDiscoverFeed(
            feed = initialFeed,
            tmdbId = 102L,
            mediaType = MediaType.MOVIE,
            newStatus = AvailabilityStatus.PENDING
        )
        val afterItem = updatedFeed.trendingMovies[1].item
        assertEquals(CoverBadge.Requests(RequestsStatusKind.REQUESTED), RequestsStatusPolicy.resolveCoverBadge(afterItem))

        // Section-Snapshots (IDs & Indizes) bleiben bit-identisch -> kein neuer Fokuszyklus
        assertEquals(
            DiscoverFocusPolicy.buildSectionSnapshots(initialFeed),
            DiscoverFocusPolicy.buildSectionSnapshots(updatedFeed)
        )
    }

    @Test
    fun `9 stable item identities are preserved across in-place discover updates`() {
        val initialFeed = sampleDiscoverFeed()
        val idsBefore = initialFeed.trendingMovies.map { DiscoverFocusPolicy.stableDiscoverItemId(it.item) }

        val updatedFeed = applyAvailabilityToDiscoverFeed(
            feed = initialFeed,
            tmdbId = 103L,
            mediaType = MediaType.MOVIE,
            newStatus = AvailabilityStatus.PROCESSING
        )
        val idsAfter = updatedFeed.trendingMovies.map { DiscoverFocusPolicy.stableDiscoverItemId(it.item) }

        assertEquals(idsBefore, idsAfter)
        assertEquals(AvailabilityStatus.PROCESSING, updatedFeed.trendingMovies[2].item.availability)
    }

    @Test
    fun `10 poster geometry remains identical between unfocused and focused states`() {
        assertEquals(
            CinemaPosterGeometry.UNFOCUSED_SCALE,
            CinemaPosterGeometry.FOCUSED_SCALE,
            0.0001f
        )
        assertEquals(1.0f, CinemaPosterGeometry.FOCUSED_SCALE, 0.0001f)
        assertTrue(CinemaPosterGeometry.POSTER_CARD_WIDTH.value > 0f)
        assertEquals(2f / 3f, CinemaPosterGeometry.POSTER_ASPECT_RATIO, 0.0001f)
        assertNotNull(CinemaPosterGeometry.CONTINUE_WATCHING_CARD_WIDTH)
    }

    @Test
    fun `Joe 2026-12-07 - popular series never become a Discover row or focus section`() {
        val feed = sampleDiscoverFeed().copy(
            popularSeries = listOf(discoverItem("seerr:301", 301L, "Popular Series", MediaType.SERIES, AvailabilityStatus.UNKNOWN))
        )
        val sectionIds = DiscoverFocusPolicy.buildSectionSnapshots(feed).map { it.sectionId }
        assertFalse("popular_series" in sectionIds)
        val presentation = DiscoverFocusPolicy.buildPresentationFeed(feed)
        assertFalse(DiscoverFocusPolicy.buildPresentationSectionSnapshots(presentation).any { it.sectionId == "popular_series" })
        // A feed that only has popular series counts as empty: the empty card holds the focus.
        assertFalse(DiscoverFocusPolicy.buildPresentationFeed(DiscoverFeedResult(popularSeries = feed.popularSeries)).hasAnyContent)
    }

    private fun sampleDiscoverFeed(): DiscoverFeedResult = DiscoverFeedResult(
        trendingMovies = listOf(
            discoverItem("seerr:101", 101L, "Movie One", MediaType.MOVIE, AvailabilityStatus.UNKNOWN),
            discoverItem("seerr:102", 102L, "Movie Two", MediaType.MOVIE, AvailabilityStatus.UNKNOWN),
            discoverItem("seerr:103", 103L, "Movie Three", MediaType.MOVIE, AvailabilityStatus.UNKNOWN)
        ),
        trendingSeries = listOf(
            discoverItem("seerr:201", 201L, "Series One", MediaType.SERIES, AvailabilityStatus.UNKNOWN),
            discoverItem("seerr:202", 202L, "Series Two", MediaType.SERIES, AvailabilityStatus.UNKNOWN)
        )
    )

    private fun discoverItem(
        id: String,
        tmdbId: Long,
        title: String,
        type: MediaType,
        availability: AvailabilityStatus
    ) = DiscoverItem(
        item = MediaItem(
            id = id,
            title = title,
            year = 2026,
            type = type,
            overview = "",
            runtimeMinutes = null,
            externalIds = ExternalIds(tmdbId = tmdbId),
            availability = availability
        ),
        availableInPlex = false
    )

    private fun seriesFocus(awaiting: Boolean = false, returning: Boolean = false, submitting: Boolean = false) =
        DiscoverFocusPolicy.resolveDialogActionFocus(
            isSeries = true, canRequestMovie = false, hasAnySelectableSeason = true, isSeasonsError = false,
            awaitingConfirmation = awaiting, isSubmitting = submitting, isSuccess = false, isError = false,
            returnToRequestAction = returning,
        )

    @Test
    fun `series confirmation closed by BACK or Abbrechen - focus returns to Anfragen, not the first season`() {
        // Open: first season. Confirmation open: the compact dialog focuses itself.
        assertEquals(SeerrDialogFocusTarget.FIRST_SELECTABLE_SEASON, seriesFocus())
        assertEquals(SeerrDialogFocusTarget.CONFIRM_ACTION, seriesFocus(awaiting = true, returning = false))
        // Both BACK and „Abbrechen“ run the same close (awaiting = false, returning = true).
        assertEquals(SeerrDialogFocusTarget.PRIMARY_ACTION, seriesFocus(returning = true))
        // Reopening and closing again returns to the same target; the initial rule no longer wins.
        assertEquals(SeerrDialogFocusTarget.CONFIRM_ACTION, seriesFocus(awaiting = true, returning = true))
        assertEquals(SeerrDialogFocusTarget.PRIMARY_ACTION, seriesFocus(returning = true))
        // Sending still moves the focus to „Schließen“.
        assertEquals(SeerrDialogFocusTarget.CLOSE_ACTION, seriesFocus(returning = true, submitting = true))
    }

    @Test
    fun `DOWN from the last season row leads to Anfragen - one season and several seasons`() {
        // One season: the only row is first and last.
        assertTrue(seasonRowLeadsToRequestAction(index = 0, lastIndex = 0, requestActionShown = true))
        // Three seasons: only the last row.
        assertTrue(seasonRowLeadsToRequestAction(index = 2, lastIndex = 2, requestActionShown = true))
        assertTrue(!seasonRowLeadsToRequestAction(index = 0, lastIndex = 2, requestActionShown = true))
        assertTrue(!seasonRowLeadsToRequestAction(index = 1, lastIndex = 2, requestActionShown = true))
        // No „Anfragen“ button (sending, success, season error): no DOWN target.
        assertTrue(!seasonRowLeadsToRequestAction(index = 0, lastIndex = 0, requestActionShown = false))
    }

    @Test
    @OptIn(ExperimentalComposeUiApi::class)
    fun `request dialog keeps D-pad focus inside but lets focus requests through`() {
        // UP/DOWN/LEFT/RIGHT and Next/Previous must not reach the search field or cards behind the dialog.
        listOf(
            FocusDirection.Up, FocusDirection.Down, FocusDirection.Left, FocusDirection.Right,
            FocusDirection.Next, FocusDirection.Previous,
        ).forEach { assertTrue("$it must stay in the dialog", requestDialogKeepsFocus(it)) }
        // FocusRequester.requestFocus (Enter) must still reach the series confirmation on top of the panel.
        assertTrue(!requestDialogKeepsFocus(FocusDirection.Enter))
        assertTrue(!requestDialogKeepsFocus(FocusDirection.Exit))
    }

    @Test
    fun `request dialog handles all four D-pad directions itself, not OK or BACK`() {
        assertEquals(FocusDirection.Up, requestDialogDpadDirection(Key.DirectionUp))
        assertEquals(FocusDirection.Down, requestDialogDpadDirection(Key.DirectionDown))
        assertEquals(FocusDirection.Left, requestDialogDpadDirection(Key.DirectionLeft))
        assertEquals(FocusDirection.Right, requestDialogDpadDirection(Key.DirectionRight))
        assertEquals(null, requestDialogDpadDirection(Key.DirectionCenter))
        assertEquals(null, requestDialogDpadDirection(Key.Enter))
        assertEquals(null, requestDialogDpadDirection(Key.Back))
    }

    @Test
    fun `K3 re-entry with a scrolled list focuses visible content, at the top hero and first row as before`() {
        // Sidebar → „Entdecken“ restores the saved scroll; hero (item 0) is then not composed and cannot take focus.
        assertTrue(DiscoverFocusPolicy.focusesVisibleContentFirst(firstVisibleItemIndex = 3))
        assertTrue(DiscoverFocusPolicy.focusesVisibleContentFirst(firstVisibleItemIndex = 1))
        // Fresh entry at the top keeps the existing start focus (hero „Details“ or first card).
        assertFalse(DiscoverFocusPolicy.focusesVisibleContentFirst(firstVisibleItemIndex = 0))
    }
}
