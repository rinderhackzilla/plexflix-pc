package com.plexcinema.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogoSelectorTest {

    @Test
    fun `prefers matching german logo over english and original language`() {
        val candidates = listOf(
            LogoCandidate("https://cdn/orig.png", language = "ja", isOriginalLanguage = true, width = 800, height = 300),
            LogoCandidate("https://cdn/en.png", language = "en", width = 800, height = 300),
            LogoCandidate("https://cdn/de.png", language = "de", width = 640, height = 240)
        )
        assertEquals("https://cdn/de.png", LogoSelector.selectBest(candidates, preferredLanguage = "de"))
    }

    @Test
    fun `falls back to english then original language when german is unavailable`() {
        val enFallback = listOf(
            LogoCandidate("https://cdn/orig.png", language = "fr", isOriginalLanguage = true),
            LogoCandidate("https://cdn/en.png", language = "en")
        )
        assertEquals("https://cdn/en.png", LogoSelector.selectBest(enFallback, preferredLanguage = "de"))

        val origFallback = listOf(
            LogoCandidate("https://cdn/es.png", language = "es", isOriginalLanguage = false),
            LogoCandidate("https://cdn/ja.png", language = "ja", isOriginalLanguage = true)
        )
        assertEquals("https://cdn/ja.png", LogoSelector.selectBest(origFallback, preferredLanguage = "de"))
    }

    @Test
    fun `rejects wrong title candidates and unsuitable aspect ratios, returning null when none valid`() {
        val invalid = listOf(
            LogoCandidate("https://cdn/wrong.png", language = "de", titleMatches = false),
            LogoCandidate("https://cdn/tall.png", language = "de", aspectRatio = 0.2f),
            LogoCandidate("", language = "de")
        )
        assertNull(LogoSelector.selectBest(invalid, preferredLanguage = "de"))
    }

    @Test
    fun `selection is stable independent of input ordering and prefers transparent png and higher resolution`() {
        val a = LogoCandidate("https://cdn/low.jpg", language = "en", isTransparentPng = false, width = 400, height = 150)
        val b = LogoCandidate("https://cdn/med.png", language = "en", isTransparentPng = true, width = 400, height = 150)
        val c = LogoCandidate("https://cdn/high.png", language = "en", isTransparentPng = true, width = 800, height = 300)

        assertEquals("https://cdn/high.png", LogoSelector.selectBest(listOf(a, b, c), preferredLanguage = "de"))
        assertEquals("https://cdn/high.png", LogoSelector.selectBest(listOf(c, b, a), preferredLanguage = "de"))
    }
}
