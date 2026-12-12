package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.SeerrConnectionSnapshot
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.model.SeriesDetail
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogoResolutionTest {

    private class FakeMediaRepository(
        private val clearLogoResult: AppResult<String?> = AppResult.Success(null),
        private val cachedState: TitleLogoState? = null,
        private val delayMs: Long = 0L
    ) : MediaRepository {
        var clearLogoCalls = 0
        var lastRequestedRatingKey: String? = null
        var lastRequestedLanguage: String? = null
        override val progressVersion: StateFlow<Long> = MutableStateFlow(0L)
        override suspend fun getContinueWatching(): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getRecentlyAdded(): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getCuratedCollection(): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getLibrarySectionItems(sectionId: String): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getMovies(): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getSeries(): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getMovieDetail(id: String): AppResult<MediaItem> = AppResult.Error(AppError.NotFound("none"))
        override suspend fun getSeriesDetail(id: String): AppResult<SeriesDetail> = AppResult.Error(AppError.NotFound("none"))
        override suspend fun searchLocal(query: String): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override fun getCachedClearLogoState(ratingKey: String, preferredLanguage: String): TitleLogoState? = cachedState
        override suspend fun resolveClearLogo(ratingKey: String, preferredLanguage: String): AppResult<String?> {
            clearLogoCalls++
            lastRequestedRatingKey = ratingKey
            lastRequestedLanguage = preferredLanguage
            if (delayMs > 0L) kotlinx.coroutines.delay(delayMs)
            return clearLogoResult
        }
    }

    private class FakeSeerrRepository(
        private val logoResult: AppResult<String?> = AppResult.Success(null)
    ) : SeerrRepository {
        var logoCalls = 0
        override val connection: StateFlow<SeerrConnectionSnapshot> = MutableStateFlow(SeerrConnectionSnapshot())
        override suspend fun configureEndpoint(endpoint: String?): AppResult<SeerrConnectionSnapshot> = AppResult.Success(connection.value)
        override suspend fun testConnection(): AppResult<SeerrConnectionSnapshot> = AppResult.Success(connection.value)
        override suspend fun connectWithPlex(): AppResult<SeerrConnectionSnapshot> = AppResult.Success(connection.value)
        override suspend fun disconnect(): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun getDiscoverTrending(): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getRequests(): AppResult<List<SeerrRequest>> = AppResult.Success(emptyList())
        override suspend fun searchDiscovery(query: String): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun requestMedia(tmdbId: Long, mediaType: MediaType, is4k: Boolean): AppResult<AvailabilityStatus> =
            AppResult.Success(AvailabilityStatus.AVAILABLE)

        override suspend fun getMediaLogo(
            tmdbId: Long,
            mediaType: MediaType,
            preferredLanguage: String
        ): AppResult<String?> {
            logoCalls++
            return logoResult
        }
    }

    private fun sampleItem(
        id: String = "14079",
        logoUrl: String?,
        tmdbId: Long? = 299534L,
        type: MediaType = MediaType.MOVIE
    ) = MediaItem(
        id = id,
        title = "Avengers: Endgame",
        year = 2019,
        type = type,
        overview = "Overview",
        runtimeMinutes = 181,
        externalIds = ExternalIds(tmdbId = tmdbId),
        logoUrl = logoUrl
    )

    @Test
    fun `plex Metadata Image clearLogo wins without extra clearLogos or Seerr call`() = runBlocking {
        val media = FakeMediaRepository(AppResult.Success("https://metadata-static.plex.tv/candidate.png"))
        val seerr = FakeSeerrRepository(AppResult.Success("https://image.tmdb.org/t/p/original/unused.png"))
        val useCase = DetailEnrichmentUseCase(media, seerr)

        val resolved = useCase.loadLogo(sampleItem(logoUrl = "https://pms/plex-logo.png"), "de")

        assertEquals("https://pms/plex-logo.png", resolved)
        assertEquals(0, media.clearLogoCalls)
        assertEquals(0, seerr.logoCalls)
    }

    @Test
    fun `falls back to Plex clearLogos endpoint when Metadata Image clearLogo is absent without calling Seerr`() = runBlocking {
        val media = FakeMediaRepository(AppResult.Success("https://metadata-static.plex.tv/6/683a142553/logo.png"))
        val seerr = FakeSeerrRepository(AppResult.Success("https://image.tmdb.org/t/p/original/unused.png"))
        val useCase = DetailEnrichmentUseCase(media, seerr)

        val resolved = useCase.loadLogo(sampleItem(id = "14079", logoUrl = null, type = MediaType.SERIES), "de")

        assertEquals("https://metadata-static.plex.tv/6/683a142553/logo.png", resolved)
        assertEquals(1, media.clearLogoCalls)
        assertEquals("14079", media.lastRequestedRatingKey)
        assertEquals("de", media.lastRequestedLanguage)
        assertEquals(0, seerr.logoCalls)
    }

    @Test
    fun `returns null for text fallback when clearLogos fails, returns null, or item is non-Plex remote`() = runBlocking {
        val errorMedia = FakeMediaRepository(AppResult.Error(AppError.Network("timeout")))
        val seerr = FakeSeerrRepository()
        val useCase = DetailEnrichmentUseCase(errorMedia, seerr)

        assertNull(useCase.loadLogo(sampleItem(id = "14079", logoUrl = null), "de"))
        assertNull(useCase.loadLogo(sampleItem(id = "seerr:movie:299534", logoUrl = null), "de"))
        assertEquals(1, errorMedia.clearLogoCalls)
        assertEquals(0, seerr.logoCalls)
    }

    @Test
    fun `LogoSelector prioritizes selected, then de over en over neutral over other, and deterministic tie-breaker`() {
        val candidates = listOf(
            LogoCandidate(url = "https://metadata-static.plex.tv/bad.png", language = "de", aspectRatio = 0.2f),
            LogoCandidate(url = "https://metadata-static.plex.tv/fr.png", language = "fr", width = 800, height = 200),
            LogoCandidate(url = "https://metadata-static.plex.tv/neutral-b.png", language = null, width = 800, height = 200),
            LogoCandidate(url = "https://metadata-static.plex.tv/neutral-a.png", language = null, width = 800, height = 200),
            LogoCandidate(url = "https://metadata-static.plex.tv/en.png", language = "en", width = 800, height = 200),
            LogoCandidate(url = "https://metadata-static.plex.tv/de.png", language = "de", width = 600, height = 150)
        )
        // German > English > language-neutral > other language
        assertEquals("https://metadata-static.plex.tv/de.png", LogoSelector.selectBest(candidates, "de"))
        assertEquals("https://metadata-static.plex.tv/en.png", LogoSelector.selectBest(candidates.filter { it.language != "de" }, "de"))
        // Deterministic tie-breaker among equal neutral candidates
        assertEquals(
            "https://metadata-static.plex.tv/neutral-a.png",
            LogoSelector.selectBest(candidates.filter { it.language == null || it.language == "fr" }, "de")
        )
        // Explicit PMS selected=True wins
        val withSelected = candidates + LogoCandidate(
            url = "https://metadata-static.plex.tv/selected.png",
            language = null,
            selected = true
        )
        assertEquals("https://metadata-static.plex.tv/selected.png", LogoSelector.selectBest(withSelected, "de"))
        // Full-res beats preview thumb when otherwise equal
        val fullVsThumb = listOf(
            LogoCandidate(url = "https://assets.fanart.tv/preview/a.png", isPreviewThumb = true),
            LogoCandidate(url = "https://metadata-static.plex.tv/z.png", isPreviewThumb = false)
        )
        assertEquals("https://metadata-static.plex.tv/z.png", LogoSelector.selectBest(fullVsThumb, "de"))
        // No usable candidates -> null (text fallback)
        assertNull(LogoSelector.selectBest(listOf(LogoCandidate(url = "https://x/bad.png", aspectRatio = 0.3f)), "de"))
        assertNull(LogoSelector.selectBest(emptyList(), "de"))
    }

    @Test
    fun `UX-008 warm positive cache renders Available immediately without extra network call`() = runBlocking {
        val media = FakeMediaRepository(
            clearLogoResult = AppResult.Success("https://metadata-static.plex.tv/should-not-fetch.png"),
            cachedState = TitleLogoState.Available("https://metadata-static.plex.tv/cached.png")
        )
        val useCase = DetailEnrichmentUseCase(media, FakeSeerrRepository())
        val item = sampleItem(logoUrl = null)

        assertEquals(TitleLogoState.Available("https://metadata-static.plex.tv/cached.png"), useCase.peekLogoState(item, "de"))
        assertEquals(TitleLogoState.Available("https://metadata-static.plex.tv/cached.png"), useCase.resolveLogoState(item, "de"))
        assertEquals(0, media.clearLogoCalls)
    }

    @Test
    fun `UX-008 warm negative cache renders Unavailable immediately without Loading delay or network call`() = runBlocking {
        val media = FakeMediaRepository(cachedState = TitleLogoState.Unavailable)
        val useCase = DetailEnrichmentUseCase(media, FakeSeerrRepository())
        val item = sampleItem(logoUrl = null)

        assertEquals(TitleLogoState.Unavailable, useCase.peekLogoState(item, "de"))
        assertEquals(TitleLogoState.Unavailable, useCase.resolveLogoState(item, "de"))
        assertEquals(0, media.clearLogoCalls)
    }

    @Test
    fun `UX-008 cold cache starts in Loading without premature fallback and transitions to Available or Unavailable`() = runBlocking {
        val foundMedia = FakeMediaRepository(
            clearLogoResult = AppResult.Success("https://metadata-static.plex.tv/found.png"),
            cachedState = null
        )
        val foundUseCase = DetailEnrichmentUseCase(foundMedia, FakeSeerrRepository())
        val item = sampleItem(logoUrl = null)

        assertEquals(TitleLogoState.Loading, foundUseCase.peekLogoState(item, "de"))
        assertEquals(TitleLogoState.Available("https://metadata-static.plex.tv/found.png"), foundUseCase.resolveLogoState(item, "de"))
        assertEquals(1, foundMedia.clearLogoCalls)

        val missingMedia = FakeMediaRepository(clearLogoResult = AppResult.Success(null), cachedState = null)
        val missingUseCase = DetailEnrichmentUseCase(missingMedia, FakeSeerrRepository())
        assertEquals(TitleLogoState.Loading, missingUseCase.peekLogoState(item, "de"))
        assertEquals(TitleLogoState.Unavailable, missingUseCase.resolveLogoState(item, "de"))
    }

    @Test
    fun `UX-008 network error and timeout cleanly resolve to Unavailable without infinite Loading`() = runBlocking {
        val errMedia = FakeMediaRepository(clearLogoResult = AppResult.Error(AppError.Network("offline")), cachedState = null)
        val errUseCase = DetailEnrichmentUseCase(errMedia, FakeSeerrRepository())
        assertEquals(TitleLogoState.Unavailable, errUseCase.resolveLogoState(sampleItem(logoUrl = null), "de"))

        val slowMedia = FakeMediaRepository(
            clearLogoResult = AppResult.Success("https://metadata-static.plex.tv/late.png"),
            cachedState = null,
            delayMs = 500L
        )
        val slowUseCase = DetailEnrichmentUseCase(slowMedia, FakeSeerrRepository())
        assertEquals(
            TitleLogoState.Unavailable,
            slowUseCase.resolveLogoState(sampleItem(logoUrl = null), "de", timeoutMs = 50L)
        )
    }

    private class FakeExternal(private val logo: String?) : com.plexcinema.domain.repository.ExternalTrendingRepository {
        var calls = 0
        override suspend fun getPlexDiscoverTrending(): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getTraktTrending(clientId: String): AppResult<List<MediaItem>> = AppResult.Success(emptyList())
        override suspend fun getPlexOnlineClearLogo(tmdbId: Long, type: MediaType): AppResult<String?> {
            calls++
            return AppResult.Success(logo)
        }
    }

    @Test
    fun `Requests logo - Seerr first, then Plex online, else none`() = runBlocking {
        val plex = FakeExternal("https://metadata-static.plex.tv/l.png")
        assertEquals(
            "https://tmdb/l.png",
            RequestsTitleLogoResolver(FakeSeerrRepository(AppResult.Success("https://tmdb/l.png")), plex).resolve(1L, MediaType.MOVIE)
        )
        assertEquals("Plex is not asked when Seerr has a logo", 0, plex.calls)
        assertEquals(
            "https://metadata-static.plex.tv/l.png",
            RequestsTitleLogoResolver(FakeSeerrRepository(AppResult.Error(AppError.Network("down"))), plex).resolve(1L, MediaType.SERIES)
        )
        assertNull(RequestsTitleLogoResolver(FakeSeerrRepository(), FakeExternal("  ")).resolve(1L, MediaType.MOVIE))
        assertNull(RequestsTitleLogoResolver(FakeSeerrRepository(), plex).resolve(0L, MediaType.MOVIE))
    }
}
