package com.plexcinema.domain.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/**
 * Parity with the design reference `referenz-extraktion.py`. The expected values in
 * `resources/artwork/expected.json` were produced by running the reference on the same PNGs.
 */
class ArtworkPaletteExtractorTest {

    private fun load(name: String): ArgbRows {
        val img: BufferedImage = javaClass.getResourceAsStream("/artwork/$name.png").use { ImageIO.read(it) }
        return object : ArgbRows {
            override val width = img.width
            override val height = img.height
            override fun readRow(y: Int, dst: IntArray) {
                img.getRGB(0, y, width, 1, dst, 0, width)
            }
        }
    }

    private val expected: Map<String, Map<String, String>> by lazy {
        val text = javaClass.getResourceAsStream("/artwork/expected.json")!!.bufferedReader().readText()
        Regex("\"([\\w-]+)\":\\s*\\{([^}]*)\\}").findAll(text).associate { scene ->
            scene.groupValues[1] to Regex("\"(\\w+)\":\\s*\"([^\"]*)\"").findAll(scene.groupValues[2])
                .associate { it.groupValues[1] to it.groupValues[2] }
        }
    }

    private fun hex(argb: Int) = "#%06X".format(argb and 0xFFFFFF)

    @Test
    fun `palettes match the reference for all synthetic scenes`() {
        assertEquals(7, expected.size)
        for ((name, exp) in expected) {
            val p = ArtworkPaletteExtractor.extract(load(name))
            assertEquals("$name base", exp["base"], hex(p.base))
            assertEquals("$name accent", exp["accent"], hex(p.accent))
            assertEquals("$name velvet", exp["velvet"], hex(p.velvet))
            assertEquals("$name class", exp["cls"], p.contrastClass.name)
            val mode = if (exp["mode"] == "NEUTRAL") ArtworkFallbackMode.NEUTRAL else ArtworkFallbackMode.CHROMATIC_VELVET
            assertEquals("$name mode", mode, p.fallbackMode)
        }
    }

    @Test
    fun `all contrast classes and the neutral branch are covered`() {
        val classes = expected.values.map { it["cls"] }.toSet()
        assertEquals(ArtworkContrastClass.entries.map { it.name }.toSet(), classes)
        assertTrue(expected.values.any { it["mode"] == "NEUTRAL" })
    }

    @Test
    fun `extraction is deterministic and the fingerprint separates images`() {
        val a1 = ArtworkPaletteExtractor.sample(load("red"))
        val a2 = ArtworkPaletteExtractor.sample(load("red"))
        val b = ArtworkPaletteExtractor.sample(load("olive"))
        assertEquals(a1.fingerprint, a2.fingerprint)
        assertNotEquals(a1.fingerprint, b.fingerprint)
        assertEquals(ArtworkPaletteExtractor.extract(a1), ArtworkPaletteExtractor.extract(a2))
    }

    @Test
    fun `poster fallback keeps its mode, colorless poster stays neutral`() {
        assertEquals(ArtworkFallbackMode.POSTER_FALLBACK, ArtworkPaletteExtractor.extract(load("red"), ArtworkFallbackMode.POSTER_FALLBACK).fallbackMode)
        assertEquals(ArtworkFallbackMode.NEUTRAL, ArtworkPaletteExtractor.extract(load("grey"), ArtworkFallbackMode.POSTER_FALLBACK).fallbackMode)
    }

    @Test
    fun `artwork palettes stay inside the normalisation bounds`() {
        for (name in expected.keys) {
            val p = ArtworkPaletteExtractor.extract(load(name))
            if (p.fallbackMode == ArtworkFallbackMode.NEUTRAL) continue
            val base = Oklch.toLch(p.base)
            val accent = Oklch.toLch(p.accent)
            val velvet = Oklch.toLch(p.velvet)
            // Gamut mapping may only lower chroma; L stays at the class level (+-0.01 for 8-bit rounding).
            assertTrue("$name base L", base.l in 0.215..0.285)
            assertTrue("$name base C", base.c <= .066 + .005)
            assertTrue("$name accent C", accent.c <= .092 + .005)
            assertTrue("$name velvet C", velvet.c <= .034 + .005)
            assertTrue("$name accent brighter", accent.l > base.l)
            assertTrue("$name velvet darker", velvet.l < base.l)
        }
    }
}
