package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.MediaItem

/**
 * Index-Helfer für Plex- und Seerr-Titel. Die Plex-Zuordnung entscheidet allein [PlexAvailabilityPolicy]
 * (exakte TMDB-ID, K2); Titel/Jahr dient nur noch zum Erkennen offener Namensvettern, zum Deduplizieren und zum
 * Ausschließen des Quelltitels.
 */
internal object MediaMatcher {
    fun buildPlexIndex(plexItems: List<MediaItem>): PlexIndex {
        val byTmdb = plexItems.mapNotNull { item ->
            item.externalIds.tmdbId?.let { (item.type to it) to item }
        }.toMap()
        val titleYearHits = plexItems.distinctBy { it.id }.groupBy { titleYearKey(it) }
        return PlexIndex(byTmdb = byTmdb, titleYearHits = titleYearHits)
    }

    /**
     * Type, normalized title and year. Punctuation and spacing differ between Plex and Seerr
     * („Der Herr der Ringe - Die zwei Türme“ vs. „Der Herr der Ringe: Die zwei Türme“), so only letters
     * and digits count.
     */
    fun titleYearKey(item: MediaItem): String =
        "${item.type}:${normalizeTitle(item.title)}:${item.year ?: ""}"

    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]+")

    fun normalizeTitle(title: String): String = title.lowercase().replace(NON_ALNUM, " ").trim()

    data class PlexIndex(
        val byTmdb: Map<Pair<com.plexcinema.domain.model.MediaType, Long>, MediaItem>,
        /** All items per title/year key; the policy uses it to detect namesakes without TMDB id. */
        val titleYearHits: Map<String, List<MediaItem>> = emptyMap()
    )
}
