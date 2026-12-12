package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText
import java.util.Locale
import kotlin.math.ceil

/** One action of the detail hero. [fromStart] is passed to the player route (AP-P). */
data class DetailAction(val label: String, val kind: Kind, val fromStart: Boolean = false) {
    /** [REQUEST]: Seerr „Film anfragen“, only opens the request dialog (M5 SE2d). */
    enum class Kind { PLAY, FROM_START, TRAILER, REQUEST }
}

/**
 * What the movie hero shows (M5 AP3, design 10.3). Only present fields appear; empty ones drop out
 * without a gap. HDR is never shown (no reliable Plex field, AP1).
 */
data class MovieHeroInfo(
    val techChips: List<String>,
    val facts: List<String>,
    val rating: String?,
    val progressPercent: Int,
    val remaining: String?,
    val actions: List<DetailAction>,
)

private const val MAX_TECH_CHIPS = 3
private const val MAX_GENRES = 2

/** Progress from the AP1 fields (`viewOffset`/`duration`), else the mapped percentage. */
fun MediaItem.detailProgressPercent(): Int =
    if (durationMs != null) calculateProgressPercent(viewOffsetMs, durationMs) else progressPercent.coerceIn(0, 100)

/** Runtime in minutes from `duration` (AP1), else the older minute field. */
fun MediaItem.detailRuntimeMinutes(): Int? =
    durationMs?.takeIf { it > 0 }?.let { ceil(it / 60_000.0).toInt() } ?: runtimeMinutes?.takeIf { it > 0 }

/** Rating with one decimal in German notation, only for valid values (0 < r <= 10). */
fun formatAudienceRating(rating: Double?): String? =
    rating?.takeIf { it > 0.0 && it <= 10.0 }?.let { String.format(Locale.GERMANY, "%.1f", it) }

/** Age rating: FSK only for proven German values, otherwise the raw Plex value (e.g. „PG-13“). */
fun formatAgeRating(contentRating: String?): String? =
    fskLabel(contentRating) ?: contentRating?.trim()?.takeIf { it.isNotEmpty() }

fun MediaItem.movieHeroInfo(hasTrailer: Boolean): MovieHeroInfo {
    val progress = detailProgressPercent()
    val remaining = durationMs
        ?.takeIf { progress in 1..99 }
        ?.let { ceil((it - viewOffsetMs).coerceAtLeast(0L) / 60_000.0).toInt() }
        ?.takeIf { it > 0 }
        ?.let(DetailLabels::remaining)
    val genreList = genres.ifEmpty { listOfNotNull(genre) }.filter { it.isNotBlank() }.take(MAX_GENRES)
    val facts = buildList {
        year?.let { add(it.toString()) }
        detailRuntimeMinutes()?.let { add(AppText.pick("$it Min", "$it min")) }
        addAll(genreList)
        // Joe 2026-12-07: keine Altersfreigabe in den Metadaten.
    }
    val actions = buildList {
        add(DetailAction(DetailLabels.primaryAction(progress), DetailAction.Kind.PLAY))
        if (DetailLabels.offersFromStart(progress)) add(DetailAction(DetailLabels.FROM_START, DetailAction.Kind.FROM_START, fromStart = true))
        if (hasTrailer) add(DetailAction(DetailLabels.TRAILER, DetailAction.Kind.TRAILER))
    }
    return MovieHeroInfo(
        techChips = badges.filter { it.isNotBlank() && !it.contains("HDR", ignoreCase = true) && !it.contains("Dolby Vision", ignoreCase = true) }
            .take(MAX_TECH_CHIPS),
        facts = facts,
        rating = formatAudienceRating(audienceRating),
        progressPercent = if (progress in 1..99) progress else 0,
        remaining = remaining,
        actions = actions,
    )
}

/** What BACK does on a detail page (design 10.7, E-M5-5). */
enum class DetailBackStep { CLOSE_OVERLAY, TO_PRIMARY_ACTION, TO_ORIGIN }

/** Overlay first, then from the lower rows back to the primary action, only then to the origin route. */
fun detailBackStep(overlayOpen: Boolean, focusInLowerArea: Boolean): DetailBackStep = when {
    overlayOpen -> DetailBackStep.CLOSE_OVERLAY
    focusInLowerArea -> DetailBackStep.TO_PRIMARY_ACTION
    else -> DetailBackStep.TO_ORIGIN
}
