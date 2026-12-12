package com.plexcinema.domain.model

/**
 * Explizit wählbare App-Sprache für die Plexflix-Oberfläche (DETAIL-006).
 * Standard ist Deutsch ([DE]); die Nutzerwahl wird lokal in DataStore persistiert.
 */
enum class AppLanguage(
    val id: String,
    val languageTag: String,
    val nativeLabel: String
) {
    DE(id = "de", languageTag = "de", nativeLabel = "Deutsch"),
    EN(id = "en", languageTag = "en", nativeLabel = "English");

    companion object {
        fun fromId(id: String?): AppLanguage =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: DE
    }
}
