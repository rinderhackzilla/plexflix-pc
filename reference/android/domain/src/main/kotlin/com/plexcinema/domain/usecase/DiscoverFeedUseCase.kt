package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SearchSourceStatus
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class DiscoverItem(
    val item: MediaItem,
    val availableInPlex: Boolean,
    /** M5 SE2b: how the Plex item was found; set by the similar row, null elsewhere for now. */
    val plexMatch: PlexMatch? = null
) {
    /** Requests status of the card from [RequestsStatusPolicy] (M5 P4); null = Plex title. */
    val requestsStatus: RequestsStatusKind?
        get() = if (availableInPlex) null else RequestsStatusPolicy.kindOf(item.availability)
}

/**
 * Plex item for a remote title (M5 SE2b). Since A8 only [Confidence.TMDB_GUID] exists: an exact TMDB id of the same
 * type from [PlexAvailabilityPolicy] or a pinned `searchLocal` hit (K2). Title/year never creates a match.
 */
data class PlexMatch(
    val item: MediaItem,
    val confidence: Confidence,
    /** The remote (Seerr) title that was matched. */
    val remote: MediaItem? = null,
) {
    enum class Confidence { TMDB_GUID }
}

data class DiscoverFeedResult(
    val trendingMovies: List<DiscoverItem> = emptyList(),
    val trendingSeries: List<DiscoverItem> = emptyList(),
    val popularMovies: List<DiscoverItem> = emptyList(),
    val popularSeries: List<DiscoverItem> = emptyList(),
    val requests: List<SeerrRequest> = emptyList(),
    /**
     * M5 K2: Plex match per request id for „Meine Anfragen“. The request stays in the history; only OK opens Plex.
     * Only the exact TMDB match applies (no title guess).
     */
    val requestPlexMatches: Map<Long, PlexMatch> = emptyMap(),
    /** A6: Plex availability per request id (H4), from the same policy as every card. */
    val requestPlexAvailability: Map<Long, PlexAvailability> = emptyMap(),
    val trendingError: String? = null,
    val requestsError: String? = null,
    /**
     * A6 (S3): state of the Plex catalog behind this feed. Not [SearchSourceStatus.OK]: no card claims „in Plex“
     * or „requestable“, Discover shows „Verfügbarkeit unbekannt“ next to „Aktualisieren“.
     */
    val plexCatalogStatus: SearchSourceStatus = SearchSourceStatus.OK
) {
    val hasAnyContent: Boolean
        get() = trendingMovies.isNotEmpty() ||
            trendingSeries.isNotEmpty() ||
            popularMovies.isNotEmpty() ||
            popularSeries.isNotEmpty() ||
            requests.isNotEmpty()
}

/**
 * Lädt Discover-Trends (Filme & Serien) und eigene Seerr-Anfragen parallel und gleicht sie über den gemeinsamen
 * Plex-Katalog und [PlexAvailabilityPolicy] gegen Plex ab (DISC-001, A6: nur exakte TMDB-ID, K2).
 */
