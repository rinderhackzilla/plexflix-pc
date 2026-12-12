package com.plexcinema.features.browse

import com.plexcinema.core.designsystem.components.focusRing
import com.plexcinema.core.designsystem.components.DeckButtonColors
import com.plexcinema.core.designsystem.detail.MovieDetailGeometry
import com.plexcinema.core.designsystem.detail.PosterOnlyArtwork
import com.plexcinema.core.designsystem.detail.detailTitleStyle
import com.plexcinema.core.designsystem.detail.TITLE_MAX_WIDTH
import com.plexcinema.core.designsystem.detail.SynopsisText
import com.plexcinema.core.designsystem.detail.MetaLine
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.components.PlexTitleLogoOrText
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.domain.artwork.ArtworkPalette
import com.plexcinema.domain.model.DetailAction
import com.plexcinema.domain.model.DetailLabels
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.Season
import com.plexcinema.domain.model.label
import com.plexcinema.domain.model.SeriesHeroInfo
import com.plexcinema.domain.usecase.TitleLogoState

/**
 * Hero of the series detail (design 10.4): like the movie hero, plus the line „Als Nächstes“ with the
 * target episode between synopsis and actions. The actions' lower edge stays at 412 dp; the block grows upwards.
 */
@Composable
internal fun SeriesDetailHero(
    item: MediaItem,
    logoState: TitleLogoState,
    info: SeriesHeroInfo,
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
            // Joe 2026-12-07: episode code, progress and remaining time live in the play button („S01E03 Fortsetzen“).
            if (info.actions.isNotEmpty()) {
                Actions(info.actions, actionFocus, onAction, onPrimaryLongPress, onActionsFocusChanged, info.progressPercent, info.remaining)
            }
        }
    }
}

/**
 * Season bar (design 10.4): pills 40 dp, gap 10 dp, name in `button`, episode count in `caption`.
 * Focus selects (the list swaps after the focus delay), so LEFT/RIGHT change the season while the focus
 * stays on the bar. All pills are composed (plain scrolling row), so every pill can take focus.
 */
@Composable
internal fun SeasonBar(
    seasons: List<Season>,
    selectedSeasonNumber: Int?,
    pillFocus: Map<Int, FocusRequester>,
    room: ArtworkPalette?,
    onFocusSeason: (Int) -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = MovieDetailGeometry.Margin, vertical = 4.dp)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> { onUp(); true }
                    Key.DirectionDown -> { onDown(); true }
                    else -> false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        seasons.forEach { season ->
            SeasonPill(
                season = season,
                selected = season.seasonNumber == selectedSeasonNumber,
                room = room,
                modifier = Modifier
                    .then(pillFocus[season.seasonNumber]?.let { Modifier.focusRequester(it) } ?: Modifier)
                    .onFocusChanged { if (it.isFocused) onFocusSeason(season.seasonNumber) }
            )
        }
    }
}

@Composable
private fun SeasonPill(season: Season, selected: Boolean, room: ArtworkPalette?, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val velvet = room?.let { Color(it.velvet) } ?: CinemaColors.Obsidian
    val fill = when {
        focused -> DeckButtonColors.Focused // TV OS Deck: white in focus, like every pill
        selected -> Color.White.copy(alpha = .17f)
        else -> velvet.copy(alpha = .46f)
    }
    Row(
        modifier = modifier
            .height(40.dp)
            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(fill)
            .border(1.dp, if (focused) Color.Transparent else DeckButtonColors.Hairline, RoundedCornerShape(20.dp))
            .focusable(interactionSource = interaction)
            .padding(horizontal = 21.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = season.label(), color = DeckButtonColors.content(focused), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        if (season.episodes.isNotEmpty()) {
            Text(
                text = season.episodes.size.toString(),
                color = if (focused) DeckButtonColors.OnFocused.copy(alpha = .7f) else Color.White.copy(alpha = .66f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
