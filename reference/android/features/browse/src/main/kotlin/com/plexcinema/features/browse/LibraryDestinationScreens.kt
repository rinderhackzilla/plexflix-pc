package com.plexcinema.features.browse

import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import com.plexcinema.core.designsystem.components.libraryBrowseLabelRes
import com.plexcinema.core.designsystem.theme.ManropeFontFamily
import com.plexcinema.core.designsystem.environment.RouteEnvironments
import com.plexcinema.domain.usecase.TitleLogoState
import com.plexcinema.core.designsystem.environment.LocalEnvironmentHost
import com.plexcinema.core.designsystem.environment.ChromaticStageLayer
import com.plexcinema.core.designsystem.environment.ChromaticHeroBackdrop
import com.plexcinema.core.designsystem.environment.ChromaticEnvironmentDefaults
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaArtworkImage
import com.plexcinema.core.designsystem.components.CinemaPillButton
import com.plexcinema.core.designsystem.components.LibraryContextNavigation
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
import com.plexcinema.domain.usecase.ContextualActionMenuPolicy
import com.plexcinema.domain.usecase.ContextualMediaAction
import com.plexcinema.core.designsystem.components.SectionHeader
import com.plexcinema.core.designsystem.components.VelvetContinueWatchingCard
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.PlexCollection
import com.plexcinema.domain.usecase.LibraryBrowserPolicy
import com.plexcinema.domain.usecase.LibrarySortMode
import com.plexcinema.domain.usecase.LibraryTypeFilter
import com.plexcinema.core.designsystem.components.VelvetHeroSection
import com.plexcinema.core.designsystem.components.VelvetPosterCard
import com.plexcinema.core.designsystem.components.PosterCard
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.core.designsystem.components.CinemaPosterGeometry
import com.plexcinema.domain.model.LibraryDestination
import com.plexcinema.domain.model.LibraryLoadError
import com.plexcinema.domain.model.MediaItem
import androidx.compose.foundation.lazy.LazyListState
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.material.icons.rounded.Info
import com.plexcinema.core.common.AppText
import com.plexcinema.core.designsystem.components.VelvetFeatureCard
import com.plexcinema.core.designsystem.components.VelvetHeroSlider
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.usecase.HomeHeroSliderPolicy
import com.plexcinema.domain.usecase.LibraryHomePolicy

/** Level-2 library host. Each destination is a distinct composable and route. */
@Composable
fun LibraryDestinationScreen(
    sectionId: String,
    sectionTitle: String,
    /** Plex section type („movie“, „show“): the browse page is called „Alle Filme“ / „Alle Serien“ like in the sidebar. */
    sectionType: String = "",
    destination: LibraryDestination,
    onDestination: (LibraryDestination) -> Unit,
    onOpenItem: (MediaItem) -> Unit,
    onOpenCollection: (PlexCollection) -> Unit = {},
    lastFocusedCollectionId: String? = null,
    contentFocusRequester: FocusRequester,
    globalLibrariesFocusRequester: FocusRequester? = null,
    showContextNavigation: Boolean = false,
    /** Movie hero: the muted trailer preview (drawn by the player module) and its full-screen playback. */
    heroTrailer: (@Composable (ratingKey: String, audible: Boolean, modifier: Modifier) -> Unit)? = null,
    onPlayTrailer: (String) -> Unit = {},
    /** True while the page handles BACK itself (browse: focus in the grid or a choice row open). */
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    viewModel: BrowseViewModel = hiltViewModel()
) {
    val sectionMap by viewModel.sectionItems.collectAsStateWithLifecycle()
    val loading by viewModel.isLoadingSection.collectAsStateWithLifecycle()
    val collectionsMap by viewModel.sectionCollections.collectAsStateWithLifecycle()
    val loadingCollections by viewModel.isLoadingCollections.collectAsStateWithLifecycle()
    val collectionsError by viewModel.collectionsError.collectAsStateWithLifecycle()
    val sectionErrors by viewModel.sectionErrors.collectAsStateWithLifecycle()
    val loadError = sectionErrors[sectionId]
    val retryLoad = { viewModel.loadSection(sectionId) }
    val content = sectionMap[sectionId].orEmpty()
    val collections = collectionsMap[sectionId].orEmpty()
    val progressVersion by viewModel.progressVersion.collectAsStateWithLifecycle()
    // UP from the top of a destination goes to the context navigation only while it is shown; a requester
    // attached to nothing would crash on UP (the sidebar submenu replaced the context navigation).
    val contextNavigationFocus = remember { FocusRequester() }
    val contextFocusRequester = if (showContextNavigation) contextNavigationFocus else FocusRequester.Default
    LaunchedEffect(sectionId, progressVersion) { viewModel.loadSection(sectionId) }
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    LaunchedEffect(sectionId, destination, progressVersion) {
        if (destination == LibraryDestination.HOME) viewModel.loadContinueWatching()
    }
    LaunchedEffect(sectionId, destination) {
        if (destination == LibraryDestination.HOME || destination == LibraryDestination.COLLECTIONS) {
            viewModel.loadSectionCollections(sectionId)
        }
    }

    // Library Home stands on the Chromatic Environment like Home (stage from y = 0, room from the hero);
    // Browse and Collections stay opaque.
    // Browse and Collections stand in the fixed Libraries room of the design system (no stage).
    val onEnvironment = LocalEnvironmentHost.current != null
    Box(Modifier.fillMaxSize().then(if (onEnvironment) Modifier else Modifier.background(CinemaTheme.colors.obsidian))) {
        if (onEnvironment && destination != LibraryDestination.HOME) {
            ChromaticHeroBackdrop(item = null, routeEnvironment = RouteEnvironments.Libraries)
        }
        // Page headlines (Joe 2026-12-08): the page's name as in the sidebar submenu, with the library for Home and
        // Collections: „Home: Filme“, „Alle Filme“, „Sammlungen: Filme“.
        val headline = when (destination) {
            LibraryDestination.HOME -> stringResource(DesignR.string.nav_library_home) + ": " + sectionTitle
            LibraryDestination.BROWSE -> libraryBrowseLabelRes(sectionType).let { res ->
                if (res == DesignR.string.nav_library_browse) stringResource(res) + ": " + sectionTitle else stringResource(res)
            }
            LibraryDestination.COLLECTIONS -> stringResource(DesignR.string.nav_library_collections) + ": " + sectionTitle
        }
        when (destination) {
            LibraryDestination.HOME -> LibraryHomeDestination(
                sectionId, sectionTitle, content, loading, progressVersion, onOpenItem, contentFocusRequester, contextFocusRequester, loadError, retryLoad,
                continueWatching = continueWatching, seed = viewModel.libraryHomeSeed,
                collections = collections, onOpenCollection = onOpenCollection,
                heroTrailer = heroTrailer, onPlayTrailer = onPlayTrailer, trailerKeyFor = viewModel::heroTrailerKey,
                logoStateFor = viewModel::heroLogoState,
                headline = headline
            )
            LibraryDestination.BROWSE -> LibraryBrowseDestination(sectionId, sectionTitle, content, loading, progressVersion, onOpenItem, contentFocusRequester, contextFocusRequester, loadError, retryLoad, onSecondaryStateChanged, headline)
            LibraryDestination.COLLECTIONS -> LibraryCollectionsDestination(
                sectionId = sectionId,
                title = sectionTitle,
                collections = collections,
                loading = loadingCollections,
                errorMessage = collectionsError,
                onOpenCollection = onOpenCollection,
                lastFocusedCollectionId = lastFocusedCollectionId,
                focus = contentFocusRequester,
                contextFocus = contextFocusRequester,
                headline = headline
            )
        }
        if (showContextNavigation) LibraryContextNavigation(
            libraryName = sectionTitle,
            selected = destination,
            onSelect = onDestination,
            globalLibrariesFocusRequester = globalLibrariesFocusRequester,
            contentFocusRequester = contentFocusRequester,
            activeDestinationFocusRequester = contextFocusRequester,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 44.dp, top = 76.dp, end = 44.dp)
        )
    }
}

