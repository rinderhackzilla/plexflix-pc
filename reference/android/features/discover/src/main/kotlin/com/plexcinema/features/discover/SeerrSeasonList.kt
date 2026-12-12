package com.plexcinema.features.discover

import com.plexcinema.core.designsystem.components.focusRing
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.CinemaPillButton
import com.plexcinema.core.designsystem.components.RequestsStatusSymbolIcon
import com.plexcinema.core.designsystem.components.requestsStatusColor
import com.plexcinema.core.designsystem.components.requestsStatusLabelRes
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.CinemaTheme
import com.plexcinema.domain.model.SeerrTvSeason
import com.plexcinema.domain.usecase.RequestsStatusPolicy

/** Geometry of the season list (design 11.3): rows 58 dp, gap 8 dp, title 11 dp above the first row. */
internal object SeerrSeasonListGeometry {
    val RowHeight = 58.dp
    val RowGap = 8.dp
    val TitleBlock = 35.dp
    val Width = 560.dp
}

/**
 * „Staffeln“ on the Requests series page (M5 SE3, design 11.3 / 11.6). A list instead of pills, because every season
 * has its own status and its own selection. Selection and request run through [SeerrSeasonSelectionPolicy] in the
 * ViewModel; this composable only shows and reports.
 *
 * Focus: UP/DOWN through every row, including rows that cannot be selected (their status stays readable).
 * UP from the first row goes to [upTarget] (the hero action), DOWN from the last row into the action row.
 */
@Composable
internal fun SeerrSeasonList(
    seasons: List<SeerrTvSeason>,
    selected: Set<Int>,
    /** A6 (H4): false while the title is not confirmed absent from Plex: no row can be selected or requested. */
    requestsAllowed: Boolean,
    rowFocus: List<FocusRequester>,
    requestFocus: FocusRequester,
    upTarget: FocusRequester?,
    sending: Boolean,
    onToggle: (SeerrTvSeason) -> Unit,
    onRowFocused: (Int) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstSpecial = seasons.indexOfFirst { it.isSpecial }
    val hasRequestable = requestsAllowed && seasons.any { it.isSelectableForRequest && !it.isSpecial }
    val validCount = if (requestsAllowed) seasons.count { it.seasonNumber in selected && it.isSelectableForRequest } else 0
    Column(modifier = modifier.width(SeerrSeasonListGeometry.Width)) {
        Text(
            text = stringResource(DesignR.string.detail_seasons_heading),
            style = CinemaTheme.typography.sectionTitle,
            modifier = Modifier.height(24.dp)
        )
        Spacer(Modifier.height(11.dp))
        seasons.forEachIndexed { index, season ->
            if (index == firstSpecial && index > 0) {
                // Specials last, after a hairline, with the note that „Alle Staffeln“ leaves them out (11.3).
                Box(
                    Modifier
                        .padding(vertical = 4.dp)
                        .width(SeerrSeasonListGeometry.Width)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.10f))
                )
                Text(
                    text = stringResource(DesignR.string.seerr_specials_hint),
                    color = CinemaColors.TextMuted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            SeerrSeasonRow(
                requestsAllowed = requestsAllowed,
                season = season,
                selected = season.seasonNumber in selected,
                modifier = Modifier
                    .focusRequester(rowFocus[index])
                    .then(if (index == 0 && upTarget != null) Modifier.focusProperties { up = upTarget } else Modifier),
                onFocused = { onRowFocused(index) },
                onToggle = { if (!sending) onToggle(season) }
            )
            if (index < seasons.lastIndex) Spacer(Modifier.height(SeerrSeasonListGeometry.RowGap))
        }
        Spacer(Modifier.height(16.dp))
        // Action row (11.3): „Anfragen (n)“ only with a selection, „Alle Staffeln“, „Auswahl leeren“ only with a selection.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (validCount > 0) {
                CinemaPillButton(
                    label = stringResource(DesignR.string.seerr_action_request_count, validCount),
                    primary = true,
                    leadingIcon = Icons.Rounded.Add,
                    onClick = { if (!sending) onRequest() },
                    modifier = Modifier.focusRequester(requestFocus)
                )
            }
            if (hasRequestable) {
                CinemaPillButton(
                    label = stringResource(DesignR.string.seerr_action_all_seasons),
                    primary = false,
                    onClick = onSelectAll
                )
            }
            if (validCount > 0) {
                CinemaPillButton(
                    label = stringResource(DesignR.string.seerr_action_clear_selection),
                    primary = false,
                    onClick = onClear
                )
            }
        }
    }
}

