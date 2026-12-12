package com.plexcinema.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.domain.model.PlexLibrarySection

/**
 * Schwebendes, von Apple TV+ / tvOS inspiriertes Floating-Glass-Material (API 30 / Fire OS 8 optimiert):
 * - Transluzente dunkle Surface + subtiler Top-Specular-Sheen (ohne teuren Echtzeit-Blur auf API 30)
 * - Hauchdünne, oben leicht aufgehellte Kontur (`0.75 dp`)
 * - Weicher, neutraler Tiefenschatten (kein farbiger Glow)
 */
@Composable
private fun Modifier.floatingGlassSurface(
    shape: Shape,
    baseAlpha: Float = 0.78f,
    shadowElevation: androidx.compose.ui.unit.Dp = 10.dp
): Modifier {
    val surface = CinemaTheme.colors.surfaceDark
    return this
        .shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.65f),
            spotColor = Color.Black.copy(alpha = 0.72f)
        )
        .clip(shape)
        .drawWithCache {
            val sheen = Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = 0.09f),
                0.45f to Color.White.copy(alpha = 0.02f),
                1.0f to Color.Transparent
            )
            onDrawBehind {
                drawRect(surface.copy(alpha = baseAlpha))
                drawRect(sheen)
            }
        }
        .border(
            BorderStroke(
                width = 0.75.dp,
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.22f),
                    0.5f to Color.White.copy(alpha = 0.11f),
                    1.0f to Color.White.copy(alpha = 0.07f)
                )
            ),
            shape
        )
}

/**
 * Premium tvOS-inspirierte Floating Navigation Bar für Plexflix Velvet Gallery 2.0:
 * - Freistehende Floating Capsule zentriert über dem Hero-Artwork (keine durchgehende Header-Leiste)
 * - Links: originales Plexflix-Wortmarken-Logo
 * - Mitte: Floating Glass Capsule (Startseite, Mediatheken ▾, Entdecken, Suche)
 * - Rechts: freistehender, runder Settings-Glass-Button
 * - Darunter: Floating Libraries Panel direkt unterhalb von „Mediatheken“
 */
@Composable
fun PlexflixTopBar(
    currentRoute: String,
    activeLibraryId: String?,
    libraries: List<PlexLibrarySection>,
    dropdownExpanded: Boolean,
    onDropdownExpandedChange: (Boolean) -> Unit,
    onSelectHome: () -> Unit,
    onSelectLibrary: (PlexLibrarySection) -> Unit,
    onSelectDiscover: () -> Unit,
    onSelectSearch: () -> Unit,
    onSelectSettings: () -> Unit,
    modifier: Modifier = Modifier,
    solidBackground: Boolean = false,
    homeFocusRequester: FocusRequester = remember { FocusRequester() },
    librariesFocusRequester: FocusRequester = remember { FocusRequester() },
    downFocusRequester: FocusRequester? = null,
    onTopBarFocusChanged: (Boolean) -> Unit = {}
) {
    val obsidian = CinemaTheme.colors.obsidian
    val scrollScrimAlpha by animateFloatAsState(
        targetValue = if (solidBackground) 0.78f else 0.0f,
        animationSpec = tween(220),
        label = "floatingScrollScrim"
    )

    val dropdownFirstItemFocus = remember { FocusRequester() }
    val activeDropdownItemFocus = remember { FocusRequester() }
    val isLibraryRoute = currentRoute == "library/{sectionId}/{destination}" || currentRoute == "library"

    LaunchedEffect(dropdownExpanded, libraries.size) {
        if (dropdownExpanded && libraries.isNotEmpty()) {
            withFrameNanos { }
            val hasActive = activeLibraryId != null && libraries.any { it.id == activeLibraryId }
            val target = if (hasActive) activeDropdownItemFocus else dropdownFirstItemFocus
            runCatching { target.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(25f)
            .onFocusChanged { onTopBarFocusChanged(it.hasFocus) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = 18.dp,
                    start = CinemaTheme.spacing.screenHorizontal,
                    end = CinemaTheme.spacing.screenHorizontal
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                // Links: Originales Plexflix-Logo frei schwebend über dem Hero
                PlexflixBrandPlaceholder(
                    modifier = Modifier.align(Alignment.CenterStart)
                )

                // Mitte: Freistehende Floating Navigation Capsule (tvOS / Apple TV+ inspiriert, airy & transluzent)
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .floatingGlassSurface(
                            shape = CircleShape,
                            baseAlpha = 0.64f,
                            shadowElevation = 12.dp
                        )
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FloatingCapsuleNavItem(
                        label = stringResource(R.string.nav_home),
                        selected = currentRoute == "home",
                        onClick = {
                            onDropdownExpandedChange(false)
                            onSelectHome()
                        },
                        modifier = Modifier
                            .focusRequester(homeFocusRequester)
                            .focusProperties {
                                if (downFocusRequester != null && !dropdownExpanded) {
                                    down = downFocusRequester
                                }
                            }
                    )

                    FloatingCapsuleNavItem(
                        label = stringResource(R.string.nav_libraries),
                        selected = isLibraryRoute || dropdownExpanded,
                        showChevron = true,
                        chevronExpanded = dropdownExpanded,
                        onClick = {
                            if (libraries.isNotEmpty()) {
                                onDropdownExpandedChange(!dropdownExpanded)
                            }
                        },
                        modifier = Modifier
                            .focusRequester(librariesFocusRequester)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown &&
                                    ev.key == Key.DirectionDown &&
                                    libraries.isNotEmpty()
                                ) {
                                    if (!dropdownExpanded) {
                                        onDropdownExpandedChange(true)
                                        true
                                    } else {
                                        runCatching { dropdownFirstItemFocus.requestFocus() }
                                        true
                                    }
                                } else {
                                    false
                                }
                            }
                    )

                    FloatingCapsuleNavItem(
                        label = stringResource(R.string.nav_discover),
                        selected = currentRoute == "discover",
                        onClick = {
                            onDropdownExpandedChange(false)
                            onSelectDiscover()
                        },
                        modifier = Modifier.focusProperties {
                            if (downFocusRequester != null && !dropdownExpanded) {
                                down = downFocusRequester
                            }
                        }
                    )

                    FloatingCapsuleNavItem(
                        label = stringResource(R.string.nav_search),
                        selected = currentRoute == "search",
                        onClick = {
                            onDropdownExpandedChange(false)
                            onSelectSearch()
                        },
                        modifier = Modifier.focusProperties {
                            if (downFocusRequester != null && !dropdownExpanded) {
                                down = downFocusRequester
                            }
                        }
                    )
                }

                // Rechts: Separater, freistehender Glass-Settings-Button
                FloatingSettingsGlassButton(
                    selected = currentRoute == "settings",
                    onClick = {
                        onDropdownExpandedChange(false)
                        onSelectSettings()
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .focusProperties {
                            if (downFocusRequester != null && !dropdownExpanded) {
                                down = downFocusRequester
                            }
                        }
                )
            }

            // Schwebendes Libraries-Panel direkt unterhalb von „Mediatheken“
            AnimatedVisibility(
                visible = dropdownExpanded && libraries.isNotEmpty(),
                enter = fadeIn(tween(160)) + expandVertically(tween(180)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(140)),
                modifier = Modifier.padding(top = 8.dp, end = 76.dp)
            ) {
                LibraryDropdown(
                    libraries = libraries,
                    activeLibraryId = activeLibraryId,
                    firstItemFocusRequester = dropdownFirstItemFocus,
                    activeItemFocusRequester = activeDropdownItemFocus,
                    onSelectLibrary = { section ->
                        onDropdownExpandedChange(false)
                        onSelectLibrary(section)
                    },
                    onDismissToAnchor = {
                        onDropdownExpandedChange(false)
                        runCatching { librariesFocusRequester.requestFocus() }
                    }
                )
            }
        }
    }
}

