package com.plexcinema.data.repository

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.PlexAuthStatus
import com.plexcinema.domain.model.PlexHomeSessionStatus
import com.plexcinema.domain.repository.SecretStorage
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

private class InMemoryHomeSecretStorage : SecretStorage {
    val map = mutableMapOf<String, String>()
    override suspend fun putSecret(key: String, plainValue: String) { map[key] = plainValue }
    override suspend fun getSecret(key: String): String? = map[key]
    override suspend fun clearSecret(key: String) { map.remove(key) }
    override suspend fun hasKey(key: String): Boolean = map.containsKey(key)
}

private class InMemoryHomeMetadataStore : PlexMetadataStore {
    val map = mutableMapOf<String, String>()
    override suspend fun getString(key: String): String? = map[key]
    override suspend fun putString(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
    override suspend fun clearKeys(vararg keys: String) {
        keys.forEach { map.remove(it) }
    }
}

class PlexHomeUserManagementTest {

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
        secrets: InMemoryHomeSecretStorage,
        meta: InMemoryHomeMetadataStore,
        logger: AppLogger
    ): PlexAuthRepositoryImpl {
        val apiClient = PlexApiClient(okClient, dispatchers, logger, PlexClientConfig(plexTvBaseUrl = baseUrl))
        val signer = PlexJwtSigner(secrets)
        return PlexAuthRepositoryImpl(apiClient, signer, secrets, meta, logger)
    }

