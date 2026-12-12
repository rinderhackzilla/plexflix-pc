package com.plexcinema.features.discover

import com.plexcinema.core.common.AppText
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.plexcinema.core.common.AppResult
import kotlinx.coroutines.flow.update
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaFocusButton
import com.plexcinema.core.designsystem.components.CinemaMediaRow
import com.plexcinema.core.designsystem.components.CinemaPosterGeometry
import com.plexcinema.core.designsystem.components.VelvetStateNoticeCard
import com.plexcinema.core.designsystem.components.VelvetStateStatusLine
import com.plexcinema.core.designsystem.components.VelvetStateVariant
import com.plexcinema.core.designsystem.components.VelvetHeroSlider
import com.plexcinema.core.designsystem.environment.ChromaticEnvironmentDefaults
import com.plexcinema.core.designsystem.environment.ChromaticHeroBackdrop
import com.plexcinema.core.designsystem.environment.LocalEnvironmentHost
import com.plexcinema.core.designsystem.environment.RouteEnvironments
import com.plexcinema.core.designsystem.theme.ManropeFontFamily
import com.plexcinema.core.designsystem.navigation.ContextualMenuRequest
import com.plexcinema.core.designsystem.navigation.LocalContextualMenuFocusBridge
import com.plexcinema.core.designsystem.navigation.LocalContextualMenuLauncher
import com.plexcinema.core.designsystem.navigation.LocalNavigationFocusStore
import com.plexcinema.core.designsystem.navigation.requestFocusSafely
import com.plexcinema.core.designsystem.navigation.scrollMinimalIfNeeded
import com.plexcinema.domain.model.ContextualFocusFallbackPolicy
import com.plexcinema.domain.model.FocusFallbackTarget
import com.plexcinema.domain.model.FocusableSectionSnapshot
import com.plexcinema.domain.model.NavigationFocusContext
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.usecase.ContextualActionMenuPolicy
import com.plexcinema.core.designsystem.components.CinematicTopBar
import com.plexcinema.core.designsystem.components.NavDestinationItem
import com.plexcinema.core.designsystem.preview.TvPreview
import com.plexcinema.core.designsystem.preview.TvPreviewSampleData
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.PlexCinemaTheme
import com.plexcinema.core.designsystem.theme.CinemaTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import com.plexcinema.domain.model.SearchSourceStatus
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.model.UnifiedSearchResult
import com.plexcinema.domain.model.UnifiedSearchItem
import com.plexcinema.domain.model.UnifiedSearchSource
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.usecase.DiscoverFeedResult
import com.plexcinema.domain.usecase.DiscoverFeedUseCase
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.domain.usecase.RequestsStatusKind
import com.plexcinema.domain.usecase.RequestsCardNavigation
import com.plexcinema.domain.usecase.RequestsCardAction
import com.plexcinema.domain.usecase.RequestsStatusPolicy
import com.plexcinema.core.designsystem.components.cardStatusLabelRes
import com.plexcinema.domain.usecase.UnifiedSearchUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val unifiedSearchUseCase: UnifiedSearchUseCase,
    private val discoverFeedUseCase: DiscoverFeedUseCase,
    private val seerrRepository: SeerrRepository,
    private val mediaRepository: MediaRepository,
    private val requestCoordinator: SeerrRequestCoordinator,
    private val requestsLogoResolver: com.plexcinema.domain.usecase.RequestsTitleLogoResolver
) : ViewModel() {

    val progressVersion: StateFlow<Long> = mediaRepository.progressVersion

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _searchResult = MutableStateFlow(UnifiedSearchResult(emptyList(), emptyList()))
    val searchResult: StateFlow<UnifiedSearchResult> = _searchResult.asStateFlow()
    private val _searchLoading = MutableStateFlow(false)
    val searchLoading: StateFlow<Boolean> = _searchLoading.asStateFlow()
    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()
    private var searchJob: Job? = null

    private val _discoverFeed = MutableStateFlow(DiscoverFeedResult())
    val discoverFeed: StateFlow<DiscoverFeedResult> = _discoverFeed.asStateFlow()

    // REQ-001: title logos for the Discover hero slides only (no request per row card). Keyed by item id; the logo
    // comes from the item's own source: Plex Clear Logo for Plex items, [RequestsTitleLogoResolver] for Requests titles.
    private val _heroLogos = MutableStateFlow<Map<String, com.plexcinema.domain.usecase.TitleLogoState>>(emptyMap())
    val heroLogos: StateFlow<Map<String, com.plexcinema.domain.usecase.TitleLogoState>> = _heroLogos.asStateFlow()
    private val heroLogoRequested = mutableSetOf<String>()

    fun ensureHeroLogos(items: List<MediaItem>) {
        items.forEach { item ->
            val key = item.id
            if (!heroLogoRequested.add(key)) return@forEach
            val own = item.logoUrl?.trim()?.takeIf { it.isNotEmpty() }
            if (own != null) {
                _heroLogos.update { it + (key to com.plexcinema.domain.usecase.TitleLogoState.Available(own)) }
                return@forEach
            }
            _heroLogos.update { it + (key to com.plexcinema.domain.usecase.TitleLogoState.Loading) }
            // After 4 s the slide shows its title; a logo that arrives later still replaces it (cold start resolves
            // all hero slides at once, and only one slide is visible at a time).
            val fallbackTimer = viewModelScope.launch {
                kotlinx.coroutines.delay(4_000L)
                _heroLogos.update {
                    if (it[key] == com.plexcinema.domain.usecase.TitleLogoState.Loading) {
                        it + (key to com.plexcinema.domain.usecase.TitleLogoState.Unavailable)
                    } else it
                }
            }
            viewModelScope.launch {
                val url = kotlinx.coroutines.withTimeoutOrNull(20_000L) { resolveHeroLogo(item) }
                fallbackTimer.cancel()
                _heroLogos.update {
                    it + (key to (url?.let(com.plexcinema.domain.usecase.TitleLogoState::Available)
                        ?: com.plexcinema.domain.usecase.TitleLogoState.Unavailable))
                }
            }
        }
    }

    private suspend fun resolveHeroLogo(item: MediaItem): String? {
        val ratingKey = item.plexRef?.ratingKey?.trim()?.takeIf { it.isNotEmpty() }
        if (ratingKey != null) {
            return (mediaRepository.resolveClearLogo(ratingKey, "de") as? AppResult.Success)?.data?.trim()?.takeIf { it.isNotEmpty() }
        }
        val tmdbId = item.externalIds.tmdbId?.takeIf { it > 0 } ?: return null
        return requestsLogoResolver.resolve(tmdbId, item.type, "de")
    }

    private val _discoverLoading = MutableStateFlow(false)
    val discoverLoading: StateFlow<Boolean> = _discoverLoading.asStateFlow()

    private val _requestFeedback = MutableStateFlow<SeerrRequestFeedback>(SeerrRequestFeedback.Idle)
    val requestFeedback: StateFlow<SeerrRequestFeedback> = _requestFeedback.asStateFlow()

    private val _tvSeasonsState = MutableStateFlow<SeerrTvSeasonsUiState>(SeerrTvSeasonsUiState.Idle)
    val tvSeasonsState: StateFlow<SeerrTvSeasonsUiState> = _tvSeasonsState.asStateFlow()

    private var discoverJob: Job? = null
    private var tvSeasonsJob: Job? = null

    // M5 P5 (API-S1): „Neu in Plex“ for the search start content. Home's getRecentlyAdded() with its
    // repository cache (same key as Home), loaded once per ViewModel and only by the search, never forced.
    // null = not loaded yet; an error leaves the row out instead of turning the search into an error.
    private val recentInPlexSource = SearchRecentInPlexSource { mediaRepository.getRecentlyAdded() }
    val recentInPlex: StateFlow<List<MediaItem>?> = recentInPlexSource.items

    fun loadSearchStartContent() = recentInPlexSource.start(viewModelScope)

    /** Joe 2026-12-08: Seerr session state; without a working session Discover shows the sign-in card. */
    val seerrConnection: StateFlow<com.plexcinema.domain.model.SeerrConnectionSnapshot> = seerrRepository.connection

    init {
        loadDiscovery()
        // Signed in (card, restored session or profile switch): the feed loads again on its own.
        viewModelScope.launch {
            seerrRepository.connection
                .map { it.status == com.plexcinema.domain.model.SeerrConnectionStatus.CONNECTED }
                .distinctUntilChanged()
                .drop(1)
                .collect { connected -> if (connected) loadDiscovery() }
        }
    }

    fun signInWithPlex() {
        if (seerrRepository.connection.value.status == com.plexcinema.domain.model.SeerrConnectionStatus.CONNECTING) return
        viewModelScope.launch { seerrRepository.connectWithPlex() }
    }

    private var discoverEntries = 0

    /**
     * A6 (OE-03): every return to Discover after the first reloads once, silently, while the Plex catalog was
     * incomplete. No loop: one load per entry, and nothing happens while the catalog is OK or a load is running.
     */
    fun onDiscoverEntered() {
        if (discoverEntries++ == 0) return
        if (_discoverFeed.value.plexCatalogStatus == SearchSourceStatus.OK || discoverJob?.isActive == true) return
        discoverJob = viewModelScope.launch { _discoverFeed.value = discoverFeedUseCase() }
    }

    fun clearRequestFeedback() {
        _requestFeedback.value = SeerrRequestFeedback.Idle
    }

    fun loadTvSeasons(tmdbId: Long) {
        if (tmdbId <= 0L) {
            _tvSeasonsState.value = SeerrTvSeasonsUiState.Error(tmdbId, AppText.pick("Ungültige oder fehlende TMDB-ID.", "Invalid or missing TMDB ID."))
            return
        }
        tvSeasonsJob?.cancel()
        tvSeasonsJob = viewModelScope.launch {
            _tvSeasonsState.value = SeerrTvSeasonsUiState.Loading(tmdbId)
            when (val res = seerrRepository.getTvSeasons(tmdbId)) {
                is AppResult.Error -> _tvSeasonsState.value = SeerrTvSeasonsUiState.Error(tmdbId, res.error.message)
                is AppResult.Success -> _tvSeasonsState.value = SeerrTvSeasonsUiState.Loaded(tmdbId, res.data)
            }
        }
    }

    fun requestTvSeasons(item: MediaItem, selectedSeasons: List<Int>, availableInPlex: Boolean = false) {
        val loadedSeasons = (_tvSeasonsState.value as? SeerrTvSeasonsUiState.Loaded)
            ?.takeIf { it.tmdbId == item.externalIds.tmdbId }
            ?.seasons
        viewModelScope.launch {
            val outcome = requestCoordinator.requestSeasons(item, selectedSeasons, loadedSeasons, availableInPlex) {
                _requestFeedback.value = SeerrRequestFeedback.Submitting(item.title)
            }
            if (outcome is SeerrRequestCoordinator.Outcome.Success) {
                val currentLoaded = (_tvSeasonsState.value as? SeerrTvSeasonsUiState.Loaded)
                    ?.takeIf { it.tmdbId == outcome.tmdbId }
                if (currentLoaded != null) {
                    _tvSeasonsState.value = SeerrTvSeasonsUiState.Loaded(
                        tmdbId = outcome.tmdbId,
                        seasons = com.plexcinema.domain.model.SeerrSeasonSelectionPolicy.applyRequestedStatus(
                            currentLoaded.seasons,
                            outcome.seasons,
                            outcome.newStatus
                        )
                    )
                }
            }
            applyRequestOutcome(outcome)
        }
    }

    fun updateQuery(newQuery: String) {
        // A refresh of the same query with hits (progress change after a detail page) must not flip the loading
        // state at once: the search restores its focus on return and would be interrupted (M5 P6 fix of P5).
        val loadingAtOnce = searchLoadingStartsAtOnce(_query.value, newQuery, _searchResult.value.combinedMatches.isNotEmpty())
        _query.value = newQuery
        searchJob?.cancel()
        if (newQuery.trim().length < 2) {
            _searchResult.value = UnifiedSearchResult(emptyList(), emptyList())
            _searchLoading.value = false
            _searchError.value = null
            return
        }
        // M5 P5: loading starts with the input, so the debounce window is never shown as „Keine Treffer“.
        if (loadingAtOnce) {
            _searchLoading.value = true
            _searchError.value = null
        }
        searchJob = viewModelScope.launch {
            delay(350)
            _searchLoading.value = true
            _searchError.value = null
            val res = unifiedSearchUseCase(newQuery)
            if (res is AppResult.Success) {
                _searchResult.value = res.data
            } else if (res is AppResult.Error) {
                // H6 (F-12, Bericht 10 §18.3): an error replaces the result; hits of an older query never stay.
                _searchResult.value = UnifiedSearchResult(emptyList(), emptyList())
                _searchError.value = res.error.message
            }
            _searchLoading.value = false
        }
    }

    fun requestSeerrItem(item: MediaItem, availableInPlex: Boolean = false) {
        viewModelScope.launch {
            val outcome = requestCoordinator.requestItem(item, availableInPlex) {
                _requestFeedback.value = SeerrRequestFeedback.Submitting(item.title)
            }
            applyRequestOutcome(outcome)
        }
    }

    /** Feedback and list states from the coordinator result (M5 SE2c); a double click stays silent as before. */
    private fun applyRequestOutcome(outcome: SeerrRequestCoordinator.Outcome) {
        when (outcome) {
            is SeerrRequestCoordinator.Outcome.AlreadyInFlight -> Unit
            is SeerrRequestCoordinator.Outcome.Rejected ->
                _requestFeedback.value = SeerrRequestFeedback.Error(outcome.title, outcome.message)
            is SeerrRequestCoordinator.Outcome.Failed ->
                _requestFeedback.value = SeerrRequestFeedback.Error(outcome.title, outcome.error.message)
            is SeerrRequestCoordinator.Outcome.Success -> {
                _searchResult.value = applyAvailabilityToSearchResult(
                    result = _searchResult.value,
                    tmdbId = outcome.tmdbId,
                    mediaType = outcome.mediaType,
                    newStatus = outcome.newStatus
                )
                _discoverFeed.value = applyAvailabilityToDiscoverFeed(
                    feed = _discoverFeed.value,
                    tmdbId = outcome.tmdbId,
                    mediaType = outcome.mediaType,
                    newStatus = outcome.newStatus
                )
                _requestFeedback.value = SeerrRequestFeedback.Success(outcome.title, outcome.newStatus)
            }
        }
    }

    // Joe 2026-12-07: no manual refresh on Discover; the feed loads once per ViewModel (plus the A6 re-entry load).
    private fun loadDiscovery() {
        discoverJob?.cancel()
        discoverJob = viewModelScope.launch {
            _discoverLoading.value = true
            _discoverFeed.value = discoverFeedUseCase()
            _discoverLoading.value = false
        }
    }
}

