package com.plexcinema.features.discover

import androidx.compose.ui.unit.dp
import com.plexcinema.core.designsystem.components.CinemaPosterGeometry
import com.plexcinema.core.designsystem.theme.CinemaSpacingTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Velvet search layout (Joe 2026-12-07): search column beside the result rows on a 960 dp TV screen. */
class SearchLayoutTest {

    private val spacing = CinemaSpacingTokens()

    @Test
    fun `result pane beside the search column still shows four full posters`() {
        val pane = 960.dp - SEARCH_PANEL_WIDTH
        val visible = CinemaPosterGeometry.fullyVisibleCards(
            pane, spacing.screenHorizontal, CinemaPosterGeometry.POSTER_CARD_WIDTH, spacing.cardGap
        )
        assertEquals(4, visible)
    }

    @Test
    fun `search field is a pill of TV height inside the column`() {
        assertEquals(52.dp, SEARCH_FIELD_HEIGHT)
        val fieldWidth = SEARCH_PANEL_WIDTH - spacing.screenHorizontal - 28.dp
        assertTrue("field width $fieldWidth", fieldWidth >= 240.dp)
    }
}
