package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText

/**
 * Hierarchische Hauptkategorien der Einstellungen (Settings Redesign 2.0: Apple-like Settings UX).
 * Verbindliche Reihenfolge: Player -> Audio -> Verbindungen -> Theme -> Über.
 */
enum class SettingsCategory(
    val id: String,
    private val titleDe: String,
    private val titleEn: String
) {
    PLAYER(id = "player", titleDe = "Player", titleEn = "Player"),
    AUDIO(id = "audio", titleDe = "Audio", titleEn = "Audio"),
    CONNECTIONS(id = "connections", titleDe = "Verbindungen", titleEn = "Connections"),
    THEME(id = "theme", titleDe = "Theme", titleEn = "Theme"),
    ABOUT(id = "about", titleDe = "Über", titleEn = "About");

    val title: String get() = AppText.pick(titleDe, titleEn)
}

/**
 * Dedizierte Untermenüs für Auswahleinstellungen (Radio/Checkbox/Verbindung),
 * damit Kategorie-Hauptseiten ruhig, kompakt und Apple-like reduziert bleiben.
 */
enum class SettingsSubmenu(
    val id: String,
    val parentCategory: SettingsCategory
) {
    VIDEO_QUALITY(id = "video_quality", parentCategory = SettingsCategory.PLAYER),
    AUDIO_LANGUAGE(id = "audio_language", parentCategory = SettingsCategory.AUDIO),
    PLEX_CONNECTION(id = "plex_connection", parentCategory = SettingsCategory.CONNECTIONS),
    SEERR_CONNECTION(id = "seerr_connection", parentCategory = SettingsCategory.CONNECTIONS),
    LIBRARIES(id = "libraries", parentCategory = SettingsCategory.CONNECTIONS),
    APP_LANGUAGE(id = "app_language", parentCategory = SettingsCategory.ABOUT)
}

/**
 * Dreistufiger Navigationszustand innerhalb der Settings-Hierarchie:
 * Overview (activeCategory == null) -> Category (activeSubmenu == null) -> Submenu.
 *
 * Merkt sich [lastOpenedCategory] und [lastOpenedSubmenu] für deterministische
 * D-Pad-Fokuswiederherstellung beim Zurückkehren mit BACK.
 */
data class SettingsNavigationState(
    val activeCategory: SettingsCategory? = null,
    val activeSubmenu: SettingsSubmenu? = null,
    val lastOpenedCategory: SettingsCategory? = null,
    val lastOpenedSubmenu: SettingsSubmenu? = null
) {
    val isOnOverview: Boolean
        get() = activeCategory == null

    val handlesBackInternally: Boolean
        get() = activeCategory != null || activeSubmenu != null

    fun openCategory(category: SettingsCategory): SettingsNavigationState = copy(
        activeCategory = category,
        activeSubmenu = null,
        lastOpenedCategory = category,
        lastOpenedSubmenu = null
    )

    fun openSubmenu(submenu: SettingsSubmenu): SettingsNavigationState = copy(
        activeCategory = submenu.parentCategory,
        activeSubmenu = submenu,
        lastOpenedCategory = submenu.parentCategory,
        lastOpenedSubmenu = submenu
    )

    fun navigateBack(): SettingsNavigationState = when {
        activeSubmenu != null -> copy(activeSubmenu = null)
        activeCategory != null -> copy(activeCategory = null, lastOpenedSubmenu = null)
        else -> this
    }

    fun resetToOverview(): SettingsNavigationState = SettingsNavigationState()
}