@Composable
fun SearchScreen(
    onOpenPlexItem: (MediaItem) -> Unit,
    onOpenRequestsCard: (DiscoverItem) -> Unit = {},
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    viewModel: DiscoverViewModel = hiltViewModel()
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val result by viewModel.searchResult.collectAsStateWithLifecycle()
    val loading by viewModel.searchLoading.collectAsStateWithLifecycle()
    val error by viewModel.searchError.collectAsStateWithLifecycle()
    val requestFeedback by viewModel.requestFeedback.collectAsStateWithLifecycle()
    val tvSeasonsState by viewModel.tvSeasonsState.collectAsStateWithLifecycle()
    val progressVersion by viewModel.progressVersion.collectAsStateWithLifecycle()
    val discoverFeed by viewModel.discoverFeed.collectAsStateWithLifecycle()
    val recentInPlex by viewModel.recentInPlex.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadSearchStartContent() }
    LaunchedEffect(progressVersion) {
        if (progressVersion > 0L && query.trim().length >= 2) {
            viewModel.updateQuery(query)
        }
    }

    SearchScreenContent(
        query = query,
        result = result,
        loading = loading,
        error = error,
        requestFeedback = requestFeedback,
        tvSeasonsState = tvSeasonsState,
        progressVersion = progressVersion,
        startFeed = discoverFeed,
        recentInPlex = recentInPlex.orEmpty(),
        onQueryChange = {
            viewModel.clearRequestFeedback()
            viewModel.updateQuery(it)
        },
        onOpenPlexItem = onOpenPlexItem,
        onOpenRequestsCard = onOpenRequestsCard,
        onLoadTvSeasons = viewModel::loadTvSeasons,
        onRequestSeerrItem = { viewModel.requestSeerrItem(it, availableInPlex = false) },
        onRequestTvSeasons = { item, seasons -> viewModel.requestTvSeasons(item, seasons, availableInPlex = false) },
        onClearRequestFeedback = viewModel::clearRequestFeedback,
        onSecondaryStateChanged = onSecondaryStateChanged
    )
}

