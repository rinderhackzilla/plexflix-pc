package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvLongPressStateMachineTest {

    @Test
    fun `short OK press triggers short click and never long press`() {
        val sm = TvLongPressStateMachine()
        assertEquals(TvLongPressEventEffect.START_TIMER, sm.onConfirmKeyDown(repeatCount = 0))
        assertTrue(sm.isPressActive)
        assertEquals(TvLongPressEventEffect.TRIGGER_SHORT_CLICK, sm.onConfirmKeyUp())
        assertFalse(sm.isPressActive)
        assertFalse(sm.onTimerElapsed())
    }

    @Test
    fun `held OK until timer fires long press once and suppresses KeyUp click`() {
        val sm = TvLongPressStateMachine()
        assertEquals(TvLongPressEventEffect.START_TIMER, sm.onConfirmKeyDown(repeatCount = 0))
        assertEquals(TvLongPressEventEffect.CONSUME_ONLY, sm.onConfirmKeyDown(repeatCount = 1))
        assertTrue(sm.onTimerElapsed())
        // Subsequent timer tick or repeats must not fire again
        assertFalse(sm.onTimerElapsed())
        assertEquals(TvLongPressEventEffect.CONSUME_ONLY, sm.onConfirmKeyDown(repeatCount = 2))
        // KeyUp after long press must be consumed without triggering short click
        assertEquals(TvLongPressEventEffect.CONSUME_ONLY, sm.onConfirmKeyUp())
        assertFalse(sm.isPressActive)
    }

    @Test
    fun `native long press flag triggers immediately and suppresses KeyUp click`() {
        val sm = TvLongPressStateMachine()
        assertEquals(TvLongPressEventEffect.START_TIMER, sm.onConfirmKeyDown(repeatCount = 0))
        assertEquals(
            TvLongPressEventEffect.TRIGGER_LONG_PRESS,
            sm.onConfirmKeyDown(repeatCount = 1, isNativeLongPress = true)
        )
        assertFalse(sm.onTimerElapsed())
        assertEquals(TvLongPressEventEffect.CONSUME_ONLY, sm.onConfirmKeyUp())
    }

    @Test
    fun `directional or BACK key cancels pending timer and passes through`() {
        val sm = TvLongPressStateMachine()
        assertEquals(TvLongPressEventEffect.START_TIMER, sm.onConfirmKeyDown(repeatCount = 0))
        assertEquals(TvLongPressEventEffect.CANCEL_AND_PASS_THROUGH, sm.onDirectionalOrBackKeyDown())
        assertFalse(sm.isPressActive)
        assertFalse(sm.onTimerElapsed())
        assertEquals(TvLongPressEventEffect.PASS_THROUGH, sm.onConfirmKeyUp())
    }

    @Test
    fun `focus loss cancels pending timer cleanly`() {
        val sm = TvLongPressStateMachine()
        assertEquals(TvLongPressEventEffect.START_TIMER, sm.onConfirmKeyDown(repeatCount = 0))
        assertTrue(sm.onFocusLost())
        assertFalse(sm.isPressActive)
        assertFalse(sm.onTimerElapsed())
    }
}
