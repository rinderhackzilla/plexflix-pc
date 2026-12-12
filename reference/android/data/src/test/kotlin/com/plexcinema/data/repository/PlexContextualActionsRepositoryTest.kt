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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class PlexContextualActionsRepositoryTest {

    private class FakeSecretStorage : SecretStorage {
        private val secrets = mutableMapOf(
            PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN to "tok-account",
            PlexAuthRepositoryImpl.serverTokenKey("srv-1") to "tok-server"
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

    private class FakeAuthRepository(initialServer: PlexServerStatus?) : PlexAuthRepository {
        private val _state = MutableStateFlow(
            PlexSessionSnapshot(
                authStatus = if (initialServer != null) PlexAuthStatus.CONNECTED else PlexAuthStatus.NOT_CONNECTED,
                activeServer = initialServer
            )
        )
        override val sessionState: StateFlow<PlexSessionSnapshot> = _state
        override suspend fun restoreSession() = AppResult.Success(_state.value)
        override suspend fun startPinLogin(): AppResult<PlexPinSession> = error("unused")
        override suspend fun pollPinStatus(pinSession: PlexPinSession): AppResult<PlexPinPollResult> = error("unused")
        override suspend fun discoverServers() = AppResult.Success(emptyList<PlexServerInfo>())
        override suspend fun selectServerAndConnect(machineIdentifier: String) = AppResult.Success(emptyList<PlexLibrarySection>())
        override suspend fun refreshLibraries() = AppResult.Success(emptyList<PlexLibrarySection>())
        override suspend fun logout() {}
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
    fun `continueWatchingKeys tracks effective keys and mutations invalidate all affected caches only on server success`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        val cwHits = AtomicInteger(0)
        val sectionHits = AtomicInteger(0)
        val recentHits = AtomicInteger(0)
        val itemHits = AtomicInteger(0)
        val seriesHits = AtomicInteger(0)
        val failMutation = AtomicInteger(0)

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl?.encodedPath.orEmpty()
                    return when {
                        path == "/hubs/continueWatching/items" -> {
                            cwHits.incrementAndGet()
                            MockResponse().setResponseCode(200).setBody(
                                """
                                {"MediaContainer":{"Metadata":[
                                  {"ratingKey":"501","type":"movie","title":"Dune"},
                                  {"ratingKey":"602","type":"episode","title":"Ep 2","grandparentRatingKey":"600","grandparentTitle":"Severance","parentIndex":1,"index":2}
                                ]}}
                                """.trimIndent()
                            )
                        }
                        path == "/library/sections/1/all" -> {
                            sectionHits.incrementAndGet()
                            MockResponse().setResponseCode(200).setBody(
                                """{"MediaContainer":{"totalSize":1,"Metadata":[{"ratingKey":"501","type":"movie","title":"Dune"}]}}"""
                            )
                        }
                        path == "/library/recentlyAdded" -> {
                            recentHits.incrementAndGet()
                            MockResponse().setResponseCode(200).setBody(
                                """{"MediaContainer":{"Metadata":[{"ratingKey":"501","type":"movie","title":"Dune"}]}}"""
                            )
                        }
                        path == "/library/metadata/501" -> {
                            itemHits.incrementAndGet()
                            MockResponse().setResponseCode(200).setBody(
                                """{"MediaContainer":{"Metadata":[{"ratingKey":"501","type":"movie","title":"Dune"}]}}"""
                            )
                        }
                        path == "/library/metadata/600" -> {
                            seriesHits.incrementAndGet()
                            MockResponse().setResponseCode(200).setBody(
                                """{"MediaContainer":{"Metadata":[{"ratingKey":"600","type":"show","title":"Severance"}]}}"""
                            )
                        }
                        path == "/library/metadata/600/children" -> {
                            MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"totalSize":0,"Metadata":[]}}""")
                        }
                        path == "/actions/removeFromContinueWatching" || path == "/:/scrobble" || path == "/:/unscrobble" -> {
                            if (failMutation.get() == 1) MockResponse().setResponseCode(500)
                            else MockResponse().setResponseCode(200)
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start()

            val baseUrl = server.url("/").toString().trimEnd('/')
            val authRepo = FakeAuthRepository(
                PlexServerStatus(
                    serverName = "Test PMS",
                    machineIdentifier = "srv-1",
                    version = "1.41.0",
                    activeBaseUrl = baseUrl,
                    isHttps = true,
                    isPlexDirect = false,
                    isLocal = true
                )
            )
            val api = PlexMediaApi(
                httpClient = client,
                dispatchers = AppDispatchers(Dispatchers.IO, Dispatchers.Default, Dispatchers.Unconfined),
                logger = AppLogger()
            )
            val repo = PlexMediaRepositoryImpl(
                mediaApi = api,
                authRepository = authRepo,
                secretStorage = FakeSecretStorage(),
                metadataStore = FakeMetadataStore(),
                artworkAuthProvider = PlexArtworkAuthProvider(),
                settingsRepository = FakeSettingsRepository()
            )

            // Warm all caches
            assertTrue(repo.getContinueWatching() is AppResult.Success)
            assertEquals(setOf("501", "602"), repo.continueWatchingKeys.value)
            assertTrue(repo.getLibrarySectionItems("1") is AppResult.Success)
            assertTrue(repo.getRecentlyAdded() is AppResult.Success)
            assertTrue(repo.getMovieDetail("501") is AppResult.Success)
            assertTrue(repo.getSeriesDetail("600") is AppResult.Success)

            // Failed server call must NOT mutate continueWatchingKeys or invalidate caches
            failMutation.set(1)
            val prevVersion = repo.progressVersion.value
            val failed = repo.removeFromContinueWatching("602", parentSeriesRatingKey = "600")
            assertTrue(failed is AppResult.Error)
            assertEquals(setOf("501", "602"), repo.continueWatchingKeys.value)
            assertEquals(prevVersion, repo.progressVersion.value)

            // Cached reads still hit memory (counts unchanged)
            repo.getLibrarySectionItems("1")
            repo.getRecentlyAdded()
            assertEquals(1, sectionHits.get())
            assertEquals(1, recentHits.get())

            // Successful server call updates continueWatchingKeys and invalidates all caches
            failMutation.set(0)
            val ok = repo.removeFromContinueWatching("602", parentSeriesRatingKey = "600")
            assertTrue(ok is AppResult.Success)
            assertEquals(setOf("501"), repo.continueWatchingKeys.value)
            assertEquals(prevVersion + 1L, repo.progressVersion.value)

            // Subsequent reads must refetch from PMS
            repo.getContinueWatching()
            repo.getLibrarySectionItems("1")
            repo.getRecentlyAdded()
            repo.getSeriesDetail("600")
            assertEquals(2, cwHits.get())
            assertEquals(2, sectionHits.get())
            assertEquals(2, recentHits.get())
            assertEquals(2, seriesHits.get())

            // Mark watched invalidates itemCache for movie 501 too
            val watchedRes = repo.markWatched("501")
            assertTrue(watchedRes is AppResult.Success)
            repo.getMovieDetail("501")
            assertEquals(2, itemHits.get())
        }
    }
}
