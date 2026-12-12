package com.plexcinema.domain.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ArtworkEnvironmentModelTest {

    // --- Identity ---

    @Test
    fun `plex identity ignores host, size and token`() {
        val a = ArtworkIdentity.fromUrl(
            "https://10-0-0-2.abc.plex.direct:32400/photo/:/transcode?width=1280&height=720&minSize=1&upscale=1&url=%2Flibrary%2Fmetadata%2F42%2Fart%2F1700000000",
            "srv1",
        )
        val b = ArtworkIdentity.fromUrl(
            "https://relay.plex.direct:8443/photo/:/transcode?url=%2Flibrary%2Fmetadata%2F42%2Fart%2F1700000000&width=640&height=360&X-Plex-Token=secret",
            "srv1",
        )
        assertEquals(a, b)
        assertEquals("plex:srv1:/library/metadata/42/art/1700000000", a.sourceKey)
        assertTrue("secret" !in b.sourceKey)
    }

    @Test
    fun `a new plex artwork path is a new identity, other servers are separate`() {
        val base = "https://h/photo/:/transcode?url=%2Flibrary%2Fmetadata%2F42%2Fart%2F"
        assertNotEquals(ArtworkIdentity.fromUrl(base + "1", "s"), ArtworkIdentity.fromUrl(base + "2", "s"))
        assertNotEquals(ArtworkIdentity.fromUrl(base + "1", "s"), ArtworkIdentity.fromUrl(base + "1", "t"))
    }

    @Test
    fun `tmdb identity ignores the size segment`() {
        assertEquals(
            ArtworkIdentity.fromUrl("https://image.tmdb.org/t/p/w1280/abc.jpg"),
            ArtworkIdentity.fromUrl("https://image.tmdb.org/t/p/original/abc.jpg"),
        )
        assertEquals("tmdb:/abc.jpg", ArtworkIdentity.fromUrl("https://image.tmdb.org/t/p/w780/abc.jpg").sourceKey)
    }

    @Test
    fun `generic urls drop token parameters`() {
        val id = ArtworkIdentity.fromUrl("https://cdn.example/a/b.jpg?token=x&v=3&width=10")
        assertEquals("url:/a/b.jpg?v=3", id.sourceKey)
    }

    // --- Cache ---

    private fun sample(fp: Long) = ArtworkSample(IntArray(96 * 54) { 0x804020 }, IntArray(64 * 36) { 0x804020 }, fp)

    @Test
    fun `same pixels under a new url are a cache hit, changed pixels under the same url are not`() {
        val cache = ArtworkPaletteCache()
        val idA = ArtworkIdentity("a")
        val idB = ArtworkIdentity("b")
        val p1 = cache.resolve(idA, sample(1), ArtworkFallbackMode.CHROMATIC_VELVET)
        assertSame(p1, cache.resolve(idB, sample(1), ArtworkFallbackMode.CHROMATIC_VELVET))
        assertEquals(1, cache.hits)
        cache.resolve(idA, sample(2), ArtworkFallbackMode.CHROMATIC_VELVET)
        assertEquals(2, cache.misses)
        assertEquals(2, cache.size)
    }

    @Test
    fun `last known palette is found by identity without the image`() {
        val cache = ArtworkPaletteCache()
        assertNull(cache.lastKnown(ArtworkIdentity("a")))
        val p = cache.resolve(ArtworkIdentity("a"), sample(5), ArtworkFallbackMode.CHROMATIC_VELVET)
        assertEquals(p, cache.lastKnown(ArtworkIdentity("a")))
        cache.clear()
        assertNull(cache.lastKnown(ArtworkIdentity("a")))
    }

    @Test
    fun `cache is bounded and evicts the least recently used entry`() {
        val cache = ArtworkPaletteCache(maxEntries = 3)
        for (i in 1..3) cache.resolve(ArtworkIdentity("k$i"), sample(i.toLong()), ArtworkFallbackMode.CHROMATIC_VELVET)
        cache.resolve(ArtworkIdentity("k1"), sample(1), ArtworkFallbackMode.CHROMATIC_VELVET) // touch 1
        cache.resolve(ArtworkIdentity("k4"), sample(4), ArtworkFallbackMode.CHROMATIC_VELVET)
        assertEquals(3, cache.size)
        assertNull(cache.lastKnown(ArtworkIdentity("k2")))
        assertNotNull(cache.lastKnown(ArtworkIdentity("k1")))
    }

    @Test
    fun `poster palettes are not served for backdrops of the same pixels`() {
        val cache = ArtworkPaletteCache()
        val poster = cache.resolve(ArtworkIdentity("p"), sample(9), ArtworkFallbackMode.POSTER_FALLBACK)
        val backdrop = cache.resolve(ArtworkIdentity("p"), sample(9), ArtworkFallbackMode.CHROMATIC_VELVET)
        assertEquals(ArtworkFallbackMode.POSTER_FALLBACK, poster.fallbackMode)
        assertEquals(ArtworkFallbackMode.CHROMATIC_VELVET, backdrop.fallbackMode)
    }

    // --- OKLCH and room transition ---

    private val teal = ArtworkPalette(0xFF0C2B20.toInt(), 0xFF113936.toInt(), 0xFF0B1B14.toInt())
    private val red = ArtworkPalette(0xFF421911.toInt(), 0xFF532801.toInt(), 0xFF28140F.toInt())
    private val blue = ArtworkPalette(0xFF122344.toInt(), 0xFF003557.toInt(), 0xFF0E1726.toInt())

    @Test
    fun `oklch midpoint of opposite hues keeps its chroma`() {
        val mid = Oklch.toLch(Oklch.mix(teal.base, red.base, .5f))
        val grey = Oklch.toLch(Oklch.blendSrgb(teal.base, red.base, .5f))
        val endsC = (Oklch.toLch(teal.base).c + Oklch.toLch(red.base).c) / 2
        assertTrue("oklch keeps ${mid.c} of $endsC", mid.c > endsC * .9)
        assertTrue("plain blend loses chroma (${grey.c})", grey.c < mid.c)
    }

    @Test
    fun `oklch hue takes the shorter arc and grey borrows the partner hue`() {
        val a = Oklch.toArgb(.26, .05, 350.0)
        val b = Oklch.toArgb(.26, .05, 30.0)
        val h = Oklch.toLch(Oklch.mix(a, b, .5f)).h
        assertTrue("hue $h near 10", abs(Oklch.floorMod(h - 10.0 + 180, 360.0) - 180) < 4)
        val grey = Oklch.toArgb(.26, 0.0, 0.0)
        val hg = Oklch.toLch(Oklch.mix(grey, b, .5f)).h
        assertTrue("hue $hg near 30", abs(hg - 30) < 6)
    }

    @Test
    fun `mix endpoints are exact`() {
        assertEquals(teal.base, Oklch.mix(teal.base, red.base, 0f))
        assertEquals(red.base, Oklch.mix(teal.base, red.base, 1f))
        assertEquals(teal, teal.mixOklch(red, 0f).copy(contrastClass = teal.contrastClass))
    }

    @Test
    fun `room transition crossfades three cached keyframes and is continuous`() {
        val t = RoomTransition.between(teal, red)
        assertEquals(3, t.keyframes.size)
        assertEquals(0 to 0f, t.segment(0f))
        assertEquals(teal, t.visible(0f))
        assertTrue(t.visible(1f).sameRoomAs(red))
        assertTrue(t.visible(.5f).sameRoomAs(t.keyframes[1]))
        var prev = t.visible(0f)
        for (i in 1..100) {
            val v = t.visible(i / 100f)
            for ((x, y) in listOf(prev.base to v.base, prev.accent to v.accent, prev.velvet to v.velvet)) {
                for (s in intArrayOf(16, 8, 0)) assertTrue(abs(((x shr s) and 0xFF) - ((y shr s) and 0xFF)) <= 2)
            }
            prev = v
        }
        assertEquals(1, RoomTransition.between(teal, teal).keyframes.size)
    }

    // --- Stage weights ---

    @Test
    fun `stage weights always sum to one and the target ends alone`() {
        val b = StageBlend.start("A", "B")
        for (i in 0..10) assertEquals(1f, b.weights(i / 10f).sumOf { it.second.toDouble() }.toFloat(), 1e-5f)
        assertEquals(listOf("A" to 0f, "B" to 1f), b.weights(1f))
    }

    @Test
    fun `interruption starts from the visible mix and caps the layers`() {
        val ab = StageBlend.start("A", "B")
        val bc = ab.interrupt(.4f, "C")
        val before = ab.weights(.4f).toMap()
        val after = bc.weights(0f).toMap()
        assertEquals(before["A"]!!, after["A"]!!, 1e-6f)
        assertEquals(before["B"]!!, after["B"]!!, 1e-6f)
        val cd = bc.interrupt(.5f, "D")
        assertTrue(cd.weights(0f).size <= StageBlend.MAX_LAYERS)
        assertEquals(1f, cd.weights(.3f).sumOf { it.second.toDouble() }.toFloat(), 1e-5f)
    }

    @Test
    fun `fading to no image leaves the room visible`() {
        val b = StageBlend.start("A", null)
        assertEquals(.25f, b.weights(.75f).single().second, 1e-6f)
        assertTrue(StageBlend.start<String>(null, "A").weights(.5f).single().second == .5f)
    }

    // --- Fallback ---

    @Test
    fun `fallback order is route, scene, last known, current, neutral - never black`() {
        assertEquals(blue, EnvironmentFallback.room(blue, red, teal, teal))
        assertEquals(red, EnvironmentFallback.room(null, red, teal, blue))
        assertEquals(teal, EnvironmentFallback.room(null, null, teal, blue))
        assertEquals(blue, EnvironmentFallback.room(null, null, null, blue))
        val neutral = EnvironmentFallback.room(null, null, null, null)
        assertEquals(ArtworkFallbackMode.NEUTRAL, neutral.fallbackMode)
        assertTrue(Oklch.toLch(neutral.base).l > .15)
    }
}
