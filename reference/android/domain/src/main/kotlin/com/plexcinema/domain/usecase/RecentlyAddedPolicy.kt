package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexLibrarySection

/**
 * Paginiertes Ergebnis der Home-Screen-Sektion „Kürzlich hinzugefügt“ (LIBRARY-005).
 */
data class RecentlyAddedPage(
    val items: List<MediaItem>,
    val hasMore: Boolean,
    val reportedTotalSize: Int? = null,
    val partialFailureCount: Int = 0
)

/**
 * Zentrale, plattformneutrale Policy für „Kürzlich hinzugefügt“ (LIBRARY-005).
 *
 * Verbindliche Regeln:
 * - Ausschließlich angepinnte Video-Mediatheken (`movie` und `show`; keine Musik-/Foto-Bibliotheken).
 * - Deduplizierung nach stabiler [MediaItem.id]: bei mehreren Episoden/Staffeln derselben Serie
 *   gewinnt der Eintrag mit dem höchsten tatsächlichen `addedAtEpochSec` (Tie-Breaker `updatedAtEpochSec`).
 * - Deterministische Sortierung: `addedAtEpochSec DESC` → `updatedAtEpochSec DESC` → `id ASC`.
 * - Initial 24 Einträge, Nachladen in 24er-Schritten bis maximal 60 Einträge.
 */
object RecentlyAddedPolicy {
    const val INITIAL_PAGE_SIZE: Int = 24
    const val PAGE_INCREMENT: Int = 24
    const val MAX_HOME_ITEMS: Int = 60

    fun filterEligibleVideoLibraries(
        libraries: List<PlexLibrarySection>,
        unpinnedIds: Set<String>
    ): List<PlexLibrarySection> = libraries.filter { section ->
        section.id !in unpinnedIds && isVideoLibraryType(section.type)
    }

    fun isVideoLibraryType(rawType: String?): Boolean {
        val normalized = rawType?.trim()?.lowercase() ?: return false
        return normalized == "movie" || normalized == "show"
    }

    fun isVideoMetadataType(rawType: String?): Boolean {
        val normalized = rawType?.trim()?.lowercase() ?: return false
        return normalized == "movie" ||
            normalized == "show" ||
            normalized == "season" ||
            normalized == "episode"
    }

    fun nextWindowSize(currentLimit: Int): Int =
        (currentLimit.coerceAtLeast(0) + PAGE_INCREMENT).coerceAtMost(MAX_HOME_ITEMS)

    fun mergeAndSort(
        candidates: List<MediaItem>,
        eligibleSectionIds: Set<String>? = null,
        maxItems: Int = MAX_HOME_ITEMS
    ): List<MediaItem> {
        val limit = maxItems.coerceIn(0, MAX_HOME_ITEMS)
        if (limit == 0 || candidates.isEmpty()) return emptyList()

        val deduplicated = LinkedHashMap<String, MediaItem>()
        for (item in candidates) {
            val cleanId = item.id.trim()
            if (cleanId.isEmpty()) continue
            if (item.type != MediaType.MOVIE && item.type != MediaType.SERIES) continue
            if (eligibleSectionIds != null) {
                val secId = item.librarySectionId?.trim()
                if (secId.isNullOrEmpty() || secId !in eligibleSectionIds) continue
            }

            val existing = deduplicated[cleanId]
            if (existing == null || isNewerCandidate(item, existing)) {
                deduplicated[cleanId] = item
            }
        }

        return deduplicated.values
            .sortedWith(RECENTLY_ADDED_COMPARATOR)
            .take(limit)
    }

    fun computeHasMore(
        totalDeduplicatedCandidates: Int,
        requestedLimit: Int,
        anySectionHasMore: Boolean,
        maxItems: Int = MAX_HOME_ITEMS
    ): Boolean {
        val effectiveLimit = requestedLimit.coerceIn(0, maxItems)
        if (effectiveLimit >= maxItems) return false
        return totalDeduplicatedCandidates > effectiveLimit || anySectionHasMore
    }

    private fun isNewerCandidate(candidate: MediaItem, incumbent: MediaItem): Boolean {
        val candAdded = candidate.addedAtEpochSec
        val incAdded = incumbent.addedAtEpochSec
        if (candAdded != incAdded) {
            return when {
                candAdded == null -> false
                incAdded == null -> true
                else -> candAdded > incAdded
            }
        }
        val candUpdated = candidate.updatedAtEpochSec
        val incUpdated = incumbent.updatedAtEpochSec
        if (candUpdated != incUpdated) {
            return when {
                candUpdated == null -> false
                incUpdated == null -> true
                else -> candUpdated > incUpdated
            }
        }
        return false
    }

    private val RECENTLY_ADDED_COMPARATOR: Comparator<MediaItem> =
        compareBy<MediaItem> { it.addedAtEpochSec == null }
            .thenByDescending { it.addedAtEpochSec ?: Long.MIN_VALUE }
            .thenBy { it.updatedAtEpochSec == null }
            .thenByDescending { it.updatedAtEpochSec ?: Long.MIN_VALUE }
            .thenBy { it.id }
}
