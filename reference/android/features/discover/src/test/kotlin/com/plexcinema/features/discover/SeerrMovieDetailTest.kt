package com.plexcinema.features.discover

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.DetailBackStep
import com.plexcinema.domain.model.DetailSeedStore
import com.plexcinema.domain.model.DetailStartFocus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.domain.model.SeerrConnectionSnapshot
import com.plexcinema.domain.model.SeerrMediaDetail
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.model.SeriesDetail
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.usecase.DetailEnrichmentUseCase
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.domain.usecase.PlexMatch
import com.plexcinema.domain.usecase.PlexCatalogLoader
import com.plexcinema.domain.model.PlexAvailability
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import com.plexcinema.domain.usecase.RequestsStatusSymbol
import org.junit.Test
import com.plexcinema.domain.model.SeerrTvSeason
import com.plexcinema.domain.model.SeerrSeasonSelectionPolicy

/** M5 SE2d: Seerr movie page logic against fakes. No HTTP, no real Seerr POST. */
@OptIn(ExperimentalCoroutinesApi::class)
class SeerrMovieDetailTest {

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    // ---- fakes ----

    private class FakeSeerr : SeerrRepository {
        var detail: AppResult<SeerrMediaDetail> = AppResult.Error(AppError.Network("Seerr-Server nicht erreichbar."))
        var gate: CompletableDeferred<Unit>? = null
        var cast: List<CastMember> = emptyList()
        var similar: List<MediaItem> = emptyList()
        var requestResult: AppResult<AvailabilityStatus> = AppResult.Success(AvailabilityStatus.PENDING)
        var afterRequest: SeerrMediaDetail? = null
        var requestGate: CompletableDeferred<Unit>? = null
        val requestCalls = mutableListOf<Long>()
        var detailCalls = 0
        override val connection: StateFlow<SeerrConnectionSnapshot> = MutableStateFlow(SeerrConnectionSnapshot())
        override suspend fun configureEndpoint(endpoint: String?) = AppResult.Success(connection.value)
        override suspend fun testConnection() = AppResult.Success(connection.value)
        override suspend fun connectWithPlex() = AppResult.Success(connection.value)
        override suspend fun disconnect() = AppResult.Success(Unit)
        override suspend fun getDiscoverTrending() = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getRequests() = AppResult.Success(emptyList<SeerrRequest>())
        override suspend fun searchDiscovery(query: String) = AppResult.Success(emptyList<MediaItem>())
        override suspend fun getMediaDetail(tmdbId: Long, mediaType: MediaType): AppResult<SeerrMediaDetail> {
            detailCalls++
            gate?.await()
            return detail
        }
        override suspend fun getMediaCast(tmdbId: Long, mediaType: MediaType) = AppResult.Success(cast)
        override suspend fun getSimilarMedia(tmdbId: Long, mediaType: MediaType) = AppResult.Success(similar)
        override suspend fun requestMedia(tmdbId: Long, mediaType: MediaType, is4k: Boolean): AppResult<AvailabilityStatus> {
            requestCalls += tmdbId
            requestGate?.await()
            afterRequest?.let { detail = AppResult.Success(it) }
            return requestResult
        }
        val seasonRequestCalls = mutableListOf<Pair<Long, List<Int>>>()
        override suspend fun requestTvSeasons(tmdbId: Long, seasons: List<Int>, is4k: Boolean): AppResult<AvailabilityStatus> {
            seasonRequestCalls += tmdbId to seasons
            afterRequest?.let { detail = AppResult.Success(it) }
            return requestResult
        }
    }

