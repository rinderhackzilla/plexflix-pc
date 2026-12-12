package com.plexcinema.domain.usecase

import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.ActorProfile
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.SearchSourceStatus
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.SeerrRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class ActorDetailResult(
    val profile: ActorProfile,
    val plexCredits: List<MediaItem> = emptyList(),
    val externalCredits: List<DiscoverItem> = emptyList(),
    /**
     * A8 (S5, P3, T13): the Plex catalog was incomplete. Biography stays; „Meine Bibliothek“ and „Weitere Filme &
     * Serien“ are not classified and stay empty, the page shows „Verfügbarkeit unbekannt“ instead.
     */
    val libraryUnavailable: Boolean = false
)

/**
 * Lädt Schauspieler-Details und priorisiert die eigene Plex-Bibliothek (DETAIL-003).
 * Externe TMDB-/Seerr-Credits werden optional nachrangig und strikt read-only ergänzt.
 *
 * A8 (S5): Plex-Zuordnung nur über den gemeinsamen Katalog und [PlexAvailabilityPolicy] (exakte TMDB-ID, K2).
 */
class ActorDetailUseCase(
    private val mediaRepository: MediaRepository,
    private val seerrRepository: SeerrRepository,
    private val catalogLoader: PlexCatalogLoader = PlexCatalogLoader(mediaRepository)
) {
    suspend fun load(
        actorName: String,
        tmdbPersonId: Long? = null,
        fallbackProfileUrl: String? = null,
        preferredLanguage: String = "de",
        existingBiography: String? = null
    ): ActorDetailResult = coroutineScope {
        val catalogDef = async { catalogLoader.load() }
        val personDef = if (tmdbPersonId != null) {
            async { seerrRepository.getPersonDetail(tmdbPersonId, preferredLanguage) }
        } else {
            null
        }
        val creditsDef = if (tmdbPersonId != null) {
            async { seerrRepository.getPersonCredits(tmdbPersonId) }
        } else {
            null
        }

        val catalog = catalogDef.await()

        val remoteProfile = (personDef?.await() as? AppResult.Success)?.data
        val resolvedBiography = remoteProfile?.biography?.takeIf { it.isNotBlank() }
            ?: existingBiography?.takeIf { it.isNotBlank() }
        val profile = ActorProfile(
            name = remoteProfile?.name?.takeIf { it.isNotBlank() } ?: actorName,
            tmdbPersonId = tmdbPersonId ?: remoteProfile?.tmdbPersonId,
            profileUrl = remoteProfile?.profileUrl ?: fallbackProfileUrl,
            biography = resolvedBiography,
            birthday = remoteProfile?.birthday?.takeIf { it.isNotBlank() },
            placeOfBirth = remoteProfile?.placeOfBirth?.takeIf { it.isNotBlank() }
        )

        if (catalog.status != SearchSourceStatus.OK) {
            return@coroutineScope ActorDetailResult(profile = profile, libraryUnavailable = true)
        }
        val allPlex = catalog.movies + catalog.series

        val normalizedName = actorName.trim().lowercase()
        val localDirectMatches = allPlex.filter { item ->
            item.castMembers.any { it.name.trim().lowercase() == normalizedName } ||
                item.cast.any { it.trim().lowercase() == normalizedName }
        }

        val remoteCredits = (creditsDef?.await() as? AppResult.Success)?.data.orEmpty()
        val plexSeenIds = mutableSetOf<String>()
        val plexCredits = mutableListOf<MediaItem>()

        fun addPlexItem(item: MediaItem) {
            val key = "${item.type}:${item.id}"
            if (plexSeenIds.add(key)) {
                plexCredits.add(item.copy(availability = AvailabilityStatus.AVAILABLE))
            }
        }

        localDirectMatches.forEach(::addPlexItem)

        val externalSeenKeys = mutableSetOf<String>()
        val externalCredits = mutableListOf<DiscoverItem>()

        for (credit in remoteCredits) {
            val verdict = catalog.availabilityOf(credit)
            val plexMatch = verdict.match?.item
            if (plexMatch != null) {
                addPlexItem(plexMatch)
            } else {
                val extKey = credit.externalIds.tmdbId?.let { "${credit.type}:tmdb:$it" }
                    ?: MediaMatcher.titleYearKey(credit)
                if (externalSeenKeys.add(extKey)) {
                    externalCredits.add(
                        DiscoverItem(
                            item = credit.copy(plexAvailability = verdict.availability),
                            availableInPlex = false
                        )
                    )
                }
            }
        }

        val sortedPlex = plexCredits.sortedWith(
            compareByDescending<MediaItem> { it.year ?: Int.MIN_VALUE }.thenBy { it.title.lowercase() }
        )
        val sortedExternal = externalCredits
            .sortedWith(compareByDescending<DiscoverItem> { it.item.year ?: Int.MIN_VALUE }.thenBy { it.item.title.lowercase() })
            .take(20)

        ActorDetailResult(
            profile = profile,
            plexCredits = sortedPlex,
            externalCredits = sortedExternal
        )
    }
}
