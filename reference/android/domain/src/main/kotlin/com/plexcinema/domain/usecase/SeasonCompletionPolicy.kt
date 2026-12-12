package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.Season
import com.plexcinema.domain.model.SeasonCompletionStatus

/**
 * Fachliche Bewertung der Staffelvollständigkeit (SERIES-001):
 * - Specials (`seasonNumber <= 0`) erhalten keine Completed-Kennzeichnung und beeinflussen reguläre Staffeln nicht.
 * - Unvollständige, fehlerhafte oder inkonsistente Episodendaten liefern `UNKNOWN` (niemals `COMPLETED`).
 * - Leere Episodenlisten liefern `NOT_COMPLETED`.
 * - Eine reguläre Staffel ist ausschließlich `COMPLETED`, wenn alle Episoden nachweislich `viewCount > 0` haben.
 */
data class SeasonIndicatorSpec(
    val showCompletedCheck: Boolean,
    val colorHex: Long = 0xFF34D399L,
    val sizeDp: Int = 18
)

object SeasonCompletionPolicy {

    fun resolveIndicator(season: Season): SeasonIndicatorSpec =
        SeasonIndicatorSpec(
            showCompletedCheck = evaluate(season) == SeasonCompletionStatus.COMPLETED
        )

    fun evaluate(season: Season): SeasonCompletionStatus {
        if (season.seasonNumber <= 0) {
            return SeasonCompletionStatus.NOT_COMPLETED
        }
        if (!season.episodesComplete) {
            return SeasonCompletionStatus.UNKNOWN
        }
        val expected = season.expectedEpisodeCount
        if (expected != null && expected > 0 && season.episodes.size < expected) {
            return SeasonCompletionStatus.UNKNOWN
        }
        if (season.episodes.isEmpty()) {
            return SeasonCompletionStatus.NOT_COMPLETED
        }
        val hasInvalidStatus = season.episodes.any { ep ->
            val count = ep.viewCount
            count != null && count < 0
        }
        if (hasInvalidStatus) {
            return SeasonCompletionStatus.UNKNOWN
        }
        val allWatched = season.episodes.all { it.isProvablyWatched() }
        return if (allWatched) {
            SeasonCompletionStatus.COMPLETED
        } else {
            SeasonCompletionStatus.NOT_COMPLETED
        }
    }
}
