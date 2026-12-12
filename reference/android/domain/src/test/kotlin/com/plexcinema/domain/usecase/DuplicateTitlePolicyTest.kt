package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DuplicateTitlePolicyTest {
    private fun movie(id: String, title: String, year: Int, vararg badges: String) = MediaItem(
        id = id, title = title, year = year, type = MediaType.MOVIE, overview = "", runtimeMinutes = null,
        badges = badges.toList()
    )

    @Test
    fun onlyTitlesThatExistTwiceGetTheirResolution() {
        val uhd = movie("1", "Dune", 2021, "4K", "TrueHD")
        val hd = movie("2", "dune ", 2021, "1080p", "DD+")
        val remake = movie("3", "Dune", 1984, "1080p")
        val keys = DuplicateTitlePolicy.duplicateKeys(listOf(uhd, hd, remake, uhd))

        assertEquals("4K", DuplicateTitlePolicy.resolutionBadge(uhd, keys))
        assertEquals("1080p", DuplicateTitlePolicy.resolutionBadge(hd, keys))
        assertNull(DuplicateTitlePolicy.resolutionBadge(remake, keys))
        // Without a resolution the audio badge must not show up instead.
        assertNull(DuplicateTitlePolicy.resolutionBadge(movie("4", "Dune", 2021, "AAC"), keys))
    }
}
