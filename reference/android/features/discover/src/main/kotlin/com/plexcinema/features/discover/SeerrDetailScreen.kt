package com.plexcinema.features.discover

import com.plexcinema.core.designsystem.components.RequestsBlockedGrey
import com.plexcinema.core.designsystem.components.RequestsStatusSymbolIcon
import com.plexcinema.core.designsystem.components.requestsStatusColor
import com.plexcinema.domain.usecase.RequestsStatusPolicy
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaPillButton
import com.plexcinema.core.designsystem.components.PlexTitleLogoOrText
import com.plexcinema.core.designsystem.detail.CastPortraitRow
import com.plexcinema.core.designsystem.detail.DetailRow
import com.plexcinema.core.designsystem.detail.MetaLine
import com.plexcinema.core.designsystem.detail.MovieDetailGeometry
import com.plexcinema.core.designsystem.detail.MovieTitleAnchor
import com.plexcinema.core.designsystem.detail.PosterOnlyArtwork
import com.plexcinema.core.designsystem.detail.SimilarContentRow
import com.plexcinema.core.designsystem.detail.SynopsisText
import com.plexcinema.core.designsystem.detail.TITLE_MAX_WIDTH
import com.plexcinema.core.designsystem.detail.detailTitleStyle
import com.plexcinema.core.designsystem.environment.ChromaticHeroBackdrop
import com.plexcinema.core.designsystem.environment.LocalEnvironmentHost
import com.plexcinema.core.designsystem.navigation.LocalNavigationFocusStore
import com.plexcinema.core.designsystem.navigation.requestFocusSafely
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.core.designsystem.components.VelvetStateStatusLine
import com.plexcinema.core.designsystem.components.VelvetStateVariant
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.DetailAction
import com.plexcinema.domain.model.DetailBackStep
import com.plexcinema.domain.model.DetailStartFocus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.NavigationFocusContext
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.domain.model.SeerrHeroInfo
import com.plexcinema.domain.model.SeerrSeasonSelectionPolicy
import com.plexcinema.domain.model.detailBackStep
import com.plexcinema.domain.usecase.TitleLogoState
import kotlinx.coroutines.launch

/**
 * Requests detail pages `seerr/movie/{tmdbId}` (M5 SE2d, design 11.2) and `seerr/tv/{tmdbId}` (M5 SE3, design 11.3).
 * Same room, stage, hero geometry and rows as the Plex detail pages; only the status line and the request action
 * differ. Plex and Requests stay separate: no Plex progress, no play actions, no tech chips here.
 * - Movie: „Film anfragen“ opens a compact confirmation (the exit dialog component); only its „Ja“ sends a request.
 * - Series: „Staffeln anfragen“ moves to the season list; „Anfragen (n)“ opens the same confirmation with the
 *   selection summary; only its „Ja“ sends the request for exactly the valid selected seasons.
 */