@Composable
fun SearchScreenContent(
    query: String,
    result: UnifiedSearchResult,
    loading: Boolean = false,
    error: String? = null,
    requestFeedback: SeerrRequestFeedback = SeerrRequestFeedback.Idle,
    tvSeasonsState: SeerrTvSeasonsUiState = SeerrTvSeasonsUiState.Idle,
    progressVersion: Long = 0L,
    startFeed: DiscoverFeedResult = DiscoverFeedResult(),
    recentInPlex: List<MediaItem> = emptyList(),
    onQueryChange: (String) -> Unit,
    onOpenPlexItem: (MediaItem) -> Unit,
    onOpenRequestsCard: (DiscoverItem) -> Unit = {},
    onLoadTvSeasons: (Long) -> Unit = {},
    onRequestSeerrItem: (MediaItem) -> Unit,
    onRequestTvSeasons: (MediaItem, List<Int>) -> Unit = { item, _ -> onRequestSeerrItem(item) },
    onClearRequestFeedback: () -> Unit = {},
    onSecondaryStateChanged: (Boolean) -> Unit = {}
) {
    val focusStore = LocalNavigationFocusStore.current
    val focusBridge = LocalContextualMenuFocusBridge.current
    val pendingFocusSnapshot = focusBridge?.pendingFocusSnapshot?.collectAsStateWithLifecycle()?.value
    var activeFallbackTarget by remember { mutableStateOf<FocusFallbackTarget.Item?>(null) }
    val searchOriginKey = NavigationFocusStore.searchKey()
    val pendingSearchRestore = remember(focusStore.currentBackGeneration()) {
        focusStore.peekPendingRestore(searchOriginKey)
    }
    var searchRestoreHandled by remember(pendingSearchRestore) { mutableStateOf(false) }
    var initialSearchFocusApplied by remember { mutableStateOf(false) }

    var confirmRequest by remember { mutableStateOf<MediaItem?>(null) }
    var searchDialogOrigin by remember { mutableStateOf<DiscoverDialogFocusOrigin?>(null) }
    var pendingSearchDialogRestore by remember { mutableStateOf<DiscoverDialogFocusOrigin?>(null) }
    var isEditingQuery by remember { mutableStateOf(false) }
    // M5 P4: focused hit for panel and stage. Plain State, read only by those two children.
    val focusedHit = remember { mutableStateOf<SearchFocusedHit?>(null) }
    var resultsFocused by remember { mutableStateOf(false) }
    // Fire TV: the full-screen keyboard is its own window. When it closes, the view takes focus back and the
    // system search may land on a result. Losing field focus while editing therefore returns to the field.
    var returnToFieldAfterIme by remember { mutableStateOf<SearchFocusedHit?>(null) }
    var returnToFieldPending by remember { mutableStateOf(false) }
    // K-1/K-3: content identity when the keyboard opened (see the IME hop below).
    var epochAtEditStart by remember { mutableStateOf<String?>(null) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchInputFocus = remember { FocusRequester() }
    val firstResultFocus = remember { FocusRequester() }
    val searchRestoreFocus = remember { FocusRequester() }
    val confirmButtonFocus = remember { FocusRequester() }
    val searchSections = remember(result.combinedMatches) { searchResultSections(result.combinedMatches) }
    val startSections = remember(startFeed, recentInPlex) { searchStartSections(startFeed, recentInPlex) }
    // Status and errors stay bound to the real search; only the displayed rows switch (M5 P5).
    val splitPaneState = remember(query, loading, error, searchSections) {
        resolveSearchSplitPaneState(
            query = query,
            loading = loading,
            error = error,
            resultSectionCount = searchSections.size
        )
    }
    // R2: Requests not asked (unreachable or not connected) is a service state, never „no hits“.
    val requestsNotice = requestsSourceNotice(splitPaneState, result.requestsSource)
    val requestsUnavailable = requestsNotice != null
    val showsStart = showsSearchStartContent(query, loading, searchSections.isNotEmpty())
    val showsNoHits = !showsStart && splitPaneState == SearchSplitPaneState.EMPTY && !requestsUnavailable
    val sections = when {
        showsStart -> startSections
        showsNoHits -> searchNoHitsSections(startSections)
        else -> searchSections
    }
    val contentEpoch = searchContentEpoch(query, showsStart, showsNoHits)
    val currentSearchSections = remember(sections) {
        sections.map { sec ->
            FocusableSectionSnapshot(sec.key, sec.items.map { it.item.effectiveActionRatingKey })
        }
    }

    val searchListState = rememberLazyListState(
        initialFirstVisibleItemIndex = pendingSearchRestore?.verticalIndex ?: 0,
        initialFirstVisibleItemScrollOffset = pendingSearchRestore?.verticalOffset ?: 0
    )
    val sectionRowStates = remember { mutableMapOf<String, androidx.compose.foundation.lazy.LazyListState>() }
    val searchCoroutineScope = rememberCoroutineScope()

    LaunchedEffect(pendingFocusSnapshot, progressVersion, loading, currentSearchSections) {
        val snapshot = pendingFocusSnapshot ?: return@LaunchedEffect
        if (snapshot.originKey != searchOriginKey) return@LaunchedEffect
        if (progressVersion <= snapshot.capturedProgressVersion || loading) return@LaunchedEffect
        when (val resolved = ContextualFocusFallbackPolicy.resolveTarget(snapshot, currentSearchSections)) {
            is FocusFallbackTarget.Item -> {
                activeFallbackTarget = resolved
                val sectionIdx = sections.indexOfFirst { it.key == resolved.sectionId }
                if (sectionIdx >= 0) {
                    searchListState.scrollMinimalIfNeeded(sectionIdx)
                }
                sectionRowStates[resolved.sectionId]?.scrollMinimalIfNeeded(resolved.indexInSection)
                val focused = requestFocusSafely(searchRestoreFocus)
                if (!focused) requestFocusSafely(searchInputFocus)
                activeFallbackTarget = null
            }
            FocusFallbackTarget.ParentContainer -> {
                activeFallbackTarget = null
                searchListState.scrollMinimalIfNeeded(0)
                requestFocusSafely(searchInputFocus)
            }
        }
        focusBridge?.clearPendingFocusSnapshot(searchOriginKey)
    }

    // K-3: the first card is only a focus target while it is composed. A scrolled list or row (or a state change
    // from results to start rows / „no hits“) would leave RIGHT/DOWN without effect, so the list and the first row
    // are brought to their start before focus moves; if that still fails, focus stays in the field.
    fun moveFocusToFirstResult(): Boolean {
        val firstKey = sections.firstOrNull()?.key ?: return false
        isEditingQuery = false
        keyboardController?.hide()
        searchCoroutineScope.launch {
            searchListState.scrollToItem(0)
            sectionRowStates[firstKey]?.scrollToItem(0)
            if (!requestFocusSafely(firstResultFocus)) requestFocusSafely(searchInputFocus)
        }
        return true
    }

    LaunchedEffect(pendingSearchRestore, sections.size, loading) {
        val ctx = pendingSearchRestore
        if (ctx != null) {
            if (searchRestoreHandled) return@LaunchedEffect
            // Keep keyboard closed while restoring result focus
            isEditingQuery = false
            keyboardController?.hide()
            if (sections.isEmpty() && loading) return@LaunchedEffect
            searchRestoreHandled = true
            initialSearchFocusApplied = true
            val targetSection = sections.firstOrNull { it.key == ctx.containerId }
            val targetIds = targetSection?.items?.map { it.stableFocusId() }.orEmpty()
            val targetIdx = NavigationFocusStore.resolveTargetIndex(ctx.itemId, targetIds, ctx.horizontalIndex)
            val targetRowState = ctx.containerId?.let { sectionRowStates[it] }
            // M5 P6: the return refresh of the same query flips loading after its debounce. That key change must
            // not cancel a restore that is still scrolling to a lower row (it would not run again), so the restore
            // runs to its end in the screen scope.
            searchCoroutineScope.launch {
                if (targetSection != null && targetIdx != null) {
                    searchListState.scrollToItem(ctx.verticalIndex.coerceAtLeast(0), ctx.verticalOffset.coerceAtLeast(0))
                    targetRowState?.scrollToItem(targetIdx)
                    val focused = requestFocusSafely(searchRestoreFocus)
                    if (!focused && !moveFocusToFirstResult()) {
                        requestFocusSafely(searchInputFocus)
                    }
                } else if (!moveFocusToFirstResult()) {
                    requestFocusSafely(searchInputFocus)
                }
                focusStore.consumeRestore(searchOriginKey)
            }
        } else if (!initialSearchFocusApplied) {
            initialSearchFocusApplied = true
            requestFocusSafely(searchInputFocus)
        }
    }

    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    var wasImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeBottom) {
        val isVisible = imeBottom > 0
        if (wasImeVisible && !isVisible) {
            // 12.4: closing the keyboard keeps focus in the field; results never take it on their own.
            // The keyboard only opens from the field; when its window closes the system may hand focus to
            // the first reachable result, so it is brought back to the field explicitly.
            isEditingQuery = false
            withFrameNanos { }
            requestFocusSafely(searchInputFocus)
        }
        wasImeVisible = isVisible
    }

    LaunchedEffect(confirmRequest?.id) {
        if (confirmRequest != null) {
            withFrameNanos { }
            runCatching { confirmButtonFocus.requestFocus() }
        }
    }

    BackHandler(enabled = isEditingQuery) {
        isEditingQuery = false
        keyboardController?.hide()
        runCatching { searchInputFocus.requestFocus() }
    }

    LaunchedEffect(pendingSearchDialogRestore) {
        val origin = pendingSearchDialogRestore ?: return@LaunchedEffect
        val searchSnapshots = sections.map { sec ->
            FocusableSectionSnapshot(sec.key, sec.items.map { it.stableFocusId() })
        }
        when (val resolved = DiscoverFocusPolicy.resolveDialogRestoreTarget(origin, searchSnapshots)) {
            is DiscoverFocusTarget.MediaItemTarget -> {
                activeFallbackTarget = FocusFallbackTarget.Item(
                    sectionId = resolved.sectionId,
                    itemId = resolved.itemId,
                    indexInSection = resolved.indexInSection
                )
                val sectionIdx = sections.indexOfFirst { it.key == resolved.sectionId }
                if (sectionIdx >= 0) {
                    searchListState.scrollMinimalIfNeeded(sectionIdx)
                }
                sectionRowStates[resolved.sectionId]?.scrollMinimalIfNeeded(resolved.indexInSection)
                val focused = requestFocusSafely(searchRestoreFocus)
                if (!focused && !moveFocusToFirstResult()) {
                    requestFocusSafely(searchInputFocus)
                }
                activeFallbackTarget = null
            }
            DiscoverFocusTarget.EmptyFallback,
            DiscoverFocusTarget.WaitForContent -> {
                activeFallbackTarget = null
                if (!moveFocusToFirstResult()) {
                    requestFocusSafely(searchInputFocus)
                }
            }
        }
        pendingSearchDialogRestore = null
    }

    BackHandler(enabled = confirmRequest != null) {
        onClearRequestFeedback()
        confirmRequest = null
        val origin = searchDialogOrigin
        searchDialogOrigin = null
        if (origin != null) {
            pendingSearchDialogRestore = origin
        } else if (!moveFocusToFirstResult()) {
            runCatching { searchInputFocus.requestFocus() }
        }
    }

    var searchInputFocused by remember { mutableStateOf(false) }
    var searchScreenHasFocus by remember { mutableStateOf(false) }

    LaunchedEffect(searchScreenHasFocus, isEditingQuery) {
        if (!searchScreenHasFocus && isEditingQuery) {
            isEditingQuery = false
            withFrameNanos { }
            runCatching { searchInputFocus.requestFocus() }
        }
    }

    LaunchedEffect(returnToFieldPending) {
        if (!returnToFieldPending) return@LaunchedEffect
        withFrameNanos { }
        if (searchScreenHasFocus && requestFocusSafely(searchInputFocus)) {
            // The system hop into the results was not a user focus change: the panel keeps its content.
            focusedHit.value = returnToFieldAfterIme
            // K-1/K-3: the hop also scrolled the list and the row it landed in. Content that appeared while the
            // keyboard was open was never navigated by the user, so it goes back to its start.
            if (resetsAfterImeHop(epochAtEditStart, contentEpoch)) {
                searchListState.scrollToItem(0)
                sections.forEach { sectionRowStates[it.key]?.scrollToItem(0) }
            }
        }
        returnToFieldPending = false
    }

    // 12.4 BACK chain after the keyboard step: results → field (text stays), field → clear text, empty → leave.
    val backStep = resolveSearchBack(resultsFocused, query)
    val searchHandlesBack = searchScreenHasFocus && backStep != SearchBackStep.LEAVE
    BackHandler(enabled = !isEditingQuery && confirmRequest == null && searchHandlesBack) {
        when (backStep) {
            SearchBackStep.FOCUS_FIELD -> runCatching { searchInputFocus.requestFocus() }
            SearchBackStep.CLEAR_TEXT -> onQueryChange("")
            SearchBackStep.LEAVE -> Unit
        }
    }
    LaunchedEffect(confirmRequest != null, isEditingQuery, searchHandlesBack) {
        onSecondaryStateChanged(confirmRequest != null || isEditingQuery || searchHandlesBack)
    }

    // M5 P5: rows that arrive later (start content, first results) are inserted above the visible one; the
    // LazyColumn keeps that one in place by key, so the first row would sit above the viewport. Without
    // focus in the results and without a pending return restore the list starts at the top.
    // K-1: a new query (new [contentEpoch]) also starts at the top, even when its first row has the same key.
    LaunchedEffect(contentEpoch, sections.firstOrNull()?.key) {
        if (!resetsSearchScroll(resultsFocused, restorePending = pendingSearchRestore != null && !searchRestoreHandled)) return@LaunchedEffect
        if (searchListState.firstVisibleItemIndex != 0 || searchListState.firstVisibleItemScrollOffset != 0) {
            searchListState.scrollToItem(0)
        }
    }

    // New results never steal focus (12.4). Only when the focused hit itself disappears does focus fall back:
    // first hit of its row, else the field.
    val focusIdsUpdated = rememberUpdatedState(sections)
    LaunchedEffect(sections) {
        if (!resultsFocused) return@LaunchedEffect
        val hit = focusedHit.value ?: return@LaunchedEffect
        val snapshots = sections.map { sec -> FocusableSectionSnapshot(sec.key, sec.items.map { it.stableFocusId() }) }
        when (val target = resolveSearchResultsFocus(hit.sectionKey, hit.itemId, snapshots)) {
            SearchResultsFocus.Keep -> Unit
            is SearchResultsFocus.FirstOfSection -> {
                withFrameNanos { }
                activeFallbackTarget = FocusFallbackTarget.Item(target.sectionKey, target.itemId, 0)
                withFrameNanos { }
                if (!requestFocusSafely(searchRestoreFocus)) requestFocusSafely(searchInputFocus)
                activeFallbackTarget = null
            }
            SearchResultsFocus.Field -> requestFocusSafely(searchInputFocus)
        }
    }


    val searchOnStage = LocalEnvironmentHost.current != null
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (searchOnStage) Modifier else Modifier.background(CinemaColors.Obsidian))
    ) {
    SearchArtworkStage()
    Row(
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged { searchScreenHasFocus = it.hasFocus }
    ) {
        // Linke Spalte: Dauerhaft sichtbares Suchfeld, Status & optionale Seerr-Anfragebestätigung
        Column(
            modifier = Modifier
                .width(SEARCH_PANEL_WIDTH)
                .fillMaxHeight()
                // Velvet: a soft glass column that fades into the stage, no hard panel edge.
                .background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        0f to CinemaColors.Obsidian.copy(alpha = 0.82f),
                        0.75f to CinemaColors.Obsidian.copy(alpha = 0.6f),
                        1f to CinemaColors.Obsidian.copy(alpha = 0f)
                    )
                )
                .padding(start = CinemaTheme.spacing.screenHorizontal, end = 28.dp, top = 56.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(DesignR.string.nav_search),
                style = CinemaTheme.typography.screenTitle,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                readOnly = !isEditingQuery,
                singleLine = true,
                shape = RoundedCornerShape(SEARCH_FIELD_HEIGHT / 2),
                textStyle = CinemaTheme.typography.body.copy(color = CinemaColors.TextPrimary, fontSize = 15.sp),
                leadingIcon = {
                    androidx.compose.material3.Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = if (searchInputFocused) CinemaColors.TextPrimary else CinemaColors.TextMuted
                    )
                },
                placeholder = {
                    Text(
                        stringResource(DesignR.string.search_input_placeholder),
                        style = CinemaTheme.typography.body.copy(fontSize = 15.sp),
                        color = CinemaColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = CinemaColors.TextPrimary,
                    unfocusedTextColor = CinemaColors.TextPrimary,
                    focusedBorderColor = CinemaColors.FocusRing,
                    unfocusedBorderColor = CinemaColors.BorderSubtle,
                    cursorColor = CinemaColors.CrimsonBright,
                    focusedContainerColor = CinemaColors.SurfaceElevated,
                    unfocusedContainerColor = CinemaColors.GlassPill
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    // 12.4: „Suchen“ closes the keyboard, focus stays in the field.
                    onSearch = {
                        isEditingQuery = false
                        keyboardController?.hide()
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SEARCH_FIELD_HEIGHT)
                    .focusRequester(searchInputFocus)
                    .onFocusChanged { state ->
                        searchInputFocused = state.isFocused
                        if (!state.isFocused) {
                            if (isEditingQuery) {
                                returnToFieldAfterIme = focusedHit.value
                                returnToFieldPending = true
                            }
                            isEditingQuery = false
                        }
                    }
                    .focusProperties {
                        if (sections.isNotEmpty()) {
                            right = firstResultFocus
                        }
                        if (confirmRequest != null) {
                            down = confirmButtonFocus
                        }
                    }
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.key) {
                            Key.DirectionCenter, Key.Enter -> {
                                if (!isEditingQuery) {
                                    isEditingQuery = true
                                    epochAtEditStart = contentEpoch
                                    keyboardController?.show()
                                    true
                                } else {
                                    false
                                }
                            }
                            Key.DirectionRight -> {
                                if (!isEditingQuery && sections.isNotEmpty()) moveFocusToFirstResult() else false
                            }
                            Key.DirectionDown -> {
                                when {
                                    confirmRequest != null -> runCatching {
                                        confirmButtonFocus.requestFocus()
                                        true
                                    }.getOrDefault(false)
                                    !isEditingQuery && sections.isNotEmpty() -> moveFocusToFirstResult()
                                    else -> false
                                }
                            }
                            else -> false
                        }
                    }
            )

            when (splitPaneState) {
                SearchSplitPaneState.LOADING -> {
                    Text(stringResource(DesignR.string.search_status_loading), style = CinemaTheme.typography.meta)
                }
                SearchSplitPaneState.ERROR -> {
                    Text(error.orEmpty(), style = CinemaTheme.typography.meta, color = CinemaColors.MissingCrimson)
                }
                SearchSplitPaneState.RESULTS -> {
                    // The hit count sits as the header of the result pane (SearchResultsHeader).
                    requestsNotice?.let { RequestsSourceStatus(it) }
                    // A9 (R3, AK12): Requests hits shown, but the Plex catalog is incomplete, so none is requestable.
                    if (requestsNotice == null && result.plexCatalogStatus != SearchSourceStatus.OK) {
                        VelvetStateStatusLine(variant = VelvetStateVariant.AVAILABILITY_UNKNOWN)
                    }
                }
                SearchSplitPaneState.EMPTY -> {
                    // Never „no hits in Requests“ when Requests could not be asked (M5 P2).
                    requestsNotice?.let { RequestsSourceStatus(it) }
                }
                // Joe 2026-12-07: no operating hints (OK/D-pad) in the search.
                SearchSplitPaneState.IDLE -> Unit
            }

            when (requestFeedback) {
                is SeerrRequestFeedback.Submitting -> {
                    Text(
                        text = stringResource(DesignR.string.seerr_request_submitting_title, requestFeedback.itemTitle),
                        color = CinemaColors.TextSecondary,
                        fontSize = 12.5.sp
                    )
                }
                is SeerrRequestFeedback.Success -> {
                    Text(
                        text = stringResource(DesignR.string.seerr_request_success_title, requestFeedback.itemTitle),
                        color = CinemaColors.AvailableGreen,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                is SeerrRequestFeedback.Error -> {
                    Text(
                        text = requestFeedback.message,
                        color = CinemaColors.MissingCrimson,
                        fontSize = 12.5.sp
                    )
                }
                SeerrRequestFeedback.Idle -> Unit
            }

            if (sections.isNotEmpty()) {
                SearchFocusPanelSlot(focusedHit, sections, Modifier.padding(top = 12.dp))
            }
        }

        // Rechte Spalte: Gemeinsame Plex-/Seerr-Ergebnisliste
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .onFocusChanged { state ->
                    // Losing focus because the focused hit vanished keeps the flag, so the fallback above can run.
                    resultsFocused = state.hasFocus ||
                        (resultsFocused && focusIdsUpdated.value.findHit(focusedHit.value) == null)
                }
        ) {
          // Joe 2026-12-07: hit count and „Keine Treffer“ as a fixed header at the size of the page title, on the
          // line of „Suche“. The line is always there (empty while idle or loading), so the rows never jump.
          // Outside the LazyColumn, so the list indices used for scroll and focus restore stay the section indices.
          Column(Modifier.fillMaxSize()) {
            SearchResultsHeader(
                state = splitPaneState,
                count = result.combinedMatches.size,
                query = query,
                modifier = Modifier.padding(start = CinemaTheme.spacing.screenHorizontal, end = CinemaTheme.spacing.screenHorizontal, top = 56.dp)
            )
            if (sections.isEmpty() && !requestsUnavailable) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = CinemaTheme.spacing.screenHorizontal, end = CinemaTheme.spacing.screenHorizontal, top = 20.dp, bottom = 64.dp),
                    contentAlignment = Alignment.TopStart
                ) {
                    val emptyMessage = when (splitPaneState) {
                        SearchSplitPaneState.LOADING -> stringResource(DesignR.string.search_pane_loading)
                        SearchSplitPaneState.ERROR -> error ?: stringResource(DesignR.string.search_pane_error_fallback)
                        SearchSplitPaneState.EMPTY -> stringResource(DesignR.string.search_pane_empty_query, query.trim())
                        SearchSplitPaneState.IDLE,
                        SearchSplitPaneState.RESULTS -> stringResource(DesignR.string.search_pane_idle_hint)
                    }
                    if (splitPaneState == SearchSplitPaneState.EMPTY) {
                        // The header already says „Keine Treffer für …“.
                    } else if (splitPaneState == SearchSplitPaneState.LOADING) {
                        // Joe 2026-12-07: loading is the loading circle with its message, as everywhere.
                        com.plexcinema.core.designsystem.components.CinemaStatusIndicator(text = emptyMessage)
                    } else {
                        Text(
                            text = emptyMessage,
                            style = CinemaTheme.typography.body,
                            color = if (splitPaneState == SearchSplitPaneState.ERROR) CinemaColors.MissingCrimson else CinemaColors.TextMuted
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = searchListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 20.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // With no hits the header says so; „Beliebt bei Requests“ follows as the way out (12.2).
                    sections.forEachIndexed { sectionIndex, section ->
                        item(key = "search_${section.key}", contentType = "poster_row") {
                            // K-1: one row state per content identity; the saved return position only for its query.
                            val rowRestore = searchRowRestore(pendingSearchRestore, section.key, query)
                            val rowState = rememberSaveable(contentEpoch, saver = searchRowStateSaver(contentEpoch)) {
                                LazyListState(rowRestore?.horizontalIndex ?: 0, rowRestore?.horizontalOffset ?: 0)
                            }
                            sectionRowStates[section.key] = rowState
                            val restoreIdx = when {
                                activeFallbackTarget?.sectionId == section.key -> activeFallbackTarget?.indexInSection
                                rowRestore != null -> NavigationFocusStore.resolveTargetIndex(
                                    rowRestore.itemId,
                                    section.items.map { it.stableFocusId() },
                                    rowRestore.horizontalIndex
                                )
                                else -> null
                            }
                            val searchContextMenuLauncher = LocalContextualMenuLauncher.current
                            val localizedSectionTitle = when (section.key) {
                                "plex_movies" -> stringResource(DesignR.string.search_section_plex_movies)
                                "plex_series" -> stringResource(DesignR.string.search_section_plex_series)
                                "request_movies" -> stringResource(DesignR.string.search_section_request_movies)
                                "request_series" -> stringResource(DesignR.string.search_section_request_series)
                                "pending_movies" -> stringResource(DesignR.string.search_section_pending_movies)
                                "pending_series" -> stringResource(DesignR.string.search_section_pending_series)
                                SEARCH_START_REQUESTS_KEY -> stringResource(DesignR.string.search_section_start_requests)
                                SEARCH_START_PLEX_KEY -> stringResource(DesignR.string.search_section_start_plex)
                                else -> section.title
                            }
                            val isStartRow = section.key == SEARCH_START_REQUESTS_KEY || section.key == SEARCH_START_PLEX_KEY
                            CinemaMediaRow(
                                // Start rows are no hit lists: no count (12.2 state A).
                                title = if (isStartRow) localizedSectionTitle else "$localizedSectionTitle (${section.items.size})",
                                items = section.items.map { it.item },
                                // Status-Overlays auf dem Cover (UX-010 & Seerr-Status) ersetzen Text-Badges auf dem Artwork.
                                showAvailability = false,
                                firstItemFocusRequester = if (sectionIndex == 0) firstResultFocus else null,
                                listState = rowState,
                                restoreItemIndex = restoreIdx,
                                restoreItemFocusRequester = searchRestoreFocus,
                                // Focus only updates panel and stage, it never triggers an action.
                                onItemFocused = { item ->
                                    section.items.firstOrNull { it.item.id == item.id }?.let {
                                        focusedHit.value = SearchFocusedHit(section.key, it.stableFocusId())
                                    }
                                },
                                onItemClick = { item ->
                                    val entry = section.items.firstOrNull { it.item.id == item.id } ?: return@CinemaMediaRow
                                    val saveSearchFocus = {
                                        focusStore.save(
                                            NavigationFocusContext(
                                                originKey = searchOriginKey,
                                                itemId = entry.stableFocusId(),
                                                containerId = section.key,
                                                verticalIndex = searchListState.firstVisibleItemIndex,
                                                verticalOffset = searchListState.firstVisibleItemScrollOffset,
                                                horizontalIndex = rowState.firstVisibleItemIndex,
                                                horizontalOffset = rowState.firstVisibleItemScrollOffset,
                                                extraState = query
                                            )
                                        )
                                    }
                                    // M5 P6 (E-S-1): Requests movies open their Requests page via the SE2 router,
                                    // never the request dialog; series keep the season dialog until SE3.
                                    val action = if (entry.source == UnifiedSearchSource.PLEX) {
                                        RequestsCardAction.OPEN_PLEX
                                    } else {
                                        RequestsCardNavigation.actionFor(entry.item, entry.availableInPlex, plexMatch = null)
                                    }
                                    if (action == RequestsCardAction.OPEN_PLEX) {
                                        saveSearchFocus()
                                        onOpenPlexItem(entry.item)
                                    } else if (action == RequestsCardAction.ROUTE) {
                                        saveSearchFocus()
                                        onOpenRequestsCard(DiscoverItem(entry.item, availableInPlex = entry.availableInPlex))
                                    } else if (action == RequestsCardAction.SERIES_LEGACY && opensRequestDialog(entry.item, entry.availableInPlex)) {
                                        onClearRequestFeedback()
                                        val searchSnapshots = sections.map { sec ->
                                            FocusableSectionSnapshot(sec.key, sec.items.map { it.stableFocusId() })
                                        }
                                        searchDialogOrigin = DiscoverFocusPolicy.captureDialogOrigin(
                                            originKey = searchOriginKey,
                                            sectionId = section.key,
                                            itemId = entry.stableFocusId(),
                                            verticalIndex = searchListState.firstVisibleItemIndex,
                                            verticalOffset = searchListState.firstVisibleItemScrollOffset,
                                            horizontalIndex = rowState.firstVisibleItemIndex,
                                            horizontalOffset = rowState.firstVisibleItemScrollOffset,
                                            sections = searchSnapshots
                                        )
                                        confirmRequest = entry.item
                                    }
                                },
                                onItemLongPress = { item ->
                                    val entry = section.items.firstOrNull { it.item.id == item.id } ?: return@CinemaMediaRow
                                    // Ausschließlich für Plex-Ergebnisse, niemals für externe Seerr-Treffer
                                    if (entry.source == UnifiedSearchSource.PLEX) {
                                        searchContextMenuLauncher(
                                            ContextualMenuRequest(
                                                target = ContextualActionMenuPolicy.targetFromMediaItem(
                                                    entry.item,
                                                    availableInPlex = true
                                                ),
                                                focusSnapshot = ContextualFocusFallbackPolicy.captureSnapshot(
                                                    originKey = searchOriginKey,
                                                    sectionId = section.key,
                                                    itemId = entry.item.effectiveActionRatingKey,
                                                    sections = currentSearchSections,
                                                    capturedProgressVersion = progressVersion
                                                ),
                                                onBeforeNavigate = {
                                                    focusStore.save(
                                                        NavigationFocusContext(
                                                            originKey = searchOriginKey,
                                                            itemId = entry.stableFocusId(),
                                                            containerId = section.key,
                                                            verticalIndex = searchListState.firstVisibleItemIndex,
                                                            verticalOffset = searchListState.firstVisibleItemScrollOffset,
                                                            horizontalIndex = rowState.firstVisibleItemIndex,
                                                            horizontalOffset = rowState.firstVisibleItemScrollOffset,
                                                            extraState = query
                                                        )
                                                    )
                                                }
                                            )
                                        )
                                    }
                                }
                            )
                        }
                    }
                    when (requestsNotice) {
                        SearchSourceStatus.UNAVAILABLE ->
                            item(key = "search_requests_unavailable", contentType = "requests_unavailable") {
                                RequestsUnavailableNotice()
                            }
                        SearchSourceStatus.NOT_CONNECTED ->
                            item(key = "search_requests_not_connected", contentType = "requests_not_connected") {
                                RequestsNotConnectedNotice()
                            }
                        else -> Unit
                    }
                }
            }
          }
        }
    }

    val activeRequestItem = confirmRequest
    if (activeRequestItem != null) {
        val liveRequestItem = remember(activeRequestItem, result) {
            result.combinedMatches
                .firstOrNull {
                    it.item.id == activeRequestItem.id ||
                        (activeRequestItem.externalIds.tmdbId != null &&
                            it.item.externalIds.tmdbId == activeRequestItem.externalIds.tmdbId &&
                            it.item.type == activeRequestItem.type)
                }?.item ?: activeRequestItem
        }
        val closeSearchDialog: () -> Unit = {
                onClearRequestFeedback()
                confirmRequest = null
                val origin = searchDialogOrigin
                searchDialogOrigin = null
                if (origin != null) {
                    pendingSearchDialogRestore = origin
                } else if (!moveFocusToFirstResult()) {
                    runCatching { searchInputFocus.requestFocus() }
                }
            }
        // Series: season selection, then the compact confirmation; movies: compact confirmation only.
        if (liveRequestItem.type == MediaType.SERIES) {
            SeerrRequestDialog(
                item = liveRequestItem,
                availableInPlex = liveRequestItem.plexRef != null,
                statusEyebrow = localizedDiscoverStatusLabel(
                    if (liveRequestItem.plexRef != null) null else RequestsStatusPolicy.kindOf(liveRequestItem.availability)
                ),
                tvSeasonsState = tvSeasonsState,
                requestFeedback = requestFeedback,
                onLoadTvSeasons = onLoadTvSeasons,
                onRequestMovie = onRequestSeerrItem,
                onRequestTvSeasons = onRequestTvSeasons,
                onDismiss = closeSearchDialog
            )
        } else {
            SeerrRequestConfirmDialog(
                item = liveRequestItem,
                requestFeedback = requestFeedback,
                onConfirm = onRequestSeerrItem,
                onDismiss = closeSearchDialog
            )
        }
    }
    }
}

