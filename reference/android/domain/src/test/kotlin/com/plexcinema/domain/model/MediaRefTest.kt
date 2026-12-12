package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaRefTest {
    @Test
    fun `maps seerr numeric codes to availability status`() {
        assertEquals(AvailabilityStatus.UNKNOWN, AvailabilityStatus.fromSeerrCode(1))
        assertEquals(AvailabilityStatus.PENDING, AvailabilityStatus.fromSeerrCode(2))
        assertEquals(AvailabilityStatus.PROCESSING, AvailabilityStatus.fromSeerrCode(3))
        assertEquals(AvailabilityStatus.PARTIALLY_AVAILABLE, AvailabilityStatus.fromSeerrCode(4))
        assertEquals(AvailabilityStatus.AVAILABLE, AvailabilityStatus.fromSeerrCode(5))
        assertEquals(AvailabilityStatus.BLOCKLISTED, AvailabilityStatus.fromSeerrCode(6))
        assertEquals(AvailabilityStatus.DELETED, AvailabilityStatus.fromSeerrCode(7))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects blank serverId in MediaRef`() {
        MediaRef(serverId = " ", ratingKey = "123")
    }
}
