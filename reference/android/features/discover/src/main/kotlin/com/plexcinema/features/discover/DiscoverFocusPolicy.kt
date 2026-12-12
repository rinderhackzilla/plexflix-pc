package com.plexcinema.features.discover

import com.plexcinema.domain.model.ContextualFocusFallbackPolicy
import com.plexcinema.domain.model.FocusFallbackTarget
import com.plexcinema.domain.model.FocusableSectionSnapshot
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.usecase.DiscoverFeedResult
import com.plexcinema.domain.usecase.DiscoverItem

internal data class DiscoverPresentationFeed(
    val heroItems: List<DiscoverItem> = emptyList(),
    val trendingMovies: List<DiscoverItem> = emptyList(),
    val trendingSeries: List<DiscoverItem> = emptyList(),
    val popularMovies: List<DiscoverItem> = emptyList(),
    val requests: List<SeerrRequest> = emptyList(),
    val trendingError: String? = null,
    val requestsError: String? = null
) {
    val hasAnyContent: Boolean
        get() = heroItems.isNotEmpty() ||
            trendingMovies.isNotEmpty() ||
            trendingSeries.isNotEmpty() ||
            popularMovies.isNotEmpty() ||
            requests.isNotEmpty()
}

/**
 * Ziel des Initial- oder Restore-Fokus auf der Discover-Seite.
 */
/** One laid-out item of the Discover list (key, offset and size from the list's layout info). */
internal data class DiscoverVisibleListItem(val key: Any, val offset: Int, val size: Int)

internal sealed interface DiscoverFocusTarget {
    data class MediaItemTarget(
        val sectionId: String,
        val itemId: String,
        val indexInSection: Int
    ) : DiscoverFocusTarget

    /** Feed lädt noch und hat noch keine fokussierbaren Medien – Fokus nicht vorzeitig setzen. */
    data object WaitForContent : DiscoverFocusTarget

    /** Empty state (not loading): focus rests on the empty-state card; the page has no header action. */
    data object EmptyFallback : DiscoverFocusTarget
}

/**
 * Stabiler Fokus-Ursprung vor dem Öffnen des Seerr-Request-Dialogs.
 * Orientiert sich an der UX-009-Snapshot-Architektur ([ContextualFocusFallbackPolicy]).
 */
internal data class DiscoverDialogFocusOrigin(
    val originKey: String,
    val sectionId: String,
    val itemId: String,
    val indexInSection: Int,
    val verticalIndex: Int,
    val verticalOffset: Int,
    val horizontalIndex: Int,
    val horizontalOffset: Int,
    val sectionsAtCapture: List<FocusableSectionSnapshot>
)

/**
 * Deterministisches Fokusziel innerhalb des [SeerrRequestDialog].
 */
internal enum class SeerrDialogFocusTarget {
    FIRST_SELECTABLE_SEASON,
    PRIMARY_ACTION,
    CONFIRM_ACTION,
    RETRY_SEASONS,
    CLOSE_ACTION
}

/**
 * Zentrale, rein funktionale Fokus-Policy für die Discover-Seite und den Seerr-Request-Dialog.
 *
 * Vermeidet konkurrierende FocusRequester, leere Fokusziele während des Ladens sowie Fokusverlust
 * nach dem Öffnen/Schließen des Request-Dialogs oder nach In-Place-Statuswechseln.
 */
internal object DiscoverFocusPolicy {

    const val SECTION_TRENDING_MOVIES = "trending_movies"
    const val SECTION_TRENDING_SERIES = "trending_series"
    const val SECTION_POPULAR_MOVIES = "popular_movies"
    const val SECTION_REQUESTS = "discover_requests"
    private const val HERO_PER_TYPE_LIMIT = 3

