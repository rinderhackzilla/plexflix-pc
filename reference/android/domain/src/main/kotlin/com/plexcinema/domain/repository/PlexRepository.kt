package com.plexcinema.domain.repository

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.PlexHomeSessionSnapshot
import com.plexcinema.domain.model.PlexHomeUser
import com.plexcinema.domain.model.PlexLibrarySection
import com.plexcinema.domain.model.PlexPinPollResult
import com.plexcinema.domain.model.PlexPinSession
import com.plexcinema.domain.model.PlexServerInfo
import com.plexcinema.domain.model.PlexSessionSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Plattformneutraler Vertrag für verschlüsselte Secret-Speicherung (ADR-006).
 */
interface SecretStorage {
    suspend fun putSecret(key: String, plainValue: String)
    suspend fun getSecret(key: String): String?
    suspend fun clearSecret(key: String)
    suspend fun hasKey(key: String): Boolean
}

/**
 * Produktiver Vertrag für Plex-PIN-Authentifizierung (JWT + JWK), Server Discovery & Bibliotheken.
 * Alle Secrets verbleiben in der Repository-/Storage-Schicht und erscheinen niemals in UI-States.
 */
interface PlexAuthRepository {
    val sessionState: StateFlow<PlexSessionSnapshot>
    val homeSessionState: StateFlow<PlexHomeSessionSnapshot>
        get() = MutableStateFlow(PlexHomeSessionSnapshot())

    suspend fun restoreSession(): AppResult<PlexSessionSnapshot>

    suspend fun loadHomeUsers(): AppResult<List<PlexHomeUser>> =
        AppResult.Success(emptyList())

    suspend fun switchHomeUser(userUuid: String, pin: String? = null): AppResult<PlexHomeUser> =
        AppResult.Error(AppError.Unknown(AppText.pick("Plex Home nicht initialisiert.", "Plex Home not initialised.")))

    suspend fun setAutoLoginUser(userUuid: String?) {}

    suspend fun signOutHomeUser() {}

    fun clearHomePinError() {}

    suspend fun startPinLogin(): AppResult<PlexPinSession>

    /** The PIN of an unfinished sign-in, kept across app restarts until it is used, expires or is cancelled. */
    suspend fun pendingPinSession(): PlexPinSession? = null

    suspend fun clearPendingPin() {}

    suspend fun pollPinStatus(pinSession: PlexPinSession): AppResult<PlexPinPollResult>

    suspend fun discoverServers(): AppResult<List<PlexServerInfo>>

    suspend fun selectServerAndConnect(machineIdentifier: String): AppResult<List<PlexLibrarySection>>

    suspend fun refreshLibraries(): AppResult<List<PlexLibrarySection>>

    suspend fun logout()
}
