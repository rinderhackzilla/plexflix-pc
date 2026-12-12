package com.plexcinema.features.browse

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.toMutableStateMap
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.plexcinema.domain.usecase.HomeRowPolicy

/**
 * Focus memory of the Home rows: UP/DOWN enters a row at its card from [HomeRowPolicy.entryCard].
 * Card keys are the LazyRow item keys and unique across rows.
 */
internal class HomeRowFocus(private val lastCardByRow: SnapshotStateMap<String, String>) {
    private val requesters = mutableMapOf<String, FocusRequester>()

    private fun requester(cardKey: String) = requesters.getOrPut(cardKey) { FocusRequester() }

    /** For the LazyRow: one focus group over the full width, entered at the remembered card. */
    @OptIn(ExperimentalComposeUiApi::class)
    fun row(rowId: String, state: LazyListState): Modifier = Modifier
        .fillMaxWidth()
        .focusProperties {
            enter = {
                val visible = state.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                    (info.key as? String)?.let { it to info.offset }
                }
                HomeRowPolicy.entryCard(lastCardByRow[rowId], visible)?.let { requesters[it] } ?: FocusRequester.Default
            }
        }
        .focusGroup()

    /** For every card of a row. */
    fun card(rowId: String, cardKey: String): Modifier = Modifier
        .focusRequester(requester(cardKey))
        .onFocusChanged { if (it.hasFocus) lastCardByRow[rowId] = cardKey }

    /** Index of the remembered card in [cardKeys], the first card without one. */
    fun entryIndex(rowId: String, cardKeys: List<String>): Int =
        cardKeys.indexOf(lastCardByRow[rowId]).coerceAtLeast(0)
}

/** Saved with the screen, so the rows keep their card after a detail page like they keep their scroll position. */
@Composable
internal fun rememberHomeRowFocus(): HomeRowFocus {
    val lastCardByRow = rememberSaveable(
        saver = Saver<SnapshotStateMap<String, String>, HashMap<String, String>>(
            save = { HashMap(it) },
            restore = { saved -> saved.map { it.key to it.value }.toMutableStateMap() }
        )
    ) { emptyList<Pair<String, String>>().toMutableStateMap() }
    return remember(lastCardByRow) { HomeRowFocus(lastCardByRow) }
}

/**
 * Scroll distances of the page below this (in px) are dropped. The focused card grows by 1.5 %, so the TV pivot
 * computed a slightly different target on every sideways step and nudged the whole page by a pixel or two.
 * Real moves (to another row) are hundreds of px.
 */
internal const val PAGE_NUDGE_PX = 24f

/**
 * The top row is used with the page at the top, where a visible card never scrolls its row. Coming back from below,
 * the page is not at the top yet and the TV pivot would shift the row; [staysPut] keeps the same rule for it.
 * Wraps the row inside its list item, so the vertical scrolling of the page is untouched.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeRowScroll(staysPut: Boolean, content: @Composable () -> Unit) {
    val page = LocalBringIntoViewSpec.current
    val spec = remember(page, staysPut) {
        if (!staysPut) {
            page
        } else {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                    if (offset >= 0f && offset + size <= containerSize) {
                        0f
                    } else {
                        page.calculateScrollDistance(offset, size, containerSize)
                    }
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}
