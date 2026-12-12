package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.ExternalIds
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaRef
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.PlexAvailability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestsStatusPolicyTest {

    private data class Row(
        val kind: RequestsStatusKind,
        val symbol: RequestsStatusSymbol,
        val tone: RequestsStatusTone,
        val detailLine: String,
    )

    /** M5-SEARCH-EXPERIENCE 12.6, table „Status, Symbol und Farbe“. */
    private val table = mapOf(
        AvailabilityStatus.UNKNOWN to Row(RequestsStatusKind.REQUESTABLE, RequestsStatusSymbol.CIRCLE_DASHED, RequestsStatusTone.NEUTRAL, "Nicht in Plex · über Requests anfragbar"),
        AvailabilityStatus.DELETED to Row(RequestsStatusKind.REMOVED, RequestsStatusSymbol.CIRCLE_DASHED, RequestsStatusTone.NEUTRAL, "Entfernt · erneut anfragbar"),
        AvailabilityStatus.PENDING to Row(RequestsStatusKind.REQUESTED, RequestsStatusSymbol.CLOCK, RequestsStatusTone.AMBER, "Angefragt · wartet auf Freigabe in Requests"),
        AvailabilityStatus.PROCESSING to Row(RequestsStatusKind.PROCESSING, RequestsStatusSymbol.CIRCLE_ARROW_DOWN, RequestsStatusTone.AMBER, "In Bearbeitung"),
        AvailabilityStatus.PARTIALLY_AVAILABLE to Row(RequestsStatusKind.PARTIAL, RequestsStatusSymbol.CIRCLE_HALF_FILLED, RequestsStatusTone.AVAILABLE, "Teilweise verfügbar"),
        AvailabilityStatus.AVAILABLE to Row(RequestsStatusKind.AVAILABLE, RequestsStatusSymbol.CIRCLE_CHECK, RequestsStatusTone.AVAILABLE, "Verfügbar in Plex"),
        AvailabilityStatus.BLOCKLISTED to Row(RequestsStatusKind.BLOCKED, RequestsStatusSymbol.BAN, RequestsStatusTone.BLOCKED, "Gesperrt"),
    )

    @Test fun `all seven states map to kind, symbol, tone and detail line of 12_6`() {
        assertEquals(AvailabilityStatus.entries.toSet(), table.keys)
        table.forEach { (status, row) ->
            val kind = RequestsStatusPolicy.kindOf(status)
            assertEquals("$status", row, Row(kind, kind.symbol, kind.tone, kind.detailLine))
        }
        // Every kind is reached exactly once.
        assertEquals(RequestsStatusKind.entries.toSet(), table.values.map { it.kind }.toSet())
    }

    @Test fun `requestable kinds are exactly the isRequestable states from P1`() {
        AvailabilityStatus.entries.forEach { status ->
            val kind = RequestsStatusPolicy.kindOf(status)
            val requestableKind = kind == RequestsStatusKind.REQUESTABLE || kind == RequestsStatusKind.REMOVED
            assertEquals("$status", status.isRequestable, requestableKind)
        }
    }

    @Test fun `badge sizes S M L follow 12_6`() {
        assertEquals(Triple(18, 12, 5), RequestsBadgeSize.S.let { Triple(it.circleDp, it.symbolDp, it.insetDp) })
        assertEquals(Triple(24, 16, 7), RequestsBadgeSize.M.let { Triple(it.circleDp, it.symbolDp, it.insetDp) })
        assertEquals(Triple(30, 19, 10), RequestsBadgeSize.L.let { Triple(it.circleDp, it.symbolDp, it.insetDp) })
        assertEquals(RequestsBadgeSize.S, RequestsStatusPolicy.badgeSizeFor(72f))
        assertEquals(RequestsBadgeSize.S, RequestsStatusPolicy.badgeSizeFor(99.9f))
        assertEquals(RequestsBadgeSize.M, RequestsStatusPolicy.badgeSizeFor(100f))
        assertEquals(RequestsBadgeSize.M, RequestsStatusPolicy.badgeSizeFor(136f)) // poster card
        assertEquals(RequestsBadgeSize.L, RequestsStatusPolicy.badgeSizeFor(160f))
        assertEquals(RequestsBadgeSize.L, RequestsStatusPolicy.badgeSizeFor(208f)) // continue-watching format
        RequestsBadgeSize.entries.forEach { assertTrue("$it symbol inside circle", it.symbolDp < it.circleDp) }
    }

    @Test fun `Plex seen and Requests badge never appear together - Plex titles never get a Requests badge`() {
        AvailabilityStatus.entries.forEach { status ->
            listOf(0, 1).forEach { views ->
                val plex = item(status, plexRef = MediaRef("srv", "1"), viewCount = views)
                val badge = RequestsStatusPolicy.resolveCoverBadge(plex)
                assertTrue("$status/$views: $badge", badge == CoverBadge.PlexSeen || badge == CoverBadge.None)
                // Seen only for an available, watched Plex title (UX-010 unchanged).
                assertEquals(status == AvailabilityStatus.AVAILABLE && views > 0, badge == CoverBadge.PlexSeen)
            }
            val external = RequestsStatusPolicy.resolveCoverBadge(item(status))
            assertEquals(CoverBadge.Requests(RequestsStatusPolicy.kindOf(status)), external)
        }
    }

    @Test fun `A6 - unknown Plex availability shows no badge, known availability keeps the Seerr badge`() {
        AvailabilityStatus.entries.forEach { status ->
            assertEquals("$status", CoverBadge.None, RequestsStatusPolicy.resolveCoverBadge(item(status).copy(plexAvailability = PlexAvailability.UNKNOWN)))
            assertEquals("$status", CoverBadge.Requests(RequestsStatusPolicy.kindOf(status)),
                RequestsStatusPolicy.resolveCoverBadge(item(status).copy(plexAvailability = PlexAvailability.NOT_IN_PLEX)))
        }
    }

    @Test fun `missing or unknown status values`() {
        // Unknown Seerr code -> UNKNOWN -> requestable badge.
        val unknownCode = AvailabilityStatus.fromSeerrCode(99)
        assertEquals(RequestsStatusKind.REQUESTABLE, RequestsStatusPolicy.kindOf(unknownCode))
        // No status (Requests unreachable): no kind, no badge.
        assertEquals(null, RequestsStatusPolicy.kindOrNull(null))
        // Neither Plex nor identifiable Requests title: no badge.
        val anonymous = item(AvailabilityStatus.PENDING, tmdbId = null)
        assertEquals(CoverBadge.None, RequestsStatusPolicy.resolveCoverBadge(anonymous))
        // seerr: id without TMDB id still counts as Requests title.
        val seerrId = item(AvailabilityStatus.PENDING, tmdbId = null, id = "seerr:42")
        assertEquals(CoverBadge.Requests(RequestsStatusKind.REQUESTED), RequestsStatusPolicy.resolveCoverBadge(seerrId))
    }

    private fun item(
        status: AvailabilityStatus,
        plexRef: MediaRef? = null,
        viewCount: Int = 0,
        tmdbId: Long? = 7L,
        id: String = "x",
    ) = MediaItem(
        id = id, title = "T", year = 2024, type = MediaType.MOVIE, overview = "", runtimeMinutes = null,
        externalIds = ExternalIds(tmdbId = tmdbId), availability = status, plexRef = plexRef, viewCount = viewCount,
    )

    @Test
    fun `status word stands from M on, on S only in focus`() {
        assertEquals(false, RequestsStatusPolicy.showsStatusWord(RequestsBadgeSize.S, focused = false))
        assertEquals(true, RequestsStatusPolicy.showsStatusWord(RequestsBadgeSize.S, focused = true))
        RequestsBadgeSize.entries.filter { it != RequestsBadgeSize.S }.forEach { size ->
            assertEquals(true, RequestsStatusPolicy.showsStatusWord(size, focused = false))
            assertEquals(true, RequestsStatusPolicy.showsStatusWord(size, focused = true))
        }
    }

    @Test
    fun `poster caption is year and status word for requests, year and genre for plex`() {
        assertEquals("2024 · Anfragbar", RequestsStatusPolicy.posterCaption(2024, "Drama", "Anfragbar", RequestsBadgeSize.M, false))
        assertEquals("2024 · Anfragbar", RequestsStatusPolicy.posterCaption(2024, null, "Anfragbar", RequestsBadgeSize.L, false))
        assertEquals("2024", RequestsStatusPolicy.posterCaption(2024, "Drama", "Anfragbar", RequestsBadgeSize.S, false))
        assertEquals("2024 · Anfragbar", RequestsStatusPolicy.posterCaption(2024, "Drama", "Anfragbar", RequestsBadgeSize.S, true))
        assertEquals("Angefragt", RequestsStatusPolicy.posterCaption(null, null, "Angefragt", RequestsBadgeSize.M, false))
        // Plex keeps its year display, never a status word.
        assertEquals("2024 · Drama", RequestsStatusPolicy.posterCaption(2024, "Drama", null, RequestsBadgeSize.S, true))
        assertEquals("2024", RequestsStatusPolicy.posterCaption(2024, " ", null, RequestsBadgeSize.M, false))
    }
}
