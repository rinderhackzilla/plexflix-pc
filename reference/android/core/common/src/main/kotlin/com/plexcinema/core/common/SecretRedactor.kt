package com.plexcinema.core.common

/**
 * Entfernt sensible Zugangsdaten aus Headern, URLs und Log-Nachrichten (ADR-010).
 */
object SecretRedactor {
    private val sensitiveHeaderNames = setOf(
        "x-plex-token",
        "x-api-key",
        "trakt-api-key",
        "cookie",
        "set-cookie",
        "authorization"
    )

    private val querySecretRegex = Regex(
        pattern = "([?&](?:X-Plex-Token|x-plex-token|apiKey|api_key|token|authToken|deviceJWT|accessToken|pin|code)=)([^&#\\s]+)",
        option = RegexOption.IGNORE_CASE
    )

    private val bearerRegex = Regex(
        pattern = "(Bearer\\s+)[A-Za-z0-9._\\-]+",
        option = RegexOption.IGNORE_CASE
    )

    private val jwtRegex = Regex(
        pattern = "\\beyJ[A-Za-z0-9_-]{8,}\\.eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b"
    )

    fun isSensitiveHeader(name: String): Boolean = name.lowercase() in sensitiveHeaderNames

    fun redactHeader(name: String, value: String): String =
        if (isSensitiveHeader(name)) "***REDACTED***" else value

    fun redactUrlOrText(input: String): String {
        val noQuerySecrets = querySecretRegex.replace(input) { match ->
            "${match.groupValues[1]}***REDACTED***"
        }
        val noBearer = bearerRegex.replace(noQuerySecrets) { match ->
            "${match.groupValues[1]}***REDACTED***"
        }
        return jwtRegex.replace(noBearer, "***REDACTED_JWT***")
    }
}