    private val homeUsersJson = """
        {
          "id": 100,
          "name": "Family Home",
          "users": [
            {
              "id": 1,
              "uuid": "uuid-admin",
              "title": "Joe",
              "username": "joe",
              "thumb": "https://plex.tv/users/joe/avatar",
              "admin": true,
              "protected": true,
              "restricted": false,
              "guest": false
            },
            {
              "id": 2,
              "uuid": "uuid-kids",
              "title": "Kids",
              "thumb": "https://plex.tv/users/kids/avatar",
              "admin": false,
              "protected": false,
              "restricted": true,
              "guest": false
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `loads home users and switches user with PIN while isolating server token and libraries`() = runBlocking {
        val (okClient, serverCerts) = tlsSetup()
        val secrets = InMemoryHomeSecretStorage()
        val meta = InMemoryHomeMetadataStore()
        val logger = AppLogger()

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            val baseUrl = server.url("/").toString().trimEnd('/')

            secrets.putSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN, "acct-tok-master")
            secrets.putSecret(PlexAuthRepositoryImpl.serverTokenKey("srv-1"), "srv-tok-master")
            meta.putString("plex_selected_server_id", "srv-1")
            meta.putString("plex_selected_server_name", "MyPMS")
            meta.putString("plex_selected_server_url", baseUrl)

            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    val tok = request.getHeader("X-Plex-Token")
                    return when {
                        path.startsWith("/api/v2/user") -> MockResponse().setBody("""{"username":"joe"}""")
                        path.startsWith("/api/v2/home/users/uuid-admin/switch") -> {
                            val pin = request.requestUrl?.queryParameter("pin")
                            if (pin == "1234") {
                                MockResponse().setBody("""{"id":1,"uuid":"uuid-admin","title":"Joe","admin":true,"protected":true,"authToken":"user-tok-admin"}""")
                            } else {
                                MockResponse().setResponseCode(403).setBody("""{"error":"Invalid PIN"}""")
                            }
                        }
                        path.startsWith("/api/v2/home/users/uuid-kids/switch") -> {
                            MockResponse().setBody("""{"id":2,"uuid":"uuid-kids","title":"Kids","restricted":true,"protected":false,"authToken":"user-tok-kids"}""")
                        }
                        path.startsWith("/api/v2/home/users") -> MockResponse().setBody(homeUsersJson)
                        path.startsWith("/api/v2/resources") -> {
                            val srvTok = if (tok == "user-tok-kids") "srv-tok-kids" else "srv-tok-admin"
                            MockResponse().setBody(
                                """[{"name":"MyPMS","provides":"server","clientIdentifier":"srv-1","owned":true,"accessToken":"$srvTok","connections":[{"protocol":"https","address":"127.0.0.1","port":${server.port},"uri":"$baseUrl","local":true,"relay":false}]}]"""
                            )
                        }
                        path.startsWith("/library/sections") -> {
                            if (tok == "srv-tok-kids") {
                                MockResponse().setBody("""{"MediaContainer":{"Directory":[{"key":"2","title":"Kids Movies","type":"movie"}]}}""")
                            } else {
                                MockResponse().setBody("""{"MediaContainer":{"Directory":[{"key":"1","title":"Movies","type":"movie"},{"key":"2","title":"Kids Movies","type":"movie"}]}}""")
                            }
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            val repo = newRepo(okClient, baseUrl, secrets, meta, logger)
            repo.restoreSession()

            // Ohne Auto-Login -> Profilauswahl beim Start
            assertEquals(PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION, repo.homeSessionState.value.status)
            assertEquals(2, repo.homeSessionState.value.users.size)

            // Falsche PIN -> Auth-Fehler, keine PIN im Log!
            val badPinRes = repo.switchHomeUser("uuid-admin", pin = "9999")
            assertTrue(badPinRes is AppResult.Error && badPinRes.error is AppError.Auth)
            assertNotNull(repo.homeSessionState.value.pinErrorMessage)
            assertTrue(logger.snapshot().none { it.message.contains("9999") })

            // Richtige PIN -> Admin angemeldet, 2 Bibliotheken
            val okAdmin = repo.switchHomeUser("uuid-admin", pin = "1234")
            assertTrue(okAdmin is AppResult.Success)
            assertEquals(PlexHomeSessionStatus.SIGNED_IN, repo.homeSessionState.value.status)
            assertEquals("uuid-admin", repo.homeSessionState.value.activeUser?.uuid)
            assertEquals("srv-tok-admin", secrets.getSecret(PlexAuthRepositoryImpl.activeUserServerTokenKey("srv-1")))
            assertEquals(2, repo.sessionState.value.libraries.size)
            assertTrue(logger.snapshot().none { it.message.contains("1234") })
            val epochAfterAdmin = repo.homeSessionState.value.userContextEpoch

            // Wechsel zu verwaltetem Kids-Profil -> nur 1 Kids-Bibliothek & erhöhte Epoch
            val okKids = repo.switchHomeUser("uuid-kids", pin = null)
            assertTrue(okKids is AppResult.Success)
            assertEquals("uuid-kids", repo.homeSessionState.value.activeUser?.uuid)
            assertEquals("srv-tok-kids", secrets.getSecret(PlexAuthRepositoryImpl.activeUserServerTokenKey("srv-1")))
            assertEquals(1, repo.sessionState.value.libraries.size)
            assertEquals("Kids Movies", repo.sessionState.value.libraries.first().title)
            assertTrue(repo.homeSessionState.value.userContextEpoch > epochAfterAdmin)
        }
    }

    @Test
    fun `auto-login signs in preferred unprotected user on restart and falls back cleanly on error`() = runBlocking {
        val (okClient, serverCerts) = tlsSetup()
        val secrets = InMemoryHomeSecretStorage()
        val meta = InMemoryHomeMetadataStore()
        val logger = AppLogger()

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            val baseUrl = server.url("/").toString().trimEnd('/')

            secrets.putSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN, "acct-tok-master")
            secrets.putSecret(PlexAuthRepositoryImpl.serverTokenKey("srv-1"), "srv-tok-master")
            meta.putString("plex_selected_server_id", "srv-1")
            meta.putString("plex_selected_server_name", "MyPMS")
            meta.putString("plex_selected_server_url", baseUrl)

            var failSwitch = false
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.startsWith("/api/v2/user") -> MockResponse().setBody("""{"username":"joe"}""")
                        path.startsWith("/api/v2/home/users/uuid-kids/switch") -> {
                            if (failSwitch) MockResponse().setResponseCode(500)
                            else MockResponse().setBody("""{"id":2,"uuid":"uuid-kids","title":"Kids","restricted":true,"protected":false,"authToken":"user-tok-kids"}""")
                        }
                        path.startsWith("/api/v2/home/users") -> MockResponse().setBody(homeUsersJson)
                        path.startsWith("/api/v2/resources") -> MockResponse().setBody("""[]""")
                        path.startsWith("/library/sections") -> MockResponse().setBody("""{"MediaContainer":{"Directory":[]}}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            // Auto-Login persistent konfigurieren
            val repo1 = newRepo(okClient, baseUrl, secrets, meta, logger)
            repo1.setAutoLoginUser("uuid-kids")