/**
 * Requests could not be asked (unreachable or not connected, R2): the state to show with results or instead of
 * „no hits“; null while loading, on errors and when Requests answered.
 */
internal fun requestsSourceNotice(state: SearchSplitPaneState, requestsSource: SearchSourceStatus): SearchSourceStatus? =
    requestsSource.takeIf {
        it != SearchSourceStatus.OK && (state == SearchSplitPaneState.RESULTS || state == SearchSplitPaneState.EMPTY)
    }

/** Status line of the search (Leitplanke 5) over the shared state component (OE-24). */
@Composable
private fun RequestsSourceStatus(source: SearchSourceStatus) {
    VelvetStateStatusLine(
        variant = if (source == SearchSourceStatus.NOT_CONNECTED) {
            VelvetStateVariant.REQUESTS_NOT_CONNECTED
        } else {
            VelvetStateVariant.REQUESTS_UNAVAILABLE
        }
    )
}

/** K-1: saves a row position with its content identity and restores it only for that identity. */
private fun searchRowStateSaver(epoch: String) = androidx.compose.runtime.saveable.listSaver<LazyListState, Any>(
    save = { listOf(epoch, it.firstVisibleItemIndex, it.firstVisibleItemScrollOffset) },
    restore = { saved ->
        SearchRowPosition(saved[0] as String, saved[1] as Int, saved[2] as Int)
            .restoreFor(epoch)
            ?.let { LazyListState(it.index, it.offset) }
    }
)

