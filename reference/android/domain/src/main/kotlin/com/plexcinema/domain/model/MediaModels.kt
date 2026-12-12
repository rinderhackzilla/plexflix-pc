package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Einheitliche Berechnung des Wiedergabefortschritts (in Prozent, 1..99) aus realen PMS-Werten
 * (`viewOffset` und `duration`), gemeinsam genutzt von „Weiterschauen“ und Detailseiten.
 */
fun calculateProgressPercent(viewOffsetMs: Long?, durationMs: Long?): Int {
    val duration = durationMs ?: 0L
    val offset = viewOffsetMs ?: 0L
    if (duration <= 0L || offset <= 0L) return 0
    return ((offset.toDouble() / duration.toDouble()) * 100.0).roundToInt().coerceIn(1, 99)
}

/**
 * Eindeutige serverbezogene Medienreferenz gemäß ADR-009.
 */
data class MediaRef(
    val serverId: String,
    val ratingKey: String
) {
    init {
        require(serverId.isNotBlank()) { "serverId darf nicht leer sein" }
        require(ratingKey.isNotBlank()) { "ratingKey darf nicht leer sein" }
    }
}

/**
 * Externe Identifikatoren zum Abgleich zwischen Plex und Seerr (ADR-009).
 */
data class ExternalIds(
    val tmdbId: Long? = null,
    val tvdbId: Long? = null,
    val imdbId: String? = null
)

enum class MediaType { MOVIE, SERIES }

/**
 * Präzise Plex-Medienart (ergänzt [MediaType], ohne die bestehende Film-/Serien-Routing-Logik zu verändern).
 */
enum class PlexMediaKind {
    MOVIE,
    SHOW,
    EPISODE,
    SEASON
}

/**
 * Strukturierter Episoden-Kontext für direkte Navigation („Zur Serie“ / „Zur Staffel“)
 * und präzise Plex-Aktionen auf Episodenebene (UX-009).
 */
data class EpisodeContext(
    val episodeRatingKey: String,
    val seriesRatingKey: String,
    val seasonRatingKey: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null
)

enum class AvailabilityStatus(val seerrCode: Int) {
    UNKNOWN(1),
    PENDING(2),
    PROCESSING(3),
    PARTIALLY_AVAILABLE(4),
    AVAILABLE(5),
    /** Seerr 3.5.2 `MediaStatus.BLOCKLISTED`: blocked by an admin, not requestable. */
    BLOCKLISTED(6),
    /** Seerr 3.5.2 `MediaStatus.DELETED`: removed from the library, requestable again. */
    DELETED(7);

    /**
     * Shared requestability rule (E-S-9): only titles/seasons without a request and without availability can be
     * requested; removed ones (DELETED) again. PENDING, PROCESSING, (PARTIALLY_)AVAILABLE and BLOCKLISTED cannot.
     */
    val isRequestable: Boolean
        get() = this == UNKNOWN || this == DELETED

    /** A request exists and is waiting for approval or being processed (Seerr PENDING / PROCESSING). */
    val isRequestInFlight: Boolean
        get() = this == PENDING || this == PROCESSING

    companion object {
        fun fromSeerrCode(code: Int): AvailabilityStatus =
            entries.firstOrNull { it.seerrCode == code } ?: UNKNOWN
    }
}

data class CastMember(
    val name: String,
    val character: String? = null,
    val profileUrl: String? = null,
    val tmdbPersonId: Long? = null
)

data class ActorProfile(
    val name: String,
    val tmdbPersonId: Long? = null,
    val profileUrl: String? = null,
    val biography: String? = null,
    val birthday: String? = null,
    val placeOfBirth: String? = null
)

enum class PlexExtraType {
    TRAILER,
    DELETED_SCENE,
    INTERVIEW,
    BEHIND_THE_SCENES,
    FEATURETTE,
    SCENE_OR_SAMPLE,
    OTHER;

    companion object {
        fun fromSubtype(subtype: String?): PlexExtraType = when (subtype?.trim()?.lowercase()) {
            "trailer" -> TRAILER
            "deleted", "deletedscene" -> DELETED_SCENE
            "interview" -> INTERVIEW
            "behindthescenes" -> BEHIND_THE_SCENES
            "featurette" -> FEATURETTE
            "sceneorsample" -> SCENE_OR_SAMPLE
            else -> OTHER
        }
    }
}