@Composable
private fun LibraryHomeDestination(
    sectionId: String, title: String, items: List<MediaItem>, loading: Boolean, progressVersion: Long,
    onOpenItem: (MediaItem) -> Unit, focus: FocusRequester, contextFocus: FocusRequester,
    loadError: LibraryLoadError? = null, onRetry: () -> Unit = {},
    continueWatching: List<MediaItem>? = null, seed: Long = 0L,
    collections: List<PlexCollection> = emptyList(), onOpenCollection: (PlexCollection) -> Unit = {},
    heroTrailer: (@Composable (ratingKey: String, audible: Boolean, modifier: Modifier) -> Unit)? = null,
    onPlayTrailer: (String) -> Unit = {},
    trailerKeyFor: suspend (MediaItem) -> String? = { null },
    logoStateFor: suspend (MediaItem) -> TitleLogoState = { TitleLogoState.Unavailable },
    headline: String = title
) {
    val focusStore = LocalNavigationFocusStore.current
    val focusBridge = LocalContextualMenuFocusBridge.current
    val contextMenuLauncher = LocalContextualMenuLauncher.current
    val pendingFocusSnapshot = focusBridge?.pendingFocusSnapshot?.collectAsStateWithLifecycle()?.value
    var activeFallbackTarget by remember { mutableStateOf<FocusFallbackTarget.Item?>(null) }
    val fallbackItemFocus = remember { FocusRequester() }
    val originKey = remember(sectionId) { NavigationFocusStore.libraryHomeKey(sectionId) }
    val pendingRestore = remember(originKey, focusStore.currentBackGeneration()) {
        focusStore.peekPendingRestore(originKey)
    }
    var restoreHandled by remember(originKey, pendingRestore) { mutableStateOf(false) }
    val list = rememberLazyListState(
        initialFirstVisibleItemIndex = pendingRestore?.verticalIndex ?: 0,
        initialFirstVisibleItemScrollOffset = pendingRestore?.verticalOffset ?: 0
    )
    val rowStates = remember(originKey, pendingRestore) { mutableMapOf<String, LazyListState>() }
    fun rowState(containerId: String): LazyListState = rowStates.getOrPut(containerId) {
        if (pendingRestore?.containerId == containerId) LazyListState(pendingRestore.horizontalIndex, pendingRestore.horizontalOffset)
        else LazyListState()
    }
    val restoreItemFocus = remember { FocusRequester() }
    var restoreItemFocused by remember(originKey, pendingRestore) { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val heroHeight = (screenHeightDp * 0.58f).coerceIn(300f, 340f).dp

    // Joe 2026-12-07: hero and rows from the viewer's profile (random without history); computed off the main thread.
    val continueItems = remember(continueWatching, sectionId) {
        continueWatching.orEmpty().filter { it.librarySectionId == sectionId }
    }
    val content by androidx.compose.runtime.produceState<LibraryHomePolicy.Content?>(null, items, continueItems) {
        if (items.isNotEmpty()) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                LibraryHomePolicy.build(items, continueItems, kotlin.random.Random(seed))
            }
        }
    }
    val ready = content != null
    val hero = content?.hero.orEmpty()
    val artworkOnStage = LocalEnvironmentHost.current != null
    // Title logos like Home's hero: Loading keeps the logo's room, then logo or text.
    val heroLogoStates = remember(hero) { androidx.compose.runtime.mutableStateMapOf<String, TitleLogoState>() }
    LaunchedEffect(hero) {
        hero.forEach { slide ->
            if (slide.id !in heroLogoStates) {
                heroLogoStates[slide.id] = TitleLogoState.Loading
                launch { heroLogoStates[slide.id] = logoStateFor(slide) }
            }
        }
    }
    val isSeriesLibrary = hero.firstOrNull()?.type == MediaType.SERIES
    var heroIndex by rememberSaveable(sectionId) { mutableIntStateOf(0) }
    val safeHeroIndex = heroIndex.coerceIn(0, (hero.size - 1).coerceAtLeast(0))
    val mediaRows = remember(continueItems, content) {
        buildList {
            if (continueItems.isNotEmpty()) add(LibraryHomePolicy.Row("continue", "", "", continueItems))
            addAll(content?.rows.orEmpty())
        }
    }
    val collectionCards = remember(content, collections) {
        val byTitle = collections.associateBy { it.title }
        content?.collectionTitles.orEmpty().mapNotNull { byTitle[it] }
    }
    // Vertical order below the hero: continue, collections (movies), then the recommendation rows.
    val containerOrder = remember(mediaRows, collectionCards) {
        buildList {
            mediaRows.firstOrNull { it.id == "continue" }?.let { add(it.id) }
            if (collectionCards.isNotEmpty()) add("collections")
            mediaRows.filter { it.id != "continue" }.forEach { add(it.id) }
        }
    }
    val currentHomeSections = remember(mediaRows) {
        mediaRows.map { row -> FocusableSectionSnapshot(row.id, row.items.map { it.effectiveActionRatingKey }) }
    }
    fun idsOf(containerId: String): List<String> =
        if (containerId == "collections") collectionCards.map { it.id }
        else mediaRows.firstOrNull { it.id == containerId }?.items?.map { it.id }.orEmpty()
    val restoreIdx = remember(pendingRestore, mediaRows, collectionCards) {
        val ctx = pendingRestore ?: return@remember null
        val containerId = ctx.containerId ?: return@remember null
        if (containerId !in containerOrder) null
        else NavigationFocusStore.resolveTargetIndex(ctx.itemId, idsOf(containerId), ctx.horizontalIndex)
    }

    LaunchedEffect(pendingFocusSnapshot, progressVersion, loading, currentHomeSections) {
        val snapshot = pendingFocusSnapshot ?: return@LaunchedEffect
        if (snapshot.originKey != originKey) return@LaunchedEffect
        if (progressVersion <= snapshot.capturedProgressVersion || loading) return@LaunchedEffect
        when (val resolved = ContextualFocusFallbackPolicy.resolveTarget(snapshot, currentHomeSections)) {
            is FocusFallbackTarget.Item -> {
                activeFallbackTarget = resolved
                list.scrollMinimalIfNeeded(containerOrder.indexOf(resolved.sectionId) + 1)
                rowState(resolved.sectionId).scrollMinimalIfNeeded(resolved.indexInSection)
                val focused = requestFocusSafely(fallbackItemFocus)
                if (!focused) requestFocusSafely(focus)
                activeFallbackTarget = null
            }
            FocusFallbackTarget.ParentContainer -> {
                activeFallbackTarget = null
                list.scrollMinimalIfNeeded(0)
                requestFocusSafely(focus)
            }
        }
        focusBridge?.clearPendingFocusSnapshot(originKey)
    }

    fun saveFocus(itemId: String, containerId: String) {
        val rowState = rowStates[containerId]
        focusStore.save(
            NavigationFocusContext(
                originKey = originKey,
                itemId = itemId,
                containerId = containerId,
                verticalIndex = list.firstVisibleItemIndex,
                verticalOffset = list.firstVisibleItemScrollOffset,
                horizontalIndex = rowState?.firstVisibleItemIndex ?: 0,
                horizontalOffset = rowState?.firstVisibleItemScrollOffset ?: 0
            )
        )
    }

    fun saveAndOpen(item: MediaItem, containerId: String) {
        saveFocus(item.id, containerId)
        onOpenItem(item)
    }

    fun openMenu(item: MediaItem, containerId: String) {
        contextMenuLauncher(
            ContextualMenuRequest(
                target = ContextualActionMenuPolicy.targetFromMediaItem(item, availableInPlex = true),
                focusSnapshot = ContextualFocusFallbackPolicy.captureSnapshot(
                    originKey = originKey,
                    sectionId = containerId,
                    itemId = item.effectiveActionRatingKey,
                    sections = currentHomeSections,
                    capturedProgressVersion = progressVersion
                ),
                onBeforeNavigate = { saveFocus(item.id, containerId) }
            )
        )
    }

    LaunchedEffect(originKey, pendingRestore, ready) {
        if (!ready || restoreHandled) return@LaunchedEffect
        val ctx = pendingRestore
        if (ctx != null) {
            if (restoreIdx != null) {
                list.scrollToItem(ctx.verticalIndex.coerceAtLeast(0), ctx.verticalOffset.coerceAtLeast(0))
                ctx.containerId?.let { rowState(it).scrollToItem(restoreIdx) }
                repeat(12) {
                    if (restoreItemFocused) return@repeat
                    withFrameNanos { }
                    runCatching { restoreItemFocus.requestFocus() }
                }
                if (!restoreItemFocused) requestFocusSafely(focus)
            } else {
                list.scrollToItem(0, 0)
                requestFocusSafely(focus)
            }
            focusStore.consumeRestore(originKey)
        } else {
            requestFocusSafely(focus)
        }
        restoreHandled = true
    }

    // Series: the hero turns like Home's; movies stay on their slide (the trailer starts there, Teil 2).
    if (isSeriesLibrary && hero.size > 1) {
        LaunchedEffect(safeHeroIndex, hero.size) {
            kotlinx.coroutines.delay(HomeHeroSliderPolicy.AUTO_ROTATE_INTERVAL_MS)
            heroIndex = HomeHeroSliderPolicy.nextIndex(safeHeroIndex, hero.size)
        }
    }

    // Movies (Joe 2026-12-07): after 3 s on a slide its trailer plays muted behind the hero; UP gives it the focus
    // and the sound, OK plays it full screen. Only while the hero is on screen and the app is in front.
    val trailerFocus = remember { FocusRequester() }
    var trailerKey by remember { mutableStateOf<String?>(null) }
    var trailerFocused by remember { mutableStateOf(false) }
    val heroOnScreen by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }
    val resumed = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
        .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    val activeHero = hero.getOrNull(safeHeroIndex)
    LaunchedEffect(activeHero?.id, heroOnScreen, resumed) {
        trailerKey = null
        if (heroTrailer == null || isSeriesLibrary || activeHero == null || !heroOnScreen || !resumed) return@LaunchedEffect
        kotlinx.coroutines.delay(LibraryHomePolicy.TRAILER_DELAY_MS)
        trailerKey = trailerKeyFor(activeHero)
    }
    LaunchedEffect(trailerKey) {
        if (trailerKey == null && trailerFocused) requestFocusSafely(focus)
    }

    fun itemRequester(containerId: String, index: Int, item: MediaItem): FocusRequester? = when {
        activeFallbackTarget?.sectionId == containerId &&
            activeFallbackTarget?.itemId == item.effectiveActionRatingKey -> fallbackItemFocus
        pendingRestore?.containerId == containerId && restoreIdx == index -> restoreItemFocus
        else -> null
    }

    // Like Home: while the hero is fully on screen, focus moves inside it do not scroll the list, so the
    // stage keeps starting at y = 0.
    @OptIn(ExperimentalFoundationApi::class)
    val defaultBringSpec = LocalBringIntoViewSpec.current
    @OptIn(ExperimentalFoundationApi::class)
    val bringSpec = remember(defaultBringSpec, list) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 &&
                    offset >= 0f && offset + size <= containerSize
                ) return 0f
                return defaultBringSpec.calculateScrollDistance(offset, size, containerSize)
                    .let { if (kotlin.math.abs(it) < PAGE_NUDGE_PX) 0f else it }
            }
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val heroScrollPx = with(density) { (heroHeight + 24.dp).toPx() }
    val stageHeightPx = with(density) { ChromaticEnvironmentDefaults.StageHeight.toPx() }
    val stageOffset: () -> Float = {
        when (list.firstVisibleItemIndex) {
            0 -> -list.firstVisibleItemScrollOffset.toFloat()
            1 -> -(heroScrollPx + list.firstVisibleItemScrollOffset)
            else -> -stageHeightPx
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    androidx.compose.runtime.CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
    Box(Modifier.fillMaxSize()) {
    ChromaticHeroBackdrop(
        item = activeHero,
        preload = if (hero.size > 1) listOf(hero[(safeHeroIndex + 1) % hero.size]) else emptyList(),
        offsetY = stageOffset
    )
    val stageTrailer = trailerKey
    if (artworkOnStage && heroTrailer != null && stageTrailer != null) {
        ChromaticStageLayer(offsetY = stageOffset) { heroTrailer(stageTrailer, trailerFocused, Modifier.fillMaxSize()) }
    }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        if (hero.isNotEmpty()) item("library_hero") { Box {
            VelvetHeroSlider(
                slides = hero,
                activeIndex = safeHeroIndex,
                onPreviousSlide = { heroIndex = HomeHeroSliderPolicy.previousIndex(safeHeroIndex, hero.size) },
                onNextSlide = { heroIndex = HomeHeroSliderPolicy.nextIndex(safeHeroIndex, hero.size) },
                onOpenSlide = { saveAndOpen(it, "hero") },
                heroHeight = heroHeight,
                contentTopPadding = 88.dp,
                logoStates = heroLogoStates,
                artworkOnStage = artworkOnStage,
                heroFocusRequester = focus,
                upFocusRequester = if (trailerKey != null) trailerFocus else contextFocus,
                artworkOverlay = { slide ->
                    val key = trailerKey
                    if (heroTrailer != null && key != null && slide.id == activeHero?.id) {
                        heroTrailer(key, trailerFocused, Modifier.fillMaxSize())
                    }
                },
                onHeroFocused = {
                    if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0) {
                        coroutineScope.launch {
                            withFrameNanos { }
                            list.animateScrollToItem(0, 0)
                        }
                    }
                }
            )
            LibraryHeadline(headline, Modifier.align(Alignment.TopStart).padding(start = 44.dp, top = 20.dp, end = 44.dp))
            trailerKey?.let { key ->
                // Focus target of the trailer: the hero's picture area; the ring shows it has the sound.
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .fillMaxWidth(0.5f)
                        .height(heroHeight - 40.dp)
                        .padding(top = 24.dp, end = 44.dp)
                        .focusRequester(trailerFocus)
                        .focusProperties { down = focus; left = focus }
                        .onFocusChanged { trailerFocused = it.isFocused }
                        .border(
                            BorderStroke(3.dp, if (trailerFocused) CinemaColors.FocusRing else Color.Transparent),
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { activeHero?.let { saveFocus(it.id, "hero") }; onPlayTrailer(key) }
                )
            }
        } } else if (loadError != null) item("library_error") {
            LibraryLoadErrorState(
                title = title,
                error = loadError,
                reloading = loading,
                onRetry = onRetry,
                focus = focus,
                upFocus = contextFocus,
                modifier = Modifier.fillMaxWidth().padding(start = 44.dp, top = 124.dp, end = 44.dp)
            )
        } else item("library_loading") {
            Box(Modifier.fillMaxWidth().height(heroHeight).padding(start = 44.dp, top = 124.dp).focusRequester(focus).focusProperties { up = contextFocus }.focusable(), contentAlignment = Alignment.CenterStart) {
                // Joe 2026-12-07: loading shows the initial loading circle instead of the Plex server text.
                if (loading || (items.isNotEmpty() && !ready)) com.plexcinema.core.designsystem.components.CinemaStatusIndicator(stringResource(DesignR.string.start_loading))
                else Text(stringResource(DesignR.string.home_empty_pms), style = CinemaTheme.typography.body)
            }
        }
        containerOrder.forEach { containerId ->
            if (containerId == "collections") item("collections") {
                val rowState = rowState("collections")
                Column {
                    SectionHeader(AppText.pick("Collections für dich", "Collections for you"), Modifier.padding(horizontal = 44.dp))
                    LazyRow(
                        state = rowState,
                        contentPadding = PaddingValues(horizontal = 44.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(collectionCards, key = { _, it -> it.id }) { index, collection ->
                            val restoring = pendingRestore?.containerId == "collections" && restoreIdx == index
                            VelvetPosterCard(
                                item = collection.asCoverItem(),
                                onClick = {
                                    saveFocus(collection.id, "collections")
                                    onOpenCollection(collection)
                                },
                                cardWidth = CinemaPosterGeometry.POSTER_CARD_WIDTH,
                                focusRequester = if (restoring) restoreItemFocus else null,
                                onFocusedChanged = { if (restoring && it) restoreItemFocused = true },
                                meta = { CollectionCountLine(collection) }
                            )
                        }
                    }
                }
            } else {
                val row = mediaRows.first { it.id == containerId }
                item(containerId) {
                    val rowState = rowState(containerId)
                    Column {
                        SectionHeader(
                            if (containerId == "continue") stringResource(DesignR.string.home_section_continue_watching) else row.title,
                            Modifier.padding(horizontal = 44.dp)
                        )
                        LazyRow(
                            state = rowState,
                            contentPadding = PaddingValues(horizontal = 44.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(row.items, key = { _, it -> it.id }) { index, item ->
                                val restoring = pendingRestore?.containerId == containerId && restoreIdx == index
                                val onFocused: (Boolean) -> Unit = { if (restoring && it) restoreItemFocused = true }
                                if (containerId == "continue") {
                                    VelvetContinueWatchingCard(
                                        item = item,
                                        onClick = { saveAndOpen(item, containerId) },
                                        onLongPress = { openMenu(item, containerId) },
                                        cardWidth = CinemaPosterGeometry.CONTINUE_WATCHING_CARD_WIDTH,
                                        focusRequester = itemRequester(containerId, index, item),
                                        onFocusedChanged = onFocused
                                    )
                                } else {
                                    // One card size per row (no-art items get the velvet fallback): a taller 2:3 poster
                                    // changed the row height while scrolling and moved the rows around it.
                                    VelvetFeatureCard(
                                        item = item,
                                        onClick = { saveAndOpen(item, containerId) },
                                        onLongPress = { openMenu(item, containerId) },
                                        onFocusedChanged = onFocused,
                                        modifier = itemRequester(containerId, index, item)?.let { Modifier.focusRequester(it) } ?: Modifier
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(28.dp)) }
    }
    }
    }
}

@Composable
private fun LibraryBrowseDestination(
    sectionId: String, title: String, items: List<MediaItem>, loading: Boolean, progressVersion: Long,
    onOpenItem: (MediaItem) -> Unit, focus: FocusRequester, contextFocus: FocusRequester,
    loadError: LibraryLoadError? = null, onRetry: () -> Unit = {},
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    headline: String = title
) {
    val focusStore = LocalNavigationFocusStore.current
    val focusBridge = LocalContextualMenuFocusBridge.current
    val pendingFocusSnapshot = focusBridge?.pendingFocusSnapshot?.collectAsStateWithLifecycle()?.value
    var activeFallbackItemId by remember { mutableStateOf<String?>(null) }
    val fallbackPosterFocus = remember { FocusRequester() }
    val originKey = remember(sectionId) { NavigationFocusStore.libraryBrowseKey(sectionId) }
    val pendingRestore = remember(originKey, focusStore.currentBackGeneration()) {
        focusStore.peekPendingRestore(originKey)
    }
    var sortModeId by rememberSaveable(sectionId) {
        mutableStateOf(pendingRestore?.sortKey ?: LibrarySortMode.TITLE_ASC.id)
    }
    var unwatchedOnly by rememberSaveable(sectionId) {
        mutableStateOf(pendingRestore?.filterKey?.substringAfter('|', "false") == "true")
    }
    var sortExpanded by remember { mutableStateOf(false) }
    var genreExpanded by remember { mutableStateOf(false) }
    var genre by rememberSaveable(sectionId) { mutableStateOf<String?>(null) }
    val genres = remember(items) { LibraryBrowserPolicy.genresOf(items) }
    // Focus in the grid or the alphabet rail: the first BACK goes up to the control bar.
    var contentFocused by remember { mutableStateOf(false) }
    val sortMode = remember(sortModeId) {
        LibrarySortMode.entries.firstOrNull { it.id == sortModeId } ?: LibrarySortMode.TITLE_ASC
    }
    val hasMixedTypes = remember(items) { items.map { it.type }.distinct().size > 1 }
    var typeFilterId by rememberSaveable(sectionId) {
        mutableStateOf(pendingRestore?.filterKey?.substringBefore('|') ?: LibraryTypeFilter.ALL.id)
    }
    val typeFilter = remember(typeFilterId, hasMixedTypes) {
        if (!hasMixedTypes) LibraryTypeFilter.ALL
        else LibraryTypeFilter.entries.firstOrNull { it.id == typeFilterId } ?: LibraryTypeFilter.ALL
    }

    val processed = remember(items, typeFilter, unwatchedOnly, sortMode, genre) {
        LibraryBrowserPolicy.apply(
            items = items,
            typeFilter = typeFilter,
            unwatchedOnly = unwatchedOnly,
            sortMode = sortMode,
            genre = genre
        )
    }

    val grid = rememberLazyGridState(
        initialFirstVisibleItemIndex = pendingRestore?.verticalIndex ?: 0,
        initialFirstVisibleItemScrollOffset = pendingRestore?.verticalOffset ?: 0
    )
    val coroutineScope = rememberCoroutineScope()
    val controlsFocus = remember { FocusRequester() }
    val alphabetFocus = remember { FocusRequester() }
    // Joe 2026-12-08: DOWN from the bar and LEFT from the rail return to the poster the grid was left on, if it
    // is still on screen; otherwise to the first visible poster (DOWN) or the right end of the top row (LEFT).
    // Both requesters only ever sit on composed (visible) items.
    var lastGridIndex by remember { mutableStateOf(-1) }
    val gridReturnFocus = remember { FocusRequester() }
    val railReturnFocus = remember { FocusRequester() }
    val lastGridIndexVisible by remember {
        derivedStateOf { grid.layoutInfo.visibleItemsInfo.any { it.index == lastGridIndex } }
    }
    val gridReturnIndex by remember {
        derivedStateOf { if (lastGridIndexVisible) lastGridIndex else grid.firstVisibleItemIndex }
    }
    val railReturnIndex by remember(processed.items) {
        derivedStateOf {
            if (lastGridIndexVisible) lastGridIndex
            else {
                val columns = CinemaPosterGeometry.LIBRARY_GRID_COLUMNS
                minOf((grid.firstVisibleItemIndex / columns) * columns + columns - 1, processed.items.lastIndex)
            }
        }
    }
    val restorePosterFocus = remember { FocusRequester() }

    val targetRestoreIndex = remember(processed.items, pendingRestore) {
        if (pendingRestore == null) null
        else NavigationFocusStore.resolveTargetIndex(
            savedItemId = pendingRestore.itemId,
            currentItemIds = processed.items.map { it.id },
            fallbackIndex = pendingRestore.verticalIndex
        )
    }

    val activeLetter by remember(processed.items) {
        derivedStateOf {
            processed.items.getOrNull(grid.firstVisibleItemIndex)?.let {
                LibraryBrowserPolicy.letterBucketFor(it)
            }
        }
    }

    // BACK (Joe 2026-12-08): an open choice row closes first, then the focus leaves the covers for the control
    // bar; only BACK from the bar reaches the app, which opens the sidebar.
    val handlesBack = sortExpanded || genreExpanded || (contentFocused && items.isNotEmpty())
    LaunchedEffect(handlesBack) { onSecondaryStateChanged(handlesBack) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onSecondaryStateChanged(false) } }
    BackHandler(enabled = handlesBack) {
        when {
            sortExpanded -> sortExpanded = false
            genreExpanded -> genreExpanded = false
            // The focus moves to the bar; the grid stays where it was left.
            else -> coroutineScope.launch { requestFocusSafely(controlsFocus) }
        }
    }

    LaunchedEffect(pendingFocusSnapshot, progressVersion, loading, processed.items) {
        val snapshot = pendingFocusSnapshot ?: return@LaunchedEffect
        if (snapshot.originKey != originKey) return@LaunchedEffect
        if (progressVersion <= snapshot.capturedProgressVersion || loading) return@LaunchedEffect
        val currentSections = listOf(
            FocusableSectionSnapshot("grid", processed.items.map { it.effectiveActionRatingKey })
        )
        when (val resolved = ContextualFocusFallbackPolicy.resolveTarget(snapshot, currentSections)) {
            is FocusFallbackTarget.Item -> {
                activeFallbackItemId = resolved.itemId
                grid.scrollMinimalIfNeeded(resolved.indexInSection)
                val focused = requestFocusSafely(fallbackPosterFocus)
                if (!focused) {
                    requestFocusSafely(if (items.isNotEmpty()) controlsFocus else focus)
                }
                activeFallbackItemId = null
            }
            FocusFallbackTarget.ParentContainer -> {
                activeFallbackItemId = null
                requestFocusSafely(if (items.isNotEmpty()) controlsFocus else focus)
            }
        }
        focusBridge?.clearPendingFocusSnapshot(originKey)
    }

    var initialBrowseFocused by remember(sectionId, pendingRestore) { mutableStateOf(false) }
    LaunchedEffect(sectionId, processed.items.isNotEmpty(), pendingRestore, targetRestoreIndex) {
        if (initialBrowseFocused) return@LaunchedEffect
        if (pendingRestore != null) {
            if (processed.items.isEmpty() && loading) return@LaunchedEffect
            initialBrowseFocused = true
            if (targetRestoreIndex != null) {
                grid.scrollToItem(targetRestoreIndex)
                val focused = requestFocusSafely(restorePosterFocus)
                if (!focused) requestFocusSafely(focus)
            } else {
                requestFocusSafely(focus)
            }
            focusStore.consumeRestore(originKey)
        } else if (processed.items.isNotEmpty()) {
            initialBrowseFocused = true
            requestFocusSafely(focus)
        }
    }

    // Joe 2026-12-08: LEFT never opens the sidebar on this page (BACK from the bar does); it only moves the focus.
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    Box(
        Modifier.fillMaxSize().onKeyEvent { event ->
            if (event.key != Key.DirectionLeft) return@onKeyEvent false
            if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Left)
            true
        }
    ) {
        if (loadError != null && items.isEmpty()) {
            LibraryLoadErrorState(
                title = title,
                error = loadError,
                reloading = loading,
                onRetry = onRetry,
                focus = focus,
                upFocus = contextFocus,
                modifier = Modifier.fillMaxSize().padding(top = 72.dp, start = 44.dp, end = 24.dp)
            )
        } else if (processed.items.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = 72.dp, start = 44.dp, end = 24.dp)
                    .focusRequester(focus)
                    .focusProperties { up = if (items.isNotEmpty()) controlsFocus else contextFocus }
                    .focusable(),
                contentAlignment = Alignment.Center
            ) {
                if (loading && items.isEmpty()) {
                    com.plexcinema.core.designsystem.components.CinemaStatusIndicator(stringResource(DesignR.string.start_loading))
                } else {
                    Text(
                        text = if (items.isNotEmpty()) stringResource(DesignR.string.browse_no_titles_for_filter) else stringResource(DesignR.string.home_empty_pms),
                        style = CinemaTheme.typography.body
                    )
                }
            }
        } else {
            // Header height: 20 top + headline 41 + 10 + control bar 48 + 16 bottom (dropdowns overlay the grid).
            val gridTop = 136.dp
            // The grid starts below the header and clips there (8 dp inside for the focus ring), so no row
            // peeks out under the control bar and the header needs no scrim over the room.
            Row(modifier = Modifier.fillMaxSize().padding(start = 44.dp, end = 24.dp, top = gridTop - 8.dp).onFocusChanged { contentFocused = it.hasFocus }) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(CinemaPosterGeometry.LIBRARY_GRID_COLUMNS),
                    state = grid,
                    contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.cardGap),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.weight(1f).fillMaxSize()
                ) {
                    itemsIndexed(processed.items, key = { _, it -> "browse_${sectionId}_${it.id}" }) { index, item ->
                        val isRightEdge = (index % CinemaPosterGeometry.LIBRARY_GRID_COLUMNS == CinemaPosterGeometry.LIBRARY_GRID_COLUMNS - 1) || (index == processed.items.lastIndex)
                        val isFallbackTarget = activeFallbackItemId == item.effectiveActionRatingKey
                        val itemModifier = Modifier
                            .then(if (index == 0) Modifier.focusRequester(focus) else Modifier)
                            .then(if (index == targetRestoreIndex) Modifier.focusRequester(restorePosterFocus) else Modifier)
                            .then(if (isFallbackTarget) Modifier.focusRequester(fallbackPosterFocus) else Modifier)
                            .then(if (index == gridReturnIndex) Modifier.focusRequester(gridReturnFocus) else Modifier)
                            .then(if (index == railReturnIndex) Modifier.focusRequester(railReturnFocus) else Modifier)
                            .onFocusChanged { if (it.hasFocus) lastGridIndex = index }
                            .focusProperties {
                                if (index < CinemaPosterGeometry.LIBRARY_GRID_COLUMNS) up = controlsFocus
                                if (isRightEdge && processed.alphabetBuckets.isNotEmpty()) {
                                    right = alphabetFocus
                                }
                            }
                        val browseContextMenuLauncher = LocalContextualMenuLauncher.current
                        PosterCard(
                            item = item,
                            modifier = itemModifier,
                            onClick = {
                                focusStore.save(
                                    NavigationFocusContext(
                                        originKey = originKey,
                                        itemId = item.id,
                                        containerId = "grid",
                                        verticalIndex = grid.firstVisibleItemIndex,
                                        verticalOffset = grid.firstVisibleItemScrollOffset,
                                        sortKey = sortModeId,
                                        filterKey = "$typeFilterId|$unwatchedOnly"
                                    )
                                )
                                onOpenItem(item)
                            },
                            onLongPress = {
                                browseContextMenuLauncher(
                                    ContextualMenuRequest(
                                        target = ContextualActionMenuPolicy.targetFromMediaItem(item, availableInPlex = true),
                                        focusSnapshot = ContextualFocusFallbackPolicy.captureSnapshot(
                                            originKey = originKey,
                                            sectionId = "grid",
                                            itemId = item.effectiveActionRatingKey,
                                            sections = listOf(
                                                FocusableSectionSnapshot("grid", processed.items.map { it.effectiveActionRatingKey })
                                            ),
                                            capturedProgressVersion = progressVersion
                                        ),
                                        onBeforeNavigate = {
                                            focusStore.save(
                                                NavigationFocusContext(
                                                    originKey = originKey,
                                                    itemId = item.id,
                                                    containerId = "grid",
                                                    verticalIndex = grid.firstVisibleItemIndex,
                                                    verticalOffset = grid.firstVisibleItemScrollOffset,
                                                    sortKey = sortModeId,
                                                    filterKey = "$typeFilterId|$unwatchedOnly"
                                                )
                                            )
                                        }
                                    )
                                )
                            }
                        )
                    }
                }
                if (processed.alphabetBuckets.isNotEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)) {
                        VerticalAlphabetRail(
                            buckets = processed.alphabetBuckets,
                            activeLetter = activeLetter,
                            onJumpToBucket = { bucket ->
                                coroutineScope.launch {
                                    grid.scrollToItem(bucket.firstItemIndex)
                                }
                            },
                            railFocusRequester = alphabetFocus,
                            upFocusRequester = controlsFocus,
                            leftFocusRequester = railReturnFocus
                        )
                    }
                }
            }
        }

        // Joe 2026-12-08: headline like Discover, the Deck control bar below it, on a scrim in the room colour.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(start = 44.dp, end = 24.dp, top = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LibraryHeadline(headline)
            if (items.isNotEmpty()) {
                LibraryControlsBar(
                    showTypeFilters = hasMixedTypes,
                    typeFilter = typeFilter,
                    onSelectTypeFilter = { typeFilterId = it.id },
                    unwatchedOnly = unwatchedOnly,
                    onToggleUnwatched = { unwatchedOnly = !unwatchedOnly },
                    genres = genres,
                    genre = genre,
                    onSelectGenre = {
                        genre = it
                        genreExpanded = false
                        coroutineScope.launch { grid.scrollToItem(0) }
                    },
                    genreExpanded = genreExpanded,
                    onToggleGenreExpanded = { genreExpanded = !genreExpanded; sortExpanded = false },
                    sortMode = sortMode,
                    onSelectSortMode = {
                        sortModeId = it.id
                        sortExpanded = false
                        coroutineScope.launch { grid.scrollToItem(0) }
                    },
                    sortExpanded = sortExpanded,
                    onToggleSortExpanded = { sortExpanded = !sortExpanded; genreExpanded = false },
                    totalFilteredCount = processed.items.size,
                    firstControlFocusRequester = controlsFocus,
                    upFocusRequester = contextFocus,
                    downToGridFocusRequester = if (processed.items.isNotEmpty()) gridReturnFocus else null
                )
            }
        }
    }
}