/**
 * PO-01: „Keine Treffer“ as the hint card of the shared state component (DS 12.2, CD §4) in place of the first card.
 * No action: the way out is „Beliebt bei Requests“ below, so the card is not focusable and D-pad skips it.
 */
@Composable
private fun SearchResultsHeader(state: SearchSplitPaneState, count: Int, query: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (state == SearchSplitPaneState.EMPTY) {
            androidx.compose.material3.Icon(
                imageVector = Icons.Rounded.SearchOff,
                contentDescription = null,
                tint = CinemaColors.TextMuted,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(
            text = when (state) {
                SearchSplitPaneState.EMPTY -> stringResource(DesignR.string.search_pane_empty_query, query.trim())
                SearchSplitPaneState.RESULTS -> stringResource(DesignR.string.search_status_results_hint, count)
                else -> ""
            },
            style = CinemaTheme.typography.screenTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Requests group without session (R2): row title plus a hint card of the shared state component in place of the
 * first card. No action: there is no route to the Seerr setting (CD §4.1), so the card is not focusable.
 */
@Composable
private fun RequestsNotConnectedNotice() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(DesignR.string.search_section_requests_not_connected),
            color = CinemaColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = CinemaTheme.spacing.screenHorizontal, end = CinemaTheme.spacing.screenHorizontal, top = 4.dp, bottom = 2.dp)
        )
        VelvetStateNoticeCard(
            variant = VelvetStateVariant.REQUESTS_NOT_CONNECTED,
            cardWidth = CinemaPosterGeometry.POSTER_CARD_WIDTH,
            imageHeight = CinemaPosterGeometry.POSTER_CARD_WIDTH / CinemaPosterGeometry.POSTER_ASPECT_RATIO,
            modifier = Modifier.padding(start = CinemaTheme.spacing.screenHorizontal)
        )
    }
}

/** Header in the style of the result rows plus a dashed, non-focusable hint card (M5 P2). */
@Composable
private fun RequestsUnavailableNotice() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(DesignR.string.search_section_requests_unavailable),
            color = CinemaColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = CinemaTheme.spacing.screenHorizontal, end = CinemaTheme.spacing.screenHorizontal, top = 4.dp, bottom = 2.dp)
        )
        val dashColor = Color.White.copy(alpha = 0.28f)
        Box(
            modifier = Modifier
                .padding(start = CinemaTheme.spacing.screenHorizontal, end = CinemaTheme.spacing.screenHorizontal)
                .width(420.dp)
                .drawBehind {
                    drawRoundRect(
                        color = dashColor,
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 1.5.dp.toPx(),
                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                                floatArrayOf(8.dp.toPx(), 6.dp.toPx())
                            )
                        )
                    )
                }
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Text(
                text = stringResource(DesignR.string.search_requests_unavailable_card),
                color = CinemaColors.TextMuted,
                fontSize = 13.sp
            )
        }
    }
}

/** Velvet search column (Joe 2026-12-07): fixed width beside the result rows, pill field like the pill buttons. */
internal val SEARCH_PANEL_WIDTH = 340.dp
internal val SEARCH_FIELD_HEIGHT = 52.dp

internal enum class SearchSplitPaneState {
    IDLE,
    LOADING,
    ERROR,
    EMPTY,
    RESULTS
}

internal fun resolveSearchSplitPaneState(
    query: String,
    loading: Boolean,
    error: String?,
    resultSectionCount: Int
): SearchSplitPaneState = when {
    loading -> SearchSplitPaneState.LOADING
    !error.isNullOrBlank() && resultSectionCount == 0 -> SearchSplitPaneState.ERROR
    resultSectionCount > 0 -> SearchSplitPaneState.RESULTS
    query.trim().length >= 2 -> SearchSplitPaneState.EMPTY
    else -> SearchSplitPaneState.IDLE
}

internal fun UnifiedSearchItem.stableFocusId(): String {
    if (availableInPlex) {
        val rk = item.plexRef?.ratingKey?.trim()?.takeIf { it.isNotEmpty() } ?: item.id.trim()
        if (rk.isNotEmpty()) return rk
    }
    val tmdb = item.externalIds.tmdbId
    if (tmdb != null && tmdb > 0L) {
        return "${item.type.name.lowercase()}:tmdb:$tmdb"
    }
    return item.id
}

internal data class SearchResultSection(
    val key: String,
    val title: String,
    val items: List<UnifiedSearchItem>
)

/**
 * Search must be readable from the couch without status chips obscuring posters.
 * Result rows carry one unambiguous meaning: source, media type and request state.
 */
internal fun searchResultSections(items: List<UnifiedSearchItem>): List<SearchResultSection> {
    fun section(key: String, title: String, predicate: (UnifiedSearchItem) -> Boolean) =
        SearchResultSection(key, title, items.filter(predicate))

    return listOf(
        section("plex_movies", AppText.pick("Plex · Filme", "Plex · Movies"), { it.availableInPlex && it.item.type == com.plexcinema.domain.model.MediaType.MOVIE }),
        section("plex_series", AppText.pick("Plex · Serien", "Plex · Shows"), { it.availableInPlex && it.item.type == com.plexcinema.domain.model.MediaType.SERIES }),
        section("request_movies", AppText.pick("Requests · Filme anfragen", "Requests · request movies"), { it.canRequest && it.item.type == com.plexcinema.domain.model.MediaType.MOVIE }),
        section("request_series", AppText.pick("Requests · Serien anfragen", "Requests · request shows"), { it.canRequest && it.item.type == com.plexcinema.domain.model.MediaType.SERIES }),
        section("pending_movies", AppText.pick("Requests · Filme angefragt oder in Bearbeitung", "Requests · movies requested or processing"), {
            !it.availableInPlex && !it.canRequest && it.item.type == com.plexcinema.domain.model.MediaType.MOVIE
        }),
        section("pending_series", AppText.pick("Requests · Serien angefragt oder in Bearbeitung", "Requests · shows requested or processing"), {
            !it.availableInPlex && !it.canRequest && it.item.type == com.plexcinema.domain.model.MediaType.SERIES
        })
    ).filter { it.items.isNotEmpty() }
}

private val DiscoverHeroHeight = 336.dp

@Composable
fun DiscoveryScreen(
    onOpenPlexItem: (MediaItem) -> Unit = {},
    onOpenRequestsCard: (DiscoverItem) -> Unit = {},
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    sidebarReturnNonce: Int = 0,
    viewModel: DiscoverViewModel = hiltViewModel()
) {
    val feed by viewModel.discoverFeed.collectAsStateWithLifecycle()
    val loading by viewModel.discoverLoading.collectAsStateWithLifecycle()
    val requestFeedback by viewModel.requestFeedback.collectAsStateWithLifecycle()
    val tvSeasonsState by viewModel.tvSeasonsState.collectAsStateWithLifecycle()
    val heroLogos by viewModel.heroLogos.collectAsStateWithLifecycle()
    val seerrConnection by viewModel.seerrConnection.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onDiscoverEntered() }
    LaunchedEffect(feed) {
        viewModel.ensureHeroLogos(DiscoverFocusPolicy.buildPresentationFeed(feed).heroItems.map { it.item })
    }

    DiscoveryScreenContent(
        feed = feed,
        heroLogos = heroLogos,
        loading = loading,
        requestFeedback = requestFeedback,
        tvSeasonsState = tvSeasonsState,
        onOpenPlexItem = onOpenPlexItem,
        onOpenRequestsCard = onOpenRequestsCard,
        onLoadTvSeasons = viewModel::loadTvSeasons,
        onRequestSeerrItem = { viewModel.requestSeerrItem(it, availableInPlex = false) },
        onRequestTvSeasons = { item, seasons -> viewModel.requestTvSeasons(item, seasons, availableInPlex = false) },
        onClearRequestFeedback = viewModel::clearRequestFeedback,
        onSecondaryStateChanged = onSecondaryStateChanged,
        sidebarReturnNonce = sidebarReturnNonce,
        signIn = seerrConnection.takeIf { it.needsSignIn },
        onSignInWithPlex = viewModel::signInWithPlex
    )
}

