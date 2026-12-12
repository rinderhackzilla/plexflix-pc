package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText

/**
 * Nutzerpräferenz für die bevorzugte Audiosprache (PLAY-002 Phase 1).
 */
enum class PreferredAudioLanguage(
    val id: String,
    private val displayNameDe: String,
    private val displayNameEn: String,
    private val descriptionDe: String,
    private val descriptionEn: String
) {
    PLEX_DEFAULT(
        id = "plex_default",
        displayNameDe = "Plex-Standard",
        displayNameEn = "Plex default",
        descriptionDe = "Behält die von Plex vorgesehene Standard-Tonspur bei",
        descriptionEn = "Keeps the default audio track chosen by Plex"
    ),
    GERMAN(
        id = "de",
        displayNameDe = "Deutsch",
        displayNameEn = "German",
        descriptionDe = "Bevorzugt deutsche Tonspuren (de/ger/deu)",
        descriptionEn = "Prefers German audio tracks (de/ger/deu)"
    ),
    ENGLISH(
        id = "en",
        displayNameDe = "Englisch",
        displayNameEn = "English",
        descriptionDe = "Bevorzugt englische Tonspuren (en/eng)",
        descriptionEn = "Prefers English audio tracks (en/eng)"
    ),
    ORIGINAL(
        id = "original",
        displayNameDe = "Original",
        displayNameEn = "Original",
        descriptionDe = "Bevorzugt die Originalsprache, sofern bekannt",
        descriptionEn = "Prefers the original language when known"
    );

    val displayName: String get() = AppText.pick(displayNameDe, displayNameEn)

    val description: String get() = AppText.pick(descriptionDe, descriptionEn)

    companion object {
        fun fromId(id: String?): PreferredAudioLanguage =
            entries.firstOrNull { it.id == id?.trim()?.lowercase() } ?: PLEX_DEFAULT
    }
}
