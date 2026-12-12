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
import com.plexcinema.integrations.plex.PlexPlaybackApi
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class PlexClearLogoCacheAndPlaybackTest {

    private class FakeSecretStorage : SecretStorage {
        private val secrets = mutableMapOf(
            PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN to "tok-account",
            PlexAuthRepositoryImpl.serverTokenKey("srv-1") to "tok-srv-1",
            PlexAuthRepositoryImpl.serverTokenKey("srv-2") to "tok-srv-2"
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

    private class MutableAuthRepository(initialServer: PlexServerStatus?) : PlexAuthRepository {
        private val _state = MutableStateFlow(
            PlexSessionSnapshot(
                authStatus = if (initialServer != null) PlexAuthStatus.CONNECTED else PlexAuthStatus.NOT_CONNECTED,
                activeServer = initialServer
            )
        )
        override val sessionState: StateFlow<PlexSessionSnapshot> = _state

        fun setServer(server: PlexServerStatus?) {
            _state.value = PlexSessionSnapshot(
                authStatus = if (server != null) PlexAuthStatus.CONNECTED else PlexAuthStatus.NOT_CONNECTED,
                activeServer = server
            )
        }

        override suspend fun restoreSession() = AppResult.Success(_state.value)
        override suspend fun startPinLogin(): AppResult<PlexPinSession> = error("unused")
        override suspend fun pollPinStatus(pinSession: PlexPinSession): AppResult<PlexPinPollResult> = error("unused")
        override suspend fun discoverServers() = AppResult.Success(emptyList<PlexServerInfo>())
        override suspend fun selectServerAndConnect(machineIdentifier: String) = AppResult.Success(emptyList<PlexLibrarySection>())
        override suspend fun refreshLibraries() = AppResult.Success(emptyList<PlexLibrarySection>())
        override suspend fun logout() { setServer(null) }
    }

    private class FakeSettingsRepository : SettingsRepository {
        override val unpinnedLibraryIds: Flow<Set<String>> = flowOf(emptySet())
        override val selectedThemePreset: Flow<AppThemePreset> = flowOf(AppThemePreset.VELVET_GALLERY)
        override val heroTrendingSource: Flow<HeroTrendingSource> = flowOf(HeroTrendingSource.AUTO)
        override val traktClientId: Flow<String> = flowOf("")
        override val preferredAudioLanguage: Flow<PreferredAudioLanguage> = flowOf(PreferredAudioLanguage.PLEX_DEFAULT)
        override suspend fun setLibraryPinned(sectionId: String, pinned: Boolean) {}
        override suspend fun setThemePreset(preset: AppThemePreset) {}
        override suspend fun setHeroTrendingSource(source: HeroTrendingSource) {}
        override suspend fun setTraktClientId(clientId: String) {}
        override suspend fun setPreferredAudioLanguage(language: PreferredAudioLanguage) {}
    }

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
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
        return client to serverCerts
    }

    private val dispatchers = AppDispatchers(Dispatchers.IO, Dispatchers.Default, Dispatchers.Unconfined)

    private fun serverStatus(id: String, name: String, baseUrl: String) = PlexServerStatus(
        serverName = name,
        machineIdentifier = id,
        version = "1.40.0",
        activeBaseUrl = baseUrl,
        isHttps = true,
        isPlexDirect = false,
        isLocal = true
    )

    @Test
    fun `positive cache, negative cache, language separation and server-switch invalidation`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        val hits = AtomicInteger(0)
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    hits.incrementAndGet()
                    return when (request.path) {
                        "/library/metadata/14079/clearLogos" -> MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "MediaContainer": {
                                "size": 2,
                                "Metadata": [
                                  {
                                    "key": "https://metadata-static.plex.tv/en.png",
                                    "selected": false,
                                    "provider": "tmdb",
                                    "language": "en"
                                  },
                                  {
                                    "key": "https://metadata-static.plex.tv/de.png",
                                    "selected": false,
                                    "provider": "tmdb",
                                    "language": "de"
                                  }
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                        "/library/metadata/99999/clearLogos" -> MockResponse().setResponseCode(200).setBody(
                            """{"MediaContainer":{"size":0,"Metadata":[]}}"""
                        )
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val baseUrl = "https://localhost:${server.port}"
            val auth = MutableAuthRepository(serverStatus("srv-1", "Home PMS", baseUrl))
            val repo = PlexMediaRepositoryImpl(
                mediaApi = PlexMediaApi(client, dispatchers, AppLogger()),
                authRepository = auth,
                secretStorage = FakeSecretStorage(),
                metadataStore = FakeMetadataStore(),
                artworkAuthProvider = PlexArtworkAuthProvider(),
                settingsRepository = FakeSettingsRepository()
            )

            // 1. Positive cache (de)
            val firstDe = repo.resolveClearLogo("14079", "de")
            assertEquals(AppResult.Success("https://metadata-static.plex.tv/de.png"), firstDe)
            assertEquals("https://metadata-static.plex.tv/de.png", repo.getCachedClearLogo("14079", "de"))
            assertEquals(1, hits.get())

            val secondDe = repo.resolveClearLogo("14079", "de")
            assertEquals(AppResult.Success("https://metadata-static.plex.tv/de.png"), secondDe)
            assertEquals(1, hits.get()) // Served from positive cache

            // 2. Language separation (en stored independently)
            val firstEn = repo.resolveClearLogo("14079", "en")
            assertEquals(AppResult.Success("https://metadata-static.plex.tv/en.png"), firstEn)
            assertEquals(2, hits.get())
            assertEquals("https://metadata-static.plex.tv/en.png", repo.getCachedClearLogo("14079", "en"))

            // 3. Negative cache
            val firstEmpty = repo.resolveClearLogo("99999", "de")
            assertEquals(AppResult.Success(null), firstEmpty)
            assertEquals(3, hits.get())
            assertEquals(
                com.plexcinema.domain.usecase.TitleLogoState.Unavailable,
                repo.getCachedClearLogoState("99999", "de")
            )
            val secondEmpty = repo.resolveClearLogo("99999", "de")
            assertEquals(AppResult.Success(null), secondEmpty)
            assertEquals(3, hits.get()) // Served from negative cache

            // 4. Server switch invalidates cache
            auth.setServer(serverStatus("srv-2", "Second PMS", baseUrl))
            assertNull(repo.getCachedClearLogo("14079", "de"))
            val afterSwitch = repo.resolveClearLogo("14079", "de")
            assertEquals(AppResult.Success("https://metadata-static.plex.tv/de.png"), afterSwitch)
            assertEquals(4, hits.get())

            // 5. Disconnect invalidates cache
            auth.setServer(null)
            assertNull(repo.getCachedClearLogo("14079", "de"))
        }
    }

    @Test
    fun `player cold-cache direct start, parent-series logo and next-episode overlay reuse warm cache`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        val clearLogoHits = AtomicInteger(0)
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/library/metadata/14079?includeMarkers=1&includeChapters=1" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "MediaContainer": {
                            "Metadata": [{
                              "ratingKey": "14079",
                              "title": "Avengers: Endgame",
                              "type": "movie",
                              "Image": [{ "type": "coverPoster", "url": "/library/metadata/14079/thumb/1" }],
                              "Media": [{ "Part": [{ "id": 1, "key": "/library/parts/1/1/endgame.mkv" }] }]
                            }]
                          }
                        }
                        """.trimIndent()
                    )
                    "/library/metadata/14079/clearLogos" -> {
                        clearLogoHits.incrementAndGet()
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "MediaContainer": {
                                "size": 1,
                                "Metadata": [{
                                  "key": "https://metadata-static.plex.tv/endgame.png",
                                  "selected": false,
                                  "provider": "tmdb"
                                }]
                              }
                            }
                            """.trimIndent()
                        )
                    }
                    "/library/metadata/2001?includeMarkers=1&includeChapters=1" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "MediaContainer": {
                            "Metadata": [{
                              "ratingKey": "2001",
                              "title": "Pilot",
                              "type": "episode",
                              "grandparentTitle": "Ahsoka",
                              "grandparentRatingKey": "2000",
                              "parentIndex": 1,
                              "index": 1,
                              "Media": [{ "Part": [{ "id": 2, "key": "/library/parts/2/1/ep1.mkv" }] }]
                            }]
                          }
                        }
                        """.trimIndent()
                    )
                    "/library/metadata/2000" -> MockResponse().setResponseCode(200).setBody(
                        """{"MediaContainer":{"Metadata":[{"ratingKey":"2000","type":"show","title":"Ahsoka","year":2023}]}}"""
                    )
                    "/library/metadata/2000/children" -> MockResponse().setResponseCode(200).setBody(
                        """{"MediaContainer":{"Metadata":[{"ratingKey":"2010","type":"season","title":"Staffel 1","index":1}]}}"""
                    )
                    "/library/metadata/2010/children" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "MediaContainer": {
                            "Metadata": [
                              {"ratingKey":"2001","type":"episode","title":"Pilot","index":1,"duration":3000000},
                              {"ratingKey":"2002","type":"episode","title":"Part Two","index":2,"duration":3000000}
                            ]
                          }
                        }
                        """.trimIndent()
                    )
                    "/library/metadata/2000/clearLogos" -> {
                        clearLogoHits.incrementAndGet()
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "MediaContainer": {
                                "size": 1,
                                "Metadata": [{
                                  "key": "https://metadata-static.plex.tv/ahsoka.png",
                                  "selected": false,
                                  "provider": "fanarttv"
                                }]
                              }
                            }
                            """.trimIndent()
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val baseUrl = "https://localhost:${server.port}"
            val auth = MutableAuthRepository(serverStatus("srv-1", "Home PMS", baseUrl))
            val secrets = FakeSecretStorage()
            val metadataStore = FakeMetadataStore()
            val mediaRepo = PlexMediaRepositoryImpl(
                mediaApi = PlexMediaApi(client, dispatchers, AppLogger()),
                authRepository = auth,
                secretStorage = secrets,
                metadataStore = metadataStore,
                artworkAuthProvider = PlexArtworkAuthProvider(),
                settingsRepository = FakeSettingsRepository()
            )
            val backend = PlexPlaybackBackendImpl(
                playbackApi = PlexPlaybackApi(client, dispatchers, AppLogger()),
                authRepository = auth,
                secretStorage = secrets,
                metadataStore = metadataStore,
                mediaRepository = mediaRepo,
                logger = AppLogger()
            )

            // 1. Movie direct start on cold cache resolves clearLogo
            val moviePart = (backend.inspectPlayableMedia("14079") as AppResult.Success).data
            assertEquals("https://metadata-static.plex.tv/endgame.png", moviePart.logoUrl)
            assertEquals(1, clearLogoHits.get())

            // 2. Episode direct start on cold cache resolves parent-series clearLogo
            val epPart = (backend.inspectPlayableMedia("2001") as AppResult.Success).data
            assertEquals("https://metadata-static.plex.tv/ahsoka.png", epPart.logoUrl)
            assertEquals(2, clearLogoHits.get())

            // 3. Next-Episode overlay reuses warm series logo cache (0 extra clearLogos calls)
            val nextEp = (backend.resolveNextEpisode("2000", "2001") as AppResult.Success).data
            assertEquals("2002", nextEp?.ratingKey)
            assertEquals("https://metadata-static.plex.tv/ahsoka.png", nextEp?.logoUrl)
            assertEquals(2, clearLogoHits.get())
        }
    }

    @Test
    fun `slow clearLogos endpoint times out without blocking playback inspection`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/library/metadata/3000?includeMarkers=1&includeChapters=1" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "MediaContainer": {
                            "Metadata": [{
                              "ratingKey": "3000",
                              "title": "Slow Logo Movie",
                              "type": "movie",
                              "Media": [{ "Part": [{ "id": 3, "key": "/library/parts/3/1/slow.mkv" }] }]
                            }]
                          }
                        }
                        """.trimIndent()
                    )
                    "/library/metadata/3000/clearLogos" -> MockResponse()
                        .setResponseCode(200)
                        .setHeadersDelay(3_000L, TimeUnit.MILLISECONDS)
                        .setBody("""{"MediaContainer":{"size":0,"Metadata":[]}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val baseUrl = "https://localhost:${server.port}"
            val auth = MutableAuthRepository(serverStatus("srv-1", "Home PMS", baseUrl))
            val secrets = FakeSecretStorage()
            val metadataStore = FakeMetadataStore()
            val mediaRepo = PlexMediaRepositoryImpl(
                mediaApi = PlexMediaApi(client, dispatchers, AppLogger()),
                authRepository = auth,
                secretStorage = secrets,
                metadataStore = metadataStore,
                artworkAuthProvider = PlexArtworkAuthProvider(),
                settingsRepository = FakeSettingsRepository()
            )
            val backend = PlexPlaybackBackendImpl(
                playbackApi = PlexPlaybackApi(client, dispatchers, AppLogger()),
                authRepository = auth,
                secretStorage = secrets,
                metadataStore = metadataStore,
                mediaRepository = mediaRepo,
                logger = AppLogger()
            )

            val res = backend.inspectPlayableMedia("3000")
            assertTrue(res is AppResult.Success)
            val part = (res as AppResult.Success).data
            assertEquals("Slow Logo Movie", part.title)
            assertNull(part.logoUrl)
        }
    }
}
