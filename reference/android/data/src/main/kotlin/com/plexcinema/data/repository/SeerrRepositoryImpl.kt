package com.plexcinema.data.repository

import com.plexcinema.data.network.NetworkPolicyInterceptor
import com.plexcinema.core.common.AppText
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.SourceNotConnectedException
import com.plexcinema.domain.model.ActorProfile
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.SeerrConnectionSnapshot
import com.plexcinema.domain.model.SeerrConnectionStatus
import com.plexcinema.domain.model.SeerrSessionProblem
import com.plexcinema.integrations.seerr.SeerrAccessDeniedException
import com.plexcinema.domain.model.SeerrDetailRules
import com.plexcinema.domain.model.SeerrMediaDetail
import com.plexcinema.domain.model.SeerrRequest
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.repository.SecretStorage
import com.plexcinema.domain.usecase.LogoSelector
import com.plexcinema.integrations.seerr.SeerrApi
import com.plexcinema.integrations.seerr.SeerrMediaDetailDto
import com.plexcinema.integrations.seerr.SeerrPersonDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val Context.seerrDataStore by preferencesDataStore(name = "plex_cinema_seerr")

internal interface SeerrEndpointStore {
    suspend fun getEndpoint(): String?
    suspend fun isInitialized(): Boolean
    suspend fun setEndpoint(endpoint: String?)
}

private class DataStoreSeerrEndpointStore(private val context: Context) : SeerrEndpointStore {
    private val endpointKey = stringPreferencesKey("seerr_endpoint")
    private val initializedKey = booleanPreferencesKey("seerr_endpoint_initialized")

    override suspend fun getEndpoint(): String? = context.seerrDataStore.data.map { it[endpointKey] }.first()
    override suspend fun isInitialized(): Boolean = context.seerrDataStore.data.map { it[initializedKey] ?: false }.first()
    override suspend fun setEndpoint(endpoint: String?) {
        context.seerrDataStore.edit { prefs ->
            prefs[initializedKey] = true
            if (endpoint == null) prefs.remove(endpointKey) else prefs[endpointKey] = endpoint
        }
    }
}

