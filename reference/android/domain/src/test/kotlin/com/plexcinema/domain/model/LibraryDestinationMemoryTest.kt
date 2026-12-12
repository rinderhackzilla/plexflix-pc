package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryDestinationMemoryTest {
    @Test fun firstVisitDefaultsToHome() = assertEquals(LibraryDestination.HOME, LibraryDestinationMemory().destinationFor("7"))

    @Test fun remembersEachLibraryIndependently() {
        val memory = LibraryDestinationMemory()
        memory.remember("movies", LibraryDestination.BROWSE)
        memory.remember("anime", LibraryDestination.COLLECTIONS)
        assertEquals(LibraryDestination.BROWSE, memory.destinationFor("movies"))
        assertEquals(LibraryDestination.COLLECTIONS, memory.destinationFor("anime"))
    }
}
