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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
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
import com.plexcinema.domain.model.detailBackStep
import com.plexcinema.domain.model.DetailSeedStore
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.NavigationFocusContext
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.domain.model.PlexTrailer
import com.plexcinema.domain.model.movieHeroInfo
import com.plexcinema.domain.usecase.ContextualActionMenuPolicy
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.domain.usecase.TitleLogoState
import kotlinx.coroutines.launch

@Composable
fun MovieDetailScreen(
    movieId: String,
    onPlay: (fromStart: Boolean) -> Unit,
    onPlayTrailer: (String) -> Unit = {},
    onOpenItem: (MediaItem) -> Unit,
    onOpenActor: ((CastMember) -> Unit)? = null,
    onOpenSeerrItem: ((MediaItem) -> Unit)? = null,
    onOpenPlexMatch: ((DiscoverItem) -> Unit)? = null,
    onBack: () -> Unit,
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    viewModel: BrowseViewModel = hiltViewModel()
) {
    val progressVersion by viewModel.progressVersion.collectAsStateWithLifecycle()
    LaunchedEffect(movieId, progressVersion) { viewModel.loadMovie(movieId) }
    val loaded by viewModel.selectedMovie.collectAsStateWithLifecycle()
    val similarItems by viewModel.similarItems.collectAsStateWithLifecycle()
    val similarLoading by viewModel.similarLoading.collectAsStateWithLifecycle()
    val castMembers by viewModel.castMembers.collectAsStateWithLifecycle()
    val trailer by viewModel.trailer.collectAsStateWithLifecycle()
    val logoState by viewModel.logoState.collectAsStateWithLifecycle()
    val detail = loaded?.takeIf { it.id == movieId }

    MovieDetailScreenContent(
        // M5 AP3: the opening card fills the hero until the detail request returns.
        movie = DetailSeedStore.heroFor(movieId, detail),
        detailLoaded = detail != null,
        logoState = logoState,
        castMembers = castMembers,
        similarItems = similarItems,
        similarLoading = similarLoading,
        trailer = trailer,
        onPlay = onPlay,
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
 * Movie detail, „Der Titel wird zum Raum“ (M5 AP3, design 10.2 to 10.9). The page is transparent over the
 * Chromatic Environment; the 480 dp stage scrolls with the hero, the actions stand at 412 dp.
 */
@Composable
fun MovieDetailScreenContent(
    movie: MediaItem?,
    detailLoaded: Boolean = true,
    logoState: TitleLogoState? = null,
    castMembers: List<CastMember> = emptyList(),
    similarItems: List<DiscoverItem> = emptyList(),
    similarLoading: Boolean = false,
    trailer: PlexTrailer? = null,
    onPlay: (fromStart: Boolean) -> Unit,
    onPlayTrailer: (String) -> Unit = {},
    onOpenItem: (MediaItem) -> Unit,
    onOpenActor: ((CastMember) -> Unit)? = null,
    /** Seerr detail route for similar titles outside Plex (SE2, not built yet): null keeps such cards inert. */
    onOpenSeerrItem: ((MediaItem) -> Unit)? = null,
    /** M5 SE2e: similar cards matched to Plex; the caller confirms a title/year match before opening (null: open directly). */
    onOpenPlexMatch: ((DiscoverItem) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onBack: () -> Unit,
    onSecondaryStateChanged: (Boolean) -> Unit = {}
) {
    val focusStore = LocalNavigationFocusStore.current
    val host = LocalEnvironmentHost.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val movieOriginKey = movie?.id?.let { NavigationFocusStore.movieDetailKey(it) }
    val pendingMovieRestore = remember(movieOriginKey, focusStore.currentBackGeneration()) {
        movieOriginKey?.let { focusStore.peekPendingRestore(it) }
    }
    var movieRestoreHandled by remember(movieOriginKey, pendingMovieRestore) { mutableStateOf(false) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = pendingMovieRestore?.verticalIndex ?: 0,
        initialFirstVisibleItemScrollOffset = pendingMovieRestore?.verticalOffset ?: 0
    )
    val castRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingMovieRestore?.containerId == "cast") pendingMovieRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingMovieRestore?.containerId == "cast") pendingMovieRestore.horizontalOffset else 0
    )
    val similarRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingMovieRestore?.containerId == "similar") pendingMovieRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingMovieRestore?.containerId == "similar") pendingMovieRestore.horizontalOffset else 0
    )
    val detailRestoreFocus = remember { FocusRequester() }
    var selectedCast by remember { mutableStateOf<CastMember?>(null) }

    val info = remember(movie, trailer) { movie?.movieHeroInfo(hasTrailer = trailer != null) }
    val actionCount = info?.actions?.size ?: 0
    val actionFocus = remember(actionCount) { List(actionCount) { FocusRequester() } }
    // The action that started the player gets the focus back on return (saved across the player route).
    var lastAction by rememberSaveable(movieOriginKey) { mutableIntStateOf(0) }
    var actionsFocused by remember { mutableStateOf(false) }
    var pageHasFocus by remember { mutableStateOf(false) }
    var userMovedFocus by remember { mutableStateOf(false) }

    // BACK (design 10.7): overlay closes first; from the rows back to the primary action; from the hero
    // to the origin (handled by the shell, which sees no secondary state then).
    val backStep = detailBackStep(
        overlayOpen = selectedCast != null,
        focusInLowerArea = pageHasFocus && !actionsFocused
    )
    val hasSecondary = backStep != DetailBackStep.TO_ORIGIN
    LaunchedEffect(hasSecondary) { onSecondaryStateChanged(hasSecondary) }
    DisposableEffect(Unit) { onDispose { onSecondaryStateChanged(false) } }
    // Scroll first: deep in the page the hero is not composed, so its action could not take focus yet.
    val focusPrimary: () -> Unit = {
        scope.launch {
            listState.animateScrollToItem(0)
            actionFocus.firstOrNull()?.let { requestFocusSafely(it) }
        }
    }
    // The info overlay takes the focus; closing it returns it to the card that opened it through the
    // page's restore requester (fallback: primary action), so the page never stays without focus.
    var overlayReturn by remember { mutableStateOf<Pair<String, Int>?>(null) }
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

    LaunchedEffect(movie?.id, pendingMovieRestore) {
        if (movie != null && pendingMovieRestore == null) {
            listState.scrollToItem(0)
        }
    }

    val resolvedCast = remember(castMembers, movie?.castMembers, movie?.cast) {
        when {
            castMembers.isNotEmpty() -> castMembers
            movie != null && movie.castMembers.isNotEmpty() -> movie.castMembers
            movie != null -> movie.cast.map { CastMember(name = it) }
            else -> emptyList()
        }
    }

    val castRestoreIdx = remember(resolvedCast, pendingMovieRestore) {
        if (pendingMovieRestore?.containerId == "cast") {
            NavigationFocusStore.resolveTargetIndex(
                pendingMovieRestore.itemId,
                resolvedCast.map { it.stableFocusId() },
                pendingMovieRestore.horizontalIndex
            )
        } else null
    }
    val similarRestoreIdx = remember(similarItems, pendingMovieRestore) {
        if (pendingMovieRestore?.containerId == "similar") {
            NavigationFocusStore.resolveTargetIndex(
                pendingMovieRestore.itemId,
                similarItems.map { it.item.id },
                pendingMovieRestore.horizontalIndex
            )
        } else null
    }

    LaunchedEffect(
        movieOriginKey,
        pendingMovieRestore,
        resolvedCast.size,
        similarItems.size,
        similarLoading
    ) {
        val key = movieOriginKey ?: return@LaunchedEffect
        val ctx = pendingMovieRestore ?: return@LaunchedEffect
        if (movieRestoreHandled) return@LaunchedEffect
        when (ctx.containerId) {
            "cast" -> {
                if (resolvedCast.isEmpty()) return@LaunchedEffect
                movieRestoreHandled = true
                listState.scrollToItem(ctx.verticalIndex.coerceAtLeast(1), ctx.verticalOffset.coerceAtLeast(0))
                castRestoreIdx?.let { castRowState.scrollToItem(it) }
                requestFocusSafely(detailRestoreFocus)
                focusStore.consumeRestore(key)
            }
            "similar" -> {
                if (similarItems.isEmpty() && similarLoading) return@LaunchedEffect
                movieRestoreHandled = true
                if (similarItems.isNotEmpty()) {
                    listState.scrollToItem(ctx.verticalIndex.coerceAtLeast(1), ctx.verticalOffset.coerceAtLeast(0))
                    similarRestoreIdx?.let { similarRowState.scrollToItem(it) }
                    requestFocusSafely(detailRestoreFocus)
                }
                focusStore.consumeRestore(key)
            }
            else -> {
                movieRestoreHandled = true
                focusStore.consumeRestore(key)
            }
        }
    }

    // Start focus: the primary action (or the action that opened the player). Never when a row restore
    // is pending or focus is already on the page, so it cannot overwrite a restored focus.
    val restoresRow = pendingMovieRestore?.containerId == "cast" || pendingMovieRestore?.containerId == "similar"
    // Joe 2026-12-07: while the page loads, the system may park the focus on a lower row (off screen, as the column
    // does not scroll for it); so only an own key press or focus already on an action keeps the start focus away.
    LaunchedEffect(movieOriginKey, actionCount > 0) {
        if (actionCount == 0 || restoresRow) return@LaunchedEffect
        withFrameNanos { }
        if (userMovedFocus || actionsFocused) return@LaunchedEffect
        listState.scrollToItem(0)
        requestFocusSafely(actionFocus[lastAction.coerceIn(0, actionCount - 1)], maxFrames = 30)
    }

    // Vertical scrolling is explicit: the hero rolls back only with focus on an action, a focused row
    // stands 82 dp below the top edge (below the title anchor). Rows keep the default horizontal behaviour.
    @OptIn(ExperimentalFoundationApi::class)
    val rowBringSpec = LocalBringIntoViewSpec.current
    @OptIn(ExperimentalFoundationApi::class)
    val columnBringSpec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
        }
    }
    val saveSimilarFocus: (String) -> Unit = { id ->
        movieOriginKey?.let { key ->
            focusStore.save(
                NavigationFocusContext(
                    originKey = key,
                    itemId = id,
                    containerId = "similar",
                    verticalIndex = listState.firstVisibleItemIndex,
                    verticalOffset = listState.firstVisibleItemScrollOffset,
                    horizontalIndex = similarRowState.firstVisibleItemIndex,
                    horizontalOffset = similarRowState.firstVisibleItemScrollOffset
                )
            )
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

    Box(modifier = Modifier.fillMaxSize().then(if (host == null) Modifier.background(CinemaColors.Obsidian) else Modifier)) {
        // While only the seed is there, the room stays (cache or previous room) unless the seed has a backdrop.
        ChromaticHeroBackdrop(
            item = if (detailLoaded) movie else movie?.takeIf { !it.backdropUrl.isNullOrBlank() },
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
            val m = movie
            if (m != null && info != null) {
                item(key = "movie_hero", contentType = "detail_hero") {
                    val movieContextMenuLauncher = LocalContextualMenuLauncher.current
                    MovieDetailHero(
                        // A seed without backdrop shows no poster yet: the poster fallback waits for the detail.
                        item = if (detailLoaded || !m.backdropUrl.isNullOrBlank()) m else m.copy(posterUrl = null),
                        logoState = logoState ?: if (!m.logoUrl.isNullOrBlank()) TitleLogoState.Available(m.logoUrl!!) else TitleLogoState.Unavailable,
                        info = info,
                        actionFocus = actionFocus,
                        onAction = { index, action ->
                            lastAction = index
                            when (action.kind) {
                                DetailAction.Kind.PLAY, DetailAction.Kind.FROM_START -> onPlay(action.fromStart)
                                DetailAction.Kind.TRAILER -> trailer?.ratingKey?.trim()?.takeIf { it.isNotEmpty() }?.let(onPlayTrailer)
                                DetailAction.Kind.REQUEST -> Unit // Seerr pages only (SE2d)
                            }
                        },
                        onPrimaryLongPress = {
                            movieContextMenuLauncher(
                                ContextualMenuRequest(target = ContextualActionMenuPolicy.targetFromMediaItem(m, availableInPlex = true))
                            )
                        },
                        onActionsFocusChanged = { focused ->
                            actionsFocused = focused
                            if (focused && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) {
                                scope.launch { listState.animateScrollToItem(0) }
                            }
                        }
                    )
                }

                if (resolvedCast.isNotEmpty()) {
                    item(key = "movie_cast", contentType = "cast_row") {
                        DetailRow(rowBringSpec, isFirst = true, onUp = focusPrimary, onEnter = { scrollRowToTop("movie_cast") }) {
                        CastPortraitRow(
                            castMembers = resolvedCast,
                            listState = castRowState,
                            restoreIndex = overlayReturn?.takeIf { it.first == "cast" && it.second >= 0 }?.second ?: castRestoreIdx,
                            restoreFocusRequester = detailRestoreFocus,
                            portraitSize = MovieDetailGeometry.CastPortrait,
                                onMemberClick = { member ->
                                    if (onOpenActor != null) {
                                        movieOriginKey?.let { key ->
                                            focusStore.save(
                                                NavigationFocusContext(
                                                    originKey = key,
                                                    itemId = member.stableFocusId(),
                                                    containerId = "cast",
                                                    verticalIndex = listState.firstVisibleItemIndex,
                                                    verticalOffset = listState.firstVisibleItemScrollOffset,
                                                    horizontalIndex = castRowState.firstVisibleItemIndex,
                                                    horizontalOffset = castRowState.firstVisibleItemScrollOffset
                                                )
                                            )
                                        }
                                        onOpenActor(member)
                                    } else {
                                        overlayReturn = "cast" to resolvedCast.indexOf(member)
                                        selectedCast = member
                                    }
                                }
                        )
                        }
                    }
                }

                if (similarItems.isNotEmpty() || similarLoading) {
                    item(key = "movie_similar", contentType = "poster_row") {
                        DetailRow(rowBringSpec, isFirst = resolvedCast.isEmpty(), onUp = focusPrimary, onEnter = { scrollRowToTop("movie_similar") }) {
                        SimilarContentRow(
                            title = stringResource(DesignR.string.detail_similar_movies),
                            items = similarItems,
                            loading = similarLoading,
                            listState = similarRowState,
                            restoreIndex = similarRestoreIdx,
                            restoreFocusRequester = detailRestoreFocus,
                            startPadding = MovieDetailGeometry.Margin,
                            posterWidth = MovieDetailGeometry.SimilarPoster,
                            // Plex title: its Plex detail page; BACK returns here with focus on this card.
                            onOpenPlexItem = { target ->
                                saveSimilarFocus(target.id)
                                val card = onOpenPlexMatch?.let { similarItems.firstOrNull { it.item.id == target.id } }
                                if (card != null) onOpenPlexMatch(card) else onOpenItem(target)
                            },
                            onOpenRemoteInfo = onOpenSeerrItem?.let { open ->
                                { info ->
                                    saveSimilarFocus(info.item.id)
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

        if (movie != null && info != null) {
            AnimatedVisibility(visible = anchorVisible, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
                MovieTitleAnchor(
                    item = movie,
                    logoState = logoState ?: TitleLogoState.Unavailable,
                    facts = info.facts,
                    room = host?.roomTarget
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
private fun MovieDetailScreenPreview() {
    PlexCinemaTheme {
        MovieDetailScreenContent(
            movie = TvPreviewSampleData.dune,
            onPlay = {},
            onOpenItem = {},
            onBack = {}
        )
    }
}
