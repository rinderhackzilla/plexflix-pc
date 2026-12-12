package com.plexcinema.core.designsystem.components

import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Text
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import coil.compose.AsyncImage
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.core.designsystem.theme.ManropeFontFamily
import com.plexcinema.domain.model.MediaItem

/** Moved to `:domain` (single model for extraction and UI); aliases keep existing callers unchanged. */
typealias ArtworkContrastClass = com.plexcinema.domain.artwork.ArtworkContrastClass
typealias ArtworkFallbackMode = com.plexcinema.domain.artwork.ArtworkFallbackMode

/**
 * Chromatic-Velvet-Umgebungsmodell für großformatige Artwork-Kacheln.
 * Vorbereitet für spätere direkte Anbindung an eine zentrale Farbextraktion.
 */
@Immutable
data class ArtworkEnvironment(
    val baseColor: Color,
    val accentColor: Color,
    val contrastClass: ArtworkContrastClass = ArtworkContrastClass.BALANCED,
    val fallbackMode: ArtworkFallbackMode = ArtworkFallbackMode.CHROMATIC_VELVET
)

fun MediaItem.toArtworkEnvironment(
    fallbackMode: ArtworkFallbackMode = ArtworkFallbackMode.CHROMATIC_VELVET
): ArtworkEnvironment {
    val rawAccent = Color(accentColorHex)
    val base = lerp(Color(0xFF0A090E), rawAccent, 0.22f)
    val accent = lerp(Color(0xFF171420), rawAccent, 0.45f)
    return ArtworkEnvironment(
        baseColor = base,
        accentColor = accent,
        contrastClass = ArtworkContrastClass.BALANCED,
        fallbackMode = fallbackMode
    )
}

enum class DiscoverCardPresentation {
    FEATURE_CARD,
    POSTER_CARD
}

fun hasFeatureBackdrop(item: MediaItem): Boolean =
    !item.backdropUrl.isNullOrBlank() || resolveBackdropRes(item.backdropKey) != null

fun resolveDiscoverCardPresentation(
    item: MediaItem,
    prefersFeatureCard: Boolean
): DiscoverCardPresentation =
    if (prefersFeatureCard && hasFeatureBackdrop(item)) {
        DiscoverCardPresentation.FEATURE_CARD
    } else {
        DiscoverCardPresentation.POSTER_CARD
    }

/** Resolves title logos for cards; provided by the app. Without it, cards show a logo only when the item carries one. */
val LocalCardTitleLogos = androidx.compose.runtime.staticCompositionLocalOf<com.plexcinema.domain.usecase.CardTitleLogos?> { null }

object VelvetFeatureCardGeometry {
    val CARD_WIDTH: Dp = 312.dp
    const val ASPECT_RATIO: Float = 16f / 9f
    val CORNER_RADIUS: Dp = 12.dp
    const val FOCUSED_SCALE: Float = 1.015f
    const val UNFOCUSED_SCALE: Float = 1.0f
}

/**
 * Großformatige Querformat-Kachel ("Velvet Feature Card") für Discover:
 * - Plex-Backdrop (`art`) als bevorzugte Bildquelle (kein Poster-Stretching)
 * - Clear Logo sofern vorhanden, sonst typografischer Titel in Manrope
 * - Dezenter lokaler Kontrastverlauf & Chromatic Velvet Environment
 * - Fokus: Ring mit Luft außen in der Theme-Fokusfarbe (`focusRing`), innen bleibt die neutrale Haarlinie
 */