/**
 * Einzelnes Navigations-Element innerhalb der Floating Capsule:
 * - Active State: dezente hellere Surface + kleiner 5-dp-Crimson-Punkt (keine große rote Fläche)
 * - Focus State: präziser Crimson-Fokusrahmen (`1.5 dp`) + 1,03x Skalierung + hellere Surface
 */
@Composable
private fun FloatingCapsuleNavItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showChevron: Boolean = false,
    chevronExpanded: Boolean = false
) {
    val focusTokens = CinemaTheme.focus
    var focused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (focused) 1.03f else 1f,
        animationSpec = tween(focusTokens.animDurationMs, easing = focusTokens.easing),
        label = "floatingNavScale"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            focused -> CinemaTheme.colors.surfaceElevated.copy(alpha = 0.96f)
            selected -> Color.White.copy(alpha = 0.13f)
            else -> Color.Transparent
        },
        animationSpec = tween(focusTokens.animDurationMs),
        label = "floatingNavBg"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            focused -> CinemaTheme.colors.focusRing
            selected -> Color.White.copy(alpha = 0.14f)
            else -> Color.Transparent
        },
        animationSpec = tween(focusTokens.animDurationMs),
        label = "floatingNavBorder"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            selected -> CinemaTheme.colors.textPrimary
            else -> CinemaTheme.colors.textMuted
        },
        animationSpec = tween(focusTokens.animDurationMs),
        label = "floatingNavText"
    )

    Row(
        modifier = modifier
            .zIndex(if (focused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bgColor)
            .border(
                BorderStroke(if (focused) 1.75.dp else 0.75.dp, borderColor),
                CircleShape
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(CinemaTheme.colors.crimson)
            )
        }
        Text(
            text = label,
            style = CinemaTheme.typography.navItem.copy(
                color = textColor,
                fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium
            ),
            maxLines = 1
        )
        if (showChevron) {
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier
                    .size(15.dp)
                    .graphicsLayer {
                        rotationZ = if (chevronExpanded) 180f else 0f
                    }
            )
        }
    }
}

