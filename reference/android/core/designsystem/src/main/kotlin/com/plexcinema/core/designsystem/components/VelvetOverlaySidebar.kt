package com.plexcinema.core.designsystem.components

import com.plexcinema.core.designsystem.theme.CinemaTheme
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.plexcinema.core.designsystem.theme.CinemaColors
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R
import com.plexcinema.domain.model.LibraryDestination
import com.plexcinema.domain.model.PlexHomeUser
import com.plexcinema.domain.model.PlexLibrarySection
import com.plexcinema.domain.model.SidebarOverlayPolicy
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

// Fokus (TV OS Deck, 2026-12-07): Pille in der Theme-Akzentfarbe (Default weiß) mit dunkler Schrift, wie jeder Button.
private val ApplePillSurface: Color
    @Composable @ReadOnlyComposable get() = DeckButtonColors.Focused
private val ApplePillContent: Color
    @Composable @ReadOnlyComposable get() = DeckButtonColors.OnFocused
// Joe 2026-12-07: the island is frosted glass, not an opaque panel. TV OS Deck: a neutral tint of 30 to 40 % over the
// live blur (was 60 to 70 %, before that 87 to 93 %), so the glass takes the real colours behind it. White text keeps
// its contrast on the dimmed, blurred backdrop.
// The tint hue comes from the theme (`glassTint`): neutral graphite in Default, a cool or warm cast in the presets.
private val AppleGlassTop: Color
    @Composable @ReadOnlyComposable get() = CinemaTheme.colors.glassTint.copy(alpha = 0.30f)
private val AppleGlassMid: Color
    @Composable @ReadOnlyComposable get() = lerp(CinemaTheme.colors.glassTint, Color.Black, 0.35f).copy(alpha = 0.35f)
private val AppleGlassBottom: Color
    @Composable @ReadOnlyComposable get() = lerp(CinemaTheme.colors.glassTint, Color.Black, 0.50f).copy(alpha = 0.40f)

/**
 * Apple-tvOS-inspirierte Floating Navigation Island (UX-007 + Settings Redesign 2.0).
 *
 * Schlanke (256 dp), abgerundete Rauchglas-Fläche mit rahmenlosen Einträgen,
 * weißer Fokus-Pill mit dunklem Text und kompakten, rahmenlosen Icon-Aktionen im Footer.
 */
