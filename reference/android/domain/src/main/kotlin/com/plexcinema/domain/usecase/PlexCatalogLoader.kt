package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.SearchSourceStatus
import com.plexcinema.domain.repository.MediaRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * The Plex catalog of all pinned movie and series libraries (S3, Bericht 10 §3.3/§15.2).
 * [status] is [SearchSourceStatus.OK] only when both lists loaded completely (S1/S2); then an empty list is a real
 * empty library. Otherwise the lists are empty and every title gets [com.plexcinema.domain.model.PlexAvailability.UNKNOWN].
 */
data class PlexCatalog(
    val status: SearchSourceStatus,
    val movies: List<MediaItem> = emptyList(),
    val series: List<MediaItem> = emptyList(),
) {
    /** Null unless [status] is OK, so a failed catalog can never confirm „not in Plex“. */
    internal val index: MediaMatcher.PlexIndex? by lazy {
        if (status == SearchSourceStatus.OK) MediaMatcher.buildPlexIndex(movies + series) else null
    }

    fun availabilityOf(remote: MediaItem): PlexAvailabilityVerdict = PlexAvailabilityPolicy.of(remote, this)

    companion object {
        val Unavailable = PlexCatalog(SearchSourceStatus.UNAVAILABLE)

        /** OK only when both lists loaded completely; any error makes the whole catalog unavailable (S3/S4). */
        fun from(movies: AppResult<List<MediaItem>>, series: AppResult<List<MediaItem>>): PlexCatalog =
            if (movies is AppResult.Success && series is AppResult.Success) {
                PlexCatalog(SearchSourceStatus.OK, movies.data, series.data)
            } else {
                Unavailable
            }
    }
}

/**
 * The one loader of the Plex catalog for availability decisions (S3). No cache of its own: the repository keeps
 * complete library results for 90 s and never stores partial ones (S1), so a retry after an error loads again.
 */
class PlexCatalogLoader(private val mediaRepository: MediaRepository) {
    suspend fun load(): PlexCatalog = coroutineScope {
        val moviesDef = async { mediaRepository.getMovies() }
        val seriesDef = async { mediaRepository.getSeries() }
        PlexCatalog.from(moviesDef.await(), seriesDef.await())
    }
}
