package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.ActorProfile
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.CastMember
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActorDetailUseCaseTest {

    @Test
    fun `prioritizes plex filmography, sorts descending by year, and separates external credits`() = runBlocking {
        val plexMovie2024 = sampleMedia("plex-m1", "Dune: Part Two", 2024, MediaType.MOVIE, tmdbId = 693134L, cast = listOf("Timothée Chalamet"))
        val plexMovie2021 = sampleMedia("plex-m2", "Dune", 2021, MediaType.MOVIE, tmdbId = 438631L, cast = listOf("Timothée Chalamet"))
        val plexSeries2020 = sampleMedia("plex-s1", "Example Series", 2020, MediaType.SERIES, tmdbId = 500L)

        val remoteCredits = listOf(
            sampleMedia("seerr:693134", "Dune: Part Two", 2024, MediaType.MOVIE, tmdbId = 693134L),
            sampleMedia("seerr:500", "Example Series", 2020, MediaType.SERIES, tmdbId = 500L),
            sampleMedia("seerr:787699", "Wonka", 2023, MediaType.MOVIE, tmdbId = 787699L, availability = AvailabilityStatus.PENDING),
            sampleMedia("seerr:787699-dup", "Wonka", 2023, MediaType.MOVIE, tmdbId = 787699L)
        )

        val useCase = ActorDetailUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexMovie2021, plexMovie2024), series = listOf(plexSeries2020)),
            seerrRepository = FakeSeerrRepo(
                personResult = AppResult.Success(
                    ActorProfile(
                        name = "Timothée Chalamet",
                        tmdbPersonId = 1190668L,
                        profileUrl = "https://image.tmdb.org/t/p/w500/tc.jpg",
                        biography = "US-amerikanischer Schauspieler.",
                        birthday = "1995-12-27",
                        placeOfBirth = "New York City"
                    )
                ),
                creditsResult = AppResult.Success(remoteCredits)
            )
        )

        val res = useCase.load("Timothée Chalamet", tmdbPersonId = 1190668L)

        assertEquals("Timothée Chalamet", res.profile.name)
        assertEquals("https://image.tmdb.org/t/p/w500/tc.jpg", res.profile.profileUrl)
        assertEquals("US-amerikanischer Schauspieler.", res.profile.biography)

        assertEquals(3, res.plexCredits.size)
        assertEquals(2024, res.plexCredits[0].year)
        assertEquals(2021, res.plexCredits[1].year)
        assertEquals(2020, res.plexCredits[2].year)
        assertEquals(MediaType.SERIES, res.plexCredits[2].type)

        assertEquals(1, res.externalCredits.size)
        assertEquals("Wonka", res.externalCredits[0].item.title)
        assertFalse(res.externalCredits[0].availableInPlex)
        assertEquals(RequestsStatusKind.REQUESTED, res.externalCredits[0].requestsStatus)
    }

    @Test
    fun `missing tmdbPersonId and seerr errors still return local plex filmography and fallback portrait`() = runBlocking {
        val plexMovie = sampleMedia("plex-99", "Endgame", 2019, MediaType.MOVIE, tmdbId = 299534L, cast = listOf("Robert Downey Jr."))
        val useCase = ActorDetailUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexMovie)),
            seerrRepository = FakeSeerrRepo(
                personResult = AppResult.Error(AppError.Network("Offline")),
                creditsResult = AppResult.Error(AppError.Network("Offline"))
            )
        )

        val res = useCase.load(
            actorName = "Robert Downey Jr.",
            tmdbPersonId = null,
            fallbackProfileUrl = "https://plex.local/rdj.jpg"
        )

        assertEquals("Robert Downey Jr.", res.profile.name)
        assertEquals("https://plex.local/rdj.jpg", res.profile.profileUrl)
        assertNull(res.profile.biography)
        assertEquals(1, res.plexCredits.size)
        assertEquals("Endgame", res.plexCredits[0].title)
        assertTrue(res.externalCredits.isEmpty())
    }

    @Test
    fun `retains existing biography when remote response has empty biography`() = runBlocking {
        val useCase = ActorDetailUseCase(
            mediaRepository = FakeMediaRepo(),
            seerrRepository = FakeSeerrRepo(
                personResult = AppResult.Success(
                    ActorProfile(
                        name = "Scarlett Johansson",
                        tmdbPersonId = 1245L,
                        biography = null
                    )
                )
            )
        )

        val res = useCase.load(
            actorName = "Scarlett Johansson",
            tmdbPersonId = 1245L,
            existingBiography = "American actress and singer."
        )

        assertEquals("American actress and singer.", res.profile.biography)
    }

    @Test
    fun `A8 T13 - incomplete catalog, biography stays, no library rows, no external credits as Requests`() = runBlocking {
        val plexDune = sampleMedia("plex-m2", "Dune", 2021, MediaType.MOVIE, tmdbId = 438631L, cast = listOf("Timothée Chalamet"))
        val useCase = ActorDetailUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexDune), seriesError = AppError.Network("Mediathek nur teilweise geladen")),
            seerrRepository = FakeSeerrRepo(
                personResult = AppResult.Success(ActorProfile(name = "Timothée Chalamet", tmdbPersonId = 1L, biography = "Bio.")),
                creditsResult = AppResult.Success(listOf(sampleMedia("seerr:787699", "Wonka", 2023, MediaType.MOVIE, tmdbId = 787699L)))
            )
        )

        val res = useCase.load("Timothée Chalamet", tmdbPersonId = 1L)

        assertTrue(res.libraryUnavailable)
        assertEquals("Bio.", res.profile.biography)
        assertTrue(res.plexCredits.isEmpty())
        assertTrue(res.externalCredits.isEmpty())
    }

    @Test
    fun `A8 K2 - credits match Plex only by exact TMDB id, a namesake without id stays external with unknown availability`() = runBlocking {
        val plexNoId = sampleMedia("plex-1", "Heat", 1995, MediaType.MOVIE, tmdbId = null)
        val plexOtherId = sampleMedia("plex-2", "Alien", 1979, MediaType.MOVIE, tmdbId = 1L)
        val credits = listOf(
            sampleMedia("seerr:949", "Heat", 1995, MediaType.MOVIE, tmdbId = 949L),
            sampleMedia("seerr:348", "Alien", 1979, MediaType.MOVIE, tmdbId = 348L)
        )
        val res = ActorDetailUseCase(
            mediaRepository = FakeMediaRepo(movies = listOf(plexNoId, plexOtherId)),
            seerrRepository = FakeSeerrRepo(creditsResult = AppResult.Success(credits))
        ).load("Niemand", tmdbPersonId = 2L)

        assertFalse(res.libraryUnavailable)
        assertTrue(res.plexCredits.isEmpty())
        assertEquals(listOf("seerr:949", "seerr:348").sorted(), res.externalCredits.map { it.item.id }.sorted())
        assertEquals(PlexAvailability.UNKNOWN, res.externalCredits.first { it.item.id == "seerr:949" }.item.plexAvailability)
        assertEquals(PlexAvailability.NOT_IN_PLEX, res.externalCredits.first { it.item.id == "seerr:348" }.item.plexAvailability)
    }

    private fun sampleMedia(
        id: String,
        title: String,
        year: Int?,
        type: MediaType,
        tmdbId: Long?,
        cast: List<String> = emptyList(),
        availability: AvailabilityStatus = AvailabilityStatus.UNKNOWN
    ) = MediaItem(
        id = id,
        title = title,
        year = year,
        type = type,
        overview = "",
        runtimeMinutes = null,
        cast = cast,
        castMembers = cast.map { CastMember(name = it) },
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
        private val personResult: AppResult<ActorProfile> = AppResult.Error(AppError.NotFound("none")),
        private val creditsResult: AppResult<List<MediaItem>> = AppResult.Success(emptyList())
    ) : SeerrRepository {
        override val connection: StateFlow<SeerrConnectionSnapshot> = MutableStateFlow(SeerrConnectionSnapshot())
        override suspend fun configureEndpoint(endpoint: String?) = AppResult.Success(connection.value)
        override suspend fun testConnection() = AppResult.Success(connection.value)
        override suspend fun connectWithPlex() = AppResult.Success(connection.value)
        override suspend fun disconnect() = AppResult.Success(Unit)
        override suspend fun getDiscoverTrending() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getRequests() = AppResult.Success(emptyList<SeerrRequest>())
        override suspend fun getPersonDetail(tmdbPersonId: Long, language: String) = personResult
        override suspend fun getPersonCredits(tmdbPersonId: Long) = creditsResult
        override suspend fun searchDiscovery(query: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun requestMedia(tmdbId: Long, mediaType: MediaType, is4k: Boolean) =
            AppResult.Success(AvailabilityStatus.PENDING)
    }
}