    /** MediaRepository has many members; the page only needs a few. Suspend calls return directly (no suspension). */
    private class FakeMedia(
        val movieDetails: Map<String, AppResult<MediaItem>> = emptyMap(),
        val seriesDetails: Map<String, AppResult<SeriesDetail>> = emptyMap(),
        /** A6: the Plex catalog behind the availability decision; empty and complete unless set. */
        val plexMovies: List<MediaItem> = emptyList(),
        val catalogFails: Boolean = false,
    ) {
        val detailCalls = mutableListOf<String>()
        val repo: MediaRepository = Proxy.newProxyInstance(
            MediaRepository::class.java.classLoader, arrayOf(MediaRepository::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getMovieDetail" -> {
                    val id = args!![0] as String
                    detailCalls += id
                    movieDetails[id] ?: AppResult.Error(AppError.NotFound("x"))
                }
                "getSeriesDetail" -> {
                    val id = args!![0] as String
                    detailCalls += id
                    seriesDetails[id] ?: AppResult.Error(AppError.Network("x"))
                }
                "getPinnedVideoSectionIds" -> AppResult.Success(setOf("1"))
                "getMovies" -> if (catalogFails) AppResult.Error(AppError.Network("PMS")) else AppResult.Success(plexMovies)
                "toString" -> "FakeMedia"
                "hashCode" -> 0
                "equals" -> false
                else -> AppResult.Success(emptyList<MediaItem>())
            }
        } as MediaRepository
    }

    private fun detail(tmdbId: Long, status: AvailabilityStatus) = SeerrMediaDetail(
        tmdbId = tmdbId, type = MediaType.MOVIE, title = "Film $tmdbId", posterPath = "/p.jpg", genres = listOf("Drama"),
        runtimeMinutes = 120, rating = 7.5, certification = "FSK 12", status = status, seasons = emptyList(),
        overview = "Inhalt.", backdropPath = "/b.jpg", year = 2020,
    )

    private fun seed(tmdbId: Long) = MediaItem(
        id = "seerr:$tmdbId", title = "Seed $tmdbId", year = 2019, type = MediaType.MOVIE, overview = "Seed-Text",
        runtimeMinutes = null, externalIds = ExternalIds(tmdbId = tmdbId), availability = AvailabilityStatus.PENDING,
        backdropUrl = "https://image.tmdb.org/t/p/w1280/seed.jpg",
    ).also { DetailSeedStore.put(it) }

    private fun movie(id: String, title: String, tmdbId: Long?) = MediaItem(
        id = id, title = title, year = 2001, type = MediaType.MOVIE, overview = "", runtimeMinutes = null, externalIds = ExternalIds(tmdbId = tmdbId),
    )

    private class FakeExternal(val logo: String? = null) : com.plexcinema.domain.repository.ExternalTrendingRepository {
        override suspend fun getPlexDiscoverTrending(): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getTraktTrending(clientId: String): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getPlexOnlineClearLogo(tmdbId: Long, type: MediaType): AppResult<String?> = AppResult.Success(logo)
    }

    private fun viewModel(seerr: FakeSeerr, media: FakeMedia = FakeMedia(), external: FakeExternal = FakeExternal()) = SeerrDetailViewModel(
        seerrRepository = seerr,
        enrichment = DetailEnrichmentUseCase(media.repo, seerr),
        requestCoordinator = SeerrRequestCoordinator(seerr, PlexCatalogLoader(media.repo)),
        router = SeerrDetailRouter(),
        logoResolver = com.plexcinema.domain.usecase.RequestsTitleLogoResolver(seerr, external),
        catalogLoader = PlexCatalogLoader(media.repo),
    )

    // ---- A6 (S6): Plex availability on the Requests pages ----

    @Test
    fun `A6 AK6 - catalog error, content visible, Verfuegbarkeit unbekannt, no action, nothing can be sent`() {
        val seerr = FakeSeerr().apply { detail = AppResult.Success(detail(920901, AvailabilityStatus.UNKNOWN)); cast = listOf(CastMember(name = "A")) }
        val vm = viewModel(seerr, FakeMedia(catalogFails = true))
        vm.load(920901)
        val s = vm.state.value
        assertEquals(SeerrDetailViewModel.Phase.LOADED, s.phase)
        assertEquals("Film 920901", s.heroItem?.title)
        assertEquals(PlexAvailability.UNKNOWN, s.plexAvailability)
        assertEquals("Verfügbarkeit unbekannt", s.heroInfo?.statusLine)
        assertTrue(s.heroInfo!!.plexUnknown)
        assertFalse(s.hasRequestAction)
        assertEquals(DetailStartFocus.FIRST_CAST, s.startFocus)
        vm.onRequestAction()
        assertFalse(vm.state.value.showRequestDialog)
        // Even a direct confirmation is stopped by the coordinator (last line of defence).
        vm.onDialogConfirmed(s.heroItem!!)
        assertTrue(seerr.requestCalls.isEmpty())
        assertEquals(SeerrRequestFeedback.Error("Film 920901", "Verfügbarkeit unbekannt."), vm.state.value.requestFeedback)
    }

    @Test
    fun `A6 K2 - exact TMDB id in Plex, Verfuegbar in Plex and no action although Seerr would allow it`() {
        val seerr = FakeSeerr().apply { detail = AppResult.Success(detail(920902, AvailabilityStatus.UNKNOWN)) }
        val vm = viewModel(seerr, FakeMedia(plexMovies = listOf(movie("plex-1", "Anderer Titel", 920902))))
        vm.load(920902)
        val s = vm.state.value
        assertEquals(PlexAvailability.IN_PLEX, s.plexAvailability)
        assertEquals("Verfügbar in Plex", s.heroInfo?.statusLine)
        assertEquals(AvailabilityStatus.AVAILABLE, s.heroInfo?.lineStatus)
        assertFalse(s.hasRequestAction)
    }

    @Test
    fun `A6 K2 - different TMDB id with equal title and year is not in Plex, namesake without id is unknown`() {
        val other = FakeSeerr().apply { detail = AppResult.Success(detail(920903, AvailabilityStatus.UNKNOWN)) }
        val vmOther = viewModel(other, FakeMedia(plexMovies = listOf(movie("plex-2", "Film 920903", 1L).copy(year = 2020))))
        vmOther.load(920903)
        assertEquals(PlexAvailability.NOT_IN_PLEX, vmOther.state.value.plexAvailability)
        assertTrue(vmOther.state.value.hasRequestAction)

        val namesake = FakeSeerr().apply { detail = AppResult.Success(detail(920904, AvailabilityStatus.UNKNOWN)) }
        val vmNamesake = viewModel(namesake, FakeMedia(plexMovies = listOf(movie("plex-3", "Film 920904", null).copy(year = 2020))))
        vmNamesake.load(920904)
        assertEquals(PlexAvailability.UNKNOWN, vmNamesake.state.value.plexAvailability)
        assertFalse(vmNamesake.state.value.hasRequestAction)
    }

    @Test
    fun `A6 - series with unknown Plex availability, seasons cannot be selected or requested`() {
        val seasons = listOf(SeerrTvSeason(1, "Staffel 1"), SeerrTvSeason(2, "Staffel 2", status = AvailabilityStatus.DELETED))
        val seerr = FakeSeerr().apply { detail = AppResult.Success(seriesDetail(930901, seasons)) }
        val vm = viewModel(seerr, FakeMedia(catalogFails = true))
        vm.load(930901, MediaType.SERIES)
        assertNull(vm.state.value.heroInfo?.requestLabel)
        assertFalse(vm.state.value.requestsAllowed)
        vm.toggleSeason(seasons[0])
        vm.selectAllSeasons()
        assertTrue(vm.state.value.selectedSeasons.isEmpty())
        vm.onRequestSelectedSeasons()
        assertFalse(vm.state.value.showRequestDialog)
        assertTrue(seerr.seasonRequestCalls.isEmpty())
    }

    @Test
    fun `logo - without a Seerr logo the Plex online logo is used, without both the title stays text`() {
        val seerr = FakeSeerr().apply { detail = AppResult.Success(detail(920101, AvailabilityStatus.UNKNOWN)) }
        val vm = viewModel(seerr, external = FakeExternal("https://metadata-static.plex.tv/l.png"))
        vm.load(920101)
        assertTrue(vm.state.value.logoResolved)
        assertEquals("https://metadata-static.plex.tv/l.png", vm.state.value.heroItem?.logoUrl)

        val plain = viewModel(FakeSeerr().apply { detail = AppResult.Success(detail(920102, AvailabilityStatus.UNKNOWN)) })
        plain.load(920102)
        assertTrue(plain.state.value.logoResolved)
        assertNull(plain.state.value.heroItem?.logoUrl)
    }

    // ---- loading, seed, error ----

    @Test
    fun `while loading the seed fills the hero, no status, no meta line, no action`() {
        val seerr = FakeSeerr().apply { gate = CompletableDeferred(); detail = AppResult.Success(detail(920001, AvailabilityStatus.UNKNOWN)) }
        seed(920001)
        val vm = viewModel(seerr)
        vm.load(920001)
        val s = vm.state.value
        assertEquals(SeerrDetailViewModel.Phase.LOADING, s.phase)
        assertEquals("Seed 920001", s.heroItem?.title)
        assertEquals("Seed-Text", s.heroItem?.overview)
        assertNull("status only after the detail request", s.heroInfo)
        assertFalse(s.hasRequestAction)
        assertNull(s.startFocus)
        vm.onRequestAction()
        assertFalse("no dialog while loading (seed status is a guess)", vm.state.value.showRequestDialog)

        seerr.gate!!.complete(Unit)
        val loaded = vm.state.value
        assertEquals(SeerrDetailViewModel.Phase.LOADED, loaded.phase)
        assertEquals("Film 920001", loaded.heroItem?.title)
        assertEquals("Nicht in Plex · über Requests anfragbar", loaded.heroInfo?.statusLine)
        assertEquals(listOf("2020", "120 Min", "Drama"), loaded.heroInfo?.facts)
        assertEquals(DetailStartFocus.ACTION, loaded.startFocus)
        assertEquals(1, seerr.detailCalls)
    }

    @Test
    fun `Seerr unreachable - seed stays, Seerr derzeit nicht erreichbar, no action, dialog cannot open`() {
        val seerr = FakeSeerr().apply { cast = listOf(CastMember(name = "A")) }
        seed(920002)
        val vm = viewModel(seerr)
        vm.load(920002)
        val s = vm.state.value
        assertEquals(SeerrDetailViewModel.Phase.ERROR, s.phase)
        assertEquals("Seed 920002", s.heroItem?.title)
        assertEquals("Requests derzeit nicht erreichbar", s.heroInfo?.statusLine)
        assertFalse(s.hasRequestAction)
        assertTrue("cast needs the failed detail request", s.cast.isEmpty())
        assertEquals(DetailStartFocus.HERO_FALLBACK, s.startFocus)
        vm.onRequestAction()
        assertFalse(vm.state.value.showRequestDialog)
        assertTrue(seerr.requestCalls.isEmpty())
    }

    @Test
    fun `status mapping on the page - action for requestable, greyed Angefragt while a request runs`() {
        val expected = mapOf(
            AvailabilityStatus.UNKNOWN to ("Nicht in Plex · über Requests anfragbar" to true),
            AvailabilityStatus.DELETED to ("Entfernt · erneut anfragbar" to true),
            // Joe 2026-12-07: requested titles keep the action as „Angefragt“ (focusable, without function).
            AvailabilityStatus.PENDING to ("Angefragt · wartet auf Freigabe in Requests" to true),
            AvailabilityStatus.PROCESSING to ("In Bearbeitung" to true),
            AvailabilityStatus.AVAILABLE to ("Verfügbar in Plex" to false),
            AvailabilityStatus.PARTIALLY_AVAILABLE to ("Teilweise verfügbar" to false), // M5 12.6
            AvailabilityStatus.BLOCKLISTED to ("Gesperrt" to false),
        )
        expected.entries.forEachIndexed { i, (status, pair) ->
            val id = 920100L + i
            val seerr = FakeSeerr().apply { detail = AppResult.Success(detail(id, status)); cast = listOf(CastMember(name = "A")) }
            val vm = viewModel(seerr)
            vm.load(id)
            val s = vm.state.value
            assertEquals(status.name, pair.first, s.heroInfo?.statusLine)
            assertEquals(status.name, pair.second, s.hasRequestAction)
            assertEquals(status.name, status.isRequestable, s.canRequest)
            assertEquals(status.name, if (pair.second) DetailStartFocus.ACTION else DetailStartFocus.FIRST_CAST, s.startFocus)
        }
    }

    @Test
    fun `status line symbols come from the central Requests status policy, null is unreachable`() {
        fun symbol(status: AvailabilityStatus) = com.plexcinema.domain.usecase.RequestsStatusPolicy.kindOf(status).symbol
        assertEquals(RequestsStatusSymbol.CIRCLE_DASHED, symbol(AvailabilityStatus.UNKNOWN))
        assertEquals(RequestsStatusSymbol.CIRCLE_DASHED, symbol(AvailabilityStatus.DELETED))
        assertEquals(RequestsStatusSymbol.CLOCK, symbol(AvailabilityStatus.PENDING))
        assertEquals(RequestsStatusSymbol.CIRCLE_ARROW_DOWN, symbol(AvailabilityStatus.PROCESSING))
        assertEquals(RequestsStatusSymbol.CIRCLE_CHECK, symbol(AvailabilityStatus.AVAILABLE))
        assertEquals(RequestsStatusSymbol.CIRCLE_HALF_FILLED, symbol(AvailabilityStatus.PARTIALLY_AVAILABLE))
        assertEquals(RequestsStatusSymbol.BAN, symbol(AvailabilityStatus.BLOCKLISTED))
        assertEquals(null, com.plexcinema.domain.usecase.RequestsStatusPolicy.kindOrNull(null))
    }

    // ---- request ----

    @Test
    fun `request action only opens the dialog, nothing is sent`() {
        val seerr = FakeSeerr().apply { detail = AppResult.Success(detail(920201, AvailabilityStatus.UNKNOWN)) }
        val vm = viewModel(seerr)
        vm.load(920201)
        vm.onRequestAction()
        assertTrue(vm.state.value.showRequestDialog)
        vm.onDialogDismissed()
        vm.onRequestAction()
        vm.onDialogDismissed()
        assertFalse(vm.state.value.showRequestDialog)
        assertTrue("opening and closing the dialog never requests", seerr.requestCalls.isEmpty())
    }

    @Test
    fun `only the dialog confirmation sends exactly one request, then status Angefragt and focus to the first cast card`() {
        val seerr = FakeSeerr().apply {
            detail = AppResult.Success(detail(920202, AvailabilityStatus.UNKNOWN))
            afterRequest = detail(920202, AvailabilityStatus.PENDING)
            cast = listOf(CastMember(name = "A"), CastMember(name = "B"))
        }
        val vm = viewModel(seerr)
        vm.load(920202)
        vm.onRequestAction()
        val dialogItem = vm.state.value.heroItem!!
        assertEquals(AvailabilityStatus.UNKNOWN, dialogItem.availability)

        vm.onDialogConfirmed(dialogItem)
        assertEquals(listOf(920202L), seerr.requestCalls)
        val s = vm.state.value
        assertTrue(s.requestFeedback is SeerrRequestFeedback.Success)
        assertFalse("success closes the dialog", s.showRequestDialog)
        assertEquals("Angefragt · wartet auf Freigabe in Requests", s.heroInfo?.statusLine)
        // Joe 2026-12-07: the action stays in place as „Angefragt“, greyed out and without function.
        assertTrue("the action stays", s.hasRequestAction)
        assertFalse("but can no longer request", s.canRequest)
        assertEquals("Angefragt", s.heroInfo?.requestLabel)
        assertTrue(s.heroInfo!!.requestDone)
        assertEquals(2, seerr.detailCalls) // load + reload after the cleared cache

        vm.onDialogDismissed()
        // The focus returns to the (now greyed) action: the page keeps its position.
        assertEquals(DetailStartFocus.ACTION, dialogReturnFocus(vm.state.value.hasRequestAction, vm.state.value.cast.size, vm.state.value.startFocus))
        vm.onRequestAction()
        assertFalse("„Angefragt“ opens no dialog", vm.state.value.showRequestDialog)
        // A second confirmation is rejected by validation (status PENDING): still one request.
        vm.onDialogConfirmed(vm.state.value.heroItem!!)
        assertEquals(1, seerr.requestCalls.size)
    }

    @Test
    fun `failed request keeps the action and shows the error in the dialog`() {
        val seerr = FakeSeerr().apply {
            detail = AppResult.Success(detail(920203, AvailabilityStatus.UNKNOWN))
            requestResult = AppResult.Error(AppError.Unknown("Keine Berechtigung für Medienanfragen in Seerr."))
        }
        val vm = viewModel(seerr)
        vm.load(920203)
        vm.onRequestAction()
        vm.onDialogConfirmed(vm.state.value.heroItem!!)
        val s = vm.state.value
        assertEquals(1, seerr.requestCalls.size)
        assertEquals("Keine Berechtigung für Medienanfragen in Seerr.", (s.requestFeedback as SeerrRequestFeedback.Error).message)
        assertTrue(s.hasRequestAction)
        assertTrue("an error stays in the dialog", s.showRequestDialog)
        assertEquals(DetailStartFocus.ACTION, dialogReturnFocus(s.hasRequestAction, s.cast.size, s.startFocus))
        vm.onDialogDismissed()
        assertFalse(vm.state.value.showRequestDialog)
        assertEquals(SeerrRequestFeedback.Idle, vm.state.value.requestFeedback)
        assertEquals("Abbrechen sends nothing", 1, seerr.requestCalls.size)
    }

    @Test
    fun `Ja twice while the request runs sends exactly one request`() {
        val seerr = FakeSeerr().apply {
            detail = AppResult.Success(detail(920204, AvailabilityStatus.UNKNOWN))
            afterRequest = detail(920204, AvailabilityStatus.PENDING)
            requestGate = CompletableDeferred()
        }
        val vm = viewModel(seerr)
        vm.load(920204)
        vm.onRequestAction()
        val item = vm.state.value.heroItem!!
        vm.onDialogConfirmed(item)
        assertTrue(vm.state.value.requestFeedback is SeerrRequestFeedback.Submitting)
        assertTrue("dialog stays open while sending", vm.state.value.showRequestDialog)
        vm.onDialogConfirmed(item)
        vm.onDialogConfirmed(item)
        seerr.requestGate!!.complete(Unit)
        assertEquals(listOf(920204L), seerr.requestCalls)
        assertFalse(vm.state.value.showRequestDialog)
        assertEquals("Angefragt · wartet auf Freigabe in Requests", vm.state.value.heroInfo?.statusLine)
    }

    // ---- focus and BACK ----

    @Test
    fun `start focus without action - cast, else similar, else hero`() {
        val withSimilar = FakeSeerr().apply {
            // BLOCKLISTED has no action; PENDING keeps the greyed „Angefragt“ action since 2026-12-07.
            detail = AppResult.Success(detail(920301, AvailabilityStatus.BLOCKLISTED))
            similar = listOf(movie("seerr:5", "Anderer Film", 5L))
        }
        val vm = viewModel(withSimilar)
        vm.load(920301)
        assertEquals(DetailStartFocus.FIRST_SIMILAR, vm.state.value.startFocus)

        val empty = viewModel(FakeSeerr().apply { detail = AppResult.Success(detail(920302, AvailabilityStatus.AVAILABLE)) })
        empty.load(920302)
        assertEquals(DetailStartFocus.HERO_FALLBACK, empty.state.value.startFocus)
    }

    @Test
    fun `BACK - dialog first, rows to the action, without action straight to the origin`() {
        assertEquals(DetailBackStep.CLOSE_OVERLAY, seerrDetailBackStep(dialogOpen = true, hasAction = true, focusInRows = true))
        assertEquals(DetailBackStep.TO_PRIMARY_ACTION, seerrDetailBackStep(dialogOpen = false, hasAction = true, focusInRows = true))
        assertEquals(DetailBackStep.TO_ORIGIN, seerrDetailBackStep(dialogOpen = false, hasAction = true, focusInRows = false))
        assertEquals(DetailBackStep.TO_ORIGIN, seerrDetailBackStep(dialogOpen = false, hasAction = false, focusInRows = true))
        assertEquals(DetailStartFocus.ACTION, dialogReturnFocus(hasAction = true, castCount = 3, startFocus = DetailStartFocus.ACTION))
        assertEquals(DetailStartFocus.HERO_FALLBACK, dialogReturnFocus(hasAction = false, castCount = 0, startFocus = null))
        assertEquals("seerr-movie:62", NavigationFocusStore.seerrMovieDetailKey(62))
    }

    // ---- Plex matching and routing ----

    private fun card(item: MediaItem, match: PlexMatch?) =
        DiscoverItem(item, availableInPlex = match != null, plexMatch = match)

    @Test
    fun `router - TMDB GUID opens Plex without a request`() = runBlocking {
        val media = FakeMedia()
        val plex = movie("101", "Matrix", 603)
        val route = SeerrDetailRouter().resolve(card(plex, PlexMatch(plex, PlexMatch.Confidence.TMDB_GUID, movie("seerr:603", "Matrix", 603))))
        assertEquals(SeerrRoute.Plex(plex), route)
    }

    @Test
    fun `A8 K2 router - no title year check any more, a card without match opens the Requests page, never Plex`() = runBlocking {
        val remote = movie("seerr:11252", "Psycho", 11252)
        // A Plex namesake no longer produces a match (PlexMatchTest), so the card is a plain Requests card.
        assertEquals(SeerrRoute.Seerr(remote, 11252), SeerrDetailRouter().resolve(DiscoverItem(remote, availableInPlex = false)))
        val series = remote.copy(type = MediaType.SERIES)
        assertEquals(SeerrRoute.Seerr(series, 11252), SeerrDetailRouter().resolve(DiscoverItem(series, availableInPlex = false)))
        // The card item may be a copy (availability AVAILABLE); the router opens the match item.
        val plex = movie("103", "Alien", 348)
        val c = DiscoverItem(plex.copy(availability = AvailabilityStatus.AVAILABLE), availableInPlex = true,
            plexMatch = PlexMatch(plex, PlexMatch.Confidence.TMDB_GUID, movie("seerr:348", "Alien", 348)))
        assertEquals(SeerrRoute.Plex(plex), SeerrDetailRouter().resolve(c))
    }

    @Test
    fun `router - unmatched titles stay on Seerr, series too since SE3, missing ids open nothing`() = runBlocking {
        val router = SeerrDetailRouter()
        val remote = movie("seerr:7", "Extern", 7).copy(availability = AvailabilityStatus.AVAILABLE)
        assertEquals("Seerr AVAILABLE without a match stays Seerr", SeerrRoute.Seerr(remote, 7), router.resolve(card(remote, null)))
        val series = remote.copy(type = MediaType.SERIES)
        assertEquals(SeerrRoute.Seerr(series, 7), router.resolve(card(series, null)))
        assertEquals(SeerrRoute.None, router.resolve(card(movie("seerr:x", "Ohne ID", null), null)))
    }

    @Test
    fun `similar card click goes through the router once, double clicks are ignored while it runs`() {
        val seerr = FakeSeerr().apply { detail = AppResult.Success(detail(920401, AvailabilityStatus.UNKNOWN)) }
        val vm = viewModel(seerr)
        vm.load(920401)
        val routes = mutableListOf<SeerrRoute>()
        val remote = movie("seerr:8", "Extern", 8)
        vm.openSimilar(card(remote, null)) { routes += it }
        assertEquals(listOf<SeerrRoute>(SeerrRoute.Seerr(remote, 8)), routes)
        assertTrue(seerr.requestCalls.isEmpty())
    }

    // ---- SE3: Requests series page ----

    private fun seriesDetail(tmdbId: Long, seasons: List<SeerrTvSeason>) = detail(tmdbId, AvailabilityStatus.PARTIALLY_AVAILABLE)
        .copy(type = MediaType.SERIES, title = "Serie $tmdbId", runtimeMinutes = null, seasons = seasons)

    @Test
    fun `series - selection never sends, only the confirmation sends exactly the valid seasons, rows switch in place`() {
        val seasons = listOf(
            SeerrTvSeason(0, "Specials"),
            SeerrTvSeason(1, "Staffel 1", status = AvailabilityStatus.AVAILABLE),
            SeerrTvSeason(2, "Staffel 2"),
            SeerrTvSeason(3, "Staffel 3", status = AvailabilityStatus.DELETED),
        )
        val seerr = FakeSeerr().apply {
            detail = AppResult.Success(seriesDetail(930303, seasons))
            // What Seerr reports after the request (reload after the cleared cache).
            afterRequest = seriesDetail(930303, SeerrSeasonSelectionPolicy.applyRequestedStatus(seasons, listOf(0, 2, 3), AvailabilityStatus.PENDING))
        }
        val vm = viewModel(seerr)
        vm.load(930303, MediaType.SERIES)
        val loaded = vm.state.value
        assertEquals("Staffeln anfragen", loaded.heroInfo?.requestLabel)
        assertEquals("specials last", listOf(1, 2, 3, 0), loaded.seasons.map { it.seasonNumber })

        // The hero action and the dialog request for movies do nothing on a series page.
        vm.onRequestAction()
        assertFalse(vm.state.value.showRequestDialog)
        // Toggling an available season does nothing; „Alle Staffeln“ leaves out specials.
        vm.toggleSeason(seasons[1])
        assertTrue(vm.state.value.selectedSeasons.isEmpty())
        vm.selectAllSeasons()
        assertEquals(setOf(2, 3), vm.state.value.selectedSeasons)
        vm.toggleSeason(seasons[0])
        assertEquals(setOf(0, 2, 3), vm.state.value.selectedSeasons)
        assertTrue("selecting never sends", seerr.seasonRequestCalls.isEmpty())

        vm.onRequestSelectedSeasons()
        assertTrue(vm.state.value.showRequestDialog)
        assertTrue(seerr.seasonRequestCalls.isEmpty())
        vm.onDialogConfirmed(vm.state.value.heroItem!!)
        assertEquals(listOf(930303L to listOf(0, 2, 3)), seerr.seasonRequestCalls)
        assertTrue(seerr.requestCalls.isEmpty())
        val after = vm.state.value
        assertFalse(after.showRequestDialog)
        assertTrue("selection cleared", after.selectedSeasons.isEmpty())
        assertEquals(AvailabilityStatus.PENDING, after.seasons.first { it.seasonNumber == 2 }.status)
        assertEquals(AvailabilityStatus.AVAILABLE, after.seasons.first { it.seasonNumber == 1 }.status)
    }

    @Test
    fun `series - empty selection opens no dialog and a failed request keeps the selection`() {
        val seasons = listOf(SeerrTvSeason(1, "Staffel 1"), SeerrTvSeason(2, "Staffel 2"))
        val seerr = FakeSeerr().apply {
            detail = AppResult.Success(seriesDetail(940404, seasons))
            requestResult = AppResult.Error(AppError.Network("Seerr-Server nicht erreichbar."))
        }
        val vm = viewModel(seerr)
        vm.load(940404, MediaType.SERIES)
        vm.onRequestSelectedSeasons()
        assertFalse(vm.state.value.showRequestDialog)
        vm.toggleSeason(seasons[1])
        vm.onRequestSelectedSeasons()
        vm.onDialogConfirmed(vm.state.value.heroItem!!)
        assertEquals(1, seerr.seasonRequestCalls.size)
        assertTrue(vm.state.value.requestFeedback is SeerrRequestFeedback.Error)
        assertTrue(vm.state.value.showRequestDialog)
        assertEquals(setOf(2), vm.state.value.selectedSeasons)
    }

    @Test
    fun `series - a movie seed with the same TMDB id is ignored`() {
        DetailSeedStore.put(movie("seerr:950505", "Ein Film", 950505))
        val seerr = FakeSeerr().apply { gate = CompletableDeferred() }
        val vm = viewModel(seerr)
        vm.load(950505, MediaType.SERIES)
        assertNull(vm.state.value.seed)
    }
}
