package com.plexcinema.domain.model

/**
 * Deterministische Navigationsentscheidung für Plex-Mediatheken anhand stabiler
 * Plex-`librarySectionId` (Velvet Gallery 2.0 · D1).
 *
 * Verhindert das fehlerhafte Wiederherstellen alter Mediatheken durch `restoreState` /
 * `launchSingleTop` auf der parametrisierten Route `library_section/{sectionId}`.
 */
sealed interface LibrarySectionNavigationAction {
    /** Nutzer wählte die bereits aktive Mediathek erneut → nur Sidebar schließen & Inhalt fokussieren. */
    data object CloseSidebarOnly : LibrarySectionNavigationAction

    /** Frische Navigation zur stabilen `librarySectionId` ohne `restoreState`/`launchSingleTop`. */
    data class NavigateFresh(
        val route: String,
        val sectionId: String
    ) : LibrarySectionNavigationAction
}

object LibraryNavigationPolicy {

    const val LIBRARY_SECTION_ROUTE_PATTERN = "library/{sectionId}/{destination}"

    fun resolveSectionNavigation(
        target: PlexLibrarySection,
        currentRoute: String,
        activeLibraryId: String?
    ): LibrarySectionNavigationAction {
        val cleanId = target.id.trim()
        require(cleanId.isNotBlank()) { "librarySectionId darf nicht leer sein" }
        if (currentRoute == LIBRARY_SECTION_ROUTE_PATTERN && activeLibraryId == cleanId) {
            return LibrarySectionNavigationAction.CloseSidebarOnly
        }
        return LibrarySectionNavigationAction.NavigateFresh(
            route = "library/$cleanId/${LibraryDestination.HOME.routeSegment}",
            sectionId = cleanId
        )
    }

    fun findSectionById(
        libraries: List<PlexLibrarySection>,
        sectionId: String
    ): PlexLibrarySection? = libraries.firstOrNull { it.id == sectionId }
}
