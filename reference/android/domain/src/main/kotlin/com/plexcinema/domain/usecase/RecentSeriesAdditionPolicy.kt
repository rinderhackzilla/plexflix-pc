package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppText
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.RecentEpisodeFact
import com.plexcinema.domain.model.RecentSeasonFact
import com.plexcinema.domain.model.RecentSeriesAddition
import com.plexcinema.domain.model.RecentSeriesAdditionKind
import com.plexcinema.domain.model.RecentSeriesFacts
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * HOME-003: what a series entry in „Kürzlich hinzugefügt“ stands for.
 *
 * Data basis (verified against the PMS on 2026-12-07): show libraries report single episodes with `addedAt`;
 * every season has its own `addedAt`, the moment the season appeared in the library. So:
 * - The **drop** is the show's recently added episodes within [DROP_WINDOW_SEC] of its newest one.
 * - A season was **created in the drop** when its `addedAt` is not older than the drop. All of its episodes in
 *   Plex then arrived with this drop.
 * - **New series**: every season of the show was created in the drop.
 * - **New season(s)**: seasons created in the drop that are complete. Plex cannot know whether a season has
 *   finished airing, so completeness comes from the TMDB episode count via Seerr when available
 *   ([expectedEpisodeCounts]). Without it, a season holding a single episode stays an episode.
 * - Everything else: **new episodes**.
 */
object RecentSeriesAdditionPolicy {
    const val DROP_WINDOW_SEC: Long = 24L * 60L * 60L
    /** Plex stamps a new season a moment before or after its first episode. */
    const val SEASON_TOLERANCE_SEC: Long = 5L * 60L

    fun classify(facts: RecentSeriesFacts, expectedEpisodeCounts: Map<Int, Int>? = null): RecentSeriesAddition? {
        val drop = dropOf(facts) ?: return null
        val dropStart = drop.minOf { it.addedAtEpochSec }
        val regularSeasons = facts.seasons.filter { it.number > 0 }
        if (regularSeasons.isEmpty()) return null

        if (facts.seasons.all { it.createdSince(dropStart) }) {
            return RecentSeriesAddition(
                kind = RecentSeriesAdditionKind.NEW_SERIES,
                seasonNumbers = regularSeasons.map { it.number }.sorted()
            )
        }

        val dropSeasons = drop.map { it.seasonNumber }.toSet()
        val completeNewSeasons = regularSeasons
            .filter { it.number in dropSeasons && it.createdSince(dropStart) && it.isComplete(expectedEpisodeCounts) }
            .map { it.number }
            .sorted()
        return when {
            completeNewSeasons.size == 1 -> RecentSeriesAddition(RecentSeriesAdditionKind.NEW_SEASON, completeNewSeasons)
            completeNewSeasons.size > 1 -> RecentSeriesAddition(RecentSeriesAdditionKind.NEW_SEASONS, completeNewSeasons)
            else -> {
                val episodes = drop.distinctBy { it.seasonNumber to it.episodeNumber }
                    .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
                RecentSeriesAddition(
                    kind = RecentSeriesAdditionKind.NEW_EPISODES,
                    seasonNumbers = episodes.map { it.seasonNumber }.distinct(),
                    episodes = episodes.map { it.seasonNumber to it.episodeNumber }
                )
            }
        }
    }

    /** True when the Plex view names a newly created season whose completeness Seerr could confirm. */
    fun needsEpisodeCountCheck(facts: RecentSeriesFacts?): Boolean {
        if (facts == null || facts.showTmdbId == null) return false
        val drop = dropOf(facts) ?: return false
        val dropStart = drop.minOf { it.addedAtEpochSec }
        if (facts.seasons.all { it.createdSince(dropStart) }) return false
        val dropSeasons = drop.map { it.seasonNumber }.toSet()
        return facts.seasons.any { it.number > 0 && it.number in dropSeasons && it.createdSince(dropStart) }
    }

