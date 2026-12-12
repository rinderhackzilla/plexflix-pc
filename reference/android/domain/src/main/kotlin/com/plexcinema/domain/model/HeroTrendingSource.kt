package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText

/**
 * Auswahl der bevorzugten Trending-Quelle für den Startseiten-Hero (HOME-001).
 */
enum class HeroTrendingSource(
    val id: String,
    private val displayNameDe: String,
    private val displayNameEn: String,
    private val descriptionDe: String,
    private val descriptionEn: String
) {
    AUTO(
        id = "auto",
        displayNameDe = "Automatisch (Seerr → Plex Discover / Trakt)",
        displayNameEn = "Automatic (Seerr → Plex Discover / Trakt)",
        descriptionDe = "Nutzt Seerr-Trends und fällt automatisch auf Plex Discover oder Trakt zurück",
        descriptionEn = "Uses Seerr trends and falls back to Plex Discover or Trakt"
    ),
    SEERR(
        id = "seerr",
        displayNameDe = "Seerr",
        displayNameEn = "Seerr",
        descriptionDe = "Trending-Filme & -Serien vom verbundenen Seerr-Server",
        descriptionEn = "Trending movies & shows from the connected Seerr server"
    ),
    PLEX_DISCOVER(
        id = "plex_discover",
        displayNameDe = "Plex Discover",
        displayNameEn = "Plex Discover",
        descriptionDe = "Trending-Filme & -Serien direkt über Plex Discover (ohne Zusatz-Key)",
        descriptionEn = "Trending movies & shows straight from Plex Discover (no extra key)"
    ),
    TRAKT(
        id = "trakt",
        displayNameDe = "Trakt",
        displayNameEn = "Trakt",
        descriptionDe = "Trending-Filme & -Serien über Trakt.tv (benötigt Trakt Client-ID)",
        descriptionEn = "Trending movies & shows via Trakt.tv (needs a Trakt client ID)"
    );

    val displayName: String get() = AppText.pick(displayNameDe, displayNameEn)

    val description: String get() = AppText.pick(descriptionDe, descriptionEn)

    companion object {
        fun fromId(id: String?): HeroTrendingSource =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}
