package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SeerrConnectionSnapshot
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.model.SeriesDetail
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalRecommendationsUseCaseTest {

    @Test
    fun `preference profile treats only viewCount gt 0 non-cw items as watched and requires ge 2 for reliable history`() {
        val watched1 = sampleMedia("w1", "Dune", 2021, MediaType.MOVIE, 1L, genres = listOf("Sci-Fi"), cast = listOf("Timothée Chalamet"), viewCount = 1, lastViewedAt = 200L)
        val watched2 = sampleMedia("w2", "Arrival", 2016, MediaType.MOVIE, 2L, genres = listOf("Sci-Fi"), directors = listOf("Denis Villeneuve"), viewCount = 2, lastViewedAt = 300L)
        val unwatched = sampleMedia("u1", "Barbie", 2023, MediaType.MOVIE, 3L, genres = listOf("Comedy"), viewCount = 0)
        val cwItem = sampleMedia("cw1", "Breaking Bad", 2008, MediaType.SERIES, 4L, genres = listOf("Drama"), viewCount = 1)

        val reliable = PreferenceProfileBuilder.build(
            libraryItems = listOf(watched1, watched2, unwatched, cwItem),
            continueWatching = listOf(cwItem)
        )
        assertTrue(reliable.hasReliableViewingHistory)
        assertEquals(SignalBasis.VIEWING_HISTORY, reliable.signalBasis)
        assertEquals(setOf("w1", "w2"), reliable.watchedIds)
        assertFalse("cw1" in reliable.watchedIds)
        assertFalse("u1" in reliable.watchedIds)
        assertTrue(reliable.genreWeights.containsKey("sci-fi"))
        assertFalse(reliable.genreWeights.containsKey("comedy"))
        assertFalse(reliable.genreWeights.containsKey("drama"))

        // Sparse (only 1 watched item) -> LIBRARY_FALLBACK, not strong viewing preference
        val sparse = PreferenceProfileBuilder.build(
            libraryItems = listOf(watched1, unwatched),
            continueWatching = emptyList()
        )
        assertFalse(sparse.hasReliableViewingHistory)
        assertEquals(SignalBasis.LIBRARY_FALLBACK, sparse.signalBasis)
    }

    @Test
    fun `scorer ranks plex-available similar and genre-matched candidates deterministically above external`() {
        val watched1 = sampleMedia("w1", "Dune", 2021, MediaType.MOVIE, 1L, genres = listOf("Sci-Fi"), viewCount = 1, lastViewedAt = 200L)
        val watched2 = sampleMedia("w2", "Arrival", 2016, MediaType.MOVIE, 2L, genres = listOf("Sci-Fi"), cast = listOf("Amy Adams"), viewCount = 1, lastViewedAt = 300L)
        val profile = PreferenceProfileBuilder.build(listOf(watched1, watched2), emptyList())

        val plexSimilarSciFi = RecommendationCandidate(
            item = sampleMedia("p1", "Blade Runner 2049", 2017, MediaType.MOVIE, 10L, genres = listOf("Sci-Fi")),
            availableInPlex = true,
            availabilityStatus = AvailabilityStatus.AVAILABLE,
            isSimilarToSeed = true,
            seedTitle = "Dune"
        )
        val externalOnly = RecommendationCandidate(
            item = sampleMedia("e1", "Random Romance", 2020, MediaType.SERIES, 11L, genres = listOf("Romance")),
            availableInPlex = false,
            availabilityStatus = AvailabilityStatus.UNKNOWN
        )

        val scoredPlex = RecommendationScorer.score(plexSimilarSciFi, profile)
        val scoredExternal = RecommendationScorer.score(externalOnly, profile)

        assertTrue(scoredPlex.score > scoredExternal.score)
        assertEquals("Ähnlich wie „Dune“", scoredPlex.reason)
        assertEquals("Beliebt auf Requests", scoredExternal.reason)
    }

    @Test
    fun `excludes watched, continue watching, and hero items and separates external-only items`() = runBlocking {
        val watched1 = sampleMedia("w1", "Dune", 2021, MediaType.MOVIE, 101L, genres = listOf("Sci-Fi"), viewCount = 1, lastViewedAt = 200L)
        val watched2 = sampleMedia("w2", "Arrival", 2016, MediaType.MOVIE, 102L, genres = listOf("Sci-Fi"), viewCount = 1, lastViewedAt = 300L)
        val cwMovie = sampleMedia("cw1", "Interstellar", 2014, MediaType.MOVIE, 103L, genres = listOf("Sci-Fi"), viewCount = 0)
        val heroMovie = sampleMedia("h1", "Tenet", 2020, MediaType.MOVIE, 104L, genres = listOf("Sci-Fi"), viewCount = 0)
        val plexRec = sampleMedia("p1", "Blade Runner 2049", 2017, MediaType.MOVIE, 105L, genres = listOf("Sci-Fi"), viewCount = 0)

        val seerrPending = sampleMedia("seerr:200", "Dune: Messiah", 2026, MediaType.MOVIE, 200L, availability = AvailabilityStatus.PENDING)
        val seerrTypeMismatch = sampleMedia("seerr:105", "Blade Runner 2049", 2017, MediaType.SERIES, 105L, availability = AvailabilityStatus.UNKNOWN)

        val useCase = PersonalRecommendationsUseCase(
            mediaRepository = FakeMediaRepo(
                movies = listOf(watched1, watched2, cwMovie, heroMovie, plexRec),
                continueWatching = listOf(cwMovie)
            ),
            seerrRepository = FakeSeerrRepo(
                similar = mapOf(
                    (102L to MediaType.MOVIE) to AppResult.Success(listOf(plexRec.copy(id = "seerr:105"))),
                    (101L to MediaType.MOVIE) to AppResult.Success(listOf(seerrPending, seerrTypeMismatch))
                ),
                trending = AppResult.Success(listOf(watched1.copy(id = "seerr:101"), cwMovie.copy(id = "seerr:103")))
            )
        )

        val result = useCase(excludeHeroIds = setOf("h1"))

        assertEquals(SignalBasis.VIEWING_HISTORY, result.signalBasis)
        assertFalse(result.isEmpty)
        val allIds = result.groups.flatMap { g -> g.items.map { it.item.id } }
        assertFalse("w1" in allIds)
        assertFalse("w2" in allIds)
        assertFalse("cw1" in allIds)
        assertFalse("h1" in allIds)
        assertTrue("p1" in allIds)

        val externalGroup = result.groups.firstOrNull { it.kind == RecommendationGroupKind.EXTERNAL_DISCOVERY }
        assertTrue(externalGroup != null)
        assertTrue(externalGroup!!.items.none { it.availableInPlex })
        assertEquals(AvailabilityStatus.PENDING, externalGroup.items.first { it.item.id == "seerr:200" }.availabilityStatus)
        // Series with same tmdbId as Plex movie must NOT be marked availableInPlex
        assertFalse(externalGroup.items.first { it.item.id == "seerr:105" }.availableInPlex)
    }

    @Test
    fun `A7 K2 remote candidates - title year never matches, the namesake stays external with unknown availability`() = runBlocking {
        val watched = sampleMedia("w1", "Dune", 2021, MediaType.MOVIE, 101L, genres = listOf("Sci-Fi"), viewCount = 1, lastViewedAt = 200L)
        val plexByTitle = sampleMedia("p7", "Solaris", 1972, MediaType.MOVIE, null, genres = listOf("Sci-Fi"), viewCount = 0)
        val twinA = sampleMedia("p8", "Heat", 1995, MediaType.MOVIE, null, viewCount = 0)
        val twinB = sampleMedia("p9", "Heat", 1995, MediaType.MOVIE, null, viewCount = 0)
        val useCase = PersonalRecommendationsUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(watched, plexByTitle, twinA, twinB)),
            seerrRepository = FakeSeerrRepo(
                trending = AppResult.Success(
                    listOf(
                        sampleMedia("seerr:593", "Solaris", 1972, MediaType.MOVIE, 593L, availability = AvailabilityStatus.AVAILABLE),
                        sampleMedia("seerr:949", "Heat", 1995, MediaType.MOVIE, 949L, availability = AvailabilityStatus.AVAILABLE)
                    )
                )
            )
        )
        val items = useCase().groups.flatMap { it.items }
        // No title/year match at all: the Plex Solaris only appears as a direct library candidate.
        assertTrue(items.none { it.plexMatch != null && it.plexMatch?.item?.externalIds?.tmdbId != it.plexMatch?.remote?.externalIds?.tmdbId })
        assertTrue(items.filter { it.item.id == "p7" }.all { it.availableInPlex && it.plexMatch == null })
        val remoteSolaris = items.first { it.item.id == "seerr:593" }
        assertFalse(remoteSolaris.availableInPlex)
        assertEquals(null, remoteSolaris.plexMatch)
        assertEquals(PlexAvailability.UNKNOWN, remoteSolaris.item.plexAvailability)
        val heat = items.first { it.item.id == "seerr:949" }
        assertFalse(heat.availableInPlex)
        assertEquals(null, heat.plexMatch)
        assertEquals(PlexAvailability.UNKNOWN, heat.item.plexAvailability)
    }

    @Test
    fun `A8 H5 - Plex similar items count only from pinned libraries`() = runBlocking {
        val watchedA = sampleMedia("w1", "Dune", 2021, MediaType.MOVIE, 101L, genres = listOf("Sci-Fi"), viewCount = 1, lastViewedAt = 200L)
        val watchedB = sampleMedia("w2", "Arrival", 2016, MediaType.MOVIE, 102L, genres = listOf("Sci-Fi"), viewCount = 1, lastViewedAt = 100L)
        val pinned = sampleMedia("sim-1", "Solaris", 1972, MediaType.MOVIE, 593L, genres = listOf("Sci-Fi")).copy(librarySectionId = "1")
        val k4 = sampleMedia("sim-2", "Contact", 1997, MediaType.MOVIE, 686L, genres = listOf("Sci-Fi")).copy(librarySectionId = "9")
        val noSection = sampleMedia("sim-3", "Moon", 2009, MediaType.MOVIE, 17431L, genres = listOf("Sci-Fi"))
        val useCase = PersonalRecommendationsUseCase(
            mediaRepository = FakeMediaRepo(
                movies = listOf(watchedA, watchedB),
                plexSimilar = mapOf("w1" to AppResult.Success(listOf(pinned, k4, noSection)))
            ),
            seerrRepository = FakeSeerrRepo()
        )
        val ids = useCase().groups.flatMap { it.items }.map { it.item.id }
        assertTrue("sim-1" in ids)
        assertFalse("sim-2" in ids)
        assertFalse("sim-3" in ids)
    }

    @Test
    fun `A7 exact TMDB id is a Plex match, a confirmed absent remote title is NOT_IN_PLEX`() = runBlocking {
        val plexArrival = sampleMedia("p1", "Arrival", 2016, MediaType.MOVIE, 329865L, viewCount = 0)
        val useCase = PersonalRecommendationsUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexArrival)),
            seerrRepository = FakeSeerrRepo(
                trending = AppResult.Success(
                    listOf(
                        sampleMedia("seerr:329865", "Arrival", 2016, MediaType.MOVIE, 329865L),
                        sampleMedia("seerr:5", "Neu", 2025, MediaType.MOVIE, 5L, availability = AvailabilityStatus.UNKNOWN)
                    )
                )
            )
        )
        val items = useCase().groups.flatMap { it.items }
        assertTrue(items.filter { it.item.id == "p1" }.all { it.availableInPlex })
        assertTrue(items.none { it.item.id == "seerr:329865" })
        assertEquals(PlexAvailability.NOT_IN_PLEX, items.first { it.item.id == "seerr:5" }.item.plexAvailability)
    }

    @Test
    fun `A7 T11 - incomplete Plex catalog gives no rows and no cache entry, the next call after recovery recommends`() = runBlocking {
        val movie = sampleMedia("m1", "Matrix", 1999, MediaType.MOVIE, 603L, genres = listOf("Sci-Fi"))
        var trendingCalls = 0
        val seerr = object : FakeSeerrRepo() {
            override suspend fun getDiscoverTrending(): AppResult<List<MediaItem>> {
                trendingCalls++
                return AppResult.Success(listOf(sampleMedia("seerr:5", "Neu", 2025, MediaType.MOVIE, 5L)))
            }
        }
        val media = FakeMediaRepo(movies = listOf(movie)).apply { seriesError = AppError.Network("PMS") }
        val useCase = PersonalRecommendationsUseCase(mediaRepository = media, seerrRepository = seerr, nowMs = { 1_000L }, cacheTtlMs = 60_000L)

        val failed = useCase()
        assertTrue(failed.groups.isEmpty())
        assertFalse(failed.hasAnyItems)
        assertEquals("no Requests card is classified without a catalog", 0, trendingCalls)

        media.seriesError = null
        val recovered = useCase()
        assertTrue(recovered.hasAnyItems)
        assertEquals(1, trendingCalls)
        // Within TTL the successful result is cached (the failure never was).
        useCase()
        assertEquals(1, trendingCalls)
    }

    @Test
    fun `works when seerr is offline using local plex similar and library fallback`() = runBlocking {
        val m1 = sampleMedia("m1", "Inception", 2010, MediaType.MOVIE, 1L, genres = listOf("Thriller"), viewCount = 0)
        val m2 = sampleMedia("m2", "Shutter Island", 2010, MediaType.MOVIE, 2L, genres = listOf("Thriller"), viewCount = 0)

        val useCase = PersonalRecommendationsUseCase(
            mediaRepository = FakeMediaRepo(
                movies = listOf(m1, m2),
                plexSimilar = mapOf("m1" to AppResult.Success(listOf(m2)))
            ),
            seerrRepository = FakeSeerrRepo(
                trending = AppResult.Error(AppError.Network("Seerr offline")),
                popularMovies = AppResult.Error(AppError.Network("Seerr offline")),
                popularSeries = AppResult.Error(AppError.Network("Seerr offline")),
                similarDefault = AppResult.Error(AppError.Network("Seerr offline"))
            )
        )

        val result = useCase()

        assertFalse(result.seerrAvailable)
        assertEquals(SignalBasis.LIBRARY_FALLBACK, result.signalBasis)
        assertTrue(result.hasAnyItems)
        assertTrue(result.groups.flatMap { it.items }.all { it.availableInPlex })
    }

    @Test
    fun `returns empty state when library and seerr have no candidates`() = runBlocking {
        val useCase = PersonalRecommendationsUseCase(
            mediaRepository = FakeMediaRepo(),
            seerrRepository = FakeSeerrRepo()
        )
        val result = useCase()
        assertTrue(result.isEmpty)
        assertTrue(result.groups.isEmpty())
    }

    @Test
    fun `respects TTL cache and invalidates cleanly`() = runBlocking {
        var now = 1_000L
        var trendingCalls = 0
        val movie = sampleMedia("m1", "Matrix", 1999, MediaType.MOVIE, 603L, genres = listOf("Sci-Fi"))

        val seerr = object : FakeSeerrRepo() {
            override suspend fun getDiscoverTrending(): AppResult<List<MediaItem>> {
                trendingCalls++
                return AppResult.Success(listOf(movie.copy(id = "seerr:603")))
            }
        }
        val useCase = PersonalRecommendationsUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(movie)),
            seerrRepository = seerr,
            nowMs = { now },
            cacheTtlMs = 60_000L
        )

        useCase()
        assertEquals(1, trendingCalls)

        // Within TTL -> cached
        now = 30_000L
        useCase()
        assertEquals(1, trendingCalls)

        // Expired -> refreshes
        now = 70_000L
        useCase()
        assertEquals(2, trendingCalls)

        // Manual invalidation -> refreshes immediately
        useCase.invalidateCache()
        useCase()
        assertEquals(3, trendingCalls)
    }

    private fun sampleMedia(
        id: String,
        title: String,
        year: Int?,
        type: MediaType,
        tmdbId: Long?,
        genres: List<String> = emptyList(),
        cast: List<String> = emptyList(),
        directors: List<String> = emptyList(),
        viewCount: Int = 0,
        lastViewedAt: Long? = null,
        availability: AvailabilityStatus = AvailabilityStatus.AVAILABLE
    ) = MediaItem(
        id = id,
        title = title,
        year = year,
        type = type,
        overview = "",
        runtimeMinutes = null,
        cast = cast,
        externalIds = ExternalIds(tmdbId = tmdbId),
        availability = availability,
        genre = genres.firstOrNull(),
        genres = genres,
        directors = directors,
        viewCount = viewCount,
        lastViewedAtEpochSec = lastViewedAt
    )

    private class FakeMediaRepo(
        private val movies: List<MediaItem> = emptyList(),
        private val series: List<MediaItem> = emptyList(),
        private val continueWatching: List<MediaItem> = emptyList(),
        private val plexSimilar: Map<String, AppResult<List<MediaItem>>> = emptyMap()
    ) : MediaRepository {
        var seriesError: AppError? = null
        override suspend fun getPinnedVideoSectionIds(): AppResult<Set<String>> = AppResult.Success(setOf("1"))
        override val progressVersion: StateFlow<Long> = MutableStateFlow(0L)
        override suspend fun getContinueWatching() = AppResult.Success(continueWatching)
        override suspend fun getRecentlyAdded() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getCuratedCollection() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getLibrarySectionItems(sectionId: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getMovies() = AppResult.Success(movies)
        override suspend fun getSeries(): AppResult<List<MediaItem>> = seriesError?.let { AppResult.Error(it) } ?: AppResult.Success(series)
        override suspend fun getMovieDetail(id: String) = AppResult.Error(AppError.NotFound("none"))
        override suspend fun getSeriesDetail(id: String): AppResult<SeriesDetail> = AppResult.Error(AppError.NotFound("none"))
        override suspend fun searchLocal(query: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getSimilarPlexMedia(ratingKey: String, mediaType: MediaType) =
            plexSimilar[ratingKey] ?: AppResult.Success(emptyList())
    }

    private open class FakeSeerrRepo(
        private val trending: AppResult<List<MediaItem>> = AppResult.Success(emptyList()),
        private val popularMovies: AppResult<List<MediaItem>> = AppResult.Success(emptyList()),
        private val popularSeries: AppResult<List<MediaItem>> = AppResult.Success(emptyList()),
        private val similar: Map<Pair<Long, MediaType>, AppResult<List<MediaItem>>> = emptyMap(),
        private val similarDefault: AppResult<List<MediaItem>> = AppResult.Success(emptyList())
    ) : SeerrRepository {
        override val connection: StateFlow<SeerrConnectionSnapshot> = MutableStateFlow(SeerrConnectionSnapshot())
        override suspend fun configureEndpoint(endpoint: String?) = AppResult.Success(connection.value)
        override suspend fun testConnection() = AppResult.Success(connection.value)
        override suspend fun connectWithPlex() = AppResult.Success(connection.value)
        override suspend fun disconnect() = AppResult.Success(Unit)
        override suspend fun getDiscoverTrending() = trending
        override suspend fun getDiscoverPopularMovies() = popularMovies
        override suspend fun getDiscoverPopularSeries() = popularSeries
        override suspend fun getRequests() = AppResult.Success(emptyList<SeerrRequest>())
        override suspend fun getSimilarMedia(tmdbId: Long, mediaType: MediaType) =
            similar[tmdbId to mediaType] ?: similarDefault
        override suspend fun searchDiscovery(query: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun requestMedia(tmdbId: Long, mediaType: MediaType, is4k: Boolean) =
            AppResult.Success(AvailabilityStatus.PENDING)
    }
}
