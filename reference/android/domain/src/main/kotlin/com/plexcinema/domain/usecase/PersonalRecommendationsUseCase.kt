package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.SearchSourceStatus
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

enum class SignalBasis {
    VIEWING_HISTORY,
    LIBRARY_FALLBACK,
    GENERAL_DISCOVERY
}

enum class RecommendationGroupKind {
    PERSONALIZED_FOR_YOU,
    SIMILAR_TO_RECENT,
    FAVORITE_GENRES,
    FAMILIAR_FACES,
    EXTERNAL_DISCOVERY,
    GENERAL_TRENDING
}

data class PreferenceProfile(
    val watchedIds: Set<String> = emptySet(),
    val continueWatchingIds: Set<String> = emptySet(),
    val hasReliableViewingHistory: Boolean = false,
    val genreWeights: Map<String, Double> = emptyMap(),
    val personWeights: Map<String, Double> = emptyMap(),
    val movieWeight: Double = 0.5,
    val seriesWeight: Double = 0.5,
    val recentWatchedSeeds: List<MediaItem> = emptyList(),
    val libraryFallbackSeeds: List<MediaItem> = emptyList(),
    val signalBasis: SignalBasis = SignalBasis.GENERAL_DISCOVERY
)

data class RecommendationCandidate(
    val item: MediaItem,
    val availableInPlex: Boolean,
    val availabilityStatus: AvailabilityStatus,
    val isSimilarToSeed: Boolean = false,
    val seedTitle: String? = null,
    /** M5 P6: SE2b match of a remote candidate; null for direct Plex items and Requests titles. */
    val plexMatch: PlexMatch? = null
)

data class RecommendationItem(
    val item: MediaItem,
    val availableInPlex: Boolean,
    val availabilityStatus: AvailabilityStatus,
    val score: Double,
    val reason: String,
    val signalBasis: SignalBasis,
    /** M5 P6: opening goes through the SE2 router when set (title/year is checked at click time). */
    val plexMatch: PlexMatch? = null
)

/** HOME-004: title and subtitle are kept in both languages and picked when read, so a language switch needs no reload. */
data class RecommendationGroup(
    val id: String,
    private val titleDe: String,
    private val subtitleDe: String,
    val kind: RecommendationGroupKind,
    val signalBasis: SignalBasis,
    val items: List<RecommendationItem>,
    private val titleEn: String = titleDe,
    private val subtitleEn: String = subtitleDe
) {
    val title: String get() = AppText.pick(titleDe, titleEn)
    val subtitle: String get() = AppText.pick(subtitleDe, subtitleEn)
}

data class PersonalRecommendationsResult(
    val groups: List<RecommendationGroup> = emptyList(),
    val signalBasis: SignalBasis = SignalBasis.GENERAL_DISCOVERY,
    val isEmpty: Boolean = false,
    val seerrAvailable: Boolean = true
) {
    val hasAnyItems: Boolean
        get() = groups.any { it.items.isNotEmpty() }

    /** Titles requested after this result was built. A status Seerr already reported is never overwritten. */
    fun withRequests(sent: Map<Pair<MediaType, Long>, AvailabilityStatus>): PersonalRecommendationsResult {
        if (sent.isEmpty()) return this
        return copy(groups = groups.map { group ->
            group.copy(items = group.items.map { rec ->
                val status = rec.item.externalIds.tmdbId?.let { sent[rec.item.type to it] }
                val open = rec.availabilityStatus == AvailabilityStatus.UNKNOWN || rec.availabilityStatus == AvailabilityStatus.DELETED
                if (status == null || !open) rec
                else rec.copy(availabilityStatus = status, item = rec.item.copy(availability = status))
            })
        })
    }
}

/**
 * Erstellt ein transparentes Präferenzprofil ausschließlich aus realen Plex-Signalen.
 *
 * - Unangesehene Bibliothekstitel (`viewCount == 0`) werden niemals als gesehen gewertet.
 * - Continue-Watching-Titel werden niemals als abgeschlossen gewertet.
 * - Erst ab >= 2 gesehenen Titeln gilt die Sehhistorie als belastbares Langzeitprofil.
 */
object PreferenceProfileBuilder {
    const val MIN_RELIABLE_WATCHED_COUNT = 2
    private const val MAX_SEEDS = 3