enum class PlexExtraSource { LOCAL, LICENSED_AUTOMATIC, UNKNOWN }

data class PlexExtra(
    val ratingKey: String,
    val key: String,
    val title: String,
    val type: PlexExtraType,
    val subtype: String? = null,
    val durationMs: Long? = null,
    val thumbUrl: String? = null,
    val partKey: String? = null,
    val container: String? = null,
    val videoResolution: String? = null,
    val provider: String? = null,
    val source: PlexExtraSource = PlexExtraSource.UNKNOWN,
    val language: String? = null
)

data class PlexTrailer(
    val extra: PlexExtra,
    val isOfficial: Boolean? = null,
    val language: String? = null
) {
    val ratingKey: String get() = extra.ratingKey
    val title: String get() = extra.title
    val durationMs: Long? get() = extra.durationMs
    val thumbUrl: String? get() = extra.thumbUrl
}

data class PlexCollection(
    val id: String,
    val title: String,
    val sortTitle: String? = null,
    val summary: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val sectionId: String? = null,
    val subtype: MediaType? = null,
    val itemCount: Int? = null,
    val addedAtEpochSec: Long? = null,
    val updatedAtEpochSec: Long? = null,
    val smart: Boolean = false
)

data class MediaItem(
    val id: String,
    val title: String,
    val sortTitle: String? = null,
    val year: Int?,
    val type: MediaType,
    val overview: String,
    val runtimeMinutes: Int?,
    val progressPercent: Int = 0,
    val badges: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val castMembers: List<CastMember> = emptyList(),
    val collectionTag: String? = null,
    val plexRef: MediaRef? = null,
    val externalIds: ExternalIds = ExternalIds(),
    val availability: AvailabilityStatus = AvailabilityStatus.UNKNOWN,
    val accentColorHex: Long = 0xFF1C1924,
    val genre: String? = null,
    val resumeSubtitle: String? = null,
    val backdropKey: String? = null,
    val posterKey: String? = null,
    val backdropUrl: String? = null,
    val posterUrl: String? = null,
    val logoUrl: String? = null,
    val librarySectionId: String? = null,
    val playableRatingKey: String? = null,
    val genres: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    /** Plex `Collection` tags (titles of the collections this item belongs to). */
    val collections: List<String> = emptyList(),
    val viewCount: Int = 0,
    val leafCount: Int? = null,
    val viewedLeafCount: Int? = null,
    val lastViewedAtEpochSec: Long? = null,
    val addedAtEpochSec: Long? = null,
    val updatedAtEpochSec: Long? = null,
    val mediaKind: PlexMediaKind = if (type == MediaType.SERIES) PlexMediaKind.SHOW else PlexMediaKind.MOVIE,
    val episodeContext: EpisodeContext? = null,
    /** Wiedergabeposition und Laufzeit aus Plex (`viewOffset`, `duration`); Grundlage von [progressPercent]. */
    val viewOffsetMs: Long = 0L,
    val durationMs: Long? = null,
    /** Plex `contentRating` als Rohwert (z. B. `PG-13`, `TV-14`, `de/12`); Anzeige als FSK nur über [fskLabel]. */
    val contentRating: String? = null,
    /** Plex `audienceRating`, nur im Bereich 0–10. */
    val audienceRating: Double? = null,
    /**
     * A6 (H4): Plex availability of a Requests title from [com.plexcinema.domain.usecase.PlexAvailabilityPolicy].
     * Null = not evaluated (Plex items and surfaces that do not use the policy yet).
     */
    val plexAvailability: PlexAvailability? = null,
    /** HOME-003: Plex facts behind a series entry in „Kürzlich hinzugefügt“ (null everywhere else). */
    val recentSeriesFacts: RecentSeriesFacts? = null,
    /** HOME-003: what was added (new series, season(s) or episodes); null for movies or when Plex gave no answer. */
    val recentSeriesAddition: RecentSeriesAddition? = null
) {
    /**
     * Effektiver RatingKey für Wiedergabe, Watch-Status und Continue-Watching-Abgleich
     * (bei Episoden der Episoden-Key, bei Filmen der Film-Key).
     */
    val effectiveActionRatingKey: String
        get() = episodeContext?.episodeRatingKey?.takeIf { it.isNotBlank() }
            ?: playableRatingKey?.takeIf { it.isNotBlank() }
            ?: id
}