@Composable
fun SeerrDetailScreen(
    tmdbId: Long,
    mediaType: MediaType,
    onOpenPlexItem: (MediaItem) -> Unit,
    onOpenSeerrItem: (MediaItem) -> Unit,
    onOpenActor: (CastMember) -> Unit,
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    viewModel: SeerrDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(tmdbId, mediaType) { viewModel.load(tmdbId, mediaType) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.tmdbId != tmdbId || state.mediaType != mediaType) return
    val isSeries = mediaType == MediaType.SERIES

    val focusStore = LocalNavigationFocusStore.current
    val host = LocalEnvironmentHost.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val originKey = if (isSeries) NavigationFocusStore.seerrSeriesDetailKey(tmdbId) else NavigationFocusStore.seerrMovieDetailKey(tmdbId)
    val pendingRestore = remember(originKey, focusStore.currentBackGeneration()) { focusStore.peekPendingRestore(originKey) }
    var restoreHandled by remember(originKey, pendingRestore) { mutableStateOf(false) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = pendingRestore?.verticalIndex ?: 0,
        initialFirstVisibleItemScrollOffset = pendingRestore?.verticalOffset ?: 0
    )
    val castRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingRestore?.containerId == "cast") pendingRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingRestore?.containerId == "cast") pendingRestore.horizontalOffset else 0
    )
    val similarRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingRestore?.containerId == "similar") pendingRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingRestore?.containerId == "similar") pendingRestore.horizontalOffset else 0
    )
    val actionFocus = remember { FocusRequester() }
    val castFocus = remember { FocusRequester() }
    val similarFocus = remember { FocusRequester() }
    val heroFallbackFocus = remember { FocusRequester() }
    var actionsFocused by remember { mutableStateOf(false) }
    var fallbackFocused by remember { mutableStateOf(false) }
    var pageHasFocus by remember { mutableStateOf(false) }
    // Index that carries castFocus / similarFocus: a restore, the first card (start focus, dialog return).
    var castFocusIndex by remember { mutableStateOf<Int?>(null) }
    var similarFocusIndex by remember { mutableStateOf<Int?>(null) }
    // Set while the dialog is open; not an effect key, so resetting it cannot cancel the focus return.
    var dialogWasOpen by remember { mutableStateOf(false) }
    // Series (11.3): one requester per season row plus „Anfragen (n)“.
    val seasons = state.seasons
    val seasonFocus = remember(seasons.size) { List(seasons.size) { FocusRequester() } }
    val requestSeasonsFocus = remember { FocusRequester() }
    val firstRequestableSeason = seasons.indexOfFirst { it.isSelectableForRequest }.takeIf { it >= 0 }

    val heroItem = state.heroItem
    val info = state.heroInfo
    val hasAction = state.hasRequestAction
    val cast = state.cast
    val similar = state.similar

    // BACK (design 11.6): dialog closes itself; from the rows to the request action; otherwise to the origin.
    val backStep = seerrDetailBackStep(
        dialogOpen = state.showRequestDialog,
        hasAction = hasAction,
        focusInRows = pageHasFocus && !actionsFocused && !fallbackFocused
    )
    val hasSecondary = backStep != DetailBackStep.TO_ORIGIN
    LaunchedEffect(hasSecondary) { onSecondaryStateChanged(hasSecondary) }
    DisposableEffect(Unit) { onDispose { onSecondaryStateChanged(false) } }
    val focusPrimary: () -> Unit = {
        scope.launch {
            listState.animateScrollToItem(0)
            if (hasAction) requestFocusSafely(actionFocus)
        }
    }
    BackHandler(enabled = backStep == DetailBackStep.TO_PRIMARY_ACTION) { focusPrimary() }

    /** Series: the first requestable season, else the first row (design 11.3 / 11.6). */
    suspend fun focusSeason(index: Int?) {
        val target = (index ?: 0).takeIf { it in seasonFocus.indices } ?: return
        val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "seerr_seasons" }
        if (row == null) {
            listState.scrollToItem(1)
            withFrameNanos { }
        }
        requestFocusSafely(seasonFocus[target])
    }

    suspend fun focusTarget(target: DetailStartFocus) {
        when (target) {
            DetailStartFocus.ACTION -> {
                listState.scrollToItem(0)
                requestFocusSafely(actionFocus)
            }
            DetailStartFocus.FIRST_CAST -> {
                castFocusIndex = 0
                castRowState.scrollToItem(0)
                withFrameNanos { }
                requestFocusSafely(castFocus)
            }
            DetailStartFocus.FIRST_SIMILAR -> {
                similarFocusIndex = 0
                similarRowState.scrollToItem(0)
                withFrameNanos { }
                requestFocusSafely(similarFocus)
            }
            DetailStartFocus.HERO_FALLBACK -> requestFocusSafely(heroFallbackFocus)
        }
    }

    // Row restore after BACK from an actor, Plex or Seerr page (same rules as the Plex movie page).
    LaunchedEffect(originKey, pendingRestore, cast.size, similar.size, state.similarLoading) {
        val ctx = pendingRestore ?: return@LaunchedEffect
        if (restoreHandled) return@LaunchedEffect
        when (ctx.containerId) {
            "cast" -> {
                if (cast.isEmpty()) return@LaunchedEffect
                restoreHandled = true
                castFocusIndex = NavigationFocusStore.resolveTargetIndex(ctx.itemId, cast.map { it.focusId() }, ctx.horizontalIndex)
                listState.scrollToItem(ctx.verticalIndex.coerceAtLeast(1), ctx.verticalOffset.coerceAtLeast(0))
                castFocusIndex?.let { castRowState.scrollToItem(it) }
                withFrameNanos { }
                requestFocusSafely(castFocus)
                focusStore.consumeRestore(originKey)
            }
            "similar" -> {
                if (similar.isEmpty() && state.similarLoading) return@LaunchedEffect
                restoreHandled = true
                if (similar.isNotEmpty()) {
                    similarFocusIndex = NavigationFocusStore.resolveTargetIndex(ctx.itemId, similar.map { it.item.id }, ctx.horizontalIndex)
                    listState.scrollToItem(ctx.verticalIndex.coerceAtLeast(1), ctx.verticalOffset.coerceAtLeast(0))
                    similarFocusIndex?.let { similarRowState.scrollToItem(it) }
                    withFrameNanos { }
                    requestFocusSafely(similarFocus)
                }
                focusStore.consumeRestore(originKey)
            }
            else -> {
                restoreHandled = true
                focusStore.consumeRestore(originKey)
            }
        }
    }

    // Start focus (SE2b detailStartFocus): while loading the hero holds the focus; once loaded, action, first
    // cast card, first similar card or the hero. Never over a restored row or a focus the user already moved.
    val restoresRow = pendingRestore?.containerId == "cast" || pendingRestore?.containerId == "similar"
    LaunchedEffect(Unit) {
        if (restoresRow) return@LaunchedEffect
        withFrameNanos { }
        if (!pageHasFocus) requestFocusSafely(heroFallbackFocus)
    }
    val startFocus = state.startFocus
    LaunchedEffect(startFocus) {
        val target = startFocus ?: return@LaunchedEffect
        if (restoresRow) return@LaunchedEffect
        withFrameNanos { }
        if (pageHasFocus && !fallbackFocused) return@LaunchedEffect
        focusTarget(target)
    }
    // Dialog closed: back to „Film anfragen“ if it is still there, else (e.g. after a request) the first cast card.
    LaunchedEffect(state.showRequestDialog) {
        if (state.showRequestDialog) {
            dialogWasOpen = true
            return@LaunchedEffect
        }
        if (!dialogWasOpen) return@LaunchedEffect
        dialogWasOpen = false
        withFrameNanos { }
        if (isSeries) {
            // Cancel or error: back to „Anfragen (n)“ (selection kept); success: first season still requestable, else row 1.
            if (state.selectedSeasons.isNotEmpty()) requestFocusSafely(requestSeasonsFocus)
            else focusSeason(state.seasons.indexOfFirst { it.isSelectableForRequest }.takeIf { it >= 0 })
        } else {
            focusTarget(dialogReturnFocus(state.hasRequestAction, cast.size, state.startFocus))
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    val rowBringSpec = LocalBringIntoViewSpec.current
    @OptIn(ExperimentalFoundationApi::class)
    val columnBringSpec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
        }
    }
    val saveFocus: (String, String, Int, Int) -> Unit = { container, id, hIndex, hOffset ->
        focusStore.save(
            NavigationFocusContext(
                originKey = originKey,
                itemId = id,
                containerId = container,
                verticalIndex = listState.firstVisibleItemIndex,
                verticalOffset = listState.firstVisibleItemScrollOffset,
                horizontalIndex = hIndex,
                horizontalOffset = hOffset
            )
        )
    }
    val openCard: (com.plexcinema.domain.usecase.DiscoverItem) -> Unit = { card ->
        saveFocus("similar", card.item.id, similarRowState.firstVisibleItemIndex, similarRowState.firstVisibleItemScrollOffset)
        viewModel.openSimilar(card) { route ->
            when (route) {
                is SeerrRoute.Plex -> onOpenPlexItem(route.item)
                is SeerrRoute.Seerr -> onOpenSeerrItem(route.item)
                SeerrRoute.None -> focusStore.consumeRestore(originKey)
            }
        }
    }
    val rowTopPx = with(density) { MovieDetailGeometry.RowTop.toPx() }
    val scrollRowToTop: (String) -> Unit = { key ->
        scope.launch {
            val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return@launch
            listState.animateScrollBy(row.offset - rowTopPx)
        }
    }
    val stagePx = with(density) { MovieDetailGeometry.Stage.toPx() }
    val actionsBottomPx = with(density) { MovieDetailGeometry.ActionsBottom.toPx() }
    val anchorVisible by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > actionsBottomPx }
    }
    val loaded = state.phase != SeerrDetailViewModel.Phase.LOADING
    val logoState = when {
        !heroItem?.logoUrl.isNullOrBlank() -> TitleLogoState.Available(heroItem!!.logoUrl!!)
        state.phase == SeerrDetailViewModel.Phase.LOADING -> TitleLogoState.Loading
        state.phase == SeerrDetailViewModel.Phase.LOADED && !state.logoResolved -> TitleLogoState.Loading
        else -> TitleLogoState.Unavailable
    }

    Box(modifier = Modifier.fillMaxSize().then(if (host == null) Modifier.background(CinemaColors.Obsidian) else Modifier)) {
        ChromaticHeroBackdrop(
            item = if (loaded) heroItem else heroItem?.takeIf { !it.backdropUrl.isNullOrBlank() },
            stageHeight = MovieDetailGeometry.Stage,
            posterOnStage = false,
            offsetY = { if (listState.firstVisibleItemIndex == 0) -listState.firstVisibleItemScrollOffset.toFloat() else -stagePx }
        )
        @OptIn(ExperimentalFoundationApi::class)
        CompositionLocalProvider(LocalBringIntoViewSpec provides columnBringSpec) {
            LazyColumn(
                state = listState,
                // The list itself can receive the focus when the page opens; only an element inside it counts.
                modifier = Modifier.fillMaxSize().onFocusChanged { pageHasFocus = it.hasFocus && !it.isFocused },
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                item(key = "seerr_hero", contentType = "detail_hero") {
                    SeerrMovieHero(
                        item = heroItem?.let { if (loaded || !it.backdropUrl.isNullOrBlank()) it else it.copy(posterUrl = null) },
                        logoState = logoState,
                        info = info,
                        errorState = state.phase == SeerrDetailViewModel.Phase.ERROR,
                        status = info?.lineStatus ?: state.detail?.status,
                        actionFocus = actionFocus,
                        heroFallbackFocus = heroFallbackFocus,
                        fallbackFocused = fallbackFocused,
                        onRequest = {
                            if (isSeries) {
                                scope.launch { focusSeason(firstRequestableSeason) }
                            } else {
                                viewModel.onRequestAction()
                            }
                        },
                        actionDownTarget = if (isSeries) firstRequestableSeason?.let { seasonFocus.getOrNull(it) } else null,
                        requestIcon = if (isSeries) Icons.Rounded.Checklist else Icons.Rounded.Add,
                        onActionsFocusChanged = { focused ->
                            actionsFocused = focused
                            if (focused && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) {
                                scope.launch { listState.animateScrollToItem(0) }
                            }
                        },
                        onFallbackFocusChanged = { fallbackFocused = it },
                    )
                }
                if (isSeries && seasons.isNotEmpty()) {
                    item(key = "seerr_seasons", contentType = "season_list") {
                        val rowStepPx = with(density) { (SeerrSeasonListGeometry.RowHeight + SeerrSeasonListGeometry.RowGap).toPx() }
                        val titlePx = with(density) { SeerrSeasonListGeometry.TitleBlock.toPx() }
                        val rowPx = with(density) { SeerrSeasonListGeometry.RowHeight.toPx() }
                        val bottomMarginPx = with(density) { 96.dp.toPx() }
                        SeerrSeasonList(
                            seasons = seasons,
                            selected = state.selectedSeasons,
                            requestsAllowed = state.requestsAllowed,
                            rowFocus = seasonFocus,
                            requestFocus = requestSeasonsFocus,
                            upTarget = if (hasAction) actionFocus else null,
                            sending = state.requestFeedback is SeerrRequestFeedback.Submitting,
                            onToggle = viewModel::toggleSeason,
                            onRowFocused = { index ->
                                // The page column does not bring focus into view itself; keep the row between the
                                // row top line and the lower edge (vertical list, 11.3).
                                scope.launch {
                                    val info = listState.layoutInfo
                                    val item = info.visibleItemsInfo.firstOrNull { it.key == "seerr_seasons" } ?: return@launch
                                    val rowTop = item.offset + titlePx + index * rowStepPx
                                    val viewportEnd = info.viewportEndOffset.toFloat()
                                    val delta = when {
                                        index == 0 -> item.offset - rowTopPx
                                        rowTop + rowPx > viewportEnd - bottomMarginPx -> rowTop + rowPx - (viewportEnd - bottomMarginPx)
                                        rowTop < rowTopPx -> rowTop - rowTopPx
                                        else -> 0f
                                    }
                                    if (delta != 0f) listState.animateScrollBy(delta)
                                }
                            },
                            onSelectAll = viewModel::selectAllSeasons,
                            onClear = viewModel::clearSeasonSelection,
                            onRequest = viewModel::onRequestSelectedSeasons,
                            modifier = Modifier
                                .padding(start = MovieDetailGeometry.Margin, bottom = 28.dp)
                        )
                    }
                }
                if (cast.isNotEmpty()) {
                    item(key = "seerr_cast", contentType = "cast_row") {
                        DetailRow(rowBringSpec, isFirst = !(isSeries && seasons.isNotEmpty()), onUp = focusPrimary, onEnter = { scrollRowToTop("seerr_cast") }) {
                            CastPortraitRow(
                                castMembers = cast,
                                listState = castRowState,
                                restoreIndex = castFocusIndex,
                                restoreFocusRequester = castFocus,
                                portraitSize = MovieDetailGeometry.CastPortrait,
                                onMemberClick = { member ->
                                    saveFocus("cast", member.focusId(), castRowState.firstVisibleItemIndex, castRowState.firstVisibleItemScrollOffset)
                                    onOpenActor(member)
                                }
                            )
                        }
                    }
                }
                if (similar.isNotEmpty() || state.similarLoading) {
                    item(key = "seerr_similar", contentType = "poster_row") {
                        DetailRow(rowBringSpec, isFirst = cast.isEmpty() && !(isSeries && seasons.isNotEmpty()), onUp = focusPrimary, onEnter = { scrollRowToTop("seerr_similar") }) {
                            SimilarContentRow(
                                title = stringResource(if (isSeries) DesignR.string.detail_similar_series else DesignR.string.detail_similar_movies),
                                items = similar,
                                loading = state.similarLoading,
                                listState = similarRowState,
                                restoreIndex = similarFocusIndex,
                                restoreFocusRequester = similarFocus,
                                startPadding = MovieDetailGeometry.Margin,
                                posterWidth = MovieDetailGeometry.SimilarPoster,
                                onOpenPlexItem = { target -> similar.firstOrNull { it.item.id == target.id }?.let(openCard) },
                                onOpenRemoteInfo = openCard
                            )
                        }
                    }
                }
            }
        }

        if (heroItem != null && info != null) {
            AnimatedVisibility(visible = anchorVisible, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
                MovieTitleAnchor(item = heroItem, logoState = logoState, facts = info.facts, room = host?.roomTarget)
            }
        }

        // Compact confirmation (exit dialog component): title, „Film anfragen?“, Abbrechen / Ja.
        SeerrRequestConfirmDialog(
            item = heroItem?.takeIf { state.showRequestDialog },
            // Series (11.3): the request text with the selection summary from the policy.
            message = if (isSeries && heroItem != null) {
                stringResource(
                    DesignR.string.seerr_confirm_series,
                    heroItem.title,
                    SeerrSeasonSelectionPolicy.formatSelectionSummary(state.validSelection.orEmpty())
                )
            } else {
                null
            },
            requestFeedback = state.requestFeedback,
            onConfirm = viewModel::onDialogConfirmed,
            onDismiss = viewModel::onDialogDismissed,
        )
        BackHandler(enabled = state.showRequestDialog) { viewModel.onDialogDismissed() }
    }
}

