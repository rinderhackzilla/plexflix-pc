package com.plexcinema

import com.plexcinema.core.common.AppText
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.designsystem.components.ExitConfirmationDialog
import com.plexcinema.core.designsystem.components.VelvetContextualActionDialog
import com.plexcinema.core.designsystem.components.VelvetOverlaySidebar
import com.plexcinema.core.designsystem.navigation.ContextualMenuFocusBridge
import com.plexcinema.core.designsystem.navigation.ContextualMenuRequest
import com.plexcinema.core.designsystem.navigation.LocalContextualMenuFocusBridge
import com.plexcinema.core.designsystem.navigation.LocalContextualMenuLauncher
import com.plexcinema.core.designsystem.navigation.LocalNavigationFocusStore
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.domain.model.AppBackState
import com.plexcinema.domain.model.AppNavigationPolicy
import com.plexcinema.domain.model.BackAction
import com.plexcinema.domain.model.ContextualMenuReleaseGuard
import com.plexcinema.domain.model.DialogConfirmKeyEffect
import com.plexcinema.domain.model.HomeLoadState
import com.plexcinema.domain.model.LeftKeyAction
import com.plexcinema.domain.model.LibraryNavigationPolicy
import com.plexcinema.domain.model.LibraryDestination
import com.plexcinema.domain.model.TopLevelRoutes
import com.plexcinema.domain.model.LibraryDestinationMemory
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.domain.model.DetailSeedStore
import com.plexcinema.domain.model.SettingsCategory
import com.plexcinema.domain.model.SidebarOverlayPolicy
import com.plexcinema.domain.model.SidebarOverlayState
import com.plexcinema.domain.model.filterPinnedLibraries
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.usecase.ContextualActionMenuPolicy
import com.plexcinema.domain.usecase.ContextualMediaAction
import com.plexcinema.features.browse.ActorDetailScreen
import com.plexcinema.features.browse.HomeScreen
import com.plexcinema.features.browse.LibraryScreen
import com.plexcinema.features.browse.LibraryCollectionDetailScreen
import com.plexcinema.features.browse.LibraryDestinationScreen
import com.plexcinema.features.browse.MovieDetailScreen
import com.plexcinema.features.browse.SeriesDetailScreen
import com.plexcinema.features.discover.DiscoveryScreen
import com.plexcinema.features.discover.SeerrDetailRouter
import com.plexcinema.features.discover.SeerrDetailScreen
import com.plexcinema.features.discover.SeerrDetailViewModel
import com.plexcinema.features.discover.SeerrRoute
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.features.discover.SearchScreen
import com.plexcinema.features.player.HeroTrailerPreview
import com.plexcinema.features.player.PlexPlayerScreen
import com.plexcinema.features.settings.DeveloperDiagnosticsScreen
import com.plexcinema.features.settings.PlexConnectScreen
import com.plexcinema.features.settings.PlexHomeProfileMenuContent
import com.plexcinema.features.settings.SettingsScreen
import com.plexcinema.domain.model.PlexHomeSessionSnapshot
import io.github.ezoushen.blur.BlurConfig
import io.github.ezoushen.blur.view.BlurView
import kotlinx.coroutines.delay
import com.plexcinema.core.designsystem.environment.ChromaticEnvironmentSurface
import com.plexcinema.core.designsystem.environment.LocalEnvironmentHost
import com.plexcinema.core.designsystem.environment.rememberEnvironmentHost
import kotlinx.coroutines.launch

