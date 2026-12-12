package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleLiftTest {
    @Test
    fun `full screen picture lifts the text to just above the timeline`() {
        // text bottom 540 - 43.2 = 496.8, limit 389
        assertEquals(107.8f, SubtitleLift.forControls(540f, 540f), 0.01f)
    }

    @Test
    fun `letterboxed picture lifts less`() {
        // picture 402 high, 69 from the top: text bottom 471 - 32.2 = 438.8
        assertEquals(49.8f, SubtitleLift.forControls(540f, 402f), 0.1f)
    }

    @Test
    fun `text that is already above the controls does not move`() {
        assertEquals(0f, SubtitleLift.forControls(540f, 280f), 0f)
    }

    @Test
    fun `unknown ids fall back to medium`() {
        assertEquals(SubtitleSize.MEDIUM, SubtitleSize.fromId(null))
        assertEquals(SubtitleSize.LARGE, SubtitleSize.fromId("large"))
    }
}