class DiscoverFeedUseCase(
    mediaRepository: MediaRepository,
    private val seerrRepository: SeerrRepository,
    private val catalogLoader: PlexCatalogLoader = PlexCatalogLoader(mediaRepository)
) {
    suspend operator fun invoke(): DiscoverFeedResult = coroutineScope {
        val trendingDef = async { seerrRepository.getDiscoverTrending() }
        val popMoviesDef = async { seerrRepository.getDiscoverPopularMovies() }
        val popSeriesDef = async { seerrRepository.getDiscoverPopularSeries() }
        val requestsDef = async { seerrRepository.getRequests() }
        val catalogDef = async { catalogLoader.load() }

        val trendingRes = trendingDef.await()
        val popMoviesRes = popMoviesDef.await()
        val popSeriesRes = popSeriesDef.await()
        val requestsRes = requestsDef.await()
        val catalog = catalogDef.await()

        val trendingRaw = (trendingRes as? AppResult.Success)?.data.orEmpty()
        val trendingMovies = trendingRaw
            .filter { it.type == MediaType.MOVIE }
            .map { toDiscoverItem(it, catalog) }
        val trendingSeries = trendingRaw
            .filter { it.type == MediaType.SERIES }
            .map { toDiscoverItem(it, catalog) }

        val trendingKeys = (trendingMovies + trendingSeries).map { dedupKey(it.item) }.toSet()

        val popularMovies = ((popMoviesRes as? AppResult.Success)?.data.orEmpty())
            .filter { it.type == MediaType.MOVIE }
            .map { toDiscoverItem(it, catalog) }
            .filter { dedupKey(it.item) !in trendingKeys }

        val popularSeries = ((popSeriesRes as? AppResult.Success)?.data.orEmpty())
            .filter { it.type == MediaType.SERIES }
            .map { toDiscoverItem(it, catalog) }
            .filter { dedupKey(it.item) !in trendingKeys }

        val requests = (requestsRes as? AppResult.Success)?.data.orEmpty()
        val requestVerdicts = requests.associate { req -> req.requestId to requestVerdict(req, catalog) }
        val requestPlexMatches = requestVerdicts.mapNotNull { (id, verdict) -> verdict.match?.let { id to it } }.toMap()

        val trendingError = when {
            trendingRes is AppResult.Error &&
                popMoviesRes is AppResult.Error &&
                popSeriesRes is AppResult.Error -> trendingRes.error.message
            trendingRes is AppResult.Error &&
                trendingMovies.isEmpty() &&
                trendingSeries.isEmpty() &&
                popularMovies.isEmpty() &&
                popularSeries.isEmpty() -> trendingRes.error.message
            else -> null
        }
        val requestsError = (requestsRes as? AppResult.Error)?.error?.message

        DiscoverFeedResult(
            trendingMovies = trendingMovies,
            trendingSeries = trendingSeries,
            popularMovies = popularMovies,
            popularSeries = popularSeries,
            requests = requests,
            requestPlexMatches = requestPlexMatches,
            requestPlexAvailability = requestVerdicts.mapValues { it.value.availability },
            trendingError = trendingError,
            requestsError = requestsError,
            plexCatalogStatus = catalog.status
        )
    }

    /**
     * A6 (K2): only an exact TMDB match shows the Plex card; the match travels with it, so opening goes through the
     * SE2 router straight to Plex. Everything else stays a Requests card and carries its Plex availability
     * (NOT_IN_PLEX or UNKNOWN) for caption, badge and actions.
     */
    private fun toDiscoverItem(remote: MediaItem, catalog: PlexCatalog): DiscoverItem {
        val verdict = catalog.availabilityOf(remote)
        val match = verdict.match
        if (verdict.availability == PlexAvailability.IN_PLEX && match != null) {
            return DiscoverItem(
                item = match.item.copy(availability = AvailabilityStatus.AVAILABLE),
                availableInPlex = true,
                plexMatch = match
            )
        }
        return DiscoverItem(
            item = remote.copy(plexAvailability = verdict.availability),
            availableInPlex = false
        )
    }

    private fun requestVerdict(req: SeerrRequest, catalog: PlexCatalog): PlexAvailabilityVerdict {
        val remote = MediaItem(
            id = "seerr:${req.tmdbId ?: 0L}", title = req.mediaTitle, year = null, type = req.mediaType, overview = "",
            runtimeMinutes = null, externalIds = com.plexcinema.domain.model.ExternalIds(tmdbId = req.tmdbId), availability = req.status
        )
        return catalog.availabilityOf(remote)
    }

    private fun dedupKey(item: MediaItem): String =
        item.externalIds.tmdbId?.let { "${item.type}:tmdb:$it" } ?: MediaMatcher.titleYearKey(item)
}
