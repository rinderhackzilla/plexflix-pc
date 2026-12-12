package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class PlexMediaApiTest {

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
    fun `fetchContinueWatching and fetchSectionItems map real Plex metadata and transcode artwork URLs without token in URL`() = runBlocking {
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
                            "year": 2024,
                            "summary": "Real PMS summary",
                            "duration": 9960000,
                            "viewOffset": 4980000,
                            "thumb": "/library/metadata/501/thumb/1",
                            "art": "/library/metadata/501/art/1",
                            "Genre": [{"tag": "Sci-Fi"}],
                            "Media": [{"videoResolution": "4k", "audioCodec": "eac3"}]
                          },
                          {
                            "ratingKey": "602",
                            "type": "episode",
                            "title": "Episode Three",
                            "grandparentTitle": "Severance",
                            "grandparentRatingKey": "600",
                            "grandparentThumb": "/library/metadata/600/thumb/1",
                            "grandparentArt": "/library/metadata/600/art/1",
                            "parentIndex": 1,
                            "index": 3,
                            "duration": 3600000,
                            "viewOffset": 1800000
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val baseUrl = "https://localhost:${server.port}"
            val res = api.fetchContinueWatching(baseUrl, "srv-1", "cid", "secret-tok-777")

            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            assertEquals(2, items.size)

            val movie = items[0]
            assertEquals("501", movie.id)
            assertEquals("Dune: Part Two", movie.title)
            assertEquals(MediaType.MOVIE, movie.type)
            assertEquals(50, movie.progressPercent)
            assertTrue(movie.badges.contains("4K"))
            assertTrue(movie.badges.contains("DD+"))
            assertTrue(movie.posterUrl!!.contains("/photo/:/transcode"))
            assertFalse(movie.posterUrl!!.contains("secret-tok-777"))

            val series = items[1]
            assertEquals("600", series.id)
            assertEquals("Severance", series.title)
            assertEquals(MediaType.SERIES, series.type)
            assertTrue(series.resumeSubtitle!!.startsWith("S1 E3"))

            val req = server.takeRequest()
            assertEquals("secret-tok-777", req.getHeader("X-Plex-Token"))
        }
    }

    @Test
    fun `fetchSectionItems sends includeGuids=1 and maps the TMDB GUID of list items`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "totalSize": 2,
                        "Metadata": [
                          { "ratingKey": "701", "title": "The Gallerist", "year": 2025, "type": "movie",
                            "Guid": [ { "id": "imdb://tt1234567" }, { "id": "tmdb://987654" } ] },
                          { "ratingKey": "702", "title": "Ohne GUID", "year": 2020, "type": "movie" }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchSectionItems("https://localhost:${server.port}", "srv-1", "1", "cid", "tok")

            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            assertEquals(987654L, items.first { it.id == "701" }.externalIds.tmdbId)
            assertEquals(null, items.first { it.id == "702" }.externalIds.tmdbId)
            // With a TMDB id the item stays a Plex title (plexRef), so the cover badge rule does not change.
            assertTrue(items.all { it.plexRef != null })
            val req = server.takeRequest()
            assertTrue(req.path!!.startsWith("/library/sections/1/all?"))
            assertTrue(req.path!!.contains("includeGuids=1"))
        }
    }

    @Test
    fun `fetchSectionItems blocks cleartext HTTP server baseUrl`() = runBlocking {
        val (client, _) = httpsClientAndServerCert()
        val api = PlexMediaApi(client, dispatchers, AppLogger())
        val res = api.fetchSectionItems("http://192.168.250.69:32400", "srv-1", "1", "cid", "tok")
        assertTrue(res is AppResult.Error && res.error is AppError.CleartextBlocked)
    }

    @Test
    fun `fetchSeriesDetail maps real Plex ratingKey for every episode`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            // 1. Show metadata
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "13000",
                            "type": "show",
                            "title": "Dragon Ball Z Kai",
                            "year": 2009
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            // 2. Seasons (/library/metadata/13000/children)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "13100",
                            "type": "season",
                            "title": "Staffel 1",
                            "index": 1
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            // 3. Episodes (/library/metadata/13100/children)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "13370",
                            "type": "episode",
                            "title": "Episode 99",
                            "index": 99,
                            "duration": 1440000,
                            "viewCount": 1
                          },
                          {
                            "ratingKey": "13371",
                            "type": "episode",
                            "title": "Episode 100",
                            "index": 100,
                            "duration": 1440000,
                            "viewCount": 0
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val baseUrl = "https://localhost:${server.port}"
            val res = api.fetchSeriesDetail(baseUrl, "srv-1", "13000", "cid", "secret-tok")

            assertTrue(res is AppResult.Success)
            val detail = (res as AppResult.Success).data
            assertEquals("Dragon Ball Z Kai", detail.item.title)
            assertEquals(1, detail.seasons.size)
            val episodes = detail.seasons.first().episodes
            assertEquals(2, episodes.size)
            assertEquals("13370", episodes[0].ratingKey)
            assertTrue(episodes[0].watched)
            assertEquals("13371", episodes[1].ratingKey)
            assertFalse(episodes[1].watched)
            assertEquals("13371", detail.resolveHeroEpisodeRatingKey(activeSeasonIndex = 0))
        }
    }

    @Test
    fun `fetchSeriesDetail maps episode viewOffset to identical progressPercent as Continue Watching`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            // 1. Show metadata
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"MediaContainer":{"Metadata":[{"ratingKey":"13000","type":"show","title":"Dragon Ball Z Kai","year":2009}]}}"""
                )
            )
            // 2. Seasons
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"MediaContainer":{"Metadata":[{"ratingKey":"13100","type":"season","title":"Staffel 1","index":1}]}}"""
                )
            )
            // 3. Episodes with real viewOffset on Episode 100
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          {
                            "ratingKey": "13272",
                            "type": "episode",
                            "title": "Episode 1",
                            "index": 1,
                            "duration": 1440000,
                            "viewCount": 0
                          },
                          {
                            "ratingKey": "13371",
                            "type": "episode",
                            "title": "Episode 100",
                            "index": 100,
                            "duration": 1440000,
                            "viewOffset": 188321,
                            "lastViewedAt": 1764449000,
                            "viewCount": 0
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchSeriesDetail("https://localhost:${server.port}", "srv-1", "13000", "cid", "secret-tok")

            assertTrue(res is AppResult.Success)
            val detail = (res as AppResult.Success).data
            val ep100 = detail.seasons.first().episodes[1]
            assertEquals(13, ep100.progressPercent)
            assertEquals(188321L, ep100.viewOffsetMs)
            assertEquals(1764449000L, ep100.lastViewedAtEpochSec)
            assertEquals("13371", detail.resolveHeroEpisodeRatingKey(activeSeasonIndex = 0))
            assertEquals(13, detail.resolveHeroEpisode(activeSeasonIndex = 0)?.progressPercent)
        }
    }

    @Test
    fun `fetchContinueWatching aggregates all pinned non-music sections, includes Anime, excludes unpinned and music, deduplicates and sorts by lastViewedAt`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.startsWith("/hubs/continueWatching/items") -> MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "MediaContainer": {
                                "Metadata": [
                                  {
                                    "ratingKey": "180815",
                                    "type": "movie",
                                    "title": "Other Mommy",
                                    "librarySectionID": 1,
                                    "duration": 5400000,
                                    "viewOffset": 2700000,
                                    "lastViewedAt": 1764440000
                                  },
                                  {
                                    "ratingKey": "5843",
                                    "type": "episode",
                                    "title": "Folge 1",
                                    "grandparentTitle": "Sweetpea",
                                    "grandparentRatingKey": "5800",
                                    "parentIndex": 1,
                                    "index": 1,
                                    "librarySectionID": 2,
                                    "duration": 3000000,
                                    "viewOffset": 900000,
                                    "lastViewedAt": 1764445000
                                  },
                                  {
                                    "ratingKey": "99901",
                                    "type": "movie",
                                    "title": "Unpinned Library Movie",
                                    "librarySectionID": 9,
                                    "duration": 5000000,
                                    "viewOffset": 1000000,
                                    "lastViewedAt": 1764499999
                                  },
                                  {
                                    "ratingKey": "88801",
                                    "type": "track",
                                    "title": "Some Song",
                                    "librarySectionID": 1,
                                    "duration": 240000,
                                    "viewOffset": 120000,
                                    "lastViewedAt": 1764499999
                                  }
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                        path.startsWith("/library/sections/1/onDeck") -> MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "MediaContainer": {
                                "Metadata": [
                                  {
                                    "ratingKey": "180815",
                                    "type": "movie",
                                    "title": "Other Mommy",
                                    "librarySectionID": 1,
                                    "duration": 5400000,
                                    "viewOffset": 2700000,
                                    "lastViewedAt": 1764440000
                                  }
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                        path.startsWith("/library/sections/2/onDeck") -> MockResponse().setResponseCode(200).setBody(
                            """{"MediaContainer":{"Metadata":[]}}"""
                        )
                        path.startsWith("/library/sections/3/onDeck") -> MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "MediaContainer": {
                                "Metadata": [
                                  {
                                    "ratingKey": "13371",
                                    "type": "episode",
                                    "title": "Episode 100",
                                    "grandparentTitle": "Dragon Ball Z Kai",
                                    "grandparentRatingKey": "13000",
                                    "parentIndex": 1,
                                    "index": 100,
                                    "librarySectionID": 3,
                                    "duration": 1440000,
                                    "viewOffset": 188321,
                                    "lastViewedAt": 1764449000
                                  }
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchContinueWatching(
                serverBaseUrl = "https://localhost:${server.port}",
                serverId = "srv-1",
                clientIdentifier = "cid",
                serverToken = "secret-tok",
                eligibleSectionIds = setOf("1", "2", "3")
            )

            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            // Sortiert nach lastViewedAt desc: DBZ Kai (1764449000), Sweetpea (1764445000), Other Mommy (1764440000)
            // Unpinned section 9 & music track ausgeschlossen; Other Mommy dedupliziert!
            assertEquals(listOf("13000", "5800", "180815"), items.map { it.id })
            assertEquals(13, items[0].progressPercent)
            assertEquals("13371", items[0].playableRatingKey)
            assertEquals("3", items[0].librarySectionId)
        }
    }

    @Test
    fun `fetchRecentlyAdded parses Plex clearLogo into logoUrl and falls back to null when absent`() = runBlocking {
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
                            "ratingKey": "5001",
                            "type": "movie",
                            "title": "Dune: Part Two",
                            "year": 2024,
                            "thumb": "/library/metadata/5001/thumb/1",
                            "Image": [
                              { "type": "coverPoster", "url": "/library/metadata/5001/thumb/1" },
                              { "type": "clearLogo", "url": "/library/metadata/5001/clearLogo/1" }
                            ]
                          },
                          {
                            "ratingKey": "5002",
                            "type": "movie",
                            "title": "No Logo Film",
                            "year": 2025,
                            "thumb": "/library/metadata/5002/thumb/1"
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchRecentlyAdded("https://localhost:${server.port}", "srv-1", "cid", "secret-tok")

            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            assertEquals(2, items.size)
            assertTrue(items[0].logoUrl?.contains("clearLogo") == true)
            assertEquals(null, items[1].logoUrl)
        }
    }

    @Test
    fun `searchMedia sends includeGuids=1 and parses valid, missing, multi-provider, invalid, and duplicate Guid entries`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Hub": [
                          {
                            "type": "movie",
                            "title": "Movies",
                            "Metadata": [
                              {
                                "ratingKey": "101",
                                "type": "movie",
                                "title": "Der Wüstenplanet",
                                "year": 1984,
                                "Guid": [
                                  { "id": "tmdb://841" }
                                ]
                              },
                              {
                                "ratingKey": "102",
                                "type": "movie",
                                "title": "No Guid Movie",
                                "year": 2020
                              },
                              {
                                "ratingKey": "103",
                                "type": "movie",
                                "title": "Empty Guid Movie",
                                "year": 2021,
                                "Guid": []
                              },
                              {
                                "ratingKey": "104",
                                "type": "movie",
                                "title": "Multi Provider Movie",
                                "year": 2022,
                                "Guid": [
                                  { "id": "plex://movie/5d776829151a60001f24b3db" },
                                  { "id": "imdb://tt1160419" },
                                  { "id": "tvdb://999888" },
                                  { "id": "TMDB://438631?lang=de" }
                                ]
                              },
                              {
                                "ratingKey": "105",
                                "type": "movie",
                                "title": "Invalid Guid Movie",
                                "year": 2023,
                                "Guid": [
                                  { "id": null },
                                  { "id": "tmdb://" },
                                  { "id": "tmdb://abc" },
                                  { "id": "tmdb://0" },
                                  { "id": "tmdb://-42" },
                                  { "id": "tmdb://123/bad" },
                                  { "id": "tvdb://777" }
                                ]
                              },
                              {
                                "ratingKey": "106",
                                "type": "movie",
                                "title": "Duplicate Tmdb Movie",
                                "year": 2024,
                                "Guid": [
                                  { "id": "tmdb://693134" },
                                  { "id": "tmdb://693134" }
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
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.searchMedia("https://localhost:${server.port}", "srv-1", "Dune", "cid", "secret-tok")

            val req = server.takeRequest()
            assertTrue(req.path?.contains("includeGuids=1") == true)

            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            assertEquals(6, items.size)

            // 1. Valid TMDB Guid on localized Plex title
            assertEquals("Der Wüstenplanet", items[0].title)
            assertEquals(841L, items[0].externalIds.tmdbId)

            // 2 & 3. Missing or empty Guid list preserves metadata
            assertEquals("No Guid Movie", items[1].title)
            assertEquals(null, items[1].externalIds.tmdbId)
            assertEquals("Empty Guid Movie", items[2].title)
            assertEquals(null, items[2].externalIds.tmdbId)

            // 4. Multiple provider Guids do not confuse tvdb/imdb with tmdb
            assertEquals(438631L, items[3].externalIds.tmdbId)
            assertEquals(999888L, items[3].externalIds.tvdbId)
            assertEquals("tt1160419", items[3].externalIds.imdbId)

            // 5. Invalid/malformed TMDB Guids are ignored while valid tvdb is kept
            assertEquals(null, items[4].externalIds.tmdbId)
            assertEquals(777L, items[4].externalIds.tvdbId)

            // 6. Duplicate TMDB Guid entries resolve cleanly
            assertEquals(693134L, items[5].externalIds.tmdbId)
        }
    }

    @Test
    fun `fetchSectionCollections parses movie and series collections handles missing artwork deduplicates and paginates`() = runBlocking {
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
                            "ratingKey": "9001",
                            "type": "collection",
                            "subtype": "movie",
                            "title": "Dune Saga",
                            "titleSort": "Dune Saga",
                            "summary": "Arrakis Chroniken",
                            "thumb": "/library/collections/9001/composite/1",
                            "art": "/library/collections/9001/art/1",
                            "childCount": 2,
                            "smart": 0
                          },
                          {
                            "ratingKey": "9002",
                            "type": "collection",
                            "subtype": "show",
                            "title": "",
                            "childCount": 0
                          }
                        ]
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
                        "Metadata": [
                          {
                            "ratingKey": "9001",
                            "type": "collection",
                            "subtype": "movie",
                            "title": "Dune Saga Duplicate",
                            "childCount": 2
                          },
                          {
                            "ratingKey": "9003",
                            "type": "collection",
                            "subtype": "show",
                            "title": "Anime Klassiker",
                            "leafCount": 5,
                            "smart": 1
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchSectionCollections(
                serverBaseUrl = "https://localhost:${server.port}",
                serverId = "srv-1",
                sectionId = "1",
                clientIdentifier = "cid",
                serverToken = "secret-tok",
                limit = 2
            )

            val req1 = server.takeRequest()
            assertTrue(req1.path?.contains("/library/sections/1/collections") == true)
            assertTrue(req1.path?.contains("X-Plex-Container-Start=0") == true)

            assertTrue(res is AppResult.Success)
            val cols = (res as AppResult.Success).data
            assertEquals(2, cols.size)
            assertEquals("9001", cols[0].id)
            assertEquals("Dune Saga", cols[0].title)
            assertEquals(MediaType.MOVIE, cols[0].subtype)
            assertEquals(2, cols[0].itemCount)
            assertTrue(cols[0].posterUrl?.contains("transcode") == true)
            assertTrue(cols[0].backdropUrl?.contains("transcode") == true)
            assertFalse(cols[0].smart)

            assertEquals("9002", cols[1].id)
            assertEquals("Unbenannte Sammlung", cols[1].title)
            assertEquals(MediaType.SERIES, cols[1].subtype)
            assertEquals(0, cols[1].itemCount)
            assertEquals(null, cols[1].posterUrl)
            assertEquals(null, cols[1].backdropUrl)
        }
    }

    @Test
    fun `fetchSectionCollections returns empty list when section has no collections`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"Metadata":[]}}"""))
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchSectionCollections("https://localhost:${server.port}", "srv-1", "1", "cid", "tok")
            assertTrue(res is AppResult.Success)
            assertTrue((res as AppResult.Success).data.isEmpty())
        }
    }

    @Test
    fun `fetchCollectionItems supports mixed members 404 fallback to metadata children and deduplication`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            // First endpoint /library/collections/9001/children returns 404 -> falls back to /library/metadata/9001/children
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "Metadata": [
                          { "ratingKey": "101", "type": "movie", "title": "Dune", "year": 2021 },
                          { "ratingKey": "102", "type": "show", "title": "Dune: Prophecy", "year": 2024 },
                          { "ratingKey": "101", "type": "movie", "title": "Dune", "year": 2021 }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchCollectionItems("https://localhost:${server.port}", "srv-1", "9001", "cid", "tok")

            val req1 = server.takeRequest()
            val req2 = server.takeRequest()
            assertTrue(req1.path?.startsWith("/library/collections/9001/children") == true)
            assertTrue(req2.path?.startsWith("/library/metadata/9001/children") == true)

            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            assertEquals(2, items.size)
            assertEquals(listOf("101", "102"), items.map { it.id })
            assertEquals(listOf(MediaType.MOVIE, MediaType.SERIES), items.map { it.type })
        }
    }

    @Test
    fun `fetchSeriesDetail loads more than 12 seasons and maps episode artwork and overview`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            val seasonMeta = (1..14).joinToString(",") { s ->
                """{"ratingKey":"s-$s","type":"season","title":"Staffel $s","index":$s}"""
            }
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path == "/library/metadata/show-1" -> MockResponse().setResponseCode(200).setBody(
                            """{"MediaContainer":{"Metadata":[{"ratingKey":"show-1","type":"show","title":"Long Show","art":"/library/metadata/show-1/art/1"}]}}"""
                        )
                        path == "/library/metadata/show-1/children" -> MockResponse().setResponseCode(200).setBody(
                            """{"MediaContainer":{"Metadata":[$seasonMeta]}}"""
                        )
                        path.startsWith("/library/metadata/s-") && path.endsWith("/children") -> {
                            val sNum = path.removePrefix("/library/metadata/s-").removeSuffix("/children").toInt()
                            MockResponse().setResponseCode(200).setBody(
                                """{"MediaContainer":{"Metadata":[{"ratingKey":"ep-${sNum}01","type":"episode","title":"Folge ${sNum}.1","index":1,"duration":2400000,"thumb":"/library/metadata/ep-${sNum}01/thumb/1","summary":"Beschreibung Staffel $sNum"}]}}"""
                            )
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchSeriesDetail("https://localhost:${server.port}", "srv-1", "show-1", "cid", "tok")

            assertTrue(res is AppResult.Success)
            val detail = (res as AppResult.Success).data
            assertEquals(14, detail.seasons.size)
            assertEquals(14, detail.seasons.last().seasonNumber)
            val ep14 = detail.seasons.last().episodes.first()
            assertEquals("ep-1401", ep14.ratingKey)
            assertEquals("Beschreibung Staffel 14", ep14.overview)
            assertTrue(ep14.artworkUrl?.contains("transcode") == true)
            assertFalse(ep14.artworkUrl?.contains("tok") == true)
        }
    }

    @Test
    fun `toDomain preserves https clearLogo URLs without corrupting via transcodeUrl and blocks http`() = runBlocking {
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
                            "ratingKey": "1",
                            "type": "movie",
                            "title": "External HTTPS Logo",
                            "Image": [{ "type": "clearLogo", "url": "https://metadata-static.plex.tv/logo.png" }]
                          },
                          {
                            "ratingKey": "2",
                            "type": "show",
                            "title": "Metadata URI Logo",
                            "Image": [{ "type": "clearLogo", "url": "metadata://art/clearLogo" }]
                          },
                          {
                            "ratingKey": "3",
                            "type": "movie",
                            "title": "Insecure HTTP Logo",
                            "Image": [{ "type": "clearLogo", "url": "http://insecure.local/logo.png" }]
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchRecentlyAdded("https://localhost:${server.port}", "srv-1", "cid", "tok")

            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            assertEquals("https://metadata-static.plex.tv/logo.png", items[0].logoUrl)
            assertTrue(items[1].logoUrl?.contains("url=metadata%3A%2F%2Fart%2FclearLogo") == true)
            assertEquals(null, items[2].logoUrl)
        }
    }

    @Test
    fun `fetchClearLogoCandidates maps realistic Plex clearLogos with tmdb, fanarttv, relative, selected and skips invalid`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "size": 6,
                        "Metadata": [
                          {
                            "key": "https://metadata-static.plex.tv/6/683a142553/6b303d7bfde0edc3f9f57cbf3685e3b5.png",
                            "ratingKey": "https://metadata-static.plex.tv/6/683a142553/6b303d7bfde0edc3f9f57cbf3685e3b5.png",
                            "thumb": "https://images.plex.tv/photo?height=270&width=480&minSize=1&upscale=1&url=https%3A%2F%2Fmetadata-static.plex.tv%2F6.png",
                            "selected": false,
                            "provider": "tmdb"
                          },
                          {
                            "key": "https://metadata-static.plex.tv/f/009125463f/fc15a021c87a5602261f3f351911ea02.png",
                            "ratingKey": "https://metadata-static.plex.tv/f/009125463f/fc15a021c87a5602261f3f351911ea02.png",
                            "thumb": "https://assets.fanart.tv/preview/avengers-endgame-5caa434e2180c.png",
                            "selected": true,
                            "provider": "fanarttv"
                          },
                          {
                            "key": "media://local/clearLogo.png",
                            "thumb": "/library/metadata/14079/file?url=media%3A%2F%2Flocal%2FclearLogo.png",
                            "selected": false,
                            "provider": "local"
                          },
                          {
                            "key": "http://insecure.local/logo.png",
                            "thumb": "http://insecure.local/thumb.png",
                            "selected": false,
                            "provider": "tmdb"
                          },
                          {
                            "key": "",
                            "thumb": null,
                            "selected": false
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchClearLogoCandidates("https://localhost:${server.port}", "14079", "cid", "secret-tok")

            assertTrue(res is AppResult.Success)
            val candidates = (res as AppResult.Success).data
            assertEquals(3, candidates.size)
            assertEquals("tmdb", candidates[0].provider)
            assertFalse(candidates[0].selected)
            assertEquals("https://metadata-static.plex.tv/6/683a142553/6b303d7bfde0edc3f9f57cbf3685e3b5.png", candidates[0].url)
            assertEquals(null, candidates[0].language) // PMS provides no language -> must not be invented
            assertEquals("fanarttv", candidates[1].provider)
            assertTrue(candidates[1].selected)
            assertTrue(candidates[2].url.contains("/photo/:/transcode"))
            assertFalse(candidates[2].url.contains("secret-tok"))

            val req = server.takeRequest()
            assertEquals("/library/metadata/14079/clearLogos", req.path)
            assertEquals("secret-tok", req.getHeader("X-Plex-Token"))
        }
    }

    @Test
    fun `fetchClearLogoCandidates handles empty response, 404, 500, 401 and cleartext block`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"size":0,"Metadata":[]}}"""))
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(500))
            server.enqueue(MockResponse().setResponseCode(401))
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val base = "https://localhost:${server.port}"

            val emptyRes = api.fetchClearLogoCandidates(base, "14079", "cid", "tok")
            assertTrue(emptyRes is AppResult.Success && emptyRes.data.isEmpty())

            val notFoundRes = api.fetchClearLogoCandidates(base, "14079", "cid", "tok")
            assertTrue(notFoundRes is AppResult.Success && notFoundRes.data.isEmpty())

            val err500 = api.fetchClearLogoCandidates(base, "14079", "cid", "tok")
            assertTrue(err500 is AppResult.Error && err500.error is AppError.Network)

            val err401 = api.fetchClearLogoCandidates(base, "14079", "cid", "tok")
            assertTrue(err401 is AppResult.Error && err401.error is AppError.Auth)

            val httpBlocked = api.fetchClearLogoCandidates("http://192.168.250.69:32400", "14079", "cid", "tok")
            assertTrue(httpBlocked is AppResult.Error && httpBlocked.error is AppError.CleartextBlocked)
        }
    }

    @Test
    fun `fetchSeriesDetail paginates all seasons and episodes, handles late-page unwatched and load failures`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                    val path = request.path ?: ""
                    return when {
                        path == "/library/metadata/600" -> MockResponse().setResponseCode(200).setBody(
                            """{"MediaContainer":{"Metadata":[{"ratingKey":"600","type":"show","title":"Long Show","year":2020}]}}"""
                        )
                        path.startsWith("/library/metadata/600/children") -> MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "MediaContainer": {
                                "totalSize": 3,
                                "Metadata": [
                                  {"ratingKey":"610","type":"season","title":"Staffel 1","index":1,"leafCount":105},
                                  {"ratingKey":"620","type":"season","title":"Staffel 2","index":2,"leafCount":105},
                                  {"ratingKey":"630","type":"season","title":"Staffel 3","index":3,"leafCount":4}
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                        path == "/library/metadata/610/children" -> {
                            val eps = (1..100).joinToString(",") { i ->
                                """{"ratingKey":"610-$i","type":"episode","title":"E$i","index":$i,"viewCount":1,"duration":1200000}"""
                            }
                            MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"totalSize":105,"Metadata":[$eps]}}""")
                        }
                        path.startsWith("/library/metadata/610/children") && path.contains("X-Plex-Container-Start=100") -> {
                            val eps = (101..105).joinToString(",") { i ->
                                """{"ratingKey":"610-$i","type":"episode","title":"E$i","index":$i,"viewCount":1,"duration":1200000}"""
                            }
                            MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"totalSize":105,"Metadata":[$eps]}}""")
                        }
                        path == "/library/metadata/620/children" -> {
                            val eps = (1..100).joinToString(",") { i ->
                                """{"ratingKey":"620-$i","type":"episode","title":"E$i","index":$i,"viewCount":1,"duration":1200000}"""
                            }
                            MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"totalSize":105,"Metadata":[$eps]}}""")
                        }
                        path.startsWith("/library/metadata/620/children") && path.contains("X-Plex-Container-Start=100") -> {
                            val eps = (101..105).joinToString(",") { i ->
                                val vc = if (i == 104) 0 else 1
                                """{"ratingKey":"620-$i","type":"episode","title":"E$i","index":$i,"viewCount":$vc,"duration":1200000}"""
                            }
                            MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"totalSize":105,"Metadata":[$eps]}}""")
                        }
                        path.startsWith("/library/metadata/630/children") -> MockResponse().setResponseCode(500)
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchSeriesDetail("https://localhost:${server.port}", "srv-1", "600", "cid", "tok")
            assertTrue(res is AppResult.Success)
            val detail = (res as AppResult.Success).data
            assertEquals(3, detail.seasons.size)

            // Case 10: Full pagination -> all 105 episodes watched -> COMPLETED
            assertEquals(105, detail.seasons[0].episodes.size)
            assertTrue(detail.seasons[0].episodesComplete)
            assertEquals(com.plexcinema.domain.model.SeasonCompletionStatus.COMPLETED, detail.seasons[0].completionStatus)

            // Case 11: Unwatched episode on page 2 (ep 104 viewCount=0) -> NOT_COMPLETED
            assertEquals(105, detail.seasons[1].episodes.size)
            assertTrue(detail.seasons[1].episodesComplete)
            assertEquals(com.plexcinema.domain.model.SeasonCompletionStatus.NOT_COMPLETED, detail.seasons[1].completionStatus)

            // Case 12: Error loading season 3 -> episodesComplete=false -> UNKNOWN
            assertEquals(0, detail.seasons[2].episodes.size)
            assertEquals(false, detail.seasons[2].episodesComplete)
            assertEquals(com.plexcinema.domain.model.SeasonCompletionStatus.UNKNOWN, detail.seasons[2].completionStatus)
        }
    }

    @Test
    fun `fetchRecentlyAddedPage aggregates sections, deduplicates series by newest addedAt, filters non-video, and computes hasMore`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        val seenTokensInQuery = mutableListOf<String>()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl?.encodedPath.orEmpty()
                    if (request.path?.contains("secret-tok") == true) {
                        seenTokensInQuery += request.path.orEmpty()
                    }
                    assertEquals("secret-tok", request.getHeader("X-Plex-Token"))
                    return when (path) {
                        "/library/sections/1/recentlyAdded" -> MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "MediaContainer": {
                                "size": 2,
                                "totalSize": 50,
                                "Metadata": [
                                  {"ratingKey": "m1", "type": "movie", "title": "New Movie", "addedAt": 2000, "updatedAt": 2000, "librarySectionID": 1},
                                  {"ratingKey": "a1", "type": "artist", "title": "Should Be Filtered", "addedAt": 9999, "librarySectionID": 1}
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                        "/library/sections/2/recentlyAdded" -> MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "MediaContainer": {
                                "size": 2,
                                "totalSize": 10,
                                "Metadata": [
                                  {"ratingKey": "sea1", "type": "season", "title": "Season 1", "parentRatingKey": "show10", "parentTitle": "Andor", "parentThumb": "/library/metadata/show10/thumb/1", "addedAt": 1500, "librarySectionID": 2},
                                  {"ratingKey": "ep99", "type": "episode", "title": "Finale", "grandparentRatingKey": "show10", "grandparentTitle": "Andor", "grandparentThumb": "/library/metadata/show10/thumb/2", "addedAt": 4000, "librarySectionID": 2}
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchRecentlyAddedPage(
                serverBaseUrl = "https://localhost:${server.port}",
                serverId = "srv-1",
                clientIdentifier = "cid",
                serverToken = "secret-tok",
                eligibleSectionIds = setOf("1", "2"),
                limit = 24
            )

            assertTrue(res is AppResult.Success)
            val page = (res as AppResult.Success).data
            assertEquals(listOf("show10", "m1"), page.items.map { it.id })
            assertEquals(4000L, page.items.first().addedAtEpochSec)
            assertTrue(page.hasMore)
            assertEquals(60, page.reportedTotalSize)
            assertEquals(0, page.partialFailureCount)
            assertTrue(seenTokensInQuery.isEmpty())
        }
    }

    @Test
    fun `fetchRecentlyAddedPage tolerates partial failure, falls back on 404, and returns error when all sections fail`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl?.encodedPath.orEmpty()
                    val sort = request.requestUrl?.queryParameter("sort")
                    return when {
                        path == "/library/sections/1/recentlyAdded" -> MockResponse().setResponseCode(404)
                        path == "/library/sections/1/all" && sort == "addedAt:desc" -> MockResponse().setResponseCode(200).setBody(
                            """{"MediaContainer":{"size":1,"totalSize":1,"Metadata":[{"ratingKey":"m1","type":"movie","title":"Fallback Movie","addedAt":1234,"librarySectionID":1}]}}"""
                        )
                        path == "/library/sections/2/recentlyAdded" -> MockResponse().setResponseCode(500)
                        path == "/library/sections/9/recentlyAdded" -> MockResponse().setResponseCode(500)
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val base = "https://localhost:${server.port}"

            // Partial failure (sec 1 succeeds via 404 fallback, sec 2 fails with 500) -> Success with partialFailureCount=1
            val partial = api.fetchRecentlyAddedPage(base, "srv-1", "cid", "tok", eligibleSectionIds = setOf("1", "2"), limit = 24)
            assertTrue(partial is AppResult.Success)
            val page = (partial as AppResult.Success).data
            assertEquals(listOf("m1"), page.items.map { it.id })
            assertEquals(1, page.partialFailureCount)
            assertFalse(page.hasMore)

            // Full failure (only sec 9, returns 500) -> Error
            val fullFail = api.fetchRecentlyAddedPage(base, "srv-1", "cid", "tok", eligibleSectionIds = setOf("9"), limit = 24)
            assertTrue(fullFail is AppResult.Error)
        }
    }

    @Test
    fun `fetchSectionItems maps viewedLeafCount and leafCount for series seen indicator policy`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "MediaContainer": {
                        "size": 2,
                        "totalSize": 2,
                        "Metadata": [
                          {"ratingKey": "show-done", "type": "show", "title": "Completed Show", "leafCount": 12, "viewedLeafCount": 12, "librarySectionID": 2},
                          {"ratingKey": "show-partial", "type": "show", "title": "In Progress Show", "leafCount": 12, "viewedLeafCount": 7, "librarySectionID": 2}
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = PlexMediaApi(client, dispatchers, AppLogger())
            val res = api.fetchSectionItems("https://localhost:${server.port}", "srv-1", "2", "cid", "tok")
            assertTrue(res is AppResult.Success)
            val items = (res as AppResult.Success).data
            assertEquals(2, items.size)
            assertEquals(12, items[0].leafCount)
            assertEquals(12, items[0].viewedLeafCount)
            assertTrue(com.plexcinema.domain.usecase.SeenIndicatorPolicy.isSeen(items[0]))

            assertEquals(12, items[1].leafCount)
            assertEquals(7, items[1].viewedLeafCount)
            assertFalse(com.plexcinema.domain.usecase.SeenIndicatorPolicy.isSeen(items[1]))
        }
    }
}
