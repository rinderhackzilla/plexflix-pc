package com.plexcinema.core.designsystem.theme

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plexcinema.core.designsystem.components.CinemaPosterGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** E5 (OE-07/OE-08, CD spec §3.1), type revised by TV OS Deck (2026-12-07): the binding type, gap and poster values. */
class CinemaE5TokensTest {

    private val type = buildCinemaTypography(VelvetGalleryPalette)

    @Test
    fun `section title is 15 over 20 semibold Manrope`() {
        assertEquals(15.sp, type.sectionTitle.fontSize)
        assertEquals(20.sp, type.sectionTitle.lineHeight)
        assertEquals(FontWeight.SemiBold, type.sectionTitle.fontWeight)
        assertEquals(ManropeFontFamily, type.sectionTitle.fontFamily)
    }

    @Test
    fun `body is 14 over 22 regular at 88 percent white`() {
        assertEquals(14.sp, type.body.fontSize)
        assertEquals(22.sp, type.body.lineHeight)
        assertEquals(FontWeight.Normal, type.body.fontWeight)
        assertEquals(VelvetGalleryPalette.textPrimary.copy(alpha = 0.88f), type.body.color)
    }

    @Test
    fun `button is 13 over 18 semibold and meta 12 over 17 medium`() {
        assertEquals(13.sp, type.button.fontSize)
        assertEquals(18.sp, type.button.lineHeight)
        assertEquals(FontWeight.SemiBold, type.button.fontWeight)
        assertEquals(12.sp, type.meta.fontSize)
        assertEquals(17.sp, type.meta.lineHeight)
        assertEquals(FontWeight.Medium, type.meta.fontWeight)
    }

    @Test
    fun `card title stays unchanged`() {
        assertEquals(13.sp, type.cardTitle.fontSize)
        assertEquals(17.sp, type.cardTitle.lineHeight)
    }

    @Test
    fun `every style uses Manrope and none is heavier than semibold`() {
        listOf(type.heroTitle, type.screenTitle, type.sectionTitle, type.cardTitle, type.body, type.meta, type.navItem, type.button, type.badge)
            .forEach {
                assertEquals(ManropeFontFamily, it.fontFamily)
                assertTrue(it.fontWeight!!.weight <= FontWeight.SemiBold.weight)
            }
    }

    @Test
    fun `edge 44, card gap 14, poster 122 by 183`() {
        val spacing = CinemaSpacingTokens()
        assertEquals(44.dp, spacing.screenHorizontal)
        assertEquals(14.dp, spacing.cardGap)
        assertEquals(122.dp, CinemaPosterGeometry.POSTER_CARD_WIDTH)
        assertEquals(183f, (CinemaPosterGeometry.POSTER_CARD_WIDTH / CinemaPosterGeometry.POSTER_ASPECT_RATIO).value, 0.01f)
    }
}
