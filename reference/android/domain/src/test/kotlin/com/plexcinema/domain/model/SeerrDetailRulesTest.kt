package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** M5 SE1 field and status rules (synthetic values; live cases are in `SeerrMediaDetailFixtureTest`). */
class SeerrDetailRulesTest {

    @Test
    fun `certification prefers type 3, then 4, then 5, then others, skips empty values, keeps 0`() {
        fun e(type: Int?, v: String) = SeerrCertificationEntry(type, v)
        assertEquals("FSK 6", SeerrDetailRules.certification(listOf(e(1, "16"), e(5, "12"), e(4, "6"), e(3, ""))))
        assertEquals("FSK 16", SeerrDetailRules.certification(listOf(e(1, "16"), e(3, " "))))
        assertEquals("FSK 0", SeerrDetailRules.certification(listOf(e(3, "0"))))
        assertEquals("FSK 12", SeerrDetailRules.certification(listOf(e(null, "12"))))
        assertNull(SeerrDetailRules.certification(listOf(e(3, ""))))
        assertNull(SeerrDetailRules.certification(emptyList()))
    }

    @Test
    fun `rating needs 50 votes, runtime only for movies`() {
        assertEquals(7.1, SeerrDetailRules.rating(7.1, 50)!!, 0.0)
        assertNull(SeerrDetailRules.rating(7.1, 49))
        assertNull(SeerrDetailRules.rating(0.0, 500))
        assertNull(SeerrDetailRules.rating(null, 500))
        assertEquals(107, SeerrDetailRules.runtime(MediaType.MOVIE, 107))
        assertNull(SeerrDetailRules.runtime(MediaType.MOVIE, 0))
        assertNull(SeerrDetailRules.runtime(MediaType.SERIES, 45))
    }

    @Test
    fun `season status - known media status wins, else active request status, never media codes from requests`() {
        // Media status from mediaInfo.seasons (Seerr MediaStatus).
        assertEquals(AvailabilityStatus.AVAILABLE, SeerrDetailRules.seasonStatus(5, listOf(1)))
        assertEquals(AvailabilityStatus.DELETED, SeerrDetailRules.seasonStatus(7, emptyList()))
        assertEquals(AvailabilityStatus.BLOCKLISTED, SeerrDetailRules.seasonStatus(6, emptyList()))
        // Missing or UNKNOWN → active request statuses (Seerr MediaRequestStatus).
        assertEquals(AvailabilityStatus.PENDING, SeerrDetailRules.seasonStatus(null, listOf(1)))
        assertEquals(AvailabilityStatus.PROCESSING, SeerrDetailRules.seasonStatus(null, listOf(2)))
        assertEquals(AvailabilityStatus.PROCESSING, SeerrDetailRules.seasonStatus(1, listOf(1, 2)))
        // 3 DECLINED, 4 FAILED, 5 COMPLETED are no active request.
        assertEquals(AvailabilityStatus.UNKNOWN, SeerrDetailRules.seasonStatus(null, listOf(3, 4, 5)))
        assertEquals(AvailabilityStatus.UNKNOWN, SeerrDetailRules.seasonStatus(null, emptyList()))
    }

    @Test
    fun `blocklisted seasons are not requestable, deleted ones are`() {
        assertFalse(SeerrTvSeason(1, "Staffel 1", 8, AvailabilityStatus.BLOCKLISTED).isSelectableForRequest)
        assertTrue(SeerrTvSeason(1, "Staffel 1", 8, AvailabilityStatus.DELETED).isSelectableForRequest)
        assertEquals(AvailabilityStatus.BLOCKLISTED, AvailabilityStatus.fromSeerrCode(6))
        assertEquals(AvailabilityStatus.DELETED, AvailabilityStatus.fromSeerrCode(7))
    }
}