    /**
     * Re-classifies items whose new seasons Seerr can check. [episodeCounts] returns season → TMDB episode count
     * for a TMDB id, or null when Seerr is not available; then the Plex-only result stays.
     */
    suspend fun verifyNewSeasons(
        items: List<MediaItem>,
        episodeCounts: suspend (tmdbId: Long) -> Map<Int, Int>?
    ): List<MediaItem> = coroutineScope {
        items.map { item ->
            async {
                val facts = item.recentSeriesFacts
                if (!needsEpisodeCountCheck(facts)) return@async item
                val counts = runCatching { episodeCounts(facts!!.showTmdbId!!) }.getOrNull() ?: return@async item
                item.copy(recentSeriesAddition = classify(facts!!, counts) ?: item.recentSeriesAddition)
            }
        }.awaitAll()
    }

    private fun dropOf(facts: RecentSeriesFacts): List<RecentEpisodeFact>? {
        val episodes = facts.recentEpisodes.filter { it.addedAtEpochSec > 0L && it.episodeNumber > 0 && it.seasonNumber >= 0 }
        if (episodes.isEmpty()) return null
        val newest = episodes.maxOf { it.addedAtEpochSec }
        return episodes.filter { it.addedAtEpochSec >= newest - DROP_WINDOW_SEC }
    }

    private fun RecentSeasonFact.createdSince(dropStart: Long): Boolean =
        addedAtEpochSec != null && addedAtEpochSec >= dropStart - SEASON_TOLERANCE_SEC

    private fun RecentSeasonFact.isComplete(expected: Map<Int, Int>?): Boolean {
        val have = episodeCount ?: return false
        val want = expected?.get(number)?.takeIf { it > 0 }
        return if (want != null) have >= want else have > 1
    }
}

/** HOME-003: card wording. The kind label is the part that must read at a glance; the detail stays short. */
object RecentSeriesAdditionLabels {
    fun label(addition: RecentSeriesAddition): String = when (addition.kind) {
        RecentSeriesAdditionKind.NEW_SERIES -> AppText.pick("Neue Serie", "New series")
        RecentSeriesAdditionKind.NEW_SEASON -> AppText.pick("Neue Staffel", "New season")
        RecentSeriesAdditionKind.NEW_SEASONS -> AppText.pick("Neue Staffeln", "New seasons")
        RecentSeriesAdditionKind.NEW_EPISODES -> if (addition.episodes.size == 1) AppText.pick("Neue Episode", "New episode") else AppText.pick("Neue Episoden", "New episodes")
    }

    fun detail(addition: RecentSeriesAddition): String? = when (addition.kind) {
        RecentSeriesAdditionKind.NEW_SERIES -> addition.seasonNumbers.size.let { if (it == 1) AppText.pick("1 Staffel", "1 season") else AppText.pick("$it Staffeln", "$it seasons") }
        RecentSeriesAdditionKind.NEW_SEASON -> addition.seasonNumbers.firstOrNull()?.let { AppText.pick("Staffel $it", "Season $it") }
        RecentSeriesAdditionKind.NEW_SEASONS -> AppText.pick("Staffel ", "Season ") + numberList(addition.seasonNumbers)
        RecentSeriesAdditionKind.NEW_EPISODES -> episodeDetail(addition.episodes)
    }

    private fun episodeDetail(episodes: List<Pair<Int, Int>>): String? {
        if (episodes.isEmpty()) return null
        val seasons = episodes.map { it.first }.distinct()
        if (seasons.size > 1) return AppText.pick("${episodes.size} Episoden", "${episodes.size} episodes")
        val numbers = episodes.map { it.second }
        val contiguous = numbers.zipWithNext().all { (a, b) -> b == a + 1 }
        return when {
            numbers.size == 1 -> "S${seasons[0]} E${numbers[0]}"
            contiguous -> "S${seasons[0]} E${numbers.first()}–${numbers.last()}"
            else -> AppText.pick("S${seasons[0]} · ${numbers.size} Episoden", "S${seasons[0]} · ${numbers.size} episodes")
        }
    }

    private fun numberList(numbers: List<Int>): String {
        val contiguous = numbers.zipWithNext().all { (a, b) -> b == a + 1 }
        return if (contiguous && numbers.size > 1) "${numbers.first()}–${numbers.last()}" else numbers.joinToString(", ")
    }
}
