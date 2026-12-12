package com.plexcinema.integrations.seerr

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.SeerrCertificationEntry
import com.plexcinema.domain.model.SeerrDetailRules
import com.plexcinema.domain.usecase.LogoCandidate
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

data class SeerrAuthResponse(val sessionCookie: String, val username: String?)
data class SeerrServerStatus(val version: String)
data class SeerrSearchMedia(
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
    val year: Int?,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val availabilityCode: Int,
    val hasRequests: Boolean
)
internal const val REQUEST_PAGE_SIZE = 50
internal const val REQUEST_MAX_PAGES = 40
/** Trending pages for Discover: 3 × 20 mixed entries. */
internal const val TRENDING_PAGES = 3

data class SeerrRequestRaw(
    val requestId: Long,
    val mediaType: String,
    val tmdbId: Long?,
    val title: String?,
    val posterPath: String?,
    val requestStatusCode: Int,
    val mediaStatusCode: Int,
    val is4k: Boolean,
    val requestedBy: String
)
data class SeerrMediaSummary(
    val tmdbId: Long,
    val title: String,
    val posterPath: String?
)
data class SeerrTvSeasonRaw(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int,
    val statusCode: Int,
    val airDate: String?
)
/** Raw values of one Seerr detail response (M5 SE1); rules are applied in `SeerrDetailRules`. */
data class SeerrMediaDetailDto(
    val summary: SeerrMediaSummary,
    val logos: List<LogoCandidate>,
    val cast: List<SeerrCastDto>,
    val seasons: List<SeerrTvSeasonRaw>,
    val genres: List<String>,
    val runtime: Int?,
    val voteAverage: Double?,
    val voteCount: Int?,
    val certifications: List<SeerrCertificationEntry>,
    val mediaStatusCode: Int,
    /** M5 SE2b: from the same response; blank values are null. */
    val overview: String? = null,
    val backdropPath: String? = null,
    /** `releaseDate` (movie) or `firstAirDate` (series), raw ISO date. */
    val releaseDate: String? = null,
)
data class SeerrCastDto(
    val tmdbPersonId: Long?,
    val name: String,
    val character: String?,
    val profilePath: String?
)
data class SeerrPersonDto(
    val tmdbPersonId: Long,
    val name: String,
    val biography: String?,
    val birthday: String?,
    val placeOfBirth: String?,
    val profilePath: String?
)

