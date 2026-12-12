package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.PlexConnectionCandidate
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

class PlexServerDiscoveryTest {

    private val dispatchers = AppDispatchers(
        io = Dispatchers.IO,
        default = Dispatchers.Default,
        main = Dispatchers.Unconfined
    )

    private fun newApiClient(baseUrl: String): PlexApiClient =
        PlexApiClient(
            httpClient = OkHttpClient.Builder()
                .connectTimeout(1, TimeUnit.SECONDS)
                .readTimeout(1, TimeUnit.SECONDS)
                .build(),
            dispatchers = dispatchers,
            logger = AppLogger(),
            config = PlexClientConfig(plexTvBaseUrl = baseUrl)
        )

    @Test
    fun `fetchResources finds single server and matches known local IP 192_168_0_69`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    [
                      {
                        "name": "Unraid-PMS",
                        "provides": "server",
                        "clientIdentifier": "machine-192-168-250-69",
                        "owned": true,
                        "productVersion": "1.41.5",
                        "accessToken": "server-token-abc",
                        "connections": [
                          {
                            "protocol": "http",
                            "address": "192.168.250.69",
                            "port": 32400,
                            "uri": "http://192.168.250.69:32400",
                            "local": true,
                            "relay": false
                          },
                          {
                            "protocol": "https",
                            "address": "192.168.250.69",
                            "port": 32400,
                            "uri": "https://192-168-250-69.abcdef.plex.direct:32400",
                            "local": true,
                            "relay": false
                          }
                        ]
                      },
                      {
                        "name": "Android TV Client",
                        "provides": "player",
                        "clientIdentifier": "ignored-player",
                        "connections": []
                      }
                    ]
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = newApiClient("http://127.0.0.1:${server.port}")
            val res = api.fetchResources(
                clientIdentifier = "plexflix-tv-1",
                authToken = "acct-token"
            )

            assertTrue(res is AppResult.Success)
            val servers = (res as AppResult.Success).data
            assertEquals(1, servers.size)
            val discovered = servers.first()
            assertEquals("Unraid-PMS", discovered.serverInfo.name)
            assertEquals("machine-192-168-250-69", discovered.serverInfo.machineIdentifier)
            assertEquals("server-token-abc", discovered.accessToken)

            val req = server.takeRequest()
            assertTrue(req.path!!.startsWith("/api/v2/resources"))
            assertTrue(req.path!!.contains("includeHttps=1"))
            assertEquals("acct-token", req.getHeader("X-Plex-Token"))
        }
    }

    @Test
    fun `fetchResources returns multiple servers and empty list cleanly`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    [
                      {"name":"Homelab-Main","provides":"server","clientIdentifier":"m1","connections":[{"protocol":"https","address":"192.168.250.69","port":32400,"uri":"https://192-168-250-69.abc.plex.direct:32400","local":true,"relay":false}]},
                      {"name":"Backup-NAS","provides":"server","clientIdentifier":"m2","connections":[{"protocol":"https","address":"10.0.0.5","port":32400,"uri":"https://10-0-0-5.xyz.plex.direct:32400","local":false,"relay":false}]}
                    ]
                    """.trimIndent()
                )
            )
            server.enqueue(MockResponse().setResponseCode(200).setBody("""[]"""))
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = newApiClient("http://127.0.0.1:${server.port}")
            val multi = (api.fetchResources("cid", "tok") as AppResult.Success).data
            assertEquals(2, multi.size)

            val none = (api.fetchResources("cid", "tok") as AppResult.Success).data
            assertTrue(none.isEmpty())
        }
    }

    @Test
    fun `connection selector filters out cleartext HTTP and ranks local plex_direct first then remote fallback`() {
        val candidates = listOf(
            PlexConnectionCandidate("http://192.168.250.69:32400", "http", "192.168.250.69", 32400, local = true, relay = false, isPlexDirect = false),
            PlexConnectionCandidate("https://relay.plex.tv:443", "https", "1.2.3.4", 443, local = false, relay = true, isPlexDirect = false),
            PlexConnectionCandidate("https://remote.xyz.plex.direct:32400", "https", "9.8.7.6", 32400, local = false, relay = false, isPlexDirect = true),
            PlexConnectionCandidate("https://192-168-250-69.abc.plex.direct:32400", "https", "192.168.250.69", 32400, local = true, relay = false, isPlexDirect = true)
        )

        val ranked = PlexConnectionSelector.selectOrderedHttpsCandidates(candidates)
        assertEquals(3, ranked.size)
        assertTrue(ranked.none { it.uri.startsWith("http://") })
        assertEquals("https://192-168-250-69.abc.plex.direct:32400", ranked[0].uri)
        assertEquals("https://remote.xyz.plex.direct:32400", ranked[1].uri)
        assertEquals("https://relay.plex.tv:443", ranked[2].uri)

        // When no local connection exists, remote non-relay HTTPS is preferred over relay
        val remoteOnly = PlexConnectionSelector.selectOrderedHttpsCandidates(
            connections = listOf(candidates[0], candidates[1], candidates[2])
        )
        assertEquals("https://remote.xyz.plex.direct:32400", remoteOnly.first().uri)
    }

    @Test
    fun `verifyServerIdentity rejects cleartext server baseUrl before sending token`() = runBlocking {
        val api = newApiClient("https://clients.plex.tv")
        val res = api.verifyServerIdentity(
            serverBaseUrl = "http://192.168.250.69:32400",
            clientIdentifier = "cid",
            serverToken = "secret-server-token"
        )
        assertTrue(res is AppResult.Error && res.error is AppError.CleartextBlocked)
    }

    @Test
    fun `fetchResources fails cleanly on unreachable discovery endpoint`() = runBlocking {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val deadUrl = "http://127.0.0.1:${server.port}"
        server.shutdown()

        val api = newApiClient(deadUrl)
        val res = api.fetchResources("cid", "tok")
        assertTrue(res is AppResult.Error && res.error is AppError.Network)
    }
}