/**
 * BACK on the Seerr page (design 11.6): the dialog handles its own BACK; from the rows back to „Film anfragen“;
 * without that action (requested, available, error) BACK leaves to the origin, there is no button to return to.
 */
internal fun seerrDetailBackStep(dialogOpen: Boolean, hasAction: Boolean, focusInRows: Boolean): DetailBackStep =
    detailBackStep(overlayOpen = dialogOpen, focusInLowerArea = hasAction && focusInRows)

/** Focus after the dialog closes: the action if it is still there, else (e.g. after a request) the first cast card. */
internal fun dialogReturnFocus(hasAction: Boolean, castCount: Int, startFocus: DetailStartFocus?): DetailStartFocus = when {
    hasAction -> DetailStartFocus.ACTION
    castCount > 0 -> DetailStartFocus.FIRST_CAST
    else -> startFocus ?: DetailStartFocus.HERO_FALLBACK
}

/** Same id rule as the Plex detail page (`CastMember.stableFocusId` in `:features:browse`). */
private fun CastMember.focusId(): String = tmdbPersonId?.let { "person:$it" } ?: "person:${name.trim().lowercase()}"

/**
 * Hero of the Requests detail page (movie and series): the Plex movie hero geometry (actions' lower edge at 412 dp), meta line without
 * tech chips, Seerr status line in the progress slot, synopsis, and at most „Film anfragen“.
 * While the detail loads only the seed shows (title, synopsis); the hero box holds the focus as fallback.
 */
