package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.isNotConnected
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SearchSourceStatus
import com.plexcinema.domain.model.UnifiedSearchResult
import com.plexcinema.domain.model.UnifiedSearchItem
import com.plexcinema.domain.model.UnifiedSearchSource
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Unified search over Plex and Requests (M5). E-S-5: if the Plex search fails, the search is not available.
 *
 * A9 (R3, H4, K2): Requests hits are checked against the complete Plex catalog (not only the 12 hub hits) with
 * [PlexAvailabilityPolicy]. Exact TMDB match → the Plex title; otherwise a Requests hit that is requestable only when
 * confirmed absent. Catalog not OK → hits stay visible, none is requestable ([UnifiedSearchResult.plexCatalogStatus]).
 */
class UnifiedSearchUseCase(
    private val mediaRepository: MediaRepository,
    private val seerrRepository: SeerrRepository,
    private val catalogLoader: PlexCatalogLoader = PlexCatalogLoader(mediaRepository)
) {
    suspend operator fun invoke(query: String): AppResult<UnifiedSearchResult> = coroutineScope {
        val plexDeferred = async { mediaRepository.searchLocal(query) }
        val seerrDeferred = async { seerrRepository.searchDiscovery(query) }
        // Started with the hub search (Bericht 10 §19 risk): the repository caches complete libraries for 90 s.
        val catalogDeferred = async { catalogLoader.load() }

        val plexRes = plexDeferred.await()
        val seerrRes = seerrDeferred.await()

        when {
            plexRes is AppResult.Success && seerrRes is AppResult.Success -> {
                val catalog = catalogDeferred.await()
                AppResult.Success(
                    UnifiedSearchResult(
                        plexMatches = plexRes.data,
                        seerrMatches = seerrRes.data,
                        combinedMatches = combine(plexRes.data, seerrRes.data, catalog),
                        plexCatalogStatus = catalog.status
                    )
                )
            }
            // Local Plex search remains usable if the Seerr query fails; the failure is reported, not hidden.
            plexRes is AppResult.Success -> AppResult.Success(
                // No Requests hits to check: the catalog is not needed.
                UnifiedSearchResult(
                    plexMatches = plexRes.data,
                    seerrMatches = emptyList(),
                    combinedMatches = plexRes.data.map {
                        UnifiedSearchItem(it, UnifiedSearchSource.PLEX, availableInPlex = true, canRequest = false)
                    },
                    requestsSource = if ((seerrRes as AppResult.Error).error.isNotConnected) {
                        SearchSourceStatus.NOT_CONNECTED
                    } else {
                        SearchSourceStatus.UNAVAILABLE
                    }
                )
            ).also { catalogDeferred.cancel() }
            plexRes is AppResult.Error -> {
                catalogDeferred.cancel()
                plexRes
            }
            else -> AppResult.Success(UnifiedSearchResult(emptyList(), emptyList()))
        }
    }

    private fun combine(
        plex: List<com.plexcinema.domain.model.MediaItem>,
        seerr: List<com.plexcinema.domain.model.MediaItem>,
        catalog: PlexCatalog
    ): List<UnifiedSearchItem> {
        val local = plex.map { UnifiedSearchItem(it, UnifiedSearchSource.PLEX, true, false) }
        val localIds = plex.mapTo(mutableSetOf()) { it.id }
        // A hub hit with the same TMDB id already shows the title as Plex (K2: TMDB id, never title/year).
        val hubTmdb = plex.mapNotNullTo(mutableSetOf()) { p -> p.externalIds.tmdbId?.takeIf { it > 0L }?.let { p.type to it } }
        // Hub hits are Plex data too: a namesake there without TMDB id leaves the identity open, like in the catalog.
        val hubNamesakes = plex.filter { (it.externalIds.tmdbId ?: 0L) <= 0L }.mapTo(mutableSetOf()) { MediaMatcher.titleYearKey(it) }
        val catalogPlex = mutableListOf<UnifiedSearchItem>()
        val remote = seerr.mapNotNull { item ->
            val tmdbId = item.externalIds.tmdbId?.takeIf { it > 0L }
            if (tmdbId != null && (item.type to tmdbId) in hubTmdb) return@mapNotNull null
            val verdict = catalog.availabilityOf(item).let { v ->
                if (v.availability == PlexAvailability.NOT_IN_PLEX && MediaMatcher.titleYearKey(item) in hubNamesakes) {
                    PlexAvailabilityVerdict(PlexAvailability.UNKNOWN)
                } else {
                    v
                }
            }
            val match = verdict.match
            if (verdict.availability == PlexAvailability.IN_PLEX && match != null) {
                // In Plex but outside the 12 hub hits (F-10c, AK12): the Plex title, never requestable.
                if (localIds.add(match.item.id)) {
                    catalogPlex += UnifiedSearchItem(match.item.copy(availability = AvailabilityStatus.AVAILABLE), UnifiedSearchSource.PLEX, true, false)
                }
                return@mapNotNull null
            }
            UnifiedSearchItem(
                item = item.copy(plexAvailability = verdict.availability),
                source = UnifiedSearchSource.SEERR,
                availableInPlex = false,
                canRequest = tmdbId != null && PlexAvailabilityPolicy.isRequestable(verdict.availability, item.availability)
            )
        }
        return local + catalogPlex + remote
    }
}
