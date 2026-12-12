package com.plexcinema.domain.model

/** The three persistent contextual destinations inside one Plex library. */
enum class LibraryDestination(val routeSegment: String) {
    HOME("home"),
    BROWSE("browse"),
    COLLECTIONS("collections");

    companion object {
        fun fromRouteSegment(value: String?): LibraryDestination =
            entries.firstOrNull { it.routeSegment == value } ?: HOME
    }
}

/** Session-only second-level destination memory; cold starts deliberately default to Home. */
class LibraryDestinationMemory(
    private val defaultDestination: LibraryDestination = LibraryDestination.HOME
) {
    private val destinations = mutableMapOf<String, LibraryDestination>()

    fun destinationFor(sectionId: String): LibraryDestination = destinations[sectionId] ?: defaultDestination

    fun remember(sectionId: String, destination: LibraryDestination) {
        require(sectionId.isNotBlank()) { "librarySectionId darf nicht leer sein" }
        destinations[sectionId] = destination
    }
}
