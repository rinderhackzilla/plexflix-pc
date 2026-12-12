package com.plexcinema.features.discover

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.DetailSeedStore
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import com.plexcinema.domain.model.SeerrSeasonSelectionPolicy
import com.plexcinema.domain.model.SeerrTvSeason
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.usecase.PlexCatalog
import com.plexcinema.domain.usecase.PlexCatalogLoader
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one place that sends a Seerr request (M5 SE2c, architecture 04 §3). Callers are only the confirm callbacks
 * of `SeerrRequestDialog` (Discover/Search today, the Seerr detail page later); nothing else may request.
 *
 * - Validation as before ([validateSeerrRequest], season rules from `requestTvSeasons`).
 * - One request per title at a time: validation and reservation happen atomically, app-wide (singleton).
 * - After success the repository has already cleared its Seerr caches (discover, similar, cast, detail);
 *   the coordinator also updates the seed of an open Seerr detail page (`seerr:<tmdbId>`).
 *
 * - A6 (H4, last line of defence): before sending, the title must be confirmed absent from Plex by the shared
 *   catalog and [com.plexcinema.domain.usecase.PlexAvailabilityPolicy]. In Plex or unknown: nothing is sent.
 *
 * UI state (feedback, lists, season list) stays with the caller, driven by the returned [Outcome].
 */
@Singleton
class SeerrRequestCoordinator @Inject constructor(
    private val seerrRepository: SeerrRepository,
    private val catalogLoader: PlexCatalogLoader,
) {
    private val inFlightKeys = mutableSetOf<String>()

    sealed interface Outcome {
        val title: String

        /** Seerr accepted the request; [newStatus] is the media status Seerr reported. */
        data class Success(
            override val title: String,
            val tmdbId: Long,
            val mediaType: MediaType,
            val newStatus: AvailabilityStatus,
            val seasons: List<Int> = emptyList(),
        ) : Outcome

        /** Validation failed; nothing was sent. */
        data class Rejected(override val title: String, val message: String) : Outcome

        /** The repository returned an error (network, auth, HTTP); [AppError.message] is user-facing. */
        data class Failed(override val title: String, val error: AppError) : Outcome

        /** The same title is already being sent; the caller stays silent (double click). */
        data class AlreadyInFlight(override val title: String) : Outcome
    }

    fun isInFlight(mediaType: MediaType, tmdbId: Long): Boolean =
        synchronized(inFlightKeys) { seerrRequestKey(mediaType, tmdbId) in inFlightKeys }

    /** Movie or whole title (former `DiscoverViewModel.requestSeerrItem`). [onSubmitting] runs once the title is reserved. */
    suspend fun requestItem(item: MediaItem, availableInPlex: Boolean = false, onSubmitting: () -> Unit = {}): Outcome {
        val key = synchronized(inFlightKeys) {
            val rejection = validateSeerrRequest(item, availableInPlex, inFlightKeys.toSet())
            if (rejection != null) {
                return if (rejection.isInFlightDuplicate) Outcome.AlreadyInFlight(item.title) else Outcome.Rejected(item.title, rejection.message)
            }
            seerrRequestKey(item.type, item.externalIds.tmdbId!!).also { inFlightKeys += it }
        }
        plexRejection(item, item.type, key)?.let { return it }
        val tmdbId = item.externalIds.tmdbId!!
        return send(key, item.title, tmdbId, item.type, emptyList(), onSubmitting) { seerrRepository.requestMedia(tmdbId, item.type) }
    }

    /**
     * Series seasons (former `DiscoverViewModel.requestTvSeasons`). [loadedSeasons] are the seasons the dialog shows
     * for this title, if loaded; then only requestable ones count.
     */
    suspend fun requestSeasons(
        item: MediaItem,
        selectedSeasons: List<Int>,
        loadedSeasons: List<SeerrTvSeason>?,
        availableInPlex: Boolean = false,
        onSubmitting: () -> Unit = {},
    ): Outcome {
        val tmdbId = item.externalIds.tmdbId
        if (availableInPlex || item.plexRef != null) return Outcome.Rejected(item.title, AppText.pick("Serie ist bereits auf Plex verfügbar.", "The show is already available in Plex."))
        if (tmdbId == null || tmdbId <= 0L) return Outcome.Rejected(item.title, AppText.pick("Ungültige oder fehlende TMDB-ID.", "Invalid or missing TMDB ID."))
        val validSeasons = if (loadedSeasons != null) {
            SeerrSeasonSelectionPolicy.resolveValidSelection(loadedSeasons, selectedSeasons.toSet())
        } else {
            selectedSeasons.filter { it >= 0 }.distinct().sorted().takeIf { it.isNotEmpty() }
        }
        if (validSeasons.isNullOrEmpty()) return Outcome.Rejected(item.title, AppText.pick("Bitte mindestens eine anfragbare Staffel auswählen.", "Please select at least one requestable season."))
        val key = seerrRequestKey(MediaType.SERIES, tmdbId)
        synchronized(inFlightKeys) {
            if (key in inFlightKeys) return Outcome.AlreadyInFlight(item.title)
            inFlightKeys += key
        }
        plexRejection(item, MediaType.SERIES, key)?.let { return it }
        return send(key, item.title, tmdbId, MediaType.SERIES, validSeasons, onSubmitting) {
            seerrRepository.requestTvSeasons(tmdbId, validSeasons)
        }
    }

    /** H4: null when the title is confirmed absent from Plex; otherwise releases [key] and rejects. */
    private suspend fun plexRejection(item: MediaItem, type: MediaType, key: String): Outcome? {
        val plex = runCatching { catalogLoader.load() }.getOrElse { e ->
            if (e is kotlinx.coroutines.CancellationException) {
                synchronized(inFlightKeys) { inFlightKeys -= key }
                throw e
            }
            PlexCatalog.Unavailable
        }.availabilityOf(item.copy(type = type)).availability
        if (plex == PlexAvailability.NOT_IN_PLEX) return null
        synchronized(inFlightKeys) { inFlightKeys -= key }
        val message = if (plex == PlexAvailability.IN_PLEX) AppText.pick("Titel ist bereits auf Plex verfügbar.", "The title is already available in Plex.") else AppText.pick("Verfügbarkeit unbekannt.", "Availability unknown.")
        return Outcome.Rejected(item.title, message)
    }

    private suspend fun send(
        key: String,
        title: String,
        tmdbId: Long,
        mediaType: MediaType,
        seasons: List<Int>,
        onSubmitting: () -> Unit,
        call: suspend () -> AppResult<AvailabilityStatus>,
    ): Outcome = try {
        onSubmitting()
        when (val result = call()) {
            is AppResult.Error -> Outcome.Failed(title, result.error)
            is AppResult.Success -> {
                DetailSeedStore.peek("seerr:$tmdbId")
                    ?.takeIf { it.type == mediaType }
                    ?.let { DetailSeedStore.put(it.copy(availability = result.data)) }
                Outcome.Success(title, tmdbId, mediaType, result.data, seasons)
            }
        }
    } finally {
        synchronized(inFlightKeys) { inFlightKeys -= key }
    }
}

