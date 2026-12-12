package com.plexcinema.playback

import com.plexcinema.domain.model.NextEpisodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextEpisodeCountdownStateMachineTest {

    private fun sampleNext(rk: String = "ep-2"): NextEpisodeInfo = NextEpisodeInfo(
        ratingKey = rk,
        seriesRatingKey = "show-1",
        seriesTitle = "Test Series",
        seasonNumber = 1,
        episodeNumber = 2,
        episodeTitle = "Episode 2"
    )

    @Test
    fun `3-second default countdown emits exactly one trigger at zero`() {
        val sm = NextEpisodeCountdownStateMachine()
        sm.resetForEpisode("ep-1")

        val initial = sm.onPlaybackEnded("ep-1", sampleNext(), autoPlayEnabled = true, countdownSeconds = 3)
        val visible = initial as NextEpisodeCountdownState.Visible
        assertEquals(3, visible.remainingSeconds)
        assertTrue(visible.isCountdownActive)

        val (s2, t2) = sm.tickSecond("ep-1")
        assertEquals(2, (s2 as NextEpisodeCountdownState.Visible).remainingSeconds)
        assertNull(t2)

        val (s1, t1) = sm.tickSecond("ep-1")
        assertEquals(1, (s1 as NextEpisodeCountdownState.Visible).remainingSeconds)
        assertNull(t1)

        val (s0, t0) = sm.tickSecond("ep-1")
        assertEquals(0, (s0 as NextEpisodeCountdownState.Visible).remainingSeconds)
        assertTrue(s0.hasTriggered)
        assertEquals("ep-2", t0?.ratingKey)

        // Subsequent ticks do NOT emit again
        val (_, extra) = sm.tickSecond("ep-1")
        assertNull(extra)
    }

    @Test
    fun `clamps countdown bounds 1 to 10 seconds`() {
        val sm = NextEpisodeCountdownStateMachine()
        sm.resetForEpisode("ep-1")
        val low = sm.onPlaybackEnded("ep-1", sampleNext(), autoPlayEnabled = true, countdownSeconds = 0)
                as NextEpisodeCountdownState.Visible
        assertEquals(1, low.totalSeconds)
        assertEquals(1, low.remainingSeconds)

        sm.resetForEpisode("ep-2")
        val high = sm.onPlaybackEnded("ep-2", sampleNext("ep-3"), autoPlayEnabled = true, countdownSeconds = 99)
                as NextEpisodeCountdownState.Visible
        assertEquals(10, high.totalSeconds)
        assertEquals(10, high.remainingSeconds)
    }

    @Test
    fun `autoPlay disabled shows screen without countdown or trigger`() {
        val sm = NextEpisodeCountdownStateMachine()
        sm.resetForEpisode("ep-1")

        val state = sm.onPlaybackEnded("ep-1", sampleNext(), autoPlayEnabled = false, countdownSeconds = 5)
                as NextEpisodeCountdownState.Visible
        assertFalse(state.autoPlayEnabled)
        assertFalse(state.isCountdownActive)
        assertTrue(state.isCancelled)
        assertEquals(0, state.remainingSeconds)

        val (_, triggered) = sm.tickSecond("ep-1")
        assertNull(triggered)
    }

    @Test
    fun `manual immediate start emits once and blocks countdown trigger`() {
        val sm = NextEpisodeCountdownStateMachine()
        sm.resetForEpisode("ep-1")
        sm.onPlaybackEnded("ep-1", sampleNext(), autoPlayEnabled = true, countdownSeconds = 3)

        val immediate = sm.triggerImmediateStart("ep-1")
        assertNotNull(immediate)
        assertEquals("ep-2", immediate?.ratingKey)

        assertNull(sm.triggerImmediateStart("ep-1"))
        val (_, tickAfter) = sm.tickSecond("ep-1")
        assertNull(tickAfter)
    }

    @Test
    fun `cancellation stops countdown and keeps end screen visible`() {
        val sm = NextEpisodeCountdownStateMachine()
        sm.resetForEpisode("ep-1")
        sm.onPlaybackEnded("ep-1", sampleNext(), autoPlayEnabled = true, countdownSeconds = 3)

        val cancelled = sm.cancelCountdown("ep-1") as NextEpisodeCountdownState.Visible
        assertTrue(cancelled.isCancelled)
        assertFalse(cancelled.isCountdownActive)
        assertEquals(0, cancelled.remainingSeconds)

        val (_, tickAfter) = sm.tickSecond("ep-1")
        assertNull(tickAfter)

        // Manual immediate start still works even after cancelling countdown
        assertEquals("ep-2", sm.triggerImmediateStart("ep-1")?.ratingKey)
    }

    @Test
    fun `duplicate STATE_ENDED events are idempotent`() {
        val sm = NextEpisodeCountdownStateMachine()
        sm.resetForEpisode("ep-1")
        sm.onPlaybackEnded("ep-1", sampleNext(), autoPlayEnabled = true, countdownSeconds = 3)
        sm.tickSecond("ep-1") // remaining = 2

        val secondEnded = sm.onPlaybackEnded("ep-1", sampleNext(), autoPlayEnabled = true, countdownSeconds = 3)
                as NextEpisodeCountdownState.Visible
        assertEquals(2, secondEnded.remainingSeconds)
    }

    @Test
    fun `replayFromStart resets end state and allows future completion`() {
        val sm = NextEpisodeCountdownStateMachine()
        sm.resetForEpisode("ep-1")
        sm.onPlaybackEnded("ep-1", sampleNext(), autoPlayEnabled = true, countdownSeconds = 3)

        val reset = sm.onReplayFromStart("ep-1")
        assertEquals(NextEpisodeCountdownState.Hidden, reset)

        val reEnded = sm.onPlaybackEnded("ep-1", sampleNext(), autoPlayEnabled = true, countdownSeconds = 3)
        assertTrue(reEnded is NextEpisodeCountdownState.Visible)
    }

    @Test
    fun `stale ratingKey callbacks and post-exit ticks are ignored`() {
        val sm = NextEpisodeCountdownStateMachine()
        sm.resetForEpisode("ep-1")
        sm.onPlaybackEnded("ep-1", sampleNext("ep-2"), autoPlayEnabled = true, countdownSeconds = 3)

        // Transition to ep-2
        sm.resetForEpisode("ep-2")
        val (_, staleTick) = sm.tickSecond("ep-1")
        assertNull(staleTick)
        assertEquals(NextEpisodeCountdownState.Hidden, sm.currentState)

        // Lifecycle stop/exit clears state
        sm.onPlaybackEnded("ep-2", sampleNext("ep-3"), autoPlayEnabled = true, countdownSeconds = 1)
        sm.clearOnLifecycleStopOrExit()
        val (_, postExitTick) = sm.tickSecond("ep-2")
        assertNull(postExitTick)
    }
}
