package com.plexcinema.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import com.plexcinema.core.common.AppError
import com.plexcinema.domain.model.PlexAudioStreamInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PlaybackTrackMapperTest {

    @Test
    fun `formats ISO language codes into readable German labels`() {
        assertEquals("Deutsch", PlaybackTrackMapper.formatLanguage("ger", Locale.GERMAN))
        assertEquals("Deutsch", PlaybackTrackMapper.formatLanguage("deu", Locale.GERMAN))
        assertEquals("Englisch", PlaybackTrackMapper.formatLanguage("eng", Locale.GERMAN))
        assertEquals("Unbekannte Sprache", PlaybackTrackMapper.formatLanguage("und", Locale.GERMAN))
        assertEquals("Unbekannte Sprache", PlaybackTrackMapper.formatLanguage(null, Locale.GERMAN))
    }

    @Test
    fun `formats audio codecs and channel counts cleanly`() {
        assertEquals("Dolby Digital Plus", PlaybackTrackMapper.formatAudioCodec("audio/eac3", null))
        assertEquals("Dolby Atmos (DD+)", PlaybackTrackMapper.formatAudioCodec("audio/eac3-joc", null))
        assertEquals("Dolby Digital", PlaybackTrackMapper.formatAudioCodec("audio/ac3", null))
        assertEquals("AAC", PlaybackTrackMapper.formatAudioCodec("audio/mp4a-latm", null))
        assertEquals("DTS", PlaybackTrackMapper.formatAudioCodec("audio/vnd.dts", null))

        assertEquals("2.0 Stereo", PlaybackTrackMapper.formatChannels(2))
        assertEquals("5.1", PlaybackTrackMapper.formatChannels(6))
        assertEquals("7.1", PlaybackTrackMapper.formatChannels(8))
    }

    @Test
    fun `formats subtitle codecs cleanly`() {
        assertEquals("SRT", PlaybackTrackMapper.formatSubtitleCodec("application/x-subrip", null))
        assertEquals("WebVTT", PlaybackTrackMapper.formatSubtitleCodec("text/vtt", null))
        assertEquals("ASS/SSA", PlaybackTrackMapper.formatSubtitleCodec("text/x-ssa", null))
        assertEquals("PGS", PlaybackTrackMapper.formatSubtitleCodec("application/pgs", null))
    }

    @Test
    fun `error message names the cause in plain words and keeps the exact reason as detail`() {
        val sep = PlaybackErrorMapper.DETAIL_SEPARATOR
        // IOException (cause set): no answer from the server.
        val unreachable = PlaybackErrorMapper.toUserMessage(AppError.Network("timeout", java.io.IOException("timeout")))
        assertTrue(unreachable.substringBefore(sep).contains("nicht erreichbar"))
        assertEquals("timeout", unreachable.substringAfter(sep))

        // No cause: the server answered with an error status, so it must not say "unreachable".
        val answered = PlaybackErrorMapper.toUserMessage(AppError.Network("Playback-Decision fehlgeschlagen (HTTP 500)."))
        assertFalse(answered.substringBefore(sep).contains("nicht erreichbar"))
        assertTrue(answered.substringAfter(sep).contains("HTTP 500"))

        val auth = PlaybackErrorMapper.toUserMessage(AppError.Auth("Playback-Decision abgelehnt (HTTP 403)."))
        assertTrue(auth.substringBefore(sep).contains("Freigabe"))
        assertTrue(auth.substringAfter(sep).contains("HTTP 403"))

        val transcode = PlaybackErrorMapper.toUserMessage(AppError.Unknown("Der Plex Media Server konnte die erforderliche Audio-/Videoanpassung nicht starten (Transcoder busy)."))
        assertTrue(transcode.substringAfter(sep).contains("Transcoder busy"))
    }

    @Test
    fun `http status of a stream gets its own plain-words reason`() {
        assertTrue(PlaybackErrorMapper.httpStatusMessage(403)!!.contains("abgelehnt"))
        assertTrue(PlaybackErrorMapper.httpStatusMessage(404)!!.contains("nicht gefunden"))
        assertTrue(PlaybackErrorMapper.httpStatusMessage(503)!!.contains("überlastet"))
        assertTrue(PlaybackErrorMapper.httpStatusMessage(500)!!.contains("interner Fehler".lowercase().let { "internen Fehler" }))
        assertNull(PlaybackErrorMapper.httpStatusMessage(400))
    }

    @Test
    fun `formats bitrate and distinguishes default vs selected track details`() {
        assertEquals("640 kbps", PlaybackTrackMapper.formatBitrate(640))
        assertEquals("1.5 Mbps", PlaybackTrackMapper.formatBitrate(1536))
        assertNull(PlaybackTrackMapper.formatBitrate(0))

        val defaultUnselected = AudioTrackOption(
            id = "a1",
            groupIndex = 0,
            trackIndex = 0,
            languageLabel = "Deutsch",
            codecLabel = "Dolby Digital Plus",
            channelLabel = "5.1",
            extraLabel = null,
            isSelected = false,
            isSupported = true,
            bitrateKbps = 768,
            isDefault = true
        )
        assertEquals("Dolby Digital Plus · 5.1 · 768 kbps · Standard", defaultUnselected.displayDetails)

        val selectedDefault = defaultUnselected.copy(isSelected = true)
        assertEquals("Dolby Digital Plus · 5.1 · 768 kbps", selectedDefault.displayDetails)
    }

    @Test
    fun `mapAudioTrackFormat maps audio metadata with Plex stream enrichment and graceful fallbacks`() {
        val plexStreams = listOf(
            PlexAudioStreamInfo(
                id = 999L,
                codec = "eac3",
                channels = 6,
                channelLayout = "5.1(side)",
                bitrateKbps = 768,
                languageCode = "ger",
                isDefault = true
            )
        )

        val deOption = PlaybackTrackMapper.mapAudioTrackFormat(
            groupIndex = 0,
            trackIndex = 0,
            language = "ger",
            sampleMimeType = "audio/eac3",
            codecs = null,
            channelCount = 6,
            bitrateBps = 768_000,
            selectionFlags = C.SELECTION_FLAG_DEFAULT,
            label = null,
            isSelected = true,
            isSupported = true,
            plexAudioStreams = plexStreams
        )
        assertEquals("Deutsch", deOption.languageLabel)
        assertEquals("de", deOption.languageCode)
        assertEquals("Dolby Digital Plus", deOption.codecLabel)
        assertEquals("5.1(side)", deOption.channelLabel)
        assertEquals(768, deOption.bitrateKbps)
        assertTrue(deOption.isDefault)
        assertTrue(deOption.isSelected)

        val unknownOption = PlaybackTrackMapper.mapAudioTrackFormat(
            groupIndex = 0,
            trackIndex = 1,
            language = null,
            sampleMimeType = "audio/mp4a-latm",
            codecs = null,
            channelCount = Format.NO_VALUE,
            bitrateBps = Format.NO_VALUE,
            selectionFlags = 0,
            label = null,
            isSelected = false,
            isSupported = true,
            plexAudioStreams = plexStreams
        )
        assertEquals("Unbekannte Sprache", unknownOption.languageLabel)
        assertNull(unknownOption.languageCode)
        assertEquals("AAC", unknownOption.codecLabel)
        assertNull(unknownOption.bitrateKbps)
        assertFalse(unknownOption.isSelected)
    }
}
