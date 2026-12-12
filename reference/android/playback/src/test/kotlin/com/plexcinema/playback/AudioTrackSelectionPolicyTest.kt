package com.plexcinema.playback

import com.plexcinema.domain.model.PreferredAudioLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioTrackSelectionPolicyTest {

    private fun track(
        id: String,
        groupIndex: Int = 0,
        trackIndex: Int = 0,
        languageLabel: String,
        languageCode: String?,
        isSelected: Boolean = false,
        isSupported: Boolean = true,
        isDefault: Boolean = false,
        bitrateKbps: Int? = null
    ) = AudioTrackOption(
        id = id,
        groupIndex = groupIndex,
        trackIndex = trackIndex,
        languageLabel = languageLabel,
        codecLabel = "Dolby Digital Plus",
        channelLabel = "5.1",
        extraLabel = null,
        isSelected = isSelected,
        isSupported = isSupported,
        languageCode = languageCode,
        bitrateKbps = bitrateKbps,
        isDefault = isDefault
    )

    @Test
    fun `PLEX_DEFAULT never overrides Plex selection`() {
        val tracks = listOf(
            track("de", trackIndex = 0, languageLabel = "Deutsch", languageCode = "de"),
            track("en", trackIndex = 1, languageLabel = "Englisch", languageCode = "en", isSelected = true)
        )
        assertNull(AudioTrackSelectionPolicy.selectPreferredTrack(tracks, PreferredAudioLanguage.PLEX_DEFAULT))
    }

    @Test
    fun `matches configured language deterministically and skips unsupported tracks`() {
        val tracks = listOf(
            track("de-unsupported", trackIndex = 0, languageLabel = "Deutsch", languageCode = "ger", isSupported = false, isDefault = true),
            track("en-selected", trackIndex = 1, languageLabel = "Englisch", languageCode = "eng", isSelected = true),
            track("de-low", trackIndex = 2, languageLabel = "Deutsch", languageCode = "deu", bitrateKbps = 384),
            track("de-high", trackIndex = 3, languageLabel = "Deutsch", languageCode = "ger", bitrateKbps = 768)
        )

        val picked = AudioTrackSelectionPolicy.selectPreferredTrack(tracks, PreferredAudioLanguage.GERMAN)
        assertEquals("de-high", picked?.id)
    }

    @Test
    fun `keeps already selected matching track without switching`() {
        val tracks = listOf(
            track("en-1", trackIndex = 0, languageLabel = "Englisch", languageCode = "en", isSelected = true, bitrateKbps = 384),
            track("en-2", trackIndex = 1, languageLabel = "Englisch", languageCode = "eng", isDefault = true, bitrateKbps = 768)
        )
        val picked = AudioTrackSelectionPolicy.selectPreferredTrack(tracks, PreferredAudioLanguage.ENGLISH)
        assertEquals("en-1", picked?.id)
    }

    @Test
    fun `returns null fallback when no track matches configured language or original is unknown`() {
        val tracks = listOf(
            track("fr", trackIndex = 0, languageLabel = "Französisch", languageCode = "fra", isSelected = true)
        )
        assertNull(AudioTrackSelectionPolicy.selectPreferredTrack(tracks, PreferredAudioLanguage.GERMAN))
        assertNull(AudioTrackSelectionPolicy.selectPreferredTrack(tracks, PreferredAudioLanguage.ORIGINAL, originalLanguageCode = null))

        val jpTracks = listOf(
            track("de", trackIndex = 0, languageLabel = "Deutsch", languageCode = "de", isSelected = true),
            track("ja", trackIndex = 1, languageLabel = "Japanisch", languageCode = "jpn")
        )
        assertEquals("ja", AudioTrackSelectionPolicy.selectPreferredTrack(jpTracks, PreferredAudioLanguage.ORIGINAL, originalLanguageCode = "ja")?.id)
    }

    @Test
    fun `PreferredAudioLanguage fromId restores persisted ids and defaults safely`() {
        assertEquals(PreferredAudioLanguage.PLEX_DEFAULT, PreferredAudioLanguage.fromId(null))
        assertEquals(PreferredAudioLanguage.PLEX_DEFAULT, PreferredAudioLanguage.fromId("unknown"))
        assertEquals(PreferredAudioLanguage.GERMAN, PreferredAudioLanguage.fromId("de"))
        assertEquals(PreferredAudioLanguage.ENGLISH, PreferredAudioLanguage.fromId("en"))
        assertEquals(PreferredAudioLanguage.ORIGINAL, PreferredAudioLanguage.fromId("original"))
    }
}
