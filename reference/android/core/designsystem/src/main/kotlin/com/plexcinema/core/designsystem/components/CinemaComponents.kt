package com.plexcinema.core.designsystem.components

import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.AvailabilityStatus
import androidx.compose.ui.platform.LocalConfiguration
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.resumeLine
import com.plexcinema.core.designsystem.theme.CinemaTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class NavDestinationItem(
    val route: String,
    val label: String
)

/**
 * Offizielle Plexflix-Wortmarke (freigestelltes RGBA-PNG).
 */
@Composable
fun PlexflixWordmarkLogo(
    modifier: Modifier = Modifier,
    contentDescription: String? = "Plexflix"
) {
    Image(
        painter = painterResource(id = R.drawable.logo_plexflix_wordmark),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier
    )
}

/**
 * Kleines Plexflix-P-Monogramm für Akzente, Kicker und kompakte Darstellungen.
 */
@Composable
fun PlexflixBrandMark(
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    Image(
        painter = painterResource(id = R.drawable.logo_plexflix_mark),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier
    )
}

/**
 * Schwebende, rahmenlose Top-Navigation für die Cinematic Gallery (kein umrandetes Button-Chrome).
 */
@Composable
fun CinematicTopBar(
    destinations: List<NavDestinationItem>,
    currentRoute: String,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier,
    solidBackground: Boolean = false,
    downFocusRequester: FocusRequester? = null
) {
    val clockLabel = remember {
        SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date())
    }
    val topBarAlpha by animateFloatAsState(
        targetValue = if (solidBackground) 0.96f else 0.72f,
        animationSpec = tween(200),
        label = "topBarAlpha"
    )
    val midBarAlpha by animateFloatAsState(
        targetValue = if (solidBackground) 0.92f else 0.28f,
        animationSpec = tween(200),
        label = "midBarAlpha"
    )

    val obsidian = CinemaColors.Obsidian
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .drawWithCache {
                val scrim = Brush.verticalGradient(
                    0.0f to obsidian.copy(alpha = topBarAlpha),
                    0.65f to obsidian.copy(alpha = midBarAlpha),
                    1.0f to if (solidBackground) obsidian.copy(alpha = 0.80f) else Color.Transparent
                )
                onDrawBehind { drawRect(scrim) }
            }
            .padding(horizontal = CinemaTheme.spacing.screenHorizontal),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlexflixWordmarkLogo(
            modifier = Modifier.height(21.dp)
        )

        Row(
            modifier = Modifier.focusProperties {
                if (downFocusRequester != null) {
                    down = downFocusRequester
                }
            },
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { dest ->
                TopNavTextItem(
                    label = dest.label,
                    selected = currentRoute == dest.route,
                    onClick = { onSelectRoute(dest.route) }
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "4K MAX",
                color = CinemaColors.TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            Text(
                text = "·",
                color = CinemaColors.TextSubtle,
                fontSize = 10.sp
            )
            Text(
                text = clockLabel,
                color = CinemaColors.TextPrimary.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun TopNavTextItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(150), label = "navScale")
    val textColor by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            selected -> CinemaColors.TextPrimary
            else -> CinemaColors.TextMuted
        },
        animationSpec = tween(150),
        label = "navText"
    )
    val pillBg by animateColorAsState(
        targetValue = if (focused) Color.White.copy(alpha = 0.14f) else Color.Transparent,
        animationSpec = tween(150),
        label = "navPill"
    )

    Column(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(999.dp))
            .background(pillBg)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .width(if (selected || focused) 22.dp else 0.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    when {
                        focused -> Color.White
                        selected -> CinemaColors.Crimson
                        else -> Color.Transparent
                    }
                )
        )
    }
}

/**
 * Pill-Button für primäre und sekundäre CTAs im Hero- und Detailbereich.
 * Nutzt `graphicsLayer` für ruckelfreie 60-fps-Fokusskalierung ohne Layout-Verschiebung.
 */
