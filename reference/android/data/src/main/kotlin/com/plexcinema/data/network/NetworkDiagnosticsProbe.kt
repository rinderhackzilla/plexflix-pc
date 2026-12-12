package com.plexcinema.data.network

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppLogger
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

enum class ProbeStatus { PENDING, SUCCESS, FAILED }

data class StageResult(
    val status: ProbeStatus,
    val detail: String
)

data class PlexDirectDiagnosticResult(
    val targetHost: String?,
    val targetPort: Int?,
    val dns: StageResult,
    val tcp: StageResult,
    val tls: StageResult,
    val https: StageResult
) {
    companion object {
        fun pending(): PlexDirectDiagnosticResult = PlexDirectDiagnosticResult(
            targetHost = null,
            targetPort = null,
            dns = StageResult(ProbeStatus.PENDING, AppText.pick("Ausstehend (reale PMS-Adresse / plex.direct-Host erforderlich)", "Pending (real PMS address / plex.direct host required)")),
            tcp = StageResult(ProbeStatus.PENDING, AppText.pick("Ausstehend", "Pending")),
            tls = StageResult(ProbeStatus.PENDING, AppText.pick("Ausstehend (ohne Trust-All, volle SAN-/Kettenprüfung)", "Pending (no trust-all, full SAN/chain check)")),
            https = StageResult(ProbeStatus.PENDING, AppText.pick("Ausstehend", "Pending"))
        )
    }
}

/**
 * Führt echte DNS-, TCP-, TLS- (inkl. Hostname/SAN & Gültigkeit) und HTTPS-Prüfungen durch (ADR-005).
 * Deaktiviert niemals Zertifikatsprüfungen und nutzt kein Trust-All.
 */
