package com.plexcinema.features.browse

import com.plexcinema.core.common.AppText
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.plexcinema.domain.model.LibraryListState
import com.plexcinema.domain.model.LibraryLoadError
import com.plexcinema.domain.model.LibraryLoadPolicy
import com.plexcinema.domain.model.PlexAuthStatus
import com.plexcinema.domain.model.PlexSessionSnapshot
import com.plexcinema.domain.repository.PlexAuthRepository
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.ActorProfile
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.HeroTrendingSource
import com.plexcinema.domain.model.HomeLoadState
import com.plexcinema.domain.model.HomeReadinessStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.PlexCollection
import com.plexcinema.domain.model.PlexTrailer
import com.plexcinema.domain.model.SeriesDetail
import java.util.Locale
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.repository.SettingsRepository
import com.plexcinema.domain.usecase.ActorDetailResult
import com.plexcinema.domain.usecase.ActorDetailUseCase
import com.plexcinema.domain.usecase.DetailEnrichmentUseCase
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.domain.usecase.HomeHeroSlide
import com.plexcinema.domain.usecase.HomeHeroSliderPolicy
import com.plexcinema.domain.usecase.HomeHeroState
import com.plexcinema.domain.usecase.HomeHeroStatus
import com.plexcinema.domain.usecase.HomeHeroUseCase
import com.plexcinema.domain.usecase.PersonalRecommendationsResult
import com.plexcinema.domain.usecase.PersonalRecommendationsUseCase
import com.plexcinema.domain.usecase.RecentlyAddedPolicy
import com.plexcinema.domain.usecase.TitleLogoState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RecentlyAddedSectionState(
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val requestedLimit: Int = RecentlyAddedPolicy.INITIAL_PAGE_SIZE,
    val errorMessage: String? = null,
    val partialFailureCount: Int = 0
)

data class HomeUiState(
    val heroState: HomeHeroState = HomeHeroState(),
    val continueWatching: List<MediaItem> = emptyList(),
    val recentlyAdded: List<MediaItem> = emptyList(),
    val recentlyAddedState: RecentlyAddedSectionState = RecentlyAddedSectionState(),
    val discoverForYou: List<MediaItem> = emptyList(),
    val recommendations: PersonalRecommendationsResult = PersonalRecommendationsResult(),
    val movies: List<MediaItem> = emptyList(),
    val series: List<MediaItem> = emptyList()
)

