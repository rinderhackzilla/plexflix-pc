package com.plexcinema.playback

import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PlexMediaPartInfo
import com.plexcinema.domain.model.VideoQualityPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPlannerQualityTest {

    private fun samplePart(
        container: String = "mkv",
        videoCodec: String = "h264",
        audioCodec: String = "eac3",
        videoResolution: String? = "1080",
        videoHeight: Int? = 1080,
        videoBitrateKbps: Int? = 18_000
    ) = PlexMediaPartInfo(
        ratingKey = "100",
        title = "Sample",
        partId = "1",
        partKey = "/library/parts/1/file.mkv",
        container = container,
        videoCodec = videoCodec,
        audioCodec = audioCodec,
        videoResolution = videoResolution,
        videoHeight = videoHeight,
        videoBitrateKbps = videoBitrateKbps
    )

    @Test
    fun `ORIGINAL preserves Direct Play regardless of high bitrate`() {
        val part = samplePart(videoResolution = "4k", videoHeight = 2160, videoBitrateKbps = 65_000)
        val plan = PlaybackPlanner.plan(part, qualityPreference = VideoQualityPreference.ORIGINAL)
        assertEquals(PlaybackMode.DIRECT_PLAY, plan.mode)
        assertTrue(plan.directPlaySupported)
    }

    @Test
    fun `source within 720p 8Mbps limit stays Direct Play without unnecessary transcode`() {
        val part = samplePart(videoResolution = "720", videoHeight = 720, videoBitrateKbps = 6_000)
        val plan = PlaybackPlanner.plan(part, qualityPreference = VideoQualityPreference.P720_8M)
        assertEquals(PlaybackMode.DIRECT_PLAY, plan.mode)
        assertTrue(plan.directPlaySupported)
    }

    @Test
    fun `source within 720p 8Mbps limit with DTS audio stays Direct Stream`() {
        val part = samplePart(
            audioCodec = "dts",
            videoResolution = "720",
            videoHeight = 720,
            videoBitrateKbps = 5_000
        )
        val plan = PlaybackPlanner.plan(part, qualityPreference = VideoQualityPreference.P720_8M)
        assertEquals(PlaybackMode.DIRECT_STREAM, plan.mode)
        assertFalse(plan.directPlaySupported)
    }

    @Test
    fun `source exceeding bitrate limit triggers TRANSCODE`() {
        val part = samplePart(videoResolution = "720", videoHeight = 720, videoBitrateKbps = 10_000)
        val plan = PlaybackPlanner.plan(part, qualityPreference = VideoQualityPreference.P720_8M)
        assertEquals(PlaybackMode.TRANSCODE, plan.mode)
        assertFalse(plan.directPlaySupported)
    }

    @Test
    fun `source exceeding resolution limit triggers TRANSCODE even with low bitrate`() {
        val part = samplePart(videoResolution = "1080", videoHeight = 1080, videoBitrateKbps = 3_000)
        val plan = PlaybackPlanner.plan(part, qualityPreference = VideoQualityPreference.P720_4M)
        assertEquals(PlaybackMode.TRANSCODE, plan.mode)
    }

    @Test
    fun `unknown source bitrate with limited profile triggers TRANSCODE instead of guessing`() {
        val part = samplePart(videoResolution = "720", videoHeight = 720, videoBitrateKbps = null)
        val plan = PlaybackPlanner.plan(part, qualityPreference = VideoQualityPreference.P720_4M)
        assertEquals(PlaybackMode.TRANSCODE, plan.mode)
    }
}
