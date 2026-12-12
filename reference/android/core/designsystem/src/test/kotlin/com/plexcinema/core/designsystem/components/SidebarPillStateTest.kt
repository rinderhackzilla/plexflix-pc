package com.plexcinema.core.designsystem.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sliding focus pill of the sidebar: one pill follows the focused item. */
class SidebarPillStateTest {

    @Test
    fun `focus moves the pill to the item`() {
        val pill = SidebarPillState()
        pill.focus("Startseite", 0f)
        pill.focus("Entdecken", 42f)
        assertTrue(pill.visible)
        assertEquals(42f, pill.targetY)
    }

    @Test
    fun `release of the previous item after the next took focus keeps the pill`() {
        val pill = SidebarPillState()
        pill.focus("Startseite", 0f)
        pill.focus("Entdecken", 42f)
        pill.release("Startseite")
        assertTrue(pill.visible)
        assertEquals("Entdecken", pill.owner)
    }

    @Test
    fun `focus leaving the list hides the pill`() {
        val pill = SidebarPillState()
        pill.focus("Suche", 84f)
        pill.release("Suche")
        assertFalse(pill.visible)
    }
}
