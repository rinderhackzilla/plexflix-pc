package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.IncompleteListException
import com.plexcinema.core.common.isIncompleteList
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** S1 (F-04): a Plex list is a success only when it is complete; partial lists are errors. */
class PlexListPaginationTest {

    private val dispatchers = AppDispatchers(io = Dispatchers.IO, default = Dispatchers.Default, main = Dispatchers.Unconfined)

    private fun client(): Pair<OkHttpClient, HandshakeCertificates> {
        val cert = HeldCertificate.Builder().commonName("localhost").addSubjectAlternativeName("localhost").build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val client = OkHttpClient.Builder()
            .sslSocketFactory(clientCerts.sslSocketFactory(), clientCerts.trustManager)
            .connectTimeout(2, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS)
            .build()
        return client to serverCerts
    }

    private fun movie(id: String) = """{"ratingKey":"$id","type":"movie","title":"T$id"}"""
    private fun collection(id: String) = """{"ratingKey":"$id","type":"collection","subtype":"movie","title":"C$id"}"""

    /** Serves a list of [total] ids (or [items]) page by page; [answer] can override single pages. */
    private class ListServer(
        val items: List<String>,
        val reportTotal: Int?,
        val entry: (String) -> String,
        val answer: (path: String, start: Int, size: Int) -> MockResponse? = { _, _, _ -> null }
    ) : Dispatcher() {
        val requests = CopyOnWriteArrayList<String>()
        override fun dispatch(request: RecordedRequest): MockResponse {
            val url = request.requestUrl!!
            requests += url.encodedPath + "?" + url.encodedQuery
            val start = url.queryParameter("X-Plex-Container-Start")?.toInt() ?: 0
            val size = url.queryParameter("X-Plex-Container-Size")?.toInt() ?: 50
            answer(url.encodedPath, start, size)?.let { return it }
            val slice = items.drop(start).take(size).map(entry)
            return MockResponse().setBody(
                """{"MediaContainer":{${reportTotal?.let { "\"totalSize\":$it," } ?: ""}"Metadata":[${slice.joinToString(",")}]}}"""
            )
        }
    }

    private fun <T> withServer(dispatcher: Dispatcher, block: suspend (PlexMediaApi, String) -> T): T = runBlocking {
        val (client, certs) = client()
        MockWebServer().use { server ->
            server.useHttps(certs.sslSocketFactory(), false)
            server.dispatcher = dispatcher
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            block(PlexMediaApi(client, dispatchers, AppLogger()), "https://localhost:${server.port}")
        }
    }

    private fun ids(n: Int, prefix: String = "") = (1..n).map { "$prefix$it" }

    @Test
    fun `complete pagination over several pages keeps server order and deduplicates`() {
        // 600 entries in pages of 250; id 250 appears again at the start of page 2 (shifted list) and is kept once.
        val list = ids(250) + listOf("250") + ids(349).map { "${it.toInt() + 250}" }
        val server = ListServer(list, reportTotal = list.size, entry = { movie(it) })
        val res = withServer(server) { api, base -> api.fetchSectionItems(base, "srv", "1", "cid", "tok") }
        val items = (res as AppResult.Success).data
        assertEquals(599, items.size)
        assertEquals(ids(599), items.map { it.id })
        assertEquals(3, server.requests.size)
        assertTrue(server.requests.any { it.contains("X-Plex-Container-Start=250") })
        assertTrue(server.requests.any { it.contains("X-Plex-Container-Start=500") })
        assertTrue(server.requests.all { it.contains("includeGuids=1") })
    }

    @Test
    fun `error on the first page is an error`() {
        val server = ListServer(ids(10), 10, { movie(it) }) { _, _, _ -> MockResponse().setResponseCode(500) }
        val res = withServer(server) { api, base -> api.fetchSectionItems(base, "srv", "1", "cid", "tok") }
        assertTrue(res is AppResult.Error)
        assertFalse((res as AppResult.Error).error.isIncompleteList)
    }

    @Test
    fun `error on a later page is an error, never the partial list`() {
        val server = ListServer(ids(600), 600, { movie(it) }) { _, start, _ ->
            if (start == 500) MockResponse().setResponseCode(503) else null
        }
        val res = withServer(server) { api, base -> api.fetchSectionItems(base, "srv", "1", "cid", "tok") }
        assertTrue(res is AppResult.Error)
        assertEquals(3, server.requests.size)
    }

    @Test
    fun `really empty library is a success, with and without totalSize`() {
        listOf(0, null).forEach { total ->
            val res = withServer(ListServer(emptyList(), total, { movie(it) })) { api, base ->
                api.fetchSectionItems(base, "srv", "1", "cid", "tok")
            }
            assertEquals("total=$total", emptyList<Any>(), (res as AppResult.Success).data)
        }
    }

