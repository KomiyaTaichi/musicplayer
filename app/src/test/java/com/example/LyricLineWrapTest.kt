package com.example

import com.example.ui.components.WrapItemSpec
import com.example.ui.components.isBreakSpaceText
import com.example.ui.components.packIntoSpacePreferredRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricLineWrapTest {

    @Test
    fun packIntoSpacePreferredRows_prefersHalfAndFullWidthSpaces() {
        assertTrue(isBreakSpaceText(" "))
        assertTrue(isBreakSpaceText("\u3000"))

        // "AAAA" (40) + " " (8) + "BBBB" (40) + "\u3000" (12) + "CCCC" (40)
        // maxWidth = 100 -> Row 0: [AAAA, " ", BBBB] (88), drops \u3000, Row 1: [CCCC] (40)
        val specs = listOf(
            WrapItemSpec(0, 20, false),
            WrapItemSpec(1, 20, false),
            WrapItemSpec(2, 8, true),
            WrapItemSpec(3, 20, false),
            WrapItemSpec(4, 20, false),
            WrapItemSpec(5, 12, true),
            WrapItemSpec(6, 20, false),
            WrapItemSpec(7, 20, false),
        )

        val rows = packIntoSpacePreferredRows(specs, maxWidth = 100)
        assertEquals(
            listOf(
                listOf(0, 1, 2, 3, 4),
                listOf(6, 7),
            ),
            rows,
        )
    }

    @Test
    fun packIntoSpacePreferredRows_breaksWholePhraseBeforeSecondWordFits() {
        // "AB" (20) + " " (8) + "CDEF" (40) with maxWidth = 50 -> breaks cleanly at space!
        val specs = listOf(
            WrapItemSpec(0, 10, false),
            WrapItemSpec(1, 10, false),
            WrapItemSpec(2, 8, true),
            WrapItemSpec(3, 10, false),
            WrapItemSpec(4, 10, false),
            WrapItemSpec(5, 10, false),
            WrapItemSpec(6, 10, false),
        )

        val rows = packIntoSpacePreferredRows(specs, maxWidth = 50)
        assertEquals(
            listOf(
                listOf(0, 1),
                listOf(3, 4, 5, 6),
            ),
            rows,
        )
    }

    @Test
    fun packIntoSpacePreferredRows_fallsBackToCharWrapForOversizedPhrase() {
        val specs = List(5) { WrapItemSpec(it, 25, false) } // 125px total, no spaces
        val rows = packIntoSpacePreferredRows(specs, maxWidth = 60)
        assertEquals(
            listOf(
                listOf(0, 1),
                listOf(2, 3),
                listOf(4),
            ),
            rows,
        )
    }
}
