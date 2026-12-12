package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AvailabilityStatusRequestabilityTest {
    @Test fun `only UNKNOWN and DELETED are requestable (E-S-9)`() {
        val requestable = AvailabilityStatus.entries.filter { it.isRequestable }
        assertEquals(listOf(AvailabilityStatus.UNKNOWN, AvailabilityStatus.DELETED), requestable)
        listOf(
            AvailabilityStatus.PENDING, AvailabilityStatus.PROCESSING, AvailabilityStatus.PARTIALLY_AVAILABLE,
            AvailabilityStatus.AVAILABLE, AvailabilityStatus.BLOCKLISTED,
        ).forEach { assertEquals("$it", false, it.isRequestable) }
    }

    @Test fun `season selection uses the same rule`() {
        AvailabilityStatus.entries.forEach { status ->
            assertEquals("$status", status.isRequestable, SeerrTvSeason(1, "Staffel 1", status = status).isSelectableForRequest)
        }
    }
}
