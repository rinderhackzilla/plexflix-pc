package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.SecretRedactor
import com.plexcinema.domain.model.PlexConnectionCandidate
import com.plexcinema.domain.model.PlexHomeUser
import com.plexcinema.domain.model.PlexLibrarySection
import com.plexcinema.domain.model.PlexPinSession
import com.plexcinema.domain.model.PlexServerInfo
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

sealed interface RawPinPollResult {
    data object Pending : RawPinPollResult
    data object Expired : RawPinPollResult
    data class Authorized(val authToken: String) : RawPinPollResult
}

data class DiscoveredPlexResource(
    val serverInfo: PlexServerInfo,
    val accessToken: String?
)

data class VerifiedPmsIdentity(
    val machineIdentifier: String,
    val friendlyName: String?,
    val version: String?
)

data class SwitchedPlexHomeUser(
    val user: PlexHomeUser,
    val authToken: String
)

@Serializable
private data class PlexHomeUsersResponseDto(
    val id: Long? = null,
    val name: String? = null,
    val users: List<PlexHomeUserDto> = emptyList()
)

@Serializable
private data class PlexHomeUserDto(
    val id: Long = 0L,
    val uuid: String = "",
    val title: String? = null,
    val username: String? = null,
    val email: String? = null,
    val thumb: String? = null,
    val admin: Boolean = false,
    @SerialName("protected")
    val isProtected: Boolean = false,
    val restricted: Boolean = false,
    val guest: Boolean = false,
    val authToken: String? = null
)

@Serializable
private data class CreatePinRequestDto(
    val strong: Boolean = false,
    val jwk: PlexJwk
)

@Serializable
private data class PinResponseDto(
    val id: Long,
    val code: String,
    val expiresIn: Int = 900,
    val authToken: String? = null
)

@Serializable
private data class NonceResponseDto(
    val nonce: String
)

@Serializable
private data class TokenExchangeRequestDto(
    val deviceJWT: String
)

@Serializable
private data class TokenExchangeResponseDto(
    val authToken: String
)

@Serializable
private data class PlexUserResponseDto(
    val username: String? = null,
    val title: String? = null,
    val email: String? = null
)

@Serializable
private data class PlexResourceDto(
    val name: String,
    val productVersion: String? = null,
    val provides: String? = null,
    val clientIdentifier: String,
    val owned: Boolean = false,
    val accessToken: String? = null,
    val connections: List<PlexConnectionDto> = emptyList()
)

@Serializable
private data class PlexConnectionDto(
    val protocol: String = "https",
    val address: String = "",
    val port: Int = 32400,
    val uri: String = "",
    val local: Boolean = false,
    val relay: Boolean = false
)

@Serializable
private data class PmsIdentityWrapperDto(
    @SerialName("MediaContainer")
    val mediaContainer: PmsIdentityContainerDto? = null
)

@Serializable
private data class PmsIdentityContainerDto(
    val friendlyName: String? = null,
    val machineIdentifier: String? = null,
    val version: String? = null
)

@Serializable
private data class PmsSectionsWrapperDto(
    @SerialName("MediaContainer")
    val mediaContainer: PmsSectionsContainerDto? = null
)

@Serializable
private data class PmsSectionsContainerDto(
    @SerialName("Directory")
    val directory: List<PmsSectionDto> = emptyList()
)

@Serializable
private data class PmsSectionDto(
    val key: String,
    val title: String,
    val type: String,
    val agent: String? = null,
    val scanner: String? = null,
    val language: String? = null,
    val updatedAt: Long? = null
)

/**
 * Produktiver Plex-API-Client auf Basis des gemeinsamen OkHttpClient (ADR-005).
 * Überträgt Account- und Server-Tokens niemals über unverschlüsseltes HTTP
 * und redigiert Fehler-/Logtexte über [SecretRedactor].
 */