@Composable
fun CinemaPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    trailingIconTint: Color = Color.White,
    trailingIconSize: Dp = 16.dp,
    onLongPress: (() -> Unit)? = null,
    /** false: greyed out, still focusable (the page keeps its focus target), OK does nothing. */
    enabled: Boolean = true,
    /** 0..1: a [ProgressRing] replaces [leadingIcon] (resume on the detail page). */
    leadingProgress: Float? = null,
    /** Quieter addition after the label in parentheses, e.g. the remaining time „noch 45 Min“. */
    secondaryLabel: String? = null
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.02f else 1f,
        animationSpec = tween(180),
        label = "pillScale"
    )
    // TV OS Deck: graphite at rest, white in focus (DeckButtonColors).
    val bgColor by animateColorAsState(
        targetValue = DeckButtonColors.fill(focused, primary, enabled),
        animationSpec = tween(180),
        label = "pillBg"
    )
    val borderColor by animateColorAsState(
        targetValue = DeckButtonColors.border(focused, enabled),
        animationSpec = tween(180),
        label = "pillBorder"
    )
    val focusRingColor = CinemaColors.FocusRing
    val ringColor by animateColorAsState(
        targetValue = if (focused) focusRingColor else focusRingColor.copy(alpha = 0f),
        animationSpec = tween(180),
        label = "pillRing"
    )
    val contentColor by animateColorAsState(
        targetValue = DeckButtonColors.content(focused, enabled),
        animationSpec = tween(180),
        label = "pillContent"
    )

    Row(
        modifier = modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .height(40.dp)
            .focusRing(visible = true, color = ringColor, shape = CircleShape)
            .clip(CircleShape)
            .background(bgColor)
            .border(BorderStroke(1.dp, borderColor), CircleShape)
            .tvLongPressAction(
                onClick = { if (enabled) onClick() },
                onLongPress = if (enabled) onLongPress else null,
                onFocusStateChanged = { focused = it }
            )
            .padding(horizontal = 18.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f },
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingProgress != null) {
            ProgressRing(fraction = leadingProgress, color = contentColor)
        } else if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = if (secondaryLabel == null) AnnotatedString(label) else buildAnnotatedString {
                append(label)
                append(' ')
                // Quieter than the label: lighter weight, lower contrast; proportional figures (tabular ones gape at „1“ and „:“).
                withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = contentColor.copy(alpha = contentColor.alpha * .72f))) {
                    append("($secondaryLabel)")
                }
            },
            style = CinemaTheme.typography.button,
            color = contentColor,
            maxLines = 1
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                // A white trailing icon follows the label; a coloured one (status) keeps its colour.
                tint = if (trailingIconTint == Color.White) contentColor else trailingIconTint,
                modifier = Modifier.size(trailingIconSize)
            )
        }
    }
}

@Composable
fun CinemaFocusButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    leadingIcon: ImageVector? = null
) {
    CinemaPillButton(
        label = label,
        onClick = onClick,
        modifier = modifier,
        primary = primary,
        leadingIcon = leadingIcon
    )
}

@Composable
fun CinemaIconPillButton(
    icon: ImageVector,
    contentDescription: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, tween(160), label = "iconPillScale")
    val borderColor by animateColorAsState(
        targetValue = when {
            focused -> Color.Transparent
            active -> CinemaColors.Amber.copy(alpha = 0.85f)
            else -> DeckButtonColors.Hairline
        },
        animationSpec = tween(160),
        label = "iconPillBorder"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(36.dp)
            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = CircleShape)
            .clip(CircleShape)
            .background(DeckButtonColors.fill(focused, primary = false))
            .border(BorderStroke(1.dp, borderColor), CircleShape)
            .onFocusChanged { focused = it.isFocused }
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
            tint = when {
                focused -> DeckButtonColors.OnFocused
                active -> CinemaColors.Amber
                else -> DeckButtonColors.OnRest
            },
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Vollflächiger Hero ohne rechteckigen Kasten mit dualer Vignette ins OLED-Schwarz.
 */
