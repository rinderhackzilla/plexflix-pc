package com.plexcinema.core.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.domain.model.LibraryDestination

/** Quiet Level-2 navigation: contextual, aligned to content, never a second capsule. */
@Composable
fun LibraryContextNavigation(
    libraryName: String,
    selected: LibraryDestination,
    onSelect: (LibraryDestination) -> Unit,
    modifier: Modifier = Modifier,
    globalLibrariesFocusRequester: FocusRequester? = null,
    contentFocusRequester: FocusRequester? = null,
    activeDestinationFocusRequester: FocusRequester? = null
) {
    Row(
        modifier = modifier.height(30.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = libraryName,
            style = CinemaTheme.typography.navItem.copy(
                color = CinemaTheme.colors.textPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            ),
            maxLines = 1
        )
        Box(Modifier.height(16.dp).width(1.dp).background(Color.White.copy(alpha = 0.16f)))
        LibraryContextTab(stringResource(R.string.nav_library_home), LibraryDestination.HOME, selected, onSelect, globalLibrariesFocusRequester, contentFocusRequester, activeDestinationFocusRequester)
        LibraryContextTab(stringResource(R.string.nav_library_browse), LibraryDestination.BROWSE, selected, onSelect, globalLibrariesFocusRequester, contentFocusRequester, activeDestinationFocusRequester)
        LibraryContextTab(stringResource(R.string.nav_library_collections), LibraryDestination.COLLECTIONS, selected, onSelect, globalLibrariesFocusRequester, contentFocusRequester, activeDestinationFocusRequester)
    }
}

@Composable
private fun LibraryContextTab(
    label: String,
    destination: LibraryDestination,
    selected: LibraryDestination,
    onSelect: (LibraryDestination) -> Unit,
    globalLibrariesFocusRequester: FocusRequester?,
    contentFocusRequester: FocusRequester?,
    activeDestinationFocusRequester: FocusRequester?
) {
    var focused by remember { mutableStateOf(false) }
    val focus = CinemaTheme.focus
    val bg by animateColorAsState(if (focused) CinemaTheme.colors.surfaceElevated.copy(alpha = .86f) else Color.Transparent, tween(focus.animDurationMs), label = "libraryTabBg")
    val contour by animateColorAsState(if (focused) CinemaTheme.colors.focusRing else CinemaTheme.colors.focusRing.copy(alpha = 0f), tween(focus.animDurationMs), label = "libraryTabContour")
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, tween(focus.animDurationMs), label = "libraryTabScale")
    val isSelected = destination == selected
    Column(
        modifier = Modifier
            .then(if (destination == selected && activeDestinationFocusRequester != null) Modifier.focusRequester(activeDestinationFocusRequester) else Modifier)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .focusRing(visible = true, color = contour, shape = RoundedCornerShape(5.dp))
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .onFocusChanged { focused = it.isFocused }
            .focusProperties {
                @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
                up = globalLibrariesFocusRequester ?: FocusRequester.Cancel
                if (contentFocusRequester != null) down = contentFocusRequester
            }
            .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(destination) }
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = CinemaTheme.typography.navItem.copy(color = if (focused || isSelected) CinemaTheme.colors.textPrimary else CinemaTheme.colors.textMuted, fontWeight = if (focused || isSelected) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Box(Modifier.width(if (isSelected) 18.dp else 0.dp).height(3.dp).background(if (isSelected) CinemaTheme.colors.crimson else Color.Transparent))
    }
}