@Composable
private fun LibraryCollectionsDestination(
    sectionId: String,
    title: String,
    collections: List<PlexCollection>,
    loading: Boolean,
    errorMessage: String?,
    onOpenCollection: (PlexCollection) -> Unit,
    lastFocusedCollectionId: String?,
    focus: FocusRequester,
    contextFocus: FocusRequester,
    headline: String = title
) {
    val focusStore = LocalNavigationFocusStore.current
    val originKey = remember(sectionId) { NavigationFocusStore.libraryCollectionsKey(sectionId) }
    val pendingRestore = remember(originKey, focusStore.currentBackGeneration()) {
        focusStore.peekPendingRestore(originKey)
    }
    val effectiveCollectionId = pendingRestore?.itemId ?: lastFocusedCollectionId
    val grid = rememberLazyGridState(
        initialFirstVisibleItemIndex = pendingRestore?.verticalIndex ?: 0,
        initialFirstVisibleItemScrollOffset = pendingRestore?.verticalOffset ?: 0
    )
    val targetFocusIndex = remember(collections, effectiveCollectionId, pendingRestore) {
        if (effectiveCollectionId.isNullOrBlank()) 0
        else NavigationFocusStore.resolveTargetIndex(
            savedItemId = effectiveCollectionId,
            currentItemIds = collections.map { it.id },
            fallbackIndex = pendingRestore?.verticalIndex ?: 0
        ) ?: 0
    }
    var initialFocused by remember(sectionId, effectiveCollectionId, pendingRestore) { mutableStateOf(false) }

    LaunchedEffect(sectionId, collections.isNotEmpty(), targetFocusIndex, pendingRestore) {
        if (collections.isNotEmpty() && !initialFocused) {
            initialFocused = true
            if (targetFocusIndex > 0) {
                grid.scrollToItem(targetFocusIndex)
            }
            requestFocusSafely(focus)
            if (pendingRestore != null) {
                focusStore.consumeRestore(originKey)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        when {
            loading && collections.isEmpty() -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(top = 64.dp, start = 44.dp, end = 44.dp)
                        .focusRequester(focus)
                        .focusProperties { up = contextFocus }
                        .focusable(),
                    contentAlignment = Alignment.Center
                ) {
                    com.plexcinema.core.designsystem.components.CinemaStatusIndicator(stringResource(DesignR.string.start_loading))
                }
            }
            errorMessage != null && collections.isEmpty() -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(top = 64.dp, start = 44.dp, end = 44.dp)
                        .focusRequester(focus)
                        .focusProperties { up = contextFocus }
                        .focusable(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CollectionsBookmark, null, tint = CinemaTheme.colors.textMuted, modifier = Modifier.size(26.dp))
                        Text(stringResource(DesignR.string.library_collections_error), style = CinemaTheme.typography.sectionTitle)
                        Text(errorMessage, style = CinemaTheme.typography.body, color = CinemaColors.TextMuted)
                    }
                }
            }
            collections.isEmpty() -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(top = 64.dp, start = 44.dp, end = 44.dp)
                        .focusRequester(focus)
                        .focusProperties { up = contextFocus }
                        .focusable(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CollectionsBookmark, null, tint = CinemaTheme.colors.textMuted, modifier = Modifier.size(24.dp))
                        Text(stringResource(DesignR.string.library_empty_collections_title, title), style = CinemaTheme.typography.sectionTitle)
                        Text(stringResource(DesignR.string.library_empty_collections_body), style = CinemaTheme.typography.body)
                    }
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(CinemaPosterGeometry.LIBRARY_GRID_COLUMNS),
                    state = grid,
                    contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 8.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.cardGap),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize().padding(top = 80.dp)
                ) {
                    itemsIndexed(collections, key = { _, c -> "col_${sectionId}_${c.id}" }) { index, collection ->
                        PosterCard(
                            item = collection.asCoverItem(),
                            modifier = Modifier
                                .then(if (index == targetFocusIndex) Modifier.focusRequester(focus) else Modifier)
                                .then(if (index < CinemaPosterGeometry.LIBRARY_GRID_COLUMNS) Modifier.focusProperties { up = contextFocus } else Modifier),
                            onClick = {
                                focusStore.save(
                                    NavigationFocusContext(
                                        originKey = originKey,
                                        itemId = collection.id,
                                        containerId = "collections",
                                        verticalIndex = grid.firstVisibleItemIndex,
                                        verticalOffset = grid.firstVisibleItemScrollOffset
                                    )
                                )
                                onOpenCollection(collection)
                            }
                        )
                    }
                }
            }
        }

        // Joe 2026-12-08: headline like Discover; the count sits on its baseline at the right.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(start = 44.dp, end = 44.dp, top = 20.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            LibraryHeadline(headline, Modifier.alignByBaseline())
            if (collections.isNotEmpty()) {
                Text(
                    text = stringResource(DesignR.string.library_collections_count, collections.size),
                    style = CinemaTheme.typography.meta,
                    modifier = Modifier.alignByBaseline()
                )
            }
        }
    }
}