/** HOME-003: kinds of a series addition in „Kürzlich hinzugefügt“. */
enum class RecentSeriesAdditionKind { NEW_SERIES, NEW_SEASON, NEW_SEASONS, NEW_EPISODES }

/**
 * HOME-003: result of [com.plexcinema.domain.usecase.RecentSeriesAdditionPolicy].
 * [seasonNumbers]: the new seasons (or all seasons of a new series, or the seasons of new episodes);
 * [episodes]: season/episode pairs, only for [RecentSeriesAdditionKind.NEW_EPISODES].
 */
data class RecentSeriesAddition(
    val kind: RecentSeriesAdditionKind,
    val seasonNumbers: List<Int> = emptyList(),
    val episodes: List<Pair<Int, Int>> = emptyList()
)

/** HOME-003: one season of the show as Plex reports it (`/library/metadata/{show}/children`). */
data class RecentSeasonFact(val number: Int, val addedAtEpochSec: Long?, val episodeCount: Int?)

/** HOME-003: one recently added episode of the show (`/library/sections/{id}/recentlyAdded`). */
data class RecentEpisodeFact(val seasonNumber: Int, val episodeNumber: Int, val addedAtEpochSec: Long)

data class RecentSeriesFacts(
    val seasons: List<RecentSeasonFact>,
    val recentEpisodes: List<RecentEpisodeFact>,
    val showTmdbId: Long? = null
)

enum class SeasonCompletionStatus {
    COMPLETED,
    NOT_COMPLETED,
    UNKNOWN
}

data class Episode(
    val number: Int,
    val title: String,
    val durationMinutes: Int,
    val watched: Boolean = false,
    val viewCount: Int? = if (watched) 1 else null,
    val availableInPlex: Boolean = true,
    val ratingKey: String = "",
    val progressPercent: Int = 0,
    val viewOffsetMs: Long = 0L,
    val lastViewedAtEpochSec: Long? = null,
    val artworkUrl: String? = null,
    val overview: String? = null,
    val year: Int? = null,
    val durationMs: Long? = null,
    /** Joe 2026-12-07: resolution label of the episode file („4K“, „1080p“), for the series meta line. */
    val videoResolution: String? = null
) {
    /**
     * Eine Episode gilt nur dann als nachweislich gesehen, wenn `viewCount > 0` vorliegt.
     * Fehlende (`null`), `0` oder negative Werte sowie bloße Fortschrittsprozente genügen nicht.
     */
    fun isProvablyWatched(): Boolean = viewCount != null && viewCount > 0
}

data class Season(
    val seasonNumber: Int,
    val title: String,
    val episodes: List<Episode>,
    val episodesComplete: Boolean = true,
    val expectedEpisodeCount: Int? = null
) {
    val completionStatus: SeasonCompletionStatus
        get() = com.plexcinema.domain.usecase.SeasonCompletionPolicy.evaluate(this)
}

/** Ziel der Zeile „Als Nächstes“: Folge samt Staffelnummer (für `S01E03`). */
data class NextUpEpisode(val seasonNumber: Int, val episode: Episode)

