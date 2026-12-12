package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus

/** What OK on a Home recommendation card does, shown as a button inside the card (Joe 2026-12-07). */
enum class HomeCardAction {
    /** Opens the detail page (Plex title, or a Requests title that cannot be requested). */
    DETAILS,
    /** Not requested yet: opens the Requests detail page, where the request is made. */
    REQUEST,
    /** Already requested or in progress: the button is greyed out, OK still opens the Requests detail page. */
    REQUESTED
}

/**
 * Home row order and card buttons (Joe 2026-12-07):
 * hero, „Weiterschauen“, „Für dich empfohlen“, „Entdecken“, „Kürzlich hinzugefügt“, then the other groups.
 */
object HomeRowPolicy {

    const val CONTINUE_WATCHING = "continue_watching"
    const val RECENTLY_ADDED = "recently_added"
    const val DISCOVER_FALLBACK = "discover_for_you"

    private val LEAD_KINDS = listOf(RecommendationGroupKind.PERSONALIZED_FOR_YOU, RecommendationGroupKind.EXTERNAL_DISCOVERY)

    /** Splits non-empty groups into the rows above „Kürzlich hinzugefügt“ (in [LEAD_KINDS] order) and the rest. */
    fun split(groups: List<RecommendationGroup>): Pair<List<RecommendationGroup>, List<RecommendationGroup>> {
        val nonEmpty = groups.filter { it.items.isNotEmpty() }
        val lead = LEAD_KINDS.mapNotNull { kind -> nonEmpty.firstOrNull { it.kind == kind } }
        return lead to nonEmpty.filterNot { it in lead }
    }

    /** Container ids of the Home rows in screen order (the hero is not a row). */
    fun rowOrder(
        hasContinueWatching: Boolean,
        groups: List<RecommendationGroup>,
        hasDiscoverFallback: Boolean,
        hasRecentlyAdded: Boolean
    ): List<String> {
        val (lead, rest) = split(groups)
        return buildList {
            if (hasContinueWatching) add(CONTINUE_WATCHING)
            lead.forEach { add(it.id) }
            if (lead.isEmpty() && rest.isEmpty() && hasDiscoverFallback) add(DISCOVER_FALLBACK)
            if (hasRecentlyAdded) add(RECENTLY_ADDED)
            rest.forEach { add(it.id) }
        }
    }

    /**
     * Card a row is entered at on a vertical move (Joe 2026-12-07): the card focused last, otherwise the first card
     * on screen. Never the geometrically nearest one, since the card types differ in width.
     * [visible] holds key and offset from the raster edge of the composed cards, in row order.
     */
    fun <K : Any> entryCard(lastCard: K?, visible: List<Pair<K, Int>>): K? =
        visible.firstOrNull { it.first == lastCard }?.first
            ?: (visible.firstOrNull { it.second >= 0 } ?: visible.firstOrNull())?.first

    /** Button of a card, or null for rows without one. */
    fun actionFor(kind: RecommendationGroupKind, availableInPlex: Boolean, status: AvailabilityStatus): HomeCardAction? =
        when (kind) {
            RecommendationGroupKind.PERSONALIZED_FOR_YOU -> HomeCardAction.DETAILS
            RecommendationGroupKind.EXTERNAL_DISCOVERY -> when {
                availableInPlex -> HomeCardAction.DETAILS
                else -> when (RequestsStatusPolicy.kindOf(status)) {
                    RequestsStatusKind.REQUESTABLE, RequestsStatusKind.REMOVED -> HomeCardAction.REQUEST
                    RequestsStatusKind.REQUESTED, RequestsStatusKind.PROCESSING -> HomeCardAction.REQUESTED
                    RequestsStatusKind.PARTIAL, RequestsStatusKind.AVAILABLE, RequestsStatusKind.BLOCKED -> HomeCardAction.DETAILS
                }
            }
            else -> null
        }
}