    fun build(
        libraryItems: List<MediaItem>,
        continueWatching: List<MediaItem>
    ): PreferenceProfile {
        val cwIds = continueWatching.mapTo(mutableSetOf()) { it.id }
        val watchedItems = libraryItems
            .filter { it.viewCount > 0 && it.id !in cwIds }
            .sortedWith(
                compareByDescending<MediaItem> { it.lastViewedAtEpochSec ?: 0L }
                    .thenByDescending { it.viewCount }
                    .thenBy { it.id }
            )
        val watchedIds = watchedItems.mapTo(mutableSetOf()) { it.id }
        val hasReliableHistory = watchedItems.size >= MIN_RELIABLE_WATCHED_COUNT

        val signalSource = if (hasReliableHistory) watchedItems else libraryItems
        val signalBasis = when {
            hasReliableHistory -> SignalBasis.VIEWING_HISTORY
            libraryItems.isNotEmpty() -> SignalBasis.LIBRARY_FALLBACK
            else -> SignalBasis.GENERAL_DISCOVERY
        }

        val genreCounts = mutableMapOf<String, Int>()
        val personCounts = mutableMapOf<String, Int>()
        var movieCount = 0
        var seriesCount = 0

        for (item in signalSource) {
            if (item.type == MediaType.MOVIE) movieCount++ else seriesCount++
            val itemGenres = item.allNormalizedGenres()
            for (g in itemGenres) {
                genreCounts[g] = (genreCounts[g] ?: 0) + 1
            }
            for (person in item.allNormalizedPeople()) {
                personCounts[person] = (personCounts[person] ?: 0) + 1
            }
        }

        val maxGenre = (genreCounts.values.maxOrNull() ?: 1).coerceAtLeast(1)
        val maxPerson = (personCounts.values.maxOrNull() ?: 1).coerceAtLeast(1)
        val totalTyped = (movieCount + seriesCount).coerceAtLeast(1)

        val genreWeights = genreCounts.mapValues { (_, c) -> c.toDouble() / maxGenre }
        val personWeights = personCounts.mapValues { (_, c) -> c.toDouble() / maxPerson }
        val movieWeight = if (signalSource.isEmpty()) 0.5 else movieCount.toDouble() / totalTyped
        val seriesWeight = if (signalSource.isEmpty()) 0.5 else seriesCount.toDouble() / totalTyped

        val fallbackSeeds = if (hasReliableHistory) {
            emptyList()
        } else {
            libraryItems
                .filter { it.id !in cwIds && it.id !in watchedIds }
                .sortedWith(
                    compareByDescending<MediaItem> { it.externalIds.tmdbId != null }
                        .thenByDescending { it.year ?: 0 }
                        .thenBy { it.id }
                )
                .take(2)
        }

        return PreferenceProfile(
            watchedIds = watchedIds,
            continueWatchingIds = cwIds,
            hasReliableViewingHistory = hasReliableHistory,
            genreWeights = genreWeights,
            personWeights = personWeights,
            movieWeight = movieWeight,
            seriesWeight = seriesWeight,
            recentWatchedSeeds = watchedItems.take(MAX_SEEDS),
            libraryFallbackSeeds = fallbackSeeds,
            signalBasis = signalBasis
        )
    }
}

/**
 * Deterministisches, erklärbares Scoring-Modell für DISC-002.
 */
object RecommendationScorer {
    private const val WEIGHT_SIMILARITY = 0.40
    private const val WEIGHT_GENRE = 0.30
    private const val WEIGHT_PERSON = 0.20
    private const val WEIGHT_TYPE = 0.10
    private const val WEIGHT_PLEX_AVAILABLE = 0.25

