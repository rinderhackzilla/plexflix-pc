package com.plexcinema.data.security

import org.junit.Assert.assertTrue
import org.junit.Test

class SecretPersistenceRedactionTest {
    @Test
    fun `validates header and query parameter redaction without leaking sentinel`() {
        val (headerOk, queryOk) = SecretValidationReport.checkRedaction("plexflix-adr006-test-sentinel-v1")
        assertTrue(headerOk)
        assertTrue(queryOk)
    }
}
