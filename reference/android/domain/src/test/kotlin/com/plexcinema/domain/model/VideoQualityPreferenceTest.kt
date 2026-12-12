package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoQualityPreferenceTest {

    @Test
    fun `fromId defaults to ORIGINAL on null or unknown`() {
        assertEquals(VideoQualityPreference.ORIGINAL, VideoQualityPreference.fromId(null))
        assertEquals(VideoQualityPreference.ORIGINAL, VideoQualityPreference.fromId("unknown_profile"))
        assertEquals(VideoQualityPreference.P1080_12M, VideoQualityPreference.fromId("1080p_12m"))
        assertEquals(VideoQualityPreference.P720_8M, VideoQualityPreference.fromId("720p_8m"))
        assertEquals(VideoQualityPreference.P720_4M, VideoQualityPreference.fromId("720p_4m"))
        assertEquals(VideoQualityPreference.P480_2M, VideoQualityPreference.fromId("480p_2m"))
    }

    @Test
    fun `quality profiles define expected requested limits`() {
        assertNull(VideoQualityPreference.ORIGINAL.maxBitrateKbps)
        assertNull(VideoQualityPreference.ORIGINAL.maxHeight)

        assertEquals(12_000, VideoQualityPreference.P1080_12M.maxBitrateKbps)
        assertEquals(1080, VideoQualityPreference.P1080_12M.maxHeight)
        assertEquals("1920x1080", VideoQualityPreference.P1080_12M.plexResolution)

        assertEquals(8_000, VideoQualityPreference.P720_8M.maxBitrateKbps)
        assertEquals(720, VideoQualityPreference.P720_8M.maxHeight)
        assertEquals("1280x720", VideoQualityPreference.P720_8M.plexResolution)

        assertEquals(4_000, VideoQualityPreference.P720_4M.maxBitrateKbps)
        assertEquals(720, VideoQualityPreference.P720_4M.maxHeight)
        assertEquals("1280x720", VideoQualityPreference.P720_4M.plexResolution)

        assertEquals(2_000, VideoQualityPreference.P480_2M.maxBitrateKbps)
        assertEquals(480, VideoQualityPreference.P480_2M.maxHeight)
        assertEquals("854x480", VideoQualityPreference.P480_2M.plexResolution)
    }
}