@Composable
private fun SeerrMovieHero(
    item: MediaItem?,
    logoState: TitleLogoState,
    info: SeerrHeroInfo?,
    errorState: Boolean,
    status: AvailabilityStatus?,
    actionFocus: FocusRequester,
    heroFallbackFocus: FocusRequester,
    fallbackFocused: Boolean,
    onRequest: () -> Unit,
    onActionsFocusChanged: (Boolean) -> Unit,
    onFallbackFocusChanged: (Boolean) -> Unit,
    actionDownTarget: FocusRequester? = null,
    requestIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Add,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(MovieDetailGeometry.Hero)
    ) {
        // A sibling of the action, and it stays until the focus has left it: removing the focused target
        // leaves the page without any focus, and the D-pad cannot bring it back.
        if (info?.requestLabel == null || fallbackFocused) {
            Box(
                Modifier
                    .matchParentSize()
                    .focusRequester(heroFallbackFocus)
                    .onFocusChanged { onFallbackFocusChanged(it.isFocused) }
                    .focusable()
            )
        }
        if (item != null) PosterOnlyArtwork(item)
        Column(
            modifier = Modifier
                .padding(start = MovieDetailGeometry.Margin)
                .width(560.dp)
                .height(MovieDetailGeometry.ActionsBottom),
            verticalArrangement = Arrangement.spacedBy(11.dp, Alignment.Bottom)
        ) {
            if (item != null) {
                val titleStyle = detailTitleStyle(item.title)
                PlexTitleLogoOrText(
                    title = item.title,
                    logoUrl = item.logoUrl,
                    logoState = logoState,
                    maxWidth = TITLE_MAX_WIDTH,
                    minHeight = 36.dp,
                    maxHeight = 96.dp, // 2 × 47 sp detail-title (§2, Abnahme 22)
                    fallbackStyle = titleStyle
                )
                if (info != null) {
                    MetaLine(techChips = emptyList(), facts = info.facts, rating = info.rating)
                    if (info.plexUnknown && !errorState) {
                        // A6 (S6, OE-02): unknown Plex availability, its own symbol (HelpOutline), no Seerr symbol.
                        VelvetStateStatusLine(VelvetStateVariant.AVAILABILITY_UNKNOWN, message = info.statusLine)
                    } else {
                        SeerrStatusLine(info.statusLine, if (errorState) null else status)
                    }
                }
                SynopsisText(item, titleIsLogo = logoState is TitleLogoState.Available, titleStyle = titleStyle)
            }
            info?.requestLabel?.let { label ->
                Row(modifier = Modifier.onFocusChanged { onActionsFocusChanged(it.hasFocus) }) {
                    val action = DetailAction(label, DetailAction.Kind.REQUEST)
                    // Joe 2026-12-07: once requested the action stays as „Angefragt“: greyed out, focusable, no function.
                    val done = info.requestDone
                    CinemaPillButton(
                        label = action.label,
                        primary = true,
                        leadingIcon = if (done) null else requestIcon,
                        enabled = !done,
                        onClick = onRequest,
                        modifier = Modifier
                            .focusRequester(actionFocus)
                            .then(if (actionDownTarget != null) Modifier.focusProperties { down = actionDownTarget } else Modifier)
                    )
                }
            }
        }
    }
}

/** Seerr status line (design 11.4): symbol and text at the place of the Plex progress line. [status] null = Seerr unreachable. */
@Composable
private fun SeerrStatusLine(text: String, status: AvailabilityStatus?) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val iconModifier = Modifier.size(15.dp)
        // Same symbol and colour as the cover badge (M5 S4); null = Requests unreachable (service state, cloud-off).
        val kind = RequestsStatusPolicy.kindOrNull(status)
        if (kind != null) {
            RequestsStatusSymbolIcon(kind.symbol, requestsStatusColor(kind.tone), iconModifier)
        } else {
            Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = RequestsBlockedGrey, modifier = iconModifier)
        }
        Text(text = text, color = CinemaColors.TextPrimary.copy(alpha = .86f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
