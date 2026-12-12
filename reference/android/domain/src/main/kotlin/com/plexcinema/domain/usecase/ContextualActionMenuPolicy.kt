package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.Episode
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.PlexMediaKind
import com.plexcinema.domain.model.resumeLine

/**
 * Verbindlicher Aktionsumfang für das kontextsensitive Aktionsmenü (UX-009).
 * Ausschließlich diese fünf Aktionen sind zulässig.
 */
enum class ContextualMediaAction {
    REMOVE_FROM_CONTINUE_WATCHING,
    GO_TO_SERIES,
    GO_TO_SEASON,
    MARK_WATCHED,
    MARK_UNWATCHED
}

/**
 * Einheitliche Beschreibung eines fokussierten Medieninhalts für das Kontextmenü.
 */
data class ContextualMediaTarget(
    val title: String,
    val subtitle: String? = null,
    val kind: PlexMediaKind,
    val actionRatingKey: String,
    val seriesRatingKey: String? = null,
    val seasonNumber: Int? = null,
    val isWatched: Boolean = false,
    val availableInPlex: Boolean = true
)

/**
 * Aktueller Bildschirmkontext für Sonderregeln (z. B. bereits geöffnete Serie/Staffel auf SeriesDetailScreen).
 */
data class ContextualMenuScreenContext(
    val currentSeriesId: String? = null,
    val currentSeasonNumber: Int? = null
)

/**
 * Reine Domain-Policy zur deterministischen Berechnung der zulässigen Kontextmenü-Aktionen (UX-009).
 */
object ContextualActionMenuPolicy {

    fun resolveActions(
        target: ContextualMediaTarget,
        continueWatchingKeys: Set<String>,
        screenContext: ContextualMenuScreenContext = ContextualMenuScreenContext()
    ): List<ContextualMediaAction> {
        if (!target.availableInPlex) return emptyList()
        val cleanActionKey = target.actionRatingKey.trim()
        if (cleanActionKey.isEmpty()) return emptyList()

        if (target.kind != PlexMediaKind.MOVIE && target.kind != PlexMediaKind.EPISODE) {
            return emptyList()
        }

        val actions = mutableListOf<ContextualMediaAction>()

        if (cleanActionKey in continueWatchingKeys) {
            actions += ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING
        }

        if (target.kind == PlexMediaKind.EPISODE) {
            val seriesKey = target.seriesRatingKey?.trim().orEmpty()
            val isSameSeries = seriesKey.isNotEmpty() && seriesKey == screenContext.currentSeriesId?.trim()
            if (seriesKey.isNotEmpty() && !isSameSeries) {
                actions += ContextualMediaAction.GO_TO_SERIES
            }
            val seasonNum = target.seasonNumber
            val isSameSeason = isSameSeries && seasonNum != null && seasonNum == screenContext.currentSeasonNumber
            if (seriesKey.isNotEmpty() && seasonNum != null && !isSameSeason) {
                actions += ContextualMediaAction.GO_TO_SEASON
            }
        }

        if (target.isWatched) {
            actions += ContextualMediaAction.MARK_UNWATCHED
        } else {
            actions += ContextualMediaAction.MARK_WATCHED
        }

        return actions
    }

    fun targetFromMediaItem(
        item: MediaItem,
        availableInPlex: Boolean = item.availability == AvailabilityStatus.AVAILABLE || item.plexRef != null
    ): ContextualMediaTarget {
        val ep = item.episodeContext
        val kind = when {
            ep != null -> PlexMediaKind.EPISODE
            else -> item.mediaKind
        }
        return ContextualMediaTarget(
            title = item.title,
            subtitle = item.resumeLine() ?: item.year?.toString(),
            kind = kind,
            actionRatingKey = item.effectiveActionRatingKey,
            seriesRatingKey = ep?.seriesRatingKey ?: if (kind == PlexMediaKind.EPISODE) item.id else null,
            seasonNumber = ep?.seasonNumber,
            isWatched = item.viewCount > 0,
            availableInPlex = availableInPlex
        )
    }

    fun targetFromEpisode(
        episode: Episode,
        seriesId: String,
        seriesTitle: String,
        seasonNumber: Int
    ): ContextualMediaTarget {
        val epCode = "S${seasonNumber.toString().padStart(2, '0')}E${episode.number.toString().padStart(2, '0')}"
        return ContextualMediaTarget(
            title = episode.title,
            subtitle = "$seriesTitle · $epCode",
            kind = PlexMediaKind.EPISODE,
            actionRatingKey = episode.ratingKey,
            seriesRatingKey = seriesId,
            seasonNumber = seasonNumber,
            isWatched = episode.isProvablyWatched(),
            availableInPlex = episode.availableInPlex && episode.ratingKey.isNotBlank()
        )
    }
}