class PlexApiClient(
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
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val baseUrl = config.plexTvBaseUrl.trimEnd('/')

    suspend fun createPin(clientIdentifier: String, jwk: PlexJwk): AppResult<PlexPinSession> =
        withContext(dispatchers.io) {
            val payload = json.encodeToString(CreatePinRequestDto(strong = false, jwk = jwk))
            val req = baseRequestBuilder("$baseUrl/api/v2/pins", clientIdentifier)
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            executeJson(req, "POST /api/v2/pins") { dto: PinResponseDto ->
                val expiresIn = dto.expiresIn.coerceAtLeast(60)
                PlexPinSession(
                    pinId = dto.id,
                    code = dto.code,
                    linkUrl = "https://plex.tv/link",
                    expiresAtEpochMs = System.currentTimeMillis() + expiresIn * 1000L,
                    expiresInSeconds = expiresIn
                )
            }
        }

    suspend fun fetchNonce(clientIdentifier: String): AppResult<String> =
        withContext(dispatchers.io) {
            val req = baseRequestBuilder("$baseUrl/api/v2/auth/nonce", clientIdentifier)
                .get()
                .build()
            executeJson(req, "GET /api/v2/auth/nonce") { dto: NonceResponseDto -> dto.nonce }
        }

    suspend fun pollPin(
        pinId: Long,
        code: String,
        clientIdentifier: String,
        deviceJwt: String? = null
    ): AppResult<RawPinPollResult> = withContext(dispatchers.io) {
        val urlBuilder = "$baseUrl/api/v2/pins/$pinId".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("code", code)
        if (!deviceJwt.isNullOrBlank()) {
            urlBuilder?.addQueryParameter("deviceJWT", deviceJwt)
        }
        val url = urlBuilder?.build()?.toString()
            ?: return@withContext AppResult.Error(AppError.Unknown(AppText.pick("Ungültige PIN-URL", "Invalid PIN URL")))

        val req = baseRequestBuilder(url, clientIdentifier).get().build()
        try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 404) {
                    return@withContext AppResult.Success(RawPinPollResult.Expired)
                }
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext AppResult.Error(AppError.Auth(AppText.pick("PIN-Prüfung abgelehnt (HTTP ${resp.code}).", "PIN check rejected (HTTP ${resp.code}).")))
                }
                if (resp.code == 429) {
                    logger.w("PLEX_API", "PIN-Polling HTTP 429 (Rate Limit)")
                    return@withContext AppResult.Error(
                        AppError.Network(AppText.pick("Plex Rate-Limit erreicht (HTTP 429) – warte kurz.", "Plex rate limit reached (HTTP 429) – please wait a moment."))
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext AppResult.Error(
                        AppError.Network(AppText.pick("Plex PIN-Abfrage fehlgeschlagen (HTTP ${resp.code}).", "Plex PIN request failed (HTTP ${resp.code})."))
                    )
                }
                val body = resp.body?.string().orEmpty()
                val dto = json.decodeFromString<PinResponseDto>(body)
                val token = dto.authToken?.takeIf { it.isNotBlank() }
                if (token != null) {
                    AppResult.Success(RawPinPollResult.Authorized(token))
                } else {
                    AppResult.Success(RawPinPollResult.Pending)
                }
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException("PIN-Polling", t))
        }
    }

    suspend fun refreshToken(clientIdentifier: String, deviceJwt: String): AppResult<String> =
        withContext(dispatchers.io) {
            val payload = json.encodeToString(TokenExchangeRequestDto(deviceJWT = deviceJwt))
            val req = baseRequestBuilder("$baseUrl/api/v2/auth/token", clientIdentifier)
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            executeJson(req, "POST /api/v2/auth/token") { dto: TokenExchangeResponseDto -> dto.authToken }
        }

    suspend fun fetchUser(clientIdentifier: String, authToken: String): AppResult<String?> =
        withContext(dispatchers.io) {
            if (!isHttpsOrLocalTest(baseUrl)) {
                return@withContext AppResult.Error(AppError.CleartextBlocked(baseUrl))
            }
            val req = baseRequestBuilder("$baseUrl/api/v2/user", clientIdentifier)
                .header("X-Plex-Token", authToken)
                .get()
                .build()
            executeJson(req, "GET /api/v2/user") { dto: PlexUserResponseDto ->
                dto.username ?: dto.title ?: dto.email
            }
        }

    suspend fun fetchResources(
        clientIdentifier: String,
        authToken: String
    ): AppResult<List<DiscoveredPlexResource>> = withContext(dispatchers.io) {
        if (!isHttpsOrLocalTest(baseUrl)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(baseUrl))
        }
        val url = "$baseUrl/api/v2/resources?includeHttps=1&includeRelay=1&includeIPv6=1"
        val req = baseRequestBuilder(url, clientIdentifier)
            .header("X-Plex-Token", authToken)
            .get()
            .build()

        executeJson(req, "GET /api/v2/resources") { dtos: List<PlexResourceDto> ->
            dtos.filter { dto ->
                dto.provides.orEmpty().split(",").any { it.trim().equals("server", ignoreCase = true) }
            }.map { dto ->
                val connections = dto.connections.map { c ->
                    PlexConnectionCandidate(
                        uri = c.uri,
                        protocol = c.protocol,
                        address = c.address,
                        port = c.port,
                        local = c.local,
                        relay = c.relay,
                        isPlexDirect = c.uri.contains(".plex.direct", ignoreCase = true)
                    )
                }
                DiscoveredPlexResource(
                    serverInfo = PlexServerInfo(
                        machineIdentifier = dto.clientIdentifier,
                        name = dto.name,
                        productVersion = dto.productVersion,
                        owned = dto.owned,
                        connections = connections
                    ),
                    accessToken = dto.accessToken
                )
            }
        }
    }

    suspend fun verifyServerIdentity(
        serverBaseUrl: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<VerifiedPmsIdentity> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val req = baseRequestBuilder("$cleanBase/", clientIdentifier)
            .header("X-Plex-Token", serverToken)
            .get()
            .build()

        executeJson(req, "GET PMS /") { wrapper: PmsIdentityWrapperDto ->
            val c = wrapper.mediaContainer
                ?: throw IllegalStateException(AppText.pick("MediaContainer in PMS-Antwort fehlt", "MediaContainer missing in the PMS response"))
            VerifiedPmsIdentity(
                machineIdentifier = c.machineIdentifier ?: "",
                friendlyName = c.friendlyName,
                version = c.version
            )
        }
    }

    suspend fun fetchLibrarySections(
        serverBaseUrl: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<List<PlexLibrarySection>> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val req = baseRequestBuilder("$cleanBase/library/sections", clientIdentifier)
            .header("X-Plex-Token", serverToken)
            .get()
            .build()

        executeJson(req, "GET /library/sections") { wrapper: PmsSectionsWrapperDto ->
            val container = wrapper.mediaContainer
                ?: throw IllegalStateException(AppText.pick("MediaContainer in /library/sections fehlt", "MediaContainer missing in /library/sections"))
            container.directory.map { dir ->
                PlexLibrarySection(
                    id = dir.key,
                    title = dir.title,
                    type = dir.type,
                    agent = dir.agent,
                    scanner = dir.scanner,
                    language = dir.language,
                    updatedAtEpochSec = dir.updatedAt
                )
            }
                // Joe 2026-12-07: no music support; music libraries are hidden everywhere (menu, settings).
                .filterNot { it.isMusicLibrary() }
        }
    }

    /**
     * Lädt alle verfügbaren Plex-Home-Benutzer über den offiziellen Endpunkt
     * `GET https://clients.plex.tv/api/v2/home/users`.
     */
    suspend fun fetchHomeUsers(
        clientIdentifier: String,
        accountToken: String
    ): AppResult<List<PlexHomeUser>> = withContext(dispatchers.io) {
        val req = baseRequestBuilder("$baseUrl/api/v2/home/users", clientIdentifier)
            .header("X-Plex-Token", accountToken)
            .get()
            .build()

        executeJson(req, "GET /api/v2/home/users") { dto: PlexHomeUsersResponseDto ->
            dto.users
                .filter { it.uuid.isNotBlank() }
                .map { it.toDomain() }
        }
    }

    /**
     * Wechselt auf einen Plex-Home-Benutzer über den offiziellen Endpunkt
     * `POST https://clients.plex.tv/api/v2/home/users/{uuid}/switch` (optional mit PIN).
     * PIN wird niemals geloggt oder gespeichert.
     */
    suspend fun switchHomeUser(
        clientIdentifier: String,
        accountToken: String,
        userUuid: String,
        pin: String? = null
    ): AppResult<SwitchedPlexHomeUser> = withContext(dispatchers.io) {
        val cleanUuid = userUuid.trim()
        if (cleanUuid.isBlank()) {
            return@withContext AppResult.Error(AppError.Unknown(AppText.pick("Ungültige Plex-Benutzer-UUID.", "Invalid Plex user UUID.")))
        }
        val baseSwitchUrl = "$baseUrl/api/v2/home/users/$cleanUuid/switch".toHttpUrlOrNull()
            ?: return@withContext AppResult.Error(AppError.Unknown(AppText.pick("Ungültige Switch-URL.", "Invalid switch URL.")))
        val finalUrl = baseSwitchUrl.newBuilder().apply {
            val cleanPin = pin?.trim()
            if (!cleanPin.isNullOrBlank()) {
                addQueryParameter("pin", cleanPin)
            }
        }.build()

        val req = baseRequestBuilder(finalUrl.toString(), clientIdentifier)
            .header("X-Plex-Token", accountToken)
            .post(ByteArray(0).toRequestBody(null))
            .build()

        executeJson(req, "POST /api/v2/home/users/switch") { dto: PlexHomeUserDto ->
            val token = dto.authToken?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException(AppText.pick("Plex-Home-Switch lieferte keinen authToken.", "Plex Home switch returned no authToken."))
            SwitchedPlexHomeUser(
                user = dto.toDomain(fallbackUuid = cleanUuid),
                authToken = token
            )
        }
    }

    private fun PlexHomeUserDto.toDomain(fallbackUuid: String = ""): PlexHomeUser = PlexHomeUser(
        id = id,
        uuid = uuid.ifBlank { fallbackUuid },
        title = title.orEmpty().ifBlank { username.orEmpty() },
        username = username,
        email = email,
        thumbUrl = thumb?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) },
        isAdmin = admin,
        isProtected = isProtected,
        isRestricted = restricted,
        isGuest = guest
    )

    private fun baseRequestBuilder(url: String, clientIdentifier: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("X-Plex-Product", config.product)
            .header("X-Plex-Version", config.version)
            .header("X-Plex-Platform", config.platform)
            .header("X-Plex-Device", config.device)
            .header("X-Plex-Client-Identifier", clientIdentifier)

    private inline fun <reified Dto, Out> executeJson(
        request: Request,
        opLabel: String,
        mapper: (Dto) -> Out
    ): AppResult<Out> {
        return try {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return AppResult.Error(AppError.Auth("$opLabel abgelehnt (HTTP ${resp.code})."))
                }
                if (resp.code == 404) {
                    return AppResult.Error(AppError.NotFound(AppText.pick("$opLabel nicht gefunden (HTTP 404).", "$opLabel not found (HTTP 404).")))
                }
                if (!resp.isSuccessful) {
                    return AppResult.Error(AppError.Network("$opLabel fehlgeschlagen (HTTP ${resp.code})."))
                }
                val body = resp.body?.string()
                if (body.isNullOrBlank()) {
                    return AppResult.Error(AppError.Unknown(AppText.pick("$opLabel lieferte leeren Antwortkörper.", "$opLabel returned an empty response body.")))
                }
                val dto = json.decodeFromString<Dto>(body)
                AppResult.Success(mapper(dto))
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException(opLabel, t))
        }
    }

    private fun mapException(opLabel: String, t: Throwable): AppError {
        val safeMsg = SecretRedactor.redactUrlOrText(t.message ?: t::class.simpleName.orEmpty())
        logger.w("PLEX_API", "$opLabel Fehler: ${t::class.simpleName} - $safeMsg")
        return when {
            t::class.simpleName == "CleartextBlockedException" ->
                AppError.CleartextBlocked(safeMsg)
            t is IOException ->
                AppError.Network(AppText.pick("$opLabel Netzwerk-/TLS-Fehler: $safeMsg", "$opLabel network/TLS error: $safeMsg"), t)
            else ->
                AppError.Unknown(AppText.pick("$opLabel Antwortfehler: $safeMsg", "$opLabel response error: $safeMsg"), t)
        }
    }

    private fun isHttpsOrLocalTest(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("http://127.0.0.1", ignoreCase = true) ||
            url.startsWith("http://localhost", ignoreCase = true)
}
