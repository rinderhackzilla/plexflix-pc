package com.plexcinema.data.repository

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexCollection
import com.plexcinema.domain.model.PlexExtra
import com.plexcinema.domain.model.SeriesDetail
import com.plexcinema.domain.model.filterContinueWatchingLibraries
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.PlexAuthRepository
import com.plexcinema.domain.repository.SecretStorage
import com.plexcinema.domain.repository.SettingsRepository
import com.plexcinema.domain.usecase.LogoSelector
import com.plexcinema.domain.usecase.RecentlyAddedPage
import com.plexcinema.domain.usecase.RecentlyAddedPolicy
import com.plexcinema.domain.usecase.TitleLogoState
import com.plexcinema.integrations.plex.PlexMediaApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stellt aktive HTTPS-Server-Host- & Token-Informationen für Coil-Artwork-Requests bereit,
 * ohne Tokens in URLs oder Disk-Cache-Keys zu schreiben (ADR-005 / ADR-010).
 */
@Singleton
class PlexArtworkAuthProvider @Inject constructor() {
    @Volatile
    private var activeHost: String? = null

    @Volatile
    private var activeToken: String? = null

    fun update(baseUrl: String?, token: String?) {
        val parsed = baseUrl?.toHttpUrlOrNull()
        activeHost = if (parsed?.isHttps == true) parsed.host else null
        activeToken = token?.takeIf { it.isNotBlank() }
    }

    fun clear() {
        activeHost = null
        activeToken = null
    }

    fun createCoilInterceptor(): Interceptor = Interceptor { chain ->
        val req = chain.request()
        val host = activeHost
        val token = activeToken
        val enriched = if (req.url.isHttps && host != null && token != null && req.url.host.equals(host, ignoreCase = true)) {
            req.newBuilder()
                .header("X-Plex-Token", token)
                .build()
        } else {
            req
        }
        chain.proceed(enriched)
    }
}

private data class CacheEntry<T>(
    val value: T,
    val expiresAtMs: Long
)

/**
 * Reales MediaRepository gegen den verbundenen Plex Media Server (kein Room, In-Memory-TTL per ADR-008).
 */
