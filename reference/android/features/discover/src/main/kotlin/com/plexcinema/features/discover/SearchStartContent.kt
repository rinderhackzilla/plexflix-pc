package com.plexcinema.features.discover

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.NavigationFocusContext
import com.plexcinema.domain.model.UnifiedSearchItem
import com.plexcinema.domain.model.UnifiedSearchSource
import com.plexcinema.domain.usecase.DiscoverFeedResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Row keys of the search start content (M5 12.2 state A, E-S-4, API-S1). */
internal const val SEARCH_START_REQUESTS_KEY = "start_requests_trending"
internal const val SEARCH_START_PLEX_KEY = "start_plex_recent"

/**
 * Start content of the search from data that already exists (API-S1), no new request:
 * - „Beliebt bei Requests“: Discover trending of the same ViewModel, without Plex titles.
 * - „Neu in Plex“: Home's recently added list ([recentInPlex], repository cache).
 * Empty groups are left out. Both are plain search rows, so cards, panel, stage and focus stay as in P4.
 */
internal fun searchStartSections(feed: DiscoverFeedResult, recentInPlex: List<MediaItem>): List<SearchResultSection> {
    val trending = (feed.trendingMovies + feed.trendingSeries)
        .filter { !it.availableInPlex }
        .distinctBy { "${it.item.type}:${it.item.externalIds.tmdbId ?: it.item.id}" }
        .map {
            UnifiedSearchItem(
                item = it.item,
                source = UnifiedSearchSource.SEERR,
                availableInPlex = false,
                canRequest = it.item.availability.isRequestable,
            )
        }
    val recent = recentInPlex.map {
        UnifiedSearchItem(item = it, source = UnifiedSearchSource.PLEX, availableInPlex = true, canRequest = false)
    }
    return listOfNotNull(
        SearchResultSection(SEARCH_START_REQUESTS_KEY, AppText.pick("Beliebt bei Requests", "Popular on Requests"), trending).takeIf { trending.isNotEmpty() },
        SearchResultSection(SEARCH_START_PLEX_KEY, AppText.pick("Neu in Plex", "New in Plex"), recent).takeIf { recent.isNotEmpty() },
    )
}

/**
 * Whether the right column shows the start content instead of search results (12.2 A/B):
 * under 2 characters always; from 2 characters only until the first results of the search are there,
 * so a starting search keeps the start rows while it loads instead of flashing an empty list.
 */
internal fun showsSearchStartContent(query: String, loading: Boolean, hasSearchResults: Boolean): Boolean =
    query.trim().length < 2 || (loading && !hasSearchResults)

/** „Keine Treffer“ (12.2): only „Beliebt bei Requests“ stays below the hint card as a way out. */
internal fun searchNoHitsSections(start: List<SearchResultSection>): List<SearchResultSection> =
    start.filter { it.key == SEARCH_START_REQUESTS_KEY }

/**
 * „Neu in Plex“ for the search (API-S1): loads once per owner via [load] (Home's getRecentlyAdded(), whose
 * repository cache is shared with Home) and never forces a refresh. null = not loaded yet;
 * an error gives an empty row, never an error state of the search.
 */
internal class SearchRecentInPlexSource(private val load: suspend () -> AppResult<List<MediaItem>>) {
    private val _items = MutableStateFlow<List<MediaItem>?>(null)
    val items: StateFlow<List<MediaItem>?> = _items.asStateFlow()
    private var started = false

    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        scope.launch { _items.value = (load() as? AppResult.Success)?.data.orEmpty() }
    }
}

/**
 * Whether a query change shows loading at once (M5 P5) or only after the debounce. A refresh of the same query with
 * hits keeps its results on screen without a loading flip, so the focus restore after a detail page is not cut off.
 */
internal fun searchLoadingStartsAtOnce(previousQuery: String, newQuery: String, hasResults: Boolean): Boolean =
    !(newQuery == previousQuery && hasResults)

/**
 * K-1/K-3: identity of what the right column shows — the start rows, „no hits“ or the results of one query.
 * A new identity starts the list and every row at the beginning; positions of an earlier query never carry over.
 * A refresh of the same query (return, progress) keeps its identity and with it the positions.
 * The start rows shown while a query loads are their own identity too: a row scrolled then (e.g. by the focus hop
 * when the Fire TV keyboard closes) must not come back scrolled after the field is cleared.
 */
internal fun searchContentEpoch(query: String, showsStart: Boolean, showsNoHits: Boolean): String = when {
    showsStart -> "start:${query.trim()}"
    showsNoHits -> "no_hits:${query.trim()}"
    else -> "results:${query.trim()}"
}

/** K-1: the list goes back to the top only without focus in the results and without a return restore in progress. */
internal fun resetsSearchScroll(resultsFocused: Boolean, restorePending: Boolean): Boolean = !resultsFocused && !restorePending

/**
 * K-1: the saved return position of a row applies only to the row it was saved in, and only for the query it was
 * saved with. Every other row of every other query starts at its first card.
 */
/**
 * K-1: a row position saved while the row left the screen comes back only within the same content identity;
 * from another identity the row starts at its first card ([SearchRowPosition.restoreFor] is null).
 */
internal data class SearchRowPosition(val epoch: String, val index: Int, val offset: Int) {
    fun restoreFor(currentEpoch: String): SearchRowPosition? = takeIf { it.epoch == currentEpoch }
}

internal fun searchRowRestore(restore: NavigationFocusContext?, sectionKey: String, query: String): NavigationFocusContext? =
    restore?.takeIf { it.containerId == sectionKey && it.extraState?.trim() == query.trim() }

/**
 * K-1/K-3: when the Fire TV keyboard closes, the system briefly focuses a card and scrolls list and row to it.
 * If the shown content changed while the keyboard was open, the user never navigated it: it goes back to its start.
 * Unchanged content (keyboard opened and closed without a new query) keeps the positions the user left.
 */
internal fun resetsAfterImeHop(epochAtEditStart: String?, currentEpoch: String): Boolean = epochAtEditStart != currentEpoch
