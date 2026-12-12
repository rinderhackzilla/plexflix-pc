package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ContextualFocusFallbackPolicyTest {

    @Test
    fun `case A - element with predecessor and successor focuses predecessor`() {
        val initial = listOf(
            FocusableSectionSnapshot("cw", listOf("m1", "m2", "m3"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("home", "cw", "m2", initial)
        assertNotNull(snapshot)

        val afterRemoval = listOf(
            FocusableSectionSnapshot("cw", listOf("m1", "m3"))
        )
        val target = ContextualFocusFallbackPolicy.resolveTarget(snapshot!!, afterRemoval)
        assertEquals(FocusFallbackTarget.Item("cw", "m1", 0), target)
    }

    @Test
    fun `case B - first element of row focuses successor`() {
        val initial = listOf(
            FocusableSectionSnapshot("cw", listOf("m1", "m2", "m3"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("home", "cw", "m1", initial)!!

        val afterRemoval = listOf(
            FocusableSectionSnapshot("cw", listOf("m2", "m3"))
        )
        val target = ContextualFocusFallbackPolicy.resolveTarget(snapshot, afterRemoval)
        assertEquals(FocusFallbackTarget.Item("cw", "m2", 0), target)
    }

    @Test
    fun `case C1 - last remaining element of row focuses first element of preceding row`() {
        val initial = listOf(
            FocusableSectionSnapshot("cw", listOf("cw1", "cw2")),
            FocusableSectionSnapshot("recent", listOf("r1")),
            FocusableSectionSnapshot("rec", listOf("rec1", "rec2"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("home", "recent", "r1", initial)!!

        val afterRemoval = listOf(
            FocusableSectionSnapshot("cw", listOf("cw1", "cw2")),
            FocusableSectionSnapshot("rec", listOf("rec1", "rec2"))
        )
        val target = ContextualFocusFallbackPolicy.resolveTarget(snapshot, afterRemoval)
        assertEquals(FocusFallbackTarget.Item("cw", "cw1", 0), target)
    }

    @Test
    fun `case C2 - last remaining element of first row focuses first element of next row`() {
        val initial = listOf(
            FocusableSectionSnapshot("cw", listOf("cw1")),
            FocusableSectionSnapshot("recent", listOf("r1", "r2"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("home", "cw", "cw1", initial)!!

        val afterRemoval = listOf(
            FocusableSectionSnapshot("recent", listOf("r1", "r2"))
        )
        val target = ContextualFocusFallbackPolicy.resolveTarget(snapshot, afterRemoval)
        assertEquals(FocusFallbackTarget.Item("recent", "r1", 0), target)
    }

    @Test
    fun `case D - single row with single element returns ParentContainer`() {
        val initial = listOf(
            FocusableSectionSnapshot("grid", listOf("only1"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("lib:1:browse", "grid", "only1", initial)!!

        val afterRemoval = listOf(
            FocusableSectionSnapshot("grid", emptyList())
        )
        val target = ContextualFocusFallbackPolicy.resolveTarget(snapshot, afterRemoval)
        assertEquals(FocusFallbackTarget.ParentContainer, target)
    }

    @Test
    fun `case D - completely empty view returns ParentContainer`() {
        val initial = listOf(
            FocusableSectionSnapshot("cw", listOf("cw1"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("home", "cw", "cw1", initial)!!

        val target = ContextualFocusFallbackPolicy.resolveTarget(snapshot, emptyList())
        assertEquals(FocusFallbackTarget.ParentContainer, target)
    }

    @Test
    fun `original item still present keeps focus on original item even if its index shifted`() {
        val initial = listOf(
            FocusableSectionSnapshot("grid", listOf("m1", "m2", "m3"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("lib:1:browse", "grid", "m2", initial)!!

        val reloaded = listOf(
            FocusableSectionSnapshot("grid", listOf("m0", "m1", "m2", "m3"))
        )
        val target = ContextualFocusFallbackPolicy.resolveTarget(snapshot, reloaded)
        assertEquals(FocusFallbackTarget.Item("grid", "m2", 2), target)
    }

    @Test
    fun `reloaded and reordered list still selects captured predecessor by stable ID`() {
        val initial = listOf(
            FocusableSectionSnapshot("grid", listOf("m1", "m2", "m3", "m4"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot(
            originKey = "lib:1:browse",
            sectionId = "grid",
            itemId = "m3",
            sections = initial,
            capturedProgressVersion = 5L
        )!!

        // Server reload adds a new item at front and removes m3 -> m2 is now at index 2 (not 1)
        val reloaded = listOf(
            FocusableSectionSnapshot("grid", listOf("m0", "m1", "m2", "m4"))
        )
        val target = ContextualFocusFallbackPolicy.resolveTarget(snapshot, reloaded)
        assertEquals(FocusFallbackTarget.Item("grid", "m2", 2), target)
    }

    @Test
    fun `scroll stability - visible target item or section triggers zero scroll operations`() {
        // Horizontal row: items 0, 1, 2, 3 are fully visible; removing item 1 focuses item 0 -> no scroll needed
        val visibleInRow = setOf(0, 1, 2, 3)
        assertEquals(false, ContextualFocusFallbackPolicy.shouldScrollToMakeVisible(targetIndex = 0, fullyVisibleIndices = visibleInRow))
        assertEquals(false, ContextualFocusFallbackPolicy.shouldScrollToMakeVisible(targetIndex = 2, fullyVisibleIndices = visibleInRow))

        // Vertical HomeScreen: Hero (0) and Continue Watching (1) are both visible -> no vertical scroll
        val visibleSections = setOf(0, 1)
        assertEquals(false, ContextualFocusFallbackPolicy.shouldScrollToMakeVisible(targetIndex = 1, fullyVisibleIndices = visibleSections))

        // Offscreen target (e.g. index 5 not in visible set) -> scroll required only to make it visible
        assertEquals(true, ContextualFocusFallbackPolicy.shouldScrollToMakeVisible(targetIndex = 5, fullyVisibleIndices = visibleInRow))
    }

    @Test
    fun `ux-009_4 - episode disappears and next episode replaces it at exact same position`() {
        val initial = listOf(
            FocusableSectionSnapshot("cw", listOf("epA", "epB", "epC"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("home", "cw", "epB", initial)!!

        // Fall 1a: Nächste Episode derselben Serie (neue ID) rückt direkt an Position 1 nach
        val inPlaceReplacement = listOf(
            FocusableSectionSnapshot("cw", listOf("epA", "epNext", "epC"))
        )
        assertEquals(
            FocusFallbackTarget.Item("cw", "epNext", 1),
            ContextualFocusFallbackPolicy.resolveTarget(snapshot, inPlaceReplacement)
        )

        // Fall 1b: Nachrücken bei gleichzeitiger Auffüllung am Reihenende (Folge C auf Pos 1, Folge D auf Pos 2)
        val shiftedWithReplenish = listOf(
            FocusableSectionSnapshot("cw", listOf("epA", "epC", "epD"))
        )
        assertEquals(
            FocusFallbackTarget.Item("cw", "epC", 1),
            ContextualFocusFallbackPolicy.resolveTarget(snapshot, shiftedWithReplenish)
        )
    }

    @Test
    fun `ux-009_4 - movie disappears and another element takes exact same position in same row`() {
        val initial = listOf(
            FocusableSectionSnapshot("recent", listOf("m1", "m2", "m3"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("home", "recent", "m2", initial)!!

        val afterReplacement = listOf(
            FocusableSectionSnapshot("recent", listOf("m1", "mNew", "m3"))
        )
        assertEquals(
            FocusFallbackTarget.Item("recent", "mNew", 1),
            ContextualFocusFallbackPolicy.resolveTarget(snapshot, afterReplacement)
        )
    }

    @Test
    fun `ux-009_4 - element disappears without position replacement falls back to predecessor`() {
        // Letztes Element der Reihe entfernt -> Position 1 existiert nicht mehr -> Vorgänger m1
        val initialEnd = listOf(
            FocusableSectionSnapshot("cw", listOf("m1", "m2"))
        )
        val snapshotEnd = ContextualFocusFallbackPolicy.captureSnapshot("home", "cw", "m2", initialEnd)!!
        val afterEndRemoval = listOf(
            FocusableSectionSnapshot("cw", listOf("m1"))
        )
        assertEquals(
            FocusFallbackTarget.Item("cw", "m1", 0),
            ContextualFocusFallbackPolicy.resolveTarget(snapshotEnd, afterEndRemoval)
        )

        // Mittleres Element ohne Nachrücker entfernt -> bisherige Vorgängerregel greift
        val initialMiddle = listOf(
            FocusableSectionSnapshot("cw", listOf("m1", "m2", "m3"))
        )
        val snapshotMiddle = ContextualFocusFallbackPolicy.captureSnapshot("home", "cw", "m2", initialMiddle)!!
        val afterMiddleRemoval = listOf(
            FocusableSectionSnapshot("cw", listOf("m1", "m3"))
        )
        assertEquals(
            FocusFallbackTarget.Item("cw", "m1", 0),
            ContextualFocusFallbackPolicy.resolveTarget(snapshotMiddle, afterMiddleRemoval)
        )
    }

    @Test
    fun `ux-009_4 - position occupied in different section never triggers cross-section position takeover`() {
        val initial = listOf(
            FocusableSectionSnapshot("cw", listOf("cw1", "cw2")),
            FocusableSectionSnapshot("recent", listOf("r1", "r2", "r3"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("home", "cw", "cw2", initial)!!

        // "cw" ist nun leer; "recent" hat an Index 1 "r2" (gleicher Index, andere Sektion!)
        val afterSectionEmptied = listOf(
            FocusableSectionSnapshot("cw", emptyList()),
            FocusableSectionSnapshot("recent", listOf("r1", "r2", "r3"))
        )
        assertEquals(
            FocusFallbackTarget.Item("recent", "r1", 0),
            ContextualFocusFallbackPolicy.resolveTarget(snapshot, afterSectionEmptied)
        )
    }

    @Test
    fun `ux-009_4 - reloaded and reordered row applies position rule only when same section and valid replacement`() {
        val initial = listOf(
            FocusableSectionSnapshot("grid", listOf("m1", "m2", "m3"))
        )
        val snapshot = ContextualFocusFallbackPolicy.captureSnapshot("lib:1:browse", "grid", "m2", initial)!!

        // Neu sortiert ohne neues Element (m3 rutscht an 0, m1 an 1) -> kein Nachrücker, Vorgängerregel wählt m1
        val reorderedWithoutNewItem = listOf(
            FocusableSectionSnapshot("grid", listOf("m3", "m1"))
        )
        assertEquals(
            FocusFallbackTarget.Item("grid", "m1", 1),
            ContextualFocusFallbackPolicy.resolveTarget(snapshot, reorderedWithoutNewItem)
        )

        // Sektion wurde durch andere sectionId ersetzt -> keine Positionsübernahme aus fremder Sektion
        val differentSectionOnly = listOf(
            FocusableSectionSnapshot("other_grid", listOf("x1", "x2", "x3"))
        )
        assertEquals(
            FocusFallbackTarget.Item("other_grid", "x1", 0),
            ContextualFocusFallbackPolicy.resolveTarget(snapshot, differentSectionOnly)
        )
    }
}
