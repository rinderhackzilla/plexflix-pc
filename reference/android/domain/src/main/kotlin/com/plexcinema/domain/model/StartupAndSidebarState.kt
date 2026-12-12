package com.plexcinema.domain.model

/**
 * Ladezustand der kritischen Home-Inhalte beim App-Start (UX-002).
 */
enum class HomeReadinessStatus {
    IDLE,
    LOADING,
    READY,
    ERROR
}

data class HomeLoadState(
    val status: HomeReadinessStatus = HomeReadinessStatus.IDLE,
    val errorMessage: String? = null
)

/**
 * Pure-Kotlin-Regelwerk für den Übergang von der Startup-Animation zur App (UX-002).
 */
object StartupReadinessPolicy {
    fun shouldDismissSplash(
        sessionRestored: Boolean,
        isServerConnected: Boolean,
        homeLoadState: HomeLoadState,
        minAnimationCompleted: Boolean
    ): Boolean {
        if (!sessionRestored || !minAnimationCompleted) return false
        if (!isServerConnected) return true
        return homeLoadState.status == HomeReadinessStatus.READY ||
            homeLoadState.status == HomeReadinessStatus.ERROR
    }
}

/** Joe 2026-12-07: where Home puts its start focus. */
enum class HomeStartFocus { WAIT, FIRST_ROW, HERO }

/**
 * Start focus of Home: the first card of the first row (Weiterschauen, else Neu hinzugefügt), as soon as Home is
 * ready. The hero is a visual anchor only; it gets the start focus only without any row (or on an error state).
 */
object HomeStartFocusPolicy {
    fun resolve(status: HomeReadinessStatus, hasFirstRow: Boolean, hasHero: Boolean): HomeStartFocus = when {
        status == HomeReadinessStatus.ERROR -> HomeStartFocus.HERO
        status != HomeReadinessStatus.READY -> HomeStartFocus.WAIT
        hasFirstRow -> HomeStartFocus.FIRST_ROW
        hasHero -> HomeStartFocus.HERO
        else -> HomeStartFocus.WAIT
    }
}

/**
 * Zustand des Sidebar-Overlays inkl. integrierter Einstellungen (UX-002 + NAV-001).
 */
enum class SidebarOverlayState {
    CLOSED,
    NAV,
    SETTINGS_OVERVIEW,
    SETTINGS_SUBPAGE
}

object SidebarOverlayPolicy {
    const val ISLAND_WIDTH_DP = 256
    const val ISLAND_CORNER_RADIUS_DP = 26
    const val ISLAND_EDGE_MARGIN_DP = 20

    fun widthDpFor(state: SidebarOverlayState): Int = ISLAND_WIDTH_DP

    fun resolveBack(state: SidebarOverlayState): SidebarOverlayState = when (state) {
        SidebarOverlayState.SETTINGS_SUBPAGE -> SidebarOverlayState.SETTINGS_OVERVIEW
        SidebarOverlayState.SETTINGS_OVERVIEW -> SidebarOverlayState.NAV
        SidebarOverlayState.NAV -> SidebarOverlayState.CLOSED
        SidebarOverlayState.CLOSED -> SidebarOverlayState.CLOSED
    }
}
