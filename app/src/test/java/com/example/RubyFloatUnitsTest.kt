package com.example

import com.example.ui.components.WrapItemSpec
import com.example.ui.components.layoutPackedRowWithRubyOverhang
import com.example.ui.components.packIntoSpacePreferredRows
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

    @Test
    fun rubyOverhang_narrowerRubyAddsZeroExtraAdvance() {
        val items = listOf(
            WrapItemSpec(0, width = 24, isBreakSpace = false, baseStart = 0, baseWidth = 24, hasRuby = true, rubyStart = 6, rubyWidth = 12),
            WrapItemSpec(1, width = 24, isBreakSpace = false, baseStart = 0, baseWidth = 24, hasRuby = false),
            WrapItemSpec(2, width = 24, isBreakSpace = false, baseStart = 0, baseWidth = 24, hasRuby = true, rubyStart = 6, rubyWidth = 12),
        )
        val layout = layoutPackedRowWithRubyOverhang(items, rubyGapPx = 2)
        assertEquals(72, layout.rowWidth)
        assertEquals(listOf(0, 24, 48), layout.placeXs)
    }

    @Test
    fun rubyOverhang_flankedByPlainCharsDoesNotPushBaseApart() {
        // "あ" (24) + "夢(ゆめ)" (base 24, ruby 36) + "の" (24)
        val items = listOf(
            WrapItemSpec(0, width = 24, isBreakSpace = false, baseStart = 0, baseWidth = 24, hasRuby = false),
            WrapItemSpec(1, width = 36, isBreakSpace = false, baseStart = 6, baseWidth = 24, hasRuby = true, rubyStart = 0, rubyWidth = 36),
            WrapItemSpec(2, width = 24, isBreakSpace = false, baseStart = 0, baseWidth = 24, hasRuby = false),
        )
        val layout = layoutPackedRowWithRubyOverhang(items, rubyGapPx = 2)
        assertEquals(72, layout.rowWidth)
        assertEquals(listOf(0, 18, 48), layout.placeXs)
    }

    @Test
    fun rubyOverhang_adjacentRubiesKeepMinimumClearanceOnly() {
        // "今(きょう)" (base 24, ruby 36) + "日(ひ)" (base 24, ruby 12)
        val items = listOf(
            WrapItemSpec(0, width = 36, isBreakSpace = false, baseStart = 6, baseWidth = 24, hasRuby = true, rubyStart = 0, rubyWidth = 36),
            WrapItemSpec(1, width = 24, isBreakSpace = false, baseStart = 0, baseWidth = 24, hasRuby = true, rubyStart = 6, rubyWidth = 12),
        )
        val layout = layoutPackedRowWithRubyOverhang(items, rubyGapPx = 2)
        // Ruby 0 covers [0, 36]; Ruby 1 starts at 38 and ends at 50; Base 0 [6, 30], Base 1 [32, 56].
        assertEquals(listOf(0, 32), layout.placeXs)
        assertEquals(56, layout.rowWidth)
    }

    @Test
    fun rubyOverhang_preventsCollisionAcrossNarrowNonRubyChar() {
        // "私(わたし)" (base 20, ruby 40) + "は" (base 10) + "誰(だれ)" (base 20, ruby 40)
        val items = listOf(
            WrapItemSpec(0, width = 40, isBreakSpace = false, baseStart = 10, baseWidth = 20, hasRuby = true, rubyStart = 0, rubyWidth = 40),
            WrapItemSpec(1, width = 10, isBreakSpace = false, baseStart = 0, baseWidth = 10, hasRuby = false),
            WrapItemSpec(2, width = 40, isBreakSpace = false, baseStart = 10, baseWidth = 20, hasRuby = true, rubyStart = 0, rubyWidth = 40),
        )
        val layout = layoutPackedRowWithRubyOverhang(items, rubyGapPx = 2)
        val ruby0Right = layout.placeXs[0] + items[0].rubyStart + items[0].rubyWidth
        val ruby2Left = layout.placeXs[2] + items[2].rubyStart
        assertEquals(2, ruby2Left - ruby0Right)
        assertTrue(layout.placeXs.all { it >= 0 })
    }

    @Test
    fun rubyOverhang_foldsLeadingAndTrailingRubyInsideRowBounds() {
        // "今(きょう)" (base 24, ruby 36) + "は" (24)
        val items = listOf(
            WrapItemSpec(0, width = 36, isBreakSpace = false, baseStart = 6, baseWidth = 24, hasRuby = true, rubyStart = 0, rubyWidth = 36),
            WrapItemSpec(1, width = 24, isBreakSpace = false, baseStart = 0, baseWidth = 24, hasRuby = false),
        )
        val leading = layoutPackedRowWithRubyOverhang(items, rubyGapPx = 2)
        assertEquals(listOf(0, 30), leading.placeXs)
        assertEquals(54, leading.rowWidth)

        // "は" (24) + "今(きょう)" (base 24, ruby 36)
        val trailingItems = listOf(
            WrapItemSpec(0, width = 24, isBreakSpace = false, baseStart = 0, baseWidth = 24, hasRuby = false),
            WrapItemSpec(1, width = 36, isBreakSpace = false, baseStart = 6, baseWidth = 24, hasRuby = true, rubyStart = 0, rubyWidth = 36),
        )
        val trailing = layoutPackedRowWithRubyOverhang(trailingItems, rubyGapPx = 2)
        assertEquals(listOf(0, 18), trailing.placeXs)
        assertEquals(54, trailing.rowWidth)
    }

    @Test
    fun packIntoSpacePreferredRows_usesOverhangWidthSoRowDoesNotWrapEarly() {
        // Plain sum of box widths = 24 + 36 + 24 = 84 (> 75), but overhang width = 72 (<= 75).
        val items = listOf(
            WrapItemSpec(0, width = 24, isBreakSpace = false, baseStart = 0, baseWidth = 24, hasRuby = false),
            WrapItemSpec(1, width = 36, isBreakSpace = false, baseStart = 6, baseWidth = 24, hasRuby = true, rubyStart = 0, rubyWidth = 36),
            WrapItemSpec(2, width = 24, isBreakSpace = false, baseStart = 0, baseWidth = 24, hasRuby = false),
        )
        assertEquals(listOf(listOf(0, 1, 2)), packIntoSpacePreferredRows(items, maxWidth = 75, rubyGapPx = 2))
    }
}
