package com.plexcinema.data.repository

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.repository.SecretStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalTrendingRepositoryImplTest {

    private class InMemorySecrets(
        private val values: MutableMap<String, String> = mutableMapOf()
    ) : SecretStorage {
        override suspend fun putSecret(key: String, plainValue: String) {
            values[key] = plainValue
        }

        override suspend fun getSecret(key: String): String? = values[key]

        override suspend fun clearSecret(key: String) {
            values.remove(key)
        }

        override suspend fun hasKey(key: String): Boolean = values.containsKey(key)
    }

    private val testDispatchers = AppDispatchers(
        io = Dispatchers.Unconfined,
        default = Dispatchers.Unconfined,
        main = Dispatchers.Unconfined
    )

    @Test
    fun `getPlexDiscoverTrending sends X-Plex-Token and parses movies and shows with tmdb guids`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "MediaContainer": {
                    "Hub": [
                      {
                        "title": "Trending",
                        "Metadata": [
                          {
                            "ratingKey": "rk-movie-1",
                            "type": "movie",
                            "title": "Dune: Part Two",
                            "year": 2024,
                            "Guid": [
                              { "id": "imdb://tt15239678" },
                              { "id": "tmdb://693134" }
                            ]
                          },
                          {
                            "ratingKey": "rk-show-1",
                            "type": "show",
                            "title": "Severance",
                            "year": 2022,
                            "Guid": [
                              { "id": "tmdb://95396" }
                            ]
                          }
                        ]
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )
        server.start()
        try {
            val secrets = InMemorySecrets(
                mutableMapOf(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN to "plex-secret-tok")
            )
            val repo = ExternalTrendingRepositoryImpl(
                okHttpClient = OkHttpClient(),
                secretStorage = secrets,
                dispatchers = testDispatchers,
                plexDiscoverBaseUrl = server.url("/").toString(),
                traktBaseUrl = server.url("/").toString()
            )

            val result = repo.getPlexDiscoverTrending()
            assertTrue(result is AppResult.Success)
            val items = (result as AppResult.Success).data
            assertEquals(2, items.size)
            assertEquals("Dune: Part Two", items[0].title)
            assertEquals(MediaType.MOVIE, items[0].type)
            assertEquals(693134L, items[0].externalIds.tmdbId)
            assertEquals("Severance", items[1].title)
            assertEquals(MediaType.SERIES, items[1].type)
            assertEquals(95396L, items[1].externalIds.tmdbId)

            val recorded = server.takeRequest()
            assertEquals("/hubs/promoted", recorded.path)
            assertEquals("plex-secret-tok", recorded.getHeader("X-Plex-Token"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `getTraktTrending sends trakt headers and interleaves movies and shows`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                [
                  {
                    "watchers": 500,
                    "movie": {
                      "title": "Oppenheimer",
                      "year": 2023,
                      "ids": { "trakt": 1, "tmdb": 872585 }
                    }
                  }
                ]
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """
                [
                  {
                    "watchers": 400,
                    "show": {
                      "title": "The Bear",
                      "year": 2022,
                      "ids": { "trakt": 2, "tmdb": 136315 }
                    }
                  }
                ]
                """.trimIndent()
            )
        )
        server.start()
        try {
            val repo = ExternalTrendingRepositoryImpl(
                okHttpClient = OkHttpClient(),
                secretStorage = InMemorySecrets(),
                dispatchers = testDispatchers,
                plexDiscoverBaseUrl = server.url("/").toString(),
                traktBaseUrl = server.url("/").toString()
            )

            val result = repo.getTraktTrending("my-client-id-123")
            assertTrue(result is AppResult.Success)
            val items = (result as AppResult.Success).data
            assertEquals(2, items.size)
            assertEquals(setOf("Oppenheimer", "The Bear"), items.map { it.title }.toSet())
            assertEquals(872585L, items.first { it.type == MediaType.MOVIE }.externalIds.tmdbId)
            assertEquals(136315L, items.first { it.type == MediaType.SERIES }.externalIds.tmdbId)

            val req1 = server.takeRequest()
            assertEquals("my-client-id-123", req1.getHeader("trakt-api-key"))
            assertEquals("2", req1.getHeader("trakt-api-version"))
        } finally {
            server.shutdown()
        }
    }

    private fun onlineMatch(tmdbId: Long, logo: String?): String {
        val logoImage = if (logo != null) """,{"type":"clearLogo","url":"$logo"}""" else ""
        return """{"MediaContainer":{"Metadata":[{"title":"T","Guid":[{"id":"imdb://tt1"},{"id":"tmdb://$tmdbId"}],""" +
            """"Image":[{"type":"background","url":"https://img/bg.jpg"}$logoImage]}]}}"""
    }

    private fun onlineRepo(server: MockWebServer, token: String?) = ExternalTrendingRepositoryImpl(
        okHttpClient = OkHttpClient(),
        secretStorage = InMemorySecrets(token?.let { mutableMapOf(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN to it) } ?: mutableMapOf()),
        dispatchers = testDispatchers,
        plexDiscoverBaseUrl = server.url("/").toString(),
        traktBaseUrl = server.url("/").toString(),
        plexMetadataBaseUrl = server.url("/").toString()
    )

    @Test
    fun `Plex online logo - exact TMDB match by type, token and German, cached`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(onlineMatch(259909, "https://metadata-static.plex.tv/logo.png")))
        server.start()
        try {
            val repo = onlineRepo(server, "tok")
            val first = repo.getPlexOnlineClearLogo(259909, MediaType.SERIES)
            assertEquals("https://metadata-static.plex.tv/logo.png", (first as AppResult.Success).data)
            val req = server.takeRequest()
            assertEquals("/library/metadata/matches?type=2&guid=tmdb://259909", req.path)
            assertEquals("tok", req.getHeader("X-Plex-Token"))
            assertEquals("de", req.getHeader("X-Plex-Language"))
            repo.getPlexOnlineClearLogo(259909, MediaType.SERIES)
            assertEquals("second call is served from the cache", 1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `Plex online logo - refused token falls back to the public request, other titles and http logos are never used`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody(onlineMatch(27205, "https://metadata-static.plex.tv/inception.png")))
        server.start()
        try {
            val repo = onlineRepo(server, "tok")
            assertEquals("https://metadata-static.plex.tv/inception.png", (repo.getPlexOnlineClearLogo(27205, MediaType.MOVIE) as AppResult.Success).data)
            assertEquals("tok", server.takeRequest().getHeader("X-Plex-Token"))
            val retry = server.takeRequest()
            assertEquals(null, retry.getHeader("X-Plex-Token"))
            assertTrue(retry.path!!.startsWith("/library/metadata/matches?type=1&"))

            assertEquals(null, repo.parsePlexOnlineClearLogo(onlineMatch(111, "https://x/logo.png"), 222))
            assertEquals(null, repo.parsePlexOnlineClearLogo(onlineMatch(111, "http://insecure/logo.png"), 111))
            assertEquals(null, repo.parsePlexOnlineClearLogo(onlineMatch(111, null), 111))
            assertEquals(null, repo.parsePlexOnlineClearLogo("{}", 111))
            // Current Plex answers carry the clear logo in "OriginalImage".
            val original = """{"MediaContainer":{"Metadata":[{"Guid":[{"id":"tmdb://111"}],"Image":[{"type":"coverArt","url":"https://x/c.jpg"}],"OriginalImage":[{"type":"clearLogo","url":"https://x/o.png"},{"type":"clearLogoWide","url":"https://x/w.png"}]}]}}"""
            assertEquals("https://x/o.png", repo.parsePlexOnlineClearLogo(original, 111))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `Plex online logo - token answer without a logo falls back to the public answer`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(onlineMatch(1003596, null)))
        server.enqueue(MockResponse().setBody(onlineMatch(1003596, "https://metadata-static.plex.tv/en.png")))
        server.start()
        try {
            val repo = onlineRepo(server, "tok")
            assertEquals("https://metadata-static.plex.tv/en.png", (repo.getPlexOnlineClearLogo(1003596, MediaType.MOVIE) as AppResult.Success).data)
            assertEquals(2, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
