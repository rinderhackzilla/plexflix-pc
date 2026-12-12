package com.plexcinema.features.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.res.stringResource
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.theme.CinemaTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.components.NavDestinationItem
import com.plexcinema.core.designsystem.components.CinemaFocusButton
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.usecase.DiscoverItem

internal fun CastMember.stableFocusId(): String =
    tmdbPersonId?.let { "person:$it" } ?: "person:${name.trim().lowercase()}"

@Composable
internal fun DetailSecondaryOverlay(
    selectedCast: CastMember?,
    selectedSimilarInfo: DiscoverItem?,
    onDismiss: () -> Unit
) {
    if (selectedCast == null && selectedSimilarInfo == null) return
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(selectedCast, selectedSimilarInfo) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { closeFocus.requestFocus() }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .focusable(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.52f)
                .clip(RoundedCornerShape(14.dp))
                .background(CinemaColors.SurfaceElevated)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selectedCast != null) {
                Text(
                    text = "BESETZUNG",
                    color = CinemaColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = selectedCast.name,
                    color = CinemaColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                if (!selectedCast.character.isNullOrBlank()) {
                    Text(
                        text = "Rolle: ${selectedCast.character}",
                        color = CinemaColors.TextMuted,
                        fontSize = 14.sp
                    )
                }
            } else if (selectedSimilarInfo != null) {
                Text(
                    text = stringResource(com.plexcinema.core.designsystem.components.cardStatusLabelRes(selectedSimilarInfo.requestsStatus)),
                    style = CinemaTheme.typography.meta,
                    color = selectedSimilarInfo.requestsStatus?.let { com.plexcinema.core.designsystem.components.requestsStatusColor(it.tone) }
                        ?: CinemaColors.TextSecondary
                )
                Text(
                    text = buildString {
                        append(selectedSimilarInfo.item.title)
                        selectedSimilarInfo.item.year?.let { append(" ($it)") }
                    },
                    color = CinemaColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                if (selectedSimilarInfo.item.overview.isNotBlank()) {
                    Text(
                        text = selectedSimilarInfo.item.overview,
                        color = CinemaColors.TextMuted,
                        fontSize = 14.sp,
                        maxLines = 4
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            CinemaFocusButton(
                label = stringResource(DesignR.string.action_close),
                primary = true,
                modifier = Modifier.focusRequester(closeFocus),
                onClick = onDismiss
            )
        }
    }
}

internal val BrowsePreviewNavItems = listOf(
    NavDestinationItem("home", "Home"),
    NavDestinationItem("library", "Meine Bibliothek"),
    NavDestinationItem("discover", "Entdecken"),
    NavDestinationItem("search", "Suche"),
    NavDestinationItem("settings", "Einstellungen")
)
