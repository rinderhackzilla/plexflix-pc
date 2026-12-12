package com.plexcinema.domain.model

enum class PlexAuthStatus {
    NOT_CONNECTED,
    CONNECTED
}

data class PlexPinSession(
    val pinId: Long,
    val code: String,
    val linkUrl: String,
    val expiresAtEpochMs: Long,
    val expiresInSeconds: Int
)

sealed interface PlexPinPollResult {
    data object Pending : PlexPinPollResult
    data object Expired : PlexPinPollResult
    data class Authorized(val username: String?) : PlexPinPollResult
}

data class PlexConnectionCandidate(
    val uri: String,
    val protocol: String,
    val address: String,
    val port: Int,
    val local: Boolean,
    val relay: Boolean,
    val isPlexDirect: Boolean
)

/**
 * Bewusst ohne `accessToken` – Server-Zugangsdaten verbleiben in `SecretStorage` (`:data`).
 */
data class PlexServerInfo(
    val machineIdentifier: String,
    val name: String,
    val productVersion: String?,
    val owned: Boolean,
    val connections: List<PlexConnectionCandidate>
)

data class PlexServerStatus(
    val serverName: String,
    val machineIdentifier: String,
    val version: String?,
    val activeBaseUrl: String,
    val isHttps: Boolean,
    val isPlexDirect: Boolean,
    val isLocal: Boolean
)

data class PlexLibrarySection(
    val id: String,
    val title: String,
    val type: String,
    val agent: String? = null,
    val scanner: String? = null,
    val language: String? = null,
    val updatedAtEpochSec: Long? = null
) {
    /**
     * Musik wird nicht unterstützt (Joe 2026-12-07): Musik-Mediatheken werden beim Laden der
     * Mediathekenliste verworfen und erscheinen weder im Menü noch in den Settings oder in „Weiterschauen“.
     */
    fun isMusicLibrary(): Boolean =
        type.equals("artist", ignoreCase = true) || type.equals("music", ignoreCase = true)
}

/**
 * Filtert die in der Seitenleiste angepinnten Mediatheken anhand der lokal entfernten IDs.
 */
fun filterPinnedLibraries(
    libraries: List<PlexLibrarySection>,
    unpinnedIds: Set<String>
): List<PlexLibrarySection> = libraries.filter { it.id !in unpinnedIds }

/**
 * Filtert die für „Weiterschauen“ auf der Startseite berücksichtigten Mediatheken:
 * alle angepinnten Mediatheken außer Musik.
 */
fun filterContinueWatchingLibraries(
    libraries: List<PlexLibrarySection>,
    unpinnedIds: Set<String>
): List<PlexLibrarySection> = libraries.filter { it.id !in unpinnedIds && !it.isMusicLibrary() }

data class PlexSessionSnapshot(
    val authStatus: PlexAuthStatus = PlexAuthStatus.NOT_CONNECTED,
    val username: String? = null,
    val activeServer: PlexServerStatus? = null,
    val availableServers: List<PlexServerInfo> = emptyList(),
    val libraries: List<PlexLibrarySection> = emptyList(),
    val lastError: String? = null
)
