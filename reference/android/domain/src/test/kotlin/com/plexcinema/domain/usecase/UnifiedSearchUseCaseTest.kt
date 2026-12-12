package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.AppError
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedSearchUseCaseTest {
    @Test fun `deduplicates matching Plex and Seerr titles preferring local Plex`() = runBlocking {
        val plex = media("plex-dune", "Dune", 2021, 438631)
        val remoteDuplicate = media("seerr-dune", "Dune", 2021, 438631)
        val remoteOnly = media("seerr-sinners", "Sinners", 2025, 123)
        val result = UnifiedSearchUseCase(FakeMediaRepository(listOf(plex)), FakeSeerrRepository(listOf(remoteDuplicate, remoteOnly)))("dune")

        val items = (result as AppResult.Success).data.combinedMatches
        assertEquals(listOf("plex-dune", "seerr-sinners"), items.map { it.item.id })
        assertTrue(items.first().availableInPlex)
        assertFalse(items.first().canRequest)
        assertTrue(items.last().canRequest)
    }

    @Test fun `keeps Plex search usable when Seerr is unavailable`() = runBlocking {
        val plex = media("plex-dune", "Dune", 2021, 438631)
        val result = UnifiedSearchUseCase(FakeMediaRepository(listOf(plex)), FakeSeerrRepository(error = true))("dune")

        val items = (result as AppResult.Success).data.combinedMatches
        assertEquals(1, items.size)
        assertTrue(items.single().availableInPlex)
    }

    @Test fun `ADR-009b keeps duplicate movie titles with different release years separate`() = runBlocking {
        val plex1984 = media("plex-dune-84", "Dune", 1984, tmdb = null)
        val seerr2021 = media("seerr-dune-21", "Dune", 2021, tmdb = 438631)
        val result = UnifiedSearchUseCase(FakeMediaRepository(listOf(plex1984)), FakeSeerrRepository(listOf(seerr2021)))("dune")

        val items = (result as AppResult.Success).data.combinedMatches
        assertEquals(listOf("plex-dune-84", "seerr-dune-21"), items.map { it.item.id })
        assertTrue(items[0].availableInPlex)
        assertTrue(items[1].canRequest)
    }

    @Test fun `ADR-009b keeps different titles from the same release year separate`() = runBlocking {
        val plex = media("plex-dune", "Dune", 2021, tmdb = null)
        val seerr = media("seerr-bond", "No Time to Die", 2021, tmdb = 370172)
        val result = UnifiedSearchUseCase(FakeMediaRepository(listOf(plex)), FakeSeerrRepository(listOf(seerr)))("2021")

        val items = (result as AppResult.Success).data.combinedMatches
        assertEquals(listOf("plex-dune", "seerr-bond"), items.map { it.item.id })
    }

    @Test fun `ADR-009b keeps movie and series with identical title and year separate even with same numeric tmdbId`() = runBlocking {
        val plexMovie = media("plex-fargo-movie", "Fargo", 1996, tmdb = 275, type = MediaType.MOVIE)
        val seerrSeries = media("seerr-fargo-tv", "Fargo", 1996, tmdb = 275, type = MediaType.SERIES)
        val result = UnifiedSearchUseCase(FakeMediaRepository(listOf(plexMovie)), FakeSeerrRepository(listOf(seerrSeries)))("fargo")

        val items = (result as AppResult.Success).data.combinedMatches
        assertEquals(listOf("plex-fargo-movie", "seerr-fargo-tv"), items.map { it.item.id })
        assertTrue(items[0].availableInPlex)
        assertTrue(items[1].canRequest)
    }

    @Test fun `A9 K2 - a Plex namesake without TMDB id is no match, the Requests hit stays visible with unknown availability`() = runBlocking {
        val plexNoTmdb = media("plex-dune", "  Dune  ", 2021, tmdb = null)
        val seerrWithTmdb = media("seerr-dune", "dune", 2021, tmdb = 438631)
        val result = UnifiedSearchUseCase(FakeMediaRepository(listOf(plexNoTmdb)), FakeSeerrRepository(listOf(seerrWithTmdb)))("dune")

        val items = (result as AppResult.Success).data.combinedMatches
        assertEquals(listOf("plex-dune", "seerr-dune"), items.map { it.item.id })
        val remote = items.last()
        assertFalse(remote.availableInPlex)
        assertFalse("identity open, never requestable", remote.canRequest)
        assertEquals(PlexAvailability.UNKNOWN, remote.item.plexAvailability)
    }

    @Test fun `A9 AK12 - a Requests hit in the catalog but outside the 12 hub hits is the Plex title, not requestable`() = runBlocking {
        val plexArrival = media("plex-arrival", "Arrival", 2016, tmdb = 329865)
        val seerrArrival = media("seerr-arrival", "Arrival", 2016, tmdb = 329865)
        val seerrNew = media("seerr-new", "Neu", 2025, tmdb = 5)
        val result = UnifiedSearchUseCase(
            FakeMediaRepository(results = emptyList(), catalog = listOf(plexArrival)),
            FakeSeerrRepository(listOf(seerrArrival, seerrNew))
        )("arrival") as AppResult.Success

        val items = result.data.combinedMatches
        assertEquals(listOf("plex-arrival", "seerr-new"), items.map { it.item.id })
        assertTrue(items[0].availableInPlex)
        assertFalse(items[0].canRequest)
        assertTrue(items[1].canRequest)
        assertEquals(PlexAvailability.NOT_IN_PLEX, items[1].item.plexAvailability)
        assertEquals(SearchSourceStatus.OK, result.data.plexCatalogStatus)
    }

    @Test fun `A9 H4 - incomplete Plex catalog, Requests hits visible, none requestable, status reported`() = runBlocking {
        val plexHit = media("plex-1", "Matrix", 1999, tmdb = 603)
        val seerrNew = media("seerr-new", "Matrix Resurrections", 2021, tmdb = 624860)
        val result = UnifiedSearchUseCase(
            FakeMediaRepository(results = listOf(plexHit), catalogFails = true),
            FakeSeerrRepository(listOf(seerrNew))
        )("matrix") as AppResult.Success

        assertEquals(SearchSourceStatus.UNAVAILABLE, result.data.plexCatalogStatus)
        val remote = result.data.combinedMatches.single { it.item.id == "seerr-new" }
        assertFalse(remote.canRequest)
        assertEquals(PlexAvailability.UNKNOWN, remote.item.plexAvailability)
        assertTrue(result.data.combinedMatches.single { it.item.id == "plex-1" }.availableInPlex)
    }

    @Test fun `ADR-009b marks Seerr item without tmdbId as non-requestable`() = runBlocking {
        val seerrNoTmdb = media("seerr-no-id", "Unmatched Title", 2024, tmdb = null)
        val result = UnifiedSearchUseCase(FakeMediaRepository(emptyList()), FakeSeerrRepository(listOf(seerrNoTmdb)))("unmatched")

        val items = (result as AppResult.Success).data.combinedMatches
        assertEquals(1, items.size)
        assertFalse(items.single().canRequest)
        assertFalse(items.single().availableInPlex)
    }

    @Test fun `ADR-009b marks already requested or processing Seerr titles as non-requestable`() = runBlocking {
        val pending = media("seerr-pending", "Pending Film", 2025, tmdb = 101, availability = AvailabilityStatus.PENDING)
        val processing = media("seerr-proc", "Processing Film", 2025, tmdb = 102, availability = AvailabilityStatus.PROCESSING)
        val partial = media("seerr-part", "Partial Series", 2025, tmdb = 103, type = MediaType.SERIES, availability = AvailabilityStatus.PARTIALLY_AVAILABLE)
        val requestable = media("seerr-new", "New Film", 2025, tmdb = 104, availability = AvailabilityStatus.UNKNOWN)

        val result = UnifiedSearchUseCase(
            FakeMediaRepository(emptyList()),
            FakeSeerrRepository(listOf(pending, processing, partial, requestable))
        )("film")

        val items = (result as AppResult.Success).data.combinedMatches
        assertEquals(4, items.size)
        assertFalse(items[0].canRequest)
        assertFalse(items[1].canRequest)
        assertFalse(items[2].canRequest)
        assertTrue(items[3].canRequest)
    }

    @Test fun `M5 P1 search canRequest follows isRequestable - UNKNOWN and DELETED only`() = runBlocking {
        val items = AvailabilityStatus.entries.mapIndexed { i, status ->
            media("seerr-$status", "Film $status", 2025, tmdb = 200L + i, availability = status)
        }
        val result = UnifiedSearchUseCase(FakeMediaRepository(emptyList()), FakeSeerrRepository(items))("film")

        val byStatus = (result as AppResult.Success).data.combinedMatches.associate { it.item.availability to it.canRequest }
        assertEquals(AvailabilityStatus.entries.associateWith { it.isRequestable }, byStatus)
        assertTrue(byStatus.getValue(AvailabilityStatus.DELETED))
        assertFalse(byStatus.getValue(AvailabilityStatus.BLOCKLISTED))
    }

    @Test fun `M5 P2 Requests reachable with hits - source OK`() = runBlocking {
        val remote = media("seerr-sinners", "Sinners", 2025, 123)
        val data = (UnifiedSearchUseCase(FakeMediaRepository(emptyList()), FakeSeerrRepository(listOf(remote)))("sinners") as AppResult.Success).data
        assertEquals(SearchSourceStatus.OK, data.requestsSource)
        assertEquals(listOf("seerr-sinners"), data.combinedMatches.map { it.item.id })
    }

    @Test fun `M5 P2 Requests reachable without hits - source OK, not unavailable`() = runBlocking {
        val data = (UnifiedSearchUseCase(FakeMediaRepository(emptyList()), FakeSeerrRepository(emptyList()))("xyz") as AppResult.Success).data
        assertEquals(SearchSourceStatus.OK, data.requestsSource)
        assertTrue(data.combinedMatches.isEmpty())
    }

    @Test fun `M5 P2 Requests unreachable - source UNAVAILABLE instead of an empty result`() = runBlocking {
        val data = (UnifiedSearchUseCase(FakeMediaRepository(emptyList()), FakeSeerrRepository(error = true))("dune") as AppResult.Success).data
        assertEquals(SearchSourceStatus.UNAVAILABLE, data.requestsSource)
        assertTrue(data.seerrMatches.isEmpty())
    }

    @Test fun `R2 T17 search without Seerr session reports NOT_CONNECTED, not no hits and not unavailable`() = runBlocking {
        val plex = media("plex-dune", "Dune", 2021, 438631)
        val data = (UnifiedSearchUseCase(FakeMediaRepository(listOf(plex)), FakeSeerrRepository(notConnected = true))("dune") as AppResult.Success).data
        assertEquals(SearchSourceStatus.NOT_CONNECTED, data.requestsSource)
        assertEquals(listOf("plex-dune"), data.combinedMatches.map { it.item.id })
        assertTrue(data.combinedMatches.none { it.canRequest })
    }

    @Test fun `M5 P2 Plex hits stay usable while Requests is unreachable`() = runBlocking {
        val plex = media("plex-dune", "Dune", 2021, 438631)
        val data = (UnifiedSearchUseCase(FakeMediaRepository(listOf(plex)), FakeSeerrRepository(error = true))("dune") as AppResult.Success).data
        assertEquals(SearchSourceStatus.UNAVAILABLE, data.requestsSource)
        assertEquals(listOf("plex-dune"), data.combinedMatches.map { it.item.id })
        assertTrue(data.combinedMatches.single().availableInPlex)
    }

    @Test fun `M5 P2 both sources unreachable - search error as before`() = runBlocking {
        val result = UnifiedSearchUseCase(FakeMediaRepository(emptyList(), error = true), FakeSeerrRepository(error = true))("dune")
        assertTrue(result is AppResult.Error)
    }

    @Test fun `M5 P2 unavailable state disappears after a successful retry`() = runBlocking {
        val seerr = FakeSeerrRepository(listOf(media("seerr-sinners", "Sinners", 2025, 123)), error = true)
        val useCase = UnifiedSearchUseCase(FakeMediaRepository(emptyList()), seerr)
        assertEquals(SearchSourceStatus.UNAVAILABLE, (useCase("sinners") as AppResult.Success).data.requestsSource)
        seerr.error = false
        val retry = (useCase("sinners") as AppResult.Success).data
        assertEquals(SearchSourceStatus.OK, retry.requestsSource)
        assertEquals(listOf("seerr-sinners"), retry.combinedMatches.map { it.item.id })
    }

    @Test fun `ADR-009b deduplicates localized vs original title when primary tmdbId matches`() = runBlocking {
        val plexLocalized = media("plex-84", "Der Wüstenplanet", 1984, tmdb = 841)
        val seerrOriginal = media("seerr-84", "Dune", null, tmdb = 841)
        val result = UnifiedSearchUseCase(FakeMediaRepository(listOf(plexLocalized)), FakeSeerrRepository(listOf(seerrOriginal)))("dune")

        val items = (result as AppResult.Success).data.combinedMatches
        assertEquals(listOf("plex-84"), items.map { it.item.id })
        assertTrue(items.single().availableInPlex)
    }

    private fun media(
        id: String,
        title: String,
        year: Int?,
        tmdb: Long?,
        type: MediaType = MediaType.MOVIE,
        availability: AvailabilityStatus = AvailabilityStatus.UNKNOWN
    ) = MediaItem(
        id = id, title = title, year = year, type = type,
        overview = "", runtimeMinutes = null, externalIds = ExternalIds(tmdbId = tmdb),
        availability = availability
    )

    private class FakeMediaRepository(
        private val results: List<MediaItem>,
        private val error: Boolean = false,
        private val catalog: List<MediaItem> = emptyList(),
        private val catalogFails: Boolean = false
    ) : MediaRepository {
        override val progressVersion = MutableStateFlow(0L)
        override suspend fun searchLocal(query: String) =
            if (error) AppResult.Error(AppError.Network("plex offline")) else AppResult.Success(results)
        override suspend fun getContinueWatching() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getRecentlyAdded() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getCuratedCollection() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getLibrarySectionItems(sectionId: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getMovies(): AppResult<List<MediaItem>> =
            if (catalogFails) AppResult.Error(AppError.Network("PMS")) else AppResult.Success(catalog)
        override suspend fun getSeries() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getMovieDetail(id: String) = AppResult.Error(AppError.NotFound("unused"))
        override suspend fun getSeriesDetail(id: String) = AppResult.Error(AppError.NotFound("unused"))
    }

    private class FakeSeerrRepository(
        private val results: List<MediaItem> = emptyList(),
        var error: Boolean = false,
        var notConnected: Boolean = false
    ) : SeerrRepository {
        override val connection = MutableStateFlow(SeerrConnectionSnapshot())
        override suspend fun searchDiscovery(query: String) = when {
            notConnected -> AppResult.Error(
                AppError.Unknown("Requests ist nicht verbunden.", com.plexcinema.core.common.SourceNotConnectedException("Requests"))
            )
            error -> AppResult.Error(AppError.Network("offline"))
            else -> AppResult.Success(results)
        }
        override suspend fun configureEndpoint(endpoint: String?) = AppResult.Success(SeerrConnectionSnapshot())
        override suspend fun testConnection() = AppResult.Success(SeerrConnectionSnapshot())
        override suspend fun connectWithPlex() = AppResult.Success(SeerrConnectionSnapshot())
        override suspend fun disconnect() = AppResult.Success(Unit)
        override suspend fun getDiscoverTrending() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getRequests() = AppResult.Success(emptyList<SeerrRequest>())
        override suspend fun requestMedia(tmdbId: Long, mediaType: MediaType, is4k: Boolean) = AppResult.Success(AvailabilityStatus.PENDING)
    }
}
