package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText

/**
 * What the later Seerr movie hero shows (M5 SE2b, architecture 04 §4). Pure mapping from [SeerrMediaDetail]
 * and the seed item the user came from; no Plex fields, no progress, no tech chips.
 *
 * [requestLabel] is the only possible action („Film anfragen“); null means the hero has no action.
 * A `DetailAction.Kind.REQUEST` is deferred to SE2c because it forces new branches in the Plex detail screens.
 */
data class SeerrHeroInfo(
    val item: MediaItem,
    val facts: List<String>,
    val rating: String?,
    val statusLine: String,
    val requestLabel: String?,
    /** Status behind the line's symbol; null = Requests unreachable (cloud-off). */
    val lineStatus: AvailabilityStatus? = null,
    /** A6 (S6): Plex availability is unknown; the line is „Verfügbarkeit unbekannt“ with its own symbol. */
    val plexUnknown: Boolean = false,
    /**
     * Joe 2026-12-07: the title is already requested. The action stays in place as „Angefragt“, greyed out and
     * focusable but without function, so the page and the focus keep their position after a request.
     */
    val requestDone: Boolean = false,
)

object SeerrHeroLabels {
    val REQUEST_MOVIE: String get() = AppText.pick("Film anfragen", "Request movie")
    /** M5 SE3 (design 11.3): series action; scrolls to „Staffeln“ and focuses the first requestable season. */
    val REQUEST_SEASONS: String get() = AppText.pick("Staffeln anfragen", "Request seasons")
    /** Joe 2026-12-07: label of the greyed-out action once the title (or every open season) is requested. */
    val REQUESTED: String get() = AppText.pick("Angefragt", "Requested")
    /** Media type in the series meta line (design 11.3: Jahr · Serie · Staffeln · Genres). */
    val SERIES_TYPE: String get() = AppText.pick("Serie", "Series")
    /** Media type in the movie meta line (SE2e, CD: Jahr · Film · Laufzeit · Genres · FSK). */
    val MOVIE_TYPE: String get() = AppText.pick("Film", "Movie")
    val NOT_IN_PLEX: String get() = AppText.pick("Nicht in Plex · über Requests anfragbar", "Not in Plex · can be requested")
    val DELETED: String get() = AppText.pick("Entfernt · erneut anfragbar", "Removed · can be requested again")
    val PENDING: String get() = AppText.pick("Angefragt · wartet auf Freigabe in Requests", "Requested · waiting for approval")
    val PROCESSING: String get() = AppText.pick("In Bearbeitung", "Processing")
    val PARTIALLY_AVAILABLE: String get() = AppText.pick("Teilweise verfügbar", "Partially available")
    val AVAILABLE: String get() = AppText.pick("Verfügbar in Plex", "Available in Plex")
    val BLOCKLISTED: String get() = AppText.pick("Gesperrt", "Blocked")
    val UNREACHABLE: String get() = AppText.pick("Requests derzeit nicht erreichbar", "Requests currently unreachable")
    /** OE-02: binding wording for an unknown Plex availability. */
    val AVAILABILITY_UNKNOWN: String get() = AppText.pick("Verfügbarkeit unbekannt", "Availability unknown")
}

private const val HERO_MAX_GENRES = 2

/**
 * Hero item `seerr:<tmdbId>` from the detail; missing values fall back to the [seed]
 * (the Seerr card the user opened, `DetailSeedStore`). Images use the same sizes as the Seerr cards.
 */
fun SeerrMediaDetail.toHeroItem(seed: MediaItem?): MediaItem = MediaItem(
    id = "seerr:$tmdbId",
    title = title.ifBlank { seed?.title.orEmpty() },
    year = year ?: seed?.year,
    type = type,
    overview = overview ?: seed?.overview?.takeIf { it.isNotBlank() }.orEmpty(),
    runtimeMinutes = runtimeMinutes,
    externalIds = ExternalIds(tmdbId = tmdbId),
    availability = status,
    posterUrl = tmdbImageUrl(posterPath, "w500") ?: seed?.posterUrl,
    backdropUrl = tmdbImageUrl(backdropPath, "w1280") ?: seed?.backdropUrl,
    genres = genres,
)

/**
 * Hero data; [detail] null means the Seerr request failed (error or 401): seed, „Seerr derzeit nicht erreichbar“, no action.
 *
 * A6 (S6, H4, Bericht 10 §16.3): [plexAvailability] decides with the Seerr status. The action exists only for
 * [PlexAvailability.NOT_IN_PLEX]. Unknown or not yet evaluated (null): line „Verfügbarkeit unbekannt“, no action.
 * [PlexAvailability.IN_PLEX]: „Verfügbar in Plex“ (Seerr's „Teilweise verfügbar“ stays), no action; Plex is the authority.
 */
