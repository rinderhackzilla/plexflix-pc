package com.plexcinema.features.browse

import androidx.compose.foundation.layout.size
import com.plexcinema.core.designsystem.components.CinemaPosterGeometry
import androidx.compose.ui.unit.Dp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.SectionHeader
import com.plexcinema.core.designsystem.environment.ChromaticEnvironmentDefaults
import com.plexcinema.core.designsystem.environment.ChromaticHeroBackdrop
import com.plexcinema.core.designsystem.environment.LocalEnvironmentHost
import com.plexcinema.core.designsystem.components.VelvetContinueWatchingCard
import com.plexcinema.core.designsystem.components.VelvetHeroSlider
import com.plexcinema.core.designsystem.navigation.LocalNavigationFocusStore
import com.plexcinema.core.designsystem.navigation.requestFocusSafely
import com.plexcinema.core.designsystem.navigation.scrollMinimalIfNeeded
import com.plexcinema.domain.model.recommendationSubline
import com.plexcinema.domain.model.NavigationFocusContext
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.core.designsystem.components.VelvetFeatureCard
import com.plexcinema.core.designsystem.components.FeatureCardAction
import com.plexcinema.core.designsystem.components.VelvetMoreTile
import com.plexcinema.domain.usecase.HomeCardAction
import com.plexcinema.domain.usecase.HomeRowPolicy
import com.plexcinema.core.designsystem.components.VelvetPosterCard
import com.plexcinema.core.designsystem.components.RecentlyAddedPosterMeta
import com.plexcinema.core.designsystem.theme.CinemaTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.plexcinema.core.designsystem.components.CinematicTopBar
import com.plexcinema.core.designsystem.preview.TvPreview
import com.plexcinema.core.designsystem.preview.TvPreviewSampleData
import com.plexcinema.core.designsystem.theme.PlexCinemaTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plexcinema.core.designsystem.components.CinemaFocusButton
import com.plexcinema.core.designsystem.components.CinemaPillButton
import com.plexcinema.core.designsystem.navigation.ContextualMenuRequest
import com.plexcinema.core.designsystem.navigation.LocalContextualMenuFocusBridge
import com.plexcinema.core.designsystem.navigation.LocalContextualMenuLauncher
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.ContextualFocusFallbackPolicy
import com.plexcinema.domain.model.FocusFallbackTarget
import com.plexcinema.domain.model.FocusableSectionSnapshot
import com.plexcinema.domain.model.HomeLoadState
import com.plexcinema.domain.model.HomeReadinessStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.usecase.ContextualActionMenuPolicy
import com.plexcinema.domain.usecase.ContextualMediaAction
import com.plexcinema.domain.usecase.RecommendationGroupKind
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.domain.usecase.HomeHeroSlide
import com.plexcinema.domain.usecase.HomeHeroSliderPolicy
import com.plexcinema.domain.usecase.HomeHeroSource
import com.plexcinema.domain.usecase.HomeHeroState
import com.plexcinema.domain.usecase.HomeHeroStatus
import com.plexcinema.domain.usecase.RecommendationItem
import com.plexcinema.domain.usecase.RequestsCardNavigation
import com.plexcinema.domain.usecase.RequestsCardAction
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    onOpenItem: (MediaItem) -> Unit,
    onPlayPreview: () -> Unit = {},
    onPlayItem: (MediaItem) -> Unit = { onPlayPreview() },
    splashFinished: Boolean = true,
    onHomeLoadStateChanged: (HomeLoadState) -> Unit = {},
    onOpenPlexConnect: () -> Unit = {},
    contentStartPadding: androidx.compose.ui.unit.Dp = CinemaTheme.spacing.screenHorizontal,
    onScrolledChanged: (Boolean) -> Unit = {},
    heroFocusRequester: FocusRequester = remember { FocusRequester() },
    topBarFocusRequester: FocusRequester? = null,
    onOpenRequestsCard: ((DiscoverItem) -> Unit)? = null,
    onOpenDiscover: () -> Unit = {},
    viewModel: BrowseViewModel = hiltViewModel()
) {
    val state by viewModel.homeState.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingHome.collectAsStateWithLifecycle()
    val homeLoadState by viewModel.homeLoadState.collectAsStateWithLifecycle()
    val focusStore = LocalNavigationFocusStore.current
    val homeOriginKey = NavigationFocusStore.homeKey()
    val pendingHomeRestore = remember(focusStore.currentBackGeneration()) {
        focusStore.peekPendingRestore(homeOriginKey)
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = pendingHomeRestore?.verticalIndex ?: 0,
        initialFirstVisibleItemScrollOffset = pendingHomeRestore?.verticalOffset ?: 0
    )
    val lifecycleOwner = LocalLifecycleOwner.current
    var manualResetTick by remember { mutableIntStateOf(0) }
    var initialHeroFocused by remember(pendingHomeRestore) { mutableStateOf(false) }
    var isLifecycleResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isLifecycleResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 12 }
    }
    LaunchedEffect(isScrolled) {
        onScrolledChanged(isScrolled)
    }
    LaunchedEffect(homeLoadState) {
        onHomeLoadStateChanged(homeLoadState)
    }

    // Joe 2026-12-07: der Startfokus liegt auf der ersten Karte von Weiterschauen (sonst der ersten Reihe);
    // der Hero ist nur optischer Anker und bekommt den Startfokus nur, wenn es keine Reihe gibt.
    val startFocusRequester = remember { FocusRequester() }
    val startFocus = com.plexcinema.domain.model.HomeStartFocusPolicy.resolve(
        status = homeLoadState.status,
        hasFirstRow = state.continueWatching.isNotEmpty() || state.recentlyAdded.isNotEmpty(),
        hasHero = state.heroState.slides.isNotEmpty()
    )
    LaunchedEffect(splashFinished, startFocus, pendingHomeRestore) {
        if (pendingHomeRestore != null) return@LaunchedEffect
        if (splashFinished && startFocus != com.plexcinema.domain.model.HomeStartFocus.WAIT && !initialHeroFocused) {
            initialHeroFocused = true
            val target = if (startFocus == com.plexcinema.domain.model.HomeStartFocus.FIRST_ROW) startFocusRequester else heroFocusRequester
            // Scroll first: a Home left further down comes back there, and the first row is not composed yet.
            listState.scrollToItem(0)
            com.plexcinema.core.designsystem.navigation.requestFocusSafely(target)
        }
    }

    // Automatische Rotation (6-8s), pausiert bei inaktivem Lifecycle; ändert niemals den Fokus
    LaunchedEffect(
        splashFinished,
        isLifecycleResumed,
        state.heroState.slides.size,
        state.heroState.activeIndex,
        manualResetTick
    ) {
        if (splashFinished && isLifecycleResumed && state.heroState.slides.size > 1) {
            delay(HomeHeroSliderPolicy.AUTO_ROTATE_INTERVAL_MS)
            viewModel.nextHeroSlide()
        }
    }

    LaunchedEffect(isLifecycleResumed) {
        if (isLifecycleResumed) {
            viewModel.refreshRecentlyAddedIfStale()
        }
    }

    val progressVersion by viewModel.progressVersion.collectAsStateWithLifecycle()

    HomeScreenContent(
        state = state,
        isLoading = isLoading,
        progressVersion = progressVersion,
        homeLoadState = homeLoadState,
        contentStartPadding = contentStartPadding,
        onOpenItem = onOpenItem,
        onPreviousHeroSlide = {
            manualResetTick++
            viewModel.previousHeroSlide()
        },
        onNextHeroSlide = {
            manualResetTick++
            viewModel.nextHeroSlide()
        },
        onLoadMoreRecentlyAdded = { viewModel.loadMoreRecentlyAdded() },
        onRetryRecentlyAdded = { viewModel.retryRecentlyAdded() },
        onRetryLoad = { viewModel.refreshHomeContent() },
        onOpenPlexConnect = onOpenPlexConnect,
        heroFocusRequester = heroFocusRequester,
        startFocusRequester = startFocusRequester,
        topBarFocusRequester = topBarFocusRequester,
        listState = listState,
        onOpenRequestsCard = onOpenRequestsCard,
        onOpenDiscover = onOpenDiscover
    )
}