    /**
     * Filtert alle bereits auf dem Plex-Server verfügbaren Titel heraus,
     * extrahiert die jeweils ersten 3 Trending-Filme und -Serien für den Hero-Slider
     * und belässt die übrigen Titel in den regulären Poster-Reihen.
     * Joe 2026-12-07: no „Beliebte Serien“ row; popular series from the feed are not shown on Discover.
     */
    fun buildPresentationFeed(feed: DiscoverFeedResult): DiscoverPresentationFeed {
        val nonPlexTrendingMovies = feed.trendingMovies.filterNot { it.availableInPlex }
        val nonPlexTrendingSeries = feed.trendingSeries.filterNot { it.availableInPlex }
        val nonPlexPopularMovies = feed.popularMovies.filterNot { it.availableInPlex }

        val heroMovies = nonPlexTrendingMovies.take(HERO_PER_TYPE_LIMIT)
        val heroSeries = nonPlexTrendingSeries.take(HERO_PER_TYPE_LIMIT)
        val heroItems = buildList {
            val maxCount = maxOf(heroMovies.size, heroSeries.size)
            for (i in 0 until maxCount) {
                heroMovies.getOrNull(i)?.let(::add)
                heroSeries.getOrNull(i)?.let(::add)
            }
        }

        return DiscoverPresentationFeed(
            heroItems = heroItems,
            trendingMovies = nonPlexTrendingMovies.drop(heroMovies.size),
            trendingSeries = nonPlexTrendingSeries.drop(heroSeries.size),
            popularMovies = nonPlexPopularMovies,
            requests = feed.requests,
            trendingError = feed.trendingError,
            requestsError = feed.requestsError
        )
    }

    fun buildSectionSnapshots(
        feed: DiscoverFeedResult,
        requestItemIds: List<String> = feed.requests.map { "seerr-req:${it.requestId}" }
    ): List<FocusableSectionSnapshot> = buildList {
        if (feed.trendingMovies.isNotEmpty()) {
            add(FocusableSectionSnapshot(SECTION_TRENDING_MOVIES, feed.trendingMovies.map { it.item.id }))
        }
        if (feed.trendingSeries.isNotEmpty()) {
            add(FocusableSectionSnapshot(SECTION_TRENDING_SERIES, feed.trendingSeries.map { it.item.id }))
        }
        if (feed.popularMovies.isNotEmpty()) {
            add(FocusableSectionSnapshot(SECTION_POPULAR_MOVIES, feed.popularMovies.map { it.item.id }))
        }
        if (requestItemIds.isNotEmpty()) {
            add(FocusableSectionSnapshot(SECTION_REQUESTS, requestItemIds))
        }
    }

    fun buildPresentationSectionSnapshots(
        feed: DiscoverPresentationFeed,
        requestItemIds: List<String> = feed.requests.map { "seerr-req:${it.requestId}" }
    ): List<FocusableSectionSnapshot> = buildList {
        if (feed.trendingMovies.isNotEmpty()) {
            add(FocusableSectionSnapshot(SECTION_TRENDING_MOVIES, feed.trendingMovies.map { it.item.id }))
        }
        if (feed.trendingSeries.isNotEmpty()) {
            add(FocusableSectionSnapshot(SECTION_TRENDING_SERIES, feed.trendingSeries.map { it.item.id }))
        }
        if (feed.popularMovies.isNotEmpty()) {
            add(FocusableSectionSnapshot(SECTION_POPULAR_MOVIES, feed.popularMovies.map { it.item.id }))
        }
        if (requestItemIds.isNotEmpty()) {
            add(FocusableSectionSnapshot(SECTION_REQUESTS, requestItemIds))
        }
    }

    /**
     * M5 K3: on re-entry (sidebar → „Entdecken“) the page comes back with its saved scroll position. Hero and first
     * row are then off screen and not composed, so focus goes to the first visible element; the scroll stays.
     */
    fun focusesVisibleContentFirst(firstVisibleItemIndex: Int): Boolean = firstVisibleItemIndex > 0

    /** V3: upper bound for waiting on the restored list layout before the re-entry focus gives up. */
    const val REENTRY_LAYOUT_WAIT_MS = 1_000L

    /** V3: attempts (one per frame) for the re-entry card to take focus once it is chosen. */
    const val REENTRY_FOCUS_FRAMES = 10

    /** Key of a poster row in the Discover list; the screen uses it, so the reverse lookup cannot drift. */
    fun listKeyFor(sectionId: String): String =
        if (sectionId == SECTION_REQUESTS) SECTION_REQUESTS else "discover_$sectionId"

    private val SECTION_IDS = listOf(
        SECTION_TRENDING_MOVIES, SECTION_TRENDING_SERIES, SECTION_POPULAR_MOVIES, SECTION_REQUESTS
    )

    fun sectionIdForListKey(key: Any?): String? = SECTION_IDS.firstOrNull { listKeyFor(it) == key }

