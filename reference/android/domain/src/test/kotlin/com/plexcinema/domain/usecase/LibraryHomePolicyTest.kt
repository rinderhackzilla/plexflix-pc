package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.EpisodeContext
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LibraryHomePolicyTest {

    private fun movie(id: String, genre: String, watched: Boolean = false, collection: String? = null) = MediaItem(
        id = id, title = id, year = 2020, type = MediaType.MOVIE, overview = "", runtimeMinutes = 100,
        genres = listOf(genre), viewCount = if (watched) 1 else 0, lastViewedAtEpochSec = if (watched) 100L else null,
        backdropUrl = "https://x/$id.jpg", collections = listOfNotNull(collection)
    )

    private fun show(id: String, watched: Int, total: Int = 10) = MediaItem(
        id = id, title = id, year = 2020, type = MediaType.SERIES, overview = "", runtimeMinutes = 45,
        genres = listOf("Drama"), leafCount = total, viewedLeafCount = watched, backdropUrl = "https://x/$id.jpg",
        lastViewedAtEpochSec = if (watched > 0) watched.toLong() else null
    )

    @Test
    fun `movie library - hero from unseen titles, genre rows follow the profile, started collections first`() {
        val items = listOf(
            movie("w1", "Krimi", watched = true, collection = "Bond"),
            movie("w2", "Krimi", watched = true),
            movie("w3", "Krimi", watched = true)
        ) + (1..12).map { movie("k$it", "Krimi", collection = if (it == 1) "Bond" else null) } +
            (1..6).map { movie("c$it", "Komödie", collection = if (it == 1) "Pixar" else null) }

        val content = LibraryHomePolicy.build(items, emptyList(), Random(1))

        assertEquals(5, content.hero.size)
        assertTrue(content.hero.none { it.viewCount > 0 })
        assertEquals("Weil du gern Krimi schaust", content.rows.first().title)
        assertTrue(content.rows.flatMap { it.items }.none { it in content.hero })
        assertEquals(listOf("Bond", "Pixar"), content.collectionTitles)
    }

    @Test
    fun `series library - recommendations, never watched and unfinished outside continue watching`() {
        val items = (1..8).map { show("new$it", watched = 0) } +
            listOf(show("half", watched = 4), show("onDeck", watched = 2), show("done", watched = 10))
        val onDeckEpisode = show("ep", watched = 0).copy(
            episodeContext = EpisodeContext(episodeRatingKey = "ep", seriesRatingKey = "onDeck")
        )

        val content = LibraryHomePolicy.build(items, listOf(onDeckEpisode), Random(1))

        assertEquals(5, content.hero.size)
        assertEquals(listOf("lib_recommended"), content.rows.map { it.id }.filter { it == "lib_recommended" })
        val unfinished = content.rows.first { it.id == "lib_unfinished" }.items.map { it.id }
        assertEquals(listOf("half"), unfinished)
        assertFalse(content.hero.any { it.id == "done" })
    }

    @Test
    fun `without a viewing history the picks are random but stable for one seed`() {
        val items = (1..20).map { movie("m$it", "Drama") }
        assertEquals(
            LibraryHomePolicy.build(items, emptyList(), Random(7)).hero,
            LibraryHomePolicy.build(items, emptyList(), Random(7)).hero
        )
        assertEquals(5, LibraryHomePolicy.build(items, emptyList(), Random(7)).hero.size)
    }
}
