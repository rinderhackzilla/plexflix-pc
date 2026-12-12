package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.repository.SecretStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

private class InMemorySecretStorage : SecretStorage {
    private val map = mutableMapOf<String, String>()
    override suspend fun putSecret(key: String, plainValue: String) { map[key] = plainValue }
    override suspend fun getSecret(key: String): String? = map[key]
    override suspend fun clearSecret(key: String) { map.remove(key) }
    override suspend fun hasKey(key: String): Boolean = map.containsKey(key)
}

class PlexAuthApiTest {

    private val dispatchers = AppDispatchers(
        io = Dispatchers.IO,
        default = Dispatchers.Default,
        main = Dispatchers.Unconfined
    )

    private fun newApiClient(baseUrl: String, logger: AppLogger = AppLogger()): PlexApiClient =
        PlexApiClient(
            httpClient = OkHttpClient.Builder()
                .connectTimeout(1, TimeUnit.SECONDS)
                .readTimeout(1, TimeUnit.SECONDS)
                .build(),
            dispatchers = dispatchers,
            logger = logger,
            config = PlexClientConfig(plexTvBaseUrl = baseUrl)
        )

    private suspend fun pollWithSignedJwt(
        api: PlexApiClient,
        signer: PlexJwtSigner,
        keyMaterial: PlexJwtSigner.KeyMaterial,
        pinId: Long,
        code: String,
        clientId: String
    ): AppResult<RawPinPollResult> {
        val nonceRes = api.fetchNonce(clientId)
        val nonce = when (nonceRes) {
            is AppResult.Success -> nonceRes.data
            is AppResult.Error -> return nonceRes
        }
        val jwt = signer.signDeviceJwt(keyMaterial = keyMaterial, clientIdentifier = clientId, nonce = nonce)
        return api.pollPin(pinId = pinId, code = code, clientIdentifier = clientId, deviceJwt = jwt)
    }

    @Test
    fun `createPin sends Ed25519 JWK and returns 4-character code and plex link url`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(201)
                    .setBody("""{"id":987654,"code":"A7K9","expiresIn":900,"authToken":null}""")
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val signer = PlexJwtSigner(InMemorySecretStorage())
            val keyMaterial = signer.getOrCreateKeyMaterial()
            val api = newApiClient("http://127.0.0.1:${server.port}")

            val res = api.createPin(clientIdentifier = "plexflix-test-1", jwk = keyMaterial.jwk)
            assertTrue(res is AppResult.Success)
            val pin = (res as AppResult.Success).data
            assertEquals(987654L, pin.pinId)
            assertEquals("A7K9", pin.code)
            assertEquals("https://plex.tv/link", pin.linkUrl)
            assertEquals(900, pin.expiresInSeconds)