    fun score(
        candidate: RecommendationCandidate,
        profile: PreferenceProfile
    ): RecommendationItem {
        val item = candidate.item
        val similarityBoost = if (candidate.isSimilarToSeed) WEIGHT_SIMILARITY else 0.0

        val itemGenres = item.allNormalizedGenres()
        val matchedGenre = itemGenres
            .mapNotNull { g -> profile.genreWeights[g]?.let { g to it } }
            .maxByOrNull { it.second }
        val genreAffinity = WEIGHT_GENRE * (matchedGenre?.second ?: 0.0)

        val itemPeople = item.allNormalizedPeople()
        val matchedPerson = itemPeople
            .mapNotNull { p -> profile.personWeights[p]?.let { p to it } }
            .maxByOrNull { it.second }
        val personAffinity = WEIGHT_PERSON * (matchedPerson?.second ?: 0.0)

        val typeAffinity = WEIGHT_TYPE * if (item.type == MediaType.MOVIE) {
            profile.movieWeight
        } else {
            profile.seriesWeight
        }

        val availabilityBoost = if (candidate.availableInPlex) WEIGHT_PLEX_AVAILABLE else 0.0
        val totalScore = similarityBoost + genreAffinity + personAffinity + typeAffinity + availabilityBoost

        val reason = buildReason(
            candidate = candidate,
            profile = profile,
            matchedGenre = matchedGenre?.first,
            matchedPerson = matchedPerson?.first
        )

        return RecommendationItem(
            item = item,
            availableInPlex = candidate.availableInPlex,
            availabilityStatus = candidate.availabilityStatus,
            score = totalScore,
            reason = reason,
            signalBasis = profile.signalBasis,
            plexMatch = candidate.plexMatch
        )
    }

    private fun buildReason(
        candidate: RecommendationCandidate,
        profile: PreferenceProfile,
        matchedGenre: String?,
        matchedPerson: String?
    ): String {
        if (candidate.isSimilarToSeed && !candidate.seedTitle.isNullOrBlank()) {
            return AppText.pick("Ähnlich wie „${candidate.seedTitle}“", "Similar to “${candidate.seedTitle}”")
        }
        if (matchedPerson != null && profile.hasReliableViewingHistory) {
            return AppText.pick("Bekannt aus gesehenen Titeln: ${matchedPerson.replaceFirstChar { it.uppercase() }}", "Known from titles you watched: ${matchedPerson.replaceFirstChar { it.uppercase() }}")
        }
        if (matchedGenre != null) {
            val label = matchedGenre.replaceFirstChar { it.uppercase() }
            return if (profile.hasReliableViewingHistory) {
                AppText.pick("Passend zu deinen gesehenen Genres: $label", "Matches genres you watched: $label")
            } else {
                AppText.pick("Passend zu deiner Mediathek: $label", "Matches your library: $label")
            }
        }
        return if (candidate.availableInPlex) {
            AppText.pick("In deiner Plex-Mediathek", "In your Plex library")
        } else {
            AppText.pick("Beliebt auf Requests", "Popular on Requests")
        }
    }
}

/**
 * Personalisierte Empfehlungs-Pipeline für „Für dich entdecken“ (DISC-002).
 *
 * A7 (S4, Bericht 10 §3.3): built on the shared [PlexCatalog]. Plex identity only through
 * [PlexAvailabilityPolicy] (exact TMDB id, K2). With an incomplete catalog the result is empty and **not cached**,
 * so the next call after recovery computes again (T11); Home keeps its previous rows.
 */
