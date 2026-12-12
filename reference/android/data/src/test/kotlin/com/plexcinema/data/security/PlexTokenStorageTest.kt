package com.plexcinema.data.security

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.data.repository.PlexAuthRepositoryImpl
import com.plexcinema.domain.model.PlexAuthStatus
import com.plexcinema.domain.model.PlexPinPollResult
import com.plexcinema.domain.model.PlexPinSession
import com.plexcinema.domain.repository.SecretStorage
import com.plexcinema.data.repository.PlexMetadataStore
import com.plexcinema.integrations.plex.PlexApiClient
import com.plexcinema.integrations.plex.PlexClientConfig
import com.plexcinema.integrations.plex.PlexJwtSigner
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

private class FakeSecretStorage : SecretStorage {
    val secrets = mutableMapOf<String, String>()
    override suspend fun putSecret(key: String, plainValue: String) { secrets[key] = plainValue }
    override suspend fun getSecret(key: String): String? = secrets[key]
    override suspend fun clearSecret(key: String) { secrets.remove(key) }
    override suspend fun hasKey(key: String): Boolean = secrets.containsKey(key)
}

private class FakeMetadataStore : PlexMetadataStore {
    val values = mutableMapOf<String, String>()
    override suspend fun getString(key: String): String? = values[key]
    override suspend fun putString(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
    override suspend fun clearKeys(vararg keys: String) {
        keys.forEach { values.remove(it) }
    }
}

class PlexTokenStorageTest {

    private val dispatchers = AppDispatchers(
        io = Dispatchers.IO,
        default = Dispatchers.Default,
        main = Dispatchers.Unconfined
    )

    private fun tlsSetup(): Pair<OkHttpClient, HandshakeCertificates> {
        val cert = HeldCertificate.Builder()
            .commonName("localhost")
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val okClient = OkHttpClient.Builder()
            .sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        return okClient to serverCerts
    }

    private fun newRepo(
        okClient: OkHttpClient,
        baseUrl: String,
        secrets: FakeSecretStorage,
        meta: FakeMetadataStore,
        logger: AppLogger
    ): PlexAuthRepositoryImpl {
        val apiClient = PlexApiClient(okClient, dispatchers, logger, PlexClientConfig(plexTvBaseUrl = baseUrl))
        val signer = PlexJwtSigner(secrets)
        return PlexAuthRepositoryImpl(apiClient, signer, secrets, meta, logger)
    }

    @Test
    fun `saves token and restores authenticated session with libraries across simulated restart without leaking secrets`() = runBlocking {
        val (okClient, serverCerts) = tlsSetup()
        val secrets = FakeSecretStorage()
        val meta = FakeMetadataStore()
        val logger = AppLogger()

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val baseUrl = "https://localhost:${server.port}"

            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val p = request.path.orEmpty()
                    return when {
                        p.startsWith("/api/v2/pins") && request.method == "POST" ->
                            MockResponse().setResponseCode(201).setBody("""{"id":555,"code":"R4T8","expiresIn":900,"authToken":null}""")
                        p.startsWith("/api/v2/auth/nonce") ->
                            MockResponse().setResponseCode(200).setBody("""{"nonce":"nonce-1"}""")
                        p.startsWith("/api/v2/pins/555") ->
                            MockResponse().setResponseCode(200).setBody("""{"id":555,"code":"R4T8","expiresIn":890,"authToken":"top-secret-account-tok-999"}""")
                        p.startsWith("/api/v2/user") ->
                            MockResponse().setResponseCode(200).setBody("""{"username":"example-user_po","title":"PO"}""")
                        p.startsWith("/api/v2/resources") ->
                            MockResponse().setResponseCode(200).setBody(
                                """[{"name":"Unraid-PMS","provides":"server","clientIdentifier":"srv-1","owned":true,"productVersion":"1.41.5","accessToken":"top-secret-server-tok-888","connections":[{"protocol":"https","address":"192.168.250.69","port":32400,"uri":"$baseUrl","local":true,"relay":false}]}]"""
                            )
                        p == "/" || p.startsWith("/identity") ->
                            MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"machineIdentifier":"srv-1","friendlyName":"Unraid-PMS","version":"1.41.5"}}""")
                        p.startsWith("/library/sections") ->
                            MockResponse().setResponseCode(200).setBody("""{"MediaContainer":{"Directory":[{"key":"1","title":"Filme 4K","type":"movie"},{"key":"2","title":"Serien","type":"show"}]}}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            // Session 1: login, discover, connect, load libraries
            val repo1 = newRepo(okClient, baseUrl, secrets, meta, logger)
            val pin = (repo1.startPinLogin() as AppResult.Success).data
            val poll = (repo1.pollPinStatus(pin) as AppResult.Success).data
            assertEquals(PlexPinPollResult.Authorized("example-user_po"), poll)
            val servers = (repo1.discoverServers() as AppResult.Success).data
            assertEquals(1, servers.size)
            val libs = (repo1.selectServerAndConnect("srv-1") as AppResult.Success).data
            assertEquals(2, libs.size)

