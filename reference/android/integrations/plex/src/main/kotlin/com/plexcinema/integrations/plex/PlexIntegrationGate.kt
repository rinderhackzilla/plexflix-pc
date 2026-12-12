package com.plexcinema.integrations.plex

/**
 * Integrations-Gate gemäß ADR-005 (Transportsicherheit & plex.direct-Verifikation).
 * Aktiviert nach bestandenem 4-Stufen-Realnachweis auf Fire TV Stick 4K Max (`192.168.250.104`).
 */
object PlexIntegrationGate {
    const val REQUIRED_ADR = "ADR-005 (Transportsicherheit & plex.direct-Verifikation)"
    const val IS_ACTIVE = true
}