/** Thin, endpoint-configured Seerr HTTP client. It never logs response bodies or cookies. */
@Singleton
class SeerrApi @Inject constructor(private val httpClient: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun status(endpoint: String): AppResult<SeerrServerStatus> = request(endpoint, "/api/v1/status") { body, _ ->
        val version = body.jsonObject["version"]?.jsonPrimitive?.content.orEmpty()
        if (version.isBlank()) AppResult.Error(AppError.Unknown(AppText.pick("Seerr hat keine Versionsangabe geliefert.", "Seerr returned no version.")))
        else AppResult.Success(SeerrServerStatus(version))
    }

    suspend fun authenticatePlex(endpoint: String, plexToken: String): AppResult<SeerrAuthResponse> = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject { put("authToken", plexToken) }.toString()
            val response = httpClient.newCall(
                Request.Builder().url(endpoint + "/api/v1/auth/plex")
                    .post(payload.toRequestBody("application/json".toMediaType())).build()
            ).execute()
            response.use {
                if (!it.isSuccessful) return@withContext errorFor(it.code)
                val cookie = it.headers("Set-Cookie").firstOrNull { header -> header.startsWith("connect.sid=") }
                    ?.substringBefore(';')
                    ?: return@withContext AppResult.Error(AppError.Auth(AppText.pick("Seerr hat keine Sitzung erstellt.", "Seerr did not create a session.")))
                val username = runCatching { json.parseToJsonElement(it.body?.string().orEmpty()).jsonObject["plexUsername"]?.jsonPrimitive?.content }
                    .getOrNull()
                AppResult.Success(SeerrAuthResponse(cookie, username))
            }
        } catch (t: Throwable) { AppResult.Error(AppError.Network(AppText.pick("Seerr-Anmeldung nicht erreichbar.", "Seerr sign-in unreachable."), t)) }
    }

    /** Ends the session on the Seerr server; the caller clears the local cookie whatever the answer. */
    suspend fun logout(endpoint: String, sessionCookie: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            httpClient.newCall(
                Request.Builder().url(endpoint + "/api/v1/auth/logout")
                    .header("Cookie", sessionCookie)
                    .post(ByteArray(0).toRequestBody(null)).build()
            ).execute().use { if (it.isSuccessful) AppResult.Success(Unit) else errorFor(it.code) }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            AppResult.Error(AppError.Network(AppText.pick("Seerr nicht erreichbar.", "Seerr unreachable."), t))
        }
    }

    suspend fun currentUser(endpoint: String, sessionCookie: String): AppResult<String?> = request(endpoint, "/api/v1/auth/me", sessionCookie) { body, _ ->
        val o = body.jsonObject
        AppResult.Success(o["plexUsername"]?.jsonPrimitive?.content ?: o["username"]?.jsonPrimitive?.content)
    }

    // Seerr rejects form encoding (`+` for a space, M5 K1): spaces go as %20. A query Seerr rejects (HTTP 400) has
    // no hits; Requests is reachable, so it is not a network error.
    suspend fun search(endpoint: String, sessionCookie: String, query: String): AppResult<List<SeerrSearchMedia>> = request(
        endpoint,
        "/api/v1/search?query=${URLEncoder.encode(query, Charsets.UTF_8.name()).replace("+", "%20")}&language=de",
        sessionCookie
    ) { body, _ ->
        val results = body.jsonObject["results"]?.jsonArray.orEmpty()
        AppResult.Success(results.mapNotNull { parseMedia(it) }.filter { it.mediaType == "movie" || it.mediaType == "tv" })
    }

    /**
     * Trending titles, the first [pages] pages (Joe 2026-12-07: „Trending Serien“ showed only two titles).
     * Seerr's trending list mixes movies, series and people at 20 entries per page; one page left only a few series
     * after the hero took three and Plex titles were filtered out. Page 1 decides success; a later page that fails
     * or comes back empty ends the run with what was loaded (a shorter row, never an error for the whole feed).
     */
    suspend fun discoverTrending(
        endpoint: String,
        sessionCookie: String,
        pages: Int = TRENDING_PAGES
    ): AppResult<List<SeerrSearchMedia>> {
        val all = mutableListOf<SeerrSearchMedia>()
        for (page in 1..pages.coerceAtLeast(1)) {
            val res = request(endpoint, "/api/v1/discover/trending?page=$page&language=de", sessionCookie) { body, _ ->
                val o = body.jsonObject
                val results = o["results"]?.jsonArray.orEmpty()
                val totalPages = o["totalPages"]?.jsonPrimitive?.intOrNull
                AppResult.Success(
                    results.mapNotNull { parseMedia(it) }.filter { it.mediaType == "movie" || it.mediaType == "tv" } to totalPages
                )
            }
            when (res) {
                is AppResult.Error -> if (page == 1) return res else break
                is AppResult.Success -> {
                    val (items, totalPages) = res.data
                    all += items
                    if (items.isEmpty() || (totalPages != null && page >= totalPages)) break
                }
            }
        }
        return AppResult.Success(all.distinctBy { it.mediaType to it.tmdbId })
    }

    suspend fun discoverMovies(endpoint: String, sessionCookie: String): AppResult<List<SeerrSearchMedia>> = request(
        endpoint, "/api/v1/discover/movies?language=de", sessionCookie
    ) { body, _ ->
        val results = body.jsonObject["results"]?.jsonArray.orEmpty()
        AppResult.Success(results.mapNotNull { parseMedia(it, defaultMediaType = "movie") })
    }

    suspend fun discoverTv(endpoint: String, sessionCookie: String): AppResult<List<SeerrSearchMedia>> = request(
        endpoint, "/api/v1/discover/tv?language=de", sessionCookie
    ) { body, _ ->
        val results = body.jsonObject["results"]?.jsonArray.orEmpty()
        AppResult.Success(results.mapNotNull { parseMedia(it, defaultMediaType = "tv") })
    }

    /**
     * All requests, page by page (C-2, F-05/F-23): `take`/`skip` until `pageInfo.results` is reached. A page that
     * fails, or a run that does not end within [maxPages], is an error, never a partial list presented as complete.
     */
    suspend fun listRequests(
        endpoint: String,
        sessionCookie: String,
        pageSize: Int = REQUEST_PAGE_SIZE,
        maxPages: Int = REQUEST_MAX_PAGES
    ): AppResult<List<SeerrRequestRaw>> {
        val all = mutableListOf<SeerrRequestRaw>()
        var skip = 0
        repeat(maxPages) {
            val page = request(endpoint, "/api/v1/request?take=$pageSize&skip=$skip&sort=added", sessionCookie) { body, _ ->
                val o = body.jsonObject
                val results = o["results"]?.jsonArray
                    ?: return@request AppResult.Error(AppError.Unknown(AppText.pick("Seerr-Antwort konnte nicht gelesen werden.", "The Seerr response could not be read.")))
                val total = o["pageInfo"]?.jsonObject?.get("results")?.jsonPrimitive?.intOrNull
                AppResult.Success(Triple(results.size, results.mapNotNull(::parseRequest), total))
            }
            val (count, items, total) = when (page) {
                is AppResult.Error -> return page
                is AppResult.Success -> page.data
            }
            all += items
            skip += count
            val done = count == 0 || (if (total != null) skip >= total else count < pageSize)
            if (done) return AppResult.Success(all.distinctBy { it.requestId })
        }
        return AppResult.Error(AppError.Unknown(AppText.pick("Seerr-Anfragen konnten nicht vollständig geladen werden.", "Seerr requests could not be loaded completely.")))
    }

    /** One detail request (`GET /api/v1/movie|tv/{tmdbId}?language=de`) with every field SE1 needs. */
    suspend fun mediaDetail(
        endpoint: String,
        sessionCookie: String,
        mediaType: String,
        tmdbId: Long
    ): AppResult<SeerrMediaDetailDto> {
        val segment = if (mediaType == "movie") "movie" else "tv"
        return request(endpoint, "/api/v1/$segment/$tmdbId?language=de", sessionCookie) { body, _ ->
            parseMediaDetail(body.jsonObject, tmdbId, segment)
        }
    }

    suspend fun mediaSummary(endpoint: String, sessionCookie: String, mediaType: String, tmdbId: Long): AppResult<SeerrMediaSummary> =
        when (val res = mediaDetail(endpoint, sessionCookie, mediaType, tmdbId)) {
            is AppResult.Error -> res
            is AppResult.Success -> if (res.data.summary.title.isBlank()) {
                AppResult.Error(AppError.NotFound(AppText.pick("Kein Titel für TMDB $tmdbId", "No title for TMDB $tmdbId")))
            } else {
                AppResult.Success(res.data.summary)
            }
        }

    suspend fun mediaLogoCandidates(endpoint: String, sessionCookie: String, mediaType: String, tmdbId: Long): AppResult<List<LogoCandidate>> =
        mediaDetail(endpoint, sessionCookie, mediaType, tmdbId).map { it.logos }

    private fun JsonObject.nonBlankString(key: String): String? =
        runCatching { this[key]?.jsonPrimitive?.contentOrNull?.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }

    private fun parseMediaDetail(o: JsonObject, tmdbId: Long, segment: String): AppResult<SeerrMediaDetailDto> {
        // Logos, cast and seasons do not need a title; callers that do check for blank.
        val title = (o["title"] ?: o["name"])?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val posterPath = o["posterPath"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val mediaInfo = runCatching { o["mediaInfo"]?.jsonObject }.getOrNull()
        return AppResult.Success(
            SeerrMediaDetailDto(
                summary = SeerrMediaSummary(tmdbId = tmdbId, title = title, posterPath = posterPath),
                logos = parseLogos(o),
                cast = parseCast(o),
                seasons = if (segment == "tv") parseSeasons(o, mediaInfo) else emptyList(),
                genres = runCatching { o["genres"]?.jsonArray }.getOrNull().orEmpty().mapNotNull {
                    runCatching { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.trim() }.getOrNull()?.takeIf { n -> n.isNotEmpty() }
                },
                runtime = runCatching { o["runtime"]?.jsonPrimitive?.intOrNull }.getOrNull(),
                voteAverage = runCatching { o["voteAverage"]?.jsonPrimitive?.doubleOrNull }.getOrNull(),
                voteCount = runCatching { o["voteCount"]?.jsonPrimitive?.intOrNull }.getOrNull(),
                certifications = parseGermanCertifications(o, segment),
                mediaStatusCode = mediaInfo?.get("status")?.jsonPrimitive?.intOrNull ?: 1,
                overview = o.nonBlankString("overview"),
                backdropPath = o.nonBlankString("backdropPath"),
                releaseDate = o.nonBlankString(if (segment == "tv") "firstAirDate" else "releaseDate"),
            )
        )
    }

    /** DE entries: movie `releases.results[].release_dates[]` (certification + type), series `contentRatings.results[].rating`. */
    private fun parseGermanCertifications(o: JsonObject, segment: String): List<SeerrCertificationEntry> = runCatching {
        val container = if (segment == "movie") o["releases"] else o["contentRatings"]
        val de = container?.jsonObject?.get("results")?.jsonArray.orEmpty()
            .map { it.jsonObject }
            .filter { it["iso_3166_1"]?.jsonPrimitive?.contentOrNull.equals("DE", ignoreCase = true) }
        if (segment == "movie") {
            de.flatMap { it["release_dates"]?.jsonArray.orEmpty() }.mapNotNull { el ->
                val r = el.jsonObject
                val value = r["certification"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                SeerrCertificationEntry(type = r["type"]?.jsonPrimitive?.intOrNull, value = value)
            }
        } else {
            de.mapNotNull { r -> r["rating"]?.jsonPrimitive?.contentOrNull?.let { SeerrCertificationEntry(type = null, value = it) } }
        }
    }.getOrDefault(emptyList())

    private fun parseLogos(o: JsonObject): List<LogoCandidate> {
        val candidates = mutableListOf<LogoCandidate>()
        val originalLang = o["originalLanguage"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()
        val imagesObj = runCatching { o["images"]?.jsonObject }.getOrNull()
        val logosArray = runCatching { imagesObj?.get("logos")?.jsonArray }.getOrNull().orEmpty()
        for (el in logosArray) {
            val logoObj = runCatching { el.jsonObject }.getOrNull() ?: continue
            val rawPath = (logoObj["filePath"] ?: logoObj["file_path"])?.jsonPrimitive?.contentOrNull
                ?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) } ?: continue
            val url = if (rawPath.startsWith("https://", ignoreCase = true)) {
                rawPath
            } else if (rawPath.startsWith("http://", ignoreCase = true)) {
                continue
            } else {
                val norm = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
                "https://image.tmdb.org/t/p/original$norm"
            }
            val lang = (logoObj["iso6391"] ?: logoObj["iso_639_1"])?.jsonPrimitive?.contentOrNull
                ?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "null" }
            val width = logoObj["width"]?.jsonPrimitive?.intOrNull
            val height = logoObj["height"]?.jsonPrimitive?.intOrNull
            val aspect = if (width != null && height != null && height > 0) width.toFloat() / height.toFloat() else null
            val isPngOrWebp = rawPath.endsWith(".png", ignoreCase = true) || rawPath.endsWith(".webp", ignoreCase = true)
            candidates += LogoCandidate(
                url = url,
                language = lang,
                isOriginalLanguage = lang != null && lang == originalLang,
                isTransparentPng = isPngOrWebp,
                aspectRatio = aspect,
                width = width,
                height = height
            )
        }
        if (candidates.isEmpty()) {
            val singlePath = (o["logoPath"] ?: o["logo_path"])?.jsonPrimitive?.contentOrNull
                ?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            if (singlePath != null && !singlePath.startsWith("http://", ignoreCase = true)) {
                val url = if (singlePath.startsWith("https://", ignoreCase = true)) {
                    singlePath
                } else {
                    val norm = if (singlePath.startsWith("/")) singlePath else "/$singlePath"
                    "https://image.tmdb.org/t/p/original$norm"
                }
                candidates += LogoCandidate(url = url, isTransparentPng = true)
            }
        }
        return candidates
    }

    suspend fun similarMedia(
        endpoint: String,
        sessionCookie: String,
        mediaType: String,
        tmdbId: Long
    ): AppResult<List<SeerrSearchMedia>> {
        val segment = if (mediaType == "movie") "movie" else "tv"
        return request(endpoint, "/api/v1/$segment/$tmdbId/similar?language=de", sessionCookie) { body, _ ->
            val results = body.jsonObject["results"]?.jsonArray.orEmpty()
            AppResult.Success(results.mapNotNull { parseMedia(it, defaultMediaType = segment) })
        }
    }

    suspend fun mediaCredits(endpoint: String, sessionCookie: String, mediaType: String, tmdbId: Long): AppResult<List<SeerrCastDto>> =
        mediaDetail(endpoint, sessionCookie, mediaType, tmdbId).map { it.cast }

    private fun parseCast(o: JsonObject): List<SeerrCastDto> {
        val cast = runCatching { o["credits"]?.jsonObject?.get("cast")?.jsonArray }.getOrNull().orEmpty()
        return cast.mapNotNull { el ->
            runCatching {
                val c = el.jsonObject
                val name = c["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                SeerrCastDto(
                    tmdbPersonId = c["id"]?.jsonPrimitive?.longOrNull,
                    name = name,
                    character = c["character"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() },
                    profilePath = c["profilePath"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                )
            }.getOrNull()
        }
    }

    suspend fun personDetail(
        endpoint: String,
        sessionCookie: String,
        tmdbPersonId: Long,
        language: String = "de"
    ): AppResult<SeerrPersonDto> {
        val cleanLang = URLEncoder.encode(language.trim().ifBlank { "de" }, Charsets.UTF_8.name())
        return request(
            endpoint, "/api/v1/person/$tmdbPersonId?language=$cleanLang", sessionCookie
        ) { body, _ ->
            val o = body.jsonObject
            val name = o["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@request AppResult.Error(AppError.NotFound(AppText.pick("Person #$tmdbPersonId nicht gefunden.", "Person #$tmdbPersonId not found.")))
            AppResult.Success(
                SeerrPersonDto(
                    tmdbPersonId = o["id"]?.jsonPrimitive?.longOrNull ?: tmdbPersonId,
                    name = name,
                    biography = o["biography"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() },
                    birthday = o["birthday"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() },
                    placeOfBirth = o["placeOfBirth"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() },
                    profilePath = o["profilePath"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                )
            )
        }
    }

    suspend fun personCredits(
        endpoint: String,
        sessionCookie: String,
        tmdbPersonId: Long
    ): AppResult<List<SeerrSearchMedia>> = request(
        endpoint, "/api/v1/person/$tmdbPersonId/combined_credits?language=de", sessionCookie
    ) { body, _ ->
        val cast = body.jsonObject["cast"]?.jsonArray.orEmpty()
        AppResult.Success(cast.mapNotNull { parseMedia(it) }.filter { it.mediaType == "movie" || it.mediaType == "tv" })
    }

    /** Seasons of a series with their Seerr state, from the shared detail request. */
    suspend fun tvSeasons(
        endpoint: String,
        sessionCookie: String,
        tmdbId: Long
    ): AppResult<List<SeerrTvSeasonRaw>> {
        if (tmdbId <= 0L) {
            return AppResult.Error(AppError.Unknown(AppText.pick("Ungültige oder fehlende TMDB-ID.", "Invalid or missing TMDB ID.")))
        }
        return mediaDetail(endpoint, sessionCookie, "tv", tmdbId).map { it.seasons }
    }

    /**
     * Seasons with episodes (`episodeCount > 0`; announced empty seasons drop out), Specials last.
     * State per season via [SeerrDetailRules.seasonStatus]: `mediaInfo.seasons[].status` is a media status,
     * `mediaInfo.requests[].seasons[].status` a request status (Seerr 3.5.2 `Season` / `SeasonRequest`).
     */
    private fun parseSeasons(o: JsonObject, mediaInfo: JsonObject?): List<SeerrTvSeasonRaw> {
        val mediaStatus = mutableMapOf<Int, Int>()
        runCatching { mediaInfo?.get("seasons")?.jsonArray }.getOrNull().orEmpty().forEach { el ->
            val sObj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
            val num = sObj["seasonNumber"]?.jsonPrimitive?.intOrNull ?: return@forEach
            sObj["status"]?.jsonPrimitive?.intOrNull?.let { mediaStatus[num] = it }
        }
        val requestStatuses = mutableMapOf<Int, MutableList<Int>>()
        runCatching { mediaInfo?.get("requests")?.jsonArray }.getOrNull().orEmpty().forEach { el ->
            val rObj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
            // A request without status counts as pending, as before.
            val reqStatus = rObj["status"]?.jsonPrimitive?.intOrNull ?: 1
            runCatching { rObj["seasons"]?.jsonArray }.getOrNull().orEmpty().forEach { rsEl ->
                val rsObj = runCatching { rsEl.jsonObject }.getOrNull() ?: return@forEach
                val num = rsObj["seasonNumber"]?.jsonPrimitive?.intOrNull ?: return@forEach
                val seasonReqStatus = rsObj["status"]?.jsonPrimitive?.intOrNull ?: reqStatus
                // Season and request must both be active (1 PENDING, 2 APPROVED).
                if (reqStatus in 1..2) requestStatuses.getOrPut(num) { mutableListOf() } += seasonReqStatus
            }
        }
        return runCatching { o["seasons"]?.jsonArray }.getOrNull().orEmpty().mapNotNull { el ->
            runCatching {
                val sObj = el.jsonObject
                val num = sObj["seasonNumber"]?.jsonPrimitive?.intOrNull ?: return@runCatching null
                val epCount = sObj["episodeCount"]?.jsonPrimitive?.intOrNull?.coerceAtLeast(0) ?: 0
                if (epCount == 0) return@runCatching null
                val rawName = sObj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                SeerrTvSeasonRaw(
                    seasonNumber = num,
                    name = when {
                        rawName.isNotBlank() -> rawName
                        num == 0 -> "Specials"
                        else -> AppText.pick("Staffel $num", "Season $num")
                    },
                    episodeCount = epCount,
                    statusCode = SeerrDetailRules.seasonStatus(mediaStatus[num], requestStatuses[num].orEmpty()).seerrCode,
                    airDate = sObj["airDate"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                )
            }.getOrNull()
        }.sortedWith(compareBy<SeerrTvSeasonRaw> { it.seasonNumber == 0 }.thenBy { it.seasonNumber })
    }

    /**
     * Erstellt eine echte Medienanfrage über den offiziellen Seerr-Endpunkt `POST /api/v1/request`.
     *
     * - Film (`mediaType = "movie"`): `{"mediaType":"movie","mediaId":<tmdbId>,"is4k":<bool>}`
     * - Serie (`mediaType = "tv"`): `{"mediaType":"tv","mediaId":<tmdbId>,"is4k":<bool>,"seasons":[1,2,...]}`
     *   (bzw. `"seasons":"all"` nur als Fallback, wenn keine explizite Staffelauswahl übergeben wurde).
     */
    suspend fun createRequest(
        endpoint: String,
        sessionCookie: String,
        tmdbId: Long,
        mediaType: String,
        is4k: Boolean = false,
        seasons: List<Int>? = null
    ): AppResult<Int> = withContext(Dispatchers.IO) {
        if (tmdbId <= 0L) {
            return@withContext AppResult.Error(AppError.Unknown(AppText.pick("Ungültige oder fehlende TMDB-ID.", "Invalid or missing TMDB ID.")))
        }
        val normalizedType = mediaType.trim().lowercase()
        if (normalizedType != "movie" && normalizedType != "tv") {
            return@withContext AppResult.Error(AppError.Unknown(AppText.pick("Ungültiger Medientyp für Seerr-Anfrage.", "Invalid media type for a Seerr request.")))
        }
        if (normalizedType == "tv" && seasons != null) {
            if (seasons.isEmpty() || seasons.any { it < 0 }) {
                return@withContext AppResult.Error(AppError.Unknown(AppText.pick("Bitte mindestens eine gültige Staffel auswählen.", "Please select at least one valid season.")))
            }
        }
        try {
            val payload = buildJsonObject {
                put("mediaType", normalizedType)
                put("mediaId", tmdbId)
                put("is4k", is4k)
                if (normalizedType == "tv") {
                    if (seasons != null) {
                        putJsonArray("seasons") {
                            seasons.distinct().sorted().forEach { add(it) }
                        }
                    } else {
                        put("seasons", "all")
                    }
                }
            }.toString()
            val response = httpClient.newCall(
                Request.Builder()
                    .url(endpoint + "/api/v1/request")
                    .header("Cookie", sessionCookie)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
            ).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext requestErrorFor(resp.code)
                }
                val rawBody = resp.body?.string().orEmpty()
                val parsedObj = runCatching { json.parseToJsonElement(rawBody).jsonObject }.getOrNull()
                val mediaStatus = parsedObj?.get("media")?.jsonObject?.get("status")?.jsonPrimitive?.intOrNull
                val reqStatus = parsedObj?.get("status")?.jsonPrimitive?.intOrNull
                val resolvedStatus = when {
                    mediaStatus != null && mediaStatus >= 2 -> mediaStatus
                    reqStatus == 2 -> 3 // APPROVED -> PROCESSING
                    else -> 2 // PENDING
                }
                AppResult.Success(resolvedStatus)
            }
        } catch (t: Throwable) {
            AppResult.Error(AppError.Network(AppText.pick("Seerr-Server nicht erreichbar.", "Seerr server unreachable."), t))
        }
    }

    private fun requestErrorFor(code: Int): AppResult.Error = when (code) {
        401 -> AppResult.Error(AppError.Auth(AppText.pick("Seerr-Sitzung abgelaufen. Bitte erneut verbinden.", "Seerr session expired. Please connect again.")))
        403 -> AppResult.Error(AppError.Unknown(AppText.pick("Keine Berechtigung für Medienanfragen in Seerr.", "No permission for media requests in Seerr.")))
        404 -> AppResult.Error(AppError.NotFound(AppText.pick("Seerr-Anfrageendpunkt oder Titel nicht gefunden.", "Seerr request endpoint or title not found.")))
        409 -> AppResult.Error(AppError.Unknown(AppText.pick("Titel wurde bereits angefragt oder ist bereits vorhanden.", "The title was already requested or is already available.")))
        400 -> AppResult.Error(AppError.Unknown(AppText.pick("Ungültige Anfrage-Parameter für Seerr.", "Invalid request parameters for Seerr.")))
        else -> AppResult.Error(AppError.Network(AppText.pick("Seerr-Anfrage fehlgeschlagen (HTTP $code).", "Seerr request failed (HTTP $code).")))
    }

    private suspend fun <T> request(
        endpoint: String,
        path: String,
        cookie: String? = null,
        mapper: (kotlinx.serialization.json.JsonElement, Int) -> AppResult<T>
    ): AppResult<T> = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(endpoint + path).get()
        if (cookie != null) builder.header("Cookie", cookie)
        val response = try {
            httpClient.newCall(builder.build()).execute()
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            return@withContext AppResult.Error(AppError.Network(AppText.pick("Seerr nicht erreichbar.", "Seerr unreachable."), t))
        }
        response.use {
            if (!it.isSuccessful) return@withContext errorFor(it.code)
            val body = try {
                it.body?.string().orEmpty()
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                return@withContext AppResult.Error(AppError.Network(AppText.pick("Seerr nicht erreichbar.", "Seerr unreachable."), t))
            }
            // R1/F-15: Eine unlesbare Antwort ist kein Netzfehler und keine ungültige Sitzung.
            try {
                mapper(json.parseToJsonElement(body), it.code)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                AppResult.Error(AppError.Unknown(AppText.pick("Seerr-Antwort konnte nicht gelesen werden.", "The Seerr response could not be read."), t))
            }
        }
    }

    private fun parseMedia(
        element: kotlinx.serialization.json.JsonElement,
        defaultMediaType: String? = null
    ): SeerrSearchMedia? = runCatching {
        val o = element.jsonObject
        val type = o["mediaType"]?.jsonPrimitive?.contentOrNull ?: defaultMediaType ?: return null
        val title = (o["title"] ?: o["name"])?.jsonPrimitive?.contentOrNull ?: return null
        val date = (o["releaseDate"] ?: o["firstAirDate"])?.jsonPrimitive?.contentOrNull
        val media = o["mediaInfo"]?.jsonObject
        val requestsArray = media?.get("requests")?.jsonArray.orEmpty()
        // Seerr MediaRequestStatus: 1=PENDING, 2=APPROVED (aktiv); 3=DECLINED, 4=FAILED, 5=COMPLETED (nicht aktiv).
        // Fehlt das status-Feld in einem Request-Objekt, wird konservativ von einer offenen Anfrage ausgegangen.
        val hasActiveRequests = requestsArray.any { reqEl ->
            val reqStatus = reqEl.jsonObject["status"]?.jsonPrimitive?.intOrNull
            reqStatus == null || reqStatus == 1 || reqStatus == 2
        }
        SeerrSearchMedia(
            tmdbId = o["id"]!!.jsonPrimitive.long,
            mediaType = type,
            title = title,
            year = date?.take(4)?.toIntOrNull(),
            overview = o["overview"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            posterPath = o["posterPath"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            backdropPath = o["backdropPath"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            availabilityCode = media?.get("status")?.jsonPrimitive?.intOrNull ?: 1,
            hasRequests = hasActiveRequests
        )
    }.getOrNull()

    private fun parseRequest(element: kotlinx.serialization.json.JsonElement): SeerrRequestRaw? = runCatching {
        val o = element.jsonObject
        val requestId = o["id"]?.jsonPrimitive?.longOrNull ?: return null
        val media = o["media"]?.jsonObject
        val mediaType = (o["type"] ?: media?.get("mediaType"))?.jsonPrimitive?.contentOrNull ?: "movie"
        val tmdbId = media?.get("tmdbId")?.jsonPrimitive?.longOrNull
        val inlineTitle = (media?.get("title") ?: media?.get("name") ?: o["title"])?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        val posterPath = (media?.get("posterPath") ?: o["posterPath"])?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        val reqStatus = o["status"]?.jsonPrimitive?.intOrNull ?: 1
        val mediaStatus = media?.get("status")?.jsonPrimitive?.intOrNull ?: 1
        val is4k = o["is4k"]?.jsonPrimitive?.booleanOrNull ?: false
        val reqByObj = o["requestedBy"]?.jsonObject
        val requestedBy = (reqByObj?.get("displayName") ?: reqByObj?.get("plexUsername") ?: reqByObj?.get("username"))
            ?.jsonPrimitive?.contentOrNull.orEmpty()
        SeerrRequestRaw(
            requestId = requestId,
            mediaType = if (mediaType == "movie") "movie" else "tv",
            tmdbId = tmdbId,
            title = inlineTitle,
            posterPath = posterPath,
            requestStatusCode = reqStatus,
            mediaStatusCode = mediaStatus,
            is4k = is4k,
            requestedBy = requestedBy
        )
    }.getOrNull()

    private fun <T> errorFor(code: Int): AppResult<T> = when (code) {
        // R1: Nur 401 bedeutet „Sitzung ungültig“. 403 ist fehlende Berechtigung; die Sitzung bleibt.
        401 -> AppResult.Error(AppError.Auth(AppText.pick("Seerr-Sitzung abgelaufen. Bitte erneut verbinden.", "Seerr session expired. Please connect again.")))
        403 -> AppResult.Error(AppError.Unknown(AppText.pick("Keine Berechtigung für diesen Bereich in Seerr.", "No permission for this area in Seerr."), SeerrAccessDeniedException()))
        404 -> AppResult.Error(AppError.NotFound(AppText.pick("Seerr-Endpunkt nicht gefunden.", "Seerr endpoint not found.")))
        // F-14 (A5): a rejected request is an unavailable source, not „no hits“.
        400 -> AppResult.Error(AppError.Unknown(AppText.pick("Seerr hat die Anfrage abgelehnt (HTTP 400).", "Seerr rejected the request (HTTP 400).")))
        else -> AppResult.Error(AppError.Network(AppText.pick("Seerr antwortete mit HTTP $code.", "Seerr answered with HTTP $code.")))
    }
}

/** Seerr answered 403: the account is known, but has no access to this server or area. */
class SeerrAccessDeniedException : Exception("Seerr access denied")

private inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(data))
    is AppResult.Error -> this
}
