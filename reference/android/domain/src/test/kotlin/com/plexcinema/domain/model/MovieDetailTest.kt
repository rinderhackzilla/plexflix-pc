package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** M5 AP3: movie detail hero data, seed, BACK and navigation rules. */
class MovieDetailTest {

    private fun movie(
        id: String = "m1",
        offset: Long = 0L,
        duration: Long? = 6_000_000L,
        badges: List<String> = emptyList(),
        genres: List<String> = emptyList(),
        contentRating: String? = null,
        rating: Double? = null,
        backdrop: String? = "https://pms/art",
        poster: String? = "https://pms/thumb",
    ) = MediaItem(
        id = id, title = "Film", year = 2021, type = MediaType.MOVIE, overview = "", runtimeMinutes = null,
        badges = badges, genres = genres, viewOffsetMs = offset, durationMs = duration,
        contentRating = contentRating, audienceRating = rating, backdropUrl = backdrop, posterUrl = poster,
    )

    @Test
    fun `unstarted movie offers only play, trailer when present`() {
        val info = movie().movieHeroInfo(hasTrailer = true)
        assertEquals(listOf("Abspielen", "Trailer ansehen"), info.actions.map { it.label })
        assertFalse(info.actions.any { it.fromStart })
        assertEquals(0, info.progressPercent)
        assertNull(info.remaining)
        assertEquals(listOf("Abspielen"), movie().movieHeroInfo(hasTrailer = false).actions.map { it.label })
    }

    @Test
    fun `started movie resumes, offers Von Anfang with fromStart and shows the remaining time`() {
        val info = movie(offset = 1_440_000L).movieHeroInfo(hasTrailer = false)
        assertEquals(listOf("Fortsetzen", "Von Anfang"), info.actions.map { it.label })
        assertEquals(listOf(false, true), info.actions.map { it.fromStart })
        assertEquals(DetailAction.Kind.FROM_START, info.actions[1].kind)
        assertEquals(24, info.progressPercent)
        assertEquals("noch 1:16\u00A0h", info.remaining)
    }

    @Test
    fun `meta line - three tech chips without HDR, year, runtime, two genres, raw age rating`() {
        val info = movie(
            badges = listOf("4K", "HDR10", "Dolby Vision", "Atmos", "5.1", "DTS"),
            genres = listOf("Drama", "Krimi", "Thriller"),
            contentRating = "PG-13",
            rating = 6.6,
        ).movieHeroInfo(hasTrailer = false)
        assertEquals(listOf("4K", "Atmos", "5.1"), info.techChips)
        assertEquals(listOf("2021", "100 Min", "Drama", "Krimi"), info.facts)
        assertEquals("6,6", info.rating)
    }

    @Test
    fun `FSK only for German values, invalid ratings drop out without a gap`() {
        assertEquals("FSK 12", formatAgeRating("de/12"))
        assertEquals("TV-14", formatAgeRating("TV-14"))
        assertNull(formatAgeRating("  "))
        assertNull(formatAudienceRating(0.0))
        assertNull(formatAudienceRating(11.0))
        assertNull(formatAudienceRating(null))
        val bare = movie(duration = null).copy(year = null).movieHeroInfo(hasTrailer = false)
        assertTrue(bare.facts.isEmpty())
        assertNull(bare.rating)
        assertTrue(bare.techChips.isEmpty())
    }

    @Test
    fun `runtime and progress come from the AP1 fields, older fields only as fallback`() {
        assertEquals(100, movie().detailRuntimeMinutes())
        assertEquals(95, movie(duration = null).copy(runtimeMinutes = 95).detailRuntimeMinutes())
        assertEquals(40, movie(duration = null).copy(progressPercent = 40).detailProgressPercent())
        assertEquals(0, movie(offset = 0L).copy(progressPercent = 40).detailProgressPercent())
    }

    @Test
    fun `seed fills the hero until the detail of the same id arrives`() {
        val seed = movie(id = "seed-1", backdrop = null)
        DetailSeedStore.put(seed)
        assertEquals(seed, DetailSeedStore.heroFor("seed-1", null))
        // A stale detail of another movie never shows.
        assertEquals(seed, DetailSeedStore.heroFor("seed-1", movie(id = "other")))
        val loaded = movie(id = "seed-1")
        assertEquals(loaded, DetailSeedStore.heroFor("seed-1", loaded))
        assertNull(DetailSeedStore.heroFor("never-opened", null))
    }

    @Test
    fun `seed keeps only what the card had - no backdrop is invented from the poster`() {
        val card = movie(id = "seed-2", backdrop = null, poster = "https://pms/thumb")
        DetailSeedStore.put(card)
        val hero = DetailSeedStore.heroFor("seed-2", null)!!
        assertNull(hero.backdropUrl)
        assertEquals("https://pms/thumb", hero.posterUrl)
        assertEquals("", hero.overview)
    }

    @Test
    fun `BACK closes the overlay, then returns to the primary action, then to the origin`() {
        assertEquals(DetailBackStep.CLOSE_OVERLAY, detailBackStep(overlayOpen = true, focusInLowerArea = true))
        assertEquals(DetailBackStep.TO_PRIMARY_ACTION, detailBackStep(overlayOpen = false, focusInLowerArea = true))
        assertEquals(DetailBackStep.TO_ORIGIN, detailBackStep(overlayOpen = false, focusInLowerArea = false))
        // The shell: a page step keeps BACK on the page, the origin step pops the detail route.
        val shell = { secondary: Boolean ->
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = false, sidebarOpen = false, hasSecondaryState = secondary,
                    isTopLevelRoute = false, isHomeRoute = false, opensSidebarOnBack = false,
                )
            )
        }
        assertEquals(BackAction.DISMISS_SECONDARY_STATE, shell(true))
        assertEquals(BackAction.NAVIGATE_BACK, shell(false))
    }

    @Test
    fun `the sidebar stays closed on detail pages`() {
        val left = AppNavigationPolicy.resolveLeftKeyAction(
            showSidebarHost = false, sidebarOpen = false, exitDialogVisible = false, movedFocusLeftInContent = false,
        )
        assertEquals(LeftKeyAction.PASS_THROUGH, left)
    }
}
