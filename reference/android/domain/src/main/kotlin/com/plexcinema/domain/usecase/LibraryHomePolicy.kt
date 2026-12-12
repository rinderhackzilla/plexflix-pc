package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppText
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import kotlin.random.Random

/**
 * Library home (Joe 2026-12-07): hero picks and rows of one library, computed locally from its Plex items.
 * The profile is the one Home uses ([PreferenceProfileBuilder] + [RecommendationScorer]); without a reliable
 * viewing history the picks are random (stable for one [random] seed).
 */
object LibraryHomePolicy {
    const val HERO_SLIDES = 5
    const val TRAILER_DELAY_MS = 3_000L
    private const val ROW_ITEMS = 20
    private const val GENRE_ROWS = 3
    private const val MIN_ROW_ITEMS = 4
    private const val COLLECTION_ITEMS = 12

    data class Row(
        val id: String,
        private val titleDe: String,
        private val titleEn: String,
        val items: List<MediaItem>
    ) {
        val title: String get() = AppText.pick(titleDe, titleEn)
    }

    data class Content(
        val hero: List<MediaItem> = emptyList(),
        val rows: List<Row> = emptyList(),
        /** Movie libraries: collection titles in recommendation order (cards come from the library's collections). */
        val collectionTitles: List<String> = emptyList()
    )

    fun build(items: List<MediaItem>, continueWatching: List<MediaItem>, random: Random): Content {
        val inContinue = continueWatching.flatMapTo(mutableSetOf()) { listOfNotNull(it.id, it.episodeContext?.seriesRatingKey) }
        val profile = PreferenceProfileBuilder.build(items, continueWatching)
        val unseen = ranked(items.filter { it.isUnseen() && it.id !in inContinue }, profile, random)

        // Everything seen: the hero still shows the library, at random.
        val heroPool = unseen.filter { !it.backdropUrl.isNullOrBlank() }.take(HERO_SLIDES * 3)
            .ifEmpty { items.filter { !it.backdropUrl.isNullOrBlank() }.shuffled(random) }
        val hero = (if (profile.hasReliableViewingHistory) heroPool.shuffled(random) else heroPool).take(HERO_SLIDES)
        val heroIds = hero.mapTo(mutableSetOf()) { it.id }
        val rest = unseen.filter { it.id !in heroIds }

        val isSeries = items.count { it.type == MediaType.SERIES } > items.size / 2
        return if (isSeries) {
            seriesContent(items, rest, inContinue, hero)
        } else {
            Content(hero = hero, rows = genreRows(items, rest, profile), collectionTitles = collectionTitles(items, unseen))
        }
    }

    private fun seriesContent(items: List<MediaItem>, rest: List<MediaItem>, inContinue: Set<String>, hero: List<MediaItem>): Content {
        val recommended = rest.take(ROW_ITEMS)
        val recommendedIds = recommended.mapTo(mutableSetOf()) { it.id }
        val neverWatched = rest.filter { it.id !in recommendedIds }
            .sortedByDescending { it.addedAtEpochSec ?: 0L }
            .take(ROW_ITEMS)
        val unfinished = items
            .filter { it.id !in inContinue && it.isStartedSeries() }
            .sortedByDescending { it.lastViewedAtEpochSec ?: 0L }
            .take(ROW_ITEMS)
        return Content(
            hero = hero,
            rows = listOf(
                Row("lib_recommended", "Für dich empfohlen", "Recommended for you", recommended),
                Row("lib_unseen", "Noch nicht gesehen", "Not watched yet", neverWatched),
                Row("lib_unfinished", "Noch nicht zu Ende geschaut", "Not finished yet", unfinished)
            ).filter { it.items.isNotEmpty() }
        )
    }

    /** Top genres of the profile (watched titles, or the whole library without a history), one row each. */
    private fun genreRows(items: List<MediaItem>, rest: List<MediaItem>, profile: PreferenceProfile): List<Row> {
        val used = mutableSetOf<String>()
        return profile.genreWeights.entries
            .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .mapNotNull { (genre, _) ->
                val rowItems = rest.filter { it.id !in used && genre in it.allNormalizedGenres() }.take(ROW_ITEMS)
                if (rowItems.size < MIN_ROW_ITEMS) return@mapNotNull null
                used += rowItems.map { it.id }
                val label = items.firstNotNullOfOrNull { item -> item.genres.firstOrNull { it.trim().lowercase() == genre } }
                    ?: genre.replaceFirstChar { it.uppercase() }
                if (profile.hasReliableViewingHistory) {
                    Row("lib_genre_$genre", "Weil du gern $label schaust", "Because you like $label", rowItems)
                } else {
                    Row("lib_genre_$genre", label, label, rowItems)
                }
            }
            .take(GENRE_ROWS)
    }

    /** Collections with something left to watch; started ones first, then by the best-ranked unseen member. */
    private fun collectionTitles(items: List<MediaItem>, unseenRanked: List<MediaItem>): List<String> {
        val rankOf = unseenRanked.withIndex().associate { it.value.id to it.index }
        return items.flatMap { item -> item.collections.map { it to item } }
            .groupBy({ it.first }, { it.second })
            .filterValues { members -> members.any { it.id in rankOf } }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<MediaItem>>> { (_, m) -> m.any { it.viewCount > 0 } }
                    .thenBy { (_, m) -> m.minOf { rankOf[it.id] ?: Int.MAX_VALUE } }
            )
            .map { it.key }
            .take(COLLECTION_ITEMS)
    }

    private fun ranked(candidates: List<MediaItem>, profile: PreferenceProfile, random: Random): List<MediaItem> =
        if (profile.hasReliableViewingHistory) {
            candidates.sortedByDescending {
                RecommendationScorer.score(RecommendationCandidate(it, true, AvailabilityStatus.AVAILABLE), profile).score
            }
        } else {
            candidates.shuffled(random)
        }

    private fun MediaItem.isUnseen(): Boolean =
        viewCount == 0 && viewOffsetMs <= 0L && (viewedLeafCount ?: 0) == 0

    private fun MediaItem.isStartedSeries(): Boolean {
        val watched = viewedLeafCount ?: return false
        val total = leafCount ?: return false
        return type == MediaType.SERIES && watched in 1 until total
    }
}
