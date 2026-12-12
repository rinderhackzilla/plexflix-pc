package com.plexcinema.domain.model

/**
 * Kontextabhängige Back-Navigations-Aktion mit fester Prioritätsreihenfolge (NAV-001).
 */
enum class BackAction {
    DISMISS_EXIT_DIALOG,
    CLOSE_SIDEBAR,
    DISMISS_SECONDARY_STATE,
    NAVIGATE_BACK,
    NAVIGATE_HOME,
    OPEN_SIDEBAR,
    SHOW_EXIT_DIALOG
}

/**
 * Zustand für die zentrale Back-Entscheidung.
 */
data class AppBackState(
    val exitDialogVisible: Boolean = false,
    val sidebarOpen: Boolean = false,
    val hasSecondaryState: Boolean = false,
    val isTopLevelRoute: Boolean = true,
    val isHomeRoute: Boolean = true,
    val opensSidebarOnBack: Boolean = false
)

/**
 * Ergebnis der kontextabhängigen D-Pad-LEFT-Prüfung (NAV-001).
 */
enum class LeftKeyAction {
    CONSUME_IN_DIALOG,
    KEEP_IN_SIDEBAR,
    PASS_THROUGH,
    MOVED_IN_CONTENT,
    OPEN_SIDEBAR
}

/**
 * Zentrale, plattformneutrale Navigations- und Back-Handling-Logik für Plexflix (NAV-001).
 */
object AppNavigationPolicy {

    /** Top-level routes whose state survives a switch to Home (M5 K3). */
    private val ROUTES_KEEPING_STATE_ON_HOME = setOf(TopLevelRoutes.DISCOVER)

    /**
     * M5 K3: going Home pops the current top-level page. Discover keeps its state (scroll position, loaded feed), so
     * the next entry through the sidebar (`restoreState`) comes back where the user left it. Other pages unchanged.
     */
    fun keepsStateWhenGoingHome(route: String?): Boolean = route in ROUTES_KEEPING_STATE_ON_HOME

    /** Top-level pages whose screen sets its own entry focus (start, scroll restore, BACK restore). */
    private val ROUTES_WITH_SCREEN_ENTRY_FOCUS = setOf(TopLevelRoutes.DISCOVER, TopLevelRoutes.SEARCH)

    /**
     * V1: exactly one owner for the entry focus of a top-level page. For these routes the screen owns it and the shell
     * stays out; a parallel shell request (move down, clear focus, container focus) raced the screen's request.
     * Other top-level pages keep the shell's content focus requester.
     */
    fun screenOwnsEntryFocus(route: String?): Boolean = route in ROUTES_WITH_SCREEN_ENTRY_FOCUS

    /**
     * DISC-003: selecting the page that is already shown only closes the sidebar. The screen is not rebuilt, so its
     * own entry focus never runs again; the shell restores the element that was focused when the sidebar opened.
     */
    fun sidebarReselectsCurrentPage(currentRoute: String?, selectedRoute: String): Boolean =
        currentRoute == selectedRoute && screenOwnsEntryFocus(selectedRoute)

    /**
     * Löst die Android-Back-Taste streng nach Priorität auf:
     * 1. Exit-Dialog schließen
     * 2. Geöffnetes Menü schließen
     * 3. Sekundären Zustand (Dialog/Overlay/IME) schließen
     * 4. Von Detailseiten zurücknavigieren
     * 5. Von Top-Level-Unterseiten zu Home zurückkehren
     * 6. Erst auf Home den Exit-Bestätigungsdialog öffnen (niemals direkt beenden)
     */
    fun resolveBackAction(state: AppBackState): BackAction = when {
        state.exitDialogVisible -> BackAction.DISMISS_EXIT_DIALOG
        state.sidebarOpen -> BackAction.CLOSE_SIDEBAR
        state.hasSecondaryState -> BackAction.DISMISS_SECONDARY_STATE
        !state.isTopLevelRoute -> BackAction.NAVIGATE_BACK
        state.isHomeRoute || state.opensSidebarOnBack -> BackAction.OPEN_SIDEBAR
        else -> BackAction.NAVIGATE_HOME
    }

    /**
     * Entscheidet, ob D-Pad LEFT den Fokus im Inhalt bewegt oder am linken Rand das Menü öffnet.
     */
    fun resolveLeftKeyAction(
        showSidebarHost: Boolean,
        sidebarOpen: Boolean,
        exitDialogVisible: Boolean,
        movedFocusLeftInContent: Boolean
    ): LeftKeyAction = when {
        exitDialogVisible -> LeftKeyAction.CONSUME_IN_DIALOG
        sidebarOpen -> LeftKeyAction.KEEP_IN_SIDEBAR
        !showSidebarHost -> LeftKeyAction.PASS_THROUGH
        movedFocusLeftInContent -> LeftKeyAction.MOVED_IN_CONTENT
        else -> LeftKeyAction.OPEN_SIDEBAR
    }
}
