package com.plexcinema.core.designsystem.navigation

import androidx.compose.ui.focus.FocusRequester
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Focus ring after closing the sidebar with BACK: the bridge must always know the card that has the focus. */
class ContextualMenuFocusBridgeTest {

    @Test
    fun `the focused card is remembered and a late blur of the previous card does not erase it`() {
        val bridge = ContextualMenuFocusBridge()
        val verity = FocusRequester()
        val gunsAkimbo = FocusRequester()

        bridge.onItemFocusChanged(verity, focused = true)
        assertSame(verity, bridge.focusedItemRequester)

        bridge.onItemFocusChanged(gunsAkimbo, focused = true)
        bridge.onItemFocusChanged(verity, focused = false)
        assertSame(gunsAkimbo, bridge.focusedItemRequester)
    }

    @Test
    fun `focus leaving the cards leaves no stale target`() {
        val bridge = ContextualMenuFocusBridge()
        val verity = FocusRequester()

        bridge.onItemFocusChanged(verity, focused = true)
        bridge.onItemFocusChanged(verity, focused = false)
        assertNull(bridge.focusedItemRequester)
    }
}
