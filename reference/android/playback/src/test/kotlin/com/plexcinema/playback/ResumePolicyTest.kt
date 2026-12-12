package com.plexcinema.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumePolicyTest {

    @Test
    fun `starts at 0 for unwatched or tiny offsets below 5 seconds`() {
        assertEquals(0L, ResumePolicy.resolveStartPositionMs(durationMs = 5_400_000L, viewOffsetMs = 0L))
        assertEquals(0L, ResumePolicy.resolveStartPositionMs(durationMs = 5_400_000L, viewOffsetMs = 3_200L))
    }

    @Test
    fun `resumes at Plex viewOffset for partially watched titles`() {
        val duration = 5_400_000L // 90 min
        val offset = 2_100_000L   // 35 min
        assertEquals(offset, ResumePolicy.resolveStartPositionMs(duration, offset))
    }

    @Test
    fun `restarts at 0 when title is at or above 90 percent completion`() {
        val duration = 5_400_000L
        val offset92Pct = 4_968_000L
        assertEquals(0L, ResumePolicy.resolveStartPositionMs(duration, offset92Pct))
    }

    @Test
    fun `restarts at 0 when remaining time is within last 60 seconds of a feature`() {
        val duration = 7_200_000L // 120 min
        val offsetLast45s = duration - 45_000L
        assertEquals(0L, ResumePolicy.resolveStartPositionMs(duration, offsetLast45s))
    }

    @Test
    fun `marks watched on playback end or at 90 percent threshold`() {
        assertTrue(ResumePolicy.shouldMarkWatched(positionMs = 100L, durationMs = 5_400_000L, playbackEnded = true))
        assertTrue(ResumePolicy.shouldMarkWatched(positionMs = 4_900_000L, durationMs = 5_400_000L, playbackEnded = false))
        assertFalse(ResumePolicy.shouldMarkWatched(positionMs = 2_400_000L, durationMs = 5_400_000L, playbackEnded = false))
    }

    // M5 AP-P: „Von Anfang“ (fromStart)

    @Test
    fun `fromStart false keeps resuming a started title at its Plex viewOffset`() {
        val duration = 5_400_000L
        val offset = 2_100_000L
        assertEquals(offset, ResumePolicy.resolveStartPositionMs(duration, offset, fromStart = false))
        assertEquals(
            ResumePolicy.resolveStartPositionMs(duration, offset),
            ResumePolicy.resolveStartPositionMs(duration, offset, fromStart = false)
        )
    }

    @Test
    fun `fromStart true starts a started title at 0 regardless of viewOffset`() {
        assertEquals(0L, ResumePolicy.resolveStartPositionMs(5_400_000L, 2_100_000L, fromStart = true))
        assertEquals(0L, ResumePolicy.resolveStartPositionMs(durationMs = 0L, viewOffsetMs = 2_100_000L, fromStart = true))
    }

    @Test
    fun `unwatched titles start at 0 with and without fromStart`() {
        assertEquals(0L, ResumePolicy.resolveStartPositionMs(5_400_000L, 0L, fromStart = false))
        assertEquals(0L, ResumePolicy.resolveStartPositionMs(5_400_000L, 0L, fromStart = true))
    }
}
