package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SeerrHeroLabels

/** Lucide symbols of the Requests status system (M5-SEARCH-EXPERIENCE 12.6). All are circle based. */
enum class RequestsStatusSymbol { CIRCLE_DASHED, CLOCK, CIRCLE_ARROW_DOWN, CIRCLE_HALF_FILLED, CIRCLE_CHECK, BAN }

/**
 * Signal colours (12.6 „Farbregeln“): white 96 % for requestable, amber for „unterwegs“, green `available`
 * for „in Plex“, grey `#A9A7B3` for blocked. Never crimson (focus/action colour), never blue.
 */
enum class RequestsStatusTone { NEUTRAL, AMBER, AVAILABLE, BLOCKED }

/** The seven Requests states (12.6). [detailLine] is the status line of the Requests detail page. */
enum class RequestsStatusKind(
    val symbol: RequestsStatusSymbol,
    val tone: RequestsStatusTone,
) {
    REQUESTABLE(RequestsStatusSymbol.CIRCLE_DASHED, RequestsStatusTone.NEUTRAL),
    REMOVED(RequestsStatusSymbol.CIRCLE_DASHED, RequestsStatusTone.NEUTRAL),
    REQUESTED(RequestsStatusSymbol.CLOCK, RequestsStatusTone.AMBER),
    PROCESSING(RequestsStatusSymbol.CIRCLE_ARROW_DOWN, RequestsStatusTone.AMBER),
    PARTIAL(RequestsStatusSymbol.CIRCLE_HALF_FILLED, RequestsStatusTone.AVAILABLE),
    AVAILABLE(RequestsStatusSymbol.CIRCLE_CHECK, RequestsStatusTone.AVAILABLE),
    BLOCKED(RequestsStatusSymbol.BAN, RequestsStatusTone.BLOCKED);

    /** Status line of the Requests detail page, in the current app language (DETAIL-006). */
    val detailLine: String
        get() = when (this) {
            REQUESTABLE -> SeerrHeroLabels.NOT_IN_PLEX
            REMOVED -> SeerrHeroLabels.DELETED
            REQUESTED -> SeerrHeroLabels.PENDING
            PROCESSING -> SeerrHeroLabels.PROCESSING
            PARTIAL -> SeerrHeroLabels.PARTIALLY_AVAILABLE
            AVAILABLE -> SeerrHeroLabels.AVAILABLE
            BLOCKED -> SeerrHeroLabels.BLOCKLISTED
        }
}

/** Badge sizes (12.6): circle, symbol and inset from the top right artwork corner, in dp. */
enum class RequestsBadgeSize(val circleDp: Int, val symbolDp: Int, val insetDp: Int) {
    /** Posters under 100 dp width. */
    S(18, 12, 5),
    /** Posters from 100 to under 160 dp (search, rows, library). */
    M(24, 16, 7),
    /** Cards from 160 dp (feature card, continue-watching format). */
    L(30, 19, 10),
}

/** At most one badge per cover: the round Requests badge and the square Plex seen field exclude each other. */
sealed interface CoverBadge {
    data object None : CoverBadge
    /** UX-010 square seen field; Plex titles never show a Requests badge. */
    data object PlexSeen : CoverBadge
    data class Requests(val kind: RequestsStatusKind) : CoverBadge
}

/**
 * Central Requests status policy (M5 S4). Single source for symbol, colour, detail line and cover badge.
 * Requestability stays [AvailabilityStatus.isRequestable] (P1); REQUESTABLE and REMOVED are exactly those states.
 */
object RequestsStatusPolicy {

    fun kindOf(status: AvailabilityStatus): RequestsStatusKind = when (status) {
        AvailabilityStatus.UNKNOWN -> RequestsStatusKind.REQUESTABLE
        AvailabilityStatus.DELETED -> RequestsStatusKind.REMOVED
        AvailabilityStatus.PENDING -> RequestsStatusKind.REQUESTED
        AvailabilityStatus.PROCESSING -> RequestsStatusKind.PROCESSING
        AvailabilityStatus.PARTIALLY_AVAILABLE -> RequestsStatusKind.PARTIAL
        AvailabilityStatus.AVAILABLE -> RequestsStatusKind.AVAILABLE
        AvailabilityStatus.BLOCKLISTED -> RequestsStatusKind.BLOCKED
    }

    /** [status] null = Requests not reachable: a service state, no Requests status and no badge. */
    fun kindOrNull(status: AvailabilityStatus?): RequestsStatusKind? = status?.let(::kindOf)

    /**
     * Badge for a cover. Priority as before: a Plex title (`plexRef`) only ever shows the Plex seen field;
     * a title without TMDB or `seerr:` id is not a Requests title and gets no badge.
     */
    fun resolveCoverBadge(item: MediaItem): CoverBadge {
        if (item.plexRef != null) {
            return if (SeenIndicatorPolicy.isSeen(item)) CoverBadge.PlexSeen else CoverBadge.None
        }
        // A6 (OE-02, CD 3.3): unknown Plex availability shows no badge; the caption says „Verfügbarkeit unbekannt“.
        if (item.plexAvailability == PlexAvailability.UNKNOWN) return CoverBadge.None
        val isRequestsTitle = item.externalIds.tmdbId != null || item.id.startsWith("seerr:")
        return if (isRequestsTitle) CoverBadge.Requests(kindOf(item.availability)) else CoverBadge.None
    }

    /** E-S-8 / 12.6: the status word stands under posters from size M; on S it appears only in focus. */
    fun showsStatusWord(size: RequestsBadgeSize, focused: Boolean): Boolean = size != RequestsBadgeSize.S || focused

    /**
     * Caption under a poster (M5 P4). [statusWord] null = not a Requests title: `year · genre` as before.
     * Requests title: `year · word` (12.2, „2024 · Anfragbar“); missing values are left out, nothing is invented.
     */
    fun posterCaption(
        year: Int?,
        genre: String?,
        statusWord: String?,
        size: RequestsBadgeSize,
        focused: Boolean,
    ): String = if (statusWord == null) {
        listOfNotNull(year?.toString(), genre?.takeIf { it.isNotBlank() }).joinToString(" · ")
    } else {
        listOfNotNull(year?.toString(), statusWord.takeIf { showsStatusWord(size, focused) }).joinToString(" · ")
    }

    /** Size step from the rendered artwork width (12.6 table): fixed steps instead of `0.19 × short side`. */
    fun badgeSizeFor(artworkWidthDp: Float): RequestsBadgeSize = when {
        artworkWidthDp < 100f -> RequestsBadgeSize.S
        artworkWidthDp < 160f -> RequestsBadgeSize.M
        else -> RequestsBadgeSize.L
    }
}
