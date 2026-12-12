package com.plexcinema.features.browse

import androidx.compose.foundation.layout.size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.stringResource
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.environment.LocalEnvironmentHost
import com.plexcinema.core.designsystem.navigation.LocalNavigationFocusStore
import com.plexcinema.core.designsystem.navigation.requestFocusSafely
import com.plexcinema.domain.model.NavigationFocusContext
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.core.designsystem.components.CinemaArtworkImage
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plexcinema.core.designsystem.components.CinemaFocusButton
import com.plexcinema.core.designsystem.components.CinemaMediaRow
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.usecase.ActorDetailResult
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.domain.usecase.RequestsCardNavigation
import com.plexcinema.domain.usecase.RequestsCardAction
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

@Composable
fun ActorDetailScreen(
    actorName: String,
    tmdbPersonId: Long?,
    fallbackProfileUrl: String?,
    onOpenItem: (MediaItem) -> Unit,
    onBack: () -> Unit,
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    onOpenRequestsCard: ((DiscoverItem) -> Unit)? = null,
    viewModel: BrowseViewModel = hiltViewModel()
) {
    LaunchedEffect(actorName, tmdbPersonId, fallbackProfileUrl) {
        viewModel.loadActor(
            actorName = actorName,
            tmdbPersonId = tmdbPersonId,
            fallbackProfileUrl = fallbackProfileUrl
        )
    }
    val result by viewModel.actorDetail.collectAsStateWithLifecycle()
    val loading by viewModel.actorLoading.collectAsStateWithLifecycle()

    ActorDetailScreenContent(
        result = result,
        loading = loading,
        onOpenItem = onOpenItem,
        onBack = onBack,
        onSecondaryStateChanged = onSecondaryStateChanged,
        onOpenRequestsCard = onOpenRequestsCard
    )
}

private const val ACTOR_EXTERNAL_CREDITS = "external_credits"