@Composable
fun HomeScreenContent(
    state: HomeUiState,
    isLoading: Boolean = false,
    progressVersion: Long = 0L,
    homeLoadState: HomeLoadState = HomeLoadState(),
    contentStartPadding: androidx.compose.ui.unit.Dp = CinemaTheme.spacing.screenHorizontal,
    onOpenItem: (MediaItem) -> Unit,
    onPlayPreview: () -> Unit = {},
    onPreviousHeroSlide: () -> Unit = {},
    onNextHeroSlide: () -> Unit = {},
    onLoadMoreRecentlyAdded: () -> Unit = {},
    onRetryRecentlyAdded: () -> Unit = {},
    onRetryLoad: () -> Unit = {},
    onOpenPlexConnect: () -> Unit = {},
    heroFocusRequester: FocusRequester = remember { FocusRequester() },
    startFocusRequester: FocusRequester = remember { FocusRequester() },
    topBarFocusRequester: FocusRequester? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    onOpenRequestsCard: ((DiscoverItem) -> Unit)? = null,
    /** „Mehr entdecken“ at the end of the „Entdecken“ row opens the Discover page. */
    onOpenDiscover: () -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val screenHeightDp = configuration.screenHeightDp.coerceAtLeast(480)
    val heroHeight = (screenHeightDp * 0.58f).coerceIn(300f, 340f).dp
    // B2 (UX-014, OE-08): one fixed width per card type instead of widths derived from the screen width.
    val landscapeCardWidth = CinemaPosterGeometry.CONTINUE_WATCHING_CARD_WIDTH
    val posterCardWidth = CinemaPosterGeometry.POSTER_CARD_WIDTH

    val heroSlides = state.heroState.slides.map { it.item }
    val hasHero = heroSlides.isNotEmpty()
    // Joe 2026-12-07: Home shows before the catalog; the hero keeps its space until it arrives.
    val heroPending = !hasHero && !isLoading && homeHeroPending(state)
    val hasHeroSlot = hasHero || heroPending
    val firstRowFocusRequester = remember { FocusRequester() }
    val rowFocus = rememberHomeRowFocus()
    // Die erste (bzw. zuletzt fokussierte) Karte der ersten Reihe ist das Startfokus-Ziel; solange der Hero fehlt, auch Ziel für heroFocusRequester.
    val firstCardFocus = Modifier
        .focusRequester(firstRowFocusRequester)
        .focusRequester(startFocusRequester)
        .then(if (heroPending) Modifier.focusRequester(heroFocusRequester) else Modifier)
    val restoreItemFocusRequester = remember { FocusRequester() }
    var selectedExternalRec by remember { mutableStateOf<RecommendationItem?>(null) }

    val focusStore = LocalNavigationFocusStore.current
    val contextMenuLauncher = LocalContextualMenuLauncher.current
    val focusBridge = LocalContextualMenuFocusBridge.current
    val homeOriginKey = NavigationFocusStore.homeKey()
    val pendingFocusSnapshot = focusBridge?.pendingFocusSnapshot?.collectAsStateWithLifecycle()?.value
    var activeFallbackTarget by remember { mutableStateOf<FocusFallbackTarget.Item?>(null) }
    val fallbackFocusRequester = remember { FocusRequester() }
    val pendingRestore = remember(focusStore.currentBackGeneration()) {
        focusStore.peekPendingRestore(homeOriginKey)
    }
    var homeRestoreHandled by remember(pendingRestore) { mutableStateOf(false) }

    val cwRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingRestore?.containerId == "continue_watching") pendingRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingRestore?.containerId == "continue_watching") pendingRestore.horizontalOffset else 0
    )
    val recentRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingRestore?.containerId == "recently_added") pendingRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingRestore?.containerId == "recently_added") pendingRestore.horizontalOffset else 0
    )
    val discoverRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingRestore?.containerId == "discover_for_you") pendingRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingRestore?.containerId == "discover_for_you") pendingRestore.horizontalOffset else 0
    )

    val recGroupsForRestore = state.recommendations.groups.filter { it.items.isNotEmpty() }
    val rowStatesByContainer = remember { mutableMapOf<String, androidx.compose.foundation.lazy.LazyListState>() }

    fun saveHomeFocus(
        item: MediaItem,
        containerId: String,
        rowState: androidx.compose.foundation.lazy.LazyListState? = null
    ) {
        focusStore.save(
            NavigationFocusContext(
                originKey = homeOriginKey,
                itemId = item.id,
                containerId = containerId,
                verticalIndex = listState.firstVisibleItemIndex,
                verticalOffset = listState.firstVisibleItemScrollOffset,
                horizontalIndex = rowState?.firstVisibleItemIndex ?: 0,
                horizontalOffset = rowState?.firstVisibleItemScrollOffset ?: 0
            )
        )
    }

    fun saveHomeFocusAndOpen(
        item: MediaItem,
        containerId: String,
        rowState: androidx.compose.foundation.lazy.LazyListState? = null
    ) {
        saveHomeFocus(item, containerId, rowState)
        onOpenItem(item)
    }

    val currentHomeSections = remember(
        state.continueWatching,
        state.recentlyAdded,
        recGroupsForRestore,
        state.discoverForYou
    ) {
        // Same order as the rows on screen (HomeRowPolicy), so the section index matches the list position.
        HomeRowPolicy.rowOrder(
            hasContinueWatching = state.continueWatching.isNotEmpty(),
            groups = recGroupsForRestore,
            hasDiscoverFallback = state.discoverForYou.isNotEmpty(),
            hasRecentlyAdded = state.recentlyAdded.isNotEmpty()
        ).map { id ->
            when (id) {
                HomeRowPolicy.CONTINUE_WATCHING -> FocusableSectionSnapshot(id, state.continueWatching.map { it.effectiveActionRatingKey })
                HomeRowPolicy.RECENTLY_ADDED -> FocusableSectionSnapshot(id, state.recentlyAdded.map { it.effectiveActionRatingKey })
                HomeRowPolicy.DISCOVER_FALLBACK -> FocusableSectionSnapshot(id, state.discoverForYou.map { it.effectiveActionRatingKey })
                else -> FocusableSectionSnapshot(id, recGroupsForRestore.first { it.id == id }.items.map { it.item.effectiveActionRatingKey })
            }
        }
    }

    fun launchHomeContextMenu(
        item: MediaItem,
        containerId: String,
        rowState: androidx.compose.foundation.lazy.LazyListState? = null,
        availableInPlex: Boolean = true,
        onActionCompleted: (ContextualMediaAction) -> Unit = {}
    ) {
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot(
            originKey = homeOriginKey,
            sectionId = containerId,
            itemId = item.effectiveActionRatingKey,
            sections = currentHomeSections,
            capturedProgressVersion = progressVersion
        )
        contextMenuLauncher(
            ContextualMenuRequest(
                target = ContextualActionMenuPolicy.targetFromMediaItem(item, availableInPlex = availableInPlex),
                focusSnapshot = snapshot,
                onBeforeNavigate = { saveHomeFocus(item, containerId, rowState) },
                onActionCompleted = onActionCompleted
            )
        )
    }

    LaunchedEffect(pendingFocusSnapshot, progressVersion, isLoading, currentHomeSections) {
        val snapshot = pendingFocusSnapshot ?: return@LaunchedEffect
        if (snapshot.originKey != homeOriginKey) return@LaunchedEffect
        if (progressVersion <= snapshot.capturedProgressVersion || isLoading) return@LaunchedEffect

        when (val resolved = ContextualFocusFallbackPolicy.resolveTarget(snapshot, currentHomeSections)) {
            is FocusFallbackTarget.Item -> {
                activeFallbackTarget = resolved
                val sectionIdxInColumn = currentHomeSections.indexOfFirst { it.sectionId == resolved.sectionId }
                if (sectionIdxInColumn >= 0) {
                    val verticalIdx = (if (hasHeroSlot) 1 else 0) + sectionIdxInColumn
                    listState.scrollMinimalIfNeeded(verticalIdx)
                }
                val targetRowState = when (resolved.sectionId) {
                    "continue_watching" -> cwRowState
                    "recently_added" -> recentRowState
                    "discover_for_you" -> discoverRowState
                    else -> rowStatesByContainer[resolved.sectionId]
                }
                targetRowState?.scrollMinimalIfNeeded(resolved.indexInSection)
                val focused = requestFocusSafely(fallbackFocusRequester)
                if (!focused) {
                    requestFocusSafely(heroFocusRequester)
                }
                activeFallbackTarget = null
            }
            FocusFallbackTarget.ParentContainer -> {
                activeFallbackTarget = null
                listState.scrollMinimalIfNeeded(0)
                requestFocusSafely(heroFocusRequester)
            }
        }
        focusBridge?.clearPendingFocusSnapshot(homeOriginKey)
    }

    LaunchedEffect(
        pendingRestore,
        isLoading,
        hasHero,
        state.continueWatching.size,
        state.recentlyAdded.size,
        recGroupsForRestore.size,
        state.discoverForYou.size
    ) {
        val ctx = pendingRestore ?: return@LaunchedEffect
        if (homeRestoreHandled) return@LaunchedEffect
        if (ctx.containerId == "hero") {
            if (!hasHero && isLoading) return@LaunchedEffect
            homeRestoreHandled = true
            listState.scrollToItem(0, 0)
            requestFocusSafely(heroFocusRequester)
            focusStore.consumeRestore(homeOriginKey)
            return@LaunchedEffect
        }
        val targetItems: List<String> = when (ctx.containerId) {
            "continue_watching" -> state.continueWatching.map { it.id }
            "recently_added" -> state.recentlyAdded.map { it.id }
            "discover_for_you" -> state.discoverForYou.map { it.id }
            else -> recGroupsForRestore.firstOrNull { it.id == ctx.containerId }?.items?.map { it.item.id }.orEmpty()
        }
        if (targetItems.isEmpty() && isLoading) return@LaunchedEffect
        homeRestoreHandled = true
        listState.scrollToItem(ctx.verticalIndex.coerceAtLeast(0), ctx.verticalOffset.coerceAtLeast(0))
        val targetRowState = when (ctx.containerId) {
            "continue_watching" -> cwRowState
            "recently_added" -> recentRowState
            "discover_for_you" -> discoverRowState
            else -> rowStatesByContainer[ctx.containerId]
        }
        val targetIdx = NavigationFocusStore.resolveTargetIndex(ctx.itemId, targetItems, ctx.horizontalIndex)
        if (targetIdx != null && targetRowState != null) {
            targetRowState.scrollToItem(targetIdx)
            val focused = requestFocusSafely(restoreItemFocusRequester)
            if (!focused) {
                requestFocusSafely(heroFocusRequester)
            }
        } else {
            requestFocusSafely(heroFocusRequester)
        }
        focusStore.consumeRestore(homeOriginKey)
    }

    fun scrollBackToHero() {
        coroutineScope.launch {
            listState.animateScrollToItem(0, 0)
            runCatching { heroFocusRequester.requestFocus() }
        }
    }

    val firstRowKey = currentHomeSections.firstOrNull()?.sectionId

    @OptIn(ExperimentalFoundationApi::class)
    val defaultHomeBringSpec = LocalBringIntoViewSpec.current
    @OptIn(ExperimentalFoundationApi::class)
    val homeBringSpec = remember(defaultHomeBringSpec, listState) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                if (listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0 &&
                    offset >= 0f &&
                    offset + size <= containerSize
                ) {
                    return 0f
                }
                return defaultHomeBringSpec.calculateScrollDistance(offset, size, containerSize)
                    .let { if (kotlin.math.abs(it) < PAGE_NUDGE_PX) 0f else it }
            }
        }
    }

    // Chromatic Environment (M4): the room is drawn by the shell, the stage scrolls with the hero.
    val artworkOnStage = LocalEnvironmentHost.current != null
    val density = androidx.compose.ui.platform.LocalDensity.current
    val heroScrollPx = with(density) { (heroHeight + CinemaTheme.spacing.sectionGap).toPx() }
    val stageHeightPx = with(density) { ChromaticEnvironmentDefaults.StageHeight.toPx() }
    val activeHeroItem = heroSlides.getOrNull(state.heroState.activeIndex.coerceIn(0, (heroSlides.size - 1).coerceAtLeast(0)))
    val heroNeighbours = if (heroSlides.size > 1) {
        val i = heroSlides.indexOf(activeHeroItem)
        listOf(heroSlides[(i + 1) % heroSlides.size]) // the rotation goes forward; keep only one scene warm
    } else {
        emptyList()
    }

    @OptIn(ExperimentalFoundationApi::class)
    androidx.compose.runtime.CompositionLocalProvider(LocalBringIntoViewSpec provides homeBringSpec) {
        Box(modifier = Modifier.fillMaxSize()) {
        ChromaticHeroBackdrop(
            item = activeHeroItem,
            preload = heroNeighbours,
            offsetY = {
                when (listState.firstVisibleItemIndex) {
                    0 -> -listState.firstVisibleItemScrollOffset.toFloat()
                    1 -> -(heroScrollPx + listState.firstVisibleItemScrollOffset)
                    else -> -stageHeightPx
                }
            }
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(if (artworkOnStage) Modifier else Modifier.background(CinemaTheme.colors.obsidian)),
            verticalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.sectionGap)
        ) {
        // 1. Dynamic Trending Hero Slider (HOME-001)
        if (hasHero) {
            item(key = "hero", contentType = "hero") {
                val heroLogoStates = remember(state.heroState.slides) {
                    state.heroState.slides.associate { it.item.id to it.logoState }
                }
                VelvetHeroSlider(
                    slides = heroSlides,
                    activeIndex = state.heroState.activeIndex,
                    onPreviousSlide = onPreviousHeroSlide,
                    onNextSlide = onNextHeroSlide,
                    onOpenSlide = { item -> saveHomeFocusAndOpen(item, containerId = "hero") },
                    logoStates = heroLogoStates,
                    heroHeight = heroHeight,
                    artworkOnStage = artworkOnStage,
                    heroFocusRequester = heroFocusRequester,
                    downFocusRequester = if (firstRowKey != null) firstRowFocusRequester else null,
                    onHeroFocused = {
                        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                            coroutineScope.launch {
                                androidx.compose.runtime.withFrameNanos { }
                                listState.animateScrollToItem(0, 0)
                            }
                        }
                    }
                )
            }
        } else if (heroPending) {
            // Same key as the slider, so the list keeps its position when the hero arrives.
            item(key = "hero", contentType = "hero") {
                Spacer(modifier = Modifier.fillMaxWidth().height(heroHeight))
            }
        } else if (isLoading || state.heroState.status == HomeHeroStatus.LOADING) {
            item(key = "home_loading", contentType = "loading") {
                // „Wird geladen“: spinner and text centered like „Anmeldung läuft“, over the Home background.
                com.plexcinema.core.designsystem.components.CinemaStatusIndicator(
                    text = stringResource(DesignR.string.start_loading),
                    modifier = Modifier
                        .fillParentMaxSize()
                        .focusRequester(heroFocusRequester)
                        .focusable()
                )
            }
        } else if (homeLoadState.status == HomeReadinessStatus.ERROR) {
            item(key = "home_error", contentType = "error") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = contentStartPadding,
                            end = contentStartPadding,
                            top = CinemaTheme.spacing.topBarHeight + 24.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(DesignR.string.browse_home_error_title),
                        color = CinemaTheme.colors.textPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = homeLoadState.errorMessage ?: stringResource(DesignR.string.browse_home_error_hint),
                        color = CinemaTheme.colors.textMuted,
                        fontSize = 15.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CinemaPillButton(
                            label = stringResource(DesignR.string.action_retry),
                            primary = true,
                            modifier = Modifier.focusRequester(heroFocusRequester),
                            onClick = onRetryLoad
                        )
                        CinemaPillButton(
                            label = stringResource(DesignR.string.browse_check_server),
                            primary = false,
                            onClick = onOpenPlexConnect
                        )
                    }
                }
            }
        } else {
            item(key = "home_empty", contentType = "empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .padding(
                            start = contentStartPadding,
                            end = contentStartPadding,
                            top = CinemaTheme.spacing.topBarHeight
                        )
                        .focusRequester(heroFocusRequester)
                        .focusable(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = stringResource(DesignR.string.home_empty_pms),
                        style = CinemaTheme.typography.body
                    )
                }
            }
        }

        // 2. Continue Watching (4-Spalten-Referenz, 16:9 Querformat)
        if (state.continueWatching.isNotEmpty()) {
            item(key = "continue_watching", contentType = "cw_row") {
                HomeRowScroll(staysPut = firstRowKey == "continue_watching") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (firstRowKey == "continue_watching" && hasHero) {
                                    Modifier.onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                            scrollBackToHero()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        SectionHeader(
                            title = stringResource(DesignR.string.home_section_continue_watching),
                            modifier = Modifier.padding(horizontal = contentStartPadding)
                        )
                        val cwRestoreIdx = if (pendingRestore?.containerId == "continue_watching") {
                            NavigationFocusStore.resolveTargetIndex(
                                pendingRestore.itemId,
                                state.continueWatching.map { it.id },
                                pendingRestore.horizontalIndex
                            )
                        } else null
                        val cwKeys = state.continueWatching.map { "cw_${it.id}_${it.playableRatingKey.orEmpty()}" }
                        val cwEntryIdx = rowFocus.entryIndex("continue_watching", cwKeys)
                        LazyRow(
                            state = cwRowState,
                            modifier = rowFocus.row("continue_watching", cwRowState),
                            contentPadding = PaddingValues(horizontal = contentStartPadding, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(state.continueWatching, key = { index, _ -> cwKeys[index] }) { index, item ->
                                val isFallbackTarget = activeFallbackTarget?.sectionId == "continue_watching" &&
                                    activeFallbackTarget?.itemId == item.effectiveActionRatingKey
                                VelvetContinueWatchingCard(
                                    item = item,
                                    onClick = { saveHomeFocusAndOpen(item, "continue_watching", cwRowState) },
                                    onLongPress = {
                                        launchHomeContextMenu(
                                            item = item,
                                            containerId = "continue_watching",
                                            rowState = cwRowState
                                        )
                                    },
                                    cardWidth = landscapeCardWidth,
                                    modifier = Modifier
                                        .then(rowFocus.card("continue_watching", cwKeys[index]))
                                        .then(if (firstRowKey == "continue_watching" && index == cwEntryIdx) firstCardFocus else Modifier)
                                        .then(if (cwRestoreIdx == index) Modifier.focusRequester(restoreItemFocusRequester) else Modifier)
                                        .then(if (isFallbackTarget) Modifier.focusRequester(fallbackFocusRequester) else Modifier)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3./4./6. Empfehlungsgruppen (DISC-002). Joe 2026-12-07: „Für dich empfohlen“ und „Entdecken“ direkt nach
        // „Weiterschauen“, dann „Kürzlich hinzugefügt“, danach die übrigen Gruppen (HomeRowPolicy).
        val recGroups = state.recommendations.groups.filter { it.items.isNotEmpty() }
        val (leadRecGroups, restRecGroups) = HomeRowPolicy.split(recGroups)
        fun androidx.compose.foundation.lazy.LazyListScope.recGroupRow(group: com.plexcinema.domain.usecase.RecommendationGroup) {
            item(key = group.id, contentType = "poster_row") {
                HomeRowScroll(staysPut = firstRowKey == group.id) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (firstRowKey == group.id && hasHero) {
                                    Modifier.onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                            scrollBackToHero()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        // HOME-004: the configuration carries the app language, so a switch re-reads the group title.
                        val configuration = LocalConfiguration.current
                        val displayGroupTitle = if (group.kind == RecommendationGroupKind.EXTERNAL_DISCOVERY) {
                            stringResource(DesignR.string.nav_discover)
                        } else {
                            remember(group, configuration) { group.title }
                        }
                        val displayGroupSubtitle = remember(group, configuration) { group.subtitle }
                        SectionHeader(
                            title = displayGroupTitle,
                            modifier = Modifier.padding(horizontal = contentStartPadding)
                        )
                        if (displayGroupSubtitle.isNotBlank()) {
                            Text(
                                text = displayGroupSubtitle,
                                style = CinemaTheme.typography.meta.copy(color = CinemaTheme.colors.textMuted),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(
                                    start = contentStartPadding,
                                    end = contentStartPadding,
                                    bottom = 4.dp
                                )
                            )
                        }
                        val useEditorialFeatureCards = group.kind == RecommendationGroupKind.PERSONALIZED_FOR_YOU ||
                            group.kind == RecommendationGroupKind.GENERAL_TRENDING ||
                            group.kind == RecommendationGroupKind.EXTERNAL_DISCOVERY
                        val groupRowState = rememberLazyListState(
                            initialFirstVisibleItemIndex = if (pendingRestore?.containerId == group.id) pendingRestore.horizontalIndex else 0,
                            initialFirstVisibleItemScrollOffset = if (pendingRestore?.containerId == group.id) pendingRestore.horizontalOffset else 0
                        )
                        rowStatesByContainer[group.id] = groupRowState
                        val groupRestoreIdx = if (pendingRestore?.containerId == group.id) {
                            NavigationFocusStore.resolveTargetIndex(
                                pendingRestore.itemId,
                                group.items.map { it.item.id },
                                pendingRestore.horizontalIndex
                            )
                        } else null
                        val groupKeys = group.items.map { "${group.id}_${it.item.id}" }
                        val groupEntryIdx = rowFocus.entryIndex(group.id, groupKeys)
                        LazyRow(
                            state = groupRowState,
                            modifier = rowFocus.row(group.id, groupRowState),
                            contentPadding = PaddingValues(horizontal = contentStartPadding, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.cardGap)
                        ) {
                            itemsIndexed(group.items, key = { index, _ -> groupKeys[index] }) { index, rec ->
                                val isFallbackTarget = activeFallbackTarget?.sectionId == group.id &&
                                    activeFallbackTarget?.itemId == rec.item.effectiveActionRatingKey
                                val cardModifier = rowFocus.card(group.id, groupKeys[index])
                                    .then(if (firstRowKey == group.id && index == groupEntryIdx) firstCardFocus else Modifier)
                                    .then(if (groupRestoreIdx == index) Modifier.focusRequester(restoreItemFocusRequester) else Modifier)
                                    .then(if (isFallbackTarget) Modifier.focusRequester(fallbackFocusRequester) else Modifier)
                                val clickAction = {
                                    // M5 P6 (E-S-1): matched and Requests movies go through the SE2 router
                                    // (Plex only when certain or verified); series keep the info overlay until SE3.
                                    val open = onOpenRequestsCard
                                    when (RequestsCardNavigation.actionFor(rec.item, rec.availableInPlex, rec.plexMatch)) {
                                        RequestsCardAction.OPEN_PLEX -> saveHomeFocusAndOpen(rec.item, group.id, groupRowState)
                                        RequestsCardAction.ROUTE -> if (open != null) {
                                            saveHomeFocus(rec.item, group.id, groupRowState)
                                            open(DiscoverItem(rec.item, rec.availableInPlex, rec.plexMatch))
                                        } else if (rec.availableInPlex) {
                                            saveHomeFocusAndOpen(rec.item, group.id, groupRowState)
                                        } else {
                                            selectedExternalRec = rec
                                        }
                                        RequestsCardAction.SERIES_LEGACY,
                                        RequestsCardAction.NONE -> if (rec.availableInPlex) {
                                            saveHomeFocusAndOpen(rec.item, group.id, groupRowState)
                                        } else {
                                            selectedExternalRec = rec
                                        }
                                    }
                                }
                                val longPressAction = if (rec.availableInPlex) {
                                    { launchHomeContextMenu(rec.item, group.id, groupRowState, availableInPlex = true) }
                                } else {
                                    null
                                }
                                // Joe 2026-12-07: the card is the button; „Angefragt“ is greyed but OK still opens the Requests detail page.
                                val homeAction = HomeRowPolicy.actionFor(group.kind, rec.availableInPlex, rec.availabilityStatus)
                                val cardAction = when (homeAction) {
                                    HomeCardAction.REQUEST -> FeatureCardAction(stringResource(DesignR.string.status_request))
                                    HomeCardAction.REQUESTED -> FeatureCardAction(stringResource(DesignR.string.status_pending), enabled = false)
                                    // The whole card opens the details, so no button for that.
                                    HomeCardAction.DETAILS, null -> null
                                }
                                // Every card of a feature row is a feature card (no-art items get the velvet fallback):
                                // a taller 2:3 poster in the row changed its height while scrolling and moved the rows below.
                                if (useEditorialFeatureCards) {
                                    VelvetFeatureCard(
                                        item = rec.item,
                                        onClick = clickAction,
                                        action = cardAction,
                                        showAvailability = false,
                                        onLongPress = longPressAction,
                                        modifier = cardModifier,
                                        // Nachtrag: compact meta line only in „Für dich empfohlen“.
                                        subline = if (group.kind == RecommendationGroupKind.PERSONALIZED_FOR_YOU) {
                                            recommendationSubline(rec.item)
                                        } else {
                                            null
                                        }
                                    )
                                } else {
                                    VelvetPosterCard(
                                        item = rec.item,
                                        onClick = clickAction,
                                        onLongPress = longPressAction,
                                        cardWidth = posterCardWidth,
                                        modifier = cardModifier
                                    )
                                }
                            }
                            // Joe 2026-12-07: the „Entdecken“ row ends with a tile to the Discover page.
                            if (group.kind == RecommendationGroupKind.EXTERNAL_DISCOVERY) {
                                item(key = "${group.id}_more") {
                                    VelvetMoreTile(
                                        label = stringResource(DesignR.string.home_more_discover),
                                        onClick = onOpenDiscover,
                                        modifier = rowFocus.card(group.id, "${group.id}_more")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        leadRecGroups.forEach { recGroupRow(it) }
        if (recGroups.isEmpty() && state.recommendations.isEmpty && !isLoading && homeLoadState.status == HomeReadinessStatus.READY) {
            item(key = "discover_for_you_empty", contentType = "empty_rec") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = contentStartPadding, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SectionHeader(title = stringResource(DesignR.string.home_section_discover_for_you))
                    Text(
                        text = stringResource(DesignR.string.browse_recommendations_empty),
                        style = CinemaTheme.typography.body.copy(color = CinemaTheme.colors.textMuted),
                        maxLines = 2
                    )
                }
            }
        } else if (recGroups.isEmpty() && state.discoverForYou.isNotEmpty()) {
            item(key = "discover_for_you", contentType = "poster_row") {
                HomeRowScroll(staysPut = firstRowKey == "discover_for_you") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (firstRowKey == "discover_for_you" && hasHero) {
                                    Modifier.onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                            scrollBackToHero()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        SectionHeader(
                            title = stringResource(DesignR.string.home_section_discover_for_you),
                            modifier = Modifier.padding(horizontal = contentStartPadding)
                        )
                        val discoverRestoreIdx = if (pendingRestore?.containerId == "discover_for_you") {
                            NavigationFocusStore.resolveTargetIndex(
                                pendingRestore.itemId,
                                state.discoverForYou.map { it.id },
                                pendingRestore.horizontalIndex
                            )
                        } else null
                        val discoverKeys = state.discoverForYou.map { "discover_${it.id}" }
                        val discoverEntryIdx = rowFocus.entryIndex("discover_for_you", discoverKeys)
                        LazyRow(
                            state = discoverRowState,
                            modifier = rowFocus.row("discover_for_you", discoverRowState),
                            contentPadding = PaddingValues(horizontal = contentStartPadding, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.cardGap)
                        ) {
                            itemsIndexed(state.discoverForYou, key = { index, _ -> discoverKeys[index] }) { index, item ->
                                VelvetPosterCard(
                                    item = item,
                                    onClick = { saveHomeFocusAndOpen(item, "discover_for_you", discoverRowState) },
                                    cardWidth = posterCardWidth,
                                    modifier = rowFocus.card("discover_for_you", discoverKeys[index])
                                        .then(if (firstRowKey == "discover_for_you" && index == discoverEntryIdx) firstCardFocus else Modifier)
                                        .then(if (discoverRestoreIdx == index) Modifier.focusRequester(restoreItemFocusRequester) else Modifier)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Kürzlich hinzugefügt (LIBRARY-005: Plex-native, 24er-Pagination bis max. 60)
        val showRecentlyAddedError = state.recentlyAdded.isEmpty() && !state.recentlyAddedState.errorMessage.isNullOrBlank()
        if (state.recentlyAdded.isNotEmpty() || showRecentlyAddedError) {
            item(key = "recently_added", contentType = "recent_row") {
                HomeRowScroll(staysPut = firstRowKey == "recently_added") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (firstRowKey == "recently_added" && hasHero) {
                                    Modifier.onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                                            scrollBackToHero()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        SectionHeader(
                            title = stringResource(DesignR.string.home_section_recently_added),
                            modifier = Modifier.padding(horizontal = contentStartPadding)
                        )
                        if (showRecentlyAddedError) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = contentStartPadding, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = state.recentlyAddedState.errorMessage ?: stringResource(DesignR.string.browse_recently_added_error),
                                    style = CinemaTheme.typography.body,
                                    color = CinemaTheme.colors.textMuted,
                                    modifier = Modifier.weight(1f)
                                )
                                CinemaPillButton(
                                    label = stringResource(DesignR.string.action_retry),
                                    onClick = onRetryRecentlyAdded
                                )
                            }
                        } else {
                            val recentRestoreIdx = if (pendingRestore?.containerId == "recently_added") {
                                NavigationFocusStore.resolveTargetIndex(
                                    pendingRestore.itemId,
                                    state.recentlyAdded.map { it.id },
                                    pendingRestore.horizontalIndex
                                )
                            } else null
                            val recentKeys = state.recentlyAdded.map { "recent_${it.id}" }
                            val recentEntryIdx = rowFocus.entryIndex("recently_added", recentKeys)
                            LazyRow(
                                state = recentRowState,
                                modifier = rowFocus.row("recently_added", recentRowState),
                                contentPadding = PaddingValues(horizontal = contentStartPadding, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                itemsIndexed(state.recentlyAdded, key = { index, _ -> recentKeys[index] }) { index, item ->
                                    val isFallbackTarget = activeFallbackTarget?.sectionId == "recently_added" &&
                                        activeFallbackTarget?.itemId == item.effectiveActionRatingKey
                                    // Designsystem: „Kürzlich hinzugefügt“ with posters, the same card as the other poster rows.
                                    VelvetPosterCard(
                                        item = item,
                                        onClick = { saveHomeFocusAndOpen(item, "recently_added", recentRowState) },
                                        onLongPress = { launchHomeContextMenu(item, "recently_added", recentRowState) },
                                        onFocusedChanged = { focused ->
                                            if (focused &&
                                                state.recentlyAddedState.hasMore &&
                                                !state.recentlyAddedState.isLoadingMore &&
                                                index >= (state.recentlyAdded.size - 4).coerceAtLeast(0)
                                            ) {
                                                onLoadMoreRecentlyAdded()
                                            }
                                        },
                                        cardWidth = posterCardWidth,
                                        meta = { focused -> RecentlyAddedPosterMeta(item, focused) },
                                        modifier = rowFocus.card("recently_added", recentKeys[index])
                                            .then(if (firstRowKey == "recently_added" && index == recentEntryIdx) firstCardFocus else Modifier)
                                            .then(if (recentRestoreIdx == index) Modifier.focusRequester(restoreItemFocusRequester) else Modifier)
                                            .then(if (isFallbackTarget) Modifier.focusRequester(fallbackFocusRequester) else Modifier)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        restRecGroups.forEach { recGroupRow(it) }

        item(key = "bottom_spacer", contentType = "spacer") {
            Spacer(modifier = Modifier.height(28.dp))
        }
        }
        }
    }

    // Read-only Detail-Overlay für externe Empfehlungen (nicht in Plex, keine automatische Seerr-Anfrage)
    selectedExternalRec?.let { extRec ->
        val closeFocus = remember { FocusRequester() }
        LaunchedEffect(extRec.item.id) {
            runCatching { closeFocus.requestFocus() }
        }
        BackHandler {
            selectedExternalRec = null
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CinemaColors.Obsidian.copy(alpha = 0.78f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { selectedExternalRec = null }
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.54f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CinemaColors.SurfaceElevated)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Status word from the central Requests status policy (M5 P4).
                // Word and colour from the central Requests status policy (M5 P4, REQ-003): amber only for „Angefragt“.
                val statusKind = com.plexcinema.domain.usecase.RequestsStatusPolicy.kindOf(extRec.availabilityStatus)
                // A7 (OE-02): unknown Plex availability never reads as a Seerr status such as „Anfragbar“.
                val plexUnknown = extRec.item.plexAvailability == com.plexcinema.domain.model.PlexAvailability.UNKNOWN
                val statusText = stringResource(
                    if (plexUnknown) DesignR.string.state_availability_unknown
                    else com.plexcinema.core.designsystem.components.requestsStatusLabelRes(statusKind)
                )
                // E5 (OE-07): status word as the policy delivers it, never uppercased.
                Text(
                    text = statusText,
                    style = CinemaTheme.typography.meta,
                    color = if (plexUnknown) CinemaColors.TextSecondary else com.plexcinema.core.designsystem.components.requestsStatusColor(statusKind.tone)
                )
                Text(
                    text = buildString {
                        append(extRec.item.title)
                        extRec.item.year?.let { append(" ($it)") }
                    },
                    color = CinemaColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                if (extRec.reason.isNotBlank()) {
                    Text(
                        text = extRec.reason,
                        color = CinemaColors.TextPrimary.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (extRec.item.overview.isNotBlank()) {
                    Text(
                        text = extRec.item.overview,
                        color = CinemaColors.TextMuted,
                        fontSize = 13.5.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                CinemaFocusButton(
                    label = stringResource(DesignR.string.action_close),
                    primary = true,
                    modifier = Modifier.focusRequester(closeFocus),
                    onClick = { selectedExternalRec = null }
                )
            }
        }
    }
}

@TvPreview
@Composable
private fun HomeScreenPreview() {
    PlexCinemaTheme {
        Box(modifier = Modifier.fillMaxSize().background(CinemaColors.Obsidian)) {
            HomeScreenContent(
                state = HomeUiState(
                    heroState = HomeHeroState(
                        status = HomeHeroStatus.READY,
                        slides = TvPreviewSampleData.movies.take(4).map {
                            HomeHeroSlide(id = it.id, item = it, source = HomeHeroSource.TRENDING)
                        }
                    ),
                    continueWatching = TvPreviewSampleData.continueWatching,
                    recentlyAdded = TvPreviewSampleData.recentlyAdded,
                    discoverForYou = TvPreviewSampleData.discoverItems,
                    movies = TvPreviewSampleData.movies,
                    series = TvPreviewSampleData.series
                ),
                onOpenItem = {},
                onPlayPreview = {}
            )
            CinematicTopBar(
                destinations = BrowsePreviewNavItems,
                currentRoute = "home",
                onSelectRoute = {},
                solidBackground = false,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}