@Singleton
class PlexMediaRepositoryImpl @Inject constructor(
    private val mediaApi: PlexMediaApi,
    private val authRepository: PlexAuthRepository,
    private val secretStorage: SecretStorage,
    private val metadataStore: PlexMetadataStore,
    private val artworkAuthProvider: PlexArtworkAuthProvider,
    private val settingsRepository: SettingsRepository
) : MediaRepository {

    private val _progressVersion = MutableStateFlow(0L)
    override val progressVersion: StateFlow<Long> = _progressVersion.asStateFlow()

    private val _continueWatchingKeys = MutableStateFlow<Set<String>>(emptySet())
    override val continueWatchingKeys: StateFlow<Set<String>> = _continueWatchingKeys.asStateFlow()

    private val listCache = ConcurrentHashMap<String, CacheEntry<List<MediaItem>>>()
    private val recentlyAddedPageCache = ConcurrentHashMap<String, CacheEntry<RecentlyAddedPage>>()
    private val itemCache = ConcurrentHashMap<String, CacheEntry<MediaItem>>()
    private val seriesCache = ConcurrentHashMap<String, CacheEntry<SeriesDetail>>()
    private val extrasCache = ConcurrentHashMap<String, CacheEntry<List<PlexExtra>>>()
    private val collectionsCache = ConcurrentHashMap<String, CacheEntry<List<PlexCollection>>>()
    private val logoCache = ConcurrentHashMap<String, CacheEntry<String?>>()

    @Volatile
    private var lastServerSignature: String? = null

    private data class ActiveConnection(
        val baseUrl: String,
        val serverId: String,
        val clientId: String,
        val token: String
    )

    private fun currentConnectionSignature(server: com.plexcinema.domain.model.PlexServerStatus): String {
        val homeSnap = authRepository.homeSessionState.value
        return "${server.machineIdentifier}|${server.activeBaseUrl}|${homeSnap.activeUser?.uuid.orEmpty()}|${homeSnap.userContextEpoch}"
    }

    private suspend fun resolveConnection(): AppResult<ActiveConnection> {
        val server = authRepository.sessionState.value.activeServer
        if (server == null) {
            if (lastServerSignature != null) {
                lastServerSignature = null
                clearCache()
            }
            return AppResult.Error(AppError.Auth(AppText.pick("Kein Plex Media Server verbunden.", "No Plex Media Server connected.")))
        }
        val signature = currentConnectionSignature(server)
        if (lastServerSignature != null && lastServerSignature != signature) {
            clearCache()
        }
        lastServerSignature = signature

        val accountToken = secretStorage.getSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN)
            ?: return AppResult.Error(AppError.Auth(AppText.pick("Nicht bei Plex angemeldet.", "Not signed in to Plex.")))
        val activeUserToken = secretStorage.getSecret(PlexAuthRepositoryImpl.SECRET_ACTIVE_USER_TOKEN)
        val serverToken = secretStorage.getSecret(PlexAuthRepositoryImpl.activeUserServerTokenKey(server.machineIdentifier))
            ?: activeUserToken
            ?: secretStorage.getSecret(PlexAuthRepositoryImpl.serverTokenKey(server.machineIdentifier))
            ?: accountToken
        val clientId = metadataStore.getString("plex_client_identifier").orEmpty().ifBlank { "plexflix-tv" }
        artworkAuthProvider.update(server.activeBaseUrl, serverToken)
        return AppResult.Success(
            ActiveConnection(
                baseUrl = server.activeBaseUrl,
                serverId = server.machineIdentifier,
                clientId = clientId,
                token = serverToken
            )
        )
    }

    override suspend fun getContinueWatching(): AppResult<List<MediaItem>> {
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val allLibraries = authRepository.sessionState.value.libraries
        val unpinnedIds = settingsRepository.unpinnedLibraryIds.first()
        val eligibleSections = filterContinueWatchingLibraries(allLibraries, unpinnedIds)
        if (allLibraries.isNotEmpty() && eligibleSections.isEmpty()) {
            return AppResult.Success(emptyList())
        }
        val eligibleIds = if (allLibraries.isEmpty()) null else eligibleSections.map { it.id }.toSet()
        val sectionSig = eligibleIds?.sorted()?.joinToString(",") ?: "all"
        val key = "cw:${conn.serverId}:$sectionSig"
        cachedList(key)?.let { cached ->
            _continueWatchingKeys.value = cached.mapTo(LinkedHashSet()) { it.effectiveActionRatingKey }
            return AppResult.Success(cached)
        }
        val res = mediaApi.fetchContinueWatching(
            serverBaseUrl = conn.baseUrl,
            serverId = conn.serverId,
            clientIdentifier = conn.clientId,
            serverToken = conn.token,
            eligibleSectionIds = eligibleIds
        )
        if (res is AppResult.Success) {
            putListCache(key, res.data, ttlMs = 30_000L)
            _continueWatchingKeys.value = res.data.mapTo(LinkedHashSet()) { it.effectiveActionRatingKey }
        }
        return res
    }

    override suspend fun markWatched(ratingKey: String, parentSeriesRatingKey: String?): AppResult<Unit> {
        val cleanKey = ratingKey.trim()
        if (cleanKey.isEmpty()) return AppResult.Error(AppError.Unknown(AppText.pick("Ungültiger RatingKey.", "Invalid rating key.")))
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        return when (val res = mediaApi.markWatched(conn.baseUrl, cleanKey, conn.clientId, conn.token)) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                invalidateAfterMediaStatusMutation(cleanKey, parentSeriesRatingKey)
                AppResult.Success(Unit)
            }
        }
    }

    override suspend fun markUnwatched(ratingKey: String, parentSeriesRatingKey: String?): AppResult<Unit> {
        val cleanKey = ratingKey.trim()
        if (cleanKey.isEmpty()) return AppResult.Error(AppError.Unknown(AppText.pick("Ungültiger RatingKey.", "Invalid rating key.")))
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        return when (val res = mediaApi.markUnwatched(conn.baseUrl, cleanKey, conn.clientId, conn.token)) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                invalidateAfterMediaStatusMutation(cleanKey, parentSeriesRatingKey)
                AppResult.Success(Unit)
            }
        }
    }

    override suspend fun removeFromContinueWatching(ratingKey: String, parentSeriesRatingKey: String?): AppResult<Unit> {
        val cleanKey = ratingKey.trim()
        if (cleanKey.isEmpty()) return AppResult.Error(AppError.Unknown(AppText.pick("Ungültiger RatingKey.", "Invalid rating key.")))
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        return when (val res = mediaApi.removeFromContinueWatching(conn.baseUrl, cleanKey, conn.clientId, conn.token)) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                _continueWatchingKeys.value = _continueWatchingKeys.value - cleanKey
                invalidateAfterMediaStatusMutation(cleanKey, parentSeriesRatingKey)
                AppResult.Success(Unit)
            }
        }
    }

    override suspend fun getRecentlyAdded(): AppResult<List<MediaItem>> = when (
        val res = getRecentlyAddedPage(
            limit = RecentlyAddedPolicy.INITIAL_PAGE_SIZE,
            forceRefresh = false
        )
    ) {
        is AppResult.Success -> AppResult.Success(res.data.items)
        is AppResult.Error -> res
    }

    override suspend fun getRecentlyAddedPage(
        limit: Int,
        forceRefresh: Boolean
    ): AppResult<RecentlyAddedPage> {
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val allLibraries = authRepository.sessionState.value.libraries
        val unpinnedIds = settingsRepository.unpinnedLibraryIds.first()
        val eligibleSections = RecentlyAddedPolicy.filterEligibleVideoLibraries(allLibraries, unpinnedIds)
        if (allLibraries.isNotEmpty() && eligibleSections.isEmpty()) {
            return AppResult.Success(
                RecentlyAddedPage(items = emptyList(), hasMore = false, reportedTotalSize = 0)
            )
        }
        val eligibleIds = if (allLibraries.isEmpty()) null else eligibleSections.map { it.id }.toSet()
        val sectionSig = eligibleIds?.sorted()?.joinToString(",") ?: "all"
        val effectiveLimit = limit.coerceIn(1, RecentlyAddedPolicy.MAX_HOME_ITEMS)
        val key = "recent:${conn.serverId}:$sectionSig:$effectiveLimit"
        if (!forceRefresh) {
            recentlyAddedPageCache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let {
                return AppResult.Success(it.value)
            }
        }
        val res = mediaApi.fetchRecentlyAddedPage(
            serverBaseUrl = conn.baseUrl,
            serverId = conn.serverId,
            clientIdentifier = conn.clientId,
            serverToken = conn.token,
            eligibleSectionIds = eligibleIds,
            limit = effectiveLimit
        )
        if (res is AppResult.Success) {
            recentlyAddedPageCache[key] = CacheEntry(res.data, System.currentTimeMillis() + RECENTLY_ADDED_TTL_MS)
        }
        return res
    }

    override suspend fun getCuratedCollection(): AppResult<List<MediaItem>> {
        val sections = authRepository.sessionState.value.libraries
        val primaryMovieSection = sections.firstOrNull { it.type.equals("movie", ignoreCase = true) }
            ?: sections.firstOrNull()
            ?: return AppResult.Success(emptyList())
        return when (val res = getLibrarySectionItems(primaryMovieSection.id)) {
            is AppResult.Success -> AppResult.Success(res.data.take(12))
            is AppResult.Error -> res
        }
    }

    override suspend fun getLibrarySectionItems(sectionId: String): AppResult<List<MediaItem>> {
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val key = "sec:${conn.serverId}:$sectionId"
        cachedList(key)?.let { return AppResult.Success(it) }
        val res = mediaApi.fetchSectionItems(conn.baseUrl, conn.serverId, sectionId, conn.clientId, conn.token)
        if (res is AppResult.Success) {
            putListCache(key, res.data, ttlMs = 90_000L)
        }
        return res
    }

    override suspend fun getMovies(): AppResult<List<MediaItem>> = loadEligibleSections("movie")

    override suspend fun getSeries(): AppResult<List<MediaItem>> = loadEligibleSections("show")

    /**
     * Plex index of one type: every pinned video library of [type] (same rule as Recently Added), merged in server
     * order and deduplicated by Plex id (first library wins). One failed library fails the whole index, so a partial
     * index is never handed out as complete.
     */
    private suspend fun loadEligibleSections(type: String): AppResult<List<MediaItem>> {
        val allLibraries = authRepository.sessionState.value.libraries
        // S2/F-01b: „library list not loaded yet“ is an error, not an empty catalog. Success(empty) only when
        // libraries are known but none of this type is pinned (same distinction as getRecentlyAddedPage).
        if (allLibraries.isEmpty()) {
            return AppResult.Error(AppError.Unknown(AppText.pick("Mediathekenliste der Sitzung noch nicht geladen.", "Library list of the session not loaded yet.")))
        }
        val sections = RecentlyAddedPolicy.filterEligibleVideoLibraries(
            allLibraries,
            settingsRepository.unpinnedLibraryIds.first()
        ).filter { it.type.equals(type, ignoreCase = true) }
        val results = coroutineScope { sections.map { async { getLibrarySectionItems(it.id) } }.awaitAll() }
        results.firstOrNull { it is AppResult.Error }?.let { return it }
        return AppResult.Success(results.flatMap { (it as AppResult.Success).data }.distinctBy { it.id })
    }

    override suspend fun getMovieDetail(id: String): AppResult<MediaItem> {
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val key = "item:${conn.serverId}:$id"
        itemCache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let {
            return AppResult.Success(it.value)
        }
        val res = mediaApi.fetchMetadataDetail(conn.baseUrl, conn.serverId, id, conn.clientId, conn.token)
        if (res is AppResult.Success) {
            itemCache[key] = CacheEntry(res.data, System.currentTimeMillis() + 120_000L)
        }
        return res
    }

    override suspend fun getSeriesDetail(id: String): AppResult<SeriesDetail> {
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val key = "series:${conn.serverId}:$id"
        seriesCache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let {
            return AppResult.Success(it.value)
        }
        val res = mediaApi.fetchSeriesDetail(conn.baseUrl, conn.serverId, id, conn.clientId, conn.token)
        if (res is AppResult.Success) {
            seriesCache[key] = CacheEntry(res.data, System.currentTimeMillis() + 120_000L)
        }
        return res
    }

    override suspend fun getPinnedVideoSectionIds(): AppResult<Set<String>> {
        val allLibraries = authRepository.sessionState.value.libraries
        if (allLibraries.isEmpty()) {
            return AppResult.Error(AppError.Unknown(AppText.pick("Mediathekenliste der Sitzung noch nicht geladen.", "Library list of the session not loaded yet.")))
        }
        return AppResult.Success(
            RecentlyAddedPolicy.filterEligibleVideoLibraries(allLibraries, settingsRepository.unpinnedLibraryIds.first())
                .map { it.id.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        )
    }

    override suspend fun searchLocal(query: String): AppResult<List<MediaItem>> {
        if (query.isBlank()) return AppResult.Success(emptyList())
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        return mediaApi.searchMedia(conn.baseUrl, conn.serverId, query, conn.clientId, conn.token)
    }

    override suspend fun getSimilarPlexMedia(ratingKey: String, mediaType: MediaType): AppResult<List<MediaItem>> {
        if (ratingKey.isBlank()) return AppResult.Success(emptyList())
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val key = "similar:${conn.serverId}:$ratingKey"
        cachedList(key)?.let { return AppResult.Success(it) }
        val res = mediaApi.fetchSimilarMedia(conn.baseUrl, conn.serverId, ratingKey, conn.clientId, conn.token)
        if (res is AppResult.Success) {
            putListCache(key, res.data.filter { it.type == mediaType }, ttlMs = 120_000L)
        }
        return res
    }

    override suspend fun getExtras(ratingKey: String): AppResult<List<PlexExtra>> {
        if (ratingKey.isBlank()) return AppResult.Success(emptyList())
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val key = "extras:${conn.serverId}:$ratingKey"
        extrasCache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let {
            return AppResult.Success(it.value)
        }
        val res = mediaApi.fetchExtras(conn.baseUrl, ratingKey, conn.clientId, conn.token)
        if (res is AppResult.Success) {
            val ttl = if (res.data.isEmpty()) 30_000L else 120_000L
            extrasCache[key] = CacheEntry(res.data, System.currentTimeMillis() + ttl)
        }
        return res
    }

    override suspend fun getLibraryCollections(sectionId: String): AppResult<List<PlexCollection>> {
        if (sectionId.isBlank()) return AppResult.Success(emptyList())
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val key = "cols:${conn.serverId}:$sectionId"
        collectionsCache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let {
            return AppResult.Success(it.value)
        }
        val res = mediaApi.fetchSectionCollections(
            serverBaseUrl = conn.baseUrl,
            serverId = conn.serverId,
            sectionId = sectionId,
            clientIdentifier = conn.clientId,
            serverToken = conn.token
        )
        if (res is AppResult.Success) {
            collectionsCache[key] = CacheEntry(res.data, System.currentTimeMillis() + 90_000L)
        }
        return res
    }

    override suspend fun getCollectionItems(collectionId: String): AppResult<List<MediaItem>> {
        if (collectionId.isBlank()) return AppResult.Success(emptyList())
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val key = "col_items:${conn.serverId}:$collectionId"
        cachedList(key)?.let { return AppResult.Success(it) }
        val res = mediaApi.fetchCollectionItems(
            serverBaseUrl = conn.baseUrl,
            serverId = conn.serverId,
            collectionId = collectionId,
            clientIdentifier = conn.clientId,
            serverToken = conn.token
        )
        if (res is AppResult.Success) {
            putListCache(key, res.data, ttlMs = 90_000L)
        }
        return res
    }

    override fun getCachedClearLogo(ratingKey: String, preferredLanguage: String): String? =
        (getCachedClearLogoState(ratingKey, preferredLanguage) as? TitleLogoState.Available)?.url

    override fun getCachedClearLogoState(ratingKey: String, preferredLanguage: String): TitleLogoState? {
        val cleanKey = ratingKey.trim()
        if (cleanKey.isEmpty()) return TitleLogoState.Unavailable
        val server = authRepository.sessionState.value.activeServer ?: return null
        val signature = currentConnectionSignature(server)
        if (lastServerSignature != null && lastServerSignature != signature) {
            return null
        }
        val normLang = preferredLanguage.trim().lowercase().ifBlank { "de" }
        val cacheKey = "logo:${server.machineIdentifier}:$cleanKey:$normLang"
        val entry = logoCache[cacheKey]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }
            ?: return null
        val url = entry.value?.trim()?.takeIf { it.isNotEmpty() }
        return if (url != null) TitleLogoState.Available(url) else TitleLogoState.Unavailable
    }

    override suspend fun resolveClearLogo(ratingKey: String, preferredLanguage: String): AppResult<String?> {
        val cleanKey = ratingKey.trim()
        if (cleanKey.isEmpty()) return AppResult.Success(null)
        val conn = when (val c = resolveConnection()) {
            is AppResult.Success -> c.data
            is AppResult.Error -> return c
        }
        val normLang = preferredLanguage.trim().lowercase().ifBlank { "de" }
        val cacheKey = "logo:${conn.serverId}:$cleanKey:$normLang"
        val now = System.currentTimeMillis()
        logoCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { cached ->
            return AppResult.Success(cached.value)
        }
        return when (val res = mediaApi.fetchClearLogoCandidates(conn.baseUrl, cleanKey, conn.clientId, conn.token)) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val selected = LogoSelector.selectBest(res.data, normLang)
                val ttl = if (selected != null) LOGO_POSITIVE_TTL_MS else LOGO_NEGATIVE_TTL_MS
                logoCache[cacheKey] = CacheEntry(selected, now + ttl)
                AppResult.Success(selected)
            }
        }
    }

    override fun clearCache() {
        listCache.clear()
        recentlyAddedPageCache.clear()
        itemCache.clear()
        seriesCache.clear()
        extrasCache.clear()
        collectionsCache.clear()
        logoCache.clear()
        _continueWatchingKeys.value = emptySet()
        artworkAuthProvider.clear()
        _progressVersion.value = _progressVersion.value + 1L
    }

    companion object {
        internal const val RECENTLY_ADDED_TTL_MS = 60L * 1000L // 60 Sek.
        internal const val LOGO_POSITIVE_TTL_MS = 30L * 60L * 1000L // 30 Min
        internal const val LOGO_NEGATIVE_TTL_MS = 10L * 60L * 1000L // 10 Min
    }

    /**
     * Invalidiert nach dem Beenden einer Wiedergabe gezielt nur den Fortschritts-Cache
     * (betroffenes Item, Serien-Details und "Weiterschauen"), ohne komplette Bibliotheken neu zu laden.
     */
    fun invalidateProgressCaches(ratingKey: String) {
        val itemSuffix = ":$ratingKey"
        itemCache.keys.removeIf { it.endsWith(itemSuffix) }
        seriesCache.clear()
        recentlyAddedPageCache.clear()
        listCache.keys.removeIf { it.startsWith("cw:") || it.startsWith("sec:") || it.startsWith("recent:") || it.startsWith("col_items:") }
        _progressVersion.value = _progressVersion.value + 1L
    }

    /**
     * Vollständige Cache-Invalidierung nach expliziten Status- oder Continue-Watching-Aktionen (UX-009):
     * - itemCache (betroffenes Element und ggf. Eltern-Serie)
     * - seriesCache (inkl. SERIES-001-Staffelstatus)
     * - listCache: cw:*, sec:*, recent:*, col_items:*
     * - progressVersion-Increment (triggert Home, Detail, Bibliothek & PersonalRecommendations)
     */
    fun invalidateAfterMediaStatusMutation(ratingKey: String, parentSeriesRatingKey: String? = null) {
        val itemSuffix = ":$ratingKey"
        val parentSuffix = parentSeriesRatingKey?.trim()?.takeIf { it.isNotEmpty() }?.let { ":$it" }
        itemCache.keys.removeIf { key ->
            key.endsWith(itemSuffix) || (parentSuffix != null && key.endsWith(parentSuffix))
        }
        seriesCache.clear()
        recentlyAddedPageCache.clear()
        listCache.keys.removeIf { key ->
            key.startsWith("cw:") ||
                key.startsWith("sec:") ||
                key.startsWith("recent:") ||
                key.startsWith("col_items:")
        }
        _progressVersion.value = _progressVersion.value + 1L
    }

    private fun cachedList(key: String): List<MediaItem>? =
        listCache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.value

    private fun putListCache(key: String, value: List<MediaItem>, ttlMs: Long) {
        listCache[key] = CacheEntry(value, System.currentTimeMillis() + ttlMs)
    }
}
