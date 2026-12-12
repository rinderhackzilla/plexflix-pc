package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.PlexExtra
import com.plexcinema.domain.model.PlexExtraSource
import com.plexcinema.domain.model.PlexExtraType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlexTrailerSelectorTest {

    @Test
    fun `filters out non-trailer extras and selects trailer`() {
        val extras = listOf(
            PlexExtra("101", "/library/metadata/101", "Deleted Scene 1", PlexExtraType.DELETED_SCENE, "deletedScene"),
            PlexExtra("102", "/library/metadata/102", "Director Interview", PlexExtraType.INTERVIEW, "interview"),
            PlexExtra("103", "/library/metadata/103", "Behind the Scenes", PlexExtraType.BEHIND_THE_SCENES, "behindTheScenes"),
            PlexExtra("104", "/library/metadata/104", "Featurette", PlexExtraType.FEATURETTE, "featurette"),
            PlexExtra(
                ratingKey = "105",
                key = "/library/metadata/105",
                title = "Offizieller Trailer",
                type = PlexExtraType.TRAILER,
                subtype = "trailer",
                durationMs = 145_000L,
                source = PlexExtraSource.LICENSED_AUTOMATIC,
                provider = "iva"
            )
        )

        val selected = PlexTrailerSelector.selectBest(extras, preferredLanguage = "de")
        assertEquals("105", selected?.ratingKey)
        assertEquals("Offizieller Trailer", selected?.title)
        assertTrue(selected?.isOfficial == true)
    }

    @Test
    fun `returns null for empty extras or non-trailer-only extras`() {
        assertNull(PlexTrailerSelector.selectBest(emptyList()))
        assertNull(
            PlexTrailerSelector.selectBest(
                listOf(PlexExtra("201", "/library/metadata/201", "Featurette", PlexExtraType.FEATURETTE, "featurette"))
            )
        )
    }

    @Test
    fun `prefers local trailer over unknown source and handles missing optional metadata`() {
        val extras = listOf(
            PlexExtra(
                ratingKey = "301",
                key = "/library/metadata/301",
                title = "Trailer A",
                type = PlexExtraType.TRAILER,
                subtype = "trailer",
                source = PlexExtraSource.UNKNOWN
            ),
            PlexExtra(
                ratingKey = "302",
                key = "/library/metadata/302",
                title = "Trailer Local",
                type = PlexExtraType.TRAILER,
                subtype = "trailer",
                partKey = "/library/parts/999/1/file.mp4",
                source = PlexExtraSource.LOCAL
            )
        )

        val selected = PlexTrailerSelector.selectBest(extras)
        assertEquals("302", selected?.ratingKey)
        assertNull(selected?.durationMs)
        assertNull(selected?.thumbUrl)
        assertNull(selected?.isOfficial)
    }
}