    /**
     * V3: focus target on re-entry with a restored scroll position. A real card in a visible poster row, so the
     * focus is visible and DOWN/UP work from there; the container itself cannot hold focus.
     * Row choice: first poster row fully inside the viewport, else the first one whose top is visible, else the first
     * visible one. Card: [firstVisibleIndexInRow] (the row's first fully visible card), clamped to the row.
     * `null` while the list has not laid out any poster row yet.
     */
    fun reentryFocusTarget(
        visibleItems: List<DiscoverVisibleListItem>,
        viewportStart: Int,
        viewportEnd: Int,
        sections: List<FocusableSectionSnapshot>,
        firstVisibleIndexInRow: (String) -> Int?
    ): DiscoverFocusTarget.MediaItemTarget? {
        val rows = visibleItems.mapNotNull { item ->
            val section = sectionIdForListKey(item.key)?.let { id -> sections.firstOrNull { it.sectionId == id } }
            section?.takeIf { it.itemIds.isNotEmpty() }?.let { it to item }
        }
        val (section, _) = rows.firstOrNull { (_, i) -> i.offset >= viewportStart && i.offset + i.size <= viewportEnd }
            ?: rows.firstOrNull { (_, i) -> i.offset >= viewportStart }
            ?: rows.firstOrNull()
            ?: return null
        val index = (firstVisibleIndexInRow(section.sectionId) ?: 0).coerceIn(0, section.itemIds.lastIndex)
        return DiscoverFocusTarget.MediaItemTarget(section.sectionId, section.itemIds[index], index)
    }

    /**
     * Ermittelt das deterministische Initial-Fokusziel beim Öffnen von Discover:
     * - Immer das erste tatsächlich vorhandene Medienelement (Index 0 der ersten nicht-leeren Sektion).
     * - Während initiales Laden ohne Inhalt läuft: [DiscoverFocusTarget.WaitForContent].
     * - Bei leerem Zustand ohne laufendes Laden: [DiscoverFocusTarget.EmptyFallback].
     */
    fun resolveInitialFocusTarget(
        sections: List<FocusableSectionSnapshot>,
        loading: Boolean
    ): DiscoverFocusTarget {
        val firstSection = sections.firstOrNull { it.itemIds.isNotEmpty() }
        if (firstSection != null) {
            return DiscoverFocusTarget.MediaItemTarget(
                sectionId = firstSection.sectionId,
                itemId = firstSection.itemIds.first(),
                indexInSection = 0
            )
        }
        return if (loading) {
            DiscoverFocusTarget.WaitForContent
        } else {
            DiscoverFocusTarget.EmptyFallback
        }
    }

    /**
     * Ermittelt das nächste Medienelement bei DPAD_DOWN vom gegebenen Ausgangspunkt
     * (erste Karte der unmittelbar folgenden nicht-leeren Sektion).
     */
    fun resolveDpadDownTarget(
        currentSectionId: String,
        currentIndexInSection: Int,
        sections: List<FocusableSectionSnapshot>
    ): DiscoverFocusTarget.MediaItemTarget? {
        val nonEmpty = sections.filter { it.itemIds.isNotEmpty() }
        val sectionIdx = nonEmpty.indexOfFirst { it.sectionId == currentSectionId }
        if (sectionIdx < 0 || sectionIdx + 1 >= nonEmpty.size) return null
        val nextSection = nonEmpty[sectionIdx + 1]
        val clampedIdx = currentIndexInSection.coerceIn(0, nextSection.itemIds.lastIndex)
        return DiscoverFocusTarget.MediaItemTarget(
            sectionId = nextSection.sectionId,
            itemId = nextSection.itemIds[clampedIdx],
            indexInSection = clampedIdx
        )
    }

    /**
     * Erstellt einen UX-009-kompatiblen Ursprungs-Snapshot vor dem Öffnen eines Request-Dialogs.
     */
    fun captureDialogOrigin(
        originKey: String,
        sectionId: String,
        itemId: String,
        verticalIndex: Int,
        verticalOffset: Int,
        horizontalIndex: Int,
        horizontalOffset: Int,
        sections: List<FocusableSectionSnapshot>
    ): DiscoverDialogFocusOrigin {
        val section = sections.firstOrNull { it.sectionId == sectionId }
        val resolvedIdx = section?.itemIds?.indexOf(itemId)?.takeIf { it >= 0 } ?: 0
        return DiscoverDialogFocusOrigin(
            originKey = originKey,
            sectionId = sectionId,
            itemId = itemId,
            indexInSection = resolvedIdx,
            verticalIndex = verticalIndex.coerceAtLeast(0),
            verticalOffset = verticalOffset.coerceAtLeast(0),
            horizontalIndex = horizontalIndex.coerceAtLeast(0),
            horizontalOffset = horizontalOffset.coerceAtLeast(0),
            sectionsAtCapture = sections
        )
    }

