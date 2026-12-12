package com.plexcinema.data.repository

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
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
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class PlexMediaRepositoryCollectionsTest {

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
        val heldCert = HeldCertificate.Builder().commonName("localhost").addSubjectAlternativeName("localhost").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(heldCert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(heldCert.certificate).build()
        val client = OkHttpClient.Builder()
            .sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
            .build()
        return client to serverCerts
    }

    private fun createRepo(baseUrl: String?, client: OkHttpClient): PlexMediaRepositoryImpl {
        val server = baseUrl?.let {
            PlexServerStatus(
                serverName = "Test PMS",
                machineIdentifier = "srv-1",
                version = "1.40.0",
                activeBaseUrl = it,
                isHttps = true,
                isPlexDirect = false,
                isLocal = true
            )
        }
        val dispatchers = AppDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined, Dispatchers.Unconfined)
        return PlexMediaRepositoryImpl(
            mediaApi = PlexMediaApi(client, dispatchers, AppLogger()),
            authRepository = FakeAuthRepository(server),
            secretStorage = FakeSecretStorage(),
            metadataStore = FakeMetadataStore(),
            artworkAuthProvider = PlexArtworkAuthProvider(),
            settingsRepository = FakeSettingsRepository()
        )
    }

    @Test
    fun `getLibraryCollections caches results and clearCache forces refresh`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"MediaContainer":{"Metadata":[{"ratingKey":"9001","type":"collection","subtype":"movie","title":"Sci-Fi","childCount":3}]}}"""
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"MediaContainer":{"Metadata":[{"ratingKey":"9001","type":"collection","subtype":"movie","title":"Sci-Fi Updated","childCount":4}]}}"""
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val repo = createRepo("https://localhost:${server.port}", client)
            val first = repo.getLibraryCollections("1")
            val cached = repo.getLibraryCollections("1")
            assertEquals("Sci-Fi", (first as AppResult.Success).data.single().title)
            assertEquals("Sci-Fi", (cached as AppResult.Success).data.single().title)
            assertEquals(1, server.requestCount)

            repo.clearCache()
            val refreshed = repo.getLibraryCollections("1")
            assertEquals("Sci-Fi Updated", (refreshed as AppResult.Success).data.single().title)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `getCollectionItems caches results and invalidateProgressCaches refreshes watched state`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"MediaContainer":{"Metadata":[{"ratingKey":"101","type":"movie","title":"Dune","viewCount":0}]}}"""
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"MediaContainer":{"Metadata":[{"ratingKey":"101","type":"movie","title":"Dune","viewCount":1}]}}"""
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val repo = createRepo("https://localhost:${server.port}", client)
            val first = repo.getCollectionItems("9001")
            val cached = repo.getCollectionItems("9001")
            assertEquals(0, (first as AppResult.Success).data.single().viewCount)
            assertEquals(0, (cached as AppResult.Success).data.single().viewCount)
            assertEquals(1, server.requestCount)

            repo.invalidateProgressCaches("101")
            val refreshed = repo.getCollectionItems("9001")
            assertEquals(1, (refreshed as AppResult.Success).data.single().viewCount)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `getLibraryCollections and getCollectionItems handle disconnected and HTTP error states cleanly`() = runBlocking {
        val (client, serverCerts) = httpsClientAndServerCert()
        val disconnectedRepo = createRepo(null, client)
        val authErr = disconnectedRepo.getLibraryCollections("1")
        assertTrue(authErr is AppResult.Error && authErr.error is AppError.Auth)

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(MockResponse().setResponseCode(500))
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val repo = createRepo("https://localhost:${server.port}", client)
            val netErr = repo.getCollectionItems("9001")
            assertTrue(netErr is AppResult.Error && netErr.error is AppError.Network)
        }
    }
}
