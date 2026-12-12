package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexMediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class PlexContextualActionsApiTest {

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
    fun `markWatched markUnwatched and removeFromContinueWatching send PUT with token in header only`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(MockResponse().setResponseCode(200))
            server.enqueue(MockResponse().setResponseCode(200))
            server.enqueue(MockResponse().setResponseCode(200))
            server.start()

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val baseUrl = server.url("/").toString().trimEnd('/')

            val r1 = api.markWatched(baseUrl, "101", "cid-1", "secret-tok-123")
            val r2 = api.markUnwatched(baseUrl, "101", "cid-1", "secret-tok-123")
            val r3 = api.removeFromContinueWatching(baseUrl, "602", "cid-1", "secret-tok-123")

            assertTrue(r1 is AppResult.Success)
            assertTrue(r2 is AppResult.Success)
            assertTrue(r3 is AppResult.Success)

            val req1 = server.takeRequest()
            assertEquals("PUT", req1.method)
            assertEquals("/:/scrobble", req1.requestUrl?.encodedPath)
            assertEquals("101", req1.requestUrl?.queryParameter("key"))
            assertEquals("com.plexapp.plugins.library", req1.requestUrl?.queryParameter("identifier"))
            assertNull(req1.requestUrl?.queryParameter("X-Plex-Token"))
            assertFalse(req1.path.orEmpty().contains("secret-tok-123"))
            assertEquals("secret-tok-123", req1.getHeader("X-Plex-Token"))

            val req2 = server.takeRequest()
            assertEquals("PUT", req2.method)
            assertEquals("/:/unscrobble", req2.requestUrl?.encodedPath)
            assertEquals("101", req2.requestUrl?.queryParameter("key"))
            assertEquals("com.plexapp.plugins.library", req2.requestUrl?.queryParameter("identifier"))
            assertNull(req2.requestUrl?.queryParameter("X-Plex-Token"))
            assertEquals("secret-tok-123", req2.getHeader("X-Plex-Token"))

            val req3 = server.takeRequest()
            assertEquals("PUT", req3.method)
            assertEquals("/actions/removeFromContinueWatching", req3.requestUrl?.encodedPath)
            assertEquals("602", req3.requestUrl?.queryParameter("ratingKey"))
            assertNull(req3.requestUrl?.queryParameter("X-Plex-Token"))
            assertEquals("secret-tok-123", req3.getHeader("X-Plex-Token"))
        }
    }

    @Test
    fun `cleartext HTTP is blocked and HTTP errors map cleanly`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        val api = PlexMediaApi(client, dispatchers, AppLogger())

        val cleartext = api.removeFromContinueWatching("http://192.168.250.69:32400", "602", "cid", "tok")
        assertTrue(cleartext is AppResult.Error && cleartext.error is AppError.CleartextBlocked)

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(500))
            server.start()

            val baseUrl = server.url("/").toString().trimEnd('/')
            val authErr = api.markWatched(baseUrl, "101", "cid", "tok")
            val notFound = api.markUnwatched(baseUrl, "101", "cid", "tok")
            val serverErr = api.removeFromContinueWatching(baseUrl, "602", "cid", "tok")

            assertTrue(authErr is AppResult.Error && authErr.error is AppError.Auth)
            assertTrue(notFound is AppResult.Error && notFound.error is AppError.NotFound)
            assertTrue(serverErr is AppResult.Error && serverErr.error is AppError.Network)
        }
    }

    @Test
    fun `fetchContinueWatching maps PlexMediaKind and EpisodeContext without breaking MediaItem identity`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "501",
                            "type": "movie",
                            "title": "Dune: Part Two",
                            "viewCount": 0,
                            "duration": 9960000,
                            "viewOffset": 4980000
                          },
                          {
                            "ratingKey": "602",
                            "type": "episode",
                            "title": "Episode Three",
                            "grandparentTitle": "Severance",
                            "grandparentRatingKey": "600",
                            "parentRatingKey": "601",
                            "parentIndex": 2,
                            "index": 3,
                            "viewCount": 1,
                            "duration": 3600000,
                            "viewOffset": 1800000
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start()

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchContinueWatching(server.url("/").toString().trimEnd('/'), "srv-1", "cid", "tok")
            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            assertEquals(2, items.size)

            val movie = items.first { it.id == "501" }
            assertEquals(MediaType.MOVIE, movie.type)
            assertEquals(PlexMediaKind.MOVIE, movie.mediaKind)
            assertEquals("501", movie.effectiveActionRatingKey)
            assertNull(movie.episodeContext)

            val ep = items.first { it.id == "600" }
            assertEquals(MediaType.SERIES, ep.type)
            assertEquals("600", ep.id)
            assertEquals("602", ep.playableRatingKey)
            assertEquals(PlexMediaKind.EPISODE, ep.mediaKind)
            assertEquals("602", ep.effectiveActionRatingKey)
            val ctx = ep.episodeContext
            assertNotNull(ctx)
            assertEquals("602", ctx?.episodeRatingKey)
            assertEquals("600", ctx?.seriesRatingKey)
            assertEquals("601", ctx?.seasonRatingKey)
            assertEquals(2, ctx?.seasonNumber)
            assertEquals(3, ctx?.episodeNumber)
        }
    }
}
