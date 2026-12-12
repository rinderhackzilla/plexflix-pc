package com.plexcinema.integrations.seerr

import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.usecase.LogoSelector
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class SeerrLogoTest {

    @Test
    fun `mediaLogoCandidates parses TMDB logos array and selects best language`() = runBlocking {
        val client = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "id": 603,
                      "originalLanguage": "en",
                      "images": {
                        "logos": [
                          { "file_path": "/en-logo.png", "iso_639_1": "en", "width": 1000, "height": 300 },
                          { "file_path": "/de-logo.png", "iso_639_1": "de", "width": 800, "height": 250 },
                          { "file_path": "http://insecure.local/bad.png", "iso_639_1": "de" }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.start(InetAddress.getByName("127.0.0.1"), 0)

            val api = SeerrApi(client)
            val res = api.mediaLogoCandidates("http://localhost:${server.port}", "sid", "movie", 603L)
            assertTrue(res is AppResult.Success)
            val candidates = (res as AppResult.Success).data
            assertEquals(2, candidates.size)
            assertEquals("https://image.tmdb.org/t/p/original/de-logo.png", LogoSelector.selectBest(candidates, "de"))
            assertEquals("https://image.tmdb.org/t/p/original/en-logo.png", LogoSelector.selectBest(candidates, "en"))
        }
    }
}