@Composable
fun ActorDetailScreenContent(
    result: ActorDetailResult?,
    loading: Boolean = false,
    onOpenItem: (MediaItem) -> Unit,
    onBack: () -> Unit,
    onSecondaryStateChanged: (Boolean) -> Unit = {},
    onOpenRequestsCard: ((DiscoverItem) -> Unit)? = null
) {
    val focusStore = LocalNavigationFocusStore.current
    val actorOriginKey = result?.profile?.let {
        NavigationFocusStore.actorDetailKey(it.name, it.tmdbPersonId)
    }
    val pendingActorRestore = remember(actorOriginKey, focusStore.currentBackGeneration()) {
        actorOriginKey?.let { focusStore.peekPendingRestore(it) }
    }
    var actorRestoreHandled by remember(actorOriginKey, pendingActorRestore) { mutableStateOf(false) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = pendingActorRestore?.verticalIndex ?: 0,
        initialFirstVisibleItemScrollOffset = pendingActorRestore?.verticalOffset ?: 0
    )
    val plexCreditsRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingActorRestore?.containerId == "filmography") pendingActorRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingActorRestore?.containerId == "filmography") pendingActorRestore.horizontalOffset else 0
    )
    // M5 P6: Requests movies of the external credits open their page; BACK returns to that card.
    val externalCreditsRowState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (pendingActorRestore?.containerId == ACTOR_EXTERNAL_CREDITS) pendingActorRestore.horizontalIndex else 0,
        initialFirstVisibleItemScrollOffset = if (pendingActorRestore?.containerId == ACTOR_EXTERNAL_CREDITS) pendingActorRestore.horizontalOffset else 0
    )
    val coroutineScope = rememberCoroutineScope()
    // BACK on the remote is the only way back (M5): the entry focus is „Mehr anzeigen“, else the first card.
    val entryFocus = remember { FocusRequester() }
    val firstCardFocus = remember { FocusRequester() }
    var bioButtonShown by remember(result?.profile?.name) { mutableStateOf(false) }
    val actorRestoreFocus = remember { FocusRequester() }
    var selectedExternalInfo by remember { mutableStateOf<DiscoverItem?>(null) }

    LaunchedEffect(selectedExternalInfo != null) {
        onSecondaryStateChanged(selectedExternalInfo != null)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onSecondaryStateChanged(false) }
    }
    BackHandler(enabled = selectedExternalInfo != null) {
        selectedExternalInfo = null
    }

    val filmographyRestoreIdx = remember(result?.plexCredits, pendingActorRestore) {
        val credits = result?.plexCredits.orEmpty()
        if (pendingActorRestore?.containerId == "filmography" && credits.isNotEmpty()) {
            NavigationFocusStore.resolveTargetIndex(
                pendingActorRestore.itemId,
                credits.map { it.id },
                pendingActorRestore.horizontalIndex
            )
        } else null
    }

    val externalRestoreIdx = remember(result?.externalCredits, pendingActorRestore) {
        val credits = result?.externalCredits.orEmpty()
        if (pendingActorRestore?.containerId == ACTOR_EXTERNAL_CREDITS && credits.isNotEmpty()) {
            NavigationFocusStore.resolveTargetIndex(
                pendingActorRestore.itemId,
                credits.map { it.item.id },
                pendingActorRestore.horizontalIndex
            )
        } else null
    }

    LaunchedEffect(result?.profile?.name, pendingActorRestore, result?.plexCredits?.size, result?.externalCredits?.size, loading) {
        val ctx = pendingActorRestore
        val key = actorOriginKey
        if (ctx != null && key != null) {
            if (actorRestoreHandled) return@LaunchedEffect
            val credits = result?.plexCredits.orEmpty()
            if (credits.isEmpty() && result?.externalCredits.isNullOrEmpty() && loading) return@LaunchedEffect
            actorRestoreHandled = true
            if (ctx.containerId == ACTOR_EXTERNAL_CREDITS && externalRestoreIdx != null) {
                listState.scrollToItem(ctx.verticalIndex.coerceAtLeast(0), ctx.verticalOffset.coerceAtLeast(0))
                externalCreditsRowState.scrollToItem(externalRestoreIdx)
                val focused = requestFocusSafely(actorRestoreFocus)
                if (!focused) requestFocusSafely(entryFocus)
            } else if (credits.isNotEmpty() && filmographyRestoreIdx != null) {
                listState.scrollToItem(ctx.verticalIndex.coerceAtLeast(1), ctx.verticalOffset.coerceAtLeast(0))
                plexCreditsRowState.scrollToItem(filmographyRestoreIdx)
                val focused = requestFocusSafely(actorRestoreFocus)
                if (!focused) requestFocusSafely(entryFocus)
            } else {
                requestFocusSafely(entryFocus)
            }
            focusStore.consumeRestore(key)
        } else {
            // Joe 2026-12-07: content arrives late and pushes the page down; the entry focus puts the page back to Y = 0.
            if (requestFocusSafely(entryFocus) || requestFocusSafely(firstCardFocus)) listState.scrollToItem(0, 0)
        }
    }

    // Design system: the actor page stands in the room it was opened from.
    val host = LocalEnvironmentHost.current
    val owner = com.plexcinema.core.designsystem.environment.LocalEnvironmentOwner.current
    LaunchedEffect(owner) {
        if (host != null && owner != null) host.present(owner, host.roomTarget, null, androidx.compose.ui.unit.IntSize.Zero)
    }
    Box(modifier = Modifier.fillMaxSize().then(if (host == null) Modifier.background(CinemaColors.Obsidian) else Modifier)) {
        val data = result
        if (data != null) {
            val profile = data.profile
            val initials = remember(profile.name) {
                profile.name.trim().split(Regex("\\s+"))
                    .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                    .take(2)
                    .joinToString("")
                    .ifEmpty { "?" }
            }
            val locale = LocalConfiguration.current.locales[0]
            val born = profile.birthday?.let {
                stringResource(DesignR.string.detail_born, com.plexcinema.domain.usecase.BirthdayText.format(it, locale))
            }
            val metaLine = listOfNotNull(born, profile.placeOfBirth).joinToString(" · ")

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 28.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                item(key = "actor_hero", contentType = "actor_hero") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CinemaTheme.spacing.screenHorizontal),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .width(172.dp)
                                .height(240.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(CinemaColors.SurfaceDark)
                                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = initials,
                                color = CinemaColors.TextMuted,
                                fontSize = 38.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (!profile.profileUrl.isNullOrBlank()) {
                                CinemaArtworkImage(
                                    url = profile.profileUrl,
                                    fallbackKey = null,
                                    isBackdrop = false,
                                    contentDescription = profile.name,
                                    accentColorHex = 0xFF1C1924,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(DesignR.string.detail_actor_eyebrow),
                                color = CinemaColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = profile.name,
                                color = CinemaColors.TextPrimary,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (metaLine.isNotBlank()) {
                                Text(
                                    text = metaLine,
                                    color = CinemaColors.TextMuted,
                                    fontSize = 13.sp
                                )
                            }
                            var bioExpanded by remember(profile.name, profile.biography) { mutableStateOf(false) }
                            var bioHasOverflow by remember(profile.name, profile.biography) { mutableStateOf(false) }
                            if (!profile.biography.isNullOrBlank()) {
                                Text(
                                    text = profile.biography.orEmpty(),
                                    color = CinemaColors.TextPrimary.copy(alpha = 0.85f),
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    maxLines = if (bioExpanded) Int.MAX_VALUE else if (metaLine.isNotBlank()) 3 else 4,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { layoutResult ->
                                        if (!bioExpanded) {
                                            bioHasOverflow = layoutResult.hasVisualOverflow
                                        }
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            // Joe 2026-12-07: while „Zurück“ or „Mehr anzeigen“ has focus the page stays at Y = 0.
                            // The bring-into-view of the list (TV pivot) and the late content (bio, rows) can
                            // move it after the focus event, so every move away from the top is undone here.
                            var actorTopFocused by remember { mutableStateOf(false) }
                            LaunchedEffect(actorTopFocused) {
                                if (!actorTopFocused) return@LaunchedEffect
                                androidx.compose.runtime.snapshotFlow {
                                    listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                                }.collect { (index, offset) ->
                                    if (index > 0 || offset > 0) listState.scrollToItem(0, 0)
                                }
                            }
                            val actorTopFocusModifier = Modifier.onFocusChanged { focusState ->
                                if (focusState.hasFocus) actorTopFocused = true
                            }
                            @OptIn(ExperimentalFoundationApi::class)
                            val zeroBringIntoViewSpec = remember {
                                object : BringIntoViewSpec {
                                    override fun calculateScrollDistance(
                                        offset: Float,
                                        size: Float,
                                        containerSize: Float
                                    ): Float = 0f
                                }
                            }
                            @OptIn(ExperimentalFoundationApi::class)
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalBringIntoViewSpec provides zeroBringIntoViewSpec
                            ) {
                                Row(
                                    modifier = Modifier.onFocusChanged { actorTopFocused = it.hasFocus },
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    bioButtonShown = bioHasOverflow || bioExpanded
                                    if (bioButtonShown) {
                                        CinemaFocusButton(
                                            label = stringResource(
                                                if (bioExpanded) DesignR.string.action_show_less else DesignR.string.action_show_more
                                            ),
                                            primary = false,
                                            modifier = actorTopFocusModifier
                                                .focusRequester(entryFocus)
                                                // The nearest card below is the second one; go to the first.
                                                .focusProperties {
                                                    val row = if (data.plexCredits.isNotEmpty()) plexCreditsRowState else externalCreditsRowState
                                                    if (row.firstVisibleItemIndex == 0) down = firstCardFocus
                                                },
                                            onClick = { bioExpanded = !bioExpanded }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (data.libraryUnavailable) {
                    // A8 (S5, P3, AK10): catalog incomplete, no library rows; the status line is not focusable.
                    item(key = "actor_library_unavailable", contentType = "status_line") {
                        com.plexcinema.core.designsystem.components.VelvetStateStatusLine(
                            variant = com.plexcinema.core.designsystem.components.VelvetStateVariant.AVAILABILITY_UNKNOWN,
                            modifier = Modifier.padding(horizontal = CinemaTheme.spacing.screenHorizontal)
                        )
                    }
                }

                if (data.plexCredits.isNotEmpty()) {
                    item(key = "actor_plex_credits", contentType = "poster_row") {
                        CinemaMediaRow(
                            title = stringResource(DesignR.string.detail_my_library),
                            items = data.plexCredits,
                            showAvailability = true,
                            firstItemFocusRequester = firstCardFocus,
                            listState = plexCreditsRowState,
                            restoreItemIndex = filmographyRestoreIdx,
                            restoreItemFocusRequester = actorRestoreFocus,
                            onItemClick = { target ->
                                actorOriginKey?.let { key ->
                                    focusStore.save(
                                        NavigationFocusContext(
                                            originKey = key,
                                            itemId = target.id,
                                            containerId = "filmography",
                                            verticalIndex = listState.firstVisibleItemIndex,
                                            verticalOffset = listState.firstVisibleItemScrollOffset,
                                            horizontalIndex = plexCreditsRowState.firstVisibleItemIndex,
                                            horizontalOffset = plexCreditsRowState.firstVisibleItemScrollOffset
                                        )
                                    )
                                }
                                onOpenItem(target)
                            }
                        )
                    }
                } else if (!loading) {
                    item(key = "actor_plex_empty", contentType = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = CinemaTheme.spacing.screenHorizontal),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(DesignR.string.detail_my_library),
                                color = CinemaColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(DesignR.string.browse_no_titles_in_library),
                                color = CinemaColors.TextMuted,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                if (data.externalCredits.isNotEmpty()) {
                    item(key = "actor_external_credits", contentType = "poster_row") {
                        val byId = remember(data.externalCredits) { data.externalCredits.associateBy { it.item.id } }
                        CinemaMediaRow(
                            title = stringResource(DesignR.string.actor_more_titles),
                            items = data.externalCredits.map { it.item },
                            showAvailability = true,
                            firstItemFocusRequester = firstCardFocus.takeIf { data.plexCredits.isEmpty() },
                            listState = externalCreditsRowState,
                            restoreItemIndex = externalRestoreIdx,
                            restoreItemFocusRequester = actorRestoreFocus,
                            onItemClick = { clicked ->
                                val di = byId[clicked.id]
                                val open = onOpenRequestsCard
                                if (di != null && open != null &&
                                    RequestsCardNavigation.actionFor(di.item, di.availableInPlex, di.plexMatch) == RequestsCardAction.ROUTE
                                ) {
                                    actorOriginKey?.let { key ->
                                        focusStore.save(
                                            NavigationFocusContext(
                                                originKey = key,
                                                itemId = di.item.id,
                                                containerId = ACTOR_EXTERNAL_CREDITS,
                                                verticalIndex = listState.firstVisibleItemIndex,
                                                verticalOffset = listState.firstVisibleItemScrollOffset,
                                                horizontalIndex = externalCreditsRowState.firstVisibleItemIndex,
                                                horizontalOffset = externalCreditsRowState.firstVisibleItemScrollOffset
                                            )
                                        )
                                    }
                                    open(di)
                                } else {
                                    // Series keep the info overlay until SE3.
                                    selectedExternalInfo = di
                                }
                            }
                        )
                    }
                }
            }
        }

        DetailSecondaryOverlay(
            selectedCast = null,
            selectedSimilarInfo = selectedExternalInfo,
            onDismiss = { selectedExternalInfo = null }
        )
    }
}