/** Page headline of a library page, the same as Discover's: the library's name. */
@Composable
private fun LibraryHeadline(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        color = CinemaColors.TextPrimary,
        fontFamily = ManropeFontFamily,
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** Joe 2026-12-08: collections use the standard cover format (2:3 poster), like the titles in the library. */
private fun PlexCollection.asCoverItem() = MediaItem(
    id = id, title = title, year = null, type = subtype ?: MediaType.MOVIE, overview = summary, runtimeMinutes = null,
    posterUrl = posterUrl, backdropUrl = backdropUrl
)

@Composable
private fun CollectionCountLine(collection: PlexCollection) {
    val count = collection.itemCount ?: return
    Text(
        text = if (count == 1) stringResource(DesignR.string.library_title_count_one) else stringResource(DesignR.string.library_title_count, count),
        style = CinemaTheme.typography.meta.copy(color = CinemaTheme.colors.textMuted),
        maxLines = 1
    )
}

@Composable
fun LibraryCollectionDetailScreen(
    sectionId: String,
    collectionId: String,
    collectionTitle: String,
    collectionSummary: String = "",
    onOpenItem: (MediaItem) -> Unit,
    onBack: () -> Unit,
    viewModel: BrowseViewModel = hiltViewModel()
) {
    val itemsMap by viewModel.collectionItems.collectAsStateWithLifecycle()
    val loading by viewModel.isLoadingCollectionItems.collectAsStateWithLifecycle()
    val errorMessage by viewModel.collectionItemsError.collectAsStateWithLifecycle()
    val progressVersion by viewModel.progressVersion.collectAsStateWithLifecycle()
    val items = itemsMap[collectionId].orEmpty()

    LaunchedEffect(collectionId, progressVersion) {
        viewModel.loadCollectionItems(collectionId)
    }

    val focusStore = LocalNavigationFocusStore.current
    val originKey = remember(sectionId, collectionId) { NavigationFocusStore.collectionDetailKey(sectionId, collectionId) }
    val pendingRestore = remember(originKey, focusStore.currentBackGeneration()) {
        focusStore.peekPendingRestore(originKey)
    }

    var sortModeId by rememberSaveable(collectionId) {
        mutableStateOf(pendingRestore?.sortKey ?: LibrarySortMode.TITLE_ASC.id)
    }
    var unwatchedOnly by rememberSaveable(collectionId) {
        mutableStateOf(pendingRestore?.filterKey?.substringAfter('|', "false") == "true")
    }
    var sortExpanded by remember { mutableStateOf(false) }
    val sortMode = remember(sortModeId) {
        LibrarySortMode.entries.firstOrNull { it.id == sortModeId } ?: LibrarySortMode.TITLE_ASC
    }
    val hasMixedTypes = remember(items) { items.map { it.type }.distinct().size > 1 }
    var typeFilterId by rememberSaveable(collectionId) {
        mutableStateOf(pendingRestore?.filterKey?.substringBefore('|') ?: LibraryTypeFilter.ALL.id)
    }
    val typeFilter = remember(typeFilterId, hasMixedTypes) {
        if (!hasMixedTypes) LibraryTypeFilter.ALL
        else LibraryTypeFilter.entries.firstOrNull { it.id == typeFilterId } ?: LibraryTypeFilter.ALL
    }

    val processed = remember(items, typeFilter, unwatchedOnly, sortMode) {
        LibraryBrowserPolicy.apply(
            items = items,
            typeFilter = typeFilter,
            unwatchedOnly = unwatchedOnly,
            sortMode = sortMode
        )
    }

    val grid = rememberLazyGridState(
        initialFirstVisibleItemIndex = pendingRestore?.verticalIndex ?: 0,
        initialFirstVisibleItemScrollOffset = pendingRestore?.verticalOffset ?: 0
    )
    val coroutineScope = rememberCoroutineScope()
    val controlsFocus = remember { FocusRequester() }
    val alphabetFocus = remember { FocusRequester() }
    val firstVisiblePosterFocus = remember { FocusRequester() }
    val restorePosterFocus = remember { FocusRequester() }
    val focusBridge = LocalContextualMenuFocusBridge.current
    val pendingFocusSnapshot = focusBridge?.pendingFocusSnapshot?.collectAsStateWithLifecycle()?.value
    var activeFallbackItemId by remember { mutableStateOf<String?>(null) }
    val fallbackPosterFocus = remember { FocusRequester() }
    var lastOpenedItemId by rememberSaveable(collectionId) { mutableStateOf<String?>(null) }

    val activeLetter by remember(processed.items) {
        derivedStateOf {
            processed.items.getOrNull(grid.firstVisibleItemIndex)?.let {
                LibraryBrowserPolicy.letterBucketFor(it)
            }
        }
    }

    BackHandler(enabled = sortExpanded) {
        sortExpanded = false
    }
    BackHandler(enabled = !sortExpanded) {
        onBack()
    }

    LaunchedEffect(pendingFocusSnapshot, progressVersion, loading, processed.items) {
        val snapshot = pendingFocusSnapshot ?: return@LaunchedEffect
        if (snapshot.originKey != originKey) return@LaunchedEffect
        if (progressVersion <= snapshot.capturedProgressVersion || loading) return@LaunchedEffect
        val currentSections = listOf(
            FocusableSectionSnapshot("grid", processed.items.map { it.effectiveActionRatingKey })
        )
        when (val resolved = ContextualFocusFallbackPolicy.resolveTarget(snapshot, currentSections)) {
            is FocusFallbackTarget.Item -> {
                activeFallbackItemId = resolved.itemId
                grid.scrollMinimalIfNeeded(resolved.indexInSection)
                val focused = requestFocusSafely(fallbackPosterFocus)
                if (!focused) {
                    requestFocusSafely(if (items.isNotEmpty()) controlsFocus else restorePosterFocus)
                }
                activeFallbackItemId = null
            }
            FocusFallbackTarget.ParentContainer -> {
                activeFallbackItemId = null
                requestFocusSafely(if (items.isNotEmpty()) controlsFocus else restorePosterFocus)
            }
        }
        focusBridge?.clearPendingFocusSnapshot(originKey)
    }

    val effectiveItemId = pendingRestore?.itemId ?: lastOpenedItemId
    val targetFocusIndex = remember(processed.items, effectiveItemId, pendingRestore) {
        if (effectiveItemId.isNullOrBlank()) 0
        else NavigationFocusStore.resolveTargetIndex(
            savedItemId = effectiveItemId,
            currentItemIds = processed.items.map { it.id },
            fallbackIndex = pendingRestore?.verticalIndex ?: 0
        ) ?: 0
    }
    var initialFocused by remember(collectionId, pendingRestore) { mutableStateOf(false) }

    LaunchedEffect(collectionId, processed.items.isNotEmpty(), targetFocusIndex, pendingRestore) {
        if (processed.items.isNotEmpty() && !initialFocused) {
            initialFocused = true
            if (targetFocusIndex > 0) {
                grid.scrollToItem(targetFocusIndex)
            }
            requestFocusSafely(restorePosterFocus)
            if (pendingRestore != null) {
                focusStore.consumeRestore(originKey)
            }
        }
    }

    // Same room and headline as the other library pages.
    val onEnvironment = LocalEnvironmentHost.current != null
    if (onEnvironment) ChromaticHeroBackdrop(item = null, routeEnvironment = RouteEnvironments.Libraries)
    Column(
        Modifier
            .fillMaxSize()
            .then(if (onEnvironment) Modifier else Modifier.background(CinemaTheme.colors.obsidian))
            .padding(start = 44.dp, end = 24.dp, top = 20.dp)
    ) {
        LibraryHeadline(collectionTitle)
        if (collectionSummary.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = collectionSummary,
                color = CinemaColors.TextMuted,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 24.dp)
            )
        }
        Spacer(Modifier.height(12.dp))

        if (items.isNotEmpty()) {
            LibraryControlsBar(
                showTypeFilters = hasMixedTypes,
                typeFilter = typeFilter,
                onSelectTypeFilter = { typeFilterId = it.id },
                unwatchedOnly = unwatchedOnly,
                onToggleUnwatched = { unwatchedOnly = !unwatchedOnly },
                sortMode = sortMode,
                onSelectSortMode = {
                    sortModeId = it.id
                    sortExpanded = false
                    coroutineScope.launch { grid.scrollToItem(0) }
                },
                sortExpanded = sortExpanded,
                onToggleSortExpanded = { sortExpanded = !sortExpanded },
                totalFilteredCount = processed.items.size,
                firstControlFocusRequester = controlsFocus,
                downToGridFocusRequester = if (processed.items.isNotEmpty()) firstVisiblePosterFocus else null
            )
            Spacer(Modifier.height(10.dp))
        }

        when {
            loading && items.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    com.plexcinema.core.designsystem.components.CinemaStatusIndicator(stringResource(DesignR.string.start_loading))
                }
            }
            errorMessage != null && items.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(errorMessage.orEmpty(), style = CinemaTheme.typography.body, color = CinemaColors.TextMuted)
                }
            }
            processed.items.isEmpty() -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .focusRequester(restorePosterFocus)
                        .focusProperties { if (items.isNotEmpty()) up = controlsFocus }
                        .focusable(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (items.isNotEmpty()) stringResource(DesignR.string.browse_no_titles_for_filter) else stringResource(DesignR.string.library_collection_empty),
                        style = CinemaTheme.typography.body
                    )
                }
            }
            else -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(CinemaPosterGeometry.LIBRARY_GRID_COLUMNS),
                        state = grid,
                        contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.cardGap),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.weight(1f).fillMaxSize()
                    ) {
                        itemsIndexed(processed.items, key = { _, it -> "col_item_${collectionId}_${it.id}" }) { index, item ->
                            val isRightEdge = (index % CinemaPosterGeometry.LIBRARY_GRID_COLUMNS == CinemaPosterGeometry.LIBRARY_GRID_COLUMNS - 1) || (index == processed.items.lastIndex)
                            val isFallbackTarget = activeFallbackItemId == item.effectiveActionRatingKey
                            val itemModifier = Modifier
                                .then(if (index == targetFocusIndex) Modifier.focusRequester(restorePosterFocus) else Modifier)
                                .then(if (isFallbackTarget) Modifier.focusRequester(fallbackPosterFocus) else Modifier)
                                .then(if (index == grid.firstVisibleItemIndex) Modifier.focusRequester(firstVisiblePosterFocus) else Modifier)
                                .focusProperties {
                                    if (index < CinemaPosterGeometry.LIBRARY_GRID_COLUMNS) up = controlsFocus
                                    if (isRightEdge && processed.alphabetBuckets.isNotEmpty()) {
                                        right = alphabetFocus
                                    }
                                }
                            val colContextMenuLauncher = LocalContextualMenuLauncher.current
                            PosterCard(
                                item = item,
                                modifier = itemModifier,
                                onClick = {
                                    lastOpenedItemId = item.id
                                    focusStore.save(
                                        NavigationFocusContext(
                                            originKey = originKey,
                                            itemId = item.id,
                                            containerId = "grid",
                                            verticalIndex = grid.firstVisibleItemIndex,
                                            verticalOffset = grid.firstVisibleItemScrollOffset,
                                            sortKey = sortModeId,
                                            filterKey = "$typeFilterId|$unwatchedOnly"
                                        )
                                    )
                                    onOpenItem(item)
                                },
                                onLongPress = {
                                    colContextMenuLauncher(
                                        ContextualMenuRequest(
                                            target = ContextualActionMenuPolicy.targetFromMediaItem(item, availableInPlex = true),
                                            focusSnapshot = ContextualFocusFallbackPolicy.captureSnapshot(
                                                originKey = originKey,
                                                sectionId = "grid",
                                                itemId = item.effectiveActionRatingKey,
                                                sections = listOf(
                                                    FocusableSectionSnapshot("grid", processed.items.map { it.effectiveActionRatingKey })
                                                ),
                                                capturedProgressVersion = progressVersion
                                            ),
                                            onBeforeNavigate = {
                                                lastOpenedItemId = item.id
                                                focusStore.save(
                                                    NavigationFocusContext(
                                                        originKey = originKey,
                                                        itemId = item.id,
                                                        containerId = "grid",
                                                        verticalIndex = grid.firstVisibleItemIndex,
                                                        verticalOffset = grid.firstVisibleItemScrollOffset,
                                                        sortKey = sortModeId,
                                                        filterKey = "$typeFilterId|$unwatchedOnly"
                                                    )
                                                )
                                            }
                                        )
                                    )
                                }
                            )
                        }
                    }
                    if (processed.alphabetBuckets.isNotEmpty()) {
                        Spacer(Modifier.width(10.dp))
                        VerticalAlphabetRail(
                            buckets = processed.alphabetBuckets,
                            activeLetter = activeLetter,
                            onJumpToBucket = { bucket ->
                                coroutineScope.launch {
                                    grid.scrollToItem(bucket.firstItemIndex)
                                }
                            },
                            railFocusRequester = alphabetFocus,
                            upFocusRequester = controlsFocus
                        )
                    }
                }
            }
        }
    }
}

