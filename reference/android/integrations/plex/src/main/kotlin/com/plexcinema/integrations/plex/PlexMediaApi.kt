package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.IncompleteListException
import com.plexcinema.core.common.SecretRedactor
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.Episode
import com.plexcinema.domain.model.EpisodeContext
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaRef
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexCollection
import com.plexcinema.domain.model.PlexExtra
import com.plexcinema.domain.model.withSpecialsLast
import com.plexcinema.domain.model.PlexExtraSource
import com.plexcinema.domain.model.PlexExtraType
import com.plexcinema.domain.model.PlexMediaKind
import com.plexcinema.domain.model.RecentEpisodeFact
import com.plexcinema.domain.model.RecentSeasonFact
import com.plexcinema.domain.model.RecentSeriesFacts
import com.plexcinema.domain.usecase.RecentSeriesAdditionPolicy
import com.plexcinema.domain.model.Season
import com.plexcinema.domain.model.SeriesDetail
import com.plexcinema.domain.model.calculateProgressPercent
import com.plexcinema.domain.usecase.LogoCandidate
import com.plexcinema.domain.usecase.LogoSelector
import com.plexcinema.domain.usecase.RecentlyAddedPage
import com.plexcinema.domain.usecase.RecentlyAddedPolicy
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

@Serializable
private data class PmsMediaWrapperDto(
    @SerialName("MediaContainer")
    val mediaContainer: PmsMediaContainerDto? = null
)

@Serializable
private data class PmsMediaContainerDto(
    val size: Int? = null,
    val totalSize: Int? = null,
    @SerialName("Metadata")
    val metadata: List<PmsMetadataDto> = emptyList(),
    @SerialName("Hub")
    val hubs: List<PmsHubDto> = emptyList()
)

@Serializable
private data class PmsHubDto(
    val type: String? = null,
    val title: String? = null,
    @SerialName("Metadata")
    val metadata: List<PmsMetadataDto> = emptyList()
)

@Serializable
private data class PmsMetadataDto(
    val ratingKey: String = "",
    val key: String? = null,
    val type: String = "movie",
    val subtype: String? = null,
    val extraType: Int? = null,
    val provider: String? = null,
    val title: String = "",
    val titleSort: String? = null,
    val grandparentTitle: String? = null,
    val grandparentRatingKey: String? = null,
    val grandparentThumb: String? = null,
    val grandparentArt: String? = null,
    val parentTitle: String? = null,
    val parentRatingKey: String? = null,
    val parentThumb: String? = null,
    val parentIndex: Int? = null,
    val index: Int? = null,
    val year: Int? = null,
    val summary: String? = null,
    val contentRating: String? = null,
    val audienceRating: Double? = null,
    val duration: Long? = null,
    val viewOffset: Long? = null,
    val viewCount: Int? = null,
    val lastViewedAt: Long? = null,
    val addedAt: Long? = null,
    val updatedAt: Long? = null,
    val childCount: JsonPrimitive? = null,
    val leafCount: JsonPrimitive? = null,
    val viewedLeafCount: JsonPrimitive? = null,
    val smart: JsonPrimitive? = null,
    val librarySectionID: JsonPrimitive? = null,
    val thumb: String? = null,
    val art: String? = null,
    @SerialName("Genre")
    val genres: List<PmsTagDto> = emptyList(),
    @SerialName("Director")
    val directors: List<PmsTagDto> = emptyList(),
    @SerialName("Collection")
    val collections: List<PmsTagDto> = emptyList(),
    @SerialName("Role")
    val roles: List<PmsRoleDto> = emptyList(),
    @SerialName("Media")
    val media: List<PmsMediaStreamDto> = emptyList(),
    @SerialName("Image")
    val images: List<PmsImageDto> = emptyList(),
    @SerialName("Guid")
    val guids: List<PmsGuidDto> = emptyList()
)

@Serializable
private data class PmsGuidDto(
    val id: String? = null
)

@Serializable
private data class PmsImageDto(
    val type: String? = null,
    val url: String? = null,
    val alt: String? = null
)

@Serializable
private data class PmsClearLogoWrapperDto(
    @SerialName("MediaContainer")
    val mediaContainer: PmsClearLogoContainerDto? = null
)

@Serializable
private data class PmsClearLogoContainerDto(
    @SerialName("Metadata")
    val metadata: List<PmsClearLogoDto> = emptyList(),
    @SerialName("Photo")
    val photos: List<PmsClearLogoDto> = emptyList()
)

@Serializable
private data class PmsClearLogoDto(
    val key: String? = null,
    val ratingKey: String? = null,
    val thumb: String? = null,
    val selected: Boolean = false,
    val provider: String? = null,
    val language: String? = null,
    val width: Int? = null,
    val height: Int? = null
)

@Serializable
private data class PmsTagDto(
    val tag: String = ""
)

@Serializable
private data class PmsRoleDto(
    val id: Long? = null,
    val tag: String = "",
    val role: String? = null,
    val thumb: String? = null
)

@Serializable
private data class PmsMediaStreamDto(
    val container: String? = null,
    val protocol: String? = null,
    val videoResolution: String? = null,
    val audioCodec: String? = null,
    val audioChannels: Int? = null,
    val videoCodec: String? = null,
    @SerialName("Part")
    val parts: List<PmsMediaPartDto> = emptyList()
)

@Serializable
private data class PmsMediaPartDto(
    val key: String? = null,
    val container: String? = null,
    val duration: Long? = null
)

/** Abfragegröße der Episodenbilder (184 × 103,5 dp bei 2× Dichte). */
internal const val EPISODE_IMAGE_WIDTH = 368
internal const val EPISODE_IMAGE_HEIGHT = 207

/** S1: page size and page bound for complete Plex list loads (library, collections, collection items). */
internal const val LIST_PAGE_SIZE = 250
internal const val MAX_LIST_PAGES = 40
/** Pages of one list fetched at the same time once the total is known (app start, Joe 2026-12-07). */
internal const val PARALLEL_LIST_PAGES = 4

/**
 * Produktiver Plex-Medien-Client für reale Startseiten-Hubs, Bibliotheksinhalte,
 * Detailansichten, Episoden und lokale PMS-Suche (streng HTTPS-only, X-Plex-Token im Header).
 */