fun seerrHeroInfo(detail: SeerrMediaDetail?, seed: MediaItem, plexAvailability: PlexAvailability?): SeerrHeroInfo {
    if (detail == null) {
        return SeerrHeroInfo(
            item = seed,
            facts = listOfNotNull(seed.year?.toString(), seed.runtimeMinutes?.takeIf { it > 0 }?.let { AppText.pick("$it Min", "$it min") }) +
                seed.genres.ifEmpty { listOfNotNull(seed.genre) }.filter { it.isNotBlank() }.take(HERO_MAX_GENRES),
            rating = null,
            statusLine = SeerrHeroLabels.UNREACHABLE,
            requestLabel = null,
        )
    }
    val item = detail.toHeroItem(seed)
    // Joe 2026-12-07: Request-Seiten zeigen nur Jahr · Laufzeit · Genre(s) – keine Pillen, kein Typ, keine
    // Staffelzahl, keine Altersfreigabe, keine Bewertung.
    val facts = buildList {
        item.year?.let { add(it.toString()) }
        detail.runtimeMinutes?.takeIf { it > 0 }?.let { add(AppText.pick("$it Min", "$it min")) }
        addAll(detail.genres.filter { it.isNotBlank() }.take(HERO_MAX_GENRES))
    }
    val lineStatus = when (plexAvailability) {
        PlexAvailability.IN_PLEX ->
            if (detail.status == AvailabilityStatus.PARTIALLY_AVAILABLE) AvailabilityStatus.PARTIALLY_AVAILABLE else AvailabilityStatus.AVAILABLE
        else -> detail.status
    }
    val plexUnknown = plexAvailability == null || plexAvailability == PlexAvailability.UNKNOWN
    // Status line from the central Requests status policy (M5 S4), action only when requestable (P1) and not in Plex (H4).
    val statusLine = if (plexUnknown) {
        SeerrHeroLabels.AVAILABILITY_UNKNOWN
    } else {
        com.plexcinema.domain.usecase.RequestsStatusPolicy.kindOf(lineStatus).detailLine
    }
    val requestable = when (detail.type) {
        MediaType.MOVIE -> detail.status.isRequestable
        // Series (11.3): only while at least one season can still be requested.
        MediaType.SERIES -> detail.seasons.any { it.isSelectableForRequest }
    }
    // Requested and waiting (or in progress): nothing left to request, but a request is under way.
    val requestDone = !requestable && when (detail.type) {
        MediaType.MOVIE -> detail.status.isRequestInFlight
        MediaType.SERIES -> detail.status.isRequestInFlight || detail.seasons.any { it.status.isRequestInFlight }
    }
    val requestLabel = if (plexAvailability != PlexAvailability.NOT_IN_PLEX) null else when {
        requestable -> if (detail.type == MediaType.MOVIE) SeerrHeroLabels.REQUEST_MOVIE else SeerrHeroLabels.REQUEST_SEASONS
        requestDone -> SeerrHeroLabels.REQUESTED
        else -> null
    }
    return SeerrHeroInfo(
        item = item,
        facts = facts,
        rating = null,
        statusLine = statusLine,
        requestLabel = requestLabel,
        lineStatus = lineStatus,
        plexUnknown = plexUnknown,
        requestDone = requestLabel == SeerrHeroLabels.REQUESTED,
    )
}

/** Regular seasons (without specials) for the series meta line. */
fun seerrRegularSeasonCount(seasons: List<SeerrTvSeason>): Int =
    seasons.filter { !it.isSpecial }.map { it.seasonNumber }.distinct().size

/** Where focus lands when a Seerr detail page opens (M5 SE2b). */
enum class DetailStartFocus { ACTION, FIRST_CAST, FIRST_SIMILAR, HERO_FALLBACK }

/** Request action first, else the first cast card, else the first similar title, else the hero fallback. */
fun detailStartFocus(hasAction: Boolean, castCount: Int, similarCount: Int): DetailStartFocus = when {
    hasAction -> DetailStartFocus.ACTION
    castCount > 0 -> DetailStartFocus.FIRST_CAST
    similarCount > 0 -> DetailStartFocus.FIRST_SIMILAR
    else -> DetailStartFocus.HERO_FALLBACK
}
