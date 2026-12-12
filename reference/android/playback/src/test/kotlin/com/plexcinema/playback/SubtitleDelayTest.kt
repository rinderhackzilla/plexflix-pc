package com.plexcinema.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleDelayTest {
    @Test
    fun stepsBothWaysAndStopsAtTheLimit() {
        assertEquals(250L, SubtitleDelay.step(0L, 1))
        assertEquals(-250L, SubtitleDelay.step(0L, -1))
        assertEquals(SubtitleDelay.MAX_MS, SubtitleDelay.step(SubtitleDelay.MAX_MS, 1))
        assertEquals(-SubtitleDelay.MAX_MS, SubtitleDelay.step(-SubtitleDelay.MAX_MS, -1))
    }
}
