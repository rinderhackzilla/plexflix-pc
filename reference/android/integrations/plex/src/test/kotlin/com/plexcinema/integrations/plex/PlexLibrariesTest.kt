package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class PlexLibrariesTest {

    private val dispatchers = AppDispatchers(
        io = Dispatchers.IO,
        default = Dispatchers.Default,
        main = Dispatchers.Unconfined
    )

    private fun httpsClientAndServerCert(): Pair<OkHttpClient, HandshakeCertificates> {
        val cert = HeldCertificate.Builder()
            .commonName("localhost")
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val client = OkHttpClient.Builder()
            .sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        return client to serverCerts
    }

    @Test
    fun `fetchLibrarySections parses movies and series over HTTPS with X-Plex-Token`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        val logger = AppLogger()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "size": 2,
                        "Directory": [
                          {"key":"1","title":"Filme 4K","type":"movie","agent":"tv.plex.agents.movie","scanner":"Plex Movie","language":"de-DE","updatedAt":1730000000},
                          {"key":"2","title":"Serien","type":"show","agent":"tv.plex.agents.series","scanner":"Plex TV Series","language":"de-DE","updatedAt":1730000100}
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexApiClient(client, dispatchers, logger)
            val baseUrl = "https://localhost:${server.port}"
            val res = api.fetchLibrarySections(baseUrl, "plexflix-tv-1", "real-server-token-xyz")

            assertTrue(res is AppResult.Success)
            val sections = (res as AppResult.Success).data
            assertEquals(2, sections.size)
            assertEquals("1", sections[0].id)
            assertEquals("Filme 4K", sections[0].title)
            assertEquals("movie", sections[0].type)
            assertEquals("2", sections[1].id)
            assertEquals("Serien", sections[1].title)
            assertEquals("show", sections[1].type)

            val recorded = server.takeRequest()
            assertEquals("/library/sections", recorded.path)
            assertEquals("application/json", recorded.getHeader("Accept"))
            assertEquals("real-server-token-xyz", recorded.getHeader("X-Plex-Token"))
            assertFalse(logger.snapshot().joinToString("\n") { it.message }.contains("real-server-token-xyz"))
        }
    }

    @Test
    fun `fetchLibrarySections drops music libraries`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"MediaContainer":{"size":3,"Directory":[
                      {"key":"1","title":"Filme","type":"movie"},
                      {"key":"3","title":"Musik","type":"artist"},
                      {"key":"4","title":"Serien","type":"show"}]}}"""
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexApiClient(client, dispatchers, AppLogger())
            val res = api.fetchLibrarySections("https://localhost:${server.port}", "cid", "tok")
            assertTrue(res is AppResult.Success)
            assertEquals(listOf("1", "4"), (res as AppResult.Success).data.map { it.id })
        }
    }

    @Test
    fun `fetchLibrarySections handles empty Directory list cleanly`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"size":0,"Directory":[]}}""")
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexApiClient(client, dispatchers, AppLogger())
            val res = api.fetchLibrarySections("https://localhost:${server.port}", "cid", "tok")
            assertTrue(res is AppResult.Success)
            assertTrue((res as AppResult.Success).data.isEmpty())
        }
    }

    @Test
    fun `fetchLibrarySections reports errors on malformed JSON, HTTP 401, HTTP 500 and network failure`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(MockResponse().setResponseCode(200).setBody("{not-valid-json"))
            server.enqueue(MockResponse().setResponseCode(401).setBody("Unauthorized"))
            server.enqueue(MockResponse().setResponseCode(500).setBody("Server Error"))
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexApiClient(client, dispatchers, AppLogger())
            val baseUrl = "https://localhost:${server.port}"

            val malformed = api.fetchLibrarySections(baseUrl, "cid", "tok")
            assertTrue(malformed is AppResult.Error && malformed.error is AppError.Unknown)

            val unauth = api.fetchLibrarySections(baseUrl, "cid", "tok")
            assertTrue(unauth is AppResult.Error && unauth.error is AppError.Auth)

            val serverErr = api.fetchLibrarySections(baseUrl, "cid", "tok")
            assertTrue(serverErr is AppResult.Error && serverErr.error is AppError.Network)

            server.shutdown()
            val netErr = api.fetchLibrarySections(baseUrl, "cid", "tok")
            assertTrue(netErr is AppResult.Error && netErr.error is AppError.Network)
        }
    }
}
