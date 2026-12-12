package com.plexcinema.features.browse

import com.plexcinema.core.designsystem.components.focusRing
import androidx.compose.foundation.layout.size
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.core.designsystem.components.PosterCard
import com.plexcinema.domain.model.PlexAuthStatus
import com.plexcinema.domain.model.PlexLibrarySection
import com.plexcinema.domain.model.PlexSessionSnapshot
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.plexcinema.core.designsystem.components.CinematicTopBar
import com.plexcinema.core.designsystem.preview.TvPreview
import com.plexcinema.core.designsystem.preview.TvPreviewSampleData
import com.plexcinema.core.designsystem.theme.PlexCinemaTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plexcinema.core.designsystem.components.CinemaPillButton
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.usecase.LibraryBrowserPolicy
import com.plexcinema.domain.usecase.LibrarySortMode
import com.plexcinema.domain.usecase.LibraryTypeFilter
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun LibrarySectionScreen(
    sectionId: String,
    sectionTitle: String,
    onOpenItem: (MediaItem) -> Unit,
    firstFocusRequester: FocusRequester = remember { FocusRequester() },
    viewModel: BrowseViewModel = hiltViewModel()
) {
    val sectionMap by viewModel.sectionItems.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingSection.collectAsStateWithLifecycle()
    val items = sectionMap[sectionId].orEmpty()

    LaunchedEffect(sectionId) {
        viewModel.loadSection(sectionId)
    }

    // Deterministische Fokusübergabe nach dem Laden der jeweiligen Mediathek (D1)
    LaunchedEffect(sectionId, items.isNotEmpty()) {
        if (items.isNotEmpty()) {
            runCatching { firstFocusRequester.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaColors.Obsidian)
            .padding(start = 44.dp, end = 44.dp, top = 72.dp)
    ) {
        Text(
            text = stringResource(DesignR.string.browse_section_kicker),
            color = CinemaColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = sectionTitle,
                color = CinemaColors.TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = when {
                    isLoading && items.isEmpty() -> stringResource(DesignR.string.browse_loading_short)
                    else -> stringResource(DesignR.string.browse_entry_count, items.size)
                },
                color = CinemaColors.TextMuted,
                fontSize = 13.sp
            )
        }
        Spacer(modifier = Modifier.height(16.dp))

        if (isLoading && items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(firstFocusRequester)
                    .focusable(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(DesignR.string.browse_section_loading, sectionTitle),
                    color = CinemaColors.TextMuted,
                    fontSize = 15.sp
                )
            }
        } else if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(firstFocusRequester)
                    .focusable(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(DesignR.string.browse_section_empty, sectionTitle),
                    color = CinemaColors.TextMuted,
                    fontSize = 15.sp
                )
            }
        } else {
            val gridState = rememberLazyGridState()
            val coroutineScope = rememberCoroutineScope()
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 148.dp),
                contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.cardGap),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = items,
                    key = { _, item -> "sec_${sectionId}_${item.id}" },
                    contentType = { _, _ -> "grid_poster" }
                ) { index, item ->
                    val baseMod = if (index == 0) Modifier.focusRequester(firstFocusRequester) else Modifier
                    val topRowMod = if (index < 6) {
                        baseMod.onFocusChanged { focusState ->
                            if (focusState.isFocused && (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0)) {
                                coroutineScope.launch { gridState.animateScrollToItem(0) }
                            }
                        }
                    } else {
                        baseMod
                    }
                    PosterCard(
                        item = item,
                        modifier = topRowMod,
                        onClick = { onOpenItem(item) }
                    )
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(
    onOpenItem: (MediaItem) -> Unit,
    onOpenPlexConnect: () -> Unit = {},
    firstFocusRequester: FocusRequester = remember { FocusRequester() },
    viewModel: BrowseViewModel = hiltViewModel()
) {
    val state by viewModel.homeState.collectAsStateWithLifecycle()
    val plexSession by viewModel.plexSession.collectAsStateWithLifecycle()
    LibraryScreenContent(
        state = state,
        plexSession = plexSession,
        firstFocusRequester = firstFocusRequester,
        onOpenItem = onOpenItem,
        onOpenPlexConnect = onOpenPlexConnect
    )
}

@Composable
fun LibraryScreenContent(
    state: HomeUiState,
    plexSession: PlexSessionSnapshot = PlexSessionSnapshot(),
    firstFocusRequester: FocusRequester = remember { FocusRequester() },
    onOpenItem: (MediaItem) -> Unit,
    onOpenPlexConnect: () -> Unit = {}
) {
    var filterId by rememberSaveable { mutableStateOf(LibraryTypeFilter.ALL.id) }
    var unwatchedOnly by rememberSaveable { mutableStateOf(false) }
    var sortModeId by rememberSaveable { mutableStateOf(LibrarySortMode.TITLE_ASC.id) }
    var sortExpanded by remember { mutableStateOf(false) }

    val typeFilter = remember(filterId) {
        LibraryTypeFilter.entries.firstOrNull { it.id == filterId } ?: LibraryTypeFilter.ALL
    }
    val sortMode = remember(sortModeId) {
        LibrarySortMode.entries.firstOrNull { it.id == sortModeId } ?: LibrarySortMode.TITLE_ASC
    }

    val realLibraries = plexSession.libraries
    val filteredLibraries = remember(realLibraries, typeFilter) {
        when (typeFilter) {
            LibraryTypeFilter.MOVIES -> realLibraries.filter { it.type.equals("movie", ignoreCase = true) }
            LibraryTypeFilter.SERIES -> realLibraries.filter { it.type.equals("show", ignoreCase = true) }
            LibraryTypeFilter.ALL -> realLibraries
        }
    }
    val allCatalogItems = remember(state.movies, state.series) {
        (state.movies + state.series).distinctBy { it.id }
    }
    val processedCatalog = remember(allCatalogItems, typeFilter, unwatchedOnly, sortMode) {
        LibraryBrowserPolicy.apply(
            items = allCatalogItems,
            typeFilter = typeFilter,
            unwatchedOnly = unwatchedOnly,
            sortMode = sortMode
        )
    }
    val catalogRows = remember(processedCatalog.items) { processedCatalog.items.chunked(6) }

    val libListState = rememberLazyListState()
    val libCoroutineScope = rememberCoroutineScope()
    val controlsFocus = remember { FocusRequester() }
    val alphabetFocus = remember { FocusRequester() }
    val firstVisiblePosterFocus = remember { FocusRequester() }

    // Header (0) + Real Sections (1) + Controls (2) => catalog rows start at index 3
    val catalogStartIndex = if (plexSession.authStatus == PlexAuthStatus.CONNECTED && plexSession.activeServer != null) 3 else 1
    val activeLetter by remember(processedCatalog.items, catalogStartIndex) {
        derivedStateOf {
            val firstRow = (libListState.firstVisibleItemIndex - catalogStartIndex).coerceAtLeast(0)
            val firstItemIdx = firstRow * 6
            processedCatalog.items.getOrNull(firstItemIdx)?.let {
                LibraryBrowserPolicy.letterBucketFor(it)
            }
        }
    }

    BackHandler(enabled = sortExpanded) {
        sortExpanded = false
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaColors.Obsidian)
    ) {
        LazyColumn(
            state = libListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(top = 64.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
        item(key = "lib_header", contentType = "header") {
            Column(modifier = Modifier.padding(horizontal = CinemaTheme.spacing.screenHorizontal)) {
                Text(
                    text = stringResource(DesignR.string.browse_my_library_kicker),
                    color = CinemaColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (plexSession.activeServer != null) {
                            stringResource(DesignR.string.browse_plex_server_name, plexSession.activeServer?.serverName.orEmpty())
                        } else {
                            stringResource(DesignR.string.browse_plex_not_connected)
                        },
                        color = CinemaColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    CinemaPillButton(
                        label = if (plexSession.authStatus == PlexAuthStatus.CONNECTED) stringResource(DesignR.string.browse_server_connection) else stringResource(DesignR.string.settings_seerr_connect_plex),
                        primary = plexSession.authStatus != PlexAuthStatus.CONNECTED,
                        leadingIcon = if (plexSession.authStatus != PlexAuthStatus.CONNECTED) Icons.Rounded.PlayArrow else null,
                        modifier = Modifier
                            .focusRequester(firstFocusRequester)
                            .onFocusChanged { focusState ->
                                if (focusState.hasFocus &&
                                    (libListState.firstVisibleItemIndex > 0 || libListState.firstVisibleItemScrollOffset > 0)
                                ) {
                                    libCoroutineScope.launch {
                                        androidx.compose.runtime.withFrameNanos { }
                                        libListState.animateScrollToItem(0, 0)
                                    }
                                }
                            },
                        onClick = onOpenPlexConnect
                    )
                }
            }
        }

        if (plexSession.authStatus == PlexAuthStatus.CONNECTED && plexSession.activeServer != null) {
            item(key = "lib_real_sections", contentType = "real_sections") {
                Column(
                    modifier = Modifier.padding(horizontal = CinemaTheme.spacing.screenHorizontal),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(DesignR.string.browse_real_libraries, filteredLibraries.size),
                        color = CinemaColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (filteredLibraries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CinemaColors.SurfaceDark)
                                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                                .padding(20.dp)
                        ) {
                            Text(
                                text = stringResource(DesignR.string.browse_no_libraries_for_filter, plexSession.activeServer?.serverName.orEmpty()),
                                color = CinemaColors.TextMuted,
                                fontSize = 14.sp
                            )
                        }
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(end = 16.dp)
                        ) {
                            items(
                                items = filteredLibraries,
                                key = { "real_lib_${it.id}" },
                                contentType = { "plex_section" }
                            ) { section ->
                                RealPlexSectionCard(section = section, onClick = onOpenPlexConnect)
                            }
                        }
                    }
                }
            }

            if (allCatalogItems.isNotEmpty()) {
                item(key = "lib_controls", contentType = "controls") {
                    LibraryControlsBar(
                        showTypeFilters = true,
                        typeFilter = typeFilter,
                        onSelectTypeFilter = { filterId = it.id },
                        unwatchedOnly = unwatchedOnly,
                        onToggleUnwatched = { unwatchedOnly = !unwatchedOnly },
                        sortMode = sortMode,
                        onSelectSortMode = {
                            sortModeId = it.id
                            sortExpanded = false
                        },
                        sortExpanded = sortExpanded,
                        onToggleSortExpanded = { sortExpanded = !sortExpanded },
                        totalFilteredCount = processedCatalog.items.size,
                        firstControlFocusRequester = controlsFocus,
                        downToGridFocusRequester = if (catalogRows.isNotEmpty()) firstVisiblePosterFocus else null,
                        modifier = Modifier.padding(horizontal = CinemaTheme.spacing.screenHorizontal)
                    )
                }

                if (catalogRows.isEmpty()) {
                    item(key = "lib_catalog_empty", contentType = "empty") {
                        Text(
                            text = stringResource(DesignR.string.browse_no_titles_for_filter),
                            color = CinemaColors.TextMuted,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = CinemaTheme.spacing.screenHorizontal, vertical = 12.dp)
                        )
                    }
                } else {
                    itemsIndexed(
                        items = catalogRows,
                        key = { rowIdx, row -> "cat_row_${rowIdx}_${row.first().id}" },
                        contentType = { _, _ -> "poster_grid_row" }
                    ) { rowIdx, rowItems ->
                        val firstVisibleRow = (libListState.firstVisibleItemIndex - catalogStartIndex).coerceAtLeast(0)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = CinemaTheme.spacing.screenHorizontal),
                            horizontalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.cardGap)
                        ) {
                            rowItems.forEachIndexed { colIdx, item ->
                                val isRightEdge = colIdx == rowItems.lastIndex
                                PosterCard(
                                    item = item,
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(
                                            if (rowIdx == firstVisibleRow && colIdx == 0) {
                                                Modifier.focusRequester(firstVisiblePosterFocus)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .focusProperties {
                                            if (rowIdx == 0) up = controlsFocus
                                            if (isRightEdge && processedCatalog.alphabetBuckets.isNotEmpty()) {
                                                right = alphabetFocus
                                            }
                                        },
                                    onClick = { onOpenItem(item) }
                                )
                            }
                            repeat(6 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        } else {
            item(key = "lib_connect_cta", contentType = "connect_cta") {
                Row(
                    modifier = Modifier
                        .padding(horizontal = CinemaTheme.spacing.screenHorizontal)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CinemaColors.SurfaceDark)
                        .border(1.dp, CinemaColors.Crimson.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(DesignR.string.browse_connect_kicker),
                            color = CinemaColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(DesignR.string.browse_connect_hint),
                            color = CinemaColors.TextMuted,
                            fontSize = 14.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    CinemaPillButton(
                        label = stringResource(DesignR.string.browse_connect_now),
                        primary = true,
                        leadingIcon = Icons.Rounded.PlayArrow,
                        onClick = onOpenPlexConnect
                    )
                }
            }
        }
        }
        if (plexSession.authStatus == PlexAuthStatus.CONNECTED &&
            plexSession.activeServer != null &&
            processedCatalog.alphabetBuckets.isNotEmpty()
        ) {
            VerticalAlphabetRail(
                buckets = processedCatalog.alphabetBuckets,
                activeLetter = activeLetter,
                onJumpToBucket = { bucket ->
                    val targetRowIndex = catalogStartIndex + (bucket.firstItemIndex / 6)
                    libCoroutineScope.launch {
                        libListState.scrollToItem(targetRowIndex)
                    }
                },
                railFocusRequester = alphabetFocus,
                upFocusRequester = controlsFocus,
                modifier = Modifier.padding(top = 64.dp, end = 14.dp, bottom = 24.dp)
            )
        }
    }
}

@Composable
private fun RealPlexSectionCard(
    section: PlexLibrarySection,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, tween(160), label = "libCardScale")
    val typeLabel = when (section.type.lowercase()) {
        "movie" -> stringResource(DesignR.string.library_filter_movies)
        "show" -> stringResource(DesignR.string.library_filter_series)
        "photo" -> stringResource(DesignR.string.library_type_photos)
        else -> section.type.replaceFirstChar { it.uppercase() }
    }

    Column(
        modifier = Modifier
            .width(240.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) CinemaColors.SurfaceElevated else CinemaColors.SurfaceDark)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = typeLabel,
            style = CinemaTheme.typography.meta,
            color = CinemaColors.TextSecondary
        )
        Text(
            text = section.title,
            color = CinemaColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = stringResource(DesignR.string.browse_plex_section, section.id) + (section.language?.let { " · $it" } ?: ""),
            color = CinemaColors.TextMuted,
            fontSize = 12.sp
        )
    }
}

@TvPreview
@Composable
private fun LibraryScreenPreview() {
    PlexCinemaTheme {
        Box(modifier = Modifier.fillMaxSize().background(CinemaColors.Obsidian)) {
            LibraryScreenContent(
                state = HomeUiState(
                    movies = TvPreviewSampleData.movies,
                    series = TvPreviewSampleData.series
                ),
                onOpenItem = {}
            )
            CinematicTopBar(
                destinations = BrowsePreviewNavItems,
                currentRoute = "library",
                onSelectRoute = {},
                solidBackground = true,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}
