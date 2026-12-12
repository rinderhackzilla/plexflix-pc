package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupAndSidebarStateTest {

    @Test
    fun `splash stays visible while session is restoring or min animation runs`() {
        assertFalse(
            StartupReadinessPolicy.shouldDismissSplash(
                sessionRestored = false,
                isServerConnected = true,
                homeLoadState = HomeLoadState(HomeReadinessStatus.READY),
                minAnimationCompleted = true
            )
        )
        assertFalse(
            StartupReadinessPolicy.shouldDismissSplash(
                sessionRestored = true,
                isServerConnected = true,
                homeLoadState = HomeLoadState(HomeReadinessStatus.READY),
                minAnimationCompleted = false
            )
        )
    }

    @Test
    fun `splash stays visible while connected home is still loading`() {
        assertFalse(
            StartupReadinessPolicy.shouldDismissSplash(
                sessionRestored = true,
                isServerConnected = true,
                homeLoadState = HomeLoadState(HomeReadinessStatus.IDLE),
                minAnimationCompleted = true
            )
        )
        assertFalse(
            StartupReadinessPolicy.shouldDismissSplash(
                sessionRestored = true,
                isServerConnected = true,
                homeLoadState = HomeLoadState(HomeReadinessStatus.LOADING),
                minAnimationCompleted = true
            )
        )
    }

    @Test
    fun `splash dismisses when connected home is ready or errored after animation`() {
        assertTrue(
            StartupReadinessPolicy.shouldDismissSplash(
                sessionRestored = true,
                isServerConnected = true,
                homeLoadState = HomeLoadState(HomeReadinessStatus.READY),
                minAnimationCompleted = true
            )
        )
        assertTrue(
            StartupReadinessPolicy.shouldDismissSplash(
                sessionRestored = true,
                isServerConnected = true,
                homeLoadState = HomeLoadState(HomeReadinessStatus.ERROR, "Timeout"),
                minAnimationCompleted = true
            )
        )
    }

    @Test
    fun `splash dismisses to onboarding when no server is connected`() {
        assertTrue(
            StartupReadinessPolicy.shouldDismissSplash(
                sessionRestored = true,
                isServerConnected = false,
                homeLoadState = HomeLoadState(HomeReadinessStatus.IDLE),
                minAnimationCompleted = true
            )
        )
    }

    @Test
    fun `sidebar back hierarchy steps subpage to settings overview to nav to closed`() {
        assertEquals(
            SidebarOverlayState.SETTINGS_OVERVIEW,
            SidebarOverlayPolicy.resolveBack(SidebarOverlayState.SETTINGS_SUBPAGE)
        )
        assertEquals(
            SidebarOverlayState.NAV,
            SidebarOverlayPolicy.resolveBack(SidebarOverlayState.SETTINGS_OVERVIEW)
        )
        assertEquals(
            SidebarOverlayState.CLOSED,
            SidebarOverlayPolicy.resolveBack(SidebarOverlayState.NAV)
        )
        assertEquals(
            SidebarOverlayState.CLOSED,
            SidebarOverlayPolicy.resolveBack(SidebarOverlayState.CLOSED)
        )
    }

    @Test
    fun `floating navigation island maintains identical outer width across all states`() {
        val widths = SidebarOverlayState.entries.map { SidebarOverlayPolicy.widthDpFor(it) }.toSet()
        assertEquals(1, widths.size)
        assertEquals(SidebarOverlayPolicy.ISLAND_WIDTH_DP, widths.first())
        assertTrue(SidebarOverlayPolicy.ISLAND_EDGE_MARGIN_DP > 0)
        assertTrue(SidebarOverlayPolicy.ISLAND_CORNER_RADIUS_DP >= 24)
    }

    @Test
    fun `home start focus is the first row as soon as home is ready, the hero only without rows`() {
        fun r(status: HomeReadinessStatus, row: Boolean, hero: Boolean) = HomeStartFocusPolicy.resolve(status, row, hero)
        assertEquals(HomeStartFocus.WAIT, r(HomeReadinessStatus.LOADING, row = true, hero = true))
        assertEquals(HomeStartFocus.FIRST_ROW, r(HomeReadinessStatus.READY, row = true, hero = true))
        assertEquals(HomeStartFocus.FIRST_ROW, r(HomeReadinessStatus.READY, row = true, hero = false))
        assertEquals(HomeStartFocus.HERO, r(HomeReadinessStatus.READY, row = false, hero = true))
        assertEquals(HomeStartFocus.WAIT, r(HomeReadinessStatus.READY, row = false, hero = false))
        assertEquals(HomeStartFocus.HERO, r(HomeReadinessStatus.ERROR, row = true, hero = false))
    }
}
