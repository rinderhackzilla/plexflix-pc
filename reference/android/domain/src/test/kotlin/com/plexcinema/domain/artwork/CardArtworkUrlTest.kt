package com.plexcinema.domain.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardArtworkUrlTest {

    @Test
    fun `plex transcoder backdrop is asked at 640 by 360`() {
        val url = "https://pms.example/photo/:/transcode?width=1280&height=720&minSize=1&upscale=1&url=%2Flibrary%2Fmetadata%2F1%2Fart"
        assertEquals(
            "https://pms.example/photo/:/transcode?width=640&height=360&minSize=1&upscale=1&url=%2Flibrary%2Fmetadata%2F1%2Fart",
            CardArtworkUrl.forLandscapeCard(url)
        )
    }

    @Test
    fun `small plex transcodes stay`() {
        val url = "https://pms.example/photo/:/transcode?width=480&height=270&url=%2Fx"
        assertEquals(url, CardArtworkUrl.forLandscapeCard(url))
    }

    @Test
    fun `tmdb w1280 and original become w780`() {
        assertEquals("https://image.tmdb.org/t/p/w780/abc.jpg", CardArtworkUrl.forLandscapeCard("https://image.tmdb.org/t/p/w1280/abc.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w780/abc.jpg", CardArtworkUrl.forLandscapeCard("https://image.tmdb.org/t/p/original/abc.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w500/p.jpg", CardArtworkUrl.forLandscapeCard("https://image.tmdb.org/t/p/w500/p.jpg"))
    }

    @Test
    fun `other urls and null stay unchanged`() {
        assertEquals("https://cdn.example/a.jpg", CardArtworkUrl.forLandscapeCard("https://cdn.example/a.jpg"))
        assertNull(CardArtworkUrl.forLandscapeCard(null))
    }
}
