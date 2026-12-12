package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.SeriesDetail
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/** M5 AP1: detail fields of the Plex mapper (backdrop/poster, description, progress, episodes, specials). */
class PlexDetailMappingTest {

    private val dispatchers = AppDispatchers(io = Dispatchers.IO, default = Dispatchers.Default, main = Dispatchers.Unconfined)

    private fun <T> withServer(routes: Map<String, String>, block: suspend (PlexMediaApi, String) -> T): T = runBlocking {
        val cert = HeldCertificate.Builder().commonName("localhost").addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val client = OkHttpClient.Builder().sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
            .connectTimeout(2, TimeUnit.SECONDS).readTimeout(2, TimeUnit.SECONDS).build()
        MockWebServer().use { server ->
            server.useHttps(serverCerts.sslSocketFactory(), false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    routes[request.path.orEmpty().substringBefore('?')]?.let { MockResponse().setResponseCode(200).setBody(it) }
                        ?: MockResponse().setResponseCode(404)
            }
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            block(PlexMediaApi(client, dispatchers, AppLogger()), "https://localhost:${server.port}")
        }
    }

    private fun movie(json: String): MediaItem = withServer(
        mapOf("/library/metadata/m1" to """{"MediaContainer":{"Metadata":[$json]}}""")
    ) { api, base -> (api.fetchMetadataDetail(base, "srv", "m1", "cid", "tok") as AppResult.Success).data }

    @Test
    fun `movie backdrop comes only from art and the poster stays separate`() {
        val item = movie("""{"ratingKey":"m1","type":"movie","title":"Film","art":"/library/metadata/m1/art/1","thumb":"/library/metadata/m1/thumb/1"}""")
        assertTrue(item.backdropUrl!!.contains("art%2F1"))
        assertTrue(item.posterUrl!!.contains("thumb%2F1"))
    }

    @Test
    fun `movie without art has no backdrop instead of a stretched poster`() {
        val item = movie("""{"ratingKey":"m1","type":"movie","title":"Film","thumb":"/library/metadata/m1/thumb/1"}""")
        assertNull(item.backdropUrl)
        assertTrue(item.posterUrl!!.contains("thumb%2F1"))
    }

    @Test
    fun `empty description stays empty and progress comes from viewOffset and duration`() {
        val item = movie("""{"ratingKey":"m1","type":"movie","title":"Film","summary":"  ","duration":6000000,"viewOffset":1500000}""")
        assertEquals("", item.overview)
        assertEquals(1_500_000L, item.viewOffsetMs)
        assertEquals(6_000_000L, item.durationMs)
        assertEquals(25, item.progressPercent)
    }

    @Test
    fun `missing duration and offset map to no progress`() {
        val item = movie("""{"ratingKey":"m1","type":"movie","title":"Film"}""")
        assertEquals(0L, item.viewOffsetMs)
        assertNull(item.durationMs)
        assertEquals(0, item.progressPercent)
    }

    private fun series(): SeriesDetail = withServer(
        mapOf(
            "/library/metadata/show" to """{"MediaContainer":{"Metadata":[{"ratingKey":"show","type":"show","title":"Serie","art":"/a/1"}]}}""",
            "/library/metadata/show/children" to """{"MediaContainer":{"Metadata":[
                {"ratingKey":"s0","type":"season","title":"Specials","index":0},
                {"ratingKey":"s1","type":"season","title":"Staffel 1","index":1}]}}""",
            "/library/metadata/s0/children" to """{"MediaContainer":{"Metadata":[
                {"ratingKey":"e01","type":"episode","title":"Special","index":1,"thumb":"/library/metadata/e01/thumb/1"}]}}""",
            "/library/metadata/s1/children" to """{"MediaContainer":{"Metadata":[
                {"ratingKey":"e11","type":"episode","title":"Pilot","index":1,"year":2019,"duration":2700000,"thumb":"/library/metadata/e11/thumb/1","art":"/library/metadata/show/art/1"},
                {"ratingKey":"e12","type":"episode","title":"Zwei","index":2,"art":"/library/metadata/show/art/1"}]}}""",
        )
    ) { api, base -> (api.fetchSeriesDetail(base, "srv", "show", "cid", "tok") as AppResult.Success).data }

    @Test
    fun `specials come last and episodes carry year, duration and their own 368x207 still`() {
        val d = series()
        assertEquals(listOf(1, 0), d.seasons.map { it.seasonNumber })
        val pilot = d.seasons[0].episodes[0]
        assertEquals(2019, pilot.year)
        assertEquals(2_700_000L, pilot.durationMs)
        val url = pilot.artworkUrl!!
        assertTrue(url.contains("width=368&height=207"))
        assertTrue(url.contains("e11%2Fthumb"))
    }

    @Test
    fun `episode without thumb gets no image, never the series art`() {
        val second = series().seasons[0].episodes[1]
        assertNull(second.artworkUrl)
        assertNull(second.year)
        assertNull(second.durationMs)
    }

    @Test
    fun `nextUp on mapped data ignores specials`() {
        val next = series().nextUp()
        assertEquals(1, next?.seasonNumber)
        assertEquals("e11", next?.episode?.ratingKey)
    }

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/plex-fields/$name")) { name }.readText()

    @Test
    fun `ratings from the anonymised PMS responses map as proven`() {
        val movie = withServer(mapOf("/library/metadata/m1" to fixture("movie-detail.json"))) { api, base ->
            (api.fetchMetadataDetail(base, "srv", "m1", "cid", "tok") as AppResult.Success).data
        }
        assertEquals("PG-13", movie.contentRating)
        assertEquals(6.6, movie.audienceRating!!, 0.0)
        val show = withServer(mapOf("/library/metadata/s1" to fixture("series-detail.json"))) { api, base ->
            (api.fetchMetadataDetail(base, "srv", "s1", "cid", "tok") as AppResult.Success).data
        }
        assertEquals("TV-14", show.contentRating)
        assertEquals(9.0, show.audienceRating!!, 0.0)
    }

    @Test
    fun `missing, blank or out of range ratings are dropped`() {
        val none = movie("""{"ratingKey":"m1","type":"movie","title":"Film"}""")
        assertNull(none.contentRating)
        assertNull(none.audienceRating)
        val bad = movie("""{"ratingKey":"m1","type":"movie","title":"Film","contentRating":" ","audienceRating":11.5}""")
        assertNull(bad.contentRating)
        assertNull(bad.audienceRating)
        assertNull(movie("""{"ratingKey":"m1","type":"movie","title":"Film","audienceRating":-1}""").audienceRating)
    }
}
