package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigationPolicyTest {

    @Test
    fun `LEFT does not open sidebar when focus moved left inside content`() {
        val action = AppNavigationPolicy.resolveLeftKeyAction(
            showSidebarHost = true,
            sidebarOpen = false,
            exitDialogVisible = false,
            movedFocusLeftInContent = true
        )
        assertEquals(LeftKeyAction.MOVED_IN_CONTENT, action)
    }

    @Test
    fun `LEFT opens sidebar only when at left edge of top-level content`() {
        val action = AppNavigationPolicy.resolveLeftKeyAction(
            showSidebarHost = true,
            sidebarOpen = false,
            exitDialogVisible = false,
            movedFocusLeftInContent = false
        )
        assertEquals(LeftKeyAction.OPEN_SIDEBAR, action)
    }

    @Test
    fun `LEFT stays inside sidebar when sidebar is open and passes through on detail or player routes`() {
        assertEquals(
            LeftKeyAction.KEEP_IN_SIDEBAR,
            AppNavigationPolicy.resolveLeftKeyAction(
                showSidebarHost = true,
                sidebarOpen = true,
                exitDialogVisible = false,
                movedFocusLeftInContent = false
            )
        )
        assertEquals(
            LeftKeyAction.PASS_THROUGH,
            AppNavigationPolicy.resolveLeftKeyAction(
                showSidebarHost = false,
                sidebarOpen = false,
                exitDialogVisible = false,
                movedFocusLeftInContent = false
            )
        )
        assertEquals(
            LeftKeyAction.CONSUME_IN_DIALOG,
            AppNavigationPolicy.resolveLeftKeyAction(
                showSidebarHost = true,
                sidebarOpen = false,
                exitDialogVisible = true,
                movedFocusLeftInContent = false
            )
        )
    }

    @Test
    fun `BACK follows strict priority order and never exits app directly`() {
        // 1. Exit dialog has highest priority (acts as Cancel)
        assertEquals(
            BackAction.DISMISS_EXIT_DIALOG,
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = true,
                    sidebarOpen = true,
                    hasSecondaryState = true,
                    isTopLevelRoute = true,
                    isHomeRoute = true
                )
            )
        )

        // 2. Open sidebar closes before navigating away
        assertEquals(
            BackAction.CLOSE_SIDEBAR,
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = false,
                    sidebarOpen = true,
                    hasSecondaryState = true,
                    isTopLevelRoute = true,
                    isHomeRoute = false
                )
            )
        )

        // 3. Secondary modal/overlay/IME/Settings-subpage state closes next
        assertEquals(
            BackAction.DISMISS_SECONDARY_STATE,
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = false,
                    sidebarOpen = false,
                    hasSecondaryState = true,
                    isTopLevelRoute = true,
                    isHomeRoute = false
                )
            )
        )

        // 3b. Settings overview (hasSecondaryState = false) navigates back to Home
        assertEquals(
            BackAction.NAVIGATE_HOME,
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = false,
                    sidebarOpen = false,
                    hasSecondaryState = false,
                    isTopLevelRoute = true,
                    isHomeRoute = false
                )
            )
        )

        // 4. Detail or Player route pops back
        assertEquals(
            BackAction.NAVIGATE_BACK,
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = false,
                    sidebarOpen = false,
                    hasSecondaryState = false,
                    isTopLevelRoute = false,
                    isHomeRoute = false
                )
            )
        )

        // 5. Non-Home top-level route returns to Home
        assertEquals(
            BackAction.NAVIGATE_HOME,
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = false,
                    sidebarOpen = false,
                    hasSecondaryState = false,
                    isTopLevelRoute = true,
                    isHomeRoute = false
                )
            )
        )

        // 6. Home root opens sidebar (app only exits via Exit button in sidebar)
        assertEquals(
            BackAction.OPEN_SIDEBAR,
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = false,
                    sidebarOpen = false,
                    hasSecondaryState = false,
                    isTopLevelRoute = true,
                    isHomeRoute = true
                )
            )
        )
    }

    @Test
    fun `Discover BACK opens sidebar when no dialog is open and dismisses dialog first when open`() {
        // Discover without dialog -> opens global sidebar (instead of jumping to Home)
        assertEquals(
            BackAction.OPEN_SIDEBAR,
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = false,
                    sidebarOpen = false,
                    hasSecondaryState = false,
                    isTopLevelRoute = true,
                    isHomeRoute = false,
                    opensSidebarOnBack = true
                )
            )
        )

        // Discover with open SeerrRequestDialog -> dismisses dialog first (restores media focus)
        assertEquals(
            BackAction.DISMISS_SECONDARY_STATE,
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = false,
                    sidebarOpen = false,
                    hasSecondaryState = true,
                    isTopLevelRoute = true,
                    isHomeRoute = false,
                    opensSidebarOnBack = true
                )
            )
        )

        // BACK while sidebar is open on Discover -> closes sidebar back to Discover content
        assertEquals(
            BackAction.CLOSE_SIDEBAR,
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = false,
                    sidebarOpen = true,
                    hasSecondaryState = false,
                    isTopLevelRoute = true,
                    isHomeRoute = false,
                    opensSidebarOnBack = true
                )
            )
        )
    }

    @Test
    fun `K3 Discover keeps its state when going Home, other pages unchanged`() {
        // Regression: Discover scrolled down → Home → sidebar „Entdecken“ must come back at the same position.
        // The pop to Home has to save Discover's state, otherwise restoreState has nothing to restore (top again).
        assertTrue(AppNavigationPolicy.keepsStateWhenGoingHome("discover"))
        listOf("home", "search", "library", "settings", "movie/{id}", null).forEach {
            assertFalse("$it", AppNavigationPolicy.keepsStateWhenGoingHome(it))
        }
    }

    @Test
    fun `DISC-003 reselecting the shown Discover or Search page only closes the sidebar`() {
        assertTrue(AppNavigationPolicy.sidebarReselectsCurrentPage(TopLevelRoutes.DISCOVER, TopLevelRoutes.DISCOVER))
        assertTrue(AppNavigationPolicy.sidebarReselectsCurrentPage(TopLevelRoutes.SEARCH, TopLevelRoutes.SEARCH))
        assertFalse(AppNavigationPolicy.sidebarReselectsCurrentPage(TopLevelRoutes.HOME, TopLevelRoutes.DISCOVER))
        assertFalse(AppNavigationPolicy.sidebarReselectsCurrentPage("movie/{id}", TopLevelRoutes.DISCOVER))
        assertFalse(AppNavigationPolicy.sidebarReselectsCurrentPage(null, TopLevelRoutes.DISCOVER))
    }
}
