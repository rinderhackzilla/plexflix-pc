package com.plexcinema.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.plexcinema.domain.model.AppThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePresetPaletteTest {

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun `status colours are the same in every preset`() {
        val reference = VelvetGalleryPalette
        AppThemePreset.entries.forEach { preset ->
            val palette = cinemaPaletteFor(preset)
            assertEquals("${preset.id}: Amber means „Angefragt“", reference.amber, palette.amber)
            assertEquals("${preset.id}: green means „Verfügbar“", reference.availableGreen, palette.availableGreen)
            assertTrue("${preset.id}: accent must not be the status green", palette.crimson != reference.availableGreen)
        }
    }

    @Test
    fun `every accent carries its onAccent text and stands out against its surface`() {
        AppThemePreset.entries.forEach { preset ->
            val palette = cinemaPaletteFor(preset)
            assertTrue("${preset.id}: onAccent on accent ≥ 4.5:1", contrast(palette.onAccent, palette.crimson) >= 4.5)
            assertTrue("${preset.id}: focus ring against surface ≥ 3:1", contrast(palette.focusRing.copy(alpha = 1f), palette.surfaceDark) >= 3.0)
            assertTrue("${preset.id}: accent against surface ≥ 3:1 (OE-14)", contrast(palette.crimson, palette.surfaceDark) >= 3.0)
        }
    }

    @Test
    fun `default preset is neutral`() {
        val palette = cinemaPaletteFor(AppThemePreset.VELVET_GALLERY)
        listOf(palette.crimson, palette.crimsonBright, palette.focusRing, palette.surfaceElevated).forEach { c ->
            assertTrue("neutral: $c", maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue) < 0.03f)
        }
        assertEquals("errors keep the fixed red", Color(0xFFE11D48), palette.missingCrimson)
    }

    @Test
    fun `theme list shows interaction colour and base tone`() {
        AppThemePreset.entries.forEach { preset ->
            val palette = cinemaPaletteFor(preset)
            assertEquals(palette.crimson to palette.surfaceElevated, themeSwatches(preset))
        }
    }
}
