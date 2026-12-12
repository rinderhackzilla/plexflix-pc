package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SearchSourceStatus
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/** Read-only Plex searches per similar row for Seerr titles „in library“ the catalog did not match. */
private const val MAX_LIBRARY_LOOKUPS = 4

data class DetailEnrichmentResult(
    val similarItems: List<DiscoverItem> = emptyList(),
    val castMembers: List<CastMember> = emptyList()
)

/**
 * Lädt ähnliche Filme/Serien (DETAIL-001) und Cast-Porträts (DETAIL-002) unabhängig
 * und fehlerresilient, ohne bestehende Detaildaten zu blockieren.
 *
 * A8 (S5, P5, H5): Plex-Treffer nur über exakte TMDB-ID (K2): aus dem gemeinsamen Katalog oder aus einer
 * read-only `searchLocal`-Bestätigung. Plex-Items außerhalb des Katalogs (Plex-Similar, Suchtreffer) zählen nur aus
 * angehefteten Mediatheken ([PinnedLibraryFilter]). Ohne vollständigen Katalog keine ungeprüften Requests-Karten:
 * nur Plex-Similar und bestätigte Treffer (T14).
 */
class DetailEnrichmentUseCase(
    private val mediaRepository: MediaRepository,
    private val seerrRepository: SeerrRepository,
    private val catalogLoader: PlexCatalogLoader = PlexCatalogLoader(mediaRepository)
) {
    suspend fun loadSimilar(sourceItem: MediaItem): List<DiscoverItem> = coroutineScope {
        val tmdbId = sourceItem.externalIds.tmdbId
        val seerrDef = if (tmdbId != null) {
            async { seerrRepository.getSimilarMedia(tmdbId, sourceItem.type) }
        } else {
            null
        }
        val plexSimilarDef = async { mediaRepository.getSimilarPlexMedia(sourceItem.id, sourceItem.type) }
        val catalogDef = async { catalogLoader.load() }
        val pinnedDef = async { (mediaRepository.getPinnedVideoSectionIds() as? AppResult.Success)?.data.orEmpty() }

        val seerrItems = (seerrDef?.await() as? AppResult.Success)?.data.orEmpty()
        val pinned = pinnedDef.await()
        val plexSimilar = PinnedLibraryFilter.filter(
            (plexSimilarDef.await() as? AppResult.Success)?.data.orEmpty().filter { it.type == sourceItem.type },
            pinned
        )
        val catalog = catalogDef.await()
        val catalogOk = catalog.status == SearchSourceStatus.OK

        val sourceTitleKey = MediaMatcher.titleYearKey(sourceItem)
        val sourceTmdb = sourceItem.externalIds.tmdbId
        fun isSource(candidate: MediaItem): Boolean =
            candidate.id == sourceItem.id ||
                (sourceTmdb != null && candidate.externalIds.tmdbId == sourceTmdb) ||
                MediaMatcher.titleYearKey(candidate) == sourceTitleKey

        val remoteCandidates = seerrItems.filter { it.type == sourceItem.type && !isSource(it) }

        // Seerr reports these as in the library, but the catalog did not confirm them (or is unavailable): one
        // read-only Plex search per title. Only a hit from a pinned library with the same TMDB id confirms (K2, H5).
        val searchHits = remoteCandidates
            .filter { it.availability == AvailabilityStatus.AVAILABLE && (it.externalIds.tmdbId ?: 0L) > 0L }
            .filter { catalog.availabilityOf(it).availability != PlexAvailability.IN_PLEX }
            .take(MAX_LIBRARY_LOOKUPS)
            .map { candidate -> async { (mediaRepository.searchLocal(candidate.title) as? AppResult.Success)?.data.orEmpty() } }
            .flatMap { it.await() }
        val confirmedBySearch = PinnedLibraryFilter.filter(searchHits, pinned)
            .mapNotNull { hit -> hit.externalIds.tmdbId?.takeIf { it > 0L }?.let { (hit.type to it) to hit } }
            .toMap()

        fun plexCard(plexItem: MediaItem, remote: MediaItem?): DiscoverItem? {
            if (plexItem.id == sourceItem.id) return null
            return DiscoverItem(
                item = plexItem.copy(availability = AvailabilityStatus.AVAILABLE),
                availableInPlex = true,
                plexMatch = remote?.let { PlexMatch(plexItem, PlexMatch.Confidence.TMDB_GUID, it) }
            )
        }

        val remoteCards = remoteCandidates.mapNotNull { candidate ->
            val verdict = catalog.availabilityOf(candidate)
            val plexItem = verdict.match?.item
                ?: candidate.externalIds.tmdbId?.let { confirmedBySearch[candidate.type to it] }
            when {
                plexItem != null -> plexCard(plexItem, candidate)
                // T14: without a complete catalog no unchecked Requests card.
                !catalogOk -> null
                else -> DiscoverItem(item = candidate.copy(plexAvailability = verdict.availability), availableInPlex = false)
            }
        }
        val plexSimilarCards = plexSimilar.filterNot(::isSource).mapNotNull { plexCard(it, null) }
        // As before, Plex-Similar fills in when Seerr has nothing; without a catalog it also backs up the few
        // confirmed Seerr hits.
        val cards = when {
            remoteCandidates.isEmpty() -> plexSimilarCards
            catalogOk -> remoteCards
            else -> remoteCards + plexSimilarCards
        }

        val seenKeys = mutableSetOf<String>()
        cards
            .filter { card ->
                val dedupKey = card.item.externalIds.tmdbId?.let { "${card.item.type}:tmdb:$it" }
                    ?: MediaMatcher.titleYearKey(card.item)
                seenKeys.add(dedupKey)
            }
            .take(16)
    }

    suspend fun loadCast(sourceItem: MediaItem): List<CastMember> {
        val baseCast = if (sourceItem.castMembers.isNotEmpty()) {
            sourceItem.castMembers
        } else {
            sourceItem.cast.map { CastMember(name = it) }
        }
        val tmdbId = sourceItem.externalIds.tmdbId
        val needsRemote = tmdbId != null && (
            baseCast.isEmpty() ||
                baseCast.any { it.profileUrl == null || it.character == null || it.tmdbPersonId == null }
            )
        if (!needsRemote || tmdbId == null) {
            return baseCast.take(15)
        }
        val remoteCast = (seerrRepository.getMediaCast(tmdbId, sourceItem.type) as? AppResult.Success)?.data.orEmpty()
        if (remoteCast.isEmpty()) return baseCast.take(15)
        if (baseCast.isEmpty()) return remoteCast.take(15)

        val remoteByName = remoteCast.associateBy { it.name.trim().lowercase() }
        val merged = baseCast.map { local ->
            val remote = remoteByName[local.name.trim().lowercase()]
            if (remote == null) {
                local
            } else {
                local.copy(
                    character = local.character ?: remote.character,
                    profileUrl = local.profileUrl ?: remote.profileUrl,
                    tmdbPersonId = local.tmdbPersonId ?: remote.tmdbPersonId
                )
            }
        }
        return merged.take(15)
    }

    fun peekLogoState(
        sourceItem: MediaItem,
        preferredLanguage: String = "de"
    ): TitleLogoState {
        sourceItem.logoUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return TitleLogoState.Available(it)
        }
        val ratingKey = extractPlexRatingKey(sourceItem) ?: return TitleLogoState.Unavailable
        return mediaRepository.getCachedClearLogoState(ratingKey, preferredLanguage)
            ?: TitleLogoState.Loading
    }

    suspend fun resolveLogoState(
        sourceItem: MediaItem,
        preferredLanguage: String = "de",
        timeoutMs: Long = DEFAULT_LOGO_TIMEOUT_MS
    ): TitleLogoState {
        val initial = peekLogoState(sourceItem, preferredLanguage)
        if (initial !is TitleLogoState.Loading) return initial
        val resolved = withTimeoutOrNull(timeoutMs) {
            loadLogo(sourceItem, preferredLanguage)
        }
        return if (!resolved.isNullOrBlank()) {
            TitleLogoState.Available(resolved)
        } else {
            TitleLogoState.Unavailable
        }
    }

    suspend fun loadLogo(
        sourceItem: MediaItem,
        preferredLanguage: String = "de"
    ): String? {
        sourceItem.logoUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val ratingKey = extractPlexRatingKey(sourceItem) ?: return null
        return (mediaRepository.resolveClearLogo(ratingKey, preferredLanguage) as? AppResult.Success)
            ?.data
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    internal fun plexRatingKeyOf(sourceItem: MediaItem): String? = extractPlexRatingKey(sourceItem)

    private fun extractPlexRatingKey(sourceItem: MediaItem): String? =
        sourceItem.plexRef?.ratingKey?.trim()?.takeIf { it.isNotEmpty() }
            ?: sourceItem.id.trim().takeIf { id ->
                id.isNotEmpty() &&
                    !id.startsWith("seerr:", ignoreCase = true) &&
                    !id.startsWith("plex-discover:", ignoreCase = true) &&
                    !id.startsWith("trakt:", ignoreCase = true)
            }

    companion object {
        internal const val DEFAULT_LOGO_TIMEOUT_MS = 3_500L
    }

    suspend fun loadTrailer(
        sourceItem: MediaItem,
        preferredLanguage: String = "de"
    ): com.plexcinema.domain.model.PlexTrailer? {
        val extras = (mediaRepository.getExtras(sourceItem.id) as? AppResult.Success)?.data.orEmpty()
        return PlexTrailerSelector.selectBest(extras, preferredLanguage)
    }
}
