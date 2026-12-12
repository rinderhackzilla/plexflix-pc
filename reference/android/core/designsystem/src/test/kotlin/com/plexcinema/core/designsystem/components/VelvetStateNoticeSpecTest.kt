package com.plexcinema.core.designsystem.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VelvetStateNoticeSpecTest {

    @Test
    fun `row card is two cards plus one gap wide`() {
        assertEquals(258.dp, VelvetStateNoticeSpec.rowCardWidth(122.dp, 14.dp))
        // CD-Beispiel 16:9-Reihe: Hinweiskarte 312 dp breit
        assertEquals(312.dp, VelvetStateNoticeSpec.rowCardWidth(149.dp, 14.dp))
    }

    @Test
    fun `availability unknown is only a status line, never row or page`() {
        val v = VelvetStateVariant.AVAILABILITY_UNKNOWN
        assertTrue(VelvetStateNoticeSpec.allows(v, VelvetStatePlacement.STATUS_LINE))
        assertFalse(VelvetStateNoticeSpec.allows(v, VelvetStatePlacement.ROW))
        assertFalse(VelvetStateNoticeSpec.allows(v, VelvetStatePlacement.PAGE))
        assertFalse(VelvetStateNoticeSpec.mayHaveAction(v, VelvetStatePlacement.STATUS_LINE))
    }

    @Test
    fun `empty never appears as a row because empty rows are dropped`() {
        assertFalse(VelvetStateNoticeSpec.allows(VelvetStateVariant.EMPTY, VelvetStatePlacement.ROW))
        assertTrue(VelvetStateNoticeSpec.allows(VelvetStateVariant.EMPTY, VelvetStatePlacement.PAGE))
    }

    @Test
    fun `placements follow the CD table`() {
        assertEquals(
            setOf(VelvetStatePlacement.PAGE, VelvetStatePlacement.STATUS_LINE),
            VelvetStateNoticeSpec.placementsOf(VelvetStateVariant.OFFLINE)
        )
        assertEquals(
            setOf(VelvetStatePlacement.ROW, VelvetStatePlacement.STATUS_LINE),
            VelvetStateNoticeSpec.placementsOf(VelvetStateVariant.REQUESTS_NOT_CONNECTED)
        )
        assertEquals(
            setOf(VelvetStatePlacement.ROW, VelvetStatePlacement.PAGE),
            VelvetStateNoticeSpec.placementsOf(VelvetStateVariant.ERROR)
        )
    }

    @Test
    fun `status line never carries an action, loading never carries one`() {
        VelvetStateVariant.entries.forEach {
            assertFalse(VelvetStateNoticeSpec.mayHaveAction(it, VelvetStatePlacement.STATUS_LINE))
        }
        assertFalse(VelvetStateNoticeSpec.mayHaveAction(VelvetStateVariant.LOADING, VelvetStatePlacement.ROW))
        assertTrue(VelvetStateNoticeSpec.mayHaveAction(VelvetStateVariant.ERROR, VelvetStatePlacement.ROW))
    }

    @Test
    fun `row card without action is not focusable`() {
        assertFalse(VelvetStateNoticeSpec.isRowCardFocusable(hasAction = false))
        assertTrue(VelvetStateNoticeSpec.isRowCardFocusable(hasAction = true))
    }

    @Test
    fun `skeleton pulses from 6 to 9 percent over 1200 ms`() {
        assertEquals(0.06f, VelvetStateNoticeSpec.SKELETON_ALPHA_MIN)
        assertEquals(0.09f, VelvetStateNoticeSpec.SKELETON_ALPHA_MAX)
        assertEquals(1200, VelvetStateNoticeSpec.SKELETON_PULSE_MS)
    }

    @Test
    fun `PO-01 no results is a row hint card only, without action, so it is not focusable`() {
        val v = VelvetStateVariant.NO_RESULTS
        assertEquals(setOf(VelvetStatePlacement.ROW), VelvetStateNoticeSpec.placementsOf(v))
        assertFalse(VelvetStateNoticeSpec.mayHaveAction(v, VelvetStatePlacement.ROW))
        assertFalse(VelvetStateNoticeSpec.isRowCardFocusable(VelvetStateNoticeSpec.mayHaveAction(v, VelvetStatePlacement.ROW)))
    }
}