@Composable
fun VelvetOverlaySidebar(
    open: Boolean,
    /** Seerr off (spec 07 §6.5): no „Entdecken“ entry. */
    showDiscover: Boolean = true,
    currentRoute: String,
    activeLibraryId: String?,
    activeLibraryDestination: LibraryDestination?,
    libraries: List<PlexLibrarySection>,
    onDismiss: () -> Unit,
    onSelectHome: () -> Unit,
    onSelectDiscover: () -> Unit,
    onSelectSearch: () -> Unit,
    onSelectSettings: () -> Unit,
    onSelectProfile: () -> Unit = {},
    onRequestExit: () -> Unit = {},
    onSelectLibrary: (PlexLibrarySection) -> Unit,
    onSelectLibraryDestination: (LibraryDestination) -> Unit,
    initialFocusRequester: FocusRequester,
    activeHomeUser: PlexHomeUser? = null,
    inSettingsMode: Boolean = false,
    inProfileMenuMode: Boolean = false,
    librarySubmenuSection: PlexLibrarySection? = null,
    onCloseLibrarySubmenu: () -> Unit = {},
    onSelectLibrarySubmenuDestination: (PlexLibrarySection, LibraryDestination) -> Unit = { _, dest -> onSelectLibraryDestination(dest) },
    backdrop: @Composable (Modifier, BackdropCaptureGuard) -> Unit = { _, _ -> },
    settingsContent: @Composable () -> Unit = {},
    profileMenuContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var mountOverlay by remember { mutableStateOf(open) }
    var interactive by remember { mutableStateOf(open) }
    val glassAlpha = remember { Animatable(if (open) 1f else 0f) }
    val contentAlpha = remember { Animatable(if (open) 1f else 0f) }
    val foregroundLayer = rememberGraphicsLayer()
    val captureGuard = remember(foregroundLayer) { BackdropCaptureGuard(foregroundLayer) }

    val islandWidth = SidebarOverlayPolicy.ISLAND_WIDTH_DP.dp
    val islandEdgeMargin = SidebarOverlayPolicy.ISLAND_EDGE_MARGIN_DP.dp
    val islandShape = RoundedCornerShape(SidebarOverlayPolicy.ISLAND_CORNER_RADIUS_DP.dp)

    val lastMainNavFocus = remember { FocusRequester() }
    val settingsActionFocus = remember { FocusRequester() }
    val profileActionFocus = remember { FocusRequester() }
    val exitActionFocus = remember { FocusRequester() }
    val libraryItemRequesters = remember(libraries) {
        libraries.associate { it.id to FocusRequester() }
    }
    var wasInSettings by remember { mutableStateOf(false) }
    var wasInProfileMenu by remember { mutableStateOf(false) }
    var lastLibrarySubmenuId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(open) {
        if (open) {
            interactive = false
            mountOverlay = true
            glassAlpha.snapTo(0f)
            contentAlpha.snapTo(0f)
            withFrameNanos { }
            withFrameNanos { }
            glassAlpha.animateTo(1f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
            contentAlpha.animateTo(1f, tween(durationMillis = 140, easing = FastOutSlowInEasing))
            interactive = true
            if (!inSettingsMode && !inProfileMenuMode && librarySubmenuSection == null) {
                runCatching { initialFocusRequester.requestFocus() }
            }
        } else {
            interactive = false
            coroutineScope {
                launch { contentAlpha.animateTo(0f, tween(durationMillis = 90, easing = FastOutSlowInEasing)) }
                launch { glassAlpha.animateTo(0f, tween(durationMillis = 140, easing = FastOutSlowInEasing)) }
            }
            mountOverlay = false
        }
    }

    LaunchedEffect(inSettingsMode) {
        if (wasInSettings && !inSettingsMode && !inProfileMenuMode && librarySubmenuSection == null && open && interactive) {
            withFrameNanos { }
            runCatching { settingsActionFocus.requestFocus() }
        }
        wasInSettings = inSettingsMode
    }

    LaunchedEffect(inProfileMenuMode) {
        if (wasInProfileMenu && !inProfileMenuMode && !inSettingsMode && librarySubmenuSection == null && open && interactive) {
            withFrameNanos { }
            runCatching { profileActionFocus.requestFocus() }
        }
        wasInProfileMenu = inProfileMenuMode
    }

    LaunchedEffect(librarySubmenuSection?.id) {
        val currentId = librarySubmenuSection?.id
        if (currentId != null) {
            lastLibrarySubmenuId = currentId
        } else if (lastLibrarySubmenuId != null && !inSettingsMode && !inProfileMenuMode && open && interactive) {
            withFrameNanos { }
            val target = libraryItemRequesters[lastLibrarySubmenuId]
            if (target != null) {
                runCatching { target.requestFocus() }
            } else {
                runCatching { initialFocusRequester.requestFocus() }
            }
        }
    }

    if (!mountOverlay) return

    val active = libraries.firstOrNull { it.id == activeLibraryId }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.24f * glassAlpha.value))
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(
                    start = islandEdgeMargin,
                    top = islandEdgeMargin,
                    bottom = islandEdgeMargin
                )
                .width(islandWidth)
                .graphicsLayer {
                    val alphaNow = glassAlpha.value
                    alpha = alphaNow
                    val scale = 0.975f + 0.025f * alphaNow
                    scaleX = scale
                    scaleY = scale
                    translationX = -10f * (1f - alphaNow)
                }
                .shadow(
                    elevation = 22.dp,
                    shape = islandShape,
                    ambientColor = Color.Black.copy(alpha = 0.50f),
                    spotColor = Color.Black.copy(alpha = 0.65f)
                )
                .clip(islandShape)
        ) {
            backdrop(
                Modifier
                    .fillMaxSize()
                    .clip(islandShape),
                captureGuard
            )
            // Everything above the blur draws into one layer the capture guard can hide.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        foregroundLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(foregroundLayer)
                    }
            ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(AppleGlassTop, AppleGlassMid, AppleGlassBottom)
                        )
                    )
                    .border(0.6.dp, Color.White.copy(alpha = 0.12f), islandShape)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = contentAlpha.value }
                    .focusProperties { canFocus = interactive }
            ) {
                val panelMode = when {
                    inSettingsMode -> 1
                    inProfileMenuMode -> 2
                    librarySubmenuSection != null -> 3
                    else -> 0
                }
                Crossfade(
                    targetState = panelMode,
                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                    label = "islandModeCrossfade"
                ) { mode ->
                    if (mode == 1) {
                        settingsContent()
                    } else if (mode == 2) {
                        profileMenuContent()
                    } else if (mode == 3 && librarySubmenuSection != null) {
                        LibrarySidebarSubmenuContent(
                            section = librarySubmenuSection,
                            activeDestination = if (activeLibraryId == librarySubmenuSection.id) {
                                activeLibraryDestination
                            } else {
                                null
                            },
                            interactive = interactive,
                            onBack = onCloseLibrarySubmenu,
                            onRight = onDismiss,
                            onSelectDestination = { dest ->
                                onSelectLibrarySubmenuDestination(librarySubmenuSection, dest)
                            }
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 20.dp)
                        ) {
                            PlexflixWordmarkLogo(
                                modifier = Modifier
                                    .height(15.dp)
                                    .padding(start = 10.dp)
                            )
                            Spacer(modifier = Modifier.height(18.dp))

                            SidebarPillColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                spacing = 2.dp
                            ) { pill ->
                                val discoverIsActive = showDiscover && currentRoute == "discover"
                                SidebarItem(
                                    label = stringResource(R.string.nav_home),
                                    icon = Icons.Rounded.Home,
                                    selected = currentRoute == "home",
                                    pill = pill,
                                    requester = if (!discoverIsActive) initialFocusRequester else null,
                                    onRight = onDismiss,
                                    onClick = onSelectHome
                                )
                                if (showDiscover) SidebarItem(
                                    label = stringResource(R.string.nav_discover),
                                    icon = Icons.Rounded.Explore,
                                    selected = discoverIsActive,
                                    pill = pill,
                                    requester = if (discoverIsActive) initialFocusRequester else null,
                                    onRight = onDismiss,
                                    onClick = onSelectDiscover
                                )
                                val searchIsLastMain = libraries.isEmpty()
                                SidebarItem(
                                    label = stringResource(R.string.nav_search),
                                    icon = Icons.Rounded.Search,
                                    selected = currentRoute == "search",
                                    pill = pill,
                                    requester = if (searchIsLastMain) lastMainNavFocus else null,
                                    downFocusRequester = if (searchIsLastMain) settingsActionFocus else null,
                                    onRight = onDismiss,
                                    onClick = onSelectSearch
                                )
                                if (libraries.isNotEmpty()) {
                                    SidebarLabel(stringResource(R.string.nav_libraries))
                                    libraries.forEachIndexed { index, library ->
                                        val isLastLib = index == libraries.lastIndex
                                        val libReq = libraryItemRequesters[library.id]
                                        SidebarItem(
                                            label = library.title,
                                            icon = iconFor(library),
                                            selected = activeLibraryId == library.id,
                                            showChevron = true,
                                            pill = pill,
                                            requester = if (isLastLib) lastMainNavFocus else libReq,
                                            secondaryRequester = if (isLastLib) libReq else null,
                                            downFocusRequester = if (isLastLib) settingsActionFocus else null,
                                            onRight = onDismiss,
                                            onClick = { onSelectLibrary(library) }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SidebarBottomIconButton(
                                    contentDescription = stringResource(R.string.nav_settings),
                                    icon = Icons.Rounded.Settings,
                                    selected = inSettingsMode,
                                    modifier = Modifier
                                        .focusRequester(settingsActionFocus)
                                        .focusProperties {
                                            up = lastMainNavFocus
                                            right = profileActionFocus
                                            left = settingsActionFocus
                                            down = settingsActionFocus
                                        },
                                    onRight = null,
                                    onClick = onSelectSettings
                                )
                                SidebarBottomProfileButton(
                                    user = activeHomeUser,
                                    selected = inProfileMenuMode,
                                    modifier = Modifier
                                        .focusRequester(profileActionFocus)
                                        .focusProperties {
                                            up = lastMainNavFocus
                                            left = settingsActionFocus
                                            right = exitActionFocus
                                            down = profileActionFocus
                                        },
                                    onClick = onSelectProfile
                                )
                                SidebarBottomIconButton(
                                    contentDescription = stringResource(R.string.nav_exit),
                                    icon = Icons.Rounded.PowerSettingsNew,
                                    selected = false,
                                    modifier = Modifier
                                        .focusRequester(exitActionFocus)
                                        .focusProperties {
                                            up = lastMainNavFocus
                                            left = profileActionFocus
                                            down = exitActionFocus
                                        },
                                    onRight = onDismiss,
                                    onClick = onRequestExit
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

/** Sliding focus pill of the sidebar lists: one pill moves between the items instead of each item lighting up. */
internal object SidebarPillMotion {
    const val SLIDE_MS = 220
    const val FADE_MS = 120
    const val COLOR_MS = 160
    val SlideEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val ItemHeight = 40.dp
}

/** Which item of a list holds the pill and where it sits (px, relative to the list). */
@Stable
internal class SidebarPillState {
    var owner by mutableStateOf<String?>(null)
        private set
    var targetY by mutableStateOf<Float?>(null)
        private set

    fun focus(key: String, top: Float) {
        owner = key
        targetY = top
    }

    /** Only the current owner may hide the pill; a later focus of another item already took it over. */
    fun release(key: String) {
        if (owner == key) owner = null
    }

    val visible: Boolean get() = owner != null
}

@Composable
private fun SidebarPillColumn(
    modifier: Modifier = Modifier,
    spacing: androidx.compose.ui.unit.Dp,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.(SidebarPillState) -> Unit
) {
    val pill = remember { SidebarPillState() }
    val y = remember { Animatable(0f) }
    val alpha by animateFloatAsState(
        if (pill.visible) 1f else 0f,
        tween(SidebarPillMotion.FADE_MS, easing = FastOutSlowInEasing),
        label = "sidebarPillAlpha"
    )
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(pill.targetY, pill.visible) {
        val target = pill.targetY ?: return@LaunchedEffect
        if (!pill.visible) return@LaunchedEffect
        if (!shown) {
            // Focus enters the list: the pill appears in place, it only slides between items.
            y.snapTo(target)
            shown = true
        } else {
            y.animateTo(target, tween(SidebarPillMotion.SLIDE_MS, easing = SidebarPillMotion.SlideEasing))
        }
    }
    LaunchedEffect(pill.visible) {
        if (!pill.visible) shown = false
    }
    val shape = RoundedCornerShape(12.dp)
    Box(modifier) {
        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(0, y.value.toInt()) }
                .fillMaxWidth()
                .height(SidebarPillMotion.ItemHeight)
                .graphicsLayer { this.alpha = alpha }
                .clip(shape)
                .background(ApplePillSurface)
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) { content(pill) }
    }
}

/** Joe 2026-12-07: „Alle Filme“ / „Alle Serien“ instead of „Durchsuchen“, by the library type. */
fun libraryBrowseLabelRes(type: String): Int = when (type.lowercase()) {
    "movie" -> R.string.nav_library_all_movies
    "show" -> R.string.nav_library_all_series
    else -> R.string.nav_library_browse
}

@Composable
private fun SidebarLabel(text: String) = Text(
    text = text,
    color = Color.White.copy(alpha = 0.45f),
    fontSize = 11.5.sp,
    fontWeight = FontWeight.Medium,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.padding(start = 10.dp, top = 16.dp, bottom = 6.dp)
)

@Composable
private fun SidebarItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    showChevron: Boolean = false,
    pill: SidebarPillState? = null,
    requester: FocusRequester?,
    secondaryRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onRight: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var itemTop by remember { mutableStateOf(0f) }
    val shape = RoundedCornerShape(12.dp)
    // With a shared pill the item draws no focus surface of its own; the pill slides to it.
    val ownPill = pill == null && focused
    val background = if (ownPill) ApplePillSurface else Color.Transparent
    val colorSpec = tween<Color>(SidebarPillMotion.COLOR_MS, easing = FastOutSlowInEasing)
    val textColor by animateColorAsState(
        when {
            focused -> ApplePillContent
            selected -> Color.White
            else -> Color.White.copy(alpha = 0.80f)
        },
        colorSpec,
        label = "sidebarItemText"
    )
    val iconCircleBg by animateColorAsState(
        when {
            focused -> Color.Black.copy(alpha = 0.08f)
            selected -> Color.White.copy(alpha = 0.16f)
            else -> Color.White.copy(alpha = 0.09f)
        },
        colorSpec,
        label = "sidebarItemIconBg"
    )
    val iconTint by animateColorAsState(
        when {
            focused -> ApplePillContent
            selected -> Color.White
            else -> Color.White.copy(alpha = 0.85f)
        },
        colorSpec,
        label = "sidebarItemIcon"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .then(if (secondaryRequester != null) Modifier.focusRequester(secondaryRequester) else Modifier)
            .then(if (downFocusRequester != null) Modifier.focusProperties { down = downFocusRequester } else Modifier)
            .then(if (pill != null) Modifier.onGloballyPositioned { itemTop = it.positionInParent().y } else Modifier)
            .clip(shape)
            .background(background)
            .onFocusChanged {
                focused = it.isFocused
                if (pill != null) {
                    if (it.isFocused) pill.focus(label, itemTop) else pill.release(label)
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                    onRight()
                    true
                } else if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                    true
                } else {
                    false
                }
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(iconCircleBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                style = TextStyle(shadow = glassLabelShadow(onPill = focused)),
                color = textColor,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium, // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (showChevron) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = if (focused) ApplePillContent.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.34f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * Mediatheken-Untermenü direkt in der schmalen Apple-tvOS-Sidebar (Startseite, Durchsuchen, Sammlungen).
 * Ein BACK-Klick auf einer Mediathekenseite öffnet genau dieses Untermenü mit Fokus auf dem aktiven Eintrag.
 */
@Composable
private fun LibrarySidebarSubmenuContent(
    section: PlexLibrarySection,
    activeDestination: LibraryDestination?,
    interactive: Boolean,
    onBack: () -> Unit,
    onRight: () -> Unit,
    onSelectDestination: (LibraryDestination) -> Unit
) {
    val homeFocus = remember { FocusRequester() }
    val browseFocus = remember { FocusRequester() }
    val collectionsFocus = remember { FocusRequester() }

    LaunchedEffect(section.id, activeDestination, interactive) {
        if (interactive) {
            withFrameNanos { }
            val target = when (activeDestination) {
                // Joe 2026-12-07: opening the submenu lands on „Home“; a BACK from a library page keeps its entry.
                LibraryDestination.BROWSE -> browseFocus
                LibraryDestination.COLLECTIONS -> collectionsFocus
                else -> homeFocus
            }
            runCatching { target.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        var backFocused by remember { mutableStateOf(false) }
        val backShape = RoundedCornerShape(10.dp)
        Row(
            modifier = Modifier
                .clip(backShape)
                .background(if (backFocused) ApplePillSurface else Color.Transparent)
                .onFocusChanged { backFocused = it.isFocused }
                .focusable()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBack
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowBack,
                contentDescription = null,
                tint = if (backFocused) ApplePillContent else Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = stringResource(R.string.action_back),
                style = TextStyle(shadow = glassLabelShadow(onPill = backFocused)),
                color = if (backFocused) ApplePillContent else Color.White.copy(alpha = 0.55f),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium // one weight in every state: Manrope runs wider when bolder, so the label would jump on focus
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = section.title,
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.3).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        SidebarPillColumn(spacing = 4.dp) { pill ->
        SidebarItem(
            label = stringResource(R.string.nav_library_home),
            icon = Icons.Rounded.Home,
            selected = activeDestination == LibraryDestination.HOME,
            pill = pill,
            requester = homeFocus,
            onRight = onRight,
            onClick = { onSelectDestination(LibraryDestination.HOME) }
        )
        SidebarItem(
            label = stringResource(libraryBrowseLabelRes(section.type)),
            icon = Icons.Rounded.VideoLibrary,
            selected = activeDestination == LibraryDestination.BROWSE,
            pill = pill,
            requester = browseFocus,
            onRight = onRight,
            onClick = { onSelectDestination(LibraryDestination.BROWSE) }
        )
        SidebarItem(
            label = stringResource(R.string.nav_library_collections),
            icon = Icons.Rounded.CollectionsBookmark,
            selected = activeDestination == LibraryDestination.COLLECTIONS,
            pill = pill,
            requester = collectionsFocus,
            onRight = onRight,
            onClick = { onSelectDestination(LibraryDestination.COLLECTIONS) }
        )
        }
    }
}

/**
 * Rahmenloser, beschriftungsloser Icon-Button im Sidebar-Footer (Einstellungen & Verlassen).
 * Unfokussiert komplett frei von Rahmen/Kästen; fokussiert als weiße Apple-Pill.
 */
@Composable
private fun SidebarBottomIconButton(
    contentDescription: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onRight: (() -> Unit)?,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> ApplePillSurface
        selected -> Color.White.copy(alpha = 0.14f)
        else -> Color.Transparent
    }
    val tint = when {
        focused -> ApplePillContent
        selected -> Color.White
        else -> Color.White.copy(alpha = 0.62f)
    }

    Box(
        modifier = modifier
            .size(38.dp)
            // Fuß (§4): rahmenlos, Fokus als Crimson-Kreis, kein Schatten
            .clip(CircleShape)
            .background(background)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight && onRight != null) {
                    onRight()
                    true
                } else {
                    false
                }
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Runder Benutzerprofil-Button im Sidebar-Footer (zwischen Einstellungen & Verlassen).
 * Zeigt das runde Benutzerbild oder einen Initialen-Avatar ohne zusätzliche Textzeile.
 */
@Composable
private fun SidebarBottomProfileButton(
    user: PlexHomeUser?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(38.dp)
            .then(
                if (focused) {
                    Modifier.shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.45f))
                } else {
                    Modifier
                }
            )
            .clip(CircleShape)
            .then(
                when {
                    focused -> Modifier.border(2.2.dp, ApplePillSurface, CircleShape)
                    selected -> Modifier.border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                    else -> Modifier
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(if (focused) 2.dp else 1.dp),
        contentAlignment = Alignment.Center
    ) {
        PlexUserAvatar(
            thumbUrl = user?.thumbUrl,
            initials = user?.initials ?: "P",
            contentDescription = user?.displayName ?: stringResource(R.string.home_user_menu_title),
            size = 34.dp,
            fontSize = 12.sp
        )
    }
}

private fun iconFor(section: PlexLibrarySection): ImageVector = when (section.type.lowercase()) {
    "movie" -> Icons.Rounded.Movie
    "show" -> Icons.Rounded.Tv
    else -> Icons.Rounded.VideoLibrary
}
