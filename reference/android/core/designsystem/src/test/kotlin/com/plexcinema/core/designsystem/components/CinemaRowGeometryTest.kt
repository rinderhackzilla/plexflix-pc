package com.plexcinema.core.designsystem.components

import androidx.compose.ui.unit.dp
import com.plexcinema.core.designsystem.theme.CinemaSpacingTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** B2 (UX-014, OE-08 table §3.2): fixed card widths per type and what a 960 dp TV screen shows of them. */
class CinemaRowGeometryTest {

    private val tv = 960.dp
    private val edge = CinemaSpacingTokens().screenHorizontal
    private val gap = CinemaSpacingTokens().cardGap

    private fun visible(width: androidx.compose.ui.unit.Dp) =
        CinemaPosterGeometry.fullyVisibleCards(tv, edge, width, gap)

    /** The card after the last fully visible one starts inside the screen: the row is cut (DS §2). */
    private fun isCut(width: androidx.compose.ui.unit.Dp): Boolean {
        val n = visible(width)
        val nextStart = edge + (width + gap) * n
        return nextStart < tv && nextStart + width > tv
    }

    @Test
    fun `poster rows show six posters plus a cut one`() {
        assertEquals(6, visible(CinemaPosterGeometry.POSTER_CARD_WIDTH))
        assertTrue(isCut(CinemaPosterGeometry.POSTER_CARD_WIDTH))
    }

    @Test
    fun `continue watching shows four cards of 207 plus a cut one`() {
        assertEquals(207.dp, CinemaPosterGeometry.CONTINUE_WATCHING_CARD_WIDTH)
        assertEquals(4, visible(CinemaPosterGeometry.CONTINUE_WATCHING_CARD_WIDTH))
        assertTrue(isCut(CinemaPosterGeometry.CONTINUE_WATCHING_CARD_WIDTH))
    }

    @Test
    fun `feature cards keep their own 312 width, two plus a cut one`() {
        assertEquals(2, visible(VelvetFeatureCardGeometry.CARD_WIDTH))
        assertTrue(isCut(VelvetFeatureCardGeometry.CARD_WIDTH))
    }

    @Test
    fun `similar titles in detail use the poster width`() {
        assertEquals(CinemaPosterGeometry.POSTER_CARD_WIDTH, com.plexcinema.core.designsystem.detail.MovieDetailGeometry.SimilarPoster)
        assertEquals(edge, com.plexcinema.core.designsystem.detail.MovieDetailGeometry.Margin)
    }

    @Test
    fun `library grid - six columns of about 132 dp beside the alphabet rail`() {
        // Edge 44 left, 24 right, alphabet rail 34 plus 10 spacer (LibraryDestinationScreens).
        val available = tv - edge - 24.dp - 34.dp - 10.dp
        val column = CinemaPosterGeometry.columnWidth(available, CinemaPosterGeometry.LIBRARY_GRID_COLUMNS, gap)
        assertEquals(6, CinemaPosterGeometry.LIBRARY_GRID_COLUMNS)
        assertTrue("column $column", column.value in 122f..132f)
    }
}
