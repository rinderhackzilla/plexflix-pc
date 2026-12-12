package com.plexcinema.domain.model

/**
 * One Seerr detail page from a single `GET /api/v1/movie|tv/{tmdbId}?language=de` (M5 SE1, API-3).
 * Values are already resolved by [SeerrDetailRules]; only present fields are set.
 */
data class SeerrMediaDetail(
    val tmdbId: Long,
    val type: MediaType,
    val title: String,
    val posterPath: String?,
    /** German genre names (`language=de`). */
    val genres: List<String>,
    /** Movies only; series never show a runtime (SE0: missing for 33 of 40 series). */
    val runtimeMinutes: Int?,
    /** TMDB user rating (`voteAverage`), only from [SeerrDetailRules.MIN_VOTES] votes on. */
    val rating: Double?,
    /** German age rating as „FSK 12“, null without a non-empty DE value. */
    val certification: String?,
    /** Overall state, only from `mediaInfo.status` (SE0 API-4). */
    val status: AvailabilityStatus,
    /** Requestable seasons with episodes; empty for movies. */
    val seasons: List<SeerrTvSeason>,
    /** M5 SE2b: German synopsis (`language=de`), null if empty. */
    val overview: String? = null,
    /** Raw TMDB path, resolved with [tmdbImageUrl]. */
    val backdropPath: String? = null,
    /** From `releaseDate` (movie) or `firstAirDate` (series), see [SeerrDetailRules.year]. */
    val year: Int? = null,
)

/**
 * TMDB image URL for a Seerr path: https URLs stay, http is dropped, otherwise `image.tmdb.org/t/p/<size>`.
 * Shared with the Seerr repository so both build identical URLs.
 */
fun tmdbImageUrl(rawPath: String?, size: String): String? {
    val cleaned = rawPath?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) } ?: return null
    if (cleaned.startsWith("https://", ignoreCase = true)) return cleaned
    if (cleaned.startsWith("http://", ignoreCase = true)) return null
    val normalizedPath = if (cleaned.startsWith("/")) cleaned else "/$cleaned"
    return "https://image.tmdb.org/t/p/$size$normalizedPath"
}

/** One German release entry: movie `release_dates[]` (with TMDB type) or series content rating (type null). */
data class SeerrCertificationEntry(val type: Int?, val value: String)

/**
 * Field and status rules for Seerr details (SE0 field evidence, codes checked against Seerr 3.5.2
 * `server/constants/media.ts`: `MediaStatus` 1–7, `MediaRequestStatus` 1 PENDING … 5 COMPLETED).
 */
object SeerrDetailRules {
    const val MIN_VOTES = 50
    private val CERTIFICATION_TYPE_ORDER = listOf(3, 4, 5)

    /** Year from an ISO date („1968-04-02“); null if empty or not a plausible 4-digit year. */
    fun year(isoDate: String?): Int? =
        isoDate?.trim()?.take(4)?.takeIf { it.length == 4 }?.toIntOrNull()?.takeIf { it in 1800..2999 }

    /** Movie runtime if positive; series never get one. */
    fun runtime(type: MediaType, runtimeMinutes: Int?): Int? =
        if (type == MediaType.MOVIE) runtimeMinutes?.takeIf { it > 0 } else null

    fun rating(voteAverage: Double?, voteCount: Int?): Double? =
        voteAverage?.takeIf { (voteCount ?: 0) >= MIN_VOTES && it > 0.0 }

    /** First non-empty value by type 3 (theatrical), 4 (digital), 5 (physical), then others. „0“ is valid → „FSK 0“. */
    fun certification(entries: List<SeerrCertificationEntry>): String? {
        val filled = entries.filter { it.value.isNotBlank() }
        val pick = CERTIFICATION_TYPE_ORDER.firstNotNullOfOrNull { t -> filled.firstOrNull { it.type == t } } ?: filled.firstOrNull()
        return pick?.let { "FSK ${it.value.trim()}" }
    }

    /**
     * Season state: `mediaInfo.seasons[].status` is a media status and wins when known (not UNKNOWN).
     * Otherwise active requests decide. Their season status is a *request* status (Seerr `SeasonRequest.status`):
     * 1 PENDING → Angefragt, 2 APPROVED → In Bearbeitung; 3 DECLINED, 4 FAILED, 5 COMPLETED are not active.
     */
    fun seasonStatus(mediaSeasonStatus: Int?, requestSeasonStatuses: List<Int>): AvailabilityStatus {
        val media = mediaSeasonStatus?.let(AvailabilityStatus::fromSeerrCode)
        if (media != null && media != AvailabilityStatus.UNKNOWN) return media
        return when {
            2 in requestSeasonStatuses -> AvailabilityStatus.PROCESSING
            1 in requestSeasonStatuses -> AvailabilityStatus.PENDING
            else -> AvailabilityStatus.UNKNOWN
        }
    }
}
