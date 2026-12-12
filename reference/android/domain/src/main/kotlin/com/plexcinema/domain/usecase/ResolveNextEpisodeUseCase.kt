package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.Episode
import com.plexcinema.domain.model.NextEpisodeInfo
import com.plexcinema.domain.model.Season
import com.plexcinema.domain.model.SeriesDetail

/**
 * Pure chronological next-episode resolver for PLAY-006.
 *
 * Binding rules:
 * - Always selects the immediate chronologically following available episode in Plex order.
 * - Watched status is intentionally ignored (already-watched episodes are NOT skipped).
 * - Never jumps backwards or loops to the beginning of the series.
 * - Season 0 (Specials) remains separate from regular seasons (> 0).
 * - Returns null if current episode cannot be identified or no valid next episode exists.
 */
object ResolveNextEpisodeUseCase {

    fun resolve(
        seriesDetail: SeriesDetail,
        currentEpisodeRatingKey: String
    ): NextEpisodeInfo? {
        if (currentEpisodeRatingKey.isBlank()) return null

        val sortedSeasons = seriesDetail.seasons
            .sortedBy { it.seasonNumber }

        var currentSeasonIndex = -1
        var currentEpisodeIndex = -1
        var currentSeasonNumber = Int.MIN_VALUE

        for ((sIdx, season) in sortedSeasons.withIndex()) {
            val sortedEpisodes = season.episodes.sortedBy { it.number }
            val epIdx = sortedEpisodes.indexOfFirst { it.ratingKey == currentEpisodeRatingKey }
            if (epIdx >= 0) {
                currentSeasonIndex = sIdx
                currentEpisodeIndex = epIdx
                currentSeasonNumber = season.seasonNumber
                break
            }
        }

        if (currentSeasonIndex < 0 || currentEpisodeIndex < 0) return null

        val currentSeason = sortedSeasons[currentSeasonIndex]
        val currentSeasonEpisodes = currentSeason.episodes.sortedBy { it.number }
        val nextInSameSeason = currentSeasonEpisodes
            .drop(currentEpisodeIndex + 1)
            .firstOrNull(::isPlayableCandidate)

        if (nextInSameSeason != null) {
            return toNextEpisodeInfo(seriesDetail, currentSeason, nextInSameSeason)
        }

        // Specials (seasonNumber <= 0) never auto-advance into regular seasons,
        // and regular seasons (> 0) never auto-advance into Specials.
        if (currentSeasonNumber <= 0) return null

        for (sIdx in (currentSeasonIndex + 1) until sortedSeasons.size) {
            val candidateSeason = sortedSeasons[sIdx]
            if (candidateSeason.seasonNumber <= 0) continue
            val nextEp = candidateSeason.episodes
                .sortedBy { it.number }
                .firstOrNull(::isPlayableCandidate)
            if (nextEp != null) {
                return toNextEpisodeInfo(seriesDetail, candidateSeason, nextEp)
            }
        }

        return null
    }

    /**
     * PLAY-007: chronologisch vorherige verfügbare Folge, spiegelbildlich zu [resolve].
     * Am Staffelanfang die letzte Folge der vorherigen regulären Staffel; Specials (Staffel 0) bleiben
     * getrennt. Null bei der ersten Folge der Serie oder unbekannter Folge.
     */
    fun resolvePrevious(
        seriesDetail: SeriesDetail,
        currentEpisodeRatingKey: String
    ): NextEpisodeInfo? {
        if (currentEpisodeRatingKey.isBlank()) return null
        val sortedSeasons = seriesDetail.seasons.sortedBy { it.seasonNumber }
        val seasonIndex = sortedSeasons.indexOfFirst { season ->
            season.episodes.any { it.ratingKey == currentEpisodeRatingKey }
        }
        if (seasonIndex < 0) return null
        val currentSeason = sortedSeasons[seasonIndex]
        val episodes = currentSeason.episodes.sortedBy { it.number }
        val episodeIndex = episodes.indexOfFirst { it.ratingKey == currentEpisodeRatingKey }

        episodes.take(episodeIndex).lastOrNull(::isPlayableCandidate)?.let {
            return toNextEpisodeInfo(seriesDetail, currentSeason, it)
        }
        if (currentSeason.seasonNumber <= 0) return null

        for (sIdx in (seasonIndex - 1) downTo 0) {
            val candidateSeason = sortedSeasons[sIdx]
            if (candidateSeason.seasonNumber <= 0) continue
            val previousEp = candidateSeason.episodes
                .sortedBy { it.number }
                .lastOrNull(::isPlayableCandidate)
            if (previousEp != null) {
                return toNextEpisodeInfo(seriesDetail, candidateSeason, previousEp)
            }
        }
        return null
    }

    private fun isPlayableCandidate(episode: Episode): Boolean =
        episode.availableInPlex && episode.ratingKey.isNotBlank()

    private fun toNextEpisodeInfo(
        seriesDetail: SeriesDetail,
        season: Season,
        episode: Episode
    ): NextEpisodeInfo = NextEpisodeInfo(
        ratingKey = episode.ratingKey,
        seriesRatingKey = seriesDetail.item.playableRatingKey
            ?.takeIf { it.isNotBlank() }
            ?: seriesDetail.item.id,
        seriesTitle = seriesDetail.item.title,
        seasonNumber = season.seasonNumber,
        episodeNumber = episode.number,
        episodeTitle = episode.title,
        overview = episode.overview,
        artworkUrl = episode.artworkUrl ?: seriesDetail.item.backdropUrl,
        logoUrl = seriesDetail.item.logoUrl,
        durationMinutes = episode.durationMinutes,
        episodeImageUrl = episode.artworkUrl
    )
}
