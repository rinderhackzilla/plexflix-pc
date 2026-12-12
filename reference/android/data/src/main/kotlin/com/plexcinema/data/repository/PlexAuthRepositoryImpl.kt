package com.plexcinema.data.repository

import com.plexcinema.core.common.AppText
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.PlexAuthStatus
import com.plexcinema.domain.model.PlexHomeAutoLoginPolicy
import com.plexcinema.domain.model.PlexHomeSessionSnapshot
import com.plexcinema.domain.model.PlexHomeSessionStatus
import com.plexcinema.domain.model.PlexHomeStartupDecision
import com.plexcinema.domain.model.PlexHomeUser
import com.plexcinema.domain.model.PlexLibrarySection
import com.plexcinema.domain.model.PlexPinPollResult
import com.plexcinema.domain.model.PlexPinSession
import com.plexcinema.domain.model.PlexServerInfo
import com.plexcinema.domain.model.PlexServerStatus
import com.plexcinema.domain.model.PlexSessionSnapshot
import com.plexcinema.domain.repository.PlexAuthRepository
import com.plexcinema.domain.repository.SecretStorage
import com.plexcinema.integrations.plex.PlexApiClient
import com.plexcinema.integrations.plex.PlexConnectionSelector
import com.plexcinema.integrations.plex.PlexJwtSigner
import com.plexcinema.integrations.plex.RawPinPollResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.plexMetaDataStore by preferencesDataStore(name = "plex_cinema_meta")

/**
 * Speichert ausschließlich nicht-sensible Client- und Server-Metadaten (niemals Tokens/Secrets).
 */
interface PlexMetadataStore {
    suspend fun getString(key: String): String?
    suspend fun putString(key: String, value: String?)
    suspend fun clearKeys(vararg keys: String)
}

@Singleton
class DataStorePlexMetadataStore @Inject constructor(
    @ApplicationContext private val context: Context
) : PlexMetadataStore {
    override suspend fun getString(key: String): String? =
        context.plexMetaDataStore.data.map { it[stringPreferencesKey(key)] }.first()

    override suspend fun putString(key: String, value: String?) {
        context.plexMetaDataStore.edit { prefs ->
            val prefKey = stringPreferencesKey(key)
            if (value == null) prefs.remove(prefKey) else prefs[prefKey] = value
        }
    }

    override suspend fun clearKeys(vararg keys: String) {
        context.plexMetaDataStore.edit { prefs ->
            keys.forEach { prefs.remove(stringPreferencesKey(it)) }
        }
    }
}