    /**
     * Löst das Fokus-Wiederherstellungsziel nach dem Schließen des Request-Dialogs auf.
     * Nutzt direkt [ContextualFocusFallbackPolicy.resolveTarget] aus UX-009.2/UX-009.4:
     * 1. Ursprüngliches Item über stabile ID, falls noch vorhanden.
     * 2. Sonst gleiche Position / Nachbarelement in derselben Sektion.
     * 3. Sonst Fallback auf erste verfügbare Sektion oder [DiscoverFocusTarget.EmptyFallback].
     */
    fun resolveDialogRestoreTarget(
        origin: DiscoverDialogFocusOrigin,
        currentSections: List<FocusableSectionSnapshot>
    ): DiscoverFocusTarget {
        // 1. Direkter Treffer über stabile Item-ID in derselben Sektion (In-Place-Update / Abbruch)
        val sameSection = currentSections.firstOrNull { it.sectionId == origin.sectionId }
        if (sameSection != null) {
            val exactIdx = sameSection.itemIds.indexOf(origin.itemId)
            if (exactIdx >= 0) {
                return DiscoverFocusTarget.MediaItemTarget(
                    sectionId = sameSection.sectionId,
                    itemId = origin.itemId,
                    indexInSection = exactIdx
                )
            }
        }

        // 2. UX-009 Fallback-Kette (gleiche Position / Nachbar / nächste Sektion)
        val ux009Snapshot = ContextualFocusFallbackPolicy.captureSnapshot(
            originKey = origin.originKey,
            sectionId = origin.sectionId,
            itemId = origin.itemId,
            sections = origin.sectionsAtCapture,
            capturedProgressVersion = 0L
        )
        val fallback = ux009Snapshot?.let { ContextualFocusFallbackPolicy.resolveTarget(it, currentSections) }
        return when (fallback) {
            is FocusFallbackTarget.Item -> DiscoverFocusTarget.MediaItemTarget(
                sectionId = fallback.sectionId,
                itemId = fallback.itemId,
                indexInSection = fallback.indexInSection
            )
            FocusFallbackTarget.ParentContainer, null -> {
                val firstAvailable = currentSections.firstOrNull { it.itemIds.isNotEmpty() }
                if (firstAvailable != null) {
                    DiscoverFocusTarget.MediaItemTarget(
                        sectionId = firstAvailable.sectionId,
                        itemId = firstAvailable.itemIds.first(),
                        indexInSection = 0
                    )
                } else {
                    DiscoverFocusTarget.EmptyFallback
                }
            }
        }
    }

    /**
     * Bestimmt deterministisch, welches Element innerhalb des [SeerrRequestDialog] fokussiert sein muss.
     * Verhindert Fokusverlust bei asynchronem Staffelladen, Bestätigung, Erfolg oder Fehler.
     */
    fun resolveDialogActionFocus(
        isSeries: Boolean,
        canRequestMovie: Boolean,
        hasAnySelectableSeason: Boolean,
        isSeasonsError: Boolean,
        awaitingConfirmation: Boolean,
        isSubmitting: Boolean,
        isSuccess: Boolean,
        isError: Boolean,
        /** Series: the confirmation was closed (BACK/„Abbrechen“); focus goes back to „Anfragen (n)“, not the first season. */
        returnToRequestAction: Boolean = false
    ): SeerrDialogFocusTarget = when {
        awaitingConfirmation && !isSubmitting -> SeerrDialogFocusTarget.CONFIRM_ACTION
        isSubmitting -> SeerrDialogFocusTarget.CLOSE_ACTION
        isSuccess -> SeerrDialogFocusTarget.CLOSE_ACTION
        isSeries && isSeasonsError -> SeerrDialogFocusTarget.RETRY_SEASONS
        isSeries && hasAnySelectableSeason -> {
            if (isError || returnToRequestAction) SeerrDialogFocusTarget.PRIMARY_ACTION else SeerrDialogFocusTarget.FIRST_SELECTABLE_SEASON
        }
        canRequestMovie -> SeerrDialogFocusTarget.PRIMARY_ACTION
        else -> SeerrDialogFocusTarget.CLOSE_ACTION
    }

    /**
     * Stellt sicher, dass die stabile Identität eines Discover-Items bei In-Place-Statuswechseln
     * unverändert bleibt (kein LazyRow-Neubau und kein Fokusverlust).
     */
    fun stableDiscoverItemId(item: MediaItem): String = item.id
}
