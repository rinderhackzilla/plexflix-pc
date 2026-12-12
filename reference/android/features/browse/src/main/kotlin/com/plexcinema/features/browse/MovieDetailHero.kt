package com.plexcinema.features.browse

import androidx.compose.foundation.layout.wrapContentWidth
import com.plexcinema.core.designsystem.detail.MovieDetailGeometry
import com.plexcinema.core.designsystem.detail.PosterOnlyArtwork
import com.plexcinema.core.designsystem.detail.detailTitleStyle
import com.plexcinema.core.designsystem.detail.TITLE_MAX_WIDTH
import com.plexcinema.core.designsystem.detail.SynopsisText
import com.plexcinema.core.designsystem.detail.MetaLine
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.remember
import com.plexcinema.domain.model.Synopsis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.components.CinemaArtworkImage
import com.plexcinema.core.designsystem.components.CinemaPillButton
import com.plexcinema.core.designsystem.components.PlexTitleLogoOrText
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.domain.artwork.ArtworkPalette
import com.plexcinema.domain.model.DetailAction
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MovieHeroInfo
import com.plexcinema.domain.usecase.TitleLogoState

/**
 * Hero of the movie detail: text block bottom left, the actions' lower edge fixed at 412 dp whatever data
 * is there (the block grows upwards). The stage itself is drawn by the page behind the list.
 */
@Composable
internal fun MovieDetailHero(
    item: MediaItem,
    logoState: TitleLogoState,
    info: MovieHeroInfo,
    actionFocus: List<FocusRequester>,
    onAction: (Int, DetailAction) -> Unit,
    onPrimaryLongPress: () -> Unit,
    onActionsFocusChanged: (Boolean) -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(MovieDetailGeometry.Hero)) {
        PosterOnlyArtwork(item)
        Column(
            modifier = Modifier
                .padding(start = MovieDetailGeometry.Margin)
                .width(560.dp)
                .height(MovieDetailGeometry.ActionsBottom),
            verticalArrangement = Arrangement.spacedBy(11.dp, Alignment.Bottom)
        ) {
            val titleStyle = detailTitleStyle(item.title)
            PlexTitleLogoOrText(
                title = item.title,
                logoUrl = item.logoUrl,
                logoState = logoState,
                maxWidth = TITLE_MAX_WIDTH,
                minHeight = 36.dp,
                maxHeight = 96.dp, // 2 × 47 sp detail-title (§2, Abnahme 22)
                fallbackStyle = titleStyle
            )
            MetaLine(info.techChips, info.facts, info.rating)
            SynopsisText(item, titleIsLogo = logoState is TitleLogoState.Available, titleStyle = titleStyle)
            Actions(info.actions, actionFocus, onAction, onPrimaryLongPress, onActionsFocusChanged, info.progressPercent, info.remaining)
        }
    }
}

@Composable
internal fun Actions(
    actions: List<DetailAction>,
    actionFocus: List<FocusRequester>,
    onAction: (Int, DetailAction) -> Unit,
    onPrimaryLongPress: () -> Unit,
    onActionsFocusChanged: (Boolean) -> Unit,
    /** Progress (1..99) and remaining time of the resume target; both go into the PLAY button (Joe 2026-12-07). */
    progressPercent: Int = 0,
    remaining: String? = null,
) {
    Row(
        // The resume label is longer than the text column; the row may run past it (the poster starts further right).
        modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true).onFocusChanged { onActionsFocusChanged(it.hasFocus) },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        actions.forEachIndexed { index, action ->
            val resume = action.kind == DetailAction.Kind.PLAY && progressPercent in 1..99
            CinemaPillButton(
                label = action.label,
                primary = action.kind == DetailAction.Kind.PLAY,
                leadingIcon = if (action.kind == DetailAction.Kind.FROM_START) null else Icons.Rounded.PlayArrow,
                onClick = { onAction(index, action) },
                leadingProgress = if (resume) progressPercent / 100f else null,
                secondaryLabel = remaining?.takeIf { resume },
                onLongPress = if (action.kind == DetailAction.Kind.PLAY) onPrimaryLongPress else null,
                modifier = Modifier.focusRequester(actionFocus[index])
            )
        }
    }
}

