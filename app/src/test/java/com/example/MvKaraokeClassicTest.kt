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

        // At exactly T-3.5s before line 0: line 0 locked left + 3.5s countdown starts
        val introStart = computeKaraokeClassicSlots(lines, 2_500L)
        assertFalse(introStart.isLineTimedMode)
        assertEquals(0, introStart.topLineIndex)
        assertEquals(1, introStart.bottomLineIndex)
        assertEquals(0, introStart.countdownTargetIndex)
        assertEquals(3_500L, introStart.countdownRemainingMs)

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
    fun countdownStars_3Stars3Point5SecondsLeadIn1Point1sThenFadeOutRightToLeft0Point8sEach() {
        // Outside 3.5s window -> all hidden
        assertEquals(listOf(0f, 0f, 0f), computeKaraokeStarAlphas(3_501L))
        assertEquals(listOf(0f, 0f, 0f), computeKaraokeStarAlphas(0L))

        // At start of 3.5s window (elapsed 0ms) -> fading in from 0
        assertEquals(listOf(0f, 0f, 0f), computeKaraokeStarAlphas(3_500L))

        // Mid fade-in (elapsed 200ms) -> all 3 stars fading in equally
        val midFadeIn = computeKaraokeStarAlphas(3_300L)
        assertTrue(midFadeIn[0] in 0.1f..0.95f)
        assertEquals(midFadeIn[0], midFadeIn[1], 0.001f)
        assertEquals(midFadeIn[1], midFadeIn[2], 0.001f)

        // End of fade-in / lead-in hold (elapsed 600ms & 1100ms) -> all 3 stars fully visible
        assertEquals(listOf(1f, 1f, 1f), computeKaraokeStarAlphas(2_900L))
        assertEquals(listOf(1f, 1f, 1f), computeKaraokeStarAlphas(2_400L))

        // elapsed 1500ms (remaining 2000ms): rightmost star[2] halfway fading out, others full
        val step1 = computeKaraokeStarAlphas(2_000L)
        assertEquals(1f, step1[0], 0.001f)
        assertEquals(1f, step1[1], 0.001f)
        assertTrue("Expected star[2] fading out but got ${step1[2]}", step1[2] in 0.1f..0.95f)

        // elapsed 1900ms (remaining 1600ms): rightmost star[2] gone, left two full
        assertEquals(listOf(1f, 1f, 0f), computeKaraokeStarAlphas(1_600L))

        // elapsed 2300ms (remaining 1200ms): middle star[1] fading out, leftmost full, right gone
        val step2 = computeKaraokeStarAlphas(1_200L)
        assertEquals(1f, step2[0], 0.001f)
        assertTrue(step2[1] in 0.1f..0.95f)
        assertEquals(0f, step2[2], 0.001f)

        // elapsed 2700ms (remaining 800ms): only leftmost star[0] remains
        assertEquals(listOf(1f, 0f, 0f), computeKaraokeStarAlphas(800L))

        // elapsed 3100ms (remaining 400ms): leftmost star[0] fading out
        val step3 = computeKaraokeStarAlphas(400L)
        assertTrue(step3[0] in 0.1f..0.95f)
        assertEquals(0f, step3[1], 0.001f)
        assertEquals(0f, step3[2], 0.001f)
    }

    @Test
    fun longInterludeAndShortGap_alwaysPlaceCountdownLineOnLeftAndResetAlternation() {
        val lines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 15_000L, 18_000L),
            wordTimedLine(2, 18_500L, 21_500L),
        )

        // While singing line 0, line 1 has an 11s gap -> MUST NOT preload into bottom-right slot
        val singingLine0 = computeKaraokeClassicSlots(lines, 2_000L)
        assertEquals(0, singingLine0.topLineIndex)
        assertEquals(-1, singingLine0.bottomLineIndex)

        // Mid-interlude -> blank stage
        val midGap = computeKaraokeClassicSlots(lines, 8_000L)
        assertEquals(-1, midGap.topLineIndex)
        assertEquals(-1, midGap.bottomLineIndex)

        // Exact 3.5s before line 1 (even though index 1 is odd) -> countdown MUST be on TOP-LEFT slot
        val cue = computeKaraokeClassicSlots(lines, 11_500L)
        assertEquals(1, cue.topLineIndex)
        assertEquals(2, cue.bottomLineIndex)
        assertEquals(1, cue.countdownTargetIndex)
        assertEquals(3_500L, cue.countdownRemainingMs)

        // While singing line 1 after countdown -> stays seamlessly on TOP-LEFT, line 2 on BOTTOM-RIGHT
        val singingLine1 = computeKaraokeClassicSlots(lines, 16_000L)
        assertEquals(1, singingLine1.topLineIndex)
        assertEquals(2, singingLine1.bottomLineIndex)

        // While singing line 2 -> swaps to BOTTOM-RIGHT
        val singingLine2 = computeKaraokeClassicSlots(lines, 19_500L)
        assertEquals(-1, singingLine2.topLineIndex)
        assertEquals(2, singingLine2.bottomLineIndex)

        // 3.8s gap: countdown line 1 MUST be on LEFT, never preloaded on RIGHT
        val tight38Lines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 7_800L, 10_800L),
        )
        assertEquals(-1, computeKaraokeClassicSlots(tight38Lines, 2_000L).bottomLineIndex)
        val tight38Cue = computeKaraokeClassicSlots(tight38Lines, 4_300L)
        assertEquals(1, tight38Cue.topLineIndex)
        assertEquals(-1, tight38Cue.bottomLineIndex)
        assertEquals(1, tight38Cue.countdownTargetIndex)
        assertEquals(3_500L, tight38Cue.countdownRemainingMs)

        // 6s gap: immediately after line 0 ends (timeToNext = 6s > 3.5s) -> BOTH slots clear to fade out
        val tightLines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 10_000L, 13_000L),
        )
        val rightAfterLine0 = computeKaraokeClassicSlots(tightLines, 4_100L)
        assertEquals(-1, rightAfterLine0.topLineIndex)
        assertEquals(-1, rightAfterLine0.bottomLineIndex)

        // Exact 5.0s gap: clears immediately after endMs until T-3.5s countdown starts
        val exact5sLines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 9_000L, 12_000L),
        )
        val rightAfterExact5s = computeKaraokeClassicSlots(exact5sLines, 4_100L)
        assertEquals(-1, rightAfterExact5s.topLineIndex)
        assertEquals(-1, rightAfterExact5s.bottomLineIndex)
        val exact5sCue = computeKaraokeClassicSlots(exact5sLines, 5_500L)
        assertEquals(1, exact5sCue.topLineIndex)
        assertEquals(1, exact5sCue.countdownTargetIndex)
        assertEquals(3_500L, exact5sCue.countdownRemainingMs)

        // At T-3.5s on 6s gap, countdown starts cleanly on LEFT slot
        val tightCue = computeKaraokeClassicSlots(tightLines, 6_500L)
        assertEquals(1, tightCue.topLineIndex)
        assertEquals(-1, tightCue.bottomLineIndex)
        assertEquals(1, tightCue.countdownTargetIndex)
        assertEquals(3_500L, tightCue.countdownRemainingMs)

        // After the final line finishes -> BOTH slots clear immediately to fade out
        val afterSong = computeKaraokeClassicSlots(tightLines, 13_100L)
        assertEquals(-1, afterSong.topLineIndex)
        assertEquals(-1, afterSong.bottomLineIndex)
    }

    @Test
    fun lineTimedLyrics_useCenteredModeAndFadeOutOnGapOrEnd() {
        val lines = listOf(
            lineTimedLine(0, 1_000L, 5_000L),
            lineTimedLine(1, 5_200L, 9_000L),
            lineTimedLine(2, 15_000L, 18_000L),
        )
        val state = computeKaraokeClassicSlots(lines, 2_500L)
        assertTrue(state.isLineTimedMode)
        assertEquals(0, state.topLineIndex)
        assertEquals(1, state.bottomLineIndex)
        assertEquals(0, state.primaryLineIndex)

        // >=5s gap -> clears both lines to fade out
        val inGap = computeKaraokeClassicSlots(lines, 9_200L)
        assertEquals(-1, inGap.topLineIndex)
        assertEquals(-1, inGap.bottomLineIndex)

        // After last line -> clears both lines to fade out
        val afterEnd = computeKaraokeClassicSlots(lines, 18_200L)
        assertEquals(-1, afterEnd.topLineIndex)
        assertEquals(-1, afterEnd.bottomLineIndex)
    }
}
