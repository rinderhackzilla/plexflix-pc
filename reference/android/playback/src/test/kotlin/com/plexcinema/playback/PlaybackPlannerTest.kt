package com.plexcinema.playback

import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PlexMediaPartInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPlannerTest {

    private val fireTvCaps = DeviceCapabilities(
        model = "Amazon AFTKRT",
        sdkInt = 30,
        hdrTypes = listOf("HDR10", "HLG", "HDR10+"),
        audioEncodings = listOf("PCM 16-bit", "Dolby Digital (AC-3)", "Dolby Digital Plus (E-AC-3)"),
        videoDecoders = listOf("OMX.MTK.VIDEO.DECODER.AVC [video/avc]", "OMX.MTK.VIDEO.DECODER.HEVC [video/hevc]")
    )

    @Test
    fun `selects DIRECT_PLAY for H264 AAC SDR movie`() {
        val part = PlexMediaPartInfo(
            ratingKey = "101",
            title = "Test Movie H264",
            partId = "1",
            partKey = "/library/parts/1/170000/file.mp4",
            container = "mp4",
            videoCodec = "h264",
            videoProfile = "high",
            videoResolution = "1080",
            audioCodec = "aac",
            audioChannels = 2,
            durationMs = 5_400_000L
        )
        val plan = PlaybackPlanner.plan(part, fireTvCaps)
        assertEquals(PlaybackMode.DIRECT_PLAY, plan.mode)
        assertTrue(plan.directPlaySupported)
    }

    @Test
    fun `selects DIRECT_STREAM for TrueHD or DTS audio on Fire TV Home Theater`() {
        val trueHdPart = PlexMediaPartInfo(
            ratingKey = "102",
            title = "Test TrueHD",
            partId = "2",
            partKey = "/library/parts/2/170000/file.mkv",
            container = "mkv",
            videoCodec = "hevc",
            audioCodec = "truehd",
            audioChannels = 8,
            durationMs = 7_200_000L
        )
        val plan = PlaybackPlanner.plan(trueHdPart, fireTvCaps)
        assertEquals(PlaybackMode.DIRECT_STREAM, plan.mode)
        assertFalse(plan.directPlaySupported)
    }

    @Test
    fun `selects TRANSCODE for unsupported video codec`() {
        val vc1Part = PlexMediaPartInfo(
            ratingKey = "103",
            title = "Legacy VC1",
            partId = "3",
            partKey = "/library/parts/3/170000/file.mkv",
            container = "mkv",
            videoCodec = "vc1",
            audioCodec = "ac3",
            durationMs = 6_000_000L
        )
        val plan = PlaybackPlanner.plan(vc1Part, fireTvCaps)
        assertEquals(PlaybackMode.TRANSCODE, plan.mode)
        assertFalse(plan.directPlaySupported)
    }

    @Test
    fun `notes HDR fallback when movie has Dolby Vision but TV reports HDR10 only`() {
        val dvPart = PlexMediaPartInfo(
            ratingKey = "104",
            title = "DV Movie",
            partId = "4",
            partKey = "/library/parts/4/170000/file.mkv",
            container = "mkv",
            videoCodec = "hevc",
            audioCodec = "eac3",
            hasDolbyVision = true,
            durationMs = 6_000_000L
        )
        val plan = PlaybackPlanner.plan(dvPart, fireTvCaps)
        assertEquals(PlaybackMode.DIRECT_PLAY, plan.mode)
        assertTrue(plan.reason.contains("Dolby Vision"))
    }

    @Test
    fun `selects TRANSCODE for HEVC RExt or non-420 chroma and keeps HEVC Main 10 420 on DIRECT_PLAY`() {
        val rextAnime = PlexMediaPartInfo(
            ratingKey = "13371",
            title = "Episode 100",
            partId = "100",
            partKey = "/library/parts/100/file.mkv",
            container = "mkv",
            videoCodec = "hevc",
            videoProfile = "rext",
            videoBitDepth = 10,
            videoChromaSubsampling = "4:2:2",
            audioCodec = "aac",
            audioChannels = 2,
            durationMs = 1_440_000L
        )
        val rextPlan = PlaybackPlanner.plan(rextAnime, fireTvCaps)
        assertEquals(PlaybackMode.TRANSCODE, rextPlan.mode)
        assertFalse(rextPlan.directPlaySupported)

        val main10Standard = rextAnime.copy(
            ratingKey = "14079",
            videoProfile = "main 10",
            videoBitDepth = 10,
            videoChromaSubsampling = "4:2:0"
        )
        val main10Plan = PlaybackPlanner.plan(main10Standard, fireTvCaps)
        assertEquals(PlaybackMode.DIRECT_PLAY, main10Plan.mode)
        assertTrue(main10Plan.directPlaySupported)
    }

    @Test
    fun `selects TRANSCODE for H264 10-bit Hi10P anime encodes`() {
        val hi10p = PlexMediaPartInfo(
            ratingKey = "9900",
            title = "Hi10P Episode",
            partId = "99",
            partKey = "/library/parts/99/file.mkv",
            container = "mkv",
            videoCodec = "h264",
            videoProfile = "high 10",
            videoBitDepth = 10,
            videoChromaSubsampling = "4:2:0",
            audioCodec = "aac",
            audioChannels = 2,
            durationMs = 1_440_000L
        )
        val plan = PlaybackPlanner.plan(hi10p, fireTvCaps)
        assertEquals(PlaybackMode.TRANSCODE, plan.mode)
        assertFalse(plan.directPlaySupported)
    }
}
