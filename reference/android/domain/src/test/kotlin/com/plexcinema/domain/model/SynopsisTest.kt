package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Synopsis shortening on the detail hero. */
class SynopsisTest {

    /** Stand-in for the rendered measurement: a character budget. */
    private fun budget(chars: Int): (String) -> Boolean = { it.length <= chars }

    private val text = "Der Titan Thanos will das halbe Universum auslöschen. Die Avengers stellen sich ihm entgegen! " +
        "Doch der Preis ist hoch."

    @Test
    fun `everything fits - the text stays complete`() {
        assertEquals(text, Synopsis.fit(text, budget(500)))
    }

    @Test
    fun `a longer text uses the whole space and ends at a whole word with an ellipsis`() {
        assertEquals(
            "Der Titan Thanos will das halbe Universum auslöschen. Die Avengers stellen sich…",
            Synopsis.fit(text, budget(80)),
        )
        assertEquals("Der Titan Thanos will das…", Synopsis.fit(text, budget(30)))
    }

    @Test
    fun `no period in front of the ellipsis, ordinals are not a cut point`() {
        assertEquals("Er kommt am 3…", Synopsis.fit("Er kommt am 3. Mai zurück nach Hause", budget(15)))
        assertEquals("Er kommt am 3. Mai zurück…", Synopsis.fit("Er kommt am 3. Mai zurück nach Hause", budget(27)))
    }

    @Test
    fun `whitespace runs collapse`() {
        assertEquals("Der Titan hat es eilig.", Synopsis.fit("Der Titan  hat es\n eilig.", budget(100)))
    }

    @Test
    fun `missing synopsis drops out entirely`() {
        assertNull(Synopsis.fit(null, budget(100)))
        assertNull(Synopsis.fit("   ", budget(100)))
        assertNull(Synopsis.fit("Unteilbar", budget(3)))
    }

    @Test
    fun `two line text titles leave two synopsis lines, logos keep three`() {
        assertEquals(3, Synopsis.maxLines(titleIsLogo = false, titleLines = 1))
        assertEquals(2, Synopsis.maxLines(titleIsLogo = false, titleLines = 2))
        assertEquals(3, Synopsis.maxLines(titleIsLogo = true, titleLines = 2))
        assertFalse(Synopsis.maxLines(titleIsLogo = false, titleLines = 3) > 2)
    }
}