@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val mediaRepository: MediaRepository,
    private val seerrRepository: SeerrRepository,
    private val plexAuthRepository: PlexAuthRepository,
    private val settingsRepository: SettingsRepository,
    private val detailEnrichmentUseCase: DetailEnrichmentUseCase,
    private val actorDetailUseCase: ActorDetailUseCase,
    private val homeHeroUseCase: HomeHeroUseCase,
    private val personalRecommendationsUseCase: PersonalRecommendationsUseCase
) : ViewModel() {

    val plexSession: StateFlow<PlexSessionSnapshot> = plexAuthRepository.sessionState

    /**
     * HOME-003: „Kürzlich hinzugefügt“ with verified series labels. A newly created season only reads as
     * „Neue Staffel“ when Seerr's TMDB episode count confirms it is complete; without Seerr (or after the
     * timeout) the Plex-only classification stays.
     */
    private suspend fun loadRecentlyAddedPage(
        limit: Int,
        forceRefresh: Boolean
    ): AppResult<com.plexcinema.domain.usecase.RecentlyAddedPage> =
        when (val res = mediaRepository.getRecentlyAddedPage(limit = limit, forceRefresh = forceRefresh)) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val verified = kotlinx.coroutines.withTimeoutOrNull(RECENT_SEASON_CHECK_TIMEOUT_MS) {
                    com.plexcinema.domain.usecase.RecentSeriesAdditionPolicy.verifyNewSeasons(res.data.items) { tmdbId ->
                        (seerrRepository.getTvSeasons(tmdbId) as? AppResult.Success)?.data
                            ?.filter { it.episodeCount > 0 }
                            ?.associate { it.seasonNumber to it.episodeCount }
                    }
                }
                AppResult.Success(res.data.copy(items = verified ?: res.data.items))
            }
        }

    val progressVersion: StateFlow<Long> = mediaRepository.progressVersion

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _selectedMovie = MutableStateFlow<MediaItem?>(null)
    val selectedMovie: StateFlow<MediaItem?> = _selectedMovie.asStateFlow()

    private val _selectedSeries = MutableStateFlow<SeriesDetail?>(null)
    val selectedSeries: StateFlow<SeriesDetail?> = _selectedSeries.asStateFlow()

    private val _similarItems = MutableStateFlow<List<DiscoverItem>>(emptyList())
    val similarItems: StateFlow<List<DiscoverItem>> = _similarItems.asStateFlow()

    private val _similarLoading = MutableStateFlow(false)
    val similarLoading: StateFlow<Boolean> = _similarLoading.asStateFlow()

    private val _castMembers = MutableStateFlow<List<CastMember>>(emptyList())
    val castMembers: StateFlow<List<CastMember>> = _castMembers.asStateFlow()

    private val _trailer = MutableStateFlow<PlexTrailer?>(null)
    val trailer: StateFlow<PlexTrailer?> = _trailer.asStateFlow()

    private val _trailerLoading = MutableStateFlow(false)
    val trailerLoading: StateFlow<Boolean> = _trailerLoading.asStateFlow()

    private val _trailerUnavailable = MutableStateFlow(false)
    val trailerUnavailable: StateFlow<Boolean> = _trailerUnavailable.asStateFlow()

    private val _logoState = MutableStateFlow<TitleLogoState>(TitleLogoState.Loading)
    val logoState: StateFlow<TitleLogoState> = _logoState.asStateFlow()

    private val _actorDetail = MutableStateFlow<ActorDetailResult?>(null)
    val actorDetail: StateFlow<ActorDetailResult?> = _actorDetail.asStateFlow()

    private val _actorLoading = MutableStateFlow(false)
    val actorLoading: StateFlow<Boolean> = _actorLoading.asStateFlow()

    private var enrichmentJob: Job? = null
    private var enrichedKey: String? = null
    private var actorJob: Job? = null
    private var loadedActorKey: String? = null

    private val _sectionItems = MutableStateFlow<Map<String, List<MediaItem>>>(emptyMap())
    val sectionItems: StateFlow<Map<String, List<MediaItem>>> = _sectionItems.asStateFlow()

    // B1: a failed library load is an error state, never an empty library (key = section id).
    private val _sectionErrors = MutableStateFlow<Map<String, LibraryLoadError>>(emptyMap())
    val sectionErrors: StateFlow<Map<String, LibraryLoadError>> = _sectionErrors.asStateFlow()

    // Only the latest load of a section writes its result, so an older answer cannot overwrite a newer one.
    private val sectionLoadGeneration = mutableMapOf<String, Int>()

    private val _isLoadingHome = MutableStateFlow(false)
    val isLoadingHome: StateFlow<Boolean> = _isLoadingHome.asStateFlow()

    private val _homeLoadState = MutableStateFlow(HomeLoadState())
    val homeLoadState: StateFlow<HomeLoadState> = _homeLoadState.asStateFlow()

    private val _isLoadingSection = MutableStateFlow(false)
    val isLoadingSection: StateFlow<Boolean> = _isLoadingSection.asStateFlow()

    private val _sectionCollections = MutableStateFlow<Map<String, List<PlexCollection>>>(emptyMap())
    val sectionCollections: StateFlow<Map<String, List<PlexCollection>>> = _sectionCollections.asStateFlow()

    private val _isLoadingCollections = MutableStateFlow(false)
    val isLoadingCollections: StateFlow<Boolean> = _isLoadingCollections.asStateFlow()

    private val _collectionsError = MutableStateFlow<String?>(null)
    val collectionsError: StateFlow<String?> = _collectionsError.asStateFlow()

    private val _collectionItems = MutableStateFlow<Map<String, List<MediaItem>>>(emptyMap())
    val collectionItems: StateFlow<Map<String, List<MediaItem>>> = _collectionItems.asStateFlow()

    private val _isLoadingCollectionItems = MutableStateFlow(false)
    val isLoadingCollectionItems: StateFlow<Boolean> = _isLoadingCollectionItems.asStateFlow()

    private val _collectionItemsError = MutableStateFlow<String?>(null)
    val collectionItemsError: StateFlow<String?> = _collectionItemsError.asStateFlow()

    private var homeRefreshJob: Job? = null
    private var heroLogoJob: Job? = null
    private var recentlyAddedPaginationJob: Job? = null
    private var lastRecentlyAddedRefreshMs: Long = 0L

    private data class HomeTriggerKey(
        val authStatus: PlexAuthStatus,
        val serverUrl: String?,
        val libraryIds: List<String>,
        val unpinnedLibraryIds: Set<String>,
        val progressVersion: Long,
        val heroTrendingSource: HeroTrendingSource,
        val traktClientId: String
    )

    init {
        viewModelScope.launch {
            seerrRepository.sentRequests.collect { sent ->
                _homeState.update { it.copy(recommendations = it.recommendations.withRequests(sent)) }
            }
        }
        viewModelScope.launch {
            combine(
                plexAuthRepository.sessionState,
                settingsRepository.unpinnedLibraryIds,
                mediaRepository.progressVersion,
                settingsRepository.heroTrendingSource,
                settingsRepository.traktClientId
            ) { session, unpinned, progress, heroSource, traktId ->
                HomeTriggerKey(
                    authStatus = session.authStatus,
                    serverUrl = session.activeServer?.activeBaseUrl,
                    libraryIds = session.libraries.map { it.id },
                    unpinnedLibraryIds = unpinned,
                    progressVersion = progress,
                    heroTrendingSource = heroSource,
                    traktClientId = traktId
                )
            }
                .distinctUntilChanged()
                .collect { key ->
                    if (key.authStatus == PlexAuthStatus.CONNECTED && key.serverUrl != null) {
                        refreshHomeContent()
                    } else {
                        homeRefreshJob?.cancel()
                        heroLogoJob?.cancel()
                        recentlyAddedPaginationJob?.cancel()
                        lastRecentlyAddedRefreshMs = 0L
                        _homeState.value = HomeUiState()
                        _sectionItems.value = emptyMap()
                        _sectionErrors.value = emptyMap()
                        _isLoadingHome.value = false
                        _homeLoadState.value = HomeLoadState(HomeReadinessStatus.IDLE)
                    }
                }
        }
    }

    fun refreshHomeContent() {
        homeRefreshJob?.cancel()
        recentlyAddedPaginationJob?.cancel()
        homeRefreshJob = viewModelScope.launch {
            _isLoadingHome.value = true
            _homeLoadState.value = HomeLoadState(HomeReadinessStatus.LOADING)
            val currentLimit = _homeState.value.recentlyAddedState.requestedLimit
                .coerceIn(RecentlyAddedPolicy.INITIAL_PAGE_SIZE, RecentlyAddedPolicy.MAX_HOME_ITEMS)
            _homeState.update {
                it.copy(
                    recentlyAddedState = it.recentlyAddedState.copy(
                        isLoading = true,
                        isLoadingMore = false,
                        errorMessage = null
                    )
                )
            }
            // Joe 2026-12-07: Home appears as soon as Continue Watching and Recently Added are there; the full
            // catalog (movies, series) only feeds hero and recommendations, which follow when it arrives.
            val cwDeferred = async { mediaRepository.getContinueWatching() }
            val recentDeferred = async {
                loadRecentlyAddedPage(limit = currentLimit, forceRefresh = false)
            }
            val mvDeferred = async { mediaRepository.getMovies() }
            val srDeferred = async { mediaRepository.getSeries() }
            val cwRes = cwDeferred.await()
            val recentRes = recentDeferred.await()
            // A7 (S4, F-09): a failed load keeps the last data instead of replacing it with an empty list.
            @Suppress("UNCHECKED_CAST")
            val cw = (cwRes as? AppResult.Success<List<MediaItem>>)?.data ?: _homeState.value.continueWatching
            @Suppress("UNCHECKED_CAST")
            val recentPage = (recentRes as? AppResult.Success<com.plexcinema.domain.usecase.RecentlyAddedPage>)?.data
            val recentError = (recentRes as? AppResult.Error)?.error?.message
            val recent = recentPage?.items ?: _homeState.value.recentlyAdded
            if (recentPage != null) {
                lastRecentlyAddedRefreshMs = System.currentTimeMillis()
            }
            _homeState.value = _homeState.value.copy(
                continueWatching = cw,
                recentlyAdded = recent,
                recentlyAddedState = if (recentPage != null) {
                    RecentlyAddedSectionState(
                        isLoading = false,
                        isLoadingMore = false,
                        hasMore = recentPage.hasMore,
                        requestedLimit = currentLimit,
                        errorMessage = null,
                        partialFailureCount = recentPage.partialFailureCount
                    )
                } else {
                    _homeState.value.recentlyAddedState.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = recentError
                    )
                }
            )
            val quickRowsReady = cwRes is AppResult.Success || recentRes is AppResult.Success
            if (quickRowsReady) {
                _isLoadingHome.value = false
                _homeLoadState.value = HomeLoadState(HomeReadinessStatus.READY)
            }

            // Joe 2026-12-07: the hero starts now – its trending requests (Seerr/TMDB) run while the catalog is still
            // loading; it waits for the catalog only for the Plex match.
            val heroSource = runCatching { settingsRepository.heroTrendingSource.first() }
                .getOrDefault(HeroTrendingSource.AUTO)
            val traktId = runCatching { settingsRepository.traktClientId.first() }
                .getOrDefault("")
            val heroDeferred = async {
                runCatching {
                    homeHeroUseCase(
                        preloadedRecentlyAdded = recent,
                        catalogProvider = {
                            @Suppress("UNCHECKED_CAST")
                            com.plexcinema.domain.usecase.PlexCatalog.from(
                                mvDeferred.await() as AppResult<List<MediaItem>>,
                                srDeferred.await() as AppResult<List<MediaItem>>
                            )
                        },
                        heroTrendingSource = heroSource,
                        traktClientId = traktId
                    )
                }.getOrNull()
            }

            val mvRes = mvDeferred.await()
            val srRes = srDeferred.await()
            @Suppress("UNCHECKED_CAST")
            val mv = (mvRes as? AppResult.Success<List<MediaItem>>)?.data ?: _homeState.value.movies
            @Suppress("UNCHECKED_CAST")
            val sr = (srRes as? AppResult.Success<List<MediaItem>>)?.data ?: _homeState.value.series
            // A7 (S4): hero and recommendations get the catalog result, never kept or empty lists as complete.
            @Suppress("UNCHECKED_CAST")
            val catalog = com.plexcinema.domain.usecase.PlexCatalog.from(
                mvRes as AppResult<List<MediaItem>>,
                srRes as AppResult<List<MediaItem>>
            )
            val previousHero = _homeState.value.heroState
            _homeState.update { it.copy(movies = mv, series = sr) }
            if (!quickRowsReady) {
                val criticalResults = listOf(cwRes, recentRes, mvRes)
                val anyCriticalSuccess = criticalResults.any { it is AppResult.Success }
                val firstError = criticalResults.filterIsInstance<AppResult.Error>().firstOrNull()?.error?.message
                _isLoadingHome.value = false
                _homeLoadState.value = if (anyCriticalSuccess) {
                    HomeLoadState(HomeReadinessStatus.READY)
                } else {
                    HomeLoadState(
                        status = HomeReadinessStatus.ERROR,
                        errorMessage = firstError ?: AppText.pick("Plex Media Server nicht erreichbar.", "Plex Media Server unreachable.")
                    )
                }
            }

            // Hero Slider & Discover-Reihe asynchron aktualisieren, ohne Home-Readiness zu blockieren
            val resolvedHero = heroDeferred.await()

            if (resolvedHero != null && resolvedHero.slides.isNotEmpty()) {
                val lang = preferredLanguage()
                val slidesWithLogoState = resolvedHero.slides.map { slide ->
                    val peeked = detailEnrichmentUseCase.peekLogoState(slide.item, lang)
                    val updatedItem = if (peeked is TitleLogoState.Available && slide.item.logoUrl.isNullOrBlank()) {
                        slide.item.copy(logoUrl = peeked.url)
                    } else {
                        slide.item
                    }
                    slide.copy(item = updatedItem, logoState = peeked)
                }
                val restoredIndex = HomeHeroSliderPolicy.resolveRestoredIndex(
                    previousSlideId = previousHero.activeSlide?.id,
                    previousIndex = previousHero.activeIndex,
                    newSlides = slidesWithLogoState
                )
                _homeState.update {
                    it.copy(
                        heroState = resolvedHero.copy(
                            slides = slidesWithLogoState,
                            activeIndex = restoredIndex
                        )
                    )
                }
                enrichHeroLogos(slidesWithLogoState)
            } else if (previousHero.status == HomeHeroStatus.READY && previousHero.slides.isNotEmpty()) {
                // Keep cached hero slides on transient failure
                _homeState.update { it.copy(heroState = previousHero) }
            } else {
                _homeState.update {
                    it.copy(heroState = HomeHeroState(status = HomeHeroStatus.EMPTY))
                }
            }

            val heroIds = _homeState.value.heroState.slides.mapTo(mutableSetOf()) { it.item.id }
            val previousRecs = _homeState.value.recommendations
            val resolvedRecs = runCatching {
                personalRecommendationsUseCase(
                    preloadedCatalog = catalog,
                    preloadedContinueWatching = cw,
                    excludeHeroIds = heroIds
                )
            }.getOrNull()
            if (resolvedRecs != null && (resolvedRecs.hasAnyItems || !previousRecs.hasAnyItems)) {
                // The use case may answer from its cache, which predates a request.
                _homeState.update { it.copy(recommendations = resolvedRecs.withRequests(seerrRepository.sentRequests.value)) }
            }
        }
    }

    fun selectHeroSlide(index: Int) {
        _homeState.update { current ->
            val count = current.heroState.slides.size
            if (count == 0) current
            else current.copy(heroState = current.heroState.copy(activeIndex = index.coerceIn(0, count - 1)))
        }
    }

    fun loadMoreRecentlyAdded() {
        val currentState = _homeState.value.recentlyAddedState
        if (recentlyAddedPaginationJob?.isActive == true ||
            currentState.isLoading ||
            currentState.isLoadingMore ||
            !currentState.hasMore ||
            currentState.requestedLimit >= RecentlyAddedPolicy.MAX_HOME_ITEMS
        ) {
            return
        }
        val nextLimit = RecentlyAddedPolicy.nextWindowSize(currentState.requestedLimit)
        recentlyAddedPaginationJob = viewModelScope.launch {
            _homeState.update {
                it.copy(recentlyAddedState = it.recentlyAddedState.copy(isLoadingMore = true, errorMessage = null))
            }
            when (val res = loadRecentlyAddedPage(limit = nextLimit, forceRefresh = false)) {
                is AppResult.Success -> {
                    lastRecentlyAddedRefreshMs = System.currentTimeMillis()
                    _homeState.update {
                        it.copy(
                            recentlyAdded = res.data.items,
                            recentlyAddedState = it.recentlyAddedState.copy(
                                isLoading = false,
                                isLoadingMore = false,
                                hasMore = res.data.hasMore,
                                requestedLimit = nextLimit,
                                errorMessage = null,
                                partialFailureCount = res.data.partialFailureCount
                            )
                        )
                    }
                }
                is AppResult.Error -> {
                    _homeState.update {
                        it.copy(
                            recentlyAddedState = it.recentlyAddedState.copy(
                                isLoadingMore = false,
                                errorMessage = res.error.message
                            )
                        )
                    }
                }
            }
        }
    }

    fun retryRecentlyAdded() {
        recentlyAddedPaginationJob?.cancel()
        val targetLimit = _homeState.value.recentlyAddedState.requestedLimit
            .coerceIn(RecentlyAddedPolicy.INITIAL_PAGE_SIZE, RecentlyAddedPolicy.MAX_HOME_ITEMS)
        recentlyAddedPaginationJob = viewModelScope.launch {
            _homeState.update {
                it.copy(
                    recentlyAddedState = it.recentlyAddedState.copy(
                        isLoading = true,
                        isLoadingMore = false,
                        errorMessage = null
                    )
                )
            }
            when (val res = loadRecentlyAddedPage(limit = targetLimit, forceRefresh = true)) {
                is AppResult.Success -> {
                    lastRecentlyAddedRefreshMs = System.currentTimeMillis()
                    _homeState.update {
                        it.copy(
                            recentlyAdded = res.data.items,
                            recentlyAddedState = RecentlyAddedSectionState(
                                isLoading = false,
                                isLoadingMore = false,
                                hasMore = res.data.hasMore,
                                requestedLimit = targetLimit,
                                errorMessage = null,
                                partialFailureCount = res.data.partialFailureCount
                            )
                        )
                    }
                }
                is AppResult.Error -> {
                    _homeState.update {
                        it.copy(
                            recentlyAddedState = it.recentlyAddedState.copy(
                                isLoading = false,
                                isLoadingMore = false,
                                errorMessage = res.error.message
                            )
                        )
                    }
                }
            }
        }
    }

    fun refreshRecentlyAddedIfStale(ttlMs: Long = 60_000L) {
        if (plexAuthRepository.sessionState.value.authStatus != PlexAuthStatus.CONNECTED) return
        if (_isLoadingHome.value || recentlyAddedPaginationJob?.isActive == true) return
        if (lastRecentlyAddedRefreshMs <= 0L) return
        if (System.currentTimeMillis() - lastRecentlyAddedRefreshMs < ttlMs) return

        val targetLimit = _homeState.value.recentlyAddedState.requestedLimit
            .coerceIn(RecentlyAddedPolicy.INITIAL_PAGE_SIZE, RecentlyAddedPolicy.MAX_HOME_ITEMS)
        recentlyAddedPaginationJob = viewModelScope.launch {
            when (val res = loadRecentlyAddedPage(limit = targetLimit, forceRefresh = false)) {
                is AppResult.Success -> {
                    lastRecentlyAddedRefreshMs = System.currentTimeMillis()
                    _homeState.update { current ->
                        val unchanged = current.recentlyAdded == res.data.items &&
                            current.recentlyAddedState.hasMore == res.data.hasMore &&
                            current.recentlyAddedState.errorMessage == null
                        if (unchanged) {
                            current
                        } else {
                            current.copy(
                                recentlyAdded = res.data.items,
                                recentlyAddedState = current.recentlyAddedState.copy(
                                    isLoading = false,
                                    isLoadingMore = false,
                                    hasMore = res.data.hasMore,
                                    errorMessage = null,
                                    partialFailureCount = res.data.partialFailureCount
                                )
                            )
                        }
                    }
                }
                is AppResult.Error -> {
                    // Bei stiller Hintergrund-Aktualisierung bestehende Einträge erhalten, keinen Fokus-/Scroll-Sprung auslösen
                }
            }
        }
    }

    fun nextHeroSlide() {
        _homeState.update { current ->
            val hero = current.heroState
            if (hero.slides.size <= 1) current
            else current.copy(
                heroState = hero.copy(
                    activeIndex = HomeHeroSliderPolicy.nextIndex(hero.activeIndex, hero.slides.size)
                )
            )
        }
    }

    fun previousHeroSlide() {
        _homeState.update { current ->
            val hero = current.heroState
            if (hero.slides.size <= 1) current
            else current.copy(
                heroState = hero.copy(
                    activeIndex = HomeHeroSliderPolicy.previousIndex(hero.activeIndex, hero.slides.size)
                )
            )
        }
    }

    /** B1: loads (or reloads, e.g. „Erneut versuchen“) one library; see [LibraryLoadPolicy]. */
    fun loadSection(sectionId: String) {
        val generation = (sectionLoadGeneration[sectionId] ?: 0) + 1
        sectionLoadGeneration[sectionId] = generation
        viewModelScope.launch {
            _isLoadingSection.value = true
            val res = mediaRepository.getLibrarySectionItems(sectionId)
            if (sectionLoadGeneration[sectionId] == generation) {
                val next = LibraryLoadPolicy.apply(LibraryListState(_sectionItems.value, _sectionErrors.value), sectionId, res)
                _sectionItems.value = next.items
                _sectionErrors.value = next.errors
            }
            _isLoadingSection.value = false
        }
    }

    // Library home: Plex „Weiterschauen“, filtered per library on screen; null until the first answer.
    private val _continueWatching = MutableStateFlow<List<MediaItem>?>(null)
    val continueWatching: StateFlow<List<MediaItem>?> = _continueWatching.asStateFlow()

    /** Seed of the random library-home picks: stable while this screen lives, new on the next visit. */
    val libraryHomeSeed: Long = System.nanoTime()

    private val heroTrailerKeys = mutableMapOf<String, String?>()

    /** Library hero: rating key of the movie's best Plex trailer, null without one (cached per movie). */
    suspend fun heroTrailerKey(item: MediaItem): String? {
        val key = item.playableRatingKey ?: item.id
        if (key in heroTrailerKeys) return heroTrailerKeys[key]
        val extras = (mediaRepository.getExtras(key) as? AppResult.Success)?.data ?: return null
        return com.plexcinema.domain.usecase.PlexTrailerSelector.selectBest(extras, preferredLanguage())
            ?.extra?.ratingKey?.takeIf { it.isNotBlank() }
            .also { heroTrailerKeys[key] = it }
    }

    /** Library hero: the title logo like Home's hero (Plex/TMDB logo, else the title as text). */
    suspend fun heroLogoState(item: MediaItem): TitleLogoState =
        runCatching { detailEnrichmentUseCase.resolveLogoState(item, preferredLanguage()) }.getOrDefault(TitleLogoState.Unavailable)

    fun loadContinueWatching() {
        viewModelScope.launch {
            (mediaRepository.getContinueWatching() as? AppResult.Success)?.let { _continueWatching.value = it.data }
        }
    }

    fun loadSectionCollections(sectionId: String) {
        viewModelScope.launch {
            _isLoadingCollections.value = true
            _collectionsError.value = null
            val res = mediaRepository.getLibraryCollections(sectionId)
            // B1: on an error the earlier list of this section is dropped, the error state shows instead.
            _sectionCollections.value = LibraryLoadPolicy.apply(LibraryListState(_sectionCollections.value), sectionId, res).items
            if (res is AppResult.Error) _collectionsError.value = res.error.message
            _isLoadingCollections.value = false
        }
    }

    fun loadCollectionItems(collectionId: String) {
        viewModelScope.launch {
            _isLoadingCollectionItems.value = true
            _collectionItemsError.value = null
            val res = mediaRepository.getCollectionItems(collectionId)
            _collectionItems.value = LibraryLoadPolicy.apply(LibraryListState(_collectionItems.value), collectionId, res).items
            if (res is AppResult.Error) _collectionItemsError.value = res.error.message
            _isLoadingCollectionItems.value = false
        }
    }

    fun loadMovie(id: String) {
        viewModelScope.launch {
            val movie = (mediaRepository.getMovieDetail(id) as? AppResult.Success)?.data
            _selectedMovie.value = movie
            if (movie != null) {
                enrichDetail(movie)
            }
        }
    }

    fun loadSeries(id: String) {
        viewModelScope.launch {
            val detail = (mediaRepository.getSeriesDetail(id) as? AppResult.Success)?.data
            _selectedSeries.value = detail
            if (detail != null) {
                enrichDetail(detail.item)
            }
        }
    }

    fun loadActor(
        actorName: String,
        tmdbPersonId: Long?,
        fallbackProfileUrl: String?
    ) {
        val key = "${actorName.trim().lowercase()}:${tmdbPersonId ?: ""}"
        if (loadedActorKey == key && _actorDetail.value != null) return
        loadedActorKey = key
        actorJob?.cancel()
        _actorDetail.value = ActorDetailResult(
            profile = ActorProfile(
                name = actorName,
                tmdbPersonId = tmdbPersonId,
                profileUrl = fallbackProfileUrl
            )
        )
        _actorLoading.value = true
        val existingBio = _actorDetail.value?.takeIf { loadedActorKey == key }?.profile?.biography
        actorJob = viewModelScope.launch {
            _actorDetail.value = actorDetailUseCase.load(
                actorName = actorName,
                tmdbPersonId = tmdbPersonId,
                fallbackProfileUrl = fallbackProfileUrl,
                preferredLanguage = preferredLanguage(),
                existingBiography = existingBio
            )
            _actorLoading.value = false
        }
    }

    private fun preferredLanguage(): String =
        Locale.getDefault().language.lowercase().takeIf { it in setOf("de", "en") } ?: "de"

    private fun enrichHeroLogos(slides: List<HomeHeroSlide>) {
        heroLogoJob?.cancel()
        val pending = slides.filter { it.logoState is TitleLogoState.Loading }
        if (pending.isEmpty()) return
        val lang = preferredLanguage()
        heroLogoJob = viewModelScope.launch {
            pending.forEach { slide ->
                launch {
                    val resolvedState = runCatching {
                        detailEnrichmentUseCase.resolveLogoState(slide.item, lang)
                    }.getOrDefault(TitleLogoState.Unavailable)
                    _homeState.update { current ->
                        val updatedSlides = current.heroState.slides.map { s ->
                            if (s.id == slide.id) {
                                val updatedItem = if (resolvedState is TitleLogoState.Available) {
                                    s.item.copy(logoUrl = resolvedState.url)
                                } else {
                                    s.item
                                }
                                s.copy(item = updatedItem, logoState = resolvedState)
                            } else {
                                s
                            }
                        }
                        current.copy(heroState = current.heroState.copy(slides = updatedSlides))
                    }
                }
            }
        }
    }

    private fun enrichDetail(item: MediaItem) {
        val key = "${item.type}:${item.id}"
        if (enrichedKey == key) return
        enrichedKey = key
        enrichmentJob?.cancel()
        _castMembers.value = if (item.castMembers.isNotEmpty()) {
            item.castMembers
        } else {
            item.cast.map { CastMember(name = it) }
        }
        _similarItems.value = emptyList()
        _similarLoading.value = true
        _trailer.value = null
        _trailerLoading.value = true
        _trailerUnavailable.value = false
        val lang = preferredLanguage()
        val initialLogoState = detailEnrichmentUseCase.peekLogoState(item, lang)
        _logoState.value = initialLogoState
        enrichmentJob = viewModelScope.launch {
            launch { _castMembers.value = detailEnrichmentUseCase.loadCast(item) }
            if (initialLogoState is TitleLogoState.Loading) {
                launch {
                    _logoState.value = detailEnrichmentUseCase.resolveLogoState(item, lang)
                }
            }
            launch {
                _similarItems.value = detailEnrichmentUseCase.loadSimilar(item)
                _similarLoading.value = false
            }
            launch {
                val loadedTrailer = detailEnrichmentUseCase.loadTrailer(item, lang)
                _trailer.value = loadedTrailer
                _trailerLoading.value = false
                _trailerUnavailable.value = loadedTrailer == null
            }
        }
    }
}

/** HOME-003: upper bound for the Seerr season check before „Kürzlich hinzugefügt“ shows. */
private const val RECENT_SEASON_CHECK_TIMEOUT_MS = 2_500L

/** The hero still waits for the catalog while Home already shows its quick rows (Joe 2026-12-07). */
internal fun homeHeroPending(state: HomeUiState): Boolean =
    state.heroState.status == HomeHeroStatus.LOADING &&
        state.heroState.slides.isEmpty() &&
        (state.continueWatching.isNotEmpty() || state.recentlyAdded.isNotEmpty())
