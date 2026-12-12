package com.plexcinema.features.discover

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.SeerrConnectionSnapshot
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.usecase.DiscoverFeedUseCase
import com.plexcinema.domain.usecase.PlexCatalogLoader
import com.plexcinema.domain.usecase.RequestsTitleLogoResolver
import com.plexcinema.domain.usecase.UnifiedSearchUseCase
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A9 (H6, F-12, Bericht 10 §18.3): a failed search replaces the result, old hits never stay on screen. */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchStaleResultTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun movie(id: String, title: String, tmdb: Long) = MediaItem(
        id = id, title = title, year = 2020, type = MediaType.MOVIE, overview = "", runtimeMinutes = null,
        externalIds = ExternalIds(tmdbId = tmdb)
    )

    /** Plex search answers from [plexSearch]; null means the Plex search fails (E-S-5). */
    private class Sources(var plexSearch: List<MediaItem>?) {
        val progress = MutableStateFlow(0L)
        val connection = MutableStateFlow(SeerrConnectionSnapshot())
        val media: MediaRepository = Proxy.newProxyInstance(MediaRepository::class.java.classLoader, arrayOf(MediaRepository::class.java)) { _, m, _ ->
            when (m.name) {
                "getProgressVersion" -> progress
                "searchLocal" -> plexSearch?.let { AppResult.Success(it) } ?: AppResult.Error(AppError.Network("Plex nicht erreichbar"))
                "getPinnedVideoSectionIds" -> AppResult.Success(emptySet<String>())
                "toString" -> "FakeMedia"
                "hashCode" -> 0
                "equals" -> false
                else -> AppResult.Success(emptyList<MediaItem>())
            }
        } as MediaRepository
        val seerr: SeerrRepository = Proxy.newProxyInstance(SeerrRepository::class.java.classLoader, arrayOf(SeerrRepository::class.java)) { _, m, _ ->
            when (m.name) {
                "getConnection" -> connection
                "toString" -> "FakeSeerr"
                "hashCode" -> 0
                "equals" -> false
                else -> AppResult.Success(emptyList<MediaItem>())
            }
        } as SeerrRepository
    }

    private fun viewModel(s: Sources) = DiscoverViewModel(
        unifiedSearchUseCase = UnifiedSearchUseCase(s.media, s.seerr),
        discoverFeedUseCase = DiscoverFeedUseCase(s.media, s.seerr),
        seerrRepository = s.seerr,
        mediaRepository = s.media,
        requestCoordinator = SeerrRequestCoordinator(s.seerr, PlexCatalogLoader(s.media)),
        requestsLogoResolver = RequestsTitleLogoResolver(
            s.seerr,
            Proxy.newProxyInstance(
                com.plexcinema.domain.repository.ExternalTrendingRepository::class.java.classLoader,
                arrayOf(com.plexcinema.domain.repository.ExternalTrendingRepository::class.java)
            ) { _, _, _ -> AppResult.Success(emptyList<MediaItem>()) } as com.plexcinema.domain.repository.ExternalTrendingRepository
        )
    )

    @Test
    fun `H6 - an error after a successful search clears the old hits and shows the error`() = runTest(dispatcher) {
        val sources = Sources(plexSearch = listOf(movie("plex-1", "Matrix", 603)))
        val vm = viewModel(sources)
        vm.updateQuery("matrix")
        advanceUntilIdle()
        assertEquals(listOf("plex-1"), vm.searchResult.value.combinedMatches.map { it.item.id })
        assertNull(vm.searchError.value)

        sources.plexSearch = null
        vm.updateQuery("matrix reloaded")
        advanceUntilIdle()
        assertTrue("no stale hits after an error", vm.searchResult.value.combinedMatches.isEmpty())
        assertEquals("Plex nicht erreichbar", vm.searchError.value)

        // Recovery: the next successful query shows its own hits and no error.
        sources.plexSearch = listOf(movie("plex-2", "Matrix Reloaded", 604))
        vm.updateQuery("matrix reloaded 2")
        advanceUntilIdle()
        assertEquals(listOf("plex-2"), vm.searchResult.value.combinedMatches.map { it.item.id })
        assertNull(vm.searchError.value)
    }
}
