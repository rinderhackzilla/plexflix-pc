package com.plexcinema.playback

import com.plexcinema.domain.model.PreferredAudioLanguage

/**
 * Deterministische Auswahlregel für bevorzugte Audiosprachen im Direct Play (PLAY-002 Phase 1).
 * Verwendet niemals instabile Track-Indizes als persistierten Zustand.
 */
object AudioTrackSelectionPolicy {

    /**
     * Liefert die bevorzugte [AudioTrackOption] oder `null`, falls die aktuelle Standardauswahl
     * (z. B. bei [PreferredAudioLanguage.PLEX_DEFAULT] oder fehlendem Treffer) beibehalten werden soll.
     */
    fun selectPreferredTrack(
        tracks: List<AudioTrackOption>,
        preferredLanguage: PreferredAudioLanguage,
        originalLanguageCode: String? = null
    ): AudioTrackOption? {
        if (tracks.isEmpty() || preferredLanguage == PreferredAudioLanguage.PLEX_DEFAULT) {
            return null
        }

        val targetCode = when (preferredLanguage) {
            PreferredAudioLanguage.PLEX_DEFAULT -> return null
            PreferredAudioLanguage.GERMAN -> "de"
            PreferredAudioLanguage.ENGLISH -> "en"
            PreferredAudioLanguage.ORIGINAL -> PlaybackTrackMapper.normalizeLanguageCode(originalLanguageCode)
                ?: return null
        }

        val matching = tracks.filter { track ->
            if (!track.isSupported) return@filter false
            val normTrackCode = PlaybackTrackMapper.normalizeLanguageCode(track.languageCode)
            if (normTrackCode != null) {
                normTrackCode == targetCode
            } else {
                when (targetCode) {
                    "de" -> track.languageLabel.equals("Deutsch", ignoreCase = true) || track.languageLabel.equals("German", ignoreCase = true)
                    "en" -> track.languageLabel.equals("Englisch", ignoreCase = true) || track.languageLabel.equals("English", ignoreCase = true)
                    else -> false
                }
            }
        }
        if (matching.isEmpty()) return null

        // Wenn bereits eine passende Spur aktiv ist, unnötigen Wechsel vermeiden.
        matching.firstOrNull { it.isSelected }?.let { return it }

        return matching.sortedWith(
            compareByDescending<AudioTrackOption> { it.isDefault }
                .thenByDescending { it.bitrateKbps ?: 0 }
                .thenBy { it.groupIndex }
                .thenBy { it.trackIndex }
        ).firstOrNull()
    }
}
