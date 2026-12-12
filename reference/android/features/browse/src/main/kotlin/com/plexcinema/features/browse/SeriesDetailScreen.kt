package com.plexcinema.features.browse

import com.plexcinema.core.designsystem.detail.MovieDetailGeometry
import com.plexcinema.core.designsystem.detail.MovieTitleAnchor
import com.plexcinema.core.designsystem.detail.DetailRow
import com.plexcinema.core.designsystem.detail.CastPortraitRow
import com.plexcinema.core.designsystem.detail.SimilarContentRow
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.environment.ChromaticHeroBackdrop
import com.plexcinema.core.designsystem.environment.LocalEnvironmentHost
import com.plexcinema.core.designsystem.navigation.ContextualMenuRequest
import com.plexcinema.core.designsystem.navigation.LocalContextualMenuLauncher
import com.plexcinema.core.designsystem.navigation.LocalNavigationFocusStore
import com.plexcinema.core.designsystem.navigation.requestFocusSafely
import com.plexcinema.core.designsystem.preview.TvPreview
import com.plexcinema.core.designsystem.preview.TvPreviewSampleData
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.PlexCinemaTheme
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.DetailAction
import com.plexcinema.domain.model.DetailBackStep
import com.plexcinema.domain.model.DetailSeedStore
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.NavigationFocusContext
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.domain.model.PlexTrailer
import com.plexcinema.domain.model.SeasonSelection
import com.plexcinema.domain.model.SeriesDetail
import com.plexcinema.domain.model.detailBackStep
import com.plexcinema.domain.model.seriesHeroInfo
import com.plexcinema.domain.usecase.ContextualActionMenuPolicy
import com.plexcinema.domain.usecase.ContextualMenuScreenContext
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.domain.usecase.TitleLogoState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Delay between focusing a season pill and swapping the episode list (design 10.7). */
private const val SEASON_SWAP_DELAY_MS = 150L

@Composable
fun SeriesDetailScreen(
    seriesId: String,
    initialSeasonNumber: Int? = null,
    onPlayEpisode: (ratingKey: String, fromStart: Boolean) -> Unit,
    onPlayTrailer: (String) -> Unit = {},
    onOpenItem: (MediaItem) -> Unit = {},
    onOpenActor: ((CastMember) -> Unit)? = null,
    onOpenSeerrItem: ((MediaItem) -> Unit)? = null,
    /** M5 SE2e: similar cards matched to Plex, confirmed by the caller (null: open directly). */
    onOpenPlexMatch: ((com.plexcinema.domain.usecase.DiscoverItem) -> Unit)? = null,
    onBack: () -> Unit,
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    viewModel: BrowseViewModel = hiltViewModel()
) {
    val progressVersion by viewModel.progressVersion.collectAsStateWithLifecycle()
    LaunchedEffect(seriesId, progressVersion) { viewModel.loadSeries(seriesId) }
    val loaded by viewModel.selectedSeries.collectAsStateWithLifecycle()
    val similarItems by viewModel.similarItems.collectAsStateWithLifecycle()
    val similarLoading by viewModel.similarLoading.collectAsStateWithLifecycle()
    val castMembers by viewModel.castMembers.collectAsStateWithLifecycle()
    val trailer by viewModel.trailer.collectAsStateWithLifecycle()
    val logoState by viewModel.logoState.collectAsStateWithLifecycle()
    val detail = loaded?.takeIf { it.item.id == seriesId }

    SeriesDetailScreenContent(
        // The opening card fills the hero until the detail request returns (as on the movie page).
        detail = detail ?: DetailSeedStore.peek(seriesId)?.let { SeriesDetail(it, emptyList()) },
        detailLoaded = detail != null,
        initialSeasonNumber = initialSeasonNumber,
        logoState = logoState,
        castMembers = castMembers,
        similarItems = similarItems,
        similarLoading = similarLoading,
        trailer = trailer,
        onPlayEpisode = onPlayEpisode,
        onPlayTrailer = onPlayTrailer,
        onOpenItem = onOpenItem,
        onOpenActor = onOpenActor,
        onOpenSeerrItem = onOpenSeerrItem,
        onOpenPlexMatch = onOpenPlexMatch,
        onBack = onBack,
        onSecondaryStateChanged = onSecondaryStateChanged
    )
}