class PlexMediaApi(
    private val httpClient: OkHttpClient,
    private val dispatchers: AppDispatchers,
    private val logger: AppLogger,
    private val config: PlexClientConfig = PlexClientConfig()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private data class ContinueWatchingCandidate(
        val dto: PmsMetadataDto,
        val fallbackSectionId: String?,
        val orderIndex: Int
    )

    suspend fun fetchContinueWatching(
        serverBaseUrl: String,
        serverId: String,
        clientIdentifier: String,
        serverToken: String,
        eligibleSectionIds: Set<String>? = null
    ): AppResult<List<MediaItem>> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        if (eligibleSectionIds != null && eligibleSectionIds.isEmpty()) {
            return@withContext AppResult.Success(emptyList())
        }

        if (eligibleSectionIds == null) {
            val primary = executeContinueWatchingRaw(
                url = "$cleanBase/hubs/continueWatching/items?X-Plex-Container-Start=0&X-Plex-Container-Size=24",
                cleanBase = cleanBase,
                clientIdentifier = clientIdentifier,
                serverToken = serverToken,
                opLabel = "GET /hubs/continueWatching/items"
            )
            val raw = if (primary is AppResult.Success && primary.data.isNotEmpty()) {
                primary
            } else {
                executeRawMetadata(
                    url = "$cleanBase/library/onDeck?X-Plex-Container-Start=0&X-Plex-Container-Size=24",
                    cleanBase = cleanBase,
                    clientIdentifier = clientIdentifier,
                    serverToken = serverToken,
                    opLabel = "GET /library/onDeck"
                )
            }
            return@withContext when (raw) {
                is AppResult.Error -> raw
                is AppResult.Success -> AppResult.Success(
                    aggregateContinueWatchingCandidates(
                        candidates = raw.data.mapIndexed { idx, dto -> ContinueWatchingCandidate(dto, null, idx) },
                        eligibleSectionIds = null,
                        cleanBase = cleanBase,
                        serverId = serverId
                    )
                )
            }
        }

        coroutineScope {
            val globalDeferred = async {
                val hubRes = executeContinueWatchingRaw(
                    url = "$cleanBase/hubs/continueWatching/items?X-Plex-Container-Start=0&X-Plex-Container-Size=40",
                    cleanBase = cleanBase,
                    clientIdentifier = clientIdentifier,
                    serverToken = serverToken,
                    opLabel = "GET /hubs/continueWatching/items"
                )
                if (hubRes is AppResult.Success && hubRes.data.isNotEmpty()) {
                    hubRes
                } else {
                    executeRawMetadata(
                        url = "$cleanBase/library/onDeck?X-Plex-Container-Start=0&X-Plex-Container-Size=40",
                        cleanBase = cleanBase,
                        clientIdentifier = clientIdentifier,
                        serverToken = serverToken,
                        opLabel = "GET /library/onDeck"
                    )
                }
            }

            val sectionDeferreds = eligibleSectionIds.map { sectionId ->
                async {
                    sectionId to executeRawMetadata(
                        url = "$cleanBase/library/sections/$sectionId/onDeck?X-Plex-Container-Start=0&X-Plex-Container-Size=20",
                        cleanBase = cleanBase,
                        clientIdentifier = clientIdentifier,
                        serverToken = serverToken,
                        opLabel = "GET /library/sections/$sectionId/onDeck"
                    )
                }
            }

            val globalRes = globalDeferred.await()
            val sectionResults = sectionDeferreds.awaitAll()

            val allCandidates = mutableListOf<ContinueWatchingCandidate>()
            var orderCounter = 0
            var anySuccess = false
            var firstError: AppError? = null

            if (globalRes is AppResult.Success) {
                anySuccess = true
                globalRes.data.forEach { dto ->
                    allCandidates += ContinueWatchingCandidate(dto, null, orderCounter++)
                }
            } else if (globalRes is AppResult.Error) {
                firstError = globalRes.error
            }

            sectionResults.forEach { (sectionId, res) ->
                if (res is AppResult.Success) {
                    anySuccess = true
                    res.data.forEach { dto ->
                        allCandidates += ContinueWatchingCandidate(dto, sectionId, orderCounter++)
                    }
                } else if (res is AppResult.Error && firstError == null) {
                    firstError = res.error
                }
            }

            if (!anySuccess && firstError != null) {
                return@coroutineScope AppResult.Error(firstError)
            }

            AppResult.Success(
                aggregateContinueWatchingCandidates(
                    candidates = allCandidates,
                    eligibleSectionIds = eligibleSectionIds,
                    cleanBase = cleanBase,
                    serverId = serverId
                )
            )
        }
    }

    suspend fun fetchRecentlyAdded(
        serverBaseUrl: String,
        serverId: String,
        clientIdentifier: String,
        serverToken: String,
        limit: Int = RecentlyAddedPolicy.INITIAL_PAGE_SIZE,
        eligibleSectionIds: Set<String>? = null
    ): AppResult<List<MediaItem>> = when (
        val res = fetchRecentlyAddedPage(
            serverBaseUrl = serverBaseUrl,
            serverId = serverId,
            clientIdentifier = clientIdentifier,
            serverToken = serverToken,
            eligibleSectionIds = eligibleSectionIds,
            limit = limit
        )
    ) {
        is AppResult.Success -> AppResult.Success(res.data.items)
        is AppResult.Error -> res
    }

    /**
     * Lädt „Kürzlich hinzugefügt“ nativ vom Plex Media Server (LIBRARY-005).
     *
     * Bei angegebenen [eligibleSectionIds] werden alle erlaubten Video-Mediatheken parallel über
     * `GET /library/sections/{sectionId}/recentlyAdded` (mit 404-Fallback auf `/all?sort=addedAt:desc`)
     * abgefragt, strikt auf Video-Typen gefiltert, pro stabiler ID (neuester `addedAt`) dedupliziert
     * und deterministisch nach `addedAt DESC` → `updatedAt DESC` → `id ASC` sortiert.
     * Teilfehler einzelner Sektionen werden toleriert, sofern mindestens eine Sektion erfolgreich war.
     */
    suspend fun fetchRecentlyAddedPage(
        serverBaseUrl: String,
        serverId: String,
        clientIdentifier: String,
        serverToken: String,
        eligibleSectionIds: Set<String>? = null,
        limit: Int = RecentlyAddedPolicy.INITIAL_PAGE_SIZE
    ): AppResult<RecentlyAddedPage> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val effectiveLimit = limit.coerceIn(1, RecentlyAddedPolicy.MAX_HOME_ITEMS)
        if (eligibleSectionIds != null && eligibleSectionIds.isEmpty()) {
            return@withContext AppResult.Success(
                RecentlyAddedPage(items = emptyList(), hasMore = false, reportedTotalSize = 0)
            )
        }

        if (eligibleSectionIds == null) {
            val containerRes = executeRawMetadataContainer(
                url = "$cleanBase/library/recentlyAdded?X-Plex-Container-Start=0&X-Plex-Container-Size=$effectiveLimit",
                cleanBase = cleanBase,
                clientIdentifier = clientIdentifier,
                serverToken = serverToken,
                opLabel = "GET /library/recentlyAdded"
            )
            return@withContext when (containerRes) {
                is AppResult.Error -> containerRes
                is AppResult.Success -> {
                    val container = containerRes.data
                    val rawList = container?.metadata.orEmpty()
                    val reportedTotal = container?.totalSize?.takeIf { it >= 0 }
                    val mapped = rawList
                        .filter { RecentlyAddedPolicy.isVideoMetadataType(it.type) }
                        .map { it.toDomain(cleanBase, serverId) }
                    val mergedAll = RecentlyAddedPolicy.mergeAndSort(
                        candidates = mapped,
                        eligibleSectionIds = null,
                        maxItems = RecentlyAddedPolicy.MAX_HOME_ITEMS
                    )
                    val sectionHasMore = when {
                        reportedTotal != null -> rawList.size < reportedTotal
                        else -> rawList.size >= effectiveLimit
                    }
                    AppResult.Success(
                        RecentlyAddedPage(
                            items = withRecentSeriesFacts(mergedAll.take(effectiveLimit), mapped, cleanBase, clientIdentifier, serverToken),
                            hasMore = RecentlyAddedPolicy.computeHasMore(
                                totalDeduplicatedCandidates = mergedAll.size,
                                requestedLimit = effectiveLimit,
                                anySectionHasMore = sectionHasMore
                            ),
                            reportedTotalSize = reportedTotal
                        )
                    )
                }
            }
        }

        coroutineScope {
            val sectionDeferreds = eligibleSectionIds.map { sectionId ->
                async {
                    val primary = executeRawMetadataContainer(
                        url = "$cleanBase/library/sections/$sectionId/recentlyAdded?X-Plex-Container-Start=0&X-Plex-Container-Size=$effectiveLimit",
                        cleanBase = cleanBase,
                        clientIdentifier = clientIdentifier,
                        serverToken = serverToken,
                        opLabel = "GET /library/sections/$sectionId/recentlyAdded"
                    )
                    val resolved = if (primary is AppResult.Error && primary.error is AppError.NotFound) {
                        executeRawMetadataContainer(
                            url = "$cleanBase/library/sections/$sectionId/all?sort=addedAt:desc&X-Plex-Container-Start=0&X-Plex-Container-Size=$effectiveLimit",
                            cleanBase = cleanBase,
                            clientIdentifier = clientIdentifier,
                            serverToken = serverToken,
                            opLabel = "GET /library/sections/$sectionId/all?sort=addedAt:desc"
                        )
                    } else {
                        primary
                    }
                    sectionId to resolved
                }
            }

            val results = sectionDeferreds.awaitAll()
            val mappedCandidates = mutableListOf<MediaItem>()
            var anySuccess = false
            var firstError: AppError? = null
            var failureCount = 0
            var anySectionHasMore = false
            var totalSizeAccumulator = 0
            var anyTotalReported = false

            results.forEach { (sectionId, res) ->
                when (res) {
                    is AppResult.Error -> {
                        failureCount++
                        if (firstError == null) firstError = res.error
                    }
                    is AppResult.Success -> {
                        anySuccess = true
                        val container = res.data
                        val rawList = container?.metadata.orEmpty()
                        val reportedTotal = container?.totalSize?.takeIf { it >= 0 }
                        if (reportedTotal != null) {
                            anyTotalReported = true
                            totalSizeAccumulator += reportedTotal
                        }
                        if ((reportedTotal != null && rawList.size < reportedTotal) ||
                            (reportedTotal == null && rawList.size >= effectiveLimit)
                        ) {
                            anySectionHasMore = true
                        }
                        rawList
                            .filter { RecentlyAddedPolicy.isVideoMetadataType(it.type) }
                            .forEach { dto ->
                                mappedCandidates += dto.toDomain(
                                    cleanBase = cleanBase,
                                    serverId = serverId,
                                    fallbackSectionId = sectionId
                                )
                            }
                    }
                }
            }

            if (!anySuccess && firstError != null) {
                return@coroutineScope AppResult.Error(firstError!!)
            }

            val mergedAll = RecentlyAddedPolicy.mergeAndSort(
                candidates = mappedCandidates,
                eligibleSectionIds = eligibleSectionIds,
                maxItems = RecentlyAddedPolicy.MAX_HOME_ITEMS
            )
            AppResult.Success(
                RecentlyAddedPage(
                    items = withRecentSeriesFacts(mergedAll.take(effectiveLimit), mappedCandidates, cleanBase, clientIdentifier, serverToken),
                    hasMore = RecentlyAddedPolicy.computeHasMore(
                        totalDeduplicatedCandidates = mergedAll.size,
                        requestedLimit = effectiveLimit,
                        anySectionHasMore = anySectionHasMore
                    ),
                    reportedTotalSize = if (anyTotalReported) totalSizeAccumulator else null,
                    partialFailureCount = failureCount
                )
            )
        }
    }

    suspend fun fetchSectionItems(
        serverBaseUrl: String,
        serverId: String,
        sectionId: String,
        clientIdentifier: String,
        serverToken: String,
        limit: Int = Int.MAX_VALUE
    ): AppResult<List<MediaItem>> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        val pages = executeAllPages(
            cleanBase = cleanBase,
            clientIdentifier = clientIdentifier,
            serverToken = serverToken,
            opLabel = "GET /library/sections/$sectionId/all",
            limit = limit,
            // includeGuids=1: TMDB GUIDs on list items, so MediaMatcher.plexMatch can match by TMDB id.
            pageUrls = listOf { start, size ->
                "$cleanBase/library/sections/$sectionId/all?X-Plex-Container-Start=$start&X-Plex-Container-Size=$size&includeGuids=1"
            }
        )
        when (pages) {
            is AppResult.Error -> pages
            is AppResult.Success -> AppResult.Success(mapMetadataList(pages.data, cleanBase, serverId))
        }
    }

    suspend fun fetchSectionCollections(
        serverBaseUrl: String,
        serverId: String,
        sectionId: String,
        clientIdentifier: String,
        serverToken: String,
        limit: Int = Int.MAX_VALUE
    ): AppResult<List<PlexCollection>> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        val pages = executeAllPages(
            cleanBase = cleanBase,
            clientIdentifier = clientIdentifier,
            serverToken = serverToken,
            opLabel = "GET /library/sections/$sectionId/collections",
            limit = limit,
            pageUrls = listOf { start, size ->
                "$cleanBase/library/sections/$sectionId/collections?X-Plex-Container-Start=$start&X-Plex-Container-Size=$size"
            }
        )
        when (pages) {
            is AppResult.Error -> pages
            is AppResult.Success -> AppResult.Success(
                pages.data
                    .filter { it.ratingKey.isNotBlank() }
                    .map { it.toDomainCollection(cleanBase = cleanBase, fallbackSectionId = sectionId) }
                    .distinctBy { it.id }
            )
        }
    }

    suspend fun fetchCollectionItems(
        serverBaseUrl: String,
        serverId: String,
        collectionId: String,
        clientIdentifier: String,
        serverToken: String,
        limit: Int = Int.MAX_VALUE
    ): AppResult<List<MediaItem>> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        val pages = executeAllPages(
            cleanBase = cleanBase,
            clientIdentifier = clientIdentifier,
            serverToken = serverToken,
            opLabel = "GET /library/collections/$collectionId/children",
            limit = limit,
            // Older servers answer the collection path with 404; the metadata path is then used for every page.
            pageUrls = listOf(
                { start, size -> "$cleanBase/library/collections/$collectionId/children?X-Plex-Container-Start=$start&X-Plex-Container-Size=$size" },
                { start, size -> "$cleanBase/library/metadata/$collectionId/children?X-Plex-Container-Start=$start&X-Plex-Container-Size=$size" }
            )
        )
        when (pages) {
            is AppResult.Error -> pages
            is AppResult.Success -> AppResult.Success(mapMetadataList(pages.data, cleanBase, serverId))
        }
    }

    suspend fun fetchMetadataDetail(
        serverBaseUrl: String,
        serverId: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<MediaItem> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        when (
            val res = executeMetadataList(
                url = "$cleanBase/library/metadata/$ratingKey",
                cleanBase = cleanBase,
                serverId = serverId,
                clientIdentifier = clientIdentifier,
                serverToken = serverToken,
                opLabel = "GET /library/metadata/$ratingKey"
            )
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val item = res.data.firstOrNull()
                    ?: return@withContext AppResult.Error(AppError.NotFound(AppText.pick("Medium #$ratingKey nicht gefunden.", "Item #$ratingKey not found.")))
                AppResult.Success(item)
            }
        }
    }

    /**
     * Ruft verfügbare Plex-ClearLogo-Kandidaten über den lokalen Endpunkt
     * `GET /library/metadata/{ratingKey}/clearLogos` ab (rein lesend, HTTPS-only, Token nur im Header).
     */
    suspend fun fetchClearLogoCandidates(
        serverBaseUrl: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<List<LogoCandidate>> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val cleanKey = ratingKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext AppResult.Success(emptyList())
        }
        val url = "$cleanBase/library/metadata/$cleanKey/clearLogos"
        val req = buildRequest(url, clientIdentifier, serverToken)
        try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext AppResult.Error(AppError.Auth(AppText.pick("GET /library/metadata/$cleanKey/clearLogos abgelehnt (HTTP ${resp.code}).", "GET /library/metadata/$cleanKey/clearLogos rejected (HTTP ${resp.code}).")))
                }
                if (resp.code == 404) {
                    return@withContext AppResult.Success(emptyList())
                }
                if (!resp.isSuccessful) {
                    return@withContext AppResult.Error(AppError.Network(AppText.pick("GET /library/metadata/$cleanKey/clearLogos fehlgeschlagen (HTTP ${resp.code}).", "GET /library/metadata/$cleanKey/clearLogos failed (HTTP ${resp.code}).")))
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@withContext AppResult.Success(emptyList())
                val wrapper = json.decodeFromString<PmsClearLogoWrapperDto>(body)
                val container = wrapper.mediaContainer
                val rawDtos = container?.metadata?.ifEmpty { container.photos }.orEmpty()
                val candidates = rawDtos.mapNotNull { dto -> mapClearLogoCandidate(cleanBase, dto) }
                AppResult.Success(candidates)
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException("GET /library/metadata/$cleanKey/clearLogos", t))
        }
    }

    private fun mapClearLogoCandidate(cleanBase: String, dto: PmsClearLogoDto): LogoCandidate? {
        val keyUrl = resolveClearLogoPath(cleanBase, dto.key)
        val thumbUrl = resolveClearLogoPath(cleanBase, dto.thumb)
        val ratingKeyUrl = resolveClearLogoPath(cleanBase, dto.ratingKey)
        val resolvedUrl = keyUrl ?: thumbUrl ?: ratingKeyUrl ?: return null
        val usedThumbFallback = keyUrl == null && thumbUrl != null
        val isPreview = usedThumbFallback ||
            resolvedUrl.contains("/preview/", ignoreCase = true) ||
            resolvedUrl.contains("images.plex.tv/photo?", ignoreCase = true)
        val pathPart = resolvedUrl.substringBefore('?').lowercase()
        val isTransparentPng = when {
            pathPart.endsWith(".jpg") || pathPart.endsWith(".jpeg") -> false
            pathPart.endsWith(".png") || pathPart.endsWith(".webp") -> true
            resolvedUrl.contains(".png", ignoreCase = true) ||
                resolvedUrl.contains("%2epng", ignoreCase = true) ||
                resolvedUrl.contains(".webp", ignoreCase = true) ||
                resolvedUrl.contains("clearLogo", ignoreCase = true) -> true
            else -> true
        }
        val width = dto.width?.takeIf { it > 0 }
        val height = dto.height?.takeIf { it > 0 }
        val aspect = if (width != null && height != null) width.toFloat() / height.toFloat() else null
        val lang = dto.language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "null" }
        val provider = dto.provider?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "null" }

        return LogoCandidate(
            url = resolvedUrl,
            language = lang,
            selected = dto.selected,
            provider = provider,
            isTransparentPng = isTransparentPng,
            isPreviewThumb = isPreview,
            aspectRatio = aspect,
            width = width,
            height = height
        )
    }

    private fun resolveClearLogoPath(cleanBase: String, rawPath: String?): String? {
        val clean = rawPath?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: return null
        return when {
            clean.startsWith("https://", ignoreCase = true) -> clean
            clean.startsWith("http://", ignoreCase = true) -> null
            clean.startsWith("/") -> transcodeUrl(cleanBase, clean, width = 640, height = 240)
            clean.startsWith("metadata://", ignoreCase = true) -> transcodeUrl(cleanBase, clean, width = 640, height = 240)
            else -> null // Unbekannte interne Schemata wie media:// oder upload:// nicht fehlerhaft auflösen
        }
    }

    suspend fun fetchSimilarMedia(
        serverBaseUrl: String,
        serverId: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<List<MediaItem>> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        executeMetadataList(
            url = "$cleanBase/library/metadata/$ratingKey/similar?X-Plex-Container-Start=0&X-Plex-Container-Size=20",
            cleanBase = cleanBase,
            serverId = serverId,
            clientIdentifier = clientIdentifier,
            serverToken = serverToken,
            opLabel = "GET /library/metadata/$ratingKey/similar"
        )
    }

    suspend fun fetchExtras(
        serverBaseUrl: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<List<PlexExtra>> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        val url = "$cleanBase/library/metadata/$ratingKey/extras"
        when (val raw = executeRawMetadata(url, cleanBase, clientIdentifier, serverToken, "GET /library/metadata/$ratingKey/extras")) {
            is AppResult.Error -> raw
            is AppResult.Success -> {
                val mapped = raw.data.mapNotNull { dto ->
                    val rk = dto.ratingKey.trim()
                    val keyPath = dto.key?.trim().orEmpty().ifBlank {
                        rk.takeIf { it.isNotEmpty() }?.let { "/library/metadata/$it" }.orEmpty()
                    }
                    if (rk.isEmpty() && keyPath.isEmpty()) return@mapNotNull null
                    val firstMedia = dto.media.firstOrNull()
                    val firstPart = firstMedia?.parts?.firstOrNull { !it.key.isNullOrBlank() }
                    val partKey = firstPart?.key?.trim()
                    val provider = dto.provider?.trim()?.takeIf { it.isNotEmpty() }
                    val source = when {
                        provider != null -> PlexExtraSource.LICENSED_AUTOMATIC
                        partKey != null && partKey.startsWith("/library/parts/", ignoreCase = true) -> PlexExtraSource.LOCAL
                        firstMedia?.protocol != null && !firstMedia.protocol.equals("http", ignoreCase = true) -> PlexExtraSource.LICENSED_AUTOMATIC
                        else -> PlexExtraSource.UNKNOWN
                    }
                    val thumbUrl = dto.thumb?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }?.let {
                        when {
                            it.startsWith("https://", ignoreCase = true) -> it
                            it.startsWith("http://", ignoreCase = true) -> null
                            else -> transcodeUrl(cleanBase, it, width = 480, height = 270)
                        }
                    }
                    PlexExtra(
                        ratingKey = rk.ifEmpty { keyPath.substringAfterLast('/') },
                        key = keyPath,
                        title = dto.title.trim().ifBlank { "Extra" },
                        type = PlexExtraType.fromSubtype(dto.subtype),
                        subtype = dto.subtype?.trim()?.takeIf { it.isNotEmpty() },
                        durationMs = dto.duration ?: firstPart?.duration,
                        thumbUrl = thumbUrl,
                        partKey = partKey,
                        container = firstPart?.container ?: firstMedia?.container,
                        videoResolution = firstMedia?.videoResolution,
                        provider = provider,
                        source = source
                    )
                }
                val summary = mapped.joinToString("; ") { ex ->
                    "rk=${ex.ratingKey},type=${ex.type},sub=${ex.subtype},src=${ex.source},prov=${ex.provider},part=${SecretRedactor.redactUrlOrText(ex.partKey.orEmpty())}"
                }
                logger.i("PLEX_EXTRAS", "ratingKey=$ratingKey count=${mapped.size} [$summary]")
                AppResult.Success(mapped)
            }
        }
    }

    suspend fun fetchSeriesDetail(
        serverBaseUrl: String,
        serverId: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<SeriesDetail> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        val showRes = fetchMetadataDetail(cleanBase, serverId, ratingKey, clientIdentifier, serverToken)
        val showItem = when (showRes) {
            is AppResult.Success -> showRes.data
            is AppResult.Error -> return@withContext showRes
        }

        val seasonsRaw = executePagedRawMetadata(
            baseUrl = "$cleanBase/library/metadata/$ratingKey/children",
            cleanBase = cleanBase,
            clientIdentifier = clientIdentifier,
            serverToken = serverToken,
            opLabel = "GET /library/metadata/$ratingKey/children"
        )
        val seasonDtos = when (seasonsRaw) {
            is AppResult.Success -> seasonsRaw.data.items.filter { it.type.equals("season", ignoreCase = true) }
            is AppResult.Error -> emptyList()
        }

        val seasonSemaphore = Semaphore(permits = 4)
        val seasons = coroutineScope {
            seasonDtos.mapIndexed { idx, sDto ->
                async {
                    seasonSemaphore.withPermit {
                        val seasonNumber = sDto.index ?: (idx + 1)
                        val expectedEpisodeCount = sDto.leafCount?.content?.trim()?.toIntOrNull()?.takeIf { it >= 0 }
                        val epsRaw = executePagedRawMetadata(
                            baseUrl = "$cleanBase/library/metadata/${sDto.ratingKey}/children",
                            cleanBase = cleanBase,
                            clientIdentifier = clientIdentifier,
                            serverToken = serverToken,
                            opLabel = "GET season ${sDto.ratingKey} episodes"
                        )
                        val episodes: List<Episode>
                        val episodesComplete: Boolean
                        when (epsRaw) {
                            is AppResult.Success -> {
                                val paged = epsRaw.data
                                episodes = paged.items.mapIndexed { epIdx, ep ->
                                    val epDurationMs = ep.duration ?: 0L
                                    val epOffsetMs = ep.viewOffset ?: 0L
                                    // Episodenbild nur aus dem eigenen Standbild (`thumb`), nie aus Serien-Artwork.
                                    val rawArtPath = ep.thumb
                                        ?.trim()
                                        ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                                    val artworkUrl = when {
                                        rawArtPath == null -> null
                                        rawArtPath.startsWith("https://", ignoreCase = true) -> rawArtPath
                                        rawArtPath.startsWith("http://", ignoreCase = true) -> null
                                        else -> transcodeUrl(cleanBase, rawArtPath, width = EPISODE_IMAGE_WIDTH, height = EPISODE_IMAGE_HEIGHT)
                                    }
                                    Episode(
                                        number = ep.index ?: (epIdx + 1),
                                        title = ep.title.ifBlank { AppText.pick("Episode ${ep.index ?: (epIdx + 1)}", "Episode ${ep.index ?: (epIdx + 1)}") },
                                        durationMinutes = (epDurationMs / 60_000L).toInt().coerceAtLeast(1),
                                        watched = (ep.viewCount ?: 0) > 0,
                                        viewCount = ep.viewCount,
                                        availableInPlex = true,
                                        ratingKey = ep.ratingKey,
                                        progressPercent = calculateProgressPercent(epOffsetMs, epDurationMs),
                                        viewOffsetMs = epOffsetMs,
                                        lastViewedAtEpochSec = ep.lastViewedAt,
                                        artworkUrl = artworkUrl,
                                        overview = ep.summary?.trim()?.takeIf { it.isNotEmpty() },
                                        year = ep.year,
                                        durationMs = ep.duration?.takeIf { it > 0L },
                                        videoResolution = ep.media.firstOrNull()?.videoResolution?.let(::resolutionLabel)
                                    )
                                }
                                val matchesLeaf = expectedEpisodeCount == null || episodes.size >= expectedEpisodeCount
                                val matchesTotal = paged.reportedTotalSize == null || episodes.size >= paged.reportedTotalSize
                                episodesComplete = paged.isComplete && matchesLeaf && matchesTotal
                            }
                            is AppResult.Error -> {
                                episodes = emptyList()
                                episodesComplete = false
                            }
                        }
                        Season(
                            seasonNumber = seasonNumber,
                            title = sDto.title.ifBlank { AppText.pick("Staffel $seasonNumber", "Season $seasonNumber") },
                            episodes = episodes,
                            episodesComplete = episodesComplete,
                            expectedEpisodeCount = expectedEpisodeCount
                        )
                    }
                }
            }.awaitAll()
        }

        AppResult.Success(SeriesDetail(item = showItem, seasons = seasons.withSpecialsLast()))
    }

    suspend fun searchMedia(
        serverBaseUrl: String,
        serverId: String,
        query: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<List<MediaItem>> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$cleanBase/hubs/search?query=$encoded&limit=12&includeGuids=1"
        val req = buildRequest(url, clientIdentifier, serverToken)
        try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext AppResult.Error(AppError.Auth(AppText.pick("Plex-Suche abgelehnt (HTTP ${resp.code}).", "Plex search rejected (HTTP ${resp.code}).")))
                }
                if (!resp.isSuccessful) {
                    return@withContext AppResult.Error(AppError.Network(AppText.pick("Plex-Suche fehlgeschlagen (HTTP ${resp.code}).", "Plex search failed (HTTP ${resp.code}).")))
                }
                val body = resp.body?.string().orEmpty()
                val wrapper = json.decodeFromString<PmsMediaWrapperDto>(body)
                val items = wrapper.mediaContainer?.hubs.orEmpty()
                    .filter { it.type in setOf("movie", "show") }
                    .flatMap { it.metadata }
                    .map { it.toDomain(cleanBase, serverId) }
                    .distinctBy { it.id }
                AppResult.Success(items)
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException("GET /hubs/search", t))
        }
    }

    private fun executeMetadataList(
        url: String,
        cleanBase: String,
        serverId: String,
        clientIdentifier: String,
        serverToken: String,
        opLabel: String
    ): AppResult<List<MediaItem>> {
        return when (val raw = executeRawMetadata(url, cleanBase, clientIdentifier, serverToken, opLabel)) {
            is AppResult.Error -> raw
            is AppResult.Success -> AppResult.Success(mapMetadataList(raw.data, cleanBase, serverId))
        }
    }

    /** Video items of a Plex list in server order, deduplicated by id (first occurrence wins). */
    private fun mapMetadataList(raw: List<PmsMetadataDto>, cleanBase: String, serverId: String): List<MediaItem> =
        raw.filter { it.ratingKey.isNotBlank() && it.type in setOf("movie", "show", "episode", "season") }
            .map { it.toDomain(cleanBase, serverId) }
            .distinctBy { it.id }

    /**
     * S1 (F-04): loads every page of a Plex list and returns it only when it is complete.
     *
     * - Any failed page fails the whole result; a partial list is never a success (and so never cached).
     * - Paging decisions use the raw page and Plex's `totalSize`, not the filtered/deduplicated items, so a page with
     *   skipped entries does not end the list early.
     * - Complete means: `totalSize` reached, or (without `totalSize`) a short page. A short or empty page before a
     *   reported `totalSize` is inconsistent and reported as incomplete.
     * - An empty list (first page empty) is a valid success.
     * - More than [MAX_LIST_PAGES] × [LIST_PAGE_SIZE] entries (10.000) is reported as incomplete, never as complete.
     * - With a [limit] the first [limit] entries are the requested result (no completeness claim beyond that).
     * - [pageUrls]: page URL builders; on a 404 for the first page the next builder is used for all pages.
     */
    private suspend fun executeAllPages(
        cleanBase: String,
        clientIdentifier: String,
        serverToken: String,
        opLabel: String,
        limit: Int,
        pageUrls: List<(start: Int, size: Int) -> String>
    ): AppResult<List<PmsMetadataDto>> {
        val unlimited = limit == Int.MAX_VALUE
        val pageSize = if (unlimited) LIST_PAGE_SIZE else limit.coerceIn(1, LIST_PAGE_SIZE)
        var urlIndex = 0
        val collected = mutableListOf<PmsMetadataDto>()
        var reportedTotal: Int? = null
        var start = 0

        for (pageIdx in 0 until MAX_LIST_PAGES) {
            val size = if (unlimited) pageSize else minOf(pageSize, limit - collected.size)
            if (size <= 0) return AppResult.Success(collected)
            var res = executeRawMetadataContainer(pageUrls[urlIndex](start, size), cleanBase, clientIdentifier, serverToken, opLabel)
            while (pageIdx == 0 && res is AppResult.Error && res.error is AppError.NotFound && urlIndex < pageUrls.lastIndex) {
                urlIndex++
                res = executeRawMetadataContainer(pageUrls[urlIndex](start, size), cleanBase, clientIdentifier, serverToken, opLabel)
            }
            val container = when (res) {
                is AppResult.Error -> return res
                is AppResult.Success -> res.data
            }
            container?.totalSize?.takeIf { it >= 0 }?.let { reportedTotal = it }
            val raw = container?.metadata.orEmpty()
            collected += raw
            start += raw.size
            val total = reportedTotal
            // Joe 2026-12-07 (app start): with a known total the remaining pages load in parallel instead of one
            // after another. Same completeness rule: any page error is an error, a short result is incomplete.
            if (pageIdx == 0 && total != null && raw.size == size && collected.size < total) {
                return loadRemainingPagesInParallel(
                    first = collected, total = total, limit = limit, pageSize = pageSize,
                    pageUrl = pageUrls[urlIndex], cleanBase = cleanBase,
                    clientIdentifier = clientIdentifier, serverToken = serverToken, opLabel = opLabel
                )
            }
            when {
                !unlimited && collected.size >= limit -> return AppResult.Success(collected.take(limit))
                total != null && collected.size >= total -> return AppResult.Success(collected)
                raw.size < size -> return if (total == null) {
                    AppResult.Success(collected)
                } else {
                    incompleteList(opLabel, collected.size, total)
                }
            }
        }
        return incompleteList(opLabel, collected.size, reportedTotal)
    }

    private suspend fun loadRemainingPagesInParallel(
        first: List<PmsMetadataDto>,
        total: Int,
        limit: Int,
        pageSize: Int,
        pageUrl: (start: Int, size: Int) -> String,
        cleanBase: String,
        clientIdentifier: String,
        serverToken: String,
        opLabel: String
    ): AppResult<List<PmsMetadataDto>> {
        val wanted = minOf(total, limit)
        val starts = generateSequence(first.size) { it + pageSize }
            .takeWhile { it < wanted }
            .take(MAX_LIST_PAGES - 1)
            .toList()
        val permits = Semaphore(PARALLEL_LIST_PAGES)
        val pages = coroutineScope {
            starts.map { pageStart ->
                async {
                    permits.withPermit {
                        val size = minOf(pageSize, wanted - pageStart)
                        executeRawMetadataContainer(pageUrl(pageStart, size), cleanBase, clientIdentifier, serverToken, opLabel)
                    }
                }
            }.awaitAll()
        }
        val collected = first.toMutableList()
        for (page in pages) {
            when (page) {
                is AppResult.Error -> return page
                is AppResult.Success -> collected += page.data?.metadata.orEmpty()
            }
        }
        return when {
            limit != Int.MAX_VALUE && collected.size >= limit -> AppResult.Success(collected.take(limit))
            collected.size >= total -> AppResult.Success(collected)
            else -> incompleteList(opLabel, collected.size, total)
        }
    }

    private fun incompleteList(opLabel: String, loaded: Int, reportedTotal: Int?): AppResult.Error {
        logger.w("PLEX_MEDIA", "$opLabel unvollständig: $loaded von ${reportedTotal ?: "?"} Einträgen")
        return AppResult.Error(
            AppError.Unknown(
                AppText.pick("$opLabel unvollständig: $loaded von ${reportedTotal ?: "?"} Einträgen geladen.", "$opLabel incomplete: $loaded of ${reportedTotal ?: "?"} entries loaded."),
                IncompleteListException(loaded, reportedTotal)
            )
        )
    }

    private fun executeContinueWatchingRaw(
        url: String,
        cleanBase: String,
        clientIdentifier: String,
        serverToken: String,
        opLabel: String
    ): AppResult<List<PmsMetadataDto>> {
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val req = buildRequest(url, clientIdentifier, serverToken)
        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return AppResult.Error(AppError.Auth("$opLabel abgelehnt (HTTP ${resp.code})."))
                }
                if (resp.code == 404) {
                    return AppResult.Error(AppError.NotFound(AppText.pick("$opLabel nicht gefunden (HTTP 404).", "$opLabel not found (HTTP 404).")))
                }
                if (!resp.isSuccessful) {
                    return AppResult.Error(AppError.Network("$opLabel fehlgeschlagen (HTTP ${resp.code})."))
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return AppResult.Success(emptyList())
                val wrapper = json.decodeFromString<PmsMediaWrapperDto>(body)
                val direct = wrapper.mediaContainer?.metadata.orEmpty()
                val fromHubs = wrapper.mediaContainer?.hubs.orEmpty().flatMap { it.metadata }
                AppResult.Success(if (direct.isNotEmpty()) direct else fromHubs)
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException(opLabel, t))
        }
    }

    private fun aggregateContinueWatchingCandidates(
        candidates: List<ContinueWatchingCandidate>,
        eligibleSectionIds: Set<String>?,
        cleanBase: String,
        serverId: String
    ): List<MediaItem> {
        val allowedTypes = setOf("movie", "show", "episode", "season")
        data class RankedItem(
            val item: MediaItem,
            val lastViewedAt: Long,
            val viewOffset: Long,
            val updatedAt: Long,
            val orderIndex: Int
        )

        val bestById = LinkedHashMap<String, RankedItem>()
        for (candidate in candidates) {
            val dto = candidate.dto
            if (dto.ratingKey.isBlank()) continue
            if (dto.type.lowercase() !in allowedTypes) continue

            val sectionId = dto.librarySectionID?.content?.takeIf { it.isNotBlank() } ?: candidate.fallbackSectionId
            if (eligibleSectionIds != null && (sectionId == null || sectionId !in eligibleSectionIds)) {
                continue
            }

            val domainItem = dto.toDomain(cleanBase, serverId, fallbackSectionId = sectionId)
            val ranked = RankedItem(
                item = domainItem,
                lastViewedAt = dto.lastViewedAt ?: 0L,
                viewOffset = dto.viewOffset ?: 0L,
                updatedAt = dto.updatedAt ?: 0L,
                orderIndex = candidate.orderIndex
            )

            val existing = bestById[domainItem.id]
            if (existing == null ||
                ranked.lastViewedAt > existing.lastViewedAt ||
                (ranked.lastViewedAt == existing.lastViewedAt && ranked.viewOffset > existing.viewOffset) ||
                (ranked.lastViewedAt == existing.lastViewedAt && ranked.viewOffset == existing.viewOffset && ranked.updatedAt > existing.updatedAt)
            ) {
                bestById[domainItem.id] = ranked
            }
        }

        return bestById.values
            .sortedWith(
                compareByDescending<RankedItem> { it.lastViewedAt }
                    .thenByDescending { it.updatedAt }
                    .thenBy { it.orderIndex }
            )
            .map { it.item }
            .take(24)
    }

    private data class PagedMetadataResult(
        val items: List<PmsMetadataDto>,
        val isComplete: Boolean,
        val reportedTotalSize: Int?
    )

    private fun executePagedRawMetadata(
        baseUrl: String,
        cleanBase: String,
        clientIdentifier: String,
        serverToken: String,
        opLabel: String,
        pageSize: Int = 100,
        maxPages: Int = 40
    ): AppResult<PagedMetadataResult> {
        val collected = mutableListOf<PmsMetadataDto>()
        var start = 0
        var reportedTotal: Int? = null
        val separator = if ('?' in baseUrl) '&' else '?'

        for (pageIdx in 0 until maxPages) {
            val pagedUrl = if (pageIdx == 0) {
                baseUrl
            } else {
                "$baseUrl${separator}X-Plex-Container-Start=$start&X-Plex-Container-Size=$pageSize"
            }
            when (val res = executeRawMetadataContainer(pagedUrl, cleanBase, clientIdentifier, serverToken, opLabel)) {
                is AppResult.Error -> {
                    if (pageIdx == 0) return res
                    return AppResult.Success(
                        PagedMetadataResult(
                            items = collected,
                            isComplete = false,
                            reportedTotalSize = reportedTotal
                        )
                    )
                }
                is AppResult.Success -> {
                    val container = res.data
                    val total = container?.totalSize?.takeIf { it >= 0 }
                    if (total != null) reportedTotal = total
                    val pageItems = container?.metadata.orEmpty()
                    if (pageItems.isEmpty()) {
                        val complete = reportedTotal == null || collected.size >= reportedTotal
                        return AppResult.Success(
                            PagedMetadataResult(
                                items = collected,
                                isComplete = complete,
                                reportedTotalSize = reportedTotal
                            )
                        )
                    }
                    collected += pageItems
                    if (reportedTotal != null && collected.size >= reportedTotal) {
                        return AppResult.Success(
                            PagedMetadataResult(
                                items = collected,
                                isComplete = true,
                                reportedTotalSize = reportedTotal
                            )
                        )
                    }
                    if (pageIdx > 0 && pageItems.size < pageSize) {
                        val complete = reportedTotal == null || collected.size >= reportedTotal
                        return AppResult.Success(
                            PagedMetadataResult(
                                items = collected,
                                isComplete = complete,
                                reportedTotalSize = reportedTotal
                            )
                        )
                    }
                    if (pageIdx == 0 && (reportedTotal == null || collected.size >= reportedTotal) && pageItems.size < pageSize) {
                        return AppResult.Success(
                            PagedMetadataResult(
                                items = collected,
                                isComplete = true,
                                reportedTotalSize = reportedTotal
                            )
                        )
                    }
                    start += pageItems.size
                }
            }
        }
        return AppResult.Success(
            PagedMetadataResult(
                items = collected,
                isComplete = false,
                reportedTotalSize = reportedTotal
            )
        )
    }

    private fun executeRawMetadata(
        url: String,
        cleanBase: String,
        clientIdentifier: String,
        serverToken: String,
        opLabel: String
    ): AppResult<List<PmsMetadataDto>> =
        when (val res = executeRawMetadataContainer(url, cleanBase, clientIdentifier, serverToken, opLabel)) {
            is AppResult.Success -> AppResult.Success(res.data?.metadata.orEmpty())
            is AppResult.Error -> res
        }

    private fun executeRawMetadataContainer(
        url: String,
        cleanBase: String,
        clientIdentifier: String,
        serverToken: String,
        opLabel: String
    ): AppResult<PmsMediaContainerDto?> {
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val req = buildRequest(url, clientIdentifier, serverToken)
        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return AppResult.Error(AppError.Auth("$opLabel abgelehnt (HTTP ${resp.code})."))
                }
                if (resp.code == 404) {
                    return AppResult.Error(AppError.NotFound(AppText.pick("$opLabel nicht gefunden (HTTP 404).", "$opLabel not found (HTTP 404).")))
                }
                if (!resp.isSuccessful) {
                    return AppResult.Error(AppError.Network("$opLabel fehlgeschlagen (HTTP ${resp.code})."))
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return AppResult.Success(null)
                val wrapper = json.decodeFromString<PmsMediaWrapperDto>(body)
                AppResult.Success(wrapper.mediaContainer)
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException(opLabel, t))
        }
    }

    /**
     * Markiert einen Film oder eine Episode über Plex als gesehen (PUT /:/scrobble).
     * Token wird ausschließlich im HTTP-Header über HTTPS übermittelt (ADR-005 / ADR-010).
     */
    suspend fun markWatched(
        serverBaseUrl: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<Unit> = executePutAction(
        serverBaseUrl = serverBaseUrl,
        path = "/:/scrobble",
        queryParams = listOf(
            "key" to ratingKey.trim(),
            "identifier" to "com.plexapp.plugins.library"
        ),
        clientIdentifier = clientIdentifier,
        serverToken = serverToken,
        opLabel = "PUT /:/scrobble"
    )

    /**
     * Markiert einen Film oder eine Episode über Plex als ungesehen (PUT /:/unscrobble).
     */
    suspend fun markUnwatched(
        serverBaseUrl: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<Unit> = executePutAction(
        serverBaseUrl = serverBaseUrl,
        path = "/:/unscrobble",
        queryParams = listOf(
            "key" to ratingKey.trim(),
            "identifier" to "com.plexapp.plugins.library"
        ),
        clientIdentifier = clientIdentifier,
        serverToken = serverToken,
        opLabel = "PUT /:/unscrobble"
    )

    /**
     * Entfernt einen Film oder eine Episode gezielt aus Plex Continue Watching
     * (PUT /actions/removeFromContinueWatching?ratingKey=...), ohne den Gesehen-Status zu verändern.
     */
    suspend fun removeFromContinueWatching(
        serverBaseUrl: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<Unit> = executePutAction(
        serverBaseUrl = serverBaseUrl,
        path = "/actions/removeFromContinueWatching",
        queryParams = listOf("ratingKey" to ratingKey.trim()),
        clientIdentifier = clientIdentifier,
        serverToken = serverToken,
        opLabel = "PUT /actions/removeFromContinueWatching"
    )

    private suspend fun executePutAction(
        serverBaseUrl: String,
        path: String,
        queryParams: List<Pair<String, String>>,
        clientIdentifier: String,
        serverToken: String,
        opLabel: String
    ): AppResult<Unit> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        if (queryParams.any { it.second.isBlank() }) {
            return@withContext AppResult.Error(AppError.Unknown(AppText.pick("$opLabel: Ungültiger RatingKey.", "$opLabel: invalid rating key.")))
        }
        val urlBuilder = "$cleanBase$path".toHttpUrlOrNull()?.newBuilder()
            ?: return@withContext AppResult.Error(AppError.Unknown(AppText.pick("$opLabel: Ungültige Server-URL.", "$opLabel: invalid server URL.")))
        queryParams.forEach { (name, value) ->
            urlBuilder.addQueryParameter(name, value)
        }
        val req = buildPutRequest(urlBuilder.build().toString(), clientIdentifier, serverToken)
        try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext AppResult.Error(AppError.Auth("$opLabel abgelehnt (HTTP ${resp.code})."))
                }
                if (resp.code == 404) {
                    return@withContext AppResult.Error(AppError.NotFound(AppText.pick("$opLabel nicht gefunden (HTTP 404).", "$opLabel not found (HTTP 404).")))
                }
                if (!resp.isSuccessful) {
                    return@withContext AppResult.Error(AppError.Network("$opLabel fehlgeschlagen (HTTP ${resp.code})."))
                }
                AppResult.Success(Unit)
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException(opLabel, t))
        }
    }

    private fun buildPutRequest(url: String, clientIdentifier: String, serverToken: String): Request =
        Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("X-Plex-Product", config.product)
            .header("X-Plex-Version", config.version)
            .header("X-Plex-Platform", config.platform)
            .header("X-Plex-Device", config.device)
            .header("X-Plex-Client-Identifier", clientIdentifier)
            .header("X-Plex-Token", serverToken)
            .put("".toRequestBody(null))
            .build()

    private fun buildRequest(url: String, clientIdentifier: String, serverToken: String): Request =
        Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("X-Plex-Product", config.product)
            .header("X-Plex-Version", config.version)
            .header("X-Plex-Platform", config.platform)
            .header("X-Plex-Device", config.device)
            .header("X-Plex-Client-Identifier", clientIdentifier)
            .header("X-Plex-Token", serverToken)
            .get()
            .build()

    /**
     * HOME-003: series entries get the facts for [RecentSeriesAdditionPolicy]: the show's recently added episodes
     * (from [candidates], before de-duplication) and its seasons with `addedAt` from `/children`. The show's TMDB id is
     * read only when a newly created season needs the Seerr completeness check. Read-only; a failed call leaves the
     * item without a label.
     */
    private suspend fun withRecentSeriesFacts(
        items: List<MediaItem>,
        candidates: List<MediaItem>,
        cleanBase: String,
        clientIdentifier: String,
        serverToken: String
    ): List<MediaItem> = coroutineScope {
        items.map { item ->
            async {
                if (item.mediaKind != PlexMediaKind.EPISODE) return@async item
                val showKey = item.episodeContext?.seriesRatingKey?.takeIf { it.isNotBlank() } ?: return@async item
                val recentEpisodes = candidates
                    .filter { it.id == item.id && it.mediaKind == PlexMediaKind.EPISODE }
                    .mapNotNull { c ->
                        val ctx = c.episodeContext ?: return@mapNotNull null
                        RecentEpisodeFact(
                            seasonNumber = ctx.seasonNumber ?: return@mapNotNull null,
                            episodeNumber = ctx.episodeNumber ?: return@mapNotNull null,
                            addedAtEpochSec = c.addedAtEpochSec ?: return@mapNotNull null
                        )
                    }
                val children = executeRawMetadataContainer(
                    url = "$cleanBase/library/metadata/$showKey/children",
                    cleanBase = cleanBase,
                    clientIdentifier = clientIdentifier,
                    serverToken = serverToken,
                    opLabel = "GET /library/metadata/$showKey/children"
                )
                val seasons = (children as? AppResult.Success)?.data?.metadata.orEmpty()
                    .filter { it.type.equals("season", ignoreCase = true) }
                    .mapNotNull { s ->
                        RecentSeasonFact(
                            number = s.index ?: return@mapNotNull null,
                            addedAtEpochSec = s.addedAt,
                            episodeCount = s.leafCount?.content?.trim()?.toIntOrNull()
                        )
                    }
                var facts = RecentSeriesFacts(seasons = seasons, recentEpisodes = recentEpisodes)
                if (RecentSeriesAdditionPolicy.needsEpisodeCountCheck(facts.copy(showTmdbId = 0L))) {
                    val show = executeRawMetadataContainer(
                        url = "$cleanBase/library/metadata/$showKey",
                        cleanBase = cleanBase,
                        clientIdentifier = clientIdentifier,
                        serverToken = serverToken,
                        opLabel = "GET /library/metadata/$showKey"
                    )
                    val tmdbId = (show as? AppResult.Success)?.data?.metadata?.firstOrNull()
                        ?.let { parseExternalIds(it.guids).tmdbId }
                    facts = facts.copy(showTmdbId = tmdbId)
                }
                item.copy(
                    recentSeriesFacts = facts,
                    recentSeriesAddition = RecentSeriesAdditionPolicy.classify(facts)
                )
            }
        }.awaitAll()
    }

    private fun PmsMetadataDto.toDomain(
        cleanBase: String,
        serverId: String,
        fallbackSectionId: String? = null
    ): MediaItem {
        val isEpisode = type.equals("episode", ignoreCase = true)
        val isSeason = type.equals("season", ignoreCase = true)
        val isShow = type.equals("show", ignoreCase = true) || isEpisode || isSeason
        val resolvedKind = when {
            isEpisode -> PlexMediaKind.EPISODE
            isSeason -> PlexMediaKind.SEASON
            type.equals("show", ignoreCase = true) -> PlexMediaKind.SHOW
            else -> PlexMediaKind.MOVIE
        }
        val resolvedEpisodeContext = if (isEpisode && ratingKey.isNotBlank() && !grandparentRatingKey.isNullOrBlank()) {
            EpisodeContext(
                episodeRatingKey = ratingKey,
                seriesRatingKey = grandparentRatingKey,
                seasonRatingKey = parentRatingKey?.takeIf { it.isNotBlank() },
                seasonNumber = parentIndex,
                episodeNumber = index
            )
        } else {
            null
        }

        val resolvedId = when {
            isEpisode && !grandparentRatingKey.isNullOrBlank() -> grandparentRatingKey
            isSeason && !parentRatingKey.isNullOrBlank() -> parentRatingKey
            else -> ratingKey
        }
        val resolvedTitle = when {
            isEpisode && !grandparentTitle.isNullOrBlank() -> grandparentTitle
            isSeason && !parentTitle.isNullOrBlank() -> parentTitle
            else -> title
        }

        val durationMs = duration ?: 0L
        val offsetMs = viewOffset ?: 0L
        val runtimeMin = if (durationMs > 0L) (durationMs / 60_000L).toInt().coerceAtLeast(1) else null
        val progress = calculateProgressPercent(offsetMs, durationMs)
        val remainingMin = if (durationMs > offsetMs && offsetMs > 0L) {
            kotlin.math.ceil((durationMs - offsetMs) / 60_000.0).toInt().coerceAtLeast(1)
        } else {
            null
        }
        val resumeLine = when {
            isEpisode && parentIndex != null && index != null && remainingMin != null ->
                AppText.pick("S${parentIndex} E${index} · Noch $remainingMin Min", "S${parentIndex} E${index} · $remainingMin min left")
            isEpisode && parentIndex != null && index != null ->
                "S${parentIndex} E${index} · $title"
            remainingMin != null ->
                AppText.pick("Noch $remainingMin Min", "$remainingMin min left")
            else -> null
        }

        val posterPath = when {
            isEpisode -> grandparentThumb ?: thumb
            isSeason -> parentThumb ?: thumb
            else -> thumb
        }
        // Backdrop nur aus `art` (bei Episoden auch das Serien-`art`); Poster bleiben getrennt (kein Poster als Backdrop).
        val backdropPath = when {
            isEpisode -> art ?: grandparentArt
            else -> art
        }
        val logoCandidates = images
            .filter { it.type.equals("clearLogo", ignoreCase = true) }
            .mapNotNull { img ->
                val resolved = resolveArtworkUrl(cleanBase, img.url, width = 640, height = 240)
                    ?: return@mapNotNull null
                LogoCandidate(url = resolved, isTransparentPng = true)
            }
        val resolvedLogoUrl = LogoSelector.selectBest(logoCandidates)

        val streamBadges = buildList {
            val stream = media.firstOrNull()
            stream?.videoResolution?.let { res -> add(resolutionLabel(res)) }
            stream?.audioCodec?.let { codec ->
                when (codec.lowercase()) {
                    "eac3" -> add("DD+")
                    "truehd" -> add("TrueHD")
                    "ac3" -> add("DD 5.1")
                    "dts", "dca" -> add("DTS")
                    "aac" -> add("AAC")
                    else -> add(codec.uppercase())
                }
            }
        }

        return MediaItem(
            id = resolvedId,
            title = resolvedTitle.ifBlank { AppText.pick("Unbenannt", "Untitled") },
            sortTitle = titleSort?.trim()?.takeIf(String::isNotEmpty),
            year = year,
            type = if (isShow) MediaType.SERIES else MediaType.MOVIE,
            overview = summary?.trim().orEmpty(),
            runtimeMinutes = runtimeMin,
            progressPercent = progress,
            badges = streamBadges,
            cast = roles.mapNotNull { it.tag.takeIf(String::isNotBlank) }.take(15),
            castMembers = roles.mapNotNull { role ->
                val actorName = role.tag.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val rawThumb = role.thumb?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                val profileUrl = when {
                    rawThumb == null -> null
                    rawThumb.startsWith("https://", ignoreCase = true) -> rawThumb
                    rawThumb.startsWith("http://", ignoreCase = true) -> null
                    else -> transcodeUrl(cleanBase, rawThumb, width = 240, height = 360)
                }
                CastMember(
                    name = actorName,
                    character = role.role?.trim()?.takeIf { it.isNotEmpty() },
                    profileUrl = profileUrl
                )
            }.take(15),
            plexRef = if (serverId.isNotBlank() && resolvedId.isNotBlank()) MediaRef(serverId, resolvedId) else null,
            externalIds = parseExternalIds(guids),
            availability = AvailabilityStatus.AVAILABLE,
            genre = genres.firstOrNull()?.tag?.takeIf(String::isNotBlank),
            resumeSubtitle = resumeLine,
            backdropUrl = resolveArtworkUrl(cleanBase, backdropPath, width = 1280, height = 720),
            posterUrl = resolveArtworkUrl(cleanBase, posterPath, width = 420, height = 630),
            logoUrl = resolvedLogoUrl,
            librarySectionId = librarySectionID?.content?.takeIf { it.isNotBlank() } ?: fallbackSectionId,
            playableRatingKey = ratingKey.takeIf { it.isNotBlank() },
            genres = genres.mapNotNull { it.tag.trim().takeIf(String::isNotEmpty) },
            directors = directors.mapNotNull { it.tag.trim().takeIf(String::isNotEmpty) },
            collections = collections.mapNotNull { it.tag.trim().takeIf(String::isNotEmpty) },
            viewCount = viewCount ?: 0,
            leafCount = leafCount?.content?.trim()?.toIntOrNull()?.takeIf { it >= 0 },
            viewedLeafCount = viewedLeafCount?.content?.trim()?.toIntOrNull()?.takeIf { it >= 0 },
            lastViewedAtEpochSec = lastViewedAt,
            addedAtEpochSec = addedAt,
            updatedAtEpochSec = updatedAt,
            mediaKind = resolvedKind,
            episodeContext = resolvedEpisodeContext,
            viewOffsetMs = offsetMs,
            durationMs = duration?.takeIf { it > 0L },
            contentRating = contentRating?.trim()?.takeIf { it.isNotEmpty() },
            audienceRating = audienceRating?.takeIf { it in 0.0..10.0 }
        )
    }

    private fun PmsMetadataDto.toDomainCollection(
        cleanBase: String,
        fallbackSectionId: String
    ): PlexCollection {
        val cleanThumb = thumb?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val cleanArt = art?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val mappedSubtype = when (subtype?.trim()?.lowercase()) {
            "movie" -> MediaType.MOVIE
            "show", "series" -> MediaType.SERIES
            else -> null
        }
        val count = (childCount?.content?.toIntOrNull() ?: leafCount?.content?.toIntOrNull())?.takeIf { it >= 0 }
        return PlexCollection(
            id = ratingKey.trim(),
            title = title.trim().ifBlank { AppText.pick("Unbenannte Sammlung", "Untitled collection") },
            sortTitle = titleSort?.trim()?.takeIf(String::isNotEmpty),
            summary = summary.orEmpty().trim(),
            posterUrl = cleanThumb?.let { transcodeUrl(cleanBase, it, width = 420, height = 630) },
            backdropUrl = cleanArt?.let { transcodeUrl(cleanBase, it, width = 1280, height = 720) },
            sectionId = librarySectionID?.content?.takeIf { it.isNotBlank() } ?: fallbackSectionId,
            subtype = mappedSubtype,
            itemCount = count,
            addedAtEpochSec = addedAt,
            updatedAtEpochSec = updatedAt,
            smart = smart?.content == "1" || smart?.content.equals("true", ignoreCase = true)
        )
    }

    private fun parseExternalIds(guids: List<PmsGuidDto>): ExternalIds {
        if (guids.isEmpty()) return ExternalIds()
        val tmdbId = guids.firstNotNullOfOrNull {
            extractProviderValue(it.id, "tmdb://")?.toLongOrNull()?.takeIf { id -> id > 0L }
        }
        val tvdbId = guids.firstNotNullOfOrNull {
            extractProviderValue(it.id, "tvdb://")?.toLongOrNull()?.takeIf { id -> id > 0L }
        }
        val imdbId = guids.firstNotNullOfOrNull {
            extractProviderValue(it.id, "imdb://")
        }
        return ExternalIds(tmdbId = tmdbId, tvdbId = tvdbId, imdbId = imdbId)
    }

    private fun extractProviderValue(rawId: String?, schemePrefix: String): String? {
        val trimmed = rawId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!trimmed.startsWith(schemePrefix, ignoreCase = true)) return null
        return trimmed
            .substring(schemePrefix.length)
            .substringBefore('?')
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    private fun resolveArtworkUrl(cleanBase: String, rawPath: String?, width: Int, height: Int): String? {
        val clean = rawPath?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: return null
        return when {
            clean.startsWith("https://", ignoreCase = true) -> clean
            clean.startsWith("http://", ignoreCase = true) -> null
            else -> transcodeUrl(cleanBase, clean, width, height)
        }
    }

    private fun transcodeUrl(cleanBase: String, relativePath: String, width: Int, height: Int): String {
        val normalized = when {
            relativePath.startsWith("/") -> relativePath
            relativePath.startsWith("metadata://", ignoreCase = true) -> relativePath
            else -> "/$relativePath"
        }
        val encoded = URLEncoder.encode(normalized, "UTF-8")
        return "$cleanBase/photo/:/transcode?width=$width&height=$height&minSize=1&upscale=1&url=$encoded"
    }

    private fun mapException(opLabel: String, t: Throwable): AppError {
        val safeMsg = SecretRedactor.redactUrlOrText(t.message ?: t::class.simpleName.orEmpty())
        logger.w("PLEX_MEDIA", "$opLabel Fehler: ${t::class.simpleName} - $safeMsg")
        return when {
            t::class.simpleName == "CleartextBlockedException" -> AppError.CleartextBlocked(safeMsg)
            t is IOException -> AppError.Network(AppText.pick("$opLabel Netzwerk-/TLS-Fehler: $safeMsg", "$opLabel network/TLS error: $safeMsg"), t)
            else -> AppError.Unknown(AppText.pick("$opLabel Antwortfehler: $safeMsg", "$opLabel response error: $safeMsg"), t)
        }
    }
}

/** Plex `videoResolution` as shown in pills: „4K“, „1080p“, „720p“, else upper case. */
internal fun resolutionLabel(raw: String): String = when (raw.lowercase()) {
    "4k" -> "4K"
    "1080" -> "1080p"
    "720" -> "720p"
    else -> raw.uppercase()
}