    @Test
    fun `without totalSize a short page ends the list, a full page continues`() {
        val server = ListServer(ids(260), reportTotal = null, entry = { movie(it) })
        val res = withServer(server) { api, base -> api.fetchSectionItems(base, "srv", "1", "cid", "tok") }
        assertEquals(260, (res as AppResult.Success).data.size)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `short page before the reported totalSize is incomplete, not a success`() {
        // Server says 600 but stops delivering after 300.
        val server = ListServer(ids(300), reportTotal = 600, entry = { movie(it) })
        val res = withServer(server) { api, base -> api.fetchSectionItems(base, "srv", "1", "cid", "tok") }
        val error = (res as AppResult.Error).error
        assertTrue(error.isIncompleteList)
    }

    @Test
    fun `filtered entries on a full page do not end the list early`() {
        // Page 1: 250 raw entries, 10 of them non-video (skipped). Paging must still continue to page 2.
        val list = ids(260).mapIndexed { i, id -> if (i < 10) "x$id" else id }
        val server = ListServer(list, reportTotal = 260, entry = { if (it.startsWith("x")) """{"ratingKey":"$it","type":"artist","title":"A"}""" else movie(it) })
        val res = withServer(server) { api, base -> api.fetchSectionItems(base, "srv", "1", "cid", "tok") }
        assertEquals(250, (res as AppResult.Success).data.size)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `the 10000 entry bound is reported as incomplete, exactly 10000 is complete`() {
        val over = ListServer(ids(10_001), reportTotal = 10_001, entry = { movie(it) })
        val res = withServer(over) { api, base -> api.fetchSectionItems(base, "srv", "1", "cid", "tok") }
        val cause = ((res as AppResult.Error).error as com.plexcinema.core.common.AppError.Unknown).cause as IncompleteListException
        assertEquals(10_000, cause.loaded)
        assertEquals(10_001, cause.reportedTotal)
        assertEquals(40, over.requests.size)

        val exact = ListServer(ids(10_000), reportTotal = 10_000, entry = { movie(it) })
        val ok = withServer(exact) { api, base -> api.fetchSectionItems(base, "srv", "1", "cid", "tok") }
        assertEquals(10_000, (ok as AppResult.Success).data.size)

        // Without totalSize, 40 full pages cannot be proven complete either.
        val unknown = ListServer(ids(10_000), reportTotal = null, entry = { movie(it) })
        val res2 = withServer(unknown) { api, base -> api.fetchSectionItems(base, "srv", "1", "cid", "tok") }
        assertTrue((res2 as AppResult.Error).error.isIncompleteList)
    }

    @Test
    fun `collections follow the same rule - complete, later page error, empty`() {
        val ok = ListServer(ids(300, "c"), 300, { collection(it) })
        val res = withServer(ok) { api, base -> api.fetchSectionCollections(base, "srv", "1", "cid", "tok") }
        assertEquals(ids(300, "c"), (res as AppResult.Success).data.map { it.id })

        val failing = ListServer(ids(300, "c"), 300, { collection(it) }) { _, start, _ ->
            if (start == 250) MockResponse().setResponseCode(500) else null
        }
        val err = withServer(failing) { api, base -> api.fetchSectionCollections(base, "srv", "1", "cid", "tok") }
        assertTrue(err is AppResult.Error)

        val empty = withServer(ListServer(emptyList(), 0, { collection(it) })) { api, base ->
            api.fetchSectionCollections(base, "srv", "1", "cid", "tok")
        }
        assertTrue((empty as AppResult.Success).data.isEmpty())
    }

    @Test
    fun `collection items - 404 fallback path is used for every page, later page error fails the result`() {
        val fallback = ListServer(ids(300), 300, { movie(it) }) { path, _, _ ->
            if (path.startsWith("/library/collections/")) MockResponse().setResponseCode(404) else null
        }
        val res = withServer(fallback) { api, base -> api.fetchCollectionItems(base, "srv", "77", "cid", "tok") }
        assertEquals(300, (res as AppResult.Success).data.size)
        // 404 on the collection path once, then both pages from the metadata path.
        assertEquals(1, fallback.requests.count { it.startsWith("/library/collections/77/children") })
        assertEquals(2, fallback.requests.count { it.startsWith("/library/metadata/77/children") })

        val failing = ListServer(ids(300), 300, { movie(it) }) { _, start, _ ->
            if (start == 250) MockResponse().setResponseCode(500) else null
        }
        val err = withServer(failing) { api, base -> api.fetchCollectionItems(base, "srv", "77", "cid", "tok") }
        assertTrue(err is AppResult.Error)
    }

    @Test
    fun `an explicit limit returns the first entries without a completeness claim`() {
        val server = ListServer(ids(600), 600, { movie(it) })
        val res = withServer(server) { api, base -> api.fetchSectionItems(base, "srv", "1", "cid", "tok", limit = 300) }
        assertEquals(ids(300), (res as AppResult.Success).data.map { it.id })
        assertEquals(2, server.requests.size)
    }
}
