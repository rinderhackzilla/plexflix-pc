package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.PlexExtraSource
import com.plexcinema.domain.model.PlexExtraType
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
import java.util.concurrent.TimeUnit

class PlexMediaApiExtrasTest {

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
    fun `fetchExtras parses local and licensed extras with Accept json and token header`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "size": 3,
                        "Metadata": [
                          {
                            "ratingKey": "9001",
                            "key": "/library/metadata/9001",
                            "type": "clip",
                            "subtype": "trailer",
                            "title": "Official Trailer",
                            "provider": "iva",
                            "duration": 148000,
                            "thumb": "/library/metadata/9001/thumb/1",
                            "Media": [{ "videoResolution": "1080", "container": "mp4", "Part": [{ "key": "/services/iva/assets/123/video.mp4" }] }]
                          },
                          {
                            "ratingKey": "9002",
                            "key": "/library/metadata/9002",
                            "type": "clip",
                            "subtype": "trailer",
                            "title": "Local Trailer",
                            "Media": [{ "container": "mkv", "Part": [{ "key": "/library/parts/4455/1/trailer.mkv" }] }]
                          },
                          {
                            "ratingKey": "9003",
                            "key": "/library/metadata/9003",
                            "type": "clip",
                            "subtype": "behindTheScenes",
                            "title": "Making Of"
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start()

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val base = server.url("").toString().trimEnd('/')
            val res = api.fetchExtras(base, "555", "client-1", "secret-token")

            assertTrue(res is AppResult.Success)
            val extras = (res as AppResult.Success).data
            assertEquals(3, extras.size)

            assertEquals(PlexExtraType.TRAILER, extras[0].type)
            assertEquals(PlexExtraSource.LICENSED_AUTOMATIC, extras[0].source)
            assertEquals("iva", extras[0].provider)
            assertEquals("1080", extras[0].videoResolution)

            assertEquals(PlexExtraType.TRAILER, extras[1].type)
            assertEquals(PlexExtraSource.LOCAL, extras[1].source)
            assertEquals("/library/parts/4455/1/trailer.mkv", extras[1].partKey)

            assertEquals(PlexExtraType.BEHIND_THE_SCENES, extras[2].type)

            val recorded = server.takeRequest()
            assertEquals("/library/metadata/555/extras", recorded.path)
            assertEquals("application/json", recorded.getHeader("Accept"))
            assertEquals("secret-token", recorded.getHeader("X-Plex-Token"))
        }
    }

    @Test
    fun `fetchExtras handles empty container and auth errors cleanly`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{ "MediaContainer": { "size": 0 } }"""))
            server.enqueue(MockResponse().setResponseCode(401).setBody("Unauthorized"))
            server.start()

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val base = server.url("").toString().trimEnd('/')

            val emptyRes = api.fetchExtras(base, "555", "client-1", "secret-token")
            assertTrue(emptyRes is AppResult.Success)
            assertTrue((emptyRes as AppResult.Success).data.isEmpty())

            val authRes = api.fetchExtras(base, "555", "client-1", "bad-token")
            assertTrue(authRes is AppResult.Error && authRes.error is AppError.Auth)
        }
    }
}
