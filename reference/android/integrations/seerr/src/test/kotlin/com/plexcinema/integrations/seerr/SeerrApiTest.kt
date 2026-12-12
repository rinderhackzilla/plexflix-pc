package com.plexcinema.integrations.seerr

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppResult
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeerrApiTest {

    private val client = OkHttpClient()

    @Test
    fun `status parses server version and rejects missing version`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"version":"3.5.2"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"version":""}"""))
            server.enqueue(MockResponse().setResponseCode(404))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)

            val ok = api.status(base)
            assertTrue(ok is AppResult.Success)
            assertEquals("3.5.2", (ok as AppResult.Success).data.version)

            val missing = api.status(base)
            assertTrue(missing is AppResult.Error)

            val notFound = api.status(base)
            assertTrue(notFound is AppResult.Error && notFound.error is AppError.NotFound)
        }
    }

    @Test
    fun `authenticatePlex extracts connect_sid cookie and plexUsername without leaking secrets on error`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Set-Cookie", "connect.sid=s%3AsuperSecretCookieValue; Path=/; HttpOnly")
                    .setBody("""{"id":1,"plexUsername":"Rinderhack"}""")
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"id":1,"plexUsername":"Rinderhack"}""")
            )
            server.enqueue(MockResponse().setResponseCode(401))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)

            val secretToken = "PLEX_TOP_SECRET_TOKEN_999"
            val ok = api.authenticatePlex(base, secretToken)
            assertTrue(ok is AppResult.Success)
            val auth = (ok as AppResult.Success).data
            assertEquals("connect.sid=s%3AsuperSecretCookieValue", auth.sessionCookie)
            assertEquals("Rinderhack", auth.username)

            val noCookie = api.authenticatePlex(base, secretToken)
            assertTrue(noCookie is AppResult.Error && noCookie.error is AppError.Auth)
            assertFalse((noCookie as AppResult.Error).error.message.contains(secretToken))

            val rejected = api.authenticatePlex(base, secretToken)
            assertTrue(rejected is AppResult.Error && rejected.error is AppError.Auth)
            assertFalse((rejected as AppResult.Error).error.message.contains(secretToken))
        }
    }

    @Test
    fun `currentUser resolves username, maps 401 to Auth and 403 to a non-auth error (R1)`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"plexUsername":"Rinderhack"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"username":"FallbackUser"}"""))
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setResponseCode(403))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)
            val cookie = "connect.sid=expired-cookie-12345"

            assertEquals("Rinderhack", (api.currentUser(base, cookie) as AppResult.Success).data)
            assertEquals("FallbackUser", (api.currentUser(base, cookie) as AppResult.Success).data)

            val expired401 = api.currentUser(base, cookie)
            assertTrue(expired401 is AppResult.Error && expired401.error is AppError.Auth)
            assertFalse((expired401 as AppResult.Error).error.message.contains("expired-cookie-12345"))

            val forbidden403 = api.currentUser(base, cookie)
            assertTrue(forbidden403 is AppResult.Error && forbidden403.error is AppError.Unknown)
            assertFalse((forbidden403 as AppResult.Error).error.message.contains("expired-cookie-12345"))
        }
    }

    @Test
    fun `K1 multi word search sends spaces as %20, A5 a rejected query (400) is an error, not no hits`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"results":[{"id":969681,"mediaType":"movie","title":"Spider-Man: Brand New Day","releaseDate":"2026-07-29"}]}"""))
            server.enqueue(MockResponse().setResponseCode(400))
            server.enqueue(MockResponse().setResponseCode(500))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)

            val res = api.search(base, "connect.sid=valid", "Brand New Day")
            assertEquals(listOf(969681L), (res as AppResult.Success).data.map { it.tmdbId })
            val path = server.takeRequest().path.orEmpty()
            assertTrue(path, path.startsWith("/api/v1/search?query=Brand%20New%20Day&language=de"))
            assertFalse(path, path.contains("+"))

            val rejected = api.search(base, "connect.sid=valid", "Stolz & Vorurteil")
            assertTrue(rejected is AppResult.Error && rejected.error !is AppError.Auth)
            assertTrue(server.takeRequest().path.orEmpty().startsWith("/api/v1/search?query=Stolz%20%26%20Vorurteil&"))

            // A server error stays an error as well.
            assertTrue(api.search(base, "connect.sid=valid", "dune") is AppResult.Error)
        }
    }

    @Test
    fun `search parses movies and tv shows, filters persons, and maps expired session to Auth error`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "results": [
                        {
                          "id": 438631,
                          "mediaType": "movie",
                          "title": "Dune",
                          "releaseDate": "2021-09-15",
                          "overview": "Arrakis",
                          "posterPath": "/dune.jpg",
                          "backdropPath": null,
                          "mediaInfo": { "status": 5, "requests": [] }
                        },
                        {
                          "id": 90228,
                          "mediaType": "tv",
                          "name": "Dune: Prophecy",
                          "firstAirDate": "2024-11-17",
                          "overview": "Bene Gesserit",
                          "posterPath": "",
                          "backdropPath": "/prophecy-bg.jpg",
                          "mediaInfo": { "status": 1, "requests": [{"id": 7}] }
                        },
                        {
                          "id": 111,
                          "mediaType": "person",
                          "name": "Denis Villeneuve"
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(MockResponse().setResponseCode(401))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)

            val res = api.search(base, "connect.sid=valid", "dune")
            assertTrue(res is AppResult.Success)
            val list = (res as AppResult.Success).data
            assertEquals(2, list.size)
            assertEquals(438631L, list[0].tmdbId)
            assertEquals("/dune.jpg", list[0].posterPath)
            assertEquals(null, list[0].backdropPath)
            assertEquals(5, list[0].availabilityCode)
            assertFalse(list[0].hasRequests)
            assertEquals("tv", list[1].mediaType)
            assertEquals(2024, list[1].year)
            assertEquals(null, list[1].posterPath)
            assertEquals("/prophecy-bg.jpg", list[1].backdropPath)
            assertTrue(list[1].hasRequests)

            val expired = api.search(base, "connect.sid=expired", "dune")
            assertTrue(expired is AppResult.Error && expired.error is AppError.Auth)
        }
    }

    @Test
    fun `search distinguishes active requests (1,2) from declined, failed, and completed requests (3,4,5)`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "results": [
                        {
                          "id": 1001,
                          "mediaType": "movie",
                          "title": "Pending Film",
                          "mediaInfo": { "status": 1, "requests": [{"id": 1, "status": 1}] }
                        },
                        {
                          "id": 1002,
                          "mediaType": "movie",
                          "title": "Approved Film",
                          "mediaInfo": { "status": 1, "requests": [{"id": 2, "status": 2}] }
                        },
                        {
                          "id": 1003,
                          "mediaType": "movie",
                          "title": "Declined Film",
                          "mediaInfo": { "status": 1, "requests": [{"id": 3, "status": 3}] }
                        },
                        {
                          "id": 1004,
                          "mediaType": "tv",
                          "name": "Failed Series",
                          "mediaInfo": { "status": 1, "requests": [{"id": 4, "status": 4}] }
                        },
                        {
                          "id": 1005,
                          "mediaType": "movie",
                          "title": "Completed Without MediaStatus",
                          "mediaInfo": { "status": 1, "requests": [{"id": 5, "status": 5}] }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)

            val res = api.search(base, "connect.sid=valid", "test")
            assertTrue(res is AppResult.Success)
            val list = (res as AppResult.Success).data
            assertEquals(5, list.size)
            assertTrue(list[0].hasRequests)  // status=1 PENDING -> aktiv
            assertTrue(list[1].hasRequests)  // status=2 APPROVED -> aktiv
            assertFalse(list[2].hasRequests) // status=3 DECLINED -> nicht aktiv
            assertFalse(list[3].hasRequests) // status=4 FAILED -> nicht aktiv
            assertFalse(list[4].hasRequests) // status=5 COMPLETED -> nicht aktiv
        }
    }

    @Test
    fun `createRequest sends valid movie and tv payloads with seasons all and maps response status`() = runBlocking {
        MockWebServer().use { server ->
            // 1. Movie request -> 201 Created (PENDING)
            server.enqueue(
                MockResponse().setResponseCode(201).setBody(
                    """{"id":101,"status":1,"media":{"status":2}}"""
                )
            )
            // 2. TV series request -> 201 Created (auto-approved PROCESSING)
            server.enqueue(
                MockResponse().setResponseCode(201).setBody(
                    """{"id":102,"status":2,"media":{"status":3}}"""
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)

            val movieRes = api.createRequest(base, "connect.sid=valid", 438631L, "movie", is4k = false)
            assertTrue(movieRes is AppResult.Success)
            assertEquals(2, (movieRes as AppResult.Success).data)
            val movieReq = server.takeRequest()
            assertEquals("POST", movieReq.method)
            assertEquals("/api/v1/request", movieReq.path)
            assertEquals("connect.sid=valid", movieReq.getHeader("Cookie"))
            val movieBody = movieReq.body.readUtf8()
            assertTrue(movieBody.contains("\"mediaType\":\"movie\""))
            assertTrue(movieBody.contains("\"mediaId\":438631"))
            assertFalse(movieBody.contains("\"seasons\""))

            val tvRes = api.createRequest(base, "connect.sid=valid", 90228L, "tv", is4k = false)
            assertTrue(tvRes is AppResult.Success)
            assertEquals(3, (tvRes as AppResult.Success).data)
            val tvReq = server.takeRequest()
            assertEquals("POST", tvReq.method)
            assertEquals("/api/v1/request", tvReq.path)
            val tvBody = tvReq.body.readUtf8()
            assertTrue(tvBody.contains("\"mediaType\":\"tv\""))
            assertTrue(tvBody.contains("\"mediaId\":90228"))
            assertTrue(tvBody.contains("\"seasons\":\"all\""))
        }
    }

    @Test
    fun `createRequest handles 409 conflict, 403 forbidden, 401 auth, 500 server error, invalid tmdbId, and network error`() = runBlocking {
        val api = SeerrApi(client)

        // Invalid TMDB ID -> rejected locally without HTTP call
        val invalidId = api.createRequest("http://127.0.0.1:1", "connect.sid=valid", 0L, "movie")
        assertTrue(invalidId is AppResult.Error && invalidId.error is AppError.Unknown)

        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(409).setBody("""{"message":"Request already exists"}"""))
            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"message":"Forbidden"}"""))
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"Unauthorized"}"""))
            server.enqueue(MockResponse().setResponseCode(500).setBody("""{"message":"Internal error"}"""))
            server.start()
            val base = server.url("").toString().trimEnd('/')

            val conflict = api.createRequest(base, "connect.sid=valid", 550L, "movie")
            assertTrue(conflict is AppResult.Error && conflict.error is AppError.Unknown)
            assertTrue((conflict as AppResult.Error).error.message.contains("bereits", ignoreCase = true))

            val forbidden = api.createRequest(base, "connect.sid=valid", 550L, "movie")
            assertTrue(forbidden is AppResult.Error && forbidden.error is AppError.Unknown)
            assertTrue((forbidden as AppResult.Error).error.message.contains("Berechtigung", ignoreCase = true))

            val unauthorized = api.createRequest(base, "connect.sid=expired", 550L, "movie")
            assertTrue(unauthorized is AppResult.Error && unauthorized.error is AppError.Auth)

            val serverErr = api.createRequest(base, "connect.sid=valid", 550L, "movie")
            assertTrue(serverErr is AppResult.Error && serverErr.error is AppError.Network)
        }

        // Unreachable server -> Network error
        val networkErr = api.createRequest("http://127.0.0.1:1", "connect.sid=valid", 550L, "movie")
        assertTrue(networkErr is AppResult.Error && networkErr.error is AppError.Network)
    }

    @Test
    fun `tvSeasons parses regular seasons, Specials last, merges active requests and ignores declined requests`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 90228,
                      "name": "Dune: Prophecy",
                      "seasons": [
                        {"seasonNumber": 0, "name": "Specials", "episodeCount": 2},
                        {"seasonNumber": 1, "name": "Staffel 1", "episodeCount": 6},
                        {"seasonNumber": 2, "name": "Staffel 2", "episodeCount": 8},
                        {"seasonNumber": 3, "name": "Staffel 3", "episodeCount": 8}
                      ],
                      "mediaInfo": {
                        "status": 4,
                        "seasons": [
                          {"seasonNumber": 1, "status": 5}
                        ],
                        "requests": [
                          {"id": 10, "status": 1, "seasons": [{"seasonNumber": 2, "status": 1}]},
                          {"id": 11, "status": 3, "seasons": [{"seasonNumber": 3, "status": 2}]}
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)

            val res = api.tvSeasons(base, "connect.sid=valid", 90228L)
            assertTrue(res is AppResult.Success)
            val seasons = (res as AppResult.Success).data
            // Regular seasons 1, 2, 3 first, Specials (0) last
            assertEquals(listOf(1, 2, 3, 0), seasons.map { it.seasonNumber })
            assertEquals(5, seasons[0].statusCode) // Season 1 AVAILABLE
            assertEquals(2, seasons[1].statusCode) // Season 2 PENDING (active request)
            assertEquals(1, seasons[2].statusCode) // Season 3 UNKNOWN (declined request ignored!)
            assertEquals(1, seasons[3].statusCode) // Season 0 Specials UNKNOWN
        }
    }

    /** Synthetic (no live sample with an empty announced season in SE0). */
    @Test
    fun `tvSeasons hides announced seasons without episodes and reads approved request seasons as processing`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 1, "name": "Serie",
                      "seasons": [
                        {"seasonNumber": 1, "name": "Staffel 1", "episodeCount": 10},
                        {"seasonNumber": 2, "name": "Staffel 2", "episodeCount": 0}
                      ],
                      "mediaInfo": {
                        "status": 3, "seasons": [],
                        "requests": [{"status": 2, "seasons": [{"seasonNumber": 1, "status": 2}, {"seasonNumber": 2, "status": 2}]}]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start()
            val res = SeerrApi(client).tvSeasons(server.url("").toString().trimEnd('/'), "connect.sid=valid", 1L)
            val seasons = (res as AppResult.Success).data
            assertEquals(listOf(1), seasons.map { it.seasonNumber })
            assertEquals(3, seasons.single().statusCode) // PROCESSING, not the request code 2 read as PENDING
        }
    }

    @Test
    fun `createRequest sends explicit season number arrays for single, multiple, and Specials and rejects empty list`() = runBlocking {
        val api = SeerrApi(client)
        assertTrue(api.createRequest("http://127.0.0.1:1", "connect.sid=v", 90228L, "tv", seasons = emptyList()) is AppResult.Error)
        assertTrue(api.createRequest("http://127.0.0.1:1", "connect.sid=v", 90228L, "tv", seasons = listOf(-1)) is AppResult.Error)

        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(201).setBody("""{"id":201,"status":1,"media":{"status":2}}"""))
            server.enqueue(MockResponse().setResponseCode(201).setBody("""{"id":202,"status":2,"media":{"status":3}}"""))
            server.start()
            val base = server.url("").toString().trimEnd('/')

            // Single season
            val single = api.createRequest(base, "connect.sid=valid", 90228L, "tv", seasons = listOf(2))
            assertTrue(single is AppResult.Success && (single as AppResult.Success).data == 2)
            assertTrue(server.takeRequest().body.readUtf8().contains("\"seasons\":[2]"))

            // Multiple seasons + Specials (deduplicated & sorted)
            val multi = api.createRequest(base, "connect.sid=valid", 90228L, "tv", seasons = listOf(3, 0, 1, 3))
            assertTrue(multi is AppResult.Success && (multi as AppResult.Success).data == 3)
            assertTrue(server.takeRequest().body.readUtf8().contains("\"seasons\":[0,1,3]"))
        }
    }

    @Test
    fun `R1 unreadable body is Unknown, server error is Network, neither is Auth`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody("<html>proxy login</html>"))
            server.enqueue(MockResponse().setResponseCode(500))
            server.enqueue(MockResponse().setResponseCode(403))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)
            val cookie = "connect.sid=c1"

            val unreadable = api.currentUser(base, cookie)
            assertTrue(unreadable is AppResult.Error && unreadable.error is AppError.Unknown)
            val serverError = api.currentUser(base, cookie)
            assertTrue(serverError is AppResult.Error && serverError.error is AppError.Network)
            val forbiddenList = api.discoverTrending(base, cookie)
            assertTrue(forbiddenList is AppResult.Error && forbiddenList.error !is AppError.Auth)
        }
    }

    @Test
    fun `trending loads three pages, dedups, and keeps loaded pages when a later page fails`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(trendingPage(listOf("movie" to 1L, "tv" to 2L, "person" to 3L), totalPages = 10))
            server.enqueue(trendingPage(listOf("tv" to 2L, "tv" to 4L), totalPages = 10))
            server.enqueue(trendingPage(listOf("tv" to 5L), totalPages = 10))
            // Second run: page 2 fails, page 1 stays.
            server.enqueue(trendingPage(listOf("tv" to 7L), totalPages = 10))
            server.enqueue(MockResponse().setResponseCode(500))
            // Third run: page 1 fails, the whole call fails.
            server.enqueue(MockResponse().setResponseCode(500))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)

            val three = api.discoverTrending(base, "c") as AppResult.Success
            assertEquals(listOf("movie" to 1L, "tv" to 2L, "tv" to 4L, "tv" to 5L), three.data.map { it.mediaType to it.tmdbId })
            assertEquals("/api/v1/discover/trending?page=1&language=de", server.takeRequest().path)
            assertEquals("/api/v1/discover/trending?page=2&language=de", server.takeRequest().path)
            assertEquals("/api/v1/discover/trending?page=3&language=de", server.takeRequest().path)

            val partial = api.discoverTrending(base, "c") as AppResult.Success
            assertEquals(listOf(7L), partial.data.map { it.tmdbId })
            assertTrue(api.discoverTrending(base, "c") is AppResult.Error)
        }
    }

    @Test
    fun `trending stops at the last page Seerr reports`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(trendingPage(listOf("tv" to 1L), totalPages = 1))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val res = SeerrApi(client).discoverTrending(base, "c") as AppResult.Success
            assertEquals(1, res.data.size)
            assertEquals(1, server.requestCount)
        }
    }

    private fun trendingPage(items: List<Pair<String, Long>>, totalPages: Int) = MockResponse().setResponseCode(200).setBody(
        items.joinToString(",", prefix = "{\"page\":1,\"totalPages\":$totalPages,\"results\":[", postfix = "]}") { (type, id) ->
            if (type == "person") "{\"id\":$id,\"mediaType\":\"person\",\"name\":\"P$id\"}"
            else "{\"id\":$id,\"mediaType\":\"$type\",\"title\":\"T$id\",\"name\":\"T$id\"}"
        }
    )

    private fun requestPage(ids: IntRange, total: Int) = MockResponse().setResponseCode(200).setBody(
        ids.joinToString(",", prefix = "{\"pageInfo\":{\"results\":$total},\"results\":[", postfix = "]}") {
            "{\"id\":$it,\"type\":\"movie\",\"status\":2,\"media\":{\"tmdbId\":${1000 + it},\"status\":3,\"title\":\"T$it\"}}"
        }
    )

    @Test
    fun `A10 C-2 listRequests pages with take and skip until pageInfo results is reached`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(requestPage(1..2, total = 5))
            server.enqueue(requestPage(3..4, total = 5))
            server.enqueue(requestPage(5..5, total = 5))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val res = SeerrApi(client).listRequests(base, "connect.sid=ok", pageSize = 2)
            assertEquals((1L..5L).toList(), (res as AppResult.Success).data.map { it.requestId })
            assertEquals(3, server.requestCount)
            assertEquals("/api/v1/request?take=2&skip=0&sort=added", server.takeRequest().path)
            assertEquals("/api/v1/request?take=2&skip=2&sort=added", server.takeRequest().path)
            assertEquals("/api/v1/request?take=2&skip=4&sort=added", server.takeRequest().path)
        }
    }

    @Test
    fun `A10 C-2 a failing page or an endless run is an error, never a partial list`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(requestPage(1..2, total = 5))
            server.enqueue(MockResponse().setResponseCode(500))
            repeat(2) { server.enqueue(requestPage(1..2, total = 99)) }
            server.enqueue(MockResponse().setResponseCode(200).setBody("{\"pageInfo\":{\"results\":3}}"))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val api = SeerrApi(client)
            assertTrue(api.listRequests(base, "c", pageSize = 2) is AppResult.Error)
            assertTrue(api.listRequests(base, "c", pageSize = 2, maxPages = 2) is AppResult.Error)
            // A body without a results array is unreadable, not an empty list.
            assertTrue(api.listRequests(base, "c", pageSize = 2) is AppResult.Error)
        }
    }
}
