package com.plexcinema.core.designsystem.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.resumeLine
import com.plexcinema.domain.model.MediaType

/**
 * Großzügiger Velvet-Gallery-2.0-Hero-Bereich mit mehrstufiger Stitch-Vignette
 * (radial + horizontal + vertikal in nativen Compose-Brushes), Plex-Titel-Logo-Support,
 * max. 2-zeiliger Synopsis und zwei ruhigen Action-Buttons ohne Glow.
 */
@Composable
fun VelvetHeroSection(
    item: MediaItem,
    onPlayClick: () -> Unit,
    onDetailsClick: () -> Unit,
    modifier: Modifier = Modifier,
    heroHeight: Dp = 292.dp,
    contentTopPadding: Dp = CinemaTheme.spacing.topBarHeight + 18.dp,
    primaryFocusRequester: FocusRequester = remember { FocusRequester() },
    upFocusRequester: FocusRequester? = null,
    onHeroFocused: () -> Unit = {}
) {
    val obsidian = CinemaTheme.colors.obsidian
    val runtimeLabel = item.runtimeMinutes?.let { stringResource(R.string.meta_runtime_min, it) }
    // Joe 2026-12-07: Jahr · Laufzeit · Genre(s), keine Pillen.
    val metadataLine = (
        listOfNotNull(item.year?.toString(), runtimeLabel) +
            com.plexcinema.domain.usecase.HomeHeroSliderPolicy.metaGenres(item)
        ).joinToString(" · ")

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heroHeight)
    ) {
        // 1. Vollflächiges cineastisches Artwork
        CinemaArtworkImage(
            url = item.backdropUrl ?: item.posterUrl,
            fallbackKey = item.backdropKey ?: item.posterKey,
            isBackdrop = true,
            contentDescription = item.title,
            accentColorHex = item.accentColorHex,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Exakte 3-schichtige Stitch-Vignette (radial 75%/35% + horizontal + vertikal)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val radialMask = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.25f to Color.Transparent,
                            0.65f to obsidian.copy(alpha = 0.55f),
                            0.95f to obsidian
                        ),
                        center = Offset(size.width * 0.75f, size.height * 0.35f),
                        radius = size.width * 0.68f
                    )
                    val horizontalMask = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.00f to obsidian,
                            0.28f to obsidian.copy(alpha = 0.92f),
                            0.55f to obsidian.copy(alpha = 0.45f),
                            0.85f to obsidian.copy(alpha = 0.10f),
                            1.00f to obsidian
                        )
                    )
                    val verticalMask = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.25f to Color.Transparent,
                            0.68f to obsidian.copy(alpha = 0.28f),
                            1.00f to obsidian
                        )
                    )
                    onDrawBehind {
                        drawRect(radialMask)
                        drawRect(horizontalMask)
                        drawRect(verticalMask)
                    }
                }
        )

        // 3. Links ausgerichteter Hero-Inhalt (sauber unterhalb der Top-Navigation)
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(
                    start = CinemaTheme.spacing.screenHorizontal,
                    end = CinemaTheme.spacing.screenHorizontal,
                    top = contentTopPadding,
                    bottom = 16.dp
                )
                .fillMaxWidth(0.56f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PlexTitleLogoOrText(
                title = item.title,
                logoUrl = item.logoUrl
            )

            if (metadataLine.isNotBlank() || item.badges.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (metadataLine.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (metadataLine.isNotBlank()) {
                                Text(
                                    text = metadataLine,
                                    style = CinemaTheme.typography.meta.copy(
                                        color = CinemaTheme.colors.textPrimary.copy(alpha = 0.85f)
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    item.badges.take(3).forEach { badge ->
                        Box(
                            modifier = Modifier
                                .clip(CinemaTheme.shapes.chip)
                                .background(CinemaTheme.colors.surfaceElevated.copy(alpha = 0.88f))
                                .border(
                                    BorderStroke(1.dp, CinemaTheme.colors.borderSubtle),
                                    CinemaTheme.shapes.chip
                                )
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badge,
                                style = CinemaTheme.typography.badge.copy(
                                    color = if (badge.contains("DD", ignoreCase = true) || badge.contains("HDR", ignoreCase = true)) {
                                        CinemaTheme.colors.amber
                                    } else {
                                        CinemaTheme.colors.textPrimary
                                    }
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (item.overview.isNotBlank()) {
                Text(
                    text = item.overview,
                    style = CinemaTheme.typography.body,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.onFocusChanged { if (it.hasFocus) onHeroFocused() },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val playLabel = if (item.progressPercent > 0) {
                    stringResource(R.string.action_resume)
                } else {
                    stringResource(R.string.action_play)
                }
                HeroActionButton(
                    label = playLabel,
                    leadingIcon = Icons.Rounded.PlayArrow,
                    primary = true,
                    onClick = onPlayClick,
                    modifier = Modifier
                        .focusRequester(primaryFocusRequester)
                        .focusProperties {
                            if (upFocusRequester != null) up = upFocusRequester
                        }
                )

                HeroActionButton(
                    label = stringResource(R.string.action_details),
                    leadingIcon = Icons.Rounded.Info,
                    primary = false,
                    onClick = onDetailsClick,
                    modifier = Modifier
                        .focusProperties {
                            if (upFocusRequester != null) up = upFocusRequester
                        }
                        .onFocusChanged { if (it.isFocused) onHeroFocused() }
                )
            }
        }
    }
}

/**
 * Dynamischer Velvet-Gallery-Hero-Slider für HomeScreen (HOME-001).
 *
 * - ~40 % Screen-Höhe, ruhige Crossfade-Übergänge, Plex-Titellogo (`ContentScale.Fit`) oder Text-Fallback.
 * - Konsumiert LEFT/RIGHT für Slide-Navigation mit Wraparound, sodass LEFT im Hero niemals die Sidebar öffnet.
 * - OK/ENTER öffnet die Plex-Detailseite des aktiven Slides.
 */
@Composable
fun VelvetHeroSlider(
    slides: List<MediaItem>,
    activeIndex: Int,
    onPreviousSlide: () -> Unit,
    onNextSlide: () -> Unit,
    onOpenSlide: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    logoStates: Map<String, com.plexcinema.domain.usecase.TitleLogoState> = emptyMap(),
    heroHeight: Dp = 320.dp,
    contentTopPadding: Dp = CinemaTheme.spacing.topBarHeight + 12.dp,
    showOverview: Boolean = false,
    heroFocusRequester: FocusRequester = remember { FocusRequester() },
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onHeroFocused: () -> Unit = {},
    artworkOnStage: Boolean = false,
    /** Drawn over the slide's artwork and under its vignette (library hero: the trailer preview). */
    artworkOverlay: (@Composable (MediaItem) -> Unit)? = null
) {
    if (slides.isEmpty()) return
    val safeIndex = activeIndex.coerceIn(0, slides.lastIndex)
    val activeItem = slides[safeIndex]
    val obsidian = CinemaTheme.colors.obsidian

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heroHeight)
    ) {
        Crossfade(
            targetState = activeItem,
            animationSpec = tween(durationMillis = 550),
            label = "home_hero_slide_crossfade"
        ) { item ->
            Box(modifier = Modifier.fillMaxSize()) {
                // With the Chromatic Environment the image, scrim and mask live on the page's stage
                // (ChromaticHeroBackdrop); this slider then only carries text and actions.
                if (!artworkOnStage) {
                    CinemaArtworkImage(
                        url = item.backdropUrl ?: item.posterUrl,
                        fallbackKey = item.backdropKey ?: item.posterKey,
                        isBackdrop = true,
                        contentDescription = item.title,
                        accentColorHex = item.accentColorHex,
                        modifier = Modifier.fillMaxSize()
                    )
                    artworkOverlay?.invoke(item)

                    // 3-schichtige Velvet-Gallery-Vignette
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                val radialMask = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.25f to Color.Transparent,
                                        0.65f to obsidian.copy(alpha = 0.55f),
                                        0.95f to obsidian
                                    ),
                                    center = Offset(size.width * 0.75f, size.height * 0.35f),
                                    radius = size.width * 0.68f
                                )
                                val horizontalMask = Brush.horizontalGradient(
                                    colorStops = arrayOf(
                                        0.00f to obsidian,
                                        0.28f to obsidian.copy(alpha = 0.90f),
                                        0.55f to obsidian.copy(alpha = 0.42f),
                                        0.85f to obsidian.copy(alpha = 0.10f),
                                        1.00f to obsidian
                                    )
                                )
                                val verticalMask = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color.Transparent,
                                        0.25f to Color.Transparent,
                                        0.68f to obsidian.copy(alpha = 0.32f),
                                        1.00f to obsidian
                                    )
                                )
                                onDrawBehind {
                                    drawRect(radialMask)
                                    drawRect(horizontalMask)
                                    drawRect(verticalMask)
                                }
                            }
                    )
                }

                // Joe 2026-12-07: Jahr · Laufzeit · Genre(s), keine Pillen, kein „Film/Serie“.
                val runtimeLabel = item.runtimeMinutes?.let { stringResource(R.string.meta_runtime_min, it) }
                val metadataLine = (
                    listOfNotNull(item.year?.toString(), runtimeLabel) +
                        com.plexcinema.domain.usecase.HomeHeroSliderPolicy.metaGenres(item)
                    ).joinToString(" · ")

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(
                            start = CinemaTheme.spacing.screenHorizontal,
                            end = CinemaTheme.spacing.screenHorizontal,
                            top = contentTopPadding,
                            // Leaves the same 18 dp above the button now that the slide dots sit below it.
                            bottom = 90.dp
                        )
                        .fillMaxWidth(0.56f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val slideLogoState = logoStates[item.id]
                        ?: if (!item.logoUrl.isNullOrBlank()) com.plexcinema.domain.usecase.TitleLogoState.Available(item.logoUrl!!)
                        else com.plexcinema.domain.usecase.TitleLogoState.Unavailable
                    PlexTitleLogoOrText(
                        title = item.title,
                        logoUrl = item.logoUrl,
                        logoState = slideLogoState,
                        maxWidth = 360.dp,
                        minHeight = 32.dp,
                        maxHeight = 76.dp
                    )

                    if (metadataLine.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (metadataLine.isNotBlank()) {
                                Text(
                                    text = metadataLine,
                                    style = CinemaTheme.typography.meta.copy(
                                        color = CinemaTheme.colors.textPrimary.copy(alpha = 0.85f)
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (showOverview && item.overview.isNotBlank()) {
                        Text(
                            text = item.overview,
                            style = CinemaTheme.typography.body.copy(
                                color = CinemaTheme.colors.textPrimary.copy(alpha = 0.82f)
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Persistenter Detail-Button außerhalb des Crossfades (behält Fokus bei Slide-Wechsel).
        // Joe 2026-12-07: die Slide-Punkte stehen links bündig unter dem Button (gleiche Kante wie Titel und Button),
        // 14 dp Luft, damit der Fokus-Ring (5 dp außen) sie nicht berührt.
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = CinemaTheme.spacing.screenHorizontal,
                    end = CinemaTheme.spacing.screenHorizontal,
                    bottom = 16.dp
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.Start
        ) {
            HeroActionButton(
                label = stringResource(R.string.action_details),
                leadingIcon = Icons.Rounded.Info,
                primary = true,
                onClick = { onOpenSlide(activeItem) },
                modifier = Modifier
                    .focusRequester(heroFocusRequester)
                    .focusProperties {
                        if (upFocusRequester != null) {
                            up = upFocusRequester
                        }
                        if (downFocusRequester != null) {
                            down = downFocusRequester
                        }
                    }
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused || focusState.hasFocus) {
                            onHeroFocused()
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        when (event.key) {
                            Key.DirectionLeft -> {
                                if (event.type == KeyEventType.KeyDown) {
                                    onPreviousSlide()
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                if (event.type == KeyEventType.KeyDown) {
                                    onNextSlide()
                                }
                                true
                            }
                            else -> false
                        }
                    }
            )

            // Ruhiger Slide-Indikator unter dem Detail-Button
            if (slides.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    slides.forEachIndexed { index, _ ->
                        val selected = index == safeIndex
                        val width by animateDpAsState(
                            targetValue = if (selected) 22.dp else 6.dp,
                            animationSpec = tween(durationMillis = 220),
                            label = "hero_dot_width"
                        )
                        val color by animateColorAsState(
                            targetValue = if (selected) {
                                CinemaTheme.colors.textPrimary.copy(alpha = 0.90f)
                            } else {
                                CinemaTheme.colors.textPrimary.copy(alpha = 0.25f)
                            },
                            animationSpec = tween(durationMillis = 220),
                            label = "hero_dot_color"
                        )
                        Box(
                            modifier = Modifier
                                .width(width)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Ruhiger, präziser Hero-Action-Button (Velvet Gallery 2.0):
 * - Kein Glow, kein matschiger Schatten
 * - TV OS Deck: Graphit in Ruhe (primär eine Stufe heller), im Fokus weiß mit dunkler Schrift (DeckButtonColors)
 * - 1,02x Skalierung im Fokus
 */
@Composable
fun HeroActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    leadingIcon: ImageVector? = null
) {
    val focusTokens = CinemaTheme.focus
    var focused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (focused) focusTokens.scaleFocused else 1f,
        animationSpec = tween(focusTokens.animDurationMs, easing = focusTokens.easing),
        label = "heroBtnScale"
    )
    val bgColor by animateColorAsState(
        targetValue = DeckButtonColors.fill(focused, primary),
        animationSpec = tween(focusTokens.animDurationMs),
        label = "heroBtnBg"
    )
    val borderColor by animateColorAsState(
        targetValue = DeckButtonColors.border(focused),
        animationSpec = tween(focusTokens.animDurationMs),
        label = "heroBtnBorder"
    )
    val focusRingColor = CinemaTheme.colors.focusRing
    val ringColor by animateColorAsState(
        targetValue = if (focused) focusRingColor else focusRingColor.copy(alpha = 0f),
        animationSpec = tween(focusTokens.animDurationMs),
        label = "heroBtnRing"
    )
    val contentColor by animateColorAsState(
        targetValue = DeckButtonColors.content(focused),
        animationSpec = tween(focusTokens.animDurationMs),
        label = "heroBtnContent"
    )

    Row(
        modifier = modifier
            .zIndex(if (focused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .height(38.dp)
            .focusRing(visible = true, color = ringColor, shape = CircleShape)
            .clip(CircleShape)
            .background(bgColor)
            .border(BorderStroke(1.dp, borderColor), CircleShape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(17.dp)
            )
        }
        Text(
            text = label,
            style = CinemaTheme.typography.button.copy(color = contentColor),
            maxLines = 1
        )
    }
}

/**
 * Querformatige Weiterschauen-Karte (4-Spalten-Referenz auf 1920x1080 / 960x540 dp):
 * - Bild steht visuell im Vordergrund
 * - Dezenter Fortschrittsbalken am unteren Kartenrand
 * - Titel & Episoden-/Restzeitinfo stabil unter dem Artwork (kein Text-Zittern)
 */
@Composable
fun VelvetContinueWatchingCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = CinemaPosterGeometry.CONTINUE_WATCHING_CARD_WIDTH,
    focusRequester: FocusRequester? = null,
    onFocusedChanged: (Boolean) -> Unit = {},
    onLongPress: (() -> Unit)? = null
) {
    var focused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.width(cardWidth),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        TvFocusContainer(
            onClick = onClick,
            onLongPress = onLongPress,
            shape = CinemaTheme.shapes.card,
            scaleOnFocus = CinemaPosterGeometry.FOCUSED_SCALE,
            onFocusedChanged = {
                focused = it
                onFocusedChanged(it)
            },
            modifier = Modifier
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        ) {
            CinemaArtworkImage(
                // Smaller source variant for the card, scaled by PMS / TMDB (Joe 2026-12-07).
                url = com.plexcinema.domain.artwork.CardArtworkUrl.forLandscapeCard(item.backdropUrl) ?: item.posterUrl,
                fallbackKey = item.backdropKey ?: item.posterKey,
                isBackdrop = true,
                contentDescription = item.title,
                accentColorHex = item.accentColorHex,
                modifier = Modifier.fillMaxSize()
            )
            // Dezenter unterer Scrim für den Fortschrittsbalken
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                        )
                    )
            )
            if (item.progressPercent > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.24f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((item.progressPercent / 100f).coerceIn(0.02f, 1f))
                            .background(CinemaTheme.colors.crimson)
                    )
                }
            }
            VelvetSeenIndicatorOverlay(item = item)
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = CinemaTheme.typography.cardTitle.copy(
                    color = if (focused) Color.White else CinemaTheme.colors.textPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // HOME-004: the configuration carries the app language, so a switch rebuilds the line.
            val subText = remember(item, LocalConfiguration.current) { item.resumeLine() }
                ?: item.year?.toString()
                ?: ""
            if (subText.isNotBlank()) {
                Text(
                    text = subText,
                    style = CinemaTheme.typography.meta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Hochformatige 2:3-Posterkarte (6-Spalten-Referenz auf 1920x1080 / 960x540 dp):
 * - Isolierte 1,02x-Bildskalierung + 2-dp-Crimson-Fokusring
 * - Titel & knappe Metadaten stabil unterhalb des Posters
 */
@Composable
fun VelvetPosterCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = CinemaPosterGeometry.POSTER_CARD_WIDTH,
    focusRequester: FocusRequester? = null,
    onFocusedChanged: (Boolean) -> Unit = {},
    onLongPress: (() -> Unit)? = null,
    /** Replaces the default „Jahr · Genre“ caption line (HOME-003: what a recently added series brought). */
    meta: (@Composable (focused: Boolean) -> Unit)? = null
) {
    var focused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.width(cardWidth),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        TvFocusContainer(
            onClick = onClick,
            onLongPress = onLongPress,
            shape = CinemaTheme.shapes.card,
            scaleOnFocus = CinemaPosterGeometry.FOCUSED_SCALE,
            onFocusedChanged = {
                focused = it
                onFocusedChanged(it)
            },
            modifier = Modifier
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
        ) {
            CinemaArtworkImage(
                url = item.posterUrl ?: item.backdropUrl,
                fallbackKey = item.posterKey ?: item.backdropKey,
                isBackdrop = false,
                contentDescription = item.title,
                accentColorHex = item.accentColorHex,
                modifier = Modifier.fillMaxSize()
            )
            if (item.progressPercent > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.24f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((item.progressPercent / 100f).coerceIn(0.02f, 1f))
                            .background(CinemaTheme.colors.crimson)
                    )
                }
            }
            VelvetSeenIndicatorOverlay(item = item)
            DuplicateResolutionBadge(item)
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = CinemaTheme.typography.cardTitle.copy(
                    color = if (focused) Color.White else CinemaTheme.colors.textPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // M5 P4: Requests titles show „year · status word“ (from M always, on S in focus).
            val caption = if (meta == null) posterCaptionText(item, cardWidth, focused) else null
            if (meta != null) {
                meta(focused)
            } else if (caption != null) {
                Text(
                    text = caption,
                    style = CinemaTheme.typography.meta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * HOME-003 caption under a „Kürzlich hinzugefügt“ poster: one line, always.
 * Series name what arrived („Neue Staffel · Staffel 2“); the kind stays, the detail drops out when the line would be
 * cut. Movies keep „Jahr · Genre“. An episode's own year is not the series year, so such series show only the type.
 */
@Composable
fun RecentlyAddedPosterMeta(item: MediaItem, focused: Boolean) {
    val metaStyle = CinemaTheme.typography.meta
    val addition = item.recentSeriesAddition
    if (addition == null) {
        val typeLabel = if (item.type == MediaType.SERIES) {
            stringResource(R.string.media_type_series)
        } else {
            stringResource(R.string.media_type_movie)
        }
        val line = if (item.type == MediaType.SERIES && item.mediaKind != com.plexcinema.domain.model.PlexMediaKind.SHOW) {
            typeLabel
        } else {
            listOfNotNull(item.year?.toString(), item.genre ?: typeLabel).joinToString(" · ")
        }
        Text(text = line, style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    // HOME-004: the configuration carries the app language, so a switch rebuilds the labels.
    val configuration = LocalConfiguration.current
    val label = remember(addition, configuration) { com.plexcinema.domain.usecase.RecentSeriesAdditionLabels.label(addition) }
    val detail = remember(addition, configuration) {
        com.plexcinema.domain.usecase.RecentSeriesAdditionLabels.detail(addition)?.takeIf { it.isNotBlank() }
    }
    var detailFits by remember(item.id, detail) { mutableStateOf(true) }
    Text(
        text = androidx.compose.ui.text.buildAnnotatedString {
            // The kind is the news: secondary text color instead of the muted meta color, no extra weight or marker.
            pushStyle(androidx.compose.ui.text.SpanStyle(color = if (focused) Color.White else CinemaTheme.colors.textSecondary))
            append(label)
            pop()
            if (detail != null && detailFits) append(" · $detail")
        },
        style = metaStyle,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (detailFits && detail != null && it.hasVisualOverflow) detailFits = false }
    )
}