@Singleton
class NetworkDiagnosticsProbe @Inject constructor(
    private val dispatchers: AppDispatchers,
    private val logger: AppLogger
) {
    suspend fun probeHttpsEndpoint(
        host: String,
        port: Int = 32400,
        path: String = "/identity",
        timeoutMs: Int = 5000
    ): PlexDirectDiagnosticResult = probeHttpsEndpointWithTls(
        host = host,
        port = port,
        path = path,
        timeoutMs = timeoutMs,
        sslSocketFactoryOverride = null,
        httpsClientOverride = null
    )

    internal suspend fun probeHttpsEndpointWithTls(
        host: String,
        port: Int = 32400,
        path: String = "/identity",
        timeoutMs: Int = 5000,
        sslSocketFactoryOverride: SSLSocketFactory? = null,
        httpsClientOverride: OkHttpClient? = null
    ): PlexDirectDiagnosticResult = withContext(dispatchers.io) {
        val cleanHost = host.trim()
        require(cleanHost.isNotBlank()) { AppText.pick("Hostname darf nicht leer sein.", "Hostname must not be empty.") }

        // 1. DNS-Auflösung
        val addresses = try {
            InetAddress.getAllByName(cleanHost).toList()
        } catch (t: Throwable) {
            logger.w("ADR005", "DNS fehlgeschlagen für $cleanHost: ${t.message}")
            return@withContext PlexDirectDiagnosticResult(
                targetHost = cleanHost,
                targetPort = port,
                dns = StageResult(ProbeStatus.FAILED, AppText.pick("DNS fehlgeschlagen: ${t::class.simpleName} - ${t.message}", "DNS failed: ${t::class.simpleName} - ${t.message}")),
                tcp = StageResult(ProbeStatus.PENDING, AppText.pick("Übersprungen (DNS fehlgeschlagen)", "Skipped (DNS failed)")),
                tls = StageResult(ProbeStatus.PENDING, AppText.pick("Übersprungen", "Skipped")),
                https = StageResult(ProbeStatus.PENDING, AppText.pick("Übersprungen", "Skipped"))
            )
        }
        val ipList = addresses.joinToString(", ") { it.hostAddress ?: "?" }
        val dnsRes = StageResult(ProbeStatus.SUCCESS, AppText.pick("Aufgelöst: $ipList", "Resolved: $ipList"))

        // 2. TCP-Verbindung
        val primaryIp = addresses.first()
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(primaryIp, port), timeoutMs)
            }
        } catch (t: Throwable) {
            logger.w("ADR005", "TCP fehlgeschlagen zu $cleanHost:$port: ${t.message}")
            return@withContext PlexDirectDiagnosticResult(
                targetHost = cleanHost,
                targetPort = port,
                dns = dnsRes,
                tcp = StageResult(ProbeStatus.FAILED, AppText.pick("TCP fehlgeschlagen ($ipList:$port): ${t.message}", "TCP failed ($ipList:$port): ${t.message}")),
                tls = StageResult(ProbeStatus.PENDING, AppText.pick("Übersprungen (TCP fehlgeschlagen)", "Skipped (TCP failed)")),
                https = StageResult(ProbeStatus.PENDING, AppText.pick("Übersprungen", "Skipped"))
            )
        }
        val tcpRes = StageResult(ProbeStatus.SUCCESS, AppText.pick("Verbunden mit ${primaryIp.hostAddress}:$port", "Connected to ${primaryIp.hostAddress}:$port"))

        // 3. TLS-Handshake + Zertifikatskette + Hostname/SAN-Prüfung + Gültigkeit
        val tlsRes = try {
            val factory = sslSocketFactoryOverride ?: (SSLSocketFactory.getDefault() as SSLSocketFactory)
            (factory.createSocket(cleanHost, port) as SSLSocket).use { sslSocket ->
                sslSocket.soTimeout = timeoutMs
                val params = SSLParameters().apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                }
                sslSocket.sslParameters = params
                sslSocket.startHandshake()

                val certs = sslSocket.session.peerCertificates
                val leaf = certs.firstOrNull() as? X509Certificate
                    ?: error(AppText.pick("Kein X509-Leaf-Zertifikat erhalten", "No X509 leaf certificate received"))
                leaf.checkValidity()
                val protocol = sslSocket.session.protocol
                val issuer = leaf.issuerX500Principal.name
                StageResult(
                    ProbeStatus.SUCCESS,
                    AppText.pick("TLS $protocol OK · Kette=${certs.size} · Gültig bis=${leaf.notAfter} · Issuer=$issuer", "TLS $protocol OK · chain=${certs.size} · valid until=${leaf.notAfter} · issuer=$issuer")
                )
            }
        } catch (t: Throwable) {
            logger.w("ADR005", "TLS fehlgeschlagen für $cleanHost:$port: ${t.message}")
            return@withContext PlexDirectDiagnosticResult(
                targetHost = cleanHost,
                targetPort = port,
                dns = dnsRes,
                tcp = tcpRes,
                tls = StageResult(ProbeStatus.FAILED, AppText.pick("TLS/Zertifikat fehlgeschlagen: ${t::class.simpleName} - ${t.message}", "TLS/certificate failed: ${t::class.simpleName} - ${t.message}")),
                https = StageResult(ProbeStatus.PENDING, AppText.pick("Übersprungen (TLS fehlgeschlagen)", "Skipped (TLS failed)"))
            )
        }

        // 4. HTTPS-Request (Standard-OkHttp-Client ohne Trust-All, ohne Token)
        val httpsRes = try {
            val client = httpsClientOverride ?: OkHttpClient.Builder()
                .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .build()
            val normalizedPath = if (path.startsWith("/")) path else "/$path"
            val req = Request.Builder()
                .url("https://$cleanHost:$port$normalizedPath")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                StageResult(ProbeStatus.SUCCESS, "HTTPS HTTP-${resp.code} (${resp.protocol})")
            }
        } catch (t: Throwable) {
            StageResult(ProbeStatus.FAILED, AppText.pick("HTTPS fehlgeschlagen: ${t::class.simpleName} - ${t.message}", "HTTPS failed: ${t::class.simpleName} - ${t.message}"))
        }

        logger.i("ADR005", "Probe $cleanHost:$port -> DNS=${dnsRes.status}, TCP=${tcpRes.status}, TLS=${tlsRes.status}, HTTPS=${httpsRes.status}")
        PlexDirectDiagnosticResult(
            targetHost = cleanHost,
            targetPort = port,
            dns = dnsRes,
            tcp = tcpRes,
            tls = tlsRes,
            https = httpsRes
        )
    }
}