data class SeriesDetail(
    val item: MediaItem,
    val seasons: List<Season>
) {
    /**
     * Die Folge für „Als Nächstes“, unabhängig von der gewählten Staffel. Specials (Staffel 0) zählen nicht.
     * 1. Die zuletzt begonnene reguläre Folge (Fortschritt > 0, nicht gesehen).
     * 2. Sonst die erste ungesehene Folge nach der zuletzt gesehenen (in Staffel- und Folgenreihenfolge),
     *    ohne solche Folge die erste ungesehene überhaupt.
     * 3. Ist alles gesehen: die erste reguläre Folge.
     * Ohne reguläre Folgen (leere Serie oder nur Specials): `null`.
     */
    fun nextUp(): NextUpEpisode? {
        val regular = seasons.filter { it.seasonNumber > 0 }
            .sortedBy { it.seasonNumber }
            .flatMap { season ->
                season.episodes.filter { it.ratingKey.isNotBlank() }.sortedBy { it.number }
                    .map { NextUpEpisode(season.seasonNumber, it) }
            }
        if (regular.isEmpty()) return null
        regular.filter { it.episode.progressPercent > 0 && !it.episode.watched }
            .maxByOrNull { it.episode.lastViewedAtEpochSec ?: 0L }
            ?.let { return it }
        val lastWatched = regular.indices.filter { regular[it].episode.watched }
            .maxByOrNull { regular[it].episode.lastViewedAtEpochSec ?: 0L }
        val afterLast = lastWatched?.let { idx -> regular.drop(idx + 1).firstOrNull { !it.episode.watched } }
        return afterLast ?: regular.firstOrNull { !it.episode.watched } ?: regular.first()
    }

    /**
     * Ermittelt die Staffel mit der zuletzt begonnenen Episode (progressPercent > 0), sonst Staffel-Index 0.
     */
    fun resolveDefaultSeasonIndex(): Int {
        var bestSeasonIndex = -1
        var bestLastViewed = Long.MIN_VALUE
        var bestProgress = -1
        seasons.forEachIndexed { sIdx, season ->
            season.episodes.forEach { ep ->
                if (ep.progressPercent > 0 && ep.ratingKey.isNotBlank()) {
                    val viewed = ep.lastViewedAtEpochSec ?: 0L
                    if (viewed > bestLastViewed || (viewed == bestLastViewed && ep.progressPercent > bestProgress)) {
                        bestLastViewed = viewed
                        bestProgress = ep.progressPercent
                        bestSeasonIndex = sIdx
                    }
                }
            }
        }
        return if (bestSeasonIndex >= 0) bestSeasonIndex else 0
    }

    /**
     * Ermittelt die Ziel-Episode für den Hero-Button der Seriendetailseite:
     * 1. Zuletzt begonnene Episode (`progressPercent > 0`) der aktiven Staffel mit gültigem `ratingKey`.
     * 2. Nächste ungesehene Episode der aktiven Staffel mit gültigem `ratingKey`.
     * 3. Fallback: zuletzt begonnene Episode über alle Staffeln, sonst erste Episode der ersten Staffel.
     */
    fun resolveHeroEpisode(activeSeasonIndex: Int): Episode? {
        val activeSeason = seasons.getOrNull(activeSeasonIndex)
        val inProgressInSeason = activeSeason?.episodes
            ?.filter { it.progressPercent > 0 && it.ratingKey.isNotBlank() }
            ?.maxWithOrNull(
                compareBy<Episode>({ it.lastViewedAtEpochSec ?: 0L }, { it.number })
            )
        if (inProgressInSeason != null) return inProgressInSeason

        val nextUnwatched = activeSeason?.episodes
            ?.firstOrNull { !it.watched && it.ratingKey.isNotBlank() }
        if (nextUnwatched != null) return nextUnwatched

        val inProgressAnySeason = seasons.asSequence()
            .flatMap { it.episodes.asSequence() }
            .filter { it.progressPercent > 0 && it.ratingKey.isNotBlank() }
            .maxWithOrNull(
                compareBy<Episode>({ it.lastViewedAtEpochSec ?: 0L }, { it.number })
            )
        if (inProgressAnySeason != null) return inProgressAnySeason

        return seasons.firstOrNull()?.episodes
            ?.firstOrNull { it.ratingKey.isNotBlank() }
    }

    /**
     * Ermittelt den gültigen Plex-ratingKey für den Hero-Button "Episode abspielen" / "Fortsetzen".
     */
    fun resolveHeroEpisodeRatingKey(activeSeasonIndex: Int): String? =
        resolveHeroEpisode(activeSeasonIndex)?.ratingKey

    /**
     * Ermittelt die Staffelnummer der aufgelösten Hero-Episode (auch bei Staffel-Fallback).
     */
    fun resolveHeroSeasonNumber(activeSeasonIndex: Int): Int? {
        val episode = resolveHeroEpisode(activeSeasonIndex) ?: return null
        return seasons.firstOrNull { season ->
            season.episodes.any { it === episode || (episode.ratingKey.isNotBlank() && it.ratingKey == episode.ratingKey) }
        }?.seasonNumber
    }
}

/**
 * HOME-004: resume line („S1 E2 · Noch 35 Min“) built when it is shown, so it follows the app language
 * without reloading. Same rule as the line `PlexMediaApi` stores; without a running position the stored line stays.
 */
fun MediaItem.resumeLine(): String? {
    val duration = durationMs ?: return resumeSubtitle
    if (viewOffsetMs <= 0L || duration <= viewOffsetMs) return resumeSubtitle
    val minutes = ceil((duration - viewOffsetMs) / 60_000.0).toInt().coerceAtLeast(1)
    val left = AppText.pick("Noch $minutes Min", "$minutes min left")
    val season = episodeContext?.seasonNumber
    val episode = episodeContext?.episodeNumber
    return if (season != null && episode != null) "S$season E$episode · $left" else left
}

