package com.plexcinema.core.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.PlexLibrarySection

/**
 * Plezy-inspirierte linke TV-Sidebar im Velvet-Gallery-Stil:
 * - Eingeklappt als schmale Icon-Leiste (72 dp), bei D-Pad-Fokus sanft erweitert (232 dp).
 * - Listet automatisch alle vom Plex Media Server geladenen Mediatheken dynamisch auf.
 * - App-Beenden ausschließlich über den eigenen Menüpunkt "Beenden".
 */
@Composable
fun PlezySidebar(
    currentRoute: String,
    activeLibraryId: String?,
    libraries: List<PlexLibrarySection>,
    onSelectHome: () -> Unit,
    onSelectSearch: () -> Unit,
    onSelectLibrary: (PlexLibrarySection) -> Unit,
    onSelectDiscover: () -> Unit,
    onSelectSettings: () -> Unit,
    onExitApp: () -> Unit,
    modifier: Modifier = Modifier,
    transparentWhenCollapsed: Boolean = false,
    homeItemFocusRequester: FocusRequester = remember { FocusRequester() },
    onFocusStateChanged: (Boolean) -> Unit = {},
    onExitToContent: () -> Unit = {}
) {
    val obsidian = CinemaColors.Obsidian
    var sidebarHasFocus by remember { mutableStateOf(false) }
    val railWidth by animateDpAsState(
        targetValue = if (sidebarHasFocus) 232.dp else 72.dp,
        animationSpec = tween(180),
        label = "sidebarWidth"
    )
    val bgBrush = when {
        sidebarHasFocus -> Brush.horizontalGradient(
            0.0f to obsidian.copy(alpha = 0.92f),
            0.82f to obsidian.copy(alpha = 0.84f),
            1.0f to obsidian.copy(alpha = 0.72f)
        )
        transparentWhenCollapsed -> Brush.horizontalGradient(
            0.0f to obsidian.copy(alpha = 0.44f),
            0.75f to obsidian.copy(alpha = 0.18f),
            1.0f to Color.Transparent
        )
        else -> Brush.horizontalGradient(
            0.0f to obsidian.copy(alpha = 0.95f),
            1.0f to obsidian.copy(alpha = 0.92f)
        )
    }

    Row(
        modifier = modifier
            .fillMaxHeight()
            .width(railWidth)
            .background(bgBrush)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                    onExitToContent()
                    true
                } else {
                    false
                }
            }
            .onFocusChanged {
                sidebarHasFocus = it.hasFocus
                onFocusStateChanged(it.hasFocus)
            }
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(vertical = 12.dp, horizontal = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .padding(horizontal = if (sidebarHasFocus) 10.dp else 0.dp),
                    contentAlignment = if (sidebarHasFocus) Alignment.CenterStart else Alignment.Center
                ) {
                    if (sidebarHasFocus) {
                        PlexflixWordmarkLogo(modifier = Modifier.height(19.dp))
                    } else {
                        PlexflixBrandMark(modifier = Modifier.size(23.dp))
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                SidebarNavItem(
                    label = "Home",
                    icon = Icons.Rounded.Home,
                    selected = currentRoute == "home",
                    expanded = sidebarHasFocus,
                    modifier = Modifier.focusRequester(homeItemFocusRequester),
                    onClick = onSelectHome
                )
                SidebarNavItem(
                    label = "Suche",
                    icon = Icons.Rounded.Search,
                    selected = currentRoute == "search",
                    expanded = sidebarHasFocus,
                    onClick = onSelectSearch
                )

                if (libraries.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                    if (sidebarHasFocus) {
                        Text(
                            text = "MEDIATHEKEN",
                            color = CinemaColors.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 2.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(
                            items = libraries,
                            key = { "sidebar_lib_${it.id}" },
                            contentType = { "sidebar_library" }
                        ) { section ->
                            SidebarNavItem(
                                label = section.title,
                                icon = iconForPlexSection(section.type),
                                selected = activeLibraryId == section.id,
                                expanded = sidebarHasFocus,
                                onClick = { onSelectLibrary(section) }
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.08f))
                )
                SidebarNavItem(
                    label = "Entdecken",
                    icon = Icons.Rounded.Explore,
                    selected = currentRoute == "discover",
                    expanded = sidebarHasFocus,
                    onClick = onSelectDiscover
                )
                SidebarNavItem(
                    label = "Einstellungen",
                    icon = Icons.Rounded.Settings,
                    selected = currentRoute == "settings" || currentRoute == "plex_connect" || currentRoute == "dev_diagnostics",
                    expanded = sidebarHasFocus,
                    onClick = onSelectSettings
                )
                SidebarNavItem(
                    label = "Beenden",
                    icon = Icons.Rounded.PowerSettingsNew,
                    selected = false,
                    expanded = sidebarHasFocus,
                    onClick = onExitApp
                )
            }
        }

        if (sidebarHasFocus || !transparentWhenCollapsed) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(Color.White.copy(alpha = if (sidebarHasFocus) 0.10f else 0.08f))
            )
        }
    }
}

@Composable
private fun SidebarNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val bgColor by animateColorAsState(
        targetValue = when {
            focused -> CinemaColors.Crimson
            selected -> CinemaColors.SurfaceElevated
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "sbBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            focused -> Color.White
            selected -> CinemaColors.TextPrimary
            else -> CinemaColors.TextMuted
        },
        animationSpec = tween(150),
        label = "sbContent"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bgColor)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = if (expanded) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center
    ) {
        if (selected && !focused && expanded) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(CinemaColors.CrimsonBright)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(19.dp)
        )
        if (expanded) {
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                color = contentColor,
                fontSize = 13.sp,
                fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun iconForPlexSection(type: String): ImageVector = when (type.lowercase()) {
    "movie" -> Icons.Rounded.Movie
    "show" -> Icons.Rounded.Tv
    "photo" -> Icons.Rounded.PhotoLibrary
    else -> Icons.Rounded.VideoLibrary
}
