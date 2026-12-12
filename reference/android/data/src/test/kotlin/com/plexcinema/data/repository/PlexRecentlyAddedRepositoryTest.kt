package com.plexcinema.data.repository

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AppThemePreset
import com.plexcinema.domain.model.HeroTrendingSource
import com.plexcinema.domain.model.PlexAuthStatus
import com.plexcinema.domain.model.PlexLibrarySection
import com.plexcinema.domain.model.PlexPinPollResult
import com.plexcinema.domain.model.PlexPinSession
import com.plexcinema.domain.model.PlexServerInfo
import com.plexcinema.domain.model.PlexServerStatus
import com.plexcinema.domain.model.PlexSessionSnapshot
import com.plexcinema.domain.model.PreferredAudioLanguage
import com.plexcinema.domain.repository.PlexAuthRepository
import com.plexcinema.domain.repository.SecretStorage
import com.plexcinema.domain.repository.SettingsRepository
import com.plexcinema.integrations.plex.PlexMediaApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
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
import java.util.concurrent.atomic.AtomicInteger

class PlexRecentlyAddedRepositoryTest {

    private class FakeSecretStorage : SecretStorage {
        private val secrets = mutableMapOf(
            PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN to "tok-account",
            PlexAuthRepositoryImpl.serverTokenKey("srv-1") to "tok-server-1",
            PlexAuthRepositoryImpl.serverTokenKey("srv-2") to "tok-server-2"
        )
        override suspend fun putSecret(key: String, value: String) { secrets[key] = value }
        override suspend fun getSecret(key: String): String? = secrets[key]
        override suspend fun clearSecret(key: String) { secrets.remove(key) }
        override suspend fun hasKey(key: String): Boolean = secrets.containsKey(key)
    }

    private class FakeMetadataStore : PlexMetadataStore {
        private val map = mutableMapOf("plex_client_identifier" to "cid-test")
        override suspend fun getString(key: String): String? = map[key]
        override suspend fun putString(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
        override suspend fun clearKeys(vararg keys: String) { keys.forEach { map.remove(it) } }
    }

    private class FakeAuthRepository(initial: PlexSessionSnapshot) : PlexAuthRepository {
        val state = MutableStateFlow(initial)
        override val sessionState: StateFlow<PlexSessionSnapshot> = state
        override suspend fun restoreSession() = AppResult.Success(state.value)
        override suspend fun startPinLogin(): AppResult<PlexPinSession> = error("unused")
        override suspend fun pollPinStatus(pinSession: PlexPinSession): AppResult<PlexPinPollResult> = error("unused")
        override suspend fun discoverServers() = AppResult.Success(emptyList<PlexServerInfo>())
        override suspend fun selectServerAndConnect(machineIdentifier: String) = AppResult.Success(emptyList<PlexLibrarySection>())
        override suspend fun refreshLibraries() = AppResult.Success(emptyList<PlexLibrarySection>())
        override suspend fun logout() {}
    }

    private class FakeSettingsRepository(initialUnpinned: Set<String> = emptySet()) : SettingsRepository {
        val unpinned = MutableStateFlow(initialUnpinned)
        override val unpinnedLibraryIds: Flow<Set<String>> = unpinned
        override val selectedThemePreset: Flow<AppThemePreset> = flowOf(AppThemePreset.VELVET_GALLERY)
        override val heroTrendingSource: Flow<HeroTrendingSource> = flowOf(HeroTrendingSource.AUTO)
        override val traktClientId: Flow<String> = flowOf("")
        override val preferredAudioLanguage: Flow<PreferredAudioLanguage> = flowOf(PreferredAudioLanguage.PLEX_DEFAULT)
        override suspend fun setLibraryPinned(sectionId: String, pinned: Boolean) {
            unpinned.value = if (pinned) unpinned.value - sectionId else unpinned.value + sectionId
        }
        override suspend fun setThemePreset(preset: AppThemePreset) {}
        override suspend fun setHeroTrendingSource(source: HeroTrendingSource) {}
        override suspend fun setTraktClientId(clientId: String) {}
        override suspend fun setPreferredAudioLanguage(language: PreferredAudioLanguage) {}
    }

