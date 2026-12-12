package com.plexcinema.data.repository

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.repository.ExternalTrendingRepository
import com.plexcinema.domain.repository.SecretStorage
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExternalTrendingRepositoryImpl internal constructor(
    private val okHttpClient: OkHttpClient,
    private val secretStorage: SecretStorage,
    private val dispatchers: AppDispatchers,
    private val plexDiscoverBaseUrl: String,
    private val traktBaseUrl: String,
    private val plexMetadataBaseUrl: String = DEFAULT_PLEX_METADATA_BASE_URL
) : ExternalTrendingRepository {

    /** Online logo per `type:tmdbId`; a miss is cached too, so the detail page and the Discover hero ask Plex once. */
    private val onlineLogoCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String?>>()

    @Inject
    constructor(
        okHttpClient: OkHttpClient,
        secretStorage: SecretStorage,
        dispatchers: AppDispatchers
    ) : this(
        okHttpClient = okHttpClient,
        secretStorage = secretStorage,
        dispatchers = dispatchers,
        plexDiscoverBaseUrl = DEFAULT_PLEX_DISCOVER_BASE_URL,
        traktBaseUrl = DEFAULT_TRAKT_BASE_URL
    )

    override suspend fun getPlexDiscoverTrending(): AppResult<List<MediaItem>> =
        withContext(dispatchers.io) {
            val token = secretStorage.getSecret(PlexAuthRepositoryImpl.SECRET_ACTIVE_USER_TOKEN)
                ?: secretStorage.getSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return@withContext AppResult.Error(AppError.Auth(AppText.pick("Kein Plex-Konto-Token vorhanden", "No Plex account token")))

            val request = Request.Builder()
                .url("${plexDiscoverBaseUrl.trimEnd('/')}/hubs/promoted")
                .header("Accept", "application/json")
                .header("X-Plex-Token", token)
                .header("X-Plex-Client-Identifier", "plexflix-tv")
                .get()
                .build()

            runCatching {
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext AppResult.Error(
                            AppError.Network("Plex Discover HTTP ${response.code}")
                        )
                    }
                    val body = response.body?.string().orEmpty()
                    AppResult.Success(parsePlexDiscoverHubs(body))
                }
            }.getOrElse { err ->
                AppResult.Error(AppError.Network(err.message ?: AppText.pick("Plex Discover nicht erreichbar", "Plex Discover unreachable"), err))
            }
        }

    override suspend fun getTraktTrending(clientId: String): AppResult<List<MediaItem>> =
        withContext(dispatchers.io) {
            val cleanClientId = clientId.trim()
            if (cleanClientId.isEmpty()) {
                return@withContext AppResult.Error(
                    AppError.Auth(AppText.pick("Keine Trakt Client-ID konfiguriert", "No Trakt client ID configured"))
                )
            }

            coroutineScope {
                val moviesDef = async { fetchTraktEndpoint("movies/trending?limit=15", MediaType.MOVIE, cleanClientId) }
                val showsDef = async { fetchTraktEndpoint("shows/trending?limit=15", MediaType.SERIES, cleanClientId) }

                val moviesRes = moviesDef.await()
                val showsRes = showsDef.await()

                val movies = (moviesRes as? AppResult.Success)?.data.orEmpty()
                val shows = (showsRes as? AppResult.Success)?.data.orEmpty()

                if (movies.isEmpty() && shows.isEmpty()) {
                    val firstError = (moviesRes as? AppResult.Error)?.error
                        ?: (showsRes as? AppResult.Error)?.error
                    if (firstError != null) {
                        return@coroutineScope AppResult.Error(firstError)
                    }
                }
                AppResult.Success(interleave(movies, shows))
            }
        }

    private fun fetchTraktEndpoint(
        path: String,
        type: MediaType,
        clientId: String
    ): AppResult<List<MediaItem>> {
        val request = Request.Builder()
            .url("${traktBaseUrl.trimEnd('/')}/$path")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .get()
            .build()

        return runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return AppResult.Error(AppError.Network("Trakt HTTP ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                AppResult.Success(parseTraktArray(body, type))
            }
        }.getOrElse { err ->
            AppResult.Error(AppError.Network(err.message ?: AppText.pick("Trakt nicht erreichbar", "Trakt unreachable"), err))
        }
    }

    override suspend fun getPlexOnlineClearLogo(tmdbId: Long, type: MediaType): AppResult<String?> =
        withContext(dispatchers.io) {
            if (tmdbId <= 0L) return@withContext AppResult.Success(null)
            val plexType = if (type == MediaType.SERIES) 2 else 1
            val cacheKey = "$plexType:$tmdbId"
            val now = System.currentTimeMillis()
            onlineLogoCache[cacheKey]?.takeIf { now - it.first < ONLINE_LOGO_TTL_MS }?.let {
                return@withContext AppResult.Success(it.second)
            }
            val token = secretStorage.getSecret(PlexAuthRepositoryImpl.SECRET_ACTIVE_USER_TOKEN)
                ?: secretStorage.getSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN)
            val url = "${plexMetadataBaseUrl.trimEnd('/')}/library/metadata/matches?type=$plexType&guid=tmdb://$tmdbId"
            // With the account token Plex answers in the app language (German logo where Plex has one); without a
            // token the public endpoint answers in English. A refused token request or one without a logo falls back to it.
            val withToken = token?.trim()?.takeIf { it.isNotEmpty() }?.let { fetchOnlineLogo(url, tmdbId, it) }
            val result = withToken?.takeIf { (it as? AppResult.Success)?.data != null } ?: fetchOnlineLogo(url, tmdbId, null)
            if (result is AppResult.Success) onlineLogoCache[cacheKey] = now to result.data
            result
        }

    private fun fetchOnlineLogo(url: String, tmdbId: Long, token: String?): AppResult<String?> {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("X-Plex-Client-Identifier", "plexflix-tv")
            .header("X-Plex-Product", "Plexflix")
        if (token != null) builder.header("X-Plex-Token", token).header("X-Plex-Language", "de")
        return runCatching {
            okHttpClient.newCall(builder.get().build()).execute().use { response ->
                if (!response.isSuccessful) return AppResult.Error(AppError.Network("Plex Metadata HTTP ${response.code}"))
                AppResult.Success(parsePlexOnlineClearLogo(response.body?.string().orEmpty(), tmdbId))
            }
        }.getOrElse { err -> AppResult.Error(AppError.Network(err.message ?: AppText.pick("Plex Metadata nicht erreichbar", "Plex metadata unreachable"), err)) }
    }

    /** First HTTPS `clearLogo` of the match whose TMDB guid equals [tmdbId]; never a logo of another title. */
    internal fun parsePlexOnlineClearLogo(jsonText: String, tmdbId: Long): String? {
        if (jsonText.isBlank()) return null
        val root = runCatching { Json.parseToJsonElement(jsonText).jsonObject }.getOrNull() ?: return null
        val metadata = root["MediaContainer"]?.jsonObject?.get("Metadata") as? JsonArray ?: return null
        val match = metadata.asSequence()
            .mapNotNull { it as? JsonObject }
            .firstOrNull { extractTmdbIdFromGuids(it["Guid"] as? JsonArray) == tmdbId }
            ?: return null
        // Plex lists the clear logo under "OriginalImage" (older answers under "Image").
        val images = ((match["Image"] as? JsonArray).orEmpty() + (match["OriginalImage"] as? JsonArray).orEmpty())
        return images.asSequence()
            .mapNotNull { it as? JsonObject }
            .filter { it["type"]?.jsonPrimitive?.contentOrNull.equals("clearLogo", ignoreCase = true) }
            .mapNotNull { it["url"]?.jsonPrimitive?.contentOrNull?.trim() }
            .firstOrNull { it.startsWith("https://") }
    }

    internal fun parsePlexDiscoverHubs(jsonText: String): List<MediaItem> {
        if (jsonText.isBlank()) return emptyList()
        val root = Json.parseToJsonElement(jsonText).jsonObject
        val container = root["MediaContainer"]?.jsonObject ?: return emptyList()
        val hubs = container["Hub"]?.jsonArray ?: return emptyList()
        val results = mutableListOf<MediaItem>()
        val seenKeys = mutableSetOf<String>()

        for (hubEl in hubs) {
            val hub = hubEl as? JsonObject ?: continue
            val metadata = hub["Metadata"] as? JsonArray ?: continue
            for (itemEl in metadata) {
                val item = itemEl as? JsonObject ?: continue
                val typeStr = item["type"]?.jsonPrimitive?.contentOrNull
                val type = when (typeStr) {
                    "movie" -> MediaType.MOVIE
                    "show" -> MediaType.SERIES
                    else -> continue
                }
                val title = item["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isEmpty()) continue
                val year = item["year"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
                val tmdbId = extractTmdbIdFromGuids(item["Guid"] as? JsonArray)
                val ratingKey = item["ratingKey"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: "$type:$title:${year ?: ""}"
                val dedupKey = tmdbId?.let { "$type:tmdb:$it" } ?: "$type:${title.lowercase()}:${year ?: ""}"
                if (!seenKeys.add(dedupKey)) continue

                results += MediaItem(
                    id = "plex-discover:$ratingKey",
                    title = title,
                    year = year,
                    type = type,
                    overview = item["summary"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    runtimeMinutes = null,
                    externalIds = ExternalIds(tmdbId = tmdbId),
                    availability = AvailabilityStatus.UNKNOWN,
                    backdropUrl = item["art"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") },
                    posterUrl = item["thumb"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
                )
            }
        }
        return results
    }

    private fun extractTmdbIdFromGuids(guids: JsonArray?): Long? {
        if (guids == null) return null
        for (guidEl in guids) {
            val raw = (guidEl as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull.orEmpty()
            if (raw.startsWith("tmdb://", ignoreCase = true)) {
                return raw.substringAfter("://").substringBefore("?").toLongOrNull()
            }
        }
        return null
    }

    internal fun parseTraktArray(jsonText: String, type: MediaType): List<MediaItem> {
        if (jsonText.isBlank()) return emptyList()
        val array = Json.parseToJsonElement(jsonText).jsonArray
        val wrapperKey = if (type == MediaType.MOVIE) "movie" else "show"
        val results = mutableListOf<MediaItem>()

        for ((i, entryEl) in array.withIndex()) {
            val entry = entryEl as? JsonObject ?: continue
            val mediaObj = (entry[wrapperKey] as? JsonObject) ?: entry
            val title = mediaObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isEmpty()) continue
            val year = mediaObj["year"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
            val ids = mediaObj["ids"] as? JsonObject
            val tmdbId = ids?.get("tmdb")?.jsonPrimitive?.longOrNull?.takeIf { it > 0L }
            val traktId = ids?.get("trakt")?.jsonPrimitive?.longOrNull?.takeIf { it > 0L }
            val id = "trakt:${type.name.lowercase()}:${tmdbId ?: traktId ?: i}"

            results += MediaItem(
                id = id,
                title = title,
                year = year,
                type = type,
                overview = "",
                runtimeMinutes = null,
                externalIds = ExternalIds(tmdbId = tmdbId),
                availability = AvailabilityStatus.UNKNOWN
            )
        }
        return results
    }

    private fun interleave(first: List<MediaItem>, second: List<MediaItem>): List<MediaItem> {
        val maxLen = maxOf(first.size, second.size)
        val out = ArrayList<MediaItem>(first.size + second.size)
        for (i in 0 until maxLen) {
            if (i < first.size) out += first[i]
            if (i < second.size) out += second[i]
        }
        return out
    }

    companion object {
        private const val DEFAULT_PLEX_DISCOVER_BASE_URL = "https://discover.provider.plex.tv"
        private const val DEFAULT_TRAKT_BASE_URL = "https://api.trakt.tv"
        private const val DEFAULT_PLEX_METADATA_BASE_URL = "https://metadata.provider.plex.tv"
        private const val ONLINE_LOGO_TTL_MS = 6 * 60 * 60 * 1000L
    }
}
