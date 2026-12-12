package com.plexcinema.domain.model

/**
 * Route strings of the top-level pages (sidebar destinations). Single source for the app's NavHost and for
 * [AppNavigationPolicy], so a policy decision can never drift from the route it is about (Navigation State Hardening).
 */
object TopLevelRoutes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val LIBRARY_SECTION = "library/{sectionId}/{destination}"
    const val DISCOVER = "discover"
    const val SEARCH = "search"
    const val SETTINGS = "settings"

    /** Pages with the top bar; everything else (detail, player, dialogs as routes) is a child page. */
    val ALL: Set<String> = setOf(HOME, LIBRARY, LIBRARY_SECTION, DISCOVER, SEARCH, SETTINGS)

    fun isTopLevel(route: String?): Boolean = route in ALL

    /** Concrete route for [LIBRARY_SECTION]. */
    fun librarySection(sectionId: String, destination: LibraryDestination): String =
        "library/$sectionId/${destination.routeSegment}"
}
