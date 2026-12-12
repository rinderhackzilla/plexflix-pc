package com.plexcinema.debug.chromatic

/**
 * Feasibility model for the M8 fallback rule: the mode is decided once while the panel is still
 * hidden and never changes until the panel is closed. Main thread only.
 */
internal class OverlayBlurDecision(private val onDecided: (Mode, String) -> Unit) {
    enum class Mode { PENDING, BLUR, TINTED }

    var mode = Mode.PENDING
        private set
    var ignoredLateEvents = 0
        private set

    fun firstBlurFrame() = decide(Mode.BLUR, "first-frame")
    fun deadlineExpired() = decide(Mode.TINTED, "deadline")
    fun unavailable(reason: String) = decide(Mode.TINTED, reason)

    private fun decide(next: Mode, reason: String) {
        if (mode != Mode.PENDING) {
            if (mode != next) ignoredLateEvents++
            return
        }
        mode = next
        onDecided(next, reason)
    }
}
