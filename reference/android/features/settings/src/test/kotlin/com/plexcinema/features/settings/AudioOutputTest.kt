package com.plexcinema.features.settings

import org.junit.Assert.assertTrue
import org.junit.Test

class AudioOutputTest {
    @Test
    fun namesTheRoutedOutput() {
        // 31 = Echo speakers on Fire OS, 9 = HDMI, 18 = E-AC-3 JOC (Atmos), 8 = Bluetooth A2DP
        assertTrue(audioOutputLabel(31, "AFTKRT", IntArray(0)).contains("Echo"))
        assertTrue(audioOutputLabel(9, "AFTKRT", intArrayOf(2, 5, 6, 18)).endsWith("Dolby Atmos"))
        assertTrue(audioOutputLabel(9, "AFTKRT", intArrayOf(2)).endsWith("Stereo"))
        assertTrue(audioOutputLabel(8, "Kopfhörer", IntArray(0)) == "Bluetooth · Kopfhörer")
    }
}
