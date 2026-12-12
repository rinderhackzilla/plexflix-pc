package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {

    @Test
    fun `fromId resolves DE and EN case-insensitively and defaults to DE`() {
        assertEquals(AppLanguage.DE, AppLanguage.fromId("de"))
        assertEquals(AppLanguage.DE, AppLanguage.fromId("DE"))
        assertEquals(AppLanguage.EN, AppLanguage.fromId("en"))
        assertEquals(AppLanguage.EN, AppLanguage.fromId(" EN "))
        assertEquals(AppLanguage.DE, AppLanguage.fromId(null))
        assertEquals(AppLanguage.DE, AppLanguage.fromId("fr"))
    }

    @Test
    fun `language tags and native labels match canonical DE and EN values`() {
        assertEquals("de", AppLanguage.DE.languageTag)
        assertEquals("Deutsch", AppLanguage.DE.nativeLabel)
        assertEquals("en", AppLanguage.EN.languageTag)
        assertEquals("English", AppLanguage.EN.nativeLabel)
    }
}
