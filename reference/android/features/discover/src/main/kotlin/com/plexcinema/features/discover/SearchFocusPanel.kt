package com.plexcinema.features.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.R as DesignR
import com.plexcinema.core.designsystem.components.RequestsStatusSymbolIcon
import com.plexcinema.core.designsystem.components.cardStatusLabelRes
import com.plexcinema.core.designsystem.components.requestsStatusColor
import com.plexcinema.core.designsystem.environment.ChromaticHeroBackdrop
import com.plexcinema.core.designsystem.environment.RouteEnvironments
import com.plexcinema.core.designsystem.theme.CinemaColors
import com.plexcinema.core.designsystem.theme.ManropeFontFamily
import com.plexcinema.domain.model.FocusableSectionSnapshot
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.UnifiedSearchItem
import com.plexcinema.domain.model.UnifiedSearchSource
import com.plexcinema.domain.usecase.RequestsStatusKind
import com.plexcinema.domain.usecase.RequestsStatusPolicy
import kotlinx.coroutines.delay

/**
 * What the search focus panel shows for the focused hit (M5 12.2, 12.3). Only existing data:
 * missing values stay null and are left out, nothing is invented.
 *
 * [status] null = Plex title („In deiner Mediathek“), else the Requests state from [RequestsStatusPolicy].
 * No operating hints (Joe 2026-12-07).
 */
internal data class SearchFocusPanelData(
    val title: String,
    val year: Int?,
    val type: MediaType,
    val runtimeMinutes: Int?,
    val genre: String?,
    val status: RequestsStatusKind?,
    val overview: String?,
)

internal fun searchFocusPanelData(entry: UnifiedSearchItem): SearchFocusPanelData {
    val isPlex = entry.source == UnifiedSearchSource.PLEX || entry.availableInPlex
    val item = entry.item
    return SearchFocusPanelData(
        title = item.title,
        year = item.year,
        type = item.type,
        runtimeMinutes = item.runtimeMinutes?.takeIf { it > 0 },
        genre = item.genre?.takeIf { it.isNotBlank() },
        status = if (isPlex) null else RequestsStatusPolicy.kindOf(item.availability),
        overview = item.overview.takeIf { it.isNotBlank() },
    )
}

/** BACK chain of the search (12.4, E-S-6). Step 1 (keyboard) is handled by the system and the editing state. */
internal enum class SearchBackStep { FOCUS_FIELD, CLEAR_TEXT, LEAVE }

internal fun resolveSearchBack(focusInResults: Boolean, query: String): SearchBackStep = when {
    focusInResults -> SearchBackStep.FOCUS_FIELD
    query.isNotEmpty() -> SearchBackStep.CLEAR_TEXT
    else -> SearchBackStep.LEAVE
}

/** Where focus goes when the result list changes while it stands in the results (12.4). */
internal sealed interface SearchResultsFocus {
    /** The title is still there: focus stays (LazyRow keys keep it). */
    data object Keep : SearchResultsFocus
    /** The title is gone: first hit of its row. */
    data class FirstOfSection(val sectionKey: String, val itemId: String) : SearchResultsFocus
    /** Its row is gone too: back into the field. */
    data object Field : SearchResultsFocus
}

internal fun resolveSearchResultsFocus(
    sectionKey: String,
    itemId: String,
    sections: List<FocusableSectionSnapshot>,
): SearchResultsFocus {
    val row = sections.firstOrNull { it.sectionId == sectionKey }?.itemIds.orEmpty()
    if (itemId in row) return SearchResultsFocus.Keep
    val first = row.firstOrNull()
    return if (first != null) SearchResultsFocus.FirstOfSection(sectionKey, first) else SearchResultsFocus.Field
}

/** The focused hit: row key and [stableFocusId]. Held in a State that only panel and stage read. */
internal data class SearchFocusedHit(val sectionKey: String, val itemId: String)

internal fun List<SearchResultSection>.findHit(hit: SearchFocusedHit?): UnifiedSearchItem? =
    hit?.let { h -> firstOrNull { it.key == h.sectionKey }?.items?.firstOrNull { it.stableFocusId() == h.itemId } }

/** Focus panel under the search field (M5 12.2): title, meta line, status line, overview, key hint. */
@Composable
internal fun SearchFocusPanel(data: SearchFocusPanelData, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = data.title,
            color = CinemaColors.TextPrimary,
            fontFamily = ManropeFontFamily,
            fontSize = 20.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = listOfNotNull(
            data.year?.toString(),
            stringResource(if (data.type == MediaType.SERIES) DesignR.string.media_type_series else DesignR.string.media_type_movie),
            data.runtimeMinutes?.let { stringResource(DesignR.string.meta_runtime_min, it) },
            data.genre,
        ).joinToString(" · ")
        Text(text = meta, color = CinemaColors.TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val status = data.status
            if (status != null) {
                RequestsStatusSymbolIcon(status.symbol, requestsStatusColor(status.tone), Modifier.size(15.dp))
            }
            Text(
                text = stringResource(cardStatusLabelRes(status)),
                color = if (status != null) requestsStatusColor(status.tone) else CinemaColors.TextPrimary.copy(alpha = .86f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        data.overview?.let {
            Text(
                text = it,
                color = CinemaColors.TextMuted,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Opacity of the search stage over the fixed room (12.2). */
internal const val SEARCH_STAGE_ALPHA = 0.62f

/**
 * Background of the search: the fixed Search room (Deep Indigo → Smoke Plum). Joe 2026-12-07: for performance
 * the stage no longer follows the focused hit, so focus moves load no backdrop.
 */
@Composable
internal fun SearchArtworkStage() {
    ChromaticHeroBackdrop(
        item = null,
        routeEnvironment = RouteEnvironments.Search,
        posterOnStage = false,
        modifier = Modifier.graphicsLayer { alpha = SEARCH_STAGE_ALPHA },
    )
}

/** Panel slot under the search field: shows the focused hit while it is still in the results. */
@Composable
internal fun SearchFocusPanelSlot(
    focusedHit: State<SearchFocusedHit?>,
    sections: List<SearchResultSection>,
    modifier: Modifier = Modifier,
) {
    val entry = sections.findHit(focusedHit.value) ?: return
    val data = remember(entry) { searchFocusPanelData(entry) }
    SearchFocusPanel(data, modifier)
}
