package com.plexcinema.features.discover

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.DetailSeedStore
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaRef
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.SeerrConnectionSnapshot
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.model.SeerrTvSeason
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.usecase.PlexCatalogLoader
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M5 SE2c: the coordinator against a fake repository; no HTTP, no real Seerr POST. */
class SeerrRequestCoordinatorTest {

    private class FakeSeerr(var result: AppResult<AvailabilityStatus> = AppResult.Success(AvailabilityStatus.PENDING)) : SeerrRepository {
        val calls = mutableListOf<String>()
        var gate: CompletableDeferred<Unit>? = null
        override val connection: StateFlow<SeerrConnectionSnapshot> = MutableStateFlow(SeerrConnectionSnapshot())
        override suspend fun configureEndpoint(endpoint: String?) = AppResult.Success(connection.value)
        override suspend fun testConnection() = AppResult.Success(connection.value)
        override suspend fun connectWithPlex() = AppResult.Success(connection.value)
        override suspend fun disconnect() = AppResult.Success(Unit)
        override suspend fun getDiscoverTrending() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getRequests() = AppResult.Success(emptyList<SeerrRequest>())
        override suspend fun searchDiscovery(query: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun requestMedia(tmdbId: Long, mediaType: MediaType, is4k: Boolean): AppResult<AvailabilityStatus> {
            calls += "media:$mediaType:$tmdbId"
            gate?.await()
            return result
        }
        override suspend fun requestTvSeasons(tmdbId: Long, seasons: List<Int>, is4k: Boolean): AppResult<AvailabilityStatus> {
            calls += "seasons:$tmdbId:$seasons"
            gate?.await()
            return result
        }
    }

    /** A6: Plex catalog for the H4 guard; complete and without the test titles unless set. */
    private fun catalog(plexMovies: List<MediaItem> = emptyList(), fails: Boolean = false) = PlexCatalogLoader(
        Proxy.newProxyInstance(MediaRepository::class.java.classLoader, arrayOf(MediaRepository::class.java)) { _, method, _ ->
            when (method.name) {
                "getMovies" -> if (fails) AppResult.Error(AppError.Network("PMS")) else AppResult.Success(plexMovies)
                "getSeries" -> AppResult.Success(emptyList<MediaItem>())
                "toString" -> "FakeMedia"
                "hashCode" -> 0
                "equals" -> false
                else -> AppResult.Error(AppError.NotFound("x"))
            }
        } as MediaRepository
    )

    @Test
    fun `A6 H4 - nothing is sent unless the title is confirmed absent from Plex, the title is released`() = runBlocking {
        val repo = FakeSeerr()
        val unknown = SeerrRequestCoordinator(repo, catalog(fails = true))
        assertEquals(SeerrRequestCoordinator.Outcome.Rejected("Film 910901", "Verfügbarkeit unbekannt."), unknown.requestItem(movie(910901)))
        assertEquals(SeerrRequestCoordinator.Outcome.Rejected("Serie 910902", "Verfügbarkeit unbekannt."),
            unknown.requestSeasons(series(910902), listOf(1), loadedSeasons = null))
        assertFalse(unknown.isInFlight(MediaType.MOVIE, 910901))
        assertFalse(unknown.isInFlight(MediaType.SERIES, 910902))

        val inPlex = SeerrRequestCoordinator(repo, catalog(plexMovies = listOf(movie(910903).copy(id = "plex-1", title = "Anders"))))
        assertEquals(SeerrRequestCoordinator.Outcome.Rejected("Film 910903", "Titel ist bereits auf Plex verfügbar."), inPlex.requestItem(movie(910903)))
        // Namesake without TMDB id in Plex: absence not confirmed.
        val namesake = SeerrRequestCoordinator(repo, catalog(plexMovies = listOf(movie(null).copy(id = "plex-2", title = "Film 910904"))))
        assertEquals(SeerrRequestCoordinator.Outcome.Rejected("Film 910904", "Verfügbarkeit unbekannt."), namesake.requestItem(movie(910904)))
        assertTrue(repo.calls.isEmpty())
    }

    private fun movie(tmdbId: Long?, availability: AvailabilityStatus = AvailabilityStatus.UNKNOWN) = MediaItem(
        id = "seerr:$tmdbId", title = "Film $tmdbId", year = 2020, type = MediaType.MOVIE, overview = "", runtimeMinutes = null,
        externalIds = ExternalIds(tmdbId = tmdbId), availability = availability,
    )

    private fun series(tmdbId: Long) = movie(tmdbId).copy(type = MediaType.SERIES, title = "Serie $tmdbId")

