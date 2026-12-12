package com.plexcinema.integrations.seerr

import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.SeerrDetailRules
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M5 SE1: detail fields and season states against reduced live responses from SE0 (Seerr 3.5.2).
 * Fixtures under `resources/seerr/se1` keep only the parsed fields; users, request ids and dates are removed.
 */
class SeerrMediaDetailFixtureTest {

    private fun detail(fixture: String, type: String, tmdbId: Long): SeerrMediaDetailDto =
        detailFromBody(javaClass.classLoader!!.getResource("seerr/se1/$fixture")!!.readText(), type, tmdbId)

    private fun detailFromBody(body: String, type: String, tmdbId: Long): SeerrMediaDetailDto = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(body))
            server.start()
            val res = SeerrApi(OkHttpClient()).mediaDetail(server.url("").toString().trimEnd('/'), "sid", type, tmdbId)
            assertTrue(res is AppResult.Success)
            (res as AppResult.Success).data
        }
    }

    private fun SeerrMediaDetailDto.seasonStates() = seasons.associate { it.seasonNumber to AvailabilityStatus.fromSeerrCode(it.statusCode) }

    @Test
    fun `movie - runtime, German genres, rating from 50 votes, FSK from the first filled type 3 entry`() {
        val d = detail("movie_available.json", "movie", 62)
        assertEquals("2001: Odyssee im Weltraum", d.summary.title)
        assertEquals(160, SeerrDetailRules.runtime(MediaType.MOVIE, d.runtime))
        assertEquals(listOf("Science Fiction", "Mystery", "Abenteuer"), d.genres)
        assertEquals(8.043, SeerrDetailRules.rating(d.voteAverage, d.voteCount)!!, 0.0001)
        assertEquals("FSK 12", SeerrDetailRules.certification(d.certifications))
        assertEquals(AvailabilityStatus.AVAILABLE, AvailabilityStatus.fromSeerrCode(d.mediaStatusCode))
        assertTrue(d.seasons.isEmpty())
        // SE2b: hero fields from the same response.
        assertTrue(d.overview!!.startsWith("Als im Jahr 2001 ein Monolith"))
        assertEquals("/w5IDXtifKntw0ajv2co7jFlTQDM.jpg", d.backdropPath)
        assertEquals("1968-04-02", d.releaseDate)
        assertEquals(1968, SeerrDetailRules.year(d.releaseDate))
    }

    @Test
    fun `series hero fields - firstAirDate is the release date, overview may be untranslated`() {
        val d = detail("tv_available.json", "tv", 171802)
        assertEquals("/rACaCUxa8WAxkqdpZl0vGqBmIJg.jpg", d.backdropPath)
        assertEquals(2026, SeerrDetailRules.year(d.releaseDate))
        assertTrue(d.overview!!.startsWith("Cora"))
        // Seerr falls back to English when TMDB has no German text (live, 339650).
        assertTrue(detail("tv_processing.json", "tv", 339650).overview!!.startsWith("Police stumble"))
    }

    @Test
    fun `hero fields - empty, blank and missing values are null (synthetic)`() {
        val empty = detailFromBody("""{"id": 1, "title": "X", "overview": "  ", "backdropPath": "", "releaseDate": ""}""", "movie", 1)
        assertNull(empty.overview)
        assertNull(empty.backdropPath)
        assertNull(empty.releaseDate)
        val missing = detailFromBody("""{"id": 2, "name": "Y", "backdropPath": null, "releaseDate": "2020-01-01"}""", "tv", 2)
        assertNull(missing.overview)
        assertNull(missing.backdropPath)
        assertNull("series read firstAirDate only", missing.releaseDate)
    }

    @Test
    fun `available series - no runtime, FSK from content rating, all seasons available`() {
        val d = detail("tv_available.json", "tv", 171802)
        assertNull(SeerrDetailRules.runtime(MediaType.SERIES, d.runtime))
        assertEquals("FSK 16", SeerrDetailRules.certification(d.certifications))
        assertEquals(AvailabilityStatus.AVAILABLE, AvailabilityStatus.fromSeerrCode(d.mediaStatusCode))
        assertEquals(mapOf(1 to AvailabilityStatus.AVAILABLE), d.seasonStates())
    }

    @Test
    fun `partially available series - overall from mediaInfo, unknown seasons stay requestable`() {
        val d = detail("tv_partial.json", "tv", 200731)
        assertEquals(AvailabilityStatus.PARTIALLY_AVAILABLE, AvailabilityStatus.fromSeerrCode(d.mediaStatusCode))
        assertEquals(
            mapOf(1 to AvailabilityStatus.UNKNOWN, 2 to AvailabilityStatus.UNKNOWN, 3 to AvailabilityStatus.UNKNOWN, 4 to AvailabilityStatus.AVAILABLE),
            d.seasonStates()
        )
        assertEquals(7.9, SeerrDetailRules.rating(d.voteAverage, d.voteCount)!!, 0.0001) // 51 votes
    }

    @Test
    fun `requested series with failed request - overall Angefragt, failed request does not mark the season`() {
        val d = detail("tv_requested_failed.json", "tv", 308007)
        assertEquals(AvailabilityStatus.PENDING, AvailabilityStatus.fromSeerrCode(d.mediaStatusCode))
        // mediaInfo.seasons is empty; the only request has status 4 FAILED, so it is not active.
        assertEquals(mapOf(1 to AvailabilityStatus.UNKNOWN), d.seasonStates())
        assertNull("22 votes stay hidden", SeerrDetailRules.rating(d.voteAverage, d.voteCount))
    }

    @Test
    fun `processing series - approved request season reads In Bearbeitung, not Angefragt`() {
        val d = detail("tv_processing.json", "tv", 339650)
        assertEquals(AvailabilityStatus.PROCESSING, AvailabilityStatus.fromSeerrCode(d.mediaStatusCode))
        // mediaInfo.seasons is empty; request 2 APPROVED with season status 2 APPROVED.
        assertEquals(mapOf(1 to AvailabilityStatus.PROCESSING), d.seasonStates())
        assertNull(SeerrDetailRules.certification(d.certifications))
        assertNull(SeerrDetailRules.rating(d.voteAverage, d.voteCount))
    }

    @Test
    fun `season status 7 is DELETED and requestable again, completed requests do not override media status`() {
        val d = detail("tv_deleted_season.json", "tv", 67557)
        val states = d.seasonStates()
        assertEquals(AvailabilityStatus.DELETED, states[1])
        assertEquals(AvailabilityStatus.AVAILABLE, states[2])
        assertEquals(AvailabilityStatus.UNKNOWN, states[3])
        assertEquals(AvailabilityStatus.PARTIALLY_AVAILABLE, AvailabilityStatus.fromSeerrCode(d.mediaStatusCode))
    }
}
