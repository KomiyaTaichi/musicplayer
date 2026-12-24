package com.example

import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.ui.components.KARAOKE_SOLID_PRESETS
import com.example.ui.components.KaraokeColorSource
import com.example.ui.components.MvLyricEffectStyle
import com.example.ui.components.computeKaraokeClassicSlots
import com.example.ui.components.computeKaraokeStarAlphas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MvKaraokeClassicTest {

    private fun wordTimedLine(
        index: Int,
        startMs: Long,
        endMs: Long,
        text: String = "Line $index",
        isRightAligned: Boolean = false,
        isCentered: Boolean = false,
    ): LyricLine = LyricLine(
        index = index,
        startMs = startMs,
        endMs = endMs,
        segments = listOf(
            LyricSegment(text = text, startMs = startMs, endMs = (startMs + endMs) / 2),
            LyricSegment(text = "!", startMs = (startMs + endMs) / 2, endMs = endMs),
        ),
        isRightAligned = isRightAligned,
        isCentered = isCentered,
        isWordTimed = true,
    )

    private fun lineTimedLine(
        index: Int,
        startMs: Long,
        endMs: Long,
        text: String = "LRC $index",
    ): LyricLine = LyricLine(
        index = index,
        startMs = startMs,
        endMs = endMs,
        segments = listOf(LyricSegment(text = text, startMs = startMs, endMs = endMs)),
        isWordTimed = false,
    )

    @Test
    fun karaokeClassicStyle_isAlwaysFirstAndLandscapeOnly() {
        assertEquals(MvLyricEffectStyle.KARAOKE_CLASSIC, MvLyricEffectStyle.entries.first())
        assertTrue(MvLyricEffectStyle.KARAOKE_CLASSIC.landscapeOnly)
        assertFalse(MvLyricEffectStyle.LUMINOUS_UNFOLD.landscapeOnly)
        assertEquals(MvLyricEffectStyle.LUMINOUS_UNFOLD, MvLyricEffectStyle.fromId(null))
        assertEquals(KaraokeColorSource.FOLLOW_GLOBAL, KaraokeColorSource.fromId(null))
        assertEquals(KaraokeColorSource.COVER, KaraokeColorSource.fromId("COVER"))
        assertEquals(KaraokeColorSource.SYSTEM, KaraokeColorSource.fromId("system"))
        assertEquals(KaraokeColorSource.CUSTOM, KaraokeColorSource.fromId("CUSTOM"))
        assertEquals(12, KARAOKE_SOLID_PRESETS.size)
        assertEquals(KARAOKE_SOLID_PRESETS.size, KARAOKE_SOLID_PRESETS.toSet().size)
        assertTrue(KARAOKE_SOLID_PRESETS.all { (it and 0xFF000000.toInt()) == 0xFF000000.toInt() })
    }

    @Test
    fun wordTimedSlots_firstLineLockedLeftAndStrictlyAlternatesIgnoringArtistAlignment() {
        val lines = listOf(
            wordTimedLine(0, 6_000L, 9_000L, isRightAligned = true),
            wordTimedLine(1, 9_200L, 12_000L, isCentered = true),
            wordTimedLine(2, 12_300L, 15_000L, isRightAligned = true),
        )

        // At exactly T-5s before line 0: line 0 locked left + 5s countdown starts
        val introStart = computeKaraokeClassicSlots(lines, 1_000L)
        assertFalse(introStart.isLineTimedMode)
        assertEquals(0, introStart.topLineIndex)
        assertEquals(1, introStart.bottomLineIndex)
        assertEquals(0, introStart.countdownTargetIndex)
        assertEquals(5_000L, introStart.countdownRemainingMs)

        // Singing line 0 (even) -> top-left slot, preloads line 1 in bottom-right slot
        val atLine0 = computeKaraokeClassicSlots(lines, 7_000L)
        assertEquals(0, atLine0.topLineIndex)
        assertEquals(1, atLine0.bottomLineIndex)
        assertEquals(0, atLine0.primaryLineIndex)

        // Singing line 1 (odd) -> bottom-right slot, preloads line 2 in top-left slot
        val atLine1 = computeKaraokeClassicSlots(lines, 10_000L)
        assertEquals(2, atLine1.topLineIndex)
        assertEquals(1, atLine1.bottomLineIndex)
        assertEquals(1, atLine1.primaryLineIndex)

        // Singing line 2 (even) -> top-left slot, nothing after
        val atLine2 = computeKaraokeClassicSlots(lines, 13_000L)
        assertEquals(2, atLine2.topLineIndex)
        assertEquals(-1, atLine2.bottomLineIndex)
        assertEquals(2, atLine2.primaryLineIndex)
    }

    @Test
    fun countdownStars_3Stars5SecondsLeadIn2sThenFadeOutRightToLeft1sEach() {
        // Outside 5s window -> all hidden
        assertEquals(listOf(0f, 0f, 0f), computeKaraokeStarAlphas(5_001L))
        assertEquals(listOf(0f, 0f, 0f), computeKaraokeStarAlphas(0L))

        // At start of 5s window (elapsed 0ms) -> fading in from 0
        assertEquals(listOf(0f, 0f, 0f), computeKaraokeStarAlphas(5_000L))

        // Mid fade-in (elapsed 250ms) -> all 3 stars fading in equally
        val midFadeIn = computeKaraokeStarAlphas(4_750L)
        assertTrue(midFadeIn[0] in 0.1f..0.95f)
        assertEquals(midFadeIn[0], midFadeIn[1], 0.001f)
        assertEquals(midFadeIn[1], midFadeIn[2], 0.001f)

        // End of fade-in / lead-in hold (elapsed 1000ms & 2000ms) -> all 3 stars fully visible
        assertEquals(listOf(1f, 1f, 1f), computeKaraokeStarAlphas(4_000L))
        assertEquals(listOf(1f, 1f, 1f), computeKaraokeStarAlphas(3_000L))

        // elapsed 2500ms (remaining 2500ms): rightmost star[2] halfway fading out, others full
        val step1 = computeKaraokeStarAlphas(2_500L)
        assertEquals(1f, step1[0], 0.001f)
        assertEquals(1f, step1[1], 0.001f)
        assertTrue("Expected star[2] fading out but got ${step1[2]}", step1[2] in 0.1f..0.95f)

        // elapsed 3000ms (remaining 2000ms): rightmost star[2] gone, left two full
        assertEquals(listOf(1f, 1f, 0f), computeKaraokeStarAlphas(2_000L))

        // elapsed 3500ms (remaining 1500ms): middle star[1] fading out, leftmost full, right gone
        val step2 = computeKaraokeStarAlphas(1_500L)
        assertEquals(1f, step2[0], 0.001f)
        assertTrue(step2[1] in 0.1f..0.95f)
        assertEquals(0f, step2[2], 0.001f)

        // elapsed 4000ms (remaining 1000ms): only leftmost star[0] remains
        assertEquals(listOf(1f, 0f, 0f), computeKaraokeStarAlphas(1_000L))

        // elapsed 4500ms (remaining 500ms): leftmost star[0] fading out
        val step3 = computeKaraokeStarAlphas(500L)
        assertTrue(step3[0] in 0.1f..0.95f)
        assertEquals(0f, step3[1], 0.001f)
        assertEquals(0f, step3[2], 0.001f)
    }

    @Test
    fun longInterludeAndShort6sGap_triggerFull5sCountdownOnTime() {
        val lines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 15_000L, 18_000L),
        )

        // Mid-interlude -> blank stage
        val midGap = computeKaraokeClassicSlots(lines, 8_000L)
        assertEquals(-1, midGap.topLineIndex)
        assertEquals(-1, midGap.bottomLineIndex)

        // Exact 5s before next odd line -> countdown starts cleanly at 5000ms
        val cue = computeKaraokeClassicSlots(lines, 10_000L)
        assertEquals(-1, cue.topLineIndex)
        assertEquals(1, cue.bottomLineIndex)
        assertEquals(1, cue.countdownTargetIndex)
        assertEquals(5_000L, cue.countdownRemainingMs)

        // 6s gap: at T-5s (1s after line 0 ended), countdown must yield immediately
        val tightLines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 10_000L, 13_000L),
        )
        val tightCue = computeKaraokeClassicSlots(tightLines, 5_000L)
        assertEquals(1, tightCue.countdownTargetIndex)
        assertEquals(5_000L, tightCue.countdownRemainingMs)
    }

    @Test
    fun lineTimedLyrics_useCenteredMode() {
        val lines = listOf(
            lineTimedLine(0, 1_000L, 5_000L),
            lineTimedLine(1, 5_200L, 9_000L),
        )
        val state = computeKaraokeClassicSlots(lines, 2_500L)
        assertTrue(state.isLineTimedMode)
        assertEquals(0, state.topLineIndex)
        assertEquals(1, state.bottomLineIndex)
        assertEquals(0, state.primaryLineIndex)
    }
}