    @Test
    fun `success - one request through the repository, submitting reported, seed updated, title released`() = runBlocking {
        val repo = FakeSeerr(AppResult.Success(AvailabilityStatus.PROCESSING))
        val coordinator = SeerrRequestCoordinator(repo, catalog())
        val item = movie(910001)
        DetailSeedStore.put(item)
        var submitting = 0

        val outcome = coordinator.requestItem(item) { submitting++ }

        assertEquals(SeerrRequestCoordinator.Outcome.Success("Film 910001", 910001, MediaType.MOVIE, AvailabilityStatus.PROCESSING), outcome)
        assertEquals(listOf("media:MOVIE:910001"), repo.calls)
        assertEquals(1, submitting)
        assertEquals(AvailabilityStatus.PROCESSING, DetailSeedStore.peek("seerr:910001")?.availability)
        assertFalse(coordinator.isInFlight(MediaType.MOVIE, 910001))
    }

    @Test
    fun `validation errors send nothing - Plex item, already requested, blocklisted, missing TMDB id, no season`() = runBlocking {
        val repo = FakeSeerr()
        val coordinator = SeerrRequestCoordinator(repo, catalog())
        var submitting = 0
        fun rejected(o: SeerrRequestCoordinator.Outcome) = (o as SeerrRequestCoordinator.Outcome.Rejected).message

        assertEquals("Titel ist bereits auf Plex verfügbar.", rejected(coordinator.requestItem(movie(1), availableInPlex = true) { submitting++ }))
        assertEquals("Titel ist bereits auf Plex verfügbar.", rejected(coordinator.requestItem(movie(1).copy(plexRef = MediaRef("srv", "42")))))
        assertEquals("Anfrage wurde bereits gestellt.", rejected(coordinator.requestItem(movie(1, AvailabilityStatus.PENDING))))
        assertEquals("Titel ist in Requests gesperrt.", rejected(coordinator.requestItem(movie(1, AvailabilityStatus.BLOCKLISTED))))
        assertEquals("Ungültige oder fehlende TMDB-ID.", rejected(coordinator.requestItem(movie(null))))
        assertEquals("Ungültige oder fehlende TMDB-ID.", rejected(coordinator.requestItem(movie(0))))
        val loaded = listOf(SeerrTvSeason(1, "Staffel 1", 8, AvailabilityStatus.AVAILABLE))
        assertEquals(
            "Bitte mindestens eine anfragbare Staffel auswählen.",
            rejected(coordinator.requestSeasons(series(2), listOf(1), loaded))
        )
        assertEquals("Serie ist bereits auf Plex verfügbar.", rejected(coordinator.requestSeasons(series(2), listOf(1), null, availableInPlex = true)))
        assertTrue(repo.calls.isEmpty())
        assertEquals(0, submitting)
    }

    @Test
    fun `deleted titles stay requestable, seasons are sorted and filtered`() = runBlocking {
        val repo = FakeSeerr()
        val coordinator = SeerrRequestCoordinator(repo, catalog())
        assertTrue(coordinator.requestItem(movie(3, AvailabilityStatus.DELETED)) is SeerrRequestCoordinator.Outcome.Success)
        val outcome = coordinator.requestSeasons(series(4), listOf(2, -1, 1, 2), null) as SeerrRequestCoordinator.Outcome.Success
        assertEquals(listOf(1, 2), outcome.seasons)
        assertEquals(listOf("media:MOVIE:3", "seasons:4:[1, 2]"), repo.calls)
    }

    @Test
    fun `error responses and network errors come back unchanged, title released, seed untouched`() = runBlocking {
        val errors = listOf(
            AppError.Auth("Seerr-Sitzung abgelaufen. Bitte erneut verbinden."),
            AppError.Unknown("Titel wurde bereits angefragt oder ist bereits vorhanden."),
            AppError.Network("Seerr-Server nicht erreichbar."),
        )
        val item = movie(910002)
        DetailSeedStore.put(item)
        for (error in errors) {
            val repo = FakeSeerr(AppResult.Error(error))
            val coordinator = SeerrRequestCoordinator(repo, catalog())
            assertEquals(SeerrRequestCoordinator.Outcome.Failed("Film 910002", error), coordinator.requestItem(item))
            assertFalse(coordinator.isInFlight(MediaType.MOVIE, 910002))
            // Retry is possible after an error.
            repo.result = AppResult.Success(AvailabilityStatus.PENDING)
            DetailSeedStore.put(item)
        }
        assertEquals(AvailabilityStatus.UNKNOWN, DetailSeedStore.peek("seerr:910002")?.availability)
    }

    @Test
    fun `double click and parallel requests for the same title send once, other titles are not blocked`() = runBlocking {
        val repo = FakeSeerr().apply { gate = CompletableDeferred() }
        val coordinator = SeerrRequestCoordinator(repo, catalog())

        val first = async { coordinator.requestItem(movie(5)) }
        yield() // first is reserved and waits in the repository
        assertTrue(coordinator.isInFlight(MediaType.MOVIE, 5))
        assertEquals(SeerrRequestCoordinator.Outcome.AlreadyInFlight("Film 5"), coordinator.requestItem(movie(5)))

        val seriesFirst = async { coordinator.requestSeasons(series(5), listOf(1), null) }
        yield()
        assertEquals(SeerrRequestCoordinator.Outcome.AlreadyInFlight("Serie 5"), coordinator.requestSeasons(series(5), listOf(2), null))
        assertEquals("whole series and seasons share the key", SeerrRequestCoordinator.Outcome.AlreadyInFlight("Serie 5"), coordinator.requestItem(series(5)))

        repo.gate!!.complete(Unit)
        assertTrue(first.await() is SeerrRequestCoordinator.Outcome.Success)
        assertTrue(seriesFirst.await() is SeerrRequestCoordinator.Outcome.Success)
        assertEquals(listOf("media:MOVIE:5", "seasons:5:[1]"), repo.calls)
        assertTrue("released after completion", coordinator.requestItem(movie(5)) is SeerrRequestCoordinator.Outcome.Success)
    }

