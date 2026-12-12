package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsHierarchyTest {

    @Test
    fun `categories follow exact Apple-like order and have unique ids`() {
        val expectedOrder = listOf(
            SettingsCategory.PLAYER,
            SettingsCategory.AUDIO,
            SettingsCategory.CONNECTIONS,
            SettingsCategory.THEME,
            SettingsCategory.ABOUT
        )
        assertEquals(expectedOrder, SettingsCategory.entries)
        assertEquals(expectedOrder.size, SettingsCategory.entries.map { it.id }.toSet().size)
    }

    @Test
    fun `initial state starts on overview and delegates back to app policy`() {
        val state = SettingsNavigationState()
        assertTrue(state.isOnOverview)
        assertFalse(state.handlesBackInternally)
        assertNull(state.activeCategory)
        assertNull(state.activeSubmenu)
        assertNull(state.lastOpenedCategory)
        assertNull(state.lastOpenedSubmenu)
    }

    @Test
    fun `opening category enters subpage and records focus target`() {
        val opened = SettingsNavigationState().openCategory(SettingsCategory.CONNECTIONS)

        assertFalse(opened.isOnOverview)
        assertTrue(opened.handlesBackInternally)
        assertEquals(SettingsCategory.CONNECTIONS, opened.activeCategory)
        assertNull(opened.activeSubmenu)
        assertEquals(SettingsCategory.CONNECTIONS, opened.lastOpenedCategory)
    }

    @Test
    fun `opening submenu and pressing back restores parent category and submenu focus target`() {
        val inCategory = SettingsNavigationState().openCategory(SettingsCategory.AUDIO)
        val inSubmenu = inCategory.openSubmenu(SettingsSubmenu.AUDIO_LANGUAGE)

        assertEquals(SettingsCategory.AUDIO, inSubmenu.activeCategory)
        assertEquals(SettingsSubmenu.AUDIO_LANGUAGE, inSubmenu.activeSubmenu)
        assertEquals(SettingsSubmenu.AUDIO_LANGUAGE, inSubmenu.lastOpenedSubmenu)
        assertTrue(inSubmenu.handlesBackInternally)

        // First BACK: submenu -> parent category (preserves lastOpenedSubmenu for focus restore)
        val backToCategory = inSubmenu.navigateBack()
        assertEquals(SettingsCategory.AUDIO, backToCategory.activeCategory)
        assertNull(backToCategory.activeSubmenu)
        assertEquals(SettingsSubmenu.AUDIO_LANGUAGE, backToCategory.lastOpenedSubmenu)
        assertTrue(backToCategory.handlesBackInternally)

        // Second BACK: parent category -> overview (preserves lastOpenedCategory for focus restore)
        val backToOverview = backToCategory.navigateBack()
        assertTrue(backToOverview.isOnOverview)
        assertFalse(backToOverview.handlesBackInternally)
        assertNull(backToOverview.activeCategory)
        assertNull(backToOverview.activeSubmenu)
        assertEquals(SettingsCategory.AUDIO, backToOverview.lastOpenedCategory)
        assertNull(backToOverview.lastOpenedSubmenu)
    }

    @Test
    fun `all submenus map to their expected parent categories`() {
        assertEquals(SettingsCategory.PLAYER, SettingsSubmenu.VIDEO_QUALITY.parentCategory)
        assertEquals(SettingsCategory.AUDIO, SettingsSubmenu.AUDIO_LANGUAGE.parentCategory)
        assertEquals(SettingsCategory.CONNECTIONS, SettingsSubmenu.PLEX_CONNECTION.parentCategory)
        assertEquals(SettingsCategory.CONNECTIONS, SettingsSubmenu.SEERR_CONNECTION.parentCategory)
        assertEquals(SettingsCategory.CONNECTIONS, SettingsSubmenu.LIBRARIES.parentCategory)
        assertEquals(SettingsCategory.ABOUT, SettingsSubmenu.APP_LANGUAGE.parentCategory)
    }

    @Test
    fun `resetToOverview clears active and last category and submenu for fresh settings entry`() {
        val deep = SettingsNavigationState().openSubmenu(SettingsSubmenu.VIDEO_QUALITY)
        val reset = deep.resetToOverview()

        assertTrue(reset.isOnOverview)
        assertNull(reset.activeCategory)
        assertNull(reset.activeSubmenu)
        assertNull(reset.lastOpenedCategory)
        assertNull(reset.lastOpenedSubmenu)
    }
}