            // Simulierter Neustart -> automatische Anmeldung von Kids
            val repo2 = newRepo(okClient, baseUrl, secrets, meta, logger)
            repo2.restoreSession()
            assertEquals(PlexHomeSessionStatus.SIGNED_IN, repo2.homeSessionState.value.status)
            assertEquals("uuid-kids", repo2.homeSessionState.value.activeUser?.uuid)
            assertTrue(repo2.homeSessionState.value.isAutoLoginEnabledForActiveUser)

            // Simulierter Neustart ohne aktive Sitzung + Switch-Fehler -> Fallback auf Profilauswahl (keine Endlosschleife)
            secrets.clearSecret(PlexAuthRepositoryImpl.SECRET_ACTIVE_USER_TOKEN)
            failSwitch = true
            val repo3 = newRepo(okClient, baseUrl, secrets, meta, logger)
            repo3.restoreSession()
            assertEquals(PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION, repo3.homeSessionState.value.status)
            assertNull(repo3.homeSessionState.value.activeUser)
        }
    }

    @Test
    fun `home user sign-out clears user secrets while preserving plex account and server configuration`() = runBlocking {
        val (okClient, serverCerts) = tlsSetup()
        val secrets = InMemoryHomeSecretStorage()
        val meta = InMemoryHomeMetadataStore()
        val logger = AppLogger()

        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            val baseUrl = server.url("/").toString().trimEnd('/')

            secrets.putSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN, "acct-tok-master")
            secrets.putSecret(PlexAuthRepositoryImpl.serverTokenKey("srv-1"), "srv-tok-master")
            meta.putString("plex_selected_server_id", "srv-1")
            meta.putString("plex_selected_server_name", "MyPMS")
            meta.putString("plex_selected_server_url", baseUrl)

            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.startsWith("/api/v2/user") -> MockResponse().setBody("""{"username":"joe"}""")
                        path.startsWith("/api/v2/home/users/uuid-kids/switch") ->
                            MockResponse().setBody("""{"id":2,"uuid":"uuid-kids","title":"Kids","restricted":true,"protected":false,"authToken":"user-tok-kids"}""")
                        path.startsWith("/api/v2/home/users") -> MockResponse().setBody(homeUsersJson)
                        path.startsWith("/api/v2/resources") -> MockResponse().setBody("""[]""")
                        path.startsWith("/library/sections") -> MockResponse().setBody("""{"MediaContainer":{"Directory":[]}}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            val repo = newRepo(okClient, baseUrl, secrets, meta, logger)
            repo.restoreSession()
            repo.switchHomeUser("uuid-kids", pin = null)
            assertEquals(PlexHomeSessionStatus.SIGNED_IN, repo.homeSessionState.value.status)
            assertEquals("user-tok-kids", secrets.getSecret(PlexAuthRepositoryImpl.SECRET_ACTIVE_USER_TOKEN))

            // Home-Benutzer abmelden
            repo.signOutHomeUser()

            assertEquals(PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION, repo.homeSessionState.value.status)
            assertNull(repo.homeSessionState.value.activeUser)
            assertNull(secrets.getSecret(PlexAuthRepositoryImpl.SECRET_ACTIVE_USER_TOKEN))
            assertNull(secrets.getSecret(PlexAuthRepositoryImpl.activeUserServerTokenKey("srv-1")))

            // Übergeordnete Plex-Serververbindung & Account-Token bleiben vollständig erhalten!
            assertEquals(PlexAuthStatus.CONNECTED, repo.sessionState.value.authStatus)
            assertEquals("srv-1", repo.sessionState.value.activeServer?.machineIdentifier)
            assertEquals("acct-tok-master", secrets.getSecret(PlexAuthRepositoryImpl.SECRET_ACCOUNT_TOKEN))
            assertEquals("srv-tok-master", secrets.getSecret(PlexAuthRepositoryImpl.serverTokenKey("srv-1")))
            assertFalse(repo.homeSessionState.value.isAutoLoginEnabledForActiveUser)
        }
    }
}
