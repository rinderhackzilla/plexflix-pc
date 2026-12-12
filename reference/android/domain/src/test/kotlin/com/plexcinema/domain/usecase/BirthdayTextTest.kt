package com.plexcinema.domain.usecase

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class BirthdayTextTest {
    @Test
    fun isoDateReadsInTheAppLanguage() {
        assertEquals("4. Mai 1995", BirthdayText.format("1995-05-04", Locale.GERMANY))
        assertEquals("May 4, 1995", BirthdayText.format("1995-05-04", Locale.US))
    }

    @Test
    fun otherValuesStayUntouched() {
        assertEquals("1995", BirthdayText.format("1995", Locale.GERMANY))
        assertEquals("1995-13-40", BirthdayText.format("1995-13-40", Locale.GERMANY))
    }
}