@Composable
private fun FloatingSettingsGlassButton(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusTokens = CinemaTheme.focus
    var focused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(focusTokens.animDurationMs, easing = focusTokens.easing),
        label = "floatingSettingsScale"
    )
    val overlayColor by animateColorAsState(
        targetValue = when {
            focused -> CinemaTheme.colors.surfaceElevated.copy(alpha = 0.94f)
            selected -> Color.White.copy(alpha = 0.14f)
            else -> Color.Transparent
        },
        animationSpec = tween(focusTokens.animDurationMs),
        label = "floatingSettingsOverlay"
    )

    Box(
        modifier = modifier
            .zIndex(if (focused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .size(38.dp)
            .floatingGlassSurface(
                shape = CircleShape,
                baseAlpha = 0.78f,
                shadowElevation = 10.dp
            )
            .background(overlayColor)
            .then(
                if (focused) {
                    Modifier.border(BorderStroke(1.75.dp, CinemaTheme.colors.focusRing), CircleShape)
                } else if (selected) {
                    Modifier.border(BorderStroke(1.dp, CinemaTheme.colors.crimson.copy(alpha = 0.7f)), CircleShape)
                } else {
                    Modifier
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Settings,
            contentDescription = stringResource(R.string.nav_settings),
            tint = if (focused || selected) Color.White else CinemaTheme.colors.textMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Schwebendes Floating Libraries Panel direkt unterhalb von „Mediatheken“:
 * - Dunkle, transluzente Glass-Surface mit subtiler 0.75-dp-Kontur & weichem Tiefenschatten
 * - Kompakte Breite (208 dp), 44 dp Fokus-Zeilen, nur Icon + Bezeichnung
 * - Schließt deterministisch bei Auswahl, BACK oder DPAD_UP auf Eintrag 0.
 */
@Composable
fun LibraryDropdown(
    libraries: List<PlexLibrarySection>,
    activeLibraryId: String?,
    firstItemFocusRequester: FocusRequester,
    activeItemFocusRequester: FocusRequester,
    onSelectLibrary: (PlexLibrarySection) -> Unit,
    onDismissToAnchor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val panelShape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .width(208.dp)
            .floatingGlassSurface(
                shape = panelShape,
                baseAlpha = 0.90f,
                shadowElevation = 14.dp
            )
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.Back) {
                    onDismissToAnchor()
                    true
                } else {
                    false
                }
            }
            .padding(vertical = 6.dp, horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        libraries.forEachIndexed { index, section ->
            val isActive = section.id == activeLibraryId
            var itemModifier = Modifier.fillMaxWidth()
            if (index == 0) {
                itemModifier = itemModifier
                    .focusRequester(firstItemFocusRequester)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp) {
                            onDismissToAnchor()
                            true
                        } else {
                            false
                        }
                    }
            }
            if (isActive) {
                itemModifier = itemModifier.focusRequester(activeItemFocusRequester)
            }

            LibraryDropdownRow(
                section = section,
                selected = isActive,
                onClick = { onSelectLibrary(section) },
                modifier = itemModifier
            )
        }
    }
}

@Composable
private fun LibraryDropdownRow(
    section: PlexLibrarySection,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusTokens = CinemaTheme.focus
    var focused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (focused) 1.02f else 1f,
        animationSpec = tween(focusTokens.animDurationMs, easing = focusTokens.easing),
        label = "floatingDdScale"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            focused -> CinemaTheme.colors.surfaceElevated
            selected -> Color.White.copy(alpha = 0.10f)
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "floatingDdBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (focused) CinemaTheme.colors.focusRing else Color.Transparent,
        animationSpec = tween(150),
        label = "floatingDdBorder"
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            selected -> CinemaTheme.colors.crimsonBright
            else -> CinemaTheme.colors.textMuted
        },
        animationSpec = tween(150),
        label = "floatingDdIcon"
    )
    val textColor by animateColorAsState(
        targetValue = if (focused || selected) Color.White else CinemaTheme.colors.textMuted,
        animationSpec = tween(150),
        label = "floatingDdText"
    )

    Row(
        modifier = modifier
            .zIndex(if (focused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .height(44.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bgColor)
            .border(BorderStroke(if (focused) 1.75.dp else 0.75.dp, borderColor), RoundedCornerShape(9.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(CircleShape)
                    .background(CinemaTheme.colors.crimson)
            )
        }
        Icon(
            imageVector = librarySectionIcon(section),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = section.title,
            style = CinemaTheme.typography.navItem.copy(
                color = textColor,
                fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 13.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun librarySectionIcon(section: PlexLibrarySection): ImageVector {
    val titleLower = section.title.lowercase()
    return when {
        titleLower.contains("4k") || titleLower.contains("uhd") -> Icons.Rounded.Hd
        titleLower.contains("anime") -> Icons.Rounded.AutoAwesome
        section.type.equals("movie", ignoreCase = true) -> Icons.Rounded.Movie
        section.type.equals("show", ignoreCase = true) -> Icons.Rounded.LiveTv
        else -> Icons.Rounded.VideoLibrary
    }
}