class PersonalRecommendationsUseCase(
    private val mediaRepository: MediaRepository,
    private val seerrRepository: SeerrRepository,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
    private val catalogLoader: PlexCatalogLoader = PlexCatalogLoader(mediaRepository)
) {
    private data class CachedResult(
        val key: String,
        val timestampMs: Long,
        val result: PersonalRecommendationsResult
    )

    private var cached: CachedResult? = null

    fun invalidateCache() {
        cached = null
    }

    suspend operator fun invoke(
        preloadedCatalog: PlexCatalog? = null,
        preloadedContinueWatching: List<MediaItem>? = null,
        excludeHeroIds: Set<String> = emptySet()
    ): PersonalRecommendationsResult = coroutineScope {
        val catalogDef = if (preloadedCatalog == null) async { catalogLoader.load() } else null
        val cwDef = if (preloadedContinueWatching == null) async { mediaRepository.getContinueWatching() } else null

        val catalog = preloadedCatalog ?: catalogDef!!.await()
        val continueWatching = preloadedContinueWatching
            ?: (cwDef?.await() as? AppResult.Success)?.data.orEmpty()
        // T11: no classification, no row and no cache entry without a complete catalog.
        if (catalog.status != SearchSourceStatus.OK) {
            return@coroutineScope PersonalRecommendationsResult(isEmpty = true)
        }
        val plexMovies = catalog.movies.filter { it.type == MediaType.MOVIE }
        val plexSeries = catalog.series.filter { it.type == MediaType.SERIES }

        val allLibrary = plexMovies + plexSeries
        val profile = PreferenceProfileBuilder.build(allLibrary, continueWatching)

        val cacheKey = "${catalog.status}:" + buildCacheKey(profile, allLibrary.size, excludeHeroIds)
        val currentNow = nowMs()
        val currentCache = cached
        if (currentCache != null &&
            currentCache.key == cacheKey &&
            (currentNow - currentCache.timestampMs) < cacheTtlMs
        ) {
            return@coroutineScope currentCache.result
        }

        val seeds = if (profile.recentWatchedSeeds.isNotEmpty()) {
            profile.recentWatchedSeeds
        } else {
            profile.libraryFallbackSeeds
        }

        // Candidate discovery: similar-to-seed (Seerr + local Plex) + Seerr trending/popular
        // H5 (A8): Plex „similar“ items count only from pinned libraries (librarySectionId).
        val pinnedSectionIds = (mediaRepository.getPinnedVideoSectionIds() as? AppResult.Success)?.data.orEmpty()
        val similarResults = seeds.take(2).map { seed ->
            async {
                val seerrSimilar = seed.externalIds.tmdbId?.let { tmdbId ->
                    seerrRepository.getSimilarMedia(tmdbId, seed.type)
                }
                val plexSimilar = mediaRepository.getSimilarPlexMedia(seed.id, seed.type)
                Triple(seed, seerrSimilar, plexSimilar)
            }
        }
        val trendingDef = async { seerrRepository.getDiscoverTrending() }
        val popMoviesDef = async { seerrRepository.getDiscoverPopularMovies() }
        val popSeriesDef = async { seerrRepository.getDiscoverPopularSeries() }

        val similarFetched = similarResults.map { it.await() }
        val trendingRes = trendingDef.await()
        val popMoviesRes = popMoviesDef.await()
        val popSeriesRes = popSeriesDef.await()

        val seerrAvailable = trendingRes is AppResult.Success ||
            popMoviesRes is AppResult.Success ||
            popSeriesRes is AppResult.Success ||
            similarFetched.any { it.second is AppResult.Success }

        // If external services failed completely and we have a cached result for this profile, preserve it
        if (!seerrAvailable && currentCache != null && currentCache.key == cacheKey) {
            return@coroutineScope currentCache.result.copy(seerrAvailable = false)
        }

        val candidatesByKey = linkedMapOf<String, RecommendationCandidate>()

        fun registerCandidate(
            raw: MediaItem,
            fromPlexDirect: Boolean,
            isSimilarToSeed: Boolean = false,
            seedTitle: String? = null
        ) {
            // A7 (K2): only an exact TMDB match is a Plex title; everything else stays a Requests title and
            // carries its Plex availability (NOT_IN_PLEX or UNKNOWN) for caption and badge.
            val verdict = if (fromPlexDirect) null else catalog.availabilityOf(raw)
            val match = verdict?.match
            val matchedPlex = if (fromPlexDirect) raw else match?.item
            val resolvedItem = matchedPlex?.copy(availability = AvailabilityStatus.AVAILABLE)
                ?: raw.copy(plexAvailability = verdict?.availability)
            val availableInPlex = matchedPlex != null
            val availabilityStatus = if (availableInPlex) {
                AvailabilityStatus.AVAILABLE
            } else {
                raw.availability
            }

            if (resolvedItem.id in profile.watchedIds) return
            if (resolvedItem.id in profile.continueWatchingIds) return
            if (resolvedItem.id in excludeHeroIds) return

            val dedupKey = canonicalDedupKey(resolvedItem)
            val existing = candidatesByKey[dedupKey]
            if (existing == null || (isSimilarToSeed && !existing.isSimilarToSeed) || (availableInPlex && !existing.availableInPlex)) {
                candidatesByKey[dedupKey] = RecommendationCandidate(
                    item = resolvedItem,
                    availableInPlex = availableInPlex,
                    availabilityStatus = availabilityStatus,
                    isSimilarToSeed = isSimilarToSeed || (existing?.isSimilarToSeed == true),
                    seedTitle = seedTitle ?: existing?.seedTitle,
                    plexMatch = match
                )
            }
        }

        // 1. Similar-to-seed candidates (Seerr + local Plex /similar)
        for ((seed, seerrRes, plexRes) in similarFetched) {
            val plexItems = PinnedLibraryFilter.filter((plexRes as? AppResult.Success)?.data.orEmpty(), pinnedSectionIds)
            for (item in plexItems) {
                registerCandidate(item, fromPlexDirect = true, isSimilarToSeed = true, seedTitle = seed.title)
            }
            val seerrItems = (seerrRes as? AppResult.Success)?.data.orEmpty()
            for (item in seerrItems) {
                registerCandidate(item, fromPlexDirect = false, isSimilarToSeed = true, seedTitle = seed.title)
            }
        }

        // 2. Unwatched Plex library items scored against profile
        for (item in allLibrary) {
            if (item.id !in profile.watchedIds && item.id !in profile.continueWatchingIds) {
                registerCandidate(item, fromPlexDirect = true)
            }
        }

        // 3. Seerr trending & popular fallback pool
        val seerrTrending = (trendingRes as? AppResult.Success)?.data.orEmpty()
        val seerrPool = seerrTrending +
            ((popMoviesRes as? AppResult.Success)?.data.orEmpty()) +
            ((popSeriesRes as? AppResult.Success)?.data.orEmpty())
        for (item in seerrPool) {
            registerCandidate(item, fromPlexDirect = false)
        }

        val scoredAll = candidatesByKey.values
            .map { RecommendationScorer.score(it, profile) }
            .sortedWith(
                compareByDescending<RecommendationItem> { it.score }
                    .thenBy { it.item.title.lowercase() }
                    .thenBy { it.item.id }
            )

        val groups = buildGroups(scoredAll, profile, seerrTrending)
        val result = PersonalRecommendationsResult(
            groups = groups,
            signalBasis = profile.signalBasis,
            isEmpty = groups.isEmpty(),
            seerrAvailable = seerrAvailable
        )
        cached = CachedResult(key = cacheKey, timestampMs = currentNow, result = result)
        result
    }

    private fun buildGroups(
        scored: List<RecommendationItem>,
        profile: PreferenceProfile,
        seerrTrending: List<MediaItem> = emptyList()
    ): List<RecommendationGroup> {
        if (scored.isEmpty()) return emptyList()
        val usedKeys = mutableSetOf<String>()
        val groups = mutableListOf<RecommendationGroup>()

        fun takeUnique(items: List<RecommendationItem>, limit: Int = MAX_GROUP_ITEMS): List<RecommendationItem> {
            val out = mutableListOf<RecommendationItem>()
            for (rec in items) {
                if (out.size >= limit) break
                val key = canonicalDedupKey(rec.item)
                if (usedKeys.add(key)) {
                    out += rec
                }
            }
            return out
        }

        val plexItems = scored.filter { it.availableInPlex }
        val externalItems = scored.filter { !it.availableInPlex }

        // Group 1: Similar to recently watched (Priority 1/2 when viewing history or seed similar exists)
        val similarCandidates = plexItems.filter { it.reason.startsWith("Ähnlich wie") || it.reason.startsWith("Similar to") }
        val similarSelected = if (profile.recentWatchedSeeds.isNotEmpty()) {
            takeUnique(similarCandidates)
        } else {
            emptyList()
        }

        // Group 2: Strongest personalized / library-based Plex picks
        val (primaryTitleDe, primaryTitleEn) = if (profile.hasReliableViewingHistory) {
            "Für dich empfohlen" to "Recommended for you"
        } else if (profile.signalBasis == SignalBasis.LIBRARY_FALLBACK) {
            "Aus deiner Mediathek empfohlen" to "Recommended from your library"
        } else {
            "Aktuell beliebt (Allgemein)" to "Popular right now"
        }
        val primaryKind = if (profile.signalBasis == SignalBasis.GENERAL_DISCOVERY) {
            RecommendationGroupKind.GENERAL_TRENDING
        } else {
            RecommendationGroupKind.PERSONALIZED_FOR_YOU
        }
        val primarySelected = takeUnique(plexItems)
        if (primarySelected.isNotEmpty()) {
            groups += RecommendationGroup(
                id = "rec_primary",
                titleDe = primaryTitleDe,
                titleEn = primaryTitleEn,
                subtitleDe = "",
                kind = primaryKind,
                signalBasis = profile.signalBasis,
                items = primarySelected
            )
        }

        if (similarSelected.isNotEmpty()) {
            groups += RecommendationGroup(
                id = "rec_similar",
                titleDe = "Ähnlich wie zuletzt gesehen",
                titleEn = "Similar to what you watched recently",
                subtitleDe = "Passend zu deinen kürzlich angesehenen Titeln",
                subtitleEn = "Matches titles you watched recently",
                kind = RecommendationGroupKind.SIMILAR_TO_RECENT,
                signalBasis = profile.signalBasis,
                items = similarSelected
            )
        }

        // Group 3: Favorite genres (distinct items matching top genres)
        val topGenre = profile.genreWeights.entries.maxByOrNull { it.value }?.key
        if (topGenre != null) {
            val genreItems = takeUnique(
                plexItems.filter { rec -> topGenre in rec.item.allNormalizedGenres() }
            )
            if (genreItems.size >= 2) {
                val displayGenre = topGenre.replaceFirstChar { it.uppercase() }
                groups += RecommendationGroup(
                    id = "rec_genre",
                    titleDe = "Mehr in $displayGenre",
                    titleEn = "More in $displayGenre",
                    subtitleDe = if (profile.hasReliableViewingHistory) "Aus deinen meistgesehenen Genres" else "Starke Vertreter aus deiner Mediathek",
                    subtitleEn = if (profile.hasReliableViewingHistory) "From your most watched genres" else "Strong picks from your library",
                    kind = RecommendationGroupKind.FAVORITE_GENRES,
                    signalBasis = profile.signalBasis,
                    items = genreItems
                )
            }
        }

        // Group 4: Clearly separated external-only Seerr discoveries (never marked playable)
        // Verwendet dieselbe Auswahl wie der Discover-Hero (jeweils erste 3 Trending-Filme & -Serien).
        val externalByKey = externalItems.associateBy { canonicalDedupKey(it.item) }
        val trendingMoviesHero = seerrTrending
            .asSequence()
            .filter { it.type == MediaType.MOVIE }
            .mapNotNull { externalByKey[canonicalDedupKey(it)] }
            .take(3)
            .toList()
        val trendingSeriesHero = seerrTrending
            .asSequence()
            .filter { it.type == MediaType.SERIES }
            .mapNotNull { externalByKey[canonicalDedupKey(it)] }
            .take(3)
            .toList()
        val heroSelection = buildList {
            val maxCount = maxOf(trendingMoviesHero.size, trendingSeriesHero.size)
            for (i in 0 until maxCount) {
                trendingMoviesHero.getOrNull(i)?.let(::add)
                trendingSeriesHero.getOrNull(i)?.let(::add)
            }
        }
        val externalSelected = takeUnique(heroSelection + externalItems)
        if (externalSelected.isNotEmpty()) {
            groups += RecommendationGroup(
                id = "rec_external",
                titleDe = "Entdecken",
                titleEn = "Discover",
                subtitleDe = "",
                kind = RecommendationGroupKind.EXTERNAL_DISCOVERY,
                signalBasis = profile.signalBasis,
                items = externalSelected
            )
        }

        return groups
    }

    private fun buildCacheKey(
        profile: PreferenceProfile,
        libraryCount: Int,
        excludeHeroIds: Set<String>
    ): String = "${mediaRepository.progressVersion.value}:${profile.signalBasis}:${profile.watchedIds.size}:$libraryCount:${profile.continueWatchingIds.hashCode()}:${excludeHeroIds.hashCode()}"

    private fun canonicalDedupKey(item: MediaItem): String =
        item.externalIds.tmdbId?.let { "${item.type}:tmdb:$it" } ?: MediaMatcher.titleYearKey(item)

    companion object {
        const val DEFAULT_CACHE_TTL_MS = 5 * 60 * 1000L
        private const val MAX_GROUP_ITEMS = 12
    }
}

internal fun MediaItem.allNormalizedGenres(): List<String> {
    val raw = if (genres.isNotEmpty()) genres else listOfNotNull(genre)
    return raw.mapNotNull { it.trim().lowercase().takeIf(String::isNotEmpty) }.distinct()
}

internal fun MediaItem.allNormalizedPeople(): List<String> {
    val combined = directors + cast + castMembers.map { it.name }
    return combined.mapNotNull { it.trim().lowercase().takeIf(String::isNotEmpty) }.distinct()
}
