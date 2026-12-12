package com.plexcinema.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioTrackLabelTest {

    private fun track(language: String, code: String?, extra: String?) = AudioTrackOption(
        id = "a",
        groupIndex = 0,
        trackIndex = 0,
        languageLabel = language,
        codecLabel = "Dolby Digital Plus",
        channelLabel = "5.1",
        extraLabel = extra,
        isSelected = false,
        isSupported = true,
        languageCode = code
    )

    @Test
    fun `drops a Plex title that only repeats language and codec`() {
        assertEquals("Englisch", AudioTrackLabel.title(track("Englisch", "en", "English (EAC3 5.1)")))
        assertEquals("Deutsch", AudioTrackLabel.title(track("Deutsch", "de", "Deutsch (Dolby Digital Plus 5.1)")))
        assertEquals("Englisch", AudioTrackLabel.title(track("Englisch", "eng", "English")))
    }

    @Test
    fun `keeps a label that carries its own meaning`() {
        assertEquals("Englisch · Kommentar", AudioTrackLabel.title(track("Englisch", "en", "English Commentary (AAC Stereo)").let {
            it.copy(extraLabel = "Kommentar")
        }))
        assertEquals("Deutsch · Audiodeskription", AudioTrackLabel.title(track("Deutsch", "de", "Deutsch Audiodeskription (AC3 2.0)")))
    }

    @Test
    fun `no extra label leaves the language alone`() {
        assertEquals("Japanisch", AudioTrackLabel.title(track("Japanisch", "ja", null)))
        assertNull(AudioTrackLabel.meaningfulExtra("  ", "Japanisch", "ja"))
    }
}
