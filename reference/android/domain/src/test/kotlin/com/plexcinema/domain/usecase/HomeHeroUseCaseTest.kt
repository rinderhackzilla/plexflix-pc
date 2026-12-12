package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.HeroTrendingSource
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.SeerrConnectionSnapshot
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.model.SeriesDetail
import com.plexcinema.domain.repository.ExternalTrendingRepository
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeHeroUseCaseTest {

    @Test
    fun `selects only plex-available trending titles and excludes external-only or pending titles`() = runBlocking {
        val plexDune = sampleMedia(id = "plex-1", title = "Dune", year = 2021, type = MediaType.MOVIE, tmdbId = 438631L)
        val plexSeverance = sampleMedia(id = "plex-2", title = "Severance", year = 2022, type = MediaType.SERIES, tmdbId = 95396L)

        val trendingDune = sampleMedia(id = "seerr:438631", title = "Dune", year = 2021, type = MediaType.MOVIE, tmdbId = 438631L)
        val trendingPending = sampleMedia(
            id = "seerr:999",
            title = "Unavailable Movie",
            year = 2026,
            type = MediaType.MOVIE,
            tmdbId = 999L,
            availability = AvailabilityStatus.PENDING
        )
        val trendingSeverance = sampleMedia(id = "seerr:95396", title = "Severance", year = 2022, type = MediaType.SERIES, tmdbId = 95396L)

        val useCase = HomeHeroUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexDune), series = listOf(plexSeverance)),
            seerrRepository = FakeSeerrRepo(trending = AppResult.Success(listOf(trendingDune, trendingPending, trendingSeverance)))
        )

        val state = useCase()

        assertEquals(HomeHeroStatus.READY, state.status)
        assertEquals(listOf("plex-1", "plex-2"), state.slides.map { it.id })
        assertTrue(state.slides.all { it.source == HomeHeroSource.TRENDING })
        assertTrue(state.slides.all { it.item.availability == AvailabilityStatus.AVAILABLE })
    }

    @Test
    fun `A7 T12 - incomplete Plex catalog, no remote titles, only recently added Plex items`() = runBlocking {
        val plexDune = sampleMedia(id = "plex-1", title = "Dune", year = 2021, type = MediaType.MOVIE, tmdbId = 438631L)
        val recent = sampleMedia(id = "plex-r1", title = "Neu", year = 2026, type = MediaType.MOVIE, tmdbId = 1L)
        val trendingDune = sampleMedia(id = "seerr:438631", title = "Dune", year = 2021, type = MediaType.MOVIE, tmdbId = 438631L)
        val useCase = HomeHeroUseCase(
            mediaRepository = FakeMediaRepo(
                movies = listOf(plexDune),
                recentlyAdded = listOf(recent),
                seriesError = AppError.Network("Mediathek nur teilweise geladen")
            ),
            seerrRepository = FakeSeerrRepo(trending = AppResult.Success(listOf(trendingDune)))
        )

        val state = useCase()

        // Even the TMDB match is not trusted without a complete catalog; the library fallback has no lists either.
        assertEquals(listOf("plex-r1"), state.slides.map { it.id })
        assertEquals(HomeHeroSource.RECENTLY_ADDED, state.slides.single().source)
    }

    @Test
    fun `A7 K2 - title and year never select a hero, only the exact TMDB id`() = runBlocking {
        val plexNoId = sampleMedia(id = "plex-1", title = "Solaris", year = 1972, type = MediaType.MOVIE, tmdbId = null)
        val plexOtherId = sampleMedia(id = "plex-2", title = "Heat", year = 1995, type = MediaType.MOVIE, tmdbId = 1L)
        val trending = listOf(
            sampleMedia(id = "seerr:593", title = "Solaris", year = 1972, type = MediaType.MOVIE, tmdbId = 593L),
            sampleMedia(id = "seerr:949", title = "Heat", year = 1995, type = MediaType.MOVIE, tmdbId = 949L)
        )
        val useCase = HomeHeroUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexNoId, plexOtherId)),
            seerrRepository = FakeSeerrRepo(trending = AppResult.Success(trending))
        )

        val state = useCase()

        assertTrue(state.slides.none { it.source == HomeHeroSource.TRENDING })
        assertTrue(state.slides.all { it.source == HomeHeroSource.LIBRARY_FALLBACK })
    }

    @Test
    fun `preserves movie vs series distinction when matching trending titles`() = runBlocking {
        val plexSeries = sampleMedia(id = "plex-series-1", title = "Fargo", year = 2014, type = MediaType.SERIES, tmdbId = 60622L)
        val trendingMovieSameId = sampleMedia(id = "seerr-movie-1", title = "Fargo", year = 2014, type = MediaType.MOVIE, tmdbId = 60622L)

        val useCase = HomeHeroUseCase(
            mediaRepository = FakeMediaRepo(series = listOf(plexSeries)),
            seerrRepository = FakeSeerrRepo(trending = AppResult.Success(listOf(trendingMovieSameId)))
        )

        val state = useCase()

        // Trending movie must NOT match Plex series; falls through to library fallback
        assertEquals(HomeHeroStatus.READY, state.status)
        assertEquals(listOf("plex-series-1"), state.slides.map { it.id })
        assertEquals(HomeHeroSource.LIBRARY_FALLBACK, state.slides.first().source)
    }

    @Test
    fun `deduplicates candidates across trending, popular, recently added, and library fallback`() = runBlocking {
        val plexMovie = sampleMedia(id = "plex-1", title = "Inception", year = 2010, type = MediaType.MOVIE, tmdbId = 27205L)
        val trending = sampleMedia(id = "seerr:27205", title = "Inception", year = 2010, type = MediaType.MOVIE, tmdbId = 27205L)
        val popular = sampleMedia(id = "seerr-pop:27205", title = "Inception", year = 2010, type = MediaType.MOVIE, tmdbId = 27205L)

        val useCase = HomeHeroUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexMovie), recentlyAdded = listOf(plexMovie)),
            seerrRepository = FakeSeerrRepo(
                trending = AppResult.Success(listOf(trending)),
                popularMovies = AppResult.Success(listOf(popular))
            )
        )

        val state = useCase()

        assertEquals(1, state.slides.size)
        assertEquals(HomeHeroSource.TRENDING, state.slides.first().source)
    }

    @Test
    fun `falls back through popular, recently added, and deterministic library fallback`() = runBlocking {
        val m1 = sampleMedia(id = "m1", title = "Trending Hit", year = 2024, type = MediaType.MOVIE, tmdbId = 1L)
        val m2 = sampleMedia(id = "m2", title = "Popular Hit", year = 2023, type = MediaType.MOVIE, tmdbId = 2L)
        val m3 = sampleMedia(id = "m3", title = "Recent Hit", year = 2022, type = MediaType.MOVIE, tmdbId = 3L)
        val m4 = sampleMedia(
            id = "m4",
            title = "Library With Backdrop",
            year = 2021,
            type = MediaType.MOVIE,
            tmdbId = 4L,
            backdropUrl = "https://plex.local/art/m4"
        )
        val m5 = sampleMedia(id = "m5", title = "Library No Backdrop", year = 2020, type = MediaType.MOVIE, tmdbId = 5L)

        val useCase = HomeHeroUseCase(
            mediaRepository = FakeMediaRepo(
                movies = listOf(m1, m2, m3, m5, m4),
                recentlyAdded = listOf(m3)
            ),
            seerrRepository = FakeSeerrRepo(
                trending = AppResult.Success(listOf(m1.copy(id = "seerr:1"))),
                popularMovies = AppResult.Success(listOf(m2.copy(id = "seerr:2")))
            )
        )

        val state = useCase(targetCount = 4)

        assertEquals(HomeHeroStatus.READY, state.status)
        assertEquals(listOf("m1", "m2", "m3", "m4"), state.slides.map { it.id })
        assertEquals(
            listOf(
                HomeHeroSource.TRENDING,
                HomeHeroSource.POPULAR,
                HomeHeroSource.RECENTLY_ADDED,
                HomeHeroSource.LIBRARY_FALLBACK
            ),
            state.slides.map { it.source }
        )
    }

    @Test
    fun `falls back cleanly when seerr fails and never uses continue watching as hero fallback`() = runBlocking {
        val cwOnly = sampleMedia(id = "cw-1", title = "Continue Watching Only", year = 2023, type = MediaType.MOVIE, tmdbId = 10L)

        val useCase = HomeHeroUseCase(
            mediaRepository = FakeMediaRepo(continueWatching = listOf(cwOnly)),
            seerrRepository = FakeSeerrRepo(
                trending = AppResult.Error(AppError.Network("Seerr offline")),
                popularMovies = AppResult.Error(AppError.Network("Seerr offline")),
                popularSeries = AppResult.Error(AppError.Network("Seerr offline"))
            )
        )

        val state = useCase()

        assertEquals(HomeHeroStatus.EMPTY, state.status)
        assertTrue(state.slides.isEmpty())
    }

    @Test
    fun `slider policy wraps left and right and preserves active slide on refresh`() {
        assertEquals(1, HomeHeroSliderPolicy.nextIndex(0, 4))
        assertEquals(0, HomeHeroSliderPolicy.nextIndex(3, 4))
        assertEquals(3, HomeHeroSliderPolicy.previousIndex(0, 4))
        assertEquals(2, HomeHeroSliderPolicy.previousIndex(3, 4))
        assertEquals(0, HomeHeroSliderPolicy.nextIndex(0, 0))
        assertEquals(0, HomeHeroSliderPolicy.previousIndex(0, 0))

        val slides = listOf(
            HomeHeroSlide("a", sampleMedia("a", "A", 2020, MediaType.MOVIE, 1L), HomeHeroSource.TRENDING),
            HomeHeroSlide("b", sampleMedia("b", "B", 2021, MediaType.MOVIE, 2L), HomeHeroSource.TRENDING),
            HomeHeroSlide("c", sampleMedia("c", "C", 2022, MediaType.MOVIE, 3L), HomeHeroSource.POPULAR)
        )
        assertEquals(2, HomeHeroSliderPolicy.resolveRestoredIndex("c", 1, slides))
        assertEquals(1, HomeHeroSliderPolicy.resolveRestoredIndex("missing", 1, slides))
        assertEquals(2, HomeHeroSliderPolicy.resolveRestoredIndex("missing", 5, slides))
    }

    @Test
    fun `auto mode falls back to plex discover and trakt when seerr fails`() = runBlocking {
        val plexMovie = sampleMedia(id = "plex-1", title = "Dune", year = 2021, type = MediaType.MOVIE, tmdbId = 438631L)
        val plexSeries = sampleMedia(id = "plex-2", title = "The Bear", year = 2022, type = MediaType.SERIES, tmdbId = 136315L)

        val discoverDune = sampleMedia(id = "pd:438631", title = "Dune", year = 2021, type = MediaType.MOVIE, tmdbId = 438631L)
        val traktBear = sampleMedia(id = "trakt:136315", title = "The Bear", year = 2022, type = MediaType.SERIES, tmdbId = 136315L)

        val useCase = HomeHeroUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexMovie), series = listOf(plexSeries)),
            seerrRepository = FakeSeerrRepo(trending = AppResult.Error(AppError.Network("Seerr offline"))),
            externalTrendingRepository = FakeExternalTrendingRepo(
                plexDiscover = AppResult.Success(listOf(discoverDune)),
                trakt = AppResult.Success(listOf(traktBear))
            )
        )

        val state = useCase(
            heroTrendingSource = HeroTrendingSource.AUTO,
            traktClientId = "my-trakt-client-id"
        )

        assertEquals(HomeHeroStatus.READY, state.status)
        assertEquals(listOf("plex-1", "plex-2"), state.slides.map { it.id })
        assertTrue(state.slides.all { it.source == HomeHeroSource.TRENDING })
    }

    @Test
    fun `explicit trakt source uses trakt trending when client id is configured`() = runBlocking {
        val plexMovie = sampleMedia(id = "plex-10", title = "Oppenheimer", year = 2023, type = MediaType.MOVIE, tmdbId = 872585L)
        val traktHit = sampleMedia(id = "trakt:872585", title = "Oppenheimer", year = 2023, type = MediaType.MOVIE, tmdbId = 872585L)

        val useCase = HomeHeroUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexMovie)),
            seerrRepository = FakeSeerrRepo(trending = AppResult.Error(AppError.Network("ignored"))),
            externalTrendingRepository = FakeExternalTrendingRepo(
                trakt = AppResult.Success(listOf(traktHit))
            )
        )

        val state = useCase(
            heroTrendingSource = HeroTrendingSource.TRAKT,
            traktClientId = "valid-client-id"
        )

        assertEquals(listOf("plex-10"), state.slides.map { it.id })
        assertEquals(HomeHeroSource.TRENDING, state.slides.first().source)
    }

    @Test
    fun `resolvePrimaryGenreLabel handles movie, series, multiple genres, missing metadata, and slide switching`() {
        val movieWithGenres = sampleMedia("m1", "Dune", 2021, MediaType.MOVIE, 1L)
            .copy(genre = "Abenteuer", genres = listOf("Science Fiction", "Action"))
        val seriesWithFallbackGenre = sampleMedia("s1", "Andor", 2022, MediaType.SERIES, 2L)
            .copy(genre = "Thriller", genres = emptyList())
        val itemWithoutGenre = sampleMedia("m2", "Untitled", 2024, MediaType.MOVIE, 3L)
            .copy(genre = null, genres = emptyList())

        val slides = listOf(movieWithGenres, seriesWithFallbackGenre, itemWithoutGenre)

        assertEquals("SCIENCE FICTION", HomeHeroSliderPolicy.resolvePrimaryGenreLabel(slides[0]))
        val nextIdx = HomeHeroSliderPolicy.nextIndex(0, slides.size)
        assertEquals("THRILLER", HomeHeroSliderPolicy.resolvePrimaryGenreLabel(slides[nextIdx]))
        val thirdIdx = HomeHeroSliderPolicy.nextIndex(nextIdx, slides.size)
        assertEquals(null, HomeHeroSliderPolicy.resolvePrimaryGenreLabel(slides[thirdIdx]))
    }

    private fun sampleMedia(
        id: String,
        title: String,
        year: Int?,
        type: MediaType,
        tmdbId: Long?,
        availability: AvailabilityStatus = AvailabilityStatus.AVAILABLE,
        backdropUrl: String? = null
    ) = MediaItem(
        id = id,
        title = title,
        year = year,
        type = type,
        overview = "",
        runtimeMinutes = null,
        externalIds = ExternalIds(tmdbId = tmdbId),
        availability = availability,
        backdropUrl = backdropUrl
    )

    private class FakeMediaRepo(
        private val movies: List<MediaItem> = emptyList(),
        private val series: List<MediaItem> = emptyList(),
        private val recentlyAdded: List<MediaItem> = emptyList(),
        private val continueWatching: List<MediaItem> = emptyList(),
        private val seriesError: AppError? = null
    ) : MediaRepository {
        override val progressVersion: StateFlow<Long> = MutableStateFlow(0L)
        override suspend fun getContinueWatching() = AppResult.Success(continueWatching)
        override suspend fun getRecentlyAdded() = AppResult.Success(recentlyAdded)
        override suspend fun getCuratedCollection() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getLibrarySectionItems(sectionId: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getMovies() = AppResult.Success(movies)
        override suspend fun getSeries(): AppResult<List<MediaItem>> = seriesError?.let { AppResult.Error(it) } ?: AppResult.Success(series)
        override suspend fun getMovieDetail(id: String) = AppResult.Error(AppError.NotFound("none"))
        override suspend fun getSeriesDetail(id: String): AppResult<SeriesDetail> = AppResult.Error(AppError.NotFound("none"))
        override suspend fun searchLocal(query: String) = AppResult.Success(emptyList<MediaItem>())
    }

    private class FakeSeerrRepo(
        private val trending: AppResult<List<MediaItem>> = AppResult.Success(emptyList()),
        private val popularMovies: AppResult<List<MediaItem>> = AppResult.Success(emptyList()),
        private val popularSeries: AppResult<List<MediaItem>> = AppResult.Success(emptyList())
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
        override suspend fun searchDiscovery(query: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun requestMedia(tmdbId: Long, mediaType: MediaType, is4k: Boolean) =
            AppResult.Success(AvailabilityStatus.PENDING)
    }

    private class FakeExternalTrendingRepo(
        private val plexDiscover: AppResult<List<MediaItem>> = AppResult.Success(emptyList()),
        private val trakt: AppResult<List<MediaItem>> = AppResult.Success(emptyList())
    ) : ExternalTrendingRepository {
        override suspend fun getPlexDiscoverTrending() = plexDiscover
        override suspend fun getTraktTrending(clientId: String) = trakt
    }
}