/**
 * B1: library could not be loaded (or only partially). Never shown as an empty library; offers a reload.
 * Same quiet Velvet layout as the empty collection state, with the retry pill as the focus target.
 */
@Composable
private fun LibraryLoadErrorState(
    title: String,
    error: LibraryLoadError,
    reloading: Boolean,
    onRetry: () -> Unit,
    focus: FocusRequester,
    upFocus: FocusRequester,
    modifier: Modifier = Modifier
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = CinemaTheme.colors.textMuted, modifier = Modifier.size(26.dp))
            Text(stringResource(DesignR.string.library_load_failed_title, title), style = CinemaTheme.typography.sectionTitle)
            Text(
                // While a reload runs the state (and the focused retry pill) stays; only the hint changes.
                text = stringResource(
                    when {
                        reloading -> DesignR.string.start_loading
                        error == LibraryLoadError.INCOMPLETE -> DesignR.string.library_load_incomplete_body
                        else -> DesignR.string.library_load_failed_body
                    }
                ),
                style = CinemaTheme.typography.body,
                color = CinemaColors.TextMuted
            )
            Spacer(Modifier.height(6.dp))
            CinemaPillButton(
                label = stringResource(DesignR.string.action_retry),
                onClick = onRetry,
                primary = true,
                modifier = Modifier.focusRequester(focus).focusProperties { up = upFocus }
            )
        }
    }
}
