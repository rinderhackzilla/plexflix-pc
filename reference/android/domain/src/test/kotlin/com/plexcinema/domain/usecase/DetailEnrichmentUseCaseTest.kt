package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.PlexExtra
import com.plexcinema.domain.model.PlexExtraType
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailEnrichmentUseCaseTest {

    @Test
    fun `loadSimilar excludes source title deduplicates and resolves plex availability`() = runBlocking {
        val source = sampleMedia("plex-1", "Dune", 2021, MediaType.MOVIE, tmdbId = 438631L)
        val plexHit = sampleMedia("plex-2", "Blade Runner 2049", 2017, MediaType.MOVIE, tmdbId = 335984L)
        val seerrSelfDuplicate = sampleMedia("seerr:438631", "Dune", 2021, MediaType.MOVIE, tmdbId = 438631L)
        val seerrMatched = sampleMedia("seerr:335984", "Blade Runner 2049", 2017, MediaType.MOVIE, tmdbId = 335984L)
        val seerrMatchedDup = sampleMedia("seerr:335984-dup", "Blade Runner 2049", 2017, MediaType.MOVIE, tmdbId = 335984L)
        val seerrRemote = sampleMedia("seerr:157336", "Interstellar", 2014, MediaType.MOVIE, tmdbId = 157336L, availability = AvailabilityStatus.PENDING)

        val useCase = DetailEnrichmentUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(source, plexHit)),
            seerrRepository = FakeSeerrRepo(
                similarResult = AppResult.Success(listOf(seerrSelfDuplicate, seerrMatched, seerrMatchedDup, seerrRemote))
            )
        )

        val similar = useCase.loadSimilar(source)

        assertEquals(2, similar.size)
        assertTrue(similar[0].availableInPlex)
        assertEquals("plex-2", similar[0].item.id)
        assertEquals(null, similar[0].requestsStatus)

        assertFalse(similar[1].availableInPlex)
        assertEquals("seerr:157336", similar[1].item.id)
        assertEquals(RequestsStatusKind.REQUESTED, similar[1].requestsStatus)
    }

    @Test
    fun `loadSimilar falls back to plex similar when tmdbId missing or seerr errors`() = runBlocking {
        val sourceNoTmdb = sampleMedia("plex-10", "Severance", 2022, MediaType.SERIES, tmdbId = null)
        val plexSimilarSeries = sampleMedia("plex-11", "Silo", 2023, MediaType.SERIES, tmdbId = 125988L)

        val useCase = DetailEnrichmentUseCase(
            mediaRepository = FakeMediaRepo(
                series = listOf(sourceNoTmdb, plexSimilarSeries),
                similarSeries = listOf(plexSimilarSeries)
            ),
            seerrRepository = FakeSeerrRepo(similarResult = AppResult.Error(AppError.Network("Offline")))
        )

        val similar = useCase.loadSimilar(sourceNoTmdb)

        assertEquals(1, similar.size)
        assertEquals("plex-11", similar[0].item.id)
        assertTrue(similar[0].availableInPlex)
    }

    @Test
    fun `A8 K2 - a Plex namesake without TMDB id is no match, the card stays a Requests card with unknown availability`() = runBlocking {
        val source = sampleMedia("plex-1", "Avengers: Infinity War", 2018, MediaType.MOVIE, tmdbId = 299536L)
        val plexTowers = sampleMedia("plex-7", "Der Herr der Ringe: Die zwei Türme", 2002, MediaType.MOVIE, tmdbId = null)
        val seerrTowers = sampleMedia("seerr:121", "Der Herr der Ringe - Die zwei Türme", 2002, MediaType.MOVIE, tmdbId = 121L, availability = AvailabilityStatus.AVAILABLE)
        val repo = FakeMediaRepo(movies = listOf(source, plexTowers))
        val similar = DetailEnrichmentUseCase(repo, FakeSeerrRepo(similarResult = AppResult.Success(listOf(seerrTowers)))).loadSimilar(source)

        val card = similar.single()
        assertEquals("seerr:121", card.item.id)
        assertFalse(card.availableInPlex)
        assertNull(card.plexMatch)
        assertEquals(PlexAvailability.UNKNOWN, card.item.plexAvailability)
        // Seerr says „in library“: one read-only search tried to confirm it by TMDB id, without a hit.
        assertEquals(listOf("Der Herr der Ringe - Die zwei Türme"), repo.searches)
    }

    @Test
    fun `A8 K2 - only TMDB matches, title year hits and twins stay external`() = runBlocking {
        val source = sampleMedia("plex-1", "Dune", 2021, MediaType.MOVIE, tmdbId = 438631L)
        val plexGuid = sampleMedia("plex-2", "Blade Runner 2049", 2017, MediaType.MOVIE, tmdbId = 335984L)
        val plexTowers = sampleMedia("plex-7", "Der Herr der Ringe: Die zwei Türme", 2002, MediaType.MOVIE, tmdbId = null)
        val psychoA = sampleMedia("plex-8", "Psycho", 1998, MediaType.MOVIE, tmdbId = null)
        val psychoB = sampleMedia("plex-9", "Psycho", 1998, MediaType.MOVIE, tmdbId = null)
        val seerr = listOf(
            sampleMedia("seerr:335984", "Blade Runner 2049", 2017, MediaType.MOVIE, tmdbId = 335984L),
            sampleMedia("seerr:121", "Der Herr der Ringe - Die zwei Türme", 2002, MediaType.MOVIE, tmdbId = 121L),
            sampleMedia("seerr:11252", "Psycho", 1998, MediaType.MOVIE, tmdbId = 11252L, availability = AvailabilityStatus.AVAILABLE),
        )
        val repo = FakeMediaRepo(movies = listOf(source, plexGuid, plexTowers, psychoA, psychoB))
        val similar = DetailEnrichmentUseCase(repo, FakeSeerrRepo(similarResult = AppResult.Success(seerr))).loadSimilar(source)

        assertEquals(listOf("plex-2", "seerr:121", "seerr:11252"), similar.map { it.item.id })
        assertEquals(PlexMatch.Confidence.TMDB_GUID, similar[0].plexMatch?.confidence)
        assertTrue(similar.drop(1).all { !it.availableInPlex && it.plexMatch == null })
        assertTrue(similar.drop(1).all { it.item.plexAvailability == PlexAvailability.UNKNOWN })
    }

    @Test
    fun `loadSimilar resolves seerr titles in library through one plex search, external ones stay external`() = runBlocking {
        val source = sampleMedia("plex-1", "Avengers: Infinity War", 2018, MediaType.MOVIE, tmdbId = 299536L)
        val seerrInLibrary = sampleMedia("seerr:122", "Die Rückkehr des Königs", 2003, MediaType.MOVIE, tmdbId = 122L, availability = AvailabilityStatus.AVAILABLE)
        val seerrExternal = sampleMedia("seerr:9", "Dampyr", 2022, MediaType.MOVIE, tmdbId = 9L, availability = AvailabilityStatus.UNKNOWN)
        val plexKing = sampleMedia("plex-8", "Der Herr der Ringe: Die Rückkehr des Königs", 2003, MediaType.MOVIE, tmdbId = 122L)
        val repo = FakeMediaRepo(movies = listOf(source), searchResults = mapOf("Die Rückkehr des Königs" to listOf(plexKing)))
        val useCase = DetailEnrichmentUseCase(repo, FakeSeerrRepo(similarResult = AppResult.Success(listOf(seerrInLibrary, seerrExternal))))

        val similar = useCase.loadSimilar(source)

        assertEquals(listOf("plex-8", "seerr:9"), similar.map { it.item.id })
        assertEquals(listOf(true, false), similar.map { it.availableInPlex })
        assertEquals(PlexMatch.Confidence.TMDB_GUID, similar[0].plexMatch?.confidence)
        assertEquals(listOf("Die Rückkehr des Königs"), repo.searches)
    }

    @Test
    fun `A8 H5 - search hits and Plex similar count only from pinned libraries, items without section are dropped`() = runBlocking {
        val source = sampleMedia("plex-1", "Avengers: Infinity War", 2018, MediaType.MOVIE, tmdbId = 299536L)
        val seerrKing = sampleMedia("seerr:122", "König", 2003, MediaType.MOVIE, tmdbId = 122L, availability = AvailabilityStatus.AVAILABLE)
        val seerrAlien = sampleMedia("seerr:348", "Alien", 1979, MediaType.MOVIE, tmdbId = 348L, availability = AvailabilityStatus.AVAILABLE)
        val king4k = sampleMedia("plex-4k", "König", 2003, MediaType.MOVIE, tmdbId = 122L).copy(librarySectionId = "9")
        val alienNoSection = sampleMedia("plex-a", "Alien", 1979, MediaType.MOVIE, tmdbId = 348L).copy(librarySectionId = null)
        val repo = FakeMediaRepo(
            movies = listOf(source),
            searchResults = mapOf("König" to listOf(king4k), "Alien" to listOf(alienNoSection))
        )
        val similar = DetailEnrichmentUseCase(repo, FakeSeerrRepo(similarResult = AppResult.Success(listOf(seerrKing, seerrAlien)))).loadSimilar(source)

        assertTrue("no Plex card from the 4K library or without section", similar.none { it.availableInPlex })
        assertEquals(listOf("seerr:122", "seerr:348"), similar.map { it.item.id })

        // Plex similar (Seerr has nothing): only the pinned library counts.
        val pinnedSimilar = sampleMedia("plex-s1", "Silo", 2023, MediaType.MOVIE, tmdbId = 1L)
        val unpinnedSimilar = sampleMedia("plex-s2", "Silo 4K", 2023, MediaType.MOVIE, tmdbId = 2L).copy(librarySectionId = "9")
        val plexOnly = DetailEnrichmentUseCase(
            FakeMediaRepo(movies = listOf(source), similarMovies = listOf(pinnedSimilar, unpinnedSimilar)),
            FakeSeerrRepo(similarResult = AppResult.Success(emptyList()))
        ).loadSimilar(source)
        assertEquals(listOf("plex-s1"), plexOnly.map { it.item.id })
    }

    @Test
    fun `A8 T14 - incomplete catalog, only Plex similar and search confirmed titles, no unchecked Requests cards`() = runBlocking {
        val source = sampleMedia("plex-1", "Avengers: Infinity War", 2018, MediaType.MOVIE, tmdbId = 299536L)
        val seerrKing = sampleMedia("seerr:122", "König", 2003, MediaType.MOVIE, tmdbId = 122L, availability = AvailabilityStatus.AVAILABLE)
        val seerrExternal = sampleMedia("seerr:9", "Dampyr", 2022, MediaType.MOVIE, tmdbId = 9L)
        val plexKing = sampleMedia("plex-8", "König", 2003, MediaType.MOVIE, tmdbId = 122L)
        val plexSimilar = sampleMedia("plex-s1", "Silo", 2023, MediaType.MOVIE, tmdbId = 1L)
        val repo = FakeMediaRepo(
            movies = listOf(source),
            similarMovies = listOf(plexSimilar),
            searchResults = mapOf("König" to listOf(plexKing)),
            catalogError = AppError.Network("PMS")
        )
        val similar = DetailEnrichmentUseCase(repo, FakeSeerrRepo(similarResult = AppResult.Success(listOf(seerrKing, seerrExternal)))).loadSimilar(source)

        assertEquals(listOf("plex-8", "plex-s1"), similar.map { it.item.id })
        assertTrue(similar.all { it.availableInPlex })
    }

    @Test
    fun `loadCast merges missing portraits and roles from seerr without duplicate calls`() = runBlocking {
        val source = sampleMedia("plex-1", "Dune", 2021, MediaType.MOVIE, tmdbId = 438631L).copy(
            castMembers = listOf(
                CastMember(name = "Timothée Chalamet", character = null, profileUrl = null),
                CastMember(name = "Zendaya", character = "Chani", profileUrl = "https://plex.local/zendaya.jpg"),
                CastMember(name = "Local Extra", character = null, profileUrl = null)
            )
        )
        val seerrRepo = FakeSeerrRepo(
            castResult = AppResult.Success(
                listOf(
                    CastMember(name = "Timothée Chalamet", character = "Paul Atreides", profileUrl = "https://image.tmdb.org/t/p/w185/tc.jpg", tmdbPersonId = 1190668L),
                    CastMember(name = "Zendaya", character = "Chani Kynes", profileUrl = "https://image.tmdb.org/t/p/w185/z.jpg", tmdbPersonId = 505710L)
                )
            )
        )
        val useCase = DetailEnrichmentUseCase(FakeMediaRepo(), seerrRepo)

        val cast = useCase.loadCast(source)

        assertEquals(1, seerrRepo.castCalls)
        assertEquals(3, cast.size)
        assertEquals("Paul Atreides", cast[0].character)
        assertEquals("https://image.tmdb.org/t/p/w185/tc.jpg", cast[0].profileUrl)
        assertEquals(1190668L, cast[0].tmdbPersonId)
        // Existing local portrait and role are preserved
        assertEquals("Chani", cast[1].character)
        assertEquals("https://plex.local/zendaya.jpg", cast[1].profileUrl)
        // Incomplete local entry remains valid with null portrait/role
        assertNull(cast[2].profileUrl)
        assertNull(cast[2].character)
    }

    private fun sampleMedia(
        id: String,
        title: String,
        year: Int?,
        type: MediaType,
        tmdbId: Long?,
        availability: AvailabilityStatus = AvailabilityStatus.UNKNOWN
    ) = MediaItem(
        // H5: Plex items come from the pinned library "1".
        librarySectionId = if (id.startsWith("plex")) "1" else null,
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
        private val similarMovies: List<MediaItem> = emptyList(),
        private val similarSeries: List<MediaItem> = emptyList(),
        private val extras: List<PlexExtra> = emptyList(),
        private val searchResults: Map<String, List<MediaItem>> = emptyMap(),
        private val catalogError: AppError? = null,
        private val pinned: Set<String> = setOf("1")
    ) : MediaRepository {
        override suspend fun getPinnedVideoSectionIds(): AppResult<Set<String>> = AppResult.Success(pinned)
        val searches = mutableListOf<String>()
        override val progressVersion: StateFlow<Long> = MutableStateFlow(0L)
        override suspend fun getContinueWatching() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getRecentlyAdded() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getCuratedCollection() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getLibrarySectionItems(sectionId: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getMovies(): AppResult<List<MediaItem>> = catalogError?.let { AppResult.Error(it) } ?: AppResult.Success(movies)
        override suspend fun getSeries() = AppResult.Success(series)
        override suspend fun getMovieDetail(id: String) = AppResult.Error(AppError.NotFound("none"))
        override suspend fun getSeriesDetail(id: String): AppResult<SeriesDetail> = AppResult.Error(AppError.NotFound("none"))
        override suspend fun searchLocal(query: String): AppResult<List<MediaItem>> {
            searches += query
            return AppResult.Success(searchResults[query].orEmpty())
        }
        override suspend fun getSimilarPlexMedia(ratingKey: String, mediaType: MediaType) =
            AppResult.Success(if (mediaType == MediaType.SERIES) similarSeries else similarMovies)
        override suspend fun getExtras(ratingKey: String) = AppResult.Success(extras)
    }

    @Test
    fun `loadTrailer uses plex extras only and returns null when none exist`() = runBlocking {
        val source = sampleMedia("plex-10", "Avengers: Endgame", 2019, MediaType.MOVIE, tmdbId = 299534L)
        val seerr = FakeSeerrRepo()
        val noPlexExtras = DetailEnrichmentUseCase(FakeMediaRepo(extras = emptyList()), seerr)
        assertNull(noPlexExtras.loadTrailer(source))

        val withPlexTrailer = DetailEnrichmentUseCase(
            FakeMediaRepo(extras = listOf(PlexExtra("9001", "/library/metadata/9001", "Plex Trailer", PlexExtraType.TRAILER, "trailer"))),
            seerr
        )
        assertEquals("9001", withPlexTrailer.loadTrailer(source)?.ratingKey)
    }

    private class FakeSeerrRepo(
        private val similarResult: AppResult<List<MediaItem>> = AppResult.Success(emptyList()),
        private val castResult: AppResult<List<CastMember>> = AppResult.Success(emptyList())
    ) : SeerrRepository {
        var castCalls = 0
        override val connection: StateFlow<SeerrConnectionSnapshot> = MutableStateFlow(SeerrConnectionSnapshot())
        override suspend fun configureEndpoint(endpoint: String?) = AppResult.Success(connection.value)
        override suspend fun testConnection() = AppResult.Success(connection.value)
        override suspend fun connectWithPlex() = AppResult.Success(connection.value)
        override suspend fun disconnect() = AppResult.Success(Unit)
        override suspend fun getDiscoverTrending() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getRequests() = AppResult.Success(emptyList<SeerrRequest>())
        override suspend fun getSimilarMedia(tmdbId: Long, mediaType: MediaType) = similarResult
        override suspend fun getMediaCast(tmdbId: Long, mediaType: MediaType): AppResult<List<CastMember>> {
            castCalls++
            return castResult
        }
        override suspend fun searchDiscovery(query: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun requestMedia(tmdbId: Long, mediaType: MediaType, is4k: Boolean) =
            AppResult.Success(AvailabilityStatus.PENDING)
    }
}
