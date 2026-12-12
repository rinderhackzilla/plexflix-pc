package com.plexcinema.domain.model

/**
 * Repräsentiert einen Plex-Home-Benutzer aus `GET https://clients.plex.tv/api/v2/home/users`.
 * Enthält niemals Tokens oder PINs.
 */
data class PlexHomeUser(
    val id: Long,
    val uuid: String,
    val title: String,
    val username: String? = null,
    val email: String? = null,
    val thumbUrl: String? = null,
    val isAdmin: Boolean = false,
    val isProtected: Boolean = false,
    val isRestricted: Boolean = false,
    val isGuest: Boolean = false
) {
    val displayName: String
        get() = title.trim().ifBlank { username?.trim().orEmpty() }.ifBlank { "Plex" }

    val initials: String
        get() {
            val parts = displayName.split(Regex("\\s+")).filter { it.isNotBlank() }
            return when {
                parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
                parts.size == 1 -> parts[0].take(2).uppercase()
                else -> "P"
            }
        }
}

enum class PlexHomeSessionStatus {
    UNAVAILABLE,
    LOADING_USERS,
    NEEDS_PROFILE_SELECTION,
    AUTHENTICATING,
    SIGNED_IN,
    ERROR
}

/** What the profile screen shows (M5 AP4, section 3). Signing in shows only spinner and text, nothing else. */
enum class ProfileScreenMode { SIGNING_IN, LOADING_USERS, ERROR, PROFILES }

fun PlexHomeSessionStatus.profileScreenMode(): ProfileScreenMode = when (this) {
    PlexHomeSessionStatus.AUTHENTICATING -> ProfileScreenMode.SIGNING_IN
    PlexHomeSessionStatus.LOADING_USERS -> ProfileScreenMode.LOADING_USERS
    PlexHomeSessionStatus.ERROR -> ProfileScreenMode.ERROR
    else -> ProfileScreenMode.PROFILES
}

/**
 * Vollständiger Zustand der Plex-Home-Benutzersitzung.
 * [userContextEpoch] steigt bei jedem Benutzerwechsel und jeder Abmeldung, damit UI-Shells
 * und Caches deterministisch auf den neuen Benutzerkontext zurückgesetzt werden.
 */
data class PlexHomeSessionSnapshot(
    val status: PlexHomeSessionStatus = PlexHomeSessionStatus.UNAVAILABLE,
    val users: List<PlexHomeUser> = emptyList(),
    val activeUser: PlexHomeUser? = null,
    val autoLoginUserUuid: String? = null,
    val errorMessage: String? = null,
    val pinErrorMessage: String? = null,
    val userContextEpoch: Long = 0L
) {
    val isAutoLoginEnabledForActiveUser: Boolean
        get() = activeUser != null && activeUser.uuid == autoLoginUserUuid
}

sealed interface PlexHomeStartupDecision {
    data class ReuseVerifiedSession(val user: PlexHomeUser) : PlexHomeStartupDecision
    data class AutoSwitchUnprotected(val user: PlexHomeUser) : PlexHomeStartupDecision
    data class ShowProfileSelection(val preselectedUserUuid: String? = null) : PlexHomeStartupDecision
}

/**
 * Reines Regelwerk für den App-Start mit Plex Home:
 * - Respektiert PIN-Schutz strikt (keine PIN-Umgehung, keine Klartext-PIN-Speicherung).
 * - Verhindert Endlosschleifen bei abgelaufener Sitzung oder gelöschtem Profil.
 */
object PlexHomeAutoLoginPolicy {
    fun resolveStartup(
        users: List<PlexHomeUser>,
        autoLoginUserUuid: String?,
        verifiedActiveUserUuid: String?
    ): PlexHomeStartupDecision {
        if (users.isEmpty()) {
            return PlexHomeStartupDecision.ShowProfileSelection(null)
        }
        val preferredUuid = autoLoginUserUuid?.takeIf { it.isNotBlank() }
            ?: return PlexHomeStartupDecision.ShowProfileSelection(null)

        val preferredUser = users.firstOrNull { it.uuid == preferredUuid }
            ?: return PlexHomeStartupDecision.ShowProfileSelection(null)

        // Gültige, serverseitig verifizierte Benutzersitzung kann auch für PIN-geschützte Profile
        // ohne erneute PIN-Eingabe fortgeführt werden (Token liegt verschlüsselt im Keystore).
        if (verifiedActiveUserUuid == preferredUser.uuid) {
            return PlexHomeStartupDecision.ReuseVerifiedSession(preferredUser)
        }

        // Ohne aktive Sitzung darf nur ein nicht PIN-geschütztes Profil automatisch gewechselt werden.
        if (!preferredUser.isProtected) {
            return PlexHomeStartupDecision.AutoSwitchUnprotected(preferredUser)
        }

        // PIN-geschütztes Profil ohne gültige Sitzung -> Profilauswahl (mit Vorauswahl für PIN-Eingabe).
        return PlexHomeStartupDecision.ShowProfileSelection(preselectedUserUuid = preferredUser.uuid)
    }
}
