package com.plexcinema.features.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.DetailSeedStore
import com.plexcinema.domain.model.DetailStartFocus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SeerrHeroInfo
import com.plexcinema.domain.model.SeerrMediaDetail
import com.plexcinema.domain.model.SeerrSeasonSelectionPolicy
import com.plexcinema.domain.model.SeerrTvSeason
import com.plexcinema.domain.model.detailStartFocus
import com.plexcinema.domain.model.seerrHeroInfo
import com.plexcinema.domain.model.toHeroItem
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.usecase.DetailEnrichmentUseCase
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.domain.usecase.PlexCatalogLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Seerr detail for movies (M5 SE2d) and, since SE3, series (design 11.3: season list with selection). Loads one shared Seerr detail (SE1 cache), cast, logo and similar titles.
 *
 * Requests: this ViewModel never calls the repository's request functions. „Film anfragen“ only opens the
 * compact confirmation dialog ([onRequestAction], series: [onRequestSelectedSeasons]); its „Ja“ calls
 * [onDialogConfirmed], the only path to the [SeerrRequestCoordinator]. Success closes the dialog; an error stays in
 * it for another try or „Abbrechen“. A selection that was never sent is dropped without asking (design 11.6).
 */
@HiltViewModel
class SeerrDetailViewModel @Inject constructor(
    private val seerrRepository: SeerrRepository,
    private val enrichment: DetailEnrichmentUseCase,
    private val requestCoordinator: SeerrRequestCoordinator,
    private val router: SeerrDetailRouter,
    private val logoResolver: com.plexcinema.domain.usecase.RequestsTitleLogoResolver,
    private val catalogLoader: PlexCatalogLoader,
) : ViewModel() {

    enum class Phase { LOADING, LOADED, ERROR }

    data class UiState(
        val tmdbId: Long = 0L,
        val mediaType: MediaType = MediaType.MOVIE,
        val seed: MediaItem? = null,
        val phase: Phase = Phase.LOADING,
        val detail: SeerrMediaDetail? = null,
        val logoUrl: String? = null,
        val logoResolved: Boolean = false,
        val cast: List<CastMember> = emptyList(),
        val similar: List<DiscoverItem> = emptyList(),
        val similarLoading: Boolean = false,
        val showRequestDialog: Boolean = false,
        val requestFeedback: SeerrRequestFeedback = SeerrRequestFeedback.Idle,
        /** Series only: selected season numbers (design 11.3); never sent without the confirmation. */
        val selectedSeasons: Set<Int> = emptySet(),
        /** A6 (S6): Plex availability of this title from the shared catalog; null until evaluated. */
        val plexAvailability: PlexAvailability? = null,
    ) {
        /** H4: seasons may be selected and requested only when the title is confirmed absent from Plex. */
        val requestsAllowed: Boolean get() = plexAvailability == PlexAvailability.NOT_IN_PLEX

        val isSeries: Boolean get() = mediaType == MediaType.SERIES

        /** Series seasons in display order: regular seasons ascending, specials last (design 11.3). */
        val seasons: List<SeerrTvSeason>
            get() = detail?.seasons.orEmpty().sortedWith(compareBy({ it.isSpecial }, { it.seasonNumber }))

        /** Seasons sent with „Anfragen (n)“: only requestable ones (policy), in ascending order. */
        val validSelection: List<Int>?
            get() = SeerrSeasonSelectionPolicy.resolveValidSelection(seasons, selectedSeasons)

        /** Seed while loading, then the mapped detail; logo once known. */
        val heroItem: MediaItem?
            get() = (detail?.toHeroItem(seed) ?: seed)?.let { item -> logoUrl?.let { item.copy(logoUrl = it) } ?: item }

        /** Status, meta line and action only after the detail request finished (seed status is a guess). */
        val heroInfo: SeerrHeroInfo?
            get() = when (phase) {
                Phase.LOADING -> null
                Phase.LOADED -> detail?.let { seerrHeroInfo(it, seed ?: it.toHeroItem(null), plexAvailability) }
                Phase.ERROR -> seerrHeroInfo(null, seed ?: placeholder(tmdbId, mediaType), plexAvailability)
            }

        /** The hero shows an action (also the greyed-out „Angefragt“, which keeps the focus target). */
        val hasRequestAction: Boolean get() = heroInfo?.requestLabel != null
        /** The action can still request something (not „Angefragt“). */
        val canRequest: Boolean get() = hasRequestAction && heroInfo?.requestDone != true

        /** Where the page focus starts once loading is done; null while it is still open. */
        val startFocus: DetailStartFocus?
            get() = when {
                phase == Phase.LOADING -> null
                hasRequestAction -> DetailStartFocus.ACTION
                cast.isNotEmpty() -> DetailStartFocus.FIRST_CAST
                similarLoading -> null
                else -> detailStartFocus(hasAction = false, castCount = 0, similarCount = similar.size)
            }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var loadJob: Job? = null
    private var routeJob: Job? = null

    fun load(tmdbId: Long, mediaType: MediaType = MediaType.MOVIE) {
        if (_state.value.tmdbId == tmdbId && _state.value.mediaType == mediaType && loadJob != null) return
        loadJob?.cancel()
        // One seed key for both types (`seerr:<id>`, as the rest of the app expects); TMDB movie and TV ids overlap,
        // so a seed of the other type is ignored.
        val seed = DetailSeedStore.peek(seedKey(tmdbId, mediaType))?.takeIf { it.type == mediaType }
        _state.value = UiState(tmdbId = tmdbId, mediaType = mediaType, seed = seed, logoUrl = seed?.logoUrl?.takeIf { it.isNotBlank() })
        loadJob = viewModelScope.launch {
            // A6 (S6): the same catalog and policy as Discover, on every load (also after a process restart).
            val catalogDef = async { catalogLoader.load() }
            when (val res = seerrRepository.getMediaDetail(tmdbId, mediaType)) {
                is AppResult.Error -> {
                    _state.update { it.copy(phase = Phase.ERROR) }
                    // Similar titles need nothing from the detail; cast and logo need the same (failed) request.
                    seed?.let { loadSimilar(it) }
                }
                is AppResult.Success -> {
                    val detail = res.data
                    val plex = catalogDef.await().availabilityOf(detail.toHeroItem(seed)).availability
                    _state.update { it.copy(phase = Phase.LOADED, detail = detail, plexAvailability = plex) }
                    launch {
                        // REQ-001: like the Home hero – real logo (Seerr/TMDB, else Plex online), else the Manrope title.
                        val logo = kotlinx.coroutines.withTimeoutOrNull(LOGO_TIMEOUT_MS) { logoResolver.resolve(tmdbId, mediaType, "de") }
                        _state.update { it.copy(logoUrl = it.logoUrl ?: logo?.takeIf { url -> url.isNotBlank() }, logoResolved = true) }
                    }
                    launch {
                        val cast = (seerrRepository.getMediaCast(tmdbId, mediaType) as? AppResult.Success)?.data.orEmpty()
                        _state.update { it.copy(cast = cast.take(MAX_CAST)) }
                    }
                    loadSimilar(detail.toHeroItem(seed))
                }
            }
        }
    }

    private suspend fun loadSimilar(source: MediaItem) {
        _state.update { it.copy(similarLoading = true) }
        val similar = runCatching { enrichment.loadSimilar(source) }.getOrDefault(emptyList())
        _state.update { it.copy(similar = similar, similarLoading = false) }
    }

    /** „Film anfragen“: opens the existing dialog, nothing else. Series use [onRequestSelectedSeasons]. */
    fun onRequestAction() {
        if (_state.value.isSeries) return
        if (_state.value.canRequest) _state.update { it.copy(showRequestDialog = true) }
    }

    /** OK on a season row: toggles only requestable seasons (`SeerrSeasonSelectionPolicy.toggleSeason`). */
    fun toggleSeason(season: SeerrTvSeason) {
        if (_state.value.requestFeedback is SeerrRequestFeedback.Submitting || !_state.value.requestsAllowed) return
        _state.update { it.copy(selectedSeasons = SeerrSeasonSelectionPolicy.toggleSeason(it.selectedSeasons, season)) }
    }

    /** „Alle Staffeln“: all requestable regular seasons, specials excluded (E-M5-12). */
    fun selectAllSeasons() {
        if (_state.value.requestFeedback is SeerrRequestFeedback.Submitting || !_state.value.requestsAllowed) return
        _state.update { it.copy(selectedSeasons = SeerrSeasonSelectionPolicy.selectAllRegularSelectable(it.seasons)) }
    }

    fun clearSeasonSelection() {
        if (_state.value.requestFeedback is SeerrRequestFeedback.Submitting) return
        _state.update { it.copy(selectedSeasons = emptySet()) }
    }

    /** „Anfragen (n)“: opens the confirmation only with a valid selection; nothing is sent here. */
    fun onRequestSelectedSeasons() {
        val current = _state.value
        if (!current.isSeries || !current.requestsAllowed || current.validSelection.isNullOrEmpty()) return
        _state.update { it.copy(showRequestDialog = true, requestFeedback = SeerrRequestFeedback.Idle) }
    }

    fun onDialogDismissed() {
        _state.update { it.copy(showRequestDialog = false, requestFeedback = SeerrRequestFeedback.Idle) }
    }

    /** Called only by the confirmation dialog's „Ja“. A second „Ja“ while sending is ignored. */
    fun onDialogConfirmed(item: MediaItem) {
        if (_state.value.requestFeedback is SeerrRequestFeedback.Submitting) return
        viewModelScope.launch {
            val current = _state.value
            val onSubmitting = {
                _state.update { it.copy(requestFeedback = SeerrRequestFeedback.Submitting(item.title)) }
            }
            val outcome = if (current.isSeries) {
                requestCoordinator.requestSeasons(
                    item = item,
                    selectedSeasons = current.selectedSeasons.toList(),
                    loadedSeasons = current.seasons,
                    onSubmitting = onSubmitting
                )
            } else {
                requestCoordinator.requestItem(item, onSubmitting = onSubmitting)
            }
            when (outcome) {
                is SeerrRequestCoordinator.Outcome.AlreadyInFlight -> Unit
                is SeerrRequestCoordinator.Outcome.Rejected ->
                    _state.update { it.copy(requestFeedback = SeerrRequestFeedback.Error(outcome.title, outcome.message)) }
                is SeerrRequestCoordinator.Outcome.Failed ->
                    _state.update { it.copy(requestFeedback = SeerrRequestFeedback.Error(outcome.title, outcome.error.message)) }
                is SeerrRequestCoordinator.Outcome.Success -> {
                    // The status changes at once (the action disappears); the reload after the cleared cache confirms it.
                    _state.update {
                        val detail = it.detail
                        it.copy(
                            detail = when {
                                detail == null -> null
                                // Series (11.3): requested rows switch in place; the series status follows the reload.
                                it.isSeries -> detail.copy(
                                    seasons = SeerrSeasonSelectionPolicy.applyRequestedStatus(detail.seasons, outcome.seasons, outcome.newStatus)
                                )
                                else -> detail.copy(status = outcome.newStatus)
                            },
                            requestFeedback = SeerrRequestFeedback.Success(outcome.title, outcome.newStatus),
                            showRequestDialog = false,
                            selectedSeasons = emptySet(),
                        )
                    }
                    val reloaded = seerrRepository.getMediaDetail(outcome.tmdbId, outcome.mediaType)
                    if (reloaded is AppResult.Success && reloaded.data.tmdbId == _state.value.tmdbId) {
                        _state.update { it.copy(detail = reloaded.data) }
                    }
                }
            }
        }
    }

    /** A similar card: [SeerrDetailRouter] decides, at most one read-only Plex request per click. */
    fun openSimilar(card: DiscoverItem, onRoute: (SeerrRoute) -> Unit) {
        if (routeJob?.isActive == true) return
        routeJob = viewModelScope.launch { onRoute(router.resolve(card)) }
    }

    companion object {
        private const val MAX_CAST = 15
        private const val LOGO_TIMEOUT_MS = 4_000L
        @Suppress("UNUSED_PARAMETER")
        fun seedKey(tmdbId: Long, mediaType: MediaType = MediaType.MOVIE) = "seerr:$tmdbId"
        private fun placeholder(tmdbId: Long, mediaType: MediaType) = MediaItem(
            id = "seerr:$tmdbId", title = "", year = null, type = mediaType, overview = "", runtimeMinutes = null,
        )
    }
}
