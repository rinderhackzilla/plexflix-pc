package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.PlexMediaKind
import com.plexcinema.domain.model.Season
import com.plexcinema.domain.model.SeasonCompletionStatus

/**
 * Plex seen state (UX-010) and the size of its square field. The Requests status badge comes from
 * [RequestsStatusPolicy.resolveCoverBadge] (M5 S4), which also decides that only one of both is shown.
 */
object SeenIndicatorPolicy {

    fun isSeen(item: MediaItem): Boolean {
        if (item.plexRef == null || item.availability != AvailabilityStatus.AVAILABLE) {
            return false
        }
        return when (item.mediaKind) {
            PlexMediaKind.MOVIE, PlexMediaKind.EPISODE -> item.viewCount > 0
            PlexMediaKind.SHOW, PlexMediaKind.SEASON -> {
                val total = item.leafCount
                val viewed = item.viewedLeafCount
                total != null && total > 0 && viewed != null && viewed >= total
            }
        }
    }

    fun isSeasonSeen(season: Season): Boolean =
        SeasonCompletionPolicy.evaluate(season) == SeasonCompletionStatus.COMPLETED

    /**
     * Berechnet die proportionale Quadratgröße (in dp) für das Seen-Overlay anhand der
     * kürzeren gerenderten Cover-Kante (`shortSideDp`).
     *
     * Gibt `null` zurück, wenn das Cover zu klein ist (`< 36 dp`), damit sehr kleine Artworks
     * nicht unverhältnismäßig verdeckt werden.
     */
    fun resolveOverlayBoxSizeDp(shortSideDp: Float): Float? {
        if (shortSideDp < MIN_COVER_SHORT_SIDE_DP) return null
        return (shortSideDp * PROPORTIONAL_FACTOR).coerceIn(MIN_OVERLAY_SIZE_DP, MAX_OVERLAY_SIZE_DP)
    }

    const val MIN_COVER_SHORT_SIDE_DP: Float = 36f
    const val PROPORTIONAL_FACTOR: Float = 0.19f
    const val MIN_OVERLAY_SIZE_DP: Float = 13f
    const val MAX_OVERLAY_SIZE_DP: Float = 32f
}
