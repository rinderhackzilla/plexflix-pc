package com.plexcinema.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretRedactorTest {
    @Test
    fun `redacts sensitive headers case insensitively`() {
        assertTrue(SecretRedactor.isSensitiveHeader("X-Plex-Token"))
        assertTrue(SecretRedactor.isSensitiveHeader("x-api-key"))
        assertTrue(SecretRedactor.isSensitiveHeader("Cookie"))
        assertFalse(SecretRedactor.isSensitiveHeader("Accept"))
        assertEquals("***REDACTED***", SecretRedactor.redactHeader("X-Plex-Token", "secret123"))
        assertEquals("application/json", SecretRedactor.redactHeader("Accept", "application/json"))
    }

    @Test
    fun `redacts token query parameters and bearer strings`() {
        val raw = "https://192-168-1-10.abc.plex.direct:32400/video/start.m3u8?X-Plex-Token=mySecretToken&quality=100"
        val cleaned = SecretRedactor.redactUrlOrText(raw)
        assertFalse(cleaned.contains("mySecretToken"))
        assertTrue(cleaned.contains("X-Plex-Token=***REDACTED***"))
        assertTrue(cleaned.contains("quality=100"))
    }

    @Test
    fun `redacts deviceJWT query parameter and raw JWT strings`() {
        val fakeJwt = "eyJhbGciOiJFZERTQSIsInR5cCI6IkpXVCJ9.eyJhdWQiOiJwbGV4LnR2IiwiaXNzIjoiYWJjZGVmZ2gtaWoifQ.signaturePart1234567890"
        val url = "https://clients.plex.tv/api/v2/pins/12345?code=ABCD&deviceJWT=$fakeJwt"
        val cleanedUrl = SecretRedactor.redactUrlOrText(url)
        assertFalse(cleanedUrl.contains(fakeJwt))
        assertFalse(cleanedUrl.contains("ABCD"))
        assertTrue(cleanedUrl.contains("deviceJWT=***REDACTED***"))
        assertTrue(cleanedUrl.contains("code=***REDACTED***"))

        val cleanedText = SecretRedactor.redactUrlOrText("Token=$fakeJwt")
        assertFalse(cleanedText.contains(fakeJwt))
        assertTrue(cleanedText.contains("***REDACTED_JWT***"))
    }
}