/**
 * Formatiert Staffel- und Episodennummer einheitlich als `Sxx · Eyy` (mit führenden Nullen).
 * Gibt `null` zurück, wenn Staffel- oder Episodennummer fehlt oder ungültig (`<= 0`) ist.
 */
fun formatSeasonEpisodeCode(seasonNumber: Int?, episodeNumber: Int?): String? {
    if (seasonNumber == null || episodeNumber == null || seasonNumber <= 0 || episodeNumber <= 0) {
        return null
    }
    val seasonPart = seasonNumber.toString().padStart(2, '0')
    val episodePart = episodeNumber.toString().padStart(2, '0')
    return "S$seasonPart · E$episodePart"
}

/**
 * Formatiert das primäre Continue-Watching-/Play-CTA-Label für Filme und Serienepisoden (PLAY-001).
 */
fun formatContinueWatchingCta(
    type: MediaType,
    progressPercent: Int,
    seasonNumber: Int? = null,
    episodeNumber: Int? = null
): String {
    if (progressPercent <= 0) {
        return if (type == MediaType.SERIES) AppText.pick("Episode abspielen", "Play episode") else AppText.pick("Abspielen", "Play")
    }
    if (type != MediaType.SERIES) {
        return AppText.pick("Fortsetzen ($progressPercent%)", "Resume ($progressPercent%)")
    }
    val episodeCode = formatSeasonEpisodeCode(seasonNumber, episodeNumber)
    return if (episodeCode != null) {
        AppText.pick("$episodeCode – Fortsetzen ($progressPercent%)", "$episodeCode – Resume ($progressPercent%)")
    } else {
        AppText.pick("Fortsetzen ($progressPercent%)", "Resume ($progressPercent%)")
    }
}

/** Staffeln in Plex-Reihenfolge, Specials (`seasonNumber == 0`) als letzte Staffel. */
fun List<Season>.withSpecialsLast(): List<Season> = filter { it.seasonNumber != 0 } + filter { it.seasonNumber == 0 }

/** Episodencode für Detailseiten nach Terminologie: `S01E03` (Specials: `S00E01`). Der Player nutzt [formatSeasonEpisodeCode]. */
fun formatEpisodeCode(seasonNumber: Int?, episodeNumber: Int?): String? {
    if (seasonNumber == null || episodeNumber == null || seasonNumber < 0 || episodeNumber <= 0) return null
    return "S" + seasonNumber.toString().padStart(2, '0') + "E" + episodeNumber.toString().padStart(2, '0')
}

/** Beschriftungen der Detailseiten nach `TERMINOLOGY.md` (M5). */
object DetailLabels {
    val PLAY: String get() = AppText.pick("Abspielen", "Play")
    val FROM_START: String get() = AppText.pick("Von Anfang", "From start")
    val TRAILER: String get() = AppText.pick("Trailer ansehen", "Watch trailer")
    val NEXT_UP: String get() = AppText.pick("Als Nächstes", "Up next")

    /**
     * Primäraktion (Joe 2026-12-07): „Fortsetzen“ bei begonnenem Titel, sonst „Abspielen“, ohne Prozentzahl (der
     * Fortschritt steht als Kreis im Button). Serien stellen den Folgencode voran: „S01E03 Fortsetzen“.
     */
    fun primaryAction(progressPercent: Int, episodeCode: String? = null): String {
        val started = progressPercent in 1..99
        return if (episodeCode == null) {
            if (started) AppText.pick("Fortsetzen", "Resume") else PLAY
        } else if (started) {
            AppText.pick("$episodeCode Fortsetzen", "Resume $episodeCode")
        } else {
            AppText.pick("$episodeCode Abspielen", "Play $episodeCode")
        }
    }

    /**
     * Restzeit im Fortsetzen-Button, ohne Klammern: „noch 45 Min“, ab einer Stunde „noch 1:05 h“.
     * Zahl und Einheit sind fest verbunden (U+00A0), damit sie nie getrennt werden.
     */
    fun remaining(minutes: Int): String {
        val time = if (minutes < 60) AppText.pick("$minutes\u00A0Min", "$minutes\u00A0min")
        else "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}\u00A0" + "h"
        return AppText.pick("noch $time", "$time left")
    }

