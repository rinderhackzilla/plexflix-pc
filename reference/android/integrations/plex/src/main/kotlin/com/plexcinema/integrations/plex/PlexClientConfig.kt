package com.plexcinema.integrations.plex

/**
 * Client-Metadaten für Plex-API-Anfragen (ohne offizielle Plex-App-Identität vorzutäuschen).
 */
data class PlexClientConfig(
    val product: String = "Plexflix",
    val version: String = "0.2.2",
    val platform: String = "Android TV",
    val device: String = "Fire TV",
    val plexTvBaseUrl: String = "https://clients.plex.tv"
)
