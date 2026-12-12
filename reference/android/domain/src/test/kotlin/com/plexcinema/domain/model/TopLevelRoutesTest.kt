package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Navigation State Hardening: one route source for NavHost, top bar and [AppNavigationPolicy].
 * Policy level only. Whether NavController really saves and restores an entry is not testable here
 * (no NavController test setup in the project); that part is a Fire TV check.
 */
class TopLevelRoutesTest {

    private val childRoutes = listOf(
        "movie/{id}", "series/{id}?season={season}", "seerr/movie/{tmdbId}", "seerr/tv/{tmdbId}",
        "actor?name={name}&personId={personId}&profileUrl={profileUrl}",
        "collection/{sectionId}/{collectionId}?title={title}&summary={summary}",
        "player/{ratingKey}?fromStart={fromStart}", "plex_connect", "dev_diagnostics"
    )

    @Test
    fun `top-level set is exactly the sidebar pages, child pages are not top-level`() {
        assertEquals(
            setOf("home", "library", "library/{sectionId}/{destination}", "discover", "search", "settings"),
            TopLevelRoutes.ALL
        )
        TopLevelRoutes.ALL.forEach { assertTrue(it, TopLevelRoutes.isTopLevel(it)) }
        (childRoutes + listOf<String?>(null, "")).forEach { assertFalse("$it", TopLevelRoutes.isTopLevel(it)) }
    }

    @Test
    fun `library section route fills the pattern and round-trips the destination`() {
        LibraryDestination.entries.forEach { dest ->
            val route = TopLevelRoutes.librarySection("12", dest)
            assertEquals("library/12/${dest.routeSegment}", route)
            assertEquals(dest, LibraryDestination.fromRouteSegment(route.substringAfterLast('/')))
        }
    }

    @Test
    fun `K3 state keeping on Home refers to the shared Discover constant only`() {
        assertTrue(AppNavigationPolicy.keepsStateWhenGoingHome(TopLevelRoutes.DISCOVER))
        (TopLevelRoutes.ALL - TopLevelRoutes.DISCOVER).forEach {
            assertFalse(it, AppNavigationPolicy.keepsStateWhenGoingHome(it))
        }
        // Discover → detail → Home is not a Discover pop: the detail page decides, nothing is kept.
        childRoutes.forEach { assertFalse(it, AppNavigationPolicy.keepsStateWhenGoingHome(it)) }
    }

    @Test
    fun `BACK chains per route stay unchanged with the shared top-level set`() {
        fun back(route: String, secondary: Boolean = false) = AppNavigationPolicy.resolveBackAction(
            AppBackState(
                hasSecondaryState = secondary,
                isTopLevelRoute = TopLevelRoutes.isTopLevel(route),
                isHomeRoute = route == TopLevelRoutes.HOME,
                // Mirrors MainActivity: Discover and library sections open the sidebar on BACK.
                opensSidebarOnBack = route == TopLevelRoutes.DISCOVER || route == TopLevelRoutes.LIBRARY_SECTION
            )
        )
        assertEquals(BackAction.OPEN_SIDEBAR, back(TopLevelRoutes.HOME))
        assertEquals(BackAction.OPEN_SIDEBAR, back(TopLevelRoutes.DISCOVER))
        assertEquals(BackAction.OPEN_SIDEBAR, back(TopLevelRoutes.LIBRARY_SECTION))
        assertEquals(BackAction.NAVIGATE_HOME, back(TopLevelRoutes.SEARCH))
        assertEquals(BackAction.NAVIGATE_HOME, back(TopLevelRoutes.SETTINGS))
        // A Discover dialog is closed first; a detail page goes back one step.
        assertEquals(BackAction.DISMISS_SECONDARY_STATE, back(TopLevelRoutes.DISCOVER, secondary = true))
        childRoutes.forEach { assertEquals(it, BackAction.NAVIGATE_BACK, back(it)) }
    }

    @Test
    fun `V1 entry focus has one owner - Discover and Search own it, the shell keeps the other pages`() {
        assertTrue(AppNavigationPolicy.screenOwnsEntryFocus(TopLevelRoutes.DISCOVER))
        assertTrue(AppNavigationPolicy.screenOwnsEntryFocus(TopLevelRoutes.SEARCH))
        listOf(TopLevelRoutes.HOME, TopLevelRoutes.LIBRARY, TopLevelRoutes.LIBRARY_SECTION, TopLevelRoutes.SETTINGS, null)
            .forEach { assertFalse("$it", AppNavigationPolicy.screenOwnsEntryFocus(it)) }
        childRoutes.forEach { assertFalse(it, AppNavigationPolicy.screenOwnsEntryFocus(it)) }
    }
}
