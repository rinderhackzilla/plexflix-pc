package com.plexcinema.core.designsystem.components

import com.plexcinema.core.designsystem.R
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryBrowseLabelTest {
    @Test
    fun `movie libraries say all movies, show libraries all series`() {
        assertEquals(R.string.nav_library_all_movies, libraryBrowseLabelRes("movie"))
        assertEquals(R.string.nav_library_all_series, libraryBrowseLabelRes("show"))
        assertEquals(R.string.nav_library_browse, libraryBrowseLabelRes("photo"))
    }
}