/**
 * Series detail, „Der Titel wird zum Raum“ (M5 AP4, design 10.4 to 10.9): hero with „Als Nächstes“, season
 * bar, episode rows, then cast and similar series. Seasons are identified by number, episodes by `ratingKey`.
 */
@Composable
fun SeriesDetailScreenContent(
    detail: SeriesDetail?,
    detailLoaded: Boolean = true,
    initialSeasonNumber: Int? = null,
    logoState: TitleLogoState? = null,
    castMembers: List<CastMember> = emptyList(),
    similarItems: List<DiscoverItem> = emptyList(),
    similarLoading: Boolean = false,
    trailer: PlexTrailer? = null,
    onPlayEpisode: (ratingKey: String, fromStart: Boolean) -> Unit,
    onPlayTrailer: (String) -> Unit = {},
    onOpenItem: (MediaItem) -> Unit = {},
    onOpenActor: ((CastMember) -> Unit)? = null,
    onOpenSeerrItem: ((MediaItem) -> Unit)? = null,
    /** M5 SE2e: similar cards matched to Plex, confirmed by the caller (null: open directly). */
    onOpenPlexMatch: ((com.plexcinema.domain.usecase.DiscoverItem) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onBack: () -> Unit,
    onSecondaryStateChanged: (Boolean) -> Unit = {}
) {
    val s = detail
    val focusStore = LocalNavigationFocusStore.current
    val contextMenuLauncher = LocalContextualMenuLauncher.current
    val host = LocalEnvironmentHost.current
    val room = host?.roomTarget
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val seriesOriginKey = s?.item?.id?.let { NavigationFocusStore.seriesDetailKey(it) }
    val pendingRestore = remember(seriesOriginKey, focusStore.currentBackGeneration()) {
        seriesOriginKey?.let { focusStore.peekPendingRestore(it) }
    }
    var restoreHandled by remember(seriesOriginKey, pendingRestore) { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val castRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingRestore?.containerId == "cast") pendingRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingRestore?.containerId == "cast") pendingRestore.horizontalOffset else 0
    )
    val similarRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingRestore?.containerId == "similar") pendingRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingRestore?.containerId == "similar") pendingRestore.horizontalOffset else 0
    )
    val detailRestoreFocus = remember { FocusRequester() }
    var selectedCast by remember { mutableStateOf<CastMember?>(null) }

    val info = remember(s, trailer) { s?.seriesHeroInfo(hasTrailer = trailer != null) }
    val actionCount = info?.actions?.size ?: 0
    val actionFocus = remember(actionCount) { List(actionCount) { FocusRequester() } }
    var lastAction by rememberSaveable(seriesOriginKey) { mutableIntStateOf(0) }
    var actionsFocused by remember { mutableStateOf(false) }
    var pageHasFocus by remember { mutableStateOf(false) }
    var userMovedFocus by remember { mutableStateOf(false) }

    // Season: chosen by number and kept across the player route; else restored, requested, „Als Nächstes“, first.
    val seasons = s?.seasons.orEmpty()
    var chosenSeason by rememberSaveable(s?.item?.id) { mutableStateOf<Int?>(null) }
    val selectedSeason = remember(seasons, chosenSeason, pendingRestore, initialSeasonNumber, info?.nextUp) {
        chosenSeason?.takeIf { n -> seasons.any { it.seasonNumber == n } }
            ?: SeasonSelection.initial(seasons, pendingRestore?.extraState?.toIntOrNull(), initialSeasonNumber, info?.nextUp)
    }
    val activeSeason = seasons.firstOrNull { it.seasonNumber == selectedSeason }
    val episodes = activeSeason?.episodes.orEmpty()
    val showBar = SeasonSelection.showBar(seasons)
    var focusedSeason by remember { mutableStateOf<Int?>(null) }
    var barHadFocus by remember { mutableStateOf(false) }
    LaunchedEffect(focusedSeason) {
        val target = focusedSeason ?: return@LaunchedEffect
        delay(SEASON_SWAP_DELAY_MS)
        chosenSeason = target
    }
    // Once known, the season is pinned, so a reload after the player (new „Als Nächstes“) keeps it.
    LaunchedEffect(selectedSeason, detailLoaded) {
        if (detailLoaded && chosenSeason == null && selectedSeason != null) chosenSeason = selectedSeason
    }
    val pillFocus = remember(seasons.map { it.seasonNumber }) { seasons.associate { it.seasonNumber to FocusRequester() } }
    val currentSeason by rememberUpdatedState(activeSeason)
    val currentNextUp by rememberUpdatedState(info?.nextUp)

    // Index layout of the column: hero, season bar (if shown), episodes, cast, similar.
    val episodeBase = if (showBar) 2 else 1
    val episodeFocus = remember { FocusRequester() }
    var episodeFocusIdx by remember { mutableIntStateOf(-1) }
    val rowTopPx = with(density) { MovieDetailGeometry.RowTop.toPx() }
    val bottomMarginPx = with(density) { 28.dp.toPx() }

    // Scroll first: deep in the page the hero is not composed, so its action could not take focus yet.
    val focusPrimary: () -> Unit = {
        scope.launch {
            listState.animateScrollToItem(0)
            actionFocus.firstOrNull()?.let { requestFocusSafely(it) }
        }
    }
    val focusSeasonBar: () -> Unit = {
        selectedSeason?.let { n -> pillFocus[n]?.let { runCatching { it.requestFocus() } } }
    }
    // Focus one episode of the visible season: bring its row in below the title anchor, then request focus.
    val focusEpisode: suspend (Int) -> Boolean = { idx ->
        if (idx < 0) {
            false
        } else {
            episodeFocusIdx = idx
            val item = episodeBase + idx
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == item }) listState.scrollToItem(item, -rowTopPx.toInt())
            requestFocusSafely(episodeFocus)
        }
    }
    // DOWN from the bar applies a season swap still waiting for its delay, then enters the list at
    // „Als Nächstes“ (if it is in this season) or the first episode.
    val enterEpisodes: () -> Unit = {
        focusedSeason?.let { chosenSeason = it }
        scope.launch {
            withFrameNanos { }
            focusEpisode(SeasonSelection.entryEpisodeIndex(currentSeason, currentNextUp))
        }
    }

    // BACK (design 10.7): overlay, then from the lower area to the primary action, then to the origin.
    val backStep = detailBackStep(
        overlayOpen = selectedCast != null,
        focusInLowerArea = pageHasFocus && !actionsFocused && actionCount > 0
    )
    val hasSecondary = backStep != DetailBackStep.TO_ORIGIN
    LaunchedEffect(hasSecondary) { onSecondaryStateChanged(hasSecondary) }
    DisposableEffect(Unit) { onDispose { onSecondaryStateChanged(false) } }
    var overlayReturn by remember { mutableStateOf<Int?>(null) }
    val closeOverlay: () -> Unit = {
        selectedCast = null
        scope.launch {
            val restored = overlayReturn != null && requestFocusSafely(detailRestoreFocus)
            if (!restored) {
                listState.scrollToItem(0)
                actionFocus.firstOrNull()?.let { requestFocusSafely(it) }
            }
        }
    }
    BackHandler(enabled = backStep == DetailBackStep.CLOSE_OVERLAY) { closeOverlay() }
    BackHandler(enabled = backStep == DetailBackStep.TO_PRIMARY_ACTION) { focusPrimary() }

    val resolvedCast = remember(castMembers, s?.item?.castMembers, s?.item?.cast) {
        when {
            castMembers.isNotEmpty() -> castMembers
            s != null && s.item.castMembers.isNotEmpty() -> s.item.castMembers
            s != null -> s.item.cast.map { CastMember(name = it) }
            else -> emptyList()
        }
    }
    val castRestoreIdx = remember(resolvedCast, pendingRestore) {
        if (pendingRestore?.containerId == "cast") {
            NavigationFocusStore.resolveTargetIndex(pendingRestore.itemId, resolvedCast.map { it.stableFocusId() }, pendingRestore.horizontalIndex)
        } else null
    }
    val similarRestoreIdx = remember(similarItems, pendingRestore) {
        if (pendingRestore?.containerId == "similar") {
            NavigationFocusStore.resolveTargetIndex(pendingRestore.itemId, similarItems.map { it.item.id }, pendingRestore.horizontalIndex)
        } else null
    }

    fun saveFocus(itemId: String, containerId: String, rowState: androidx.compose.foundation.lazy.LazyListState? = null, index: Int = 0) {
        val key = seriesOriginKey ?: return
        focusStore.save(
            NavigationFocusContext(
                originKey = key,
                itemId = itemId,
                containerId = containerId,
                verticalIndex = listState.firstVisibleItemIndex,
                verticalOffset = listState.firstVisibleItemScrollOffset,
                horizontalIndex = rowState?.firstVisibleItemIndex ?: index,
                horizontalOffset = rowState?.firstVisibleItemScrollOffset ?: 0,
                extraState = selectedSeason?.toString()
            )
        )
    }

    // Return from the player, an actor or a similar title: season by number, episode by ratingKey.
    LaunchedEffect(seriesOriginKey, pendingRestore, detailLoaded, resolvedCast.size, similarItems.size, similarLoading, episodes.size) {
        val key = seriesOriginKey ?: return@LaunchedEffect
        val ctx = pendingRestore ?: return@LaunchedEffect
        if (restoreHandled || !detailLoaded) return@LaunchedEffect
        when (ctx.containerId) {
            "episodes" -> {
                if (episodes.isEmpty()) return@LaunchedEffect
                restoreHandled = true
                val idx = episodes.indexOfFirst { it.ratingKey == ctx.itemId }
                    .takeIf { it >= 0 } ?: ctx.horizontalIndex.coerceIn(0, episodes.lastIndex)
                listState.scrollToItem(episodeBase + idx, -rowTopPx.toInt())
                focusEpisode(idx)
            }
            "cast" -> {
                if (resolvedCast.isEmpty()) return@LaunchedEffect
                restoreHandled = true
                listState.scrollToItem(ctx.verticalIndex.coerceAtLeast(1), ctx.verticalOffset.coerceAtLeast(0))
                castRestoreIdx?.let { castRowState.scrollToItem(it) }
                requestFocusSafely(detailRestoreFocus)
            }
            "similar" -> {
                if (similarItems.isEmpty() && similarLoading) return@LaunchedEffect
                restoreHandled = true
                if (similarItems.isNotEmpty()) {
                    listState.scrollToItem(ctx.verticalIndex.coerceAtLeast(1), ctx.verticalOffset.coerceAtLeast(0))
                    similarRestoreIdx?.let { similarRowState.scrollToItem(it) }
                    requestFocusSafely(detailRestoreFocus)
                }
            }
            else -> restoreHandled = true
        }
        focusStore.consumeRestore(key)
    }

    // Start focus: the requested season pill (context menu „Zur Staffel“), else the primary action or the
    // action that started the player. Never over a pending restore or focus already on the page.
    val restoresRow = pendingRestore?.containerId in setOf("episodes", "cast", "similar")
    var seasonJumpHandled by rememberSaveable(seriesOriginKey) { mutableStateOf(false) }
    LaunchedEffect(seriesOriginKey, actionCount > 0, detailLoaded) {
        if (restoresRow || !detailLoaded) return@LaunchedEffect
        withFrameNanos { }
        // Joe 2026-12-07: see the movie page – focus parked by the system while loading does not count.
        if (userMovedFocus || actionsFocused) return@LaunchedEffect
        if (initialSeasonNumber != null && showBar && !seasonJumpHandled) {
            seasonJumpHandled = true
            listState.scrollToItem(1, -rowTopPx.toInt())
            pillFocus[selectedSeason]?.let { requestFocusSafely(it) }
            return@LaunchedEffect
        }
        if (actionCount > 0) {
            listState.scrollToItem(0)
            requestFocusSafely(actionFocus[lastAction.coerceIn(0, actionCount - 1)], maxFrames = 30)
        } else if (showBar) pillFocus[selectedSeason]?.let { requestFocusSafely(it) }
        else enterEpisodes()
    }

    // Vertical scrolling is explicit (as on the movie page): rows and the season bar stand 82 dp below the
    // top edge; episodes scroll only as far as needed to stay fully visible below the title anchor.
    @OptIn(ExperimentalFoundationApi::class)
    val rowBringSpec = LocalBringIntoViewSpec.current
    @OptIn(ExperimentalFoundationApi::class)
    val columnBringSpec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
        }
    }
    val scrollRowToTop: (String) -> Unit = { key ->
        scope.launch {
            val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return@launch
            listState.animateScrollBy(row.offset - rowTopPx)
        }
    }
    val keepEpisodeVisible: (Int) -> Unit = { index ->
        scope.launch {
            val layout = listState.layoutInfo
            val row = layout.visibleItemsInfo.firstOrNull { it.index == index }
            if (row == null) {
                listState.scrollToItem(index, -rowTopPx.toInt())
                return@launch
            }
            val bottomLimit = layout.viewportEndOffset - bottomMarginPx
            when {
                row.offset < rowTopPx -> listState.animateScrollBy(row.offset - rowTopPx)
                row.offset + row.size > bottomLimit -> listState.animateScrollBy(row.offset + row.size - bottomLimit)
            }
        }
    }
    val stagePx = with(density) { MovieDetailGeometry.Stage.toPx() }
    val actionsBottomPx = with(density) { MovieDetailGeometry.ActionsBottom.toPx() }
    val anchorVisible by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > actionsBottomPx }
    }

    Box(modifier = Modifier.fillMaxSize().then(if (host == null) Modifier.background(CinemaColors.Obsidian) else Modifier)) {
        ChromaticHeroBackdrop(
            item = if (detailLoaded) s?.item else s?.item?.takeIf { !it.backdropUrl.isNullOrBlank() },
            stageHeight = MovieDetailGeometry.Stage,
            posterOnStage = false,
            offsetY = { if (listState.firstVisibleItemIndex == 0) -listState.firstVisibleItemScrollOffset.toFloat() else -stagePx }
        )
        @OptIn(ExperimentalFoundationApi::class)
        CompositionLocalProvider(LocalBringIntoViewSpec provides columnBringSpec) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { pageHasFocus = it.hasFocus }
                // Joe 2026-12-07: only a real key press counts as „the user moved“; focus the system parked on
                // the page while it was loading does not block the start focus.
                .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) userMovedFocus = true; false },
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            if (s != null && info != null) {
                item(key = "series_hero", contentType = "detail_hero") {
                    // DOWN from the actions enters the season bar on the selected season (else the episodes).
                    Box(Modifier.onPreviewKeyEvent { event ->
                        if (event.key == Key.DirectionDown && event.type == KeyEventType.KeyDown && (showBar || episodes.isNotEmpty())) {
                            if (showBar) focusSeasonBar() else enterEpisodes()
                            true
                        } else false
                    }) {
                    SeriesDetailHero(
                        item = if (detailLoaded || !s.item.backdropUrl.isNullOrBlank()) s.item else s.item.copy(posterUrl = null),
                        logoState = logoState ?: if (!s.item.logoUrl.isNullOrBlank()) TitleLogoState.Available(s.item.logoUrl!!) else TitleLogoState.Unavailable,
                        info = info,
                        actionFocus = actionFocus,
                        onAction = { index, action ->
                            lastAction = index
                            when (action.kind) {
                                DetailAction.Kind.PLAY, DetailAction.Kind.FROM_START ->
                                    info.nextUp?.episode?.ratingKey?.takeIf { it.isNotBlank() }?.let { onPlayEpisode(it, action.fromStart) }
                                DetailAction.Kind.TRAILER -> trailer?.ratingKey?.trim()?.takeIf { it.isNotEmpty() }?.let(onPlayTrailer)
                                DetailAction.Kind.REQUEST -> Unit // Seerr pages only (SE2d)
                            }
                        },
                        onPrimaryLongPress = {
                            contextMenuLauncher(ContextualMenuRequest(target = ContextualActionMenuPolicy.targetFromMediaItem(s.item, availableInPlex = true)))
                        },
                        onActionsFocusChanged = { focused ->
                            actionsFocused = focused
                            if (focused && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) {
                                scope.launch { listState.animateScrollToItem(0) }
                            }
                        }
                    )
                    }
                }

                if (showBar) {
                    item(key = "season_bar", contentType = "season_bar") {
                        // The bar scrolls horizontally with the default behaviour (the column's spec is zero).
                        @OptIn(ExperimentalFoundationApi::class)
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowBringSpec) {
                        SeasonBar(
                            seasons = seasons,
                            selectedSeasonNumber = selectedSeason,
                            pillFocus = pillFocus,
                            room = room,
                            onFocusSeason = { n -> focusedSeason = n },
                            onUp = focusPrimary,
                            onDown = enterEpisodes,
                            modifier = Modifier
                                .padding(bottom = 14.dp)
                                .onFocusChanged {
                                    if (it.hasFocus && !barHadFocus) scrollRowToTop("season_bar")
                                    barHadFocus = it.hasFocus
                                }
                        )
                        }
                    }
                }

                if (activeSeason != null) {
                    itemsIndexed(
                        items = episodes,
                        key = { idx, ep -> "ep_${activeSeason.seasonNumber}_${ep.ratingKey.ifBlank { "n${ep.number}_$idx" }}" },
                        contentType = { _, _ -> "episode_row" }
                    ) { epIndex, ep ->
                        EpisodeRowCard(
                            episode = ep,
                            seasonNumber = activeSeason.seasonNumber,
                            room = room,
                            onClick = {
                                if (ep.ratingKey.isNotBlank()) {
                                    saveFocus(ep.ratingKey, "episodes", index = epIndex)
                                    onPlayEpisode(ep.ratingKey, false)
                                }
                            },
                            onLongPress = if (ep.availableInPlex && ep.ratingKey.isNotBlank()) {
                                {
                                    contextMenuLauncher(
                                        ContextualMenuRequest(
                                            target = ContextualActionMenuPolicy.targetFromEpisode(
                                                episode = ep,
                                                seriesId = s.item.id,
                                                seriesTitle = s.item.title,
                                                seasonNumber = activeSeason.seasonNumber
                                            ),
                                            screenContext = ContextualMenuScreenContext(
                                                currentSeriesId = s.item.id,
                                                currentSeasonNumber = activeSeason.seasonNumber
                                            )
                                        )
                                    )
                                }
                            } else null,
                            onFocused = { keepEpisodeVisible(episodeBase + epIndex) },
                            modifier = Modifier
                                .padding(horizontal = MovieDetailGeometry.Margin - EpisodeRowGeometry.Padding)
                                .padding(bottom = EpisodeRowGeometry.Gap)
                                .then(if (epIndex == episodeFocusIdx) Modifier.focusRequester(episodeFocus) else Modifier)
                                // UP from the first episode: the season bar, without it the primary action.
                                .then(
                                    if (epIndex == 0) {
                                        Modifier.onPreviewKeyEvent { event ->
                                            if (event.key == Key.DirectionUp && event.type == KeyEventType.KeyDown) {
                                                if (showBar) focusSeasonBar() else focusPrimary()
                                                true
                                            } else false
                                        }
                                    } else Modifier
                                )
                        )
                    }
                    if (episodes.isNotEmpty()) {
                        item(key = "episodes_end", contentType = "spacer") { Box(Modifier.padding(bottom = 24.dp)) }
                    }
                }

                val noEpisodeArea = !showBar && episodes.isEmpty()
                if (resolvedCast.isNotEmpty()) {
                    item(key = "series_cast", contentType = "cast_row") {
                        DetailRow(rowBringSpec, isFirst = noEpisodeArea, onUp = focusPrimary, onEnter = { scrollRowToTop("series_cast") }) {
                            CastPortraitRow(
                                castMembers = resolvedCast,
                                listState = castRowState,
                                restoreIndex = overlayReturn?.takeIf { it >= 0 } ?: castRestoreIdx,
                                restoreFocusRequester = detailRestoreFocus,
                                portraitSize = MovieDetailGeometry.CastPortrait,
                                onMemberClick = { member ->
                                    if (onOpenActor != null) {
                                        saveFocus(member.stableFocusId(), "cast", castRowState)
                                        onOpenActor(member)
                                    } else {
                                        overlayReturn = resolvedCast.indexOf(member)
                                        selectedCast = member
                                    }
                                }
                            )
                        }
                    }
                }

                if (similarItems.isNotEmpty() || similarLoading) {
                    item(key = "series_similar", contentType = "poster_row") {
                        DetailRow(rowBringSpec, isFirst = noEpisodeArea && resolvedCast.isEmpty(), onUp = focusPrimary, onEnter = { scrollRowToTop("series_similar") }) {
                            SimilarContentRow(
                                title = stringResource(DesignR.string.detail_similar_series),
                                items = similarItems,
                                loading = similarLoading,
                                listState = similarRowState,
                                restoreIndex = similarRestoreIdx,
                                restoreFocusRequester = detailRestoreFocus,
                                startPadding = MovieDetailGeometry.Margin,
                                posterWidth = MovieDetailGeometry.SimilarPoster,
                                onOpenPlexItem = { target ->
                                    saveFocus(target.id, "similar", similarRowState)
                                    val card = onOpenPlexMatch?.let { similarItems.firstOrNull { it.item.id == target.id } }
                                    if (card != null) onOpenPlexMatch(card) else onOpenItem(target)
                                },
                                onOpenRemoteInfo = onOpenSeerrItem?.let { open ->
                                    { info ->
                                        saveFocus(info.item.id, "similar", similarRowState)
                                        open(info.item)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
        }

        if (s != null && info != null) {
            AnimatedVisibility(visible = anchorVisible, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
                MovieTitleAnchor(
                    item = s.item,
                    logoState = logoState ?: TitleLogoState.Unavailable,
                    facts = info.facts,
                    room = room
                )
            }
        }

        DetailSecondaryOverlay(
            selectedCast = selectedCast,
            selectedSimilarInfo = null,
            onDismiss = closeOverlay
        )
    }
}

@TvPreview
@Composable
private fun SeriesDetailScreenPreview() {
    PlexCinemaTheme {
        SeriesDetailScreenContent(
            detail = TvPreviewSampleData.sampleSeriesDetail,
            onPlayEpisode = { _, _ -> },
            onBack = {}
        )
    }
}