@Singleton
class PlexAuthRepositoryImpl @Inject constructor(
    private val apiClient: PlexApiClient,
    private val jwtSigner: PlexJwtSigner,
    private val secretStorage: SecretStorage,
    private val metadataStore: PlexMetadataStore,
    private val logger: AppLogger
) : PlexAuthRepository {

    private val _sessionState = MutableStateFlow(PlexSessionSnapshot())
    override val sessionState: StateFlow<PlexSessionSnapshot> = _sessionState.asStateFlow()

    private val _homeSessionState = MutableStateFlow(PlexHomeSessionSnapshot())
    override val homeSessionState: StateFlow<PlexHomeSessionSnapshot> = _homeSessionState.asStateFlow()

    private suspend fun getOrCreateClientId(): String {
        val existing = metadataStore.getString(META_CLIENT_IDENTIFIER)
        if (!existing.isNullOrBlank()) return existing
        val created = "plexflix-${UUID.randomUUID()}"
        metadataStore.putString(META_CLIENT_IDENTIFIER, created)
        return created
    }

    override suspend fun restoreSession(): AppResult<PlexSessionSnapshot> {
        val accountToken = secretStorage.getSecret(SECRET_ACCOUNT_TOKEN)
        if (accountToken.isNullOrBlank()) {
            _sessionState.value = PlexSessionSnapshot(authStatus = PlexAuthStatus.NOT_CONNECTED)
            return AppResult.Success(_sessionState.value)
        }

        val clientId = getOrCreateClientId()
        val savedUsername = metadataStore.getString(META_USERNAME)
        val savedServer = loadSavedServerStatus()

        _sessionState.value = PlexSessionSnapshot(
            authStatus = PlexAuthStatus.CONNECTED,
            username = savedUsername,
            activeServer = savedServer
        )

        return when (val userRes = apiClient.fetchUser(clientId, accountToken)) {
            is AppResult.Success -> {
                val resolvedName = userRes.data ?: savedUsername
                metadataStore.putString(META_USERNAME, resolvedName)
                _sessionState.value = _sessionState.value.copy(
                    authStatus = PlexAuthStatus.CONNECTED,
                    username = resolvedName,
                    lastError = null
                )
                if (savedServer != null) {
                    initializeHomeSessionOnStartup(clientId, accountToken)
                    refreshLibraries()
                }
                AppResult.Success(_sessionState.value)
            }
            is AppResult.Error -> {
                if (userRes.error is AppError.Auth) {
                    logger.w("PLEX_AUTH", "Gespeicherter Token ungültig oder widerrufen; setze Sitzung zurück.")
                    clearAuthDataOnly()
                    val snapshot = PlexSessionSnapshot(
                        authStatus = PlexAuthStatus.NOT_CONNECTED,
                        lastError = AppText.pick("Anmeldung abgelaufen oder widerrufen. Bitte neu anmelden.", "Sign-in expired or revoked. Please sign in again.")
                    )
                    _sessionState.value = snapshot
                    _homeSessionState.value = PlexHomeSessionSnapshot(status = PlexHomeSessionStatus.UNAVAILABLE)
                    AppResult.Error(userRes.error)
                } else {
                    if (savedServer != null) {
                        initializeHomeSessionOnStartup(clientId, accountToken)
                        refreshLibraries()
                    }
                    _sessionState.value = _sessionState.value.copy(
                        lastError = userRes.error.message
                    )
                    AppResult.Success(_sessionState.value)
                }
            }
        }
    }

    private suspend fun initializeHomeSessionOnStartup(clientId: String, accountToken: String) {
        val autoLoginUuid = metadataStore.getString(META_AUTO_LOGIN_USER_UUID)?.takeIf { it.isNotBlank() }
        val prevEpoch = _homeSessionState.value.userContextEpoch
        _homeSessionState.value = _homeSessionState.value.copy(
            status = PlexHomeSessionStatus.LOADING_USERS,
            autoLoginUserUuid = autoLoginUuid,
            errorMessage = null,
            pinErrorMessage = null
        )

        when (val usersRes = apiClient.fetchHomeUsers(clientId, accountToken)) {
            is AppResult.Error -> {
                logger.w("PLEX_HOME", "Plex-Home-Benutzerliste konnte nicht geladen werden: ${usersRes.error.message}")
                _homeSessionState.value = _homeSessionState.value.copy(
                    status = PlexHomeSessionStatus.ERROR,
                    autoLoginUserUuid = autoLoginUuid,
                    errorMessage = usersRes.error.message
                )
            }
            is AppResult.Success -> {
                val users = usersRes.data
                val savedActiveUuid = metadataStore.getString(META_ACTIVE_HOME_USER_UUID)?.takeIf { it.isNotBlank() }
                val savedActiveToken = secretStorage.getSecret(SECRET_ACTIVE_USER_TOKEN)?.takeIf { it.isNotBlank() }
                val verifiedActiveUuid = if (savedActiveUuid != null && savedActiveToken != null) {
                    when (apiClient.fetchUser(clientId, savedActiveToken)) {
                        is AppResult.Success -> savedActiveUuid
                        is AppResult.Error -> {
                            clearActiveHomeUserSecretsOnly()
                            null
                        }
                    }
                } else {
                    null
                }

                when (val decision = PlexHomeAutoLoginPolicy.resolveStartup(users, autoLoginUuid, verifiedActiveUuid)) {
                    is PlexHomeStartupDecision.ReuseVerifiedSession -> {
                        _homeSessionState.value = PlexHomeSessionSnapshot(
                            status = PlexHomeSessionStatus.SIGNED_IN,
                            users = users,
                            activeUser = decision.user,
                            autoLoginUserUuid = autoLoginUuid,
                            userContextEpoch = prevEpoch + 1L
                        )
                        logger.i("PLEX_HOME", "Verifizierte Plex-Home-Sitzung für '${decision.user.displayName}' fortgeführt.")
                    }
                    is PlexHomeStartupDecision.AutoSwitchUnprotected -> {
                        _homeSessionState.value = PlexHomeSessionSnapshot(
                            status = PlexHomeSessionStatus.AUTHENTICATING,
                            users = users,
                            activeUser = null,
                            autoLoginUserUuid = autoLoginUuid,
                            userContextEpoch = prevEpoch
                        )
                        val switched = switchHomeUser(decision.user.uuid, pin = null)
                        if (switched is AppResult.Error) {
                            _homeSessionState.value = _homeSessionState.value.copy(
                                status = PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION,
                                activeUser = null,
                                errorMessage = switched.error.message
                            )
                        }
                    }
                    is PlexHomeStartupDecision.ShowProfileSelection -> {
                        _homeSessionState.value = PlexHomeSessionSnapshot(
                            status = PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION,
                            users = users,
                            activeUser = null,
                            autoLoginUserUuid = autoLoginUuid,
                            userContextEpoch = prevEpoch
                        )
                    }
                }
            }
        }
    }

    override suspend fun loadHomeUsers(): AppResult<List<PlexHomeUser>> {
        val accountToken = secretStorage.getSecret(SECRET_ACCOUNT_TOKEN)
            ?: return AppResult.Error(AppError.Auth(AppText.pick("Nicht bei Plex angemeldet.", "Not signed in to Plex.")))
        val clientId = getOrCreateClientId()
        val autoLoginUuid = metadataStore.getString(META_AUTO_LOGIN_USER_UUID)?.takeIf { it.isNotBlank() }

        _homeSessionState.value = _homeSessionState.value.copy(
            status = PlexHomeSessionStatus.LOADING_USERS,
            autoLoginUserUuid = autoLoginUuid,
            errorMessage = null,
            pinErrorMessage = null
        )

        return when (val res = apiClient.fetchHomeUsers(clientId, accountToken)) {
            is AppResult.Error -> {
                _homeSessionState.value = _homeSessionState.value.copy(
                    status = PlexHomeSessionStatus.ERROR,
                    errorMessage = res.error.message
                )
                res
            }
            is AppResult.Success -> {
                val users = res.data
                val currentActive = _homeSessionState.value.activeUser
                val matchedActive = currentActive?.let { act -> users.firstOrNull { it.uuid == act.uuid } }
                _homeSessionState.value = _homeSessionState.value.copy(
                    status = if (matchedActive != null) {
                        PlexHomeSessionStatus.SIGNED_IN
                    } else {
                        PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION
                    },
                    users = users,
                    activeUser = matchedActive,
                    autoLoginUserUuid = autoLoginUuid,
                    errorMessage = null
                )
                AppResult.Success(users)
            }
        }
    }

    override suspend fun switchHomeUser(userUuid: String, pin: String?): AppResult<PlexHomeUser> {
        val accountToken = secretStorage.getSecret(SECRET_ACCOUNT_TOKEN)
            ?: return AppResult.Error(AppError.Auth(AppText.pick("Nicht bei Plex angemeldet.", "Not signed in to Plex.")))
        val clientId = getOrCreateClientId()

        _homeSessionState.value = _homeSessionState.value.copy(
            status = PlexHomeSessionStatus.AUTHENTICATING,
            errorMessage = null,
            pinErrorMessage = null
        )

        return when (val switchRes = apiClient.switchHomeUser(clientId, accountToken, userUuid, pin)) {
            is AppResult.Error -> {
                val isPinOrAuthError = switchRes.error is AppError.Auth
                _homeSessionState.value = _homeSessionState.value.copy(
                    status = PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION,
                    pinErrorMessage = if (isPinOrAuthError) AppText.pick("PIN ungültig oder erforderlich.", "PIN invalid or required.") else null,
                    errorMessage = if (!isPinOrAuthError) switchRes.error.message else null
                )
                logger.w("PLEX_HOME", "Plex-Home-Benutzerwechsel abgelehnt (authError=$isPinOrAuthError).")
                switchRes
            }
            is AppResult.Success -> {
                val switched = switchRes.data
                clearActiveHomeUserSecretsOnly()
                secretStorage.putSecret(SECRET_ACTIVE_USER_TOKEN, switched.authToken)
                metadataStore.putString(META_ACTIVE_HOME_USER_UUID, switched.user.uuid)

                // Benutzerspezifisches PMS-Zugriffstoken über /api/v2/resources mit neuem User-Token abrufen
                val activeServer = _sessionState.value.activeServer ?: loadSavedServerStatus()
                if (activeServer != null) {
                    val resourcesRes = apiClient.fetchResources(clientId, switched.authToken)
                    val matchedResource = (resourcesRes as? AppResult.Success)?.data
                        ?.firstOrNull { it.serverInfo.machineIdentifier == activeServer.machineIdentifier }
                    val userServerToken = matchedResource?.accessToken?.takeIf { it.isNotBlank() } ?: switched.authToken
                    secretStorage.putSecret(activeUserServerTokenKey(activeServer.machineIdentifier), userServerToken)
                }

                // Benutzerspezifische Bibliotheken neu laden
                if (activeServer != null) {
                    refreshLibraries()
                }

                val existingUsers = _homeSessionState.value.users
                val mergedUser = existingUsers.firstOrNull { it.uuid == switched.user.uuid }?.let { listed ->
                    switched.user.copy(
                        thumbUrl = switched.user.thumbUrl ?: listed.thumbUrl,
                        isProtected = listed.isProtected || switched.user.isProtected,
                        isAdmin = listed.isAdmin || switched.user.isAdmin,
                        isRestricted = listed.isRestricted || switched.user.isRestricted
                    )
                } ?: switched.user

                val nextEpoch = _homeSessionState.value.userContextEpoch + 1L
                _homeSessionState.value = _homeSessionState.value.copy(
                    status = PlexHomeSessionStatus.SIGNED_IN,
                    activeUser = mergedUser,
                    errorMessage = null,
                    pinErrorMessage = null,
                    userContextEpoch = nextEpoch
                )
                logger.i("PLEX_HOME", "Plex-Home-Benutzer gewechselt (admin=${mergedUser.isAdmin}, restricted=${mergedUser.isRestricted}).")
                AppResult.Success(mergedUser)
            }
        }
    }

    override suspend fun setAutoLoginUser(userUuid: String?) {
        val clean = userUuid?.trim()?.takeIf { it.isNotBlank() }
        metadataStore.putString(META_AUTO_LOGIN_USER_UUID, clean)
        _homeSessionState.value = _homeSessionState.value.copy(autoLoginUserUuid = clean)
        logger.i("PLEX_HOME", "Auto-Login-Konfiguration aktualisiert (enabled=${clean != null}).")
    }

    override suspend fun signOutHomeUser() {
        clearActiveHomeUserSecretsOnly()
        val nextEpoch = _homeSessionState.value.userContextEpoch + 1L
        val currentUsers = _homeSessionState.value.users
        _homeSessionState.value = _homeSessionState.value.copy(
            status = PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION,
            activeUser = null,
            errorMessage = null,
            pinErrorMessage = null,
            userContextEpoch = nextEpoch
        )
        logger.i("PLEX_HOME", "Aktiver Plex-Home-Benutzer abgemeldet (Serververbindung erhalten).")
        if (currentUsers.isEmpty()) {
            loadHomeUsers()
        }
    }

    override fun clearHomePinError() {
        _homeSessionState.value = _homeSessionState.value.copy(pinErrorMessage = null)
    }

    private suspend fun clearActiveHomeUserSecretsOnly() {
        secretStorage.clearSecret(SECRET_ACTIVE_USER_TOKEN)
        val serverId = _sessionState.value.activeServer?.machineIdentifier ?: metadataStore.getString(META_SERVER_ID)
        if (!serverId.isNullOrBlank()) {
            secretStorage.clearSecret(activeUserServerTokenKey(serverId))
        }
        val tracked = metadataStore.getString(META_SAVED_SERVER_IDS)
            .orEmpty()
            .split(",")
            .filter { it.isNotBlank() }
        tracked.forEach { id -> secretStorage.clearSecret(activeUserServerTokenKey(id)) }
        metadataStore.clearKeys(META_ACTIVE_HOME_USER_UUID)
    }

    override suspend fun startPinLogin(): AppResult<PlexPinSession> {
        val clientId = getOrCreateClientId()
        val keyMaterial = jwtSigner.getOrCreateKeyMaterial()
        logger.i("PLEX_AUTH", "Starte Plex-PIN-Anfrage mit registriertem Ed25519-JWK.")
        val result = apiClient.createPin(clientId, keyMaterial.jwk)
        // Kept encrypted: PIN id + code (with the client id) are enough to fetch the token.
        (result as? AppResult.Success)?.data?.let { pin ->
            secretStorage.putSecret(SECRET_PENDING_PIN, listOf(pin.pinId, pin.code, pin.linkUrl, pin.expiresAtEpochMs, pin.expiresInSeconds).joinToString("|"))
        }
        return result
    }

    override suspend fun pendingPinSession(): PlexPinSession? {
        val parts = secretStorage.getSecret(SECRET_PENDING_PIN)?.split("|") ?: return null
        val pin = runCatching {
            PlexPinSession(parts[0].toLong(), parts[1], parts[2], parts[3].toLong(), parts[4].toInt())
        }.getOrNull()
        if (pin == null || pin.expiresAtEpochMs <= System.currentTimeMillis()) {
            clearPendingPin()
            return null
        }
        return pin
    }

    override suspend fun clearPendingPin() {
        secretStorage.clearSecret(SECRET_PENDING_PIN)
    }

    override suspend fun pollPinStatus(pinSession: PlexPinSession): AppResult<PlexPinPollResult> {
        if (System.currentTimeMillis() > pinSession.expiresAtEpochMs) {
            return AppResult.Success(PlexPinPollResult.Expired)
        }
        val clientId = getOrCreateClientId()

        return when (val pollRes = apiClient.pollPin(pinSession.pinId, pinSession.code, clientId)) {
            is AppResult.Error -> pollRes
            is AppResult.Success -> when (val raw = pollRes.data) {
                RawPinPollResult.Pending -> AppResult.Success(PlexPinPollResult.Pending)
                RawPinPollResult.Expired -> {
                    clearPendingPin()
                    AppResult.Success(PlexPinPollResult.Expired)
                }
                is RawPinPollResult.Authorized -> {
                    secretStorage.putSecret(SECRET_ACCOUNT_TOKEN, raw.authToken)
                    clearPendingPin()
                    val username = (apiClient.fetchUser(clientId, raw.authToken) as? AppResult.Success)?.data
                    metadataStore.putString(META_USERNAME, username)
                    _sessionState.value = PlexSessionSnapshot(
                        authStatus = PlexAuthStatus.CONNECTED,
                        username = username
                    )
                    logger.i("PLEX_AUTH", "Plex-Anmeldung erfolgreich abgeschlossen.")
                    AppResult.Success(PlexPinPollResult.Authorized(username))
                }
            }
        }
    }

    override suspend fun discoverServers(): AppResult<List<PlexServerInfo>> {
        val accountToken = secretStorage.getSecret(SECRET_ACCOUNT_TOKEN)
            ?: return AppResult.Error(AppError.Auth(AppText.pick("Kein aktiver Plex-Token vorhanden.", "No active Plex token.")))
        val clientId = getOrCreateClientId()

        return when (val res = apiClient.fetchResources(clientId, accountToken)) {
            is AppResult.Error -> {
                if (res.error is AppError.Auth) {
                    clearAuthDataOnly()
                    _sessionState.value = PlexSessionSnapshot(
                        authStatus = PlexAuthStatus.NOT_CONNECTED,
                        lastError = AppText.pick("Token ungültig. Bitte erneut mit Plex anmelden.", "Token invalid. Please sign in to Plex again.")
                    )
                } else {
                    _sessionState.value = _sessionState.value.copy(lastError = res.error.message)
                }
                res
            }
            is AppResult.Success -> {
                val trackedIds = mutableSetOf<String>()
                res.data.forEach { resource ->
                    val serverId = resource.serverInfo.machineIdentifier
                    val serverToken = resource.accessToken
                    if (!serverToken.isNullOrBlank()) {
                        secretStorage.putSecret(serverTokenKey(serverId), serverToken)
                        trackedIds += serverId
                    }
                }
                val prevTracked = metadataStore.getString(META_SAVED_SERVER_IDS)
                    .orEmpty()
                    .split(",")
                    .filter { it.isNotBlank() }
                val mergedTracked = (prevTracked + trackedIds).distinct().joinToString(",")
                metadataStore.putString(META_SAVED_SERVER_IDS, mergedTracked)

                val servers = res.data.map { it.serverInfo }
                _sessionState.value = _sessionState.value.copy(
                    availableServers = servers,
                    lastError = null
                )
                logger.i("PLEX_DISCOVERY", "Server Discovery abgeschlossen: ${servers.size} Server gefunden.")
                AppResult.Success(servers)
            }
        }
    }

    override suspend fun selectServerAndConnect(machineIdentifier: String): AppResult<List<PlexLibrarySection>> {
        val accountToken = secretStorage.getSecret(SECRET_ACCOUNT_TOKEN)
            ?: return AppResult.Error(AppError.Auth(AppText.pick("Nicht bei Plex angemeldet.", "Not signed in to Plex.")))
        val serverToken = secretStorage.getSecret(serverTokenKey(machineIdentifier)) ?: accountToken
        val clientId = getOrCreateClientId()

        val server = _sessionState.value.availableServers.firstOrNull { it.machineIdentifier == machineIdentifier }
            ?: return AppResult.Error(AppError.NotFound(AppText.pick("Server $machineIdentifier nicht in Ressourcenliste.", "Server $machineIdentifier not in the resource list.")))

        val httpsCandidates = PlexConnectionSelector.selectOrderedHttpsCandidates(server.connections)
        if (httpsCandidates.isEmpty()) {
            val err = AppError.CleartextBlocked(AppText.pick("Keine sichere HTTPS-Verbindung für '${server.name}' verfügbar.", "No secure HTTPS connection available for '${server.name}'."))
            _sessionState.value = _sessionState.value.copy(lastError = err.message)
            return AppResult.Error(err)
        }

        var lastFailure: AppError? = null
        for (candidate in httpsCandidates) {
            val baseUrl = candidate.uri.trimEnd('/')
            val identityRes = apiClient.verifyServerIdentity(baseUrl, clientId, serverToken)
            if (identityRes is AppResult.Error) {
                lastFailure = identityRes.error
                continue
            }
            val identity = (identityRes as AppResult.Success).data
            val libRes = apiClient.fetchLibrarySections(baseUrl, clientId, serverToken)
            if (libRes is AppResult.Success) {
                val serverStatus = PlexServerStatus(
                    serverName = identity.friendlyName ?: server.name,
                    machineIdentifier = server.machineIdentifier,
                    version = identity.version ?: server.productVersion,
                    activeBaseUrl = baseUrl,
                    isHttps = true,
                    isPlexDirect = candidate.isPlexDirect,
                    isLocal = candidate.local
                )
                persistServerStatus(serverStatus)
                _sessionState.value = _sessionState.value.copy(
                    authStatus = PlexAuthStatus.CONNECTED,
                    activeServer = serverStatus,
                    libraries = libRes.data,
                    lastError = null
                )
                logger.i(
                    "PLEX_PMS",
                    AppText.pick("Verbunden mit '${serverStatus.serverName}' über HTTPS (plexDirect=${serverStatus.isPlexDirect}, local=${serverStatus.isLocal}), Bibliotheken=${libRes.data.size}.", "Connected to '${serverStatus.serverName}' via HTTPS (plexDirect=${serverStatus.isPlexDirect}, local=${serverStatus.isLocal}), libraries=${libRes.data.size}.")
                )
                if (_homeSessionState.value.status == PlexHomeSessionStatus.UNAVAILABLE) {
                    initializeHomeSessionOnStartup(clientId, accountToken)
                }
                return AppResult.Success(libRes.data)
            } else if (libRes is AppResult.Error) {
                lastFailure = libRes.error
                if (libRes.error is AppError.Auth) break
            }
        }

        val finalError = lastFailure ?: AppError.Network(AppText.pick("Verbindung zu '${server.name}' über alle HTTPS-Kandidaten fehlgeschlagen.", "Connection to '${server.name}' failed over all HTTPS candidates."))
        _sessionState.value = _sessionState.value.copy(lastError = finalError.message)
        return AppResult.Error(finalError)
    }

    override suspend fun refreshLibraries(): AppResult<List<PlexLibrarySection>> {
        val activeServer = _sessionState.value.activeServer ?: loadSavedServerStatus()
            ?: return AppResult.Error(AppError.NotFound(AppText.pick("Kein aktiver Plex-Server ausgewählt.", "No active Plex server selected.")))
        val accountToken = secretStorage.getSecret(SECRET_ACCOUNT_TOKEN)
            ?: return AppResult.Error(AppError.Auth(AppText.pick("Nicht bei Plex angemeldet.", "Not signed in to Plex.")))
        val activeUserToken = secretStorage.getSecret(SECRET_ACTIVE_USER_TOKEN)
        val serverToken = secretStorage.getSecret(activeUserServerTokenKey(activeServer.machineIdentifier))
            ?: activeUserToken
            ?: secretStorage.getSecret(serverTokenKey(activeServer.machineIdentifier))
            ?: accountToken
        val clientId = getOrCreateClientId()

        return when (val libRes = apiClient.fetchLibrarySections(activeServer.activeBaseUrl, clientId, serverToken)) {
            is AppResult.Success -> {
                _sessionState.value = _sessionState.value.copy(
                    activeServer = activeServer,
                    libraries = libRes.data,
                    lastError = null
                )
                AppResult.Success(libRes.data)
            }
            is AppResult.Error -> {
                if (libRes.error is AppError.Auth) {
                    _sessionState.value = _sessionState.value.copy(
                        lastError = AppText.pick("Server-Token ungültig. Bitte neu verbinden oder erneut anmelden.", "Server token invalid. Please reconnect or sign in again.")
                    )
                } else {
                    _sessionState.value = _sessionState.value.copy(lastError = libRes.error.message)
                }
                libRes
            }
        }
    }

    override suspend fun logout() {
        clearAuthDataOnly()
        _sessionState.value = PlexSessionSnapshot(authStatus = PlexAuthStatus.NOT_CONNECTED)
        _homeSessionState.value = PlexHomeSessionSnapshot(
            status = PlexHomeSessionStatus.UNAVAILABLE,
            userContextEpoch = _homeSessionState.value.userContextEpoch + 1L
        )
        logger.i("PLEX_AUTH", "Plex-Abmeldung durchgeführt und alle Secrets gelöscht.")
    }

    private suspend fun clearAuthDataOnly() {
        clearActiveHomeUserSecretsOnly()
        secretStorage.clearSecret(SECRET_ACCOUNT_TOKEN)
        jwtSigner.clearKeys()
        val tracked = metadataStore.getString(META_SAVED_SERVER_IDS)
            .orEmpty()
            .split(",")
            .filter { it.isNotBlank() }
        tracked.forEach { id -> secretStorage.clearSecret(serverTokenKey(id)) }
        metadataStore.clearKeys(
            META_USERNAME,
            META_SERVER_ID,
            META_SERVER_NAME,
            META_SERVER_URL,
            META_SERVER_VERSION,
            META_SERVER_HTTPS,
            META_SERVER_PLEX_DIRECT,
            META_SERVER_LOCAL,
            META_SAVED_SERVER_IDS,
            META_ACTIVE_HOME_USER_UUID,
            META_AUTO_LOGIN_USER_UUID
        )
    }

    private suspend fun persistServerStatus(status: PlexServerStatus) {
        metadataStore.putString(META_SERVER_ID, status.machineIdentifier)
        metadataStore.putString(META_SERVER_NAME, status.serverName)
        metadataStore.putString(META_SERVER_URL, status.activeBaseUrl)
        metadataStore.putString(META_SERVER_VERSION, status.version)
        metadataStore.putString(META_SERVER_HTTPS, status.isHttps.toString())
        metadataStore.putString(META_SERVER_PLEX_DIRECT, status.isPlexDirect.toString())
        metadataStore.putString(META_SERVER_LOCAL, status.isLocal.toString())
    }

    private suspend fun loadSavedServerStatus(): PlexServerStatus? {
        val id = metadataStore.getString(META_SERVER_ID) ?: return null
        val name = metadataStore.getString(META_SERVER_NAME) ?: return null
        val url = metadataStore.getString(META_SERVER_URL) ?: return null
        return PlexServerStatus(
            serverName = name,
            machineIdentifier = id,
            version = metadataStore.getString(META_SERVER_VERSION),
            activeBaseUrl = url,
            isHttps = metadataStore.getString(META_SERVER_HTTPS)?.toBooleanStrictOrNull() ?: true,
            isPlexDirect = metadataStore.getString(META_SERVER_PLEX_DIRECT)?.toBooleanStrictOrNull() ?: false,
            isLocal = metadataStore.getString(META_SERVER_LOCAL)?.toBooleanStrictOrNull() ?: false
        )
    }

    companion object {
        const val SECRET_ACCOUNT_TOKEN = "plex_account_auth_token"
        const val SECRET_ACTIVE_USER_TOKEN = "plex_active_home_user_token"
        private const val SECRET_PENDING_PIN = "plex_pending_pin"
        fun serverTokenKey(machineIdentifier: String): String = "plex_server_token_$machineIdentifier"
        fun activeUserServerTokenKey(machineIdentifier: String): String = "plex_active_user_server_token_$machineIdentifier"

        private const val META_CLIENT_IDENTIFIER = "plex_client_identifier"
        private const val META_USERNAME = "plex_username"
        private const val META_ACTIVE_HOME_USER_UUID = "plex_active_home_user_uuid"
        private const val META_AUTO_LOGIN_USER_UUID = "plex_auto_login_user_uuid"
        private const val META_SERVER_ID = "plex_selected_server_id"
        private const val META_SERVER_NAME = "plex_selected_server_name"
        private const val META_SERVER_URL = "plex_selected_server_url"
        private const val META_SERVER_VERSION = "plex_selected_server_version"
        private const val META_SERVER_HTTPS = "plex_selected_server_https"
        private const val META_SERVER_PLEX_DIRECT = "plex_selected_server_plex_direct"
        private const val META_SERVER_LOCAL = "plex_selected_server_local"
        private const val META_SAVED_SERVER_IDS = "plex_saved_server_ids"
    }
}
