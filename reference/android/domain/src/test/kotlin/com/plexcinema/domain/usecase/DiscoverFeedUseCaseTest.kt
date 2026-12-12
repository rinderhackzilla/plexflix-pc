package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SearchSourceStatus
import com.plexcinema.domain.model.SeerrConnectionSnapshot
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.model.SeriesDetail
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverFeedUseCaseTest {

    @Test
    fun `splits trending movies and series and matches plex titles by tmdb id`() = runBlocking {
        val plexMovie = sampleMedia(
            id = "plex-101",
            title = "Der Wüstenplanet",
            year = 1984,
            type = MediaType.MOVIE,
            tmdbId = 841L,
            availability = AvailabilityStatus.AVAILABLE
        )
        val seerrTrendingMovieMatched = sampleMedia(
            id = "seerr:841",
            title = "Dune",
            year = 1984,
            type = MediaType.MOVIE,
            tmdbId = 841L,
            availability = AvailabilityStatus.UNKNOWN
        )
        val seerrTrendingMoviePending = sampleMedia(
            id = "seerr:999",
            title = "Dune: Messiah",
            year = 2026,
            type = MediaType.MOVIE,
            tmdbId = 999L,
            availability = AvailabilityStatus.PENDING
        )
        val seerrTrendingSeries = sampleMedia(
            id = "seerr:555",
            title = "Severance",
            year = 2022,
            type = MediaType.SERIES,
            tmdbId = 555L,
            availability = AvailabilityStatus.PROCESSING
        )

        val useCase = DiscoverFeedUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexMovie)),
            seerrRepository = FakeSeerrRepo(
                trending = AppResult.Success(listOf(seerrTrendingMovieMatched, seerrTrendingMoviePending, seerrTrendingSeries)),
                popularMovies = AppResult.Success(listOf(seerrTrendingMoviePending)),
                requests = AppResult.Success(
                    listOf(
                        SeerrRequest(1L, "Dune: Messiah", MediaType.MOVIE, AvailabilityStatus.PENDING, false, "example-user")
                    )
                )
            )
        )

        val result = useCase()

        assertEquals(2, result.trendingMovies.size)
        assertTrue(result.trendingMovies[0].availableInPlex)
        assertEquals("plex-101", result.trendingMovies[0].item.id)
        assertEquals(null, result.trendingMovies[0].requestsStatus)

        assertFalse(result.trendingMovies[1].availableInPlex)
        assertEquals(RequestsStatusKind.REQUESTED, result.trendingMovies[1].requestsStatus)

        assertEquals(1, result.trendingSeries.size)
        assertEquals(RequestsStatusKind.PROCESSING, result.trendingSeries[0].requestsStatus)

        // Popular movies deduplicates items already in trending
        assertTrue(result.popularMovies.isEmpty())
        assertEquals(1, result.requests.size)
        assertNull(result.trendingError)
        assertNull(result.requestsError)
    }

    @Test
    fun `partial failure keeps working sections visible`() = runBlocking {
        val seerrMovie = sampleMedia(
            id = "seerr:777",
            title = "Nosferatu",
            year = 2024,
            type = MediaType.MOVIE,
            tmdbId = 777L,
            availability = AvailabilityStatus.UNKNOWN
        )
        val useCase = DiscoverFeedUseCase(
            mediaRepository = FakeMediaRepo(),
            seerrRepository = FakeSeerrRepo(
                trending = AppResult.Success(listOf(seerrMovie)),
                requests = AppResult.Error(AppError.Network("Requests timeout"))
            )
        )

        val result = useCase()

        assertEquals(1, result.trendingMovies.size)
        assertEquals(RequestsStatusKind.REQUESTABLE, result.trendingMovies[0].requestsStatus)
        assertNull(result.trendingError)
        assertNotNull(result.requestsError)
    }

    @Test
    fun `all seerr failures report trending error without throwing`() = runBlocking {
        val useCase = DiscoverFeedUseCase(
            mediaRepository = FakeMediaRepo(),
            seerrRepository = FakeSeerrRepo(
                trending = AppResult.Error(AppError.Network("Seerr offline")),
                popularMovies = AppResult.Error(AppError.Network("Seerr offline")),
                popularSeries = AppResult.Error(AppError.Network("Seerr offline")),
                requests = AppResult.Error(AppError.Network("Seerr offline"))
            )
        )

        val result = useCase()

        assertFalse(result.hasAnyContent)
        assertEquals("Seerr offline", result.trendingError)
        assertEquals("Seerr offline", result.requestsError)
    }

    @Test
    fun `card status comes from the central Requests status policy, Plex titles have none`() {
        AvailabilityStatus.entries.forEach { status ->
            val item = MediaItem(id = "x", title = "T", year = null, type = MediaType.MOVIE, overview = "", runtimeMinutes = null, availability = status)
            assertEquals("$status", RequestsStatusPolicy.kindOf(status), DiscoverItem(item, availableInPlex = false).requestsStatus)
            assertEquals("$status", null, DiscoverItem(item, availableInPlex = true).requestsStatus)
        }
    }

    @Test
    fun `A6 K2 feed cards - only an exact TMDB id is a Plex card, title year never matches`() = runBlocking {
        val plexTmdb = sampleMedia("plex-1", "Arrival", 2016, MediaType.MOVIE, 329865L, AvailabilityStatus.AVAILABLE)
        val plexTitleOnly = sampleMedia("plex-2", "The Gallerist", 2026, MediaType.MOVIE, null, AvailabilityStatus.AVAILABLE)
        val plexTwinA = sampleMedia("plex-3", "Heat", 1995, MediaType.MOVIE, null, AvailabilityStatus.AVAILABLE)
        val plexTwinB = sampleMedia("plex-4", "Heat", 1995, MediaType.MOVIE, null, AvailabilityStatus.AVAILABLE)
        val remoteTmdb = sampleMedia("seerr:329865", "Arrival", 2016, MediaType.MOVIE, 329865L, AvailabilityStatus.AVAILABLE)
        val remoteTitle = sampleMedia("seerr:77", "The Gallerist", 2026, MediaType.MOVIE, 77L, AvailabilityStatus.AVAILABLE)
        val remoteAmbiguous = sampleMedia("seerr:949", "Heat", 1995, MediaType.MOVIE, 949L, AvailabilityStatus.AVAILABLE)
        val remoteNone = sampleMedia("seerr:5", "Unknown", 2024, MediaType.MOVIE, 5L, AvailabilityStatus.UNKNOWN)
        val result = DiscoverFeedUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexTmdb, plexTitleOnly, plexTwinA, plexTwinB)),
            seerrRepository = FakeSeerrRepo(trending = AppResult.Success(listOf(remoteTmdb, remoteTitle, remoteAmbiguous, remoteNone)))
        )()
        val byRemote = result.trendingMovies
        assertEquals(PlexMatch.Confidence.TMDB_GUID, byRemote[0].plexMatch?.confidence)
        assertEquals("plex-1", byRemote[0].item.id)
        assertEquals(PlexAvailability.IN_PLEX, byRemote[0].item.plexAvailability ?: PlexAvailability.IN_PLEX)
        // Title/year hit on a Plex item without TMDB id: no match, a Requests card with unknown availability.
        assertFalse(byRemote[1].availableInPlex)
        assertNull(byRemote[1].plexMatch)
        assertEquals("seerr:77", byRemote[1].item.id)
        assertEquals(PlexAvailability.UNKNOWN, byRemote[1].item.plexAvailability)
        // Two namesakes: no Plex guess either.
        assertFalse(byRemote[2].availableInPlex)
        assertNull(byRemote[2].plexMatch)
        assertEquals("seerr:949", byRemote[2].item.id)
        assertEquals(PlexAvailability.UNKNOWN, byRemote[2].item.plexAvailability)
        // No candidate in a complete catalog: confirmed absent.
        assertFalse(byRemote[3].availableInPlex)
        assertNull(byRemote[3].plexMatch)
        assertEquals(PlexAvailability.NOT_IN_PLEX, byRemote[3].item.plexAvailability)
        assertEquals(SearchSourceStatus.OK, result.plexCatalogStatus)
    }

    @Test
    fun `A6 H4 incomplete Plex catalog - no card claims Plex or absence, requests too (T9)`() = runBlocking {
        val plexTmdb = sampleMedia("plex-1", "Arrival", 2016, MediaType.MOVIE, 329865L, AvailabilityStatus.AVAILABLE)
        val remoteTmdb = sampleMedia("seerr:329865", "Arrival", 2016, MediaType.MOVIE, 329865L, AvailabilityStatus.AVAILABLE)
        val remoteNone = sampleMedia("seerr:5", "Unknown", 2024, MediaType.MOVIE, 5L, AvailabilityStatus.UNKNOWN)
        val requests = listOf(SeerrRequest(1L, "Arrival", MediaType.MOVIE, AvailabilityStatus.AVAILABLE, false, "example-user", tmdbId = 329865L))
        val result = DiscoverFeedUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexTmdb), seriesError = AppError.Unknown("Mediathekenliste der Sitzung noch nicht geladen.")),
            seerrRepository = FakeSeerrRepo(trending = AppResult.Success(listOf(remoteTmdb, remoteNone)), requests = AppResult.Success(requests))
        )()
        assertEquals(SearchSourceStatus.UNAVAILABLE, result.plexCatalogStatus)
        result.trendingMovies.forEach {
            assertFalse(it.availableInPlex)
            assertNull(it.plexMatch)
            assertEquals(PlexAvailability.UNKNOWN, it.item.plexAvailability)
        }
        assertTrue(result.requestPlexMatches.isEmpty())
        assertEquals(PlexAvailability.UNKNOWN, result.requestPlexAvailability[1L])
    }

    @Test
    fun `index from Filme and Serien - Gallerist 2026 and Pride and Prejudice series match, 2021 film and 2005 film stay separate`() = runBlocking {
        // Sample TMDB ids. Plex lists as the repository merges them: movies from „Filme“, series from „Anime“ + „Serien“.
        val plexGallerist = sampleMedia("plex-g", "The Gallerist", 2026, MediaType.MOVIE, 1001L, AvailabilityStatus.AVAILABLE)
        val plexPride2005 = sampleMedia("plex-p05", "Stolz und Vorurteil", 2005, MediaType.MOVIE, 4348L, AvailabilityStatus.AVAILABLE)
        val plexPrideSeries = sampleMedia("plex-p26", "Stolz und Vorurteil", 2026, MediaType.SERIES, 2002L, AvailabilityStatus.AVAILABLE)
        val remoteGallerist = sampleMedia("seerr:1001", "The Gallerist", 2026, MediaType.MOVIE, 1001L, AvailabilityStatus.AVAILABLE)
        val remoteGallerist2021 = sampleMedia("seerr:3003", "The Gallerist", 2021, MediaType.MOVIE, 3003L, AvailabilityStatus.UNKNOWN)
        val remotePrideSeries = sampleMedia("seerr:2002", "Stolz und Vorurteil", 2026, MediaType.SERIES, 2002L, AvailabilityStatus.AVAILABLE)
        val result = DiscoverFeedUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexGallerist, plexPride2005), series = listOf(plexPrideSeries)),
            seerrRepository = FakeSeerrRepo(trending = AppResult.Success(listOf(remoteGallerist, remoteGallerist2021, remotePrideSeries)))
        )()
        val (gallerist, gallerist2021) = result.trendingMovies
        assertTrue(gallerist.availableInPlex)
        assertEquals("plex-g", gallerist.item.id)
        assertFalse(gallerist2021.availableInPlex)
        assertEquals("seerr:3003", gallerist2021.item.id)
        val prideSeries = result.trendingSeries.single()
        assertTrue(prideSeries.availableInPlex)
        assertEquals("plex-p26", prideSeries.item.id)
        assertEquals(MediaType.SERIES, prideSeries.item.type)
    }

    @Test
    fun `K2 my requests keep every request and carry a TMDB match for titles in Plex, movies and series apart`() = runBlocking {
        val plex2001 = sampleMedia("plex-2001", "2001: Odyssee im Weltraum", 1968, MediaType.MOVIE, 62L, AvailabilityStatus.AVAILABLE)
        val plexPrideSeries = sampleMedia("plex-p26", "Stolz und Vorurteil", 2026, MediaType.SERIES, 2002L, AvailabilityStatus.AVAILABLE)
        val requests = listOf(
            SeerrRequest(1L, "2001: Odyssee im Weltraum", MediaType.MOVIE, AvailabilityStatus.AVAILABLE, false, "example-user", tmdbId = 62L),
            SeerrRequest(2L, "Stolz und Vorurteil", MediaType.SERIES, AvailabilityStatus.AVAILABLE, false, "example-user", tmdbId = 2002L),
            SeerrRequest(3L, "The Choral", MediaType.MOVIE, AvailabilityStatus.PENDING, false, "example-user", tmdbId = 777L),
            // Same TMDB number as the Plex series, but a movie: TMDB ids are per type, so no match.
            SeerrRequest(4L, "Anderer Film", MediaType.MOVIE, AvailabilityStatus.PENDING, false, "example-user", tmdbId = 2002L),
            // No TMDB id and no year: nothing certain, no title guess.
            SeerrRequest(5L, "2001: Odyssee im Weltraum", MediaType.MOVIE, AvailabilityStatus.AVAILABLE, false, "example-user")
        )
        val result = DiscoverFeedUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plex2001), series = listOf(plexPrideSeries)),
            seerrRepository = FakeSeerrRepo(requests = AppResult.Success(requests))
        )()
        // Titles already in Plex stay in the history.
        assertEquals(requests, result.requests)
        assertEquals(setOf(1L, 2L), result.requestPlexMatches.keys)
        assertEquals("plex-2001", result.requestPlexMatches.getValue(1L).item.id)
        assertEquals(MediaType.MOVIE, result.requestPlexMatches.getValue(1L).item.type)
        assertEquals("plex-p26", result.requestPlexMatches.getValue(2L).item.id)
        assertEquals(MediaType.SERIES, result.requestPlexMatches.getValue(2L).item.type)
        assertTrue(result.requestPlexMatches.values.all { it.confidence == PlexMatch.Confidence.TMDB_GUID })
        // OK on a matched request routes (Plex via the SE2 router), also for the series; unmatched stays as before.
        val card = { id: Long -> RequestsCardNavigation.actionFor(sampleMedia("r$id", "x", null, requests[id.toInt() - 1].mediaType, requests[id.toInt() - 1].tmdbId, AvailabilityStatus.AVAILABLE), result.requestPlexMatches[id] != null, result.requestPlexMatches[id]) }
        assertEquals(RequestsCardAction.ROUTE, card(2L))
        assertEquals(RequestsCardAction.ROUTE, card(3L))
    }

    private fun sampleMedia(
        id: String,
        title: String,
        year: Int?,
        type: MediaType,
        tmdbId: Long?,
        availability: AvailabilityStatus
    ) = MediaItem(
        id = id,
        title = title,
        year = year,
        type = type,
        overview = "",
        runtimeMinutes = null,
        externalIds = ExternalIds(tmdbId = tmdbId),
        availability = availability
    )

    private class FakeMediaRepo(
        private val movies: List<MediaItem> = emptyList(),
        private val series: List<MediaItem> = emptyList(),
        private val seriesError: AppError? = null
    ) : MediaRepository {
        override val progressVersion: StateFlow<Long> = MutableStateFlow(0L)
        override suspend fun getContinueWatching() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getRecentlyAdded() = AppResult.Success(emptyList<MediaItem>())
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
        private val popularSeries: AppResult<List<MediaItem>> = AppResult.Success(emptyList()),
        private val requests: AppResult<List<SeerrRequest>> = AppResult.Success(emptyList())
    ) : SeerrRepository {
        override val connection: StateFlow<SeerrConnectionSnapshot> = MutableStateFlow(SeerrConnectionSnapshot())
        override suspend fun configureEndpoint(endpoint: String?) = AppResult.Success(connection.value)
        override suspend fun testConnection() = AppResult.Success(connection.value)
        override suspend fun connectWithPlex() = AppResult.Success(connection.value)
        override suspend fun disconnect() = AppResult.Success(Unit)
        override suspend fun getDiscoverTrending() = trending
        override suspend fun getDiscoverPopularMovies() = popularMovies
        override suspend fun getDiscoverPopularSeries() = popularSeries
        override suspend fun getRequests() = requests
        override suspend fun searchDiscovery(query: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun requestMedia(tmdbId: Long, mediaType: MediaType, is4k: Boolean) =
            AppResult.Success(AvailabilityStatus.PENDING)
    }
}
