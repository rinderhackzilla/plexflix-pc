package com.plexcinema.domain.artwork

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoContrastTest {
    private val clear = 0x00000000
    private val navy = 0xFF1C2B4A.toInt()
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val red = 0xFFD81F26.toInt()
    private val yellow = 0xFFF5D90A.toInt()

    private fun logo(vararg parts: Pair<Int, Int>) = parts.flatMap { (color, count) -> List(count) { color } }.toIntArray()

    @Test
    fun darkLogosTurnWhite() {
        assertTrue(LogoContrast.needsWhite(logo(clear to 80, navy to 20)))
        assertTrue(LogoContrast.needsWhite(logo(clear to 50, black to 48, white to 2)))
    }

    @Test
    fun readableAndMulticolourLogosKeepTheirColours() {
        assertFalse(LogoContrast.needsWhite(logo(clear to 80, white to 20)))
        assertFalse(LogoContrast.needsWhite(logo(clear to 80, red to 20)))
        assertFalse(LogoContrast.needsWhite(logo(black to 70, yellow to 30)))
    }

    @Test
    fun anEmptyImageStaysAsItIs() {
        assertFalse(LogoContrast.needsWhite(logo(clear to 100)))
        assertFalse(LogoContrast.needsWhite(IntArray(0)))
    }
}
