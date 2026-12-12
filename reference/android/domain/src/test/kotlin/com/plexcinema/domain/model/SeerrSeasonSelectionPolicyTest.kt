package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeerrSeasonSelectionPolicyTest {

    private val sampleSeasons = listOf(
        SeerrTvSeason(1, "Staffel 1", 10, AvailabilityStatus.AVAILABLE),
        SeerrTvSeason(2, "Staffel 2", 10, AvailabilityStatus.PENDING),
        SeerrTvSeason(3, "Staffel 3", 8, AvailabilityStatus.UNKNOWN),
        SeerrTvSeason(4, "Staffel 4", 8, AvailabilityStatus.UNKNOWN),
        SeerrTvSeason(0, "Specials", 3, AvailabilityStatus.UNKNOWN)
    )

    @Test
    fun `single and multi season toggle respects selectable status and allows explicit Specials selection`() {
        var selected = emptySet<Int>()

        // Already AVAILABLE (Season 1) and PENDING (Season 2) cannot be toggled
        selected = SeerrSeasonSelectionPolicy.toggleSeason(selected, sampleSeasons[0])
        selected = SeerrSeasonSelectionPolicy.toggleSeason(selected, sampleSeasons[1])
        assertTrue(selected.isEmpty())

        // Single regular season (Season 3)
        selected = SeerrSeasonSelectionPolicy.toggleSeason(selected, sampleSeasons[2])
        assertEquals(setOf(3), selected)
        assertEquals(listOf(3), SeerrSeasonSelectionPolicy.resolveValidSelection(sampleSeasons, selected))

        // Multi-season (Season 3 + 4) + explicit Specials (Season 0)
        selected = SeerrSeasonSelectionPolicy.toggleSeason(selected, sampleSeasons[3])
        selected = SeerrSeasonSelectionPolicy.toggleSeason(selected, sampleSeasons[4])
        assertEquals(listOf(0, 3, 4), SeerrSeasonSelectionPolicy.resolveValidSelection(sampleSeasons, selected))
        assertEquals("Staffeln 3, 4 + Specials (Staffel 0)", SeerrSeasonSelectionPolicy.formatSelectionSummary(selected))

        // Untoggle Season 3
        selected = SeerrSeasonSelectionPolicy.toggleSeason(selected, sampleSeasons[2])
        assertEquals(setOf(0, 4), selected)
    }

    @Test
    fun `selectAllRegularSelectable selects only requestable regular seasons and excludes Specials by default`() {
        val allRegular = SeerrSeasonSelectionPolicy.selectAllRegularSelectable(sampleSeasons)
        assertEquals(setOf(3, 4), allRegular)
        assertFalse(0 in allRegular)
        assertFalse(1 in allRegular)
        assertFalse(2 in allRegular)
    }

    @Test
    fun `resolveValidSelection rejects empty, already requested, or unknown season numbers`() {
        assertNull(SeerrSeasonSelectionPolicy.resolveValidSelection(sampleSeasons, emptySet()))
        assertNull(SeerrSeasonSelectionPolicy.resolveValidSelection(sampleSeasons, setOf(1)))
        assertNull(SeerrSeasonSelectionPolicy.resolveValidSelection(sampleSeasons, setOf(2, 3)))
        assertNull(SeerrSeasonSelectionPolicy.resolveValidSelection(sampleSeasons, setOf(99)))
    }

    @Test
    fun `applyRequestedStatus updates only newly requested seasons`() {
        val updated = SeerrSeasonSelectionPolicy.applyRequestedStatus(
            seasons = sampleSeasons,
            requestedSeasonNumbers = listOf(3),
            newStatus = AvailabilityStatus.PENDING
        )
        assertEquals(AvailabilityStatus.PENDING, updated.first { it.seasonNumber == 3 }.status)
        assertEquals(AvailabilityStatus.UNKNOWN, updated.first { it.seasonNumber == 4 }.status)
        assertFalse(updated.first { it.seasonNumber == 3 }.isSelectableForRequest)
        assertTrue(updated.first { it.seasonNumber == 4 }.isSelectableForRequest)
    }
}
