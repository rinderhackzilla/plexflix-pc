package com.plexcinema.data.network

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class NetworkDiagnosticsProbeTest {

    private fun newProbe(logger: AppLogger = AppLogger()): NetworkDiagnosticsProbe =
        NetworkDiagnosticsProbe(
            dispatchers = AppDispatchers(io = Dispatchers.IO, default = Dispatchers.Default, main = Dispatchers.Unconfined),
            logger = logger
        )

    @Test
    fun `reports DNS failure cleanly without touching TLS or HTTPS`() = runBlocking {
        val probe = newProbe()
        val res = probe.probeHttpsEndpoint(host = "nonexistent.invalid.plexflix.local", port = 32400, timeoutMs = 1500)
        assertEquals(ProbeStatus.FAILED, res.dns.status)
        assertEquals(ProbeStatus.PENDING, res.tcp.status)
        assertEquals(ProbeStatus.PENDING, res.tls.status)
        assertEquals(ProbeStatus.PENDING, res.https.status)
    }

    @Test
    fun `reports PMS reachable over valid TLS and HTTPS`() = runBlocking {
        val cert = HeldCertificate.Builder()
            .commonName("localhost")
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCerts = HandshakeCertificates.Builder()
            .heldCertificate(cert)
            .build()
        val clientCerts = HandshakeCertificates.Builder()
            .addTrustedCertificate(cert.certificate)
            .build()
        val okClient = OkHttpClient.Builder()
            .sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
            .build()

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"friendlyName":"Unraid-PMS"}}"""))
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val res = newProbe().probeHttpsEndpointWithTls(
                host = "localhost",
                port = server.port,
                path = "/identity",
                timeoutMs = 3000,
                sslSocketFactoryOverride = clientCerts.sslSocketFactory(),
                httpsClientOverride = okClient
            )

            assertEquals(ProbeStatus.SUCCESS, res.dns.status)
            assertEquals(ProbeStatus.SUCCESS, res.tcp.status)
            assertEquals(ProbeStatus.SUCCESS, res.tls.status)
            assertEquals(ProbeStatus.SUCCESS, res.https.status)
            assertTrue(res.https.detail.contains("HTTP-200"))
        }
    }

    @Test
    fun `reports unreachable PMS port on TCP failure`() = runBlocking {
        val closedPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val res = newProbe().probeHttpsEndpoint(
            host = "127.0.0.1",
            port = closedPort,
            timeoutMs = 500
        )

        assertEquals(ProbeStatus.SUCCESS, res.dns.status)
        assertEquals(ProbeStatus.FAILED, res.tcp.status)
        assertEquals(ProbeStatus.PENDING, res.tls.status)
        assertEquals(ProbeStatus.PENDING, res.https.status)
    }

    @Test
    fun `reports timeout when server accepts TCP but stalls TLS handshake`() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { listener ->
            val acceptThread = thread(start = true) {
                runCatching {
                    listener.accept().use { accepted ->
                        Thread.sleep(1500)
                        accepted.close()
                    }
                }
            }
            val res = newProbe().probeHttpsEndpoint(
                host = "127.0.0.1",
                port = listener.localPort,
                timeoutMs = 250
            )
            acceptThread.join(2000)

            assertEquals(ProbeStatus.SUCCESS, res.dns.status)
            assertEquals(ProbeStatus.SUCCESS, res.tcp.status)
            assertEquals(ProbeStatus.FAILED, res.tls.status)
            assertEquals(ProbeStatus.PENDING, res.https.status)
        }
    }

    @Test
    fun `reports TLS failure on untrusted certificate without Trust-All`() = runBlocking {
        val untrustedCert = HeldCertificate.Builder()
            .commonName("localhost")
            .addSubjectAlternativeName("localhost")
            .build()
        val serverCerts = HandshakeCertificates.Builder()
            .heldCertificate(untrustedCert)
            .build()

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val res = newProbe().probeHttpsEndpoint(
                host = "localhost",
                port = server.port,
                timeoutMs = 2000
            )

            assertEquals(ProbeStatus.SUCCESS, res.dns.status)
            assertEquals(ProbeStatus.SUCCESS, res.tcp.status)
            assertEquals(ProbeStatus.FAILED, res.tls.status)
            assertEquals(ProbeStatus.PENDING, res.https.status)
        }
    }

    @Test
    fun `reports TLS hostname verification failure on invalid SAN certificate`() = runBlocking {
        val wrongHostCert = HeldCertificate.Builder()
            .commonName("other-server.plex.direct")
            .addSubjectAlternativeName("other-server.plex.direct")
            .build()
        val serverCerts = HandshakeCertificates.Builder()
            .heldCertificate(wrongHostCert)
            .build()
        val clientCerts = HandshakeCertificates.Builder()
            .addTrustedCertificate(wrongHostCert.certificate)
            .build()
        val okClient = OkHttpClient.Builder()
            .sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
            .connectTimeout(2, TimeUnit.SECONDS)
            .build()

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val res = newProbe().probeHttpsEndpointWithTls(
                host = "localhost",
                port = server.port,
                timeoutMs = 2000,
                sslSocketFactoryOverride = clientCerts.sslSocketFactory(),
                httpsClientOverride = okClient
            )

            assertEquals(ProbeStatus.SUCCESS, res.dns.status)
            assertEquals(ProbeStatus.SUCCESS, res.tcp.status)
            assertEquals(ProbeStatus.FAILED, res.tls.status)
            assertEquals(ProbeStatus.PENDING, res.https.status)
        }
    }
}
