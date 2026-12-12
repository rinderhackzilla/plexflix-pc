package com.plexcinema.features.discover

import androidx.compose.ui.graphics.Color
import com.plexcinema.core.designsystem.R
import com.plexcinema.core.designsystem.components.RequestsBadgeContour
import com.plexcinema.core.designsystem.components.RequestsBadgeSurface
import com.plexcinema.core.designsystem.components.requestsStatusColor
import com.plexcinema.core.designsystem.components.requestsStatusLabelRes
import com.plexcinema.core.designsystem.theme.VelvetGalleryPalette
import com.plexcinema.domain.usecase.RequestsStatusKind
import com.plexcinema.domain.usecase.RequestsStatusTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** M5 S4: designsystem side of the Requests status policy (word and colour per state, badge surface). */
class RequestsStatusBadgeMappingTest {

    @Test fun `every state has its status word`() {
        val expected = mapOf(
            RequestsStatusKind.REQUESTABLE to R.string.status_requestable,
            RequestsStatusKind.REMOVED to R.string.status_deleted,
            RequestsStatusKind.REQUESTED to R.string.status_pending,
            RequestsStatusKind.PROCESSING to R.string.status_processing,
            RequestsStatusKind.PARTIAL to R.string.status_partially_available,
            RequestsStatusKind.AVAILABLE to R.string.status_available,
            RequestsStatusKind.BLOCKED to R.string.status_blocklisted,
        )
        assertEquals(RequestsStatusKind.entries.toSet(), expected.keys)
        expected.forEach { (kind, res) -> assertEquals("$kind", res, requestsStatusLabelRes(kind)) }
        assertEquals(7, RequestsStatusKind.entries.map(::requestsStatusLabelRes).toSet().size)
    }

    @Test fun `colours follow 12_6 and never use crimson`() {
        val palette = VelvetGalleryPalette
        assertEquals(Color.White.copy(alpha = 0.96f), requestsStatusColor(RequestsStatusTone.NEUTRAL, palette))
        assertEquals(palette.amber, requestsStatusColor(RequestsStatusTone.AMBER, palette))
        assertEquals(palette.availableGreen, requestsStatusColor(RequestsStatusTone.AVAILABLE, palette))
        assertEquals(Color(0xFFA9A7B3), requestsStatusColor(RequestsStatusTone.BLOCKED, palette))
        RequestsStatusTone.entries.forEach { tone ->
            assertNotEquals("$tone", palette.crimson, requestsStatusColor(tone, palette))
            assertNotEquals("$tone", palette.crimsonBright, requestsStatusColor(tone, palette))
        }
    }

    @Test fun `badge surface and contour`() {
        assertEquals(Color(0xFF0A0A0E).copy(alpha = 0.84f), RequestsBadgeSurface)
        assertEquals(Color.White.copy(alpha = 0.16f), RequestsBadgeContour)
    }
}
