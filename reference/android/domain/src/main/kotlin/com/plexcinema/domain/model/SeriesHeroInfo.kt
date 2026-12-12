package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText
import kotlin.math.ceil

/**
 * What the series hero shows (M5 AP4, design 10.4). Only present fields appear. Season and episode counts
 * only count regular seasons: Specials (`seasonNumber == 0`) never count („Alle Staffeln“ rule, E-M5-12).
 */
data class SeriesHeroInfo(
    /** Joe 2026-12-07: resolution pill after the rating (most common among regular episodes). */
    val techChips: List<String> = emptyList(),
    val facts: List<String>,
    val rating: String?,
    /** Target of „Als Nächstes“ and of the primary action; null without regular episodes. */
    val nextUp: NextUpEpisode?,
    val progressPercent: Int,
    val remaining: String?,
    val actions: List<DetailAction>,
) {
    /** „S01E03 Titel“ for the line „Als Nächstes“. */
    val nextUpLabel: String?
        get() = nextUp?.let { listOfNotNull(formatEpisodeCode(it.seasonNumber, it.episode.number), it.episode.title).joinToString(" ") }
}

private const val MAX_GENRES = 2

fun SeriesDetail.seriesHeroInfo(hasTrailer: Boolean): SeriesHeroInfo {
    val regular = seasons.filter { it.seasonNumber > 0 }
    val regularEpisodes = regular.flatMap { it.episodes }
    val years = regularEpisodes.mapNotNull { it.year }
    val span = when {
        years.isEmpty() -> item.year?.toString()
        years.min() == years.max() -> years.min().toString()
        else -> "${years.min()}–${years.max()}"
    }
    val genreList = item.genres.ifEmpty { listOfNotNull(item.genre) }.filter { it.isNotBlank() }.take(MAX_GENRES)
    // Joe 2026-12-07: Jahr · Laufzeit · Genres · Bewertung, dann die Auflösung als Pille (MetaLine).
    val runtime = item.detailRuntimeMinutes()
        ?: regularEpisodes.mapNotNull { it.durationLabelMinutes() }.sorted().let { it.getOrNull(it.size / 2) }
    val facts = buildList {
        span?.let(::add)
        runtime?.let { add(AppText.pick("$it Min", "$it min")) }
        addAll(genreList)
        // Joe 2026-12-07: keine Altersfreigabe in den Metadaten.
    }
    val resolution = regularEpisodes.mapNotNull { it.videoResolution?.takeIf(String::isNotBlank) }
        .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    val next = nextUp()
    val target = next?.episode
    val progress = target?.takeIf { it.detailState() == EpisodeState.STARTED }?.progressPercent ?: 0
    val actions = if (target == null) emptyList() else buildList {
        add(DetailAction(DetailLabels.primaryAction(progress, formatEpisodeCode(next?.seasonNumber, target.number)), DetailAction.Kind.PLAY))
        if (DetailLabels.offersFromStart(progress)) add(DetailAction(DetailLabels.FROM_START, DetailAction.Kind.FROM_START, fromStart = true))
        if (hasTrailer) add(DetailAction(DetailLabels.TRAILER, DetailAction.Kind.TRAILER))
    }
    return SeriesHeroInfo(
        techChips = listOfNotNull(resolution),
        facts = facts,
        rating = formatAudienceRating(item.audienceRating),
        nextUp = next,
        progressPercent = progress,
        remaining = target?.remainingMinutes()?.let(DetailLabels::remaining),
        actions = actions,
    )
}

/** Season choice by number (stable identity), never by list index. */
object SeasonSelection {
    /**
     * The season shown first: a restored season, else the requested one (route argument), else the season of
     * „Als Nächstes“, else the first season. Numbers not present in [seasons] are skipped. Null without seasons.
     */
    fun initial(seasons: List<Season>, restored: Int?, requested: Int?, nextUp: NextUpEpisode?): Int? {
        val numbers = seasons.map { it.seasonNumber }
        return listOfNotNull(restored, requested, nextUp?.seasonNumber).firstOrNull { it in numbers } ?: numbers.firstOrNull()
    }

    fun indexOf(seasons: List<Season>, number: Int?): Int = seasons.indexOfFirst { it.seasonNumber == number }.coerceAtLeast(0)

    /** The season bar drops out with a single season and no Specials (design 10.4). */
    fun showBar(seasons: List<Season>): Boolean = seasons.size > 1

    /** First focus target in a season's list: the „Als Nächstes“ episode if it is in this season, else the first. */
    fun entryEpisodeIndex(season: Season?, nextUp: NextUpEpisode?): Int {
        if (season == null || season.episodes.isEmpty()) return -1
        if (nextUp == null || nextUp.seasonNumber != season.seasonNumber) return 0
        return season.episodes.indexOfFirst { it.ratingKey == nextUp.episode.ratingKey }.coerceAtLeast(0)
    }
}

/** Season pill label after `TERMINOLOGY.md`: `Staffel X`, season 0 `Specials` (Plex titles like „Season 1“ are not shown). */
fun Season.label(): String = if (seasonNumber == 0) AppText.pick("Specials", "Specials") else AppText.pick("Staffel $seasonNumber", "Season $seasonNumber")

enum class EpisodeState { UNWATCHED, STARTED, WATCHED }

/** Started = progress without being watched (same rule as [SeriesDetail.nextUp]); watched = Plex `viewCount > 0`. */
fun Episode.detailState(): EpisodeState = when {
    progressPercent in 1..99 && !watched -> EpisodeState.STARTED
    watched -> EpisodeState.WATCHED
    else -> EpisodeState.UNWATCHED
}

/** Remaining minutes of a started episode, from `duration`/`viewOffset`, else from the percentage. */
fun Episode.remainingMinutes(): Int? {
    if (detailState() != EpisodeState.STARTED) return null
    val totalMs = durationMs ?: (durationMinutes * 60_000L)
    val leftMs = if (viewOffsetMs > 0) totalMs - viewOffsetMs else totalMs * (100 - progressPercent) / 100
    return ceil(leftMs.coerceAtLeast(0L) / 60_000.0).toInt().takeIf { it > 0 }
}

/** Episode runtime in minutes (typical runtime of a series is the median of these). */
fun Episode.durationLabelMinutes(): Int? =
    durationMs?.takeIf { it > 0 }?.let { ceil(it / 60_000.0).toInt() } ?: durationMinutes.takeIf { it > 0 }

/** Runtime label for the top right of an episode row. */
fun Episode.durationLabel(): String? =
    (durationMs?.takeIf { it > 0 }?.let { ceil(it / 60_000.0).toInt() } ?: durationMinutes.takeIf { it > 0 })?.let { AppText.pick("$it Min", "$it min") }

/** Code line of an episode row: `S01E03 · 2019 · Noch 12 Min`, missing parts drop out. */
fun Episode.codeLine(seasonNumber: Int): String =
    listOfNotNull(formatEpisodeCode(seasonNumber, number), year?.toString(), remainingMinutes()?.let { AppText.pick("Noch $it Min", "$it min left") })
        .joinToString(" · ")