@Composable
internal fun ConnectedAppShell(
    plexSessionLibraries: List<com.plexcinema.domain.model.PlexLibrarySection>,
    unpinnedLibraryIds: Set<String> = emptySet(),
    homeSession: PlexHomeSessionSnapshot = PlexHomeSessionSnapshot(),
    mediaRepository: MediaRepository,
    seerrEnabled: Boolean = true,
    splashFinished: Boolean,
    onHomeLoadStateChanged: (HomeLoadState) -> Unit = {},
    onRequestSwitchUser: () -> Unit = {},
    onSetAutoLogin: (String?) -> Unit = {},
    onSignOutHomeUser: () -> Unit = {},
    debugPlayRatingKey: String? = null,
    onConsumeDebugPlay: () -> Unit = {},
    onExitApp: () -> Unit = {}
) {
    val pinnedLibraries = remember(plexSessionLibraries, unpinnedLibraryIds) {
        filterPinnedLibraries(plexSessionLibraries, unpinnedLibraryIds)
    }
    val continueWatchingKeys by mediaRepository.continueWatchingKeys.collectAsStateWithLifecycle()
    val shellScope = androidx.compose.runtime.rememberCoroutineScope()
    val duplicateTitleKeys by androidx.compose.runtime.produceState(emptySet<String>(), pinnedLibraries) {
        // Home loads the same lists right after sign-in; waiting lets this read them from the cache.
        delay(5_000)
        val catalog = listOf(mediaRepository.getMovies(), mediaRepository.getSeries())
            .flatMap { (it as? AppResult.Success)?.data.orEmpty() }
        value = com.plexcinema.domain.usecase.DuplicateTitlePolicy.duplicateKeys(catalog)
    }
    val navController = rememberNavController()
    val navFocusStore = remember { NavigationFocusStore() }
    val contextMenuFocusBridge = remember { ContextualMenuFocusBridge() }
    val contextMenuReleaseGuard = remember { ContextualMenuReleaseGuard() }
    androidx.compose.runtime.DisposableEffect(contextMenuFocusBridge, contextMenuReleaseGuard) {
        contextMenuFocusBridge.onOpeningConfirmKeyReleased = {
            contextMenuReleaseGuard.onTriggerKeyReleasedExternally()
        }
        onDispose {
            contextMenuFocusBridge.onOpeningConfirmKeyReleased = null
            contextMenuReleaseGuard.reset()
        }
    }
    val focusManager = LocalFocusManager.current
    val topBarHomeFocus = remember { FocusRequester() }
    val topBarLibrariesFocus = remember { FocusRequester() }
    val sidebarHomeFocus = remember { FocusRequester() }
    val homeHeroFocusRequester = remember { FocusRequester() }
    val libraryFocusRequester = remember { FocusRequester() }
    val settingsFocusRequester = remember { FocusRequester() }
    val contentContainerFocusRequester = remember { FocusRequester() }
    var pendingContentFocusNonce by remember { mutableStateOf(0) }
    // DISC-003: Discover restores its own card after the sidebar closes (the saved child is only the row group).
    var discoverSidebarReturnNonce by remember { mutableStateOf(0) }
    val popBackWithRestore: () -> Unit = {
        pendingContentFocusNonce = 0
        navFocusStore.markBackReturn()
        navController.popBackStack()
    }
    // M5 AP3: the card's data seeds the first detail hero while the detail request runs.
    val openMovie: (MediaItem) -> Unit = { item ->
        DetailSeedStore.put(item)
        navController.navigate(Routes.movieRoute(item.id))
    }
    val openSeries: (MediaItem) -> Unit = { item ->
        DetailSeedStore.put(item)
        navController.navigate(Routes.seriesRoute(item.id))
    }
    // M5 SE2d / SE3: Requests detail page for a title outside Plex (movie or series).
    val openSeerrMovie: (MediaItem) -> Unit = { item ->
        val tmdbId = item.externalIds.tmdbId
        if (tmdbId != null && tmdbId > 0) {
            val seedId = SeerrDetailViewModel.seedKey(tmdbId, item.type)
            DetailSeedStore.put(if (item.id == seedId) item else item.copy(id = seedId))
            navController.navigate(
                if (item.type == MediaType.SERIES) Routes.seerrSeriesRoute(tmdbId) else Routes.seerrMovieRoute(tmdbId)
            )
        }
    }
    // M5 P6: also the app-wide entry for Requests cards (search, Discover, Home recommendations, actor credits).
    // M5 SE2e: Plex-matched similar cards on Plex detail pages use the same safe router as the Seerr page
    // (exact TMDB match → Plex, A8/K2; otherwise Seerr / inert).
    val seerrRouter = remember { SeerrDetailRouter() }
    var plexMatchRouting by remember { mutableStateOf(false) }
    val openPlexMatch: (DiscoverItem) -> Unit = { card ->
        if (!plexMatchRouting) {
            plexMatchRouting = true
            shellScope.launch {
                try {
                    when (val route = seerrRouter.resolve(card)) {
                        is SeerrRoute.Plex -> if (route.item.type == MediaType.SERIES) openSeries(route.item) else openMovie(route.item)
                        is SeerrRoute.Seerr -> openSeerrMovie(route.item)
                        SeerrRoute.None -> Unit
                    }
                } finally {
                    plexMatchRouting = false
                }
            }
        }
    }

    var sidebarOpen by remember { mutableStateOf(false) }
    var sidebarInSettings by remember { mutableStateOf(false) }
    var sidebarInProfileMenu by remember { mutableStateOf(false) }
    var sidebarLibrarySubmenu by remember { mutableStateOf<com.plexcinema.domain.model.PlexLibrarySection?>(null) }
    var sidebarSettingsCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var showExitDialog by remember { mutableStateOf(false) }
    var activeContextMenu by remember { mutableStateOf<ContextualMenuRequest?>(null) }
    var contextMenuBusyAction by remember { mutableStateOf<ContextualMediaAction?>(null) }
    var contextMenuError by remember { mutableStateOf<String?>(null) }
    var searchHasSecondaryState by remember { mutableStateOf(false) }
    var discoverHasSecondaryState by remember { mutableStateOf(false) }
    var libraryHasSecondaryState by remember { mutableStateOf(false) }
    // Per back stack entry: a detail page leaving (dispose) must not clear the state the page below it
    // reported on return, whatever order the transition runs in.
    val detailSecondaryByEntry = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    var settingsHasSecondaryState by remember { mutableStateOf(false) }
    var homeScrolled by remember { mutableStateOf(false) }
    var restoreFocusNonce by remember { mutableStateOf(0) }
    val libraryDestinations = remember { LibraryDestinationMemory(defaultDestination = LibraryDestination.BROWSE) }

    fun dismissContextMenu(restoreFocus: Boolean = true) {
        contextMenuReleaseGuard.reset()
        activeContextMenu = null
        contextMenuBusyAction = null
        contextMenuError = null
        if (restoreFocus) {
            restoreFocusNonce++
        }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    fun openSidebar() {
        // restoreFocusedChild() only reaches a container on Home, so the card itself is the way back (focus ring after BACK).
        contextMenuFocusBridge.lastTriggerFocusRequester =
            if (navController.currentDestination?.route == Routes.HOME) contextMenuFocusBridge.focusedItemRequester else null
        runCatching { contentContainerFocusRequester.saveFocusedChild() }
        focusManager.clearFocus(force = true)
        sidebarInSettings = false
        sidebarInProfileMenu = false
        sidebarSettingsCategory = null
        sidebarOpen = true
    }

    fun dismissOverlayToContent() {
        sidebarInSettings = false
        sidebarInProfileMenu = false
        sidebarLibrarySubmenu = null
        sidebarSettingsCategory = null
        sidebarOpen = false
        showExitDialog = false
        restoreFocusNonce++
    }

    LaunchedEffect(debugPlayRatingKey) {
        if (!debugPlayRatingKey.isNullOrBlank()) {
            sidebarOpen = false
            navController.navigate(Routes.player(debugPlayRatingKey)) {
                launchSingleTop = true
            }
            onConsumeDebugPlay()
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME
    // Fire OS kills the app in the background; the restored back stack can then start on a sub page. Home is not
    // composed there and would never report ready, so the loading screen would stay for good.
    LaunchedEffect(backStackEntry?.destination?.route) {
        val route = backStackEntry?.destination?.route
        if (route != null && route != Routes.HOME) {
            onHomeLoadStateChanged(HomeLoadState(com.plexcinema.domain.model.HomeReadinessStatus.READY))
        }
    }
    val detailHasSecondaryState = detailSecondaryByEntry[backStackEntry?.id] == true
    val activeLibraryId = if (currentRoute == Routes.LIBRARY_SECTION) {
        backStackEntry?.arguments?.getString("sectionId")
    } else {
        null
    }
    val activeLibraryDestination = if (currentRoute == Routes.LIBRARY_SECTION) {
        LibraryDestination.fromRouteSegment(backStackEntry?.arguments?.getString("destination"))
    } else null

    val activeContentFocusRequester = when (currentRoute) {
        Routes.HOME -> homeHeroFocusRequester
        Routes.LIBRARY, Routes.LIBRARY_SECTION -> libraryFocusRequester
        Routes.SETTINGS -> settingsFocusRequester
        else -> null
    }

    LaunchedEffect(sidebarOpen) {
        if (sidebarOpen) {
            delay(230)
            runCatching { sidebarHomeFocus.requestFocus() }
        }
    }

    fun focusMainContent() {
        val movedToTarget = activeContentFocusRequester?.let {
            runCatching {
                it.requestFocus()
                true
            }.getOrDefault(false)
        } == true
        if (!movedToTarget) {
            val movedDown = focusManager.moveFocus(FocusDirection.Down)
            if (!movedDown) {
                focusManager.clearFocus(force = true)
                runCatching { contentContainerFocusRequester.requestFocus() }
            }
        }
    }

    LaunchedEffect(pendingContentFocusNonce, currentRoute, activeLibraryId) {
        if (pendingContentFocusNonce > 0) {
            withFrameNanos { }
            // V1: Discover and Search set their entry focus themselves; the route is read now, after the navigation.
            if (!AppNavigationPolicy.screenOwnsEntryFocus(navController.currentDestination?.route)) {
                focusMainContent()
            }
            pendingContentFocusNonce = 0
        }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    LaunchedEffect(restoreFocusNonce) {
        if (restoreFocusNonce > 0) {
            withFrameNanos { }
            withFrameNanos { }
            val triggerRequester = contextMenuFocusBridge.lastTriggerFocusRequester
            contextMenuFocusBridge.lastTriggerFocusRequester = null
            val restoredDirect = triggerRequester?.let { req ->
                runCatching {
                    req.requestFocus()
                    true
                }.getOrDefault(false)
            } == true
            if (!restoredDirect && navController.currentDestination?.route == Routes.DISCOVER) {
                discoverSidebarReturnNonce++
            } else if (!restoredDirect) {
                val restored = runCatching { contentContainerFocusRequester.restoreFocusedChild() }.getOrDefault(false)
                if (!restored) {
                    focusMainContent()
                }
            }
        }
    }

    val showTopBar = TopLevelRoutes.isTopLevel(currentRoute)

    val isPlayerRoute = currentRoute == Routes.PLAYER || currentRoute?.startsWith("player/") == true

    // Chromatic Environment (M4/M5): one room behind the NavHost for Home, Discover and the movie detail.
    // Other pages are still opaque, so the room is removed once the NavHost fade (default 700 ms) has
    // finished. On the player route it is not mounted, but every page keeps its stored room.
    val environmentHost = rememberEnvironmentHost()
    val routeShowsEnvironment = currentRoute in ENVIRONMENT_ROUTES
    // M5 AP2: each back stack entry owns its room. Only the visible entry may change it; leaving the
    // stack forgets an entry. Opaque routes and the player leave the active owner as it is.
    LaunchedEffect(backStackEntry?.id) {
        val entry = backStackEntry ?: return@LaunchedEffect
        if (entry.destination.route in ENVIRONMENT_ROUTES) environmentHost.activate(entry.id)
        // currentBackStack is library-internal; there is no public list of every entry id.
        @android.annotation.SuppressLint("RestrictedApi")
        val entryIds = navController.currentBackStack.value.map { it.id }
        environmentHost.retainOnly(entryIds)
    }
    var environmentVisible by remember { mutableStateOf(routeShowsEnvironment) }
    LaunchedEffect(routeShowsEnvironment) {
        if (routeShowsEnvironment) {
            environmentVisible = true
        } else {
            delay(700)
            environmentVisible = false
        }
    }
    val contextMenuActions = remember(activeContextMenu, continueWatchingKeys) {
        activeContextMenu?.let { req ->
            ContextualActionMenuPolicy.resolveActions(
                target = req.target,
                continueWatchingKeys = continueWatchingKeys,
                screenContext = req.screenContext
            )
        }.orEmpty()
    }
    val contextMenuOpen = activeContextMenu != null && contextMenuActions.isNotEmpty() && !isPlayerRoute

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    val openContextMenu: (ContextualMenuRequest) -> Unit = { request ->
        if (!isPlayerRoute && !sidebarOpen && !showExitDialog) {
            val resolved = ContextualActionMenuPolicy.resolveActions(
                target = request.target,
                continueWatchingKeys = continueWatchingKeys,
                screenContext = request.screenContext
            )
            if (resolved.isNotEmpty()) {
                val openedFromHeldKey = contextMenuFocusBridge.consumeOpenedFromHeldConfirmKey()
                contextMenuReleaseGuard.onMenuOpened(openedFromHeldKey)
                runCatching { contentContainerFocusRequester.saveFocusedChild() }
                focusManager.clearFocus(force = true)
                contextMenuBusyAction = null
                contextMenuError = null
                activeContextMenu = request
            } else {
                contextMenuFocusBridge.consumeOpenedFromHeldConfirmKey()
            }
        }
    }

    val handleContextMenuAction: (ContextualMediaAction) -> Unit = { action ->
        val req = activeContextMenu
        if (req != null && contextMenuBusyAction == null) {
            when (action) {
                ContextualMediaAction.GO_TO_SERIES -> {
                    val seriesId = req.target.seriesRatingKey?.trim().orEmpty()
                    if (seriesId.isNotEmpty()) {
                        dismissContextMenu(restoreFocus = false)
                        req.onBeforeNavigate()
                        navController.navigate(Routes.seriesRoute(seriesId))
                    }
                }
                ContextualMediaAction.GO_TO_SEASON -> {
                    val seriesId = req.target.seriesRatingKey?.trim().orEmpty()
                    val seasonNum = req.target.seasonNumber
                    if (seriesId.isNotEmpty() && seasonNum != null) {
                        dismissContextMenu(restoreFocus = false)
                        req.onBeforeNavigate()
                        navController.navigate(Routes.seriesRoute(seriesId, seasonNum))
                    }
                }
                ContextualMediaAction.MARK_WATCHED,
                ContextualMediaAction.MARK_UNWATCHED,
                ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING -> {
                    contextMenuBusyAction = action
                    contextMenuError = null
                    shellScope.launch {
                        val res = when (action) {
                            ContextualMediaAction.MARK_WATCHED -> mediaRepository.markWatched(
                                ratingKey = req.target.actionRatingKey,
                                parentSeriesRatingKey = req.target.seriesRatingKey
                            )
                            ContextualMediaAction.MARK_UNWATCHED -> mediaRepository.markUnwatched(
                                ratingKey = req.target.actionRatingKey,
                                parentSeriesRatingKey = req.target.seriesRatingKey
                            )
                            ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING -> mediaRepository.removeFromContinueWatching(
                                ratingKey = req.target.actionRatingKey,
                                parentSeriesRatingKey = req.target.seriesRatingKey
                            )
                            else -> AppResult.Success(Unit)
                        }
                        when (res) {
                            is AppResult.Success -> {
                                if (req.focusSnapshot != null) {
                                    // UX-009.3: Bei mutierenden Aktionen mit Snapshot übernimmt der
                                    // Screen-Fallback nach Reload die Fokuswiederherstellung; kein
                                    // konkurrierendes restoreFocusNonce++ (würde auf Hero/Parent springen).
                                    contextMenuFocusBridge.setPendingFocusSnapshot(req.focusSnapshot)
                                    dismissContextMenu(restoreFocus = false)
                                } else {
                                    dismissContextMenu(restoreFocus = true)
                                }
                                req.onActionCompleted(action)
                            }
                            is AppResult.Error -> {
                                contextMenuBusyAction = null
                                contextMenuError = res.error.message.ifBlank { com.plexcinema.core.common.AppText.pick("Aktion konnte nicht ausgeführt werden.", "The action could not be carried out.") }
                            }
                        }
                    }
                }
            }
        }
    }

    val sidebarOverlayState = when {
        !sidebarOpen -> SidebarOverlayState.CLOSED
        !sidebarInSettings -> SidebarOverlayState.NAV
        sidebarSettingsCategory == null -> SidebarOverlayState.SETTINGS_OVERVIEW
        else -> SidebarOverlayState.SETTINGS_SUBPAGE
    }
    val childHandlesBack =
        (currentRoute == Routes.SEARCH && searchHasSecondaryState) ||
            (currentRoute == Routes.DISCOVER && discoverHasSecondaryState) ||
            (currentRoute == Routes.LIBRARY_SECTION && libraryHasSecondaryState) ||
            ((currentRoute == Routes.MOVIE || currentRoute == Routes.SERIES || currentRoute == Routes.ACTOR || currentRoute == Routes.SEERR_MOVIE || currentRoute == Routes.SEERR_SERIES) &&
                detailHasSecondaryState) ||
            (currentRoute == Routes.SETTINGS && settingsHasSecondaryState) ||
            (sidebarOverlayState == SidebarOverlayState.SETTINGS_SUBPAGE)
    val backPressedDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val handleCentralBack = {
        if (contextMenuOpen) {
            if (contextMenuBusyAction == null) {
                dismissContextMenu(restoreFocus = true)
            }
        } else when (
            AppNavigationPolicy.resolveBackAction(
                AppBackState(
                    exitDialogVisible = showExitDialog,
                    sidebarOpen = sidebarOpen,
                    hasSecondaryState = childHandlesBack,
                    isTopLevelRoute = showTopBar,
                    isHomeRoute = currentRoute == Routes.HOME,
                    opensSidebarOnBack = currentRoute == Routes.DISCOVER || currentRoute == Routes.LIBRARY_SECTION
                )
            )
        ) {
            BackAction.DISMISS_EXIT_DIALOG -> dismissOverlayToContent()
            BackAction.CLOSE_SIDEBAR -> {
                if (sidebarInProfileMenu) {
                    sidebarInProfileMenu = false
                } else if (sidebarLibrarySubmenu != null) {
                    sidebarLibrarySubmenu = null
                } else {
                    when (SidebarOverlayPolicy.resolveBack(sidebarOverlayState)) {
                        SidebarOverlayState.NAV -> {
                            sidebarInSettings = false
                            sidebarSettingsCategory = null
                        }
                        else -> dismissOverlayToContent()
                    }
                }
            }
            BackAction.NAVIGATE_BACK -> {
                popBackWithRestore()
            }
            BackAction.NAVIGATE_HOME -> {
                navigateHome(navController)
                pendingContentFocusNonce++
            }
            BackAction.OPEN_SIDEBAR -> {
                openSidebar()
                if (currentRoute == Routes.LIBRARY_SECTION && activeLibraryId != null) {
                    sidebarLibrarySubmenu = pinnedLibraries.firstOrNull { it.id == activeLibraryId }
                }
            }
            BackAction.SHOW_EXIT_DIALOG -> {
                @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
                runCatching { contentContainerFocusRequester.saveFocusedChild() }
                showExitDialog = true
            }
            else -> Unit
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaColors.Obsidian)
            .onPreviewKeyEvent { event ->
                val isConfirm = event.key == Key.DirectionCenter ||
                    event.key == Key.Enter ||
                    event.key == Key.NumPadEnter
                if (contextMenuOpen && isConfirm && contextMenuReleaseGuard.isConfirmBlocked) {
                    when (event.type) {
                        KeyEventType.KeyDown ->
                            contextMenuReleaseGuard.onDialogConfirmKeyDown(event.nativeKeyEvent.repeatCount) ==
                                DialogConfirmKeyEffect.CONSUME_ONLY
                        KeyEventType.KeyUp ->
                            contextMenuReleaseGuard.onDialogConfirmKeyUp() == DialogConfirmKeyEffect.CONSUME_ONLY
                        else -> true
                    }
                } else if (event.key == Key.Back) {
                    val shouldHandleCentrally = contextMenuOpen || (!childHandlesBack && (sidebarOpen || showExitDialog || !isPlayerRoute))
                    if (event.type == KeyEventType.KeyDown) {
                        if (shouldHandleCentrally) {
                            handleCentralBack()
                        } else {
                            backPressedDispatcher?.onBackPressed()
                        }
                    }
                    true
                } else {
                    false
                }
            }
    ) {
        @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(contentContainerFocusRequester)
                .focusProperties {
                    canFocus = !sidebarOpen && !showExitDialog && !contextMenuOpen
                    enter = { if (sidebarOpen || showExitDialog || contextMenuOpen) FocusRequester.Cancel else FocusRequester.Default }
                }
                .onPreviewKeyEvent {
                    sidebarOpen || showExitDialog || contextMenuOpen
                }
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                        val movedLeft = if (showTopBar && !sidebarOpen && !showExitDialog && !contextMenuOpen) {
                            focusManager.moveFocus(FocusDirection.Left)
                        } else {
                            false
                        }
                        when (
                            AppNavigationPolicy.resolveLeftKeyAction(
                                showSidebarHost = showTopBar,
                                sidebarOpen = sidebarOpen,
                                exitDialogVisible = showExitDialog || contextMenuOpen,
                                movedFocusLeftInContent = movedLeft
                            )
                        ) {
                            LeftKeyAction.OPEN_SIDEBAR -> {
                                openSidebar()
                                true
                            }
                            LeftKeyAction.MOVED_IN_CONTENT -> true
                            else -> false
                        }
                    } else {
                        false
                    }
                }
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalNavigationFocusStore provides navFocusStore,
                LocalContextualMenuFocusBridge provides contextMenuFocusBridge,
                LocalContextualMenuLauncher provides openContextMenu,
                LocalEnvironmentHost provides environmentHost,
                com.plexcinema.core.designsystem.components.LocalDuplicateTitleKeys provides duplicateTitleKeys
            ) {
            if (environmentVisible && !isPlayerRoute) {
                ChromaticEnvironmentSurface()
            }
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier.fillMaxSize()
            ) {
                composable(Routes.HOME) { entry ->
                    EnvironmentPage(entry.id) {
                        HomeScreen(
                            onOpenItem = { item ->
                                sidebarOpen = false
                                if (item.type == MediaType.SERIES) openSeries(item)
                                else openMovie(item)
                            },
                            onOpenRequestsCard = { card -> sidebarOpen = false; openPlexMatch(card) },
                            onOpenDiscover = { sidebarOpen = false; navigateTopLevel(navController, Routes.DISCOVER); pendingContentFocusNonce++ },
                            onPlayItem = { item ->
                                sidebarOpen = false
                                val playKey = item.playableRatingKey ?: item.id
                                navController.navigate(Routes.player(playKey)) {
                                    launchSingleTop = true
                                }
                            },
                            splashFinished = splashFinished,
                            onHomeLoadStateChanged = onHomeLoadStateChanged,
                            onOpenPlexConnect = { navController.navigate(Routes.PLEX_CONNECT) },
                            contentStartPadding = CinemaTheme.spacing.screenHorizontal,
                            onScrolledChanged = { homeScrolled = it },
                            heroFocusRequester = homeHeroFocusRequester,
                            topBarFocusRequester = topBarHomeFocus
                        )
                    }
                }
                composable(
                    route = Routes.LIBRARY_SECTION,
                    arguments = listOf(
                        navArgument("sectionId") { type = NavType.StringType },
                        navArgument("destination") { type = NavType.StringType }
                    )
                ) { entry ->
                    val sectionId = entry.arguments?.getString("sectionId").orEmpty()
                    val section = LibraryNavigationPolicy.findSectionById(plexSessionLibraries, sectionId)
                    val destination = LibraryDestination.fromRouteSegment(entry.arguments?.getString("destination"))
                    var lastFocusedCollectionId by rememberSaveable(sectionId) { mutableStateOf<String?>(null) }
                    EnvironmentPage(entry.id) {
                    LibraryDestinationScreen(
                        sectionId = sectionId,
                        sectionTitle = section?.title ?: com.plexcinema.core.common.AppText.pick("Mediathek", "Library"),
                        sectionType = section?.type.orEmpty(),
                        destination = destination,
                        onDestination = { target ->
                            libraryDestinations.remember(sectionId, target)
                            navController.navigate(TopLevelRoutes.librarySection(sectionId, target)) {
                                popUpTo(Routes.LIBRARY_SECTION) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onOpenItem = { item ->
                            if (item.type == MediaType.SERIES) openSeries(item)
                            else openMovie(item)
                        },
                        onOpenCollection = { collection ->
                            lastFocusedCollectionId = collection.id
                            navController.navigate(Routes.collectionDetailRoute(sectionId, collection))
                        },
                        lastFocusedCollectionId = lastFocusedCollectionId,
                        contentFocusRequester = libraryFocusRequester,
                        globalLibrariesFocusRequester = null,
                        showContextNavigation = false,
                        heroTrailer = { key, audible, modifier -> HeroTrailerPreview(key, audible, modifier) },
                        onPlayTrailer = { trailerRatingKey ->
                            navController.navigate(Routes.player(trailerRatingKey)) { launchSingleTop = true }
                        },
                        onSecondaryStateChanged = { libraryHasSecondaryState = it }
                    )
                    }
                }
                composable(
                    route = Routes.COLLECTION_DETAIL,
                    arguments = listOf(
                        navArgument("sectionId") { type = NavType.StringType },
                        navArgument("collectionId") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType; defaultValue = "" },
                        navArgument("summary") { type = NavType.StringType; defaultValue = "" }
                    )
                ) { entry ->
                    val sectionId = entry.arguments?.getString("sectionId").orEmpty()
                    val collectionId = entry.arguments?.getString("collectionId").orEmpty()
                    val collectionTitle = entry.arguments?.getString("title").orEmpty().ifBlank { com.plexcinema.core.common.AppText.pick("Sammlung", "Collection") }
                    val collectionSummary = entry.arguments?.getString("summary").orEmpty()
                    EnvironmentPage(entry.id) {
                    LibraryCollectionDetailScreen(
                        sectionId = sectionId,
                        collectionId = collectionId,
                        collectionTitle = collectionTitle,
                        collectionSummary = collectionSummary,
                        onOpenItem = { item ->
                            if (item.type == MediaType.SERIES) openSeries(item)
                            else openMovie(item)
                        },
                        onBack = { popBackWithRestore() }
                    )
                    }
                }
                composable(Routes.LIBRARY) {
                    LibraryScreen(
                        onOpenItem = { item ->
                            if (item.type == MediaType.SERIES) openSeries(item)
                            else openMovie(item)
                        },
                        onOpenPlexConnect = { navController.navigate(Routes.PLEX_CONNECT) },
                        firstFocusRequester = libraryFocusRequester
                    )
                }
                composable(Routes.DISCOVER) { entry ->
                    EnvironmentPage(entry.id) {
                        DiscoveryScreen(
                            onOpenPlexItem = { item ->
                                if (item.type == MediaType.SERIES) openSeries(item)
                                else openMovie(item)
                            },
                            onOpenRequestsCard = openPlexMatch,
                            onSecondaryStateChanged = { discoverHasSecondaryState = it },
                            sidebarReturnNonce = discoverSidebarReturnNonce
                        )
                    }
                }
                composable(Routes.SEARCH) { entry ->
                    // M5 P4: the search is its own environment owner (fixed Search room, artwork stage).
                    EnvironmentPage(entry.id) {
                        SearchScreen(
                            onOpenPlexItem = { item ->
                                if (item.type == MediaType.SERIES) openSeries(item)
                                else openMovie(item)
                            },
                            onOpenRequestsCard = openPlexMatch,
                            onSecondaryStateChanged = { searchHasSecondaryState = it }
                        )
                    }
                }
                composable(Routes.SETTINGS) {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val (versionName, versionCode) = remember(context) {
                        runCatching {
                            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                            val name = pkgInfo.versionName ?: "0.9.0"
                            val code = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pkgInfo).toInt()
                            name to code
                        }.getOrDefault("0.9.0" to 1)
                    }
                    SettingsScreen(
                        onOpenDeveloperDiagnostics = { navController.navigate(Routes.DEV_DIAGNOSTICS) },
                        onOpenPlexConnect = { navController.navigate(Routes.PLEX_CONNECT) },
                        onSecondaryStateChanged = { settingsHasSecondaryState = it },
                        appVersionName = versionName,
                        appVersionCode = versionCode,
                        firstRowFocusRequester = settingsFocusRequester
                    )
                }
                composable(Routes.PLEX_CONNECT) {
                    PlexConnectScreen(
                        onBack = { popBackWithRestore() },
                        onOpenLibrary = {
                            val firstLib = pinnedLibraries.firstOrNull() ?: plexSessionLibraries.firstOrNull()
                            if (firstLib != null) {
                                navigateToLibrarySection(navController, TopLevelRoutes.librarySection(firstLib.id, LibraryDestination.HOME))
                                pendingContentFocusNonce++
                            } else {
                                navigateTopLevel(navController, Routes.HOME)
                                pendingContentFocusNonce++
                            }
                        }
                    )
                }
                composable(Routes.DEV_DIAGNOSTICS) {
                    DeveloperDiagnosticsScreen(onBack = { popBackWithRestore() })
                }
                composable(
                    route = Routes.PLAYER,
                    arguments = listOf(
                        navArgument("ratingKey") { type = NavType.StringType },
                        navArgument("fromStart") { type = NavType.BoolType; defaultValue = false }
                    )
                ) { entry ->
                    val rk = entry.arguments?.getString("ratingKey") ?: return@composable
                    PlexPlayerScreen(
                        ratingKey = rk,
                        fromStart = entry.arguments?.getBoolean("fromStart") ?: false,
                        onExit = { popBackWithRestore() }
                    )
                }
                composable(
                    route = Routes.MOVIE,
                    arguments = listOf(navArgument("id") { type = NavType.StringType })
                ) { entry ->
                    val id = entry.arguments?.getString("id") ?: return@composable
                    EnvironmentPage(entry.id) {
                    MovieDetailScreen(
                        movieId = id,
                        onPlay = { fromStart ->
                            navController.navigate(Routes.player(id, fromStart)) {
                                launchSingleTop = true
                            }
                        },
                        onPlayTrailer = { trailerRatingKey ->
                            navController.navigate(Routes.player(trailerRatingKey)) {
                                launchSingleTop = true
                            }
                        },
                        onOpenItem = { item ->
                            if (item.type == MediaType.SERIES) openSeries(item)
                            else openMovie(item)
                        },
                        onOpenActor = { member -> navController.navigate(Routes.actorRoute(member)) },
                        // M5 SE2d: similar movies outside Plex open the Seerr movie page.
                        onOpenSeerrItem = openSeerrMovie,
                        onOpenPlexMatch = openPlexMatch,
                        onBack = { popBackWithRestore() },
                        onSecondaryStateChanged = { detailSecondaryByEntry[entry.id] = it }
                    )
                    }
                }
                composable(
                    route = Routes.SEERR_MOVIE,
                    arguments = listOf(navArgument("tmdbId") { type = NavType.LongType })
                ) { entry ->
                    val tmdbId = entry.arguments?.getLong("tmdbId")?.takeIf { it > 0 } ?: return@composable
                    EnvironmentPage(entry.id) {
                        SeerrDetailScreen(
                            tmdbId = tmdbId,
                            mediaType = MediaType.MOVIE,
                            onOpenPlexItem = { item ->
                                if (item.type == MediaType.SERIES) openSeries(item)
                                else openMovie(item)
                            },
                            onOpenSeerrItem = openSeerrMovie,
                            onOpenActor = { member -> navController.navigate(Routes.actorRoute(member)) },
                            onSecondaryStateChanged = { detailSecondaryByEntry[entry.id] = it }
                        )
                    }
                }
                composable(
                    route = Routes.SEERR_SERIES,
                    arguments = listOf(navArgument("tmdbId") { type = NavType.LongType })
                ) { entry ->
                    val tmdbId = entry.arguments?.getLong("tmdbId")?.takeIf { it > 0 } ?: return@composable
                    EnvironmentPage(entry.id) {
                        SeerrDetailScreen(
                            tmdbId = tmdbId,
                            mediaType = MediaType.SERIES,
                            onOpenPlexItem = { item ->
                                if (item.type == MediaType.SERIES) openSeries(item)
                                else openMovie(item)
                            },
                            onOpenSeerrItem = openSeerrMovie,
                            onOpenActor = { member -> navController.navigate(Routes.actorRoute(member)) },
                            onSecondaryStateChanged = { detailSecondaryByEntry[entry.id] = it }
                        )
                    }
                }
                composable(
                    route = Routes.SERIES,
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("season") { type = NavType.IntType; defaultValue = -1 }
                    )
                ) { entry ->
                    val id = entry.arguments?.getString("id") ?: return@composable
                    val initialSeasonNumber = entry.arguments?.getInt("season")?.takeIf { it >= 0 }
                    EnvironmentPage(entry.id) {
                    SeriesDetailScreen(
                        seriesId = id,
                        initialSeasonNumber = initialSeasonNumber,
                        onPlayEpisode = { epKey, fromStart ->
                            if (epKey.isNotBlank()) {
                                navController.navigate(Routes.player(epKey, fromStart)) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        onPlayTrailer = { trailerRatingKey ->
                            if (trailerRatingKey.isNotBlank()) {
                                navController.navigate(Routes.player(trailerRatingKey)) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        onOpenItem = { item ->
                            if (item.type == MediaType.SERIES) openSeries(item)
                            else openMovie(item)
                        },
                        onOpenActor = { member -> navController.navigate(Routes.actorRoute(member)) },
                        onOpenSeerrItem = openSeerrMovie,
                        onOpenPlexMatch = openPlexMatch,
                        onBack = { popBackWithRestore() },
                        onSecondaryStateChanged = { detailSecondaryByEntry[entry.id] = it }
                    )
                    }
                }
                composable(
                    route = Routes.ACTOR,
                    arguments = listOf(
                        navArgument("name") { type = NavType.StringType; defaultValue = "" },
                        navArgument("personId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("profileUrl") { type = NavType.StringType; defaultValue = "" }
                    )
                ) { entry ->
                    val actorName = android.net.Uri.decode(entry.arguments?.getString("name").orEmpty())
                    val personId = entry.arguments?.getString("personId")?.toLongOrNull()
                    val profileUrl = android.net.Uri.decode(entry.arguments?.getString("profileUrl").orEmpty())
                        .takeIf { it.isNotBlank() }
                    EnvironmentPage(entry.id) {
                    ActorDetailScreen(
                        actorName = actorName,
                        tmdbPersonId = personId,
                        fallbackProfileUrl = profileUrl,
                        onOpenItem = { item ->
                            if (item.type == MediaType.SERIES) openSeries(item)
                            else openMovie(item)
                        },
                        onBack = { popBackWithRestore() },
                        onSecondaryStateChanged = { detailSecondaryByEntry[entry.id] = it },
                        onOpenRequestsCard = openPlexMatch
                    )
                    }
                }
            }
            }
        }

        if (showTopBar) VelvetOverlaySidebar(
            open = sidebarOpen,
            showDiscover = seerrEnabled,
            currentRoute = currentRoute,
            activeLibraryId = activeLibraryId,
            activeLibraryDestination = activeLibraryDestination,
            libraries = pinnedLibraries,
            initialFocusRequester = sidebarHomeFocus,
            activeHomeUser = homeSession.activeUser,
            inSettingsMode = sidebarInSettings,
            inProfileMenuMode = sidebarInProfileMenu,
            librarySubmenuSection = sidebarLibrarySubmenu,
            onCloseLibrarySubmenu = { sidebarLibrarySubmenu = null },
            onSelectLibrarySubmenuDestination = { section, target ->
                libraryDestinations.remember(section.id, target)
                sidebarLibrarySubmenu = null
                sidebarOpen = false
                navigateToLibrarySection(navController, TopLevelRoutes.librarySection(section.id, target))
                pendingContentFocusNonce++
            },
            backdrop = { backdropModifier, captureGuard ->
                // This is a live backdrop capture of ordinary Compose content only. The overlay
                // is not rendered on the Media3 player route, so SurfaceView playback stays out
                // of this production capture path.
                AndroidView(
                    factory = { context ->
                        BlurView.kawase(context).apply {
                            // Radius 14 as measured in the M0.4 spike on AFTKRT; the lighter tint lets it show.
                            setBlurConfig(BlurConfig(radius = 14f, tintColor = null, downsampleFactor = 4f))
                            setIsLive(true)
                        }
                    },
                    // Live, so the glass follows the colours behind it. The guard hides the island's own items and
                    // focus pill during each capture; otherwise they came back blurred inside the glass as a glow.
                    update = { view ->
                        view.setCaptureListener(object : BlurView.CaptureListener {
                            override fun onCaptureStart() = captureGuard.onCaptureStart()
                            override fun onCaptureEnd() = captureGuard.onCaptureEnd()
                        })
                    },
                    modifier = backdropModifier,
                )
            },
            profileMenuContent = {
                PlexHomeProfileMenuContent(
                    homeSession = homeSession,
                    onBack = { sidebarInProfileMenu = false },
                    onSwitchUser = {
                        sidebarInProfileMenu = false
                        sidebarOpen = false
                        onRequestSwitchUser()
                    },
                    onToggleAutoLogin = { enabled ->
                        onSetAutoLogin(if (enabled) homeSession.activeUser?.uuid else null)
                    },
                    onSignOut = {
                        sidebarInProfileMenu = false
                        sidebarOpen = false
                        onSignOutHomeUser()
                    }
                )
            },
            settingsContent = {
                val context = androidx.compose.ui.platform.LocalContext.current
                val (versionName, versionCode) = remember(context) {
                    runCatching {
                        val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                        val name = pkgInfo.versionName ?: "0.9.0"
                        val code = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pkgInfo).toInt()
                        name to code
                    }.getOrDefault("0.9.0" to 1)
                }
                SettingsScreen(
                    inSidebarOverlay = true,
                    onActiveCategoryChanged = { sidebarSettingsCategory = it },
                    onExitSettingsToSidebar = {
                        sidebarInSettings = false
                        sidebarSettingsCategory = null
                    },
                    onOpenDeveloperDiagnostics = {
                        sidebarInSettings = false
                        sidebarSettingsCategory = null
                        sidebarOpen = false
                        navController.navigate(Routes.DEV_DIAGNOSTICS)
                    },
                    onOpenPlexConnect = {
                        sidebarInSettings = false
                        sidebarSettingsCategory = null
                        sidebarOpen = false
                        navController.navigate(Routes.PLEX_CONNECT)
                    },
                    appVersionName = versionName,
                    appVersionCode = versionCode
                )
            },
            onDismiss = { dismissOverlayToContent() },
            onSelectHome = { sidebarOpen = false; navigateHome(navController); pendingContentFocusNonce++ },
            onSelectLibrary = { section ->
                sidebarInSettings = false
                sidebarInProfileMenu = false
                sidebarLibrarySubmenu = section
            },
            // DISC-003: re-selecting the shown page closes the sidebar and restores the focus saved when it opened.
            onSelectDiscover = {
                if (AppNavigationPolicy.sidebarReselectsCurrentPage(currentRoute, Routes.DISCOVER)) dismissOverlayToContent()
                else { sidebarLibrarySubmenu = null; sidebarOpen = false; navigateTopLevel(navController, Routes.DISCOVER); pendingContentFocusNonce++ }
            },
            onSelectSearch = { sidebarLibrarySubmenu = null; sidebarOpen = false; navigateTopLevel(navController, Routes.SEARCH); pendingContentFocusNonce++ },
            onSelectSettings = {
                sidebarLibrarySubmenu = null
                sidebarInProfileMenu = false
                sidebarSettingsCategory = null
                sidebarInSettings = true
            },
            onSelectProfile = {
                sidebarLibrarySubmenu = null
                sidebarInSettings = false
                sidebarSettingsCategory = null
                sidebarInProfileMenu = true
            },
            onRequestExit = {
                sidebarLibrarySubmenu = null
                sidebarInSettings = false
                sidebarInProfileMenu = false
                sidebarSettingsCategory = null
                sidebarOpen = false
                showExitDialog = true
            },
            onSelectLibraryDestination = { target ->
                val libraryId = activeLibraryId ?: return@VelvetOverlaySidebar
                libraryDestinations.remember(libraryId, target)
                sidebarOpen = false
                navController.navigate(TopLevelRoutes.librarySection(libraryId, target)) { launchSingleTop = true }
                pendingContentFocusNonce++
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (!isPlayerRoute) {
            VelvetContextualActionDialog(
                visible = contextMenuOpen,
                title = activeContextMenu?.target?.title.orEmpty(),
                subtitle = activeContextMenu?.target?.subtitle,
                actions = contextMenuActions,
                busyAction = contextMenuBusyAction,
                errorMessage = contextMenuError,
                releaseGuard = contextMenuReleaseGuard,
                backdrop = { backdropModifier, captureGuard ->
                    // Live-Backdrop-Blur ausschließlich außerhalb des Media3-Player-SurfaceView
                    AndroidView(
                        factory = { context ->
                            BlurView.kawase(context).apply {
                                setBlurConfig(BlurConfig(radius = 8f, tintColor = null, downsampleFactor = 4f))
                                setIsLive(true)
                            }
                        },
                        // The guard hides the menu's own actions during each capture (no glow of the focus pill).
                        update = { view ->
                            view.setCaptureListener(object : BlurView.CaptureListener {
                                override fun onCaptureStart() = captureGuard.onCaptureStart()
                                override fun onCaptureEnd() = captureGuard.onCaptureEnd()
                            })
                        },
                        modifier = backdropModifier
                    )
                },
                onSelectAction = handleContextMenuAction,
                onDismiss = { dismissContextMenu(restoreFocus = true) },
                modifier = Modifier.fillMaxSize()
            )
        }

        ExitConfirmationDialog(
            visible = showExitDialog,
            onDismiss = { dismissOverlayToContent() },
            onConfirmExit = onExitApp,
            modifier = Modifier.fillMaxSize()
        )

        BackHandler(enabled = contextMenuOpen || sidebarOpen || showExitDialog || (showTopBar && !childHandlesBack)) {
            handleCentralBack()
        }
    }
}
