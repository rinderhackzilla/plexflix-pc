package com.plexcinema.playback

import com.plexcinema.domain.model.PlexMarkerType
import com.plexcinema.domain.model.PlexMediaMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SkipIntroStateMachineTest {
    private val intro = PlexMediaMarker("duplicate", PlexMarkerType.INTRO, 990, 23_364)

    @Test fun `valid intro follows deterministic position states`() {
        val machine = SkipIntroStateMachine()
        assertEquals(SkipIntroState.BEFORE_INTRO, machine.reset("181892", 3_577_792, listOf(intro)))
        assertEquals(SkipIntroState.BEFORE_INTRO, machine.stateAt(989, false))
        assertEquals(SkipIntroState.IN_INTRO, machine.stateAt(990, false))
        assertEquals(SkipIntroState.COMPLETED, machine.stateAt(23_364, false))
    }

    @Test fun `skip and dismiss are terminal for playback pass`() {
        val skipped = SkipIntroStateMachine().apply { reset("a", 30_000, listOf(intro)) }
        assertEquals(23_364L, skipped.skipTargetMs())
        assertEquals(SkipIntroState.SKIPPED, skipped.stateAt(1_000, false))
        val dismissed = SkipIntroStateMachine().apply { reset("a", 30_000, listOf(intro)); dismiss() }
        assertEquals(SkipIntroState.DISMISSED, dismissed.stateAt(1_000, false))
    }

    @Test fun `invalid unknown and clamped markers never activate`() {
        val machine = SkipIntroStateMachine()
        assertEquals(SkipIntroState.UNAVAILABLE, machine.reset("a", 1_000, listOf(
            PlexMediaMarker("x", PlexMarkerType.UNKNOWN, 0, 100),
            PlexMediaMarker("x", PlexMarkerType.INTRO, -1, 100),
            PlexMediaMarker("x", PlexMarkerType.INTRO, 1_000, 2_000)
        )))
        assertNull(machine.skipTargetMs())
    }

    @Test fun `scrubbing suppresses in intro action and reset prevents stale episode marker`() {
        val machine = SkipIntroStateMachine()
        machine.reset("a", 30_000, listOf(intro))
        assertEquals(SkipIntroState.UNAVAILABLE, machine.stateAt(1_000, true))
        assertEquals(SkipIntroState.UNAVAILABLE, machine.reset("b", 30_000, emptyList()))
    }

    @Test fun `same episode reload preserves a dismissed action while a new episode resets it`() {
        val machine = SkipIntroStateMachine()
        machine.reset("a", 30_000, listOf(intro))
        machine.dismiss()
        assertEquals(SkipIntroState.DISMISSED, machine.reset("a", 30_000, listOf(intro)))
        assertEquals(SkipIntroState.BEFORE_INTRO, machine.reset("b", 30_000, listOf(intro)))
    }
}
