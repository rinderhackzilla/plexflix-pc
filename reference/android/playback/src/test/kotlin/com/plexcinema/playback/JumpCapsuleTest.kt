package com.plexcinema.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class JumpCapsuleTest {

    private val duration = 734_000L // 12:14

    private fun step(from: Long, to: Long, delta: Long = if (to >= from) 10_000L else -10_000L) =
        SeekStep(fromMs = from, toMs = to, requestedDeltaMs = delta, durationMs = duration)

    @Test
    fun `three short presses sum to plus 30 s`() {
        val agg = JumpCapsuleAggregator()
        agg.onStep(step(331_000L, 341_000L), nowMs = 0L)
        agg.onStep(step(341_000L, 351_000L), nowMs = 300L)
        val s = agg.onStep(step(351_000L, 361_000L), nowMs = 600L)
        assertEquals(30_000L, s.totalDeltaMs)
        assertEquals(361_000L, s.targetMs)
        assertEquals("+30 s", PlayerTimeFormat.jumpAmount(s.totalDeltaMs, s.direction))
        assertFalse(s.isAccelerated)
        assertNull(s.boundary)
    }

    @Test
    fun `direction change restarts the sum`() {
        val agg = JumpCapsuleAggregator()
        agg.onStep(step(100_000L, 110_000L), nowMs = 0L)
        agg.onStep(step(110_000L, 120_000L), nowMs = 200L)
        val s = agg.onStep(step(120_000L, 110_000L), nowMs = 400L)
        assertEquals(-1, s.direction)
        assertEquals(-10_000L, s.totalDeltaMs)
        assertEquals("−10 s", PlayerTimeFormat.jumpAmount(s.totalDeltaMs, s.direction))
    }

    @Test
    fun `capsule expires 1200 ms after the last press and the next press starts a new series`() {
        val agg = JumpCapsuleAggregator()
        agg.onStep(step(100_000L, 110_000L), nowMs = 0L)
        agg.onStep(step(110_000L, 120_000L), nowMs = 1_000L)
        assertEquals(20_000L, agg.current(nowMs = 2_199L)?.totalDeltaMs)
        assertNull(agg.current(nowMs = 2_200L))
        val s = agg.onStep(step(120_000L, 130_000L), nowMs = 2_300L)
        assertEquals(10_000L, s.totalDeltaMs)
    }

    @Test
    fun `press after timeout without polling also starts a new series`() {
        val agg = JumpCapsuleAggregator()
        agg.onStep(step(100_000L, 110_000L), nowMs = 0L)
        val s = agg.onStep(step(110_000L, 120_000L), nowMs = 1_200L)
        assertEquals(10_000L, s.totalDeltaMs)
    }

    @Test
    fun `held key - capsule follows the real controller target including acceleration`() = runTest {
        val controller = SeekController(scope = this, onPreviewChanged = {}, onCommitSeek = {})
        val agg = JumpCapsuleAggregator()
        val start = 391_000L
        var last: JumpCapsuleState? = null
        repeat(8) { i ->
            val s = controller.requestStep(10_000L, currentPlayerPositionMs = start, durationMs = 3_600_000L)
            last = agg.onStep(s, nowMs = i * 50L)
            advanceTimeBy(50L)
        }
        val capsule = last!!
        // 4 × 10 s + 4 × 30 s = 160 s
        assertEquals(controller.currentPendingTargetMs, capsule.targetMs)
        assertEquals(capsule.targetMs - start, capsule.totalDeltaMs)
        assertEquals(160_000L, capsule.totalDeltaMs)
        assertTrue(capsule.isAccelerated)
        assertEquals("+2:40", PlayerTimeFormat.jumpAmount(capsule.totalDeltaMs, capsule.direction))
        controller.cancel()
    }

    @Test
    fun `capsule sum stays exact across a controller commit inside the series`() = runTest {
        val controller = SeekController(scope = this, onPreviewChanged = {}, onCommitSeek = {})
        val agg = JumpCapsuleAggregator()
        agg.onStep(controller.requestStep(10_000L, 100_000L, duration), nowMs = 0L)
        advanceTimeBy(500L) // Debounce (380 ms) committet; Kapsel (1,2 s) läuft weiter
        assertNull(controller.currentPendingTargetMs)
        val s = agg.onStep(controller.requestStep(10_000L, 110_400L, duration), nowMs = 500L)
        assertEquals(20_000L, s.totalDeltaMs)
        assertEquals(120_400L, s.targetMs)
        controller.cancel()
    }

    @Test
    fun `clamp at start shows boundary and counts only the real distance`() = runTest {
        val controller = SeekController(scope = this, onPreviewChanged = {}, onCommitSeek = {})
        val agg = JumpCapsuleAggregator()
        agg.onStep(controller.requestStep(-10_000L, 4_000L, duration), nowMs = 0L)
        val s = agg.onStep(controller.requestStep(-10_000L, 4_000L, duration), nowMs = 100L)
        assertEquals(0L, s.targetMs)
        assertEquals(-4_000L, s.totalDeltaMs)
        assertEquals(JumpBoundary.START, s.boundary)
        assertFalse(s.isAccelerated)
        controller.cancel()
    }

    @Test
    fun `clamp at end shows end boundary`() = runTest {
        val controller = SeekController(scope = this, onPreviewChanged = {}, onCommitSeek = {})
        val agg = JumpCapsuleAggregator()
        val s = agg.onStep(controller.requestStep(10_000L, duration - 3_000L, duration), nowMs = 0L)
        assertEquals(duration, s.targetMs)
        assertEquals(3_000L, s.totalDeltaMs)
        assertEquals(JumpBoundary.END, s.boundary)
        assertEquals(1f, s.progress)
        controller.cancel()
    }

    @Test
    fun `unknown duration has no progress`() {
        val agg = JumpCapsuleAggregator()
        val s = agg.onStep(SeekStep(0L, 10_000L, 10_000L, durationMs = 0L), nowMs = 0L)
        assertNull(s.progress)
        assertNull(s.boundary)
    }

    @Test
    fun `time formats`() {
        assertEquals("0:00", PlayerTimeFormat.clock(0L))
        assertEquals("7:42", PlayerTimeFormat.clock(462_000L))
        assertEquals("1:02:03", PlayerTimeFormat.clock(3_723_000L))
        assertEquals("−4:18", PlayerTimeFormat.remaining(258_000L))
        assertEquals("+2:00", PlayerTimeFormat.jumpAmount(120_000L, 1))
        assertEquals("−59 s", PlayerTimeFormat.jumpAmount(-59_000L, -1))
    }

    @Test
    fun `end time is 24 h local time and wraps past midnight`() {
        val hour = 3_600_000L
        // 21:43:30 UTC + 4:18 Rest → 21:47
        assertEquals("21:47", PlayerTimeFormat.endTime(21 * hour + 43 * 60_000L + 30_000L, 258_000L, offsetMs = 0L))
        // 23:30 UTC + 1 h Offset + 45 min → 01:15
        assertEquals("01:15", PlayerTimeFormat.endTime(23 * hour + 30 * 60_000L, 45 * 60_000L, offsetMs = hour))
    }
}
