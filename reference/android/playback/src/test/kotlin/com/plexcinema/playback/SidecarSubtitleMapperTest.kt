package com.plexcinema.playback

import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SidecarSubtitleMapperTest {

    @Test
    fun `maps supported external subtitle codecs to Media3 MIME types`() {
        assertEquals(MimeTypes.APPLICATION_SUBRIP, SidecarSubtitleMapper.mimeTypeForCodec("srt"))
        assertEquals(MimeTypes.APPLICATION_SUBRIP, SidecarSubtitleMapper.mimeTypeForCodec("SUBRIP"))
        assertEquals(MimeTypes.TEXT_VTT, SidecarSubtitleMapper.mimeTypeForCodec("vtt"))
        assertEquals(MimeTypes.TEXT_VTT, SidecarSubtitleMapper.mimeTypeForCodec("webvtt"))
        assertEquals(MimeTypes.TEXT_SSA, SidecarSubtitleMapper.mimeTypeForCodec("ass"))
        assertEquals(MimeTypes.TEXT_SSA, SidecarSubtitleMapper.mimeTypeForCodec("ssa"))
        assertEquals(MimeTypes.APPLICATION_TTML, SidecarSubtitleMapper.mimeTypeForCodec("ttml"))
    }

    @Test
    fun `rejects bitmap or unknown codecs for sidecar MIME mapping`() {
        assertNull(SidecarSubtitleMapper.mimeTypeForCodec("pgs"))
        assertNull(SidecarSubtitleMapper.mimeTypeForCodec("vobsub"))
        assertNull(SidecarSubtitleMapper.mimeTypeForCodec("unknown"))
        assertNull(SidecarSubtitleMapper.mimeTypeForCodec(""))
    }
}
