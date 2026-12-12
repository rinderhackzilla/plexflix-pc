package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppDispatchers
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class PlexPlaybackLogoTest {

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
    fun `movie resolves clearLogo and episode resolves parentSeriesRatingKey and episodeDisplayLine`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [{
                          "ratingKey": "100",
                          "title": "Avengers: Endgame",
                          "type": "movie",
                          "Image": [{ "type": "clearLogo", "url": "/library/metadata/100/clearLogo/1" }],
                          "Media": [{ "Part": [{ "id": 1, "key": "/library/parts/1/1/file.mkv" }] }]
                        }]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [{
                          "ratingKey": "200",
                          "title": "The Last Door",
                          "type": "episode",
                          "grandparentTitle": "Elle",
                          "grandparentRatingKey": "50",
                          "parentIndex": 2,
                          "index": 4,
                          "Image": [{ "type": "clearLogo", "url": "/library/metadata/200/episodeLogo/1" }],
                          "Media": [{ "Part": [{ "id": 2, "key": "/library/parts/2/1/ep.mkv" }] }]
                        }]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [{
                          "ratingKey": "201",
                          "title": "Pilot Only",
                          "type": "episode",
                          "grandparentTitle": "Show X",
                          "grandparentRatingKey": "51",
                          "Media": [{ "Part": [{ "id": 3, "key": "/library/parts/3/1/ep.mkv" }] }]
                        }]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start()

            val api = PlexPlaybackApi(client, dispatchers, AppLogger())
            val base = server.url("").toString().trimEnd('/')

            val moviePart = (api.fetchPlayableMediaPart(base, "100", "cid", "tok") as AppResult.Success).data
            assertTrue(moviePart.logoUrl?.contains("clearLogo") == true)
            assertNull(moviePart.parentSeriesRatingKey)
            assertNull(moviePart.episodeDisplayLine)

            val session = api.buildDirectPlaySession(base, "srv", "s1", "cid", "tok", moviePart, null, 0L)
            assertEquals(moviePart.logoUrl, session.logoUrl)

            val epPart = (api.fetchPlayableMediaPart(base, "200", "cid", "tok") as AppResult.Success).data
            assertNull(epPart.logoUrl) // Episode must use parent series logo, never episode-specific image
            assertEquals("50", epPart.parentSeriesRatingKey)
            assertEquals("S02 · E04 – The Last Door", epPart.episodeDisplayLine)
            assertEquals(2, epPart.seasonNumber)
            assertEquals(4, epPart.episodeNumber)
            assertNull(moviePart.seasonNumber)

            val missingNumPart = (api.fetchPlayableMediaPart(base, "201", "cid", "tok") as AppResult.Success).data
            assertEquals("Pilot Only", missingNumPart.episodeDisplayLine)
        }
    }
}