@Composable
fun CinematicHero(
    item: MediaItem,
    kicker: String = "AUSGEWÄHLTES KINO",
    primaryCtaLabel: String = "Fortsetzen",
    onPlayClick: () -> Unit,
    onDetailsClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentStartPadding: androidx.compose.ui.unit.Dp = CinemaTheme.spacing.screenHorizontal,
    onTopCtaFocused: () -> Unit = {},
    primaryFocusModifier: Modifier = Modifier
) {
    val backdropRes = remember(item.backdropKey) { resolveBackdropRes(item.backdropKey) }
    var bookmarked by remember(item.id) { mutableStateOf(false) }
    val runtimeLabel = item.runtimeMinutes?.let { stringResource(R.string.player_minutes, it) }
    val metadataLine = remember(item.id, runtimeLabel) {
        buildList {
            item.year?.let { add(it.toString()) }
            runtimeLabel?.let { add(it) }
            item.genre?.let { add(it) }
            addAll(item.badges)
        }.joinToString(" · ")
    }

    val obsidian = CinemaColors.Obsidian
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(276.dp)
            .background(obsidian)
    ) {
        CinemaArtworkImage(
            url = item.backdropUrl,
            fallbackKey = item.backdropKey,
            isBackdrop = true,
            contentDescription = item.title,
            accentColorHex = item.accentColorHex,
            alignment = Alignment.CenterEnd,
            modifier = Modifier.fillMaxSize()
        )

        // Duale OLED-Vignette: links-nach-rechts + unten-nach-oben
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val leftScrim = Brush.horizontalGradient(
                        0.0f to obsidian.copy(alpha = 0.96f),
                        0.32f to obsidian.copy(alpha = 0.82f),
                        0.58f to obsidian.copy(alpha = 0.30f),
                        0.88f to Color.Transparent
                    )
                    val verticalScrim = Brush.verticalGradient(
                        0.0f to obsidian.copy(alpha = 0.42f),
                        0.28f to Color.Transparent,
                        0.68f to obsidian.copy(alpha = 0.56f),
                        1.0f to obsidian
                    )
                    onDrawBehind {
                        drawRect(leftScrim)
                        drawRect(verticalScrim)
                    }
                }
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.60f)
                .padding(start = contentStartPadding, top = 62.dp, bottom = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                PlexflixBrandMark(modifier = Modifier.height(13.dp))
                Text(
                    text = kicker,
                    color = CinemaColors.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = item.title,
                color = CinemaColors.TextPrimary,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (metadataLine.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metadataLine,
                    color = CinemaColors.TextPrimary.copy(alpha = 0.88f),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = item.overview,
                color = CinemaColors.TextMuted,
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.onFocusChanged { if (it.hasFocus) onTopCtaFocused() },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CinemaPillButton(
                    label = primaryCtaLabel,
                    primary = true,
                    leadingIcon = Icons.Rounded.PlayArrow,
                    onClick = onPlayClick,
                    modifier = primaryFocusModifier
                )
                CinemaPillButton(
                    label = "Details",
                    primary = false,
                    onClick = onDetailsClick
                )
                CinemaIconPillButton(
                    icon = if (bookmarked) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = "Merkliste",
                    active = bookmarked,
                    onClick = { bookmarked = !bookmarked }
                )
            }
        }
    }
}

@Composable
fun ContinueWatchingRow(
    title: String,
    items: List<MediaItem>,
    onItemClick: (MediaItem) -> Unit,
    startPadding: androidx.compose.ui.unit.Dp = CinemaTheme.spacing.screenHorizontal
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = title, startPadding = startPadding)
        LazyRow(
            contentPadding = PaddingValues(start = startPadding, end = CinemaTheme.spacing.screenHorizontal, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.cardGap)
        ) {
            items(
                items = items,
                key = { it.id },
                contentType = { "cw_card" }
            ) { item ->
                ContinueWatchingCard(item = item, onClick = { onItemClick(item) })
            }
        }
    }
}

/**
 * Verbindliche Geometrie-Konstanten für Poster- und Medienkarten (Discover UX Hardening, Phase 3):
 * Fokussierte und unfokussierte Karten behalten exakt identische Layout- und Render-Abmessungen,
 * sodass benachbarte Cover beim Navigieren niemals springen oder überlappt werden.
 */
object CinemaPosterGeometry {
    const val UNFOCUSED_SCALE: Float = 1.0f
    const val FOCUSED_SCALE: Float = 1.0f
    /** E5 (OE-07): poster in rows 122 × 183 dp. */
    val POSTER_CARD_WIDTH: Dp = 122.dp
    const val POSTER_ASPECT_RATIO: Float = 2f / 3f
    /** OE-08: Weiterschauen 207 × 116 dp, also the wide „Kürzlich hinzugefügt“ cards on Home. */
    val CONTINUE_WATCHING_CARD_WIDTH: Dp = 207.dp
    const val CONTINUE_WATCHING_ASPECT_RATIO: Float = 16f / 9f
    /** OE-08: the library grid has six columns; the column width follows from the grid (about 132 dp at 960 dp). */
    const val LIBRARY_GRID_COLUMNS: Int = 6

    /**
     * B2 (UX-014): fully visible cards of a row that starts at [edge]; the next card is cut (DS §2 „Anschnitt“).
     * Fixed widths per card type replace the former screen-derived widths (`fourColWidth`, `sixColWidth`).
     */
    fun fullyVisibleCards(viewport: Dp, edge: Dp, cardWidth: Dp, gap: Dp): Int =
        ((viewport - edge + gap) / (cardWidth + gap)).toInt()

    /** Column width of a fixed-column grid with [gap] between columns. */
    fun columnWidth(available: Dp, columns: Int, gap: Dp): Dp = (available - gap * (columns - 1)) / columns
}

