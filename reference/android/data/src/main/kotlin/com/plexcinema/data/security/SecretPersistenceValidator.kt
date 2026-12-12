package com.plexcinema.data.security

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.SecretRedactor
import javax.inject.Inject
import javax.inject.Singleton

data class SecretValidationReport(
    val aesGcmRoundtripOk: Boolean?,
    val persistenceAfterRestartOk: Boolean?,
    val headerRedactionOk: Boolean,
    val queryRedactionOk: Boolean,
    val detail: String
) {
    companion object {
        fun initial(): SecretValidationReport {
            val (hdrOk, qryOk) = checkRedaction("sentinel-check-123")
            return SecretValidationReport(
                aesGcmRoundtripOk = null,
                persistenceAfterRestartOk = null,
                headerRedactionOk = hdrOk,
                queryRedactionOk = qryOk,
                detail = AppText.pick("Bereit: Testwert speichern, Prozess neu starten und prüfen.", "Ready: store a test value, restart the process and check.")
            )
        }

        internal fun checkRedaction(sampleValue: String): Pair<Boolean, Boolean> {
            val headerRedacted = SecretRedactor.redactHeader("X-Plex-Token", sampleValue)
            val apiHeaderRedacted = SecretRedactor.redactHeader("X-Api-Key", sampleValue)
            val headerOk = !headerRedacted.contains(sampleValue) &&
                !apiHeaderRedacted.contains(sampleValue) &&
                headerRedacted == "***REDACTED***"

            val urlSample = "https://example.plex.direct:32400/library/sections?X-Plex-Token=$sampleValue&apiKey=$sampleValue"
            val queryRedacted = SecretRedactor.redactUrlOrText(urlSample)
            val queryOk = !queryRedacted.contains(sampleValue) &&
                queryRedacted.contains("X-Plex-Token=***REDACTED***") &&
                queryRedacted.contains("apiKey=***REDACTED***")

            return headerOk to queryOk
        }
    }
}

/**
 * Validiert echte Keystore-AES-GCM-Verschlüsselung, Persistenz nach Prozessneustart
 * sowie Header- und Query-Redaction ohne echte Zugangsdaten (ADR-006).
 */
@Singleton
class SecretPersistenceValidator @Inject constructor(
    private val secureStore: SecureStore,
    private val logger: AppLogger
) {
    private val sentinelKey = "adr006_persistence_sentinel"
    private val sentinelValue = "plexflix-adr006-test-sentinel-v1"

    suspend fun writeTestSentinel(): SecretValidationReport {
        secureStore.putSecret(sentinelKey, sentinelValue)
        val roundtrip = secureStore.getSecret(sentinelKey) == sentinelValue
        val (hdrOk, qryOk) = SecretValidationReport.checkRedaction(sentinelValue)
        logger.i("ADR006", "writeTestSentinel aesGcmRoundtrip=$roundtrip headerRedaction=$hdrOk queryRedaction=$qryOk")
        return SecretValidationReport(
            aesGcmRoundtripOk = roundtrip,
            persistenceAfterRestartOk = null,
            headerRedactionOk = hdrOk,
            queryRedactionOk = qryOk,
            detail = AppText.pick("Test-Sentinel verschlüsselt gespeichert. Jetzt App-Prozess beenden & neu starten.", "Test sentinel stored encrypted. Now stop & restart the app process.")
        )
    }

    suspend fun verifyAfterRestart(): SecretValidationReport {
        val decrypted = secureStore.getSecret(sentinelKey)
        val persisted = decrypted == sentinelValue
        val (hdrOk, qryOk) = SecretValidationReport.checkRedaction(sentinelValue)
        val detail = if (persisted) {
            AppText.pick("Persistenz nach Prozessneustart bestätigt (AES-256-GCM entschlüsselt, Klartext nicht geloggt).", "Persistence after process restart confirmed (AES-256-GCM decrypted, plaintext not logged).")
        } else {
            AppText.pick("Kein gespeicherter Test-Sentinel gefunden oder Entschlüsselung fehlgeschlagen.", "No stored test sentinel found or decryption failed.")
        }
        logger.i("ADR006", "verifyAfterRestart persistence=$persisted aesGcmRoundtrip=$persisted headerRedaction=$hdrOk queryRedaction=$qryOk")
        return SecretValidationReport(
            aesGcmRoundtripOk = persisted,
            persistenceAfterRestartOk = persisted,
            headerRedactionOk = hdrOk,
            queryRedactionOk = qryOk,
            detail = detail
        )
    }
}