            assertEquals("top-secret-account-tok-999", secrets.getSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN))
            assertEquals("top-secret-server-tok-888", secrets.getSecret(PlexAuthRepositoryImpl.serverTokenKey("srv-1")))

            // Simulate process restart with fresh Repository instance sharing persistent storage
            val repo2 = newRepo(okClient, baseUrl, secrets, meta, logger)
            val restored = repo2.restoreSession()
            assertTrue(restored is AppResult.Success)
            val snap = (restored as AppResult.Success).data
            assertEquals(PlexAuthStatus.CONNECTED, snap.authStatus)
            assertEquals("example-user_po", snap.username)
            assertEquals("Unraid-PMS", snap.activeServer?.serverName)
            assertEquals(2, snap.libraries.size)

            // Verify zero secret tokens / PINs appear in AppLogger
            val logged = logger.snapshot().joinToString("\n") { it.message }
            assertFalse(logged.contains("top-secret-account-tok-999"))
            assertFalse(logged.contains("top-secret-server-tok-888"))
            assertFalse(logged.contains("R4T8"))

            // Logout clears all tokens, metadata and Ed25519 keys
            repo2.logout()
            assertEquals(PlexAuthStatus.NOT_CONNECTED, repo2.sessionState.value.authStatus)
            assertNull(secrets.getSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN))
            assertNull(secrets.getSecret(PlexAuthRepositoryImpl.serverTokenKey("srv-1")))
            assertFalse(secrets.hasKey("plex_ed25519_private_key"))
            assertFalse(secrets.hasKey("plex_ed25519_public_key"))
        }
    }

    @Test
    fun `revoked token on restoreSession triggers clean reset to NOT_CONNECTED and clears secrets`() = runBlocking {
        val (okClient, serverCerts) = tlsSetup()
        val secrets = FakeSecretStorage()
        val meta = FakeMetadataStore()
        val logger = AppLogger()

        secrets.putSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN, "revoked-token-123")
        meta.putString("plex_username", "old_user")

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"Invalid token"}"""))
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val repo = newRepo(okClient, "https://localhost:${server.port}", secrets, meta, logger)
            val res = repo.restoreSession()
            assertTrue(res is AppResult.Error && res.error is AppError.Auth)
            assertEquals(PlexAuthStatus.NOT_CONNECTED, repo.sessionState.value.authStatus)
            assertNull(secrets.getSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN))
            assertFalse(logger.snapshot().joinToString("\n") { it.message }.contains("revoked-token-123"))
        }
    }

    @Test
    fun `pollPinStatus rejects locally expired PIN without hitting network`() = runBlocking {
        val (okClient, _) = tlsSetup()
        val repo = newRepo(okClient, "https://127.0.0.1:1", FakeSecretStorage(), FakeMetadataStore(), AppLogger())
        val expiredSession = PlexPinSession(
            pinId = 10L,
            code = "EXPD",
            linkUrl = "https://plex.tv/link",
            expiresAtEpochMs = System.currentTimeMillis() - 10_000L,
            expiresInSeconds = 0
        )
        val res = repo.pollPinStatus(expiredSession)
        assertEquals(AppResult.Success(PlexPinPollResult.Expired), res)
    }
}