@Composable
fun DiscoveryScreenContent(
    feed: DiscoverFeedResult,
    heroLogos: Map<String, com.plexcinema.domain.usecase.TitleLogoState> = emptyMap(),
    loading: Boolean = false,
    requestFeedback: SeerrRequestFeedback = SeerrRequestFeedback.Idle,
    tvSeasonsState: SeerrTvSeasonsUiState = SeerrTvSeasonsUiState.Idle,
    onOpenPlexItem: (MediaItem) -> Unit = {},
    onOpenRequestsCard: (DiscoverItem) -> Unit = {},
    onLoadTvSeasons: (Long) -> Unit = {},
    onRequestSeerrItem: (MediaItem) -> Unit = {},
    onRequestTvSeasons: (MediaItem, List<Int>) -> Unit = { item, _ -> onRequestSeerrItem(item) },
    onClearRequestFeedback: () -> Unit = {},
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    /** DISC-003: bumped by the shell when the sidebar closes over Discover; the screen restores its last card. */
    sidebarReturnNonce: Int = 0,
    /** Non-null: no working Seerr session; the page shows the sign-in card instead of its feed. */
    signIn: com.plexcinema.domain.model.SeerrConnectionSnapshot? = null,
    onSignInWithPlex: () -> Unit = {}
) {
    val focusStore = LocalNavigationFocusStore.current
    val discoverOriginKey = NavigationFocusStore.discoverKey()
    val pendingDiscoverRestore = remember(focusStore.currentBackGeneration()) {
        focusStore.peekPendingRestore(discoverOriginKey)
    }
    var discoverRestoreHandled by remember(pendingDiscoverRestore) { mutableStateOf(false) }
    var initialDiscoverFocusApplied by remember { mutableStateOf(false) }

    var selectedInfoItem by remember { mutableStateOf<DiscoverItem?>(null) }
    var activeDialogOrigin by remember { mutableStateOf<DiscoverDialogFocusOrigin?>(null) }
    var pendingDialogRestore by remember { mutableStateOf<DiscoverDialogFocusOrigin?>(null) }
    var activeDialogRestoreTarget by remember { mutableStateOf<DiscoverFocusTarget.MediaItemTarget?>(null) }
    var activeHeroDialogReturn by remember { mutableStateOf(false) }

    // Focus anchor while there is no media card: the loading indicator or the empty-state card.
    val discoverFallbackFocus = remember { FocusRequester() }
    val heroFocusRequester = remember { FocusRequester() }
    val firstMediaFocusRequester = remember { FocusRequester() }
    // V3: card that takes the focus on re-entry with a restored scroll position (row + index, null when unused).
    var reentryFocusTarget by remember { mutableStateOf<DiscoverFocusTarget.MediaItemTarget?>(null) }
    val discoverRestoreFocus = remember { FocusRequester() }
    // DISC-003: last focused poster (section id to item id); null while the hero holds the focus.
    var lastFocusedCard by remember { mutableStateOf<Pair<String, String>?>(null) }
    val initialSidebarReturnNonce = remember { sidebarReturnNonce }

    // Without a session the page shows only the sign-in card, never an older feed.
    val presentationFeed = remember(feed, signIn != null) {
        DiscoverFocusPolicy.buildPresentationFeed(if (signIn != null) DiscoverFeedResult() else feed)
    }
    var activeHeroIndex by remember(presentationFeed.heroItems) { mutableStateOf(0) }

    LaunchedEffect(presentationFeed.heroItems, selectedInfoItem != null) {
        if (presentationFeed.heroItems.size <= 1 || selectedInfoItem != null) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(6500L)
            activeHeroIndex = (activeHeroIndex + 1) % presentationFeed.heroItems.size
        }
    }

    val requestStatusWords = RequestsStatusKind.entries.associateWith { stringResource(cardStatusLabelRes(it)) }
    val requestMediaItems = remember(feed.requests, feed.requestPlexAvailability, requestStatusWords) {
        feed.requests.map { req ->
            MediaItem(
                id = "seerr-req:${req.requestId}",
                title = req.mediaTitle,
                year = null,
                type = req.mediaType,
                overview = "${if (req.mediaType == MediaType.MOVIE) AppText.pick("Film", "Movie") else AppText.pick("Serie", "Series")} · ${if (req.is4k) "4K" else "HD"} · ${requestStatusWords.getValue(RequestsStatusPolicy.kindOf(req.status))}",
                runtimeMinutes = null,
                externalIds = ExternalIds(tmdbId = req.tmdbId),
                availability = req.status,
                posterUrl = req.posterUrl,
                plexAvailability = feed.requestPlexAvailability[req.requestId]
            )
        }
    }
    val currentDiscoverSections = remember(presentationFeed, requestMediaItems) {
        DiscoverFocusPolicy.buildPresentationSectionSnapshots(presentationFeed, requestMediaItems.map { it.id })
    }
    val firstSectionId = currentDiscoverSections.firstOrNull()?.sectionId

    val discoverListState = rememberLazyListState(
        initialFirstVisibleItemIndex = pendingDiscoverRestore?.verticalIndex ?: 0,
        initialFirstVisibleItemScrollOffset = pendingDiscoverRestore?.verticalOffset ?: 0
    )
    val trendingMoviesRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingDiscoverRestore?.containerId == DiscoverFocusPolicy.SECTION_TRENDING_MOVIES) pendingDiscoverRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingDiscoverRestore?.containerId == DiscoverFocusPolicy.SECTION_TRENDING_MOVIES) pendingDiscoverRestore.horizontalOffset else 0
    )
    val trendingSeriesRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingDiscoverRestore?.containerId == DiscoverFocusPolicy.SECTION_TRENDING_SERIES) pendingDiscoverRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingDiscoverRestore?.containerId == DiscoverFocusPolicy.SECTION_TRENDING_SERIES) pendingDiscoverRestore.horizontalOffset else 0
    )
    val popularMoviesRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingDiscoverRestore?.containerId == DiscoverFocusPolicy.SECTION_POPULAR_MOVIES) pendingDiscoverRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingDiscoverRestore?.containerId == DiscoverFocusPolicy.SECTION_POPULAR_MOVIES) pendingDiscoverRestore.horizontalOffset else 0
    )
    val requestsRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingDiscoverRestore?.containerId == DiscoverFocusPolicy.SECTION_REQUESTS) pendingDiscoverRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingDiscoverRestore?.containerId == DiscoverFocusPolicy.SECTION_REQUESTS) pendingDiscoverRestore.horizontalOffset else 0
    )
    val discoverCoroutineScope = rememberCoroutineScope()

    fun rowStateFor(sectionId: String?): androidx.compose.foundation.lazy.LazyListState? = when (sectionId) {
        DiscoverFocusPolicy.SECTION_TRENDING_MOVIES -> trendingMoviesRowState
        DiscoverFocusPolicy.SECTION_TRENDING_SERIES -> trendingSeriesRowState
        DiscoverFocusPolicy.SECTION_POPULAR_MOVIES -> popularMoviesRowState
        DiscoverFocusPolicy.SECTION_REQUESTS -> requestsRowState
        else -> null
    }

    fun lazyColumnIndexFor(sectionId: String): Int {
        // Index 0 im LazyColumn ist der Hero/Header; danach folgen die nicht-leeren Sektionen in fester Reihenfolge.
        val pos = currentDiscoverSections.indexOfFirst { it.sectionId == sectionId }
        return if (pos >= 0) pos + 1 else 0
    }

    fun closeRequestDialog() {
        onClearRequestFeedback()
        val origin = activeDialogOrigin
        val returnToHero = activeHeroDialogReturn
        selectedInfoItem = null
        activeDialogOrigin = null
        activeHeroDialogReturn = false
        if (returnToHero) {
            discoverCoroutineScope.launch {
                requestFocusSafely(heroFocusRequester)
            }
        } else if (origin != null) {
            pendingDialogRestore = origin
        }
    }

    LaunchedEffect(selectedInfoItem != null) {
        onSecondaryStateChanged(selectedInfoItem != null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onSecondaryStateChanged(false) }
    }

    // Phase 2: Deterministische Fokuswiederherstellung nach Schließen des Request-Dialogs (UX-009-kompatibel)
    LaunchedEffect(pendingDialogRestore) {
        val origin = pendingDialogRestore ?: return@LaunchedEffect
        when (val resolved = DiscoverFocusPolicy.resolveDialogRestoreTarget(origin, currentDiscoverSections)) {
            is DiscoverFocusTarget.MediaItemTarget -> {
                activeDialogRestoreTarget = resolved
                discoverListState.scrollMinimalIfNeeded(lazyColumnIndexFor(resolved.sectionId))
                rowStateFor(resolved.sectionId)?.scrollMinimalIfNeeded(resolved.indexInSection)
                val focused = requestFocusSafely(discoverRestoreFocus)
                if (!focused) {
                    val fallbackFocused = requestFocusSafely(firstMediaFocusRequester)
                    if (!fallbackFocused) requestFocusSafely(discoverFallbackFocus)
                }
                activeDialogRestoreTarget = null
            }
            DiscoverFocusTarget.EmptyFallback,
            DiscoverFocusTarget.WaitForContent -> {
                activeDialogRestoreTarget = null
                requestFocusSafely(discoverFallbackFocus)
            }
        }
        pendingDialogRestore = null
    }

    // DISC-003: back from the sidebar (BACK, or OK on „Entdecken“ again). The page was not rebuilt, so the card that
    // had the focus goes through the dialog restore path (same card, else neighbour / next section).
    LaunchedEffect(sidebarReturnNonce) {
        if (sidebarReturnNonce == initialSidebarReturnNonce || selectedInfoItem != null) return@LaunchedEffect
        val last = lastFocusedCard
        if (last != null) {
            val (sectionId, itemId) = last
            val rowState = rowStateFor(sectionId)
            pendingDialogRestore = DiscoverFocusPolicy.captureDialogOrigin(
                originKey = discoverOriginKey,
                sectionId = sectionId,
                itemId = itemId,
                verticalIndex = discoverListState.firstVisibleItemIndex,
                verticalOffset = discoverListState.firstVisibleItemScrollOffset,
                horizontalIndex = rowState?.firstVisibleItemIndex ?: 0,
                horizontalOffset = rowState?.firstVisibleItemScrollOffset ?: 0,
                sections = currentDiscoverSections
            )
        } else if (presentationFeed.heroItems.isEmpty() || !requestFocusSafely(heroFocusRequester)) {
            if (!requestFocusSafely(firstMediaFocusRequester)) requestFocusSafely(discoverFallbackFocus)
        }
    }

    // Phase 1: Deterministischer Initial-Fokus auf das erste Medienelement bzw. NAV-002-Restore
    LaunchedEffect(pendingDiscoverRestore, loading, currentDiscoverSections) {
        if (selectedInfoItem != null || pendingDialogRestore != null) return@LaunchedEffect
        val ctx = pendingDiscoverRestore
        if (ctx != null) {
            if (discoverRestoreHandled) return@LaunchedEffect
            val targetSection = currentDiscoverSections.firstOrNull { it.sectionId == ctx.containerId }
            val targetItems = targetSection?.itemIds.orEmpty()
            if (targetItems.isEmpty() && loading) return@LaunchedEffect
            discoverRestoreHandled = true
            initialDiscoverFocusApplied = true
            val targetRowState = rowStateFor(ctx.containerId)
            val targetIdx = NavigationFocusStore.resolveTargetIndex(ctx.itemId, targetItems, ctx.horizontalIndex)
            if (targetIdx != null && targetRowState != null) {
                discoverListState.scrollToItem(ctx.verticalIndex.coerceAtLeast(0), ctx.verticalOffset.coerceAtLeast(0))
                targetRowState.scrollToItem(targetIdx)
                val focused = requestFocusSafely(discoverRestoreFocus)
                if (!focused && !requestFocusSafely(firstMediaFocusRequester)) {
                    requestFocusSafely(discoverFallbackFocus)
                }
            } else if (!requestFocusSafely(firstMediaFocusRequester)) {
                requestFocusSafely(discoverFallbackFocus)
            }
            focusStore.consumeRestore(discoverOriginKey)
        } else if (!initialDiscoverFocusApplied) {
            if (DiscoverFocusPolicy.focusesVisibleContentFirst(discoverListState.firstVisibleItemIndex)) {
                // V3: wait (bounded) until the restored list has laid out a poster row, then focus a visible card.
                // Cancelled with the effect when the screen leaves; no retry beyond the frame/time bounds.
                val target = withTimeoutOrNull(DiscoverFocusPolicy.REENTRY_LAYOUT_WAIT_MS) {
                    snapshotFlow {
                        val info = discoverListState.layoutInfo
                        DiscoverFocusPolicy.reentryFocusTarget(
                            visibleItems = info.visibleItemsInfo.map { DiscoverVisibleListItem(it.key, it.offset, it.size) },
                            viewportStart = info.viewportStartOffset,
                            viewportEnd = info.viewportEndOffset,
                            sections = currentDiscoverSections,
                            firstVisibleIndexInRow = { id -> rowStateFor(id)?.let(::firstFullyVisibleIndex) }
                        )
                    }.filterNotNull().first()
                }
                if (target != null) {
                    reentryFocusTarget = target
                    val focused = requestFocusSafely(discoverRestoreFocus, DiscoverFocusPolicy.REENTRY_FOCUS_FRAMES)
                    reentryFocusTarget = null
                    if (focused) {
                        initialDiscoverFocusApplied = true
                        return@LaunchedEffect
                    }
                }
                // No visible card could take focus: back to the top, where hero and first row are the start focus.
                discoverListState.scrollToItem(0)
            }
            if (presentationFeed.heroItems.isNotEmpty()) {
                val focused = requestFocusSafely(heroFocusRequester)
                if (focused) {
                    initialDiscoverFocusApplied = true
                }
            } else {
                when (DiscoverFocusPolicy.resolveInitialFocusTarget(currentDiscoverSections, loading)) {
                    is DiscoverFocusTarget.MediaItemTarget -> {
                        val focused = requestFocusSafely(firstMediaFocusRequester)
                        if (focused) {
                            initialDiscoverFocusApplied = true
                        }
                    }
                    DiscoverFocusTarget.WaitForContent -> {
                        // Feed lädt noch: keinen ungültigen FocusRequester auslösen und nicht auf „Aktualisieren“ vorgreifen.
                    }
                    DiscoverFocusTarget.EmptyFallback -> {
                        initialDiscoverFocusApplied = true
                        requestFocusSafely(discoverFallbackFocus)
                    }
                }
            }
        }
    }

    BackHandler(enabled = selectedInfoItem != null) {
        closeRequestDialog()
    }

    @OptIn(ExperimentalFoundationApi::class)
    val defaultDiscoverBringSpec = LocalBringIntoViewSpec.current
    @OptIn(ExperimentalFoundationApi::class)
    val discoverBringSpec = remember(defaultDiscoverBringSpec, discoverListState) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                if (discoverListState.firstVisibleItemIndex == 0 &&
                    discoverListState.firstVisibleItemScrollOffset == 0 &&
                    offset >= 0f &&
                    offset + size <= containerSize
                ) {
                    return 0f
                }
                return defaultDiscoverBringSpec.calculateScrollDistance(offset, size, containerSize)
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    androidx.compose.runtime.CompositionLocalProvider(LocalBringIntoViewSpec provides discoverBringSpec) {
        // Chromatic Environment (M4): fixed Discover room, the stage shows the active hero artwork.
        val artworkOnStage = LocalEnvironmentHost.current != null
        val density = androidx.compose.ui.platform.LocalDensity.current
        val heroScrollPx = with(density) { (DiscoverHeroHeight + 20.dp).toPx() }
        val stageHeightPx = with(density) { ChromaticEnvironmentDefaults.StageHeight.toPx() }
        val heroMedia = presentationFeed.heroItems.map { it.item }
        val activeHeroMedia = heroMedia.getOrNull(activeHeroIndex)
        val heroNeighbours = if (heroMedia.size > 1) {
            val i = activeHeroIndex.coerceIn(0, heroMedia.lastIndex)
            listOf(heroMedia[(i + 1) % heroMedia.size]) // the rotation goes forward; keep only one scene warm
        } else {
            emptyList()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (artworkOnStage) Modifier else Modifier.background(CinemaColors.Obsidian))
        ) {
        ChromaticHeroBackdrop(
            item = activeHeroMedia,
            routeEnvironment = RouteEnvironments.Discover,
            preload = heroNeighbours,
            offsetY = {
                when (discoverListState.firstVisibleItemIndex) {
                    0 -> -discoverListState.firstVisibleItemScrollOffset.toFloat()
                    1 -> -(heroScrollPx + discoverListState.firstVisibleItemScrollOffset)
                    else -> -stageHeightPx
                }
            }
        )
        LazyColumn(
            state = discoverListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = if (presentationFeed.heroItems.isNotEmpty()) 0.dp else 36.dp,
                bottom = 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (presentationFeed.heroItems.isNotEmpty()) {
                item(key = "discover_hero", contentType = "hero") {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        VelvetHeroSlider(
                            slides = presentationFeed.heroItems.map { it.item },
                            logoStates = heroLogos,
                            activeIndex = activeHeroIndex,
                            onPreviousSlide = {
                                activeHeroIndex = if (activeHeroIndex == 0) {
                                    presentationFeed.heroItems.lastIndex
                                } else {
                                    activeHeroIndex - 1
                                }
                            },
                            onNextSlide = {
                                activeHeroIndex = (activeHeroIndex + 1) % presentationFeed.heroItems.size
                            },
                            onOpenSlide = { clicked ->
                                presentationFeed.heroItems.firstOrNull { it.item.id == clicked.id }?.let { di ->
                                    // M5 P6: same card navigation as the rows; series keep the season dialog until SE3.
                                    when (RequestsCardNavigation.actionFor(di.item, di.availableInPlex, di.plexMatch)) {
                                        RequestsCardAction.OPEN_PLEX -> onOpenPlexItem(di.item)
                                        RequestsCardAction.ROUTE -> onOpenRequestsCard(di)
                                        RequestsCardAction.SERIES_LEGACY -> if (opensRequestDialog(di.item, di.availableInPlex)) {
                                            onClearRequestFeedback()
                                            activeHeroDialogReturn = true
                                            selectedInfoItem = di
                                        }
                                        RequestsCardAction.NONE -> Unit
                                    }
                                }
                            },
                            heroHeight = DiscoverHeroHeight,
                            contentTopPadding = 88.dp,
                            showOverview = true,
                            artworkOnStage = artworkOnStage,
                            heroFocusRequester = heroFocusRequester,
                            downFocusRequester = if (firstSectionId != null) firstMediaFocusRequester else null,
                            onHeroFocused = {
                                lastFocusedCard = null
                                if (discoverListState.firstVisibleItemIndex > 0 || discoverListState.firstVisibleItemScrollOffset > 0) {
                                    discoverCoroutineScope.launch {
                                        withFrameNanos { }
                                        discoverListState.animateScrollToItem(0, 0)
                                    }
                                }
                            }
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopStart)
                                .padding(horizontal = CinemaTheme.spacing.screenHorizontal, vertical = 20.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(DesignR.string.nav_discover),
                                color = CinemaColors.TextPrimary,
                                fontFamily = ManropeFontFamily,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold
                            )
                            DiscoverPlexUnknownLine(feed.plexCatalogStatus)
                        }
                    }
                }
            } else {
                item(key = "discover_header", contentType = "header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CinemaTheme.spacing.screenHorizontal),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(DesignR.string.nav_discover),
                            color = CinemaColors.TextPrimary,
                            fontFamily = ManropeFontFamily,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold
                        )
                        DiscoverPlexUnknownLine(feed.plexCatalogStatus, Modifier.weight(1f, fill = false).padding(start = 16.dp))
                    }
                }
            }

            if (signIn != null) {
                item(key = "discover_sign_in", contentType = "sign_in") {
                    RequestsSignInCard(
                        connection = signIn,
                        onSignIn = onSignInWithPlex,
                        buttonFocusRequester = discoverFallbackFocus
                    )
                }
            } else if (loading && !presentationFeed.hasAnyContent) {
                item(key = "discover_loading", contentType = "loading") {
                    // Joe 2026-12-07: loading circle with its message instead of a text line.
                    com.plexcinema.core.designsystem.components.CinemaStatusIndicator(
                        text = stringResource(DesignR.string.discover_loading),
                        modifier = Modifier
                            .fillParentMaxHeight(0.7f)
                            .focusRequester(discoverFallbackFocus)
                            .focusable()
                    )
                }
            } else if (!presentationFeed.hasAnyContent) {
                item(key = "discover_empty", contentType = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CinemaTheme.spacing.screenHorizontal)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CinemaColors.SurfaceDark)
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                            // Without „Aktualisieren“ the empty card holds the focus, so BACK/LEFT reach the sidebar.
                            .focusRequester(discoverFallbackFocus)
                            .focusable()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = feed.trendingError ?: stringResource(DesignR.string.discover_empty_title),
                            color = CinemaColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(DesignR.string.discover_empty_hint),
                            color = CinemaColors.TextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                val openDiscoverRowItem: (DiscoverItem, String, androidx.compose.foundation.lazy.LazyListState) -> Unit = { di, containerId, rowState ->
                    // M5 P6 (E-S-1): matched cards and Requests movies go through the SE2 router (Plex only when
                    // certain or verified, else the Requests movie page); series keep the season dialog until SE3.
                    val action = RequestsCardNavigation.actionFor(di.item, di.availableInPlex, di.plexMatch)
                    if (action == RequestsCardAction.OPEN_PLEX || action == RequestsCardAction.ROUTE) {
                        focusStore.save(
                            NavigationFocusContext(
                                originKey = discoverOriginKey,
                                itemId = di.item.id,
                                containerId = containerId,
                                verticalIndex = discoverListState.firstVisibleItemIndex,
                                verticalOffset = discoverListState.firstVisibleItemScrollOffset,
                                horizontalIndex = rowState.firstVisibleItemIndex,
                                horizontalOffset = rowState.firstVisibleItemScrollOffset
                            )
                        )
                        if (action == RequestsCardAction.ROUTE) onOpenRequestsCard(di) else onOpenPlexItem(di.item)
                    } else if (action == RequestsCardAction.SERIES_LEGACY && opensRequestDialog(di.item, di.availableInPlex)) {
                        onClearRequestFeedback()
                        activeDialogOrigin = DiscoverFocusPolicy.captureDialogOrigin(
                            originKey = discoverOriginKey,
                            sectionId = containerId,
                            itemId = DiscoverFocusPolicy.stableDiscoverItemId(di.item),
                            verticalIndex = discoverListState.firstVisibleItemIndex,
                            verticalOffset = discoverListState.firstVisibleItemScrollOffset,
                            horizontalIndex = rowState.firstVisibleItemIndex,
                            horizontalOffset = rowState.firstVisibleItemScrollOffset,
                            sections = currentDiscoverSections
                        )
                        selectedInfoItem = di
                    }
                }

                fun resolveRowRestoreIndex(sectionId: String, itemIds: List<String>): Int? = when {
                    activeDialogRestoreTarget?.sectionId == sectionId -> activeDialogRestoreTarget?.indexInSection
                    reentryFocusTarget?.sectionId == sectionId -> reentryFocusTarget?.indexInSection
                    pendingDiscoverRestore?.containerId == sectionId -> NavigationFocusStore.resolveTargetIndex(
                        pendingDiscoverRestore.itemId,
                        itemIds,
                        pendingDiscoverRestore.horizontalIndex
                    )
                    else -> null
                }

                if (presentationFeed.trendingMovies.isNotEmpty()) {
                    item(key = DiscoverFocusPolicy.listKeyFor(DiscoverFocusPolicy.SECTION_TRENDING_MOVIES), contentType = "poster_row") {
                        val sectionId = DiscoverFocusPolicy.SECTION_TRENDING_MOVIES
                        val byId = remember(presentationFeed.trendingMovies) { presentationFeed.trendingMovies.associateBy { it.item.id } }
                        val restoreIdx = resolveRowRestoreIndex(sectionId, presentationFeed.trendingMovies.map { it.item.id })
                        CinemaMediaRow(
                            title = stringResource(DesignR.string.discover_row_trending_movies),
                            items = presentationFeed.trendingMovies.map { it.item },
                            showAvailability = false,
                            firstItemFocusRequester = if (firstSectionId == sectionId) firstMediaFocusRequester else null,
                            listState = trendingMoviesRowState,
                            restoreItemIndex = restoreIdx,
                            restoreItemFocusRequester = discoverRestoreFocus,
                            onItemClick = { clicked -> byId[clicked.id]?.let { openDiscoverRowItem(it, sectionId, trendingMoviesRowState) } },
                            onItemFocused = { lastFocusedCard = sectionId to it.id }
                        )
                    }
                }

                if (presentationFeed.trendingSeries.isNotEmpty()) {
                    item(key = DiscoverFocusPolicy.listKeyFor(DiscoverFocusPolicy.SECTION_TRENDING_SERIES), contentType = "poster_row") {
                        val sectionId = DiscoverFocusPolicy.SECTION_TRENDING_SERIES
                        val byId = remember(presentationFeed.trendingSeries) { presentationFeed.trendingSeries.associateBy { it.item.id } }
                        val restoreIdx = resolveRowRestoreIndex(sectionId, presentationFeed.trendingSeries.map { it.item.id })
                        CinemaMediaRow(
                            title = stringResource(DesignR.string.discover_row_trending_series),
                            items = presentationFeed.trendingSeries.map { it.item },
                            showAvailability = false,
                            firstItemFocusRequester = if (firstSectionId == sectionId) firstMediaFocusRequester else null,
                            listState = trendingSeriesRowState,
                            restoreItemIndex = restoreIdx,
                            restoreItemFocusRequester = discoverRestoreFocus,
                            onItemClick = { clicked -> byId[clicked.id]?.let { openDiscoverRowItem(it, sectionId, trendingSeriesRowState) } },
                            onItemFocused = { lastFocusedCard = sectionId to it.id }
                        )
                    }
                }

                if (presentationFeed.popularMovies.isNotEmpty()) {
                    item(key = DiscoverFocusPolicy.listKeyFor(DiscoverFocusPolicy.SECTION_POPULAR_MOVIES), contentType = "poster_row") {
                        val sectionId = DiscoverFocusPolicy.SECTION_POPULAR_MOVIES
                        val byId = remember(presentationFeed.popularMovies) { presentationFeed.popularMovies.associateBy { it.item.id } }
                        val restoreIdx = resolveRowRestoreIndex(sectionId, presentationFeed.popularMovies.map { it.item.id })
                        CinemaMediaRow(
                            title = stringResource(DesignR.string.discover_row_popular_movies),
                            items = presentationFeed.popularMovies.map { it.item },
                            showAvailability = false,
                            firstItemFocusRequester = if (firstSectionId == sectionId) firstMediaFocusRequester else null,
                            listState = popularMoviesRowState,
                            restoreItemIndex = restoreIdx,
                            restoreItemFocusRequester = discoverRestoreFocus,
                            onItemClick = { clicked -> byId[clicked.id]?.let { openDiscoverRowItem(it, sectionId, popularMoviesRowState) } },
                            onItemFocused = { lastFocusedCard = sectionId to it.id }
                        )
                    }
                }

                if (presentationFeed.requests.isNotEmpty()) {
                    item(key = DiscoverFocusPolicy.listKeyFor(DiscoverFocusPolicy.SECTION_REQUESTS), contentType = "poster_row") {
                        val sectionId = DiscoverFocusPolicy.SECTION_REQUESTS
                        val byId = remember(requestMediaItems, presentationFeed.requests, feed.requestPlexMatches) {
                            requestMediaItems.zip(presentationFeed.requests).associate { (media, req) ->
                                // M5 K2: the card keeps its Requests look; a Plex match from the feed makes OK open Plex.
                                val match = feed.requestPlexMatches[req.requestId]
                                media.id to DiscoverItem(
                                    item = media,
                                    availableInPlex = match != null,
                                    plexMatch = match
                                )
                            }
                        }
                        val restoreIdx = resolveRowRestoreIndex(sectionId, requestMediaItems.map { it.id })
                        CinemaMediaRow(
                            title = stringResource(DesignR.string.discover_row_my_requests, presentationFeed.requests.size),
                            items = requestMediaItems,
                            showAvailability = false,
                            firstItemFocusRequester = if (firstSectionId == sectionId) firstMediaFocusRequester else null,
                            listState = requestsRowState,
                            restoreItemIndex = restoreIdx,
                            restoreItemFocusRequester = discoverRestoreFocus,
                            onItemClick = { clicked ->
                                byId[clicked.id]?.let { openDiscoverRowItem(it, sectionId, requestsRowState) }
                            },
                            onItemFocused = { lastFocusedCard = sectionId to it.id }
                        )
                    }
                } else if (feed.requestsError != null) {
                    item(key = "discover_requests_error", contentType = "error") {
                        Text(
                            text = stringResource(DesignR.string.discover_requests_error, feed.requestsError.orEmpty()),
                            color = CinemaColors.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = CinemaTheme.spacing.screenHorizontal)
                        )
                    }
                }
            }
        }

        val rawInfo = selectedInfoItem
        if (rawInfo != null) {
            val liveInfo = remember(rawInfo, feed) {
                val allDiscoverItems = feed.trendingMovies + feed.trendingSeries + feed.popularMovies + feed.popularSeries
                allDiscoverItems.firstOrNull {
                    it.item.id == rawInfo.item.id ||
                        (rawInfo.item.externalIds.tmdbId != null &&
                            it.item.externalIds.tmdbId == rawInfo.item.externalIds.tmdbId &&
                            it.item.type == rawInfo.item.type)
                } ?: rawInfo
            }
            // Series: season selection, then the compact confirmation; movies: compact confirmation only.
            if (liveInfo.item.type == MediaType.SERIES) {
                SeerrRequestDialog(
                    item = liveInfo.item,
                    availableInPlex = liveInfo.availableInPlex,
                    statusEyebrow = localizedDiscoverStatusLabel(liveInfo.requestsStatus),
                    tvSeasonsState = tvSeasonsState,
                    requestFeedback = requestFeedback,
                    onLoadTvSeasons = onLoadTvSeasons,
                    onRequestMovie = onRequestSeerrItem,
                    onRequestTvSeasons = onRequestTvSeasons,
                    onDismiss = ::closeRequestDialog
                )
            } else {
                SeerrRequestConfirmDialog(
                    item = liveInfo.item,
                    requestFeedback = requestFeedback,
                    onConfirm = onRequestSeerrItem,
                    onDismiss = ::closeRequestDialog
                )
            }
        }
    }
    }
}

