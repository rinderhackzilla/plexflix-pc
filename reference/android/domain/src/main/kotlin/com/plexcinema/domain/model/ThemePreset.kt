package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText

/**
 * Theme presets (THEMES-001, revised 2026-12-07). A preset changes only the interaction colour (focus, primary action)
 * and the neutral base tone; the room keeps following the artwork, and the status colours (Amber „Angefragt“,
 * green „Verfügbar“) are the same in every preset.
 *
 * The ids are stored in the settings and stay stable: `velvet_gallery`, `midnight_sapphire` and `royal_amethyst` keep
 * their ids under the new names; the removed `emerald_noir` (its focus green was the „Verfügbar“ green) maps to
 * [DEEP_PETROL].
 */
enum class AppThemePreset(
    val id: String,
    val displayName: String,
    private val descriptionDe: String,
    private val descriptionEn: String
) {
    VELVET_GALLERY(
        id = "velvet_gallery",
        displayName = "Default",
        descriptionDe = "Neutral in Schwarz und Weiß (Standard)",
        descriptionEn = "Neutral black and white (default)"
    ),
    MIDNIGHT_SAPPHIRE(
        id = "midnight_sapphire",
        displayName = "Sapphire Night",
        descriptionDe = "Saphirblau auf Nachtblau",
        descriptionEn = "Sapphire blue on night blue"
    ),
    ROYAL_AMETHYST(
        id = "royal_amethyst",
        displayName = "Amethyst Dusk",
        descriptionDe = "Amethyst auf Violett-Schwarz",
        descriptionEn = "Amethyst on violet black"
    ),
    ORCHID_NOIR(
        id = "orchid_noir",
        displayName = "Orchid Noir",
        descriptionDe = "Orchidee auf Pflaume-Schwarz",
        descriptionEn = "Orchid on plum black"
    ),
    DEEP_PETROL(
        id = "deep_petrol",
        displayName = "Deep Petrol",
        descriptionDe = "Petrol auf Tiefsee-Schwarz",
        descriptionEn = "Petrol on deep-sea black"
    );

    val description: String get() = AppText.pick(descriptionDe, descriptionEn)

    fun next(): AppThemePreset {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        /** Ids of removed presets and the preset that replaces them, so nobody loses a chosen theme. */
        private val legacyIds = mapOf("emerald_noir" to DEEP_PETROL)

        fun fromId(id: String?): AppThemePreset =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
                ?: id?.trim()?.lowercase()?.let(legacyIds::get)
                ?: VELVET_GALLERY
    }
}