@Singleton
class SeerrRepositoryImpl internal constructor(
    private val endpointStore: SeerrEndpointStore,
    private val api: SeerrApi,
    private val secrets: SecretStorage,
    private val logger: AppLogger,
    autoInitialize: Boolean,
    private val enabled: kotlinx.coroutines.flow.Flow<Boolean> = kotlinx.coroutines.flow.flowOf(true)
) : SeerrRepository {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        api: SeerrApi,
        secrets: SecretStorage,
        logger: AppLogger,
        settingsRepository: com.plexcinema.domain.repository.SettingsRepository
    ) : this(DataStoreSeerrEndpointStore(context), api, secrets, logger, autoInitialize = true, enabled = settingsRepository.seerrEnabled)

    /** Seerr switched off in setup or settings (spec 07 §6.5): no endpoint, so no request leaves the app. */
    @Volatile
    private var enabledNow = true

    private val sessionKey = "seerr_connect_sid"
    private val _connection = MutableStateFlow(SeerrConnectionSnapshot())
    override val connection: StateFlow<SeerrConnectionSnapshot> = _connection.asStateFlow()

    init {
        if (autoInitialize) {
            CoroutineScope(Dispatchers.IO).launch {
                enabled.distinctUntilChanged().collect { on ->
                    enabledNow = on
                    if (on) initialize() else _connection.value = SeerrConnectionSnapshot()
                }
            }
        }
    }

    internal suspend fun initialize() {
        val saved = configuredEndpoint()
        val hasSession = saved != null && secrets.hasKey(sessionKey)
        // A stored session is being checked: CONNECTING, so Discover does not flash its sign-in card.
        _connection.value = if (saved == null) SeerrConnectionSnapshot()
        else SeerrConnectionSnapshot(endpoint = saved, status = if (hasSession) SeerrConnectionStatus.CONNECTING else SeerrConnectionStatus.DISCONNECTED)
        if (hasSession) restoreSession()
    }

    override suspend fun configureEndpoint(endpoint: String?): AppResult<SeerrConnectionSnapshot> {
        val normalized = endpoint?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
        if (normalized != null) endpointProblem(normalized)?.let { return AppResult.Error(AppError.Network(it)) }
        endpointStore.setEndpoint(normalized)
        secrets.clearSecret(sessionKey)
        _connection.value = if (normalized == null) SeerrConnectionSnapshot()
        else SeerrConnectionSnapshot(normalized, SeerrConnectionStatus.DISCONNECTED)
        return AppResult.Success(_connection.value)
    }

    override suspend fun testEndpoint(endpoint: String): AppResult<com.plexcinema.domain.model.SeerrTestResult> {
        val normalized = endpoint.trim().trimEnd('/')
        endpointProblem(normalized)?.let { return AppResult.Error(AppError.Network(it)) }
        val version = when (val status = api.status(normalized)) {
            is AppResult.Error -> return AppResult.Error(status.error)
            is AppResult.Success -> status.data.version
        }
        // The stored session only counts for the address it was made with.
        val cookie = if (normalized == configuredEndpoint()?.trimEnd('/')) sessionOrError() else null
        val username = cookie?.let { (api.currentUser(normalized, it) as? AppResult.Success)?.data }
        return AppResult.Success(com.plexcinema.domain.model.SeerrTestResult(version, username))
    }

    /** Why [value] cannot be used, or null. Cleartext only for the hosts ADR-005 allows. */
    private fun endpointProblem(value: String): String? {
        val url = value.toHttpUrlOrNull()
            ?: return AppText.pick("Das ist keine gültige Adresse.", "That isn’t a valid address.")
        if (!isSupportedEndpoint(value)) {
            return AppText.pick(
                "Unverschlüsselt (http://) geht nur im Heimnetz. Bitte https:// verwenden.",
                "Unencrypted (http://) only works on the home network. Please use https://."
            ).takeIf { url.scheme == "http" } ?: AppText.pick("Das ist keine gültige Adresse.", "That isn’t a valid address.")
        }
        return null
    }

    override suspend fun testConnection(): AppResult<SeerrConnectionSnapshot> {
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        return when (val result = api.status(endpoint)) {
            is AppResult.Error -> { _connection.value = _connection.value.copy(status = SeerrConnectionStatus.ERROR, detail = result.error.message); result }
            is AppResult.Success -> {
                _connection.value = _connection.value.copy(status = if (secrets.hasKey(sessionKey)) SeerrConnectionStatus.CONNECTED else SeerrConnectionStatus.DISCONNECTED, serverVersion = result.data.version, detail = null)
                AppResult.Success(_connection.value)
            }
        }
    }

    override suspend fun connectWithPlex(): AppResult<SeerrConnectionSnapshot> {
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        // Joe 2026-12-08: the Plex token of the app's own Plex sign-in; the user never types a password or token.
        val plexToken = secrets.getSecret(PlexAuthRepositoryImpl.SECRET_ACTIVE_USER_TOKEN)
            ?: secrets.getSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN)
            ?: run {
                val error = AppError.Auth(AppText.pick("Bitte zuerst mit Plex verbinden.", "Please connect to Plex first."))
                _connection.value = _connection.value.copy(status = SeerrConnectionStatus.ERROR, detail = error.message, problem = SeerrSessionProblem.SIGN_IN_FAILED)
                return AppResult.Error(error)
            }
        _connection.value = _connection.value.copy(status = SeerrConnectionStatus.CONNECTING, detail = null, problem = null)
        return when (val auth = api.authenticatePlex(endpoint, plexToken)) {
            is AppResult.Error -> {
                _connection.value = _connection.value.copy(status = SeerrConnectionStatus.ERROR, detail = auth.error.message, problem = signInProblem(auth.error))
                auth
            }
            is AppResult.Success -> {
                secrets.putSecret(sessionKey, auth.data.sessionCookie)
                val status = (api.status(endpoint) as? AppResult.Success)?.data?.version
                _connection.value = SeerrConnectionSnapshot(endpoint, SeerrConnectionStatus.CONNECTED, auth.data.username, status)
                logger.i("SEERR", "Plex-SSO-Sitzung hergestellt.")
                AppResult.Success(_connection.value)
            }
        }
    }

    /** Sign-out: ends the session on Seerr (logout route), then always clears it locally. */
    override suspend fun disconnect(): AppResult<Unit> {
        val endpoint = configuredEndpoint()
        val cookie = sessionOrError()
        if (endpoint != null && cookie != null) {
            (api.logout(endpoint, cookie) as? AppResult.Error)?.let { logger.w("SEERR", "Seerr-Abmeldung am Server fehlgeschlagen; lokale Sitzung gelöscht.") }
        }
        clearSession(problem = null)
        return AppResult.Success(Unit)
    }

    /** Seerr answered 401: the session is gone on the server; only the local copy is removed. */
    private suspend fun expireSession() = clearSession(problem = SeerrSessionProblem.SESSION_EXPIRED)

    private suspend fun clearSession(problem: SeerrSessionProblem?) {
        secrets.clearSecret(sessionKey)
        invalidateDiscoverCache()
        _connection.value = _connection.value.copy(
            status = if (_connection.value.endpoint.isBlank()) SeerrConnectionStatus.NOT_CONFIGURED else SeerrConnectionStatus.DISCONNECTED,
            username = null,
            detail = null,
            problem = problem
        )
    }

    private fun signInProblem(error: AppError): SeerrSessionProblem = when {
        error is AppError.Network || error is AppError.CleartextBlocked -> SeerrSessionProblem.UNREACHABLE
        error is AppError.Unknown && error.cause is SeerrAccessDeniedException -> SeerrSessionProblem.NO_PERMISSION
        else -> SeerrSessionProblem.SIGN_IN_FAILED
    }

    override suspend fun onActiveUserChanged(isSignedIn: Boolean) {
        secrets.clearSecret(sessionKey)
        invalidateDiscoverCache()
        if (!enabledNow) {
            _connection.value = SeerrConnectionSnapshot()
            return
        }
        val endpoint = _connection.value.endpoint.ifBlank { configuredEndpoint().orEmpty() }
        if (endpoint.isBlank()) {
            _connection.value = SeerrConnectionSnapshot()
            return
        }
        _connection.value = SeerrConnectionSnapshot(
            endpoint = endpoint,
            status = SeerrConnectionStatus.DISCONNECTED
        )
        if (isSignedIn) {
            // Versuche Plex-SSO im Kontext des neuen Home-Benutzers; bei Fehlschlag sauber getrennt bleiben.
            connectWithPlex()
        }
    }

    override suspend fun searchDiscovery(query: String): AppResult<List<MediaItem>> {
        if (query.isBlank()) return AppResult.Success(emptyList())
        // R2/F-03: without endpoint or session Requests was not asked: „not connected“, never „no hits“.
        val endpoint = endpointOrError() ?: return notConnected()
        val cookie = sessionOrError() ?: return notConnected()
        return when (val result = api.search(endpoint, cookie, query)) {
            is AppResult.Error -> {
                // F-14: a rejected (400) or failed search is logged; the query text is not.
                logger.w("SEERR", "Requests-Suche fehlgeschlagen: ${result.error.message}")
                handleAuthFailure(result)
            }
            is AppResult.Success -> AppResult.Success(result.data.map { raw -> raw.toMedia() })
        }
    }

    override suspend fun getTvSeasons(tmdbId: Long): AppResult<List<com.plexcinema.domain.model.SeerrTvSeason>> {
        if (tmdbId <= 0L) {
            return AppResult.Error(AppError.Unknown(AppText.pick("Ungültige oder fehlende TMDB-ID.", "Invalid or missing TMDB ID.")))
        }
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        val cookie = sessionOrError() ?: return AppResult.Error(AppError.Auth(AppText.pick("Bitte mit Plex bei Seerr verbinden.", "Please connect to Seerr with Plex.")))
        return when (val res = detailDto(endpoint, cookie, "tv", tmdbId)) {
            is AppResult.Error -> handleAuthFailure(res)
            is AppResult.Success -> AppResult.Success(
                res.data.seasons.map { raw ->
                    com.plexcinema.domain.model.SeerrTvSeason(
                        seasonNumber = raw.seasonNumber,
                        name = raw.name,
                        episodeCount = raw.episodeCount,
                        status = AvailabilityStatus.fromSeerrCode(raw.statusCode),
                        airDate = raw.airDate
                    )
                }
            )
        }
    }

    override suspend fun requestMedia(tmdbId: Long, mediaType: MediaType, is4k: Boolean): AppResult<AvailabilityStatus> {
        if (tmdbId <= 0L) {
            return AppResult.Error(AppError.Unknown(AppText.pick("Ungültige oder fehlende TMDB-ID.", "Invalid or missing TMDB ID.")))
        }
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        val cookie = sessionOrError() ?: return AppResult.Error(AppError.Auth(AppText.pick("Bitte mit Plex bei Seerr verbinden.", "Please connect to Seerr with Plex.")))
        return when (
            val request = api.createRequest(
                endpoint = endpoint,
                sessionCookie = cookie,
                tmdbId = tmdbId,
                mediaType = if (mediaType == MediaType.MOVIE) "movie" else "tv",
                is4k = is4k
            )
        ) {
            is AppResult.Error -> handleAuthFailure(request)
            is AppResult.Success -> requestSent(mediaType, tmdbId, request.data)
        }
    }

    override suspend fun requestTvSeasons(
        tmdbId: Long,
        seasons: List<Int>,
        is4k: Boolean
    ): AppResult<AvailabilityStatus> {
        if (tmdbId <= 0L) {
            return AppResult.Error(AppError.Unknown(AppText.pick("Ungültige oder fehlende TMDB-ID.", "Invalid or missing TMDB ID.")))
        }
        if (seasons.isEmpty() || seasons.any { it < 0 }) {
            return AppResult.Error(AppError.Unknown(AppText.pick("Bitte mindestens eine gültige Staffel auswählen.", "Please select at least one valid season.")))
        }
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        val cookie = sessionOrError() ?: return AppResult.Error(AppError.Auth(AppText.pick("Bitte mit Plex bei Seerr verbinden.", "Please connect to Seerr with Plex.")))
        return when (
            val request = api.createRequest(
                endpoint = endpoint,
                sessionCookie = cookie,
                tmdbId = tmdbId,
                mediaType = "tv",
                is4k = is4k,
                seasons = seasons.distinct().sorted()
            )
        ) {
            is AppResult.Error -> handleAuthFailure(request)
            is AppResult.Success -> requestSent(MediaType.SERIES, tmdbId, request.data)
        }
    }

    private val _sentRequests = MutableStateFlow<Map<Pair<MediaType, Long>, AvailabilityStatus>>(emptyMap())
    override val sentRequests = _sentRequests.asStateFlow()

    private fun requestSent(mediaType: MediaType, tmdbId: Long, statusCode: Int): AppResult<AvailabilityStatus> {
        invalidateDiscoverCache()
        val status = AvailabilityStatus.fromSeerrCode(statusCode)
        _sentRequests.update { it + ((mediaType to tmdbId) to status) }
        return AppResult.Success(status)
    }

    private val discoverCacheTtlMs = 60_000L
    private var trendingCache: Pair<Long, List<MediaItem>>? = null
    private var popularMoviesCache: Pair<Long, List<MediaItem>>? = null
    private var popularSeriesCache: Pair<Long, List<MediaItem>>? = null
    private var requestsCache: Pair<Long, List<SeerrRequest>>? = null
    private val similarCache = mutableMapOf<String, Pair<Long, List<MediaItem>>>()
    private val castCache = mutableMapOf<String, Pair<Long, List<CastMember>>>()
    private val detailCacheTtlMs = 30_000L
    private val detailCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, SeerrMediaDetailDto>>()
    private val detailInFlight = mutableMapOf<String, Deferred<AppResult<SeerrMediaDetailDto>>>()
    private val detailLock = Mutex()
    private val detailScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val personCache = mutableMapOf<Pair<Long, String>, Pair<Long, ActorProfile>>()
    private val logoCache = mutableMapOf<String, Pair<Long, String?>>()
    private val personCreditsCache = mutableMapOf<Long, Pair<Long, List<MediaItem>>>()

    private fun invalidateDiscoverCache() {
        trendingCache = null
        popularMoviesCache = null
        popularSeriesCache = null
        requestsCache = null
        similarCache.clear()
        castCache.clear()
        detailCache.clear()
        personCache.clear()
        logoCache.clear()
        personCreditsCache.clear()
    }

    override suspend fun getDiscoverTrending(): AppResult<List<MediaItem>> =
        fetchDiscoverList(
            cached = trendingCache,
            onCache = { trendingCache = it },
            call = { endpoint, cookie -> api.discoverTrending(endpoint, cookie) }
        )

    override suspend fun getDiscoverPopularMovies(): AppResult<List<MediaItem>> =
        fetchDiscoverList(
            cached = popularMoviesCache,
            onCache = { popularMoviesCache = it },
            call = { endpoint, cookie -> api.discoverMovies(endpoint, cookie) }
        )

    override suspend fun getDiscoverPopularSeries(): AppResult<List<MediaItem>> =
        fetchDiscoverList(
            cached = popularSeriesCache,
            onCache = { popularSeriesCache = it },
            call = { endpoint, cookie -> api.discoverTv(endpoint, cookie) }
        )

    private suspend fun fetchDiscoverList(
        cached: Pair<Long, List<MediaItem>>?,
        onCache: (Pair<Long, List<MediaItem>>) -> Unit,
        call: suspend (String, String) -> AppResult<List<com.plexcinema.integrations.seerr.SeerrSearchMedia>>
    ): AppResult<List<MediaItem>> {
        val now = System.currentTimeMillis()
        if (cached != null && (now - cached.first) < discoverCacheTtlMs) {
            return AppResult.Success(cached.second)
        }
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        val cookie = sessionOrError() ?: return AppResult.Error(AppError.Auth(AppText.pick("Seerr nicht verbunden.", "Seerr not connected.")))
        return when (val result = call(endpoint, cookie)) {
            is AppResult.Error -> handleAuthFailure(result)
            is AppResult.Success -> {
                val mapped = result.data.map { it.toMedia() }
                onCache(now to mapped)
                AppResult.Success(mapped)
            }
        }
    }

    override suspend fun getRequests(): AppResult<List<SeerrRequest>> {
        val now = System.currentTimeMillis()
        val cached = requestsCache
        if (cached != null && (now - cached.first) < discoverCacheTtlMs) {
            return AppResult.Success(cached.second)
        }
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        val cookie = sessionOrError() ?: return AppResult.Error(AppError.Auth(AppText.pick("Seerr nicht verbunden.", "Seerr not connected.")))
        return when (val result = api.listRequests(endpoint, cookie)) {
            is AppResult.Error -> handleAuthFailure(result)
            is AppResult.Success -> {
                // C-2: the complete list; title lookups for incomplete entries run at most 4 at a time (no N+1 spike).
                val rawList = result.data
                val lookups = Semaphore(REQUEST_DETAIL_CONCURRENCY)
                val enriched = coroutineScope {
                    rawList.map { raw ->
                        async {
                            val rawTmdbId = raw.tmdbId
                            val summary = if ((raw.title.isNullOrBlank() || raw.posterPath.isNullOrBlank()) && rawTmdbId != null) {
                                lookups.withPermit { (detailDto(endpoint, cookie, raw.mediaType, rawTmdbId) as? AppResult.Success)?.data?.summary }
                            } else {
                                null
                            }
                            val resolvedTitle = raw.title?.takeIf { it.isNotBlank() }
                                ?: summary?.title
                                ?: raw.tmdbId?.let { "TMDB #$it" }
                                ?: "Anfrage #${raw.requestId}"
                            val resolvedPoster = resolveTmdbImageUrl(raw.posterPath ?: summary?.posterPath, size = "w500")
                            val resolvedStatus = requestStatusOf(raw.requestStatusCode, raw.mediaStatusCode)
                            SeerrRequest(
                                requestId = raw.requestId,
                                mediaTitle = resolvedTitle,
                                mediaType = if (raw.mediaType == "movie") MediaType.MOVIE else MediaType.SERIES,
                                status = resolvedStatus,
                                is4k = raw.is4k,
                                requestedBy = raw.requestedBy,
                                tmdbId = raw.tmdbId,
                                posterUrl = resolvedPoster
                            )
                        }
                    }.awaitAll()
                }
                requestsCache = now to enriched
                AppResult.Success(enriched)
            }
        }
    }

    override suspend fun getSimilarMedia(tmdbId: Long, mediaType: MediaType): AppResult<List<MediaItem>> {
        val typeSeg = if (mediaType == MediaType.MOVIE) "movie" else "tv"
        val cacheKey = "$typeSeg:$tmdbId"
        val now = System.currentTimeMillis()
        similarCache[cacheKey]?.takeIf { (now - it.first) < discoverCacheTtlMs }?.let {
            return AppResult.Success(it.second)
        }
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        val cookie = sessionOrError() ?: return AppResult.Error(AppError.Auth(AppText.pick("Seerr nicht verbunden.", "Seerr not connected.")))
        return when (val result = api.similarMedia(endpoint, cookie, typeSeg, tmdbId)) {
            is AppResult.Error -> handleAuthFailure(result)
            is AppResult.Success -> {
                val mapped = result.data.map { it.toMedia() }
                similarCache[cacheKey] = now to mapped
                AppResult.Success(mapped)
            }
        }
    }

    override suspend fun getMediaCast(tmdbId: Long, mediaType: MediaType): AppResult<List<CastMember>> {
        val typeSeg = if (mediaType == MediaType.MOVIE) "movie" else "tv"
        val cacheKey = "$typeSeg:$tmdbId"
        val now = System.currentTimeMillis()
        castCache[cacheKey]?.takeIf { (now - it.first) < discoverCacheTtlMs }?.let {
            return AppResult.Success(it.second)
        }
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        val cookie = sessionOrError() ?: return AppResult.Error(AppError.Auth(AppText.pick("Seerr nicht verbunden.", "Seerr not connected.")))
        return when (val result = detailDto(endpoint, cookie, typeSeg, tmdbId)) {
            is AppResult.Error -> handleAuthFailure(result)
            is AppResult.Success -> {
                val mapped = result.data.cast.map { dto ->
                    CastMember(
                        name = dto.name,
                        character = dto.character,
                        profileUrl = resolveTmdbImageUrl(dto.profilePath, size = "w185"),
                        tmdbPersonId = dto.tmdbPersonId
                    )
                }
                castCache[cacheKey] = now to mapped
                AppResult.Success(mapped)
            }
        }
    }

    override suspend fun getPersonDetail(tmdbPersonId: Long, language: String): AppResult<ActorProfile> {
        val now = System.currentTimeMillis()
        val requestedLang = language.trim().lowercase().ifBlank { "de" }
        val cacheKey = tmdbPersonId to requestedLang
        val cachedEntry = personCache[cacheKey]?.takeIf { (now - it.first) < discoverCacheTtlMs }?.second
        if (cachedEntry != null && (!cachedEntry.biography.isNullOrBlank() || requestedLang == "en")) {
            return AppResult.Success(cachedEntry)
        }

        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        val cookie = sessionOrError() ?: return AppResult.Error(AppError.Auth(AppText.pick("Seerr nicht verbunden.", "Seerr not connected.")))

        val primaryResult = api.personDetail(endpoint, cookie, tmdbPersonId, requestedLang)
        if (primaryResult is AppResult.Error && primaryResult.error is AppError.Auth) {
            return handleAuthFailure(primaryResult)
        }
        val primaryProfile = (primaryResult as? AppResult.Success)?.data?.toActorProfile()
        if (primaryProfile != null && !primaryProfile.biography.isNullOrBlank()) {
            personCache[cacheKey] = now to primaryProfile
            return AppResult.Success(primaryProfile)
        }

        if (requestedLang != "en") {
            val enKey = tmdbPersonId to "en"
            val cachedEn = personCache[enKey]?.takeIf { (now - it.first) < discoverCacheTtlMs }?.second
            val enProfile: ActorProfile?
            val enResult: AppResult<ActorProfile>?
            if (cachedEn != null) {
                enProfile = cachedEn
                enResult = AppResult.Success(cachedEn)
            } else {
                val rawEn = api.personDetail(endpoint, cookie, tmdbPersonId, "en")
                if (rawEn is AppResult.Error && rawEn.error is AppError.Auth) {
                    return handleAuthFailure(rawEn)
                }
                enProfile = (rawEn as? AppResult.Success)?.data?.toActorProfile()
                enResult = when (rawEn) {
                    is AppResult.Success -> AppResult.Success(enProfile!!)
                    is AppResult.Error -> rawEn
                }
            }

            if (enProfile != null) {
                personCache[enKey] = now to enProfile
                val merged = if (primaryProfile != null) {
                    primaryProfile.copy(
                        biography = primaryProfile.biography?.takeIf { it.isNotBlank() }
                            ?: enProfile.biography?.takeIf { it.isNotBlank() }
                    )
                } else {
                    enProfile
                }
                personCache[cacheKey] = now to merged
                return AppResult.Success(merged)
            }

            // English fallback failed with non-auth error: return primary profile if available,
            // but do NOT cache an incomplete profile so a subsequent request can retry fallback.
            if (primaryProfile != null) {
                return AppResult.Success(primaryProfile)
            }
            return enResult ?: primaryResult as AppResult.Error
        }

        if (primaryProfile != null) {
            personCache[cacheKey] = now to primaryProfile
            return AppResult.Success(primaryProfile)
        }
        return primaryResult as AppResult.Error
    }

    private fun SeerrPersonDto.toActorProfile() = ActorProfile(
        name = name,
        tmdbPersonId = tmdbPersonId,
        profileUrl = resolveTmdbImageUrl(profilePath, size = "w500"),
        biography = biography?.takeIf { it.isNotBlank() },
        birthday = birthday?.takeIf { it.isNotBlank() },
        placeOfBirth = placeOfBirth?.takeIf { it.isNotBlank() }
    )

    override suspend fun getPersonCredits(tmdbPersonId: Long): AppResult<List<MediaItem>> {
        val now = System.currentTimeMillis()
        personCreditsCache[tmdbPersonId]?.takeIf { (now - it.first) < discoverCacheTtlMs }?.let {
            return AppResult.Success(it.second)
        }
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        val cookie = sessionOrError() ?: return AppResult.Error(AppError.Auth(AppText.pick("Seerr nicht verbunden.", "Seerr not connected.")))
        return when (val result = api.personCredits(endpoint, cookie, tmdbPersonId)) {
            is AppResult.Error -> handleAuthFailure(result)
            is AppResult.Success -> {
                val mapped = result.data.map { it.toMedia() }
                personCreditsCache[tmdbPersonId] = now to mapped
                AppResult.Success(mapped)
            }
        }
    }

    private suspend fun restoreSession() {
        val endpoint = endpointOrError() ?: return
        val cookie = sessionOrError() ?: return
        when (val me = api.currentUser(endpoint, cookie)) {
            is AppResult.Success -> _connection.value = _connection.value.copy(status = SeerrConnectionStatus.CONNECTED, username = me.data, problem = null)
            // R1: Nur 401 (Auth) trennt. Netz-, 5xx-, 403- und Lesefehler behalten das Cookie (Status ERROR).
            is AppResult.Error ->
                if (me.error is AppError.Auth) expireSession()
                else _connection.value = _connection.value.copy(
                    status = SeerrConnectionStatus.ERROR,
                    detail = AppText.pick("Seerr vorübergehend nicht erreichbar.", "Seerr temporarily unreachable."),
                    problem = SeerrSessionProblem.UNREACHABLE
                )
        }
    }

    override fun getCachedMediaLogo(tmdbId: Long, mediaType: MediaType): String? {
        val typeSeg = if (mediaType == MediaType.MOVIE) "movie" else "tv"
        val now = System.currentTimeMillis()
        return logoCache.entries
            .firstOrNull { (k, v) -> k.startsWith("$typeSeg:$tmdbId:") && (now - v.first) < discoverCacheTtlMs && !v.second.isNullOrBlank() }
            ?.value?.second
    }

    override suspend fun getMediaLogo(
        tmdbId: Long,
        mediaType: MediaType,
        preferredLanguage: String
    ): AppResult<String?> {
        val typeSeg = if (mediaType == MediaType.MOVIE) "movie" else "tv"
        val normLang = preferredLanguage.trim().lowercase().ifBlank { "de" }
        val cacheKey = "$typeSeg:$tmdbId:$normLang"
        val now = System.currentTimeMillis()
        logoCache[cacheKey]?.takeIf { (now - it.first) < discoverCacheTtlMs }?.let {
            return AppResult.Success(it.second)
        }
        val endpoint = endpointOrError() ?: return AppResult.Success(null)
        val cookie = sessionOrError() ?: return AppResult.Success(null)
        return when (val result = detailDto(endpoint, cookie, typeSeg, tmdbId)) {
            is AppResult.Error -> {
                if (result.error is AppError.Auth) handleAuthFailure(result)
                else AppResult.Success(null)
            }
            is AppResult.Success -> {
                val best = LogoSelector.selectBest(result.data.logos, normLang)
                logoCache[cacheKey] = now to best
                AppResult.Success(best)
            }
        }
    }

    override suspend fun getMediaDetail(tmdbId: Long, mediaType: MediaType): AppResult<SeerrMediaDetail> {
        val endpoint = endpointOrError() ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein Seerr-Server konfiguriert.", "No Seerr server configured.")))
        val cookie = sessionOrError() ?: return AppResult.Error(AppError.Auth(AppText.pick("Seerr nicht verbunden.", "Seerr not connected.")))
        val typeSeg = if (mediaType == MediaType.MOVIE) "movie" else "tv"
        return when (val res = detailDto(endpoint, cookie, typeSeg, tmdbId)) {
            is AppResult.Error -> handleAuthFailure(res)
            is AppResult.Success -> AppResult.Success(res.data.toDomain(tmdbId, mediaType))
        }
    }

    private fun SeerrMediaDetailDto.toDomain(tmdbId: Long, mediaType: MediaType) = SeerrMediaDetail(
        tmdbId = tmdbId,
        type = mediaType,
        title = summary.title,
        posterPath = summary.posterPath,
        genres = genres,
        runtimeMinutes = SeerrDetailRules.runtime(mediaType, runtime),
        rating = SeerrDetailRules.rating(voteAverage, voteCount),
        certification = SeerrDetailRules.certification(certifications),
        status = AvailabilityStatus.fromSeerrCode(mediaStatusCode),
        seasons = seasons.map { raw ->
            com.plexcinema.domain.model.SeerrTvSeason(
                seasonNumber = raw.seasonNumber,
                name = raw.name,
                episodeCount = raw.episodeCount,
                status = AvailabilityStatus.fromSeerrCode(raw.statusCode),
                airDate = raw.airDate
            )
        },
        overview = overview,
        backdropPath = backdropPath,
        year = SeerrDetailRules.year(releaseDate),
    )

    /**
     * One detail request per title (M5 SE1): seasons, cast, logos, request titles and [getMediaDetail] share it.
     * Concurrent callers of a page wait for the same call; results live [detailCacheTtlMs].
     */
    private suspend fun detailDto(endpoint: String, cookie: String, mediaType: String, tmdbId: Long): AppResult<SeerrMediaDetailDto> {
        val typeSeg = if (mediaType == "movie") "movie" else "tv"
        val key = "$typeSeg:$tmdbId"
        val pending = detailLock.withLock {
            detailCache[key]?.takeIf { (System.currentTimeMillis() - it.first) < detailCacheTtlMs }?.let { return AppResult.Success(it.second) }
            detailInFlight.getOrPut(key) { detailScope.async { api.mediaDetail(endpoint, cookie, typeSeg, tmdbId) } }
        }
        val result = pending.await()
        detailLock.withLock {
            if (detailInFlight[key] === pending) detailInFlight.remove(key)
            if (result is AppResult.Success) detailCache[key] = System.currentTimeMillis() to result.data
        }
        return result
    }

    private suspend fun configuredEndpoint(): String? = endpointStore.getEndpoint()
    private suspend fun endpointOrError(): String? = if (!enabledNow) null else configuredEndpoint()?.trimEnd('/')
    private suspend fun sessionOrError(): String? = secrets.getSecret(sessionKey)
    private fun isSupportedEndpoint(value: String): Boolean = runCatching {
        val url = value.toHttpUrlOrNull() ?: return@runCatching false
        url.scheme == "https" || NetworkPolicyInterceptor.isAllowedCleartextHost(url.host)
    }.getOrDefault(false)

    internal companion object RequestStatusMapping {
        /**
         * C-1/F-06: status of one entry in „Meine Anfragen“. Seerr request status 1 = PENDING, 2 = APPROVED,
         * 3 = DECLINED, 4 = FAILED, 5 = COMPLETED. A media status from 2 on (another request, download, Plex) wins.
         * Declined, failed and completed requests are no open request: they show the media status itself,
         * never „Angefragt“.
         */
        fun requestStatusOf(requestStatusCode: Int, mediaStatusCode: Int): AvailabilityStatus = when {
            mediaStatusCode >= 2 -> AvailabilityStatus.fromSeerrCode(mediaStatusCode)
            requestStatusCode == 1 -> AvailabilityStatus.PENDING
            requestStatusCode == 2 -> AvailabilityStatus.PROCESSING
            else -> AvailabilityStatus.fromSeerrCode(mediaStatusCode)
        }
    }

    private fun notConnected(): AppResult.Error =
        AppResult.Error(AppError.Unknown(AppText.pick("Requests ist nicht verbunden.", "Requests is not connected."), SourceNotConnectedException("Requests")))

    private suspend fun <T> handleAuthFailure(result: AppResult.Error): AppResult<T> {
        if (result.error is AppError.Auth) expireSession()
        return AppResult.Error(result.error)
    }

    private fun com.plexcinema.integrations.seerr.SeerrSearchMedia.toMedia() = MediaItem(
        id = "seerr:$tmdbId",
        title = title,
        year = year,
        type = if (mediaType == "movie") MediaType.MOVIE else MediaType.SERIES,
        overview = overview,
        runtimeMinutes = null,
        externalIds = ExternalIds(tmdbId = tmdbId),
        availability = if (hasRequests && availabilityCode == 1) AvailabilityStatus.PENDING else AvailabilityStatus.fromSeerrCode(availabilityCode),
        posterUrl = resolveTmdbImageUrl(posterPath, size = "w500"),
        backdropUrl = resolveTmdbImageUrl(backdropPath, size = "w1280")
    )

    private fun resolveTmdbImageUrl(rawPath: String?, size: String): String? =
        com.plexcinema.domain.model.tmdbImageUrl(rawPath, size)
}

private const val REQUEST_DETAIL_CONCURRENCY = 4