/**
 * A6 (S3, OE-02): page hint while the Plex catalog behind Discover is incomplete. A status line beside the title,
 * not focusable (CD: AVAILABILITY_UNKNOWN only as status line); the A6 re-entry load is the way out.
 */
@Composable
private fun DiscoverPlexUnknownLine(catalogStatus: SearchSourceStatus, modifier: Modifier = Modifier) {
    if (catalogStatus == SearchSourceStatus.OK) return
    VelvetStateStatusLine(variant = VelvetStateVariant.AVAILABILITY_UNKNOWN, modifier = modifier)
}

/** Status word from the central Requests status policy (M5 P4); null = Plex title. */
@Composable
private fun localizedDiscoverStatusLabel(kind: RequestsStatusKind?): String = stringResource(cardStatusLabelRes(kind))

sealed interface SeerrRequestFeedback {
    data object Idle : SeerrRequestFeedback
    data class Submitting(val itemTitle: String) : SeerrRequestFeedback
    data class Success(val itemTitle: String, val newStatus: AvailabilityStatus) : SeerrRequestFeedback
    data class Error(val itemTitle: String, val message: String) : SeerrRequestFeedback
}

internal fun applyAvailabilityToSearchResult(
    result: UnifiedSearchResult,
    tmdbId: Long,
    mediaType: MediaType,
    newStatus: AvailabilityStatus
): UnifiedSearchResult {
    fun MediaItem.matchesTarget(): Boolean =
        plexRef == null && externalIds.tmdbId == tmdbId && type == mediaType

    val updatedSeerr = result.seerrMatches.map { item ->
        if (item.matchesTarget()) item.copy(availability = newStatus) else item
    }
    val updatedCombined = result.combinedMatches.map { entry ->
        if (entry.source == UnifiedSearchSource.SEERR && entry.item.matchesTarget()) {
            entry.copy(
                item = entry.item.copy(availability = newStatus),
                canRequest = newStatus.isRequestable
            )
        } else {
            entry
        }
    }
    return result.copy(
        seerrMatches = updatedSeerr,
        combinedMatches = updatedCombined
    )
}