/**
 * One season row (design 11.3): 58 dp, radius 14. Left the selection box (22 dp, radius 6) for requestable seasons,
 * otherwise the Requests status symbol; name Inter 15/20 600 and a caption with year and episode count; the status
 * word right in 13 sp. Focus like the episode row: surface 80 % with a 2 dp `focus` contour.
 * Status word, symbol and colour come only from [RequestsStatusPolicy] (REQ-003).
 */
@Composable
private fun SeerrSeasonRow(
    season: SeerrTvSeason,
    selected: Boolean,
    requestsAllowed: Boolean,
    onFocused: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val surface by animateColorAsState(
        if (focused) CinemaColors.SurfaceElevated.copy(alpha = 0.80f) else Color.Transparent,
        tween(180),
        label = "seasonRowSurface"
    )
    val selectable = requestsAllowed && season.isSelectableForRequest
    val kind = RequestsStatusPolicy.kindOf(season.status)
    val statusText = when {
        // A6: Seerr would allow it, but the Plex availability is not confirmed; never „Anfragbar“.
        !requestsAllowed && season.isSelectableForRequest -> stringResource(DesignR.string.state_availability_unknown)
        !selectable -> stringResource(requestsStatusLabelRes(kind))
        selected -> stringResource(DesignR.string.seerr_season_selected)
        else -> stringResource(DesignR.string.seerr_season_requestable)
    }
    val statusColor = when {
        !selectable -> requestsStatusColor(kind.tone)
        selected -> CinemaColors.TextPrimary
        else -> CinemaColors.TextMuted
    }
    val name = seasonDisplayName(season)
    val caption = listOfNotNull(
        season.airDate?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) },
        season.episodeCount.takeIf { it > 0 }?.let { stringResource(DesignR.string.detail_episodes_count, it) }
    ).joinToString("  ")

    Row(
        modifier = modifier
            .width(SeerrSeasonListGeometry.Width)
            .height(SeerrSeasonListGeometry.RowHeight)
            .focusRing(visible = focused, color = CinemaColors.FocusRing, shape = shape)
            .clip(shape)
            .background(surface)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            // One focus target per row; rows that cannot be selected stay reachable, OK does nothing there.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (selectable) onToggle()
            }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (selectable) {
                val boxShape = RoundedCornerShape(6.dp)
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(boxShape)
                        .background(if (selected) CinemaColors.TextPrimary else Color.Transparent)
                        .border(1.5.dp, if (selected) CinemaColors.TextPrimary else Color.White.copy(alpha = 0.50f), boxShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = CinemaColors.Obsidian, modifier = Modifier.size(16.dp))
                    }
                }
            } else {
                RequestsStatusSymbolIcon(kind.symbol, requestsStatusColor(kind.tone), Modifier.size(18.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                color = CinemaColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (caption.isNotBlank()) {
                Text(
                    text = caption,
                    color = CinemaColors.TextMuted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
        Text(
            text = statusText,
            color = statusColor,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

/** „Staffel 2“, or „Staffel 2 · Name“ when Seerr has a real name; specials as „Specials“. */
@Composable
private fun seasonDisplayName(season: SeerrTvSeason): String {
    if (season.isSpecial) return stringResource(DesignR.string.detail_specials_label)
    val prefix = stringResource(DesignR.string.detail_season_label, season.seasonNumber)
    val generic = season.name.isBlank() ||
        season.name.equals("Season ${season.seasonNumber}", ignoreCase = true) ||
        season.name.equals("Staffel ${season.seasonNumber}", ignoreCase = true)
    return if (generic) prefix else "$prefix · ${season.name}"
}
