package com.example

import com.example.ui.components.splitIntoFloatUnits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RubyFloatUnitsTest {

    @Test
    fun splitIntoFloatUnits_splitsCjkAndKanaPerCharacter() {
        val units = splitIntoFloatUnits("ならついてい")
        assertEquals(listOf("な", "ら", "つ", "い", "て", "い"), units.map { it.text })
        assertEquals(0f, units.first().startFrac, 0.0001f)
        assertEquals(1f, units.last().endFrac, 0.0001f)
    }

    @Test
    fun splitIntoFloatUnits_keepsEnglishWordsIntact() {
        val units = splitIntoFloatUnits("Don't stop-now, Lie!")
        assertEquals(
            listOf("Don't", " ", "stop-now", ",", " ", "Lie", "!"),
            units.map { it.text },
        )
        assertFalse(units[0].isWhitespace)
        assertTrue(units[1].isWhitespace)
        assertFalse(units[2].isWhitespace)
    }

    @Test
    fun splitIntoFloatUnits_handlesMixedCjkAndEnglish() {
        val units = splitIntoFloatUnits("君のOh〜")
        assertEquals(listOf("君", "の", "Oh", "〜"), units.map { it.text })
    }
}