internal fun applyAvailabilityToDiscoverFeed(
    feed: DiscoverFeedResult,
    tmdbId: Long,
    mediaType: MediaType,
    newStatus: AvailabilityStatus
): DiscoverFeedResult {
    fun List<DiscoverItem>.updateList(): List<DiscoverItem> = map { entry ->
        if (!entry.availableInPlex &&
            entry.item.plexRef == null &&
            entry.item.externalIds.tmdbId == tmdbId &&
            entry.item.type == mediaType
        ) {
            entry.copy(
                item = entry.item.copy(availability = newStatus)
            )
        } else {
            entry
        }
    }
    return feed.copy(
        trendingMovies = feed.trendingMovies.updateList(),
        trendingSeries = feed.trendingSeries.updateList(),
        popularMovies = feed.popularMovies.updateList(),
        popularSeries = feed.popularSeries.updateList()
    )
}

private val PreviewNavItems = listOf(
    NavDestinationItem("home", "Home"),
    NavDestinationItem("library", "Meine Bibliothek"),
    NavDestinationItem("discover", "Entdecken"),
    NavDestinationItem("search", "Suche"),
    NavDestinationItem("settings", "Einstellungen")
)

@TvPreview
@Composable
private fun SearchScreenPreview() {
    PlexCinemaTheme {
        Box(modifier = Modifier.fillMaxSize().background(CinemaColors.Obsidian)) {
            SearchScreenContent(
                query = "Dune",
                result = UnifiedSearchResult(
                    plexMatches = listOf(TvPreviewSampleData.dune, TvPreviewSampleData.bladeRunner),
                    seerrMatches = TvPreviewSampleData.discoverItems
                ),
                onQueryChange = {},
                onOpenPlexItem = {},
                onRequestSeerrItem = {}
            )
            CinematicTopBar(
                destinations = PreviewNavItems,
                currentRoute = "search",
                onSelectRoute = {},
                solidBackground = true,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

@TvPreview
@Composable
private fun DiscoveryScreenPreview() {
    PlexCinemaTheme {
        Box(modifier = Modifier.fillMaxSize().background(CinemaColors.Obsidian)) {
            DiscoveryScreenContent(
                feed = DiscoverFeedResult(
                    trendingMovies = TvPreviewSampleData.discoverItems.map {
                        DiscoverItem(it, availableInPlex = false)
                    }
                )
            )
            CinematicTopBar(
                destinations = PreviewNavItems,
                currentRoute = "discover",
                onSelectRoute = {},
                solidBackground = true,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

/** V3: first card of a row that is fully inside the row's viewport (focusing it does not scroll the row). */
private fun firstFullyVisibleIndex(rowState: androidx.compose.foundation.lazy.LazyListState): Int {
    val info = rowState.layoutInfo
    return info.visibleItemsInfo.firstOrNull { it.offset >= info.viewportStartOffset }?.index ?: rowState.firstVisibleItemIndex
}

/**
 * Joe 2026-12-08: Discover without a working Seerr session. One Velvet card with „Mit Plex anmelden“; the app's own
 * Plex sign-in is used, so the viewer never types a password or token. The line under the text says why.
 */
@Composable
private fun RequestsSignInCard(
    connection: com.plexcinema.domain.model.SeerrConnectionSnapshot,
    onSignIn: () -> Unit,
    buttonFocusRequester: FocusRequester
) {
    val busy = connection.status == com.plexcinema.domain.model.SeerrConnectionStatus.CONNECTING
    val reason = when (connection.problem) {
        com.plexcinema.domain.model.SeerrSessionProblem.UNREACHABLE ->
            AppText.pick("Der Requests-Server ist gerade nicht erreichbar.", "The Requests server can't be reached right now.")
        com.plexcinema.domain.model.SeerrSessionProblem.SIGN_IN_FAILED ->
            AppText.pick("Die Anmeldung mit Plex hat nicht geklappt. Bitte versuche es noch einmal.", "Signing in with Plex didn't work. Please try again.")
        com.plexcinema.domain.model.SeerrSessionProblem.SESSION_EXPIRED ->
            AppText.pick("Deine Sitzung ist abgelaufen. Bitte melde dich erneut an.", "Your session has expired. Please sign in again.")
        com.plexcinema.domain.model.SeerrSessionProblem.NO_PERMISSION ->
            AppText.pick("Dein Plex-Konto hat auf diesem Requests-Server keinen Zugang.", "Your Plex account has no access to this Requests server.")
        null -> null
    }
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CinemaTheme.spacing.screenHorizontal, vertical = 24.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(CinemaColors.SurfaceDark, CinemaColors.Obsidian.copy(alpha = 0.92f))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .padding(horizontal = 40.dp, vertical = 36.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(0.62f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = AppText.pick("Mit Plex bei Requests anmelden", "Sign in to Requests with Plex"),
                color = CinemaColors.TextPrimary,
                fontFamily = ManropeFontFamily,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = AppText.pick(
                    "Entdecke neue Filme und Serien und frag sie direkt an. Die Anmeldung nutzt dein Plex-Konto aus Plexflix.",
                    "Discover new movies and series and request them right away. Sign-in uses the Plex account of Plexflix."
                ),
                color = CinemaColors.TextSecondary,
                fontSize = 16.sp
            )
            if (reason != null) {
                Text(text = reason, color = CinemaColors.TextMuted, fontSize = 14.sp)
            }
            Spacer(Modifier.height(8.dp))
            com.plexcinema.core.designsystem.components.HeroActionButton(
                label = if (busy) AppText.pick("Anmeldung läuft …", "Signing in …") else AppText.pick("Mit Plex anmelden", "Sign in with Plex"),
                onClick = { if (!busy) onSignIn() },
                primary = true,
                modifier = Modifier.focusRequester(buttonFocusRequester)
            )
        }
    }
}