    private fun httpsClientAndServerCert(): Pair<OkHttpClient, HandshakeCertificates> {
        val heldCert = HeldCertificate.Builder()
            .commonName("localhost")
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(heldCert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(heldCert.certificate).build()
        val client = OkHttpClient.Builder()
            .sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
            .build()
        return client to serverCerts
    }

    @Test
    fun `getRecentlyAddedPage filters unpinned and non-video sections, caches per sectionSig, and supports forceRefresh`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        val sec1Hits = AtomicInteger(0)
        val sec2Hits = AtomicInteger(0)
        val musicHits = AtomicInteger(0)

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl?.encodedPath.orEmpty()
                    val sizeParam = request.requestUrl?.queryParameter("X-Plex-Container-Size")?.toIntOrNull() ?: 24
                    return when (path) {
                        "/library/sections/1/recentlyAdded" -> {
                            sec1Hits.incrementAndGet()
                            MockResponse().setResponseCode(200).setBody(
                                """
                                {
                                  "MediaContainer": {
                                    "size": 1,
                                    "totalSize": 30,
                                    "Metadata": [
                                      {"ratingKey": "m1", "type": "movie", "title": "Movie 1", "addedAt": 2000, "librarySectionID": 1}
                                    ]
                                  }
                                }
                                """.trimIndent()
                            )
                        }
                        "/library/sections/2/recentlyAdded" -> {
                            sec2Hits.incrementAndGet()
                            MockResponse().setResponseCode(200).setBody(
                                """
                                {
                                  "MediaContainer": {
                                    "size": 2,
                                    "totalSize": ${if (sizeParam >= 48) 2 else 2},
                                    "Metadata": [
                                      {"ratingKey": "ep1", "type": "episode", "title": "Ep 1", "grandparentRatingKey": "s1", "grandparentTitle": "Show 1", "addedAt": 1000, "librarySectionID": 2},
                                      {"ratingKey": "ep2", "type": "episode", "title": "Ep 2", "grandparentRatingKey": "s1", "grandparentTitle": "Show 1", "addedAt": 3000, "librarySectionID": 2}
                                    ]
                                  }
                                }
                                """.trimIndent()
                            )
                        }
                        "/library/sections/3/recentlyAdded" -> {
                            musicHits.incrementAndGet()
                            MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"size":0,"Metadata":[]}}""")
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val baseUrl = "https://localhost:${server.port}"

            val auth = FakeAuthRepository(
                PlexSessionSnapshot(
                    authStatus = PlexAuthStatus.CONNECTED,
                    activeServer = PlexServerStatus(
                        serverName = "Home PMS",
                        machineIdentifier = "srv-1",
                        activeBaseUrl = baseUrl,
                        version = "1.41.0",
                        isHttps = true,
                        isPlexDirect = false,
                        isLocal = true
                    ),
                    libraries = listOf(
                        PlexLibrarySection("1", "Filme", "movie"),
                        PlexLibrarySection("2", "Serien", "show"),
                        PlexLibrarySection("3", "Musik", "artist"),
                        PlexLibrarySection("4", "Fotos", "photo")
                    )
                )
            )
            val settings = FakeSettingsRepository()
            val dispatchers = AppDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined, Dispatchers.Unconfined)
            val repo = PlexMediaRepositoryImpl(
                mediaApi = PlexMediaApi(client, dispatchers, AppLogger()),
                authRepository = auth,
                secretStorage = FakeSecretStorage(),
                metadataStore = FakeMetadataStore(),
                artworkAuthProvider = PlexArtworkAuthProvider(),
                settingsRepository = settings
            )

            // 1. Initial load: movie (sec 1) + show (sec 2), NO music/photo requests, show deduplicated with addedAt=3000
            val first = repo.getRecentlyAddedPage(limit = 24, forceRefresh = false)
            assertTrue(first is AppResult.Success)
            val firstPage = (first as AppResult.Success).data
            assertEquals(listOf("s1", "m1"), firstPage.items.map { it.id })
            assertTrue(firstPage.hasMore) // sec 1 reports totalSize=30 > 1
            assertEquals(1, sec1Hits.get())
            assertEquals(1, sec2Hits.get())
            assertEquals(0, musicHits.get())

            // 2. Second call hits cache (zero extra HTTP requests)
            val cached = repo.getRecentlyAddedPage(limit = 24, forceRefresh = false)
            assertTrue(cached is AppResult.Success)
            assertEquals(1, sec1Hits.get())
            assertEquals(1, sec2Hits.get())

            // 3. forceRefresh bypasses cache
            val forced = repo.getRecentlyAddedPage(limit = 24, forceRefresh = true)
            assertTrue(forced is AppResult.Success)
            assertEquals(2, sec1Hits.get())
            assertEquals(2, sec2Hits.get())

            // 4. Unpinning section 2 changes sectionSig cache key immediately and excludes section 2
            settings.setLibraryPinned("2", pinned = false)
            val afterUnpin = repo.getRecentlyAddedPage(limit = 24, forceRefresh = false)
            assertTrue(afterUnpin is AppResult.Success)
            assertEquals(listOf("m1"), (afterUnpin as AppResult.Success).data.items.map { it.id })
            assertEquals(3, sec1Hits.get())
            assertEquals(2, sec2Hits.get())

            // 5. Unpinning all video sections yields empty list without network calls
            settings.setLibraryPinned("1", pinned = false)
            val allUnpinned = repo.getRecentlyAddedPage(limit = 24, forceRefresh = false)
            assertTrue(allUnpinned is AppResult.Success)
            assertTrue((allUnpinned as AppResult.Success).data.items.isEmpty())
            assertFalse(allUnpinned.data.hasMore)
            assertEquals(3, sec1Hits.get())
        }
    }

    private fun sectionBody(vararg items: String) =
        """{"MediaContainer":{"size":${items.size},"Metadata":[${items.joinToString(",")}]}}"""

    private fun entry(id: String, type: String, title: String, year: Int, tmdb: Long) =
        """{"ratingKey":"$id","type":"$type","title":"$title","year":$year,"Guid":[{"id":"tmdb://$tmdb"}]}"""

    @Test
    fun `getMovies and getSeries index all pinned libraries of their type in server order`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        val hits = java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>()
        val serienFails = java.util.concurrent.atomic.AtomicBoolean(true)
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl?.encodedPath.orEmpty()
                    hits.getOrPut(path) { AtomicInteger() }.incrementAndGet()
                    return when (path) {
                        // 4K answers last, so a merge by completion order would put it behind „Filme“.
                        "/library/sections/10/all" -> MockResponse().setBodyDelay(300, java.util.concurrent.TimeUnit.MILLISECONDS)
                            .setBody(sectionBody(entry("k1", "movie", "The Gallerist", 2026, 1001)))
                        "/library/sections/11/all" -> MockResponse().setBody(
                            sectionBody(entry("f1", "movie", "The Gallerist", 2026, 1001), entry("f2", "movie", "Stolz und Vorurteil", 2005, 4348))
                        )
                        "/library/sections/12/all" -> MockResponse().setBody(sectionBody(entry("a1", "show", "Anime A", 2020, 5005)))
                        "/library/sections/13/all" -> if (serienFails.get()) MockResponse().setResponseCode(500) else MockResponse().setBody(
                            // a1 again: the same Plex id from a second library is kept once, from the first library.
                            sectionBody(entry("s1", "show", "Stolz und Vorurteil", 2026, 2002), entry("a1", "show", "Doppelt", 2020, 5005))
                        )
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val auth = FakeAuthRepository(
                PlexSessionSnapshot(
                    authStatus = PlexAuthStatus.CONNECTED,
                    activeServer = PlexServerStatus(
                        serverName = "Home PMS", machineIdentifier = "srv-1", activeBaseUrl = "https://localhost:${server.port}",
                        version = "1.41.0", isHttps = true, isPlexDirect = false, isLocal = true
                    ),
                    libraries = listOf(
                        PlexLibrarySection("10", "4K", "movie"),
                        PlexLibrarySection("11", "Filme", "movie"),
                        PlexLibrarySection("12", "Anime", "show"),
                        PlexLibrarySection("13", "Serien", "show"),
                        PlexLibrarySection("14", "Musik", "artist")
                    )
                )
            )
            val settings = FakeSettingsRepository(initialUnpinned = setOf("10"))
            val dispatchers = AppDispatchers(Dispatchers.IO, Dispatchers.IO, Dispatchers.Unconfined)
            val repo = PlexMediaRepositoryImpl(
                mediaApi = PlexMediaApi(client, dispatchers, AppLogger()),
                authRepository = auth,
                secretStorage = FakeSecretStorage(),
                metadataStore = FakeMetadataStore(),
                artworkAuthProvider = PlexArtworkAuthProvider(),
                settingsRepository = settings
            )
            fun count(id: String) = hits["/library/sections/$id/all"]?.get() ?: 0

            // A8 H5: pinned video libraries only (hidden 4K and music excluded), no request.
            assertEquals(setOf("11", "12", "13"), (repo.getPinnedVideoSectionIds() as AppResult.Success).data)

            // Hidden 4K excluded: movies only from „Filme“.
            val movies = repo.getMovies() as AppResult.Success
            assertEquals(listOf("f1", "f2"), movies.data.map { it.id })
            assertEquals(0, count("10"))

            // A failing selected library fails the whole series index, no partial result.
            assertTrue(repo.getSeries() is AppResult.Error)
            serienFails.set(false)
            val series = repo.getSeries() as AppResult.Success
            assertEquals(listOf("a1", "s1"), series.data.map { it.id })
            assertEquals("Anime A", series.data.first().title)
            assertEquals(0, count("14"))

            // 4K pinned again: included, in server order although it answers last.
            settings.setLibraryPinned("10", pinned = true)
            val withK = repo.getMovies() as AppResult.Success
            assertEquals(listOf("k1", "f1", "f2"), withK.data.map { it.id })

            // No pinned video library: empty success, no request.
            listOf("10", "11", "12", "13").forEach { settings.setLibraryPinned(it, pinned = false) }
            val before = hits.values.sumOf { it.get() }
            assertEquals(emptyList<Any>(), (repo.getMovies() as AppResult.Success).data)
            assertEquals(emptyList<Any>(), (repo.getSeries() as AppResult.Success).data)
            assertEquals(before, hits.values.sumOf { it.get() })
            assertEquals(0, count("14"))
        }
    }

    @Test
    fun `S2 T8 - session without library list is an error, never an empty catalog`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val auth = FakeAuthRepository(
                PlexSessionSnapshot(
                    authStatus = PlexAuthStatus.CONNECTED,
                    activeServer = PlexServerStatus(
                        serverName = "Home PMS", machineIdentifier = "srv-1", activeBaseUrl = "https://localhost:${server.port}",
                        version = "1.41.0", isHttps = true, isPlexDirect = false, isLocal = true
                    ),
                    libraries = emptyList()
                )
            )
            val dispatchers = AppDispatchers(Dispatchers.IO, Dispatchers.IO, Dispatchers.Unconfined)
            val repo = PlexMediaRepositoryImpl(
                mediaApi = PlexMediaApi(client, dispatchers, AppLogger()),
                authRepository = auth,
                secretStorage = FakeSecretStorage(),
                metadataStore = FakeMetadataStore(),
                artworkAuthProvider = PlexArtworkAuthProvider(),
                settingsRepository = FakeSettingsRepository()
            )
            assertTrue(repo.getMovies() is AppResult.Error)
            assertTrue(repo.getSeries() is AppResult.Error)
            assertTrue("A8 H5: pinned libraries unknown", repo.getPinnedVideoSectionIds() is AppResult.Error)
            assertEquals(0, server.requestCount)
        }
    }

    @Test
    fun `S1 - a partial library, collection or collection list is never cached, the retry loads fresh and caches`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        val failSecondPage = java.util.concurrent.atomic.AtomicBoolean(true)
        val hits = java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val url = request.requestUrl!!
                    val path = url.encodedPath
                    hits.getOrPut(path) { AtomicInteger() }.incrementAndGet()
                    val start = url.queryParameter("X-Plex-Container-Start")?.toInt() ?: 0
                    val size = url.queryParameter("X-Plex-Container-Size")?.toInt() ?: 250
                    if (start > 0 && failSecondPage.get()) return MockResponse().setResponseCode(500)
                    val type = if (path.endsWith("/collections")) "collection" else "movie"
                    val slice = (1..300).drop(start).take(size).joinToString(",") {
                        """{"ratingKey":"$type$it","type":"$type","subtype":"movie","title":"T$it"}"""
                    }
                    return MockResponse().setBody("""{"MediaContainer":{"totalSize":300,"Metadata":[$slice]}}""")
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val auth = FakeAuthRepository(
                PlexSessionSnapshot(
                    authStatus = PlexAuthStatus.CONNECTED,
                    activeServer = PlexServerStatus(
                        serverName = "Home PMS", machineIdentifier = "srv-1", activeBaseUrl = "https://localhost:${server.port}",
                        version = "1.41.0", isHttps = true, isPlexDirect = false, isLocal = true
                    ),
                    libraries = listOf(PlexLibrarySection("11", "Filme", "movie"))
                )
            )
            val dispatchers = AppDispatchers(Dispatchers.IO, Dispatchers.IO, Dispatchers.Unconfined)
            val repo = PlexMediaRepositoryImpl(
                mediaApi = PlexMediaApi(client, dispatchers, AppLogger()),
                authRepository = auth,
                secretStorage = FakeSecretStorage(),
                metadataStore = FakeMetadataStore(),
                artworkAuthProvider = PlexArtworkAuthProvider(),
                settingsRepository = FakeSettingsRepository()
            )
            fun total() = hits.values.sumOf { it.get() }

            // Page 2 fails: every list is an error (no partial success) …
            assertTrue(repo.getLibrarySectionItems("11") is AppResult.Error)
            assertTrue(repo.getLibraryCollections("11") is AppResult.Error)
            assertTrue(repo.getCollectionItems("77") is AppResult.Error)
            assertTrue(repo.getMovies() is AppResult.Error)
            // … and nothing was cached: the same calls hit the server again.
            val afterFailure = total()
            assertTrue(repo.getLibrarySectionItems("11") is AppResult.Error)
            assertEquals(afterFailure + 2, total())

            // Server healthy again: the retry loads the complete lists.
            failSecondPage.set(false)
            assertEquals(300, (repo.getLibrarySectionItems("11") as AppResult.Success).data.size)
            assertEquals(300, (repo.getLibraryCollections("11") as AppResult.Success).data.size)
            assertEquals(300, (repo.getCollectionItems("77") as AppResult.Success).data.size)
            // Complete results are cached: repeating them makes no request and returns no duplicates.
            val afterSuccess = total()
            assertEquals(300, (repo.getLibrarySectionItems("11") as AppResult.Success).data.distinctBy { it.id }.size)
            assertEquals(300, (repo.getLibrarySectionItems("11") as AppResult.Success).data.size)
            assertEquals(300, (repo.getLibraryCollections("11") as AppResult.Success).data.size)
            assertEquals(300, (repo.getCollectionItems("77") as AppResult.Success).data.size)
            assertEquals(afterSuccess, total())
        }
    }
}
