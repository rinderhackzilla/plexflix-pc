package com.plexcinema.domain.model

/**
 * Ergebnis der Bestätigungstasten-Prüfung im geöffneten Kontextmenü (UX-009.1).
 */
enum class DialogConfirmKeyEffect {
    /** Ereignis konsumieren; keine Menüaktion ausführen. */
    CONSUME_ONLY,
    /** Ereignis an den fokussierten Menüeintrag durchreichen. */
    ALLOW_TO_ITEM
}

/**
 * KeyUp-gebundener Release Guard für das Kontextmenü (UX-009.1).
 *
 * Verhindert, dass ein noch gehaltener OK/CENTER-Long-Press, der das Kontextmenü geöffnet hat,
 * über nachfolgende KeyDown-Repeats oder das abschließende KeyUp versehentlich eine Menüaktion
 * (insbesondere die automatisch fokussierte erste Aktion) auslöst.
 *
 * - Keine pauschale Zeitverzögerung: Freigabe erfolgt strikt durch das tatsächliche KeyUp.
 * - Sichere Wiederherstellung bei verlorenem KeyUp (z. B. Fokus-/Lifecycle-Wechsel):
 *   Ein neuer physischer Tastendruck beginnt zwingend mit `KeyDown(repeatCount == 0)` und
 *   entsperrt sauber, während gehaltene Tasten ausschließlich `repeatCount > 0` liefern.
 * - Gilt global für alle fünf Menüaktionen gleichermaßen.
 */
class ContextualMenuReleaseGuard {

    var awaitingInitialRelease: Boolean = false
        private set

    var activeDialogConfirmPress: Boolean = false
        private set

    val isConfirmBlocked: Boolean
        get() = awaitingInitialRelease

    fun onMenuOpened(openedFromHeldConfirmKey: Boolean) {
        awaitingInitialRelease = openedFromHeldConfirmKey
        activeDialogConfirmPress = false
    }

    /**
     * Wird aufgerufen, falls das ursprüngliche KeyUp noch am auslösenden Karten-Handler ankam,
     * bevor der Fokus auf den Dialog überging.
     */
    fun onTriggerKeyReleasedExternally() {
        if (awaitingInitialRelease) {
            awaitingInitialRelease = false
        }
    }

    fun onDialogConfirmKeyDown(repeatCount: Int): DialogConfirmKeyEffect {
        if (awaitingInitialRelease) {
            if (repeatCount > 0) {
                return DialogConfirmKeyEffect.CONSUME_ONLY
            }
            // Ein neuer KeyDown mit repeatCount == 0 kann physisch nur nach einem Loslassen entstehen
            // (sichere Wiederherstellung, falls das ursprüngliche KeyUp im Fokuswechsel verloren ging).
            awaitingInitialRelease = false
            activeDialogConfirmPress = true
            return DialogConfirmKeyEffect.ALLOW_TO_ITEM
        }
        return if (repeatCount == 0) {
            activeDialogConfirmPress = true
            DialogConfirmKeyEffect.ALLOW_TO_ITEM
        } else {
            DialogConfirmKeyEffect.CONSUME_ONLY
        }
    }

    fun onDialogConfirmKeyUp(): DialogConfirmKeyEffect {
        if (awaitingInitialRelease) {
            awaitingInitialRelease = false
            activeDialogConfirmPress = false
            return DialogConfirmKeyEffect.CONSUME_ONLY
        }
        if (activeDialogConfirmPress) {
            activeDialogConfirmPress = false
            return DialogConfirmKeyEffect.ALLOW_TO_ITEM
        }
        return DialogConfirmKeyEffect.CONSUME_ONLY
    }

    fun canExecuteAction(): Boolean = !awaitingInitialRelease

    fun reset() {
        awaitingInitialRelease = false
        activeDialogConfirmPress = false
    }
}