@Composable
fun VelvetFeatureCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showAvailability: Boolean = false,
    environment: ArtworkEnvironment = remember(item.id, item.accentColorHex) { item.toArtworkEnvironment() },
    onLongPress: (() -> Unit)? = null,
    onFocusedChanged: (Boolean) -> Unit = {},
    /** Optional compact meta line directly under the title (Home „Für dich empfohlen“). */
    subline: String? = null,
    /** Home: request state („Anfragen“ / „Angefragt“) drawn as a button inside the card; the card keeps the focus. */
    action: FeatureCardAction? = null
) {
    var focused by remember { mutableStateOf(false) }
    var backdropLoadFailed by remember(item.backdropUrl) { mutableStateOf(false) }

    val focusTokens = CinemaTheme.focus
    val scale by animateFloatAsState(
        targetValue = if (focused) VelvetFeatureCardGeometry.FOCUSED_SCALE else VelvetFeatureCardGeometry.UNFOCUSED_SCALE,
        animationSpec = tween(durationMillis = focusTokens.animDurationMs, easing = focusTokens.easing),
        label = "velvetFeatureScale"
    )
    val focusRingColor = CinemaColors.FocusRing
    val ringColor by animateColorAsState(
        targetValue = if (focused) focusRingColor else focusRingColor.copy(alpha = 0f),
        animationSpec = tween(durationMillis = focusTokens.animDurationMs),
        label = "velvetFeatureRing"
    )
    val shape = remember { RoundedCornerShape(VelvetFeatureCardGeometry.CORNER_RADIUS) }
    val localBackdropRes = remember(item.backdropKey) { resolveBackdropRes(item.backdropKey) }
    val obsidian = CinemaColors.Obsidian
    val cardDescription = stringResource(R.string.discover_feature_card_cd, item.title)

    Box(
        modifier = modifier
            .width(VelvetFeatureCardGeometry.CARD_WIDTH)
            .aspectRatio(VelvetFeatureCardGeometry.ASPECT_RATIO)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .focusRing(visible = true, color = ringColor, shape = shape, width = focusTokens.borderFocused)
            .clip(shape)
            .border(BorderStroke(focusTokens.borderIdle, Color.White.copy(alpha = 0.10f)), shape)
            .semantics { contentDescription = cardDescription }
            .tvLongPressAction(
                onClick = onClick,
                onLongPress = onLongPress,
                onFocusStateChanged = { isFocused ->
                    focused = isFocused
                    onFocusedChanged(isFocused)
                }
            )
    ) {
        // 1. Chromatic Velvet Environment als Basis & eleganter Ladefehler-Fallback
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val envBrush = Brush.linearGradient(
                        colors = listOf(environment.accentColor, environment.baseColor, obsidian),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    )
                    onDrawBehind { drawRect(envBrush) }
                }
        )

        // 2. Backdrop-Artwork (ausschließlich echte Querformat-Quelle)
        when {
            !item.backdropUrl.isNullOrBlank() && !backdropLoadFailed -> {
                AsyncImage(
                    // Smaller source variant for the card, scaled by PMS / TMDB (Joe 2026-12-07).
                    model = com.plexcinema.domain.artwork.CardArtworkUrl.forLandscapeCard(item.backdropUrl),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    onError = { backdropLoadFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            }
            localBackdropRes != null -> {
                Image(
                    painter = painterResource(id = localBackdropRes),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 3. Verlauf unten links, kräftig genug, dass Logo und Metazeile auch auf hellen Motiven lesbar bleiben
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val bottomScrim = Brush.verticalGradient(
                        0.35f to Color.Transparent,
                        0.70f to obsidian.copy(alpha = 0.45f),
                        1.0f to obsidian.copy(alpha = 0.80f)
                    )
                    val cornerScrim = Brush.radialGradient(
                        0f to obsidian.copy(alpha = 0.88f),
                        0.55f to obsidian.copy(alpha = 0.55f),
                        1f to Color.Transparent,
                        center = Offset(0f, size.height),
                        radius = size.width * 0.82f
                    )
                    onDrawBehind {
                        drawRect(bottomScrim)
                        drawRect(cornerScrim)
                    }
                }
        )

        if (focused) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.04f))
            )
        }

        // M5 S4: the round Requests badge replaces the former text chip (showAvailability has no effect).
        VelvetSeenIndicatorOverlay(item = item)

        // 4. Clear Logo oder Manrope-Display-Titel, optional eine kompakte Metazeile darunter
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            val logos = LocalCardTitleLogos.current
            val logoState by androidx.compose.runtime.produceState(
                initialValue = logos?.peek(item)
                    ?: item.logoUrl?.takeIf { it.isNotBlank() }?.let { com.plexcinema.domain.usecase.TitleLogoState.Available(it) }
                    ?: com.plexcinema.domain.usecase.TitleLogoState.Unavailable,
                item.id, item.logoUrl, logos
            ) {
                if (logos != null && value is com.plexcinema.domain.usecase.TitleLogoState.Loading) value = logos.resolve(item)
            }
            PlexTitleLogoOrText(
                title = item.title,
                logoUrl = item.logoUrl,
                logoState = logoState,
                maxWidth = 224.dp,
                minHeight = 24.dp,
                maxHeight = 46.dp,
                fallbackStyle = CinemaTheme.typography.sectionTitle.copy(
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    color = Color.White,
                    textMotion = TextMotion.Animated // the card scales on focus
                )
            )
            if (!subline.isNullOrBlank()) {
                Text(
                    text = subline,
                    style = CinemaTheme.typography.meta.copy(
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.78f),
                        textMotion = TextMotion.Animated
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (action != null) {
                FeatureCardActionButton(action = action, cardFocused = focused, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/**
 * Button inside a Home card. Not focusable on its own: the card is the focus target and OK runs [label]'s action.
 * [enabled] false („Angefragt“): grey in every state; the card still opens its page.
 */
@Immutable
data class FeatureCardAction(
    val label: String,
    val enabled: Boolean = true
)

@Composable
private fun FeatureCardActionButton(action: FeatureCardAction, cardFocused: Boolean, modifier: Modifier = Modifier) {
    val active = cardFocused && action.enabled
    // Same look as every pill (TV OS Deck): white with dark content while the card has focus, graphite otherwise.
    val bg by animateColorAsState(
        targetValue = DeckButtonColors.fill(focused = active, primary = false),
        animationSpec = tween(durationMillis = CinemaTheme.focus.animDurationMs),
        label = "cardActionBg"
    )
    val content = when {
        !action.enabled -> CinemaColors.TextMuted
        else -> DeckButtonColors.content(active)
    }
    val shape = RoundedCornerShape(14.dp)
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .height(28.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, DeckButtonColors.border(active), shape)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = action.label,
            style = CinemaTheme.typography.meta.copy(fontWeight = FontWeight.SemiBold, color = content, textMotion = TextMotion.Animated),
            maxLines = 1
        )
    }
}

/**
 * Last card of a Home row that leads to a whole page („Mehr entdecken“): same size and focus as a feature card,
 * a quiet velvet gradient instead of artwork, no button.
 */
@Composable
fun VelvetMoreTile(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val focusTokens = CinemaTheme.focus
    val scale by animateFloatAsState(
        targetValue = if (focused) VelvetFeatureCardGeometry.FOCUSED_SCALE else VelvetFeatureCardGeometry.UNFOCUSED_SCALE,
        animationSpec = tween(durationMillis = focusTokens.animDurationMs, easing = focusTokens.easing),
        label = "moreTileScale"
    )
    val focusRingColor = CinemaColors.FocusRing
    val ringColor by animateColorAsState(
        targetValue = if (focused) focusRingColor else focusRingColor.copy(alpha = 0f),
        animationSpec = tween(durationMillis = focusTokens.animDurationMs),
        label = "moreTileRing"
    )
    val shape = remember { RoundedCornerShape(VelvetFeatureCardGeometry.CORNER_RADIUS) }
    val crimson = CinemaColors.Crimson
    val elevated = CinemaColors.SurfaceElevated
    val obsidian = CinemaColors.Obsidian
    Box(
        modifier = modifier
            .width(VelvetFeatureCardGeometry.CARD_WIDTH)
            .aspectRatio(VelvetFeatureCardGeometry.ASPECT_RATIO)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .focusRing(visible = true, color = ringColor, shape = shape, width = focusTokens.borderFocused)
            .clip(shape)
            .border(BorderStroke(focusTokens.borderIdle, Color.White.copy(alpha = 0.10f)), shape)
            .drawWithCache {
                val brush = Brush.linearGradient(
                    colors = listOf(crimson.copy(alpha = if (focused) 0.34f else 0.22f), elevated, obsidian),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                onDrawBehind { drawRect(brush) }
            }
            .semantics { contentDescription = label }
            .tvLongPressAction(onClick = onClick, onLongPress = null, onFocusStateChanged = { focused = it }),
        contentAlignment = Alignment.BottomStart
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = CinemaTheme.typography.sectionTitle.copy(
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    color = Color.White,
                    textMotion = TextMotion.Animated // the card scales on focus
                ),
                maxLines = 1
            )
            androidx.compose.material3.Icon(
                imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Horizontale Discover-Reihe mit Velvet Feature Cards.
 * Elemente ohne gültiges Backdrop fallen automatisch auf die klassische 2:3-Posterkarte zurück.
 */
@Composable
fun VelvetFeatureMediaRow(
    title: String,
    items: List<MediaItem>,
    onItemClick: (MediaItem) -> Unit,
    showAvailability: Boolean = false,
    startPadding: Dp = CinemaTheme.spacing.screenHorizontal,
    firstItemFocusRequester: FocusRequester? = null,
    listState: LazyListState = rememberLazyListState(),
    restoreItemIndex: Int? = null,
    restoreItemFocusRequester: FocusRequester? = null,
    onItemLongPress: ((MediaItem) -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = title,
            modifier = Modifier.padding(start = startPadding, end = CinemaTheme.spacing.screenHorizontal)
        )
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(start = startPadding, end = CinemaTheme.spacing.screenHorizontal, top = 6.dp, bottom = 10.dp),
            // E5 (OE-08): 14 dp card gap everywhere, Feature Cards included.
            horizontalArrangement = Arrangement.spacedBy(CinemaTheme.spacing.cardGap)
        ) {
            itemsIndexed(
                items = items,
                key = { _, it -> it.id },
                contentType = { _, item ->
                    if (resolveDiscoverCardPresentation(item, prefersFeatureCard = true) == DiscoverCardPresentation.FEATURE_CARD) {
                        "velvet_feature_card"
                    } else {
                        "poster_card"
                    }
                }
            ) { index, item ->
                val itemModifier = Modifier
                    .then(if (index == 0 && firstItemFocusRequester != null) Modifier.focusRequester(firstItemFocusRequester) else Modifier)
                    .then(if (restoreItemIndex == index && restoreItemFocusRequester != null) Modifier.focusRequester(restoreItemFocusRequester) else Modifier)

                when (resolveDiscoverCardPresentation(item, prefersFeatureCard = true)) {
                    DiscoverCardPresentation.FEATURE_CARD -> {
                        VelvetFeatureCard(
                            item = item,
                            showAvailability = showAvailability,
                            modifier = itemModifier,
                            onClick = { onItemClick(item) },
                            onLongPress = onItemLongPress?.let { cb -> { cb(item) } }
                        )
                    }
                    DiscoverCardPresentation.POSTER_CARD -> {
                        PosterCard(
                            item = item,
                            showAvailability = showAvailability,
                            modifier = itemModifier,
                            onClick = { onItemClick(item) },
                            onLongPress = onItemLongPress?.let { cb -> { cb(item) } }
                        )
                    }
                }
            }
        }
    }
}
