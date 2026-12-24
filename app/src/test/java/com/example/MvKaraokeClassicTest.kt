package com.example

import com.example.model.LyricLine
import com.example.model.LyricSegment
import com.example.ui.components.MvLyricEffectStyle
import com.example.ui.components.computeKaraokeClassicSlots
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
    }

    @Test
    fun wordTimedSlots_strictlyAlternateLeftRightIgnoringArtistAlignment() {
        // Even though every line has isRightAligned=true / isCentered=true,
        // Classic Karaoke ignores those flags and strictly alternates even->top(left), odd->bottom(right).
        val lines = listOf(
            wordTimedLine(0, 4_000L, 7_000L, isRightAligned = true),
            wordTimedLine(1, 7_200L, 10_000L, isCentered = true),
            wordTimedLine(2, 10_300L, 13_000L, isRightAligned = true),
        )

        // During intro countdown (1.8s before line 0)
        val intro = computeKaraokeClassicSlots(lines, 2_200L)
        assertFalse(intro.isLineTimedMode)
        assertEquals(0, intro.topLineIndex)
        assertEquals(1, intro.bottomLineIndex)
        assertEquals(0, intro.countdownTargetIndex)
        assertEquals(1_800L, intro.countdownRemainingMs)

        // Singing line 0 (even) -> top slot, preloads line 1 in bottom slot
        val atLine0 = computeKaraokeClassicSlots(lines, 5_000L)
        assertEquals(0, atLine0.topLineIndex)
        assertEquals(1, atLine0.bottomLineIndex)
        assertEquals(0, atLine0.primaryLineIndex)

        // Singing line 1 (odd) -> bottom slot, preloads line 2 in top slot
        val atLine1 = computeKaraokeClassicSlots(lines, 8_000L)
        assertEquals(2, atLine1.topLineIndex)
        assertEquals(1, atLine1.bottomLineIndex)
        assertEquals(1, atLine1.primaryLineIndex)

        // Singing line 2 (even) -> top slot, nothing after
        val atLine2 = computeKaraokeClassicSlots(lines, 11_000L)
        assertEquals(2, atLine2.topLineIndex)
        assertEquals(-1, atLine2.bottomLineIndex)
        assertEquals(2, atLine2.primaryLineIndex)
    }

    @Test
    fun longInterlude_clearsSlotsAndShowsCountdownBeforeNextVerse() {
        val lines = listOf(
            wordTimedLine(0, 1_000L, 4_000L),
            wordTimedLine(1, 15_000L, 18_000L),
        )

        // Mid-interlude -> blank stage
        val midGap = computeKaraokeClassicSlots(lines, 8_000L)
        assertEquals(-1, midGap.topLineIndex)
        assertEquals(-1, midGap.bottomLineIndex)

        // 2s before next odd line -> preloads line 1 into bottom-right slot with countdown
        val cue = computeKaraokeClassicSlots(lines, 13_000L)
        assertEquals(-1, cue.topLineIndex)
        assertEquals(1, cue.bottomLineIndex)
        assertEquals(1, cue.countdownTargetIndex)
        assertEquals(2_000L, cue.countdownRemainingMs)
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
