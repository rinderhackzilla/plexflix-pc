package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.HeroTrendingSource
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.repository.ExternalTrendingRepository
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

enum class HomeHeroSource {
    TRENDING,
    POPULAR,
    RECENTLY_ADDED,
    LIBRARY_FALLBACK
}

data class HomeHeroSlide(
    val id: String,
    val item: MediaItem,
    val source: HomeHeroSource,
    val logoState: TitleLogoState = if (!item.logoUrl.isNullOrBlank()) {
        TitleLogoState.Available(item.logoUrl)
    } else {
        TitleLogoState.Unavailable
    }
)

enum class HomeHeroStatus {
    LOADING,
    READY,
    EMPTY
}

data class HomeHeroState(
    val status: HomeHeroStatus = HomeHeroStatus.LOADING,
    val slides: List<HomeHeroSlide> = emptyList(),
    val activeIndex: Int = 0
) {
    val activeSlide: HomeHeroSlide?
        get() = slides.getOrNull(activeIndex)
}

object HomeHeroSliderPolicy {
    const val DEFAULT_SLIDE_COUNT = 4
    const val MIN_SLIDE_COUNT = 3
    const val MAX_SLIDE_COUNT = 5
    const val AUTO_ROTATE_INTERVAL_MS = 7_000L

    fun nextIndex(currentIndex: Int, slideCount: Int): Int {
        if (slideCount <= 0) return 0
        return ((currentIndex % slideCount) + slideCount + 1) % slideCount
    }

    fun previousIndex(currentIndex: Int, slideCount: Int): Int {
        if (slideCount <= 0) return 0
        return ((currentIndex % slideCount) + slideCount - 1) % slideCount
    }

    fun resolveRestoredIndex(
        previousSlideId: String?,
        previousIndex: Int,
        newSlides: List<HomeHeroSlide>
    ): Int {
        if (newSlides.isEmpty()) return 0
        if (previousSlideId != null) {
            val matchedIndex = newSlides.indexOfFirst { it.id == previousSlideId }
            if (matchedIndex >= 0) return matchedIndex
        }
        return previousIndex.coerceIn(0, newSlides.lastIndex)
    }

    /**
     * Ermittelt das primäre Genre-Label (Großbuchstaben) ausschließlich aus realen Plex-Metadaten.
     * Gibt `null` zurück, wenn keine Genre-Daten vorhanden sind (niemals Schätzung oder Fallback-Text).
     */
    /** Joe 2026-12-07: genres of the hero meta line, at most two, without a pill. */
    fun metaGenres(item: MediaItem): List<String> =
        item.genres.ifEmpty { listOfNotNull(item.genre) }.map { it.trim() }.filter { it.isNotEmpty() }.take(2)

    fun resolvePrimaryGenreLabel(item: MediaItem): String? {
        val raw = item.genres.firstOrNull { it.isNotBlank() }
            ?: item.genre?.takeIf { it.isNotBlank() }
            ?: return null
        return raw.trim().uppercase()
    }
}

/**
 * Stellt den dynamischen Home-Hero-Slider zusammen (HOME-001).
 *
 * Priorität:
 * 1. Trending-Titel (Seerr/TMDB), die per MediaMatcher nachweislich in Plex verfügbar sind.
 * 2. Populäre Titel (Seerr/TMDB), die per MediaMatcher nachweislich in Plex verfügbar sind.
 * 3. Kürzlich hinzugefügte Plex-Filme/-Serien.
 * 4. Deterministischer Plex-Bibliotheks-Fallback (bevorzugt Titel mit Backdrop).
 *
 * Continue Watching wird niemals als Hero-Fallback verwendet.
 *
 * A7 (S4): Plex-Zuordnung über den gemeinsamen [PlexCatalog] und [PlexAvailabilityPolicy] (nur exakte TMDB-ID, K2).
 * Ohne vollständigen Katalog gibt es keine Remote-Titel; nur Kürzlich hinzugefügt greift (T12).
 */