    /** „Von Anfang“ gibt es nur bei begonnenen Titeln. */
    fun offersFromStart(progressPercent: Int): Boolean = progressPercent in 1..99
}

private val FSK_PATTERN = Regex("^\\s*(?:de/|fsk\\s*)(\\d{1,2})\\s*$", RegexOption.IGNORE_CASE)

/**
 * „FSK 12“ nur für nachweislich deutsche Freigaben (`de/12` oder `FSK 12`, Stufen 0/6/12/16/18).
 * US-Werte wie `PG-13` oder `TV-14` (so liefert der PMS sie heute) sind keine FSK: Ergebnis `null`, die Angabe entfällt.
 */
fun fskLabel(contentRating: String?): String? {
    val age = FSK_PATTERN.find(contentRating ?: return null)?.groupValues?.get(1)?.toInt() ?: return null
    return if (age in setOf(0, 6, 12, 16, 18)) "FSK $age" else null
}

data class SeerrRequest(
    val requestId: Long,
    val mediaTitle: String,
    val mediaType: MediaType,
    val status: AvailabilityStatus,
    val is4k: Boolean,
    val requestedBy: String,
    val tmdbId: Long? = null,
    val posterUrl: String? = null
)

enum class SeerrConnectionStatus { NOT_CONFIGURED, DISCONNECTED, CONNECTING, CONNECTED, ERROR }

/** Why there is no usable Seerr session (Joe 2026-12-08); null while signed in or never signed in. */
enum class SeerrSessionProblem { UNREACHABLE, SIGN_IN_FAILED, SESSION_EXPIRED, NO_PERMISSION }

data class SeerrConnectionSnapshot(
    val endpoint: String = "",
    val status: SeerrConnectionStatus = SeerrConnectionStatus.NOT_CONFIGURED,
    val username: String? = null,
    val serverVersion: String? = null,
    val detail: String? = null,
    val problem: SeerrSessionProblem? = null
) {
    /** Discover shows the „Mit Plex anmelden“ card instead of its feed: a server is set, but no session works. */
    val needsSignIn: Boolean
        get() = endpoint.isNotBlank() && status != SeerrConnectionStatus.CONNECTED
}

/** Result of the Seerr connection test (reachability, version, and the session if it belongs to this address). */
data class SeerrTestResult(val version: String, val username: String?)

enum class UnifiedSearchSource { PLEX, SEERR }

/** A single presentation result; [canRequest] is true only for a real Seerr/TMDB match. */
data class UnifiedSearchItem(
    val item: MediaItem,
    val source: UnifiedSearchSource,
    val availableInPlex: Boolean,
    val canRequest: Boolean
)

data class UnifiedSearchResult(
    val plexMatches: List<MediaItem>,
    val seerrMatches: List<MediaItem>,
    val combinedMatches: List<UnifiedSearchItem> = emptyList(),
    /** Whether the Requests (Seerr) query succeeded; distinguishes „no hits“ from „not reachable“ (M5 P2). */
    val requestsSource: SearchSourceStatus = SearchSourceStatus.OK,
    /** A9 (R3): Plex catalog behind the Requests hits. Not OK: no hit is requestable, the search says so. */
    val plexCatalogStatus: SearchSourceStatus = SearchSourceStatus.OK
)

/**
 * State of a data source (Bericht 10 §9.1/§15.2):
 * - [OK]: the source answered and the result is complete, even when empty.
 * - [NOT_CONNECTED]: the source is not set up or has no session. No error, but no result either.
 * - [UNAVAILABLE]: set up, but the call failed or the result is incomplete.
 */
enum class SearchSourceStatus { OK, NOT_CONNECTED, UNAVAILABLE }

/**
 * Plex availability of a remote (Requests) title, an axis of its own next to the Seerr [AvailabilityStatus]
 * (Bericht 10 §15.1). Never encode an unknown Plex state as [AvailabilityStatus.UNKNOWN]: there it means
 * „Seerr does not know the title“ and counts as requestable.
 */
enum class PlexAvailability {
    /** Complete catalog and a TMDB-GUID match, or a title/year match confirmed on opening. */
    IN_PLEX,
    /** Complete catalog without a match and without a title/year candidate. */
    NOT_IN_PLEX,
    /** Catalog not OK, ambiguous candidates or an unconfirmed title/year match: no request action. */
    UNKNOWN
}
