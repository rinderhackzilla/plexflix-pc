package com.plexcinema.domain.model

import com.plexcinema.domain.usecase.ContextualMediaAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextualMenuReleaseGuardTest {

    @Test
    fun `critical regression - menu opens during held OK press and remaining repeats plus KeyUp trigger zero actions`() {
        val cardSm = TvLongPressStateMachine()
        val guard = ContextualMenuReleaseGuard()
        var menuOpened = false
        val executedActions = mutableListOf<ContextualMediaAction>()

        // 1. User holds OK on card
        assertEquals(TvLongPressEventEffect.START_TIMER, cardSm.onConfirmKeyDown(repeatCount = 0))
        // 2. Long-press timer fires -> menu opens while OK is still held
        assertTrue(cardSm.onTimerElapsed())
        menuOpened = true
        guard.onMenuOpened(openedFromHeldConfirmKey = true)
        assertTrue(guard.isConfirmBlocked)

        // 3. Focus moved to first menu item; hardware repeats of the SAME held OK press arrive at dialog
        for (repeat in 1..25) {
            assertEquals(DialogConfirmKeyEffect.CONSUME_ONLY, guard.onDialogConfirmKeyDown(repeatCount = repeat))
            assertFalse(guard.canExecuteAction())
        }
        assertTrue(menuOpened)
        assertTrue(executedActions.isEmpty())

        // 4. User finally releases OK -> KeyUp arrives at dialog, unlocks guard, but MUST NOT trigger action
        assertEquals(DialogConfirmKeyEffect.CONSUME_ONLY, guard.onDialogConfirmKeyUp())
        assertFalse(guard.isConfirmBlocked)
        assertTrue(guard.canExecuteAction())
        assertTrue(executedActions.isEmpty())

        // 5. Separate new short OK press executes the focused action
        assertEquals(DialogConfirmKeyEffect.ALLOW_TO_ITEM, guard.onDialogConfirmKeyDown(repeatCount = 0))
        assertEquals(DialogConfirmKeyEffect.ALLOW_TO_ITEM, guard.onDialogConfirmKeyUp())
        if (guard.canExecuteAction()) {
            executedActions += ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING
        }
        assertEquals(listOf(ContextualMediaAction.REMOVE_FROM_CONTINUE_WATCHING), executedActions)
    }

    @Test
    fun `guard blocks all five contextual actions until initial key is released`() {
        val guard = ContextualMenuReleaseGuard()
        guard.onMenuOpened(openedFromHeldConfirmKey = true)

        ContextualMediaAction.entries.forEach { _ ->
            assertFalse(guard.canExecuteAction())
            assertEquals(DialogConfirmKeyEffect.CONSUME_ONLY, guard.onDialogConfirmKeyDown(repeatCount = 1))
        }

        // Release unlocks all actions
        assertEquals(DialogConfirmKeyEffect.CONSUME_ONLY, guard.onDialogConfirmKeyUp())
        ContextualMediaAction.entries.forEach { _ ->
            assertTrue(guard.canExecuteAction())
        }
    }

    @Test
    fun `BACK before KeyUp resets guard cleanly and triggers no action`() {
        val guard = ContextualMenuReleaseGuard()
        guard.onMenuOpened(openedFromHeldConfirmKey = true)
        assertTrue(guard.isConfirmBlocked)

        // User presses BACK before releasing OK -> dialog dismisses and resets guard
        guard.reset()
        assertFalse(guard.isConfirmBlocked)
        assertFalse(guard.activeDialogConfirmPress)

        // Stray KeyUp after reset cannot execute any action
        assertEquals(DialogConfirmKeyEffect.CONSUME_ONLY, guard.onDialogConfirmKeyUp())
    }

    @Test
    fun `external KeyUp received by card before dialog focus safely unlocks guard`() {
        val guard = ContextualMenuReleaseGuard()
        guard.onMenuOpened(openedFromHeldConfirmKey = true)
        assertTrue(guard.isConfirmBlocked)

        // Card received KeyUp before focus transitioned to dialog
        guard.onTriggerKeyReleasedExternally()
        assertFalse(guard.isConfirmBlocked)

        // Next fresh OK press inside dialog works immediately
        assertEquals(DialogConfirmKeyEffect.ALLOW_TO_ITEM, guard.onDialogConfirmKeyDown(repeatCount = 0))
        assertEquals(DialogConfirmKeyEffect.ALLOW_TO_ITEM, guard.onDialogConfirmKeyUp())
    }

    @Test
    fun `missed KeyUp during focus or lifecycle change recovers safely on next fresh KeyDown repeatCount 0`() {
        val guard = ContextualMenuReleaseGuard()
        guard.onMenuOpened(openedFromHeldConfirmKey = true)

        // KeyUp was lost during focus transition; user later initiates a brand new OK press (repeatCount == 0)
        assertEquals(DialogConfirmKeyEffect.ALLOW_TO_ITEM, guard.onDialogConfirmKeyDown(repeatCount = 0))
        assertFalse(guard.isConfirmBlocked)
        assertEquals(DialogConfirmKeyEffect.ALLOW_TO_ITEM, guard.onDialogConfirmKeyUp())
    }

    @Test
    fun `focus loss during card long press leaves no stale state and short OK still works`() {
        val cardSm = TvLongPressStateMachine()
        assertEquals(TvLongPressEventEffect.START_TIMER, cardSm.onConfirmKeyDown(repeatCount = 0))
        assertTrue(cardSm.onFocusLost())
        assertFalse(cardSm.isPressActive)
        assertFalse(cardSm.onTimerElapsed())

        // Subsequent short OK press triggers normal card click
        assertEquals(TvLongPressEventEffect.START_TIMER, cardSm.onConfirmKeyDown(repeatCount = 0))
        assertEquals(TvLongPressEventEffect.TRIGGER_SHORT_CLICK, cardSm.onConfirmKeyUp())
    }

    @Test
    fun `dpad navigation inside open menu does not affect guard or trigger actions`() {
        val guard = ContextualMenuReleaseGuard()
        guard.onMenuOpened(openedFromHeldConfirmKey = true)

        // Menu remains blocked for held repeats even if user navigates, until KeyUp arrives
        assertEquals(DialogConfirmKeyEffect.CONSUME_ONLY, guard.onDialogConfirmKeyDown(repeatCount = 1))
        assertEquals(DialogConfirmKeyEffect.CONSUME_ONLY, guard.onDialogConfirmKeyUp())
        assertFalse(guard.isConfirmBlocked)

        // After navigating to another item (e.g. GO_TO_SEASON), a fresh OK press succeeds
        assertEquals(DialogConfirmKeyEffect.ALLOW_TO_ITEM, guard.onDialogConfirmKeyDown(repeatCount = 0))
        assertEquals(DialogConfirmKeyEffect.ALLOW_TO_ITEM, guard.onDialogConfirmKeyUp())
    }
}
