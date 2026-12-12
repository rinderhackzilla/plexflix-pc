package com.plexcinema.domain.model

/**
 * Ergebnis einer Tasteneingabe im TV-Long-Press-Zustandsautomaten (UX-009).
 */
enum class TvLongPressEventEffect {
    /** Ereignis nicht konsumieren (normale D-Pad-Navigation / BACK läuft weiter). */
    PASS_THROUGH,
    /** Ereignis konsumieren, Timer für Long-Press starten. */
    START_TIMER,
    /** Ereignis konsumieren (z. B. KeyDown-Repeat oder KeyUp nach ausgelöstem Long-Press). */
    CONSUME_ONLY,
    /** Timer abbrechen und regulären kurzen Klick auslösen. */
    TRIGGER_SHORT_CLICK,
    /** Timer abbrechen und sofort Long-Press auslösen (z. B. natives Long-Press-Flag). */
    TRIGGER_LONG_PRESS,
    /** Laufenden Timer abbrechen, Ereignis aber weiterreichen (D-Pad-Richtung / BACK). */
    CANCEL_AND_PASS_THROUGH
}

/**
 * Reine, deterministische Zustandsmaschine für OK/CENTER-Long-Press auf TV-Fernbedienungen.
 *
 * Garantien:
 * - Kurzer OK-Druck (KeyDown + KeyUp vor Timeout) → genau ein [TvLongPressEventEffect.TRIGGER_SHORT_CLICK].
 * - Gehaltener OK-Druck (Timeout oder natives Long-Press) → genau ein Long-Press; anschließendes KeyUp
 *   und weitere KeyDown-Repeats lösen KEINEN zweiten Klick aus.
 * - D-Pad-Richtungswechsel, BACK oder Fokusverlust brechen einen noch nicht ausgelösten Timer sofort ab.
 */
class TvLongPressStateMachine {

    var isPressActive: Boolean = false
        private set

    var longPressFired: Boolean = false
        private set

    fun onConfirmKeyDown(repeatCount: Int, isNativeLongPress: Boolean = false): TvLongPressEventEffect {
        if (repeatCount == 0 && !isPressActive) {
            isPressActive = true
            longPressFired = false
            return TvLongPressEventEffect.START_TIMER
        }
        if (isPressActive && !longPressFired && isNativeLongPress) {
            longPressFired = true
            return TvLongPressEventEffect.TRIGGER_LONG_PRESS
        }
        return if (isPressActive) TvLongPressEventEffect.CONSUME_ONLY else TvLongPressEventEffect.PASS_THROUGH
    }

    fun onTimerElapsed(): Boolean {
        if (!isPressActive || longPressFired) return false
        longPressFired = true
        return true
    }

    fun onConfirmKeyUp(): TvLongPressEventEffect {
        if (!isPressActive) return TvLongPressEventEffect.PASS_THROUGH
        val wasLongPress = longPressFired
        isPressActive = false
        longPressFired = false
        return if (wasLongPress) {
            TvLongPressEventEffect.CONSUME_ONLY
        } else {
            TvLongPressEventEffect.TRIGGER_SHORT_CLICK
        }
    }

    fun onDirectionalOrBackKeyDown(): TvLongPressEventEffect {
        if (isPressActive) {
            isPressActive = false
            longPressFired = false
            return TvLongPressEventEffect.CANCEL_AND_PASS_THROUGH
        }
        return TvLongPressEventEffect.PASS_THROUGH
    }

    fun onFocusLost(): Boolean {
        val hadActive = isPressActive
        isPressActive = false
        longPressFired = false
        return hadActive
    }

    companion object {
        const val DEFAULT_LONG_PRESS_TIMEOUT_MS: Long = 500L
    }
}
