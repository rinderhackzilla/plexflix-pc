package com.plexcinema.data.repository

import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.isNotConnected
import com.plexcinema.domain.model.SeerrConnectionStatus
import com.plexcinema.domain.model.SeerrSessionProblem
import com.plexcinema.domain.repository.SecretStorage
import com.plexcinema.integrations.seerr.SeerrApi
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeerrRepositoryImplTest {

    private class InMemoryEndpointStore(
        private var endpoint: String? = null,
        private var initialized: Boolean = false
    ) : SeerrEndpointStore {
        override suspend fun getEndpoint(): String? = endpoint
        override suspend fun isInitialized(): Boolean = initialized
        override suspend fun setEndpoint(endpoint: String?) {
            this.endpoint = endpoint
            this.initialized = true
        }
    }

    private class InMemorySecretStorage : SecretStorage {
        private val map = mutableMapOf<String, String>()
        override suspend fun putSecret(key: String, value: String) { map[key] = value }
        override suspend fun getSecret(key: String): String? = map[key]
        override suspend fun clearSecret(key: String) { map.remove(key) }
        override suspend fun hasKey(key: String): Boolean = map.containsKey(key)
    }

    @Test
    fun `connectWithPlex stores session, disconnect clears it, and logs never contain cookie or plex token`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Set-Cookie", "connect.sid=s%3AsecretSessionCookie987; Path=/; HttpOnly")
                    .setBody("""{"plexUsername":"Rinderhack"}""")
            )
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"version":"3.5.2"}"""))
            server.enqueue(MockResponse().setResponseCode(204)) // logout
            server.start()
            val base = server.url("").toString().trimEnd('/')

            val store = InMemoryEndpointStore(endpoint = base, initialized = true)
            val secrets = InMemorySecretStorage().apply { putSecret("plex_account_auth_token", "PLEX_TOKEN_XYZ_123") }
            val logger = AppLogger(capacity = 50)
            val repo = SeerrRepositoryImpl(store, SeerrApi(OkHttpClient()), secrets, logger, autoInitialize = false)
            repo.initialize()

            val connected = repo.connectWithPlex()
            assertTrue(connected is AppResult.Success)
            assertEquals(SeerrConnectionStatus.CONNECTED, repo.connection.value.status)
            assertEquals("Rinderhack", repo.connection.value.username)
            assertEquals("3.5.2", repo.connection.value.serverVersion)
            assertTrue(secrets.hasKey("seerr_connect_sid"))

            // Verify logs never expose session cookie or Plex token
            val allLogs = logger.snapshot().joinToString("\n") { it.message }
            assertFalse(allLogs.contains("secretSessionCookie987"))
            assertFalse(allLogs.contains("PLEX_TOKEN_XYZ_123"))

            // Disconnect clears secret & resets state
            val disc = repo.disconnect()
            assertTrue(disc is AppResult.Success)
            assertEquals(SeerrConnectionStatus.DISCONNECTED, repo.connection.value.status)
            assertNull(repo.connection.value.username)
            assertFalse(secrets.hasKey("seerr_connect_sid"))
            server.takeRequest(); server.takeRequest()
            val logout = server.takeRequest()
            assertEquals("POST", logout.method)
            assertEquals("/api/v1/auth/logout", logout.path)
            assertEquals("connect.sid=s%3AsecretSessionCookie987", logout.getHeader("Cookie"))
            assertNull(repo.connection.value.problem)
        }
    }

    @Test
    fun `initialize restores valid session and automatically disconnects expired 401 session`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"plexUsername":"Rinderhack"}"""))
            server.enqueue(MockResponse().setResponseCode(401))
            server.start()
            val base = server.url("").toString().trimEnd('/')

            // Case 1: valid persisted cookie -> restored to CONNECTED
            val secretsValid = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=valid1") }
            val repo1 = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secretsValid, AppLogger(), autoInitialize = false
            )
            repo1.initialize()
            assertEquals(SeerrConnectionStatus.CONNECTED, repo1.connection.value.status)
            assertEquals("Rinderhack", repo1.connection.value.username)

            // Case 2: expired persisted cookie (401) -> cleared & DISCONNECTED
            val secretsExpired = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=expired1") }
            val repo2 = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secretsExpired, AppLogger(), autoInitialize = false
            )
            repo2.initialize()
            assertEquals(SeerrConnectionStatus.DISCONNECTED, repo2.connection.value.status)
            assertEquals(SeerrSessionProblem.SESSION_EXPIRED, repo2.connection.value.problem)
            assertTrue(repo2.connection.value.needsSignIn)
            assertNull(repo2.connection.value.username)
            assertFalse(secretsExpired.hasKey("seerr_connect_sid"))
        }
    }

    @Test
    fun `searchDiscovery on expired 401 session disconnects from CONNECTED and clears stored cookie`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"plexUsername":"Rinderhack"}"""))
            server.enqueue(MockResponse().setResponseCode(401))
            server.start()
            val base = server.url("").toString().trimEnd('/')

            val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=stale") }
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )
            repo.initialize()
            assertEquals(SeerrConnectionStatus.CONNECTED, repo.connection.value.status)

            val res = repo.searchDiscovery("dune")
            assertTrue(res is AppResult.Error && res.error is AppError.Auth)
            assertEquals(SeerrConnectionStatus.DISCONNECTED, repo.connection.value.status)
            assertEquals(SeerrSessionProblem.SESSION_EXPIRED, repo.connection.value.problem)
            // An expired session is only cleared locally; no logout call goes to Seerr.
            assertEquals(2, server.requestCount)
            assertNull(repo.connection.value.username)
            assertFalse(secrets.hasKey("seerr_connect_sid"))
        }
    }

    @Test
    fun `configureEndpoint enforces HTTPS for public hosts and allows http on the home network`() = runBlocking {
        val store = InMemoryEndpointStore()
        val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=old") }
        val repo = SeerrRepositoryImpl(store, SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false)

        val rejectedHttp = repo.configureEndpoint("http://seerr.example.com:5055")
        assertTrue(rejectedHttp is AppResult.Error)
        assertTrue(secrets.hasKey("seerr_connect_sid"))

        val allowedLan = repo.configureEndpoint("http://192.168.250.163:5055/")
        assertTrue(allowedLan is AppResult.Success)
        assertEquals("http://192.168.250.163:5055", store.getEndpoint())
        assertFalse(secrets.hasKey("seerr_connect_sid"))

        for (lan in listOf("http://10.0.0.5:5055", "http://172.20.1.9:5055", "http://seerr.local:5055")) {
            assertTrue(lan, repo.configureEndpoint(lan) is AppResult.Success)
        }
        assertTrue(repo.configureEndpoint("http://8.8.8.8:5055") is AppResult.Error)

        val allowedHttps = repo.configureEndpoint("https://seerr.example.com/")
        assertTrue(allowedHttps is AppResult.Success)
        assertEquals("https://seerr.example.com", store.getEndpoint())
    }

    @Test
    fun `searchDiscovery maps TMDB poster and backdrop paths to HTTPS TMDB CDN URLs and ignores null or blank paths`() = runBlocking {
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
                          "posterPath": "/d5NXSklXo0qyIYkgV94XAgMIckC.jpg",
                          "backdropPath": "/jYEW5xZkZk2WTrdbMGAPFuBqbDc.jpg"
                        },
                        {
                          "id": 999,
                          "mediaType": "movie",
                          "title": "Missing Poster Movie",
                          "releaseDate": "2024-01-01",
                          "posterPath": null,
                          "backdropPath": "null"
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )
            repo.configureEndpoint(base)
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")

            val res = repo.searchDiscovery("Dune")
            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            assertEquals(2, items.size)

            assertEquals("https://image.tmdb.org/t/p/w500/d5NXSklXo0qyIYkgV94XAgMIckC.jpg", items[0].posterUrl)
            assertEquals("https://image.tmdb.org/t/p/w1280/jYEW5xZkZk2WTrdbMGAPFuBqbDc.jpg", items[0].backdropUrl)
            assertNull(items[1].posterUrl)
            assertNull(items[1].backdropUrl)
        }
    }

    @Test
    fun `getDiscoverTrending parses movies and series and filters http-only artwork`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "results": [
                        {
                          "id": 693134,
                          "mediaType": "movie",
                          "title": "Dune: Part Two",
                          "releaseDate": "2024-02-27",
                          "posterPath": "/1pdfLvkbY9ohJlCjQH2CZjjYVvJ.jpg",
                          "mediaInfo": { "status": 3 }
                        },
                        {
                          "id": 95396,
                          "mediaType": "tv",
                          "name": "Severance",
                          "firstAirDate": "2022-02-18",
                          "posterPath": "http://insecure.local/poster.jpg",
                          "mediaInfo": { "status": 5 }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )
            repo.configureEndpoint(base)
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")

            val res = repo.getDiscoverTrending()
            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            assertEquals(2, items.size)
            assertEquals(com.plexcinema.domain.model.MediaType.MOVIE, items[0].type)
            assertEquals(com.plexcinema.domain.model.AvailabilityStatus.PROCESSING, items[0].availability)
            assertEquals("https://image.tmdb.org/t/p/w500/1pdfLvkbY9ohJlCjQH2CZjjYVvJ.jpg", items[0].posterUrl)
            assertEquals(com.plexcinema.domain.model.MediaType.SERIES, items[1].type)
            assertEquals(com.plexcinema.domain.model.AvailabilityStatus.AVAILABLE, items[1].availability)
            assertNull(items[1].posterUrl)
        }
    }

    @Test
    fun `getDiscoverPopularMovies and Series parse items without explicit mediaType`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{ "results": [{ "id": 101, "title": "Popular Film", "releaseDate": "2025-01-01" }] }"""
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{ "results": [{ "id": 202, "name": "Popular Show", "firstAirDate": "2025-02-01" }] }"""
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )
            repo.configureEndpoint(base)
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")

            val movies = (repo.getDiscoverPopularMovies() as AppResult.Success).data
            val series = (repo.getDiscoverPopularSeries() as AppResult.Success).data
            assertEquals(1, movies.size)
            assertEquals(com.plexcinema.domain.model.MediaType.MOVIE, movies[0].type)
            assertEquals(1, series.size)
            assertEquals(com.plexcinema.domain.model.MediaType.SERIES, series[0].type)
        }
    }

    @Test
    fun `getRequests enriches missing title and poster via GET without sending POST`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "results": [
                        {
                          "id": 77,
                          "type": "movie",
                          "status": 2,
                          "is4k": false,
                          "requestedBy": { "displayName": "example-user" },
                          "media": { "tmdbId": 438631, "mediaType": "movie", "status": 3 }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{ "id": 438631, "title": "Dune", "posterPath": "/dune.jpg" }"""
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )
            repo.configureEndpoint(base)
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")

            val res = repo.getRequests()
            assertTrue(res is AppResult.Success)
            val reqs = (res as AppResult.Success).data
            assertEquals(1, reqs.size)
            assertEquals("Dune", reqs[0].mediaTitle)
            assertEquals("https://image.tmdb.org/t/p/w500/dune.jpg", reqs[0].posterUrl)
            assertEquals(com.plexcinema.domain.model.AvailabilityStatus.PROCESSING, reqs[0].status)

            val req1 = server.takeRequest()
            val req2 = server.takeRequest()
            assertEquals("GET", req1.method)
            assertEquals("GET", req2.method)
        }
    }

    @Test
    fun `getDiscoverTrending handles empty results and 401 expiration cleanly`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{ "results": [] }"""))
            server.enqueue(MockResponse().setResponseCode(401))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )
            repo.configureEndpoint(base)
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")

            val emptyRes = repo.getDiscoverTrending()
            assertTrue(emptyRes is AppResult.Success)
            assertTrue((emptyRes as AppResult.Success).data.isEmpty())

            val expiredRes = repo.getDiscoverPopularMovies()
            assertTrue(expiredRes is AppResult.Error)
            assertNull(secrets.getSecret("seerr_connect_sid"))
        }
    }

    @Test
    fun `getSimilarMedia and getMediaCast parse and cache responses without duplicate calls`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "results": [
                        { "id": 335984, "title": "Blade Runner 2049", "releaseDate": "2017-10-04", "posterPath": "/br.jpg" }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "credits": {
                        "cast": [
                          { "id": 1190668, "name": "Timothée Chalamet", "character": "Paul Atreides", "profilePath": "/tc.jpg" },
                          { "id": 222, "name": "Extra Actor", "character": "", "profilePath": null }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=ok") }
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )

            val similar1 = (repo.getSimilarMedia(438631L, com.plexcinema.domain.model.MediaType.MOVIE) as AppResult.Success).data
            val similar2 = (repo.getSimilarMedia(438631L, com.plexcinema.domain.model.MediaType.MOVIE) as AppResult.Success).data
            assertEquals(1, similar1.size)
            assertEquals("Blade Runner 2049", similar1[0].title)
            assertEquals(similar1, similar2)

            val cast1 = (repo.getMediaCast(438631L, com.plexcinema.domain.model.MediaType.MOVIE) as AppResult.Success).data
            val cast2 = (repo.getMediaCast(438631L, com.plexcinema.domain.model.MediaType.MOVIE) as AppResult.Success).data
            assertEquals(2, cast1.size)
            assertEquals("https://image.tmdb.org/t/p/w185/tc.jpg", cast1[0].profileUrl)
            assertNull(cast1[1].character)
            assertNull(cast1[1].profileUrl)
            assertEquals(cast1, cast2)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `one detail request serves seasons, cast, logo and detail of a page`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 7, "name": "Serie", "voteAverage": 7.5, "voteCount": 80,
                      "overview": " Text ", "backdropPath": "/b.jpg", "firstAirDate": "2024-03-01",
                      "genres": [{"name": "Drama"}],
                      "contentRatings": {"results": [{"iso_3166_1": "DE", "rating": "12"}]},
                      "credits": {"cast": [{"id": 1, "name": "A", "character": "B"}]},
                      "images": {"logos": [{"file_path": "/l.png", "iso_639_1": "de", "width": 400, "height": 100}]},
                      "seasons": [{"seasonNumber": 1, "name": "Staffel 1", "episodeCount": 6}],
                      "mediaInfo": {"status": 5, "seasons": [{"seasonNumber": 1, "status": 5}], "requests": []}
                    }
                    """.trimIndent()
                )
            )
            server.start()
            val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=ok") }
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(server.url("").toString().trimEnd('/'), true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )
            val tv = com.plexcinema.domain.model.MediaType.SERIES

            val results = kotlinx.coroutines.coroutineScope {
                listOf(
                    async { repo.getTvSeasons(7L) },
                    async { repo.getMediaCast(7L, tv) },
                    async { repo.getMediaDetail(7L, tv) },
                ).map { it.await() }
            }
            assertTrue(results.all { it is AppResult.Success })
            assertTrue(repo.getMediaLogo(7L, tv, "de") is AppResult.Success)
            val detail = (repo.getMediaDetail(7L, tv) as AppResult.Success).data
            assertEquals("FSK 12", detail.certification)
            assertEquals(7.5, detail.rating!!, 0.0)
            assertNull(detail.runtimeMinutes)
            assertEquals(listOf("Drama"), detail.genres)
            assertEquals(com.plexcinema.domain.model.AvailabilityStatus.AVAILABLE, detail.status)
            assertEquals("Text", detail.overview)
            assertEquals("/b.jpg", detail.backdropPath)
            assertEquals(2024, detail.year)
            assertEquals(1, server.requestCount)
        }
    }

    /** M5 SE2c: a failed request keeps the detail cache, a successful one clears it (local MockWebServer, no real Seerr). */
    @Test
    fun `detail cache is invalidated only after a successful request`() = runBlocking {
        MockWebServer().use { server ->
            val detailJson = """{"id": 5, "title": "Film", "mediaInfo": {"status": 1}}"""
            server.enqueue(MockResponse().setResponseCode(200).setBody(detailJson))
            server.enqueue(MockResponse().setResponseCode(409))
            server.enqueue(MockResponse().setResponseCode(500))
            server.enqueue(MockResponse().setResponseCode(201).setBody("""{"status": 1, "media": {"status": 2}}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody(detailJson.replace("\"status\": 1", "\"status\": 2")))
            server.start()
            val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=ok") }
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(server.url("").toString().trimEnd('/'), true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )
            val movie = com.plexcinema.domain.model.MediaType.MOVIE
            val unknown = com.plexcinema.domain.model.AvailabilityStatus.UNKNOWN

            assertEquals(unknown, (repo.getMediaDetail(5L, movie) as AppResult.Success).data.status)
            assertTrue(repo.requestMedia(5L, movie) is AppResult.Error) // 409
            assertTrue(repo.requestMedia(5L, movie) is AppResult.Error) // 500
            assertTrue("errors report no request", repo.sentRequests.value.isEmpty())
            assertEquals("errors keep the cache", unknown, (repo.getMediaDetail(5L, movie) as AppResult.Success).data.status)
            assertEquals(3, server.requestCount)

            assertEquals(com.plexcinema.domain.model.AvailabilityStatus.PENDING, (repo.requestMedia(5L, movie) as AppResult.Success).data)
            assertEquals(
                "success reloads the detail",
                com.plexcinema.domain.model.AvailabilityStatus.PENDING,
                (repo.getMediaDetail(5L, movie) as AppResult.Success).data.status
            )
            assertEquals(5, server.requestCount)
            assertEquals(mapOf((movie to 5L) to com.plexcinema.domain.model.AvailabilityStatus.PENDING), repo.sentRequests.value)
            val paths = (1..5).map { server.takeRequest().let { r -> "${r.method} ${r.path}" } }
            assertEquals(listOf("GET", "POST", "POST", "POST", "GET"), paths.map { it.substringBefore(' ') })
        }
    }

    @Test
    fun `getPersonDetail and getPersonCredits parse and cache person bio and credits`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 3223,
                      "name": "Robert Downey Jr.",
                      "biography": "US-amerikanischer Schauspieler und Produzent.",
                      "birthday": "1965-04-04",
                      "placeOfBirth": "New York City",
                      "profilePath": "/rdj.jpg"
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "cast": [
                        { "id": 299534, "mediaType": "movie", "title": "Avengers: Endgame", "releaseDate": "2019-04-24", "posterPath": "/eg.jpg" },
                        { "id": 60625, "mediaType": "tv", "name": "The Sympathizer", "firstAirDate": "2024-04-14" }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=ok") }
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )

            val person1 = (repo.getPersonDetail(3223L, "de") as AppResult.Success).data
            val person2 = (repo.getPersonDetail(3223L, "de") as AppResult.Success).data
            assertEquals("Robert Downey Jr.", person1.name)
            assertEquals("https://image.tmdb.org/t/p/w500/rdj.jpg", person1.profileUrl)
            assertEquals("US-amerikanischer Schauspieler und Produzent.", person1.biography)
            assertEquals("1965-04-04", person1.birthday)
            assertEquals(person1, person2)

            val credits1 = (repo.getPersonCredits(3223L) as AppResult.Success).data
            val credits2 = (repo.getPersonCredits(3223L) as AppResult.Success).data
            assertEquals(2, credits1.size)
            assertEquals(com.plexcinema.domain.model.MediaType.MOVIE, credits1[0].type)
            assertEquals(com.plexcinema.domain.model.MediaType.SERIES, credits1[1].type)
            assertEquals(credits1, credits2)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `getPersonDetail falls back to english when german biography is empty and caches merged result`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 1245,
                      "name": "Scarlett Johansson",
                      "biography": "",
                      "birthday": "1984-11-22",
                      "placeOfBirth": "New York City, USA",
                      "profilePath": "/sj.jpg"
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 1245,
                      "name": "Scarlett Johansson",
                      "biography": "Scarlett Ingrid Johansson is an American actress.",
                      "birthday": "1984-11-22",
                      "placeOfBirth": "New York City, New York, USA",
                      "profilePath": "/sj.jpg"
                    }
                    """.trimIndent()
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=ok") }
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )

            val first = (repo.getPersonDetail(1245L, "de") as AppResult.Success).data
            val cached = (repo.getPersonDetail(1245L, "de") as AppResult.Success).data

            assertEquals("Scarlett Ingrid Johansson is an American actress.", first.biography)
            assertEquals("New York City, USA", first.placeOfBirth)
            assertEquals(first, cached)
            assertEquals(2, server.requestCount)
            assertTrue(server.takeRequest().path!!.contains("language=de"))
            assertTrue(server.takeRequest().path!!.contains("language=en"))
        }
    }

    @Test
    fun `getPersonDetail returns null biography when both german and english are unavailable`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{ "id": 2037, "name": "Cillian Murphy", "biography": "" }"""
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{ "id": 2037, "name": "Cillian Murphy", "biography": "   " }"""
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=ok") }
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )

            val res = (repo.getPersonDetail(2037L, "de") as AppResult.Success).data
            assertEquals("Cillian Murphy", res.name)
            assertNull(res.biography)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `getPersonDetail uses english fallback when german endpoint returns server error`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(500).setBody("""{"message":"error"}"""))
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{ "id": 3223, "name": "Robert Downey Jr.", "biography": "American actor." }"""
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=ok") }
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )

            val res = (repo.getPersonDetail(3223L, "de") as AppResult.Success).data
            assertEquals("American actor.", res.biography)
        }
    }

    @Test
    fun `getPersonDetail does not cache incomplete profile when english fallback fails, allowing subsequent recovery`() = runBlocking {
        MockWebServer().use { server ->
            // Call 1: DE empty, EN 500 -> returns primary profile (null bio), does NOT cache
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{ "id": 1245, "name": "Scarlett Johansson", "biography": "" }"""))
            server.enqueue(MockResponse().setResponseCode(500).setBody("""{"message":"en fail"}"""))
            // Call 2: DE empty, EN 200 -> recovers and caches!
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{ "id": 1245, "name": "Scarlett Johansson", "biography": "" }"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{ "id": 1245, "name": "Scarlett Johansson", "biography": "Recovered EN bio." }"""))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=ok") }
            val repo = SeerrRepositoryImpl(
                InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
            )

            val first = (repo.getPersonDetail(1245L, "de") as AppResult.Success).data
            assertNull(first.biography)

            val second = (repo.getPersonDetail(1245L, "de") as AppResult.Success).data
            assertEquals("Recovered EN bio.", second.biography)
            assertEquals(4, server.requestCount)
        }
    }

    private fun repoFor(base: String, secrets: InMemorySecretStorage) = SeerrRepositoryImpl(
        InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, AppLogger(), autoInitialize = false
    )

    @Test
    fun `R1 T15 timeout-like server error, 5xx and unreadable auth-me keep the cookie and set ERROR`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setResponseCode(200).setBody("not json"))
            server.enqueue(MockResponse().setResponseCode(403))
            // Nächster Seerr-Aufruf nach dem Fehler funktioniert ohne manuelles Verbinden
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{ "results": [] }"""))
            server.start()
            val base = server.url("").toString().trimEnd('/')

            repeat(3) {
                val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=keep") }
                val repo = repoFor(base, secrets)
                repo.initialize()
                assertEquals(SeerrConnectionStatus.ERROR, repo.connection.value.status)
                assertEquals("connect.sid=keep", secrets.getSecret("seerr_connect_sid"))
                if (it == 2) {
                    assertTrue(repo.getDiscoverTrending() is AppResult.Success)
                    assertEquals("connect.sid=keep", server.takeRequestAt(3).getHeader("Cookie"))
                }
            }
        }
    }

    @Test
    fun `R1 T16 403 on a list never disconnects, 401 does`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(MockResponse().setResponseCode(401))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val repo = repoFor(base, secrets)
            repo.configureEndpoint(base)
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")

            val forbidden = repo.getRequests()
            assertTrue(forbidden is AppResult.Error && (forbidden as AppResult.Error).error !is AppError.Auth)
            assertEquals("connect.sid=ok", secrets.getSecret("seerr_connect_sid"))

            val expired = repo.getDiscoverTrending()
            assertTrue(expired is AppResult.Error && (expired as AppResult.Error).error is AppError.Auth)
            assertNull(secrets.getSecret("seerr_connect_sid"))
        }
    }

    private fun MockWebServer.takeRequestAt(index: Int): okhttp3.mockwebserver.RecordedRequest {
        repeat(index) { takeRequest() }
        return takeRequest()
    }

    @Test
    fun `C-1 declined, failed and completed requests never appear as requested`() {
        val map = SeerrRepositoryImpl.RequestStatusMapping::requestStatusOf
        // offen
        assertEquals(com.plexcinema.domain.model.AvailabilityStatus.PENDING, map(1, 1))
        assertEquals(com.plexcinema.domain.model.AvailabilityStatus.PROCESSING, map(2, 1))
        // abgelehnt / fehlgeschlagen / abgeschlossen ohne Medienstatus: wieder anfragbar, nicht „Angefragt“
        listOf(3, 4, 5).forEach { req ->
            assertEquals(com.plexcinema.domain.model.AvailabilityStatus.UNKNOWN, map(req, 1))
        }
        // Medienstatus gewinnt (z. B. abgeschlossen und in Plex, oder eine andere offene Anfrage)
        assertEquals(com.plexcinema.domain.model.AvailabilityStatus.AVAILABLE, map(5, 5))
        assertEquals(com.plexcinema.domain.model.AvailabilityStatus.PENDING, map(3, 2))
        assertEquals(com.plexcinema.domain.model.AvailabilityStatus.DELETED, map(4, 7))
    }

    @Test
    fun `C-1 getRequests maps a declined request to its media status`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"results":[
                      {"id":1,"status":3,"type":"movie","media":{"tmdbId":11,"status":1,"title":"Declined","posterPath":"/a.jpg"}},
                      {"id":2,"status":4,"type":"movie","media":{"tmdbId":12,"status":1,"title":"Failed","posterPath":"/b.jpg"}},
                      {"id":3,"status":1,"type":"movie","media":{"tmdbId":13,"status":1,"title":"Open","posterPath":"/c.jpg"}}
                    ]}"""
                )
            )
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val repo = repoFor(base, secrets)
            repo.configureEndpoint(base)
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")

            val list = (repo.getRequests() as AppResult.Success).data.associate { it.mediaTitle to it.status }
            assertEquals(com.plexcinema.domain.model.AvailabilityStatus.UNKNOWN, list["Declined"])
            assertEquals(com.plexcinema.domain.model.AvailabilityStatus.UNKNOWN, list["Failed"])
            assertEquals(com.plexcinema.domain.model.AvailabilityStatus.PENDING, list["Open"])
        }
    }

    @Test
    fun `R2 T17 searchDiscovery without session or endpoint is not connected, a 400 is logged and kept connected`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(400))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val logger = AppLogger(capacity = 20)
            val repo = SeerrRepositoryImpl(InMemoryEndpointStore(base, true), SeerrApi(OkHttpClient()), secrets, logger, autoInitialize = false)
            repo.configureEndpoint(base)

            // Blank query stays an empty success
            assertTrue(repo.searchDiscovery(" ") is AppResult.Success)
            // No session: not connected, no request sent
            val noSession = repo.searchDiscovery("dune")
            assertTrue(noSession is AppResult.Error && (noSession as AppResult.Error).error.isNotConnected)
            assertEquals(0, server.requestCount)

            // Rejected query: error (unavailable), logged without the query text, session kept
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")
            val rejected = repo.searchDiscovery("Stolz & Vorurteil")
            assertTrue(rejected is AppResult.Error && !(rejected as AppResult.Error).error.isNotConnected)
            assertEquals("connect.sid=ok", secrets.getSecret("seerr_connect_sid"))
            val logs = logger.snapshot().joinToString("\n") { it.message }
            assertTrue(logs.contains("Requests-Suche fehlgeschlagen"))
            assertFalse(logs.contains("Vorurteil"))
        }
    }

    private fun requestsPage(ids: IntRange, total: Int, withTitle: Boolean = true) = MockResponse().setResponseCode(200).setBody(
        ids.joinToString(",", prefix = "{\"pageInfo\":{\"results\":$total},\"results\":[", postfix = "]}") {
            val title = if (withTitle) ",\"title\":\"T$it\",\"posterPath\":\"/p$it.jpg\"" else ""
            "{\"id\":$it,\"type\":\"movie\",\"status\":2,\"media\":{\"tmdbId\":${1000 + it},\"status\":3$title}}"
        }
    )

    @Test
    fun `A10 C-2 getRequests shows more than 15 requests across pages (AK14, QA T-6)`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(requestsPage(1..50, total = 62))
            server.enqueue(requestsPage(51..62, total = 62))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val repo = repoFor(base, secrets)
            repo.configureEndpoint(base)
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")

            val list = (repo.getRequests() as AppResult.Success).data
            assertEquals(62, list.size)
            assertEquals("T62", list.last().mediaTitle)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `A10 C-2 a failing second page is an error, not a shortened list, and is not cached`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(requestsPage(1..50, total = 62))
            server.enqueue(MockResponse().setResponseCode(502))
            server.enqueue(requestsPage(1..50, total = 62))
            server.enqueue(requestsPage(51..62, total = 62))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val repo = repoFor(base, secrets)
            repo.configureEndpoint(base)
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")

            assertTrue(repo.getRequests() is AppResult.Error)
            // The session stays (a 502 is no auth failure), the next load is complete.
            assertEquals(62, (repo.getRequests() as AppResult.Success).data.size)
        }
    }

    @Test
    fun `A10 C-2 title lookups for incomplete requests run with bounded concurrency`() = runBlocking {
        val inFlight = java.util.concurrent.atomic.AtomicInteger()
        val peak = java.util.concurrent.atomic.AtomicInteger()
        MockWebServer().use { server ->
            server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    if (path.startsWith("/api/v1/request")) return requestsPage(1..20, total = 20, withTitle = false)
                    val now = inFlight.incrementAndGet()
                    peak.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                    Thread.sleep(40)
                    inFlight.decrementAndGet()
                    val id = path.substringAfter("/movie/").substringBefore("?")
                    return MockResponse().setResponseCode(200).setBody("{\"id\":$id,\"title\":\"D$id\"}")
                }
            }
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage()
            val repo = repoFor(base, secrets)
            repo.configureEndpoint(base)
            secrets.putSecret("seerr_connect_sid", "connect.sid=ok")

            val list = (repo.getRequests() as AppResult.Success).data
            assertEquals(20, list.size)
            assertEquals("D1001", list.first().mediaTitle)
            assertTrue("peak ${peak.get()}", peak.get() in 1..4)
        }
    }

    // Joe 2026-12-08: Seerr sign-in states for the Discover card.

    @Test
    fun `sign-in problems - 403 no permission, 401 failed, unreachable server, missing plex token`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(MockResponse().setResponseCode(401))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage().apply { putSecret("plex_account_auth_token", "PLEX_TOKEN") }
            val repo = repoFor(base, secrets).also { it.initialize() }

            repo.connectWithPlex()
            assertEquals(SeerrSessionProblem.NO_PERMISSION, repo.connection.value.problem)
            repo.connectWithPlex()
            assertEquals(SeerrSessionProblem.SIGN_IN_FAILED, repo.connection.value.problem)
            assertTrue(repo.connection.value.needsSignIn)
            assertFalse(secrets.hasKey("seerr_connect_sid"))

            val noToken = repoFor(base, InMemorySecretStorage()).also { it.initialize() }
            noToken.connectWithPlex()
            assertEquals(SeerrSessionProblem.SIGN_IN_FAILED, noToken.connection.value.problem)
        }
        val down = MockWebServer().apply { start() }
        val downBase = down.url("").toString().trimEnd('/')
        down.shutdown()
        val repo = repoFor(downBase, InMemorySecretStorage().apply { putSecret("plex_account_auth_token", "PLEX_TOKEN") })
            .also { it.initialize() }
        repo.connectWithPlex()
        assertEquals(SeerrSessionProblem.UNREACHABLE, repo.connection.value.problem)
    }

    @Test
    fun `a stored session is restored, survives an unreachable server and is gone after sign-in success resets problems`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setResponseCode(200).addHeader("Set-Cookie", "connect.sid=fresh; Path=/").setBody("{}"))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"version":"3.5.2"}"""))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage().apply {
                putSecret("seerr_connect_sid", "connect.sid=old")
                putSecret("plex_account_auth_token", "PLEX_TOKEN")
            }
            val repo = repoFor(base, secrets).also { it.initialize() }

            // 503 on auth/me: the cookie stays, the card says „not reachable“.
            assertEquals(SeerrSessionProblem.UNREACHABLE, repo.connection.value.problem)
            assertTrue(secrets.hasKey("seerr_connect_sid"))

            repo.connectWithPlex()
            assertEquals(SeerrConnectionStatus.CONNECTED, repo.connection.value.status)
            assertNull(repo.connection.value.problem)
            assertFalse(repo.connection.value.needsSignIn)
            assertEquals("connect.sid=fresh", secrets.getSecret("seerr_connect_sid"))
        }
    }

    @Test
    fun `logout clears the local session even when the Seerr logout route fails`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"plexUsername":"Rinderhack"}"""))
            server.enqueue(MockResponse().setResponseCode(500))
            server.start()
            val base = server.url("").toString().trimEnd('/')
            val secrets = InMemorySecretStorage().apply { putSecret("seerr_connect_sid", "connect.sid=live") }
            val repo = repoFor(base, secrets).also { it.initialize() }
            assertEquals(SeerrConnectionStatus.CONNECTED, repo.connection.value.status)

            assertTrue(repo.disconnect() is AppResult.Success)
            assertFalse(secrets.hasKey("seerr_connect_sid"))
            assertEquals(SeerrConnectionStatus.DISCONNECTED, repo.connection.value.status)
            assertNull(repo.connection.value.problem)
        }
    }

    @Test
    fun `without a configured server Discover never asks for a sign-in`() {
        assertFalse(com.plexcinema.domain.model.SeerrConnectionSnapshot().needsSignIn)
        assertTrue(com.plexcinema.domain.model.SeerrConnectionSnapshot("https://seerr", SeerrConnectionStatus.CONNECTING).needsSignIn)
    }
}
