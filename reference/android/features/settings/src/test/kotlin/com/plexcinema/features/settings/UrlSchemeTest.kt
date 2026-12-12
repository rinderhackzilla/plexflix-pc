package com.plexcinema.features.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class UrlSchemeTest {
    @Test
    fun `split keeps the address without protocol`() {
        assertEquals(UrlScheme.HTTP to "192.168.250.163:5055", splitScheme("http://192.168.250.163:5055"))
        assertEquals(UrlScheme.HTTPS to "seerr.example.com", splitScheme("https://seerr.example.com"))
        assertEquals(UrlScheme.HTTPS to "seerr.example.com", splitScheme("seerr.example.com"))
    }

    @Test
    fun `join adds the picked protocol, a typed one wins, blank stays blank`() {
        assertEquals("https://seerr.example.com", joinScheme(UrlScheme.HTTPS, " seerr.example.com/ "))
        assertEquals("http://192.168.250.163:5055", joinScheme(UrlScheme.HTTP, "192.168.250.163:5055"))
        assertEquals("http://host", joinScheme(UrlScheme.HTTPS, "http://host"))
        assertEquals("", joinScheme(UrlScheme.HTTP, "  "))
    }
}