class HomeHeroUseCase(
    private val mediaRepository: MediaRepository,
    private val seerrRepository: SeerrRepository,
    private val externalTrendingRepository: ExternalTrendingRepository? = null,
    private val catalogLoader: PlexCatalogLoader = PlexCatalogLoader(mediaRepository)
) {
    suspend operator fun invoke(
        preloadedCatalog: PlexCatalog? = null,
        preloadedRecentlyAdded: List<MediaItem>? = null,
        /** Joe 2026-12-07: catalog still loading elsewhere; the remote trending requests run meanwhile. */
        catalogProvider: (suspend () -> PlexCatalog)? = null,
        heroTrendingSource: HeroTrendingSource = HeroTrendingSource.AUTO,
        traktClientId: String = "",
        targetCount: Int = HomeHeroSliderPolicy.DEFAULT_SLIDE_COUNT
    ): HomeHeroState = coroutineScope {
        val clampedTarget = targetCount.coerceIn(1, HomeHeroSliderPolicy.MAX_SLIDE_COUNT)

        val catalogDef = when {
            preloadedCatalog != null -> null
            catalogProvider != null -> async { catalogProvider() }
            else -> async { catalogLoader.load() }
        }
        val recentDef = if (preloadedRecentlyAdded == null) async { mediaRepository.getRecentlyAdded() } else null

        val primaryTrendingDef = when (heroTrendingSource) {
            HeroTrendingSource.AUTO,
            HeroTrendingSource.SEERR -> async { seerrRepository.getDiscoverTrending() }
            HeroTrendingSource.PLEX_DISCOVER -> async {
                externalTrendingRepository?.getPlexDiscoverTrending() ?: AppResult.Success(emptyList())
            }
            HeroTrendingSource.TRAKT -> async {
                val trimmed = traktClientId.trim()
                if (trimmed.isNotEmpty()) {
                    externalTrendingRepository?.getTraktTrending(trimmed) ?: AppResult.Success(emptyList())
                } else {
                    AppResult.Success(emptyList())
                }
            }
        }
        val popMoviesDef = if (heroTrendingSource == HeroTrendingSource.AUTO || heroTrendingSource == HeroTrendingSource.SEERR) {
            async { seerrRepository.getDiscoverPopularMovies() }
        } else null
        val popSeriesDef = if (heroTrendingSource == HeroTrendingSource.AUTO || heroTrendingSource == HeroTrendingSource.SEERR) {
            async { seerrRepository.getDiscoverPopularSeries() }
        } else null

        val primaryTrendingRaw = (primaryTrendingDef.await() as? AppResult.Success)?.data.orEmpty()
        val popMoviesRaw = (popMoviesDef?.await() as? AppResult.Success)?.data.orEmpty()
        val popSeriesRaw = (popSeriesDef?.await() as? AppResult.Success)?.data.orEmpty()

        val catalog = preloadedCatalog ?: catalogDef!!.await()
        // Unavailable catalog: both lists are empty, so the library fallback is skipped as well.
        val plexMovies = catalog.movies.filter { it.type == MediaType.MOVIE }
        val plexSeries = catalog.series.filter { it.type == MediaType.SERIES }
        val recentlyAdded = (preloadedRecentlyAdded ?: (recentDef?.await() as? AppResult.Success)?.data.orEmpty())
            .filter { it.type == MediaType.MOVIE || it.type == MediaType.SERIES }


        val slides = mutableListOf<HomeHeroSlide>()
        val seenIds = mutableSetOf<String>()
        val seenCanonicalKeys = mutableSetOf<String>()

        fun addIfEligible(plexItem: MediaItem, source: HomeHeroSource): Boolean {
            if (slides.size >= clampedTarget) return false
            if (plexItem.type != MediaType.MOVIE && plexItem.type != MediaType.SERIES) return false
            if (!seenIds.add(plexItem.id)) return false
            val canonical = canonicalKey(plexItem)
            if (!seenCanonicalKeys.add(canonical)) return false
            slides += HomeHeroSlide(
                id = plexItem.id,
                item = plexItem.copy(availability = AvailabilityStatus.AVAILABLE),
                source = source
            )
            return true
        }

        fun tryAddMatched(remote: MediaItem, source: HomeHeroSource) {
            if (slides.size >= clampedTarget) return
            if (remote.type != MediaType.MOVIE && remote.type != MediaType.SERIES) return
            val verdict = catalog.availabilityOf(remote)
            if (verdict.availability != PlexAvailability.IN_PLEX) return
            addIfEligible(verdict.match?.item ?: return, source)
        }

        // Priority 1: Trending from selected source and available in Plex
        for (remote in primaryTrendingRaw) {
            if (slides.size >= clampedTarget) break
            tryAddMatched(remote, HomeHeroSource.TRENDING)
        }

        // Priority 1b (AUTO mode): Fallback to network trending sources (Plex Discover, then Trakt if configured)
        if (heroTrendingSource == HeroTrendingSource.AUTO && slides.size < clampedTarget && externalTrendingRepository != null) {
            val plexDiscoverRaw = (externalTrendingRepository.getPlexDiscoverTrending() as? AppResult.Success)?.data.orEmpty()
            for (remote in plexDiscoverRaw) {
                if (slides.size >= clampedTarget) break
                tryAddMatched(remote, HomeHeroSource.TRENDING)
            }
            val trimmedTrakt = traktClientId.trim()
            if (slides.size < clampedTarget && trimmedTrakt.isNotEmpty()) {
                val traktRaw = (externalTrendingRepository.getTraktTrending(trimmedTrakt) as? AppResult.Success)?.data.orEmpty()
                for (remote in traktRaw) {
                    if (slides.size >= clampedTarget) break
                    tryAddMatched(remote, HomeHeroSource.TRENDING)
                }
            }
        }

        // Priority 2: Popular (movies & series interleaved) and available in Plex
        if (slides.size < clampedTarget) {
            for (remote in interleave(popMoviesRaw, popSeriesRaw)) {
                if (slides.size >= clampedTarget) break
                tryAddMatched(remote, HomeHeroSource.POPULAR)
            }
        }

        // Priority 3: Recently added Plex items
        if (slides.size < clampedTarget) {
            for (item in recentlyAdded) {
                if (slides.size >= clampedTarget) break
                addIfEligible(item, HomeHeroSource.RECENTLY_ADDED)
            }
        }

        // Priority 4: Deterministic Plex library fallback (prefer items with backdrop)
        if (slides.size < clampedTarget) {
            val libraryPool = interleave(plexMovies, plexSeries)
                .sortedByDescending { !it.backdropUrl.isNullOrBlank() || !it.backdropKey.isNullOrBlank() }
            for (item in libraryPool) {
                if (slides.size >= clampedTarget) break
                addIfEligible(item, HomeHeroSource.LIBRARY_FALLBACK)
            }
        }

        if (slides.isEmpty()) {
            HomeHeroState(status = HomeHeroStatus.EMPTY, slides = emptyList(), activeIndex = 0)
        } else {
            HomeHeroState(status = HomeHeroStatus.READY, slides = slides, activeIndex = 0)
        }
    }

    private fun canonicalKey(item: MediaItem): String =
        item.externalIds.tmdbId?.let { "${item.type}:tmdb:$it" } ?: MediaMatcher.titleYearKey(item)

    private fun interleave(first: List<MediaItem>, second: List<MediaItem>): List<MediaItem> {
        val maxLen = maxOf(first.size, second.size)
        val result = ArrayList<MediaItem>(first.size + second.size)
        for (i in 0 until maxLen) {
            if (i < first.size) result += first[i]
            if (i < second.size) result += second[i]
        }
        return result
    }
}