@Composable
fun ContinueWatchingCard(
    item: MediaItem,
    onClick: () -> Unit
) {
    val obsidian = CinemaColors.Obsidian
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        if (focused) CinemaColors.FocusRing else CinemaColors.FocusRing.copy(alpha = 0f),
        tween(160),
        label = "cwBorder"
    )
    val runtimeLabel = item.runtimeMinutes?.let { stringResource(R.string.player_minutes, it) }
    // HOME-004: the configuration carries the app language, so a switch rebuilds the line.
    val subline = remember(item, LocalConfiguration.current) { item.resumeLine() } ?: runtimeLabel ?: ""

    Column(
        modifier = Modifier
            .width(CinemaPosterGeometry.CONTINUE_WATCHING_CARD_WIDTH)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(CinemaPosterGeometry.CONTINUE_WATCHING_ASPECT_RATIO)
                .focusRing(visible = true, color = borderColor, shape = RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
                .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)), RoundedCornerShape(8.dp))
        ) {
            CinemaArtworkImage(
                url = com.plexcinema.domain.artwork.CardArtworkUrl.forLandscapeCard(item.backdropUrl) ?: item.posterUrl,
                fallbackKey = item.backdropKey,
                isBackdrop = true,
                contentDescription = item.title,
                accentColorHex = item.accentColorHex,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val bottomFade = Brush.verticalGradient(
                            0.55f to Color.Transparent,
                            1.0f to obsidian.copy(alpha = 0.72f)
                        )
                        onDrawBehind { drawRect(bottomFade) }
                    }
            )

            if (item.progressPercent > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.20f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((item.progressPercent / 100f).coerceIn(0.05f, 1f))
                            .height(3.dp)
                            .background(CinemaColors.CrimsonBright)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.title,
            color = if (focused) Color.White else CinemaColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subline.isNotEmpty()) {
            Text(
                text = subline,
                color = CinemaColors.TextMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CinemaMediaRow(
    title: String,
    items: List<MediaItem>,
    onItemClick: (MediaItem) -> Unit,
    landscape: Boolean = false,
    showAvailability: Boolean = false,
    firstItemFocusRequester: FocusRequester? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    restoreItemIndex: Int? = null,
    restoreItemFocusRequester: FocusRequester? = null,
    onItemLongPress: ((MediaItem) -> Unit)? = null,
    startPadding: androidx.compose.ui.unit.Dp = CinemaTheme.spacing.screenHorizontal,
    cardWidth: androidx.compose.ui.unit.Dp = CinemaPosterGeometry.POSTER_CARD_WIDTH,
    /** Called when a poster gains focus (M5 P4 search focus panel); focus alone never triggers an action. */
    onItemFocused: ((MediaItem) -> Unit)? = null
) {
    if (landscape) {
        ContinueWatchingRow(title = title, items = items, onItemClick = onItemClick)
    } else {
        PosterMediaRow(
            title = title,
            items = items,
            onItemClick = onItemClick,
            showAvailability = showAvailability,
            firstItemFocusRequester = firstItemFocusRequester,
            listState = listState,
            restoreItemIndex = restoreItemIndex,
            restoreItemFocusRequester = restoreItemFocusRequester,
            onItemLongPress = onItemLongPress,
            startPadding = startPadding,
            cardWidth = cardWidth,
            onItemFocused = onItemFocused
        )
    }
}

@Composable
fun PosterMediaRow(
    title: String,
    items: List<MediaItem>,
    onItemClick: (MediaItem) -> Unit,
    showAvailability: Boolean = false,
    startPadding: androidx.compose.ui.unit.Dp = CinemaTheme.spacing.screenHorizontal,
    firstItemFocusRequester: FocusRequester? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    restoreItemIndex: Int? = null,
    restoreItemFocusRequester: FocusRequester? = null,
    onItemLongPress: ((MediaItem) -> Unit)? = null,
    cardWidth: androidx.compose.ui.unit.Dp = CinemaPosterGeometry.POSTER_CARD_WIDTH,
    onItemFocused: ((MediaItem) -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = title, startPadding = startPadding)
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(start = startPadding, end = CinemaTheme.spacing.screenHorizontal, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(
                items = items,
                key = { _, it -> it.id },
                contentType = { _, _ -> "poster_card" }
            ) { index, item ->
                PosterCard(
                    item = item,
                    showAvailability = showAvailability,
                    width = cardWidth,
                    modifier = Modifier
                        .then(if (index == 0 && firstItemFocusRequester != null) Modifier.focusRequester(firstItemFocusRequester) else Modifier)
                        .then(if (restoreItemIndex == index && restoreItemFocusRequester != null) Modifier.focusRequester(restoreItemFocusRequester) else Modifier)
                        .then(if (onItemFocused != null) Modifier.onFocusChanged { if (it.hasFocus) onItemFocused(item) } else Modifier),
                    onClick = { onItemClick(item) },
                    onLongPress = onItemLongPress?.let { cb -> { cb(item) } }
                )
            }
        }
    }
}

@Composable
fun PosterCard(
    item: MediaItem,
    showAvailability: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    width: androidx.compose.ui.unit.Dp = CinemaPosterGeometry.POSTER_CARD_WIDTH
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        if (focused) CinemaColors.FocusRing else CinemaColors.FocusRing.copy(alpha = 0f),
        tween(160),
        label = "posterBorder"
    )

    Column(
        modifier = modifier
            .width(width)
            .tvLongPressAction(
                onClick = onClick,
                onLongPress = onLongPress,
                onFocusStateChanged = { focused = it }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(CinemaPosterGeometry.POSTER_ASPECT_RATIO)
                .focusRing(visible = true, color = borderColor, shape = RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
                .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)), RoundedCornerShape(8.dp))
        ) {
            CinemaArtworkImage(
                url = item.posterUrl ?: item.backdropUrl,
                fallbackKey = item.posterKey,
                isBackdrop = false,
                contentDescription = item.title,
                accentColorHex = item.accentColorHex,
                modifier = Modifier.fillMaxSize()
            )
            if (focused) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.05f))
                )
            }

            // M5 S4: the round Requests badge replaces the former text chip (showAvailability has no effect).
            VelvetSeenIndicatorOverlay(item = item)
            DuplicateResolutionBadge(item)
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.title,
            color = if (focused) Color.White else CinemaColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        // M5 P4: Requests titles show „year · status word“ (from M always, on S in focus).
        val sub = posterCaptionText(item, width, focused)
        if (sub != null) {
            Text(
                text = sub,
                color = CinemaColors.TextMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Redaktionelle nummerierte Reihe aus Variante C als gezielter Editorial-Akzent.
 */
@Composable
fun CuratedNumberedRow(
    title: String,
    items: List<MediaItem>,
    onItemClick: (MediaItem) -> Unit,
    startPadding: androidx.compose.ui.unit.Dp = CinemaTheme.spacing.screenHorizontal
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = title, accentLabel = "EDITION", showBrandMark = true, startPadding = startPadding)
        LazyRow(
            contentPadding = PaddingValues(start = startPadding, end = CinemaTheme.spacing.screenHorizontal, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            itemsIndexed(
                items = items,
                key = { _, item -> "cur_${item.id}" },
                contentType = { _, _ -> "curated_card" }
            ) { index, item ->
                CuratedNumberedCard(
                    rank = index + 1,
                    item = item,
                    onClick = { onItemClick(item) }
                )
            }
        }
    }
}

@Composable
private fun CuratedNumberedCard(
    rank: Int,
    item: MediaItem,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        if (focused) CinemaColors.FocusRing else CinemaColors.FocusRing.copy(alpha = 0f),
        tween(160),
        label = "curatedBorder"
    )
    val rankLabel = remember(rank) { rank.toString().padStart(2, '0') }

    Row(
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = rankLabel,
            color = if (focused) CinemaColors.CrimsonBright else CinemaColors.Amber.copy(alpha = 0.85f),
            fontSize = 34.sp,
            fontWeight = FontWeight.Black,
            lineHeight = 34.sp
        )
        Column(modifier = Modifier.width(120.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .focusRing(visible = true, color = borderColor, shape = RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)), RoundedCornerShape(8.dp))
            ) {
                CinemaArtworkImage(
                    url = item.posterUrl ?: item.backdropUrl,
                    fallbackKey = item.posterKey,
                    isBackdrop = false,
                    contentDescription = item.title,
                    accentColorHex = item.accentColorHex,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.title,
                color = if (focused) Color.White else CinemaColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            item.collectionTag?.let { tag ->
                Text(
                    text = tag,
                    color = CinemaColors.TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    accentLabel: String? = null,
    showBrandMark: Boolean = false,
    startPadding: androidx.compose.ui.unit.Dp = CinemaTheme.spacing.screenHorizontal
) {
    Row(
        modifier = Modifier.padding(start = startPadding, end = CinemaTheme.spacing.screenHorizontal, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (showBrandMark) {
            PlexflixBrandMark(modifier = Modifier.height(13.dp))
        }
        Text(
            text = title,
            color = CinemaColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        if (accentLabel != null) {
            Text(
                text = accentLabel,
                color = CinemaColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
        }
    }
}