    // ---- Quick Action Requests: compact confirmation dialog ----

    @Test
    fun `dialog question by media type - Film anfragen, Serie anfragen`() {
        assertEquals(com.plexcinema.core.designsystem.R.string.seerr_request_confirm_movie, requestConfirmQuestion(MediaType.MOVIE))
        assertEquals(com.plexcinema.core.designsystem.R.string.seerr_request_confirm_series, requestConfirmQuestion(MediaType.SERIES))
    }

    @Test
    fun `dialog opens only for requestable movies and series`() {
        for (s in listOf(AvailabilityStatus.UNKNOWN, AvailabilityStatus.DELETED)) {
            assertTrue(s.name, canConfirmRequest(movie(1, s), availableInPlex = false))
            assertTrue(s.name, canConfirmRequest(series(2).copy(availability = s), availableInPlex = false))
        }
        for (s in listOf(AvailabilityStatus.PENDING, AvailabilityStatus.PROCESSING, AvailabilityStatus.AVAILABLE,
            AvailabilityStatus.PARTIALLY_AVAILABLE, AvailabilityStatus.BLOCKLISTED)) {
            assertFalse(s.name, canConfirmRequest(movie(1, s), availableInPlex = false))
            assertFalse(s.name, canConfirmRequest(series(2).copy(availability = s), availableInPlex = false))
        }
        assertFalse(canConfirmRequest(movie(1), availableInPlex = true))
        assertFalse(canConfirmRequest(movie(null), availableInPlex = false))
    }

    @Test
    fun `series open the season selection whatever their status, movies only when requestable`() {
        for (st in AvailabilityStatus.values()) {
            assertTrue(st.name, opensRequestDialog(series(3).copy(availability = st), availableInPlex = false))
        }
        assertFalse(opensRequestDialog(series(3), availableInPlex = true))
        assertTrue(opensRequestDialog(movie(1), availableInPlex = false))
        assertFalse(opensRequestDialog(movie(1, AvailabilityStatus.PENDING), availableInPlex = false))
    }

    private val seasons = listOf(
        SeerrTvSeason(0, "Specials"), SeerrTvSeason(1, "Staffel 1"), SeerrTvSeason(2, "Staffel 2"),
        SeerrTvSeason(3, "Staffel 3"), SeerrTvSeason(4, "Staffel 4", status = AvailabilityStatus.AVAILABLE),
    )

    private fun confirmSeasons(selected: Set<Int>): List<String> = runBlocking {
        val repo = FakeSeerr()
        val coordinator = SeerrRequestCoordinator(repo, catalog())
        // What the dialog's „Ja“ passes on: the confirmed, valid selection.
        val valid = com.plexcinema.domain.model.SeerrSeasonSelectionPolicy.resolveValidSelection(seasons, selected)!!
        assertTrue(coordinator.requestSeasons(series(920500), valid, seasons) is SeerrRequestCoordinator.Outcome.Success)
        repo.calls
    }

    @Test
    fun `single season - exactly one request with that season`() {
        assertEquals(listOf("seasons:920500:[2]"), confirmSeasons(setOf(2)))
    }

    @Test
    fun `several seasons - exactly one request with the selected seasons`() {
        assertEquals(listOf("seasons:920500:[1, 3]"), confirmSeasons(setOf(3, 1)))
    }

    @Test
    fun `Alle Staffeln selects all requestable regular seasons, without specials`() {
        val all = com.plexcinema.domain.model.SeerrSeasonSelectionPolicy.selectAllRegularSelectable(seasons)
        assertEquals(setOf(1, 2, 3), all)
        assertEquals(listOf("seasons:920500:[1, 2, 3]"), confirmSeasons(all))
    }

    @Test
    fun `seasons - a second Ja while sending sends nothing, never whole-title`() = runBlocking {
        val repo = FakeSeerr().apply { gate = CompletableDeferred() }
        val coordinator = SeerrRequestCoordinator(repo, catalog())
        val item = series(920501)
        val first = async { coordinator.requestSeasons(item, listOf(1), seasons) }
        yield()
        assertEquals(SeerrRequestCoordinator.Outcome.AlreadyInFlight("Serie 920501"), coordinator.requestSeasons(item, listOf(1), seasons))
        repo.gate!!.complete(Unit)
        assertTrue(first.await() is SeerrRequestCoordinator.Outcome.Success)
        assertEquals(listOf("seasons:920501:[1]"), repo.calls)
    }
}