            val recorded = server.takeRequest()
            assertEquals("POST", recorded.method)
            assertTrue(recorded.path!!.startsWith("/api/v2/pins"))
            assertEquals("plexflix-test-1", recorded.getHeader("X-Plex-Client-Identifier"))
            val body = recorded.body.readUtf8()
            assertTrue(body.contains("\"crv\":\"Ed25519\""))
            assertTrue(body.contains("\"alg\":\"EdDSA\""))
        }
    }

    @Test
    fun `pollPin returns Pending while authToken is null and Authorized once claimed`() = runBlocking {
        MockWebServer().use { server ->
            val signer = PlexJwtSigner(InMemorySecretStorage())
            val keyMaterial = signer.getOrCreateKeyMaterial()
            val client = newApiClient("http://127.0.0.1:${server.port}")

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"nonce":"n-pending"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":42,"code":"ZX12","expiresIn":880,"authToken":null}"""))

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"nonce":"n-ok"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":42,"code":"ZX12","expiresIn":875,"authToken":"super-secret-plex-token-123"}"""))

            val poll1 = pollWithSignedJwt(client, signer, keyMaterial, 42L, "ZX12", "plexflix-test-1")
            assertEquals(AppResult.Success(RawPinPollResult.Pending), poll1)

            val poll2 = pollWithSignedJwt(client, signer, keyMaterial, 42L, "ZX12", "plexflix-test-1")
            assertEquals(AppResult.Success(RawPinPollResult.Authorized("super-secret-plex-token-123")), poll2)

            val rNonce1 = server.takeRequest()
            val rPin1 = server.takeRequest()
            assertEquals("/api/v2/auth/nonce", rNonce1.path)
            assertTrue(rPin1.path!!.contains("code=ZX12"))
            assertTrue(rPin1.path!!.contains("deviceJWT="))
        }
    }

    @Test
    fun `pollPin returns Expired on 404`() = runBlocking {
        MockWebServer().use { server ->
            val signer = PlexJwtSigner(InMemorySecretStorage())
            val keyMaterial = signer.getOrCreateKeyMaterial()
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val client = newApiClient("http://127.0.0.1:${server.port}")

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"nonce":"n-exp"}"""))
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"errors":[{"code":1020,"message":"Pin not found"}]}"""))

            val res = pollWithSignedJwt(client, signer, keyMaterial, 99L, "DEAD", "plexflix-test-1")
            assertEquals(AppResult.Success(RawPinPollResult.Expired), res)
        }
    }

    @Test
    fun `pollPin returns Auth error on 401 and does not leak secrets into logs`() = runBlocking {
        MockWebServer().use { server ->
            val logger = AppLogger()
            val signer = PlexJwtSigner(InMemorySecretStorage())
            val keyMaterial = signer.getOrCreateKeyMaterial()
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val client = newApiClient("http://127.0.0.1:${server.port}", logger = logger)

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"nonce":"n-fail"}"""))
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"Unauthorized"}"""))

            val res = pollWithSignedJwt(client, signer, keyMaterial, 77L, "FAIL", "plexflix-test-1")
            assertTrue(res is AppResult.Error && res.error is AppError.Auth)

            val logDump = logger.snapshot().joinToString("\n") { it.message }
            assertFalse(logDump.contains("FAIL"))
        }
    }

    @Test
    fun `polling backoff increases exponentially and caps at 30 seconds`() {
        assertEquals(4_000L, PlexPollingBackoff.nextDelayMs(0))
        assertEquals(4_000L, PlexPollingBackoff.nextDelayMs(1))
        assertEquals(8_000L, PlexPollingBackoff.nextDelayMs(2))
        assertEquals(16_000L, PlexPollingBackoff.nextDelayMs(3))
        assertEquals(30_000L, PlexPollingBackoff.nextDelayMs(4))
        assertEquals(30_000L, PlexPollingBackoff.nextDelayMs(12))
    }

    @Test
    fun `pollPin returns Network error with 429 detail on rate limit without hitting nonce`() = runBlocking {
        MockWebServer().use { server ->
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val client = newApiClient("http://127.0.0.1:${server.port}")
            server.enqueue(MockResponse().setResponseCode(429).setBody("""{"errors":[{"code":1003,"message":"API rate limit exceeded"}]}"""))

            val res = client.pollPin(pinId = 55L, code = "ABCD", clientIdentifier = "plexflix-test-1")
            assertTrue(res is AppResult.Error && res.error is AppError.Network)
            assertTrue((res as AppResult.Error).error.message.contains("429"))
        }
    }

    @Test
    fun `pollPin handles network error when server is unreachable`() = runBlocking {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val deadUrl = "http://127.0.0.1:${server.port}"
        server.shutdown()

        val signer = PlexJwtSigner(InMemorySecretStorage())
        val keyMaterial = signer.getOrCreateKeyMaterial()
        val client = newApiClient(deadUrl)

        val res = pollWithSignedJwt(client, signer, keyMaterial, 1L, "CODE", "plexflix-test-1")
        assertTrue(res is AppResult.Error && res.error is AppError.Network)
    }
}
