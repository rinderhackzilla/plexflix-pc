package com.plexcinema.playback

import com.plexcinema.domain.model.PlexMarkerType
import com.plexcinema.domain.model.PlexMediaMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackSkipStateMachineTest {

    private val intro = PlexMediaMarker(
        id = "1",
        type = PlexMarkerType.INTRO,
        startTimeOffsetMs = 990L,
        endTimeOffsetMs = 23_364L
    )

    private val credits = PlexMediaMarker(
        id = "1",
        type = PlexMarkerType.CREDITS,
        startTimeOffsetMs = 3_488_012L,
        endTimeOffsetMs = 3_577_792L,
        isFinal = true
    )

    @Test
    fun `auto skip jumps once only when switched on and playing`() {
        val machine = PlaybackSkipStateMachine()
        val duration = 3_577_792L
        machine.reset("181892", duration, listOf(intro, credits))

        // Off (default) or paused or scrubbing: the button stays, nothing jumps.
        assertNull(machine.autoSkip(5_000L, isScrubbing = false, isPlaying = true, enabled = false))
        assertNull(machine.autoSkip(5_000L, isScrubbing = false, isPlaying = false, enabled = true))
        assertNull(machine.autoSkip(5_000L, isScrubbing = true, isPlaying = true, enabled = true))
        assertEquals(SkipMarkerActionType.INTRO, machine.activeActionAt(5_000L, isScrubbing = false)?.type)

        // On and playing: intro end, once. Seeking back into the intro plays it normally.
        assertEquals(23_364L, machine.autoSkip(5_000L, isScrubbing = false, isPlaying = true, enabled = true))
        assertNull(machine.autoSkip(6_000L, isScrubbing = false, isPlaying = true, enabled = true))

        // Outside a marker nothing happens; the credits marker is skipped to its end.
        assertNull(machine.autoSkip(1_000_000L, isScrubbing = false, isPlaying = true, enabled = true))
        assertEquals(3_577_792L, machine.autoSkip(3_500_000L, isScrubbing = false, isPlaying = true, enabled = true))
    }

    @Test
    fun `handles intro and credits independently even with identical PMS marker IDs`() {
        val machine = PlaybackSkipStateMachine()
        val duration = 3_577_792L
        assertNull(machine.reset("181892", duration, listOf(intro, credits)))

        assertNull(machine.activeActionAt(989L, isScrubbing = false))
        val introAction = machine.activeActionAt(990L, isScrubbing = false)
        assertEquals(SkipMarkerActionType.INTRO, introAction?.type)
        assertEquals("Intro überspringen", introAction?.label)
        assertEquals(23_364L, introAction?.targetMs)

        // Skip intro -> credits still appears later despite identical id="1"
        assertEquals(23_364L, machine.skipActive(1_500L, isScrubbing = false))
        assertNull(machine.activeActionAt(1_500L, isScrubbing = false))

        assertNull(machine.activeActionAt(3_488_011L, isScrubbing = false))
        val creditsAction = machine.activeActionAt(3_488_012L, isScrubbing = false)
        assertEquals(SkipMarkerActionType.CREDITS, creditsAction?.type)
        assertEquals("Abspann überspringen", creditsAction?.label)
        assertEquals(3_577_792L, creditsAction?.targetMs)

        // Credits skip target matches episode duration; skipping clears active action
        assertEquals(3_577_792L, machine.skipActive(3_490_000L, isScrubbing = false))
        assertNull(machine.activeActionAt(3_490_000L, isScrubbing = false))
    }

    @Test
    fun `dismisses intro or credits without affecting the other and without reappearing`() {
        val machine = PlaybackSkipStateMachine()
        machine.reset("181892", 3_577_792L, listOf(intro, credits))

        assertNull(machine.dismissActive(1_000L, isScrubbing = false))
        assertNull(machine.activeActionAt(5_000L, isScrubbing = false))

        // Credits still activates later
        val creditsAction = machine.activeActionAt(3_500_000L, isScrubbing = false)
        assertEquals(SkipMarkerActionType.CREDITS, creditsAction?.type)
        assertNull(machine.dismissActive(3_500_000L, isScrubbing = false))
        assertNull(machine.activeActionAt(3_520_000L, isScrubbing = false))
    }

    @Test
    fun `ignores invalid or out-of-range markers and suppresses during scrubbing`() {
        val machine = PlaybackSkipStateMachine()
        val invalid = listOf(
            PlexMediaMarker("a", PlexMarkerType.CREDITS, -10L, 5_000L),
            PlexMediaMarker("b", PlexMarkerType.CREDITS, 10_000L, 10_000L),
            PlexMediaMarker("c", PlexMarkerType.CREDITS, 50_000L, 60_000L),
            PlexMediaMarker("d", PlexMarkerType.UNKNOWN, 0L, 10_000L)
        )
        assertNull(machine.reset("ep1", 30_000L, invalid))
        assertNull(machine.activeActionAt(5_000L, isScrubbing = false))

        machine.reset("ep2", 30_000L, listOf(intro))
        assertNull(machine.activeActionAt(1_500L, isScrubbing = true))
        assertEquals(SkipMarkerActionType.INTRO, machine.activeActionAt(1_500L, isScrubbing = false)?.type)
    }

    @Test
    fun `resolves overlapping intro and credits deterministically to single action`() {
        val machine = PlaybackSkipStateMachine()
        val overlapIntro = PlexMediaMarker("1", PlexMarkerType.INTRO, 1_000L, 20_000L)
        val overlapCredits = PlexMediaMarker("1", PlexMarkerType.CREDITS, 15_000L, 30_000L)
        machine.reset("ep-overlap", 30_000L, listOf(overlapIntro, overlapCredits))

        assertEquals(SkipMarkerActionType.INTRO, machine.activeActionAt(5_000L, isScrubbing = false)?.type)
        // Inside overlap (15s..20s), prefers the more recently started interval (CREDITS)
        assertEquals(SkipMarkerActionType.CREDITS, machine.activeActionAt(16_000L, isScrubbing = false)?.type)
    }

    @Test
    fun `episode transition clears previous skip and dismiss state`() {
        val machine = PlaybackSkipStateMachine()
        machine.reset("ep-1", 3_577_792L, listOf(intro, credits))
        machine.skipActive(1_500L, isScrubbing = false)
        machine.dismissActive(3_500_000L, isScrubbing = false)

        // Reloading same episode retains terminal state
        machine.reset("ep-1", 3_577_792L, listOf(intro, credits))
        assertNull(machine.activeActionAt(1_500L, isScrubbing = false))
        assertNull(machine.activeActionAt(3_500_000L, isScrubbing = false))

        // Switching to a new episode clears terminal state
        machine.reset("ep-2", 3_577_792L, listOf(intro, credits))
        assertEquals(SkipMarkerActionType.INTRO, machine.activeActionAt(1_500L, isScrubbing = false)?.type)
        assertEquals(SkipMarkerActionType.CREDITS, machine.activeActionAt(3_500_000L, isScrubbing = false)?.type)
    }
}