internal data class SeerrRequestRejection(
    val message: String,
    val isInFlightDuplicate: Boolean = false
)

internal fun seerrRequestKey(mediaType: MediaType, tmdbId: Long): String =
    "${mediaType.name}:$tmdbId"

internal fun validateSeerrRequest(
    item: MediaItem,
    availableInPlex: Boolean,
    inFlightKeys: Set<String>
): SeerrRequestRejection? {
    if (availableInPlex || item.plexRef != null) {
        return SeerrRequestRejection(AppText.pick("Titel ist bereits auf Plex verfügbar.", "The title is already available in Plex."))
    }
    when (item.availability) {
        AvailabilityStatus.PENDING -> return SeerrRequestRejection(AppText.pick("Anfrage wurde bereits gestellt.", "Already requested."))
        AvailabilityStatus.PROCESSING -> return SeerrRequestRejection(AppText.pick("Anfrage befindet sich bereits in Bearbeitung.", "The request is already being processed."))
        AvailabilityStatus.AVAILABLE -> return SeerrRequestRejection(AppText.pick("Titel ist bereits verfügbar.", "The title is already available."))
        AvailabilityStatus.PARTIALLY_AVAILABLE -> return SeerrRequestRejection(AppText.pick("Titel ist bereits teilweise verfügbar.", "The title is already partially available."))
        AvailabilityStatus.BLOCKLISTED -> return SeerrRequestRejection(AppText.pick("Titel ist in Requests gesperrt.", "The title is blocked in Requests."))
        AvailabilityStatus.UNKNOWN,
        AvailabilityStatus.DELETED -> Unit
    }
    val tmdbId = item.externalIds.tmdbId
    if (tmdbId == null || tmdbId <= 0L) {
        return SeerrRequestRejection(AppText.pick("Ungültige oder fehlende TMDB-ID.", "Invalid or missing TMDB ID."))
    }
    val key = seerrRequestKey(item.type, tmdbId)
    if (key in inFlightKeys) {
        return SeerrRequestRejection(AppText.pick("Anfrage wird bereits gesendet…", "Request is already being sent…"), isInFlightDuplicate = true)
    }
    return null
}

