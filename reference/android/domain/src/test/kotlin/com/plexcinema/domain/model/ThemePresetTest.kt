package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemePresetTest {

    @Test
    fun `unknown or null preset id falls back to Velvet Gallery`() {
        assertEquals(AppThemePreset.VELVET_GALLERY, AppThemePreset.fromId(null))
        assertEquals(AppThemePreset.VELVET_GALLERY, AppThemePreset.fromId(""))
        assertEquals(AppThemePreset.VELVET_GALLERY, AppThemePreset.fromId("non_existent"))
    }

    @Test
    fun `fromId resolves every defined preset case-insensitively`() {
        AppThemePreset.entries.forEach { preset ->
            assertEquals(preset, AppThemePreset.fromId(preset.id))
            assertEquals(preset, AppThemePreset.fromId(preset.id.uppercase()))
        }
    }

    @Test
    fun `next cycles deterministically through all presets and returns to Velvet Gallery`() {
        var current = AppThemePreset.VELVET_GALLERY
        repeat(AppThemePreset.entries.size) {
            current = current.next()
        }
        assertEquals(AppThemePreset.VELVET_GALLERY, current)
    }

    @Test
    fun `five presets in list order with stable stored ids, removed Emerald maps to Deep Petrol`() {
        assertEquals(
            listOf("velvet_gallery", "midnight_sapphire", "royal_amethyst", "orchid_noir", "deep_petrol"),
            AppThemePreset.entries.map { it.id }
        )
        assertEquals(
            listOf("Default", "Sapphire Night", "Amethyst Dusk", "Orchid Noir", "Deep Petrol"),
            AppThemePreset.entries.map { it.displayName }
        )
        assertEquals(AppThemePreset.DEEP_PETROL, AppThemePreset.fromId("emerald_noir"))
        assertEquals(AppThemePreset.DEEP_PETROL, AppThemePreset.fromId("EMERALD_NOIR"))
    }
}
